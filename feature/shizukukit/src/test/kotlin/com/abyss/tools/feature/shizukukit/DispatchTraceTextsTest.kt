package com.abyss.tools.feature.shizukukit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-E · 调度结果 / 钉选状态人话装配测试（P11-0 调度与回退规则的展示纪律逐条）。
 */
class DispatchTraceTextsTest {

    private fun trace(
        outcome: String = "Success",
        backend: String? = "root-su",
        fallbacks: List<FallbackInfo> = emptyList(),
        sent: Boolean = true,
        sideEffects: String = "NONE",
        retry: Boolean = false,
        auditDurable: Boolean = true,
        rejected: List<Pair<String, String>> = emptyList(),
        human: String = "成功",
    ) = DispatchTraceInfo(
        operationId = "identity-probe", operationTitle = "Root 身份验证（只读）", outcome = outcome, selectedBackendId = backend, selectionReason = "钉选 root-su",
        rejectedCandidates = rejected, fallbacks = fallbacks, executionRequestSent = sent, sideEffects = sideEffects,
        retryAllowed = retry, failureKind = null, humanDetail = human, auditDurable = auditDurable, endedAtEpochMs = 0L,
    )

    @Test fun `success headline names the executing channel`() {
        assertEquals("Root 身份验证（只读）：本次由 root-su 通道执行", DispatchTraceTexts.headline(trace()))
    }

    @Test fun `fallback is shown explicitly and never hidden`() {
        val lines = DispatchTraceTexts.fallbackNotes(
            trace(
                fallbacks = listOf(
                    FallbackInfo(fromBackendId = "shizuku-shell", toBackendId = "root-su", cause = "UNAVAILABLE", decision = "SwitchBackend"),
                    FallbackInfo(fromBackendId = "root-su", toBackendId = null, cause = "TIMEOUT", decision = "RetrySameBackend"),
                ),
            ),
        )
        assertEquals(listOf("自动回退：由 shizuku-shell 切换到 root-su（通道不可用）", "自动回退：在 root-su 重试（超时）"), lines)
        assertTrue(DispatchTraceTexts.fallbackNotes(trace()).isEmpty())
    }

    /** P11-F · F-05：回退文案由结构化字段直译——不再解析核心层拼好的字符串。 */
    @Test fun `fallback text is built from structured fields and never rewrites backend ids`() {
        // 后端标识里恰好出现形如「（TIMEOUT）」的片段：只译失败类型枚举名，标识本身一个字不动
        val f = FallbackInfo(fromBackendId = "lab（TIMEOUT）", toBackendId = "x（UNAVAILABLE）", cause = "TIMEOUT", decision = "SwitchBackend")
        assertEquals("由 lab（TIMEOUT） 切换到 x（UNAVAILABLE）（超时）", DispatchTraceTexts.fallbackText(f))
        // 未知失败类型原样呈现，不猜测
        assertEquals("在 a 重试（SomethingNew）", DispatchTraceTexts.fallbackText(FallbackInfo("a", null, "SomethingNew", "RetrySameBackend")))
    }

    @Test fun `unknown outcome with request sent is honest and not retryable`() {
        val t = trace(outcome = "ExecutionStateUnknown", sideEffects = "UNKNOWN", sent = true, retry = false, human = "执行超时且结果未知（已发出执行请求）——请手动核验设备状态")
        assertEquals("Root 身份验证（只读）：本次未完成——执行状态未知", DispatchTraceTexts.headline(t))
        val d = DispatchTraceTexts.detailLines(t)
        assertTrue(d.contains("执行请求：已发出"))
        assertTrue(d.contains("副作用：未知（执行请求已发出但结果未取得）"))
        assertTrue(d.contains("可重试：否（请按提示手动核验后再操作）"))
        assertTrue(d.any { it.startsWith("说明：执行超时且结果未知") })
    }

    @Test fun `audit not persisted is always visible`() {
        val ok = DispatchTraceTexts.detailLines(trace(auditDurable = true))
        assertFalse(ok.any { it.contains("审计") })
        val bad = DispatchTraceTexts.detailLines(trace(auditDurable = false))
        assertTrue(bad.any { it.contains("终态审计未落账") })
    }

    @Test fun `rejected candidates and selection reason are listed verbatim`() {
        val d = DispatchTraceTexts.detailLines(trace(rejected = listOf("shizuku-shell" to "通道已断开")))
        assertTrue(d.contains("选择理由：钉选 root-su"))
        assertTrue(d.contains("其它通道 shizuku-shell 不可用：通道已断开"))
    }

    /**
     * 注意（P11-F · F-05）：下面的类别名清单是手写的——feature 模块不可见核心类型（I-12），抄一份清单与生产文案
     * 同变仍同过。以核心层 sealed 层级为唯一事实源的全量核对在 `:app` 的 `DispatchTextsCoverageTest`
     * （反射枚举核心层结果类别）。本用例只保留为若干具体文案的回归钉。
     */
    @Test fun `outcome labels cover every core result kind and pass through unknown ones`() {
        val known = listOf(
            "Success", "UserDenied", "NotAuthorized", "EligibilityInsufficient", "NotSupported", "CapabilityInsufficient",
            "CompatibilityIndeterminate", "BackendNotInitialized", "ChannelDisconnected", "TimedOut", "Cancelled", "ExecutionFailed",
            "PartialExecution", "ExecutionStateUnknown", "FallbackRejected", "Busy", "AuditUnavailable",
        )
        known.forEach { assertTrue("$it 应有中文人话", DispatchTraceTexts.outcomeLabel(it) != it) }
        assertEquals("SomethingNew", DispatchTraceTexts.outcomeLabel("SomethingNew"))
        assertEquals("审计不可写（已拒绝执行）", DispatchTraceTexts.outcomeLabel("AuditUnavailable"))
    }

    @Test fun `not sent result states it clearly`() {
        val d = DispatchTraceTexts.detailLines(trace(outcome = "AuditUnavailable", sent = false, backend = "root-su"))
        assertTrue(d.contains("执行请求：未发出"))
        assertEquals("Root 身份验证（只读）：本次未完成——审计不可写（已拒绝执行）", DispatchTraceTexts.headline(trace(outcome = "AuditUnavailable", sent = false)))
    }

    @Test fun `pin summary distinguishes operation override from global default`() {
        val pin = OperationPinInfo(
            operationId = "identity-probe", operationTitle = "Root 身份验证（只读）", effectiveChoiceText = "已钉选 root-su", operationOverride = true, options = emptyList(),
        )
        assertEquals("已钉选 root-su（本操作单独设置）", DispatchTraceTexts.pinSummary(pin))
        assertEquals("已钉选 root-su（跟随全局默认）", DispatchTraceTexts.pinSummary(pin.copy(operationOverride = false)))
    }

    @Test fun `ineligible option shows the honest rejection reason`() {
        val ok = PinOptionInfo("root-su", "Root（su）", eligible = true, rejectionReason = null)
        val bad = PinOptionInfo("shizuku-shell", "Shizuku Shell", eligible = false, rejectionReason = "白名单轴：该后端不支持本操作")
        assertEquals("Root（su） · 当前可用", DispatchTraceTexts.optionLabel(ok))
        assertEquals("Shizuku Shell · 当前不可用：白名单轴：该后端不支持本操作", DispatchTraceTexts.optionLabel(bad))
        assertEquals("X · 当前不可用：原因未知", DispatchTraceTexts.optionLabel(bad.copy(displayName = "X", rejectionReason = null)))
    }

    @Test fun `history line, failure labels and the separate audit line`() {
        assertEquals("12-31 19:03 · Root 身份验证（只读） · 成功 · root-su", DispatchTraceTexts.historyLine(trace(), "12-31 19:03"))
        assertEquals("通道不可用", DispatchTraceTexts.failureLabel("UNAVAILABLE"))
        assertEquals("SomethingElse", DispatchTraceTexts.failureLabel("SomethingElse"))
        // 审计行与说明行各司其职：审计未落账由 auditDurable 单独承载；说明文字原样呈现
        // （调度器追加的「（审计未落账）」后缀已在控制器层按唯一事实源常量剥离——见 :app DispatchTraceUiMappingTest）
        val notDurable = DispatchTraceTexts.detailLines(trace(human = "执行超时", auditDurable = false))
        assertTrue(notDurable.contains("审计：本次终态审计未落账（结果已如实返回，记录缺失）"))
        assertEquals(listOf("说明：执行超时"), notDurable.filter { it.startsWith("说明") })
        // 审计正常落账时：不出现审计行，说明行原样
        val durable = DispatchTraceTexts.detailLines(trace(human = "执行超时", auditDurable = true))
        assertFalse(durable.any { it.contains("审计") })
        assertEquals(listOf("说明：执行超时"), durable.filter { it.startsWith("说明") })
    }
}
