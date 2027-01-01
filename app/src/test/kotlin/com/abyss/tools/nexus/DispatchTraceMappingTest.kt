package com.abyss.tools.nexus

import com.abyss.tools.backend.PrivilegeCenterController.DispatchTraceUi
import com.abyss.tools.backend.PrivilegeCenterController.FallbackUi
import com.abyss.tools.backend.PrivilegeCenterController.OperationPinUi
import com.abyss.tools.backend.PrivilegeCenterController.PinOptionUi
import com.abyss.tools.core.privilege.backend.schedule.AUDIT_NOT_DURABLE_NOTE
import com.abyss.tools.feature.shizukukit.DispatchTraceTexts
import com.abyss.tools.feature.shizukukit.FallbackInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-E · 调度轨迹 / 钉选状态的值类型映射测试（纯 JVM；回退可见性与诚实结果必须逐字段直译）。
 */
class DispatchTraceMappingTest {

    private val trace = DispatchTraceUi(
        operationId = "identity-probe", operationTitle = "Root 身份验证（只读）", outcome = "ExecutionStateUnknown", selectedBackendId = "root-su",
        selectionReason = "钉选 root-su", rejectedCandidates = listOf("shizuku-shell" to "通道已断开"),
        fallbacks = listOf(FallbackUi("shizuku-shell", "root-su", "UNAVAILABLE", "SwitchBackend"), FallbackUi("root-su", null, "TIMEOUT", "RetrySameBackend")),
        executionRequestSent = true,
        sideEffects = "UNKNOWN", retryAllowed = false, failureKind = "TIMEOUT", humanDetail = "执行超时且结果未知（已发出执行请求）——请手动核验设备状态",
        auditDurable = false, endedAtEpochMs = 1_767_229_200_000L,
    )

    @Test fun `trace mapping is a faithful field-by-field copy`() {
        val i = mapDispatchTraceUi(trace)
        assertEquals(trace.operationId, i.operationId)
        assertEquals("Root 身份验证（只读）", i.operationTitle)
        assertEquals("ExecutionStateUnknown", i.outcome)
        assertEquals("root-su", i.selectedBackendId)
        assertEquals(trace.selectionReason, i.selectionReason)
        assertEquals(listOf("shizuku-shell" to "通道已断开"), i.rejectedCandidates)
        assertEquals(
            listOf(FallbackInfo("shizuku-shell", "root-su", "UNAVAILABLE", "SwitchBackend"), FallbackInfo("root-su", null, "TIMEOUT", "RetrySameBackend")),
            i.fallbacks,
        )
        assertTrue(i.executionRequestSent)
        assertEquals("UNKNOWN", i.sideEffects)
        assertFalse(i.retryAllowed)
        assertEquals("TIMEOUT", i.failureKind)
        assertEquals(trace.humanDetail, i.humanDetail)
        assertFalse("终态审计写失败必须对用户可见", i.auditDurable)
        assertEquals(1_767_229_200_000L, i.endedAtEpochMs)
    }

    @Test fun `trace mapping keeps null-like optional fields without inventing values`() {
        val i = mapDispatchTraceUi(trace.copy(selectedBackendId = null, selectionReason = null, failureKind = null, rejectedCandidates = emptyList(), fallbacks = emptyList()))
        assertNull(i.selectedBackendId)
        assertNull(i.selectionReason)
        assertNull(i.failureKind)
        assertTrue(i.rejectedCandidates.isEmpty())
        assertTrue(i.fallbacks.isEmpty())
    }

    /** P11-F · F-05：调度器追加的「（审计未落账）」后缀在应用层按唯一事实源常量剥离（feature 层不再抄字面量 / 用正则）。 */
    @Test fun `trace mapping strips the audit note using the single-source constant`() {
        val raw = "执行超时且结果未知（已发出执行请求）——请手动核验设备状态"
        val stripped = mapDispatchTraceUi(trace.copy(humanDetail = raw + AUDIT_NOT_DURABLE_NOTE, auditDurable = false))
        assertEquals("说明文字不再带同义后缀（审计状态由 auditDurable 单独承载）", raw, stripped.humanDetail)
        assertFalse(stripped.auditDurable)
        // 落账正常时说明文字原样——常量只剥离确为后缀的那一段（与调度器的追加规则一致）
        assertEquals(raw, mapDispatchTraceUi(trace.copy(humanDetail = raw, auditDurable = true)).humanDetail)
        // 常量确实是调度器实际追加的文本（核心层单测另钉其行为；此处钉映射层的假设不漂移）
        assertEquals("（审计未落账）", AUDIT_NOT_DURABLE_NOTE)
    }

    @Test fun `pin mapping keeps eligibility and rejection reason verbatim`() {
        val pins = listOf(
            OperationPinUi(
                operationId = "identity-probe", operationTitle = "Root 身份验证（只读）", effectiveChoiceText = "已钉选 root-su", operationOverride = true,
                options = listOf(
                    PinOptionUi("root-su", "Root（su）", eligible = true, rejectionReason = null),
                    PinOptionUi("shizuku-shell", "Shizuku Shell", eligible = false, rejectionReason = "白名单轴：该后端不支持本操作"),
                ),
            ),
        )
        val mapped = mapPinsUi(pins)
        assertEquals(1, mapped.size)
        val p = mapped.single()
        assertEquals("identity-probe", p.operationId)
        assertEquals("Root 身份验证（只读）", p.operationTitle)
        assertEquals("已钉选 root-su", p.effectiveChoiceText)
        assertTrue(p.operationOverride)
        assertEquals(listOf("root-su", "shizuku-shell"), p.options.map { it.backendId })
        assertTrue(p.options[0].eligible)
        assertNull(p.options[0].rejectionReason)
        assertFalse(p.options[1].eligible)
        assertEquals("白名单轴：该后端不支持本操作", p.options[1].rejectionReason)
    }

    @Test fun `empty inputs map to empty outputs`() {
        assertTrue(mapPinsUi(emptyList()).isEmpty())
    }

    /** 失败类型枚举（核心层）每一项都必须有人话——新增枚举值而忘记翻译时在此红灯。 */
    @Test fun `every core failure class has a human label`() {
        com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.FailureClass.entries.forEach { fc ->
            assertTrue("FailureClass.${fc.name} 缺少人话", DispatchTraceTexts.failureLabel(fc.name) != fc.name)
        }
        assertEquals(listOf("CHANNEL_ERROR", "CANCELLED", "PARTIAL").map { DispatchTraceTexts.failureLabel(it) }, listOf("通道错误", "已取消", "部分执行"))
    }
}
