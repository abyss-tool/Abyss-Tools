package com.abyss.tools.core.designsystem.theme.stompbox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
 * ARC-015 §8 · Stompbox 档预览件（@Preview 样张）。
 *
 * 预览不依赖运行设备：海报标本（固定 token 平涂）+ 主题标本（
 * [AbyssTheme] stompbox 装配下的既有组件换装 —— 章节头 / 统一卡 /
 * 行卡 / 旋钮 / 贴纸）明暗双档。iOS 参考机 402pt ≈ widthDp 402。
 */

@Preview(name = "Poster · light", showBackground = true, backgroundColor = StompboxPreviewConsts.CANVAS_BG)
@Composable
private fun StompboxPosterPreviewShot() {
    StompboxPosterPreview(modifier = Modifier.padding(StompboxDimens.Margin))
}

@Preview(name = "Sticker + knobs · light", showBackground = true, backgroundColor = StompboxPreviewConsts.CANVAS_BG)
@Composable
private fun StompboxStickerKnobShot() {
    Column(
        modifier = Modifier.padding(StompboxDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(StompboxDimens.BlockGap),
    ) {
        StompboxKnobRow()
        StompboxSticker(text = "LIVE FEEDBACK", fill = StompboxColors.Green, rotation = StompboxDimens.StickerRotationMin)
        StompboxSticker(text = "VOICE ON", fill = StompboxColors.Pink, rotation = StompboxDimens.StickerRotationMax)
        StompboxSticker(text = "READY", fill = StompboxColors.Yellow, rotation = StompboxDimens.StickerRotationAlt)
    }
}

@Preview(name = "Specimen · light", showBackground = true, widthDp = 402)
@Composable
private fun StompboxSpecimenLightShot() {
    AbyssTheme(stompbox = true, darkTheme = false) {
        StompboxSpecimen()
    }
}

@Preview(name = "Specimen · dark", showBackground = true, widthDp = 402, backgroundColor = StompboxPreviewConsts.INK_BG)
@Composable
private fun StompboxSpecimenDarkShot() {
    AbyssTheme(stompbox = true, darkTheme = true) {
        StompboxSpecimen()
    }
}

/** 主题标本：海报档下既有设计系统组件的换装形态（明暗同构差异 = 画布色）。 */
@Composable
private fun StompboxSpecimen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(StompboxDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(StompboxDimens.BlockGap),
    ) {
        SectionHeader(title = "SECTIONS · 区块")
        AbyssCard {
            Text(
                text = "墨描边白卡 · 硬投影",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "STUB 12 · BODY 14",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var tapped by remember { mutableStateOf(false) }
        ListRowCard(
            icon = AbyssIcons.icon("dashboard"),
            title = if (tapped) "已压进投影" else "仪表盘",
            onClick = { tapped = !tapped },
        )
        StompboxKnobRow()
        StompboxSticker(
            text = "LIVE FEEDBACK",
            fill = StompboxColors.Green,
            rotation = StompboxDimens.StickerRotationMin,
        )
    }
}
