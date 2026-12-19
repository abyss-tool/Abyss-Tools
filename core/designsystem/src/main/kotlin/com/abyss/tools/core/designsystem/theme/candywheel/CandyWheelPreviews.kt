package com.abyss.tools.core.designsystem.theme.candywheel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
 * ARC-021 §8 · Candy Wheel 档预览件（@Preview 样张）。
 *
 * 预览不依赖运行设备：标本（固定机身 token 平涂 —— 青缺省档 / 枪灰
 * 深档展示位）+ 主题标本（[AbyssTheme] candyWheel 装配下的既有组件
 * 换装 —— 章节头 / 统一卡 / 行卡）。iOS 参考机 402pt ≈ widthDp 402。
 */

@Preview(name = "Hero · cyan body (design)", showBackground = true, backgroundColor = CandyWheelPreviewConsts.LIGHT_BG)
@Composable
private fun CandyWheelHeroPreviewShot() {
    CandyWheelHeroPreview(modifier = Modifier.padding(vertical = 8.dp), body = CandyWheelBody.CYAN)
}

@Preview(name = "Hero · gunmetal body", showBackground = true, backgroundColor = CandyWheelPreviewConsts.DARK_BG)
@Composable
private fun CandyWheelHeroGunmetalShot() {
    CandyWheelHeroPreview(modifier = Modifier.padding(vertical = 8.dp), body = CandyWheelBody.GUNMETAL)
}

@Preview(name = "Vocabulary · cyan body", showBackground = true, backgroundColor = CandyWheelPreviewConsts.LIGHT_BG)
@Composable
private fun CandyWheelVocabularyShot() {
    Column(
        modifier = Modifier.padding(CandyWheelDimens.PageMargin),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 状态芯片（黄点 + 全大写计数）
        CandyWheelStatusChipVisual(counter = "02/12")
        // 分段表（环色填充 / 发丝线空格）
        CandyWheelMeterVisual(
            filled = 3,
            modifier = Modifier
                .fillMaxWidth()
                .height(CandyWheelDimens.MeterCellHeight),
        )
        // 窗内行（播放态环色 / 普通 / 选中反转）
        CandyWheelRowVisual(index = "01", title = "网络测速", duration = "4 MIN", playing = true)
        CandyWheelRowVisual(index = "02", title = "单位换算", duration = "2 MIN")
        CandyWheelRowVisual(index = "03", title = "设备信息", duration = "1 MIN", selected = true)
        // 胶囊开关（开 / 关双态）
        CandyWheelToggleVisual(label = "GRAIN", checked = true)
        CandyWheelToggleVisual(label = "TIMER", checked = false)
        // 机身色板（当前青机身白环）
        CandyWheelSwatchesVisual(selected = CandyWheelBody.CYAN)
        // 扬声器格栅（孔阵列）
        CandyWheelGrille(
            modifier = Modifier
                .fillMaxWidth(0.4f)
                .height(CandyWheelPreviewDimens.GrilleHeight),
        )
        // 石墨保存条
        CandyWheelSaveBarVisual(label = "保存设置")
    }
}

@Preview(name = "Specimen · cyan body", showBackground = true, widthDp = 402, backgroundColor = CandyWheelPreviewConsts.LIGHT_BG)
@Composable
private fun CandyWheelSpecimenCyanShot() {
    AbyssTheme(candyWheel = true, candyWheelBody = CandyWheelBody.CYAN) {
        CandyWheelSpecimen()
    }
}

@Preview(name = "Specimen · gunmetal body", showBackground = true, widthDp = 402, backgroundColor = CandyWheelPreviewConsts.DARK_BG)
@Composable
private fun CandyWheelSpecimenGunmetalShot() {
    AbyssTheme(candyWheel = true, candyWheelBody = CandyWheelBody.GUNMETAL) {
        CandyWheelSpecimen()
    }
}

/**
 * 主题标本：糖果转盘档下既有设计系统组件的换装形态（近黑窗卡面 +
 * 环色活跃态 + 机身画布 —— 单模设备脸，明暗同值）。
 */
@Composable
private fun CandyWheelSpecimen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .candyWheelCanvas()
            .padding(CandyWheelDimens.PageMargin),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeader(title = "区块标题 · ring-label 11/600")
        AbyssCard {
            Text(
                text = "近黑显示窗卡面 · 2dp 机身深框 · 零投影",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "LABEL 12 · ROW 13 · TAB 10",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var tapped by remember { mutableStateOf(false) }
        ListRowCard(
            icon = AbyssIcons.icon("dashboard"),
            title = if (tapped) "已按下 0.97 缩放" else "仪表盘",
            onClick = { tapped = !tapped },
        )
        // 标本位机身随 AbyssTheme 机身子档（青/枪灰双样张即时换色）
        CandyWheelHeroPreview(body = LocalCandyWheelBody.current)
    }
}
