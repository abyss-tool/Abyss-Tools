package com.abyss.tools.core.common.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-BG-008 FR-006 · PKGM 头快速分类单测。
 *
 * 真实样本头（`3422426571.mpkg`，附录 A）：
 * `08 00 00 00 50 4B 47 4D 30 30 31 39 3F 00 00 00`
 * = magicLen 8 / PKGM / 0019 / entryCount 63。
 */
class MpkgSignatureTest {

    /** 真实样本前 32 字节（逐字节镜像）。 */
    private val realHead = byteArrayOf(
        0x08, 0x00, 0x00, 0x00, 0x50, 0x4B, 0x47, 0x4D,
        0x30, 0x30, 0x31, 0x39, 0x3F, 0x00, 0x00, 0x00,
        0x18, 0x00, 0x00, 0x00, 0x65, 0x66, 0x66, 0x65,
        0x63, 0x74, 0x73, 0x2F, 0x62, 0x6C, 0x75, 0x72,
    )

    /** 构造 PKGM 头（magicLen / 版本 / entryCount 可变；probe 控制头长度）。 */
    private fun pkgmHead(
        magicLen: Int = 8,
        version: String = "0019",
        entryCount: Long = 63,
        probe: Int = 32,
        magic: String = "PKGM",
    ): ByteArray {
        val bytes = ByteArray(probe)
        fun putU32(at: Int, v: Long) {
            bytes[at] = (v and 0xFF).toByte()
            bytes[at + 1] = ((v shr 8) and 0xFF).toByte()
            bytes[at + 2] = ((v shr 16) and 0xFF).toByte()
            bytes[at + 3] = ((v shr 24) and 0xFF).toByte()
        }
        putU32(0, magicLen.toLong())
        magic.forEachIndexed { i, c -> bytes[4 + i] = c.code.toByte() }
        // 版本域只写探读窗口可容纳的部分（窗口外即 needsFullDecode 语义）。
        version.forEachIndexed { i, c ->
            val at = 8 + i
            if (at < bytes.size) bytes[at] = c.code.toByte()
        }
        val ecAt = 4 + magicLen
        if (ecAt + 4 <= probe) putU32(ecAt, entryCount)
        return bytes
    }

    @Test
    fun `真实样本头命中 PKGM 且全字段可提取`() {
        assertTrue(MpkgSignature.isPkgmHead(realHead))
        assertEquals("0019", MpkgSignature.pkgmVersion(realHead))
        assertEquals(63, MpkgSignature.pkgmEntryCount(realHead))
        assertFalse(MpkgSignature.needsFullDecode(realHead))
    }

    @Test
    fun `magicLen 下界 8 命中`() {
        val head = pkgmHead(magicLen = 8)
        assertTrue(MpkgSignature.isPkgmHead(head))
        assertFalse(MpkgSignature.needsFullDecode(head))
    }

    @Test
    fun `magicLen 7 拒绝`() {
        assertFalse(MpkgSignature.isPkgmHead(pkgmHead(magicLen = 7)))
    }

    @Test
    fun `magicLen 65 拒绝`() {
        assertFalse(MpkgSignature.isPkgmHead(pkgmHead(magicLen = 65)))
    }

    @Test
    fun `magicLen 24 且 probe 32 时 entryCount 可读`() {
        val head = pkgmHead(
            magicLen = 24,
            version = "0019".padEnd(20, '0'),
            entryCount = 100,
        )
        assertTrue(MpkgSignature.isPkgmHead(head))
        assertEquals(20, MpkgSignature.pkgmVersion(head)?.length)
        assertEquals(100, MpkgSignature.pkgmEntryCount(head))
        assertFalse(MpkgSignature.needsFullDecode(head))
    }

    @Test
    fun `magicLen 28 且 probe 32 时 entryCount 域越界待校验`() {
        val head = pkgmHead(
            magicLen = 28,
            version = "0019".padEnd(24, '0'),
        )
        assertTrue(MpkgSignature.isPkgmHead(head))
        assertEquals(24, MpkgSignature.pkgmVersion(head)?.length)
        assertNull(MpkgSignature.pkgmEntryCount(head))
        assertTrue(MpkgSignature.needsFullDecode(head))
    }

    @Test
    fun `magicLen 64 且 probe 32 时版本域不完整仍命中但待校验`() {
        val head = pkgmHead(magicLen = 64, version = "0".repeat(24))
        assertTrue(MpkgSignature.isPkgmHead(head))
        assertNull(MpkgSignature.pkgmVersion(head))
        assertNull(MpkgSignature.pkgmEntryCount(head))
        assertTrue(MpkgSignature.needsFullDecode(head))
    }

    @Test
    fun `版本含非数字拒绝`() {
        assertFalse(MpkgSignature.isPkgmHead(pkgmHead(version = "001A")))
    }

    @Test
    fun `魔数不符拒绝`() {
        assertFalse(MpkgSignature.isPkgmHead(pkgmHead(magic = "XKGM")))
    }

    @Test
    fun `头截断 4 字节拒绝（magicLen 域可读但魔数域不足）`() {
        assertFalse(MpkgSignature.isPkgmHead(realHead.copyOf(4)))
    }

    @Test
    fun `头截断 8 字节命中但待校验（不猜 entryCount）`() {
        val head = pkgmHead(probe = 8)
        assertTrue(MpkgSignature.isPkgmHead(head))
        assertNull(MpkgSignature.pkgmVersion(head))
        assertNull(MpkgSignature.pkgmEntryCount(head))
        assertTrue(MpkgSignature.needsFullDecode(head))
    }

    @Test
    fun `头截断 12 字节版本可读 entryCount 待校验`() {
        val head = pkgmHead(probe = 12)
        assertTrue(MpkgSignature.isPkgmHead(head))
        assertEquals("0019", MpkgSignature.pkgmVersion(head))
        assertNull(MpkgSignature.pkgmEntryCount(head))
        assertTrue(MpkgSignature.needsFullDecode(head))
    }

    @Test
    fun `头 16 字节完整覆盖 entryCount 域`() {
        val head = pkgmHead(probe = 16)
        assertEquals(63, MpkgSignature.pkgmEntryCount(head))
        assertFalse(MpkgSignature.needsFullDecode(head))
    }

    @Test
    fun `entryCount 0 返回 null（契约域外不展示）`() {
        assertNull(MpkgSignature.pkgmEntryCount(pkgmHead(entryCount = 0)))
    }

    @Test
    fun `entryCount 1 与 2048 均可读`() {
        assertEquals(1, MpkgSignature.pkgmEntryCount(pkgmHead(entryCount = 1)))
        assertEquals(2048, MpkgSignature.pkgmEntryCount(pkgmHead(entryCount = 2048)))
    }

    @Test
    fun `entryCount 2049 返回 null（防清单炸弹口径）`() {
        assertNull(MpkgSignature.pkgmEntryCount(pkgmHead(entryCount = 2049)))
    }

    @Test
    fun `空头与 ZIP 头均不误判`() {
        assertFalse(MpkgSignature.isPkgmHead(ByteArray(0)))
        assertFalse(MpkgSignature.isPkgmHead(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertFalse(MpkgSignature.needsFullDecode(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
    }
}
