package com.abyss.tools.core.update

/**
 * 下载实时吞吐计量（纯 JVM 可单测）：由进度回调 `(read, total)` 驱动，
 * 250 ms 节流 + EWMA 平滑，给用户展示「补丁 / 整包实际下载速度」，
 * 与测速页 [formatMirrorSpeed] 共用同一单位口径。
 *
 * 断点续传导致 read 回退（换镜像从零重下）时自动重新基准，绝不出现负速度。
 */
class DownloadSpeedMeter(
    private val minIntervalNs: Long = 250_000_000L,
    private val clockNs: () -> Long = System::nanoTime,
) {
    private var lastBytes = 0L
    private var lastAtNs = 0L
    private var smoothedBps = -1L

    /** 每次下载 / 换跳开始时重置。 */
    fun reset() {
        lastBytes = 0L
        lastAtNs = 0L
        smoothedBps = -1L
    }

    /** @return 平滑吞吐（字节/秒）；首个时间窗内样本不足返回 null。 */
    fun onProgress(readBytes: Long): Long? {
        val now = clockNs()
        if (lastAtNs == 0L || readBytes < lastBytes) {
            lastBytes = readBytes
            lastAtNs = now
            return null
        }
        val dt = now - lastAtNs
        if (dt < minIntervalNs) return smoothedBps.takeIf { it >= 0 }
        val instant = (readBytes - lastBytes) * 1_000_000_000L / dt
        smoothedBps = if (smoothedBps < 0) instant else (smoothedBps * 6 + instant * 4) / 10
        lastBytes = readBytes
        lastAtNs = now
        return smoothedBps
    }
}
