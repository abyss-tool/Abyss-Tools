package com.abyss.tools.feature.downloader.engine

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DL-005 —— 限速桶运行中改速率（场景切换不重开任务）。
 */
class RateLimiterTest {

    @Test
    fun `不限速桶零等待透传`() = runBlocking {
        val limiter = RateLimiter(0L)
        assertTrue(limiter.unlimited)
        val start = System.currentTimeMillis()
        limiter.acquire(4 * 1024 * 1024)
        assertTrue("不限速应立即放行", System.currentTimeMillis() - start < 200)
    }

    @Test
    fun `updateBps 从 0 收紧后立刻生效`() = runBlocking {
        val limiter = RateLimiter(0L)
        limiter.acquire(64 * 1024) // 原本不限速，瞬间通过
        limiter.updateBps(128L * 1024)
        assertEquals(128L * 1024, limiter.currentBps)
        // 桶容量 = 1 秒配额 128 KiB：先花掉 128 KiB，再花 128 KiB 必须等 ~1s
        val start = System.currentTimeMillis()
        limiter.acquire(128 * 1024)
        val first = System.currentTimeMillis()
        limiter.acquire(128 * 1024)
        val elapsed = System.currentTimeMillis() - start
        assertTrue("收紧前 128 KiB 应基本瞬时（实际 ${first - start}ms）", first - start < 200)
        assertTrue("收紧后 128 KiB 至少等 ~1s（实际 ${elapsed}ms）", elapsed >= 700)
    }

    @Test
    fun `updateBps 归零立即放行正在等待的 acquire`() = runBlocking {
        val limiter = RateLimiter(8L * 1024) // 8 KiB/s：1 MiB 要等 ~128s
        val job = async { limiter.acquire(1024 * 1024) }
        delay(60)
        limiter.updateBps(0L)
        assertTrue(limiter.unlimited)
        withTimeout(1500) { job.await() }
        assertEquals(0L, limiter.currentBps)
    }

    @Test
    fun `updateBps 放开后速率提高`() = runBlocking {
        val limiter = RateLimiter(64L * 1024)
        limiter.acquire(64 * 1024) // 花光初始配额
        limiter.updateBps(512L * 1024)
        val start = System.currentTimeMillis()
        limiter.acquire(128 * 1024) // 按新速率 512 KiB/s 只需 ~250ms（按旧速率要 2s）
        val elapsed = System.currentTimeMillis() - start
        assertTrue("按新速率应在 1s 内完成（实际 ${elapsed}ms）", elapsed < 1000)
    }
}