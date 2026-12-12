package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkTheme
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme

/**
 * N-UI-008 §2.1 / M5.1 · 深渊 HUD 主题 wrapper —— 唯一装配通道。
 *
 * 只在本子树内 `provides` [LocalHudTheme]（旁路 Local）；**不**改写既有
 * `LocalAbyssGlassPalette` / Typography / Shapes / LocalMonoTheme /
 * LocalCyberpunkTheme —— 这些 Local 原样透传（§2.1 硬约束 1/4）。
 *
 * M5.1 全局覆盖修复（用户反馈「一级界面 / 二级页面 / 三级页面无法适配」）：
 * 九处锚点改造只能覆盖 `AbyssCard` / `Components` / `Glass` 等组件，页面里
 * 大量 `Surface` / `Scaffold` / `ListItem` 仍直接消费 `MaterialTheme.colorScheme`，
 * 于是页面仍是默认蓝黑。现 wrapper 在 HUD 作用域内以 [hudColorScheme]
 * 派生一层**新的** `MaterialTheme`，让全部 M3 组件自动获得红黑战术色：
 *  - 派生的是新实例，**不回写** AbyssTheme 原 colorScheme / 任何既有 pref；
 *  - 仅 `enabled && !mono && !cyber` 时派生 —— mono / cyber 档整档优先，
 *    HUD 不接管（渲染共存裁决，档位值零读写）；
 *  - 关闭态 `LocalHudTheme = null` 且不包 `MaterialTheme`，默认路径逐字
 *    不变（AC-1 零漂移）。
 *
 * 装配点：根 Composable（MainActivity）+ 三个独立 composition 宿主
 * （过渡壳背景宿主 / 分页 tab 宿主 / mpkg 打开页）—— 四处均放在
 * `AbyssTheme` **内侧**，以读取 mono / cyber 档位。
 *
 * - `enabled = false`：Local 提供 `null`，全部消费方走原路径，wrapper
 *   为空实现（零额外绘制、零额外重组，§6）；
 * - `enabled = true`：提供 [DefaultHudTheme] 契约（冻结令牌 + 玻璃外观
 *   变体 + 装饰规格 + 动效档）；系统「减少动态效果」开启时 FULL 档自动
 *   落 REDUCED_MOTION（消费方经 `resolvedMotionProfile()` 只读探测）；
 * - 主题切换不重建 Activity —— 仅 LocalHudTheme / 派生 MaterialTheme 重组。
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
    // mono / cyber 两档为整档替换，早退优先；HUD 仅在默认 M3 玻璃档生效。
    val mono = LocalMonoTheme.current
    val cyber = LocalCyberpunkTheme.current
    val hudActive = enabled && !mono && !cyber
    // 系统减弱动效的只读裁决不在此处内联 —— 消费方经 resolvedMotionProfile()
    // 单点解析（本 wrapper 只下发用户所选档位，保持契约纯数据）。
    val contract = if (hudActive) {
        remember(motion) { DefaultHudTheme(motion) }
    } else {
        null
    }
    CompositionLocalProvider(LocalHudTheme provides contract) {
        if (hudActive) {
            MaterialTheme(
                colorScheme = hudColorScheme(),
                typography = MaterialTheme.typography,
                shapes = MaterialTheme.shapes,
                motionScheme = MaterialTheme.motionScheme,
                content = content,
            )
        } else {
            content()
        }
    }
}
