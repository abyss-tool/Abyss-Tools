package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.backend.schedule.DispatchResult
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.Decision
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.FailureClass
import com.abyss.tools.core.privilege.backend.schedule.SideEffects
import com.abyss.tools.feature.shizukukit.DispatchTraceInfo
import com.abyss.tools.feature.shizukukit.DispatchTraceTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-F · F-05 · 界面文案覆盖的结构化验证——**以核心层的 sealed 层级 / 枚举为唯一事实源**，逐项核对
 * feature 层 `DispatchTraceTexts` 的人话表。
 *
 * 为什么在 `:app`：feature 模块不可见核心类型（I-12），其自测只能手写一份类别名清单（`DispatchTraceTextsTest`）——
 * 清单与生产文案同源抄写，新增类别时两边一起漏也不红。本测试两侧都可见，用 JVM 17 的 PermittedSubclasses
 * / entries 反射枚举核心层，漏译即红。
 *
 * 断言纪律：不复制生产文案（那是又一份清单），只断言结构性质——有译且不是原始类别名、不同类别的文案两两不同、
 * 标题 / 历史行对每个类别都能成立。
 */
class DispatchTextsCoverageTest {

    private fun resultKinds(): List<String> = DispatchResult::class.java.permittedSubclasses.orEmpty().map { it.simpleName }

    private fun info(outcome: String) = DispatchTraceInfo(
        operationId = "identity-probe", operationTitle = "Root 身份验证（只读）", outcome = outcome, selectedBackendId = "root-su",
        selectionReason = "钉选 root-su", rejectedCandidates = emptyList(), fallbacks = emptyList(), executionRequestSent = false,
        sideEffects = SideEffects.NONE.name, retryAllowed = false, failureKind = null, humanDetail = "", auditDurable = true, endedAtEpochMs = 0L,
    )

    @Test fun `every core result kind has a distinct human label (single source = core sealed hierarchy)`() {
        val kinds = resultKinds()
        assertEquals("统一结果类别数（新增类别时本断言与 feature 文案表须同步）", 17, kinds.size)
        val labels = kinds.associateWith { DispatchTraceTexts.outcomeLabel(it) }
        labels.forEach { (kind, label) ->
            assertTrue("$kind 缺少人话（界面仍显示原始类别名）：'$label'", label.isNotBlank() && label != kind)
        }
        assertEquals("不同类别的文案两两不同（不得两个类别共用一句人话）", kinds.size, labels.values.toSet().size)
        assertEquals("未知类别原样呈现，不猜测", "SomethingNew", DispatchTraceTexts.outcomeLabel("SomethingNew"))
    }

    @Test fun `headline and history line are well-formed for every core result kind`() {
        resultKinds().forEach { kind ->
            val label = DispatchTraceTexts.outcomeLabel(kind)
            val i = info(kind)
            val expectedHeadline = if (kind == "Success") "Root 身份验证（只读）：本次由 root-su 通道执行" else "Root 身份验证（只读）：本次未完成——$label"
            assertEquals("标题：$kind", expectedHeadline, DispatchTraceTexts.headline(i))
            val history = DispatchTraceTexts.historyLine(i, "01-01 08:00")
            assertTrue("历史行须含操作与该类别的人话：$kind", history.startsWith("01-01 08:00 · Root 身份验证（只读） · ") && history.contains(label))
        }
    }

    @Test fun `every core failure class has a distinct human label`() {
        val classes = FailureClass.entries.map { it.name }
        assertEquals("失败类型枚举数（新增枚举值时本断言与 feature 文案表须同步）", 14, classes.size)
        val labels = classes.associateWith { DispatchTraceTexts.failureLabel(it) }
        labels.forEach { (name, label) ->
            assertTrue("$name 缺少人话（界面仍显示原始枚举名）：'$label'", label.isNotBlank() && label != name)
        }
        assertEquals("不同失败类型的文案两两不同", classes.size, labels.values.toSet().size)
        assertEquals("未知失败类型原样呈现，不猜测", "SomethingElse", DispatchTraceTexts.failureLabel("SomethingElse"))
    }

    @Test fun `every fallback decision kind is carried into the structured mirror`() {
        // 决策类型名由核心层 FallbackRecord.decision 携带（FallbackDecisionTable 的 sealed 决策），映射层原样透传
        val decisions = Decision::class.java.permittedSubclasses.orEmpty().map { it.simpleName }
        assertEquals(listOf("FallbackRejected", "NoFallback", "RetrySameBackend", "SwitchBackend"), decisions.sorted())
        decisions.forEach { d ->
            val ui = com.abyss.tools.backend.PrivilegeCenterController.FallbackUi("a", "b", FailureClass.UNAVAILABLE.name, d)
            assertEquals(d, mapDispatchTraceUi(traceOf(ui)).fallbacks.single().decision)
        }
    }

    @Test fun `every side effects state has a distinct human label`() {
        val names = SideEffects.entries.map { it.name }
        val labels = names.associateWith { DispatchTraceTexts.sideEffectLabel(it) }
        labels.forEach { (name, label) -> assertTrue("$name 缺少人话：'$label'", label.isNotBlank() && label != name) }
        assertEquals(names.size, labels.values.toSet().size)
    }

    private fun traceOf(f: com.abyss.tools.backend.PrivilegeCenterController.FallbackUi) = com.abyss.tools.backend.PrivilegeCenterController.DispatchTraceUi(
        operationId = "identity-probe", operationTitle = "Root 身份验证（只读）", outcome = "Success", selectedBackendId = "a", selectionReason = null,
        rejectedCandidates = emptyList(), fallbacks = listOf(f), executionRequestSent = true, sideEffects = "NONE", retryAllowed = false,
        failureKind = null, humanDetail = "成功", auditDurable = true, endedAtEpochMs = 0L,
    )
}
