package com.abyss.tools

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.glass.AbyssGlassBottomBar
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.glass.LocalLiquidGlassNav
import com.abyss.tools.core.designsystem.glass.rememberLiquidGlassNavLink
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * LG-NAV-001 · 液态玻璃导航栏实验版 —— 模拟器冒烟（真实 Compose 渲染 + 真实 GPU 管线）。
 *
 * 口径：Haze `haze-glass` 2.3.0 在本仓工具链（Compose 1.13.1）与真实 RenderEffect /
 * RuntimeShader 路径上**可组合、可绘制、可交互**——材质节点的编译与链接只有
 * 在设备上渲染一帧才算数（Robolectric 无法替代）。断言语义与回调不断言像素：
 * 折射 / 高光观感仍需真机 QA。宿主方式同 [BackendPanelUiTest]（拉起真实
 * MainActivity 后替换其内容；[createEmptyComposeRule] 驱动既有 Compose 根）。
 */
@RunWith(AndroidJUnit4::class)
class LiquidGlassBarEmulatorTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>

    private val items = listOf(
        AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
        AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
        AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
        AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
    )

    @Before
    fun launchHostActivity() {
        ServiceRegistry.settings.onboardingCompleted = true
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tearDown() {
        if (::scenario.isInitialized) scenario.close()
        ServiceRegistry.settings.onboardingCompleted = false
    }

    @Test
    fun glassBarRendersOnDeviceAndTabsWork() {
        val clicks = CopyOnWriteArrayList<Int>()
        val solidClicks = CopyOnWriteArrayList<Int>()
        scenario.onActivity { activity ->
            activity.setContent {
                AbyssTheme(darkTheme = false) {
                    val link = rememberLiquidGlassNavLink(enabled = true, glassEnabled = true)
                    val nav = checkNotNull(link) { "enabled=true must produce a link" }
                    CompositionLocalProvider(LocalLiquidGlassNav provides nav) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color(0xFF30424E))
                                .then(nav.source),
                        ) {
                            AbyssGlassBottomBar(
                                backdrop = null,
                                items = items,
                                selectedIndex = 0,
                                onSelect = { clicks += it },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onAllNodes(isSelectable()).assertCountEquals(items.size)
        compose.onNodeWithText("仪表盘").assertIsSelected()
        compose.onNodeWithText("设置").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("功能").performClick()
        compose.waitForIdle()
        assertTrue("clicks were $clicks", clicks.contains(3) && clicks.contains(1))
        // 玻璃档与实底档同一语义面：实底档在设备上也可组合
        scenario.onActivity { activity ->
            activity.setContent {
                AbyssTheme(darkTheme = true) {
                    val link = rememberLiquidGlassNavLink(enabled = true, glassEnabled = false)
                    val nav = checkNotNull(link) { "enabled=true must produce a link" }
                    CompositionLocalProvider(LocalLiquidGlassNav provides nav) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF101418))) {
                            AbyssGlassBottomBar(
                                backdrop = null,
                                items = items,
                                selectedIndex = 3,
                                onSelect = { solidClicks += it },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("设置").assertIsSelected()
        compose.onAllNodes(isSelectable()).assertCountEquals(items.size)
        assertEquals(listOf(1, 3), clicks.sorted())
        assertTrue(solidClicks.isEmpty())
    }
}
