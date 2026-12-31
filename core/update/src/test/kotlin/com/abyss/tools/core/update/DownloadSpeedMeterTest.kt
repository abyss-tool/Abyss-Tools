package com.abyss.tools.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 下载实时吞吐计量单测（节流 / 换跳回退 / 平滑）。 */
class DownloadSpeedMeterTest {

    @Test
    fun `首个时间窗内样本不足返回 null`() {
        var now = 1_000_000_000L
        val meter = DownloadSpeedMeter(clockNs = { now })
        assertNull(meter.onProgress(0L))
        now += 100_000_000L // 100 ms
        assertNull(meter.onProgress(1_000L))
    }

    @Test
    fun `时间窗满后按实际字节算吞吐`() {
        var now = 1_000_000_000L
        val meter = DownloadSpeedMeter(clockNs = { now })
        meter.onProgress(0L)
        now += 500_000_000L // 0.5 s
        assertEquals(2_000_000L, meter.onProgress(1_000_000L))
    }

    @Test
    fun `换镜像从零重下时 reset 后重新计量不产生负速度`() {
        var now = 1_000_000_000L
        val meter = DownloadSpeedMeter(clockNs = { now })
        meter.onProgress(5_000_000L)
        now += 500_000_000L
        meter.onProgress(6_000_000L)
        meter.reset()
        assertNull(meter.onProgress(0L))
        now += 500_000_000L
        assertEquals(1_000_000L, meter.onProgress(500_000L))
    }
}
