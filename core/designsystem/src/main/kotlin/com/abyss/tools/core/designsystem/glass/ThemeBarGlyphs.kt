// 底栏槽位字形（玻璃底栏 / 各主题底栏共用；自 ThemeBottomBars.kt 迁出）。
package com.abyss.tools.core.designsystem.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.MonoColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDimens
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxNightColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxPreviewConsts
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxHardShadow
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxPressIntoShadow
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelDimens
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelNightColors
import com.abyss.tools.core.designsystem.theme.posylaurel.posyPressIntoShadow
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDayColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDimens
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonPillShape
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHue
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideNightColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTidePillShape
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryCapsuleShadow
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryPressDim
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDimens
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampNightColors
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampPressScale
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampTabBarShadow
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelDimens
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelPressScale
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelRingShadow
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryTide
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDimens
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyNightColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyPillShape
import com.abyss.tools.core.designsystem.theme.tufttally.tuftDropEdge
import com.abyss.tools.core.designsystem.theme.tufttally.tuftPressIntoEdge
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.pressScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
/**
 * 槽位字形（静态图标层 ③ / 取景窗 4c 共用，R02 单一基准）：图标 + 标签
 * 两段列（[NavGlyphRowVerticalPadding] 统一垂直 padding）；[iconScale] 对
 * 整个字形块 `graphicsLayer` 缩放并固定 [TransformOrigin.Center] —— 放大后
 * 几何中心不漂移（旧实现只缩 Icon 且用 -8dp 跨高度补偿，视觉重心上移）。
 */
@Composable
internal fun NavGlyph(
    item: AbyssNavItem,
    tint: Color,
    modifier: Modifier = Modifier,
    iconScale: Float = 1f,
) {
    Column(
        modifier = modifier
            .then(
                if (iconScale != 1f) Modifier.graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    transformOrigin = TransformOrigin.Center
                } else Modifier,
            )
            .padding(vertical = NavGlyphRowVerticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (item.badge != null) {
            BadgedBox(
                badge = {
                    Text(
                        text = item.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.error)
                            .padding(horizontal = 4.dp),
                    )
                },
            ) {
                GlyphIcon(item, tint)
            }
        } else {
            GlyphIcon(item, tint)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}

@Composable
private fun GlyphIcon(item: AbyssNavItem, tint: Color) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}

/**
 * 主题底栏选中微动效（八档主题底栏共用）：选中项容器 1.0 → [emphasized]
 * 的空间弹簧缩放（MaterialTheme.motionScheme；reduced-motion 时为标准
 * 直切）—— 换 tab 时「选中项轻轻弹起」，未选中项回落，不改变各档排版。
 */
@Composable
fun Modifier.barSelectionScale(selected: Boolean, emphasized: Float = 1.04f): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (selected) emphasized else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "themeBarSelectionScale",
    )
    return if (scale == 1f) this else graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
