package com.abyss.tools.core.anur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `N-ANG-001` 契约测试：预设表每一条都必须落在冻结文法内（broadcast:ACTION
 * 可解析）、id 与触发器字符串唯一、关键系统事件在表 —— 这些**行为**是预设库
 * 的契约。
 */
class AnurTriggerPresetsTest {

    @Test
    fun `每条预设都能被冻结文法解析为广播触发器`() {
        AnurTriggerPresets.all.forEach { preset ->
            val parsed = AnurTriggerParser.parse(preset.trigger)
            assertTrue("预设 ${preset.id} 应解析为 Broadcast", parsed is AnurTrigger.Broadcast)
            assertEquals(preset.trigger, (parsed as AnurTrigger.Broadcast).raw)
            assertTrue("预设 ${preset.id} 的说明不应为空", preset.note.isNotBlank())
        }
    }

    @Test
    fun `id 与触发器字符串唯一`() {
        val ids = AnurTriggerPresets.all.map { it.id }
        val triggers = AnurTriggerPresets.all.map { it.trigger }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(triggers.size, triggers.toSet().size)
    }

    @Test
    fun `关键系统事件在表且描述人话可读`() {
        assertNotNull(AnurTriggerPresets.byId("screen_on"))
        assertNotNull(AnurTriggerPresets.byId("screen_off"))
        assertNotNull(AnurTriggerPresets.byId("user_present"))
        assertNotNull(AnurTriggerPresets.byId("wifi_state"))
        assertNotNull(AnurTriggerPresets.byId("battery_low"))
        assertNotNull(AnurTriggerPresets.byId("power_connected"))
        assertNull(AnurTriggerPresets.byId("不存在"))
        val described = AnurTriggerParser.describe(AnurTriggerParser.parse(AnurTriggerPresets.byId("screen_on")!!.trigger)!!)
        assertTrue(described.contains("android.intent.action.SCREEN_ON"))
    }

    @Test
    fun `带 data scheme 的广播不收录（宿主接线不支持）`() {
        val triggers = AnurTriggerPresets.all.map { it.trigger }
        assertTrue(triggers.none { it.contains("PACKAGE_ADDED") })
        assertTrue(triggers.none { it.contains("MEDIA_MOUNTED") })
    }
}
