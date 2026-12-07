package com.abyss.tools.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * N-UPD-004 · MirrorHealthStore / MirrorHealthScoring 单测（AC-004）：
 * 「低 TTFB 低吞吐」必须落后于「高 TTFB 高吞吐」（R4 探测指标失真收口）；
 * 地域加分 / 成功率权重 / 持久化往返 / TTL 新鲜度 / 热路径回写。
 */
class MirrorHealthStoreTest {

    @Test
    fun `高吞吐镜像评分高于低 TTFB 低吞吐镜像（AC-004 核心）`() {
        val lowTtfbFast = MirrorHealth(mirrorId = "a", ttfbMs = 50, throughputKbps = 200, sampleCount = 10)
        val highTtfbHighThroughput = MirrorHealth(mirrorId = "b", ttfbMs = 300, throughputKbps = 5_000, sampleCount = 10)
        val candidates = listOf(lowTtfbFast, highTtfbHighThroughput)
        val scoreA = MirrorHealthScoring.score(lowTtfbFast, candidates, localRegion = null)
        val scoreB = MirrorHealthScoring.score(highTtfbHighThroughput, candidates, localRegion = null)
        assertTrue("吞吐 0.45 > TTFB 0.25：b($scoreB) 应高于 a($scoreA)", scoreB > scoreA)
    }

    @Test
    fun `rank 按评分降序且不可达殿后`() {
        val healthy = MirrorHealth(mirrorId = "direct", ttfbMs = 300, throughputKbps = 8_000, sampleCount = 8)
        val broken = MirrorHealth(mirrorId = "ghfast", ttfbMs = null, throughputKbps = null, sampleCount = 5, successRate = 0.0)
        val ranked = MirrorHealthScoring.rank(
            mirrorIds = listOf("ghfast", "direct"),
            health = mapOf("direct" to healthy, "ghfast" to broken),
            localRegion = null,
        )
        assertEquals("direct", ranked.first())
        assertEquals("ghfast", ranked.last())
    }

    @Test
    fun `region 一致加分（Locale 粗判，不取定位权限）`() {
        val mirror = MirrorHealth(mirrorId = "cn-mirror", ttfbMs = 100, throughputKbps = 1_000, region = "cn")
        val scoreSame = MirrorHealthScoring.score(mirror, listOf(mirror), localRegion = "cn")
        val scoreDiff = MirrorHealthScoring.score(mirror, listOf(mirror), localRegion = "kr")
        assertTrue(scoreSame > scoreDiff)
    }

    @Test
    fun `recordDownload 热路径回写吞吐与成败（FR-007 闭环）`() {
        val store = MirrorHealthStore()
        store.recordDownload("direct", bytes = 2L * 1024 * 1024, wallMs = 1_000, ok = true)
        val snapshot = store.snapshot()
        assertEquals(2048L, snapshot.getValue("direct").throughputKbps)
        store.recordDownload("direct", bytes = 0, wallMs = 0, ok = false)
        assertTrue(store.snapshot().getValue("direct").successRate < 1.0)
    }

    @Test
    fun `持久化往返 + TTL 新鲜度 + 坏文件诚实重来`() {
        val tmp: File = Files.createTempDirectory("mirror-health").toFile()
        try {
            val file = File(tmp, "health.json")
            val store = MirrorHealthStore(file)
            store.recordProbe("ghfast", ttfbMs = 120, region = "cn")
            store.recordDownload("direct", bytes = 10L * 1024 * 1024, wallMs = 2_000, ok = true)
            store.save()
            assertTrue(file.exists())

            val reloaded = MirrorHealthStore(file)
            reloaded.load()
            assertEquals(120L, reloaded.snapshot().getValue("ghfast").ttfbMs)
            assertEquals("cn", reloaded.snapshot().getValue("ghfast").region)
            assertEquals(5120L, reloaded.snapshot().getValue("direct").throughputKbps)
            assertTrue(reloaded.isFresh())

            // 坏文件 → 空快照诚实重来（fail-closed 于通路，不猜不阻断）
            file.writeText("{ broken json")
            val corrupt = MirrorHealthStore(file)
            corrupt.load()
            assertTrue(corrupt.snapshot().isEmpty())
            assertFalse(corrupt.isFresh())

            // TTL 过期
            val stale = MirrorHealthStore(null)
            stale.recordProbe("direct", ttfbMs = 50)
            assertFalse(stale.isFresh(ttlMs = -1))
        } finally {
            tmp.deleteRecursively()
        }
    }
}
