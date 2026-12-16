package com.abyss.tools.core.designsystem.glass

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.AbyssEdgeTint
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.kyant.backdrop.highlight.HighlightStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UI-006 液态玻璃光学升级 —— 参数面单测锚点（纯 JVM，无 GPU 管线）。
 *
 * 诚实边界：AGSL 折射 / 色散 / 方向高光的**渲染结果**需真机 GPU
 * （归 QA-003 真机回归）；本测试钉死的是**参数契约**：
 *  1. 光学开关（lensDepth / chromaticAberration）在液滴两档的启停；
 *  2. N-UI-011 参考图对齐后的 FROSTED 幅度参数（16dp / 2.2dp·9dp）
 *     与浅色档乳白玻璃基线（92%/72% 白膜 / 55% 液滴）；
 *  3. [AbyssGlassStyle.lensDepth] 默认 false —— 既有调用点（整栏 / 页内
 *     玻璃件）零回归；
 *  4. 高光样式为方向性 [HighlightStyle.Default]（225° 左上受光），且
 *     BlendMode 沿用 palette 明暗分档。
 */
class GlassOpticsTest {

    // ── 1. 默认值锚点：既有调用点零回归 ─────────────────────────────

    @Test
    fun `default style keeps lensDepth off`() {
        val style = AbyssGlassStyle()
        assertFalse("新字段默认必须 false —— 页内玻璃件 / 整栏等既有调用点零回归", style.lensDepth)
    }

    @Test
    fun `frozen defaults unchanged since v0_9_10`() {
        val style = AbyssGlassStyle()
        assertEquals(14.dp, style.blurRadius)
        assertEquals(2.dp, style.lensHeight)
        assertEquals(10.dp, style.lensAmount)
        assertTrue(style.chromaticAberration)
        assertEquals(0.9f, style.edgeAlpha)
        assertEquals(null, style.solidTint)
    }

    // ── 2. 整栏：光学凸起不启用（大平面畸变防线） ────────────────────

    @Test
    fun `bar style never enables lens depth`() {
        val bar = resolveBarGlassStyle()
        assertFalse("整栏大平面不启用径向凸起 —— 背后整层内容会畸变", bar.lensDepth)
        assertTrue(bar.chromaticAberration)
        assertTrue(bar.blurEnabled)
        assertEquals(14.dp, bar.blurRadius)
        assertEquals(2.5.dp, bar.lensHeight)
        assertEquals(12.dp, bar.lensAmount)
        assertEquals(null, bar.solidTint)
    }

    // ── 3. 液滴 FROSTED：N-UI-011 外凸大液滴重标定的幅度契约 ────────────

    @Test
    fun `frosted droplet carries reference grade frost and lens magnitudes`() {
        val palette = AbyssGlassPalette.Dark
        val droplet = resolveDropletGlassStyle(AbyssIndicatorStyle.FROSTED, palette)
        // N-UI-006 解冻的两个光学开关（沿用）
        assertTrue("FROSTED 液滴色散解冻（玻璃珠边缘彩虹）", droplet.chromaticAberration)
        assertTrue("FROSTED 液滴透镜凸起（水滴中心微放大）", droplet.lensDepth)
        // N-UI-011 参考图对齐后的幅度参数：旧 4dp/1.5dp/7dp 是 56dp 小液滴的
        // 冻结值；84dp 外凸大液滴需要更强霜面与更宽折射带（存量契约随
        // 本批同步迁移）。
        assertEquals(16.dp, droplet.blurRadius)
        assertTrue(droplet.blurEnabled)
        assertEquals(2.2.dp, droplet.lensHeight)
        assertEquals(9.dp, droplet.lensAmount)
        assertEquals(palette.dropletTint, droplet.solidTint)
        assertEquals(1f, droplet.edgeAlpha)
    }

    @Test
    fun `clear droplet enables lens depth and keeps clear contract`() {
        val palette = AbyssGlassPalette.Light
        val droplet = resolveDropletGlassStyle(AbyssIndicatorStyle.CLEAR, palette)
        assertTrue(droplet.lensDepth)
        assertTrue(droplet.chromaticAberration)
        // CLEAR 档契约（FEAT-033 §4.2）逐字保留
        assertFalse(droplet.blurEnabled)
        assertEquals(0.dp, droplet.blurRadius)
        assertEquals(2.dp, droplet.lensHeight)
        assertEquals(10.dp, droplet.lensAmount)
        assertEquals(palette.clearDropletTint, droplet.solidTint)
        assertEquals(1f, droplet.edgeAlpha)
    }

    @Test
    fun `droplet styles follow palette across light and dark`() {
        val light = resolveDropletGlassStyle(AbyssIndicatorStyle.FROSTED, AbyssGlassPalette.Light)
        val dark = resolveDropletGlassStyle(AbyssIndicatorStyle.FROSTED, AbyssGlassPalette.Dark)
        assertEquals(AbyssGlassPalette.Light.dropletTint, light.solidTint)
        assertEquals(AbyssGlassPalette.Dark.dropletTint, dark.solidTint)
    }

    // ── 4. 方向性高光：Default(225°) 替代 Plain，BlendMode 沿 palette ──

    @Test
    fun `highlight style is directional default with 225 degrees`() {
        val palette = AbyssGlassPalette.Dark
        val edgeColor = resolveEdgeColor(palette, AbyssEdgeTint.COLD)
        val style = resolveHighlightStyle(edgeColor, palette)
        assertTrue("N-UI-006 高光必须是方向性 Default（AGSL），不再是均匀 Plain", style is HighlightStyle.Default)
        style as HighlightStyle.Default
        assertEquals(225f, style.angle)
        assertEquals(1.5f, style.falloff)
        assertEquals(edgeColor, style.color)
        assertEquals(palette.highlightBlendMode, style.blendMode)
    }

    @Test
    fun `highlight blend mode follows palette light and dark`() {
        val darkEdge = resolveEdgeColor(AbyssGlassPalette.Dark, AbyssEdgeTint.AURORA)
        val dark = resolveHighlightStyle(darkEdge, AbyssGlassPalette.Dark)
        assertEquals(BlendMode.Plus, dark.blendMode)

        val lightEdge = resolveEdgeColor(AbyssGlassPalette.Light, AbyssEdgeTint.WARM)
        val light = resolveHighlightStyle(lightEdge, AbyssGlassPalette.Light)
        assertEquals(BlendMode.SrcOver, light.blendMode)
    }

    @Test
    fun `mono palette keeps highlight resolvable`() {
        val monoEdge = resolveEdgeColor(AbyssGlassPalette.Mono, AbyssEdgeTint.COLD)
        val mono = resolveHighlightStyle(monoEdge, AbyssGlassPalette.Mono)
        assertTrue(mono is HighlightStyle.Default)
        assertEquals(BlendMode.SrcOver, mono.blendMode)
    }

    // ── 5. 色温档位：边缘光色相覆写不受光学升级影响 ──────────────────

    @Test
    fun `edge tint hues unchanged`() {
        val palette = AbyssGlassPalette.Dark
        assertEquals(palette.rimColor, resolveEdgeColor(palette, AbyssEdgeTint.COLD))
        assertEquals(palette.rimColor.alpha, resolveEdgeColor(palette, AbyssEdgeTint.WARM).alpha, 0.001f)
        assertEquals(palette.rimColor.alpha, resolveEdgeColor(palette, AbyssEdgeTint.AURORA).alpha, 0.001f)
    }

    // ── 6. lens 折射采样外扩预算（边缘拖影根治的参数契约） ────────────
    //
    // 背景：vendored lens() 只保留「blur 垫的 padding − refractionHeight」，
    // 边缘带折射最远要外采 refractionAmount —— CLEAR 液滴（无 blur，padding=0）
    // 与 FROSTED 液滴（blur 4dp 只垫 2.5dp < refractionAmount 7dp）都会越界
    // 采样录制层外的 Clamp 像素（液滴边缘整圈拖影脏环）。
    // resolveLensPadding 把预算补齐到 h + amt（lens 内部减回 h 后净剩 amt）。

    @Test
    fun `lens padding budget covers full refraction amount with zero blur padding`() {
        // CLEAR 液滴：无模糊垫（padding=0），h=2dp amt=10dp → 预算 12dp
        val clear = resolveLensPadding(0f, 2f, 10f)
        assertEquals(12f, clear, 1e-4f)
        // 净采样余量（lens 内部减回 refractionHeight）恰好覆盖 refractionAmount
        assertEquals(10f, clear - 2f, 1e-4f)
    }

    @Test
    fun `lens padding budget tops up insufficient blur padding`() {
        // FROSTED 液滴：blur(4dp) 垫出 4dp < h(1.5)+amt(7)=8.5dp → 补齐到 8.5
        assertEquals(8.5f, resolveLensPadding(4f, 1.5f, 7f), 1e-4f)
        // 整栏：blur(14dp) < h(2.5)+amt(12)=14.5dp → 补齐到 14.5（0.5dp 提升）
        assertEquals(14.5f, resolveLensPadding(14f, 2.5f, 12f), 1e-4f)
    }

    @Test
    fun `lens padding budget never shrinks existing padding`() {
        // 已有外扩更大时保持不动（整栏既有行为零回归）：29dp > 8.5dp → 29dp
        assertEquals(29f, resolveLensPadding(29f, 1.5f, 7f), 1e-4f)
    }

    @Test
    fun `lens padding budget always yields net room at least refraction amount`() {
        // 不变式：预算 − refractionHeight ≥ refractionAmount（边缘带零 Clamp 契约）
        for (h in 1..6) {
            for (amt in 4..14) {
                for (pad in 0..16) {
                    val budget = resolveLensPadding(pad.toFloat(), h.toFloat(), amt.toFloat())
                    assertTrue(
                        "预算减 h 后必须 ≥ refractionAmount：pad=$pad h=$h amt=$amt budget=$budget",
                        budget - h >= amt - 1e-4f,
                    )
                    assertTrue("预算只增不减", budget >= pad - 1e-4f)
                }
            }
        }
    }

    // ── 7. N-UI-010 去塑料感：边缘聚集膜 + 宽镜面高光 ─────────────────
    //
    // 诚实边界：AGSL 膜 shader 的渲染结果需真机 GPU（归 QA-003）；本组钉死
    // 参数契约：膜 alpha 对（palette 两端映射 + 用户/自适应缩放）、明暗双档
    // 「边缘浓度 > 中心」的第一对比度、去塑料感常量锚点。

    @Test
    fun `edge membrane maps palette tint ends with user scaling`() {
        val palette = AbyssGlassPalette.Light
        val membrane = resolveEdgeMembraneAlpha(palette, tintOpacity = 0.5f, tintScale = 1.2f)
        assertEquals(
            palette.barTintStart.alpha * 0.5f * 1.2f,
            membrane.edgePeak,
            1e-4f,
        )
        assertEquals(
            palette.barTintEnd.alpha * 0.5f * 1.2f,
            membrane.centerFloor,
            1e-4f,
        )
    }

    @Test
    fun `edge membrane concentrates density at edge over center`() {
        // 去塑料感的第一对比度：双档（明/暗）边缘峰值必须高于中心地面 ——
        // 对角平铺（均匀乳白薄膜）→ 边缘聚集（透镜观感）的全部意义所在。
        for (palette in listOf(AbyssGlassPalette.Light, AbyssGlassPalette.Dark)) {
            val membrane = resolveEdgeMembraneAlpha(palette, tintOpacity = 1f, tintScale = 1f)
            assertTrue(
                "边缘峰值必须高于中心地面：start=${palette.barTintStart.alpha} end=${palette.barTintEnd.alpha}",
                membrane.edgePeak > membrane.centerFloor,
            )
            assertEquals(palette.barTintStart.alpha, membrane.edgePeak, 1e-4f)
            assertEquals(palette.barTintEnd.alpha, membrane.centerFloor, 1e-4f)
        }
    }

    @Test
    fun `de-plastic constants are pinned for regression`() {
        // N-UI-010 去塑料感常量锚点：边缘聚集带宽 10dp（工程起始值，QA-003
        // 真机可调）+ 宽镜面高光 2dp / 柔边 2dp（旧 0.8dp / 1.2dp）。
        assertEquals(10.dp, EDGE_MEMBRANE_WIDTH)
        assertEquals(2.dp, EDGE_HIGHLIGHT_WIDTH)
        assertEquals(2.dp, EDGE_HIGHLIGHT_BLUR)
    }

    // ── 8. N-UI-011 参考图对齐：乳白整栏 + 外凸液滴的参数基线 ──────────
    //
    // 诚实边界：观感对齐（白玻璃 / 悬浮液滴）需真机渲染（QA-003）；本组钉死
    // 的是可量化的参数契约：色板白膜基线、液滴外凸几何、深色档零回归。

    @Test
    fun `light palette gains milky white bar membrane per reference`() {
        // N-UI-011：整栏从 38%→8% 半透薄纱升格为 92%→72% 乳白磨砂厚玻璃
        //（参考图白膜 ~90%）；液滴 55%（比整栏更透）；rim 0.85（顶缘亮白高光）。
        // 容差 = 1/255：Compose Color 通道 8bit 量化（0.92f 存为 235/255），
        // 源面语义浮点与量化后读回值之间最大偏差即一个通道量子。
        val quant = 1f / 255f + 1e-4f
        val light = AbyssGlassPalette.Light
        assertEquals(0.92f, light.barTintStart.alpha, quant)
        assertEquals(0.72f, light.barTintEnd.alpha, quant)
        assertEquals(0.85f, light.rimColor.alpha, quant)
        assertEquals(0.55f, light.dropletTint.alpha, quant)
        assertEquals(0.12f, light.dropletIndicatorAlpha, quant)
        // 参考图对齐后的第一对比度：液滴比整栏更透（层级靠亮边/折射区分）。
        assertTrue(
            "液滴必须比整栏更透：droplet=${light.dropletTint.alpha} bar=${light.barTintStart.alpha}",
            light.dropletTint.alpha < light.barTintStart.alpha,
        )
    }

    @Test
    fun `droplet overflows bar body vertically`() {
        // N-UI-011：84dp 液滴 vs 72dp 栏体 —— 参考图「悬浮玻璃豆」的纵向
        // 溢出轮廓（上下各 6dp，对称）；旧 56dp 恒在栏内（无溢出）。
        assertTrue(
            "液滴必须高于栏体：droplet=$DropletHeight bar=$BarBodyHeight",
            DropletHeight > BarBodyHeight,
        )
        assertEquals(6.dp, (DropletHeight - BarBodyHeight) / 2f)
        assertEquals(84.dp, DropletHeight)
    }

    @Test
    fun `dark palette keeps abyss aesthetics untouched by reference alignment`() {
        // N-UI-011 零回归守卫：深色档「深渊近黑美学」（30%→5% 黑膜）
        // 不随浅色档乳白化联动 —— 明暗双档各自的美学基线不得互相污染。
        // 容差同上：Color 通道 8bit 量化（0.30f 存为 77/255）。
        val quant = 1f / 255f + 1e-4f
        val dark = AbyssGlassPalette.Dark
        assertEquals(0.30f, dark.barTintStart.alpha, quant)
        assertEquals(0.05f, dark.barTintEnd.alpha, quant)
        assertEquals(0.42f, dark.rimColor.alpha, quant)
    }
}
