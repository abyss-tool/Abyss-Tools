package com.abyss.tools

import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 应用启动冒烟测试（P8-F · N-ENG-002 仪器化基线首批）。
 *
 * 覆盖 ARC-009 首启引导门这条关键链路：
 *  1. 冷启动落到 OnboardingScreen 第 1 步：UGRL 免责声明可见、「下一步」锁死；
 *  2. 免责声明对平台无障碍树可见（TalkBack 读得到 —— UiAutomation 读取的
 *     AccessibilityNodeInfo 独立复核，不复用 Compose 测试语义树）；
 *  3. 勾选免责声明后闸门放行，进入第 2 步；
 *  4. 沿「跳过权限设置」走完八步门进入主壳（AbyssRoot 仪表盘），完成标记写入；
 *  5. 完成标记已置位时再次启动直接进主壳，引导不再出现。
 *
 * 执行纪律（N-ENG-002 FR-002）：断言全部基于语义节点与状态真值，禁止 sleep 式
 * 等待 —— Compose 断言经测试时钟同步；仅 [awaitText] / [awaitMainShell] 用带显式
 * 超时的 waitUntil 等待首帧合成（模拟器冷启动慢于真机）。
 *
 * 隔离：不依赖账号 / 外部网络 / 凭据 / 人工点击。首启状态经 ServiceRegistry 既有
 * 接口显式归零 —— Application 随 instrumentation 目标进程常驻，上一个用例写入的
 * 完成标记会残留，不能指望进程级隔离。证据口径：模拟器 / 真机上通过只代表
 * 该设备形态的启动链路，真机矩阵另行登记（见 INSTRUMENTED_TESTING.md）。
 */
@RunWith(AndroidJUnit4::class)
class AppLaunchSmokeTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun resetFirstLaunchState() {
        // ServiceRegistry.init 已在 Application.onCreate 完成；此处只归零完成标记
        // （内存态与 SharedPreferences 同步写回），保证每个用例都从首启态出发。
        ServiceRegistry.settings.onboardingCompleted = false
    }

    @After
    fun tearDown() {
        if (::scenario.isInitialized) scenario.close()
    }

    // ── 用例 ──────────────────────────────────────────────────────────────

    @Test
    fun firstLaunch_opensOnboardingWithUgrlDisclaimer() {
        launchApp()

        awaitText(stepCounter(1))
        compose.onNodeWithText(ONBOARDING_SUBTITLE).assertIsDisplayed()
        compose.onNodeWithText(DISCLAIMER_CARD_TITLE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(UGRL_DISCLAIMER, substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(RISK_DISCLAIMER, substring = true).performScrollTo().assertIsDisplayed()

        compose.onNodeWithText(AGREE_TOGGLE).assertIsOff()
        compose.onNodeWithText(NEXT_BUTTON).assertIsNotEnabled()
        assertFalse(
            "首启引导未完成前不得写入完成标记",
            ServiceRegistry.settings.onboardingCompleted,
        )
    }

    @Test
    fun ugrlDisclaimer_isExposedToPlatformAccessibility() {
        launchApp()

        awaitText(stepCounter(1))
        // 先经 Compose 语义树把声明滚入视口，再走平台无障碍树（UiAutomation 读取的
        // AccessibilityNodeInfo）复核：两条通道互不依赖，声明文案对 TalkBack 同样可见。
        compose.onNodeWithText(UGRL_DISCLAIMER, substring = true).performScrollTo()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.waitUntil(timeoutMillis = LAUNCH_TIMEOUT_MILLIS) {
            val root = automation.rootInActiveWindow ?: return@waitUntil false
            containsText(root, "UGRL v1.0")
        }
    }

    @Test
    fun disclaimerGate_unlocksAdvanceOnlyAfterAcceptance() {
        launchApp()

        awaitText(stepCounter(1))
        compose.onNodeWithText(NEXT_BUTTON).assertIsNotEnabled()

        compose.onNodeWithText(AGREE_TOGGLE).performScrollTo().performClick()
        compose.onNodeWithText(AGREE_TOGGLE).assertIsOn()
        compose.onNodeWithText(NEXT_BUTTON).assertIsEnabled()

        compose.onNodeWithText(NEXT_BUTTON).performClick()
        awaitText(stepCounter(2))
        compose.onNodeWithText(SHIZUKU_EXPLAINER_TITLE).assertIsDisplayed()
        compose.onNodeWithText(DISCLAIMER_CARD_TITLE).assertDoesNotExist()
        compose.onNodeWithText(BACK_BUTTON).assertIsEnabled()
        assertFalse(
            "进入第 2 步不等于完成引导",
            ServiceRegistry.settings.onboardingCompleted,
        )
    }

    @Test
    fun onboardingFlow_completesIntoMainShell_andPersistsFlag() {
        launchApp()

        awaitText(stepCounter(1))
        acceptDisclaimer()

        compose.onNodeWithText(NEXT_BUTTON).performClick() // 第 2 步：认识 Shizuku
        awaitText(stepCounter(2))
        compose.onNodeWithText(NEXT_BUTTON).performClick() // 第 3 步：启动并授权（可跳过）
        awaitText(stepCounter(3))

        // 权限步（第 3～6 步）全部跳过：引导不因未授权而阻断（OnboardingNav.skipTo）。
        compose.onNodeWithText(SKIP_BUTTON).assertIsDisplayed()
        compose.onNodeWithText(SKIP_BUTTON).performClick()
        awaitText(stepCounter(7))
        compose.onNodeWithText(FEATURE_TOUR_TITLE).assertIsDisplayed()

        compose.onNodeWithText(NEXT_BUTTON).performClick() // 第 8 步：一切就绪
        awaitText(stepCounter(8))
        compose.onNodeWithText(FINISH_BUTTON).assertIsEnabled()
        compose.onNodeWithText(FINISH_BUTTON).performClick() // onDone → 主壳

        awaitMainShell()
        assertTrue(
            "走完八步门后完成标记必须写入",
            ServiceRegistry.settings.onboardingCompleted,
        )
    }

    @Test
    fun relaunchAfterOnboarding_skipsOnboarding() {
        ServiceRegistry.settings.onboardingCompleted = true

        launchApp()

        awaitMainShell()
        compose.onNodeWithText(ONBOARDING_SUBTITLE).assertDoesNotExist()
    }

    // ── 辅助 ──────────────────────────────────────────────────────────────

    private fun launchApp(): ActivityScenario<MainActivity> {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        return scenario
    }

    private fun acceptDisclaimer() {
        compose.onNodeWithText(AGREE_TOGGLE).performScrollTo().performClick()
        compose.onNodeWithText(AGREE_TOGGLE).assertIsOn()
    }

    /** 等待文案节点完成合成（显式超时；不使用 sleep）。 */
    private fun awaitText(text: String, timeoutMillis: Long = LAUNCH_TIMEOUT_MILLIS) {
        compose.waitUntil(timeoutMillis) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * 主壳可见判据：引导 chrome 退场 + 仪表盘首区块已渲染（归墟引擎卡；快照
     * 尚未就绪的旧调用回退分支则是 Shizuku 状态片）—— 不依赖具体权限档位。
     */
    private fun awaitMainShell() {
        compose.waitUntil(timeoutMillis = SHELL_TIMEOUT_MILLIS) {
            compose.onAllNodesWithText(NEXUS_ENGINE_CARD_TITLE).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Shizuku ·", substring = true).fetchSemanticsNodes()
                    .isNotEmpty()
        }
        // 主壳首帧之后再断言引导 chrome 不在（放在 waitUntil 之前会因首帧未合成而恒真）。
        compose.onNodeWithText(ONBOARDING_SUBTITLE).assertDoesNotExist()
    }

    /** 深度优先遍历平台无障碍树，查找包含 [needle] 的文本节点。 */
    private fun containsText(node: AccessibilityNodeInfo, needle: String): Boolean {
        if (node.text?.toString()?.contains(needle) == true) return true
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            if (containsText(child, needle)) return true
        }
        return false
    }

    private companion object {
        const val LAUNCH_TIMEOUT_MILLIS = 60_000L
        const val SHELL_TIMEOUT_MILLIS = 60_000L

        const val ONBOARDING_SUBTITLE = "首启配置"
        const val NEXT_BUTTON = "下一步"
        const val BACK_BUTTON = "上一步"
        const val SKIP_BUTTON = "跳过权限设置"
        const val FINISH_BUTTON = "进入深渊工具"
        const val AGREE_TOGGLE = "我已阅读并同意上述声明"
        const val DISCLAIMER_CARD_TITLE = "免责声明"


        const val UGRL_DISCLAIMER =
            "本软件为受限许可（UGRL v1.0）：仅供个人学习与安全研究，禁止再分发与商业使用。"
        const val RISK_DISCLAIMER = "内置系统级能力（Shell 执行 / 设备伪装 / 沙箱虚拟化）"

        const val SHIZUKU_EXPLAINER_TITLE = "认识 Shizuku"
        const val FEATURE_TOUR_TITLE = "主界面一览"
        const val NEXUS_ENGINE_CARD_TITLE = "归墟引擎"

        /** OnboardingTopBar 步数文案（与生产代码同为十进制字符串模板，不受 locale 影响）。 */
        fun stepCounter(step: Int): String = "第 $step / 8 步"
    }
}
