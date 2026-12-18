package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UI-008 · M0 契约层单测（纯 JVM，无 GPU 管线）。
 *
 * 三源同值纪律（与 FEAT-046 夜之城门禁同构）：本测试冻结 §3.1 色板 /
 * §2.2 玻璃外观 / §3.4 动效矩阵 / §2.3 装饰串 —— 漂移即红（AC-2 / AC-3
 * 的 JVM 侧锚点；strings.xml 零出现断言在 tools/hud_decoration_lint.py）。
 */
class HudThemeTest {

    // ── §3.1 冻结色板逐 hex（AC-2）────────────────────────────────────

    @Test
    fun 冻结色板_与规格表逐hex一致() {
        assertEquals(Color(0xFF0A0A0F), HudTokens.Bg)
        assertEquals(Color(0xFF14070B), HudTokens.Surface)
        // §16 红艳：#FF2B3D → #FF0A3C（纯霓虹红，去绿相泥感）。
        assertEquals(Color(0xFFFF0A3C), HudTokens.Red)
        // §16 红艳：#B31E2C → #E01238（仍处装饰档 <4.5:1）。
        assertEquals(Color(0xFFE01238), HudTokens.RedDim)
        assertEquals(Color(0xFF00E5FF), HudTokens.Cyan)
        // 成功态语义绿：仅 ChipTone.OK 消费，不进入三强调色轮换。
        assertEquals(Color(0xFF2BFF9B), HudTokens.Green)
        assertEquals(Color(0xFFFF8A00), HudTokens.Amber)
        // 危险 / 超高档语义色：仅 ChipTone 消费。
        assertEquals(Color(0xFFFF2D95), HudTokens.Magenta)
        assertEquals(Color(0xFFB99CFF), HudTokens.Violet)
        // §26 三色制：hud.white #FFFFFF 白色过渡入表（每主题第三色，
        // 承接 §15 退役的随机字色 —— 正文恒白，见下方对比度钉死）。
        assertEquals(Color(0xFFFFFFFF), HudTokens.White)
        assertEquals(Color(0xFF9A8589), HudTokens.TextDim)
    }

    // ── §3.3 等宽三层字阶冻结（M2 组件批次）──────────────────────────

    @Test
    fun 等宽三层字阶_档位值冻结9_11_14sp() {
        assertEquals(9.sp, HudMono.Micro)
        assertEquals(11.sp, HudMono.Label)
        assertEquals(14.sp, HudMono.Readout)
    }

    @Test
    fun 派生令牌_红底透明度族冻结() {
        // gridLine = red @ 20%（§27 方格回归：6% 近黑底不可见 → 提浓可感）
        // / scanLine = red @ 4% / stroke = red @ 95%
        // （§16 红艳：stroke 55% → 95%，暗底混色发糊根因修正）
        assertEquals(HudTokens.Red.copy(alpha = 0.20f), HudTokens.GridLine)
        assertEquals(HudTokens.Red.copy(alpha = 0.04f), HudTokens.ScanLine)
        assertEquals(HudTokens.Red.copy(alpha = 0.95f), HudTokens.Stroke)
    }

    // ── §18 鲜艳化 chrome 透明度族冻结（用户裁决「要更鲜艳」）──────────

    @Test
    fun chrome鲜艳化透明度族_18批提浓档位冻结() {
        // §16 曾冻结强调色线族 55%（当时用户未裁决加浓）；§18 用户裁决
        // 「权限管理那个颜色很难看，要更鲜艳一点，其他模块也改一下」——
        // 提浓口径自此全线族化：描边 0.85 / 粗横带 0.80 / 点阵带 0.70。
        // §20 无边框批次（2026-12-14 用户指令「取消掉所有边框但保留原本
        // 布局」）：色签 1.0 / 角标 1.0 两档随锁定框整族退役删除 ——
        // 存量三值继续冻结（StrokeAlpha 消费面仅余底栏 HUD 外观变体，
        // BandAlpha / DotAlpha 装饰带原样）。
        assertEquals(0.85f, HudChrome.StrokeAlpha, 0f)
        assertEquals(0.8f, HudChrome.BandAlpha, 0f)
        assertEquals(0.7f, HudChrome.DotAlpha, 0f)
    }

    @Test
    fun 内容顶部净空_18批去遮挡档位冻结() {
        // 页顶装饰条（微码两行 + 4dp + 粗横带 3dp + 2dp + 点阵带 3dp
        // ≈ 状态栏下 38dp）与页面标题互不遮挡的最小让位高度（AbyssRoot
        // 开启态内容舱消费；关闭态零消费）。
        assertEquals(40.dp, HudChrome.ContentTopClearance)
    }

    // ── §3.1 可读性硬规则（WCAG 对比度红线）────────────────────────────

    @Test
    fun 三色对比度_主副色调与白色过渡_信息层不低于4_5比1() {
        // §26 三色制：主色调 swatch = 线族 primary（信息层线色，§16 红艳
        // 后 5.04 / 12.84 / 16.34 on Bg，on Surface 只高不低）；白色过渡
        // 承接全部正文 role，逐档钉 ≥4.5:1；次级 TextDim 口径不变。
        CyberpunkAccent.entries.forEach { accent ->
            assertTrue(
                "${accent} 主色调 swatch on Bg ≥4.5:1，实测 ${contrast(accent.swatch, HudTokens.Bg)}",
                contrast(accent.swatch, HudTokens.Bg) >= 4.5,
            )
            assertTrue(
                "${accent} 主色调 swatch on Surface ≥4.5:1，实测 ${contrast(accent.swatch, HudTokens.Surface)}",
                contrast(accent.swatch, HudTokens.Surface) >= 4.5,
            )
        }
        assertTrue(contrast(HudTokens.White, HudTokens.Bg) >= 4.5)
        assertTrue(contrast(HudTokens.White, HudTokens.Surface) >= 4.5)
        assertTrue(contrast(HudTokens.TextDim, HudTokens.Bg) >= 4.5)
    }

    @Test
    fun 数据强调色对比度_信息层不低于4_5比1() {
        assertTrue(contrast(HudTokens.Cyan, HudTokens.Bg) >= 4.5f)
        assertTrue(contrast(HudTokens.Cyan, HudTokens.Surface) >= 4.5f)
        assertTrue(contrast(HudTokens.Amber, HudTokens.Bg) >= 4.5f)
        // 成功 / 危险 / 超高档信息层 ≥4.5:1（容器为同色 @16% 预混，
        // 正文仍用全亮语义色）。
        assertTrue(contrast(HudTokens.Green, HudTokens.Bg) >= 4.5f)
        assertTrue(contrast(HudTokens.Green, HudTokens.Surface) >= 4.5f)
        assertTrue(contrast(HudTokens.Magenta, HudTokens.Bg) >= 4.5f)
        assertTrue(contrast(HudTokens.Magenta, HudTokens.Surface) >= 4.5f)
        assertTrue(contrast(HudTokens.Violet, HudTokens.Bg) >= 4.5f)
        assertTrue(contrast(HudTokens.Violet, HudTokens.Surface) >= 4.5f)
    }

    @Test
    fun 主红对比度_图形档不低于3比1() {
        assertTrue(contrast(HudTokens.Red, HudTokens.Bg) >= 3f)
        assertTrue(contrast(HudTokens.Red, HudTokens.Surface) >= 3f)
    }

    // ── §2.2 HudGlassSpec 冻结外观变体（AC-11）────────────────────────

    @Test
    fun 玻璃外观变体_参数快照冻结() {
        val spec = HudGlassSpec()
        assertEquals(HudTokens.Surface.copy(alpha = 0.82f), spec.baseColor)
        assertEquals(0.6f, spec.blurFactor, 0f)
        assertEquals(0.4f, spec.lensFactor, 0f)
        assertEquals(HudTokens.Stroke, spec.strokeColor)
        assertEquals(1.dp, spec.strokeWidth)
    }

    @Test
    fun 玻璃外观变体_toBarStyle按基线乘性派生且基线实例零改动() {
        val baseline = resolveBarGlassStyleForTest()
        val before = baseline.copy()
        val derived = HudGlassSpec().toBarStyle(baseline)
        // 基线实例不被改动（AC-11：不改变 GlassSpec 既有实例）
        assertEquals(before, baseline)
        // blur 14dp × 0.6 ≈ 8.4dp / lens 2.5dp × 0.4 ≈ 1dp / 12dp × 0.4 ≈ 4.8dp
        // —— Float 乘性派生非精确十进制，断言带容差（冻结的是乘性系数与
        // 派生关系本身，不是位级十进制字面量）
        assertEquals(8.4f, derived.blurRadius.value, 0.001f)
        assertEquals(1f, derived.lensHeight.value, 0.001f)
        assertEquals(4.8f, derived.lensAmount.value, 0.001f)
        // 底色换 hud.surface @ 82%（低透深红）
        assertEquals(HudTokens.Surface.copy(alpha = 0.82f), derived.solidTint)
    }

    // ── §3.4 动效矩阵（AC-4 / AC-5）───────────────────────────────────

    @Test
    fun 动效矩阵_四档与规格表一致() {
        val full = resolveHudMotion(HudMotion.FULL, systemReducedMotion = false)
        assertEquals(HudScanline.SWEEP, full.scanline)
        assertTrue(full.warnFlash)
        assertTrue(full.refraction)
        assertTrue(full.grid)

        val reduced = resolveHudMotion(HudMotion.REDUCED_MOTION, systemReducedMotion = false)
        assertEquals(HudScanline.STATIC, reduced.scanline)
        assertTrue(!reduced.warnFlash)
        assertTrue(reduced.refraction)

        val static = resolveHudMotion(HudMotion.STATIC, systemReducedMotion = false)
        assertEquals(HudScanline.OFF, static.scanline)
        assertTrue(!static.refraction)
        assertTrue(static.grid)

        val hc = resolveHudMotion(HudMotion.HIGH_CONTRAST, systemReducedMotion = false)
        assertEquals(HudScanline.OFF, hc.scanline)
        assertTrue(hc.strokeThick)
        assertTrue(!hc.grid)
        assertTrue(!hc.refraction)
    }

    @Test
    fun 动效矩阵_系统减弱动效开启时FULL自动落REDUCED() {
        val degraded = resolveHudMotion(HudMotion.FULL, systemReducedMotion = true)
        assertEquals(HudScanline.STATIC, degraded.scanline)
        assertTrue(!degraded.warnFlash)
        // 其余档不受系统减弱动效影响（本就静态）
        assertEquals(HudScanline.OFF, resolveHudMotion(HudMotion.STATIC, true).scanline)
    }

    @Test
    fun 动效档解析_fail_closed未知值回落FULL() {
        assertEquals(HudMotion.FULL, HudMotion.parse(null))
        assertEquals(HudMotion.FULL, HudMotion.parse("garbage"))
        assertEquals(HudMotion.REDUCED_MOTION, HudMotion.parse("reduced"))
        assertEquals(HudMotion.STATIC, HudMotion.parse("static"))
        assertEquals(HudMotion.HIGH_CONTRAST, HudMotion.parse("high_contrast"))
        // §19 融合档：设置态唯一用户面档，逐键还原；投影由 effectiveMotion
        // 下发的四档承担（FUSION 直调投影防御性回落 FULL，见下）。
        assertEquals(HudMotion.FUSION, HudMotion.parse("fusion"))
    }

    @Test
    fun 融合档直调投影_防御性回落FULL投影() {
        val fusion = resolveHudMotion(HudMotion.FUSION, systemReducedMotion = false)
        assertEquals(resolveHudMotion(HudMotion.FULL, systemReducedMotion = false), fusion)
        // 系统减弱动效同源降级（与 FULL 同构，不产生第三态）。
        assertEquals(
            resolveHudMotion(HudMotion.FULL, systemReducedMotion = true),
            resolveHudMotion(HudMotion.FUSION, systemReducedMotion = true),
        )
    }

    // ── §2.3 装饰串冻结（AC-3 的 JVM 侧快照；strings.xml 扫描在门禁）──

    @Test
    fun 装饰串_冻结表与通用战术术语一致() {
        assertEquals(
            listOf(
                "//SYS.ABYSS_HUD_V1",
                "ZONE ACTIVE",
                "LINK",
                "NODE-07",
                "HANDSHAKE",
                "NO TELEMETRY",
                "BUFFER EMPTY",
                "84 40",
                // N-UI-009 §4.4：主题转场状态串三源冻结（HudDecor / 门禁 / 本表）。
                "THEME ONLINE",
                "THEME OFFLINE",
            ),
            HudDecor.ALL_MARKERS,
        )
    }

    @Test
    fun 装饰规格_density越界即拒() {
        assertTrue(runCatching { HudDecorationSpec(density = 1.4f) }.isFailure)
        assertTrue(runCatching { HudDecorationSpec(density = -0.1f) }.isFailure)
        assertTrue(runCatching { HudDecorationSpec(density = 0f) }.isSuccess)
    }

    // ── §17 双语章节微标签冻结映射（三源同值：HudDecoration / 门禁 / 本表）──

    @Test
    fun 双语章节微标签_冻结映射逐项一致() {
        assertEquals(
            mapOf(
                "快捷工具" to "QUICK TOOLS",
                "补丁更新" to "PATCH UPDATE",
                "伪装模式" to "DISGUISE MODE",
                "实时预览" to "LIVE PREVIEW",
                "会话日志" to "SESSION LOG",
                "任务列表" to "TASK LIST",
                "任务队列" to "TASK QUEUE",
                "搜索结果" to "SEARCH RESULTS",
                "内存" to "MEMORY USAGE",
                "耗电排行" to "POWER RANKING",
                "电量趋势" to "BATTERY TREND",
                "电源与性能" to "POWER & PERFORMANCE",
                "自动防护" to "AUTO GUARD",
                "深度查杀" to "DEEP SWEEP",
                "用户空间" to "USER SPACE",
                "我的插件" to "MY PLUGINS",
                "插件生态" to "PLUGIN ECOSYSTEM",
                "配置与插件备份" to "CONFIG BACKUP",
                "脚本库" to "SCRIPT LIBRARY",
                "APK 资料库" to "APK LIBRARY",
                "资产盘点" to "ASSET AUDIT",
                "诊断" to "DIAGNOSTICS",
                "显示与外观" to "DISPLAY & APPEARANCE",
                "隐私与管控" to "PRIVACY & CONTROL",
            ),
            SECTION_EN,
        )
    }

    @Test
    fun 双语章节微标签_未登记标题fail_closed回落null() {
        // fail-closed：未登记标题不渲染英文微标（保持纯「//」前缀）
        assertNull(sectionEn("未登记的章节标题"))
        assertEquals("QUICK TOOLS", sectionEn("快捷工具"))
        assertNull(sectionEn(""))
    }

    // ── §3.2 形状令牌 ─────────────────────────────────────────────────

    @Test
    fun 形状令牌_切角三档冻结_不注册进M3阶梯() {
        assertEquals(6.dp, HudShapes.CutSmall)
        assertEquals(12.dp, HudShapes.CutMedium)
        assertEquals(20.dp, HudShapes.CutLarge)
        assertTrue(HudShapes.cutSmallShape() is androidx.compose.foundation.shape.CutCornerShape)
    }

    @Test
    fun 赛博直角阶梯_八档全零() {
        // §15：HUD 作用域 M3 形状阶梯整档替换为全零（用户裁决「赛博朋克
        // 2077 开启时不允许有圆角」）；关闭态零漂移由 wrapper 分支结构性
        // 保证（不进 HUD 分支 = AbyssShapes 基线逐字保留）。
        val zero = androidx.compose.foundation.shape.RoundedCornerShape(0.dp)
        assertEquals(zero, HudNoRoundShapes.extraSmall)
        assertEquals(zero, HudNoRoundShapes.small)
        assertEquals(zero, HudNoRoundShapes.medium)
        assertEquals(zero, HudNoRoundShapes.large)
        assertEquals(zero, HudNoRoundShapes.largeIncreased)
        assertEquals(zero, HudNoRoundShapes.extraLarge)
        assertEquals(zero, HudNoRoundShapes.extraLargeIncreased)
        assertEquals(zero, HudNoRoundShapes.extraExtraLarge)
    }

    @Test
    fun 六边形顶点_六点等距外接圆() {
        val vertices = HudShapes.hexagonVertices(
            center = androidx.compose.ui.geometry.Offset(100f, 100f),
            radius = 50f,
            startAngleDeg = 0f,
        )
        assertEquals(6, vertices.size)
        vertices.forEach { v ->
            val d = kotlin.math.hypot((v.x - 100f).toDouble(), (v.y - 100f).toDouble())
            assertEquals(50.0, d, 0.01)
        }
    }

    // ── WCAG 工具（与 NightCityAccentTest 同款实现，JVM 纯函数）──────

    private fun luminance(c: Color): Double {
        fun ch(v: Float): Double {
            val s = v.toDouble()
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun contrast(fg: Color, bg: Color): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** 测试锚点：底栏整栏光学基线（与 glass 包 resolveBarGlassStyle 冻结值镜像）。 */
    private fun resolveBarGlassStyleForTest() =
        com.abyss.tools.core.designsystem.glass.AbyssGlassStyle(
            blurRadius = 14.dp,
            lensHeight = 2.5.dp,
            lensAmount = 12.dp,
        )
}
