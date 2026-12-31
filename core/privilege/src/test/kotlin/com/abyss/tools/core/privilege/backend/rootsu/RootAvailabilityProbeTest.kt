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

    // ── F-6（P11-C）：Sui 模块形态——不进 installedPackages 判定语义 ─────

    @Test
    fun suiFamilyIsModuleFormWithNoProbeablePackage() {
        // P11-A 官方取证：Sui 为 Magisk 模块形态，无管理器 App——不存在
        // 可被 PackageManager 探测的 applicationId（rikka.sui 是 API Java 包名）
        assertNull(RootAvailabilityProbe.RootManagerFamily.SUI.packageName)
    }

    @Test
    fun suiPackageNamesNeverProduceFamilyDetection() {
        // 即使宿主错误地把两个历史口径包名塞进 installedPackages，家族判定
        // 也不得虚构「Sui 已装」——模块形态检测唯一走 Sui.init()，与包探测无关
        val v1 = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs(
                "/system/bin/su",
                setOf("io.github.vvb2060.sui"),
            ),
        )
        assertTrue(v1.detectedFamilies.isEmpty())
        val v2 = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs(
                "/system/bin/su",
                setOf("rikka.sui"),
            ),
        )
        assertTrue(v2.detectedFamilies.isEmpty())
    }

    @Test
    fun suWithoutKnownFamilyStillProbeUsableSuiDeviceHonest() {
        // Sui 设备：su 在（模块提供）但家族恒「未识别」——探测保守放行尝试，
        // 授权由管理器弹窗裁决（fail-closed 方向正确；不产生错误放行）
        val v = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs(
                "/system/bin/su",
                setOf("com.android.systemui"), // Sui 设备上探测到的无关包
            ),
        )
        assertTrue(v.suPresent)
        assertTrue(v.probeUsable)
        assertTrue(v.detectedFamilies.isEmpty())
    }

    @Test
    fun otherFamiliesStillDetectedAfterF6Change() {
        // F-6 修正不得影响三个常规管理器家族的判定（回归护栏）
        val v = RootAvailabilityProbe.evaluate(
            RootAvailabilityProbe.RootProbeInputs(
                "/system/bin/su",
                setOf("com.topjohnwu.magisk", "me.weishu.kernelsu", "me.bmax.apatch"),
            ),
        )
        assertEquals(
            setOf(
                RootAvailabilityProbe.RootManagerFamily.MAGISK,
                RootAvailabilityProbe.RootManagerFamily.KERNELSU,
                RootAvailabilityProbe.RootManagerFamily.APATCH,
            ),
            v.detectedFamilies.toSet(),
        )
    }
}
