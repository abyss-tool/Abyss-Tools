package com.abyss.tools.feature.archivelab

import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.nio.file.Paths
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 魔数嗅探契约：只认文件头，认不出给人话原因（fail-closed）。 */
class ArchiveFormatSnifferTest {

    private lateinit var dir: Path

    @Before
    fun setUp() {
        dir = ArchiveFixtures.tempDir()
    }

    @After
    fun tearDown() {
        dir.toFile().deleteRecursively()
    }

    private fun recognized(bytes: ByteArray): ArchiveFormat {
        val result = ArchiveFormatSniffer.sniff(bytes)
        assertTrue("应识别为已知格式，实得 $result", result is ArchiveFormatSniffer.SniffResult.Recognized)
        return (result as ArchiveFormatSniffer.SniffResult.Recognized).format
    }

    private fun unrecognized(bytes: ByteArray): String {
        val result = ArchiveFormatSniffer.sniff(bytes)
        assertTrue("应判为无法识别，实得 $result", result is ArchiveFormatSniffer.SniffResult.Unrecognized)
        return (result as ArchiveFormatSniffer.SniffResult.Unrecognized).reason
    }

    private fun tarHeader(magic: String): ByteArray =
        ByteArray(512).also { block ->
            val bytes = magic.toByteArray(Charsets.ISO_8859_1)
            System.arraycopy(bytes, 0, block, ArchiveFormatSniffer.TAR_MAGIC_OFFSET, bytes.size)
        }

    @Test
    fun `zip 三种签名都识别为 zip`() {
        val tail = ByteArray(64)
        assertEquals(ArchiveFormat.ZIP, recognized(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + tail))
        assertEquals(ArchiveFormat.ZIP, recognized(byteArrayOf(0x50, 0x4B, 0x05, 0x06) + tail))
        assertEquals(ArchiveFormat.ZIP, recognized(byteArrayOf(0x50, 0x4B, 0x07, 0x08) + tail))
    }

    @Test
    fun `7z 签名识别为 7z`() {
        val bytes = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C) + ByteArray(32)
        assertEquals(ArchiveFormat.SEVEN_Z, recognized(bytes))
    }

    @Test
    fun `ustar 在偏移 257 处即 tar（POSIX 与 GNU 两种写法）`() {
        assertEquals(ArchiveFormat.TAR, recognized(tarHeader("ustar\u000000")))
        assertEquals(ArchiveFormat.TAR, recognized(tarHeader("ustar  \u0000")))
        // 偏移不对不算：magic 挪前一个字节就不是 tar。
        val shifted = ByteArray(512)
        val magic = "ustar".toByteArray()
        System.arraycopy(magic, 0, shifted, ArchiveFormatSniffer.TAR_MAGIC_OFFSET - 1, magic.size)
        assertTrue(
            ArchiveFormatSniffer.sniff(shifted) is ArchiveFormatSniffer.SniffResult.Unrecognized,
        )
    }

    @Test
    fun `gzip 单文件与 tar dot gz 靠解出的头块区分`() {
        val single = ArchiveFixtures.gzip(dir, "single.gz", "hello".toByteArray())
        assertEquals(ArchiveFormat.GZIP, recognized(ArchiveFixtures.head(single)))

        val tarred = ArchiveFixtures.tarGz(dir, "packed.tar.gz", listOf("a.txt" to "a".toByteArray()))
        assertEquals(ArchiveFormat.TAR_GZ, recognized(ArchiveFixtures.head(tarred)))
    }

    @Test
    fun `tar dot xz 识别为 tar dot xz 而裸 xz 单文件不支持`() {
        val tarred = ArchiveFixtures.tarXz(dir, "packed.tar.xz", listOf("a.txt" to "a".toByteArray()))
        assertEquals(ArchiveFormat.TAR_XZ, recognized(ArchiveFixtures.head(tarred)))

        val raw = Paths.get(dir.toString(), "raw.xz").toFile()
        raw.writeBytes(xzBytes("just text".toByteArray()))
        val reason = unrecognized(ArchiveFixtures.head(raw))
        assertTrue("原因应说明只支持 tar.xz：$reason", reason.contains("tar.xz"))
    }

    @Test
    fun `认不出的文件头给人话原因`() {
        val reason = unrecognized("this is definitely not an archive file".toByteArray())
        assertTrue("原因应列出支持的格式：$reason", reason.contains("zip"))
        assertTrue("原因应列出支持的格式：$reason", reason.contains("gzip"))
    }

    @Test
    fun `RAR 与 zstd 的魔数单独说明不支持的原因`() {
        val rar = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00) + ByteArray(16)
        val rarReason = unrecognized(rar)
        assertTrue("应点名 RAR：$rarReason", rarReason.contains("RAR"))

        val zstd = byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte()) + ByteArray(16)
        val zstdReason = unrecognized(zstd)
        assertTrue("应点名 zstd：$zstdReason", zstdReason.contains("zstd"))
    }

    @Test
    fun `过短或截断的文件头不会被猜成任何格式`() {
        assertTrue(ArchiveFormatSniffer.sniff(ByteArray(0)) is ArchiveFormatSniffer.SniffResult.Unrecognized)
        assertTrue(ArchiveFormatSniffer.sniff("PK".toByteArray()) is ArchiveFormatSniffer.SniffResult.Unrecognized)
        // gzip 魔数齐全但流被截断：解不出头块也不能猜。
        val truncated = byteArrayOf(0x1F, 0x8B.toByte(), 0x08) + ByteArray(5)
        assertTrue(
            ArchiveFormatSniffer.sniff(truncated) is ArchiveFormatSniffer.SniffResult.Unrecognized,
        )
    }

    @Test
    fun `扩展名不参与判定（改名的 zip 仍按魔数识别）`() {
        val disguised = ArchiveFixtures.zip(
            dir,
            "actually-a-pdf.pdf",
            listOf("a.txt" to "a".toByteArray()),
        )
        assertEquals(ArchiveFormat.ZIP, recognized(ArchiveFixtures.head(disguised)))
    }

    /** 内联生成裸 xz 字节（xz 容器 + 一个块）。 */
    private fun xzBytes(payload: ByteArray): ByteArray {
        val buffer = ByteArrayOutputStream()
        org.apache.commons.compress.compressors.xz.XZCompressorOutputStream(buffer).use { it.write(payload) }
        return buffer.toByteArray()
    }
}
