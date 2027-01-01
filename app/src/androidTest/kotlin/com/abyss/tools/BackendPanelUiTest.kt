package com.abyss.tools

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abyss.tools.feature.shizukukit.BackendPanel
import com.abyss.tools.feature.shizukukit.BackendOverviewInfo
import com.abyss.tools.feature.shizukukit.BackendPanelState
import com.abyss.tools.feature.shizukukit.BackendPanelTags
import com.abyss.tools.feature.shizukukit.DispatchTraceInfo
import com.abyss.tools.feature.shizukukit.FallbackInfo
import com.abyss.tools.feature.shizukukit.OperationPinInfo
import com.abyss.tools.feature.shizukukit.PendingConfirmation
import com.abyss.tools.feature.shizukukit.PinAction
import com.abyss.tools.feature.shizukukit.PinOptionInfo
import com.abyss.tools.feature.shizukukit.ResearchBackendInfo
import com.abyss.tools.feature.shizukukit.RootBackendInfo
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P11-F · F-03 · 权限中心「通道钉选 / 调度结果 / 近期调度记录」分区的 UI 自动化测试（真实 Compose 渲染 + 真实交互）。
 *
 * 口径：**模拟器 / 设备上的真实 Compose 语义树**——按稳定资源 ID（[BackendPanelTags]，不依赖展示文案）定位，
 * 断言界面状态与交互结果：点击通道 / 改为自动 / 恢复默认 → 宿主回调收到正确的 [PinAction]；宿主状态变化 →
 * 界面如实重排（「恢复默认」只在有单独钉选时出现）；结果卡如实呈现自动回退 / 是否发出 / 可否重试 / 审计落账 /
 * 其它通道淘汰原因 / 失败类型；Partial 与 UnknownState 的呈现；近期调度记录；确认对话框。
 *
 * 被测对象是 `feature:shizukukit` 的 [BackendPanel]（宿主传入值类型 state——I-12）。**本文件不是端到端**：
 * state 由测试构造；经真实控制器 + 真实 SharedPreferences + 真实审计日志的端到端链路见
 * `PrivilegeCenterEmulatorTest`。模拟器通过 ≠ 真机通过（真机 UNTESTED）。
 *
 * 宿主方式：拉起真实 `MainActivity` 后**替换其内容**（`ComponentActivity.setContent` 复用既有 ComposeView）。
 * 不引 `ui-test-manifest`、不新增测试专用 Activity——debug APK 的清单与依赖零变化（N-ENG-002 的决策）；
 * 也不用 `composeTestRule.setContent`：Activity 自己已设过内容，规则层会抛「has already set content」。
 * 规则用 [createEmptyComposeRule]（不绑定根节点，驱动进程内的既有 Compose 根）。
 */
@RunWith(AndroidJUnit4::class)
class BackendPanelUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>

    /** 宿主侧：值类型 state（随交互更新 → 重组）与回调记录（点击回调在 UI 线程，读取在测试线程）。 */
    private class Host(initial: BackendPanelState) {
        var state by mutableStateOf(initial)
        val pinActions = CopyOnWriteArrayList<PinAction>()
        val confirmations = CopyOnWriteArrayList<Boolean>()
        val probeRequests = AtomicInteger()
    }

    @Before
    fun launchHostActivity() {
        // 首启完成标记置真：宿主 Activity 直接进主界面（内容随后被替换）；收尾在 @After 交回 AppLaunchSmokeTest 的 @Before 处理
        ServiceRegistry.settings.onboardingCompleted = true
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tearDown() {
        if (::scenario.isInitialized) scenario.close()
        ServiceRegistry.settings.onboardingCompleted = false
    }

    private fun show(state: BackendPanelState): Host = Host(state).also { host ->
        scenario.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    // 与生产页面同款：被测分区位于纵向滚动容器内（performScrollTo 需要可滚动的祖先）
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        BackendPanel(
                            state = host.state,
                            onRunIdentityProbe = { host.probeRequests.incrementAndGet() },
                            onAnswerConfirmation = { host.confirmations += it },
                            onPinAction = { host.pinActions += it },
                        )
                    }
                }
            }
        }
        scrollTo(BackendPanelTags.SECTION_PINS)
    }

    private fun scrollTo(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    /** 节点可见文本（合并语义树的 Text 属性——状态徽章等复合节点用它取文字）。 */
    private fun SemanticsNode.text(): String = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()

    // ── 通道钉选分区 ─────────────────────────────────────────────────────

    @Test fun pinSectionShowsEffectiveChoiceAndHonestEligibility() {
        val host = show(panel(pins = pins(override = false)))

        scrollTo(BackendPanelTags.pinSummary(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinSummary(PROBE)).assertTextEquals("$PROBE_TITLE：已钉选 root-su（跟随全局默认）")
        compose.onNodeWithTag(BackendPanelTags.pinSummary(DAEMON)).assertTextEquals("$DAEMON_TITLE：已钉选 root-su（跟随全局默认）")
        // 全部已注册通道逐条列出；不合格的如实给出首个失败轴人话，不隐藏
        compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, ROOT)).assertTextEquals("Root（su） · 当前不可用：通道已断开")
        compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, RESEARCH)).assertTextEquals("Ghost Lock（研究） · 当前不可用：白名单轴：该后端不支持本操作")
        assertTrue("未被点击时宿主不得收到任何动作", host.pinActions.isEmpty())
    }

    @Test fun clickingAChannelEmitsPinBackendForThatOperationAndBackend() {
        val host = show(panel())

        // 钉选选项在横向滚动行里：先按摘要行、再按其下方的「改为自动选择」行把分区滚进视口（最小位移），再在行内滚到该选项
        scrollTo(BackendPanelTags.pinSummary(PROBE))
        scrollTo(BackendPanelTags.pinAuto(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, RESEARCH), useUnmergedTree = true).performScrollTo()
        compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, RESEARCH)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(listOf(PinAction.PinBackend(PROBE, RESEARCH)), host.pinActions.toList())
        assertTrue("点击 A 操作的通道不得串到 B 操作", host.pinActions.none { it is PinAction.PinBackend && it.operationId == DAEMON })
    }

    @Test fun autoButtonEmitsUseAutoForItsOperation() {
        val host = show(panel())
        scrollTo(BackendPanelTags.pinAuto(DAEMON))
        compose.onNodeWithTag(BackendPanelTags.pinAuto(DAEMON)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(listOf(PinAction.UseAuto(DAEMON)), host.pinActions.toList())
    }

    @Test fun resetButtonAppearsOnlyForAnOperationWithItsOwnPinAndEmitsResetToDefault() {
        // 无单独钉选：按钮不出现（没有可恢复的东西——「恢复默认」不得出现）
        var host = show(panel(pins = pins(override = false)))
        compose.onNodeWithTag(BackendPanelTags.pinReset(PROBE)).assertDoesNotExist()

        // 有单独钉选：按钮出现，点击发出 ResetToDefault
        host = show(panel(pins = pins(override = true)))
        scrollTo(BackendPanelTags.pinReset(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinReset(PROBE)).assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf(PinAction.ResetToDefault(PROBE)), host.pinActions.toList())

        // 宿主状态随之更新（控制器清除了单独钉选）→ 界面重排：按钮消失、摘要改为跟随全局默认
        host.state = panel(pins = pins(override = false))
        compose.waitForIdle()
        compose.onNodeWithTag(BackendPanelTags.pinReset(PROBE)).assertDoesNotExist()
        scrollTo(BackendPanelTags.pinAuto(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinSummary(PROBE)).assertTextEquals("$PROBE_TITLE：已钉选 root-su（跟随全局默认）")
    }

    // ── P11-F 后续 · F-POST-04：后端总览多后端行 / Track B 研究分区 / 审计存储提示 ──

    @Test fun overviewSectionRendersEveryRegisteredBackendRowWithTrackLabelAndStatus() {
        show(panel())
        scrollTo(BackendPanelTags.SECTION_OVERVIEW)
        // 七个已注册后端逐行渲染（注册序），行文本 = 显示名（轨道），状态徽章逐后端
        overviews().forEach { o ->
            compose.onNodeWithTag(BackendPanelTags.overviewRow(o.backendId), useUnmergedTree = true).performScrollTo()
            compose.onNodeWithTag(BackendPanelTags.overviewRow(o.backendId)).assertTextEquals("${o.displayName}（${o.trackLabel}）")
            compose.onNodeWithTag(BackendPanelTags.overviewStatus(o.backendId)).assertExists()
        }
        // 研究轨道与生产能力轨道在总览内以轨道标签明确区分（不冒充、不合并）
        compose.onNodeWithTag(BackendPanelTags.overviewRow(ROOT)).assertTextEquals("既有 Root 接入（ROOT_SU）（既有 Root 接入）")
        compose.onNodeWithTag(BackendPanelTags.overviewRow(RESEARCH)).assertTextEquals("GhostLock 路线（研究登记）（临时提权研究（登记））")
        // 五层事实逐行可见（S1~S4 通道 / 身份事实 + S5 操作事实 + 不可用原因）
        compose.onNodeWithText("S1 通道存在：否（未找到 su）", substring = true).assertExists()
        compose.onNodeWithText("identity-probe：档案轴：无该后端作用域档案", substring = true).assertExists()
        compose.onNodeWithText("· 不可用原因：su 通道未连接", substring = true).assertExists()
    }

    @Test fun noChannelWithoutRealExecutionClaimsAvailabilityInOverview() {
        show(panel())
        scrollTo(BackendPanelTags.SECTION_OVERVIEW)
        // 零执行能力不得显示为可用：非 root 环境下七行全部如实「不可用 / 仅登记」
        overviews().forEach { o ->
            val text = compose.onNodeWithTag(BackendPanelTags.overviewStatus(o.backendId)).fetchSemanticsNode().text()
            assertTrue("通道 ${o.backendId} 不得宣称可用（实际：'$text'）", !text.contains("可用") || text.contains("不可用"))
        }
    }

    @Test fun trackBResearchSectionListsRegisteredRoutesAsReadOnlyWithoutExecutionClaims() {
        show(panel())
        scrollTo(BackendPanelTags.SECTION_RESEARCH)
        // 夹具为单研究行（生产为四行注册序渲染——渲染逻辑对行数不敏感）
        compose.onNodeWithTag(BackendPanelTags.researchRow(0)).assertTextEquals("Ghost Lock")
        compose.onNodeWithText("THEORETICAL").assertExists()
        // 只读边界声明可见：四关准入未过——不可执行、不可集成
        compose.onNodeWithText("四关准入（公开来源/许可证/安全审查/真机验证）全部未过——不可执行、不可集成。").assertExists()
        // 研究登记行不得出现「可用」宣称（登记态 ≠ 可执行）
        val rowText = compose.onNodeWithTag(BackendPanelTags.researchRow(0)).fetchSemanticsNode().text()
        assertFalse("研究行不得宣称可用：'$rowText'", rowText.contains("可用"))
    }

    @Test fun auditStorageFailureIsPresentedOnlyWhenRotationIsUnhealthy() {
        // 健康（null）：无提示行
        show(panel(auditStorageNote = null))
        scrollTo(BackendPanelTags.SECTION_OVERVIEW)
        compose.onNodeWithTag(BackendPanelTags.AUDIT_STORAGE_NOTE).assertDoesNotExist()

        // 轮转失败：如实呈现（行不丢、不删数据、自动重试）
        show(panel(auditStorageNote = "审计存储异常：日志轮转失败（审计目录不可写（写入仍成功，重命名被拒））——审计行仍在追加、历史记录未删除；恢复后自动重试轮转"))
        scrollTo(BackendPanelTags.AUDIT_STORAGE_NOTE)
        compose.onNodeWithTag(BackendPanelTags.AUDIT_STORAGE_NOTE)
            .assertTextContains("审计存储异常：日志轮转失败", substring = true)
        compose.onNodeWithTag(BackendPanelTags.AUDIT_STORAGE_NOTE).assertTextContains("历史记录未删除", substring = true)
    }

    // ── 调度结果卡 ───────────────────────────────────────────────────────

    @Test fun dispatchCardShowsFallbackRequestStateRetryAuditAndRejectedCandidates() {
        show(
            panel(
                lastDispatch = trace(
                    outcome = "ExecutionStateUnknown", sideEffects = "UNKNOWN", failureKind = "UNKNOWN_STATE", auditDurable = false,
                    human = "执行超时且结果未知（已发出执行请求）——请手动核验设备状态",
                ),
            ),
        )
        scrollTo(BackendPanelTags.DISPATCH_HEADLINE)
        compose.onNodeWithTag(BackendPanelTags.DISPATCH_HEADLINE).assertTextEquals("$PROBE_TITLE：本次未完成——执行状态未知")
        compose.onNodeWithTag(BackendPanelTags.dispatchFallback(0)).assertTextEquals("自动回退：由 shizuku-shell 切换到 root-su（通道不可用）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(0)).assertTextEquals("· 执行请求：已发出")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(1)).assertTextEquals("· 副作用：未知（执行请求已发出但结果未取得）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(2)).assertTextEquals("· 可重试：否（请按提示手动核验后再操作）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(3)).assertTextEquals("· 审计：本次终态审计未落账（结果已如实返回，记录缺失）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(4)).assertTextEquals("· 选择理由：自动选择：shizuku-shell 贴合度最高")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(5)).assertTextEquals("· 其它通道 research-ghostlock 不可用：白名单轴：该后端不支持本操作")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(6)).assertTextEquals("· 失败类型：结果未知")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(7)).assertTextEquals("· 说明：执行超时且结果未知（已发出执行请求）——请手动核验设备状态")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(8)).assertDoesNotExist()
    }

    @Test fun successfulDispatchNamesTheExecutingChannelAndItsAutomaticFallback() {
        show(panel(lastDispatch = trace()))
        scrollTo(BackendPanelTags.DISPATCH_HEADLINE)
        compose.onNodeWithTag(BackendPanelTags.DISPATCH_HEADLINE).assertTextEquals("$PROBE_TITLE：本次由 root-su 通道执行")
        compose.onNodeWithTag(BackendPanelTags.dispatchFallback(0)).assertTextEquals("自动回退：由 shizuku-shell 切换到 root-su（通道不可用）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(0)).assertTextEquals("· 执行请求：已发出")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(1)).assertTextEquals("· 副作用：无")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(2)).assertTextEquals("· 可重试：否（请按提示手动核验后再操作）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(3)).assertTextEquals("· 选择理由：自动选择：shizuku-shell 贴合度最高")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(4)).assertTextEquals("· 其它通道 research-ghostlock 不可用：白名单轴：该后端不支持本操作")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(5)).assertDoesNotExist() // 说明行：humanDetail 为「成功」时不显示
    }

    @Test fun partialExecutionIsPresentedHonestly() {
        val partial = trace(outcome = "PartialExecution", sideEffects = "POSSIBLE", failureKind = "PARTIAL", human = "部分步骤未生效——请手动核验设备状态")
            .copy(selectionReason = null, rejectedCandidates = emptyList(), fallbacks = emptyList())
        show(panel(lastDispatch = partial))
        scrollTo(BackendPanelTags.DISPATCH_HEADLINE)
        compose.onNodeWithTag(BackendPanelTags.DISPATCH_HEADLINE).assertTextEquals("$PROBE_TITLE：本次未完成——部分执行")
        compose.onNodeWithTag(BackendPanelTags.dispatchFallback(0)).assertDoesNotExist()
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(0)).assertTextEquals("· 执行请求：已发出")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(1)).assertTextEquals("· 副作用：可能产生")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(2)).assertTextEquals("· 可重试：否（请按提示手动核验后再操作）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(3)).assertTextEquals("· 失败类型：部分执行")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(4)).assertTextEquals("· 说明：部分步骤未生效——请手动核验设备状态")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(5)).assertDoesNotExist()
    }

    @Test fun notSentResultStatesItAndIsRetryableWhenTheSchedulerAllows() {
        val refused = trace(outcome = "AuditUnavailable", sent = false, sideEffects = "NONE", retry = true, human = "审计不可写（AuditWriteException）——已拒绝执行，未发出执行请求；存储恢复后可重试")
            .copy(selectionReason = null, rejectedCandidates = emptyList(), fallbacks = emptyList())
        show(panel(lastDispatch = refused))
        scrollTo(BackendPanelTags.DISPATCH_HEADLINE)
        compose.onNodeWithTag(BackendPanelTags.DISPATCH_HEADLINE).assertTextEquals("$PROBE_TITLE：本次未完成——审计不可写（已拒绝执行）")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(0)).assertTextEquals("· 执行请求：未发出")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(1)).assertTextEquals("· 副作用：无")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(2)).assertTextEquals("· 可重试：是")
        compose.onNodeWithTag(BackendPanelTags.dispatchDetail(3)).assertTextEquals("· 说明：审计不可写（AuditWriteException）——已拒绝执行，未发出执行请求；存储恢复后可重试")
    }

    @Test fun emptyDispatchStateIsStatedAndNoHistorySectionIsShown() {
        show(panel(lastDispatch = null, history = emptyList()))
        scrollTo(BackendPanelTags.SECTION_DISPATCH)
        compose.onNodeWithTag(BackendPanelTags.DISPATCH_EMPTY).assertTextEquals("（尚未经调度器执行过操作）")
        compose.onNodeWithTag(BackendPanelTags.SECTION_HISTORY).assertDoesNotExist()
        compose.onNodeWithTag(BackendPanelTags.DISPATCH_HEADLINE).assertDoesNotExist()
    }

    @Test fun historyListsRecentDispatchesNewestFirstWithOutcomeLabels() {
        // 历史行首是宿主按设备时区格式化的时间：只钉「操作 · 类别 · 通道」这一稳定中段（子串断言，不猜时区）
        show(panel(lastDispatch = null, history = listOf(trace(outcome = "ExecutionStateUnknown"), trace(outcome = "PartialExecution"), trace())))
        scrollTo(BackendPanelTags.SECTION_HISTORY)
        compose.onNodeWithTag(BackendPanelTags.dispatchHistory(0)).assertTextContains("$PROBE_TITLE · 执行状态未知 · root-su", substring = true)
        compose.onNodeWithTag(BackendPanelTags.dispatchHistory(1)).assertTextContains("$PROBE_TITLE · 部分执行 · root-su", substring = true)
        compose.onNodeWithTag(BackendPanelTags.dispatchHistory(2)).assertTextContains("$PROBE_TITLE · 成功 · root-su", substring = true)
        compose.onNodeWithTag(BackendPanelTags.dispatchHistory(3)).assertDoesNotExist()
    }

    // ── 执行入口与确认对话框（分区的其余交互面）────────────────────────────

    @Test fun identityProbeButtonIsEnabledOnlyWhenRootIsAvailable() {
        val host = show(panel(rootAvailable = true))
        compose.onNodeWithText("验证 Root 身份（只读）").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(1, host.probeRequests.get())

        // root 不可用（模拟器 / 无 su）：入口禁用——不发执行请求
        host.state = panel(rootAvailable = false)
        compose.waitForIdle()
        compose.onNodeWithText("验证 Root 身份（只读）").assertIsNotEnabled()
        assertEquals("禁用态不得再触发执行请求", 1, host.probeRequests.get())
    }

    @Test fun pendingConfirmationDialogForwardsBothAnswers() {
        // 真实接线口径：对话框因宿主 state.pending 而出现、因宿主清掉 pending 而消失（分区自己不代答）
        val pending = PendingConfirmation(operationTitle = "Root 身份验证（只读）", riskNote = "只读命令", backendName = "root-su")
        var host = show(panel(pending = pending))
        compose.waitUntil(5_000) { compose.onAllNodesWithText("确认执行").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("确认执行").performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), host.confirmations.toList())
        host.state = panel(pending = null)
        compose.waitForIdle()
        compose.onNodeWithText("确认执行").assertDoesNotExist()

        host.state = panel(pending = pending)
        compose.waitForIdle()
        compose.onNodeWithText("取消").performClick()
        compose.waitForIdle()
        assertEquals(listOf(true, false), host.confirmations.toList())
    }

    // ── 夹具 ─────────────────────────────────────────────────────────────

    private companion object {
        const val PROBE = "identity-probe"
        const val DAEMON = "nexus-daemon-start"
        const val PROBE_TITLE = "Root 身份验证（只读）"
        const val DAEMON_TITLE = "归墟 daemon Root 启动"
        const val ROOT = "root-su"
        const val RESEARCH = "research-ghostlock"

        /**
         * 后端总览**渲染夹具**：七个后端行的生产同形子集（显示名逐字取自各后端 METADATA；
         * 生产装配实际注册 10 个后端——研究轨四件在前、其余顺序同此；夹具取单研究行 + 六生产后端，
         * 文案为生产同形非逐字快照，用于「总览分区渲染逻辑」的结构断言，不代表生产完整形态）。
         */
        fun overviews() = listOf(
            BackendOverviewInfo(
                backendId = ROOT, displayName = "既有 Root 接入（ROOT_SU）", trackLabel = "既有 Root 接入", statusText = "不可用",
                layerLines = listOf(
                    "S1 通道存在：否（未找到 su）",
                    "S2 通道就绪：否（su 通道未连接）",
                    "S3 通道已授权：不适用 / 不可判定（su 授权在执行时经管理器弹窗完成（无独立授权态可查））",
                    "S4 执行已断言：否（尚未执行）",
                ),
                s5Lines = listOf("identity-probe：档案轴：无该后端作用域档案（NO_PROFILE——fail-closed）"),
                unavailableReason = "su 通道未连接", honestyNote = "identity-probe 经现役引擎路径执行（P11-B 零回归）",
            ),
            BackendOverviewInfo(
                backendId = "shizuku-shell", displayName = "Shell 通道（Shizuku 家族）", trackLabel = "Shell 通道", statusText = "仅登记",
                layerLines = listOf("S1 通道存在：否（未安装 Shizuku）", "S2 通道就绪：否（binder 未连接）", "S3 通道已授权：不可判定（无授权态可查）", "S4 执行已断言：否（尚未执行）"),
                s5Lines = emptyList(), unavailableReason = "视图登记——真实执行面未接线", honestyNote = "登记视图（零可执行）",
            ),
            BackendOverviewInfo(
                backendId = "dhizuku", displayName = "Dhizuku（Device Owner 委托）", trackLabel = "策略委托", statusText = "仅登记",
                layerLines = listOf("S1 通道存在：否", "S2 通道就绪：否", "S3 通道已授权：否（未委托）", "S4 执行已断言：否（尚未执行）"),
                s5Lines = emptyList(), unavailableReason = "视图登记——真实执行面未接线", honestyNote = "登记视图（零可执行）",
            ),
            BackendOverviewInfo(
                backendId = "device-admin", displayName = "设备管理员（本 App）", trackLabel = "策略委托", statusText = "仅登记",
                layerLines = listOf("S1 通道存在：否", "S2 通道就绪：否", "S3 通道已授权：否", "S4 执行已断言：否（尚未执行）"),
                s5Lines = emptyList(), unavailableReason = "视图登记——真实执行面未接线", honestyNote = "登记视图（零可执行）",
            ),
            BackendOverviewInfo(
                backendId = "nexus-daemon", displayName = "归墟 daemon（登记视图）", trackLabel = "Shell 通道", statusText = "仅登记",
                layerLines = listOf("S1 通道存在：是", "S2 通道就绪：否（未激活）", "S3 通道已授权：否", "S4 执行已断言：否（尚未执行）"),
                s5Lines = emptyList(), unavailableReason = "登记 / 未激活", honestyNote = "登记视图（零可执行）",
            ),
            BackendOverviewInfo(
                backendId = "adb-wireless-local", displayName = "ADB 无线调试（本地 · 已实现待真机验证）", trackLabel = "Shell 通道", statusText = "已实现（真机未验证）",
                layerLines = listOf("S1 通道存在：是（PR #391 真实实现）", "S2 通道就绪：否（未配对/未连接）", "S3 通道已授权：否", "S4 执行已断言：否（尚未执行）"),
                s5Lines = emptyList(), unavailableReason = "真机未验证（M7 合并后核查在案——准入 CONDITIONAL）", honestyNote = "通道后端（零可执行——工具命令经归墟常驻服务）",
            ),
            BackendOverviewInfo(
                backendId = RESEARCH, displayName = "GhostLock 路线（研究登记）", trackLabel = "临时提权研究（登记）", statusText = "仅登记",
                layerLines = listOf("S1 通道存在：否", "S2 通道就绪：否", "S3 通道已授权：否", "S4 执行已断言：否（尚未执行）"),
                s5Lines = emptyList(), unavailableReason = "研究登记——四关准入未过", honestyNote = "研究轨道只读登记（不可执行、不可集成）",
            ),
        )

        /** 两行钉选：identity-probe（可带单独钉选）/ nexus-daemon-start（跟随全局默认）。 */
        fun pins(override: Boolean) = listOf(
            OperationPinInfo(
                operationId = PROBE, operationTitle = PROBE_TITLE,
                effectiveChoiceText = if (override) "已钉选 research-ghostlock" else "已钉选 root-su", operationOverride = override,
                options = listOf(
                    PinOptionInfo(ROOT, "Root（su）", eligible = false, rejectionReason = "通道已断开"),
                    PinOptionInfo(RESEARCH, "Ghost Lock（研究）", eligible = false, rejectionReason = "白名单轴：该后端不支持本操作"),
                ),
            ),
            OperationPinInfo(
                operationId = DAEMON, operationTitle = DAEMON_TITLE, effectiveChoiceText = "已钉选 root-su", operationOverride = false,
                options = listOf(PinOptionInfo(ROOT, "Root（su）", eligible = false, rejectionReason = "通道已断开")),
            ),
        )

        fun panel(
            pins: List<OperationPinInfo> = pins(override = true),
            lastDispatch: DispatchTraceInfo? = trace(),
            history: List<DispatchTraceInfo> = listOf(trace()),
            rootAvailable: Boolean = false,
            pending: PendingConfirmation? = null,
            overviewRows: List<BackendOverviewInfo> = overviews(),
            auditStorageNote: String? = null,
        ) = BackendPanelState(
            rootBackend = RootBackendInfo(
                suSummary = if (rootAvailable) "/system/xbin/su" else "未找到 su",
                families = emptyList(),
                statusText = if (rootAvailable) "可用" else "不可用",
                available = rootAvailable,
            ),
            researchBackends = listOf(ResearchBackendInfo("Ghost Lock", "THEORETICAL")),
            enginePhase = "INSPECTING",
            lastElevation = null,
            identityHint = null,
            sessions = emptyList(),
            pendingConfirmation = pending,
            pins = pins,
            lastDispatch = lastDispatch,
            dispatchHistory = history,
            overviews = overviewRows,
            auditStorageNote = auditStorageNote,
        )

        fun trace(
            outcome: String = "Success",
            sent: Boolean = true,
            sideEffects: String = "NONE",
            retry: Boolean = false,
            auditDurable: Boolean = true,
            failureKind: String? = null,
            human: String = "成功",
        ) = DispatchTraceInfo(
            operationId = PROBE, operationTitle = PROBE_TITLE, outcome = outcome, selectedBackendId = ROOT,
            selectionReason = "自动选择：shizuku-shell 贴合度最高",
            rejectedCandidates = listOf(RESEARCH to "白名单轴：该后端不支持本操作"),
            fallbacks = listOf(FallbackInfo(fromBackendId = "shizuku-shell", toBackendId = ROOT, cause = "UNAVAILABLE", decision = "SwitchBackend")),
            executionRequestSent = sent, sideEffects = sideEffects, retryAllowed = retry, failureKind = failureKind,
            humanDetail = human, auditDurable = auditDurable, endedAtEpochMs = 1_767_229_200_000L,
        )
    }
}
