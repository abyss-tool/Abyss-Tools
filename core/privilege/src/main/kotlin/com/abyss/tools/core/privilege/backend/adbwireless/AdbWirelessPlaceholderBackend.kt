package com.abyss.tools.core.privilege.backend.adbwireless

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
import com.abyss.tools.core.device.compat.CompatibilityStatus

/**
 * P11-B · M7 ADB 无线调试本地后端**占位登记**（OPEN-2 / N-RTB-001 §3.1 /
 * 架构规格 §4）。
 *
 * **零可执行纪律**：OPEN-2（M7）未获负责人立项裁决——不编码协议、不做配对、
 * 不做连接、不执行任何 shell 命令（授权书第九步明确禁止）。本占位只登记
 * 元数据（SHELL_CHANNEL 轨），**非 Track B**（不占研究轨——架构规格 §4 命名
 * 消歧；研究轨零可执行门禁面 = `backend/research/`，本占位同标准自律）。
 *
 * 实施批次 = P11-G（立项后：协议要素清单评审 → SPAKE2 净室评估 → 密码学
 * 独立审查）；在此之前 status 恒 REGISTERED、一切可执行方法 fail-closed。
 */
object AdbWirelessPlaceholderBackend : PrivilegeBackend {

    override fun metadata(): BackendMetadata = METADATA

    /** 占位登记恒 REGISTERED（不可执行——非 AVAILABLE，fail-closed）。 */
    override fun status(): BackendStatus = BackendStatus.REGISTERED

    /** 结构性预判对占位恒不通过：无执行面即无兼容可用性（不产生任何权限结论）。 */
    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean = false

    /** 占位不声明任何归墟能力位（Q-25）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    override suspend fun requestAuthorization(): Result<AuthorizationHandle> =
        Result.failure(BackendNotExecutable("adb-wireless-local（OPEN-2 未立项——M7 零编码）"))

    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> =
        Result.failure(BackendNotExecutable("adb-wireless-local（OPEN-2 未立项——无身份断言面）"))

    override suspend fun revokeAuthorization(): Result<Unit> =
        Result.failure(BackendNotExecutable("adb-wireless-local（OPEN-2 未立项——无授权面）"))

    override suspend fun closeSession(): Result<Unit> =
        Result.failure(BackendNotExecutable("adb-wireless-local（OPEN-2 未立项——无会话）"))

    val METADATA: BackendMetadata = BackendMetadata(
        id = BACKEND_ID,
        version = "0.0.1",
        track = BackendTrack.SHELL_CHANNEL,
        displayName = "ADB 无线调试（占位 · OPEN-2 未立项）",
        authMethods = listOf("六位配对码配对（用户输入——未实施，仅机制登记）"),
        deviceScope = "Android 11+ 且开启无线调试的设备（机制口径——P11-G 立项后实施）",
        systemScope = "预期与 Shizuku 同一 shell 域白名单命令面（uid 2000）——当前零可执行",
        requiredPermissions = listOf("无 Android 权限（配对密钥 AndroidKeyStore——未实施）"),
        riskLevel = "登记态零风险（未实施）；立项后须密码学独立审查（SPAKE2）",
        verificationStatus = CompatibilityStatus.THEORETICAL,
        sourceUrl = null,
        licenseState = "自主研发净室（未开始——协议以 AOSP adb 源码为唯一规范源）",
    )

    const val BACKEND_ID = "adb-wireless-local"
}
