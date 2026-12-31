package com.abyss.tools.core.device.identification

import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-013 / FR-014：SoC 家族、GPU 家族、模拟器线索、内核多源、稳定识别键。 */
class RecognizersTest {

    private fun soc(mfr: String? = null, model: String? = null, hw: String? = null, board: String? = null, platform: String? = null) =
        SocFamilyRecognizer.recognize(SocFamilyRecognizer.Hints(mfr, model, hw, board, platform))

    @Test fun socFamilyByManufacturerAndModel() {
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, soc("Qualcomm", "SM8550").family)
        assertEquals(SocFamily.MEDIATEK, soc("Mediatek", "MT6985").family)
        assertEquals(SocFamily.SAMSUNG_EXYNOS, soc("Samsung", "s5e9945").family)
        assertEquals(SocFamily.GOOGLE_TENSOR, soc("Google", "Tensor G3").family)
        assertEquals(SocFamily.HISILICON_KIRIN, soc("Hisilicon", "kirin990").family)
        assertEquals(SocFamily.UNISOC, soc("Unisoc", "ums9620").family)
        assertEquals(SocFamily.VIRTUAL, soc(hw = "ranchu").family)
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, soc(mfr = null, model = "sm8450").family)
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, soc(mfr = null, model = "SM8450").family) // 真实 SOC_MODEL 常为大写
        assertEquals(SocFamily.MEDIATEK, soc(mfr = null, model = "MT6985").family)
        assertEquals(SocFamily.MEDIATEK, soc(model = "mt6893", hw = "mt6893").family)
    }

    @Test fun socFamilyRequiresAtLeastOneClue() {
        val r = soc(mfr = "Unknown Corp", model = "xyz", hw = "foo", board = "bar")
        assertNull(r.family)
        assertTrue(r.clues.isEmpty())
    }

    @Test fun socFamilyTwoIndependentCluesGiveMediumConfidence() {
        val r = SocFamilyRecognizer.recognize(SocFamilyRecognizer.Hints("Qualcomm", "SM8450", "qcom", "taro"))
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, r.family)
        assertTrue("独立线索数应 ≥ 2", r.distinctClues >= 2)
        assertTrue(r.conflicts.isEmpty())
        val id = DeviceIdentifier.identify(
            DeviceReadings(build = BuildReadings(socManufacturer = "Qualcomm", socModel = "SM8450", hardware = "qcom", board = "taro", abis = listOf("arm64-v8a"))),
        )
        assertEquals(Confidence.MEDIUM, id.soc.family.confidence)
    }

    @Test fun socFamilyConflictingCluesDegradeAndNote() {
        // 厂商说 Qualcomm、硬件 / 型号说 MediaTek：保留首见家族但降为 LOW 并留痕
        val r = SocFamilyRecognizer.recognize(SocFamilyRecognizer.Hints("Qualcomm", "mt6989", "mt6989", null))
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, r.family)
        assertTrue(r.conflicts.isNotEmpty())
        val id = DeviceIdentifier.identify(
            DeviceReadings(build = BuildReadings(socManufacturer = "Qualcomm", socModel = "mt6989", hardware = "mt6989", abis = listOf("arm64-v8a"))),
        )
        assertEquals(Confidence.LOW, id.soc.family.confidence)
        assertTrue(id.soc.family.note!!.contains("线索不一致"))
    }

    @Test fun socFamilySameValueAcrossFieldsCountsOnce() {
        // hardware / board / platform 同值只算一条线索 → LOW
        val r = SocFamilyRecognizer.recognize(SocFamilyRecognizer.Hints(null, null, "mt6989", "mt6989", "mt6989"))
        assertEquals(SocFamily.MEDIATEK, r.family)
        assertEquals(1, r.distinctClues)
        val id = DeviceIdentifier.identify(
            DeviceReadings(build = BuildReadings(hardware = "mt6989", board = "mt6989", abis = listOf("arm64-v8a"))),
        )
        assertEquals(Confidence.LOW, id.soc.family.confidence)
    }

    @Test fun qtiManufacturerIsRecognized() {
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, soc("QTI", "SM8550").family)
    }

    @Test fun gpuFamilyFromRendererString() {
        assertEquals(GpuFamily.ADRENO, GpuInfoParser.family("Adreno (TM) 740", "Qualcomm"))
        assertEquals(GpuFamily.MALI, GpuInfoParser.family("Mali-G78 MP22", "ARM"))
        assertEquals(GpuFamily.POWERVR, GpuInfoParser.family("PowerVR Rogue GE8320", "Imagination"))
        assertEquals(GpuFamily.XCLIPSE, GpuInfoParser.family("Xclipse 920", "Samsung"))
        assertEquals(GpuFamily.SOFTWARE_TRANSLATOR, GpuInfoParser.family("Android Emulator OpenGL ES Translator", "Google"))
        assertEquals(GpuFamily.SOFTWARE_TRANSLATOR, GpuInfoParser.family("SwiftShader Device (Subzero)", null))
        assertEquals(GpuFamily.OTHER, GpuInfoParser.family("Mystery GPU 9000", null))
        assertNull(GpuInfoParser.family(null, null))
        assertEquals("GL_VENDOR=ARM; GL_RENDERER=Mali-G78", GpuInfoParser.evidence("Mali-G78", "ARM"))
    }

    @Test fun emulatorHeuristicNeedsClues() {
        val emu = BuildReadings(hardware = "ranchu", model = "sdk_gphone64_x86_64", fingerprint = "google/sdk_gphone64_x86_64/emu64xa:14/UE1A/1123:user/release-keys")
        assertTrue(EmulatorHeuristic.clues(emu, null).size >= 3)
        assertTrue(EmulatorHeuristic.clues(emu, "1").size >= 4)
        val real = BuildReadings(hardware = "qcom", model = "2211133C", fingerprint = "Xiaomi/2211133C/2211133C:14/UKQ1.230804.001/V816.0.3.0.UNCCNXM:user/release-keys")
        assertTrue(EmulatorHeuristic.clues(real, "0").isEmpty())
    }

    @Test fun kernelResolverPrefersShellThenRuntimeThenLocalFile() {
        val shell = KernelResolver.resolve(ReadResult.Ok("5.15.94-android13-8"), ReadResult.Ok("5.15.94-android13-8"), ReadResult.Ok("Linux version 5.15.94-android13-8 (x) (clang) #1"))
        assertEquals(ReadingChannel.SHELL, shell.channel)
        assertEquals(Confidence.HIGH, shell.confidence)
        assertNull(shell.note)
        val runtime = KernelResolver.resolve(null, ReadResult.Ok("6.1.75-android14-4"), ReadResult.Fail("EACCES"))
        assertEquals(ReadingChannel.RUNTIME, runtime.channel)
        assertEquals("6.1.75-android14-4", runtime.value?.raw)
        assertTrue(runtime.note!!.contains("本地 os.version"))
        val local = KernelResolver.resolve(ReadResult.Fail("exit 1"), ReadResult.Fail("null"), ReadResult.Ok("Linux version 4.14.180-perf (b) (gcc) #1 SMP"))
        assertEquals(ReadingChannel.LOCAL_FILE, local.channel)
        assertEquals(4, local.value?.major)
        val none = KernelResolver.resolve(null, ReadResult.Fail("无属性"), ReadResult.Fail("EACCES"))
        assertEquals(EvidenceSource.UNKNOWN, none.source)
        assertTrue(none.note!!.contains("os.version"))
    }

    @Test fun kernelResolverNotesSourceDisagreement() {
        val r = KernelResolver.resolve(ReadResult.Ok("5.15.94"), ReadResult.Ok("5.15.95"), null)
        assertEquals("5.15.94", r.value?.raw)
        assertTrue(r.note!!.contains("不一致"))
    }

    @Test fun kernelResolverIgnoresVendorSuffixWhenComparing() {
        // 同版本不同写法（厂商后缀）不算不一致
        val r = KernelResolver.resolve(ReadResult.Ok("5.10.107-android13-1-gabc"), ReadResult.Ok("5.10.107"), null)
        assertEquals(ReadingChannel.SHELL, r.channel)
        assertNull(r.note)
    }

    @Test fun kernelPatchOverflowIsUnparseableNotCrash() {
        assertNull(com.abyss.tools.core.device.parse.PropParsers.parseKernelVersion("1.2.99999999999999999999"))
    }

    @Test fun identityKeyIsStableAcrossOtaVariableFieldsAndCase() {
        val a = IdentityKey.of("Google", "Pixel 7", "panther", SocFamily.GOOGLE_TENSOR)
        val b = IdentityKey.of(" google ", "PIXEL   7", "Panther", SocFamily.GOOGLE_TENSOR)
        assertEquals(a, b)
        assertEquals(16, a!!.length)
        // 不同 SoC 家族 → 不同键
        assertNotEquals(a, IdentityKey.of("Google", "Pixel 7", "panther", SocFamily.QUALCOMM_SNAPDRAGON))
        // 任一维度未知 → 不生成
        assertNull(IdentityKey.of(null, "Pixel 7", "panther", SocFamily.GOOGLE_TENSOR))
        assertNull(IdentityKey.of("Google", "", "panther", SocFamily.GOOGLE_TENSOR))
        assertNull(IdentityKey.of("Google", "Pixel 7", "panther", SocFamily.UNKNOWN))
        assertNull(IdentityKey.of("Google", "Pixel 7", "panther", null))
    }

    @Test fun selinuxPassThroughKeepsExistingSemantics() {
        // 既有解析器语义不变（回归钉）
        assertEquals(SelinuxState.ENFORCING, com.abyss.tools.core.device.parse.PropParsers.parseSelinux("Enforcing"))
    }
}
