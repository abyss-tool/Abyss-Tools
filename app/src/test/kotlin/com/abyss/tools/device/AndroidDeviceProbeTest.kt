package com.abyss.tools.device

import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.GpuFamily
import com.abyss.tools.core.device.identification.ReadResult
import com.abyss.tools.core.device.identification.ReadingChannel
import com.abyss.tools.core.device.identification.SocFamily
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA-015 B-001/B-002/B-005 装配面（N-DPR-001 FR-002/003/004/005/007 双通道合成）：
 * 探测函数经 BuildSnapshot 入参化成为纯函数——命令构造、降级 notes、交叉核验、
 * fail-closed 收敛全矩阵。
 */
class AndroidDeviceProbeTest {

    /** 仿网关：命令 → 固定输出（或抛异常模拟通道故障）。 */
    private class FakeGateway(
        private val outputs: Map<String, String> = emptyMap(),
        private val failingCommands: Set<String> = emptySet(),
        private val exitCodes: Map<String, Int> = emptyMap(),
    ) : ShellGateway {
        val executed = mutableListOf<String>()
        override suspend fun exec(command: String): Result<ShellResult> {
            executed += command
            if (command in failingCommands) throw IllegalStateException("通道故障")
            val code = exitCodes[command] ?: 0
            return Result.success(ShellResult(exitCode = code, stdout = outputs[command] ?: "", stderr = ""))
        }
    }

    /** 仿本地读取器：默认全部失败（模拟 /proc 受限、无 GL、设置不可读），按用例逐项覆盖。 */
    private class FakeLocal(
        val cpuinfo: ReadResult = ReadResult.Fail("EACCES"),
        val osVersion: ReadResult = ReadResult.Fail("null"),
        val procVersion: ReadResult = ReadResult.Fail("EACCES"),
        val gl: com.abyss.tools.device.GlRead = com.abyss.tools.device.GlRead(failure = "无 EGL"),
        val adb: com.abyss.tools.device.SettingRead = com.abyss.tools.device.SettingRead(value = null, failure = "不可读"),
        val dev: com.abyss.tools.device.SettingRead = com.abyss.tools.device.SettingRead(value = null, failure = "不可读"),
        val su: com.abyss.tools.device.SuRead = com.abyss.tools.device.SuRead(),
        val managers: Set<String>? = emptySet(),
        val processors: Int? = null,
    ) : com.abyss.tools.device.LocalReaders {
        override fun availableProcessors(): Int? = processors
        override fun osVersion(): ReadResult = osVersion
        override fun cpuinfo(): ReadResult = cpuinfo
        override fun procVersion(): ReadResult = procVersion
        override fun glStrings(): com.abyss.tools.device.GlRead = gl
        override fun adbEnabled(): com.abyss.tools.device.SettingRead = adb
        override fun developerSettingsEnabled(): com.abyss.tools.device.SettingRead = dev
        override fun suPath(): com.abyss.tools.device.SuRead = su
        override fun rootManagers(): Set<String>? = managers
    }

    private fun build(
        fingerprint: String? = "google/redfin/redfin:13/TQ3A.230805.001/10316531:user/release-keys",
        securityPatch: String? = "2026-10-05",
        soc: String? = "SM8350",
    ) = BuildSnapshot(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = if (soc != null) "Qualcomm" else null, socModel = soc,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = fingerprint, securityPatch = securityPatch,
        hardware = "qcom", board = "redfin", type = "user", tags = "release-keys", codename = "REL", // 与 Qualcomm 声明值一致的硬件线索
    )

    private val getpropDump = """
        [ro.product.manufacturer]: [Google]
        [ro.product.model]: [redfin]
        [ro.product.device]: [redfin]
        [ro.product.brand]: [google]
        [ro.build.version.security_patch]: [2026-10-05]
        [ro.boot.verifiedbootstate]: [green]
        [ro.boot.flash.locked]: [1]
    """.trimIndent()

    private fun probe(
        gateway: ShellGateway,
        shellAvailable: Boolean,
        b: BuildSnapshot = build(),
        local: com.abyss.tools.device.LocalReaders = FakeLocal(),
    ) = runBlocking {
        AndroidDeviceProbe(gateway = gateway, build = { b }, clockMs = { 1L }, local = local).probe(shellAvailable)
    }

    // ---- 命令面（FR-006 0.5：六条固定命令，零参数拼接）----

    @Test fun commandsAreFixedWhitelist() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75-android13-4",
                DeviceShellCommands.CAT_CPUINFO to "processor\t: 0\nCPU implementer\t: 0x41\nCPU part\t: 0xd05\n",
            ),
        )
        probe(g, shellAvailable = true)
        // 命令面恰六条固定只读命令（FR-006 0.5：零参数拼接）
        assertEquals(
            setOf("getprop", "uname -r", "getenforce", "cat /proc/cpuinfo", "which su", "id"),
            g.executed.toSet(),
        )
        // 白名单键静态枚举（FR-006 0.5）
        assertTrue(DeviceShellCommands.PROP_KEYS.containsAll(setOf("ro.boot.verifiedbootstate", "ro.hardware", "ro.debuggable", "ro.build.type", "ro.treble.enabled")))
        assertEquals(27, DeviceShellCommands.PROP_KEYS.size)
        // 禁读键不在白名单（FR-006 0.5 禁读清单）
        for (banned in listOf("ro.serialno", "ro.boot.serialno", "persist.sys.imsi", "ro.build.fingerprint")) {
            assertFalse(banned, DeviceShellCommands.PROP_KEYS.contains(banned))
        }
    }

    // ---- 通道一恒走 + 特权字段降级（B-002 / AC-002）----

    @Test fun channelOneOnlyWhenShellUnavailable_privilegedFieldsNullWithHumanNotes() {
        val p = probe(FakeGateway(), shellAvailable = false)
        assertEquals("Google", p.manufacturer)
        assertEquals("redfin", p.model)
        assertEquals(33, p.apiLevel)
        assertEquals(listOf("arm64-v8a"), p.abis)
        assertNull(p.kernelVersion)          // 无特权通道 → null（不猜）
        assertNull(p.bootloaderLocked)
        assertEquals(SelinuxState.UNKNOWN, p.selinux)
        // securityPatch 非特权专属：通道一（Build.VERSION.SECURITY_PATCH）零权限可读
        assertEquals("2026-10-05", p.securityPatch)
        // 人话降级原因逐字（B-002：无默认值伪装）
        assertEquals("需授权后可读", p.fieldNotes["kernelVersion"])
        assertEquals("需授权后可读", p.fieldNotes["selinux"])
        assertEquals("需授权后可读", p.fieldNotes["bootloaderLocked"])
    }

    @Test fun buildSecurityPatchSurvivesWhenFormValid() {
        val p = probe(FakeGateway(), shellAvailable = false, b = build(securityPatch = "2026-10-05"))
        assertEquals("2026-10-05", p.securityPatch)
    }

    @Test fun badFormSecurityPatchIsNullWithoutGuessing() {
        val p = probe(FakeGateway(), shellAvailable = false, b = build(securityPatch = "2026/10/05"))
        // Build 值形态坏 → null（不猜）；且通道二不可用无处补读
        assertNull(p.securityPatch)
    }

    // ---- 通道二可用：三命令解析（B-001/B-005 装配面）----

    @Test fun shellChannelParsesKernelSelinuxBootloader() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump,
                DeviceShellCommands.GETENFORCE to "Permissive",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75-android13-4",
            ),
        )
        val p = probe(g, shellAvailable = true)
        assertEquals("6.1.75-android13-4", p.kernelVersion?.raw)
        assertEquals(6, p.kernelVersion?.major)
        assertEquals(1, p.kernelVersion?.minor)
        assertEquals(75, p.kernelVersion?.patch)
        assertEquals(SelinuxState.PERMISSIVE, p.selinux)
        assertEquals(true, p.bootloaderLocked) // green 单独成立 → true（B-005）
        assertEquals("2026-10-05", p.securityPatch)
    }

    @Test fun bootloaderContradictionYieldsNull() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump.replace("[1]", "[0]"),
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75",
            ),
        )
        val p = probe(g, shellAvailable = true)
        assertNull(p.bootloaderLocked) // green ∧ flash.locked=0 矛盾 → null（B-005）
    }

    // ---- 单命令失败 / 异常收敛（fail-closed，探测整体不失败）----

    @Test fun commandFailureDegradesOnlyItsFields() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump,
                DeviceShellCommands.GETENFORCE to "Enforcing",
            ),
            failingCommands = setOf(DeviceShellCommands.UNAME_RELEASE),
        )
        val p = probe(g, shellAvailable = true)
        assertNull(p.kernelVersion)
        assertTrue(p.fieldNotes["kernelVersion"]!!.contains("uname -r"))
        assertEquals(SelinuxState.ENFORCING, p.selinux) // 其他命令不受影响
        assertEquals("Google", p.manufacturer)          // 通道一不受影响
    }

    @Test fun nonZeroExitTreatedAsFailure() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75",
            ),
            exitCodes = mapOf(DeviceShellCommands.GETPROP to 1),
        )
        val p = probe(g, shellAvailable = true)
        assertNull(p.bootloaderLocked) // getprop 失败 → 依赖它的字段收敛 null
        assertTrue(p.fieldNotes["getprop"]!!.contains("getprop"))
    }

    @Test fun unparseableKernelOutputIsNullWithNote() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "not-a-kernel",
            ),
        )
        val p = probe(g, shellAvailable = true)
        assertNull(p.kernelVersion)
        assertTrue(p.fieldNotes["kernelVersion"]!!.contains("形态不可解析"))
    }

    // ---- 重复键冲突（FR-007 装配面）----

    @Test fun conflictingGetpropKeyMakesFieldIndeterminate() {
        val dump = """
            [ro.boot.verifiedbootstate]: [green]
            [ro.boot.verifiedbootstate]: [orange]
        """.trimIndent()
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to dump,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75",
            ),
        )
        val p = probe(g, shellAvailable = true)
        assertNull(p.bootloaderLocked) // 异值重复键 → 不可判（绝不静默后者覆盖）
        assertTrue(p.fieldNotes["getprop"]!!.contains("重复键值冲突"))
    }

    // ---- 交叉核验（FR-002：差异入 notes 不改值）----

    @Test fun crossCheckMismatchLandsInNotesWithoutChangingValue() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump.replace("[redfin]", "[Redfin Pro]"),
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75",
            ),
        )
        val p = probe(g, shellAvailable = true)
        assertEquals("redfin", p.model) // 通道一值为准
        assertTrue(p.fieldNotes["model"]!!.contains("不一致"))
    }

    // ---- facet 映射（§5 并入快照，展示最小聚合）----

    @Test fun deviceFacetMappingIsDisplayOnly() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75",
            ),
        )
        val facet = probe(g, shellAvailable = true).toDeviceFacet()
        assertTrue(facet.probed)
        assertTrue(facet.privilegedChannelAvailable)
        assertEquals("6.1.75", facet.kernelVersion)
        assertEquals("ENFORCING", facet.selinux)
        assertEquals(true, facet.bootloaderLocked)
        assertNull(facet.channelNote)
    }

    @Test fun deviceFacetShowsUnprobedDefaults() {
        val facet = com.abyss.tools.core.common.DeviceFacet.UNPROBED
        assertFalse(facet.probed)
        assertNull(facet.kernelVersion)
        assertNull(facet.socFamily)
        assertEquals("UNKNOWN", facet.identityConfidence)
    }

    // ---- P9：本地通道 / 多源兜底 / 识别结果随 profile 产出 ----

    private val richGetprop = """
        [ro.product.manufacturer]: [Google]
        [ro.product.model]: [redfin]
        [ro.product.device]: [redfin]
        [ro.product.brand]: [google]
        [ro.build.version.security_patch]: [2026-10-05]
        [ro.boot.verifiedbootstate]: [green]
        [ro.boot.flash.locked]: [1]
        [ro.boot.vbmeta.device_state]: [locked]
        [ro.boot.veritymode]: [enforcing]
        [ro.debuggable]: [0]
        [ro.secure]: [1]
        [ro.adb.secure]: [1]
        [ro.build.type]: [user]
        [ro.build.tags]: [release-keys]
        [ro.hardware]: [qcom]
        [ro.treble.enabled]: [1]
        [ro.product.cpu.abilist]: [arm64-v8a]
    """.trimIndent()

    private val cpuinfoText = """
        processor	: 0
        CPU implementer	: 0x41
        CPU part	: 0xd05
        processor	: 1
        CPU implementer	: 0x41
        CPU part	: 0xd05
        Hardware	: Synthetic
    """.trimIndent()

    private val shellOk = "uid=2000(shell) gid=2000(shell) context=u:r:shell:s0"

    @Test fun kernelFallsBackToLocalOsVersionWhenShellUnavailable() {
        val local = FakeLocal(osVersion = ReadResult.Ok("5.10.107-android13-1"))
        val p = probe(FakeGateway(), shellAvailable = false, local = local)
        assertEquals("5.10.107-android13-1", p.kernelVersion?.raw)
        assertEquals("取自本地 os.version（特权通道读数缺失或不可解析）", p.fieldNotes["kernelVersion"])
        assertEquals(ReadingChannel.RUNTIME, p.identity.kernel.channel)
        // 特权专属字段仍为 null + 需授权
        assertNull(p.bootloaderLocked)
        assertEquals("需授权后可读", p.fieldNotes["selinux"])
        assertEquals("需授权后可读", p.identity.selinux.note)
    }

    @Test fun localCpuinfoAndGlFeedIdentityWithoutShell() {
        val local = FakeLocal(
            cpuinfo = ReadResult.Ok(cpuinfoText),
            gl = com.abyss.tools.device.GlRead(vendor = "ARM", renderer = "Mali-G710 MP7", version = "OpenGL ES 3.2"),
            adb = com.abyss.tools.device.SettingRead(value = true),
            dev = com.abyss.tools.device.SettingRead(value = false),
            processors = 2,
        )
        val p = probe(FakeGateway(), shellAvailable = false, local = local)
        val id = p.identity
        assertEquals(2, id.cpu.coreCount.value)
        assertEquals(ReadingChannel.LOCAL_FILE, id.cpu.coreCount.channel)
        assertEquals("ARM", id.gpu.vendor.value)
        assertEquals(GpuFamily.MALI, id.gpu.family.value)
        assertEquals(true, id.privilege.adbEnabled.value)
        assertEquals(false, id.privilege.developerSettingsEnabled.value)
        assertEquals(EvidenceSource.UNKNOWN, id.privilege.shellIdentity.source)
        assertEquals("需授权后可读", id.privilege.shellIdentity.note)
        // SoC 家族可由 Build.* 推出（声明值 + 推断）
        assertEquals(SocFamily.QUALCOMM_SNAPDRAGON, id.soc.family.value) // 夹具为 Qualcomm 声明值
        assertEquals(EvidenceSource.INFERRED, id.soc.family.source)
        assertEquals(com.abyss.tools.core.device.identification.BuildType.USER, id.androidBuild.type.value)
        assertNotNull(id.identityKey.value)
        // 无特权通道：内核 null（本地也失败）→ 需授权
        assertNull(p.kernelVersion)
        assertEquals("需授权后可读", p.fieldNotes["kernelVersion"])
    }

    @Test fun shellCpuinfoIsFallbackWhenLocalReadIsRestricted() {
        val g = FakeGateway(mapOf(DeviceShellCommands.CAT_CPUINFO to cpuinfoText))
        val p = probe(g, shellAvailable = true, local = FakeLocal())
        assertEquals(ReadingChannel.SHELL, p.identity.cpu.coreCount.channel)
        assertEquals(2, p.identity.cpu.coreCount.value)
    }

    @Test fun shellChannelFeedsBootEnvironmentAndShellIdentity() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to richGetprop,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "5.10.107-android13-1",
                DeviceShellCommands.CAT_CPUINFO to cpuinfoText,
                DeviceShellCommands.WHICH_SU to "",
                DeviceShellCommands.ID to shellOk,
            ),
        )
        val p = probe(g, shellAvailable = true)
        val id = p.identity
        assertEquals(com.abyss.tools.core.device.identification.VerifiedBootState.GREEN, id.boot.verifiedBootState.value)
        assertEquals(EvidenceSource.DECLARED, id.boot.verifiedBootState.source) // ro.boot.* 为系统声明
        assertEquals("locked", id.boot.vbmetaDeviceState.value)
        assertEquals(false, id.boot.debuggable.value)
        assertEquals(EvidenceSource.DECLARED, id.boot.debuggable.source)
        assertEquals(true, id.boot.bootloaderLocked.value)
        assertEquals(EvidenceSource.INFERRED, id.boot.bootloaderLocked.source)
        assertEquals(2000, id.privilege.shellIdentity.value?.uid)
        assertEquals(EvidenceSource.UNKNOWN, id.privilege.suPath.source)
        assertEquals("u:r:shell:s0", id.privilege.shellIdentity.value?.selinuxContext)
        assertEquals(ReadingChannel.SHELL, id.kernel.channel)
        assertEquals(SelinuxState.ENFORCING, id.selinux.value)
        assertEquals("2026-10-05", id.androidBuild.securityPatch.value)
        assertEquals(EvidenceSource.DECLARED, id.androidBuild.securityPatch.source)
    }

    @Test fun whichSuAndRootManagersAreMeasuredClues() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to richGetprop,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "5.10.107",
                DeviceShellCommands.WHICH_SU to "/sbin/su\n",
                DeviceShellCommands.ID to "uid=0(root) context=u:r:magisk:s0",
            ),
        )
        val p = probe(g, shellAvailable = true, local = FakeLocal(managers = setOf("Magisk")))
        assertEquals("/sbin/su", p.identity.privilege.suPath.value)
        assertEquals(ReadingChannel.SHELL, p.identity.privilege.suPath.channel)
        assertEquals(listOf("Magisk"), p.identity.privilege.rootManagerFamilies.value)
        assertEquals(0, p.identity.privilege.shellIdentity.value?.uid)
    }

    @Test fun commandFailuresDegradeOnlyTheirIdentityFields() {
        val g = FakeGateway(
            mapOf(DeviceShellCommands.GETPROP to richGetprop, DeviceShellCommands.GETENFORCE to "Enforcing"),
            failingCommands = setOf(DeviceShellCommands.ID, DeviceShellCommands.WHICH_SU, DeviceShellCommands.CAT_CPUINFO),
        )
        val p = probe(g, shellAvailable = true)
        assertEquals(EvidenceSource.UNKNOWN, p.identity.privilege.shellIdentity.source)
        assertTrue(p.identity.privilege.shellIdentity.note!!.contains("id"))
        assertEquals(EvidenceSource.UNKNOWN, p.identity.cpu.coreCount.source)
        // 其他命令不受影响：getprop 成功 → 启动环境照常
        assertEquals(com.abyss.tools.core.device.identification.VerifiedBootState.GREEN, p.identity.boot.verifiedBootState.value)
    }

    @Test fun shellCpuinfoIsSkippedWhenLocalReadSucceeds() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to richGetprop,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "5.10.107",
            ),
        )
        probe(g, shellAvailable = true, local = FakeLocal(cpuinfo = ReadResult.Ok(cpuinfoText)))
        assertFalse(g.executed.contains(DeviceShellCommands.CAT_CPUINFO)) // 本地已读到，不跑特权 cpuinfo
        assertEquals(5, g.executed.toSet().size)
    }

    @Test fun whichSuExitOneMeansNotFoundNotChannelFailure() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to richGetprop,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "5.10.107",
            ),
            exitCodes = mapOf(DeviceShellCommands.WHICH_SU to 1),
        )
        val p = probe(g, shellAvailable = true)
        assertEquals(EvidenceSource.UNKNOWN, p.identity.privilege.suPath.source)
        assertTrue(p.identity.privilege.suPath.note!!.startsWith("未发现 su"))
        assertFalse(p.identity.privilege.suPath.note!!.contains("退出码"))
    }

    @Test fun securityPatchAdoptedFromShellIsLabelledShellChannel() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to richGetprop,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "5.10.107",
            ),
        )
        val p = probe(g, shellAvailable = true, b = build(securityPatch = "2026/10/05")) // Build 侧形态坏
        assertEquals("2026-10-05", p.securityPatch)
        assertEquals(ReadingChannel.SHELL, p.identity.androidBuild.securityPatch.channel)
        assertEquals(EvidenceSource.DECLARED, p.identity.androidBuild.securityPatch.source)
    }

    @Test fun facetCarriesIdentitySummary() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to richGetprop,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "5.10.107",
                DeviceShellCommands.CAT_CPUINFO to cpuinfoText,
            ),
        )
        val p = probe(g, shellAvailable = true, local = FakeLocal(gl = com.abyss.tools.device.GlRead(vendor = "ARM", renderer = "Mali-G78")))
        val facet = p.toDeviceFacet()
        assertEquals("Qualcomm Snapdragon", facet.socFamily)
        assertNull("夹具线索一致时不得有冲突备注", p.identity.soc.family.note)
        assertEquals(2, facet.cpuCores)
        assertEquals("Mali-G78", facet.gpuRenderer)
        assertEquals("user", facet.buildType)
        assertEquals("green", facet.verifiedBootState)
        assertNotNull(facet.identityKey)
        assertEquals("MEDIUM", facet.identityConfidence)
    }
}
