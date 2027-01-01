// 玻璃设置卡片族（安全模式横幅 / 强度档位卡）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.RenderSafeMode
import com.abyss.tools.core.common.AbyssEdgeTint
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import com.abyss.tools.core.designsystem.glass.GlassTuningState
import com.abyss.tools.core.designsystem.glass.LocalAbyssGlassPalette
import com.abyss.tools.core.designsystem.glass.LocalBackgroundGlassAdjustment
import com.abyss.tools.core.designsystem.glass.LocalGlassBackgroundStats
import com.abyss.tools.core.designsystem.glass.LocalGlassBlurScale
import com.abyss.tools.core.designsystem.glass.LocalGlassIntensity
import com.abyss.tools.core.designsystem.glass.LocalGlassSamplingLive
import com.abyss.tools.core.designsystem.glass.LocalGlassTintOpacity
import com.abyss.tools.core.designsystem.glass.resolveEdgeMembraneAlpha
import com.abyss.tools.core.designsystem.glass.resolveGlassTuningState
import com.abyss.tools.core.designsystem.glass.resolveReadabilityFloor
import java.util.Locale
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import java.io.File
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * CORE-006 v2 · 断路器降级横幅（玻璃调校页专用）：调校被启动档位冻结时
 * 的可见解释 —— 纯展示（无 onClick，pr_guard R1 死点击族合规）。
 * 取色全部走 colorScheme 语义角色（N-UI-002 FR-003 / ui_contrast_lint）。
 */
@Composable
private fun GlassSafeModeBanner(text: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.error, CircleShape),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.size(10.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassIntensityCard(settings: SettingsRepository) {
    // CORE-006 v2（断路器可见性收口）：玻璃调校页必须如实告知「为什么调了
    // 不生效」—— 断路器降级档（NO_LENS / FROSTED）下本页参数被启动档位钉死，
    // 用户看到的却是滑杆全失效。横幅只读启动时档位（与 MainActivity 同一
    // Decision 快照语义，不重复计数）；读取失败 fail-open（横幅不显示，
    // 不阻设置页可用）。
    val context = LocalContext.current
    val safeGlassMode = remember {
        runCatching {
            RenderSafeMode.currentDecision(
                File(context.filesDir, RenderSafeMode.FILE_NAME),
            ).glassMode
        }.getOrNull()
    }
    AbyssGlassSurface(
        backdrop = null,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            if (settings.liquidNavBarEnabled) {
                // LG-NAV-001：实验栏接管默认玻璃档时如实声明调校归属（不冒充生效）。
                GlassSafeModeBanner(
                    text = "液态玻璃导航栏（实验版）已启用：本页玻璃强度 / 边缘光 / 折射等调校只作用于原版栏，对实验栏不生效；弹动 / 按压形变 / 回弹阻尼照常生效", // keep-text: 实验栏接管下调校归属必须可解释
                )
            }
            if (safeGlassMode == RenderSafeMode.GlassMode.NO_LENS) {
                GlassSafeModeBanner(
                    text = "检测到近期异常退出，折射（lens）已临时停用 —— 本页折射 / 色散调校暂不生效；正常使用后自动恢复", // keep-text: 断路器降级状态反馈（NO_LENS 档）——调校不生效必须可解释
                )
            } else if (safeGlassMode == RenderSafeMode.GlassMode.FROSTED) {
                GlassSafeModeBanner(
                    text = "渲染安全模式已启用：为保主壳可用，玻璃效果已整体降级，本页调校暂不生效；正常使用一段时间自动恢复，或到 设置 → 诊断 立即重置", // keep-text: 断路器降级状态反馈（FROSTED 档）——调校不生效必须可解释 + 可自愈路径
                )
            } else if (!LocalGlassSamplingLive.current && !settings.liquidNavBarEnabled) {
                // 采样链降级横幅（用户反馈「玻璃与液滴面板选项无法生效」）：
                // 透传态壁纸镜像不可得（动态壁纸无快照 / OEM 拒读）或系统低于
                // Android 12 时，底栏整条玻璃链回落 M3 卡面 —— 滑杆全部失效
                // 却无任何提示，用户只能盲调。CORE-006 v2 同款纪律：降级必须
                // 可见可解释 + 可恢复路径。
                GlassSafeModeBanner(
                    text = "玻璃采样链未激活（系统低于 Android 12，或透传态壁纸镜像不可得），底栏已回落 M3 卡面，本页调校暂不生效，停止透传或换静态壁纸即可恢复", // keep-text: 降级状态反馈（透传镜像缺失 / API 不足）——调校不生效必须可解释 + 可恢复路径
                )
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                // 能力边界横幅（诚实声明，不冒充）：AGSL lens 需 API 33+，
                // 31/32 上折射与色散被 vendored lens() 整体跳过 —— 折射类
                // 调校不生效必须告知，其余（模糊 / 膜浓度 / 边缘光）照常。
                GlassSafeModeBanner(
                    text = "本机系统低于 Android 13，透镜折射与色散暂不可用，模糊 / 膜浓度 / 边缘光调校照常生效", // keep-text: 能力边界反馈（API 31/32 无 AGSL lens）——折射类调校不生效必须可解释
                )
            }

            // ── N-UI-014 F1/F2 · 玻璃感守恒提示态（只提示不钳位，裁决 B）──
            // 采样链在位且未被断路器接管时实时计算三层判定（E-21 分层）：
            // F2 玻璃感联合阈值 / 实底条软上限经 [resolveGlassTuningState]；
            // F1 自动层下限独立叠加提示（CORE-006：守恒层生效必须可见可解释，
            // 不静默）。用户 FEAT-042 偏好值与 SettingsRepository 范围夹取
            // 零改写 —— 复用本卡既有横幅与 StatusChip 提示通道（E-07）。
            if (safeGlassMode == null && LocalGlassSamplingLive.current) {
                val glassPalette = LocalAbyssGlassPalette.current
                val bgAdjustment = LocalBackgroundGlassAdjustment.current
                val bgStats = LocalGlassBackgroundStats.current
                val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
                // 整栏默认半径口径（resolveBarGlassStyle().blurRadius = 14dp）；
                // 有效半径 = 14dp × intensity × blurScale（与底栏效果链同式）。
                val effectiveBlurRadius =
                    14.dp * LocalGlassIntensity.current * LocalGlassBlurScale.current
                val edgePeak = resolveEdgeMembraneAlpha(
                    palette = glassPalette,
                    tintOpacity = LocalGlassTintOpacity.current,
                    tintScale = bgAdjustment.tintScale,
                ).edgePeak
                val autoFloor = resolveReadabilityFloor(
                    backgroundLuminance = bgStats.luma,
                    variance = bgStats.variance,
                    effectiveBlurRadius = effectiveBlurRadius,
                    darkTheme = darkCanvas,
                )
                when (
                    resolveGlassTuningState(
                        effectiveBlurRadius = effectiveBlurRadius,
                        tintAlpha = edgePeak,
                        darkTheme = darkCanvas,
                        autoFloor = autoFloor,
                    )
                ) {
                    GlassTuningState.WARN_SOLID_BAR -> GlassSafeModeBanner(
                        text = "玻璃感将失效：染色过深叠加模糊过重会把底栏压成实底条，调低膜浓度或模糊强度即可恢复", // keep-text: 实底条软上限提示（D3 守恒）——玻璃感失效必须可解释 + 可恢复路径
                    )
                    GlassTuningState.WARN_GLASS_FEEL -> GlassSafeModeBanner(
                        text = "当前模糊与膜浓度都过低，底栏接近全透，背景文字会透出与 Tab 重叠，调高任一即可恢复", // keep-text: 玻璃感联合下限提示（D1/D2 守恒）——调校风险必须可解释 + 可恢复路径
                    )
                    GlassTuningState.AUTO_FLOOR_ACTIVE, GlassTuningState.ACTIVE -> Unit
                }
                if (autoFloor > 0f) {
                    // 自动层下限独立叠加（弱组合告警同时命中时两条并列呈现）。
                    GlassSafeModeBanner(
                        text = "当前背景下已自动抬升底栏膜浓度下限（可读性守恒），Tab 文字与图标有被背景穿透的风险，换中性背景或调高模糊 / 膜浓度即可恢复极透观感", // keep-text: 自动可读性下限生效提示（F1）——守恒层生效必须可解释 + 可恢复路径
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "玻璃强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = String.format(Locale.ROOT, "%.1f×", LocalGlassIntensity.current),
                    tone = ChipTone.INFO,
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = "实时驱动底部导航与卡片的 blur / lens 折射参数（0.4 弱 ~ 1.6 强）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Slider(
                value = settings.glassIntensity,
                onValueChange = { settings.glassIntensity = it },
                valueRange = 0.4f..1.6f,
            )

            // ── v0.11.22：模糊 / 折射拆开调，不再绑在同一个强度滑杆上 ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "模糊强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassBlurScale * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassBlurScale,
                onValueChange = { settings.glassBlurScale = it },
                valueRange = 0.4f..1.6f,
            )
            Text(
                text = "只影响磨砂半径，0.4 弱 ~ 1.6 强",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "折射强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassLensScale * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassLensScale,
                onValueChange = { settings.glassLensScale = it },
                valueRange = 0.4f..1.6f,
            )
            Text(
                text = "只影响边缘透镜折射，0.4 弱 ~ 1.6 强",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ── FEAT-042 液态玻璃精调三参：色散 / 边缘光泽 / 膜浓度 ──
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "折射色散",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = settings.glassChromatic,
                    onCheckedChange = { settings.glassChromatic = it },
                )
            }

            Spacer(Modifier.size(10.dp))

            // v0.11.12：边缘渐变光总开关。此前只有一个 0~100% 光泽滑杆，
            // 归零也只压 Highlight —— 栏顶 1px 光带与液滴 4d 流光仍常亮，
            // 用户无从关闭"边缘渐变光"。现在开关是总闸、滑杆只调强弱。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "边缘渐变光",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "关闭后栏顶光带与液滴边缘流光一并隐藏",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassEdgeLightEnabled,
                    onCheckedChange = { settings.glassEdgeLightEnabled = it },
                )
            }

            Spacer(Modifier.size(6.dp))

            Text(
                text = "边缘光色温",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AbyssEdgeTint.entries.forEachIndexed { index, tint ->
                    HudSegmentedButton(
                        selected = settings.glassEdgeTint == tint,
                        onClick = { settings.glassEdgeTint = tint },
                        shape = SegmentedButtonDefaults.itemShape(index, AbyssEdgeTint.entries.size),
                        label = {
                            Text(
                                when (tint) {
                                    AbyssEdgeTint.COLD -> "冷白"
                                    AbyssEdgeTint.WARM -> "暖金"
                                    AbyssEdgeTint.AURORA -> "极光"
                                },
                            )
                        },
                    )
                }
            }

            Spacer(Modifier.size(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "边缘光泽",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = if (settings.glassEdgeLightEnabled) {
                        "${(settings.glassEdgeGlow * 100).roundToInt()}%"
                    } else {
                        "已关闭"
                    },
                    tone = if (settings.glassEdgeLightEnabled) ChipTone.INFO else ChipTone.NEUTRAL,
                )
            }
            Slider(
                value = settings.glassEdgeGlow,
                onValueChange = { settings.glassEdgeGlow = it },
                valueRange = 0f..1f,
                enabled = settings.glassEdgeLightEnabled,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "玻璃膜浓度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassTintOpacity * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassTintOpacity,
                onValueChange = { settings.glassTintOpacity = it },
                valueRange = 0.1f..1f,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "液滴放大图标",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "开启后选中图标放大 1.18 倍，关闭恢复原尺寸",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassDropletMagnify,
                    onCheckedChange = { settings.glassDropletMagnify = it },
                )
            }

            // 液滴弹动效果开关：与「液滴放大图标」同域，随时互切、重启保持；
            // 只换 AbyssLiquidMotion 的弹簧档，不重建 motion、不打断拖拽。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "液态玻璃弹动",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "开启后吸附带回弹",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassLiquidBounce,
                    onCheckedChange = { settings.glassLiquidBounce = it },
                )
            }

            // ── FR-TOUCH-001 / FR-TOUCH-002 触感反馈（液态玻璃指示器）────
            // 零位移开关 + 触碰弧光 / 长按形变 / 回弹阻尼三滑杆；即时生效、
            // 重启保持（SharedPreferences 单一事实源，恢复默认值一并复位）。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "图标零位移",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "关闭后回退旧交接观感",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassZeroDisplacement,
                    onCheckedChange = { settings.glassZeroDisplacement = it },
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "触碰弧光强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassTouchRim * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassTouchRim,
                onValueChange = { settings.glassTouchRim = it },
                valueRange = 0f..1f,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "长按形变幅度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassPressDeform * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassPressDeform,
                onValueChange = { settings.glassPressDeform = it },
                valueRange = 0f..0.25f,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "回弹阻尼",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassReboundDamping * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassReboundDamping,
                onValueChange = { settings.glassReboundDamping = it },
                valueRange = 0.3f..1f,
            )
            Text(
                text = "长按拉伸松手回弹，阻尼越小越Q弹",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            // ── N-WP-007 / DC-019（FR-005 · P4）：L4 玻璃采样档 ──────────
            // 1 高清 / 2 默认 / 3 性能（重录 ≤4fps 硬上限不变；AC-005：
            // 高清档底栏玻璃不再 3× 放大糊）。
            // N-UI-005：自「背景与模糊」卡迁入 —— 采样档调的是底栏玻璃
            // 折射壁纸的分辨率，语义归玻璃域，不再与静态背景卡混排。
            Text(
                text = "玻璃采样清晰度",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    1 to "高清",
                    2 to "均衡",
                    3 to "性能",
                ).forEach { (scaleValue, label) ->
                    val selected = settings.glassSnapshotScale == scaleValue
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.medium)
                            .background(
                                if (selected) Color.Transparent
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface
                                else Color.Transparent,
                                shape = MaterialTheme.shapes.medium,
                            )
                            .clickable { settings.glassSnapshotScale = scaleValue }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Text(
                text = "底栏玻璃折射壁纸的采样分辨率（重录频率不变）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.size(12.dp))

            // ── N-WP-007（FR-006 · P4）：应用内壁纸浅色蒙层 ──────────────
            // 0 ~ 75% 可调（默认 0.25，替代硬编码 0.7 洗白；深色 0.12
            // 常量不参数化 —— AC-004）。N-UI-005：自「背景与模糊」卡迁入
            //（作用对象是应用内壁纸渲染面，与静态背景无关）。
            var inAppScrimDraft by remember(settings.inAppScrimLight) {
                mutableFloatStateOf(settings.inAppScrimLight)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "应用内壁纸浅色蒙层",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${(inAppScrimDraft * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Slider(
                value = inAppScrimDraft,
                onValueChange = { inAppScrimDraft = it },
                onValueChangeFinished = { settings.inAppScrimLight = inAppScrimDraft },
                valueRange = 0f..0.75f,
            )

            TextButton(modifier = Modifier.hudRightHand(), onClick = { settings.resetGlassSettings() }) {
                Text("恢复玻璃默认值")
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            // ── 滑动指示器双样式（FEAT-033）：两档互斥、随时互切、当前帧
            //    即时生效、重启保持；切换样式不重建 AbyssLiquidMotion。──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "滑动指示器样式",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = when (settings.navIndicatorStyle) {
                        AbyssIndicatorStyle.FROSTED -> "霜面液滴"
                        AbyssIndicatorStyle.CLEAR -> "清透玻璃"
                    },
                    tone = ChipTone.INFO,
                )
            }
            Spacer(Modifier.size(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AbyssIndicatorStyle.entries.forEachIndexed { index, style ->
                    HudSegmentedButton(
                        selected = settings.navIndicatorStyle == style,
                        onClick = { settings.navIndicatorStyle = style },
                        shape = SegmentedButtonDefaults.itemShape(index, AbyssIndicatorStyle.entries.size),
                        label = {
                            Text(
                                when (style) {
                                    AbyssIndicatorStyle.FROSTED -> "霜面液滴"
                                    AbyssIndicatorStyle.CLEAR -> "清透玻璃"
                                },
                            )
                        },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "跟随壁纸动态取色",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Switch(
                    checked = settings.dynamicColor,
                    onCheckedChange = { settings.dynamicColor = it },
                )
            }
        }
    }
}

/**
 * LG-NAV-001 · 液态玻璃导航栏实验版整栏开关卡（「玻璃与液滴」页顶）。
 * 如实声明（CORE-006 纪律）：接管范围 / 不受影响的面 / 能力口径 / 调校归属。
 */
@Composable
internal fun LiquidNavBarExperimentCard(settings: SettingsRepository) {
    val enabled = settings.liquidNavBarEnabled
    AbyssGlassSurface(
        backdrop = null,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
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
                        StatusChip(text = "实验版", tone = ChipTone.INFO)
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "从零设计的第二套底栏：磨砂玻璃外壳 + 清透折射液滴，拖动时液滴拉伸变薄", // keep-text: 实验版能力说明（一句话讲清设计）
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { settings.liquidNavBarEnabled = it },
                )
            }
            Spacer(Modifier.size(8.dp))
            // 说明行随开关态如实变化：接管范围 / 低版本能力口径 / 调校归属。
            val notes = buildList {
                add("开启后整栏替换默认玻璃底栏，各主题专属底栏与赛博舰坞不变") // keep-text: 接管范围说明
                if (enabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    add("本机系统低于 Android 13：实验栏无折射，仅模糊与回退色") // keep-text: 能力边界（无 RuntimeShader）
                }
                if (enabled) {
                    add("玻璃强度 / 边缘光 / 折射调校只作用于原版栏；弹动 / 形变 / 回弹照常生效") // keep-text: 调校归属
                }
            }
            notes.forEach { note ->
                Text(
                    text = "· $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
