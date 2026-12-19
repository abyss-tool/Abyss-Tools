package com.abyss.tools.feature.downloader.engine

import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * N-DL-001 FR-007 —— 双粒度限速（上游 FR-DL-04 两个独立旋钮同构）：
 * 全局限速与单任务限速各持一个桶（`0 = 不限速`）。
 *
 * 令牌桶：容量 = 1 秒配额（burst 上界），按字节取令牌；不足则按缺口
 * 分片等待 —— 下载 worker 在缓冲区粒度（64 KiB）上调用 [acquire]。
 * 等待发生在锁外（Mutex 只护余额结算，不跨 delay 持有）。
 *
 * N-DL-005：支持运行中改速率（[updateBps]）—— 蜂窝 / 省电场景切换时
 * 正在跑的任务限速器**就地**收紧或放开，不打断在途连接、不重开任务。
 */
class RateLimiter(bytesPerSecond: Long) {

    @Volatile
    private var bps: Long = bytesPerSecond.coerceAtLeast(0L)
    private var capacity: Long = if (bps > 0L) bps else Long.MAX_VALUE

    private var tokens: Double = capacity.toDouble()
    private var lastRefillNanos: Long = System.nanoTime()
    private val mutex = Mutex()

    /** 限速桶是否为透传（0 = 不限速，调用零开销）。 */
    val unlimited: Boolean get() = bps == 0L

    /** 当前速率（字节/秒；0 = 不限速）。 */
    val currentBps: Long get() = bps

    /**
     * N-DL-005：运行中改限速（`0 = 放开`）。只写期望速率，桶容量与余额在下一轮
     * [acquire] 的锁内就地收敛 —— 非挂起、无锁，可从任意线程（系统回调 / UI）调用。
     * 收紧时余额被压到新容量上界（不攒超额 burst）；放开后正在等待的 acquire 立即返回。
     */
    fun updateBps(bytesPerSecond: Long) {
        bps = bytesPerSecond.coerceAtLeast(0L)
    }

    /** 挂起获取 bytes 个令牌（不足时分片 delay 补齐；bps>0 保证有穷等待）。 */
    suspend fun acquire(bytes: Int) {
        if (bytes <= 0) return
        var remaining = bytes.toLong()
        while (remaining > 0) {
            var waitMs = 0L
            var released = false
            mutex.withLock {
                val rate = bps
                if (rate <= 0L) {
                    released = true
                    return@withLock
                }
                // 速率变了：桶容量紧跟新速率（收紧时把旧余额压到新上界）
                if (rate != capacity) {
                    capacity = rate
                    if (tokens > capacity.toDouble()) tokens = capacity.toDouble()
                }
                refill(rate)
                if (tokens >= 1.0) {
                    val take = min(remaining.toDouble(), tokens).toLong().coerceAtLeast(1L)
                    tokens -= take
                    remaining -= take
                } else {
                    // 等到至少能取 1 字节
                    val needNanos = ((1.0 - tokens) / rate * 1_000_000_000.0)
                        .toLong()
                        .coerceAtLeast(1_000_000L)
                    waitMs = (needNanos / 1_000_000L).coerceAtLeast(1L)
                }
            }
            if (released) return
            if (waitMs > 0L) delay(waitMs)
        }
    }

    private fun refill(rate: Long) {
        val now = System.nanoTime()
        val elapsed = now - lastRefillNanos
        if (elapsed > 0) {
            tokens = min(capacity.toDouble(), tokens + elapsed / 1_000_000_000.0 * rate)
            lastRefillNanos = now
        }
    }
}