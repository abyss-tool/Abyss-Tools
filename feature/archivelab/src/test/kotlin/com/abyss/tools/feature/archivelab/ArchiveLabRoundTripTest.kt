package com.abyss.tools.feature.archivelab

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 往返契约：用真实的 commons-compress / zip4j 生成压缩包，再经嗅探 → 清单 →
 * 安全闸 → 解压（或创建 → 解压）验证字节原样、失败 fail-closed、半成品清理。
 */
class ArchiveLabRoundTripTest {

    private lateinit var dir: Path

    private class RoundTrip(
        val listing: ArchiveListing,
        val summary: ExtractSummary,
        val target: File,
    )

    @Before
    fun setUp() {
        dir = ArchiveFixtures.tempDir()
    }

    @After
    fun tearDown() {
        dir.toFile().deleteRecursively()
    }

    private fun sniff(file: File): ArchiveFormat {
        val result = ArchiveFormatSniffer.sniff(ArchiveFixtures.head(file))
        assertTrue("应识别格式，实得 $result", result is ArchiveFormatSniffer.SniffResult.Recognized)
        return (result as ArchiveFormatSniffer.SniffResult.Recognized).format
    }

    private fun verdictOf(file: File, format: ArchiveFormat): Pair<ArchiveListing, ArchiveEntryGuard.GuardVerdict> {
        val listing = ArchiveInspector.list(file, format, fallbackName = "fallback.bin")
        val verdict = ArchiveEntryGuard.verify(listing.entries)
        return listing to verdict
    }

    private fun roundTrip(file: File, password: CharArray? = null, budget: ExtractBudget = ExtractBudget()): RoundTrip {
        val format = sniff(file)
        val (listing, verdict) = verdictOf(file, format)
        assertTrue("安全闸应放行：${verdict.rejection?.message}", verdict.accepted)
        val target = Files.createTempDirectory("archivelab-batch").toFile()
        val summary = ArchiveExtractor.extract(
            source = file,
            format = format,
            password = password,
            targetDir = target,
            verdict = verdict,
            fallbackName = "fallback.bin",
            budget = budget,
        )
        return RoundTrip(listing, summary, target)
    }

    private fun assertEmpty(target: File) {
        assertTrue("半成品未清理：${target.absolutePath}", !target.exists() || target.listFiles().orEmpty().isEmpty())
    }

    private fun source(entryName: String, data: ByteArray): CreateSource =
        CreateSource(entryName = entryName, size = data.size.toLong(), lastModified = 0L) { data.inputStream() }

    private fun progressNames(): MutableList<String> = mutableListOf()

    // ── 解压往返 ────────────────────────────────────────────────────────

    @Test
    fun `zip 清单列出名字与大小并原样解压`() {
        val text = ArchiveFixtures.text(5000)
        val chinese = "中文内容".toByteArray()
        val zip = ArchiveFixtures.zip(
            dir,
            "plain.zip",
            listOf(
                "docs/a.txt" to text,
                "docs/中文 名.txt" to chinese,
                "empty.bin" to ByteArray(0),
            ),
        )
        val trip = roundTrip(zip)

        assertEquals(ArchiveFormat.ZIP, trip.listing.format)
        assertEquals(
            listOf("docs/a.txt", "docs/中文 名.txt", "empty.bin"),
            trip.listing.entries.map { it.name },
        )
        assertEquals(5000L, trip.listing.entries[0].size)
        assertTrue("压缩后体积应在 1..4999 之间", trip.listing.entries[0].compressedSize in 1 until 5000)
        assertTrue(trip.listing.entries.none { it.encrypted })

        assertEquals(3, trip.summary.files.size)
        assertEquals(5000L, trip.summary.files.first { it.relativePath == "docs/a.txt" }.size)
        assertEquals(text.toList(), File(trip.target, "docs/a.txt").readBytes().toList())
        assertEquals(chinese.toList(), File(trip.target, "docs/中文 名.txt").readBytes().toList())
        assertEquals(0L, File(trip.target, "empty.bin").length())
        assertEquals(5000L + chinese.size, trip.summary.totalBytes)
    }

    @Test
    fun `带密码的 zip 需要密码且密码错误被拒绝`() {
        val payload = "s3cret".toByteArray()
        val zip = ArchiveFixtures.zip(dir, "secret.zip", listOf("secret.txt" to payload), password = "pass123".toCharArray())
        val format = sniff(zip)
        assertEquals(ArchiveFormat.ZIP, format)

        // 清单不需要密码，但如实标出加密条目。
        val (listing, verdict) = verdictOf(zip, format)
        assertTrue(listing.entries.single().encrypted)
        assertTrue(verdict.requiresPassword)
        assertTrue(verdict.accepted)

        val missing = Files.createTempDirectory("archivelab-nopwd").toFile()
        val needPassword = assertThrows(ArchiveLabException::class.java) {
            ArchiveExtractor.extract(zip, format, null, missing, verdict, "fallback.bin")
        }
        assertEquals(ArchiveLabException.Code.NEED_PASSWORD, needPassword.code)
        assertEmpty(missing)

        val wrongTarget = Files.createTempDirectory("archivelab-wrong").toFile()
        val wrong = assertThrows(ArchiveLabException::class.java) {
            ArchiveExtractor.extract(zip, format, "nope".toCharArray(), wrongTarget, verdict, "fallback.bin")
        }
        assertEquals(ArchiveLabException.Code.WRONG_PASSWORD, wrong.code)
        assertEmpty(wrongTarget)

        val ok = roundTrip(zip, password = "pass123".toCharArray())
        assertEquals(payload.toList(), File(ok.target, "secret.txt").readBytes().toList())
    }

    @Test
    fun `tar dot gz 与 tar dot xz 原样解压`() {
        val payload = ArchiveFixtures.text(20_000)
        for ((name, expected) in listOf("packed.tar.gz" to ArchiveFormat.TAR_GZ, "packed.tar.xz" to ArchiveFormat.TAR_XZ)) {
            val file = if (expected == ArchiveFormat.TAR_GZ) {
                ArchiveFixtures.tarGz(dir, name, listOf("dir/a.txt" to payload))
            } else {
                ArchiveFixtures.tarXz(dir, name, listOf("dir/a.txt" to payload))
            }
            val trip = roundTrip(file)
            assertEquals(expected, trip.listing.format)
            assertEquals(payload.toList(), File(trip.target, "dir/a.txt").readBytes().toList())
            // tar 没有逐条目压缩：压缩后体积如实报未知，不做压缩比判定。
            assertEquals(-1L, trip.listing.entries.single().compressedSize)
        }
    }

    @Test
    fun `裸 tar 原样解压`() {
        val payload = "plain tar".toByteArray()
        val trip = roundTrip(ArchiveFixtures.tar(dir, "plain.tar", listOf("a.txt" to payload)))
        assertEquals(ArchiveFormat.TAR, trip.listing.format)
        assertEquals(payload.toList(), File(trip.target, "a.txt").readBytes().toList())
    }

    @Test
    fun `gzip 单文件解压并沿用头部文件名`() {
        val payload = ArchiveFixtures.text(3000)
        val named = roundTrip(ArchiveFixtures.gzip(dir, "notes.gz", payload, headerName = "notes.txt"))
        assertEquals(ArchiveFormat.GZIP, named.listing.format)
        assertEquals("notes.txt", named.listing.entries.single().name)
        assertEquals(-1L, named.listing.entries.single().size)
        assertEquals(payload.toList(), File(named.target, "notes.txt").readBytes().toList())

        val unnamed = roundTrip(ArchiveFixtures.gzip(dir, "nameless.gz", payload))
        assertEquals("fallback.bin", unnamed.listing.entries.single().name)
        assertEquals(payload.toList(), File(unnamed.target, "fallback.bin").readBytes().toList())
    }

    @Test
    fun `gzip 头部文件名含路径穿越时整档拒绝`() {
        val gzip = ArchiveFixtures.gzip(dir, "evil.gz", "x".toByteArray(), headerName = "../../evil.sh")
        val format = sniff(gzip)
        val (listing, verdict) = verdictOf(gzip, format)
        assertEquals("../../evil.sh", listing.entries.single().name)
        assertFalse(verdict.accepted)
        assertEquals(ArchiveEntryGuard.ZipSlipKind.PARENT_SEGMENT, verdict.rejection?.zipSlip)
    }

    @Test
    fun `7z 清单与解压往返`() {
        val payload = ArchiveFixtures.text(8000)
        val seven = ArchiveFixtures.sevenZ(dir, "pack.7z", listOf("dir/a.txt" to payload, "e.bin" to ByteArray(0)))
        val trip = roundTrip(seven)
        assertEquals(ArchiveFormat.SEVEN_Z, trip.listing.format)
        assertEquals(listOf("dir/a.txt", "e.bin"), trip.listing.entries.map { it.name })
        assertEquals(8000L, trip.listing.entries[0].size)
        assertEquals(payload.toList(), File(trip.target, "dir/a.txt").readBytes().toList())
        assertEquals(2, trip.summary.files.size)
    }

    @Test
    fun `加密 7z 被拒绝并说明原因`() {
        val encrypted = ArchiveFixtures.sevenZ(
            dir,
            "locked.7z",
            listOf("a.txt" to "secret".toByteArray()),
            password = "secret",
        )
        assertEquals(ArchiveFormat.SEVEN_Z, sniff(encrypted))
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveInspector.list(encrypted, ArchiveFormat.SEVEN_Z)
        }
        assertEquals(ArchiveLabException.Code.UNSUPPORTED_ENCRYPTION, error.code)
        assertTrue("原因应说明加密 7z 不受支持：${error.message}", error.message.contains("加密"))
    }

    @Test
    fun `tar 内符号链接条目跳过并计数`() {
        val payload = "target".toByteArray()
        val tar = ArchiveFixtures.tar(
            dir,
            "links.tar",
            listOf("a.txt" to payload),
            symlink = "link" to "a.txt",
        )
        val trip = roundTrip(tar)
        assertEquals(EntryKind.SYMBOLIC_LINK, trip.listing.entries.first { it.name == "link" }.kind)
        assertEquals(1, trip.summary.skippedLinks)
        assertEquals(listOf("a.txt"), trip.summary.files.map { it.relativePath })
        assertFalse("不应建出链接", File(trip.target, "link").exists())
    }

    @Test
    fun `zip 内符号链接条目跳过并计数`() {
        val zip = ArchiveFixtures.zipRawEntry(
            dir,
            "symlink.zip",
            "link",
            "a.txt".toByteArray(),
            unixMode = ArchiveFixtures.UNIX_SYMLINK_MODE,
        )
        val (listing, verdict) = verdictOf(zip, ArchiveFormat.ZIP)
        assertEquals(EntryKind.SYMBOLIC_LINK, listing.entries.single().kind)
        assertEquals(1, verdict.skippedLinks)
        assertTrue(verdict.planned.isEmpty())
    }

    // ── fail-closed：拒绝与半成品清理 ────────────────────────────────────

    @Test
    fun `含路径穿越条目的压缩包整档拒绝且不留半成品`() {
        val zip = ArchiveFixtures.zipRawEntry(dir, "slip.zip", "../evil.txt", "evil".toByteArray())
        val format = sniff(zip)
        val (listing, verdict) = verdictOf(zip, format)
        assertEquals("../evil.txt", listing.entries.single().name)
        assertFalse(verdict.accepted)

        val target = Files.createTempDirectory("archivelab-slip").toFile()
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveExtractor.extract(zip, format, null, target, verdict, "fallback.bin")
        }
        assertEquals(ArchiveLabException.Code.PATH_UNSAFE, error.code)
        assertTrue(error.message.contains("../evil.txt"))
        assertEmpty(target)
        assertFalse("逃逸文件不得出现", File(target.parentFile, "evil.txt").exists())
    }

    @Test
    fun `清单与解压阶段条目不一致视为坏档`() {
        val first = ArchiveFixtures.zip(dir, "first.zip", listOf("a.txt" to "a".toByteArray()))
        val second = ArchiveFixtures.zip(dir, "second.zip", listOf("b.txt" to "b".toByteArray()))
        val verdict = ArchiveEntryGuard.verify(ArchiveInspector.list(first, ArchiveFormat.ZIP).entries)
        val target = Files.createTempDirectory("archivelab-mismatch").toFile()
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveExtractor.extract(second, ArchiveFormat.ZIP, null, target, verdict, "fallback.bin")
        }
        assertEquals(ArchiveLabException.Code.CORRUPT_ARCHIVE, error.code)
        assertEmpty(target)
    }

    @Test
    fun `声明大小未知时运行期账本兜底并清理半成品`() {
        // gzip 单文件的解压前大小未知，预检无从判定，只能靠写盘时的账本。
        val bomb = ArchiveFixtures.gzip(dir, "bomb.gz", ArchiveFixtures.zeros(3 * 1024 * 1024))
        val small = ExtractBudget(maxEntryBytes = 1024 * 1024, maxTotalBytes = 2L * 1024 * 1024)
        val format = sniff(bomb)
        val verdict = ArchiveEntryGuard.verify(ArchiveInspector.list(bomb, format).entries)
        assertTrue(verdict.accepted)

        val target = Files.createTempDirectory("archivelab-bomb").toFile()
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveExtractor.extract(bomb, format, null, target, verdict, "fallback.bin", budget = small)
        }
        assertEquals(ArchiveLabException.Code.ENTRY_TOO_LARGE, error.code)
        assertEmpty(target)

        // 同一文件在规格上限内可以正常解出。
        val ok = roundTrip(bomb)
        assertEquals(3L * 1024 * 1024, ok.summary.totalBytes)
    }

    @Test
    fun `读清单阶段解出的数据同样过预算账本`() {
        // tar.gz 是顺序流，读清单必须把数据全部解出来：解压炸弹在清单阶段就被拦住，
        // 不会白解几十 GB 才发现超限。
        val bomb = ArchiveFixtures.tarGz(
            dir,
            "listing-bomb.tar.gz",
            listOf("zeros.bin" to ArchiveFixtures.zeros(3 * 1024 * 1024)),
        )
        val small = ExtractBudget(maxEntryBytes = 1024 * 1024, maxTotalBytes = 4L * 1024 * 1024)
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveInspector.list(bomb, ArchiveFormat.TAR_GZ, budget = small)
        }
        assertEquals(ArchiveLabException.Code.ENTRY_TOO_LARGE, error.code)
        // 规格上限内照常列出。
        assertEquals(1, ArchiveInspector.list(bomb, ArchiveFormat.TAR_GZ).entries.size)
    }

    @Test
    fun `取消解压即停止并清理`() {
        val zip = ArchiveFixtures.zip(dir, "cancel.zip", listOf("a.txt" to ArchiveFixtures.text(100_000)))
        val format = sniff(zip)
        val verdict = ArchiveEntryGuard.verify(ArchiveInspector.list(zip, format).entries)
        val target = Files.createTempDirectory("archivelab-cancel").toFile()
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveExtractor.extract(zip, format, null, target, verdict, "fallback.bin", isCancelled = { true })
        }
        assertEquals(ArchiveLabException.Code.CANCELLED, error.code)
        assertEmpty(target)
    }

    @Test
    fun `解压过程按条目上报进度`() {
        val names = progressNames()
        val zip = ArchiveFixtures.zip(
            dir,
            "progress.zip",
            listOf("a.txt" to ArchiveFixtures.text(10), "b.txt" to ArchiveFixtures.text(10)),
        )
        val format = sniff(zip)
        val verdict = ArchiveEntryGuard.verify(ArchiveInspector.list(zip, format).entries)
        ArchiveExtractor.extract(
            source = zip,
            format = format,
            password = null,
            targetDir = Files.createTempDirectory("archivelab-progress").toFile(),
            verdict = verdict,
            fallbackName = "fallback.bin",
            onProgress = { progress ->
                if (names.lastOrNull() != progress.currentName) names += progress.currentName
            },
        )
        assertEquals(listOf("a.txt", "b.txt"), names)
    }

    // ── 压缩往返 ────────────────────────────────────────────────────────

    @Test
    fun `创建 zip 后可被本工具原样解压`() {
        val text = ArchiveFixtures.text(12_000)
        val target = dir.resolve("made.zip").toFile()
        val written = ArchiveCreator.writeZip(
            target = target,
            sources = listOf(source("docs/a.txt", text), source("空文件.bin", ByteArray(0))),
            password = null,
        )
        assertEquals(target.length(), written)

        val trip = roundTrip(target)
        assertEquals(ArchiveFormat.ZIP, trip.listing.format)
        assertEquals(text.toList(), File(trip.target, "docs/a.txt").readBytes().toList())
        assertTrue(File(trip.target, "空文件.bin").isFile)
    }

    @Test
    fun `创建带密码的 zip 后需要同一密码才能解压`() {
        val payload = "locked".toByteArray()
        val target = dir.resolve("locked.zip").toFile()
        ArchiveCreator.writeZip(target, listOf(source("a.txt", payload)), password = "pw-123".toCharArray())

        val format = sniff(target)
        val verdict = ArchiveEntryGuard.verify(ArchiveInspector.list(target, format).entries)
        assertTrue(verdict.requiresPassword)
        val wrongTarget = Files.createTempDirectory("archivelab-wrong2").toFile()
        assertEquals(
            ArchiveLabException.Code.WRONG_PASSWORD,
            assertThrows(ArchiveLabException::class.java) {
                ArchiveExtractor.extract(target, format, "bad".toCharArray(), wrongTarget, verdict, "fallback.bin")
            }.code,
        )
        val trip = roundTrip(target, password = "pw-123".toCharArray())
        assertEquals(payload.toList(), File(trip.target, "a.txt").readBytes().toList())
    }

    @Test
    fun `创建 tar dot gz 后可被本工具原样解压`() {
        val payload = ArchiveFixtures.text(30_000)
        val buffer = ByteArrayOutputStream()
        val written = ArchiveCreator.writeTarGz(listOf(source("dir/a.txt", payload)), buffer)
        assertEquals(buffer.size().toLong(), written)
        assertTrue("文本内容应有明显压缩", written < payload.size / 2)

        val file = dir.resolve("made.tar.gz").toFile().apply { writeBytes(buffer.toByteArray()) }
        val trip = roundTrip(file)
        assertEquals(ArchiveFormat.TAR_GZ, trip.listing.format)
        assertEquals(payload.toList(), File(trip.target, "dir/a.txt").readBytes().toList())
    }

    @Test
    fun `重名条目自动加序号`() {
        assertEquals(
            listOf("a.txt", "a (2).txt", "a (3).txt", "b", "b (2)"),
            ArchiveCreator.uniqueNames(listOf("a.txt", "a.txt", "a.txt", "b", "b")),
        )
        assertEquals(
            listOf("报表_1.xlsx", "报表_2.xlsx"),
            ArchiveCreator.uniqueNames(listOf("报表_1.xlsx", "报表_2.xlsx")),
        )
    }

    @Test
    fun `显示名净化为单段名`() {
        assertEquals("a_b.txt", ArchiveCreator.sanitizeComponent("a/b.txt"))
        assertEquals("a_b.txt", ArchiveCreator.sanitizeComponent("a\\b.txt"))
        assertEquals("a_b", ArchiveCreator.sanitizeComponent("a\u0000b"))
        assertEquals("file", ArchiveCreator.sanitizeComponent("   "))
    }

    @Test
    fun `不安全的包内条目名拒绝创建`() {
        val target = dir.resolve("never.zip").toFile()
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveCreator.writeZip(target, listOf(source("../escape.txt", "x".toByteArray())), null)
        }
        assertEquals(ArchiveLabException.Code.PATH_UNSAFE, error.code)
        assertFalse("不应产出半成品", target.exists())

        val output = ByteArrayOutputStream()
        val tarError = assertThrows(ArchiveLabException::class.java) {
            ArchiveCreator.writeTarGz(listOf(source("C:\\evil.txt", "x".toByteArray())), output)
        }
        assertEquals(ArchiveLabException.Code.PATH_UNSAFE, tarError.code)
    }

    @Test
    fun `tar dot gz 遇到大小未知的源直接拒绝`() {
        val unknown = CreateSource(entryName = "unknown.bin", size = -1L, lastModified = 0L) { "data".byteInputStream() }
        val error = assertThrows(ArchiveLabException::class.java) {
            ArchiveCreator.writeTarGz(listOf(unknown), ByteArrayOutputStream())
        }
        assertEquals(ArchiveLabException.Code.IO_FAILURE, error.code)
        // zip 流式写入不依赖事先声明的大小，同样的源可以接受并原样解回。
        val target = dir.resolve("unknown.zip").toFile()
        ArchiveCreator.writeZip(target, listOf(unknown), null)
        val trip = roundTrip(target)
        assertEquals("data", File(trip.target, "unknown.bin").readText())
    }
}
