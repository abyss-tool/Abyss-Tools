package com.abyss.tools.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UI-009 §9.1 AbyssNavigationStateTest —— 导航状态上提的纯 JVM 验收。
 *
 *  - 返回栈序列化 / 恢复往返一致（FR-001：主题开关不改变序列化结果的
 *    JVM 侧锚点 —— 主题切换全程零导航调用，token 只由导航动作改写）；
 *  - saver 语义（MainActivity 上提的 rememberSaveable 消费同一对
 *    serialize/restore）；
 *  - fail-closed：未知 token 丢弃、空栈回 Dashboard。
 */
class AbyssNavigationStateTest {

    @Test
    fun `序列化与恢复往返完全一致`() {
        val stack = AbyssBackStack(
            listOf(
                Screen.Dashboard,
                Screen.Settings,
                Screen.Tool("terminal"),
                Screen.Tool("python-lab", ungated = true),
            ),
        )
        val tokens = stack.serialize()
        val restored = AbyssBackStack.restore(tokens)
        assertEquals("restore(serialize(x)).serialize() == serialize(x)", tokens, restored.serialize())
        assertEquals(stack.current, restored.current)
        assertEquals(stack.tabIndex, restored.tabIndex)
        assertTrue(restored.canPop)
    }

    @Test
    fun `导航动作改写 token 且与主题无关`() {
        val stack = AbyssBackStack(listOf(Screen.Dashboard))
        assertEquals(listOf("dashboard"), stack.serialize())

        stack.push(Screen.Settings)
        assertEquals(listOf("dashboard", "settings"), stack.serialize())

        stack.selectTab(1)
        assertEquals(listOf("navhub"), stack.serialize())
        assertEquals(1, stack.tabIndex)

        stack.push(Screen.PluginDetail("demo.plugin"))
        assertEquals(-1, stack.tabIndex)

        stack.pop()
        assertEquals(listOf("navhub"), stack.serialize())
        // FR-001 的 JVM 锚点：序列化结果只随导航动作变化 —— 主题开关在
        // AbyssRoot / MainActivity 中零导航调用，此序列不受影响。
    }

    @Test
    fun `恢复 fail_closed 未知 token 丢弃 空栈回 Dashboard`() {
        val restored = AbyssBackStack.restore(listOf("dashboard", "garbage-token", "tool:ok"))
        assertEquals(
            listOf("dashboard", "tool:ok"),
            restored.serialize(),
        )

        val empty = AbyssBackStack.restore(emptyList())
        assertEquals(listOf("dashboard"), empty.serialize())
        assertFalse(empty.canPop)
    }

    @Test
    fun `应用详情恢复挂起包名 一次性语义`() {
        val restored = AbyssBackStack.restore(listOf("dashboard", "appmgr:com.example.app"))
        assertEquals("appmgr 详情只存包名键，恢复为待重挂", "com.example.app", restored.pendingAppDetailPackage)
        assertNull(AbyssBackStack.restore(listOf("dashboard")).pendingAppDetailPackage)
    }

    @Test
    fun `归墟控制台独立页 - 序列化往返且不是 tab 根`() {
        // N-NXS-001 M4：Screen.Nexus 是详情页语义 —— 底栏隐藏、无 tab 高亮、
        // 进程重建后原位恢复（token "nexus"），pop 回到推入它的页面（仪表盘）。
        val stack = AbyssBackStack(listOf(Screen.Dashboard, Screen.Nexus))

        val restored = AbyssBackStack.restore(stack.serialize())

        assertEquals(listOf("dashboard", "nexus"), stack.serialize())
        assertEquals(restored.serialize(), stack.serialize())
        assertEquals(Screen.Nexus, restored.current)
        assertEquals("nexus", Screen.Nexus.stateKey())
        assertEquals("详情页：无 tab 语义", -1, restored.tabIndex)
        assertTrue(restored.canPop)
        assertFalse(restored.showBottomBar)
        restored.pop()
        assertEquals(Screen.Dashboard, restored.current)
    }
}
