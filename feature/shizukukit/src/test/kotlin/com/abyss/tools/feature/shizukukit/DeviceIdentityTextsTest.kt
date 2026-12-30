package com.abyss.tools.feature.shizukukit

import com.abyss.tools.core.device.identification.BootEnvironment
import com.abyss.tools.core.device.identification.BuildTags
import com.abyss.tools.core.device.identification.BuildType
import com.abyss.tools.core.device.identification.CpuIdentity
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.DeviceReadings
import com.abyss.tools.core.device.identification.DeviceIdentifier
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.GpuFamily
import com.abyss.tools.core.device.identification.GpuIdentity
import com.abyss.tools.core.device.identification.PrivilegeEnvironment
import com.abyss.tools.core.device.identification.ReadResult
import com.abyss.tools.core.device.identification.ReadingChannel
import com.abyss.tools.core.device.identification.ShellIdentity
import com.abyss.tools.core.device.identification.SocFamily
import com.abyss.tools.core.device.identification.SocIdentity
import com.abyss.tools.core.device.identification.VerifiedBootState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P9 展示映射：证据来源标签与未知态文案（N-DPR-001 0.5 FR-012 / FR-015）。 */
class DeviceIdentityTextsTest {

    private fun measuredIdentity(): DeviceIdentity {
        val declared = FieldReading.declared("x")
        val unknown: FieldReading<String> = FieldReading.unknown()
        return DeviceIdentity(
            soc = SocIdentity(
                manufacturer = declared, model = FieldReading.declared("SM8550"), hardware = FieldReading.declared("qcom"),
                board = unknown, platform = unknown,
                family = FieldReading.inferred(SocFamily.QUALCOMM_SNAPDRAGON),
            ),
            cpu = CpuIdentity(
                coreCount = FieldReading.measured(8, ReadingChannel.LOCAL_FILE), architecture = declared, implementer = declared,
                vendorId = unknown, clusterSummary = FieldReading.measured("1× Cortex-X3 + 4× Cortex-A510", ReadingChannel.LOCAL_FILE),
                coreNames = FieldReading.unknown(), description = unknown,
            ),
            gpu = GpuIdentity(
                vendor = FieldReading.measured("Qualcomm", ReadingChannel.GL_DRIVER),
                renderer = FieldReading.measured("Adreno 740", ReadingChannel.GL_DRIVER), version = unknown,
                family = FieldReading.inferred(GpuFamily.ADRENO),
            ),
            androidBuild = com.abyss.tools.core.device.identification.AndroidBuildIdentity(
                apiLevel = FieldReading.declared(34), release = FieldReading.declared("14"), codename = FieldReading.declared("REL"),
                buildId = FieldReading.declared("UKQ1.230804.001"), display = unknown, incremental = unknown, baseOs = unknown,
                type = FieldReading.declared(BuildType.USER), tags = FieldReading.declared(BuildTags.RELEASE_KEYS),
                securityPatch = FieldReading.declared("2026-10-05"), trebleEnabled = FieldReading.declared(true),
            ),
            boot = BootEnvironment(
                verifiedBootState = FieldReading.declared(VerifiedBootState.GREEN, ReadingChannel.SHELL),
                vbmetaDeviceState = FieldReading.declared("locked", ReadingChannel.SHELL), // ro.boot.* 为系统声明（复审裁决）
                verityMode = FieldReading.declared("enforcing", ReadingChannel.SHELL),
                bootloaderLocked = FieldReading.inferred(true), debuggable = FieldReading.declared(false, ReadingChannel.SHELL),
                secure = FieldReading.declared(true, ReadingChannel.SHELL), adbSecure = FieldReading.unknown(), emulator = FieldReading.unknown(),
            ),
            privilege = PrivilegeEnvironment(
                adbEnabled = FieldReading.measured(true, ReadingChannel.SETTINGS),
                developerSettingsEnabled = FieldReading.measured(false, ReadingChannel.SETTINGS),
                suPath = FieldReading.unknown(note = "未发现 su（不代表无 root）"),
                rootManagerFamilies = FieldReading.measured(emptyList(), ReadingChannel.PACKAGE_VISIBILITY),
                shellIdentity = FieldReading.measured(ShellIdentity(2000, "shell", "u:r:shell:s0"), ReadingChannel.SHELL),
            ),
            kernel = FieldReading.unknown(), selinux = FieldReading.unknown(),
            identityKey = FieldReading.inferred("0123456789abcdef"), identifiedAtEpochMs = 1L,
        )
    }

    @Test fun rowsCarrySourceLabelsAndHumanValues() {
        val rows = DeviceIdentityTexts.rows(measuredIdentity()).associateBy { it.label }
        assertEquals("Qualcomm Snapdragon · SM8550 · qcom", rows["SoC 家族"]!!.value)
        assertEquals(EvidenceSource.INFERRED, rows["SoC 家族"]!!.source)
        assertEquals(EvidenceSource.MEASURED, rows["CPU"]!!.source)
        assertEquals(EvidenceSource.MEASURED, rows["GPU"]!!.source)
        assertEquals(EvidenceSource.DECLARED, rows["构建"]!!.source)
        assertEquals(EvidenceSource.DECLARED, rows["启动验证"]!!.source) // ro.boot.* 为系统声明
        assertEquals(EvidenceSource.DECLARED, rows["调试属性"]!!.source)
        assertEquals(EvidenceSource.UNKNOWN, rows["模拟器线索"]!!.source)
        assertEquals(EvidenceSource.MEASURED, rows["ADB 调试"]!!.source)
        assertEquals(EvidenceSource.MEASURED, rows["Shell 身份"]!!.source)
        assertEquals(EvidenceSource.INFERRED, rows["识别键"]!!.source)
        assertEquals("8 核 · 1× Cortex-X3 + 4× Cortex-A510", rows["CPU"]!!.value)
        assertEquals("Adreno 740 · Adreno（推断）", rows["GPU"]!!.value)
        assertEquals("user · release-keys · UKQ1.230804.001", rows["构建"]!!.value)
        assertEquals("green · locked · enforcing", rows["启动验证"]!!.value)
        assertEquals("debuggable=0 · secure=1", rows["调试属性"]!!.value)
        assertEquals("未见线索", rows["模拟器线索"]!!.value) // 内核未给原因时的兜底文案
        assertEquals("开", rows["ADB 调试"]!!.value)
        assertEquals("关", rows["开发者选项"]!!.value)
        assertEquals("未发现 su（不代表无 root）", rows["su 线索"]!!.value)
        assertEquals(EvidenceSource.UNKNOWN, rows["su 线索"]!!.source)
        assertEquals("未发现", rows["root 管理器"]!!.value) // 空集合且无备注时的兜底文案
        assertEquals("uid=2000(shell) u:r:shell:s0", rows["Shell 身份"]!!.value)
        assertEquals("01234567…（可信度 低）", rows["识别键"]!!.value)
    }

    @Test fun unknownIdentityRendersUnknownEverywhere() {
        val rows = DeviceIdentityTexts.rows(DeviceIdentity.EMPTY).associateBy { it.label }
        assertEquals(13, rows.size)
        assertEquals("未知", rows["SoC 家族"]!!.value)
        assertEquals("未探测", rows["CPU"]!!.value) // 空值优先展示内核原因（EMPTY 的 note 为「未探测」）
        assertEquals("未知", rows["ADB 调试"]!!.value)
        assertTrue(rows.values.all { it.source == EvidenceSource.UNKNOWN })
        assertRowInvariant(DeviceIdentity.EMPTY)
    }

    /** 行不变量：source == UNKNOWN ⇒ 值为未知 / 未见 / 未发现 / 内核原因；source 已知 ⇒ 值不是「未知」。 */
    private fun assertRowInvariant(id: DeviceIdentity) {
        for (row in DeviceIdentityTexts.rows(id)) {
            if (row.source == EvidenceSource.UNKNOWN) {
                assertTrue("未知行不得展示具体值：$row", row.value == "未知" || row.value.startsWith("未见") || row.value.startsWith("未发现") || row.value.contains("不代表") || row.value.contains("未探测"))
            } else {
                assertTrue("已知行不得写未知：$row", row.value != "未知")
            }
        }
    }

    @Test fun partialIdentitiesKeepRowSourceConsistent() {
        val full = measuredIdentity()
        // 家族未知但型号已知 → 行来源为声明（展示的是型号）
        val socNoFamily = full.copy(soc = full.soc.copy(family = FieldReading.unknown(note = "无线索")))
        val socRow = DeviceIdentityTexts.rows(socNoFamily).first { it.label == "SoC 家族" }
        assertEquals("SM8550 · qcom", socRow.value)
        assertEquals(EvidenceSource.DECLARED, socRow.source)
        assertRowInvariant(socNoFamily)
        // verifiedbootstate 未知但 vbmeta / verity 在场 → 行来源为声明
        val bootNoVbs = full.copy(boot = full.boot.copy(verifiedBootState = FieldReading.unknown(note = "属性缺失")))
        val bootRow = DeviceIdentityTexts.rows(bootNoVbs).first { it.label == "启动验证" }
        assertEquals("locked · enforcing", bootRow.value)
        assertEquals(EvidenceSource.DECLARED, bootRow.source)
        assertRowInvariant(bootNoVbs)
        // 渲染器未知、厂商已知 → 行来源为实测
        val gpuVendorOnly = full.copy(gpu = full.gpu.copy(renderer = FieldReading.unknown(note = "无"), vendor = FieldReading.measured("Qualcomm", ReadingChannel.GL_DRIVER)))
        val gpuRow = DeviceIdentityTexts.rows(gpuVendorOnly).first { it.label == "GPU" }
        assertTrue(gpuRow.value.startsWith("Qualcomm"))
        assertEquals(EvidenceSource.MEASURED, gpuRow.source)
        assertRowInvariant(gpuVendorOnly)
        // su 已发现 / 管理器非空
        val suFound = full.copy(privilege = full.privilege.copy(suPath = FieldReading.measured("/system/bin/su", ReadingChannel.RUNTIME), rootManagerFamilies = FieldReading.measured(listOf("Magisk"), ReadingChannel.PACKAGE_VISIBILITY)))
        assertEquals("/system/bin/su", DeviceIdentityTexts.rows(suFound).first { it.label == "su 线索" }.value)
        assertEquals("Magisk", DeviceIdentityTexts.rows(suFound).first { it.label == "root 管理器" }.value)
        // 多个管理器家族按「 / 」连接（回归：此前直接输出 List 的 [Magisk] 形式）
        val twoManagers = full.copy(privilege = full.privilege.copy(rootManagerFamilies = FieldReading.measured(listOf("Magisk", "KernelSU"), ReadingChannel.PACKAGE_VISIBILITY)))
        assertEquals("Magisk / KernelSU", DeviceIdentityTexts.rows(twoManagers).first { it.label == "root 管理器" }.value)
        assertRowInvariant(twoManagers)
        assertRowInvariant(suFound)
        // 空管理器集合带内核原因时展示原因
        val mgrNote = full.copy(privilege = full.privilege.copy(rootManagerFamilies = FieldReading.measured(emptyList(), ReadingChannel.PACKAGE_VISIBILITY, note = "未发现 root 管理器（隐藏 / 改包名时不可见）")))
        assertEquals("未发现 root 管理器（隐藏 / 改包名时不可见）", DeviceIdentityTexts.rows(mgrNote).first { it.label == "root 管理器" }.value)
        assertRowInvariant(mgrNote)
        // 逐字段置未知，行不变量全成立
        val variants = listOf(
            full.copy(cpu = full.cpu.copy(coreCount = FieldReading.unknown(note = "不可读"))),
            full.copy(cpu = full.cpu.copy(coreCount = FieldReading.unknown(), clusterSummary = FieldReading.unknown())),
            full.copy(gpu = com.abyss.tools.core.device.identification.GpuIdentity.EMPTY),
            full.copy(androidBuild = com.abyss.tools.core.device.identification.AndroidBuildIdentity.EMPTY),
            full.copy(boot = com.abyss.tools.core.device.identification.BootEnvironment.EMPTY),
            full.copy(privilege = com.abyss.tools.core.device.identification.PrivilegeEnvironment.EMPTY),
            full.copy(identityKey = FieldReading.unknown(note = "不生成")),
        )
        for (v in variants) assertRowInvariant(v)
    }

    @Test fun confidenceLabelsCoverAllLevels() {
        assertEquals("高", DeviceIdentityTexts.confidenceLabel(com.abyss.tools.core.device.identification.Confidence.HIGH))
        assertEquals("中", DeviceIdentityTexts.confidenceLabel(com.abyss.tools.core.device.identification.Confidence.MEDIUM))
        assertEquals("低", DeviceIdentityTexts.confidenceLabel(com.abyss.tools.core.device.identification.Confidence.LOW))
        assertEquals("无", DeviceIdentityTexts.confidenceLabel(com.abyss.tools.core.device.identification.Confidence.NONE))
    }

    @Test fun unknownIdentityRendersUnknownEverywhere_legacyChecks() {
        val rows = DeviceIdentityTexts.rows(DeviceIdentity.EMPTY)
        assertEquals("未知", DeviceIdentityTexts.sourceLabel(EvidenceSource.UNKNOWN))
        assertEquals("实测", DeviceIdentityTexts.sourceLabel(EvidenceSource.MEASURED))
        assertEquals("声明", DeviceIdentityTexts.sourceLabel(EvidenceSource.DECLARED))
        assertEquals("推断", DeviceIdentityTexts.sourceLabel(EvidenceSource.INFERRED))
    }

    @Test fun emulatorClueIsShownAsInferred() {
        val id = DeviceIdentifier.identify(
            DeviceReadings(
                build = com.abyss.tools.core.device.identification.BuildReadings(
                    manufacturer = "Google", model = "sdk_gphone64_x86_64", device = "emu64xa", hardware = "ranchu",
                    abis = listOf("x86_64"), apiLevel = 34,
                ),
                getprop = ReadResult.Ok("[ro.kernel.qemu]: [1]\n"),
            ),
        )
        val row = DeviceIdentityTexts.rows(id).first { it.label == "模拟器线索" }
        assertEquals("发现线索", row.value)
        assertEquals(EvidenceSource.INFERRED, row.source)
    }
}
