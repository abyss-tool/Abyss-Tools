package com.abyss.tools.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * N-UPD-004 · ResumeMeta 内容身份单测（AC-007 决策表全量 + 存取鲁棒性）：
 * 无 meta / 摘要不符 / ETag 变更 / 非 206 → RESTART；身份一致 + 206 →
 * APPEND；分片断点 → PARTIAL_RESUME（UPD-009 FR-003 落地）。
 */
class ResumeMetaTest {

    private fun decision(
        meta: ResumeMeta? = ResumeMeta(assetSha256 = "aa".repeat(32), etag = "W/\"v1\""),
        remoteEtag: String? = "W/\"v1\"",
        assetSha256: String? = "aa".repeat(32),
        httpCode: Int = 206,
        partLength: Long = 1_000,
        chunked: Boolean = false,
    ) = ResumePlannerV2.planWithIdentity(
        meta = meta,
        remoteEtag = remoteEtag,
        remoteLastModified = null,
        assetSha256 = assetSha256,
        httpCode = httpCode,
        partLength = partLength,
        chunked = chunked,
    )

    @Test
    fun `无 meta 首次下载 → RESTART`() {
        val d = decision(meta = null)
        assertTrue(d is ResumeDecision.Restart)
    }

    @Test
    fun `断点资产摘要与本次清单不符 → RESTART（断点文件已失效）`() {
        val d = decision(assetSha256 = "bb".repeat(32))
        assertTrue((d as ResumeDecision.Restart).reason.contains("断点"))
    }

    @Test
    fun `远端 ETag 变更 → RESTART（UPD-009 FR-003）`() {
        val d = decision(remoteEtag = "W/\"v2\"")
        assertTrue((d as ResumeDecision.Restart).reason.contains("ETag"))
    }

    @Test
    fun `远端 Last-Modified 变更 → RESTART`() {
        val d = ResumePlannerV2.planWithIdentity(
            meta = ResumeMeta(lastModified = "Mon, 01 Jan 2026 00:00:00 GMT"),
            remoteEtag = null,
            remoteLastModified = "Tue, 02 Jan 2026 00:00:00 GMT",
            assetSha256 = null,
            httpCode = 206,
            partLength = 100,
        )
        assertTrue((d as ResumeDecision.Restart).reason.contains("Last-Modified"))
    }

    @Test
    fun `身份一致 + 206 → APPEND（跨镜续传成立，验内容身份）`() {
        val d = decision()
        assertTrue(d is ResumeDecision.Append)
        assertEquals(1_000L, (d as ResumeDecision.Append).resumeFrom)
    }

    @Test
    fun `200 与 416 都 → RESTART（只认 206 纪律）`() {
        assertTrue(decision(httpCode = 200) is ResumeDecision.Restart)
        assertTrue(decision(httpCode = 416) is ResumeDecision.Restart)
    }

    @Test
    fun `分片断点 → PARTIAL_RESUME（仅重下未完成分片）`() {
        val meta = ResumeMeta(
            assetSha256 = "aa".repeat(32),
            etag = "W/\"v1\"",
            sizeBytes = 6L * 1024 * 1024,
            chunkSize = 2L * 1024 * 1024,
            completedChunks = listOf(0, 2),
            chunkSha256s = listOf("a", "b", "c"),
        )
        val d = ResumePlannerV2.planWithIdentity(
            meta = meta, remoteEtag = "W/\"v1\"", remoteLastModified = null,
            assetSha256 = "aa".repeat(32), httpCode = 206, partLength = 4L * 1024 * 1024,
            chunked = true,
        )
        val partial = d as ResumeDecision.PartialResume
        assertEquals(listOf(1), partial.pendingChunks)
        assertEquals(4L * 1024 * 1024, partial.completedBytes)
    }

    @Test
    fun `meta 存取往返 + 坏文件 → null 诚实重下`() {
        val tmp: File = Files.createTempDirectory("resume-meta").toFile()
        try {
            val dest = File(tmp, "app.apk")
            val meta = ResumeMeta(assetSha256 = "cc".repeat(32), etag = "W/\"x\"", sizeBytes = 42)
            ResumeMetaStore.write(dest, meta)
            assertEquals(meta, ResumeMetaStore.read(dest))

            ResumeMetaStore.metaFileOf(dest).writeText("{ broken")
            assertNull(ResumeMetaStore.read(dest))

            ResumeMetaStore.clear(dest)
            assertNull(ResumeMetaStore.read(dest))
            assertTrue(!ResumeMetaStore.metaFileOf(dest).exists())
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun `旧格式 meta 无 assetSha256 时不拦截（字段可选语义）`() {
        // 旧清单时代（无 assetSha256）→ 仅凭 ETag / 206 决策，不因缺字段误杀
        val d = ResumePlannerV2.planWithIdentity(
            meta = ResumeMeta(etag = "W/\"v1\""),
            remoteEtag = "W/\"v1\"",
            remoteLastModified = null,
            assetSha256 = "dd".repeat(32),
            httpCode = 206,
            partLength = 500,
        )
        assertTrue(d is ResumeDecision.Append)
    }
}
