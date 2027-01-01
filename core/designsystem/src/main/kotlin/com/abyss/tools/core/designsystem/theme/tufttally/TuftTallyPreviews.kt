package com.abyss.tools.core.designsystem.theme.tufttally

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.AbyssTheme

/**
 * ARC-016 §8 · Tuft Tally 档预览件（@Preview 样张）。
 *
 * 预览不依赖运行设备：标本（固定 token 平涂）+ 主题标本（
 * [AbyssTheme] tuft 装配下的既有组件换装 —— 章节头 / 统一卡 /
 * 行卡 / 标签 / 样本 / 吉祥物）明暗双档。iOS 参考机 402pt ≈
 * widthDp 402。
 */

@Preview(name = "Hero · light", showBackground = true, backgroundColor = TuftTallyPreviewConsts.CANVAS_BG)
@Composable
private fun TuftTallyHeroPreviewShot() {
    TuftTallyHeroPreview(modifier = Modifier.padding(TuftTallyDimens.Margin))
}

@Preview(name = "Vocabulary · light", showBackground = true, backgroundColor = TuftTallyPreviewConsts.CANVAS_BG)
@Composable
private fun TuftTallyVocabularyShot() {
    Column(
        modifier = Modifier.padding(TuftTallyDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(TuftTallyDimens.CardGap),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(TuftTallyPreviewDimens.TagGap)) {
            TuftTag(text = "All 4", selected = true)
            TuftTag(text = "Knit 3")
            TuftTag(text = "Crochet 1")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(TuftTallyDimens.CardGap)) {
            TuftSwatchTile(kind = TuftSwatchKind.CHEVRON, base = TuftTallyColors.Butter, stitch = TuftTallyColors.Brick)
            TuftSwatchTile(kind = TuftSwatchKind.GRANNY, base = TuftTallyColors.Sage, stitch = TuftTallyColors.Ink)
            TuftSwatchTile(kind = TuftSwatchKind.STRIPES, base = TuftTallyColors.Sky, stitch = TuftTallyColors.Ink)
        }
        TuftSpoolMascot(size = TuftTallyPreviewDimens.VocabularyMascotSize)
    }
}

@Preview(name = "Specimen · light", showBackground = true, widthDp = 402)
@Composable
private fun TuftTallySpecimenLightShot() {
    AbyssTheme(tuft = true, darkTheme = false) {
        TuftTallySpecimen()
    }
}

@Preview(name = "Specimen · dark", showBackground = true, widthDp = 402, backgroundColor = TuftTallyPreviewConsts.INK_BG)
@Composable
private fun TuftTallySpecimenDarkShot() {
    AbyssTheme(tuft = true, darkTheme = true) {
        TuftTallySpecimen()
    }
}

/** 主题标本：毛线计数档下既有设计系统组件的换装形态（明暗同构差异 = 画布 / 卡面色）。 */
@Composable
private fun TuftTallySpecimen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(TuftTallyDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(TuftTallyDimens.CardGap),
    ) {
        SectionHeader(title = "SECTIONS · 区块")
        AbyssCard {
            Text(
                text = "奶油贴纸卡 · 深红描边投影边",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "META 13 · BODY 14 · TAG 12",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var tapped by remember { mutableStateOf(false) }
        ListRowCard(
            icon = AbyssIcons.icon("dashboard"),
            title = if (tapped) "已压进投影边" else "仪表盘",
            onClick = { tapped = !tapped },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(TuftTallyPreviewDimens.TagGap)) {
            TuftTag(text = "All 4", selected = true)
            TuftTag(text = "Hiber 2")
        }
        TuftSpoolMascot(size = TuftTallyDimens.MascotSize)
    }
}
