package com.abyss.tools.core.privilege.backend.research

import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * U9 · Track B 研究占位后端（N-RTB-001 FR-003 / §3；RM-007 四条路线登记）。
 *
 * **零可执行纪律**（QA-015 A-003 / FR-004 静态门禁守卫）：本目录（backend/research/）
 * 的注册对象**只携带元数据不携带可执行逻辑**——status 恒 REGISTERED；一切可执行
 * 方法返回 [BackendNotExecutable]（fail-closed）。四关准入（G-1～G-4）+ 用户明示
 * 批准前，任何路线不得进入集成审批（RM-007 §4 总表 = FR-004 门禁的对照数据源）。
 *
 * verificationStatus 口径（RM-007 §1.6）：THEORETICAL = 机理公开确认（研究进度
 * 口径），**不等于**运行时裁决状态——运行时以组合层对档案的实时裁决为准。
 */
internal abstract class ResearchPlaceholderBackend(
    private val meta: BackendMetadata,
) : PrivilegeBackend {

    override fun metadata(): BackendMetadata = meta

    /** 研究占位恒 REGISTERED（不可执行——非 AVAILABLE，fail-closed）。 */
    override fun status(): BackendStatus = BackendStatus.REGISTERED

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        // 结构性预判对研究占位恒不通过：无执行面即无兼容可用性（不产生任何权限结论）
        false

    /** 研究占位不声明任何归墟能力位（Q-25：PERSISTENT_SESSION 未实测不得声明）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    override suspend fun requestAuthorization(): Result<AuthorizationHandle> =
        Result.failure(BackendNotExecutable("${meta.displayName}（Track B 研究登记，四关未过）"))

    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> =
        Result.failure(BackendNotExecutable("${meta.displayName}（Track B 研究登记，无身份断言面）"))

    override suspend fun revokeAuthorization(): Result<Unit> =
        Result.failure(BackendNotExecutable("${meta.displayName}（Track B 研究登记，无授权面）"))

    override suspend fun closeSession(): Result<Unit> =
        Result.failure(BackendNotExecutable("${meta.displayName}（Track B 研究登记，无会话）"))
}

/** RM-007 §2.1 · GhostLock（CVE-2026-43499）：G-1 ✓ 可核实；THEORETICAL 登记态。 */
internal object GhostLockResearchBackend : ResearchPlaceholderBackend(
    BackendMetadata(
        id = "research-ghostlock",
        version = "0.1.0",
        track = BackendTrack.TEMPORARY_ROOT_RESEARCH,
        displayName = "GhostLock 路线（研究登记）",
        authMethods = listOf("无线调试 Shell 通道（研究语境）"),
        deviceScope = "6 系内核为主（6.6 / 6.12）；适用条件以 compat 档案为准（RM-007 §1.5）",
        systemScope = "仅限自有 / 授权设备调试用途（用户 Spec PART 8）",
        requiredPermissions = listOf("研究占位（无权限需求）"),
        riskLevel = "在野滥用风险高（GhostBroker 双漏洞之一，RM-007 §3）",
        verificationStatus = CompatibilityStatus.THEORETICAL,
        sourceUrl = "CVE-2026-43499",
        licenseState = "待逐仓核对（G-2 未过）",
    ),
)

/** RM-007 §2.2 · DirtyFrag（CVE-2026-43284；VR 变体）：G-1 ✓；THEORETICAL 登记态。 */
internal object DirtyFragResearchBackend : ResearchPlaceholderBackend(
    BackendMetadata(
        id = "research-dirtyfrag",
        version = "0.1.0",
        track = BackendTrack.TEMPORARY_ROOT_RESEARCH,
        displayName = "DirtyFrag 路线（研究登记）",
        authMethods = listOf("无线调试 Shell 通道（研究语境）"),
        deviceScope = "基础版适配 5/6 系内核；VR 变体面向 vivo / iQOO 单设备（RM-007 §2.2）",
        systemScope = "仅限自有 / 授权设备调试用途（用户 Spec PART 8）",
        requiredPermissions = listOf("研究占位（无权限需求）"),
        riskLevel = "在野滥用风险高（GhostBroker 双漏洞之一，RM-007 §3）",
        verificationStatus = CompatibilityStatus.THEORETICAL,
        sourceUrl = "CVE-2026-43284",
        licenseState = "待逐仓核对（G-2 未过）",
    ),
)

/** RM-007 §2.3 · GhostKey（CVE-2026-98260）：G-1 ◐ 部分可核实；THEORETICAL 登记态。 */
internal object GhostKeyResearchBackend : ResearchPlaceholderBackend(
    BackendMetadata(
        id = "research-ghostkey",
        version = "0.1.0",
        track = BackendTrack.TEMPORARY_ROOT_RESEARCH,
        displayName = "GhostKey 路线（研究登记）",
        authMethods = listOf("无线调试 Shell 通道（研究语境）"),
        deviceScope = "高版本系统备选路线；内核覆盖待核实（RM-007 §2.3）",
        systemScope = "仅限自有 / 授权设备调试用途（用户 Spec PART 8）",
        requiredPermissions = listOf("研究占位（无权限需求）"),
        riskLevel = "机理完整性待复核；滥用风险评估未完成（G-3 未过）",
        verificationStatus = CompatibilityStatus.THEORETICAL,
        sourceUrl = "CVE-2026-98260",
        licenseState = "不可核实（G-2 未过）",
    ),
)

/**
 * RM-007 §2.4 · Stellar 私有载荷路线：G-1 ✗ 不可核实——**反面教材登记**
 * （「服务器下发提权命令」模式，与 `DC-027` 纯数据红线相对照）。
 * 命名消歧：与本仓 `ProviderId.STELLAR`（Shizuku 家族变体）同名不同物，
 * 后端 id 以 `research-` 前缀 + `-private` 后缀显式区分（RM-007 §2.4 命名消歧条）。
 */
internal object StellarPrivateResearchBackend : ResearchPlaceholderBackend(
    BackendMetadata(
        id = "research-stellar-private",
        version = "0.1.0",
        track = BackendTrack.TEMPORARY_ROOT_RESEARCH,
        displayName = "私有载荷模式（反面教材登记）",
        authMethods = listOf("服务器下发提权命令（反面教材——本仓红线对照）"),
        deviceScope = "依赖无线调试自配对（Android 11+）；载荷覆盖不可核实（RM-007 §2.4）",
        systemScope = "仅限自有 / 授权设备调试用途（用户 Spec PART 8）",
        requiredPermissions = listOf("研究占位（无权限需求）"),
        riskLevel = "不可核实（无公开上游 / 无 CVE 对应；服务器私闭分发）",
        verificationStatus = CompatibilityStatus.UNKNOWN,
        sourceUrl = null,
        licenseState = "无许可证可审（私有分发，RM-007 §2.4）",
    ),
)

/** Track B 研究占位全集（RM-007 四条路线；:app 装配注册用）。 */
val RESEARCH_BACKENDS: List<PrivilegeBackend> = listOf(
    GhostLockResearchBackend,
    DirtyFragResearchBackend,
    GhostKeyResearchBackend,
    StellarPrivateResearchBackend,
)
