package com.abyss.tools.core.designsystem.theme.hud

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * N-UI-008 §17 · 分段式数据条纯函数单测（JVM 侧锚点）。
 *
 * fail-closed 裁决与 HudMotion.parse / hudSlotNumber 同构：NaN / 越界 /
 * 非法段数一律拒绝猜测（满段计数归零、边界比例归零），绝不外推。
 */
class HudBarsTest {

    // ── 满段计数（hudSegmentFillCount）──────────────────────────────────

    @Test
    fun 满段计数_零与满档边界() {
        assertEquals(0, hudSegmentFillCount(0f, 16))
        assertEquals(16, hudSegmentFillCount(1f, 16))
        // 越界收口：>1 → 满段（拒绝猜测但不炸绘制）
        assertEquals(16, hudSegmentFillCount(1.5f, 16))
    }

    @Test
    fun 满段计数_按段数比例下取() {
        // 16 段：0.5 → 8 满段
        assertEquals(8, hudSegmentFillCount(0.5f, 16))
        // 边界值 8/16 恰好整除 → 8 满段（无边界段）
        assertEquals(8, hudSegmentFillCount(8f / 16f, 16))
        // 0.1 → 1.6 段 → 1 满段
        assertEquals(1, hudSegmentFillCount(0.1f, 16))
        // 极小正进度 → 0 满段（由边界段承载）
        assertEquals(0, hudSegmentFillCount(0.01f, 16))
    }

    @Test
    fun 满段计数_fail_closed非法输入归零() {
        assertEquals(0, hudSegmentFillCount(Float.NaN, 16))
        assertEquals(0, hudSegmentFillCount(-0.5f, 16))
        assertEquals(0, hudSegmentFillCount(0.5f, 0))
        assertEquals(0, hudSegmentFillCount(0.5f, -3))
    }

    // ── 边界段比例（hudSegmentPartial）─────────────────────────────────

    @Test
    fun 边界段比例_不足一段的尾段进度() {
        // 0.1 × 16 = 1.6 → 满段 1 + 边界 0.6
        assertEquals(0.6f, hudSegmentPartial(0.1f, 16), 0.0001f)
        // 0.03 × 16 = 0.48 → 满段 0 + 边界 0.48
        assertEquals(0.48f, hudSegmentPartial(0.03f, 16), 0.0001f)
    }

    @Test
    fun 边界段比例_满档与零档归零() {
        // 满档 / 零档不产生边界段（不与满段计数叠加）
        assertEquals(0f, hudSegmentPartial(0f, 16), 0f)
        assertEquals(0f, hudSegmentPartial(1f, 16), 0f)
        assertEquals(0f, hudSegmentPartial(8f / 16f, 16), 0.0001f)
    }

    @Test
    fun 边界段比例_fail_closed非法输入归零() {
        assertEquals(0f, hudSegmentPartial(Float.NaN, 16), 0f)
        assertEquals(0f, hudSegmentPartial(-1f, 16), 0f)
        assertEquals(0f, hudSegmentPartial(2f, 16), 0f)
        assertEquals(0f, hudSegmentPartial(0.5f, 0), 0f)
    }

    // ── 段数与 chrome 常量冻结 ─────────────────────────────────────────

    @Test
    fun 分段条常量_段数与尺寸冻结() {
        assertEquals(16, HudSegmentBarChrome.SegmentCount)
        assertEquals(4f, HudSegmentBarChrome.BarHeight.value, 0f)
        assertEquals(2f, HudSegmentBarChrome.SegmentGap.value, 0f)
        assertEquals(0.16f, HudSegmentBarChrome.TrackAlpha, 0f)
    }

    // ── §29 RAM 插槽排（海报贴近批次）─────────────────────────────────

    @Test
    fun ram插槽排常量_字形与支数冻结() {
        // 支数与分段条段密度同口径（16 支 / 行）
        assertEquals(16, HudRamChrome.SlotCount)
        // 字形：立式内存条窄身（6×12dp）+ 底缘三引脚（1×2dp）
        assertEquals(6f, HudRamChrome.SlotWidth.value, 0f)
        assertEquals(12f, HudRamChrome.SlotHeight.value, 0f)
        assertEquals(3, HudRamChrome.PinCount)
        assertEquals(1f, HudRamChrome.PinWidth.value, 0f)
        assertEquals(2f, HudRamChrome.PinHeight.value, 0f)
        // 行高 = 插槽主体 + 引脚（14dp —— 读数排 20dp 内垂直居中）
        assertEquals(14f, HudRamChrome.RowHeight.value, 0f)
        assertEquals(3f, HudRamChrome.SlotGap.value, 0f)
        assertEquals(0.45f, HudRamChrome.TrackAlpha, 0f)
    }

    @Test
    fun ram插槽排满槽计数_复用分段条纯函数口径() {
        // 离散无边界段：内存条以「支」为单位 —— 0.84 × 16 = 13.44 → 13 支满槽
        //（装饰读数 DecorativeLevel 同值驱动，明示非真实遥测）
        assertEquals(13, hudSegmentFillCount(0.84f, 16))
        // 满档 / 零档 / fail-closed 与分段条同构
        assertEquals(16, hudSegmentFillCount(1f, 16))
        assertEquals(0, hudSegmentFillCount(0f, 16))
        assertEquals(0, hudSegmentFillCount(Float.NaN, 16))
        assertEquals(0, hudSegmentFillCount(-0.5f, 16))
    }
}
