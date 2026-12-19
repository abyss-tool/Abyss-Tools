package com.abyss.tools.core.designsystem.theme.emberribbon

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
 * ARC-018 §8 · Ember Ribbon 档预览件（@Preview 样张）。
 *
 * 预览不依赖运行设备：标本（固定深档 token 平涂 —— 本卡 dark-only
 * 设计档）+ 主题标本（[AbyssTheme] ember 装配下的既有组件换装 ——
 * 章节头 / 统一卡 / 行卡）明暗双档。iOS 参考机 402pt ≈ widthDp 402。
 */

@Preview(name = "Hero · dark (design)", showBackground = true, backgroundColor = EmberRibbonPreviewConsts.CANVAS_BG)
@Composable
private fun EmberRibbonHeroPreviewShot() {
    EmberRibbonHeroPreview(modifier = Modifier.padding(EmberRibbonDimens.Margin))
}

@Preview(name = "Vocabulary · dark", showBackground = true, backgroundColor = EmberRibbonPreviewConsts.CANVAS_BG)
@Composable
private fun EmberRibbonVocabularyShot() {
    Column(
        modifier = Modifier.padding(EmberRibbonDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(EmberRibbonDimens.RowGap),
    ) {
        // 细缎带（§4 strand：整段 / 右向渐隐 / 单色轨道）
        Row(horizontalArrangement = Arrangement.spacedBy(EmberRibbonDimens.TileGap)) {
            EmberRibbonStrand(modifier = Modifier.weight(1f))
        }
        EmberRibbonStrand(modifier = Modifier.fillMaxWidth(), fadeRight = true)
        EmberRibbonStrand(modifier = Modifier.fillMaxWidth(), mono = true)
        // 进度双尺度（§6：14pt 表计无旋钮 / 26pt scrubber 带奶油旋钮橙辉光）
        EmberStrandProgress(progress = 0.38f)
        EmberStrandProgress(progress = 0.62f, scrubber = true)
        // 周图峰（§6：三层峰 + 峰值金点虚线茎）
        EmberWeekChart(
            values = listOf(0.3f, 0.55f, 0.4f, 0.7f, 0.5f, 1.0f, 0.75f),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        // 玻璃圆钮 + 重叠彩点（§4）
        Row(horizontalArrangement = Arrangement.spacedBy(EmberRibbonDimens.TileGap)) {
            EmberGlassIconButtonVisual(icon = com.abyss.tools.core.designsystem.component.AbyssIcons.icon("dashboard"))
            EmberListenerDots()
        }
    }
}

@Preview(name = "Specimen · dark (design)", showBackground = true, widthDp = 402, backgroundColor = EmberRibbonPreviewConsts.CANVAS_BG)
@Composable
private fun EmberRibbonSpecimenDarkShot() {
    AbyssTheme(ember = true, darkTheme = true) {
        EmberRibbonSpecimen()
    }
}

@Preview(name = "Specimen · light (derived)", showBackground = true, widthDp = 402, backgroundColor = EmberRibbonPreviewConsts.DAY_BG)
@Composable
private fun EmberRibbonSpecimenLightShot() {
    AbyssTheme(ember = true, darkTheme = false) {
        EmberRibbonSpecimen()
    }
}

/** 主题标本：余烬缎带档下既有设计系统组件的换装形态（明暗差异 = 画布
 *  / 卡面色阶 + 浅档文字位压深）。 */
@Composable
private fun EmberRibbonSpecimen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(EmberRibbonDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(EmberRibbonDimens.RowGap),
    ) {
        SectionHeader(title = "SECTIONS · 区块")
        AbyssCard {
            Text(
                text = "暖黑卡面 · 发丝线分离",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "META 12.5 · ROW 15.5 · EYEBROW 11",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var tapped by remember { mutableStateOf(false) }
        ListRowCard(
            icon = AbyssIcons.icon("dashboard"),
            title = if (tapped) "已按下 0.97" else "仪表盘",
            onClick = { tapped = !tapped },
        )
        EmberRibbonHeroPreview()
    }
}
