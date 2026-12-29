package com.abyss.tools.core.privilege.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA-015 A-001 / A-009（N-RTB-001 §4.2.1 六级判定依据表 + 四条判定红线）。
 * 真实身份断言动作（执行 id / id -Z / CapEff 读回）属 P4 Track A——本批以
 * 断言读回结构化结果全覆盖判定矩阵；真机端读回真实性登记 UNTESTED（TA 系列）。
 */
class ElevationJudgeTest {

    private fun reads(uid: Int?, domain: String? = null, caps: Set<String>? = null) =
        ElevationJudge.IdentityReadback(uid, domain, caps)

    // ---- A-001 六级判定矩阵 ----

    @Test fun uidMissingIsBaseline() {
        val v = ElevationJudge.evaluate(reads(null))
        assertEquals(PrivilegeElevation.NORMAL_APP, v.elevation)
        assertTrue(v.evidence.single().fact.contains("读回缺失"))
    }

    @Test fun uidOtherThanZeroOrShellIsBaseline() {
        assertEquals(PrivilegeElevation.NORMAL_APP, ElevationJudge.evaluate(reads(10233)).elevation)
    }

    @Test fun uid2000IsAdbShellNeverRoot() {
        // A-001：uid=2000 恒为 ADB_SHELL 永不判 ROOT——即使带了 root 域读数（红线 2 对称面）
        val v = ElevationJudge.evaluate(reads(2000, "u:r:magisk:s0", setOf("CAP_SYS_BOOT")))
        assertEquals(PrivilegeElevation.ADB_SHELL, v.elevation)
    }

    @Test fun uid0WithoutDomainIsRootUidOnly() {
        // A-001 / A-009 红线 2：uid=0 无 SELinux 断言 → 不判 RESTRICTED 以上
        val v = ElevationJudge.evaluate(reads(0))
        assertEquals(PrivilegeElevation.ROOT_UID, v.elevation)
        assertTrue(v.evidence.any { it.conclusion.contains("止步 ROOT_UID") })
    }

    @Test fun uid0WithKnownRestrictedDomainIsRestricted() {
        val v = ElevationJudge.evaluate(reads(0, "u:r:magisk:s0"))
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, v.elevation)
    }

    @Test fun uid0WithUnknownDomainStaysRootUid() {
        // 未知域不假定受限（fail-closed 就低——§4.2.1 RESTRICTED 定义 = 受限域）
        val v = ElevationJudge.evaluate(reads(0, "u:r:something_new:s0"))
        assertEquals(PrivilegeElevation.ROOT_UID, v.elevation)
    }

    @Test fun fullVerifiedRequiresAllDeclaredCapsReadBack() {
        val v = ElevationJudge.evaluate(
            reads(0, "u:r:kernelsu:s0", setOf("CAP_SYS_BOOT", "CAP_SYS_MODULE")),
            requiredCapabilities = setOf("CAP_SYS_BOOT", "CAP_SYS_MODULE"),
        )
        assertEquals(PrivilegeElevation.ROOT_WITH_FULL_VERIFIED_CAPABILITIES, v.elevation)
    }

    @Test fun missingDeclaredCapDegradesToRestricted() {
        // 声明能力位任一未读回 → 就低（不假定补齐，红线 1）
        val v = ElevationJudge.evaluate(
            reads(0, "u:r:kernelsu:s0", setOf("CAP_SYS_BOOT")),
            requiredCapabilities = setOf("CAP_SYS_BOOT", "CAP_SYS_MODULE"),
        )
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, v.elevation)
    }

    // ---- A-009 四条判定红线 ----

    @Test fun redline1_unassertedDimensionNeverAssumed() {
        // 红线 1：未断言维度不得假定通过——域读回但 CapEff 缺 → 止步 RESTRICTED
        val v = ElevationJudge.evaluate(reads(0, "u:r:magisk:s0", caps = null))
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, v.elevation)
        assertTrue(v.evidence.any { it.conclusion.contains("止步") })
    }

    @Test fun redline2_uid0AloneGrantsOnlyRootUid() {
        // 红线 2：UID=0 ≠ 完整系统能力——只授予 ROOT_UID；更高两级须域与能力位断言
        assertEquals(PrivilegeElevation.ROOT_UID, ElevationJudge.evaluate(reads(0)).elevation)
        assertEquals(
            PrivilegeElevation.ROOT_UID,
            ElevationJudge.evaluate(reads(0, "u:r:unknown_domain:s0", setOf("CAP_SYS_BOOT"))).elevation,
        )
    }

    @Test fun redline4_capEffAloneNeverProvesFull() {
        // 红线 4：CapEff 单独（无 uid==0）不构成 FULL_VERIFIED——uid 缺失连特权都不判
        val onlyCaps = ElevationJudge.evaluate(reads(null, null, setOf("CAP_SYS_BOOT")))
        assertEquals(PrivilegeElevation.NORMAL_APP, onlyCaps.elevation)
        // uid==2000 + CapEff 同样不是 root 档位
        val shellCaps = ElevationJudge.evaluate(
            reads(2000, "u:r:shell:s0", setOf("CAP_SYS_BOOT")),
            setOf("CAP_SYS_BOOT"),
        )
        assertEquals(PrivilegeElevation.ADB_SHELL, shellCaps.elevation)
    }

    @Test fun redline4_noDeclaredCapsMeansNoFullVerification() {
        // 无声明核对清单 → 无从逐项核对 → 不判 FULL（能力位核对 = 逐项声明 ∧ 逐项读回）
        val v = ElevationJudge.evaluate(
            reads(0, "u:r:apatch:s0", setOf("CAP_SYS_BOOT")),
            requiredCapabilities = emptySet(),
        )
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, v.elevation)
    }

    // ---- 证据链（A-007 审计口径）----

    @Test fun evidenceChainIsTraceablePerLevel() {
        // 每级结论逐条列出依据（可追溯——QA-015 A-007）
        val v = ElevationJudge.evaluate(
            reads(0, "u:r:magisk:s0", setOf("CAP_SYS_BOOT")),
            setOf("CAP_SYS_BOOT"),
        )
        assertTrue(v.evidence.size >= 3) // uid 事实 + 域事实 + 能力位事实
        assertTrue(v.evidence.all { it.fact.isNotBlank() && it.conclusion.isNotBlank() })
    }

    @Test fun restrictedDomainListIsConservative() {
        // 受限域清单保守枚举（真机核验登记 UNTESTED——TA 系列）；清单内恰三家管理器域
        assertEquals(setOf("u:r:magisk:s0", "u:r:kernelsu:s0", "u:r:apatch:s0"), ElevationJudge.KNOWN_RESTRICTED_DOMAINS)
    }
}
