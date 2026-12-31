package com.abyss.tools.core.privilege.backend.nexusd

import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.ElevationJudge
import com.abyss.tools.core.privilege.backend.EngineStateMachine
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase
import com.abyss.tools.core.privilege.backend.rootsu.IdentityReadbackParser
import com.abyss.tools.core.privilege.backend.rootsu.RootOperationPolicy
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome

/** 归墟 daemon 的激活路线（用户明示选择；可用与否由装配层按设备事实给出）。 */
enum class ActivationRouteKind(val label: String, val detail: String) {
    /** 经 su 管理器授权后以 root 拉起常驻服务。 */
    ROOT_SU("Root 启动", "经 su 管理器授权后拉起常驻服务"),
    /** 用配对过的无线调试通道以 shell 身份拉起常驻服务（无需 Root，无需电脑）。 */
    WIRELESS_ADB("无线调试启动", "经已配对的无线调试通道以 shell 身份拉起常驻服务（无需 Root）"),
    /** 在电脑上执行一条 adb 命令拉起常驻服务（无需 Root）。 */
    COMPUTER_ADB("电脑 ADB 启动", "在电脑上执行一条 adb 命令拉起常驻服务（无需 Root）"),
}

/** 一次激活的目标路线（无线调试路线附带连接地址）。 */
data class ActivationRoute(
    val kind: ActivationRouteKind,
    val host: String? = null,
    val port: Int? = null,
)

/** 用户在激活确认中拒绝（与「激活流程异常」分立——前者落 PERMISSION_DENIED）。 */
class ActivationDeclined(what: String) : IllegalStateException(what)

/**
 * 归墟 daemon 后端（N-RTB-001 FR-023 / 架构规格 §4 / D2-5；ADR-025 起接入真实授权闭环）。
 *
 * **登记 ≠ 激活 ≠ 可用**（六态分立，见 [NexusDaemonSnapshot]）。授权闭环按权限引擎
 * 相位走（[EngineStateMachine]，与 Root 轨同一纪律）：
 *  ```
 * INSPECTING → DEVICE_IDENTIFIED → COMPATIBILITY_CHECKING → COMPATIBILITY_CONFIRMED
 *            → AUTHORIZATION_PENDING → AUTHORIZING（激活）→ VERIFYING（id 读回）→ AUTHORIZED
 * ```
 *  - **激活**（[requestAuthorization]）：未激活时经注入的 [NexusDaemonChannelAccess.activate]
 *    拉起常驻服务（Root / 无线调试 / 电脑 ADB，由用户明示选择）；用户拒绝确认落
 *    PERMISSION_DENIED，流程异常落 AUTHORIZATION_FAILED；绝不假装激活成功。
 *  - **断言**（[verifyGrantedCapabilities]，唯一可信源）：经归墟执行通道执行固定只读常量
 *    `id`，读回 uid 交 [ElevationJudge] 判级；daemon 自报 uid 与读回不符即 VERIFICATION_FAILED。
 *    断言缓存在进程生命周期内，daemon 不再就绪即失效（不复活旧结论）。
 *  - **撤销**（[revokeAuthorization]）：吊销全部 grant 并停用常驻服务，落 SESSION_REVOKED。
 *
 * 零放行面：本后端不实现 `OperationCapableBackend`（操作执行面仍按目录冻结）；取权仍唯一经
 * `PrivilegeClient`，放行仍唯一走 `PrivilegeSnapshot.allows()`。
 */
class NexusDaemonBackend(
    private val access: NexusDaemonChannelAccess,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : PrivilegeBackend {

    /** 归墟运行态事实与激活 / 断言 / 撤销动作的注入式接口（:app 装配桥接 NexusRuntimeMonitor 等）。 */
    interface NexusDaemonChannelAccess {
        fun snapshot(): NexusDaemonSnapshot

        /** 当前可走的激活路线（空 = 没有任何启动通道：无 Root、未配对无线调试、无电脑 ADB）。 */
        fun activationRoutes(): List<ActivationRoute> = emptyList()

        /** 经路线激活 daemon：阻塞到 daemon 就绪或失败；用户拒绝确认抛 [ActivationDeclined]。 */
        suspend fun activate(route: ActivationRoute): Result<Unit> =
            Result.failure(BackendNotExecutable("归墟 daemon 激活（本装配未接线）"))

        /** 只读断言执行（固定命令常量 `id`，经归墟执行通道；纯传输层）。 */
        suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome> =
            Result.failure(BackendNotExecutable("归墟身份断言（本装配未接线）"))

        /** 撤销：吊销全部 grant 并停用常驻服务。 */
        suspend fun revoke(): Result<Unit> =
            Result.failure(BackendNotExecutable("归墟 daemon 停用（本装配未接线）"))
    }

    /** daemon 六态事实快照（逐态分立——权限中心 daemon 分区数据源）。 */
    data class NexusDaemonSnapshot(
        /** S1：启动通道存在（任一激活路线可用——非激活态）。 */
        val startableChannelPresent: Boolean,
        /** S2：daemon 已连接（binder Alive）。 */
        val binderAlive: Boolean,
        /** S3：daemon 已激活就绪（相位 Ready ∧ 能力非空——NexusFacet.ready 同源）。 */
        val activatedReady: Boolean,
        /** daemon 自报 uid（激活后；null = 未激活 / 未上报）。 */
        val selfReportedUid: Int?,
        /** 运行相位名（审计展示）。 */
        val phaseName: String,
    )

    private val machine = EngineStateMachine()

    @Volatile
    private var assertedElevation: PrivilegeElevation? = null

    override fun metadata(): BackendMetadata = METADATA

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        verdict.status != CompatibilityStatus.UNSUPPORTED

    /** daemon 不声明归墟能力位（能力位由运行态自报并经快照消费——Q-25）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    /** 粗粒度实查面：未激活 → UNAVAILABLE（「未激活」侧，D2-5）；激活就绪 → AVAILABLE。 */
    override fun status(): BackendStatus {
        val s = access.snapshot()
        return if (s.activatedReady) BackendStatus.AVAILABLE else BackendStatus.UNAVAILABLE
    }

    /** 当前引擎相位（权限中心展示；与 Root 轨同一状态机纪律）。 */
    val phase: PrivilegeEnginePhase get() = machine.phase

    /** 最近一次相位转换的人话原因。 */
    val lastReason: String? get() = machine.lastReason

    /** 当前可走的激活路线（装配层按设备事实给出）。 */
    fun activationRoutes(): List<ActivationRoute> = access.activationRoutes()

    /** SPI 无参入口：按装配层给出的第一条可用路线激活。 */
    override suspend fun requestAuthorization(): Result<AuthorizationHandle> = requestAuthorization(null)

    /**
     * 发起归墟授权闭环（用户明示动作）：激活（未激活时）→ `id` 读回断言 → AUTHORIZED。
     * 已激活时直接进入断言（重新读回，不复活旧结论）。
     *
     * @param route 用户选择的激活路线；null = 取装配层给出的第一条可用路线
     */
    suspend fun requestAuthorization(route: ActivationRoute?): Result<AuthorizationHandle> {
        reopenIfNeeded()
        val s = access.snapshot()
        if (!s.activatedReady) {
            if (!advanceAlong(PrivilegeEnginePhase.AUTHORIZATION_PENDING, "用户发起归墟授权")) {
                return Result.failure(IllegalStateException("归墟授权无法开始：当前相位 ${machine.phase}"))
            }
            val chosen = route ?: access.activationRoutes().firstOrNull()
                ?: return failed(PrivilegeEnginePhase.AUTHORIZATION_FAILED, "没有可用的启动通道：需要 Root、已配对的无线调试或电脑 ADB 之一")
            if (machine.advance(PrivilegeEnginePhase.AUTHORIZING, "经「${chosen.kind.label}」激活") == null) {
                return Result.failure(IllegalStateException("归墟授权无法进入激活：当前相位 ${machine.phase}"))
            }
            access.activate(chosen).onFailure { error ->
                return if (error is ActivationDeclined) {
                    failed(PrivilegeEnginePhase.PERMISSION_DENIED, "用户取消了「${chosen.kind.label}」")
                } else {
                    failed(
                        PrivilegeEnginePhase.AUTHORIZATION_FAILED,
                        "「${chosen.kind.label}」未完成：${error.message ?: error.javaClass.simpleName}",
                    )
                }
            }
            if (!access.snapshot().activatedReady) {
                return failed(PrivilegeEnginePhase.AUTHORIZATION_FAILED, "「${chosen.kind.label}」已发出但常驻服务未就绪——可重试或换一条路线")
            }
        } else if (!advanceAlong(PrivilegeEnginePhase.AUTHORIZATION_PENDING, "归墟常驻服务已就绪，进入身份断言")) {
            return Result.failure(IllegalStateException("归墟授权无法开始：当前相位 ${machine.phase}"))
        }
        return verifyGrantedCapabilities().map { AuthorizationHandle(grantedAtEpochMs = clockMs()) }
    }

    /**
     * 身份断言（唯一可信源）：经归墟执行通道执行固定只读常量 `id`，读回 uid 交
     * [ElevationJudge] 判级（uid=2000 → ADB_SHELL；uid=0 → ROOT_UID；其他 → NORMAL_APP）。
     * daemon 自报 uid 与读回不符、读回超时 / 退出码非零 / 不可解析 → VERIFICATION_FAILED。
     */
    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> {
        reopenIfNeeded()
        val s = access.snapshot()
        if (!s.activatedReady) {
            // 沿主链走到授权待定再落失败态（不跳态）；相位机只记事实，不在这里替用户激活
            advanceAlong(PrivilegeEnginePhase.AUTHORIZATION_PENDING, "身份断言：daemon 未激活")
            machine.advance(PrivilegeEnginePhase.AUTHORIZATION_FAILED, "daemon 未激活——无身份可断言")
            return Result.failure(IllegalStateException("归墟 daemon 未激活——无身份可断言"))
        }
        if (!advanceAlong(PrivilegeEnginePhase.VERIFYING, "经归墟执行通道读回身份")) {
            return Result.failure(IllegalStateException("归墟身份断言无法开始：当前相位 ${machine.phase}"))
        }
        val outcome = access.execAssertion(ASSERTION_COMMAND, RootOperationPolicy.READBACK_TIMEOUT_MS).fold(
            onSuccess = { it },
            onFailure = { return verificationFailed("归墟身份断言失败：执行通道异常（${it.message ?: it.javaClass.simpleName}）") },
        )
        if (outcome.timedOut) return verificationFailed("归墟身份断言失败：id 读回超时")
        if (!outcome.exitZero) return verificationFailed("归墟身份断言失败：id 读回退出码 ${outcome.exitCode}")
        val uid = IdentityReadbackParser.parseUid(outcome.stdout)
            ?: return verificationFailed("归墟身份断言失败：uid 读回缺失 / 不可解析")
        val reported = s.selfReportedUid
        if (reported != null && reported != uid) {
            return verificationFailed("归墟身份断言失败：daemon 自报 uid=$reported 与读回 uid=$uid 不符")
        }
        val verdict = ElevationJudge.evaluate(ElevationJudge.IdentityReadback(uid = uid, selinuxDomain = null, capEff = null))
        assertedElevation = verdict.elevation
        machine.advance(PrivilegeEnginePhase.AUTHORIZED, "读回断言通过：${verdict.elevation.label}（uid=$uid）")
        return Result.success(verdict.elevation)
    }

    /** 撤销：吊销全部 grant 并停用常驻服务；成功落 SESSION_REVOKED，断言缓存就地清除。 */
    override suspend fun revokeAuthorization(): Result<Unit> {
        assertedElevation = null
        return access.revoke().map {
            if (machine.advance(PrivilegeEnginePhase.SESSION_REVOKED, "用户停用内置特权") == null) {
                machine.restart()
            }
            Unit
        }
    }

    override suspend fun closeSession(): Result<Unit> {
        assertedElevation = null
        if (machine.phase == PrivilegeEnginePhase.AUTHORIZED) {
            machine.advance(PrivilegeEnginePhase.SESSION_REVOKED, "会话关闭")
        }
        return Result.success(Unit)
    }

    /** 六态事实（视图读取面——零推断转发；「登记存在」由注册表承载恒真）。 */
    fun daemonSnapshot(): NexusDaemonSnapshot = access.snapshot()

    /**
     * S4 断言缓存（进程生命周期；null = 未断言）。daemon 不再就绪即失效——恢复后须重新读回，
     * 绝不复活旧断言。
     */
    val asserted: PrivilegeElevation?
        get() {
            if (access.snapshot().activatedReady) return assertedElevation
            assertedElevation = null // 理由：读取面即失效面——不留下「死后复活」窗口
            return null
        }

    // ── 相位推进（沿授权段主链逐级推进；非法转换即停，不跳态）──────────────────

    private val segment = listOf(
        PrivilegeEnginePhase.INSPECTING,
        PrivilegeEnginePhase.DEVICE_IDENTIFIED,
        PrivilegeEnginePhase.COMPATIBILITY_CHECKING,
        PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED,
        PrivilegeEnginePhase.AUTHORIZATION_PENDING,
        PrivilegeEnginePhase.AUTHORIZING,
        PrivilegeEnginePhase.VERIFYING,
        PrivilegeEnginePhase.AUTHORIZED,
    )

    /**
     * 终局态（失败 / 已撤销）或已授权态由用户重新发起时显式重开——重新全量评估，
     * 不缓存任何旧结论（A-006 / FR-012：不复活旧 AUTHORIZED）。
     */
    private fun reopenIfNeeded() {
        if (machine.phase.isTerminal || machine.phase == PrivilegeEnginePhase.AUTHORIZED) machine.restart()
    }

    /** 从当前相位沿主链推进到 [target]（已在 [target] 之后则不回退，视为就位）。 */
    private fun advanceAlong(target: PrivilegeEnginePhase, reason: String): Boolean {
        val from = segment.indexOf(machine.phase)
        val to = segment.indexOf(target)
        if (from < 0 || to < 0 || to < from) return machine.phase == target
        for (index in (from + 1)..to) {
            val next = segment[index]
            if (machine.advance(next, if (index == to) reason else "前置：进入 $next") == null) return false
        }
        return true
    }

    private fun verificationFailed(reason: String): Result<Nothing> {
        machine.advance(PrivilegeEnginePhase.VERIFICATION_FAILED, reason)
        return Result.failure(IllegalStateException(reason))
    }

    private fun failed(phase: PrivilegeEnginePhase, reason: String): Result<Nothing> {
        machine.advance(phase, reason)
        return Result.failure(IllegalStateException(reason))
    }

    companion object {
        const val BACKEND_ID = "nexus-daemon"

        /** 断言命令（固定只读常量 `id`，零参数拼接）。 */
        const val ASSERTION_COMMAND: String = RootSuBackend.ID_PROBE

        val METADATA: BackendMetadata = BackendMetadata(
            id = BACKEND_ID,
            version = "0.2.0",
            track = BackendTrack.SHELL_CHANNEL,
            displayName = "归墟 daemon（内置特权）",
            authMethods = listOf("Root 启动（su 管理器授权）", "无线调试启动（配对后 shell 拉起）", "电脑 ADB 启动（一条 adb 命令）"),
            deviceScope = "全部设备（任一启动通道可用即可：Root / Android 11+ 无线调试 / 电脑 ADB）",
            systemScope = "shell 级执行通道（daemon 自报身份经 id 读回断言）；操作执行面按目录冻结未接线",
            requiredPermissions = listOf("无 Android 权限（激活由用户明示发起，经权限引擎确认门）"),
            riskLevel = "中（常驻服务以 shell / root 身份执行命令；仅向与在装宿主同签名的调用方签发 grant）",
            verificationStatus = CompatibilityStatus.THEORETICAL,
            sourceUrl = null,
            licenseState = "自主研发（净室）",
        )
    }
}
