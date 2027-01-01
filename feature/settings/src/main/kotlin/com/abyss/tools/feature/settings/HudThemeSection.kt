package com.abyss.tools.feature.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkAccent
import com.abyss.tools.core.designsystem.theme.hud.HudChrome
import com.abyss.tools.core.designsystem.theme.hud.HudDecor
import com.abyss.tools.core.designsystem.theme.hud.HudMono
import com.abyss.tools.core.designsystem.theme.hud.HudMotion
import com.abyss.tools.core.designsystem.theme.hud.HudMotionFusion
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import com.abyss.tools.core.designsystem.theme.hud.drawHudSteppedRule
import com.abyss.tools.core.designsystem.theme.hud.hudMonoStyle
import com.abyss.tools.core.designsystem.theme.hud.hudPanelTint
import com.abyss.tools.core.designsystem.theme.hud.hudDataLine
import com.abyss.tools.core.designsystem.theme.hud.hudZoneTag

/**
 * N-UI-008 · HUD 主题控制器（SharedPreferences + Compose 状态直读直写，
 * 与 [SettingsRepository] 同范式 —— 手动 DI，app 壳构造单例注入
 * ServiceRegistry）。
 *
 * 合并批次（赛博朋克2077 = 深渊HUD主线）：
 *  - 主题开关不再由本控制器持有 —— 「赛博朋克2077」唯一主题卡开关 =
 *    SettingsRepository 的 `theme_cyberpunk` 键（与 mono 经 ThemeFlags
 *    「后开者胜」互斥；存量 `theme_hud_enabled` 键不再读取，迁移语义
 *    「不猜旧值」，与 theme_cyberpunk_skin 先例同构）；
 *  - 本控制器收敛为**融合动效**存储（2026-12-14 用户指令「把四个动效
 *    融合为一个，随机触发切换」：四档不再作为可选档暴露，唯一「融合动效」
 *    入口 + 随机池四档；`theme_hud_motion` / `theme_hud_fusion_motion` 两个
 *    键均在独立 pref 文件 abyss_hud_theme 内 —— 动效档是 HUD 自有语义，
 *    继续与 abyss_settings 物理隔离）；开启/关闭态零字节写入不变（AC-10）。
 */
class HudThemeController(context: Context) {

    /** 独立 pref 文件（不与 abyss_settings 共存储，§0「不写共享存储」）。 */
    private val prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    /**
     * 用户面唯一档（融合档）。历史四档 pref 不再决定可选档：升级后直接进入
     * 融合态（四档经随机池切换，见 [HudMotionFusion]）；存量 `theme_hud_motion`
     * 仅在首次启动时作为「初始活动档」读取，保留用户升级前的观感。
     */
    private var _hudMotion by mutableStateOf(HudMotion.FUSION)

    /**
     * 融合档当前活动档（四档之一）。独立 pref `theme_hud_fusion_motion`
     * 持久化（与 `theme_hud_motion` 同文件、物理隔离延续），随机换档结果
     * 即时写入 —— 重启保持最近档。
     */
    private var _fusionMotion by mutableStateOf(
        parseActiveOrNull(prefs.getString(KEY_HUD_FUSION_MOTION, null))
            ?: parseActiveOrNull(prefs.getString(KEY_HUD_MOTION, null))
            ?: HudMotion.FULL,
    )

    /** 融合档（唯一用户面档；fail-closed 解析回落 FULL 仅用于四档投影防御）。 */
    var hudMotion: HudMotion
        get() = _hudMotion
        set(value) {
            _hudMotion = value
            prefs.edit().putString(KEY_HUD_MOTION, value.key).apply()
        }

    /** 融合档当前活动档（四档之一；随机触发换档结果，`FUSION` 拒收回落 FULL）。 */
    var fusionMotion: HudMotion
        get() = _fusionMotion
        set(value) {
            val next = if (value == HudMotion.FUSION) HudMotion.FULL else value
            _fusionMotion = next
            prefs.edit().putString(KEY_HUD_FUSION_MOTION, next.key).apply()
        }

    /**
     * 四装配点下发的动效档：融合档 → 当前活动档（四档之一）；非融合态
     * 原样下发（防御兼容，正常路径不可达 —— 用户面只有融合档）。
     */
    val effectiveMotion: HudMotion
        get() = if (_hudMotion == HudMotion.FUSION) _fusionMotion else _hudMotion

    companion object {
        private const val PREFS_FILE = "abyss_hud_theme"
        const val KEY_HUD_MOTION = "theme_hud_motion"
        const val KEY_HUD_FUSION_MOTION = "theme_hud_fusion_motion"

        /** 四档活动档解析：仅四档基础值有效；`fusion` / 缺失返回 null。 */
        private fun parseActiveOrNull(raw: String?): HudMotion? =
            raw?.let { HudMotion.parse(it) }?.takeIf { it != HudMotion.FUSION }
    }
}

/**
 * N-UI-008 §4 · 设置页「赛博朋克2077」主题卡内嵌小预览卡（合并批次：随
 * HudThemeCard 退役并入 CyberpunkThemeCard，条目内嵌预览裁决不变 —— 不
 * 新增页面、不读写其它选项）→ §28 视频贴近重构：预览 = 页顶 HUD 装饰条的
 * 同构缩影（面板切角 + 线族锁定框 + 阶梯分隔线 + 区域牌）。
 *
 * 预览色消费 core:designsystem 的 HudTokens 冻结令牌与 HUD 派生色板
 * （ui_token_lint T1 豁免面），非硬编码色值；预览即所得，令牌同源。
 *
 * @param motion 当前活动档（四档之一；融合态由 [fusion] 前缀标注）
 * @param fusion 是否处于「融合动效」态 —— 预览标签显示「融合动效 · 当前档」
 */
@Composable
internal fun HudPreviewPanel(motion: HudMotion, fusion: Boolean = false) {
    val accent = LocalCyberpunkAccent.current
    val line = MaterialTheme.colorScheme.primary
    val shape = HudShapes.panelShape()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(HudPreviewChrome.Height)
            .clip(shape)
            .background(hudPanelTint())
            .border(HudChrome.StrokeWidth, line.copy(alpha = HudChrome.StrokeAlpha), shape)
            .padding(horizontal = HudPreviewChrome.HorizontalInset, vertical = HudPreviewChrome.VerticalInset),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = HudDecor.MICROCODE,
                style = hudMonoStyle(HudMono.Micro),
                color = HudTokens.TextDim,
            )
            // §28 区域牌：随当前强调色档位换装
            Text(
                text = hudZoneTag(accent),
                style = hudMonoStyle(HudMono.Label),
                color = line,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${HudDecor.LINK} · ${HudDecor.READOUT}",
                style = hudMonoStyle(HudMono.Readout),
                // §28 数据线色（青档仍青，与页顶装饰条同构）
                color = hudDataLine(),
            )
            Text(
                text = if (fusion) "融合动效 · ${motion.label}" else motion.label,
                style = hudMonoStyle(HudMono.Label),
                // §26 三色制：标签 = onSurface（白色过渡，HUD 作用域派生）。
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(HudChrome.RuleHeight)
                .drawBehind {
                    drawHudSteppedRule(line.copy(alpha = HudChrome.BandAlpha), HudChrome.BandHeight)
                },
        )
    }
}

/**
 * §28 区域行（参考视频「区域设置」面板语汇；**只读展示态** —— 强调色 =
 * 区域状态，换装仍由随机界面随机触发裁决，本行不新增点击换装入口）：
 * 左舷区域色条 + 「<区域>状态」中文 + 英文全大写微码；当前档 = 区域色
 * 括号框 + 同色区域微码 + 行尾「当前」标注（状态不单靠颜色表意，AC 无障碍
 * 四通道口径）。
 *
 * @param entry 强调色档（= 区域状态）
 * @param current 是否为当前生效档
 */
@Composable
internal fun HudZoneRow(entry: CyberpunkAccent, current: Boolean, modifier: Modifier = Modifier) {
    val swatch = entry.swatch
    val shape = HudShapes.bracketShape()
    val textColor = if (current) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(HudZoneRowChrome.Height)
            .clip(shape)
            .background(
                if (current) swatch.copy(alpha = HudZoneRowChrome.CurrentFillAlpha) else Color.Transparent,
            )
            .then(if (current) Modifier.border(HudChrome.StrokeWidth, swatch, shape) else Modifier)
            .padding(horizontal = HudZoneRowChrome.HorizontalInset, vertical = HudZoneRowChrome.VerticalInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左舷区域色条（区域状态色 —— 与该档线族 swatch 同源）
        Box(
            modifier = Modifier
                .size(width = HudZoneRowChrome.BarWidth, height = HudZoneRowChrome.BarHeight)
                .background(swatch),
        )
        Spacer(Modifier.width(HudZoneRowChrome.BarGap))
        Text(
            text = "${entry.zoneCn}状态",
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
        )
        Spacer(Modifier.width(HudZoneRowChrome.LabelGap))
        Text(
            text = entry.zoneEn,
            style = hudMonoStyle(HudMono.Micro),
            color = swatch,
        )
        Spacer(Modifier.weight(1f))
        if (current) {
            Text(
                text = "当前",
                style = hudMonoStyle(HudMono.Label),
                color = swatch,
            )
        }
    }
}

/** 预览卡 / 区域行 chrome 常量。 */
private object HudPreviewChrome {
    val Height = 88.dp
    val HorizontalInset = 14.dp
    val VerticalInset = 10.dp
}

private object HudZoneRowChrome {
    val Height = 36.dp
    val HorizontalInset = 10.dp
    val VerticalInset = 4.dp
    val BarWidth = 3.dp
    val BarHeight = 20.dp
    val BarGap = 10.dp
    val LabelGap = 8.dp
    const val CurrentFillAlpha = 0.14f
}
