package com.abyss.tools.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P8-A · AbyssBackStack 操作语义基线（拆分前先在原文件上钉住行为）。
 *
 * 已有 AbyssNavigationStateTest 覆盖序列化往返；本类补返回栈操作面：
 * push / pop / replace / selectTab / 门禁标记生命周期 / tabIndex 与
 * tabDirection —— 这些是 AbyssRoot.kt 拆分（P8-A）不允许漂移的语义。
 */
class AbyssBackStackTest {

    // ── 基础栈操作 ──────────────────────────────────────────────

    @Test
    fun `初始空栈回 Dashboard 且底栏可见`() {
        val stack = AbyssBackStack(emptyList())
        assertEquals(Screen.Dashboard, stack.current)
        assertEquals(1, stack.serialize().size)
        assertTrue(stack.showBottomBar)
        assertFalse(stack.canPop)
    }

    @Test
    fun `push 叠栈 pop 回退且不到穿底`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard))
        stack.push(Screen.Tool("terminal"))
        stack.push(Screen.SettingsSection("history"))
        assertEquals(Screen.SettingsSection("history"), stack.current)
        assertTrue(stack.showBottomBar.not())

        stack.pop()
        assertEquals(Screen.Tool("terminal"), stack.current)
        stack.pop()
        assertEquals(Screen.Dashboard, stack.current)

        // 穿底保护：只剩根页时 pop 是无操作（栈深不变）
        stack.pop()
        assertEquals(Screen.Dashboard, stack.current)
        assertEquals(1, stack.serialize().size)
    }

    @Test
    fun `lastAction 随操作更新`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard))
        assertEquals(NavAction.TAB, stack.lastAction) // 构造默认
        stack.push(Screen.Settings)
        assertEquals(NavAction.PUSH, stack.lastAction)
        stack.pop()
        assertEquals(NavAction.POP, stack.lastAction)
        stack.selectTab(3)
        assertEquals(NavAction.TAB, stack.lastAction)
    }

    // ── replace：栈顶替换不叠层 ────────────────────────────────

    @Test
    fun `replace 替换栈顶且栈深不变`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard, Screen.Settings))
        stack.replace(Screen.Tool("terminal"))
        assertEquals(Screen.Tool("terminal"), stack.current)
        assertEquals(listOf("dashboard", "tool:terminal"), stack.serialize())
    }

    @Test
    fun `replace 空栈时落到单元素栈`() {
        val stack = AbyssBackStack(emptyList())
        stack.replace(Screen.Settings)
        assertEquals(Screen.Settings, stack.current)
        assertEquals(listOf("settings"), stack.serialize())
    }

    // ── selectTab：合法换根 / 非法 fail-closed ─────────────────

    @Test
    fun `selectTab 合法索引换根归一栈深`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard, Screen.SettingsSection("history")))
        stack.selectTab(2) // 插件
        assertEquals(Screen.PluginHub, stack.current)
        assertEquals(1, stack.serialize().size)
        assertTrue(stack.showBottomBar)
    }

    @Test
    fun `selectTab 非法索引 fail-closed 不动栈`() {
        val before = listOf(Screen.Dashboard, Screen.Settings)
        val stack = AbyssBackStack(before)
        stack.selectTab(-1)
        stack.selectTab(5)
        stack.selectTab(99)
        assertEquals(before.last(), stack.current)
        assertEquals(2, stack.serialize().size)
    }

    @Test
    fun `tabIndex 四根映射与详情页越界值`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard))
        assertEquals(0, stack.tabIndex)
        stack.selectTab(1)
        assertEquals(1, stack.tabIndex)
        stack.selectTab(2)
        assertEquals(2, stack.tabIndex)
        stack.selectTab(3)
        assertEquals(3, stack.tabIndex)
        stack.selectTab(4)
        assertEquals(4, stack.tabIndex) // Anur（脚本）也是根 tab
        stack.push(Screen.Tool("terminal"))
        assertEquals(-1, stack.tabIndex) // 详情页无 tab 语义，绝不误高亮
    }

    @Test
    fun `tabDirection 为目标减当前的符号`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard))
        stack.selectTab(3)
        assertEquals(1, stack.tabDirection)
        stack.selectTab(0)
        assertEquals(-1, stack.tabDirection)
        stack.selectTab(0)
        assertEquals(0, stack.tabDirection) // 同键重按
        // 详情页（tabIndex=-1）经页内入口 selectTab：符号化后仍在 {-1,0,1}
        stack.push(Screen.Tool("terminal"))
        stack.selectTab(4)
        assertEquals(1, stack.tabDirection)
    }

    // ── 门禁标记（NB-30）生命周期 ──────────────────────────────

    @Test
    fun `门禁标记随导航生命周期`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard))
        val key = Screen.Tool("terminal", ungated = true).stateKey()
        stack.markGatePassed(key)
        assertTrue(stack.isGatePassed(key))

        // pop 掉对应工具页 → 标记随之丢弃
        stack.push(Screen.Tool("terminal", ungated = true))
        stack.pop()
        assertFalse(stack.isGatePassed(key))

        // replace 栈顶 → 仅被替换页自身的标记丢弃（门禁说明页 → 受限进入不继承）
        stack.push(Screen.Tool("terminal"))
        val gatedKey = Screen.Tool("terminal").stateKey()
        stack.markGatePassed(gatedKey)
        stack.replace(Screen.Tool("terminal", ungated = true))
        assertFalse(stack.isGatePassed(gatedKey))

        // selectTab 重置全部
        stack.markGatePassed(key)
        stack.selectTab(0)
        assertFalse(stack.isGatePassed(key))
    }

    // ── stateKey：保存态键稳定且与序列化 token 同源 ───────────

    @Test
    fun `stateKey 与序列化 token 同源`() {
        val screens = listOf(
            Screen.Dashboard, Screen.NavHub, Screen.Settings, Screen.PluginHub,
            Screen.MpkgScan, Screen.Anur, Screen.AnurAudit, Screen.Nexus,
            Screen.AnurDetail("m1"), Screen.SettingsSection("history"),
            Screen.AppearanceDetail("glass"), Screen.PluginDetail("p1"),
            Screen.Tool("t1"), Screen.Tool("t1", ungated = true),
        )
        // 同源：serialize 的 token 去掉后仍能 restore，且 restore 后 stateKey 不变
        // 无 AppManagerDetail 参与时：serialize 的 token 列表与各屏 stateKey 逐位同源
        assertEquals(screens.map { it.stateKey() }, AbyssBackStack(screens).serialize())
        assertNull(AbyssBackStack.restore(screens.map { it.stateKey() }).pendingAppDetailPackage)
    }

    @Test
    fun `stateKey 各屏互不相同`() {
        val keys = listOf(
            Screen.Dashboard.stateKey(),
            Screen.NavHub.stateKey(),
            Screen.Settings.stateKey(),
            Screen.PluginHub.stateKey(),
            Screen.MpkgScan.stateKey(),
            Screen.Anur.stateKey(),
            Screen.AnurAudit.stateKey(),
            Screen.AnurDetail("m1").stateKey(),
            Screen.SettingsSection("history").stateKey(),
            Screen.Nexus.stateKey(),
            Screen.AppearanceDetail("glass").stateKey(),
            Screen.PluginDetail("p1").stateKey(),
            Screen.Tool("t1").stateKey(),
            Screen.Tool("t1", ungated = true).stateKey(),
        )
        assertEquals("每屏一个稳定键（含受限标记位区分）", keys.size, keys.toSet().size)
    }
}
