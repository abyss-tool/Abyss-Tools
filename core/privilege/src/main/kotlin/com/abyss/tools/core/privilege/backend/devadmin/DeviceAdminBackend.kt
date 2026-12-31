package com.abyss.tools.core.privilege.backend.devadmin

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
 * P11-B · 本 App 设备管理员后端视图（N-RTB-001 FR-023 / 架构规格 §4）。
 *
 * 授权层级**三分不混同**（授权书第三步核对项 / OPEN-5 分级）：
 *  - 普通管理员（用户在系统设置页激活本 App receiver）：lockNow / 基础策略查询；
 *  - Device Owner / Profile Owner：DO 级策略（`setPermissionGrantState` 等）——
 *    **本 App 自持场景不可达**（DO 在位由 Dhizuku 委托链承载，见
 *    `DhizukuBackend`）；本视图只如实报告层级事实，绝不混淆「用户激活管理员」
 *    与「设备所有者授权」；
 *  - 高风险 DPM 操作（wipeData / clearDeviceOwnerApp / setUserRestriction 全集 /
 *    installCaCert / setAlwaysOnVpn）：**OPEN-5 维持排除**——不入操作目录、
 *    不加真实执行能力（本批零操作接线）。
 *
 * 断言协议 = `isAdminActive`（系统真值）；身份恒 NORMAL_APP（无进程身份提升）。
 */
class DeviceAdminBackend(
    private val channel: DeviceAdminPolicyChannel,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : PrivilegeBackend {

    /** 设备管理员事实的注入式接口（:app 装配桥 `DeviceAdminPolicyChannel` 适配）。 */
    interface DeviceAdminPolicyChannel {
        fun snapshot(): DeviceAdminSnapshot
    }

    /** 管理员层级事实（逐级分立——S1/S3 合并语义下仍区分层级边界）。 */
    data class DeviceAdminSnapshot(
        /** S3：本 App 管理员已激活（isAdminActive 系统真值——用户授权事实）。 */
        val adminActive: Boolean,
        /** 层级事实：本 App 是否 Device Owner（正常分发不可达——如实报告）。 */
        val deviceOwner: Boolean,
        /** 层级事实：本 App 是否 Profile Owner（工作资料场景——如实报告）。 */
        val profileOwner: Boolean,
    ) {
        /** 授权层级人话（普通管理员 ≠ DO ≠ PO——展示分层，授权边界不混同）。 */
        val levelNote: String
            get() = when {
                deviceOwner -> "Device Owner（设备所有者）"
                profileOwner -> "Profile Owner（工作资料所有者）"
                adminActive -> "普通设备管理员（用户激活）"
                else -> "未激活"
            }
    }

    override fun metadata(): BackendMetadata = METADATA

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        verdict.status != CompatibilityStatus.UNSUPPORTED

    /** 管理员面不声明归墟能力位（Q-25）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    /** 粗粒度实查面 = 管理员已激活（用户授权真值；层级细节走五层视图）。 */
    override fun status(): BackendStatus =
        if (channel.snapshot().adminActive) BackendStatus.AVAILABLE else BackendStatus.UNAVAILABLE

    /**
     * 请求授权 = 引导用户到系统设置页激活（用户明示动作）。
     * P11-B 诚实口径：已激活 → 当前事实句柄；未激活 → 如实失败（本批视图不
     * 拉设置页——激活引导走既有权限引导入口），不假装成功。
     */
    override suspend fun requestAuthorization(): Result<AuthorizationHandle> {
        val s = channel.snapshot()
        return if (s.adminActive) {
            Result.success(AuthorizationHandle(grantedAtEpochMs = clockMs()))
        } else {
            Result.failure(
                BackendNotExecutable("本 App 管理员未激活——P11-B 视图不发起激活（请在系统设置 → 设备管理应用中激活）"),
            )
        }
    }

    /** 断言 = isAdminActive 系统真值；身份恒 NORMAL_APP（无进程身份提升）。 */
    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> {
        val s = channel.snapshot()
        return if (s.adminActive) {
            Result.success(PrivilegeElevation.NORMAL_APP)
        } else {
            Result.failure(IllegalStateException("设备管理员断言失败：isAdminActive=false（未激活）"))
        }
    }

    /** 撤销内部会话侧引用（停用管理员须在系统设置操作——FR-012 (a) 语义）。 */
    override suspend fun revokeAuthorization(): Result<Unit> = Result.success(Unit)

    override suspend fun closeSession(): Result<Unit> = Result.success(Unit)

    /** 层级事实（五层视图读取面——零推断转发）。 */
    fun channelSnapshot(): DeviceAdminSnapshot = channel.snapshot()

    companion object {
        const val BACKEND_ID = "device-admin"

        val METADATA: BackendMetadata = BackendMetadata(
            id = BACKEND_ID,
            version = "0.1.0",
            track = BackendTrack.POLICY_DELEGATION,
            displayName = "设备管理员（本 App）",
            authMethods = listOf("系统设置页激活设备管理应用"),
            deviceScope = "全部设备（用户自愿激活）",
            systemScope = "仅限普通管理员策略面（锁定 / 基础查询）；DO 级操作不属本后端；高风险 DPM 操作 OPEN-5 维持排除",
            requiredPermissions = listOf("无 Android 权限（管理员激活由用户在系统设置完成）"),
            riskLevel = "低（用户自愿激活的策略面；本批仅视图——零操作接线）",
            verificationStatus = CompatibilityStatus.THEORETICAL,
            sourceUrl = null,
            licenseState = "自主研发（净室；DevicePolicyManager 系统 API）",
        )
    }
}
