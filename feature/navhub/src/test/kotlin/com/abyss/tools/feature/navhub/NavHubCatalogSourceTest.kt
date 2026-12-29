package com.abyss.tools.feature.navhub

import com.abyss.tools.core.common.ToolCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 导航底座与工具目录同源断言（N-ENG-012 补测试批次 —— 登记台账指引
 * 「路由表一致性单测（与 ToolCatalog 同源断言）」）。
 *
 * 设计依据：navhub 自身**零路由表**——目录视图 / 搜索视图 / 详情页全部数据
 * 驱动自 core:common 的 ToolCatalog（单一事实源，不引入第二事实源是既有
 * 纪律）。本测试在本模块钉住目录派生不变式：目录页、搜索页、快捷工具派生
 * 任何一处漂移（id 重复 / 分类失配 / 快捷位指向不存在工具）都会先红在
 * 消费方，而不用等 UI 手工回归。
 */
class NavHubCatalogSourceTest {

    @Test
    fun `目录同源 —— byId 对全部工具 id 往返命中`() {
        for (id in ToolCatalog.allIds) {
            val tool = ToolCatalog.byId(id)
            assertNotNull("目录内应可解析: $id", tool)
            assertEquals(id, tool!!.id)
        }
    }

    @Test
    fun `目录同源 —— id 无重复（allIds 与 tools 同数）`() {
        assertEquals(ToolCatalog.tools.size, ToolCatalog.allIds.size)
    }

    @Test
    fun `未知 id —— byId 返回 null（fail-closed 不猜）`() {
        assertNull(ToolCatalog.byId("no-such-tool"))
    }

    @Test
    fun `分类视图 —— toolsOf 结果与工具自身分类一致`() {
        for (tool in ToolCatalog.tools) {
            val inCategory = ToolCatalog.toolsOf(tool.category)
            assertTrue(
                "工具 ${tool.id} 应出现在其分类 ${tool.category.id} 的列表内",
                inCategory.any { it.id == tool.id },
            )
        }
    }

    @Test
    fun `分类视图 —— 每个分类非空且成员分类一致`() {
        for (category in ToolCatalog.categories) {
            val members = ToolCatalog.toolsOf(category)
            assertTrue("分类不应为空: ${category.id}", members.isNotEmpty())
            members.forEach { assertEquals(category, it.category) }
        }
    }

    @Test
    fun `搜索视图 —— 空白查询返回全量（首页态）`() {
        assertEquals(ToolCatalog.tools, ToolCatalog.search("   "))
    }

    @Test
    fun `搜索视图 —— 命中面为 id 标题 插件 id 与分类（文档口径，小写不敏感）`() {
        val results = ToolCatalog.search("终端")
        assertTrue(results.isNotEmpty())
        // 结果必须各自在可检索文本（id / 标题 / 插件 id / 分类 id / 分类标题）内命中
        for (tool in results) {
            val haystack = listOf(tool.id, tool.title, tool.pluginId ?: "", tool.category.id, tool.category.title)
            assertTrue("命中结果应含关键词: ${tool.id}", haystack.any { it.contains("终端") })
        }
        // 内置终端必须可按标题搜到
        assertTrue(results.any { "终端" in it.title })

        val byIdLower = ToolCatalog.search("terminal")
        assertTrue("按 id 小写应命中", byIdLower.isNotEmpty())
        // 命中面含分类 id / 分类标题（如「终端与脚本」分类 id=terminal）——按文档口径校验
        for (tool in byIdLower) {
            val haystack = listOf(tool.id, tool.title, tool.pluginId ?: "", tool.category.id, tool.category.title)
            assertTrue(
                "命中结果应在可检索文本内: ${tool.id}",
                haystack.any { it.contains("terminal") },
            )
        }
    }

    @Test
    fun `搜索视图 —— 无结果返回空列表（不猜近似项）`() {
        assertTrue(ToolCatalog.search("不存在的工具xyz").isEmpty())
    }

    @Test
    fun `快捷工具派生 —— QUICK_TOOL_IDS 全部在目录内（与 dashboard 同源）`() {
        // navhub 首屏快捷工具区 + 仪表盘快捷卡都从 QUICK_TOOL_IDS 派生：
        // 指向不存在工具的坏条目会让 UI 静默丢卡，这里前置红灯。
        assertTrue(ToolCatalog.QUICK_TOOL_IDS.isNotEmpty())
        for (id in ToolCatalog.QUICK_TOOL_IDS) {
            assertNotNull("快捷工具应在目录内: $id", ToolCatalog.byId(id))
        }
    }
}
