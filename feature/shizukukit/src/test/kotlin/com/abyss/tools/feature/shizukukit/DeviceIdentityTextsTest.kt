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
import com.abyss.tools.core.device.identification.LocalReadings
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
                coreNames = unknown, description = unknown,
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
                verifiedBootState = FieldReading.measured(VerifiedBootState.GREEN, ReadingChannel.SHELL),
                vbmetaDeviceState = FieldReading.measured("locked", ReadingChannel.SHELL),
                verityMode = FieldReading.measured("enforcing", ReadingChannel.SHELL),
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
        assertEquals("Qualcomm Snapdragon · SM8550 · qcom", rows["SoC"]!!.value)
        assertEquals(EvidenceSource.INFERRED, rows["SoC"]!!.source)
        assertEquals("8 核 · 1× Cortex-X3 + 4× Cortex-A510", rows["CPU"]!!.value)
        assertEquals("Adreno 740 · Adreno（推断）", rows["GPU"]!!.value)
        assertEquals("user · release-keys · UKQ1.230804.001", rows["构建"]!!.value)
        assertEquals("green · locked · enforcing", rows["启动验证"]!!.value)
        assertEquals("debuggable=0 · secure=1", rows["调试属性"]!!.value)
        assertEquals("未见线索", rows["模拟器线索"]!!.value)
        assertEquals("开", rows["ADB 调试"]!!.value)
        assertEquals("关", rows["开发者选项"]!!.value)
        assertEquals("未发现 su（不代表无 root）", rows["su 线索"]!!.value)
        assertEquals(EvidenceSource.UNKNOWN, rows["su 线索"]!!.source)
        assertEquals("未发现", rows["root 管理器"]!!.value)
        assertEquals("uid=2000(shell) u:r:shell:s0", rows["Shell 身份"]!!.value)
        assertEquals("01234567…（可信度 低）", rows["识别键"]!!.value)
    }

    @Test fun unknownIdentityRendersUnknownEverywhere() {
        val rows = DeviceIdentityTexts.rows(DeviceIdentity.EMPTY)
        assertTrue(rows.isNotEmpty())
        assertEquals("未知", rows["SoC"]!!.value)
        assertEquals("未知", rows["CPU"]!!.value)
        assertEquals("未知", rows["ADB 调试"]!!.value)
        assertTrue(rows.all { it.source == EvidenceSource.UNKNOWN })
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
