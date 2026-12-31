package com.abyss.tools.core.privilege.backend.shell

import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.ElevationJudge
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.rootsu.IdentityReadbackParser
import com.abyss.tools.core.privilege.backend.rootsu.RootOperationPolicy
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome
import com.abyss.tools.core.device.compat.CompatibilityStatus

/**
 * P11-B · Shell 通道类后端统一视图（N-RTB-001 FR-023 / 架构规格 §4）。
 *
 * 「ShellProviderBackend」一名两义消歧：它是 **shell 通道类后端的统一视图**
 * （路线图 §3 点名命名），不特指 Shizuku App；Provider=通道形态展示表
 * （`PrivilegedProvider` 七变体），Backend=SPI 注册对象——两名不混用。
 *
 * 五面分离（死锁② §2.2）：
 *  - S1 通道存在（管理器已装）/ S2 通道就绪（binder 在线）/ S3 通道已授权
 *    （checkSelfPermission=granted）——通道事实，由注入的 [ShellChannelAccess]
 *    采集，本后端零推断；
 *  - `status()` = **S2 ∧ S3 映射**（死锁② §2.3 P11-B 定稿——粗粒度实查面）；
 *  - S4 执行已断言 = [verifyGrantedCapabilities] 经通道 `id` 读回（唯一可信源；
 *    uid=2000 → ADB_SHELL；**root 服务端按断言升判**——四红线 3，Shizuku 不
 *    自动等于固定等级）；
 *  - S5 操作真实可用 = 六轴矩阵逐操作判定（本批执行面未接线——不宣称任何操作）。
 *
 * **零放行面 / 零扩权**：本后端只建立身份 / 状态 / 能力描述；不实现
 * `OperationCapableBackend`（P11-D 接线）；不扩大 Shell 的真实执行范围——
 * 断言命令是固定只读常量 `id`（既有命令面），无任何参数拼接。
 *
 * 断言缓存 = 进程生命周期（A-006 / D2-3）：binder 死亡或授权态翻转即失效
 * （`binderDead→全作废`——矩阵 §2 断连语义），重启天然清零（无持久化）。
 */
class ShellProviderBackend(
    private val access: ShellChannelAccess,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : PrivilegeBackend {

    /**
     * Shell 通道事实 + 只读断言执行的注入式接口（`:core:privilege` 纯 JVM——
     * Android 真实通道由 `:app` 装配桥 `ShizukuExecChannel` 适配映射）。
     */
    interface ShellChannelAccess {
        /** 通道事实快照（S1~S3 + 服务端身份线索——展示 hint，不单独升档）。 */
        fun snapshot(): ShellChannelSnapshot

        /**
         * 只读断言执行（固定命令常量——本后端只传 `id`；纯传输层）。
         * 调用方约束：命令面 = [ShellProviderBackend.ASSERTION_COMMAND]，
         * 不接受外部命令字符串（零任意命令面）。
         */
        suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome>
    }

    /** 通道事实快照（S1~S3 分立——「一个布尔承载五种状态」的替代）。 */
    data class ShellChannelSnapshot(
        /** S1：任一 Shizuku 家族变体已安装（包可见性探测）。 */
        val managerInstalled: Boolean,
        /** S2：binder 在线（服务端激活）。 */
        val binderAlive: Boolean,
        /** S3：本 App 已获授权（checkSelfPermission=granted）。 */
        val authorized: Boolean,
        /** 服务端身份线索（Shizuku.getUid()——展示 hint；真实身份以 S4 断言为准）。 */
        val serverUidHint: Int?,
    )

    override fun metadata(): BackendMetadata = METADATA

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        // 结构性预判：组合层 verdict 至少不是声明式排除（E2-b：输入为组合层输出）
        verdict.status != CompatibilityStatus.UNSUPPORTED

    /** Shell 通道不声明任何归墟能力位（Q-25 纪律——grant 轴由快照承担）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    /** 粗粒度实查面 = S2 ∧ S3（死锁② §2.3 P11-B 定稿；细粒度走五层视图）。 */
    override fun status(): BackendStatus {
        val s = access.snapshot()
        return if (s.binderAlive && s.authorized) BackendStatus.AVAILABLE else BackendStatus.UNAVAILABLE
    }

    /**
     * 请求用户授权（Shizuku 授权对话框 = 用户明示动作）。
     * P11-B 口径（诚实 fail-closed）：已授权 → 返回当前事实句柄；未授权 →
     * 如实失败——**本批不接线授权动作**（P11-D；权限中心对本后端只读展示，
     * Shizuku 授权引导走既有新手引导页），绝不静默假装授权成功。
     */
    override suspend fun requestAuthorization(): Result<AuthorizationHandle> {
        val s = access.snapshot()
        return when {
            s.binderAlive && s.authorized -> Result.success(AuthorizationHandle(grantedAtEpochMs = clockMs()))
            !s.managerInstalled -> Result.failure(
                IllegalStateException("Shell 通道不存在（未检测到已装管理器）——请先安装并启动"),
            )
            s.binderAlive && !s.authorized -> Result.failure(
                BackendNotExecutable("Shell 通道已就绪但未授权——P11-B 视图不发起授权（请在 Shizuku 管理器完成授权）"),
            )
            else -> Result.failure(IllegalStateException("Shell 通道未就绪（binder 不在线）——请先启动管理器"))
        }
    }

    /**
     * 身份断言（S4，唯一可信源）：经通道执行固定只读常量 `id` → 解析 uid →
     * [IdentityReadbackParser] 判级口径（uid=2000 → ADB_SHELL；uid=0 → ROOT_UID
     * 起——root 服务端按断言升判；其他 uid → NORMAL_APP 就低就实）。
     * 断言成功缓存至进程生命周期（binder 死亡 / 授权翻转即失效）。
     */
    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> {
        val outcome = access.execAssertion(ASSERTION_COMMAND, RootOperationPolicy.READBACK_TIMEOUT_MS).fold(
            onSuccess = { it },
            onFailure = { return Result.failure(IllegalStateException("Shell 身份断言失败：通道执行异常（${it.message ?: it.javaClass.simpleName}）")) },
        )
        if (outcome.timedOut) {
            invalidateAssertion()
            return Result.failure(IllegalStateException("Shell 身份断言失败：id 读回超时"))
        }
        if (!outcome.exitZero) {
            invalidateAssertion()
            return Result.failure(IllegalStateException("Shell 身份断言失败：id 读回退出码 ${outcome.exitCode}"))
        }
        val uid = IdentityReadbackParser.parseUid(outcome.stdout)
            ?: run {
                invalidateAssertion()
                return Result.failure(IllegalStateException("Shell 身份断言失败：uid 读回缺失 / 不可解析"))
            }
        // 读回全量交判定内核（与 RootSuBackend 同一裁决路径——就低就实：
        // uid=2000 → ADB_SHELL；uid=0 → ROOT_UID 起（root 服务端按断言升判，
        // 四红线 3）；其他 uid → NORMAL_APP。shell 通道无 SELinux / CapEff 断言面，
        // 未断言维度不得假定通过——止步对应档）
        val verdict = ElevationJudge.evaluate(ElevationJudge.IdentityReadback(uid = uid, selinuxDomain = null, capEff = null))
        assertedElevation = verdict.elevation
        return Result.success(verdict.elevation)
    }

    /** 撤销内部会话侧引用（Shizuku 授权撤销须在管理器操作——FR-012 (a) 双撤销语义）。 */
    override suspend fun revokeAuthorization(): Result<Unit> {
        invalidateAssertion()
        return Result.success(Unit)
    }

    override suspend fun closeSession(): Result<Unit> {
        invalidateAssertion()
        return Result.success(Unit)
    }

    // ── 五层视图读取面（非 SPI 方法——:app 总览装配消费，只读零副作用）──────

    /** S1~S3 通道事实（零推断转发注入快照）。 */
    fun channelSnapshot(): ShellChannelSnapshot = access.snapshot()

    /**
     * S4 断言缓存（进程生命周期；null = 未断言）。
     * 失效纪律：通道事实翻转（binder 死亡 / 授权丢失）即**就地清除**——
     * 通道恢复后绝不复活旧断言（复活须重新走 `id` 读回——fail-closed）。
     */
    val asserted: PrivilegeElevation?
        get() {
            val s = access.snapshot()
            if (s.binderAlive && s.authorized) return assertedElevation
            assertedElevation = null // 理由：读取面即失效面——不留下「死后复活」窗口
            return null
        }

    @Volatile
    private var assertedElevation: PrivilegeElevation? = null

    private fun invalidateAssertion() {
        assertedElevation = null
    }

    companion object {
        /** 后端标识（DC-027 adapterId 命名空间）。 */
        const val BACKEND_ID = "shizuku-shell"

        /** 断言命令（固定只读常量——与设备探测命令面 `DeviceShellCommands.ID` 同命令字面量，零参数拼接）。 */
        const val ASSERTION_COMMAND: String = RootSuBackend.ID_PROBE

        val METADATA: BackendMetadata = BackendMetadata(
            id = BACKEND_ID,
            version = "0.1.0",
            track = BackendTrack.SHELL_CHANNEL,
            displayName = "Shell 通道（Shizuku 家族）",
            authMethods = listOf("Shizuku 授权对话框（v11+ 逐应用授权）"),
            deviceScope = "已装 Shizuku 兼容管理器并完成授权的设备（服务端身份以断言为准）",
            systemScope = "仅限 shell 域白名单命令面（uid 2000）；身份结论只来自 id 读回断言",
            requiredPermissions = listOf("无 Android 权限（通道由用户在管理器中授权）"),
            riskLevel = "中（通道授权；本批仅视图与身份断言——不接线操作执行面）",
            verificationStatus = CompatibilityStatus.THEORETICAL,
            sourceUrl = null,
            licenseState = "自主研发（净室；Shizuku 官方 API 公开接入）",
        )
    }
}
