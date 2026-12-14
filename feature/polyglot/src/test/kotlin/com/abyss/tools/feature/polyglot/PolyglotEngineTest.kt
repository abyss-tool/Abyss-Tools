package com.abyss.tools.feature.polyglot

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * FEAT-047 · Polyglot 内核 JVM 单测。
 *
 * 覆盖：流式拼接 + 偏移修正 + 双轨检测 / EOCD 倒扫与注释 / ZIP64 拒绝 /
 * RIFF ckSize 保持不变 / 附加容器结构要求 / 宿主前置条件。
 */
class PolyglotEngineTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `PNG 加 ZIP 拼接后偏移修正且 ZipFile 可读`() {
        val host = writeFile("host.png", pngBytes())
        val attachment = writeFile("attach.zip", zipBytes(mapOf("a.txt" to "hello".toByteArray())))
        val output = writeFile("poly.png", ByteArray(0))

        PolyglotEngine.validateInputs(HostFormat.PNG, host, AttachmentFormat.ZIP, attachment)
        val hostLen = PolyglotEngine.concatenate(host, attachment, output)
        assertEquals(host.length(), hostLen)

        val patch = PolyglotEngine.patchOffsets(output, hostLen)
        assertEquals(hostLen, patch.prefix)
        assertEquals(1, patch.entryCount)

        val detection = PolyglotEngine.detect(output, HostFormat.PNG, hostLen)
        assertTrue(detection.hostTrack.contains("IEND"))
        assertTrue(detection.zipTrack.contains("1"))

        ZipFile(output).use { zip ->
            val entry = zip.getEntry("a.txt")
            assertNotNull(entry)
            assertEquals("hello", zip.getInputStream(entry).bufferedReader().readText())
        }
    }

    @Test
    fun `未修正偏移的产物会被检测拒绝`() {
        val host = writeFile("host.png", pngBytes())
        val attachment = writeFile("attach.zip", zipBytes(mapOf("a.txt" to "hello".toByteArray())))
        val output = writeFile("poly.png", ByteArray(0))
        val hostLen = PolyglotEngine.concatenate(host, attachment, output)

        try {
            PolyglotEngine.detect(output, HostFormat.PNG, hostLen)
            fail("未修正偏移的产物不应通过检测")
        } catch (failure: PolyglotException) {
            // 宿主比 ZIP 中央目录更短时，重叠检查放行，由本地头签名校验兜底拒绝
            assertTrue(
                failure.message!!.contains("重叠") ||
                    failure.message!!.contains("本地文件头"),
            )
        }
    }

    @Test
    fun `含注释 ZIP 可定位 EOCD`() {
        val attachment = writeFile(
            "comment.zip",
            zipBytes(mapOf("a.txt" to byteArrayOf(1)), comment = "hello"),
        )

        RandomAccessFile(attachment, "r").use { raf ->
            val directory = ZipStructure.parse(raf)
            assertEquals(5, directory.commentLength)
            assertEquals(1, directory.totalEntries)
            assertEquals("a.txt", directory.entries.single().name)
        }
    }

    @Test
    fun `ZIP64 占位字段被拒绝`() {
        val bytes = zipBytes(mapOf("a.txt" to byteArrayOf(1)))
        val eocd = findEocd(bytes)
        putU32(bytes, eocd + 16, 0xFFFFFFFFL)
        val file = writeFile("zip64.zip", bytes)

        try {
            RandomAccessFile(file, "r").use { ZipStructure.parse(it) }
            fail("ZIP64 占位字段必须被拒绝")
        } catch (failure: PolyglotException) {
            assertTrue(failure.message!!.contains("超大"))
        }
    }

    @Test
    fun `ZIP64 locator 被拒绝`() {
        val bytes = zipBytes(mapOf("a.txt" to byteArrayOf(1)))
        val eocd = findEocd(bytes)
        putU32(bytes, eocd - 20, 0x07064b50L)
        val file = writeFile("zip64-locator.zip", bytes)

        try {
            RandomAccessFile(file, "r").use { ZipStructure.parse(it) }
            fail("ZIP64 locator 必须被拒绝")
        } catch (failure: PolyglotException) {
            assertTrue(failure.message!!.contains("超大"))
        }
    }

    @Test
    fun `RIFF 宿主 ckSize 保持不变`() {
        val hostBytes = wavBytes()
        val host = writeFile("host.wav", hostBytes)
        val attachment = writeFile("attach.zip", zipBytes(mapOf("a.txt" to byteArrayOf(1))))
        val output = writeFile("poly.wav", ByteArray(0))

        PolyglotEngine.validateInputs(HostFormat.WAV, host, AttachmentFormat.ZIP, attachment)
        val hostLen = PolyglotEngine.concatenate(host, attachment, output)
        PolyglotEngine.patchOffsets(output, hostLen)

        RandomAccessFile(output, "r").use { raf ->
            val head = ByteArray(12)
            raf.seek(0)
            raf.readFully(head)
            assertTrue(hostBytes.copyOfRange(4, 8).contentEquals(head.copyOfRange(4, 8)))
        }
        PolyglotEngine.detect(output, HostFormat.WAV, hostLen)
    }

    @Test
    fun `JAR 缺少 manifest 被拒绝`() {
        val host = writeFile("host.png", pngBytes())
        val attachment = writeFile("plain.zip", zipBytes(mapOf("a.txt" to byteArrayOf(1))))

        try {
            PolyglotEngine.validateInputs(HostFormat.PNG, host, AttachmentFormat.JAR, attachment)
            fail("JAR 缺少 manifest 必须被拒绝")
        } catch (failure: PolyglotException) {
            assertTrue(failure.message!!.contains("MANIFEST"))
        }
    }

    @Test
    fun `APK 需要 manifest 与 dex`() {
        val host = writeFile("host.png", pngBytes())
        val apk = writeFile(
            "app.apk",
            zipBytes(
                mapOf(
                    "AndroidManifest.xml" to byteArrayOf(1),
                    "classes.dex" to byteArrayOf(2),
                ),
            ),
        )
        PolyglotEngine.validateInputs(HostFormat.PNG, host, AttachmentFormat.APK, apk)

        val noDex = writeFile(
            "no-dex.apk",
            zipBytes(mapOf("AndroidManifest.xml" to byteArrayOf(1))),
        )
        try {
            PolyglotEngine.validateInputs(HostFormat.PNG, host, AttachmentFormat.APK, noDex)
            fail("APK 缺少 classes.dex 必须被拒绝")
        } catch (failure: PolyglotException) {
            assertTrue(failure.message!!.contains("classes.dex"))
        }
    }

    @Test
    fun `缺少 IEND 的 PNG 被拒绝`() {
        val bytes = pngBytes()
        val broken = bytes.copyOfRange(0, bytes.size - 12)
        val host = writeFile("broken.png", broken)
        val attachment = writeFile("attach.zip", zipBytes(mapOf("a.txt" to byteArrayOf(1))))

        try {
            PolyglotEngine.validateInputs(HostFormat.PNG, host, AttachmentFormat.ZIP, attachment)
            fail("缺少 IEND 必须被拒绝")
        } catch (failure: PolyglotException) {
            assertTrue(failure.message!!.contains("IEND"))
        }
    }

    @Test
    fun `BMP 与 WebP 宿主结构校验通过`() {
        val attachment = writeFile("attach.zip", zipBytes(mapOf("a.txt" to byteArrayOf(1))))

        PolyglotEngine.validateInputs(
            HostFormat.BMP,
            writeFile("host.bmp", bmpBytes()),
            AttachmentFormat.ZIP,
            attachment,
        )
        PolyglotEngine.validateInputs(
            HostFormat.WEBP,
            writeFile("host.webp", webpBytes()),
            AttachmentFormat.ZIP,
            attachment,
        )
    }

    @Test
    fun `GIF trailer 与 JPEG EOI 校验`() {
        val attachment = writeFile("attach.zip", zipBytes(mapOf("a.txt" to byteArrayOf(1))))

        PolyglotEngine.validateInputs(
            HostFormat.GIF,
            writeFile("host.gif", gifBytes()),
            AttachmentFormat.ZIP,
            attachment,
        )
        PolyglotEngine.validateInputs(
            HostFormat.JPEG,
            writeFile("host.jpg", jpegBytes()),
            AttachmentFormat.ZIP,
            attachment,
        )
    }

    @Test
    fun `PDF 结束标记校验`() {
        val attachment = writeFile("attach.zip", zipBytes(mapOf("a.txt" to byteArrayOf(1))))
        PolyglotEngine.validateInputs(
            HostFormat.PDF,
            writeFile("host.pdf", pdfBytes()),
            AttachmentFormat.ZIP,
            attachment,
        )
    }

    // ── 夹具 ──────────────────────────────────────────────────────────────

    private fun writeFile(name: String, bytes: ByteArray): File =
        File(temp.root, name).apply { writeBytes(bytes) }

    private fun pngBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(byteArrayOf(0, 0, 0, 13))
        out.write("IHDR".toByteArray())
        out.write(ByteArray(13))
        out.write(ByteArray(4))
        out.write(byteArrayOf(0, 0, 0, 0))
        out.write("IDAT".toByteArray())
        out.write(ByteArray(4))
        out.write(byteArrayOf(0, 0, 0, 0))
        out.write("IEND".toByteArray())
        out.write(ByteArray(4))
        return out.toByteArray()
    }

    private fun jpegBytes(): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16, 0x4A, 0x46, 0x49, 0x46, 0))
        write(ByteArray(64))
        write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
    }.toByteArray()

    private fun gifBytes(): ByteArray = ByteArrayOutputStream().apply {
        write("GIF89a".toByteArray())
        write(ByteArray(32))
        write(byteArrayOf(0x3B))
    }.toByteArray()

    private fun pdfBytes(): ByteArray =
        "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".toByteArray()

    private fun bmpBytes(): ByteArray {
        val total = 70
        return ByteArrayOutputStream().apply {
            write("BM".toByteArray())
            write(le32(total.toLong()))
            write(ByteArray(total - 6))
        }.toByteArray()
    }

    private fun webpBytes(): ByteArray {
        val payloadSize = 100
        val total = 12 + payloadSize
        return ByteArrayOutputStream().apply {
            write("RIFF".toByteArray())
            write(le32((total - 8).toLong()))
            write("WEBP".toByteArray())
            write("VP8 ".toByteArray())
            write(le32((payloadSize - 8).toLong()))
            write(ByteArray(payloadSize - 8))
        }.toByteArray()
    }

    private fun wavBytes(): ByteArray {
        val payloadSize = 100
        val total = 12 + 24 + 8 + payloadSize
        return ByteArrayOutputStream().apply {
            write("RIFF".toByteArray())
            write(le32((total - 8).toLong()))
            write("WAVE".toByteArray())
            write("fmt ".toByteArray())
            write(le32(16))
            write(ByteArray(16))
            write("data".toByteArray())
            write(le32(payloadSize.toLong()))
            write(ByteArray(payloadSize))
        }.toByteArray()
    }

    private fun zipBytes(entries: Map<String, ByteArray>, comment: String = ""): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            if (comment.isNotEmpty()) zip.setComment(comment)
            entries.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun findEocd(bytes: ByteArray): Int {
        var index = bytes.size - 22
        while (index >= 0) {
            if (u32(bytes, index) == SIG_EOCD) return index
            index--
        }
        throw IllegalStateException("EOCD not found")
    }

    private fun le32(value: Long): ByteArray = ByteArray(4).also { putU32(it, 0, value) }
}
