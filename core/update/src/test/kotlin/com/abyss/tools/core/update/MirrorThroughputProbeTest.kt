package com.abyss.tools.core.update

import com.abyss.tools.core.common.MirrorCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 吞吐探针排序与展示口径单测（R4「探测指标失真」修复）：
 * 低 TTFB 低吞吐不得压过高 TTFB 高吞吐，不可达镜像殿后。
 */
class MirrorThroughputProbeTest {

    private val fastHandshakeSlowLink = MirrorProbeResult(
        MirrorCatalog.byId("ghproxy-cn")!!,
        latencyMs = 50L,
        throughputBps = 60_000L,
        bytesRead = 256 * 1024L,
    )
    private val slowHandshakeFastLink = MirrorProbeResult(
        MirrorCatalog.DIRECT,
        latencyMs = 600L,
        throughputBps = 3_500_000L,
        bytesRead = 256 * 1024L,
    )
    private val unreachable = MirrorProbeResult(
        MirrorCatalog.byId("gh-proxy-org")!!,
        latencyMs = null,
        throughputBps = null,
    )

    @Test
    fun `高吞吐镜像胜出（不被低 TTFB 欺骗）`() {
        val sorted = sortProbeResults(listOf(unreachable, fastHandshakeSlowLink, slowHandshakeFastLink))
        assertEquals(slowHandshakeFastLink.mirror.id, sorted[0].mirror.id)
        assertEquals(fastHandshakeSlowLink.mirror.id, sorted[1].mirror.id)
        assertEquals(unreachable.mirror.id, sorted[2].mirror.id)
    }

    @Test
    fun `吞吐相同按 TTFB 决胜`() {
        val a = fastHandshakeSlowLink.copy(throughputBps = 1_000_000L)
        val b = slowHandshakeFastLink.copy(throughputBps = 1_000_000L)
        val sorted = sortProbeResults(listOf(b, a))
        assertEquals(a.mirror.id, sorted[0].mirror.id)
    }

    @Test
    fun `速度徽章文案单位可读`() {
        assertEquals("3.5 MB/s", formatMirrorSpeed(3_500_000L))
        assertEquals("256 KB/s", formatMirrorSpeed(256_000L))
        assertEquals("未测速", formatMirrorSpeed(null))
        assertTrue(formatMirrorSpeed(1_200_000L).endsWith("MB/s"))
    }
}
