package com.abyss.tools.device

import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun build(
        fingerprint: String? = "google/redfin/redfin:13/TQ3A.230805.001/10316531:user/release-keys",
        securityPatch: String? = "2026-10-05",
        soc: String? = "SM8350",
    ) = BuildSnapshot(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = if (soc != null) "Qualcomm" else null, socModel = soc,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = fingerprint, securityPatch = securityPatch,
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
    ) = runBlocking {
        AndroidDeviceProbe(gateway = gateway, build = { b }, clockMs = { 1L }).probe(shellAvailable)
    }

    // ---- 命令面（FR-006：三条固定命令，零参数拼接）----

    @Test fun commandsAreFixedWhitelist() {
        val g = FakeGateway(
            mapOf(
                DeviceShellCommands.GETPROP to getpropDump,
                DeviceShellCommands.GETENFORCE to "Enforcing",
                DeviceShellCommands.UNAME_RELEASE to "6.1.75-android13-4",
            ),
        )
        probe(g, shellAvailable = true)
        // 命令面恰三条固定命令（FR-006：零参数拼接）
        assertEquals(setOf("getprop", "uname -r", "getenforce"), g.executed.toSet())
        // 白名单键静态枚举（FR-006）
        assertTrue(DeviceShellCommands.PROP_KEYS.contains("ro.boot.verifiedbootstate"))
        assertEquals(7, DeviceShellCommands.PROP_KEYS.size)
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
    }
}
