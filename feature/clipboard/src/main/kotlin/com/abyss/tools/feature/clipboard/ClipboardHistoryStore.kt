package com.abyss.tools.feature.clipboard

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * 历史单条。
 *
 * [updatedAt] = 该内容最近一次进入历史的时间（重复出现只更新时间）；
 * [pinnedAt] = 置顶时间，null 表示未置顶；[truncated] = 原文超过单条上限
 * 被截断（如实标注，不冒充完整）。
 */
@Serializable
data class ClipboardItem(
    val id: Long,
    val text: String,
    val updatedAt: Long,
    val pinnedAt: Long?,
    val truncated: Boolean,
)

/** 历史契约异常：消息即给人看的人话（页面原样上屏）。 */
class ClipboardHistoryException(message: String) : Exception(message)

/**
 * 一次记录的结果：[changed] = 历史是否发生变化（空白内容与同毫秒重复为 false），
 * [overflow] = 历史已满且全部置顶，新内容无处可放而被拒收（调用方须上屏）。
 */
data class ClipboardRecordOutcome(
    val items: List<ClipboardItem>,
    val changed: Boolean,
    val overflow: Boolean,
)

/** 落盘信封：schema 用于 fail-closed 的版本裁决，结构变更时递增。 */
@Serializable
private data class ClipboardEnvelope(
    val schema: Int,
    val items: List<ClipboardItem>,
)

/**
 * 剪贴板历史纯 JVM 内核（零 Android 依赖，可单测）：环形上限 / 连续去重 /
 * 置顶排序 / 删除 / 清空 / 序列化往返 / 坏数据拒绝。
 *
 * 所有函数都是纯函数（入参列表不被修改，返回新列表），唯一有状态的一侧
 * 是 [ClipboardHistoryFile] 的落盘。
 *
 * 契约：
 *  - **连续去重**：只与「最近一条」比较（[updatedAt] 最大者）。内容相同则不新增
 *    条目，只把时间更新为本次时间。A、B、A 视为三条（非连续的重复各自保留）；
 *  - **环形上限**：总数（含置顶）不超过 [MAX_ITEMS]，超出时淘汰最旧的**未置顶**
 *    条目。置顶条目永不自动淘汰；没有可淘汰项时新内容被拒收并如实上报
 *    （[ClipboardRecordOutcome.overflow]），绝不静默挤掉用户置顶的内容；
 *  - **时间单调**：历史内的 [ClipboardItem.updatedAt] 严格递增（系统时钟回拨时
 *    新条目的时间顺延 1 毫秒），保证「最近一条」判定与排序在时钟抖动下仍稳定；
 *    时钟没有前进时，重复内容不更新时间；
 *  - **fail-closed**：反序列化遇到任何不合约定的数据（坏 JSON / 版本不符 /
 *    未知字段 / 重复 id / 超上限 / 空文本）整体拒绝，不猜测、不部分采纳。
 */
object ClipboardHistoryStore {

    /** 环形上限（含置顶条目）。 */
    const val MAX_ITEMS = 200

    /** 落盘契约版本：结构变更时递增，其它版本的文件一律拒绝。 */
    const val SCHEMA = 1

    /** 严格解码：未知字段视为不合约定的数据（不猜测其含义）。 */
    private val json = Json { ignoreUnknownKeys = false }

    // ── 变更 ──────────────────────────────────────────────────────────

    /**
     * 记录一次剪贴板文本。文本先经 [ClipboardText.truncate] 收口（超长截断），
     * 空白内容不记录。[truncated] 为调用方已知的截断标记，与本地判定取或。
     */
    fun record(
        items: List<ClipboardItem>,
        text: String,
        truncated: Boolean,
        nowEpochMs: Long,
    ): ClipboardRecordOutcome {
        val clip = ClipboardText.truncate(text)
        val body = clip.text
        if (body.isBlank()) {
            return ClipboardRecordOutcome(items, changed = false, overflow = false)
        }
        val isTruncated = truncated || clip.truncated

        val latest = latest(items)
        if (latest != null && latest.text == body) {
            // 只有系统时间确实向前走才更新时间：同一毫秒内的重复投递（前台与后台
            // 各推一次）不产生任何变更，也就不触发落盘。
            if (nowEpochMs <= latest.updatedAt) {
                return ClipboardRecordOutcome(items, changed = false, overflow = false)
            }
            val touched = latest.copy(updatedAt = nowEpochMs)
            return ClipboardRecordOutcome(
                items = items.map { if (it.id == latest.id) touched else it },
                changed = true,
                overflow = false,
            )
        }

        val fresh = ClipboardItem(
            id = nextId(items, nowEpochMs),
            text = body,
            updatedAt = nextStamp(items, nowEpochMs),
            pinnedAt = null,
            truncated = isTruncated,
        )
        var result = items + fresh
        while (result.size > MAX_ITEMS) {
            val victim = result
                .filter { it.pinnedAt == null }
                .minWithOrNull(compareBy({ it.updatedAt }, { it.id }))
            // 没有未置顶条目可淘汰（或最旧的正是本次新条目）：历史已满，拒收。
            if (victim == null || victim.id == fresh.id) {
                return ClipboardRecordOutcome(items, changed = false, overflow = true)
            }
            result = result.filterNot { it.id == victim.id }
        }
        return ClipboardRecordOutcome(result, changed = true, overflow = false)
    }

    /** 把指定条目提到「最近一条」（更新时间），内容与置顶状态不变。 */
    fun touch(items: List<ClipboardItem>, id: Long, nowEpochMs: Long): List<ClipboardItem> {
        val stamp = nextStamp(items, nowEpochMs)
        return items.map { if (it.id == id) it.copy(updatedAt = stamp) else it }
    }

    /**
     * 置顶 / 取消置顶（幂等切换）：置顶时间取 [nowEpochMs]。
     * 内核产出的条目必须始终能通过 [validate]（否则会落盘失败），所以置顶时间
     * 与 [record] 一样保证为正数。
     */
    fun togglePin(items: List<ClipboardItem>, id: Long, nowEpochMs: Long): List<ClipboardItem> =
        items.map { item ->
            if (item.id != id) {
                item
            } else if (item.pinnedAt == null) {
                item.copy(pinnedAt = maxOf(nowEpochMs, 1L))
            } else {
                item.copy(pinnedAt = null)
            }
        }

    /** 删除单条（不存在该 id 时原样返回）。 */
    fun remove(items: List<ClipboardItem>, id: Long): List<ClipboardItem> =
        items.filterNot { it.id == id }

    /** 清空（含置顶条目）。 */
    fun clear(): List<ClipboardItem> = emptyList()

    // ── 读取 ──────────────────────────────────────────────────────────

    /** 展示序：置顶在前（最近置顶的在前），其余按最近记录在前。 */
    fun sorted(items: List<ClipboardItem>): List<ClipboardItem> {
        val pinned = items
            .filter { it.pinnedAt != null }
            .sortedWith(
                compareByDescending<ClipboardItem> { it.pinnedAt ?: Long.MIN_VALUE }
                    .thenByDescending { it.id },
            )
        val recent = items
            .filter { it.pinnedAt == null }
            .sortedWith(
                compareByDescending<ClipboardItem> { it.updatedAt }
                    .thenByDescending { it.id },
            )
        return pinned + recent
    }

    /** 关键字过滤（大小写不敏感，按原文匹配）；空白关键字等于不过滤。 */
    fun filter(items: List<ClipboardItem>, keyword: String): List<ClipboardItem> {
        val key = keyword.trim()
        if (key.isEmpty()) return items
        return items.filter { it.text.contains(key, ignoreCase = true) }
    }

    /** 最近一条（[ClipboardItem.updatedAt] 最大者；空历史返回 null）。 */
    fun latest(items: List<ClipboardItem>): ClipboardItem? =
        items.maxWithOrNull(compareBy({ it.updatedAt }, { it.id }))

    // ── 序列化（fail-closed）──────────────────────────────────────────

    /** 序列化为落盘文本（紧凑 JSON，顺序即展示序）。 */
    fun serialize(items: List<ClipboardItem>): String =
        json.encodeToString(ClipboardEnvelope.serializer(), ClipboardEnvelope(SCHEMA, items))

    /**
     * 反序列化。文件不存在由调用方处理（空历史）；本函数只认合法信封：
     * 空文本、坏 JSON、版本不符、字段缺失或类型错误、未知字段、结构性不合法
     * （重复 id / 非正时间 / 空文本 / 超上限 / 超长文本）一律 failure。
     */
    fun deserialize(raw: String): Result<List<ClipboardItem>> = runCatching {
        if (raw.isBlank()) {
            throw ClipboardHistoryException("历史文件为空，内容已损坏")
        }
        val envelope = try {
            json.decodeFromString(ClipboardEnvelope.serializer(), raw)
        } catch (e: SerializationException) {
            throw ClipboardHistoryException("历史数据损坏（不是合法的历史文件）：${summarize(e)}")
        } catch (e: IllegalArgumentException) {
            throw ClipboardHistoryException("历史数据损坏（字段类型不符）：${summarize(e)}")
        }
        if (envelope.schema != SCHEMA) {
            throw ClipboardHistoryException(
                "历史文件版本不受支持（schema=${envelope.schema}，本版本只认 $SCHEMA）",
            )
        }
        validate(envelope.items)?.let { problem ->
            throw ClipboardHistoryException("历史数据不合法：$problem")
        }
        envelope.items
    }

    /** 结构性校验：返回 null 表示合法，否则为人话问题描述。 */
    fun validate(items: List<ClipboardItem>): String? {
        if (items.size > MAX_ITEMS) {
            return "共 ${items.size} 条，超过上限 $MAX_ITEMS 条"
        }
        val seenIds = HashSet<Long>(items.size)
        items.forEachIndexed { index, item ->
            val at = "第 ${index + 1} 条"
            if (item.id <= 0L) return "$at 的 id 非正数"
            if (!seenIds.add(item.id)) return "$at 的 id 重复（${item.id}）"
            if (item.text.isBlank()) return "$at 的文本为空"
            if (item.text.length > ClipboardText.MAX_CHARS) {
                return "$at 的文本超过单条上限 ${ClipboardText.MAX_CHARS} 字符"
            }
            if (item.updatedAt <= 0L) return "$at 的记录时间非正数"
            if (item.pinnedAt != null && item.pinnedAt <= 0L) return "$at 的置顶时间非正数"
        }
        return null
    }

    // ── 内部 ──────────────────────────────────────────────────────────

    /** 新条目 id：取「本次时间」与「现有最大 id + 1」的较大者，保证唯一且递增。 */
    private fun nextId(items: List<ClipboardItem>, nowEpochMs: Long): Long =
        maxOf(nowEpochMs, (items.maxOfOrNull { it.id } ?: 0L) + 1L)

    /** 本次时间戳：不早于历史内最大时间 + 1（时钟回拨时顺延），保证严格递增。 */
    private fun nextStamp(items: List<ClipboardItem>, nowEpochMs: Long): Long =
        maxOf(nowEpochMs, (items.maxOfOrNull { it.updatedAt } ?: 0L) + 1L)

    /** 异常摘要：保留原因，截断过长的解码器输出（页面横幅放不下）。 */
    private fun summarize(e: Exception): String =
        (e.message ?: e.javaClass.simpleName).take(200)
}
