package com.abyss.tools.core.designsystem.theme.posylaurel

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
 * ARC-017 §8 · Posy Laurel 档预览件（@Preview 样张）。
 *
 * 预览不依赖运行设备：标本（固定 token 平涂）+ 主题标本（
 * [AbyssTheme] posy 装配下的既有组件换装 —— 章节头 / 统一卡 /
 * 行卡 / 徽章 / 勾选扇贝 / 吉祥物群）明暗双档。iOS 参考机 402pt ≈
 * widthDp 402。
 */

@Preview(name = "Hero · light", showBackground = true, backgroundColor = PosyLaurelPreviewConsts.CANVAS_BG)
@Composable
private fun PosyLaurelHeroPreviewShot() {
    PosyLaurelHeroPreview(modifier = Modifier.padding(PosyLaurelDimens.Margin))
}

@Preview(name = "Vocabulary · light", showBackground = true, backgroundColor = PosyLaurelPreviewConsts.CANVAS_BG)
@Composable
private fun PosyLaurelVocabularyShot() {
    Column(
        modifier = Modifier.padding(PosyLaurelDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(PosyLaurelDimens.CardGap),
    ) {
        // 扇贝家族同框（§1「One polar-curve blob reused at every scale」）
        Row(horizontalArrangement = Arrangement.spacedBy(PosyLaurelDimens.CardGap)) {
            PosyScallopTick(done = true)
            PosyScallopTick(done = false)
            PosyScallopBadge(
                icon = com.abyss.tools.core.designsystem.component.AbyssIcons.icon("schedule"),
                fill = PosyLaurelColors.LilacSoft,
                ink = PosyLaurelColors.Plum,
            )
        }
        // 吉祥物三表情（§4 Moods）
        Row(horizontalArrangement = Arrangement.spacedBy(PosyLaurelDimens.CardGap)) {
            PosyMascot(mood = PosyMascotMood.SMILE)
            PosyMascot(mood = PosyMascotMood.WOW)
            PosyMascot(mood = PosyMascotMood.SLEEPY)
        }
        PosyRibbon()
        PosyLaurelPair()
    }
}

@Preview(name = "Specimen · light", showBackground = true, widthDp = 402)
@Composable
private fun PosyLaurelSpecimenLightShot() {
    AbyssTheme(posy = true, darkTheme = false) {
        PosyLaurelSpecimen()
    }
}

@Preview(name = "Specimen · dark", showBackground = true, widthDp = 402, backgroundColor = PosyLaurelPreviewConsts.NIGHT_BG)
@Composable
private fun PosyLaurelSpecimenDarkShot() {
    AbyssTheme(posy = true, darkTheme = true) {
        PosyLaurelSpecimen()
    }
}

/** 主题标本：花环月桂档下既有设计系统组件的换装形态（明暗同构差异 = 画布 / 卡面色）。 */
@Composable
private fun PosyLaurelSpecimen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(PosyLaurelDimens.Margin),
        verticalArrangement = Arrangement.spacedBy(PosyLaurelDimens.CardGap),
    ) {
        SectionHeader(title = "SECTIONS · 区块")
        AbyssCard {
            Text(
                text = "无描边白卡 · 淡紫柔影分离",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "META 13 · BODY 15 · KICKER 12",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var tapped by remember { mutableStateOf(false) }
        ListRowCard(
            icon = AbyssIcons.icon("dashboard"),
            title = if (tapped) "已沉进柔影" else "仪表盘",
            onClick = { tapped = !tapped },
        )
        PosyLaurelHeroPreview()
    }
}
