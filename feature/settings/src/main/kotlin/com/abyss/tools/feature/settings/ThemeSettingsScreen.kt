// 主题设置页（设置 → 界面 → 主题 → 某款主题）：试玩区（在主题自身的
// MaterialTheme 里渲染预览 + 专属组件，选项改动即时可见）+ 使用状态 +
// 主题专属可玩选项 + 该档既有专属控制 + 相关设置。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.AbyssThemeRegistry
import com.abyss.tools.core.designsystem.theme.AbyssThemeSpec
import com.abyss.tools.core.designsystem.theme.LocalThemeOptionValues
import com.abyss.tools.core.designsystem.theme.ThemeOptionSpec
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelCharm
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberSparkRow
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideRule
import com.abyss.tools.core.designsystem.theme.mono.MonoLedStrip
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyRibbonTag
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxKnob
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampGlowDot
import com.abyss.tools.core.designsystem.theme.tufttally.TuftStitchDivider

@Composable
fun ThemeSettingsScreen(
    themeId: String,
    settings: SettingsRepository,
    hudTheme: HudThemeController? = null,
    onBack: () -> Unit,
    onOpenAppearanceDetail: ((String) -> Unit)? = null,
) {
    val spec = AbyssThemeRegistry.byIdOrNull(themeId)
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsDetailHeader(title = spec?.displayName ?: "主题", onBack = onBack)
        if (spec == null) {
            Text(
                text = "未知主题：$themeId",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(20.dp),
            )
            return
        }
        val applyTheme = rememberThemeApplier(settings)
        val active = settings.themeId == spec.id
        val options = settings.themeOptions.snapshot
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(
                title = "试玩区",
                trailing = { StatusChip(text = if (active) "使用中" else "未启用", tone = if (active) ChipTone.OK else ChipTone.NEUTRAL) },
            )
            // 在主题自身的 MaterialTheme 里渲染：预览与专属组件按该档令牌绘制，
            // 选项值经 LocalThemeOptionValues 注入 —— 改选项即刻看到效果。
            CompositionLocalProvider(LocalThemeOptionValues provides options) {
                AbyssTheme(
                    themeId = spec.id,
                    cyberpunkAccent = settings.cyberpunkAccent,
                    candyWheelBody = settings.candyWheelBody,
                    themeOptions = options,
                    // #462：试玩区预览不触碰窗口级系统栏图标
                    applySystemBars = false,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        spec.Preview(modifier = Modifier.fillMaxWidth())
                        ThemePlayground(spec)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = spec.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (active) {
                    OutlinedButton(onClick = { applyTheme(spec) }) {
                        Text(text = "重新应用", color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    Button(onClick = { applyTheme(spec) }) {
                        Text(text = "使用此主题", color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
            if (spec.options.isNotEmpty()) {
                SectionHeader(title = "主题玩法")
                spec.options.forEach { option ->
                    ThemeOptionCard(
                        option = option,
                        currentId = settings.themeOptions.choiceOf(option),
                        onPick = { settings.themeOptions.set(option, it) },
                    )
                }
            }
            // 该档既有专属控制：赛博档（HUD 动效四档 + 随机换装说明）与糖果档
            //（机身色）沿用原卡，不复制逻辑。
            when (spec.id) {
                AppearanceThemeId.CYBERPUNK -> CyberpunkThemeCard(settings = settings, hudTheme = hudTheme)
                AppearanceThemeId.CANDYWHEEL -> CandyWheelThemeCard(settings = settings)
                else -> Unit
            }
            SectionHeader(title = "相关设置")
            if (spec.usesLiquidGlass) {
                ListRowCard(
                    icon = AbyssIcons.icon("brush"),
                    title = "玻璃与液滴",
                    onClick = { onOpenAppearanceDetail?.invoke(AppearanceDetailPages.GLASS) },
                )
            }
            ListRowCard(
                icon = AbyssIcons.icon("theater"),
                title = "返回主题中心",
                onClick = onBack,
            )
        }
    }
}

/** 主题专属组件试玩：每档一个新组件，验证「选项 → 组件」即时联动。 */
@Composable
private fun ThemePlayground(spec: AbyssThemeSpec) {
    when (spec.id) {
        AppearanceThemeId.MONO -> MonoLedStrip(level = 0.62f, cells = 10)
        AppearanceThemeId.STOMPBOX -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StompboxKnob(value = 0.25f)
            StompboxKnob(value = 0.8f)
        }
        AppearanceThemeId.TUFT -> TuftStitchDivider(Modifier.fillMaxWidth())
        AppearanceThemeId.POSY -> PosyRibbonTag(text = "缎带标签")
        AppearanceThemeId.EMBER -> EmberSparkRow(count = 8)
        AppearanceThemeId.IVORY -> IvoryTideRule(Modifier.fillMaxWidth())
        AppearanceThemeId.TIDELAMP -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TideLampGlowDot(on = true)
            TideLampGlowDot(on = false)
        }
        AppearanceThemeId.CANDYWHEEL -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CandyWheelCharm(size = 22.dp)
            Text(text = "挂饰随选项变化", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        else -> Unit
    }
}

/** 选项卡：标题 + 当前值徽章 + 候选 FilterChip（带色样）。 */
@Composable
private fun ThemeOptionCard(
    option: ThemeOptionSpec,
    currentId: String,
    onPick: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = option.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            StatusChip(
                text = option.choices.firstOrNull { it.id == currentId }?.label ?: option.defaultChoiceId,
                tone = ChipTone.INFO,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            option.choices.forEach { choice ->
                FilterChip(
                    selected = choice.id == currentId,
                    onClick = { onPick(choice.id) },
                    label = { Text(text = choice.label) },
                    leadingIcon = choice.swatch?.let { swatch ->
                        {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(swatch),
                            )
                        }
                    },
                )
            }
        }
    }
}
