package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.abyss.tools.core.designsystem.component.rememberReducedMotion

/**
 * N-UI-008 §2.1 · HUD 令牌解析器（只读，不回写）。
 *
 * 子树内组件经本对象决定「读 HUD 令牌还是读原令牌」：
 *  - HUD 未启用（Local 为 null）→ 一律回落原令牌（默认路径与基线
 *    逐字节一致，AC-1）；
 *  - HUD 启用 → 消费方按需取 hud.* 令牌；解析器不向任何 Local / pref /
 *    单例写入（§2.1 硬约束 2 —— AC-10 隔离核心的读取侧收口）。
 */
object HudThemeResolver {

    /** HUD 是否在本 composition 作用域内启用。 */
    val hudActive: Boolean
        @Composable get() = LocalHudTheme.current != null

    /**
     * 颜色令牌二选一：HUD 启用取 [hud]，否则取 [original]。
     * （原令牌通常是 `MaterialTheme.colorScheme.*` 语义 role。）
     */
    @Composable
    fun color(hud: Color, original: Color): Color =
        if (LocalHudTheme.current != null) hud else original
}

/** 契约便捷扩展：动效档运行时投影（含系统减弱动效只读裁决）。 */
@Composable
fun HudThemeContract.resolvedMotionProfile(): HudMotionProfile =
    resolveHudMotion(motion, rememberReducedMotion())
