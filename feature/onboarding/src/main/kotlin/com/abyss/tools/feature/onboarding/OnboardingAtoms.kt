package com.abyss.tools.feature.onboarding
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.theme.AbyssSpacing

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 每步的徽标图标与分级色板（与步骤语义一一对应，无 emoji）。internal：供同模块单测钉步序徽标。 */
internal data class HeroVisual(val icon: ImageVector, val tone: ChipTone)

internal fun heroFor(step: Int): HeroVisual = when (step) {
    0 -> HeroVisual(Icons.Rounded.Layers, ChipTone.OK)
    1 -> HeroVisual(Icons.Rounded.Key, ChipTone.INFO)
    2 -> HeroVisual(Icons.Rounded.Power, ChipTone.WARN)
    3 -> HeroVisual(Icons.Rounded.Apps, ChipTone.INFO)
    4 -> HeroVisual(Icons.Rounded.Tune, ChipTone.INFO)
    5 -> HeroVisual(Icons.Rounded.Verified, ChipTone.ULTRA)
    6 -> HeroVisual(Icons.Rounded.Explore, ChipTone.INFO)
    else -> HeroVisual(Icons.Rounded.CheckCircle, ChipTone.OK)
}

/** M3E 步骤徽标：图标与色板随步进做 scale morph；reduced motion 直切。 */
@Composable
internal fun HeroBadge(
    step: Int,
    fadeSpec: FiniteAnimationSpec<Float>,
    scaleSpec: FiniteAnimationSpec<Float>,
) {
    val reduced = rememberReducedMotion()
    val enter = if (reduced) {
        EnterTransition.None
    } else {
        fadeIn(fadeSpec) + scaleIn(scaleSpec)
    }
    val exit = if (reduced) {
        ExitTransition.None
    } else {
        fadeOut(fadeSpec) + scaleOut(scaleSpec)
    }
    AnimatedContent(
        targetState = step,
        transitionSpec = { enter togetherWith exit },
        label = "onboarding_hero_badge",
    ) { current ->
        val visual = heroFor(current)
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = visual.tone.container,
            contentColor = visual.tone.content,
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.tone.content,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
    }
}

/** M3E 步骤标题组（与固定徽标配合，随内容横滑入场）。 */
@Composable
internal fun StepHeading(
    eyebrow: String,
    title: String,
    subtitle: String,
) {
    Text(
        text = eyebrow,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
    )
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMediumEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 双列能力磁贴（M3 分级色板表达功能域）。 */
@Composable
internal fun RowScope.FeatureTile(
    icon: ImageVector,
    title: String,
    description: String,
    tone: ChipTone,
) {
    AbyssCard(
        modifier = Modifier.weight(1f),
        containerRole = MaterialTheme.colorScheme.surfaceContainerLow,
        contentPadding = AbyssSpacing.M,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tone.content,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.size(AbyssSpacing.S))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * N-ENG-011 地标保留 + M3 重做：引导页统一卡片。
 *
 * 由 core:designsystem 的 [AbyssCard] 承接 HUD 切角 / Mono / 各风格档分支，
 * 默认 M3 档按 [ChipTone] 取主题色板；标题以图标 + 分级色 + 文案呈现。
 */
@Composable
internal fun PermissionCard(
    title: String,
    icon: ImageVector,
    tone: ChipTone = ChipTone.NEUTRAL,
    content: @Composable ColumnScope.() -> Unit,
) {
    AbyssCard(
        modifier = Modifier.fillMaxWidth(),
        containerRole = tone.container,
        contentPadding = AbyssSpacing.Card,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = tone.content.copy(alpha = 0.14f),
                contentColor = tone.content,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tone.content,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = tone.content,
            )
        }
        Spacer(Modifier.size(AbyssSpacing.M))
        content()
    }
}

/** 四通道状态行：图标 + 语义色 + 标签 + 取值（取值变化走淡入淡出）。 */
@Composable
internal fun StatusRow(
    label: String,
    value: String,
    ready: Boolean,
    fadeSpec: FiniteAnimationSpec<Float>,
    modifier: Modifier = Modifier,
) {
    val tone = if (ready) ChipTone.OK else ChipTone.WARN
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = AbyssSpacing.XS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = tone.content,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(AbyssSpacing.S))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        AnimatedContent(
            targetState = value,
            transitionSpec = { fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec) },
            label = "status_value",
        ) { current ->
            Text(
                text = current,
                style = MaterialTheme.typography.labelLarge,
                color = tone.content,
            )
        }
    }
}

/** 编号步骤条（替代 circled-number 字符，M3 胶囊序号 + 连接文案）。 */
@Composable
internal fun NumberedStep(number: Int, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AbyssSpacing.XS),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = ChipTone.INFO.container,
            contentColor = ChipTone.INFO.content,
            modifier = Modifier.size(28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "$number",
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = ChipTone.INFO.content,
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(top = AbyssSpacing.XS),
        )
    }
}

@Composable
internal fun NoteLine(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun TipLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AbyssSpacing.XS),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = ChipTone.INFO.content,
            modifier = Modifier.weight(0.35f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
