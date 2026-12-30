package com.abyss.tools.core.device.identification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合成夹具（按公开 cpuinfo 格式构造，**非真机采集**）：ARM 1+3+4 / ARM 4+4 / x86_64 / 坏输入。
 * 覆盖 FR-013 CPU 识别 + 部件号映射 + Shell 身份解析 + 启动环境属性解析。
 */
class CpuinfoParserTest {

    private fun armBlock(index: Int, impl: String, part: String) = """
        processor	: $index
        BogoMIPS	: 38.40
        Features	: 0x0, 0x0, 0x0, 0x0
        CPU implementer	: $impl
        CPU architecture: 8
        CPU variant	: 0x0
        CPU part	: $part
        CPU revision	: 0
    """.trimIndent()

    @Test fun parsesArmOnePlusThreePlusFourLayout() {
        val raw = buildString {
            append(armBlock(0, "0x41", "0xd44")).append("\n\n")
            for (i in 1..3) append(armBlock(i, "0x41", "0xd41")).append("\n\n")
            for (i in 4..7) append(armBlock(i, "0x41", "0xd05")).append("\n\n")
            append("Hardware\t: Qualcomm Technologies, Inc SM8880\n")
        }
        val r = CpuinfoParser.parse(raw)
        assertNotNull(r)
        r!!
        assertEquals(8, r.coreCount)
        assertEquals("0x41", r.implementer)
        assertNull(r.vendorId)
        // 簇按首次出现顺序，计数 1 / 3 / 4
        assertEquals(listOf(1, 3, 4), r.parts.map { it.count })
        assertEquals(listOf("0xd44", "0xd41", "0xd05"), r.parts.map { it.partCode })
        assertEquals("Qualcomm Technologies, Inc SM8880", r.description)
        assertEquals("8", r.architectureHint)
        assertEquals("1× Cortex-X1 + 3× Cortex-A78 + 4× Cortex-A55", CpuCoreNames.describe(r.parts))
    }

    @Test fun parsesArmFourPlusFourWithQualcommImplementer() {
        val raw = (0..3).joinToString("\n") { armBlock(it, "0x51", "0x804") } + "\n" +
            (4..7).joinToString("\n") { armBlock(it, "0x51", "0x805") }
        val r = CpuinfoParser.parse(raw)!!
        assertEquals(8, r.coreCount)
        assertEquals("0x51", r.implementer)
        assertEquals("4× Kryo Gold（Cortex-A76 系） + 4× Kryo Silver（Cortex-A55 系）", CpuCoreNames.describe(r.parts))
        assertEquals("Qualcomm", CpuCoreNames.implementerName("0x51"))
    }

    @Test fun parsesX86Layout() {
        val raw = """
            processor	: 0
            vendor_id	: GenuineIntel
            cpu family	: 6
            model		: 85
            model name	: Intel(R) Xeon(R) Platinum 8171M CPU @ 2.60GHz
            flags		: fpu vme
            processor	: 1
            vendor_id	: GenuineIntel
            cpu family	: 6
            model name	: Intel(R) Xeon(R) Platinum 8171M CPU @ 2.60GHz
        """.trimIndent()
        val r = CpuinfoParser.parse(raw)!!
        assertEquals(2, r.coreCount)
        assertEquals("GenuineIntel", r.vendorId)
        assertNull(r.implementer)
        assertEquals(listOf(2), r.parts.map { it.count })
        assertNull(r.parts.first().partCode)
        assertTrue(r.description!!.startsWith("Intel(R) Xeon"))
    }

    @Test fun armPartMapFollowsLinuxCputype() {
        assertEquals("Cortex-A76AE", CpuCoreNames.name("0x41", "0xd0e"))
        assertEquals("Neoverse-V1", CpuCoreNames.name("0x41", "0xd40"))
        assertEquals("Neoverse-E1", CpuCoreNames.name("0x41", "0xd4a"))
        assertEquals("Cortex-X1", CpuCoreNames.name("0x41", "0xd44"))
    }

    @Test fun unknownPartCodeIsKeptAsHexNotGuessed() {
        assertNull(CpuCoreNames.name("0x41", "0xfaf"))
        assertEquals("2× 0xfaf", CpuCoreNames.describe(listOf(CpuPart("0x41", "0xfaf", 2))))
    }

    @Test fun normalizesHex() {
        assertEquals("0x41", CpuinfoParser.normalizeHex("0x041"))
        assertEquals("0xd05", CpuinfoParser.normalizeHex("0xD05"))
        assertEquals("abc", CpuinfoParser.normalizeHex(" abc "))
        assertNull(CpuinfoParser.normalizeHex(""))
    }

    @Test fun garbageAndEmptyInputsYieldNull() {
        assertNull(CpuinfoParser.parse(""))
        assertNull(CpuinfoParser.parse("not cpuinfo at all\nrandom text"))
        assertNull(CpuinfoParser.parse("Hardware\t: whatever\n"))
    }

    @Test fun shellIdParsing() {
        val id = ShellIdParser.parse("uid=2000(shell) gid=2000(shell) groups=2000(shell),1004(input),1009(log) context=u:r:shell:s0")
        assertNotNull(id)
        id!!
        assertEquals(2000, id.uid)
        assertEquals("shell", id.name)
        assertEquals("u:r:shell:s0", id.selinuxContext)
        assertEquals("uid=2000(shell) u:r:shell:s0", id.summary)
        assertNull(ShellIdParser.parse("garbage"))
        val root = ShellIdParser.parse("uid=0(root) gid=0(root) context=u:r:magisk:s0")!!
        assertEquals(0, root.uid)
        assertEquals("root", root.name)
    }

    @Test fun bootStateParsers() {
        assertEquals(VerifiedBootState.GREEN, BootStateParser.verifiedBootState(" green "))
        assertEquals(VerifiedBootState.ORANGE, BootStateParser.verifiedBootState("orange"))
        assertEquals(VerifiedBootState.UNKNOWN, BootStateParser.verifiedBootState("purple"))
        assertEquals(VerifiedBootState.UNKNOWN, BootStateParser.verifiedBootState(null))
        assertEquals(true, BootStateParser.flag01("1"))
        assertEquals(false, BootStateParser.flag01("0"))
        assertNull(BootStateParser.flag01("yes"))
        assertEquals(BuildType.USERDEBUG, BootStateParser.buildType("userdebug"))
        assertNull(BootStateParser.buildType("custom"))
        assertEquals(BuildTags.RELEASE_KEYS, BootStateParser.buildTags("release-keys"))
        assertEquals(BuildTags.TEST_KEYS, BootStateParser.buildTags("test-keys"))
        assertEquals(BuildTags.OTHER, BootStateParser.buildTags("dev-keys"))
        assertNull(BootStateParser.buildTags(""))
    }
}
