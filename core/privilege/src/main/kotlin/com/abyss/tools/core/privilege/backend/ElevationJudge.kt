package com.abyss.tools.core.privilege.backend

/**
 * U9 · 六级判定内核（N-RTB-001 FR-005 / §4.2.1 判定依据表 + 四条判定红线）。
 *
 * 纯函数、无 I/O、无全局状态；QA-015 A-001 / A-009 的单测对象。
 * 真实身份断言动作（执行 `id` / `id -Z` / `CapEff` 读回）属 P4 Track A——
 * 本内核消费**断言读回的 结构化结果**（[IdentityReadback]），不做任何命令执行。
 *
 * 四条判定红线（逐条由单测守卫）：
 * 1. **等级只由断言结果就低就实判定**——任何未断言维度（读回 null）不得假定通过；
 * 2. **UID=0 不等于完整系统能力**——uid==0 只授予 ROOT_UID；更高两级须域与能力位断言；
 * 3. **Shizuku 不自动等于固定权限等级**——通道形态与身份等级分离（通道侧判定在装配层，
 *    本内核只见断言读数）；
 * 4. **CapEff 不能单独证明完整 Root 能力**——能力位读回只是 FULL_VERIFIED 的必要条件之一。
 */
object ElevationJudge {

    /**
     * 身份断言读回（每维 null = 未断言 / 读回失败——fail-closed，绝不上调）。
     *
     * @param uid `id` 读回的数字 uid（0 / 2000 / 其他）。
     * @param selinuxDomain `id -Z` / `/proc/self/attr/current` 读回的 SELinux 域（如 `u:r:magisk:s0`）。
     * @param capEff `CapEff` 读回的已验证能力位集合（如 `CAP_SYS_BOOT`）。
     */
    data class IdentityReadback(
        val uid: Int?,
        val selinuxDomain: String?,
        val capEff: Set<String>?,
    )

    /** 判定依据链（人话 + 可追溯——每级结论逐条列依据，QA-015 A-007 审计口径）。 */
    data class ElevationEvidence(val fact: String, val conclusion: String)

    data class Verdict(val elevation: PrivilegeElevation, val evidence: List<ElevationEvidence>)

    /**
     * 已知 root 管理器受限域清单（§4.2.1「管理器 su 域」；保守枚举，未收录域
     * 不假定受限——fail-closed，红线 1）。真机核验项登记 UNTESTED（QA-015 TA 系列）。
     */
    val KNOWN_RESTRICTED_DOMAINS: Set<String> = setOf(
        "u:r:magisk:s0",
        "u:r:kernelsu:s0",
        "u:r:apatch:s0",
    )

    /**
     * 判定（就低就实）：证据链逐条给出事实 → 结论。
     *
     * @param requiredCapabilities 后端声明的能力位（FULL_VERIFIED 的核对清单；
     *        空集 = 未声明须核对的能力位 → 不得判 FULL（红线 4：能力位核对
     *        必须「逐项声明 ∧ 逐项读回」，无声明即无从核对）。
     */
    fun evaluate(
        readback: IdentityReadback,
        requiredCapabilities: Set<String> = emptySet(),
    ): Verdict {
        val evidence = mutableListOf<ElevationEvidence>()

        // 维度一：uid（无读回 = 无特权证明 → 基线态，绝不上调）
        val uid = readback.uid
            ?: return Verdict(
                PrivilegeElevation.NORMAL_APP,
                listOf(ElevationEvidence("id 读回缺失 / 断言失败", "无特权证明，基线态（fail-closed）")),
            )
        if (uid != 0 && uid != 2000) {
            return Verdict(
                PrivilegeElevation.NORMAL_APP,
                listOf(ElevationEvidence("id 读回 uid=$uid（非 0 非 2000）", "普通应用身份（fail-closed）")),
            )
        }
        if (uid == 2000) {
            // 红线 2（对称面）：uid==2000 只能是 ADB_SHELL——永不判 ROOT
            evidence += ElevationEvidence("id 读回 uid=2000（shell 域）", "ADB Shell 身份")
            return Verdict(PrivilegeElevation.ADB_SHELL, evidence)
        }

        // uid == 0 → 至少 ROOT_UID（红线 2：仅证明进程 uid，更高两级须另断言）
        evidence += ElevationEvidence("id 读回 uid=0", "root 进程身份（ROOT_UID）")

        val domain = readback.selinuxDomain
        if (domain == null) {
            // 红线 1：SELinux 域未断言 → 不得判 RESTRICTED 及以上（止步 ROOT_UID）
            evidence += ElevationEvidence("SELinux 域读回缺失", "止步 ROOT_UID（未断言维度不得假定通过）")
            return Verdict(PrivilegeElevation.ROOT_UID, evidence)
        }
        if (domain !in KNOWN_RESTRICTED_DOMAINS) {
            // 未知 / 全权域：不假定受限（§4.2.1 RESTRICTED 定义 = 受限域；fail-closed 就低）
            evidence += ElevationEvidence("SELinux 域读回 $domain（非已知受限域）", "不假定受限——止步 ROOT_UID")
            return Verdict(PrivilegeElevation.ROOT_UID, evidence)
        }

        evidence += ElevationEvidence("SELinux 域读回 $domain（受限域）", "域断言通过（ROOT_WITH_RESTRICTED_SELINUX）")
        val capEff = readback.capEff
        if (capEff == null) {
            // 红线 4（对称面）：能力位未读回 → 不判 FULL
            evidence += ElevationEvidence("CapEff 读回缺失", "止步 RESTRICTED（能力位未断言）")
            return Verdict(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, evidence)
        }
        if (requiredCapabilities.isEmpty()) {
            // 红线 4：无声明核对清单 → 无从逐项核对，不判 FULL
            evidence += ElevationEvidence("后端未声明须核对的能力位", "无从逐项核对——止步 RESTRICTED")
            return Verdict(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, evidence)
        }
        val missing = requiredCapabilities - capEff
        if (missing.isNotEmpty()) {
            // 红线 1：任一声明能力位未读回 → 就低（RESTRICTED），不假定补齐
            evidence += ElevationEvidence(
                "能力位读回缺项：${missing.sorted().joinToString("、")}",
                "未全部验证——止步 RESTRICTED（就低就实）",
            )
            return Verdict(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, evidence)
        }

        evidence += ElevationEvidence(
            "声明能力位 ${requiredCapabilities.sorted().joinToString("、")} 全部读回验证",
            "ROOT_WITH_FULL_VERIFIED_CAPABILITIES（声明能力位的读回验证，非全部系统能力承诺）",
        )
        return Verdict(PrivilegeElevation.ROOT_WITH_FULL_VERIFIED_CAPABILITIES, evidence)
    }
}
