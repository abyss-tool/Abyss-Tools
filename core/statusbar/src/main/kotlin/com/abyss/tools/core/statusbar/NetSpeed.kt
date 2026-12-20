package com.abyss.tools.core.statusbar

/** 一次网速采样（字节 / 秒，向下取整；负值 = 不支持）。 */
data class NetSpeedSample(val rxBytesPerSec: Long, val txBytesPerSec: Long, val atMs: Long) {
    val totalBytesPerSec: Long get() = rxBytesPerSec + txBytesPerSec
}

/**
 * 网速差分采样器（纯 JVM）：两次计数差 ÷ 时间差。
 *
 * 诚实口径：
 *  - 首次采样只建立基线（返回 null，不猜 0）；
 *  - 计数为负（`TrafficStats` 的 UNSUPPORTED）→ 视为不支持，返回 null；
 *  - 计数回落（重启 / ROM 清零）→ 重置基线，本次不产出，**不出负数**；
 *  - 间隔不足 [minIntervalMs] 的重复采样被忽略（采样频率由 SceneConfig 省电档驱动）。
 */
class NetSpeedSampler(private val minIntervalMs: Long = MIN_INTERVAL_MS) {
    init {
        require(minIntervalMs > 0) { "minIntervalMs 必须为正：$minIntervalMs" }
    }

    private var baseRx = -1L
    private var baseTx = -1L
    private var baseAt = 0L

    fun onTick(nowMs: Long, rxBytes: Long, txBytes: Long): NetSpeedSample? {
        if (rxBytes < 0 || txBytes < 0) {
            reset()
            return null
        }
        if (baseRx < 0) {
            baseRx = rxBytes
            baseTx = txBytes
            baseAt = nowMs
            return null
        }
        val elapsedMs = nowMs - baseAt
        if (elapsedMs < minIntervalMs) return null
        if (elapsedMs <= 0 || rxBytes < baseRx || txBytes < baseTx) {
            // 时钟回拨或计数回落：重置基线，绝不产出负速率
            baseRx = rxBytes
            baseTx = txBytes
            baseAt = nowMs
            return null
        }
        val sample = NetSpeedSample(
            rxBytesPerSec = (rxBytes - baseRx) * 1000 / elapsedMs,
            txBytesPerSec = (txBytes - baseTx) * 1000 / elapsedMs,
            atMs = nowMs,
        )
        baseRx = rxBytes
        baseTx = txBytes
        baseAt = nowMs
        return sample
    }

    fun reset() {
        baseRx = -1
        baseTx = -1
        baseAt = 0
    }

    companion object {
        const val MIN_INTERVAL_MS = 200L
    }
}

/** 网速 / 流量文本格式化（单位换算纯函数，单测钉死）。 */
object NetSpeedFormat {
    const val KILOBYTE = 1024L
    const val MEGABYTE = KILOBYTE * KILOBYTE

    /** 单值文本：AUTO 在 1 MB/s 以下显示 KB/s（无小数），否则 MB/s（按 decimals）。 */
    fun text(bytesPerSec: Long, unit: NetUnit, decimals: Int): String {
        val value = bytesPerSec.coerceAtLeast(0)
        val places = decimals.coerceIn(TokenBounds.NET_DECIMALS_MIN, TokenBounds.NET_DECIMALS_MAX)
        return when (unit) {
            NetUnit.KBPS -> scaled(value, KILOBYTE, 0, "KB/s")
            NetUnit.MBPS -> scaled(value, MEGABYTE, places, "MB/s")
            NetUnit.AUTO ->
                if (value < MEGABYTE) scaled(value, KILOBYTE, 0, "KB/s") else scaled(value, MEGABYTE, places, "MB/s")
        }
    }

    /** 上下行文本对（箭头样式由 [arrow] 决定；NONE 时只给合计一行）。 */
    fun line(sample: NetSpeedSample, unit: NetUnit, decimals: Int, arrow: NetArrow): String = when (arrow) {
        NetArrow.NONE -> text(sample.totalBytesPerSec, unit, decimals)
        NetArrow.CHEVRON -> {
            val dominant = if (sample.rxBytesPerSec >= sample.txBytesPerSec) "↓" else "↑"
            dominant + text(sample.totalBytesPerSec, unit, decimals)
        }
        NetArrow.UP_DOWN -> "↓${text(sample.rxBytesPerSec, unit, decimals)} ↑${text(sample.txBytesPerSec, unit, decimals)}"
    }

    /** 空闲判定：合计低于阈值即视为空闲（hideWhenIdle 用）。 */
    fun isIdle(sample: NetSpeedSample, thresholdBytes: Long): Boolean =
        sample.totalBytesPerSec < thresholdBytes.coerceAtLeast(0)

    /** 定点四舍五入（小数点恒为 "."，本地化无关）；0 位小数同样四舍五入（1.5K → 2K）。 */
    private fun scaled(bytesPerSec: Long, unitBytes: Long, decimals: Int, suffix: String): String {
        val scale = powersOfTen[decimals.coerceIn(0, 3)]
        val rounded = (bytesPerSec * scale + unitBytes / 2) / unitBytes
        val whole = rounded / scale
        if (decimals == 0) return "$whole$suffix"
        val frac = (rounded % scale).toString().padStart(decimals, '0')
        return "$whole.$frac$suffix"
    }

    private val powersOfTen = longArrayOf(1, 10, 100, 1000)
}
