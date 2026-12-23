package com.abyss.tools.feature.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ClipboardHistoryStore 纯 JVM 内核契约（N-CLP-001）：环形上限 / 连续去重 /
 * 置顶排序 / 删除 / 清空 / 序列化往返 / 坏数据拒绝。
 */
class ClipboardHistoryStoreTest {

    private fun record(
        items: List<ClipboardItem>,
        text: String,
        nowEpochMs: Long,
        truncated: Boolean = false,
    ): List<ClipboardItem> = ClipboardHistoryStore.record(items, text, truncated, nowEpochMs).items

    private fun fill(count: Int, pinAll: Boolean = false): List<ClipboardItem> {
        var items = emptyList<ClipboardItem>()
        repeat(count) { index ->
            items = record(items, "t$index", nowEpochMs = 1_000L + index)
            if (pinAll) items = ClipboardHistoryStore.togglePin(items, items.last().id, 5_000L + index)
        }
        return items
    }

    // ── 记录与去重 ─────────────────────────────────────────────────────

    @Test
    fun `记录新内容后成为最近一条`() {
        val outcome = ClipboardHistoryStore.record(emptyList(), "hello", truncated = false, nowEpochMs = 1_000L)
        assertTrue(outcome.changed)
        assertFalse(outcome.overflow)
        val item = outcome.items.single()
        assertEquals("hello", item.text)
        assertEquals(1_000L, item.updatedAt)
        assertNull(item.pinnedAt)
        assertFalse(item.truncated)
    }

    @Test
    fun `连续重复内容只记一次并更新时间`() {
        val first = record(emptyList(), "a", nowEpochMs = 1_000L)
        val outcome = ClipboardHistoryStore.record(first, "a", truncated = false, nowEpochMs = 2_000L)
        assertTrue(outcome.changed)
        assertEquals(1, outcome.items.size)
        assertEquals(first.single().id, outcome.items.single().id)
        assertEquals(2_000L, outcome.items.single().updatedAt)
    }

    @Test
    fun `同一毫秒内的重复内容不产生变更`() {
        val first = record(emptyList(), "a", nowEpochMs = 1_000L)
        val outcome = ClipboardHistoryStore.record(first, "a", truncated = false, nowEpochMs = 1_000L)
        assertFalse(outcome.changed)
        assertEquals(first, outcome.items)
    }

    @Test
    fun `非连续的重复内容各自保留`() {
        var items = record(emptyList(), "a", nowEpochMs = 1_000L)
        items = record(items, "b", nowEpochMs = 2_000L)
        items = record(items, "a", nowEpochMs = 3_000L)
        assertEquals(3, items.size)
        assertEquals(listOf("a", "b", "a"), items.sortedBy { it.updatedAt }.map { it.text })
    }

    @Test
    fun `重复内容命中已置顶的最近一条时保持置顶`() {
        var items = record(emptyList(), "a", nowEpochMs = 1_000L)
        items = ClipboardHistoryStore.togglePin(items, items.single().id, 1_500L)
        items = record(items, "a", nowEpochMs = 2_000L)
        val item = items.single()
        assertEquals(2_000L, item.updatedAt)
        assertEquals(1_500L, item.pinnedAt)
    }

    @Test
    fun `空白内容不记录`() {
        val base = record(emptyList(), "a", nowEpochMs = 1_000L)
        listOf("", "   ", "\n\t", "　 ").forEach { blank ->
            val outcome = ClipboardHistoryStore.record(base, blank, truncated = false, nowEpochMs = 2_000L)
            assertFalse("空白内容不应记录: [$blank]", outcome.changed)
            assertEquals(base, outcome.items)
        }
    }

    @Test
    fun `系统时钟回拨时记录时间仍单调递增且去重不失效`() {
        // 已有记录时间 5_000，随后系统时钟回拨到 100：新条目时间顺延为 5_001。
        val base = record(emptyList(), "a", nowEpochMs = 5_000L)
        val items = record(base, "b", nowEpochMs = 100L)
        assertEquals(5_001L, items.maxOf { it.updatedAt })
        // 回拨后同一内容再次到达（前台 + 后台各推一次）：仍只保留一条。
        val deduped = record(items, "b", nowEpochMs = 100L)
        assertEquals(2, deduped.size)
    }

    @Test
    fun `时钟异常时内核产出的时间仍为正数且可落盘`() {
        var items = ClipboardHistoryStore.record(emptyList(), "a", truncated = false, nowEpochMs = 0L).items
        items = ClipboardHistoryStore.togglePin(items, items.single().id, nowEpochMs = 0L)
        val item = items.single()
        assertEquals(1L, item.id)
        assertEquals(1L, item.updatedAt)
        assertEquals(1L, item.pinnedAt)
        assertNull(ClipboardHistoryStore.validate(items))
    }

    @Test
    fun `超过单条上限的文本被截断并标记`() {
        val longText = "x".repeat(ClipboardText.MAX_CHARS + 10)
        val outcome = ClipboardHistoryStore.record(emptyList(), longText, truncated = false, nowEpochMs = 1_000L)
        val item = outcome.items.single()
        assertEquals(ClipboardText.MAX_CHARS, item.text.length)
        assertTrue(item.truncated)
    }

    // ── 环形上限 ───────────────────────────────────────────────────────

    @Test
    fun `超过上限时淘汰最旧的未置顶条目`() {
        val full = fill(ClipboardHistoryStore.MAX_ITEMS)
        assertEquals(ClipboardHistoryStore.MAX_ITEMS, full.size)
        val items = record(full, "new", nowEpochMs = 100_000L)
        assertEquals(ClipboardHistoryStore.MAX_ITEMS, items.size)
        assertTrue(items.any { it.text == "new" })
        assertFalse("最旧的一条应被淘汰", items.any { it.text == "t0" })
        assertTrue(items.any { it.text == "t1" })
    }

    @Test
    fun `置顶条目不会被自动淘汰`() {
        val full = fill(ClipboardHistoryStore.MAX_ITEMS)
        // 把最旧的三条置顶：满员后新增，淘汰的应是最旧的未置顶条目（t3）。
        val pinned = full
            .filter { it.text in setOf("t0", "t1", "t2") }
            .fold(full) { acc, item -> ClipboardHistoryStore.togglePin(acc, item.id, 9_000L) }
        val items = record(pinned, "new", nowEpochMs = 100_000L)
        assertEquals(ClipboardHistoryStore.MAX_ITEMS, items.size)
        listOf("t0", "t1", "t2", "new").forEach { kept ->
            assertTrue("置顶条目或新条目应保留: $kept", items.any { it.text == kept })
        }
        assertFalse(items.any { it.text == "t3" })
    }

    @Test
    fun `全部置顶时新内容被拒收并如实上报`() {
        val pinnedAll = fill(ClipboardHistoryStore.MAX_ITEMS, pinAll = true)
        val outcome = ClipboardHistoryStore.record(pinnedAll, "new", truncated = false, nowEpochMs = 100_000L)
        assertTrue(outcome.overflow)
        assertFalse(outcome.changed)
        assertEquals(pinnedAll, outcome.items)
    }

    // ── 排序 / 置顶 / 删除 / 过滤 ─────────────────────────────────────

    @Test
    fun `置顶条目排在最前且最近置顶在前`() {
        var items = record(emptyList(), "a", nowEpochMs = 1_000L)
        items = record(items, "b", nowEpochMs = 2_000L)
        items = record(items, "c", nowEpochMs = 3_000L)
        items = ClipboardHistoryStore.togglePin(items, items.first { it.text == "a" }.id, 10_000L)
        items = ClipboardHistoryStore.togglePin(items, items.first { it.text == "b" }.id, 11_000L)
        assertEquals(listOf("b", "a", "c"), ClipboardHistoryStore.sorted(items).map { it.text })
    }

    @Test
    fun `未置顶条目按最近记录在前`() {
        var items = record(emptyList(), "a", nowEpochMs = 1_000L)
        items = record(items, "b", nowEpochMs = 2_000L)
        items = record(items, "c", nowEpochMs = 3_000L)
        assertEquals(listOf("c", "b", "a"), ClipboardHistoryStore.sorted(items).map { it.text })
    }

    @Test
    fun `置顶与取消置顶来回切换`() {
        val base = record(emptyList(), "a", nowEpochMs = 1_000L)
        val pinned = ClipboardHistoryStore.togglePin(base, base.single().id, 7_000L)
        assertEquals(7_000L, pinned.single().pinnedAt)
        val unpinned = ClipboardHistoryStore.togglePin(pinned, pinned.single().id, 8_000L)
        assertNull(unpinned.single().pinnedAt)
        assertEquals(base, unpinned)
    }

    @Test
    fun `删除单条与清空`() {
        var items = record(emptyList(), "a", nowEpochMs = 1_000L)
        items = record(items, "b", nowEpochMs = 2_000L)
        val idA = items.first { it.text == "a" }.id
        assertEquals(listOf("b"), ClipboardHistoryStore.remove(items, idA).map { it.text })
        // 不存在的 id：原样返回
        assertEquals(items, ClipboardHistoryStore.remove(items, -1L))
        assertTrue(ClipboardHistoryStore.clear().isEmpty())
    }

    @Test
    fun `关键字过滤大小写不敏感且空白关键字不过滤`() {
        var items = record(emptyList(), "Hello World", nowEpochMs = 1_000L)
        items = record(items, "命令行", nowEpochMs = 2_000L)
        assertEquals(listOf("Hello World"), ClipboardHistoryStore.filter(items, "hello").map { it.text })
        assertEquals(listOf("命令行"), ClipboardHistoryStore.filter(items, "令行").map { it.text })
        assertEquals(items, ClipboardHistoryStore.filter(items, "   "))
        assertTrue(ClipboardHistoryStore.filter(items, "不存在").isEmpty())
    }

    @Test
    fun `复制回剪贴板把条目提到最前`() {
        var items = record(emptyList(), "a", nowEpochMs = 1_000L)
        items = record(items, "b", nowEpochMs = 2_000L)
        val idA = items.first { it.text == "a" }.id
        val touched = ClipboardHistoryStore.touch(items, idA, nowEpochMs = 3_000L)
        assertEquals(listOf("a", "b"), ClipboardHistoryStore.sorted(touched).map { it.text })
        assertEquals(3_000L, touched.first { it.id == idA }.updatedAt)
        assertEquals(items.first { it.id == idA }.text, touched.first { it.id == idA }.text)
    }

    // ── 序列化往返与 fail-closed ───────────────────────────────────────

    @Test
    fun `序列化与反序列化往返一致`() {
        var items = record(emptyList(), "a", nowEpochMs = 1_000L)
        items = record(items, "换行\n文本 \"引号\" 反斜杠 \\", nowEpochMs = 2_000L)
        items = record(items, "x".repeat(ClipboardText.MAX_CHARS + 1), nowEpochMs = 3_000L)
        items = ClipboardHistoryStore.togglePin(items, items.first { it.text == "a" }.id, 4_000L)
        val raw = ClipboardHistoryStore.serialize(items)
        assertEquals(items, ClipboardHistoryStore.deserialize(raw).getOrThrow())
    }

    @Test
    fun `序列化显式写出未置顶的空值`() {
        val items = record(emptyList(), "a", nowEpochMs = 1_000L)
        val raw = ClipboardHistoryStore.serialize(items)
        assertTrue(raw.contains("\"schema\":${ClipboardHistoryStore.SCHEMA}"))
        assertTrue(raw.contains("\"pinnedAt\":null"))
        assertTrue(raw.contains("\"truncated\":false"))
    }

    @Test
    fun `空历史往返得到空列表`() {
        val raw = ClipboardHistoryStore.serialize(emptyList())
        assertTrue(ClipboardHistoryStore.deserialize(raw).getOrThrow().isEmpty())
    }

    @Test
    fun `坏 JSON 被整体拒绝`() {
        listOf("{not json", "[]", "{\"items\":", "{\"schema\":1,\"items\":{}}").forEach { raw ->
            val result = ClipboardHistoryStore.deserialize(raw)
            assertTrue("应拒绝: $raw", result.isFailure)
        }
    }

    @Test
    fun `空文件内容被拒绝`() {
        listOf("", "   ", "\n").forEach { raw ->
            val failure = ClipboardHistoryStore.deserialize(raw).exceptionOrNull()
            assertTrue("应拒绝空白: [$raw]", failure is ClipboardHistoryException)
            assertTrue(failure!!.message!!.contains("为空"))
        }
    }

    @Test
    fun `版本不符的历史被拒绝`() {
        val raw = ClipboardHistoryStore.serialize(record(emptyList(), "a", nowEpochMs = 1_000L))
            .replace("\"schema\":${ClipboardHistoryStore.SCHEMA}", "\"schema\":99")
        val failure = ClipboardHistoryStore.deserialize(raw).exceptionOrNull()
        assertTrue(failure is ClipboardHistoryException)
        assertTrue(failure!!.message!!.contains("版本不受支持"))
    }

    @Test
    fun `未知字段被拒绝`() {
        val raw = ClipboardHistoryStore.serialize(record(emptyList(), "a", nowEpochMs = 1_000L))
            .replace("\"schema\":", "\"extra\":1,\"schema\":")
        assertTrue(ClipboardHistoryStore.deserialize(raw).isFailure)
    }

    @Test
    fun `条目缺字段被拒绝`() {
        val raw = """{"schema":1,"items":[{"id":1,"text":"a","updatedAt":1,"pinnedAt":null}]}"""
        assertTrue(ClipboardHistoryStore.deserialize(raw).isFailure)
    }

    @Test
    fun `结构不合法的历史被拒绝`() {
        val cases = mapOf(
            "重复 id" to """{"schema":1,"items":[${item(1, "a", 1)},${item(1, "b", 2)}]}""",
            "空文本" to """{"schema":1,"items":[${item(1, "  ", 1)}]}""",
            "非正时间" to """{"schema":1,"items":[${item(1, "a", 0)}]}""",
            "非正置顶时间" to """{"schema":1,"items":[${item(1, "a", 1, pinnedAt = -5)}]}""",
            "非正 id" to """{"schema":1,"items":[${item(0, "a", 1)}]}""",
        )
        cases.forEach { (name, raw) ->
            val failure = ClipboardHistoryStore.deserialize(raw).exceptionOrNull()
            assertTrue("应拒绝 $name", failure is ClipboardHistoryException)
            assertTrue("$name 应给人话", failure!!.message!!.contains("不合法"))
        }
    }

    @Test
    fun `超过上限或单条超长的历史被拒绝`() {
        val overCount = ClipboardHistoryStore.serialize(
            (1..ClipboardHistoryStore.MAX_ITEMS + 1).map { id -> ClipboardItem(id.toLong(), "a", id.toLong(), null, false) },
        )
        assertTrue(ClipboardHistoryStore.deserialize(overCount).isFailure)

        val overLength = ClipboardHistoryStore.serialize(
            listOf(ClipboardItem(1L, "x".repeat(ClipboardText.MAX_CHARS + 1), 1L, null, true)),
        )
        val failure = ClipboardHistoryStore.deserialize(overLength).exceptionOrNull()
        assertTrue(failure!!.message!!.contains("超过单条上限"))
    }

    private fun item(id: Long, text: String, updatedAt: Long, pinnedAt: Long? = null): String {
        val pinned = if (pinnedAt == null) "null" else pinnedAt.toString()
        return """{"id":$id,"text":"$text","updatedAt":$updatedAt,"pinnedAt":$pinned,"truncated":false}"""
    }
}
