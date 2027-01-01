package com.abyss.tools.feature.filemgr

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 批量操作的冲突决策与汇总（纯 JVM）。
 */
class FileMgrBatchTest {

    private suspend fun decide(resolver: ConflictResolver, names: List<String>, answers: Map<String, ConflictChoice>): List<Pair<String, ConflictChoice>> =
        names.map { name ->
            name to resolver.resolve(name) { prompted -> answers.getValue(prompted) }
        }

    @Test
    fun `应用到全部时整批沿用首个决策且不再回调`() = runBlocking {
        val resolver = ConflictResolver(first = ConflictChoice.OVERWRITE, applyToAll = true)
        // answers 为空：一旦回调就会 getOrElse 抛错，证明没有回调。
        val decisions = decide(resolver, listOf("a", "b", "c"), emptyMap())
        assertEquals(
            listOf("a" to ConflictChoice.OVERWRITE, "b" to ConflictChoice.OVERWRITE, "c" to ConflictChoice.OVERWRITE),
            decisions,
        )
    }

    @Test
    fun `未应用到全部时只有首个冲突用首个决策其余逐个回调`() = runBlocking {
        val resolver = ConflictResolver(first = ConflictChoice.SKIP, applyToAll = false)
        val decisions = decide(
            resolver,
            listOf("a", "b", "c"),
            mapOf("b" to ConflictChoice.RENAME, "c" to ConflictChoice.OVERWRITE),
        )
        assertEquals(
            listOf("a" to ConflictChoice.SKIP, "b" to ConflictChoice.RENAME, "c" to ConflictChoice.OVERWRITE),
            decisions,
        )
    }

    @Test
    fun `没有首个决策时每次冲突都回调`() = runBlocking {
        val resolver = ConflictResolver(first = null, applyToAll = true)
        val decisions = decide(resolver, listOf("a", "b"), mapOf("a" to ConflictChoice.SKIP, "b" to ConflictChoice.SKIP))
        assertEquals(listOf("a" to ConflictChoice.SKIP, "b" to ConflictChoice.SKIP), decisions)
    }

    @Test
    fun `首个决策为取消时立即传播且不再回调`() = runBlocking {
        for (applyToAll in listOf(false, true)) {
            val resolver = ConflictResolver(first = ConflictChoice.CANCEL, applyToAll = applyToAll)
            val decisions = decide(resolver, listOf("a", "b", "c"), emptyMap())
            assertEquals(
                listOf("a" to ConflictChoice.CANCEL, "b" to ConflictChoice.CANCEL, "c" to ConflictChoice.CANCEL),
                decisions,
            )
        }
    }

    @Test
    fun `回调返回取消后固定为取消不再回调`() = runBlocking {
        val resolver = ConflictResolver(first = null, applyToAll = false)
        val decisions = decide(resolver, listOf("a", "b", "c"), mapOf("a" to ConflictChoice.CANCEL))
        assertEquals(
            listOf("a" to ConflictChoice.CANCEL, "b" to ConflictChoice.CANCEL, "c" to ConflictChoice.CANCEL),
            decisions,
        )
    }

    @Test
    fun `批量汇总按成功失败计数`() {
        val report = BatchReport(
            items = listOf(
                BatchItemResult("a", ok = true),
                BatchItemResult("b", ok = false, reason = "目标只读"),
                BatchItemResult("c", ok = true),
                BatchItemResult("d", ok = true),
                BatchItemResult("e", ok = false, reason = "已存在"),
            ),
        )
        assertEquals(3, report.okCount)
        assertEquals(2, report.failedCount)
        assertEquals("成功 3 项，失败 2 项", report.summary())
        assertEquals("成功 0 项，失败 0 项", BatchReport(emptyList()).summary())
    }
}
