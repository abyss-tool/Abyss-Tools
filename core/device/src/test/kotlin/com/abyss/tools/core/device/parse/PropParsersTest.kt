package com.abyss.tools.core.device.parse

import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA-015 B-001 / B-005（N-DPR-001 FR-003/004/005/007）。 */
class PropParsersTest {

    // ---- B-001 · parseKernelVersion（uname 样本）----

    @Test fun b001_kernelVersion_typicalUname() {
        val kv = PropParsers.parseKernelVersion("6.6.87-g12345678-ab1234567")
        assertEquals(6, kv!!.major); assertEquals(6, kv.minor); assertEquals(87, kv.patch)
        assertEquals("6.6.87-g12345678-ab1234567", kv.raw)
    }

    @Test fun b001_kernelVersion_threeSegmentsOnly() {
        val kv = PropParsers.parseKernelVersion("5.15.94")
        assertEquals(5, kv!!.major); assertEquals(15, kv.minor); assertEquals(94, kv.patch)
    }

    @Test fun b001_kernelVersion_twoSegmentsIsNull() {
        assertNull(PropParsers.parseKernelVersion("6.6")) // 无 patch 段：不可解析 → null（不猜）
    }

    @Test fun b001_kernelVersion_badInputs() {
        assertNull(PropParsers.parseKernelVersion(""))
        assertNull(PropParsers.parseKernelVersion("   "))
        assertNull(PropParsers.parseKernelVersion("linux"))
        assertNull(PropParsers.parseKernelVersion("x.y.z"))
        assertNull(PropParsers.parseKernelVersion("6.6."))
    }

    // ---- B-001 · parseSecurityPatch ----

    @Test fun b001_securityPatch_valid() {
        assertEquals("2026-11-05", PropParsers.parseSecurityPatch("2026-11-05"))
        assertEquals("2026-11-05", PropParsers.parseSecurityPatch("  2026-11-05  "))
    }

    @Test fun b001_securityPatch_badFormRejected() {
        assertNull(PropParsers.parseSecurityPatch("2026/11/05"))
        assertNull(PropParsers.parseSecurityPatch("2026-1-5"))
        assertNull(PropParsers.parseSecurityPatch("November 5, 2026"))
        assertNull(PropParsers.parseSecurityPatch(""))
    }

    // ---- B-001 · parseSelinux ----

    @Test fun b001_selinux_matrix() {
        assertEquals(SelinuxState.ENFORCING, PropParsers.parseSelinux("Enforcing"))
        assertEquals(SelinuxState.ENFORCING, PropParsers.parseSelinux(" ENFORCING "))
        assertEquals(SelinuxState.PERMISSIVE, PropParsers.parseSelinux("permissive"))
        assertEquals(SelinuxState.DISABLED, PropParsers.parseSelinux("Disabled"))
        assertEquals(SelinuxState.UNKNOWN, PropParsers.parseSelinux("garbage"))
        assertEquals(SelinuxState.UNKNOWN, PropParsers.parseSelinux(""))
    }

    // ---- B-005 · parseVerifiedBootState：取值域 {true, null}（P1 / P2A-D-6(b) / D-9）----

    @Test fun b005_greenAloneIsTrue() {
        assertEquals(java.lang.Boolean.TRUE, PropParsers.parseVerifiedBootState("green", null))
        assertEquals(java.lang.Boolean.TRUE, PropParsers.parseVerifiedBootState("green", "1"))
    }

    @Test fun b005_greenWithFlashUnlockedIsNull() {
        assertNull(PropParsers.parseVerifiedBootState("green", "0")) // 矛盾组合 → 不可判
    }

    @Test fun b005_nonGreenAndMissingAreNull() {
        assertNull(PropParsers.parseVerifiedBootState("orange", null))
        assertNull(PropParsers.parseVerifiedBootState("red", "1"))
        assertNull(PropParsers.parseVerifiedBootState(null, null))
        assertNull(PropParsers.parseVerifiedBootState(null, "1"))
        assertNull(PropParsers.parseVerifiedBootState("green", "weird"))
    }

    @Test fun b005_neverProducesFalse() {
        // 任何输入组合都不产出 false（P2A-D-9）
        for (vbs in listOf(null, "", "green", "orange", "yellow", "red")) {
            for (fl in listOf(null, "", "0", "1", "weird")) {
                val r = PropParsers.parseVerifiedBootState(vbs, fl)
                assertFalse(r == java.lang.Boolean.FALSE)
            }
        }
    }

    // ---- B-001 · parseGetpropOutput：重复键矩阵（P2 裁决）----

    @Test fun b001_getprop_normalAndBadLines() {
        val raw = """
            [ro.product.manufacturer]: [Xiaomi]
            [ro.boot.verifiedbootstate]: [green]
            坏行没有冒号
            [孤括号]: 
        """.trimIndent()
        val r = PropParsers.parseGetpropOutput(raw)
        assertEquals(2, r.values.size)
        assertEquals("Xiaomi", r.values["ro.product.manufacturer"])
        assertEquals(2, r.skippedBadLines) // 空行由 trimIndent 去除；坏行 2 条如实计数
        assertEquals(0, r.duplicateKeys)
    }

    @Test fun b001_getprop_duplicateSameValueKeepsFirstAndCounts() {
        val raw = "[k]: [a]\n[k]: [a]\n[k]: [a]"
        val r = PropParsers.parseGetpropOutput(raw)
        assertEquals("a", r.values["k"])
        assertEquals(2, r.duplicateKeys)
        assertTrue(r.conflictingKeys.isEmpty())
    }

    @Test fun b001_getprop_duplicateDifferentValueIsIndeterminate() {
        val raw = "[k]: [a]\n[k]: [b]"
        val r = PropParsers.parseGetpropOutput(raw)
        assertNull(r.values["k"]) // 异值不可判：不取值
        assertEquals(1, r.duplicateKeys)
        assertEquals(setOf("k"), r.conflictingKeys) // fieldNotes「重复键值冲突」载体
    }

    @Test fun b001_getprop_neverSilentlyOverwrites() {
        val raw = "[ro.build.version.security_patch]: [2026-10-05]\n[ro.build.version.security_patch]: [2026-11-05]"
        val r = PropParsers.parseGetpropOutput(raw)
        assertNull(r.values["ro.build.version.security_patch"]) // 绝不静默后者覆盖
    }

    @Test fun b001_getprop_emptyAndBlankOnly() {
        val r = PropParsers.parseGetpropOutput("")
        assertTrue(r.values.isEmpty()); assertEquals(0, r.skippedBadLines)
        val r2 = PropParsers.parseGetpropOutput("\n\n  \n")
        assertEquals(3, r2.skippedBadLines)
    }
}
