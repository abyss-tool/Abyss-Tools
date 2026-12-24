package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.hud.hudPanelChrome
import com.abyss.tools.core.designsystem.theme.hud.hudPanelTint
import com.abyss.tools.core.designsystem.theme.hud.resolvedMotionProfile

/**
 * N-UI-008 §4 M2 全量 · 全局状态视图 HUD 面（加载 / 空 / 错误）。
 *
 * 消费方式：`Components.kt` 的 LoadingState / ErrorState / EmptyState 顶部
 * 早退分支（`HudThemeResolver.hudActive` 为真时整体委托本文件，与
 * AbyssGlassBottomBar 的 HUD 早退委托分支同构）—— feature 侧 16 处
 * 消费方零改动即得 HUD 态。
 *
 * 视觉语言（§4「统一 HudBackground + 切角卡」）：
 *  - 页面底色 / 栅格 / 扫描线由 AbyssRoot 根底色位（hudBackdrop）全局
 *    提供，状态视图自身不再叠栅格；
 *  - 容器为切角卡：[HudShapes] cutMedium 12dp + 近黑卡底（§20 无边框
 *    批次：1dp 线族描边随边框整族退役；§3.2 分工规则：仪表 / 控制 /
 *    卡片用切角；§30 起 Surface 中性冷黑）；
 *  - 文案与图标继续承载语义（朗读 / 大字号路径与基线一致），装饰层
 *    零 strings.xml（§2.3）—— 本文件不引入装饰串。
 */
@Composable
internal fun HudLoadingState(message: String, modifier: Modifier) {
    HudStateCard(modifier) {
        // 与基线同源（M3E §5）：shape-morphing 指示器（减弱动效自动降级
        // 静态确定态）—— 仅换主题色，不换指示器形态。
        AbyssLoadingIndicator(modifier = Modifier.size(32.dp))
        Spacer(Modifier.size(AbyssSpacing.M))
        Text(
            text = message,
            style = hudMonoStyle(HudMono.Label),
            color = HudTokens.TextDim,
        )
    }
}

@Composable
internal fun HudErrorState(message: String, modifier: Modifier, onRetry: (() -> Unit)?) {
    HudStateCard(modifier) {
        Text(
            text = "⚠",
            style = MaterialTheme.typography.headlineMedium,
            color = HudTokens.Amber,
        )
        Spacer(Modifier.size(AbyssSpacing.S))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            // §15 去白：正文 = onSurface（未启用强调色随机档）。
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (onRetry != null) {
            Spacer(Modifier.size(AbyssSpacing.M))
            // §22 按键右手位：HUD 开启态重试键推至切角卡行尾右舷（基线
            // ErrorState 的居中按钮不走本分支，AC-1 关闭态零漂移口径延续）。
            Button(
                modifier = Modifier.hudRightHand(),
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    // 合并批次：重试主操作随强调色线族换装（HUD 作用域 primary）。
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) { Text("重试") }
        }
    }
}

@Composable
internal fun HudEmptyState(title: String, message: String, modifier: Modifier) {
    HudStateCard(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            // §15 去白：标题 = onSurface（随机字色）。
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(AbyssSpacing.XS))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = HudTokens.TextDim,
        )
    }
}

/**
 * 状态视图共用面板（§28 视频贴近重构）：面板切角（右上 / 左下）+ 线族 1dp
 * 锁定框（[hudPanelChrome]）+ 随强调色预混的面板底（[hudPanelTint]；
 * HIGH_CONTRAST 档收平为冻结近黑 + 2dp 描边）。§20 无边框批次的直通随
 * 用户「让其更加贴近这段视频」指令退役。
 * 内距与基线三件套同构（外层 XXXL 留白保持，卡内收 XL / L）。
 */
@Composable
private fun HudStateCard(
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val thick = LocalHudTheme.current?.resolvedMotionProfile()?.strokeThick == true
    val shape = HudShapes.panelShape()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AbyssSpacing.XXXL)
            .hudPanelChrome(shape = shape, thick = thick, line = MaterialTheme.colorScheme.primary)
            .clip(shape)
            .background(if (thick) HudTokens.Surface else hudPanelTint())
            .padding(vertical = AbyssSpacing.XL, horizontal = AbyssSpacing.L),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = content,
    )
}
