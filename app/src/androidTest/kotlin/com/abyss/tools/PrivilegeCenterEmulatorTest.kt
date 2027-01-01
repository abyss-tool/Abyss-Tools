package com.abyss.tools

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abyss.tools.feature.shizukukit.BackendPanelTags
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P11-F · F-01～F-04 · 权限中心钉选 / 调度审计的**端到端**链路（真实进程、真实控制器、真实 SharedPreferences、
 * 真实 JSONL 审计日志、真实页面接线）在 CI 模拟器上的自动化验证。
 *
 * 与 [BackendPanelUiTest]（构造 state，验证分区 UI）互补：这里从「归墟引擎」页面出发，经真实宿主接线
 * （`onPinAction` → `applyPinAction` → 控制器）驱动，核对三层状态一致：界面钉选行 ↔ 偏好文件 ↔ 控制器状态；
 * 并验证「钉选记录损坏 → 不执行、不落审计」与「恢复默认 → 真实恢复」。
 *
 * 模拟器事实：AOSP default 镜像无 su → root-su 通道未连接；经调度器的派发如实失败并把**终态审计行**写进
 * `filesDir/diag/privilege-dispatch.jsonl`——这里只断言结构与诚实性，不伪造成功。
 * 证据口径：模拟器通过 ≠ 真机通过（真机 UNTESTED）。
 *
 * 等待纪律：界面状态经 `compose.waitUntil`（显式超时 + 断言重试）；控制器提示 / 审计文件经带显式超时的轮询
 * （与 NexusDaemonStartSmokeTest 同款）；断言只取语义节点与状态真值。
 */
@RunWith(AndroidJUnit4::class)
class PrivilegeCenterEmulatorTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>

    private val target get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** 生产装配的同一份 SharedPreferences（AbyssApplication：`privilege_dispatch_prefs`）。 */
    private val prefs by lazy { target.getSharedPreferences("privilege_dispatch_prefs", Context.MODE_PRIVATE) }

    /** 生产装配的同一份调度审计日志（AbyssApplication：`filesDir/diag/privilege-dispatch.jsonl`）。 */
    private val journal: File by lazy { File(target.filesDir, "diag/privilege-dispatch.jsonl") }

    private val center get() = requireNotNull(ServiceRegistry.privilegeCenterOrNull()) { "权限中心控制器未装配" }

    private val hint get() = center.state.value.lastResultHint.orEmpty()

    @Before
    fun openPrivilegeCenter() {
        // Application 随 instrumentation 进程常驻：每例自己归零首启标记与钉选偏好
        ServiceRegistry.settings.onboardingCompleted = true
        prefs.edit().clear().commit()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        awaitMainShell()
        // 仪表盘「归墟引擎」卡的「进入控制台」按钮 → 宿主推 Screen.Nexus（真实页面导航）
        compose.onNodeWithText(OPEN_NEXUS_BUTTON).performScrollTo().performClick()
        awaitText(NEXUS_SUBTITLE)
        // 钉选分区就绪：按操作行已装配且为默认（偏好已清空）
        awaitTextIn(BackendPanelTags.pinSummary(PROBE)) { "已钉选 root-su" in it }
    }

    @After
    fun tearDown() {
        prefs.edit().clear().commit()
        if (::scenario.isInitialized) scenario.close()
    }

    private fun journalLines(): List<JSONObject> {
        if (!journal.isFile) return emptyList()
        return journal.readLines().filter { it.isNotBlank() }.map { JSONObject(it) }
    }

    private fun scrollTo(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    // ── 页面呈现（真实控制器状态）────────────────────────────────────────

    @Test fun pageShowsPinSectionWithHonestEligibilityOnNonRootEmulator() {
        compose.onNodeWithTag(BackendPanelTags.pinSummary(PROBE)).assertTextEquals("$PROBE_TITLE：已钉选 root-su（跟随全局默认）")
        compose.onNodeWithTag(BackendPanelTags.pinSummary(DAEMON)).assertTextEquals("$DAEMON_TITLE：已钉选 root-su（跟随全局默认）")
        // 全部已注册通道逐条列出；非 root 模拟器上每个通道如实「当前不可用」（零容忍出现「当前可用」）
        val options = center.state.value.pins.single { it.operationId == PROBE }.options
        assertTrue("钉选分区须列出已注册通道", options.isNotEmpty())
        options.forEach { o ->
            compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, o.backendId)).assertTextContains("当前不可用：", substring = true)
        }
        compose.onNodeWithTag(BackendPanelTags.pinReset(PROBE)).assertDoesNotExist()
        assertEquals("界面钉选行与控制器状态一致（默认 Pin(root-su)）", "已钉选 root-su", center.state.value.pins.single { it.operationId == PROBE }.effectiveChoiceText)
    }

    // ── 用户操作 ↔ 持久化 ↔ 界面一致性（真实宿主接线）────────────────────

    @Test fun pinningOnThePagePersistsThroughTheRealControllerAndRestores() {
        scrollTo(BackendPanelTags.pinOption(DAEMON, ROOT))
        compose.onNodeWithTag(BackendPanelTags.pinOption(DAEMON, ROOT)).assertIsEnabled().performClick()
        awaitTextIn(BackendPanelTags.pinSummary(DAEMON)) { "已钉选 root-su" in it && "本操作单独设置" in it }
        assertEquals("偏好文件落盘（Pinned 编码）", "pin:root-su", prefs.getString("op:$DAEMON", null))
        assertTrue(center.state.value.pins.single { it.operationId == DAEMON }.operationOverride)
        assertEquals("控制器解析与界面一致", "已钉选 root-su", center.state.value.pins.single { it.operationId == DAEMON }.effectiveChoiceText)

        scrollTo(BackendPanelTags.pinReset(DAEMON))
        compose.onNodeWithTag(BackendPanelTags.pinReset(DAEMON)).assertIsEnabled().performClick()
        awaitTextIn(BackendPanelTags.pinSummary(DAEMON)) { "跟随全局默认" in it }
        assertFalse("恢复默认后按操作键被清除", prefs.contains("op:$DAEMON"))
        assertFalse(center.state.value.pins.single { it.operationId == DAEMON }.operationOverride)
        assertEquals("已恢复默认（$DAEMON_TITLE）", hint)
    }

    // ── 损坏 → 拒绝执行 → 真实恢复 ────────────────────────────────────────

    @Test fun corruptedPinRecordIsShownRefusesDispatchAndIsRecoveredOnThePage() {
        prefs.edit().putString("op:$PROBE", "garbage").commit() // 模拟偏好文件被外部改动
        center.refreshOverviews()
        awaitTextIn(BackendPanelTags.pinSummary(PROBE)) { "钉选记录损坏" in it }

        val journalBefore = journalLines().size
        val dispatchBefore = center.state.value.lastDispatch?.endedAtEpochMs
        center.runIdentityProbe()
        awaitHint { it.startsWith("钉选记录损坏") && "未执行" in it }
        assertTrue("提示须指出损坏的键：$hint", hint.contains("op:$PROBE"))
        assertEquals("拒绝执行：不落任何审计行（未发出执行请求）", journalBefore, journalLines().size)
        assertEquals("拒绝执行：不产生新的调度轨迹", dispatchBefore, center.state.value.lastDispatch?.endedAtEpochMs)
        assertNull("拒绝执行：不得进入用户确认", center.state.value.pending)

        scrollTo(BackendPanelTags.pinReset(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinReset(PROBE)).assertIsEnabled().performClick()
        awaitTextIn(BackendPanelTags.pinSummary(PROBE)) { "已钉选 root-su" in it && "跟随全局默认" in it }
        assertFalse("损坏记录被真实清除", prefs.contains("op:$PROBE"))
        assertEquals("已恢复默认（$PROBE_TITLE）", hint)
        assertEquals("恢复后无残留损坏", null, prefs.all["global"])
    }

    @Test fun corruptedGlobalDefaultIsShownOnEveryRowRefusesDispatchAndIsRecoveredByRestoreDefault() {
        prefs.edit().putString("global", "garbage").commit()
        center.refreshOverviews()
        awaitTextIn(BackendPanelTags.pinSummary(PROBE)) { "钉选记录损坏" in it }
        awaitTextIn(BackendPanelTags.pinSummary(DAEMON)) { "钉选记录损坏" in it }

        val journalBefore = journalLines().size
        center.runIdentityProbe()
        awaitHint { "钉选记录损坏" in it && "global" in it && "未执行" in it }
        assertEquals("全局键损坏同样拒绝执行：不落审计行", journalBefore, journalLines().size)

        // P11-E 遗留 F-02 的回归钉：在真实页面上点「恢复默认」须把全局损坏键一并恢复
        scrollTo(BackendPanelTags.pinReset(DAEMON))
        compose.onNodeWithTag(BackendPanelTags.pinReset(DAEMON)).assertIsEnabled().performClick()
        awaitTextIn(BackendPanelTags.pinSummary(PROBE)) { "已钉选 root-su" in it && "跟随全局默认" in it }
        awaitTextIn(BackendPanelTags.pinSummary(DAEMON)) { "已钉选 root-su" in it && "跟随全局默认" in it }
        assertFalse("全局损坏键被真实清除", prefs.contains("global"))
        assertTrue(prefs.all.isEmpty())
        assertEquals("已恢复默认（$DAEMON_TITLE）", hint)
    }

    // ── 调度审计落盘（真实日志文件）───────────────────────────────────────

    @Test fun dispatchOnNonRootEmulatorWritesAnHonestOutcomeLineAndShowsItOnThePage() {
        val before = journalLines().size
        val note = ServiceRegistry.startNexus()
        assertTrue(note.isNotEmpty())
        awaitHint { it.startsWith("Root 启动未完成：") }
        val lines = awaitJournalSize(before + 1)
        val last = lines.last()
        assertEquals("只追加一条终态审计行（未进入引擎 → 无 STARTED 行）", before + 1, lines.size)
        assertEquals("outcome", last.getString("kind"))
        assertEquals(DAEMON, last.getString("operationId"))
        assertEquals("root-su", last.getString("selectedBackendId"))
        assertFalse("钉选通道不可用 → 未发出执行请求", last.getBoolean("executionRequestSent"))
        assertFalse("非 root 模拟器不得伪造成成功（outcomeKind=${last.getString("outcomeKind")}）", last.getString("outcomeKind") == "Success")
        assertFalse("失败类型如实记录", last.isNull("failureKind"))
        assertEquals(0, last.getInt("fallbackCount"))

        scrollTo(BackendPanelTags.DISPATCH_HEADLINE)
        compose.onNodeWithTag(BackendPanelTags.DISPATCH_HEADLINE).assertTextContains("$DAEMON_TITLE：本次未完成——", substring = true)
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(0)).assertTextEquals("· 执行请求：未发出")
        compose.onNodeWithTag(BackendPanelTags.SECTION_HISTORY, useUnmergedTree = true).assertExists()
    }

    // ── 辅助 ─────────────────────────────────────────────────────────────

    /** 等待带资源 ID 的节点文本满足条件（显式超时；断言失败在条件内转为「未就绪」重试）。 */
    private fun awaitTextIn(tag: String, timeoutMillis: Long = AWAIT_TIMEOUT_MILLIS, condition: (String) -> Boolean) {
        var seen = "<节点不存在>"
        compose.waitUntil(timeoutMillis) {
            try {
                val node = compose.onNodeWithTag(tag, useUnmergedTree = true)
                seen = node.fetchSemanticsNode().text()
                condition(seen)
            } catch (e: AssertionError) {
                false
            }
        }
    }

    private fun SemanticsNode.text(): String = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()

    private fun awaitText(text: String, timeoutMillis: Long = LAUNCH_TIMEOUT_MILLIS) {
        compose.waitUntil(timeoutMillis) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitMainShell() {
        compose.waitUntil(timeoutMillis = LAUNCH_TIMEOUT_MILLIS) {
            compose.onAllNodesWithText(NEXUS_ENGINE_CARD_TITLE).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Shizuku ·", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** 等待控制器提示满足条件（状态流轮询，带显式超时）。 */
    private fun awaitHint(timeoutMillis: Long = AWAIT_TIMEOUT_MILLIS, condition: (String) -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (hint.isNotEmpty() && condition(hint)) return
            Thread.sleep(100)
        }
        throw AssertionError("控制器提示在 ${timeoutMillis}ms 内未满足（当前：$hint）")
    }

    /** 等待审计日志至少有 [size] 行（终态审计在调度协程内落盘，略晚于界面状态）。 */
    private fun awaitJournalSize(size: Int, timeoutMillis: Long = AWAIT_TIMEOUT_MILLIS): List<JSONObject> {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            val lines = journalLines()
            if (lines.size >= size) return lines
            Thread.sleep(100)
        }
        throw AssertionError("审计日志在 ${timeoutMillis}ms 内未达到 $size 行（当前 ${journalLines().size} 行）")
    }

    private companion object {
        const val PROBE = "identity-probe"
        const val DAEMON = "nexus-daemon-start"
        const val PROBE_TITLE = "Root 身份验证（只读）"
        const val DAEMON_TITLE = "归墟 daemon Root 启动"
        const val ROOT = "root-su"
        const val NEXUS_ENGINE_CARD_TITLE = "归墟引擎"
        const val NEXUS_SUBTITLE = "全 App 唯一取权入口 · 第 7 Provider"
        const val OPEN_NEXUS_BUTTON = "进入控制台"
        const val LAUNCH_TIMEOUT_MILLIS = 60_000L
        const val AWAIT_TIMEOUT_MILLIS = 30_000L
    }
}
