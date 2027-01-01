package com.abyss.tools.feature.island

import kotlin.math.roundToLong

/**
 * 网速采样器（纯 Kotlin，JVM 可测）：`TrafficStats` 累计字节数 → 每秒速率。
 *
 * 采样语义（速率一律按真实时间差折算，不假设 tick 恰好 1 秒 —— tick 抖动 /
 * 休眠唤醒后不会出现虚假尖峰）：
 *  - 首次采样只建基线并返回 null：没有差值就没有速率，不编造 0；
 *  - 时间差 ≤ 0（同一毫秒重复采样 / 时钟回拨）→ 返回 null，旧基线保留；
 *  - 某方向差值为负（系统计数重置：重启 / 网卡切换 / 回绕）→ 该方向当次
 *    速率记 0，基线整体重置为本次读数；
 *  - 任一方向读数为负（`TrafficStats.UNSUPPORTED`：设备不支持）→ 返回 null
 *    并清空基线，下一次有效读数重新建基线。
 */
internal class NetSpeedTracker {

    private var baseline: Baseline? = null

    private data class Baseline(val nowMs: Long, val rxBytes: Long, val txBytes: Long)

    /**
     * 喂入一次累计读数；返回本次速率，无法得出速率时返回 null（见类注释）。
     * [nowMs] 必须是单调时钟（Service 用 `SystemClock.elapsedRealtime()`）。
     */
    fun sample(nowMs: Long, rxBytes: Long, txBytes: Long): RateSample? {
        if (rxBytes < 0 || txBytes < 0) {
            // TrafficStats 不支持：不建基线，也不把 -1 当成真实字节数参与差值
            baseline = null
            return null
        }
        val prev = baseline
        if (prev == null) {
            baseline = Baseline(nowMs, rxBytes, txBytes)
            return null
        }
        val dtMs = nowMs - prev.nowMs
        if (dtMs <= 0L) return null
        val sample = RateSample(
            rxBytesPerSec = rateOf(rxBytes - prev.rxBytes, dtMs),
            txBytesPerSec = rateOf(txBytes - prev.txBytes, dtMs),
        )
        // 基线始终滑动到本次读数：差值为负时这一步就是「重置基线」
        baseline = Baseline(nowMs, rxBytes, txBytes)
        return sample
    }

    /** 清空基线（采样循环重启 / 读数不可信时调用；下一次采样重新建基线）。 */
    fun reset() {
        baseline = null
    }

    companion object {
        /** 1024 进制（与 TrafficStats 的字节口径一致，不用 1000）。 */
        const val UNIT_BASE = 1024.0

        /** 迷你图保留的采样点数（1 秒一点 = 最近 60 秒）。 */
        const val HISTORY_MAX = 60

        /** 一级单位换算成「十分位」后的进位阈值（1024.0 × 10）。 */
        private const val TENTHS_PER_UNIT = 10_240L

        private val UNITS = arrayOf("KB/s", "MB/s", "GB/s")

        /** 差值 → 速率；差值 ≤ 0（含计数重置的负值）一律记 0，四舍五入到整字节。 */
        fun rateOf(deltaBytes: Long, dtMs: Long): Long =
            if (deltaBytes <= 0L || dtMs <= 0L) {
                0L
            } else {
                (deltaBytes * 1000.0 / dtMs).roundToLong()
            }

        /**
         * 人类可读速率：B/s、KB/s、MB/s、GB/s，1024 进制。
         *
         * B/s 显示整数（字节 / 秒本身就是整数，小数位没有信息量）；其余单位
         * 保留 1 位小数。四舍五入到 1024.0 时进位到下一级单位
         * （1023.96 KB/s 显示「1.0 MB/s」而不是「1024.0 KB/s」）。
         */
        fun formatRate(bytesPerSec: Long): String {
            var value = bytesPerSec.coerceAtLeast(0L).toDouble()
            var unit = -1 // -1 = B/s
            while (unit < UNITS.lastIndex && value >= UNIT_BASE) {
                value /= UNIT_BASE
                unit++
            }
            if (unit < 0) return "${value.toLong()} B/s"
            var tenths = (value * 10.0 + 0.5).toLong()
            if (tenths == TENTHS_PER_UNIT && unit < UNITS.lastIndex) {
                // 四舍五入后恰为 1024.0 → 等于下一级单位的 1.0
                tenths = 10L
                unit++
            }
            return "${tenths / 10}.${tenths % 10} ${UNITS[unit]}"
        }
    }
}

/** 一次采样得到的下行 / 上行速率（字节 / 秒，非负）。 */
internal data class RateSample(val rxBytesPerSec: Long, val txBytesPerSec: Long) {
    companion object {
        /** 面板 / 球体共用的方向前缀（Unicode 箭头，零图标依赖）。 */
        const val DOWN_PREFIX = "↓ "
        const val UP_PREFIX = "↑ "
    }
}

/**
 * 球体 / 面板消费的网速三态（Service 经 StateFlow 发布，Compose collectAsState）。
 *  - [Sampling]：首个采样尚未得出速率（首采样只建基线）—— 显示占位，不显示 0；
 *  - [Unsupported]：`TrafficStats` 返回 UNSUPPORTED（设备 / 系统不支持）—— 如实标注；
 *  - [Ready]：最近一次速率 + 迷你图历史（最近 [NetSpeedTracker.HISTORY_MAX] 个采样）。
 */
internal sealed interface NetUiState {
    data object Sampling : NetUiState

    data object Unsupported : NetUiState

    data class Ready(val rate: RateSample, val history: List<RateSample>) : NetUiState
}
