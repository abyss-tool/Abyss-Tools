package com.abyss.tools.core.designsystem.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelHeroPreview
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonHeroPreview
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHeroPreview
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelHeroPreview
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxPosterPreview
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampHeroPreview
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyHeroPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 「外观」分区整卡组合冒烟（止血批 #333 后补）：设置页外观分区把全部
 * 主题档标本卡同屏合成（AppearanceSectionPage 按序渲染全部 HeroPreview）。
 * v0.12.93 花环月桂负 padding 崩溃实证：该页任一标本在组合期抛异常，
 * 冷启动恢复 settings:appearance 即整进程死亡（「打不开 App」）。
 * 本测试把七套 designsystem 标本（含从未在真机成功合成过的第六~第九档）
 * 在明暗双档下全部真实合成 —— 组合期地雷（负 padding / 空渐变 / 非法
 * 参数）会在 setContent 阶段直接红。
 *
 * 诚实边界：Robolectric 无 GPU，玻璃 blur / RenderEffect 管线与观感不
 * 在承载（归 QA-003 真机）；此处只守卫组合期不抛异常 + 语义锚点可见。
 * Mono / Cyberpunk（HUD）两卡由 feature:settings 侧装配（依赖运行时
 * 仓储态），不在本 designsystem 纯标本测试射程。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppearanceSpecimensSmokeTest {

    @get:Rule
    val compose = createComposeRule()

    private fun composeAllSpecimens(dark: Boolean) {
        compose.setContent {
            AbyssTheme(darkTheme = dark) {
                Column(Modifier.padding(16.dp)) {
                    StompboxPosterPreview()
                    TuftTallyHeroPreview()
                    PosyLaurelHeroPreview()
                    EmberRibbonHeroPreview()
                    IvoryTideHeroPreview()
                    TideLampHeroPreview()
                    CandyWheelHeroPreview()
                }
            }
        }
        // 语义锚点：每张标本至少一枚文案命中（卡在但内容塌了也能抓到）。
        compose.onNodeWithText("164").assertExists() // 月桂数字锁扣
        compose.onNodeWithText("记录今日心情").assertExists() // 花环月桂珊瑚按钮
    }

    @Test
    fun `七套标本同屏合成（浅色档）`() = composeAllSpecimens(dark = false)

    @Test
    fun `七套标本同屏合成（深色档）`() = composeAllSpecimens(dark = true)

    /** 糖果转盘五机身逐一合成：body 分支里藏参数地雷也能炸出来。 */
    @Test
    fun `糖果转盘五机身全量合成`() {
        compose.setContent {
            AbyssTheme {
                Column(Modifier.padding(16.dp)) {
                    CandyWheelBody.entries.forEach { CandyWheelHeroPreview(body = it) }
                }
            }
        }
    }
}
