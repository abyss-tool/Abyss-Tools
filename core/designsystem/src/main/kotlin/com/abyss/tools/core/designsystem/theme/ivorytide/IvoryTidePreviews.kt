package com.abyss.tools.core.designsystem.theme.ivorytide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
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
 * ARC-019 §8 · Ivory Tide 档预览件（@Preview 样张）。
 *
 * 预览不依赖运行设备：标本（固定浅档设计档 token 平涂 —— 本卡 light
 * 为设计档）+ 主题标本（[AbyssTheme] ivory 装配下的既有组件换装 ——
 * 章节头 / 统一卡 / 行卡）明暗双档。iOS 参考机 402pt ≈ widthDp 402。
 */

@Preview(name = "Hero · light (design)", showBackground = true, backgroundColor = IvoryTidePreviewConsts.LIGHT_BG)
@Composable
private fun IvoryTideHeroPreviewShot() {
    IvoryTideHeroPreview(modifier = Modifier.padding(vertical = 8.dp))
}

@Preview(name = "Vocabulary · light", showBackground = true, backgroundColor = IvoryTidePreviewConsts.LIGHT_BG)
@Composable
private fun IvoryTideVocabularyShot() {
    Column(
        modifier = Modifier.padding(IvoryTideDimens.PageMargin),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 潮汐三态（hue 语汇：蓝 = 聆听 / 腮红 = 播讲 / 沙金 = 静息）
        IvoryTideHue.entries.forEach { hue ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.dp)
                    .ivoryTide(hue = hue, heightFraction = 0.66f),
            )
        }
        // 细条（结果回声）+ 线程点 + 潮柱
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IvoryTideSliver(hue = IvoryTideHue.IDLE, modifier = Modifier.height(36.dp))
            IvoryTideSliver(hue = IvoryTideHue.LISTENING, modifier = Modifier.height(36.dp))
            IvoryTideSliver(hue = IvoryTideHue.SPEAKING, modifier = Modifier.height(36.dp))
            Spacer(Modifier.width(12.dp))
            IvoryThreadRowSample(title = "线程标本", count = "7×", modifier = Modifier.weight(1f))
        }
        IvoryTideBarsSample()
        // 胶囊（墨心发送 / 墨心停止）+ 紧凑药丸 + 状态说明
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            IvoryTideCapsuleVisual(primaryIcon = Icons.Rounded.ArrowUpward)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            IvoryTideCapsuleVisual(primaryIcon = Icons.Rounded.Stop)
            IvoryTideCompactPillVisual(label = "New conversation")
        }
        IvoryTideStatusCaption(text = "Tap anywhere to interrupt")
    }
}

@Preview(name = "Specimen · light (design)", showBackground = true, widthDp = 402, backgroundColor = IvoryTidePreviewConsts.LIGHT_BG)
@Composable
private fun IvoryTideSpecimenLightShot() {
    AbyssTheme(ivory = true, darkTheme = false) {
        IvoryTideSpecimen()
    }
}

@Preview(name = "Specimen · dark", showBackground = true, widthDp = 402, backgroundColor = IvoryTidePreviewConsts.DARK_BG)
@Composable
private fun IvoryTideSpecimenDarkShot() {
    AbyssTheme(ivory = true, darkTheme = true) {
        IvoryTideSpecimen(dark = true)
    }
}

/**
 * 主题标本：象牙潮汐档下既有设计系统组件的换装形态（明暗差异 = 夜纸
 * / 象牙墨字阶 + 深档胶囊壳白 8%）。
 */
@Composable
private fun IvoryTideSpecimen(dark: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .ivoryTideCanvas(
                hue = IvoryTideHue.IDLE,
                heightFraction = IvoryTideDimens.TideHeightBrowse,
                dark = dark,
            )
            .padding(IvoryTideDimens.PageMargin),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeader(title = "区块标题 · serif list-line")
        AbyssCard {
            Text(
                text = "纸面卡 · 发丝线分离 · 零投影",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "META 13.5 · LABEL 15.5 · CHART 12.5",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var tapped by remember { mutableStateOf(false) }
        ListRowCard(
            icon = AbyssIcons.icon("dashboard"),
            title = if (tapped) "已按下 0.6 暗化" else "仪表盘",
            onClick = { tapped = !tapped },
        )
        IvoryTideHeroPreview()
    }
}
