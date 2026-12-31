package com.abyss.tools.core.privilege.backend.dhizuku

import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * P11-B · Dhizuku 策略委托后端视图（N-RTB-001 FR-023 / 架构规格 §4）。
 *
 * 与 Shizuku / DeviceAdmin 的区别（授权书第三步核对项）：
 *  - ≠ Shizuku：Dhizuku 委托的是 **Device Owner 权限面**（DPM 策略委托），
 *    无 shell 命令通道、无进程身份提升——身份轴恒 NORMAL_APP（两轴正交）；
 *  - ≠ 本 App DeviceAdmin：DeviceAdmin 后端消费「本 App 自持管理员」，
 *    Dhizuku 后端消费「DO 委托链」——授权来源（Dhizuku 委托页 ≠ 系统设置页）
 *    与能力边界（DO 级 ≠ 普通管理员级）都不同，UI / 矩阵 / 目录三面分立。
 *
 * 断言协议 = **三方交叉**（DO 在位 ∧ Dhizuku init ∧ isPermissionGranted——
 * 架构规格 §4；无进程身份，断言验证的是「委托链真实可用」而非身份等级）。
 * 诚实纪律：接口 / 依赖 / 占位描述**不登记为真实执行能力**——本批只建立
 * 视图（不实现 OperationCapableBackend，不引入新大型依赖——Dhizuku-API
 * 既有依赖不动）。
 */
class DhizukuBackend(
    private val channel: DhizukuPolicyChannel,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : PrivilegeBackend {

    /** Dhizuku 委托链事实的注入式接口（:app 装配桥 `DhizukuPolicyChannel` 适配）。 */
    interface DhizukuPolicyChannel {
        /** 三方交叉事实快照（逐项分立——不合并单布尔）。 */
        fun snapshot(): DhizukuChannelSnapshot
    }

    /** 三方交叉快照（S1 在位 / S2 可连 / S3 已委托——每项独立事实）。 */
    data class DhizukuChannelSnapshot(
        /** S1：DO 在位（Dhizuku 提供端持有 Device Owner——isDeviceOwnerApp 真值）。 */
        val deviceOwnerInPlace: Boolean,
        /** S1：Dhizuku 提供端已安装（包可见性）。 */
        val providerInstalled: Boolean,
        /** S2：Dhizuku init 成功（提供端 ContentProvider 可达 / binder 可连）。 */
        val initConnected: Boolean,
        /** S3：本 App 已获 Dhizuku 委托授权（isPermissionGranted）。 */
        val permissionGranted: Boolean,
    )

    override fun metadata(): BackendMetadata = METADATA

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        verdict.status != CompatibilityStatus.UNSUPPORTED

    /** 策略委托不声明归墟能力位（Q-25；无进程身份——grant 轴由快照承担）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    /** 粗粒度实查面 = 三方交叉全过（细粒度分立事实走五层视图）。 */
    override fun status(): BackendStatus {
        val s = channel.snapshot()
        val crossPassed = s.deviceOwnerInPlace && s.providerInstalled && s.initConnected && s.permissionGranted
        return if (crossPassed) BackendStatus.AVAILABLE else BackendStatus.UNAVAILABLE
    }

    /**
     * 请求委托授权（Dhizuku 管理器委托页 = 用户明示动作）。
     * P11-B 诚实口径：已委托 → 当前事实句柄；未委托 → 如实失败——本批不接线
     * 授权动作（P11-D；授权引导走既有 Dhizuku 授权页入口），不假装成功。
     */
    override suspend fun requestAuthorization(): Result<AuthorizationHandle> {
        val s = channel.snapshot()
        return when {
            s.deviceOwnerInPlace && s.initConnected && s.permissionGranted ->
                Result.success(AuthorizationHandle(grantedAtEpochMs = clockMs()))
            !s.providerInstalled || !s.deviceOwnerInPlace -> Result.failure(
                IllegalStateException("Dhizuku 委托链不存在（提供端未装或 DO 不在位）——不可用如实"),
            )
            else -> Result.failure(
                BackendNotExecutable("Dhizuku 未委托本应用——P11-B 视图不发起授权（请在 Dhizuku 管理器完成委托）"),
            )
        }
    }

    /**
     * 断言（三方交叉）：DO 在位 ∧ init ∧ isPermissionGranted 全过 → 委托链
     * 真实可用。**身份恒 NORMAL_APP**（策略委托无进程身份提升——两轴正交，
     * 绝不以「DO 委托」冒充任何 shell / root 身份档）。
     */
    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> {
        val s = channel.snapshot()
        return if (s.deviceOwnerInPlace && s.initConnected && s.permissionGranted) {
            Result.success(PrivilegeElevation.NORMAL_APP)
        } else {
            val failed = listOf(
                "DO 在位" to s.deviceOwnerInPlace,
                "提供端连接" to s.initConnected,
                "委托授权" to s.permissionGranted,
            ).filter { !it.second }.joinToString("、") { it.first }
            Result.failure(IllegalStateException("Dhizuku 委托链断言失败：$failed 未通过"))
        }
    }

    /** 撤销内部会话侧引用（委托撤销须在 Dhizuku 管理器操作——FR-012 (a) 语义）。 */
    override suspend fun revokeAuthorization(): Result<Unit> = Result.success(Unit)

    override suspend fun closeSession(): Result<Unit> = Result.success(Unit)

    /** 三方交叉事实（五层视图读取面——零推断转发）。 */
    fun channelSnapshot(): DhizukuChannelSnapshot = channel.snapshot()

    companion object {
        const val BACKEND_ID = "dhizuku"

        val METADATA: BackendMetadata = BackendMetadata(
            id = BACKEND_ID,
            version = "0.1.0",
            track = BackendTrack.POLICY_DELEGATION,
            displayName = "Dhizuku（Device Owner 委托）",
            authMethods = listOf("Dhizuku 管理器委托页授权"),
            deviceScope = "已配置 Device Owner 且安装 Dhizuku 提供端的设备",
            systemScope = "仅限 DO 委托的策略面（预授 / 查询 / 锁定）；无 shell 命令通道、无进程身份提升",
            requiredPermissions = listOf("无 Android 权限（委托由用户在 Dhizuku 管理器完成）"),
            riskLevel = "中（策略委托；本批仅视图——不登记任何真实执行能力）",
            verificationStatus = CompatibilityStatus.THEORETICAL,
            sourceUrl = null,
            licenseState = "自主研发净室 + Dhizuku-API 公开依赖（io.github.iamr0s:Dhizuku-API 2.5.3，既有）",
        )
    }
}
