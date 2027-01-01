package com.abyss.tools.feature.filemgr

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * 压缩引擎契约测试（纯 JVM）：夹具用与生产代码同一套 zip4j / commons-compress
 * 现场生成，往返才有意义；安全闸各坏形态、预算兜底、加密与诚实报错逐条钉死。
 */
class FileMgrArchiveTest {

    private lateinit var dir: Path

    private val abc = "abc".toByteArray()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("filemgr-archive-test")
    }

    @After
    fun tearDown() {
        dir.toFile().deleteRecursively()
    }

    private fun tempOutDir(name: String): File = Files.createTempDirectory("filemgr-out-$name").toFile()

    private fun file(name: String): File = dir.resolve(name).toFile()

    private fun source(entryName: String, data: ByteArray, declaredSize: Long = data.size.toLong()): FileMgrArchive.ZipSource =
        FileMgrArchive.ZipSource(entryName = entryName, sizeBytes = declaredSize, open = { ByteArrayInputStream(data) })

    // ── 夹具（真实库生成）────────────────────────────────────────────

    /** zip4j 生成的 zip；password 非空时可选 AES-256 或 ZipCrypto。 */
    private fun zip4jZip(name: String, entries: List<Pair<String, ByteArray>>, password: CharArray? = null, zipCrypto: Boolean = false): File {
        val target = file(name)
        ZipFile(target, password).use { zip ->
            entries.forEach { (entryName, data) ->
                val parameters = ZipParameters().apply {
                    compressionMethod = CompressionMethod.DEFLATE
                    fileNameInZip = entryName
                    isWriteExtendedLocalFileHeader = true
                    if (password != null) {
                        isEncryptFiles = true
                        encryptionMethod = if (zipCrypto) EncryptionMethod.ZIP_STANDARD else EncryptionMethod.AES // ZIP_STANDARD = ZipCrypto
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                zip.addStream(ByteArrayInputStream(data), parameters)
            }
        }
        return target
    }

    /** commons-compress 单条目 zip：条目名原样写入，用来构造路径穿越 / 符号链接条目。 */
    private fun rawZip(name: String, entryName: String, data: ByteArray, unixMode: Int = -1): File {
        val target = file(name)
        ZipArchiveOutputStream(target).use { zip ->
            val entry = ZipArchiveEntry(entryName)
            if (unixMode >= 0) entry.unixMode = unixMode
            zip.putArchiveEntry(entry)
            zip.write(data)
            zip.closeArchiveEntry()
        }
        return target
    }

    private fun tar(file: File, codec: String?, entries: List<Pair<String, ByteArray>>, symlink: Pair<String, String>? = null): File {
        val raw: OutputStream = file.outputStream()
        val sink: OutputStream = when (codec) {
            null -> raw
            "gz" -> GzipCompressorOutputStream(raw)
            "bz2" -> BZip2CompressorOutputStream(raw)
            "xz" -> XZCompressorOutputStream(raw)
            else -> error("unknown codec $codec")
        }
        TarArchiveOutputStream(sink).use { tar ->
            entries.forEach { (entryName, data) ->
                val entry = TarArchiveEntry(entryName)
                entry.size = data.size.toLong()
                tar.putArchiveEntry(entry)
                tar.write(data)
                tar.closeArchiveEntry()
            }
            if (symlink != null) {
                val link = TarArchiveEntry(symlink.first, TarConstants.LF_SYMLINK)
                link.linkName = symlink.second
                tar.putArchiveEntry(link)
                tar.closeArchiveEntry()
            }
        }
        return file
    }

    private fun sevenZ(name: String, entries: List<Pair<String, ByteArray>>, password: String? = null): File {
        val target = file(name)
        val out = if (password != null) SevenZOutputFile(target, password.toCharArray()) else SevenZOutputFile(target)
        out.use { archive ->
            entries.forEach { (entryName, data) ->
                val entry = SevenZArchiveEntry()
                entry.name = entryName
                entry.size = data.size.toLong()
                archive.putArchiveEntry(entry)
                archive.write(data)
                archive.closeArchiveEntry()
            }
        }
        return target
    }

    private fun assertEmpty(outDir: File) {
        assertTrue("半成品未清理：${outDir.absolutePath}", outDir.listFiles().orEmpty().isEmpty())
    }

    // ── 条目名安全闸 ─────────────────────────────────────────────────

    @Test
    fun `isSafeEntryName 拒绝各坏形态`() {
        val bad = listOf(
            "",
            "..",
            "../evil.txt",
            "a/../../evil",
            "a/../b",
            "/abs/path",
            "a\\b",
            "C:\\evil",
            "C:/evil",
            "c:evil",
            "a\u0000b",
            "a\nb",
            "a\u007fb",
        )
        for (name in bad) {
            assertFalse("应拒绝：'${name.replace("\n", "\\n")}'", FileMgrArchive.isSafeEntryName(name))
        }
    }

    @Test
    fun `isSafeEntryName 放行正常形态`() {
        val good = listOf("a.txt", "dir/sub/a.txt", "dir/", ".", "./", ".bashrc", "a..b.txt", "..a", "a..", "中文 名.txt", "D/ir")
        for (name in good) {
            assertTrue("应放行：'$name'", FileMgrArchive.isSafeEntryName(name))
        }
    }

    @Test
    fun `sniff 按扩展名识别`() {
        assertEquals(ArchiveKind.ZIP, FileMgrArchive.sniff("a.ZIP"))
        assertEquals(ArchiveKind.TAR, FileMgrArchive.sniff("a.tar"))
        assertEquals(ArchiveKind.TAR_GZ, FileMgrArchive.sniff("a.tar.gz"))
        assertEquals(ArchiveKind.TAR_GZ, FileMgrArchive.sniff("a.TGZ"))
        assertEquals(ArchiveKind.TAR_BZ2, FileMgrArchive.sniff("a.tar.bz2"))
        assertEquals(ArchiveKind.TAR_BZ2, FileMgrArchive.sniff("a.tbz2"))
        assertEquals(ArchiveKind.TAR_XZ, FileMgrArchive.sniff("a.tar.xz"))
        assertEquals(ArchiveKind.TAR_XZ, FileMgrArchive.sniff("a.txz"))
        assertEquals(ArchiveKind.SEVEN_Z, FileMgrArchive.sniff("a.7z"))
        assertEquals(null, FileMgrArchive.sniff("a.gz"))
        assertEquals(null, FileMgrArchive.sniff("a.rar"))
        assertEquals(null, FileMgrArchive.sniff("a"))
        assertEquals(null, FileMgrArchive.sniff("a.zipx"))
    }

    // ── 打包 → 解压往返 ──────────────────────────────────────────────

    @Test
    fun `createZip 后 extract 原样往返`() {
        val text = ByteArray(12_000) { (it % 251).toByte() }
        val chinese = "中文内容".toByteArray()
        val out = file("made.zip")
        val progress = ArrayList<Pair<Int, Int>>()
        val result = FileMgrArchive.createZip(
            sources = listOf(
                source("docs/a.txt", text),
                source("docs/中文 名.txt", chinese),
                source("empty.bin", ByteArray(0)),
                source("./normalized.txt", abc),
            ),
            out = out,
            onProgress = { done, total -> progress += done to total },
        )
        assertTrue(result.toString(), result.isSuccess)
        assertTrue(out.isFile && out.length() > 0)
        assertEquals(listOf(0 to 4, 1 to 4, 2 to 4, 3 to 4, 4 to 4), progress)

        val outDir = tempOutDir("roundtrip")
        val seen = ArrayList<String>()
        val report = FileMgrArchive.extract(out, ArchiveKind.ZIP, outDir, budgetBytes = 1L shl 20, onEntry = { seen += it })
        assertEquals(4, report.entries)
        assertEquals(12_000L + chinese.size + 3, report.bytes)
        assertTrue(report.skippedUnsafe.isEmpty())
        assertEquals(listOf("docs/a.txt", "docs/中文 名.txt", "empty.bin", "normalized.txt"), seen)
        assertTrue(text.contentEquals(File(outDir, "docs/a.txt").readBytes()))
        assertTrue(chinese.contentEquals(File(outDir, "docs/中文 名.txt").readBytes()))
        assertEquals(0L, File(outDir, "empty.bin").length())
        assertTrue(abc.contentEquals(File(outDir, "normalized.txt").readBytes()))
    }

    @Test
    fun `createZip 条目名不安全或重名则失败且不产出文件`() {
        val unsafe = file("unsafe.zip")
        val unsafeResult = FileMgrArchive.createZip(listOf(source("../escape.txt", abc)), unsafe)
        assertTrue(unsafeResult.isFailure)
        assertFalse("不应产出半成品", unsafe.exists())

        val duplicated = file("dup.zip")
        val duplicateResult = FileMgrArchive.createZip(listOf(source("a.txt", abc), source("./a.txt", abc)), duplicated)
        assertTrue(duplicateResult.isFailure)
        assertFalse(duplicated.exists())

        val empty = file("empty.zip")
        assertTrue(FileMgrArchive.createZip(emptyList(), empty).isFailure)
        assertFalse(empty.exists())
    }

    @Test
    fun `createZip 源体积与声明不符则失败`() {
        val out = file("shrunk.zip")
        val result = FileMgrArchive.createZip(listOf(source("a.txt", abc, declaredSize = 99)), out)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("体积变化"))
        assertFalse("残缺 zip 不应留下", out.exists())
    }

    @Test
    fun `createZip 覆盖已有产物`() {
        val out = file("over.zip").apply { writeText("not a zip") }
        assertTrue(FileMgrArchive.createZip(listOf(source("a.txt", abc)), out).isSuccess)
        val outDir = tempOutDir("overwrite")
        assertEquals(3L, FileMgrArchive.extract(out, ArchiveKind.ZIP, outDir, 1L shl 20).bytes)
    }

    // ── 解压：安全闸与预算 ───────────────────────────────────────────

    @Test
    fun `zip 内路径穿越条目被跳过并记录`() {
        val zip = rawZip("slip.zip", "../evil.txt", "evil".toByteArray())
        val outDir = tempOutDir("slip")
        val report = FileMgrArchive.extract(zip, ArchiveKind.ZIP, outDir, 1L shl 20)
        assertEquals(0, report.entries)
        assertEquals(listOf("../evil.txt"), report.skippedUnsafe)
        assertFalse("逃逸文件不得出现", File(outDir.parentFile, "evil.txt").exists())
        assertFalse(File(outDir, "evil.txt").exists())
    }

    @Test
    fun `解压超出预算即停止并清空半成品`() {
        val zip = zip4jZip("big.zip", listOf("big.bin" to ByteArray(100_000) { 7 }, "after.bin" to abc))
        val outDir = tempOutDir("budget")
        val error = assertThrows(IOException::class.java) {
            FileMgrArchive.extract(zip, ArchiveKind.ZIP, outDir, budgetBytes = 50_000)
        }
        assertTrue("消息应说明预算与清理：${error.message}", error.message.orEmpty().contains("预算"))
        assertTrue(error.message.orEmpty().contains("调用方"))
        assertEmpty(outDir)
    }

    @Test
    fun `压缩包不存在或目标目录不存在如实报错`() {
        assertThrows(IOException::class.java) { FileMgrArchive.extract(file("missing.zip"), ArchiveKind.ZIP, tempOutDir("x"), 1L) }
        assertThrows(IOException::class.java) { FileMgrArchive.extract(zip4jZip("ok.zip", listOf("a" to abc)), ArchiveKind.ZIP, file("no-such-dir"), 1L shl 20) }
        assertThrows(IllegalArgumentException::class.java) { FileMgrArchive.extract(file("x"), ArchiveKind.ZIP, tempOutDir("y"), -1) }
    }

    @Test
    fun `tar 内符号链接条目跳过并记录`() {
        val tar = tar(file("links.tar"), null, listOf("a.txt" to abc), symlink = "link" to "a.txt")
        val outDir = tempOutDir("links")
        val report = FileMgrArchive.extract(tar, ArchiveKind.TAR, outDir, 1L shl 20)
        assertEquals(1, report.entries)
        assertEquals(listOf("link"), report.skippedUnsafe)
        assertFalse("不应建出链接", File(outDir, "link").exists())
        assertTrue(abc.contentEquals(File(outDir, "a.txt").readBytes()))
    }

    @Test
    fun `zip 内符号链接条目跳过并记录`() {
        val zip = rawZip("symlink.zip", "link", "a.txt".toByteArray(), unixMode = 0xA1FF)
        val outDir = tempOutDir("symlink")
        val report = FileMgrArchive.extract(zip, ArchiveKind.ZIP, outDir, 1L shl 20)
        assertEquals(0, report.entries)
        assertEquals(listOf("link"), report.skippedUnsafe)
        assertFalse(File(outDir, "link").exists())
    }

    // ── 解压：各格式往返 ─────────────────────────────────────────────

    @Test
    fun `tar 家族四种容器原样解压`() {
        val payload = ByteArray(20_000) { (it % 7).toByte() }
        val entries = listOf("dir/a.txt" to payload, "e.bin" to ByteArray(0), "root.bin" to abc)
        val cases = listOf(
            "plain.tar" to ArchiveKind.TAR,
            "packed.tar.gz" to ArchiveKind.TAR_GZ,
            "packed.tar.bz2" to ArchiveKind.TAR_BZ2,
            "packed.tar.xz" to ArchiveKind.TAR_XZ,
        )
        for ((name, kind) in cases) {
            val archive = tar(file(name), if (kind == ArchiveKind.TAR) null else kind.label.substringAfterLast('.'), entries)
            assertEquals(kind, FileMgrArchive.sniff(name))
            val outDir = tempOutDir(kind.name)
            val report = FileMgrArchive.extract(archive, kind, outDir, 1L shl 20)
            assertEquals("$name 条目数", 3, report.entries)
            assertEquals("$name 字节数", 20_000L + 3, report.bytes)
            assertTrue("$name 内容", payload.contentEquals(File(outDir, "dir/a.txt").readBytes()))
            assertEquals("$name 空文件", 0L, File(outDir, "e.bin").length())
            assertTrue(abc.contentEquals(File(outDir, "root.bin").readBytes()))
        }
    }

    @Test
    fun `tar 带目录条目与自身条目时目录建成自身条目空操作`() {
        val target = file("dirs.tar")
        TarArchiveOutputStream(target.outputStream()).use { tar ->
            tar.putArchiveEntry(TarArchiveEntry("./"))
            tar.closeArchiveEntry()
            tar.putArchiveEntry(TarArchiveEntry("docs/"))
            tar.closeArchiveEntry()
            val entry = TarArchiveEntry("docs/a.txt")
            entry.size = 3
            tar.putArchiveEntry(entry)
            tar.write(abc)
            tar.closeArchiveEntry()
        }
        val outDir = tempOutDir("dirs")
        val report = FileMgrArchive.extract(target, ArchiveKind.TAR, outDir, 1L shl 20)
        assertEquals(2, report.entries)
        assertTrue(report.skippedUnsafe.isEmpty())
        assertTrue(File(outDir, "docs").isDirectory)
        assertTrue(abc.contentEquals(File(outDir, "docs/a.txt").readBytes()))
    }

    @Test
    fun `7z 原样解压`() {
        val payload = ByteArray(8000) { (it % 13).toByte() }
        val archive = sevenZ("pack.7z", listOf("dir/a.txt" to payload, "e.bin" to ByteArray(0)))
        val outDir = tempOutDir("7z")
        val report = FileMgrArchive.extract(archive, ArchiveKind.SEVEN_Z, outDir, 1L shl 20)
        assertEquals(2, report.entries)
        assertEquals(8000L, report.bytes)
        assertTrue(payload.contentEquals(File(outDir, "dir/a.txt").readBytes()))
    }

    @Test
    fun `加密 7z 如实拒绝并说明原因`() {
        val locked = sevenZ("locked.7z", listOf("a.txt" to abc), password = "secret")
        val outDir = tempOutDir("locked7z")
        val error = assertThrows(IOException::class.java) { FileMgrArchive.extract(locked, ArchiveKind.SEVEN_Z, outDir, 1L shl 20) }
        assertTrue("应说明加密 7z 不受支持：${error.message}", error.message.orEmpty().contains("加密"))
        assertEmpty(outDir)
    }

    @Test
    fun `加密 zip 需要密码且密码错误如实报错`() {
        for (zipCrypto in listOf(false, true)) {
            val zip = zip4jZip("secret-$zipCrypto.zip", listOf("secret.txt" to "s3cret".toByteArray()), password = "pass123".toCharArray(), zipCrypto = zipCrypto)

            val noPassword = assertThrows(IOException::class.java) {
                FileMgrArchive.extract(zip, ArchiveKind.ZIP, tempOutDir("nopwd"), 1L shl 20)
            }
            assertTrue(noPassword.message.orEmpty().contains("密码"))

            val wrong = assertThrows(IOException::class.java) {
                FileMgrArchive.extract(zip, ArchiveKind.ZIP, tempOutDir("wrong"), 1L shl 20, password = "nope".toCharArray())
            }
            assertTrue("应说明密码错误：${wrong.message}", wrong.message.orEmpty().contains("密码错误"))

            val outDir = tempOutDir("right")
            val report = FileMgrArchive.extract(zip, ArchiveKind.ZIP, outDir, 1L shl 20, password = "pass123".toCharArray())
            assertEquals(1, report.entries)
            assertEquals("s3cret", File(outDir, "secret.txt").readText())
        }
    }

    @Test
    fun `坏档如实报错且不留半成品`() {
        val broken = file("broken.zip").apply { writeBytes(byteArrayOf(0x50, 0x4b, 0x03, 0x04, 1, 2, 3)) }
        val outDir = tempOutDir("broken")
        try {
            FileMgrArchive.extract(broken, ArchiveKind.ZIP, outDir, 1L shl 20)
            fail("坏档必须报错")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().isNotEmpty())
        }
        assertEmpty(outDir)
    }
}
