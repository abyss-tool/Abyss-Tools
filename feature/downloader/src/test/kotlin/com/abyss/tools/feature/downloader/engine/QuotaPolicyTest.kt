package com.abyss.tools.feature.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DL-007 —— 容量配额 LRU 纯策略（顺序 / 保护 / 固定占用 / 0=不限 / 确定性）。
 */
class QuotaPolicyTest {

    private fun e(id: String, bytes: Long, at: Long) = QuotaPolicy.QuotaEntry(id, bytes, at)

    @Test
    fun `配额为 0 表示不限不清理`() {
        val entries = listOf(e("a", 100, 1), e("b", 100, 2))
        assertTrue(QuotaPolicy.evictions(entries, 0, 0L, emptySet()).isEmpty())
        assertTrue(QuotaPolicy.evictions(entries, 500, -1L, emptySet()).isEmpty())
    }

    @Test
    fun `未超配额不清理`() {
        val entries = listOf(e("a", 500, 1), e("b", 500, 2))
        assertTrue(QuotaPolicy.evictions(entries, 0, 1000L, emptySet()).isEmpty())
    }

    @Test
    fun `超配额按最久未用升序清到配额内`() {
        val entries = listOf(e("c", 400, 30), e("a", 400, 10), e("b", 400, 20))
        // 总 1200，配额 700 → 清 a(400)→800 仍超 → 清 b(400)→400 ✓；c 不动
        assertEquals(listOf("a", "b"), QuotaPolicy.evictions(entries, 0, 700L, emptySet()))
        // 配额 800 → 清 a 即可
        assertEquals(listOf("a"), QuotaPolicy.evictions(entries, 0, 800L, emptySet()))
    }

    @Test
    fun `受保护条目计入总量但永不被清`() {
        val entries = listOf(e("a", 500, 1), e("b", 500, 2), e("c", 500, 3))
        // 配额 600：a、b 可清，c 受保护 → 清 a → 1000 超 → 清 b → 500 ✓
        assertEquals(listOf("a", "b"), QuotaPolicy.evictions(entries, 0, 600L, setOf("c")))
        // 配额 900：清 a 后 1000 仍超（b+c）→ 清 b → 500
        assertEquals(listOf("a", "b"), QuotaPolicy.evictions(entries, 0, 900L, setOf("c")))
        // 配额 1100：清 a 即可
        assertEquals(listOf("a"), QuotaPolicy.evictions(entries, 0, 1100L, setOf("c")))
    }

    @Test
    fun `不可清理的固定占用计入总量`() {
        val entries = listOf(e("a", 400, 1), e("b", 400, 2))
        // 固定占用 500 + 800 = 1300；配额 1000 → 清 a → 900 ✓
        assertEquals(listOf("a"), QuotaPolicy.evictions(entries, 500, 1000L, emptySet()))
        // 固定占用单独就超配额 → 可清的全部清掉，仍超如实保留
        assertEquals(listOf("a", "b"), QuotaPolicy.evictions(entries, 2000, 1000L, emptySet()))
    }

    @Test
    fun `同刻按 taskId 升序确定性`() {
        val entries = listOf(e("t2", 100, 5), e("t1", 100, 5), e("t3", 100, 5))
        assertEquals(listOf("t1", "t2"), QuotaPolicy.evictions(entries, 0, 100L, emptySet()))
    }

    @Test
    fun `全部受保护时无可清理`() {
        val entries = listOf(e("a", 900, 1))
        assertTrue(QuotaPolicy.evictions(entries, 0, 100L, setOf("a")).isEmpty())
    }
}