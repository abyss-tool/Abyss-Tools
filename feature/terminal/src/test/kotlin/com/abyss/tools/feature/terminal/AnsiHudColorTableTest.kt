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

    @Test
    fun 基本色族_0到7映射hud令牌() {
        assertEquals(tokens.Bg, AnsiHudColorTable.color(0, tokens))
        assertEquals(tokens.Red, AnsiHudColorTable.color(1, tokens))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(2, tokens))
        assertEquals(tokens.Amber, AnsiHudColorTable.color(3, tokens))
        assertEquals(tokens.TextDim, AnsiHudColorTable.color(4, tokens))
        assertEquals(tokens.RedDim, AnsiHudColorTable.color(5, tokens))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(6, tokens))
        assertEquals(tokens.Text, AnsiHudColorTable.color(7, tokens))
    }

    @Test
    fun 亮色族_8到15映射hud令牌() {
        assertEquals(tokens.TextDim, AnsiHudColorTable.color(8, tokens))
        assertEquals(tokens.Red, AnsiHudColorTable.color(9, tokens))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(10, tokens))
        assertEquals(tokens.Amber, AnsiHudColorTable.color(11, tokens))
        assertEquals(tokens.TextDim, AnsiHudColorTable.color(12, tokens))
        assertEquals(tokens.RedDim, AnsiHudColorTable.color(13, tokens))
        assertEquals(tokens.Cyan, AnsiHudColorTable.color(14, tokens))
        assertEquals(tokens.Text, AnsiHudColorTable.color(15, tokens))
    }

    @Test
    fun CLI语义档位_错误红_成功青_告警琥珀_不丢档() {
        // 红绿黄蓝四档语义在 hud 三色板下仍可区分（红 / 青 / 琥珀 / 次级）
        val red = AnsiHudColorTable.color(1, tokens)
        val green = AnsiHudColorTable.color(2, tokens)
        val yellow = AnsiHudColorTable.color(3, tokens)
        val blue = AnsiHudColorTable.color(4, tokens)
        assertEquals(4, setOf(red, green, yellow, blue).size)
    }

    @Test
    fun 扩展色族_16以上回落VtPalette原值() {
        // 16 = 立方首色 (0,0,0) → 黑；21 = (0,0,255) → 蓝；231 = (255,255,255)
        assertEquals(Color(0xFF000000), AnsiHudColorTable.color(16, tokens))
        assertEquals(Color(0xFF0000FF), AnsiHudColorTable.color(21, tokens))
        assertEquals(Color(0xFFFFFFFF), AnsiHudColorTable.color(231, tokens))
        // 232 起灰阶：(index-232)*10+8 → 232 = 8
        assertEquals(Color(0xFF080808), AnsiHudColorTable.color(232, tokens))
    }

    @Test
    fun 灰阶族_与VtPalette单一色板源一致() {
        for (index in 16..255) {
            val expected = VtPalette.rgb(index).let { Color(it[0], it[1], it[2]) }
            assertEquals("index=$index", expected, AnsiHudColorTable.color(index, tokens))
        }
    }
}
