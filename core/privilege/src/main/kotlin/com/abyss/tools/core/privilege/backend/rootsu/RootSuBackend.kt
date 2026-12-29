package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.ElevationJudge
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * U10 · Track A ROOT_SU 后端（N-RTB-001 FR-009~012，P4 批次）——接入 P2-B SPI。
 *
 * **五面分离落实**（任务书 §5.2）：找到 su（探测）≠ 后端可调用（status）≠
 * 授权获批（requestAuthorization——su 弹窗即用户动作）≠ 子进程取得 Root 身份
 * （verifyGrantedCapabilities 断言——唯一可信源）≠ 目标操作成功（引擎后置验证）。
 *
 * fail-closed 纪律：探测异常判不可用；授权拒绝 / 超时 → PERMISSION_DENIED 语义
 * （Result.failure，不自动循环重试——A-004）；断言失败 → VERIFICATION_FAILED，
 * 绝不进入 AUTHORIZED；**发现 su ≠ 取得 Root**——一切身份结论只来自读回断言。
 */
class RootSuBackend(
    private val channel: RootExecChannel,
    private val availability: () -> RootAvailabilityProbe.RootAvailability,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : PrivilegeBackend {

    override fun metadata(): BackendMetadata = METADATA

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        // 结构性预判：组合层 verdict 至少不是声明式排除（E2-b：输入为组合层输出）
        verdict.status != com.abyss.tools.core.device.compat.CompatibilityStatus.UNSUPPORTED

    /** 本后端只做身份验证类操作——不声明任何归墟能力位（Q-25 纪律）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    /** 运行时可用性（每次实查；探测异常一律 UNAVAILABLE——fail-closed）。 */
    override fun status(): BackendStatus =
        if (availability().probeUsable) BackendStatus.AVAILABLE else BackendStatus.UNAVAILABLE

    /**
     * 请求用户授权（FR-011）：`su -c id`——**root 管理器弹窗即用户明示动作**
     *（拒绝 / 超时 → PERMISSION_DENIED 语义；授权结果由身份断言确认，本方法
     * 返回的 handle 只代表「授权流走完且 su 接受调用」）。
     */
    override suspend fun requestAuthorization(): Result<AuthorizationHandle> =
        channel.exec(ID_PROBE, RootOperationPolicy.AUTHORIZATION_TIMEOUT_MS).fold(
            onSuccess = { r: RootShellOutcome ->
                when {
                    r.timedOut -> Result.failure(
                        IllegalStateException("Root 授权超时（60s 内未完成——请在管理器弹窗及时操作）"),
                    )
                    !r.exitZero || IdentityReadbackParser.parseUid(r.stdout) == null -> Result.failure(
                        IllegalStateException("Root 授权被拒绝或不可用——请在 root 管理器（Magisk/KernelSU/APatch）中检查授权"),
                    )
                    else -> Result.success(AuthorizationHandle(grantedAtEpochMs = clockMs()))
                }
            },
            onFailure = { Result.failure(it) },
        )

    /**
     * 身份断言（FR-006/007，唯一可信源）：三段读回（uid / SELinux 域 / CapEff）
     * → [IdentityReadbackParser] 解析 → [ElevationJudge] 判级 + 证据链。
     * 任一读回失败 → 对应维 null（fail-closed 就低，绝不上猜）。
     */
    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> {
        val uid = readback(ID_PROBE) { IdentityReadbackParser.parseUid(it) }
            ?: return Result.failure(IllegalStateException("身份断言失败：uid 读回缺失 / 不可解析"))
        val domain = readback(SELINUX_PROBE) { IdentityReadbackParser.parseSelinuxDomain(it) }
        val caps = readback(CAP_PROBE) { IdentityReadbackParser.parseCapEff(it, IdentityReadbackParser.KNOWN_CAPS.keys) }
        // 断言读回全量交判定内核（就低就实：null 维不假定通过——四红线）
        val verdict = ElevationJudge.evaluate(
            ElevationJudge.IdentityReadback(uid, domain, caps),
            requiredCapabilities = emptySet(), // IDENTITY_PROBE 不声明能力位核对清单
        )
        return Result.success(verdict.elevation)
    }

    override suspend fun revokeAuthorization(): Result<Unit> =
        // FR-012 (a)：内部撤销——只终结 App 会话（回收链由引擎执行），
        // 不改变管理器侧 su 授权状态（UI 人话明示「请在管理器中操作」）
        Result.success(Unit)

    override suspend fun closeSession(): Result<Unit> = Result.success(Unit)

    /** 单命令读回 + 解析（失败 → null：该维未断言——fail-closed）。 */
    private suspend fun <T> readback(command: String, parse: (String) -> T?): T? =
        channel.exec(command, RootOperationPolicy.READBACK_TIMEOUT_MS).fold(
            onSuccess = { r: RootShellOutcome -> if (r.exitZero) parse(r.stdout.trim()) else null },
            onFailure = { null },
        )

    companion object {
        /** 后端标识（与 DC-027 档案 adapterId 同一命名空间）。 */
        const val BACKEND_ID = "root-su"

        /** 授权探测命令（固定常量；ID_PROBE 与操作表共用同一条命令）。 */
        const val ID_PROBE = "id"
        const val SELINUX_PROBE = "id -Z"
        const val CAP_PROBE = "grep CapEff /proc/self/status"

        val METADATA: BackendMetadata = BackendMetadata(
            id = BACKEND_ID,
            version = "1.0.0",
            track = BackendTrack.EXISTING_ROOT,
            displayName = "既有 Root 接入（ROOT_SU）",
            authMethods = listOf("root 管理器 su 授权弹窗"),
            deviceScope = "已 Root 设备（用户自装管理器；不改变设备 Root 状态）",
            systemScope = "仅限身份验证与既有授权能力接入（不修改系统设置）",
            requiredPermissions = listOf("无 Android 权限（su 通道由用户在管理器中授权）"),
            riskLevel = "中（su 弹窗授权；身份结论只来自读回断言）",
            verificationStatus = com.abyss.tools.core.device.compat.CompatibilityStatus.THEORETICAL,
            sourceUrl = null,
            licenseState = "自主研发（净室；零第三方代码 / 载荷 / 密钥）",
        )
    }
}
