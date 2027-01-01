package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurRegistryAuthor
import com.abyss.tools.core.anur.AnurRegistryDownload
import com.abyss.tools.core.anur.AnurRegistryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模块仓库页签的检索与分类（纯函数）：多词全命中、搜索面覆盖能力人话说明与分类中文名、
 * 分类只列当前目录里有的、大小 / 日期的人话格式不随系统语言漂。
 */
class AnurStoreFilterTest {

    private fun entry(
        id: String,
        name: String,
        category: String,
        summary: String = "摘要",
        caps: List<String> = listOf("ui.toast"),
        author: String = "作者",
        description: String? = null,
    ) = AnurRegistryEntry(
        id = id, name = name, version = "1.0.0", kind = "tool", category = category, summary = summary,
        description = description,
        author = AnurRegistryAuthor(author, "ed25519:l44gPDN+JlziEeotLQa+XaPdNY1yLw1Wgci6SjPSzMc="),
        capabilities = caps, risk = "L0", minApp = "0.12.80", official = false, builtin = false,
        source = "https://github.com/example/demo",
        download = AnurRegistryDownload("https://github.com/example/demo/releases/download/v1/demo-1.0.0.anur", "a".repeat(64), 2048),
        publishedAt = "2027-01-01",
    )

    private fun item(entry: AnurRegistryEntry, installedVersion: String? = null) =
        AnurStoreItem(entry, installedVersion, updateAvailable = false)

    private val items = listOf(
        item(entry("abyss.sample.perfmode", "一键提速", "performance", caps = listOf("settings.global.write", "ui.toast"))),
        item(entry("abyss.sample.battery", "电量播报", "battery", caps = listOf("device.status", "ui.notify"))),
        item(entry("com.example.freezer", "应用冻结", "system", caps = listOf("pkg.freeze", "pkg.list"), author = "极客老王")),
        item(entry("com.example.notes", "笔记", "data", summary = "纯本地笔记", description = "带 Markdown 渲染", author = "Note Lab")),
    )

    @Test
    fun `空查询空分类返回全部，顺序不变`() {
        assertEquals(items, AnurStoreFilter.apply(items, "", AnurStoreFilter.ALL))
        assertEquals(items, AnurStoreFilter.apply(items, "   ", AnurStoreFilter.ALL))
    }

    @Test
    fun `分类只列当前目录里有的，顺序按能力表声明序，「全部」不在其中`() {
        assertEquals(listOf("system", "performance", "battery", "data"), AnurStoreFilter.categories(items))
        assertEquals(listOf("battery"), AnurStoreFilter.categories(items.filter { it.entry.category == "battery" }))
        assertTrue(AnurStoreFilter.categories(emptyList()).isEmpty())
        assertEquals("全部", AnurStoreFilter.categoryLabel(AnurStoreFilter.ALL))
        assertEquals("性能", AnurStoreFilter.categoryLabel("performance"))
        assertEquals("自定义", AnurStoreFilter.categoryLabel("自定义"))
    }

    @Test
    fun `分类筛选只留该分类，且与搜索叠加`() {
        assertEquals(listOf("com.example.freezer"), AnurStoreFilter.apply(items, "", "system").map { it.entry.id })
        assertEquals(listOf("abyss.sample.battery"), AnurStoreFilter.apply(items, "电量", "battery").map { it.entry.id })
        assertTrue(AnurStoreFilter.apply(items, "电量", "system").isEmpty())
    }

    @Test
    fun `搜索面：名称、简介、说明、id、作者、分类中文名、能力标签与人话说明，大小写不敏感`() {
        assertEquals(listOf("abyss.sample.perfmode"), AnurStoreFilter.apply(items, "提速", "").map { it.entry.id })
        assertEquals(listOf("com.example.notes"), AnurStoreFilter.apply(items, "markdown", "").map { it.entry.id })
        assertEquals(listOf("com.example.notes"), AnurStoreFilter.apply(items, "渲染", "").map { it.entry.id })
        assertEquals(listOf("com.example.freezer"), AnurStoreFilter.apply(items, "COM.EXAMPLE.FREEZER", "").map { it.entry.id })
        assertEquals(listOf("com.example.freezer"), AnurStoreFilter.apply(items, "老王", "").map { it.entry.id })
        assertEquals(listOf("abyss.sample.battery"), AnurStoreFilter.apply(items, "电池", "").map { it.entry.id })
        // 能力人话说明：「冻结一个应用（挂起）」
        assertEquals(listOf("com.example.freezer"), AnurStoreFilter.apply(items, "冻结", "").map { it.entry.id })
        // 能力标签原文
        assertEquals(listOf("abyss.sample.perfmode"), AnurStoreFilter.apply(items, "settings.global.write", "").map { it.entry.id })
        // 作者名大小写不敏感
        assertEquals(listOf("com.example.notes"), AnurStoreFilter.apply(items, "note lab", "").map { it.entry.id })
    }

    @Test
    fun `多词以空格分开，全部命中才算`() {
        assertEquals(listOf("com.example.freezer"), AnurStoreFilter.apply(items, "应用 冻结", "").map { it.entry.id })
        assertTrue(AnurStoreFilter.apply(items, "应用 电池", "").isEmpty())
        assertTrue(AnurStoreFilter.apply(items, "不存在的词", "").isEmpty())
        assertFalse(AnurStoreFilter.matches(items[0], "zzz", AnurStoreFilter.ALL))
    }

    @Test
    fun `大小与日期的人话格式`() {
        assertEquals("512 字节", AnurStoreFilter.formatSize(512))
        assertEquals("5.2 KB", AnurStoreFilter.formatSize(5321))
        assertEquals("3.0 KB", AnurStoreFilter.formatSize(3072))
        assertEquals("1.50 MB", AnurStoreFilter.formatSize(1_572_864))
        assertEquals("2026-12-19", AnurStoreFilter.formatDate("2026-12-19T00:00:00Z"))
        assertEquals("昨天", AnurStoreFilter.formatDate("昨天"))
        assertEquals("工具", AnurStoreFilter.kindLabel("tool"))
        assertEquals("玩具", AnurStoreFilter.kindLabel("toy"))
        assertEquals("游戏", AnurStoreFilter.kindLabel("game"))
    }
}
