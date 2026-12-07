package com.abyss.tools.core.common.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-BG-008 FR-007 / AC-005 · 统一识别层四态矩阵单测（≥30 组）。
 *
 * 覆盖：9 类媒体魔数 × 名称 / 声明 MIME 交叉、ZIP+scene、ZIP 无 scene、
 * 普通 zip / APK、PKGM 正常 / 坏魔数 / 坏版本 / 头不足、空文件、错后缀。
 * 口径：魔数唯一权威；扩展名与声明 MIME 仅展示线索（永不单独放行）。
 */
class MpkgRecognizerTest {

    // ── 夹具构造 ─────────────────────────────────────────────────────

    private fun ascii(s: String): ByteArray = s.toByteArray(Charsets.US_ASCII)

    private fun u32(v: Long): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte(),
    )

    /** 真实样本头（`3422426571.mpkg`）：magicLen 8 / PKGM / 0019 / 63 条目。 */
    private val realPkgmHead = u32(8) + ascii("PKGM") + ascii("0019") + u32(63)

    private fun pkgmHead(
        magicLen: Long = 8,
        version: String = "0019",
        entryCount: Long = 63,
        magic: String = "PKGM",
        probe: Int = 32,
    ): ByteArray {
        val head = ByteArray(probe)
        u32(magicLen).copyInto(head, 0)
        ascii(magic).copyInto(head, 4)
        // 版本域只写探读窗口可容纳的部分（窗口外即 needsFullDecode 语义）。
        val verFit = minOf(version.length, (head.size - 8).coerceAtLeast(0))
        if (verFit > 0) ascii(version).copyInto(head, 8, 0, verFit)
        if (4 + magicLen + 4 <= probe) u32(entryCount).copyInto(head, (4 + magicLen).toInt())
        return head
    }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    private val png = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val webpStatic = ascii("RIFF") + ByteArray(4) + ascii("WEBPVP8 ")
    private val webpAnimated = ascii("RIFF") + ByteArray(4) + ascii("WEBPVP8X") +
        ByteArray(8) + byteArrayOf(0x02)

    /** ISO-BMFF（????ftyp + brand）。 */
    private fun ftyp(brand: String): ByteArray = u32(32) + ascii("ftyp") + ascii(brand)

    private val zipHead = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
    private val zipEocd = byteArrayOf(0x50, 0x4B, 0x05, 0x06, 0x00, 0x00)

    private fun recognize(
        head: ByteArray,
        name: String? = null,
        mime: String? = null,
        zipHasScene: Boolean = false,
    ) = MpkgRecognizer.recognize(head, name, mime, zipHasScene)

    // ── A · 媒体魔数矩阵（魔数权威，MIME / 名称不参与放行）───────────

    @Test
    fun `1 JPEG 命中 MEDIA`() {
        val r = recognize(jpeg)
        assertEquals(MpkgKind.MEDIA, r.kind)
        assertEquals("image/jpeg", r.mime)
    }

    @Test
    fun `2 PNG 命中 MEDIA`() {
        assertEquals(MpkgKind.MEDIA, recognize(png).kind)
    }

    @Test
    fun `3 GIF89a 命中 MEDIA`() {
        val r = recognize(ascii("GIF89a"))
        assertEquals(MpkgKind.MEDIA, r.kind)
        assertEquals("image/gif", r.mime)
    }

    @Test
    fun `4 GIF87a 命中 MEDIA`() {
        assertEquals(MpkgKind.MEDIA, recognize(ascii("GIF87a")).kind)
    }

    @Test
    fun `5 静态 WEBP 命中 MEDIA`() {
        val r = recognize(webpStatic)
        assertEquals(MpkgKind.MEDIA, r.kind)
        assertEquals("image/webp", r.mime)
    }

    @Test
    fun `6 动图 WEBP 命中 MEDIA`() {
        assertEquals(MpkgKind.MEDIA, recognize(webpAnimated).kind)
    }

    @Test
    fun `7 HEIF heic brand 命中 MEDIA`() {
        val r = recognize(ftyp("heic"))
        assertEquals(MpkgKind.MEDIA, r.kind)
        assertEquals("image/heif", r.mime)
    }

    @Test
    fun `8 MP4 isom brand 命中 MEDIA`() {
        val r = recognize(ftyp("isom"))
        assertEquals(MpkgKind.MEDIA, r.kind)
        assertEquals("video/mp4", r.mime)
    }

    @Test
    fun `9 WEBM EBML 命中 MEDIA`() {
        val r = recognize(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()))
        assertEquals(MpkgKind.MEDIA, r.kind)
        assertEquals("video/webm", r.mime)
    }

    @Test
    fun `10 媒体头配 mpkg 扩展名仍判 MEDIA（魔数权威）`() {
        val r = recognize(jpeg, name = "wallpaper.mpkg")
        assertEquals(MpkgKind.MEDIA, r.kind)
    }

    @Test
    fun `11 媒体头配 octet-stream 声明仍判 MEDIA（MIME 不参与放行）`() {
        val r = recognize(png, mime = "application/octet-stream")
        assertEquals(MpkgKind.MEDIA, r.kind)
    }

    @Test
    fun `12 媒体头配 vnd apple installer 声明仍判 MEDIA`() {
        val r = recognize(png, mime = "application/vnd.apple.installer+xml")
        assertEquals(MpkgKind.MEDIA, r.kind)
    }

    @Test
    fun `13 MOV qt brand 不在视频白名单按声明拒`() {
        val r = recognize(ftyp("qt  "), name = "clip.mov")
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `14 魔数未命中时媒体扩展名二次候选仍判 MEDIA`() {
        val r = recognize(ByteArray(32), name = "photo.png")
        assertEquals(MpkgKind.MEDIA, r.kind)
    }

    // ── B · ZIP 形态矩阵 ─────────────────────────────────────────────

    @Test
    fun `15 ZIP 加唯一 scene 判 ZIP_SCENE`() {
        val r = recognize(zipHead, zipHasScene = true)
        assertEquals(MpkgKind.ZIP_SCENE, r.kind)
        assertEquals(MpkgRecognizer.LABEL_ZIP_SCENE, r.containerLabel)
    }

    @Test
    fun `16 ZIP 无 scene 按压缩包拒（人话透传）`() {
        val r = recognize(zipHead, zipHasScene = false)
        assertEquals(MpkgKind.REJECTED, r.kind)
        assertEquals(BackgroundFileSignature.REASON_PLAIN_ZIP, r.reason)
    }

    @Test
    fun `17 ZIP 无 scene 配 mpkg 扩展名仍按压缩包拒`() {
        val r = recognize(zipHead, name = "pkg.mpkg", zipHasScene = false)
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `18 APK 即 ZIP 本地头无 scene 拒`() {
        val r = recognize(zipHead, name = "app.apk")
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `19 ZIP EOCD 空包标记即使有 scene 也拒（须本地头）`() {
        val r = recognize(zipEocd, zipHasScene = true)
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `20 ZIP 加 scene 配声明 zip 仍判 ZIP_SCENE`() {
        val r = recognize(zipHead, mime = "application/zip", zipHasScene = true)
        assertEquals(MpkgKind.ZIP_SCENE, r.kind)
    }

    // ── C · PKGM 真实容器矩阵 ────────────────────────────────────────

    @Test
    fun `21 真实样本头判 PKGM 带版本徽标`() {
        val r = recognize(realPkgmHead)
        assertEquals(MpkgKind.PKGM, r.kind)
        assertEquals("PKGM0019", r.containerLabel)
        assertFalse(r.needsFullDecode)
    }

    @Test
    fun `22 PKGM 配 vnd apple installer 声明仍判 PKGM（MIME 仅记录）`() {
        val r = recognize(realPkgmHead, mime = "application/vnd.apple.installer+xml")
        assertEquals(MpkgKind.PKGM, r.kind)
    }

    @Test
    fun `23 PKGM 配 octet-stream 声明仍判 PKGM`() {
        val r = recognize(realPkgmHead, mime = "application/octet-stream")
        assertEquals(MpkgKind.PKGM, r.kind)
    }

    @Test
    fun `24 PKGM 配 zip 扩展名仍判 PKGM（魔数权威）`() {
        val r = recognize(realPkgmHead, name = "3422426571.zip")
        assertEquals(MpkgKind.PKGM, r.kind)
    }

    @Test
    fun `25 PKGM 配无扩展名仍判 PKGM`() {
        val r = recognize(realPkgmHead, name = "document:42")
        assertEquals(MpkgKind.PKGM, r.kind)
    }

    @Test
    fun `26 坏魔数 XKGM 拒绝（不误入 ZIP 解包链）`() {
        val r = recognize(pkgmHead(magic = "XKGM"))
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `27 坏版本 001A 拒绝`() {
        val r = recognize(pkgmHead(version = "001A"))
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `28 magicLen 7 拒绝`() {
        assertEquals(MpkgKind.REJECTED, recognize(pkgmHead(magicLen = 7)).kind)
    }

    @Test
    fun `29 magicLen 65 拒绝`() {
        assertEquals(MpkgKind.REJECTED, recognize(pkgmHead(magicLen = 65)).kind)
    }

    @Test
    fun `30 头截断 8 字节命中 PKGM 但待校验`() {
        val r = recognize(pkgmHead(probe = 8))
        assertEquals(MpkgKind.PKGM, r.kind)
        assertEquals("PKGM", r.containerLabel)
        assertTrue(r.needsFullDecode)
    }

    @Test
    fun `31 头 12 字节版本可读待校验`() {
        val r = recognize(pkgmHead(probe = 12))
        assertEquals(MpkgKind.PKGM, r.kind)
        assertEquals("PKGM0019", r.containerLabel)
        assertTrue(r.needsFullDecode)
    }

    @Test
    fun `32 magicLen 12 长版本合法命中`() {
        val r = recognize(pkgmHead(magicLen = 12, version = "00190019"))
        assertEquals(MpkgKind.PKGM, r.kind)
        assertEquals("PKGM00190019", r.containerLabel)
    }

    // ── D · 拒绝族与边界 ─────────────────────────────────────────────

    @Test
    fun `33 空文件判 REJECTED 认不出`() {
        val r = recognize(ByteArray(0))
        assertEquals(MpkgKind.REJECTED, r.kind)
        assertEquals(BackgroundFileSignature.REASON_UNKNOWN, r.reason)
    }

    @Test
    fun `34 文本内容配 mpkg 扩展名拒绝（扩展名不救魔数）`() {
        val r = recognize(ascii("hello world, not a package"), name = "fake.mpkg")
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `35 文本内容配 txt 扩展名拒绝`() {
        val r = recognize(ascii("plain text"), name = "note.txt")
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `36 头 4 字节拒绝（不猜）`() {
        val r = recognize(realPkgmHead.copyOf(4))
        assertEquals(MpkgKind.REJECTED, r.kind)
    }

    @Test
    fun `37 真实容器引导文案口径（FR-009）`() {
        assertNotNull(MpkgRecognizer.REASON_REAL_CONTAINER)
        assertTrue(MpkgRecognizer.REASON_REAL_CONTAINER.length <= 18)
        assertNull(recognize(realPkgmHead).reason)
    }
}
