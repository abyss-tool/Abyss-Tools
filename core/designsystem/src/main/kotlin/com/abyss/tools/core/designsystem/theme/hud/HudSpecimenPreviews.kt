package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkAccent

/**
 * N-UI-008 §30 · 赛博主题（HUD 主线）预览件（@Preview 样张）。
 *
 * 与其他主题档（EmberRibbon / TuftTally 等）的 *Previews.kt 同构：预览
 * 不依赖运行设备，直接在 `core:designsystem` 组合真实装配链
 * （[AbyssTheme] cyberpunk 档 → [HudTheme] wrapper HUD 作用域）。
 *
 *  - **深色模式**：本主题档 dark-only（规格 §2 非目标裁决「不做浅色赛博
 *    档」）—— 恒 `darkTheme = true`，无浅色样张（与 Ember Ribbon 的
 *    设计档同口径）；
 *  - **动效档**：样张固定 [HudMotion.REDUCED_MOTION] —— 静态扫描线 +
 *    栅格在位、零持续 invalidation（FULL 扫掠带在 @Preview 渲染器里会
 *    逐帧重绘，样张取其静态纹理形态即可）；
 *  - **状态提升**：强调色档位由调用方以参数注入（[HudCyberpunkSpecimen]
 *    的 `accent`），槽位选中态 `selectedSlot` 演示组合内状态上提 ——
 *    与 App 壳四装配点（enabled / motion / snapScheme 参数化）同构；
 *  - **WindowInsets**：样张根舱 `statusBarsPadding()`（与 [HudOverlay]
 *    同口径）—— HUD 深底与系统栏图标联动由 HudTheme wrapper 内的
 *    AbyssSystemBarIcons 单点承担；
 *  - 标本面：线族三色 + premix 暗阶条带 / 面板锁定框（panelShape +
 *    hudPanelChrome + hudPanelTint）/ Rajdhani + JetBrains Mono 字阶 /
 *    分段条与 RAM 插槽排 / 阶梯分隔线 + 点阵带 / 雷达盘 —— 即 §30
 *    Design Token 表的逐项可视化（色 / 形 / 字 / 质感全在一屏）。
 */

/** 样张画布底（与 HudTokens.Bg 同源；@Preview backgroundColor 需常量）。 */
private const val SPECIMEN_BG: Long = 0xFF06060B

@Preview(name = "Specimen · EYE_RED 义眼红", showBackground = true, widthDp = 402, backgroundColor = SPECIMEN_BG)
@Composable
private fun HudSpecimenEyeRedShot() {
    HudCyberpunkSpecimen(accent = CyberpunkAccent.EYE_RED)
}

@Preview(name = "Specimen · NEON_CYAN 霓虹青", showBackground = true, widthDp = 402, backgroundColor = SPECIMEN_BG)
@Composable
private fun HudSpecimenNeonCyanShot() {
    HudCyberpunkSpecimen(accent = CyberpunkAccent.NEON_CYAN)
}

@Preview(name = "Specimen · FLUX_YELLOW 荧光黄", showBackground = true, widthDp = 402, backgroundColor = SPECIMEN_BG)
@Composable
private fun HudSpecimenFluxYellowShot() {
    HudCyberpunkSpecimen(accent = CyberpunkAccent.FLUX_YELLOW)
}

/**
 * 主题标本：赛博档（HUD 主线）下 §30 Design Token 的换装形态。
 *
 * 调用链与 App 壳一致（状态提升三参：accent 注入档位、motion 注入动效
 * 档、enabled 恒 true）—— 样张即真实装配，非拼贴。
 */
@Composable
fun HudCyberpunkSpecimen(accent: CyberpunkAccent) {
    AbyssTheme(darkTheme = true, cyberpunk = true, cyberpunkAccent = accent) {
        HudTheme(enabled = true, motion = HudMotion.REDUCED_MOTION) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 根底色位：近黑 + 栅格 + 静态扫描线 + 顶辉光（§30 后
                    // 扫描线 7% / 3dp 步距 —— CRT 纹理回归可见档）。
                    .hudBackdrop()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HudZoneAndLineFamily(accent)
                    HudPanelSpecimen()
                    HudPremixLadderSpecimen()
                    HudSlotSelectionSpecimen()
                    HudRuleAndRadarSpecimen()
                }
            }
        }
    }
}

/** 区域牌 + 线族三色（主色调 / 副色调 / 白色过渡 —— §26 三色制）。 */
@Composable
private fun HudZoneAndLineFamily(accent: CyberpunkAccent) {
    val line = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = hudZoneTag(accent),
            style = hudMonoStyle(HudMono.Label),
            color = line,
        )
        Text(
            text = HudDecor.MICROCODE,
            style = hudMonoStyle(HudMono.Micro),
            color = HudTokens.TextDim,
        )
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(12.dp).background(line))
        Box(Modifier.size(12.dp).background(secondary))
        Box(Modifier.size(12.dp).background(HudTokens.White))
    }
}

/** 面板锁定框标本：panelShape + hudPanelChrome + hudPanelTint + 字阶层。 */
@Composable
private fun HudPanelSpecimen() {
    val line = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(hudPanelTint(), HudShapes.panelShape())
            .hudPanelChrome(shape = HudShapes.panelShape(), line = line)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "NIGHT CITY LINK",
            style = MaterialTheme.typography.headlineMedium,
            color = HudTokens.White,
        )
        Text(
            text = "//SYS.ABYSS_HUD_V1 · ${HudDecor.HANDSHAKE} ${HudDecor.BOOT_LINK} ${HudDecor.LINK}",
            style = hudMonoStyle(HudMono.Micro),
            color = HudTokens.TextDim,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "84",
                style = hudMonoStyle(HudMono.Readout),
                color = HudTokens.Cyan,
            )
            Text(
                text = "40",
                style = hudMonoStyle(HudMono.Micro),
                color = HudTokens.TextDim,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "正文白 · 次要冷中性 9.6:1",
                style = MaterialTheme.typography.bodySmall,
                color = HudTokens.TextDim,
            )
        }
    }
}

/** premix 暗阶条带（§30 重定标后的派生暗阶 —— 零手写 hex）。 */
@Composable
private fun HudPremixLadderSpecimen() {
    val family = hudLineFamilyOf(LocalCyberpunkAccent.current)
    val ladder = listOf(
        "panelFill" to family.panelFill,
        "container" to family.primaryContainer,
        "outline" to family.outline,
        "outlineVar" to family.outlineVariant,
        "inverse" to family.inverseLine,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ladder.forEach { (label, color) ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(18.dp).background(color))
                Text(
                    text = label,
                    style = hudMonoStyle(HudMono.Micro),
                    color = HudTokens.TextDim,
                )
            }
        }
    }
}

/** 分段条 + RAM 插槽排 + 槽位选中态（状态提升演示）。 */
@Composable
private fun HudSlotSelectionSpecimen() {
    val line = MaterialTheme.colorScheme.primary
    // 状态提升：选中槽位由本层 remember 持有（样张内自闭环；App 壳同构
    // 先例 = AccentRandomizer 展示态与设置卡同源链 —— 状态单点，消费零散）。
    var selectedSlot by remember { mutableStateOf(1) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HudSegmentBar(
                progress = { 0.84f },
                modifier = Modifier.weight(1f),
            )
            HudRamSlotRow(
                progress = { 0.62f },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("SLOT-A", "SLOT-B", "SLOT-C").forEachIndexed { index, slot ->
                val selected = index == selectedSlot
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (selected) line.copy(alpha = 0.90f) else Color.Transparent,
                            HudShapes.bracketShape(),
                        )
                        .hudPanelChrome(shape = HudShapes.bracketShape(), line = line)
                        .clickable { selectedSlot = index }
                        .padding(10.dp),
                ) {
                    Text(
                        text = if (selected) "▸ $slot" else slot,
                        style = hudMonoStyle(HudMono.Label),
                        color = if (selected) HudTokens.Bg else HudTokens.TextDim,
                    )
                }
            }
        }
        Text(
            text = "点按槽位换选中：SLOT-${'A' + selectedSlot}（420ms 线族换装链在真机装配点生效）",
            style = hudMonoStyle(HudMono.Micro),
            color = HudTokens.TextDim,
        )
    }
}

/** 阶梯分隔线 + 点阵数据流带 + 雷达盘（页顶装饰条三件套语汇）。 */
@Composable
private fun HudRuleAndRadarSpecimen() {
    val line = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HudChrome.RuleHeight)
                    .drawBehind {
                        drawHudSteppedRule(line.copy(alpha = HudChrome.BandAlpha), HudChrome.BandHeight)
                    },
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HudChrome.DotSize)
                    .hudDotStrip(line.copy(alpha = HudChrome.DotAlpha)),
            )
        }
        HudHexRadar(modifier = Modifier.size(40.dp))
    }
}
