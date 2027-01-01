package com.abyss.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abyss.tools.feature.shizukukit.BackendPanel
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P11-F · F-03 · 权限中心「通道钉选 / 调度结果 / 近期调度记录」分区的 UI 自动化测试（真实 Compose 渲染 + 真实交互）。
 *
 * 口径：**模拟器 / 设备上的真实 Compose 语义树**——按稳定资源 ID（[BackendPanelTags]，不依赖展示文案）定位，
 * 断言界面状态与交互结果：点击通道 / 改为自动 / 恢复默认 → 宿主回调收到正确的 [PinAction]；宿主状态变化 →
 * 界面如实重排（「恢复默认」只在有单独钉选时出现）；结果卡如实呈现自动回退 / 是否发出 / 可否重试 / 审计落账 /
 * 其它通道淘汰原因；Partial 与 UnknownState 的呈现；近期调度记录；确认对话框。
 *
 * 被测对象是 `feature:shizukukit` 的 [BackendPanel]（宿主传入值类型 state——I-12）。**本文件不是端到端**：
 * state 由测试构造；经真实控制器 + 真实 SharedPreferences + 真实审计日志的端到端链路见
 * `PrivilegeCenterEmulatorTest`。模拟器通过 ≠ 真机通过（真机 UNTESTED）。
 */
@RunWith(AndroidJUnit4::class)
class BackendPanelUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    /** 宿主侧：值类型 state（随交互更新 → 重组）与回调记录（点击回调在 UI 线程，读取在测试线程）。 */
    private class Host(initial: BackendPanelState) {
        var state by mutableStateOf(initial)
        val pinActions = CopyOnWriteArrayList<PinAction>()
        val confirmations = CopyOnWriteArrayList<Boolean>()
        val probeRequests = AtomicInteger()
    }

    private fun show(state: BackendPanelState): Host = Host(state).also { host ->
        compose.setContent {
            MaterialTheme {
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
        scrollTo(BackendPanelTags.SECTION_PINS)
    }

    private fun scrollTo(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()

    @After
    fun tearDown() {
        // 本类不依赖首启完成标记（直接设置被测内容）；不替其它用例做决定——交回 AppLaunchSmokeTest 的 @Before 处理
        ServiceRegistry.settings.onboardingCompleted = false
    }

    // ── 通道钉选分区 ─────────────────────────────────────────────────────

    @Test fun pinSectionShowsEffectiveChoiceAndHonestEligibility() {
        val host = show(panel(pins = pins(override = false)))

        scrollTo(BackendPanelTags.pinSummary(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinSummary(PROBE)).assertTextEquals("$PROBE_TITLE：已钉选 root-su（跟随全局默认）")
        compose.onNodeWithTag(BackendPanelTags.pinSummary(DAEMON)).assertTextEquals("$DAEMON_TITLE：已钉选 root-su（跟随全局默认）")
        // 全部已注册通道逐条列出；不合格的如实给出首个失败轴人话，不隐藏
        compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, ROOT)).assertTextContains("当前不可用：通道已断开")
        compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, RESEARCH)).assertTextContains("当前不可用：白名单轴：该后端不支持本操作")
        assertTrue("未被点击时宿主不得收到任何动作", host.pinActions.isEmpty())
    }

    @Test fun clickingAChannelEmitsPinBackendForThatOperationAndBackend() {
        val host = show(panel())

        scrollTo(BackendPanelTags.pinOption(PROBE, RESEARCH))
        compose.onNodeWithTag(BackendPanelTags.pinOption(PROBE, RESEARCH)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(PinAction.PinBackend(PROBE, RESEARCH)), host.pinActions.toList())
        assertTrue("点击 A 操作的通道不得串到 B 操作", host.pinActions.none { it is PinAction.PinBackend && it.operationId == DAEMON })
    }

    @Test fun autoButtonEmitsUseAutoForItsOperation() {
        val host = show(panel())
        scrollTo(BackendPanelTags.pinAuto(DAEMON))
        compose.onNodeWithTag(BackendPanelTags.pinAuto(DAEMON)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(PinAction.UseAuto(DAEMON)), host.pinActions.toList())
    }

    @Test fun resetButtonAppearsOnlyForAnOperationWithItsOwnPinAndEmitsResetToDefault() {
        // 有单独钉选：按钮出现，点击发出 ResetToDefault
        val host = show(panel(pins = pins(override = true)))
        scrollTo(BackendPanelTags.pinReset(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinReset(PROBE)).assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf(PinAction.ResetToDefault(PROBE)), host.pinActions.toList())

        // 宿主状态随之更新（控制器清除了单独钉选）→ 界面重排：按钮消失、摘要改为跟随全局默认
        // （无单独钉选的操作没有可恢复的东西——「恢复默认」不得出现）
        host.state = panel(pins = pins(override = false))
        scrollTo(BackendPanelTags.pinAuto(PROBE))
        compose.onNodeWithTag(BackendPanelTags.pinReset(PROBE)).assertDoesNotExist()
        compose.onNodeWithTag(BackendPanelTags.pinSummary(PROBE)).assertTextEquals("$PROBE_TITLE：已钉选 root-su（跟随全局默认）")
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
        show(panel(lastDispatch = null, history = listOf(trace(outcome = "ExecutionStateUnknown"), trace(outcome = "PartialExecution"), trace())))
        scrollTo(BackendPanelTags.SECTION_HISTORY)
        compose.onNodeWithTag(BackendPanelTags.dispatchHistory(0)).assertTextContains("Root 身份验证（只读） · 执行状态未知")
        compose.onNodeWithTag(BackendPanelTags.dispatchHistory(1)).assertTextContains("· 部分执行")
        compose.onNodeWithTag(BackendPanelTags.dispatchHistory(2)).assertTextContains("· 成功 · root-su")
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
        compose.onNodeWithText("验证 Root 身份（只读）").performScrollTo().assertIsNotEnabled()
        assertEquals("禁用态不得再触发执行请求", 1, host.probeRequests.get())
    }

    @Test fun pendingConfirmationDialogForwardsBothAnswers() {
        val host = show(panel(pending = PendingConfirmation(operationTitle = "Root 身份验证（只读）", riskNote = "只读命令", backendName = "root-su")))
        compose.onNodeWithText("确认执行").performClick()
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
