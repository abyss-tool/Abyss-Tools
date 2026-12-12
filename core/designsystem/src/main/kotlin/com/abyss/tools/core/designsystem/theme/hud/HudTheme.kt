package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

/**
 * N-UI-008 §2.1 · 深渊 HUD 主题 wrapper —— 唯一装配通道。
 *
 * 只在本子树内 `provides` [LocalHudTheme]（旁路 Local）；**不**改写既有
 * `LocalColorScheme` / `LocalAbyssGlassPalette` / Typography / Shapes /
 * LocalMonoTheme / LocalCyberpunkTheme —— 组件树结构零改动（§2.1 硬约束
 * 1/4）。装配点：根 Composable（MainActivity）+ 三个独立 composition 宿主
 * （过渡壳背景宿主 / 分页 tab 宿主 / mpkg 打开页）各外包一层 —— 每处一行。
 *
 * - `enabled = false`：Local 提供 `null`，全部消费方走原路径，wrapper
 *   为空实现（零额外绘制、零额外重组，§6）；
 * - `enabled = true`：提供 [DefaultHudTheme] 契约（冻结令牌 + 玻璃外观
 *   变体 + 装饰规格 + 动效档）；系统「减少动态效果」开启时 FULL 档自动
 *   落 REDUCED_MOTION（[rememberReducedMotion] 只读探测，fail-open ——
 *   动效检测自身绝不能成为新故障源，与既有 HUD 层同源裁决）；
 * - 主题切换不重建 Activity —— 仅 LocalHudTheme 重组（§6）。
 *
 * 注意：本 wrapper **不消费** Material You 取色结果（HudTokens 固定色板，
 * §2.2）；`dynamicColor` 等既有开关保持用户原值，由 AbyssTheme 原样装配。
 */
@Composable
fun HudTheme(
    enabled: Boolean,
    motion: HudMotion = HudMotion.FULL,
    content: @Composable () -> Unit,
) {
    // 系统减弱动效的只读裁决不在此处内联 —— 消费方经 resolvedMotionProfile()
    // 单点解析（本 wrapper 只下发用户所选档位，保持契约纯数据）。
    val contract = if (enabled) {
        remember(motion) { DefaultHudTheme(motion) }
    } else {
        null
    }
    CompositionLocalProvider(LocalHudTheme provides contract) {
        content()
    }
}
