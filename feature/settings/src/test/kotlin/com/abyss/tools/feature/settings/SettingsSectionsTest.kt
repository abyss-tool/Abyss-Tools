package com.abyss.tools.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 设置分区注册表测试（N-ENG-012 补测试批次 —— 登记台账指引「分区
 * 状态机单测」的注册表面）。
 *
 * 守卫对象：分区 id 是返回栈序列化 token（`settings:<sectionId>`，未知 id
 * 在 AbyssRoot restore 处 fail-closed 丢弃）—— id 集的任何漂移（改拼写 /
 * 重复 / 半删除）都会先红在这里，而不是在用户深链恢复时静默丢页面。
 */
class SettingsSectionsTest {

    @Test
    fun `分区注册表 —— 八分区 id 与常量一一对应`() {
        val ids = SettingsSections.ALL.map { it.id }
        assertEquals(
            listOf(
                SettingsSections.PERMISSION,
                SettingsSections.APPEARANCE,
                SettingsSections.UPDATE,
                // GitHub 绑定（按需授权）与反馈（需登录）两个新增分区
                SettingsSections.ACCOUNT,
                SettingsSections.FEEDBACK,
                SettingsSections.SESSION,
                SettingsSections.DIAGNOSTICS,
                SettingsSections.ABOUT,
            ),
            ids,
        )
    }

    @Test
    fun `分区注册表 —— byId 对全部 id 往返命中，未知 id 返回 null`() {
        for (entry in SettingsSections.ALL) {
            assertEquals(entry, SettingsSections.byId(entry.id))
        }
        assertNull(SettingsSections.byId("no-such-section"))
    }

    @Test
    fun `分区注册表 —— 标题与图标 key 非空（入口卡完整渲染）`() {
        for (entry in SettingsSections.ALL) {
            assertTrue("标题不应为空: ${entry.id}", entry.title.isNotBlank())
            assertTrue("图标 key 不应为空: ${entry.id}", entry.iconKey.isNotBlank())
        }
    }

    @Test
    fun `分区注册表 —— id 唯一（深链 token 不串页）`() {
        val ids = SettingsSections.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `Nexus 权限摘要 —— 纯值模型可构造（分区页消费面）`() {
        val summary = NexusPermissionSummary(phase = "AUTHORIZED", binderAlive = true, uid = 10248)
        assertEquals("AUTHORIZED", summary.phase)
        assertTrue(summary.binderAlive)
        assertEquals(10248, summary.uid)
        assertNotNull(summary)
    }
}
