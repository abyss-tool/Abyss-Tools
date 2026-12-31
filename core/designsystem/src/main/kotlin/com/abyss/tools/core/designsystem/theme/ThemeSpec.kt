// 主题规格注册表（主题完全隔离批）：每个主题在**自己的包**里实现 [AbyssThemeSpec]，
// 把身份（id / 名称 / 副标题）、色板、字阶、形状、玻璃色板与可玩选项全部封装在
// 包内；宿主（Theme.kt 解析器 / 设置主题中心 / 装配点）只按 AppearanceThemeId
// 取规格，不再在共享文件里展开逐档 when 分支。
package com.abyss.tools.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.theme.base.BaseThemeSpec
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody

/** 单个可玩选项的候选项（[swatch] 非空时设置页渲染色样）。 */
data class ThemeOptionChoice(
    val id: String,
    val label: String,
    val swatch: Color? = null,
)

/** 全部主题选项的当前值（key → choiceId）；宿主在 AbyssTheme 装配点注入。 */
data class ThemeOptionValues(val values: Map<String, String> = emptyMap()) {
    companion object {
        val EMPTY = ThemeOptionValues()
    }
}

/** 主题专属可玩选项声明 —— 由各主题包内的 Spec 持有，设置页按此渲染选择条。 */
data class ThemeOptionSpec(
    val key: String,
    val title: String,
    val defaultChoiceId: String,
    val choices: List<ThemeOptionChoice>,
) {
    /** 坏值 fail-closed 回默认候选项（不猜测、不崩溃）。 */
    fun choice(values: ThemeOptionValues): ThemeOptionChoice {
        val id = values.values[key] ?: defaultChoiceId
        return choices.firstOrNull { it.id == id } ?: choices.first()
    }
}

val LocalThemeOptionValues = compositionLocalOf { ThemeOptionValues.EMPTY }

/**
 * 主题规格 —— 每个主题包的唯一对外契约。宿主零分支：取规格 → 调方法。
 * 色板 / 字阶 / 形状与旧 resolveAbyss* 分支语义逐字同构（零行为变化），
 * 仅把「哪一档用哪套令牌」的知识从 Theme.kt 迁回各主题包。
 */
interface AbyssThemeSpec {
    val id: AppearanceThemeId

    /** 设置主题中心展示名（中文）。 */
    val displayName: String

    /** 一句话风格说明（≤ 18 字，不含句号 —— ui_text_budget 纪律）。 */
    val tagline: String

    /** 是否走液态玻璃管线（false = 主题自带平涂 / 实底卡面语汇）。 */
    val usesLiquidGlass: Boolean

    /** 主题是否允许壁纸动态取色（仅 BASE 档为 true，与旧裁决同构）。 */
    val allowsDynamicColor: Boolean get() = false

    fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme

    fun typography(): Typography

    fun shapes(): Shapes

    fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette

    /** 主题专属可玩选项（空 = 该档无选项）。 */
    val options: List<ThemeOptionSpec> get() = emptyList()

    /** 主题预览（主题中心卡片 / 主题设置页试玩区）；缺省 = 本档色带 + 名称。 */
    @Composable
    fun Preview(modifier: Modifier) {
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val scheme = colorScheme(dark, null, CandyWheelBody.CYAN, LocalThemeOptionValues.current)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(scheme.background)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = displayName,
                style = typography().titleMedium,
                color = scheme.onBackground,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(scheme.primary, scheme.secondary, scheme.tertiary, scheme.surfaceVariant).forEach { c ->
                    Box(Modifier.size(22.dp).clip(CircleShape).background(c))
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(scheme.primary.copy(alpha = 0.6f)),
                )
            }
        }
    }
}

/**
 * 强调色重着色（可玩选项落到 Material 角色的唯一通道）：只改 primary /
 * tertiary 两族，背景与表面零改动 —— 主题的纸面 / 画布语义不被选项冲掉。
 */
fun ColorScheme.withAccent(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    tertiary: Color = primary,
    onTertiary: Color = onPrimary,
): ColorScheme = copy(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    tertiary = tertiary,
    onTertiary = onTertiary,
)

/**
 * 单色强调落板：按强调色亮度推导 on 色 / 容器色（无需每个候选手工配四色），
 * 表面色取自原方案 —— 容器始终「长在」该档纸面上。
 */
fun ColorScheme.withAccentOf(accent: Color): ColorScheme {
    // #464：黑白分界取相对亮度 0.179（WCAG 黑白对比交叉点），中亮度强调色用深字
    val on = if (accent.luminance() > 0.179f) Color(0xFF111111) else Color(0xFFFFFFFF)
    val container = accent.copy(alpha = 0.18f).compositeOver(surface)
    return withAccent(
        primary = accent,
        onPrimary = on,
        primaryContainer = container,
        onPrimaryContainer = onSurface,
    )
}

/** 主题注册表：全部主题规格的唯一清单（BASE 居首 = 默认档）。 */
object AbyssThemeRegistry {
    val ALL: List<AbyssThemeSpec> = listOf(
        BaseThemeSpec,
        com.abyss.tools.core.designsystem.theme.mono.MonoThemeSpec,
        com.abyss.tools.core.designsystem.theme.cyberpunk.CyberpunkThemeSpec,
        com.abyss.tools.core.designsystem.theme.stompbox.StompboxThemeSpec,
        com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyThemeSpec,
        com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelThemeSpec,
        com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonThemeSpec,
        com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideThemeSpec,
        com.abyss.tools.core.designsystem.theme.tidelamp.TideLampThemeSpec,
        com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelThemeSpec,
    )

    private val byId: Map<AppearanceThemeId, AbyssThemeSpec> = ALL.associateBy { it.id }

    fun of(id: AppearanceThemeId): AbyssThemeSpec = byId[id] ?: BaseThemeSpec

    /** 路由参数解析（大小写不敏感；未知 id 返回 null，调用方 fail-closed）。 */
    fun byIdOrNull(rawId: String?): AbyssThemeSpec? {
        if (rawId.isNullOrBlank()) return null
        return ALL.firstOrNull { it.id.name.equals(rawId, ignoreCase = true) }
    }
}
