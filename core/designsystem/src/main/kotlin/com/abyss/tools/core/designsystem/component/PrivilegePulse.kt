package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.PrivilegePulseState
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme

/**
 * 仪表盘视觉卡底部「权限指示灯条」：极窄胶囊，纯展示、无文字无图标。
 *
 * 状态到颜色的映射由 [PrivilegePulseState] 决定（绿=完全授权 / 黄=受限 /
 * 红=缺失 / 灰=未激活）；颜色切换走 180ms ease-in-out，绿色态叠加极轻微
 * 呼吸（alpha 0.72–1.0），reduced motion 下全部直切。
 *
 * 业务页只传 `state` 与宽度修饰符 —— 色值与动效参数收敛在调色板层，
 * 不触碰 feature 侧的硬编码 token 红线（ui_token_lint T1/T3）。
 */
@Composable
fun PrivilegePulseBar(
    state: PrivilegePulseState,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val targetColor = pulseBarColor(state)
    val color by animateColorAsState(
        targetValue = targetColor,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            // 150–200ms ease-in-out：颜色过渡平滑但不拖沓。
            tween(durationMillis = 180, easing = FastOutSlowInEasing)
        },
        label = "privilege_pulse_color",
    )
    val barModifier = modifier
        .clip(CircleShape)
        .semantics { contentDescription = "权限状态：${state.label}" }
        .background(color)

    if (state == PrivilegePulseState.GRANTED && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "privilege_pulse")
        val pulseAlpha by transition.animateFloat(
            initialValue = 0.72f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "privilege_pulse_alpha",
        )
        Box(
            modifier = barModifier.graphicsLayer { alpha = pulseAlpha },
        ) {}
    } else {
        Box(modifier = barModifier) {}
    }
}

/** 指示灯条高度（4dp 扁平窄条，圆角由 CircleShape 收成半圆胶囊）。 */
val PrivilegePulseBarHeight = 4.dp

@Composable
private fun pulseBarColor(state: PrivilegePulseState): Color {
    val mono = LocalMonoTheme.current
    val hud = LocalHudTheme.current
    return when {
        // Mono 档：明度分层（不靠色相），与 ARC-012 单色化纪律一致。
        mono -> when (state) {
            PrivilegePulseState.GRANTED -> MaterialTheme.colorScheme.onSurface
            PrivilegePulseState.LIMITED -> MaterialTheme.colorScheme.onSurfaceVariant
            PrivilegePulseState.MISSING -> MaterialTheme.colorScheme.outline
            PrivilegePulseState.INACTIVE -> MaterialTheme.colorScheme.outlineVariant
        }

        // HUD 档：复用冻结语义色（成功绿 / 琥珀 / 洋红 / 面板灰）。
        hud != null -> when (state) {
            PrivilegePulseState.GRANTED -> HudTokens.Green
            PrivilegePulseState.LIMITED -> HudTokens.Amber
            PrivilegePulseState.MISSING -> HudTokens.Magenta
            PrivilegePulseState.INACTIVE -> HudTokens.TextDim.copy(alpha = 0.55f)
        }

        // 标准 M3 档：静态语义色对（深浅两档成对，色相不随动态取色漂移）。
        else -> {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            when (state) {
                PrivilegePulseState.GRANTED ->
                    if (dark) Color(0xFF4ADE80) else Color(0xFF1E8E5A)

                PrivilegePulseState.LIMITED ->
                    if (dark) Color(0xFFF5B942) else Color(0xFFB7791F)

                PrivilegePulseState.MISSING ->
                    if (dark) Color(0xFFE5534B) else Color(0xFFC0392B)

                PrivilegePulseState.INACTIVE ->
                    (if (dark) Color(0xFF9AA5B1) else Color(0xFF6B7785)).copy(alpha = 0.55f)
            }
        }
    }
}
