package com.abyss.tools.feature.settings

// LG-WP-001 · 透传态显示卡（「系统壁纸桥」卡之后）：透传纱罩强度 + 亮壁纸白纱。
// 壁纸映射（N-WP-008）T0 透传生效时页面内容直接压在系统壁纸上 —— 本卡把
// 「壁纸与界面之间」的可读性交给用户调；默认强度 0 = 壁纸本色直出（零回归）。
// 如实口径（CORE-006 纪律）：未透传时明确告知调校暂不可见；明暗判定行说明
// 本次会盖黑纱还是白纱（判定与渲染侧同源：wallpaperScrimIsDark）。

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.background.WallpaperSourceKind
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.wallpaperbridge.LocalWallpaperThemeSnapshot
import com.abyss.tools.core.wallpaperbridge.PassthroughVeilPolicy
import com.abyss.tools.core.wallpaperbridge.WallpaperThemeSnapshot
import com.abyss.tools.core.wallpaperbridge.wallpaperScrimIsDark
import com.abyss.tools.feature.wallpaper.LocalWallpaperResolution
import kotlin.math.roundToInt

@Composable
internal fun PassthroughDisplayCard(settings: SettingsRepository) {
    val resolution = LocalWallpaperResolution.current
    val theme = LocalWallpaperThemeSnapshot.current
    val live = resolution?.renderedSource == WallpaperSourceKind.SYSTEM_TRANSPARENCY
    // 与渲染侧同一口径：壁纸明暗提示优先，缺席时回落主题明暗。
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val wallpaperDark = wallpaperScrimIsDark(theme, darkTheme)
    val whiteForLight = settings.passthroughVeilWhite
    var strengthDraft by remember(settings.passthroughVeilStrength) {
        mutableFloatStateOf(settings.passthroughVeilStrength)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "透传态显示",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "透传时页面直接压在壁纸上，纱罩越强越好读、壁纸越淡", // keep-text: 透传纱罩一句话说明（设置项语义）
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusChip(
                text = if (live) "透传生效" else "未透传",
                tone = if (live) ChipTone.OK else ChipTone.INFO,
            )
        }

        if (!live) {
            Text(
                text = "当前未透传：下列调校在系统壁纸桥透传生效后才可见", // keep-text: 降级必须可见可解释（未透传时调校不可见）
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "纱罩强度",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(strengthDraft * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = strengthDraft,
            onValueChange = { strengthDraft = it },
            onValueChangeFinished = { settings.passthroughVeilStrength = strengthDraft },
            valueRange = 0f..PassthroughVeilPolicy.STRENGTH_MAX,
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "亮壁纸用白纱",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = resolveVeilModeLine(theme = theme, wallpaperDark = wallpaperDark, whiteForLight = whiteForLight),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = whiteForLight,
                onCheckedChange = { settings.passthroughVeilWhite = it },
            )
        }
    }
}

/** 纱罩明暗说明行（纯函数，设置页与渲染侧同源口径）。 */
internal fun resolveVeilModeLine(
    theme: WallpaperThemeSnapshot?,
    wallpaperDark: Boolean,
    whiteForLight: Boolean,
): String {
    val source = if (theme == null) "系统未提供壁纸明暗提示，按主题明暗判定" else "按壁纸明暗判定"
    val veil = when {
        wallpaperDark -> "本次盖黑纱"
        whiteForLight -> "本次盖白纱"
        else -> "本次盖黑纱（亮壁纸白纱已关）"
    }
    return "$source：$veil"
}
