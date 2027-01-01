package com.abyss.tools.feature.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 网速采样器纯逻辑单测：首次建基线 / 真实时间差折算 / 时间差 ≤ 0 / 计数重置 /
 * 不支持读数，以及 1024 进制格式化的进位边界。
 */
class NetSpeedTrackerTest {

    @Test
    fun `首次采样只建基线 —— 返回 null，第二次才有速率`() {
        val tracker = NetSpeedTracker()
        assertNull(tracker.sample(nowMs = 0, rxBytes = 1000, txBytes = 500))
        val second = tracker.sample(nowMs = 1000, rxBytes = 3000, txBytes = 2000)
        assertEquals(RateSample(rxBytesPerSec = 2000, txBytesPerSec = 1500), second)
    }

    @Test
    fun `速率按真实时间差折算 —— 不假设 tick 恰好 1 秒`() {
        val tracker = NetSpeedTracker()
        tracker.sample(nowMs = 0, rxBytes = 0, txBytes = 0)
        val sample = tracker.sample(nowMs = 1500, rxBytes = 3000, txBytes = 750)
        assertEquals(2000L, sample?.rxBytesPerSec)
        assertEquals(500L, sample?.txBytesPerSec)
    }

    @Test
    fun `时间差 ≤ 0 —— 返回 null 且保留旧基线`() {
        val tracker = NetSpeedTracker()
        tracker.sample(nowMs = 1000, rxBytes = 1000, txBytes = 0)
        assertNull(tracker.sample(nowMs = 1000, rxBytes = 5000, txBytes = 0))
        assertNull(tracker.sample(nowMs = 900, rxBytes = 6000, txBytes = 0))
        // 基线仍是 1000ms / 1000B：下一次按完整差值结算，而不是从被丢弃的样本起算
        val sample = tracker.sample(nowMs = 2000, rxBytes = 7000, txBytes = 0)
        assertEquals(6000L, sample?.rxBytesPerSec)
    }

    @Test
    fun `计数重置（差值为负）—— 当次记 0 并以本次读数重建基线`() {
        val tracker = NetSpeedTracker()
        tracker.sample(nowMs = 0, rxBytes = 9000, txBytes = 9000)
        val reset = tracker.sample(nowMs = 1000, rxBytes = 500, txBytes = 9500)
        assertEquals(0L, reset?.rxBytesPerSec)
        assertEquals(500L, reset?.txBytesPerSec)
        // 重置后差值从 500 起算：+1500B / 1s
        val after = tracker.sample(nowMs = 2000, rxBytes = 2000, txBytes = 9500)
        assertEquals(1500L, after?.rxBytesPerSec)
        assertEquals(0L, after?.txBytesPerSec)
    }

    @Test
    fun `不支持读数（TrafficStats UNSUPPORTED = -1）—— 返回 null 并清空基线`() {
        val tracker = NetSpeedTracker()
        tracker.sample(nowMs = 0, rxBytes = 1000, txBytes = 1000)
        assertNull(tracker.sample(nowMs = 1000, rxBytes = -1, txBytes = -1))
        // 基线已清空：下一次有效读数只重建基线，不会把 -1 → 5000 当成 5000 B/s
        assertNull(tracker.sample(nowMs = 2000, rxBytes = 5000, txBytes = 5000))
        val sample = tracker.sample(nowMs = 3000, rxBytes = 6000, txBytes = 6000)
        assertEquals(RateSample(1000, 1000), sample)
    }

    @Test
    fun `reset 后重新建基线`() {
        val tracker = NetSpeedTracker()
        tracker.sample(nowMs = 0, rxBytes = 0, txBytes = 0)
        tracker.reset()
        assertNull(tracker.sample(nowMs = 1000, rxBytes = 1000, txBytes = 1000))
    }

    @Test
    fun `formatRate —— 1024 进制，B 整数其余保留 1 位小数`() {
        assertEquals("0 B/s", NetSpeedTracker.formatRate(0))
        assertEquals("512 B/s", NetSpeedTracker.formatRate(512))
        assertEquals("1023 B/s", NetSpeedTracker.formatRate(1023))
        assertEquals("1.0 KB/s", NetSpeedTracker.formatRate(1024))
        assertEquals("1.5 KB/s", NetSpeedTracker.formatRate(1536))
        assertEquals("30.0 KB/s", NetSpeedTracker.formatRate(30L * 1024))
        assertEquals("1.0 MB/s", NetSpeedTracker.formatRate(1024L * 1024))
        assertEquals("1.2 MB/s", NetSpeedTracker.formatRate((1.2 * 1024 * 1024).toLong()))
        assertEquals("1.0 GB/s", NetSpeedTracker.formatRate(1024L * 1024 * 1024))
        // 最高到 GB/s：不再进位到 TB
        assertEquals("1024.0 GB/s", NetSpeedTracker.formatRate(1024L * 1024 * 1024 * 1024))
    }

    @Test
    fun `formatRate —— 四舍五入到 1024 点 0 时进位到下一级单位`() {
        // 1023.96 KB/s ≈ 1048535 B/s，四舍五入后是 1024.0 KB/s → 显示 1.0 MB/s
        assertEquals("1.0 MB/s", NetSpeedTracker.formatRate(1_048_535L))
        // 1.06 MB/s 四舍五入 → 1.1 MB/s（不触发进位）
        assertEquals("1.1 MB/s", NetSpeedTracker.formatRate((1.06 * 1024 * 1024).toLong()))
    }

    @Test
    fun `formatRate —— 负值与 rateOf 边界`() {
        assertEquals("0 B/s", NetSpeedTracker.formatRate(-5))
        assertEquals(0L, NetSpeedTracker.rateOf(deltaBytes = -100, dtMs = 1000))
        assertEquals(0L, NetSpeedTracker.rateOf(deltaBytes = 100, dtMs = 0))
        assertEquals(2000L, NetSpeedTracker.rateOf(deltaBytes = 3000, dtMs = 1500))
        // 1500 B / 1001 ms = 1498.5… B/s → 四舍五入 1499
        assertEquals(1499L, NetSpeedTracker.rateOf(deltaBytes = 1500, dtMs = 1001))
    }
}
