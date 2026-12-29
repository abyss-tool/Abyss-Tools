package com.abyss.tools.core.privilege.backend.rootsu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA-015（P4 批次）· Root 探测内核判定矩阵（N-RTB-001 FR-009）。
 *
 * 五面分离前两面：存在性 ≠ 可用预判 ≠ 授权 ≠ 身份 ≠ 成功——本矩阵只钉
 * 存在性 / 家族 / 可用预判三面（后三面见 [RootSuBackendTest] / 引擎测试）。
 */
class RootAvailabilityProbeTest {

    @Test
    fun noSuMeansNotUsable() {
        val v = RootAvailabilityProbe.evaluate(RootAvailabilityProbe.RootProbeInputs(null, emptySet()))
        assertFalse(v.suPresent)
        assertNull(v.suPath)
        assertFalse(v.probeUsable)
        assertTrue(v.detectedFamilies.isEmpty())
    }

    @Test
    fun suWithoutKnownFamilyStillProbeUsable() {
        // 家族未识别 ≠ 不可用——管理器弹窗才是最终裁决（保守放行尝试）
        val v = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs("/system/bin/su", emptySet()),
        )
        assertTrue(v.suPresent)
        assertEquals("/system/bin/su", v.suPath)
        assertTrue(v.probeUsable)
        assertTrue(v.detectedFamilies.isEmpty())
    }

    @Test
    fun magiskFamilyDetectedFromInstalledPackages() {
        val v = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs(
                "/system/bin/su",
                setOf("com.topjohnwu.magisk"),
            ),
        )
        assertEquals(listOf(RootAvailabilityProbe.RootManagerFamily.MAGISK), v.detectedFamilies)
        assertTrue(v.probeUsable)
    }

    @Test
    fun multipleFamiliesReportedAsDetected() {
        val v = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs(
                "/system/xbin/su",
                setOf("me.weishu.kernelsu", "me.bmax.apatch"),
            ),
        )
        assertEquals(
            setOf(
                RootAvailabilityProbe.RootManagerFamily.KERNELSU,
                RootAvailabilityProbe.RootManagerFamily.APATCH,
            ),
            v.detectedFamilies.toSet(),
        )
    }

    @Test
    fun unknownManagerPackageIsNotAFamily() {
        // 未知包不猜家族（fail-closed：不虚构「已识别」）
        val v = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs("/su", setOf("com.unknown.root.thing")),
        )
        assertTrue(v.detectedFamilies.isEmpty())
    }

    @Test
    fun blankSuPathIsNotPresent() {
        val v = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs("  ", emptySet()),
        )
        assertFalse(v.suPresent)
        assertFalse(v.probeUsable)
    }
}
