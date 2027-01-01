package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurRegistryEntry
import com.abyss.tools.core.anur.AnurRegistryPolicy
import java.util.Locale

/**
 * 模块仓库页签的检索与分类（FEAT-048 §8）：纯函数，界面只拿结果渲染。
 *  - 搜索：名称 / 简介 / id / 作者名，大小写不敏感，多词以空格分开、全部命中才算；
 *  - 分类：`AnurRegistryPolicy.CATEGORIES` 的十个固定分类 + 「全部」；界面只列出当前目录里
 *    实际出现的分类，不摆空选项。
 */
internal object AnurStoreFilter {

    /** 「全部」的哨兵值（空串不会与任何合法分类重名）。 */
    const val ALL: String = ""

    private val LABELS = mapOf(
        "system" to "系统",
        "performance" to "性能",
        "battery" to "电池",
        "network" to "网络",
        "media" to "媒体",
        "automation" to "自动化",
        "data" to "数据",
        "dev" to "开发",
        "toy" to "玩具",
        "game" to "游戏",
    )

    fun categoryLabel(category: String): String = if (category == ALL) "全部" else LABELS[category] ?: category

    fun kindLabel(kind: String): String = when (kind) {
        "toy" -> "玩具"
        "game" -> "游戏"
        else -> "工具"
    }

    /** 包体大小的人话（< 1 KiB 按字节，< 1 MiB 一位小数 KB，否则两位小数 MB；小数点固定用英文，不随系统语言漂）。 */
    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes 字节"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024))
    }

    /** ISO 时间戳（`2026-12-19T00:00:00Z`）只取日期；形态不对就原样显示。 */
    fun formatDate(iso: String): String = if (DATE_PREFIX.matches(iso)) iso.substring(0, 10) else iso

    private val DATE_PREFIX = Regex("^\\d{4}-\\d{2}-\\d{2}(T.*)?$")

    /** 当前目录里出现的分类，按 [AnurRegistryPolicy.CATEGORIES] 的声明顺序排列（不在表里的一律没有）。 */
    fun categories(items: List<AnurStoreItem>): List<String> =
        AnurRegistryPolicy.CATEGORIES.filter { c -> items.any { it.entry.category == c } }

    fun apply(items: List<AnurStoreItem>, query: String, category: String): List<AnurStoreItem> =
        items.filter { matches(it, query, category) }

    fun matches(item: AnurStoreItem, query: String, category: String): Boolean {
        if (category != ALL && item.entry.category != category) return false
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = haystack(item.entry)
        return words.all { it in haystack }
    }

    /** 搜索面：名称 / 简介 / 说明 / id / 作者 / 分类中文名 / 能力标签及其人话说明（「冻结」「音量」也能搜到）。 */
    private fun haystack(entry: AnurRegistryEntry): String =
        (
            listOf(entry.name, entry.summary, entry.description.orEmpty(), entry.id, entry.author.name, categoryLabel(entry.category)) +
                entry.capabilities.flatMap { listOf(it, AnurRiskTags.summaryOf(it)) }
            ).joinToString("\n")
            .lowercase()
}
