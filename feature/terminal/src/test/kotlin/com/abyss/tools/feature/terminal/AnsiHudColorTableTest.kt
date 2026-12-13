package com.abyss.tools.feature.terminal

import androidx.compose.ui.graphics.Color
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * N-UI-008 · 终端 ANSI HUD 映射单测（纯 JVM）。
 *
 * AC-8：N-TERM-001 单元格矩阵与状态机零改动 —— 本测试钉死「UI 取色层
 * 映射表」本身；VtKernel 既有单测（VtKernelTest 全量）原样全绿不受影响。
 */
class AnsiHudColorTableTest {

    private val tokens = HudTokens

    // §15 去白：白色槽位（7/15）经 text 入参下发（未启用强调色随机档）
    private val text = Color(0xFF00E5FF)

    @Test
    fun 基本色族_0到7映射hud令牌() {
        assertEquals(tokens.Bg, AnsiHudColorTable.color(0, tokens, text))
        assertEquals(tokens.Red, AnsiHudColorTable.color(1, tokens, text))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(2, tokens, text))
        assertEquals(tokens.Amber, AnsiHudColorTable.color(3, tokens, text))
        assertEquals(tokens.TextDim, AnsiHudColorTable.color(4, tokens, text))
        assertEquals(tokens.RedDim, AnsiHudColorTable.color(5, tokens, text))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(6, tokens, text))
        assertEquals(text, AnsiHudColorTable.color(7, tokens, text))
    }

    @Test
    fun 亮色族_8到15映射hud令牌() {
        assertEquals(tokens.TextDim, AnsiHudColorTable.color(8, tokens, text))
        assertEquals(tokens.Red, AnsiHudColorTable.color(9, tokens, text))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(10, tokens, text))
        assertEquals(tokens.Amber, AnsiHudColorTable.color(11, tokens, text))
        assertEquals(tokens.TextDim, AnsiHudColorTable.color(12, tokens, text))
        assertEquals(tokens.RedDim, AnsiHudColorTable.color(13, tokens, text))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(14, tokens, text))
        assertEquals(text, AnsiHudColorTable.color(15, tokens, text))
    }

    @Test
    fun 白色槽位_随字色入参换装且永不复现暖白() {
        // §15：7/15 槽位 = 调用方注入的随机字色（未启用强调色档），
        // 退役暖白 #F2E9EA 零复现。
        val cyan = Color(0xFF00E5FF)
        val yellow = Color(0xFFFCEE0A)
        assertEquals(cyan, AnsiHudColorTable.color(7, tokens, cyan))
        assertEquals(yellow, AnsiHudColorTable.color(7, tokens, yellow))
        assertEquals(cyan, AnsiHudColorTable.color(15, tokens, cyan))
        assertEquals(yellow, AnsiHudColorTable.color(15, tokens, yellow))
        org.junit.Assert.assertNotEquals(Color(0xFFF2E9EA), AnsiHudColorTable.color(7, tokens, cyan))
    }

    @Test
    fun CLI语义档位_错误红_成功青_告警琥珀_不丢档() {
        // 红绿黄蓝四档语义在 hud 三色板下仍可区分（红 / 青 / 琥珀 / 次级）
        val red = AnsiHudColorTable.color(1, tokens, text)
        val green = AnsiHudColorTable.color(2, tokens, text)
        val yellow = AnsiHudColorTable.color(3, tokens, text)
        val blue = AnsiHudColorTable.color(4, tokens, text)
        assertEquals(4, setOf(red, green, yellow, blue).size)
    }

    @Test
    fun 扩展色族_16以上回落VtPalette原值() {
        // 16 = 立方首色 (0,0,0) → 黑；21 = (0,0,255) → 蓝；231 = (255,255,255)
        assertEquals(Color(0xFF000000), AnsiHudColorTable.color(16, tokens, text))
        assertEquals(Color(0xFF0000FF), AnsiHudColorTable.color(21, tokens, text))
        assertEquals(Color(0xFFFFFFFF), AnsiHudColorTable.color(231, tokens, text))
        // 232 起灰阶：(index-232)*10+8 → 232 = 8
        assertEquals(Color(0xFF080808), AnsiHudColorTable.color(232, tokens, text))
    }

    @Test
    fun 灰阶族_与VtPalette单一色板源一致() {
        for (index in 16..255) {
            val expected = VtPalette.rgb(index).let { Color(it[0], it[1], it[2]) }
            assertEquals("index=$index", expected, AnsiHudColorTable.color(index, tokens, text))
        }
    }
}
