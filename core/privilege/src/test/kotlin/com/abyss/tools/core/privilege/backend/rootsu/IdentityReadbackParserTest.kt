package com.abyss.tools.core.privilege.backend.rootsu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * QA-015（P4 批次）· 身份断言解析矩阵（N-RTB-001 FR-006/007）——三段读回
 * 的不可解析面全部降级 null（fail-closed，绝不上猜身份）。
 */
class IdentityReadbackParserTest {

    // ---- uid ----

    @Test
    fun parsesRootUid() {
        assertEquals(0, IdentityReadbackParser.parseUid("uid=0(root) gid=0(root) groups=0(root)"))
    }

    @Test
    fun parsesShellUid() {
        assertEquals(2000, IdentityReadbackParser.parseUid("uid=2000(shell) gid=2000(shell)"))
    }

    @Test
    fun unparseableUidIsNull() {
        assertNull(IdentityReadbackParser.parseUid("su: permission denied"))
        assertNull(IdentityReadbackParser.parseUid(""))
        assertNull(IdentityReadbackParser.parseUid("uid=abc(def)"))
    }

    @Test
    fun uidRegexAnchoredOnWordBoundary() {
        // 不把 gid=0 / euid 误读为 uid
        assertEquals(null, IdentityReadbackParser.parseUid("gid=0 root"))
    }

    // ---- SELinux 域 ----

    @Test
    fun parsesMagiskDomain() {
        assertEquals("u:r:magisk:s0", IdentityReadbackParser.parseSelinuxDomain("u:r:magisk:s0"))
    }

    @Test
    fun parsesKernelSuDomainWithCategory() {
        assertEquals("u:r:kernelsu:s0:c123,c456", IdentityReadbackParser.parseSelinuxDomain("u:r:kernelsu:s0:c123,c456"))
    }

    @Test
    fun rejectsMalformedDomain() {
        assertNull(IdentityReadbackParser.parseSelinuxDomain("u:r:magisk"))        // 不完整
        assertNull(IdentityReadbackParser.parseSelinuxDomain("magisk"))             // 无 u:r: 前缀
        assertNull(IdentityReadbackParser.parseSelinuxDomain("uid=0(root)"))       // 非域输出
        assertNull(IdentityReadbackParser.parseSelinuxDomain("  "))                 // 空白
    }

    // ---- CapEff ----

    @Test
    fun parsesFullCapMask() {
        // 全 1 掩码（0xffffffffffffffff）：16 个已知位全部读回
        val caps = IdentityReadbackParser.parseCapEff(
            "CapInh:\t0000000000000000\nCapEff:\tffffffffffffffff\nCapBnd:\t0000000000000000",
            IdentityReadbackParser.KNOWN_CAPS.keys,
        )
        assertEquals(IdentityReadbackParser.KNOWN_CAPS.keys, caps)
    }

    @Test
    fun parsesEmptyCapMask() {
        val caps = IdentityReadbackParser.parseCapEff(
            "CapEff:\t0000000000000000",
            IdentityReadbackParser.KNOWN_CAPS.keys,
        )
        assertEquals(emptySet<String>(), caps)
    }

    @Test
    fun parsesPartialMaskSelectively() {
        // CAP_SETUID(7) + CAP_SYS_ADMIN(21)：0x00200080
        val caps = IdentityReadbackParser.parseCapEff(
            "CapEff:\t0000000000200080",
            IdentityReadbackParser.KNOWN_CAPS.keys,
        )
        assertEquals(setOf("CAP_SETUID", "CAP_SYS_ADMIN"), caps)
    }

    @Test
    fun unparseableCapEffIsNull() {
        assertNull(IdentityReadbackParser.parseCapEff("CapEff:\tzzzz", IdentityReadbackParser.KNOWN_CAPS.keys))
        assertNull(IdentityReadbackParser.parseCapEff("no cap line", IdentityReadbackParser.KNOWN_CAPS.keys))
        assertNull(IdentityReadbackParser.parseCapEff("", IdentityReadbackParser.KNOWN_CAPS.keys))
    }
}
