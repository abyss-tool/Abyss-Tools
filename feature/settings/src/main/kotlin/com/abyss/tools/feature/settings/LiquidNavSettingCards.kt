package com.abyss.tools.feature.settings

// LG-NAV-002 · 液态玻璃导航栏（实验版）专属设置页 + 卡片。负责人 2027-01-02：
// 「原版和实验版两个的液态玻璃设置要分开」—— 实验栏的开关 / 外观 / 透镜 / 手感
// 全部搬到本页，原版玻璃调校（玻璃与液滴页）不再混放实验栏条目。
// 如实口径（CORE-006 纪律）：未启用时明示调校不可见；无折射能力（Android 12 及以下）
// 时明示透镜 / 折射类调校不可见。全部数值经 LiquidNavDefaults 单一默认值源。
// LG-NAV-003（负责人 2027-01-02「增加更多液态玻璃设置和新特性设置」）：实时预览条 +
// 染色强度 / 液滴大小 / 图标放大 / 触碰弹性四项调优 + 标签模式 / 换页触感两项新特性。

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.glass.LiquidContainerStyle
import com.abyss.tools.core.designsystem.glass.LiquidNavLabelMode
import com.abyss.tools.core.designsystem.glass.LiquidNavPreviewBar
import com.abyss.tools.core.designsystem.glass.LiquidNavTuning
import com.abyss.tools.core.designsystem.glass.rememberLiquidGlassNavLink
import com.abyss.tools.core.designsystem.glass.resolveLiquidNavLabelMode
import com.abyss.tools.core.designsystem.glass.LiquidDropStyle
import com.abyss.tools.core.designsystem.glass.resolveLiquidContainerStyle
import com.abyss.tools.core.designsystem.glass.resolveLiquidDropStyle
import com.abyss.tools.core.designsystem.glass.resolveLiquidRefractionAvailable
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import kotlin.math.roundToInt

/** 三级页 · 液态玻璃导航栏（实验版专属：预览 / 开关 / 外观 / 透镜 / 手感 / 新特性）。 */
@Composable
internal fun LiquidNavDetailPage(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "液态玻璃导航栏")
        Box(Modifier.fillMaxWidth().entranceStagger(0)) { LiquidNavPreviewCard(settings) }
        Box(Modifier.fillMaxWidth().entranceStagger(1)) { LiquidNavBarCard(settings) }
        Box(Modifier.fillMaxWidth().entranceStagger(2)) { LiquidNavStyleCard(settings) }
        Box(Modifier.fillMaxWidth().entranceStagger(3)) { LiquidNavLensCard(settings) }
        Box(Modifier.fillMaxWidth().entranceStagger(4)) { LiquidNavFeelCard(settings) }
        Box(Modifier.fillMaxWidth().entranceStagger(5)) { LiquidNavFeatureCard(settings) }
    }
}

/** 预览卡：以当前外观 / 调优实时渲染一条实验栏（独立管线，点按只改预览选中）。 */
@Composable
internal fun LiquidNavPreviewCard(settings: SettingsRepository) {
    val nav = settings.liquidNav
    val link = rememberLiquidGlassNavLink(
        enabled = true,
        glassEnabled = true,
        container = nav.container,
        drop = nav.drop,
        iconLens = nav.iconLens,
        tuning = nav.tuning(),
        labels = nav.labelMode,
        haptics = nav.haptics,
    )
    val scheme = MaterialTheme.colorScheme
    LiquidNavCard {
        LiquidNavCardTitle(title = "实时预览", subtitle = "按当前外观 / 调优渲染，点按可试手感（实际效果以底栏为准）")
        if (link != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .clip(MaterialTheme.shapes.large)
                    // 渐变底 = 折射 / 染色的采样源（主题色，不写死数值）。
                    .background(
                        Brush.linearGradient(listOf(scheme.primaryContainer, scheme.secondaryContainer, scheme.tertiaryContainer)),
                    )
                    .then(link.source),
            ) {
                LiquidNavPreviewBar(
                    link = link,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = link.horizontalInset, vertical = link.bottomInset),
                )
            }
        }
        Text(
            text = if (resolveLiquidRefractionAvailable(Build.VERSION.SDK_INT)) "预览与底栏共用同一套光学取值" else "本机系统低于 Android 13：预览无折射与透镜，只有模糊与回退色",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 设置组 → 链接调优（预览与宿主同一映射）。 */
internal fun LiquidNavSettings.tuning(): LiquidNavTuning = LiquidNavTuning(
    clarity = clarity,
    iconLensStrength = lensStrength,
    fluidity = fluidity,
    rimGain = rim,
    tint = tint,
    dropSize = dropSize,
    magnify = magnify,
    impact = impact,
)

/** 开关卡：整栏开关 + 接管范围 + 调校归属 + 能力口径。 */
@Composable
internal fun LiquidNavBarCard(settings: SettingsRepository) {
    val enabled = settings.liquidNav.enabled
    LiquidNavCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "液态玻璃导航栏",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusChip(
                        text = if (enabled) "已启用" else "实验版",
                        tone = if (enabled) ChipTone.OK else ChipTone.INFO,
                    )
                }
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "清玻璃控制条 + 折射液滴，液滴经过图标时透镜化放大并打亮",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { settings.liquidNav.enabled = it },
            )
        }
        LiquidNavNotes(resolveLiquidNavNotes(enabled = enabled, sdkInt = Build.VERSION.SDK_INT))
    }
}

/** 说明行（纯函数：接管范围 / 调校归属 / 能力口径，随开关态如实变化）。 */
internal fun resolveLiquidNavNotes(enabled: Boolean, sdkInt: Int): List<String> = buildList {
    add("开启后整栏替换默认玻璃底栏，各主题专属底栏与赛博舰坞不变")
    add("本页只调校实验栏，原版栏在「玻璃与液滴」页")
    if (!enabled) add("实验栏未开启：下方外观 / 透镜 / 手感先保存，开启后才会出现在底栏")
    if (enabled && !resolveLiquidRefractionAvailable(sdkInt)) {
        add("本机系统低于 Android 13：实验栏无折射与透镜，仅模糊与回退色")
    }
}

/** 外观卡：外层容器 ×3 / 液滴 ×3（主流档默认）。 */
@Composable
internal fun LiquidNavStyleCard(settings: SettingsRepository) {
    LiquidNavCard {
        LiquidNavCardTitle(title = "外观", subtitle = "容器 = 外层玻璃条，液滴 = 选中槽的透镜")
        ChoiceChipRow(
            title = "外层容器",
            options = LiquidContainerStyle.entries.map { it.name to liquidContainerLabel(it) },
            currentId = settings.liquidNav.container.name,
            onPick = { id -> settings.liquidNav.container = resolveLiquidContainerStyle(id) },
        )
        Text(
            text = liquidContainerLine(settings.liquidNav.container),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChoiceChipRow(
            title = "液滴",
            options = LiquidDropStyle.entries.map { it.name to liquidDropLabel(it) },
            currentId = settings.liquidNav.drop.name,
            onPick = { id -> settings.liquidNav.drop = resolveLiquidDropStyle(id) },
        )
        Text(
            text = liquidDropLine(settings.liquidNav.drop),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LiquidNavSlider(
            title = "染色强度",
            value = settings.liquidNav.tint,
            range = 0f..1f,
            onCommit = { settings.liquidNav.tint = it },
            hint = "容器的主题色薄膜：居中为档位基准，最左四分之一，最右加倍",
        )
    }
}

/** 档位中文名。 */
internal fun liquidContainerLabel(style: LiquidContainerStyle): String = when (style) {
    LiquidContainerStyle.FLOATING -> "悬浮胶囊"
    LiquidContainerStyle.DOCK -> "贴底坞"
    LiquidContainerStyle.ISLAND -> "紧凑岛"
}

internal fun liquidDropLabel(style: LiquidDropStyle): String = when (style) {
    LiquidDropStyle.LENS -> "清透透镜"
    LiquidDropStyle.BEAD -> "水珠"
    LiquidDropStyle.HALO -> "光晕"
}

/** 档位一句话说明（主流口径）。 */
internal fun liquidContainerLine(style: LiquidContainerStyle): String = when (style) {
    LiquidContainerStyle.FLOATING -> "主流悬浮控制条：清、薄、低染色，边缘折射 + 细亮边"
    LiquidContainerStyle.DOCK -> "贴底全宽坞：顶角圆角、稍厚模糊，底栏贴屏沿"
    LiquidContainerStyle.ISLAND -> "紧凑岛：两侧收窄的圆角条，更小更聚拢"
}

internal fun liquidDropLine(style: LiquidDropStyle): String = when (style) {
    LiquidDropStyle.LENS -> "主流清透透镜：近乎无色，边缘折射 + 一圈细亮边"
    LiquidDropStyle.BEAD -> "染色水珠：更厚更圆，折射更强、拖动拉伸更明显"
    LiquidDropStyle.HALO -> "主题色柔光：不折射，只做选中槽的光晕"
}

/** 透镜与光卡：图标透镜开关 / 透镜强度 / 边缘亮边。 */
@Composable
internal fun LiquidNavLensCard(settings: SettingsRepository) {
    val refraction = resolveLiquidRefractionAvailable(Build.VERSION.SDK_INT)
    LiquidNavCard {
        LiquidNavCardTitle(title = "透镜与光", subtitle = "液滴碰到图标时的光学变化")
        if (!refraction) {
            Text(
                text = "本机系统低于 Android 13：无折射能力，透镜强度不可见",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "图标透镜",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "液滴经过的图标被放大、边缘折弯并打亮",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.liquidNav.iconLens,
                onCheckedChange = { settings.liquidNav.iconLens = it },
            )
        }
        LiquidNavSlider(
            title = "透镜强度",
            value = settings.liquidNav.lensStrength,
            range = 0f..1f,
            onCommit = { settings.liquidNav.lensStrength = it },
        )
        LiquidNavSlider(
            title = "边缘亮边",
            value = settings.liquidNav.rim,
            range = 0f..2f,
            onCommit = { settings.liquidNav.rim = it },
        )
        LiquidNavSlider(
            title = "图标放大",
            value = settings.liquidNav.magnify,
            range = 0f..1f,
            onCommit = { settings.liquidNav.magnify = it },
            hint = "液滴内图标的额外放大（叠加在液滴外观之上）",
        )
    }
}

/** 手感卡：容器清晰度 / 液感。 */
@Composable
internal fun LiquidNavFeelCard(settings: SettingsRepository) {
    LiquidNavCard {
        LiquidNavCardTitle(title = "手感", subtitle = "清晰度与液滴的液态程度")
        LiquidNavSlider(
            title = "清晰度",
            value = settings.liquidNav.clarity,
            range = 0f..1f,
            onCommit = { settings.liquidNav.clarity = it },
            hint = "0 最磨砂，1 全清",
        )
        LiquidNavSlider(
            title = "液感",
            value = settings.liquidNav.fluidity,
            range = 0f..1f,
            onCommit = { settings.liquidNav.fluidity = it },
            hint = "越大液滴拉伸越明显、尾缘越滞后",
        )
        LiquidNavSlider(
            title = "液滴大小",
            value = settings.liquidNav.dropSize,
            range = 0f..1f,
            onCommit = { settings.liquidNav.dropSize = it },
            hint = "整颗液滴等比放大或缩小，折射角不变",
        )
        LiquidNavSlider(
            title = "触碰弹性",
            value = settings.liquidNav.impact,
            range = 0f..1f,
            onCommit = { settings.liquidNav.impact = it },
            hint = "碰到图标时纵向压一下的幅度：最左不压扁，最右加倍",
        )
        // 恢复默认只动实验栏自己的键（与原版玻璃的「恢复玻璃默认值」分离）。
        TextButton(modifier = Modifier.hudRightHand(), onClick = { settings.liquidNav.reset() }) {
            Text("恢复实验栏默认值")
        }
    }
}

/** 新特性卡：标签模式 / 换页触感反馈。 */
@Composable
internal fun LiquidNavFeatureCard(settings: SettingsRepository) {
    LiquidNavCard {
        LiquidNavCardTitle(title = "新特性", subtitle = "实验栏的排布与反馈")
        ChoiceChipRow(
            title = "标签模式",
            options = LiquidNavLabelMode.entries.map { it.name to liquidLabelModeLabel(it) },
            currentId = settings.liquidNav.labelMode.name,
            onPick = { id -> settings.liquidNav.labelMode = resolveLiquidNavLabelMode(id) },
        )
        Text(
            text = liquidLabelModeLine(settings.liquidNav.labelMode),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "换页触感反馈",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "液滴落到新页签时轻震一下（跟随系统触感开关）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.liquidNav.haptics,
                onCheckedChange = { settings.liquidNav.haptics = it },
            )
        }
    }
}

/** 标签模式中文名。 */
internal fun liquidLabelModeLabel(mode: LiquidNavLabelMode): String = when (mode) {
    LiquidNavLabelMode.ICON_LABEL -> "图标 + 文字"
    LiquidNavLabelMode.ICON -> "仅图标"
}

internal fun liquidLabelModeLine(mode: LiquidNavLabelMode): String = when (mode) {
    LiquidNavLabelMode.ICON_LABEL -> "每个页签图标在上、文字在下"
    LiquidNavLabelMode.ICON -> "不排文字，图标在液滴内垂直居中（栏高不变）"
}

// ── 局部组件 ─────────────────────────────────────────────────────────────


/** 玻璃卡容器（与玻璃设置页同形制）。 */
@Composable
private fun LiquidNavCard(content: @Composable () -> Unit) {
    AbyssGlassSurface(
        backdrop = null,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
        }
    }
}

@Composable
private fun LiquidNavCardTitle(title: String, subtitle: String) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LiquidNavNotes(notes: List<String>) {
    notes.forEach { note ->
        Text(
            text = "· $note",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ChoiceChipRow(
    title: String,
    options: List<Pair<String, String>>,
    currentId: String,
    onPick: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        // 窄屏兜底：档位过多时横向可滚，不换行挤压。
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { (id, label) ->
                FilterChip(
                    selected = id == currentId,
                    onClick = { onPick(id) },
                    label = { Text(text = label) },
                )
            }
        }
    }
}

/** 滑杆行：拖动即时预览、松手落盘（与透传纱罩滑杆同纪律）。 */
@Composable
private fun LiquidNavSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onCommit: (Float) -> Unit,
    hint: String? = null,
) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(draft * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onCommit(draft) },
            valueRange = range,
        )
        if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
