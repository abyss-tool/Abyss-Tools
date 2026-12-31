package com.abyss.tools.feature.plugins

import com.abyss.tools.core.plugin.PluginIndexEntry
import com.abyss.tools.core.plugin.PluginPermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 插件页展示模型测试（N-ENG-012 补测试批次 —— 登记台账指引「插件状态
 * 四通道 / 索引渲染单测」的展示映射面）。
 *
 * 守卫对象：分类标签映射（未知 id 原样透传不吞）、权限透明化面板
 * （N-EXP-006 FR-001~FR-004）的**合并口径** —— declaredPermissions 优先、
 * 旧 permissions 字段经词典降级映射、词典外 ID 兜底为「未收录权限」行
 * 而非静默丢弃。
 */
class PluginDisplayModelTest {

    @Test
    fun `分类标签 —— 十分类穷尽映射`() {
        val known = mapOf(
            "terminal" to "终端",
            "system" to "系统",
            "sandbox" to "沙箱",
            "disguise" to "伪装",
            "media" to "媒体",
            "automation" to "自动化",
            "desktop" to "桌面",
            "network" to "网络",
            "data" to "数据",
            "tools" to "工具",
        )
        known.forEach { (id, label) -> assertEquals(label, categoryLabel(id)) }
    }

    @Test
    fun `分类标签 —— 未知 id 原样透传（不吞不猜）`() {
        assertEquals("exotic", categoryLabel("exotic"))
    }

    @Test
    fun `权限合并 —— declaredPermissions 非空时优先直用`() {
        val declared = listOf(
            PluginPermission(id = "internet", label = "访问网络", risk = "低"),
        )
        val entry = PluginIndexEntry(
            id = "p1", name = "P1", repo = "abyss-plugin-x", category = "tools",
            version = "1.0.0", permissions = listOf("shizuku_shell"), declaredPermissions = declared,
        )
        assertEquals(declared, resolvePermissionsForDisplay(entry))
    }

    @Test
    fun `权限合并 —— declared 缺失时旧字段经词典降级映射`() {
        val entry = PluginIndexEntry(
            id = "p2", name = "P2", repo = "abyss-plugin-y", category = "tools",
            version = "1.0.0", permissions = listOf("android.permission.INTERNET", "shizuku_shell"),
        )
        val shown = resolvePermissionsForDisplay(entry)
        assertEquals(2, shown.size)
        val internet = shown.first { it.id == "internet" }
        assertEquals("访问网络（本组织通道）", internet.label)
        assertEquals("低", internet.risk)
        val shell = shown.first { it.id == "shizuku_shell" }
        assertEquals("高", shell.risk)
    }

    @Test
    fun `权限合并 —— 词典外 ID 兜底成未收录行（不静默丢）`() {
        val entry = PluginIndexEntry(
            id = "p3", name = "P3", repo = "abyss-plugin-z", category = "tools",
            version = "1.0.0", permissions = listOf("com.example.CUSTOM_THING"),
        )
        val shown = resolvePermissionsForDisplay(entry)
        assertEquals(1, shown.size)
        assertEquals("com.example.CUSTOM_THING", shown.single().id)
        assertEquals("低", shown.single().risk)
        assertTrue(shown.single().description!!.contains("未在本版本词典内"))
    }

    @Test
    fun `权限合并 —— 两字段皆空 → 空列表（无权限面板如实空态）`() {
        val entry = PluginIndexEntry(
            id = "p4", name = "P4", repo = "abyss-plugin-w", category = "tools",
            version = "1.0.0",
        )
        assertTrue(resolvePermissionsForDisplay(entry).isEmpty())
    }
}
