package com.abyss.tools.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UPD-004 · FastDownloadPlanner 单测（AC-005 分片判定的纯函数面）：
 * 反例护栏（社区实测 0.72× 劣化）四条件逐条覆盖 + 2/4/8 自适应 + 上限 8。
 */
class FastDownloadPlannerTest {

    private fun plan(
        sizeBytes: Long,
        range: Boolean = true,
        kbps: Long? = 100,
        capacity: Long? = 40_000,
    ) = FastDownloadPlanner.plan(
        sizeBytes = sizeBytes,
        rangeSupported = range,
        singleThroughputKbps = kbps,
        linkCapacityKbps = capacity,
    )

    @Test
    fun `7 MiB 资产返回 SINGLE（小于 8 MiB 分片门槛）`() {
        val result = plan(7L * 1024 * 1024)
        assertTrue(result is FastDownloadPlanner.Plan.Single)
        assertTrue((result as FastDownloadPlanner.Plan.Single).reason.contains("8 MiB"))
    }

    @Test
    fun `服务端无 Range 返回 SINGLE`() {
        val result = plan(14L * 1024 * 1024, range = false)
        assertTrue(result is FastDownloadPlanner.Plan.Single)
    }

    @Test
    fun `吞吐未实测返回 SINGLE（不猜）`() {
        val result = plan(14L * 1024 * 1024, kbps = null)
        assertTrue((result as FastDownloadPlanner.Plan.Single).reason.contains("未实测"))
    }

    @Test
    fun `单连接已跑满链路返回 SINGLE（劣化反例护栏）`() {
        // 单连接 38000 KB/s ≈ 链路 40000 KB/s 的 95%（≥ 85%）→ 不分片
        val result = plan(14L * 1024 * 1024, kbps = 38_000)
        assertTrue((result as FastDownloadPlanner.Plan.Single).reason.contains("跑满"))
    }

    @Test
    fun `吞吐高于阈值返回 SINGLE`() {
        val result = plan(14L * 1024 * 1024, kbps = 2_000)
        assertTrue((result as FastDownloadPlanner.Plan.Single).reason.contains("阈值"))
    }

    @Test
    fun `限速加 206 返回分片（2 或 4，上限 8）`() {
        // 14 MB：<24MB 档 → 4 段（§5.5 自适应 2/4/8）
        val result = plan(14L * 1024 * 1024, kbps = 200)
        assertTrue("实测 $result", result is FastDownloadPlanner.Plan.Chunked)
        val chunks = (result as FastDownloadPlanner.Plan.Chunked).chunks
        assertTrue("分片数须在 2..8：$chunks", chunks in 2..8)
    }

    @Test
    fun `分片数自适应 2-4-8 且上限 8`() {
        assertEquals(2, FastDownloadPlanner.adaptChunks(10L * 1024 * 1024))
        assertEquals(4, FastDownloadPlanner.adaptChunks(14L * 1024 * 1024))
        assertEquals(8, FastDownloadPlanner.adaptChunks(100L * 1024 * 1024))
        assertEquals(FastDownloadPlanner.MAX_CHUNKS, FastDownloadPlanner.adaptChunks(1024L * 1024 * 1024))
    }

    @Test
    fun `清单声明分片摘要时透传（信任链内分片）`() {
        val result = FastDownloadPlanner.plan(
            sizeBytes = 14L * 1024 * 1024,
            rangeSupported = true,
            singleThroughputKbps = 200,
            chunkSize = 2L * 1024 * 1024,
            chunkSha256s = listOf("aa", "bb", "cc", "dd", "ee", "ff", "11"),
        )
        val chunked = result as FastDownloadPlanner.Plan.Chunked
        assertEquals(7, chunked.chunkSha256s.size)
        assertEquals(2L * 1024 * 1024, chunked.chunkSize)
    }
}
