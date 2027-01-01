package com.abyss.tools.backend

import com.abyss.tools.backend.PrivilegeCenterController.DispatchTraceUi
import com.abyss.tools.backend.PrivilegeCenterController.FallbackUi
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import com.abyss.tools.core.privilege.backend.schedule.AUDIT_NOT_DURABLE_NOTE
import com.abyss.tools.core.privilege.backend.schedule.CandidateRejection
import com.abyss.tools.core.privilege.backend.schedule.DispatchMode
import com.abyss.tools.core.privilege.backend.schedule.DispatchPhase
import com.abyss.tools.core.privilege.backend.schedule.DispatchResult
import com.abyss.tools.core.privilege.backend.schedule.DispatchTrace
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.Decision
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.FailureClass
import com.abyss.tools.core.privilege.backend.schedule.FallbackRecord
import com.abyss.tools.core.privilege.backend.schedule.RejectionAxis
import com.abyss.tools.core.privilege.backend.schedule.SideEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-F · F-05 · 核心层调度结果 → 宿主 UI 轨迹（[toDispatchTraceUi]，控制器记录调度轨迹的唯一入口）的纯 JVM 测试。
 *
 * 两件事必须有测试钉住：
 *  - **回退记录结构化**：来源 / 去向 / 失败类型 / 决策逐字段直译（feature 层按字段直译，不再对核心层字符串做正则解析）；
 *  - **「审计未落账」单源**：说明文字里的同义后缀按核心层唯一事实源常量 [AUDIT_NOT_DURABLE_NOTE] 在这里剥离一次，
 *    审计状态由 [DispatchTraceUi.auditDurable] 单独承载（`NexusConsoleMapper` 之后的搬运层不再二次剥离）。
 */
class DispatchTraceUiMappingTest {

    private val fallbacks = listOf(
        FallbackRecord(fromBackendId = "shizuku-shell", toBackendId = "root-su", cause = FailureClass.UNAVAILABLE, decision = "SwitchBackend", atEpochMs = 1_767_229_200_100L),
        FallbackRecord(fromBackendId = "root-su", toBackendId = null, cause = FailureClass.TIMEOUT, decision = "RetrySameBackend", atEpochMs = 1_767_229_200_500L),
    )

    private fun trace(humanDetail: String = "执行超时且结果未知（已发出执行请求）——请手动核验设备状态", auditDurable: Boolean = false) = DispatchTrace(
        dispatchId = "d-0123456789abcdef", operationId = RootOperation.IDENTITY_PROBE.operationId, requestedMode = DispatchMode.Pinned("root-su"),
        selectedBackendId = "root-su", selectionReason = "钉选 root-su",
        rejectedCandidates = listOf(CandidateRejection("shizuku-shell", RejectionAxis.CHANNEL_DISCONNECTED, "通道已断开")),
        phase = DispatchPhase.EXECUTING, executionRequestSent = true, sideEffects = SideEffects.UNKNOWN, retryAllowed = false,
        failureKind = FailureClass.TIMEOUT, fallbacks = fallbacks, auditRef = "d-0123456789abcdef", humanDetail = humanDetail,
        startedAtEpochMs = 1_767_229_200_000L, endedAtEpochMs = 1_767_229_200_400L, auditDurable = auditDurable,
    )

    @Test fun `result to UI trace is a field-by-field copy with structured fallbacks`() {
        val ui = DispatchResult.ExecutionStateUnknown(trace()).toDispatchTraceUi()
        assertEquals("identity-probe", ui.operationId)
        assertEquals("目录内操作用展示名", RootOperation.IDENTITY_PROBE.displayName, ui.operationTitle)
        assertEquals("ExecutionStateUnknown", ui.outcome)
        assertEquals("root-su", ui.selectedBackendId)
        assertEquals("钉选 root-su", ui.selectionReason)
        assertEquals(listOf("shizuku-shell" to "通道已断开"), ui.rejectedCandidates)
        assertEquals(
            "回退记录逐字段结构化（来源 / 去向 / 失败类型枚举名 / 决策类型名）",
            listOf(FallbackUi("shizuku-shell", "root-su", "UNAVAILABLE", "SwitchBackend"), FallbackUi("root-su", null, "TIMEOUT", "RetrySameBackend")),
            ui.fallbacks,
        )
        assertTrue(ui.executionRequestSent)
        assertEquals("UNKNOWN", ui.sideEffects)
        assertFalse(ui.retryAllowed)
        assertEquals("TIMEOUT", ui.failureKind)
        assertEquals("执行超时且结果未知（已发出执行请求）——请手动核验设备状态", ui.humanDetail)
        assertFalse("终态审计未落账必须对用户可见", ui.auditDurable)
        assertEquals(1_767_229_200_400L, ui.endedAtEpochMs)
    }

    @Test fun `audit note suffix is stripped by the single-source constant and auditDurable carries the fact`() {
        val raw = "执行超时且结果未知（已发出执行请求）——请手动核验设备状态"
        val stripped = DispatchResult.ExecutionStateUnknown(trace(humanDetail = raw + AUDIT_NOT_DURABLE_NOTE, auditDurable = false)).toDispatchTraceUi()
        assertEquals("说明文字不再带同义后缀（审计状态由 auditDurable 单独承载）", raw, stripped.humanDetail)
        assertFalse(stripped.auditDurable)
        // 落账正常时说明文字原样——常量只剥离确为后缀的那一段（与调度器的追加规则一致）
        assertEquals(raw, DispatchResult.ChannelDisconnected(trace(humanDetail = raw, auditDurable = true)).toDispatchTraceUi().humanDetail)
        // 后缀出现在中间而非末尾：不是调度器的追加形态，不剥（不猜测、不用正则）
        val mid = "前$AUDIT_NOT_DURABLE_NOTE 后"
        assertEquals(mid, DispatchResult.ChannelDisconnected(trace(humanDetail = mid, auditDurable = true)).toDispatchTraceUi().humanDetail)
    }

    @Test fun `every result kind maps to its class name and null-like fields stay null`() {
        val kinds = DispatchResult::class.java.permittedSubclasses.orEmpty()
        assertEquals(17, kinds.size)
        kinds.forEach { k ->
            // 纯 Java 反射枚举 sealed 层级（测试类路径不含 kotlin-reflect）：Success 另带会话标识与断言等级
            val ctor = k.constructors.maxByOrNull { it.parameterCount }!!
            val args = ctor.parameterTypes.map { t ->
                when (t) {
                    DispatchTrace::class.java -> trace()
                    String::class.java -> "px-0123456789abcdef"
                    PrivilegeElevation::class.java -> PrivilegeElevation.ROOT_UID
                    else -> error("未预期的结果构造参数：$t")
                }
            }
            val r = ctor.newInstance(*args.toTypedArray()) as DispatchResult
            assertEquals("${k.simpleName} 的类别名原样进 UI 轨迹", k.simpleName, r.toDispatchTraceUi().outcome)
            assertEquals("轨迹时间戳原样", trace().endedAtEpochMs, r.toDispatchTraceUi().endedAtEpochMs)
        }
        val sparse = trace().copy(selectedBackendId = null, selectionReason = null, failureKind = null, rejectedCandidates = emptyList(), fallbacks = emptyList())
        val ui = DispatchResult.CapabilityInsufficient(sparse).toDispatchTraceUi()
        assertNull(ui.selectedBackendId)
        assertNull(ui.selectionReason)
        assertNull(ui.failureKind)
        assertTrue(ui.rejectedCandidates.isEmpty())
        assertTrue(ui.fallbacks.isEmpty())
    }

    @Test fun `every fallback decision kind is carried verbatim into the structured mirror`() {
        // 决策类型名由核心层 FallbackRecord.decision 携带（FallbackDecisionTable 的 sealed 决策）——换算须逐字透传
        val decisions = Decision::class.java.permittedSubclasses.orEmpty().map { it.simpleName }
        assertEquals(listOf("FallbackRejected", "NoFallback", "RetrySameBackend", "SwitchBackend"), decisions.sorted())
        decisions.forEach { d ->
            val ui = DispatchResult.ChannelDisconnected(trace().copy(fallbacks = listOf(FallbackRecord("shizuku-shell", "root-su", FailureClass.UNAVAILABLE, d, 0L)))).toDispatchTraceUi()
            assertEquals(d, ui.fallbacks.single().decision)
            assertEquals("UNAVAILABLE", ui.fallbacks.single().cause)
        }
    }

    @Test fun `operations outside the catalog keep their id as title without guessing`() {
        val foreign = trace().copy(operationId = "some-future-operation")
        assertEquals("some-future-operation", DispatchResult.ChannelDisconnected(foreign).toDispatchTraceUi().operationTitle)
    }
}
