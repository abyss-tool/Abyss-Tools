// 主题中心（设置 → 界面 → 主题）：全部主题的汇聚页 —— 当前主题 hero 卡 +
// 全部主题列表（预览即所得，点卡片即用，齿轮进主题设置）+ 相关设置入口。
// 主题完全隔离批：列表数据源 = AbyssThemeRegistry.ALL，不在页面里逐档硬编码。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.AbyssThemeRegistry
import com.abyss.tools.core.designsystem.theme.AbyssThemeSpec
import com.abyss.tools.core.designsystem.theme.hud.LocalCyberpunkThemeRequester

/**
 * 主题切换单入口（UI 侧）：进入赛博档经幕布请求通道；**离开**赛博档同样经幕布
 *（#463 · N-UI-009 §5.3 不露中间态）—— 先请求关闭赛博档，待幕布揭示后把
 * 目标档落到仓储；其余方向直写仓储（互斥由写入侧裁决）。
 */
@Composable
internal fun rememberThemeApplier(settings: SettingsRepository): (AbyssThemeSpec) -> Unit {
    val requester = LocalCyberpunkThemeRequester.current
    var pendingTarget by remember { mutableStateOf<AppearanceThemeId?>(null) }
    val transitioning = requester?.isTransitioning?.value ?: false
    LaunchedEffect(transitioning) {
        if (!transitioning) {
            val target = pendingTarget
            pendingTarget = null
            if (target != null && settings.themeId != target) settings.applyTheme(target)
        }
    }
    return { spec ->
        when {
            spec.id == AppearanceThemeId.CYBERPUNK && requester != null ->
                requester.requestCyberpunkTheme(true)
            settings.themeId == AppearanceThemeId.CYBERPUNK && requester != null -> {
                pendingTarget = spec.id
                requester.requestCyberpunkTheme(false)
            }
            else -> settings.applyTheme(spec.id)
        }
    }
}

/** 主题中心可见清单（灰度开关 THEME_*_V1 与旧外观页同源；BASE 恒可见）。 */
internal fun visibleThemeSpecs(): List<AbyssThemeSpec> = AbyssThemeRegistry.ALL.filter { spec ->
    when (spec.id) {
        AppearanceThemeId.BASE -> true
        AppearanceThemeId.MONO -> THEME_MONO_V1
        AppearanceThemeId.CYBERPUNK -> THEME_CYBERPUNK_V1
        AppearanceThemeId.STOMPBOX -> THEME_STOMPBOX_V1
        AppearanceThemeId.TUFT -> THEME_TUFT_V1
        AppearanceThemeId.POSY -> THEME_POSY_V1
        AppearanceThemeId.EMBER -> THEME_EMBER_V1
        AppearanceThemeId.IVORY -> THEME_IVORY_V1
        AppearanceThemeId.TIDELAMP -> THEME_TIDELAMP_V1
        AppearanceThemeId.CANDYWHEEL -> THEME_CANDYWHEEL_V1
    }
}

@Composable
fun ThemeHubScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    onOpenThemeSettings: (AppearanceThemeId) -> Unit,
    onOpenAppearanceDetail: ((String) -> Unit)? = null,
) {
    val applyTheme = rememberThemeApplier(settings)
    val visible = visibleThemeSpecs()
    val current = AbyssThemeRegistry.of(settings.themeId)
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsDetailHeader(title = "主题", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(
                title = "主题中心",
                trailing = { StatusChip(text = "${visible.size} 款", tone = ChipTone.INFO) },
            )
            Text(
                text = "每款主题独立维护色板 / 字阶 / 组件与玩法，点卡片即用，齿轮进主题设置",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ThemeTile(
                spec = current,
                active = true,
                onApply = { applyTheme(current) },
                onOpenSettings = { onOpenThemeSettings(current.id) },
            )
            SectionHeader(title = "全部主题")
            visible.filter { it.id != current.id }.forEach { spec ->
                ThemeTile(
                    spec = spec,
                    active = false,
                    onApply = { applyTheme(spec) },
                    onOpenSettings = { onOpenThemeSettings(spec.id) },
                )
            }
            SectionHeader(title = "相关设置")
            ListRowCard(
                icon = AbyssIcons.icon("brush"),
                title = "玻璃与液滴",
                badge = {
                    StatusChip(
                        text = if (current.usesLiquidGlass) "生效" else "本档不适用",
                        tone = if (current.usesLiquidGlass) ChipTone.OK else ChipTone.NEUTRAL,
                    )
                },
                onClick = { onOpenAppearanceDetail?.invoke(AppearanceDetailPages.GLASS) },
            )
            ListRowCard(
                icon = AbyssIcons.icon("wallpaper"),
                title = "自定义壁纸",
                onClick = { onOpenAppearanceDetail?.invoke(AppearanceDetailPages.WALLPAPER) },
            )
        }
    }
}

/** 主题卡片：预览区（规格自带）+ 名称 / 副标题 + 状态 + 齿轮；点卡即用。 */
@Composable
private fun ThemeTile(
    spec: AbyssThemeSpec,
    active: Boolean,
    onApply: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(enabled = !active, role = Role.Button, onClickLabel = "使用${spec.displayName}", onClick = onApply)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = spec.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = spec.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusChip(
                text = if (active) "使用中" else "可用",
                tone = if (active) ChipTone.OK else ChipTone.NEUTRAL,
            )
            Spacer(Modifier.size(6.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "${spec.displayName}设置", onClick = onOpenSettings)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AbyssIcons.icon("tune"),
                    contentDescription = "${spec.displayName}设置",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        spec.Preview(modifier = Modifier.fillMaxWidth())
        if (!active) {
            TextButton(onClick = onApply) {
                Text(text = "使用此主题", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
