package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurModuleState
import com.abyss.tools.core.designsystem.component.ChipTone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P8-E · 拆分后纯函数行为基线：stateTone / cardValue / cardState / formatTime / AnurRiskTags。 */
class AnurScreensHelpersTest {

    @Test
    fun stateTone_模块状态到色板映射() {
        assertEquals(ChipTone.OK, stateTone(AnurModuleState.IDLE))
        assertEquals(ChipTone.OK, stateTone(AnurModuleState.VERIFIED))
        assertEquals(ChipTone.INFO, stateTone(AnurModuleState.RUNNING))
        assertEquals(ChipTone.WARN, stateTone(AnurModuleState.CRASHED))
        assertEquals(ChipTone.NEUTRAL, stateTone(AnurModuleState.INSTALLING))
        assertEquals(ChipTone.NEUTRAL, stateTone(AnurModuleState.DISABLED))
    }

    @Test
    fun cardValue_标量类型还原() {
        assertEquals("文本", cardValue(JsonPrimitive("文本")))
        assertEquals(true, cardValue(JsonPrimitive(true)))
        assertEquals(1.5, cardValue(JsonPrimitive(1.5)))
        assertNull(cardValue(Json.parseToJsonElement("null")))
    }

    @Test
    fun cardState_合法补丁对象逐值还原() {
        val state = cardState("""{"switch": true, "count": 3}""")
        assertEquals(mapOf("switch" to true, "count" to 3.0), state)
    }

    @Test
    fun cardState_坏补丁与空值安全回空表() {
        assertTrue(cardState("not-json").isEmpty())
        assertTrue(cardState(null).isEmpty())
    }

    @Test
    fun formatTime_人话格式形状() {
        assertTrue(Regex("""\d{2}-\d{2} \d{2}:\d{2}:\d{2}""").matches(formatTime(1_767_145_920_000L)))
    }

    @Test
    fun riskTags_未知能力如实标注宿主未实现() {
        assertEquals("宿主未实现", AnurRiskTags.riskLabel("no.such.tag"))
        assertEquals(false, AnurRiskTags.isL1("no.such.tag"))
    }
}
