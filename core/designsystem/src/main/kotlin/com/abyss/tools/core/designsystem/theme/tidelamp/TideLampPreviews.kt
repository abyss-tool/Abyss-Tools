package com.abyss.tools.core.designsystem.theme.tidelamp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.AbyssTheme

/**
 * ARC-020 §8 · Tide Lamp 档预览件（@Preview 样张）。
 *
 * 预览不依赖运行设备：标本（固定浅档设计档 token 平涂 —— 本卡 light
 * 为设计档）+ 主题标本（[AbyssTheme] tideLamp 装配下的既有组件换装 ——
 * 章节头 / 统一卡 / 行卡）明暗双档。iOS 参考机 402pt ≈ widthDp 402。
 */

@Preview(name = "Hero · light (design)", showBackground = true, backgroundColor = TideLampPreviewConsts.LIGHT_BG)
@Composable
private fun TideLampHeroPreviewShot() {
    TideLampHeroPreview(modifier = Modifier.padding(vertical = 8.dp))
}

@Preview(name = "Vocabulary · light", showBackground = true, backgroundColor = TideLampPreviewConsts.LIGHT_BG)
@Composable
private fun TideLampVocabularyShot() {
    Column(
        modifier = Modifier.padding(TideLampDimens.PageMargin),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 渐变画布三停（每屏同一渐变 —— 海玻璃 → 泡沫白）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .tideLampCanvas(),
        )
        // 正弦浪带（插画语汇：#8FD3DD 渐深至 #14748B）
        TideLampWaves(
            modifier = Modifier
                .fillMaxWidth()
                .height(TideLampPreviewDimens.WavesHeight),
        )
        // 顶铬（白返回圆 + 药丸进度 42% / 8%最小宽）
        TideLampProgressChromeVisual(progress = 0.42f)
        TideLampProgressChromeVisual(progress = 0.06f)
        // 会话行（done ✓ / 未完成 chevron）+ 选中反转行
        TideLampSessionRowVisual(
            title = "网络测速",
            detail = "Slow belly breaths · 4 min",
            icon = Icons.Rounded.PlayArrow,
            done = true,
        )
        TideLampSelectedStepVisual(
            number = "1",
            title = "选定基准",
            detail = "Three tide breaths · 1 min",
        )
        // 图表柱 + 板钮（唯一暖音 tap 位）
        TideLampBarsSample()
        TideLampSlabButtonVisual(label = "开始安静时光", glyph = Icons.Rounded.PlayArrow)
    }
}

@Preview(name = "Vocabulary · dark", showBackground = true, backgroundColor = TideLampPreviewConsts.DARK_BG)
@Composable
private fun TideLampVocabularyDarkShot() {
    Column(
        modifier = Modifier.padding(TideLampDimens.PageMargin),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .tideLampCanvas(dark = true),
        )
        TideLampWaves(
            dark = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(TideLampPreviewDimens.WavesHeight),
        )
        TideLampProgressChromeVisual(progress = 0.42f, dark = true)
        TideLampSessionRowVisual(
            title = "网络测速",
            detail = "Slow belly breaths · 4 min",
            icon = Icons.Rounded.PlayArrow,
            dark = true,
            done = true,
        )
        TideLampSelectedStepVisual(
            number = "1",
            title = "选定基准",
            detail = "Three tide breaths · 1 min",
            dark = true,
        )
        TideLampBarsSample(dark = true)
        TideLampSlabButtonVisual(label = "开始安静时光", glyph = Icons.Rounded.PlayArrow, dark = true)
    }
}

@Preview(name = "Specimen · light (design)", showBackground = true, widthDp = 402, backgroundColor = TideLampPreviewConsts.LIGHT_BG)
@Composable
private fun TideLampSpecimenLightShot() {
    AbyssTheme(tideLamp = true, darkTheme = false) {
        TideLampSpecimen()
    }
}

@Preview(name = "Specimen · dark", showBackground = true, widthDp = 402, backgroundColor = TideLampPreviewConsts.DARK_BG)
@Composable
private fun TideLampSpecimenDarkShot() {
    AbyssTheme(tideLamp = true, darkTheme = true) {
        TideLampSpecimen(dark = true)
    }
}

/**
 * 主题标本：潮灯档下既有设计系统组件的换装形态（明暗差异 = 深水夜潮
 * 画布 / 深青卡面 / 泡沫白字阶；黄油跨档恒定）。
 */
@Composable
private fun TideLampSpecimen(dark: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .tideLampCanvas(dark = dark)
            .padding(TideLampDimens.PageMargin),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeader(title = "区块标题 · section 19/700")
        AbyssCard {
            Text(
                text = "奶油卡 · 1.2dp 海玻璃描边 · 零投影",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "META 13 · ROW 16 · TAB 11",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var tapped by remember { mutableStateOf(false) }
        ListRowCard(
            icon = AbyssIcons.icon("dashboard"),
            title = if (tapped) "已按下 0.98 缩放" else "仪表盘",
            onClick = { tapped = !tapped },
        )
        TideLampHeroPreview()
    }
}
