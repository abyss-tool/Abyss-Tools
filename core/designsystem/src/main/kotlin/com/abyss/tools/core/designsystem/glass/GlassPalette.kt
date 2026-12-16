package com.abyss.tools.core.designsystem.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * ═══════════════════════════════════════════════════════════════════
 *  液态玻璃明暗双档色板（v0.9.6）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：所有玻璃栏/液滴的色值从本对象派生，由 Theme 注入，
 * 禁止文件级常量写死深色值（修 v0.9.5 白天模式硬编码近黑 Bug）。
 *
 * 设计目标：
 *  - 浅色档：iOS 26 风格白色液态玻璃。N-UI-011（参考图对齐批次）：
 *    整栏从「38%→8% 半透薄纱」升格为「乳白磨砂厚玻璃」—— 边缘峰值 92% /
 *    中心地面 72%（参考图量化：白膜 ~90%，透出内容仅剩灰影）；液滴同步
 *    提白到 55%（液滴比整栏更透，靠亮边与色散区分层级）；冷灰厚度阴影；
 *  - 深色档：保留原有近黑深渊美学（30%→5% 黑膜），整体观感不变（零回归）。
 */
data class AbyssGlassPalette(
    /** 整栏渐变起点（亮角） */
    val barTintStart: Color,
    /** 整栏渐变终点（暗角） */
    val barTintEnd: Color,
    /** 高光描边（rim） */
    val rimColor: Color,
    /** 内阴影/厚度阴影色 */
    val innerShadowColor: Color,
    /** 外投影颜色（冷灰，不再纯黑） */
    val ambientShadowColor: Color,
    val spotShadowColor: Color,
    /** Highlight 高光的 BlendMode：浅色用 SrcOver 避免 Plus 过曝发灰 */
    val highlightBlendMode: androidx.compose.ui.graphics.BlendMode,
    /** 液滴膜 tint（深色近透明，浅色稍显白） */
    val dropletTint: Color,
    /** 选中色薄膜 alpha：浅色模式提至 0.20 保证对比 */
    val dropletIndicatorAlpha: Float,
    /** Clear 档液滴膜 tint（FEAT-033）：极薄白/黑纱（≤0.08 alpha），中心近乎纯透明 */
    val clearDropletTint: Color,
    /** Clear 档选中色薄膜 alpha（FEAT-033）：显著低于 Frosted 档，保证背景文字/图标清晰可读 */
    val clearIndicatorAlpha: Float,
) {
    companion object {
        /** 浅色档：白色液态玻璃（N-UI-011 参考图对齐：乳白磨砂厚玻璃） */
        val Light = AbyssGlassPalette(
            // N-UI-011：整栏白膜从 0.38→0.08 对角薄纱升格为 0.92→0.72 乳白
            // 厚玻璃（参考图白膜 ~90%，边缘聚集膜沿用两端 alpha 作峰/地面）。
            barTintStart = Color.White.copy(alpha = 0.92f),
            barTintEnd = Color.White.copy(alpha = 0.72f),
            // N-UI-011：rim 提亮到 0.85 —— 参考图顶缘「1–1.5px 亮白高光」
            // 的量化值（旧 0.55 在半透栏上够用，在乳白栏上则发灰发虚）。
            rimColor = Color.White.copy(alpha = 0.85f),
            innerShadowColor = Color(0xFF0F172A).copy(alpha = 0.10f),
            ambientShadowColor = Color(0xFF0F172A).copy(alpha = 0.12f),
            spotShadowColor = Color(0xFF0F172A).copy(alpha = 0.12f),
            highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
            // N-UI-011：液滴提白 0.32→0.55（参考图液滴白 alpha 40–60%）——
            // 比整栏（92%）更透，靠亮边 / 折射 / 色散与栏区分层级。
            dropletTint = Color.White.copy(alpha = 0.55f),
            // N-UI-011：选中色薄膜 0.20→0.12 —— 参考图液滴本体是白玻璃而非
            // 蓝玻璃（蓝色只给图标/文字）；降膜保液滴偏白，选中语义由 ③ 图标
            // tint + 按压增益继续承担。
            dropletIndicatorAlpha = 0.12f,
            clearDropletTint = Color.White.copy(alpha = 0.06f),
            clearIndicatorAlpha = 0.08f,
        )

        /** 深色档：深渊近黑（保留原有美学） */
        val Dark = AbyssGlassPalette(
            barTintStart = Color(0xFF0A0E13).copy(alpha = 0.30f),
            barTintEnd = Color(0xFF0A0E13).copy(alpha = 0.05f),
            rimColor = Color.White.copy(alpha = 0.42f),
            innerShadowColor = Color.Black.copy(alpha = 0.35f),
            ambientShadowColor = Color.Black.copy(alpha = 0.50f),
            spotShadowColor = Color.Black.copy(alpha = 0.50f),
            highlightBlendMode = androidx.compose.ui.graphics.BlendMode.Plus,
            dropletTint = Color(0x260A0E13),
            dropletIndicatorAlpha = 0.14f,
            // 0x0A0E13 @ alpha 0.04（0x0A/255 ≈ 0.039）
            clearDropletTint = Color(0x0A0A0E13),
            clearIndicatorAlpha = 0.06f,
        )

        /**
         * 单色档（ARC-012 §4.5 / D-7 / D-8）：全中性、零玻璃质感 ——
         * Mono 底栏走实底 `#1C1C1C` + 顶部 2dp 白色指示条（§7.5），
         * 不再 blur / lens / 液滴。本色板仅为保底注入（AbyssGlassSurface
         * 在 Mono 档不会走真实采样分支，底栏另有 Mono 实底绘制）；
         * 阴影全部纯黑中性，高光 BlendMode 换 SrcOver 防低版本
         * `BlendMode.Plus` 过曝（§11 平台兼容）。
         */
        val Mono = AbyssGlassPalette(
            barTintStart = Color(0xFF1C1C1C).copy(alpha = 0f),
            barTintEnd = Color(0xFF1C1C1C).copy(alpha = 0f),
            rimColor = Color(0xFF2A2A2A),
            innerShadowColor = Color.Black.copy(alpha = 0.30f),
            ambientShadowColor = Color.Black.copy(alpha = 0.40f),
            spotShadowColor = Color.Black.copy(alpha = 0.40f),
            highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
            dropletTint = Color(0xFF1C1C1C),
            dropletIndicatorAlpha = 0f,
            clearDropletTint = Color(0xFF1C1C1C),
            clearIndicatorAlpha = 0f,
        )

        /**
         * 精修批次（v0.12.x）：Stompbox / Tuft Tally 平涂色板随主题令牌
         * 化迁入各自主题包（theme/stompbox/StompboxGlassPalette.kt 与
         * theme/tufttally/TuftTallyGlassPalette.kt）—— 色值从令牌取，
         * glass 包不再反向 import 主题包（依赖单向：theme → glass），
         * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 装配点
         * 同步改引新位。
         */

        // 合并批次：赛博特化色板（近黑实底 + 暗紫 rim 保底注入）随夜之城
        // 整档替换路线退役删除 —— 赛博档（HUD 主线）不再特化玻璃色板，玻璃
        // 开关与明暗档保持用户原值，HUD 作用域内由 HudGlassSpec 外观变体
        // 接管观感（N-UI-008 §2.2 / AC-11 隔离裁决）。
    }
}

/** CompositionLocal：由 AbyssTheme 注入，业务侧只读不写。 */
val LocalAbyssGlassPalette = compositionLocalOf<AbyssGlassPalette> {
    error("LocalAbyssGlassPalette not provided — wrap in AbyssTheme")
}

/** 便捷访问：当前主题下的玻璃色板。 */
object AbyssGlass {
    val palette: AbyssGlassPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalAbyssGlassPalette.current
}

/**
 * 根据 M3 主色派生玻璃色板（动态取色档使用）。
 * 取色板基础上做白膜/黑膜覆盖，保持玻璃质感又不丢失主题主色。
 * ARC-012 D-8：`mono = true` 时一律返回 [AbyssGlassPalette.Mono] ——
 * 动态取色档与 Mono 档互斥，Mono 下永不取壁纸种子色。
 * 合并批次：`cyberpunk` 参数随赛博特化色板退役删除 —— 赛博档（HUD
 * 主线）不再特化玻璃色板（隔离裁决见上）。
 */
@Composable
fun derivedGlassPalette(
    darkTheme: Boolean,
    mono: Boolean = false,
): AbyssGlassPalette {
    if (mono) return AbyssGlassPalette.Mono
    val scheme = MaterialTheme.colorScheme
    return if (darkTheme) {
        // 动态深色：基于 surface 做黑膜
        AbyssGlassPalette.Dark.copy(
            barTintStart = scheme.surface.copy(alpha = 0.30f),
            barTintEnd = scheme.surface.copy(alpha = 0.05f),
        )
    } else {
        // 动态浅色：N-UI-011 同步乳白玻璃基线（与静态 Light 同值：92%/72%
        // 白膜 + 55% 液滴）—— 动态取色档与固定档的底栏观感不得分叉。
        AbyssGlassPalette.Light.copy(
            barTintStart = Color.White.copy(alpha = 0.92f)
                .compositeOver(scheme.surface.copy(alpha = 0.10f)),
            barTintEnd = Color.White.copy(alpha = 0.72f),
        )
    }
}
