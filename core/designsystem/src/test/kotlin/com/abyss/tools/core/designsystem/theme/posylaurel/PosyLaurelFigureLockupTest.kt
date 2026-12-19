package com.abyss.tools.core.designsystem.theme.posylaurel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ARC-017 月桂数字锁扣合成回归（v0.12.93 崩溃报告 20261219-234249 实证）：
 * caption 的负间距锁扣曾被写成 `padding(top = FigureLockupGap)` ——
 * PaddingElement 红线拒收负值，设置页「外观」花环月桂标本一组合成即抛
 * IllegalArgumentException: Padding must be non-negative，整进程崩溃。
 * 修复后负向错位以 offset 承载；本测试把整个贺卡标本（与设置页
 * PosyLaurelThemeCard 内嵌同款）真实合成一遍 —— 负 padding 回潮会在
 * setContent 阶段直接把本测试炸红。
 *
 * 诚实边界：Robolectric 无 GPU 管线，不承载像素观感（锁扣上压 4dp 的
 * 「读作一体」归真机回归 QA-003）；本测试只守卫「合成不崩 + 语义位
 * 可见」这一可自动化下限。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PosyLaurelFigureLockupTest {

    @get:Rule
    val compose = createComposeRule()

    /** 贺卡标本整卡合成（触发原崩溃的完整路径：hero 数字 + caption 锁扣 + 装饰族）。 */
    private fun assertSpecimenComposes() {
        compose.setContent {
            AbyssTheme {
                Column(Modifier.padding(16.dp)) {
                    PosyLaurelHeroPreview()
                }
            }
        }
        // 语义位可见：月桂数字锁扣的数字与 caption 都在语义树里
        //（它们是标本的组成部分 —— 丢了即标本内容塌了）。
        compose.onNodeWithText("164").assertExists()
        compose.onNodeWithText("days together").assertExists()
        compose.onNodeWithText("记录今日心情").assertExists()
    }

    @Test
    fun `贺卡标本合成不崩（浅色档）`() = assertSpecimenComposes()

    /** 深色档同跑一遍：锁扣消费点在双档下是同一处，但标本是设置页门面，双档都守。 */
    @Test
    fun `贺卡标本合成不崩（深色档）`() {
        compose.setContent {
            AbyssTheme(darkTheme = true) {
                Column(Modifier.padding(16.dp)) {
                    PosyLaurelHeroPreview()
                }
            }
        }
        compose.onNodeWithText("164").assertExists()
        compose.onNodeWithText("days together").assertExists()
    }
}
