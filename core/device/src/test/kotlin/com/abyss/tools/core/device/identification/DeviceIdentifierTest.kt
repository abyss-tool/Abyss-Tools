package com.abyss.tools.core.device.identification

import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合成夹具（按公开 Build / getprop / cpuinfo 格式构造，**非真机采集**）：
 * 六种布局——Snapdragon / Dimensity / Exynos / Tensor / Kirin / x86_64 模拟器——驱动识别内核，
 * 断言每个字段的来源 / 通道 / 可信度（N-DPR-001 0.5 FR-012～015、AC-005 / AC-006）。
 */
class DeviceIdentifierTest {

    private fun getprop(vararg pairs: String): ReadResult {
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < pairs.size) {
            sb.append('[').append(pairs[i]).append("]: [").append(pairs[i + 1]).append("]\n")
            i += 2
        }
        return ReadResult.Ok(sb.toString())
    }

    private fun armCpu(vararg parts: String): String = buildString {
        parts.forEachIndexed { i, p ->
            append("processor\t: $i\nBogoMIPS\t: 38.40\nFeatures\t: 0x0\nCPU implementer\t: 0x41\n")
            append("CPU architecture: 8\nCPU variant\t: 0x0\nCPU part\t: $p\nCPU revision\t: 0\n\n")
        }
        append("Hardware\t: Synthetic SoC\n")
    }

    private val pixelLikeBuild = BuildReadings(
        manufacturer = "Google", model = "Pixel 7", device = "panther", product = "panther", brand = "google",
        socManufacturer = "Google", socModel = "Tensor G2", hardware = "zuma", board = "gs201",
        abis = listOf("arm64-v8a", "armeabi-v7a"), apiLevel = 33, release = "13",
        buildId = "TQ3A.230805.001", display = "TQ3A.230805.001", incremental = "10316531",
        baseOs = "", codename = "REL", type = "user", tags = "release-keys",
        fingerprint = "google/panther/panther:13/TQ3A.230805.001/10316531:user/release-keys",
    )

    private val pixelLikeProps = getprop(
        "ro.product.manufacturer", "Google", "ro.product.model", "Pixel 7", "ro.product.device", "panther",
        "ro.soc.manufacturer", "Google", "ro.soc.model", "Tensor G2", "ro.hardware", "zuma", "ro.product.board", "gs201",
        "ro.board.platform", "gs201", "ro.product.cpu.abilist", "arm64-v8a,armeabi-v7a",
        "ro.build.type", "user", "ro.build.tags", "release-keys",
        "ro.build.version.security_patch", "2026-10-05",
        "ro.boot.verifiedbootstate", "green", "ro.boot.flash.locked", "1",
        "ro.boot.vbmeta.device_state", "locked", "ro.boot.veritymode", "enforcing",
        "ro.debuggable", "0", "ro.secure", "1", "ro.adb.secure", "1", "ro.treble.enabled", "1",
        "ro.kernel.qemu", "0",
    )

    private fun pixelReadings(shell: Boolean = true, localOk: Boolean = true) = DeviceReadings(
        build = pixelLikeBuild,
        shellAvailable = shell,
        getprop = if (shell) pixelLikeProps else null,
        unameRelease = if (shell) ReadResult.Ok("5.10.107-android13-1-00001-gXXX") else null,
        getenforce = if (shell) ReadResult.Ok("Enforcing") else null,
        cpuinfoShell = if (shell) ReadResult.Ok(armCpu("0xd44", "0xd44", "0xd0b", "0xd0b", "0xd05", "0xd05", "0xd05", "0xd05")) else null,
        whichSu = if (shell) ReadResult.Ok("") else null,
        shellId = if (shell) ReadResult.Ok("uid=2000(shell) gid=2000(shell) context=u:r:shell:s0") else null,
        cpuinfoLocal = if (localOk) ReadResult.Ok(armCpu("0xd44", "0xd44", "0xd0b", "0xd0b", "0xd05", "0xd05", "0xd05", "0xd05")) else ReadResult.Fail("EACCES"),
        local = LocalReadings(
            availableProcessors = 8,
            glVendor = "ARM", glRenderer = "Mali-G710 MP7", glVersion = "OpenGL ES 3.2 v1.r32p1-01gel0",
            adbEnabled = true, developerSettingsEnabled = true,
            suPath = null, rootManagers = emptySet(),
        ),
        kernel = KernelResolver.resolve(
            if (shell) ReadResult.Ok("5.10.107-android13-1-00001-gXXX") else null,
            ReadResult.Ok("5.10.107-android13-1-00001-gXXX"), null,
        ),
        securityPatch = FieldReading.declaredOrUnknown("2026-10-05"),
        selinux = FieldReading.measured(SelinuxState.ENFORCING, ReadingChannel.SHELL),
        bootloaderLocked = if (shell) true else null, // 既有探测：无 shell → 不可判（null）
        clockMs = 1_700_000_000_000L,
    )

    // ---- 全通道可用：逐字段来源 / 可信度 ----

    @Test fun fullChannelsYieldTypedSourcesAndConfidence() {
        val id = DeviceIdentifier.identify(pixelReadings())
        // SoC：声明值 DECLARED，家族 INFERRED（socManufacturer + socModel + hardware 多线索 → MEDIUM）
        assertEquals(EvidenceSource.DECLARED, id.soc.manufacturer.source)
        assertEquals(Confidence.MEDIUM, id.soc.manufacturer.confidence)
        assertEquals(SocFamily.GOOGLE_TENSOR, id.soc.family.value)
        assertEquals(EvidenceSource.INFERRED, id.soc.family.source)
        assertEquals(Confidence.MEDIUM, id.soc.family.confidence)
        assertTrue(id.soc.family.evidence!!.contains("socManufacturer=Google"))
        // CPU：核心数实测（本地文件优先）；核心名推断
        assertEquals(8, id.cpu.coreCount.value)
        assertEquals(ReadingChannel.LOCAL_FILE, id.cpu.coreCount.channel)
        assertEquals(EvidenceSource.MEASURED, id.cpu.coreCount.source)
        assertEquals("arm64-v8a", id.cpu.architecture.value)
        assertEquals(EvidenceSource.DECLARED, id.cpu.architecture.source)
        assertEquals("2× Cortex-X1 + 2× Cortex-A76 + 4× Cortex-A55", id.cpu.coreNames.value?.joinToString(" + "))
        assertEquals(EvidenceSource.INFERRED, id.cpu.coreNames.source)
        assertEquals(Confidence.LOW, id.cpu.coreNames.confidence)
        assertEquals("0x41", id.cpu.implementer.value)
        assertTrue(id.cpu.implementer.evidence!!.contains("ARM"))
        // GPU：字符串实测，家族推断
        assertEquals("Mali-G710 MP7", id.gpu.renderer.value)
        assertEquals(ReadingChannel.GL_DRIVER, id.gpu.renderer.channel)
        assertEquals(GpuFamily.MALI, id.gpu.family.value)
        assertEquals(EvidenceSource.INFERRED, id.gpu.family.source)
        // 构建：全部声明
        assertEquals(BuildType.USER, id.androidBuild.type.value)
        assertEquals(BuildTags.RELEASE_KEYS, id.androidBuild.tags.value)
        assertEquals(Confidence.MEDIUM, id.androidBuild.type.confidence)
        assertEquals("REL = 正式发布版", id.androidBuild.codename.note)
        assertEquals(true, id.androidBuild.trebleEnabled.value)
        assertEquals(ReadingChannel.SHELL, id.androidBuild.trebleEnabled.channel)
        // 启动环境
        assertEquals(VerifiedBootState.GREEN, id.boot.verifiedBootState.value)
        // ro.boot.* 是启动期写入的系统属性 → DECLARED（FR-013：系统声明不得标实测）
        assertEquals(EvidenceSource.DECLARED, id.boot.verifiedBootState.source)
        assertEquals(ReadingChannel.SHELL, id.boot.verifiedBootState.channel)
        assertEquals("locked", id.boot.vbmetaDeviceState.value)
        assertEquals(true, id.boot.bootloaderLocked.value)
        assertEquals(EvidenceSource.INFERRED, id.boot.bootloaderLocked.source)
        assertEquals(false, id.boot.debuggable.value)
        assertEquals(true, id.boot.secure.value)
        assertEquals(EvidenceSource.UNKNOWN, id.boot.emulator.source) // 真机线索全无 → UNKNOWN，不猜 false
        // 权限环境
        assertEquals(true, id.privilege.adbEnabled.value)
        assertEquals(ReadingChannel.SETTINGS, id.privilege.adbEnabled.channel)
        assertEquals(EvidenceSource.UNKNOWN, id.privilege.suPath.source)
        assertTrue(id.privilege.suPath.note!!.contains("不代表无 root"))
        assertEquals(2000, id.privilege.shellIdentity.value?.uid)
        assertEquals("u:r:shell:s0", id.privilege.shellIdentity.value?.selinuxContext)
        // 内核：shell 优先
        assertEquals(ReadingChannel.SHELL, id.kernel.channel)
        assertEquals(SelinuxState.ENFORCING, id.selinux.value)
        // 识别键
        assertEquals(16, id.identityKey.value!!.length)
        assertEquals(EvidenceSource.INFERRED, id.identityKey.source)
        assertEquals(1_700_000_000_000L, id.identifiedAtEpochMs)
    }

    // ---- shell 不可用：本地通道照常，特权专属字段 UNKNOWN + 人话 ----

    @Test fun withoutShellLocalFieldsRemainAndPrivilegedFieldsAreUnknown() {
        val id = DeviceIdentifier.identify(pixelReadings(shell = false))
        assertEquals(8, id.cpu.coreCount.value)
        assertEquals(ReadingChannel.LOCAL_FILE, id.cpu.coreCount.channel)
        assertEquals(GpuFamily.MALI, id.gpu.family.value)
        assertEquals(BuildType.USER, id.androidBuild.type.value)
        assertEquals(ReadingChannel.BUILD_API, id.androidBuild.type.channel)
        assertEquals("需授权后可读", id.boot.verifiedBootState.note)
        assertEquals(EvidenceSource.UNKNOWN, id.boot.verifiedBootState.source)
        assertEquals("需授权后可读", id.boot.debuggable.note)
        assertEquals(EvidenceSource.UNKNOWN, id.androidBuild.trebleEnabled.source)
        assertEquals(EvidenceSource.UNKNOWN, id.privilege.shellIdentity.source)
        assertEquals("需授权后可读", id.privilege.shellIdentity.note)
        assertEquals(EvidenceSource.UNKNOWN, id.boot.bootloaderLocked.source)
        // 内核：shell 不可用 → 本地 os.version 兜底（FR-004 0.5）
        assertEquals(ReadingChannel.RUNTIME, id.kernel.channel)
        assertEquals("5.10.107-android13-1-00001-gXXX", id.kernel.value?.raw)
        assertNotNull(id.identityKey.value) // SoC 家族仍可由 Build.* 推出
        assertEquals(EvidenceSource.UNKNOWN, id.soc.platform.source) // ro.board.platform 只在 shell 通道
        assertEquals(ReadingChannel.SHELL, id.soc.platform.channel)
        assertEquals("需授权后可读", id.soc.platform.note)
    }

    // ---- 本地 cpuinfo 受限：shell 兜底 → 再兜底 availableProcessors ----

    @Test fun cpuFallsBackToShellThenRuntime() {
        val viaShell = DeviceIdentifier.identify(pixelReadings(localOk = false))
        assertEquals(ReadingChannel.SHELL, viaShell.cpu.coreCount.channel)
        assertEquals(8, viaShell.cpu.coreCount.value)
        val none = DeviceIdentifier.identify(
            pixelReadings(shell = false, localOk = false).copy(local = LocalReadings(availableProcessors = 6)),
        )
        assertEquals(6, none.cpu.coreCount.value)
        assertEquals(ReadingChannel.RUNTIME, none.cpu.coreCount.channel)
        assertTrue(none.cpu.coreCount.note!!.contains("可能低于物理核心数"))
        assertEquals(EvidenceSource.UNKNOWN, none.cpu.clusterSummary.source)
        val noSource = DeviceIdentifier.identify(
            pixelReadings(shell = false, localOk = false).copy(local = LocalReadings()),
        )
        assertEquals(EvidenceSource.UNKNOWN, noSource.cpu.coreCount.source)
        assertTrue(noSource.cpu.coreCount.note!!.contains("EACCES"))
    }

    // ---- 交叉核验冲突：降级 + 留痕，不改值 ----

    @Test fun buildVersusPropMismatchDegradesConfidenceWithoutChangingValue() {
        val r = pixelReadings().copy(
            getprop = getprop(
                "ro.build.type", "userdebug", "ro.build.tags", "test-keys",
                "ro.product.cpu.abilist", "x86_64",
            ),
        )
        val id = DeviceIdentifier.identify(r)
        assertEquals(BuildType.USER, id.androidBuild.type.value)
        assertEquals(Confidence.LOW, id.androidBuild.type.confidence)
        assertTrue(id.androidBuild.type.note!!.contains("不一致"))
        assertEquals(BuildTags.RELEASE_KEYS, id.androidBuild.tags.value)
        assertEquals(Confidence.LOW, id.androidBuild.tags.confidence)
        assertEquals("arm64-v8a", id.cpu.architecture.value)
        assertEquals(Confidence.LOW, id.cpu.architecture.confidence)
    }

    @Test fun buildMissingButPropPresentUsesPropAsDeclared() {
        val r = pixelReadings().copy(build = pixelLikeBuild.copy(type = null, tags = null, hardware = null))
        val id = DeviceIdentifier.identify(r)
        assertEquals(BuildType.USER, id.androidBuild.type.value)
        assertEquals(ReadingChannel.SHELL, id.androidBuild.type.channel)
        assertEquals("zuma", id.soc.hardware.value)
        assertEquals(ReadingChannel.SHELL, id.soc.hardware.channel)
    }

    @Test fun unrecognizableValuesStayUnknownInsteadOfGuessing() {
        val r = pixelReadings().copy(
            build = pixelLikeBuild.copy(type = "custom", socManufacturer = null, socModel = null, hardware = "foo", board = "bar"),
            getprop = getprop("ro.build.type", "weird", "ro.board.platform", "x"),
        )
        val id = DeviceIdentifier.identify(r)
        assertEquals(EvidenceSource.UNKNOWN, id.androidBuild.type.source)
        assertTrue(id.androidBuild.type.note!!.contains("不可识别"))
        assertEquals(EvidenceSource.UNKNOWN, id.soc.family.source)
        assertEquals(EvidenceSource.UNKNOWN, id.identityKey.source)
        assertNull(id.identityKey.value)
        assertEquals("x", id.soc.platform.value)
    }

    // ---- 重复键冲突 → 该键不可判（既有 FR-007 纪律延伸到新字段）----

    @Test fun conflictingGetpropKeyMakesBootFieldIndeterminate() {
        val dup = "[ro.boot.verifiedbootstate]: [green]\n[ro.boot.verifiedbootstate]: [orange]\n[ro.debuggable]: [0]\n"
        val id = DeviceIdentifier.identify(pixelReadings().copy(getprop = ReadResult.Ok(dup)))
        assertEquals(EvidenceSource.UNKNOWN, id.boot.verifiedBootState.source)
        assertTrue(id.boot.verifiedBootState.note!!.contains("重复键值冲突"))
        assertEquals(false, id.boot.debuggable.value) // 其他键不受影响
    }

    // ---- 模拟器布局（x86_64）：家族 VIRTUAL、GPU 软件翻译层、模拟器线索 MEDIUM ----

    @Test fun emulatorLayoutIsInferredWithEvidence() {
        val cpu = "processor\t: 0\nvendor_id\t: GenuineIntel\ncpu family\t: 6\nmodel name\t: Intel(R) Xeon(R) CPU\n\n" +
            "processor\t: 1\nvendor_id\t: GenuineIntel\ncpu family\t: 6\nmodel name\t: Intel(R) Xeon(R) CPU\n"
        val r = DeviceReadings(
            build = BuildReadings(
                manufacturer = "Google", model = "sdk_gphone64_x86_64", device = "emu64xa", brand = "google",
                socManufacturer = "Google", hardware = "ranchu", board = "goldfish_x86_64",
                abis = listOf("x86_64", "x86"), apiLevel = 34, release = "14", codename = "REL", type = "userdebug",
                tags = "release-keys", fingerprint = "google/sdk_gphone64_x86_64/emu64xa:14/UE1A/1123:user/release-keys",
            ),
            shellAvailable = true,
            getprop = getprop("ro.hardware", "ranchu", "ro.kernel.qemu", "1", "ro.debuggable", "1"),
            unameRelease = ReadResult.Ok("5.15.94-android13-8"),
            getenforce = ReadResult.Ok("Enforcing"),
            cpuinfoShell = ReadResult.Ok(cpu),
            shellId = ReadResult.Ok("uid=2000(shell) gid=2000(shell) context=u:r:shell:s0"),
            local = LocalReadings(
                availableProcessors = 2, glVendor = "Google", glRenderer = "Android Emulator OpenGL ES Translator",
                adbEnabled = true, developerSettingsEnabled = true, suPath = null, rootManagers = emptySet(),
            ),
            kernel = KernelResolver.resolve(ReadResult.Ok("5.15.94-android13-8"), null, null),
            bootloaderLocked = null,
        )
        val id = DeviceIdentifier.identify(r)
        assertEquals(SocFamily.VIRTUAL, id.soc.family.value)
        assertEquals(true, id.boot.emulator.value)
        assertEquals(Confidence.MEDIUM, id.boot.emulator.confidence)
        assertTrue(id.boot.emulator.evidence!!.contains("ranchu"))
        assertEquals(GpuFamily.SOFTWARE_TRANSLATOR, id.gpu.family.value)
        assertEquals(2, id.cpu.coreCount.value)
        assertEquals("GenuineIntel", id.cpu.vendorId.value)
        assertEquals(EvidenceSource.UNKNOWN, id.cpu.coreNames.source)
        assertEquals(true, id.boot.debuggable.value)
        assertEquals(EvidenceSource.UNKNOWN, id.boot.verifiedBootState.source) // 属性缺失 → 不可判
        assertNotNull(id.identityKey.value)
    }

    // ---- 其他 SoC 家族布局（Snapdragon / Dimensity / Exynos / Kirin）----

    @Test fun vendorLayoutsResolveFamilies() {
        fun family(mfr: String, model: String, hw: String, board: String): SocFamily? {
            val b = BuildReadings(manufacturer = "X", model = "m", device = "d", socManufacturer = mfr, socModel = model, hardware = hw, board = board, abis = listOf("arm64-v8a"))
            return DeviceIdentifier.identify(DeviceReadings(build = b)).soc.family.value
        }
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, family("Qualcomm", "SM8550", "qcom", "kalama"))
        assertEquals(SocFamily.MEDIATEK, family("Mediatek", "MT6985", "mt6985", "k6985v1_64"))
        assertEquals(SocFamily.SAMSUNG_EXYNOS, family("Samsung", "s5e9945", "exynos990", "exynos990"))
        assertEquals(SocFamily.HISILICON_KIRIN, family("Hisilicon", "kirin990", "kirin990", "kirin990"))
    }

    // ---- 权限环境：su 发现 → MEASURED；五面分离文案 ----

    @Test fun suDiscoveredLocallyOrViaShellIsMeasured() {
        val local = DeviceIdentifier.identify(pixelReadings().copy(local = pixelReadings().local.copy(suPath = "/system/bin/su")))
        assertEquals("/system/bin/su", local.privilege.suPath.value)
        assertEquals(ReadingChannel.RUNTIME, local.privilege.suPath.channel)
        val viaShell = DeviceIdentifier.identify(pixelReadings().copy(whichSu = ReadResult.Ok("/sbin/su\n")))
        assertEquals("/sbin/su", viaShell.privilege.suPath.value)
        assertEquals(ReadingChannel.SHELL, viaShell.privilege.suPath.channel)
        val managers = DeviceIdentifier.identify(pixelReadings().copy(local = pixelReadings().local.copy(rootManagers = setOf("Magisk"))))
        assertEquals(listOf("Magisk"), managers.privilege.rootManagerFamilies.value)
        val failedQuery = DeviceIdentifier.identify(pixelReadings().copy(local = pixelReadings().local.copy(rootManagers = null)))
        assertEquals(EvidenceSource.UNKNOWN, failedQuery.privilege.rootManagerFamilies.source)
        val shellFail = DeviceIdentifier.identify(pixelReadings().copy(shellId = ReadResult.Fail("退出码 1")))
        assertEquals(EvidenceSource.UNKNOWN, shellFail.privilege.shellIdentity.source)
        assertTrue(shellFail.privilege.shellIdentity.note!!.contains("id"))
    }

    // ---- 不变量扫描：任意组合下 source == UNKNOWN ⇔ value == null；DECLARED/INFERRED 不 HIGH ----

    @Test fun invariantsHoldAcrossCombinations() {
        val combos = listOf(
            DeviceReadings(),
            pixelReadings(),
            pixelReadings(shell = false),
            pixelReadings(localOk = false),
            pixelReadings(shell = false, localOk = false).copy(getprop = ReadResult.Fail("x")),
            pixelReadings().copy(local = LocalReadings(glFailure = "EGL_BAD_ALLOC", adbEnabledFailure = "读取失败", suPathFailure = "IO")),
        )
        for (c in combos) {
            val id = DeviceIdentifier.identify(c)
            val all: List<FieldReading<*>> = listOf(
                id.soc.manufacturer, id.soc.model, id.soc.hardware, id.soc.board, id.soc.platform, id.soc.family,
                id.cpu.coreCount, id.cpu.architecture, id.cpu.implementer, id.cpu.vendorId, id.cpu.clusterSummary, id.cpu.coreNames, id.cpu.description,
                id.gpu.vendor, id.gpu.renderer, id.gpu.version, id.gpu.family,
                id.androidBuild.apiLevel, id.androidBuild.release, id.androidBuild.codename, id.androidBuild.buildId, id.androidBuild.display,
                id.androidBuild.incremental, id.androidBuild.baseOs, id.androidBuild.type, id.androidBuild.tags, id.androidBuild.securityPatch, id.androidBuild.trebleEnabled,
                id.boot.verifiedBootState, id.boot.vbmetaDeviceState, id.boot.verityMode, id.boot.bootloaderLocked, id.boot.debuggable, id.boot.secure,
                id.boot.adbSecure, id.boot.emulator,
                id.privilege.adbEnabled, id.privilege.developerSettingsEnabled, id.privilege.suPath, id.privilege.rootManagerFamilies, id.privilege.shellIdentity,
                id.kernel, id.selinux, id.identityKey,
            )
            for (f in all) {
                assertEquals("source/value 不变量：$f", f.source == EvidenceSource.UNKNOWN, f.value == null)
                if (f.source == EvidenceSource.DECLARED || f.source == EvidenceSource.INFERRED) {
                    assertFalse("声明 / 推断不得 HIGH：$f", f.confidence == Confidence.HIGH)
                }
                if (f.source == EvidenceSource.UNKNOWN) assertEquals(Confidence.NONE, f.confidence)
                if (f.source == EvidenceSource.MEASURED) assertFalse(f.channel == ReadingChannel.NONE)
            }
        }
    }

    @Test fun emptyReadingsYieldAllUnknown() {
        val id = DeviceIdentifier.identify(DeviceReadings())
        assertEquals(EvidenceSource.UNKNOWN, id.soc.family.source)
        assertEquals(EvidenceSource.UNKNOWN, id.cpu.coreCount.source)
        assertEquals(EvidenceSource.UNKNOWN, id.gpu.family.source)
        assertEquals(EvidenceSource.UNKNOWN, id.identityKey.source)
        assertEquals(0L, id.identifiedAtEpochMs)
    }
}
