package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.device.compat.CompatibilityStatus

/**
 * 轨道（ADR-023 D-1 三面强制区分：架构 / 注册表分类 / UI 分区）。
 * P11-A 0.6 起扩展为**四轨道**（N-RTB-001 §3.1 / FR-023）：轨道互不等价，
 * 按《P11_后端能力矩阵正式版.md》逐操作建能力矩阵，无「后端 A ≈ 后端 B」
 * 合并陈述；历史 Track A/B 旧称映射保留（Track A ≡ EXISTING_ROOT，
 * Track B ≡ TEMPORARY_ROOT_RESEARCH）。
 */
enum class BackendTrack {
    /** Track A · 既有 Root 接入（ROOT_SU 等，P4 实现——不改变设备 Root 状态，不得展示为「临时 Root」）。 */
    EXISTING_ROOT,

    /** Track B · 临时提权研究（占位登记，零可执行；四关准入 G-1~G-4 + 用户批准前不可集成）。 */
    TEMPORARY_ROOT_RESEARCH,

    /**
     * P11-B · Shell 通道轨（uid 2000 身份域：Shizuku 家族 / 本地无线 ADB 占位 /
     * shell 启动的归墟）。**身份与轨道分离**：通道形态不预设身份等级——服务端
     * 以 root 运行时（如 Shizuku root 启动）按断言升判（四红线 3），轨道不变。
     */
    SHELL_CHANNEL,

    /**
     * P11-B · 策略委托轨（DevicePolicyManager 委托：Dhizuku / 本 App 管理员）。
     * **无进程身份提升**——身份轴与进程轴正交（策略操作 minElevation 恒
     * NORMAL_APP，授权约束由系统 DPM 设置页 / 委托页承担，不由身份断言承担）。
     */
    POLICY_DELEGATION,
}

/**
 * U9 · 后端声明式元数据（N-RTB-001 FR-002 / §5 聚合视图）。
 *
 * **构造期全字段校验，缺项即拒**（fail-closed：坏元数据不得进入注册表——
 * 与 `parseAndValidate` 拒整档同款纪律）。`verificationStatus` 为后端本身的
 * 维护者验证口径（对齐 `N-DCP-001` 六状态）；Track B 研究路线按 `RM-007`
 * 登记口径填 THEORETICAL（机理公开确认）或 UNKNOWN（不可核实）——该口径
 * **不等于**运行时裁决状态（RM-007 §1.6：运行时以组合层对档案的实时裁决为准）。
 */
data class BackendMetadata(
    val id: String,
    val version: String,
    val track: BackendTrack,
    val displayName: String,
    val authMethods: List<String>,
    /** 设备适用范围人话（结构化条件入 abyss-compat-v1 档案，DC-027——此处仅展示）。 */
    val deviceScope: String,
    /** 系统作用范围人话（如「仅自有 / 授权设备调试」）。 */
    val systemScope: String,
    val requiredPermissions: List<String>,
    /** 风险级别人话（研究路线须含在野滥用风险，RM-007 §3）。 */
    val riskLevel: String,
    val verificationStatus: CompatibilityStatus,
    /** 公开来源标识（G-1 可核实证据：CVE 编号或仓库 URL）；null = 不可核实（研究登记态限制展示）。 */
    val sourceUrl: String?,
    /** 许可证状态（G-2；不可核实须如实写明）。 */
    val licenseState: String,
) {
    init {
        require(id.matches(ID_RE)) { "id 形态违规（^[a-z0-9-]+$）：$id" }
        require(version.isNotBlank()) { "version 缺失：$id" }
        require(displayName.isNotBlank()) { "displayName 缺失：$id" }
        require(authMethods.isNotEmpty()) { "authMethods 缺失：$id" }
        require(deviceScope.isNotBlank()) { "deviceScope 缺失：$id" }
        require(systemScope.isNotBlank()) { "systemScope 缺失：$id" }
        require(requiredPermissions.isNotEmpty()) { "requiredPermissions 缺失：$id" }
        require(riskLevel.isNotBlank()) { "riskLevel 缺失：$id" }
        // 六状态枚举值域：后端元数据只允许这四态（UNTESTED/PATCHED 是运行时
        // 组合层/补丁级产物，不是后端维护者验证口径——fail-closed 拒绝混用）
        require(verificationStatus in ALLOWED_STATUS) {
            "verificationStatus 禁携 ${verificationStatus}（仅 VERIFIED/THEORETICAL/UNSUPPORTED/UNKNOWN）：$id"
        }
        require(licenseState.isNotBlank()) { "licenseState 缺失：$id" }
        // Track B 红线（FR-003）：占位后端不得声明已验证——四关未过不得 VERIFIED
        if (track == BackendTrack.TEMPORARY_ROOT_RESEARCH) {
            require(verificationStatus != CompatibilityStatus.VERIFIED) {
                "Track B 占位后端禁携 VERIFIED（四关准入未过，RM-007 §4）：$id"
            }
        }
    }

    companion object {
        private val ID_RE = Regex("^[a-z0-9-]+$")
        private val ALLOWED_STATUS = setOf(
            CompatibilityStatus.VERIFIED,
            CompatibilityStatus.THEORETICAL,
            CompatibilityStatus.UNSUPPORTED,
            CompatibilityStatus.UNKNOWN,
        )
    }
}
