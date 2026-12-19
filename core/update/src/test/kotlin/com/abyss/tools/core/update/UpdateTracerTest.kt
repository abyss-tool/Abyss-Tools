package com.abyss.tools.core.update

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UpdateTracer 诊断归因测试（N-UPD-005 §5.8 补全）。
 *
 * 锚点：modeResolved 的 extra 必须带链四判据结论（chainUsable / chainReject /
 * chainHops / planReason）——「deliveryPatch=true 却走整包」必须可查证是哪条
 * 判据失败，而不是只看到 updatePlan=FULL_APK。
 */
class UpdateTracerTest {

    @Test
    fun `modeResolved 写入链判据归因 —— 失败原因可查`() {
        DiagnosticsLog.clear()
        val tracer = UpdateTracer(source = "test")
        tracer.modeResolved(
            mode = "auto",
            plan = "FULL_APK",
            deliveryPatch = true,
            mirrorId = "auto",
            planReason = null,
            chainUsable = false,
            chainReject = "tail-drift",
            chainHops = 2,
            latencyMs = 321,
        )
        val ev = tracer.allEvents().single()
        assertEquals(UpdateEvent.Phase.INDEX_FETCHED, ev.phase)
        assertEquals("auto", ev.mirrorId)
        assertEquals(321L, ev.latencyMs)
        assertEquals("auto", ev.extra["updateMode"])
        assertEquals("FULL_APK", ev.extra["updatePlan"])
        assertEquals("true", ev.extra["deliveryPatch"])
        assertEquals("false", ev.extra["chainUsable"])
        assertEquals("tail-drift", ev.extra["chainReject"])
        assertEquals("2", ev.extra["chainHops"])
        DiagnosticsLog.clear()
    }

    @Test
    fun `modeResolved 链可用时不写 chainReject —— 不喊空话`() {
        DiagnosticsLog.clear()
        val tracer = UpdateTracer(source = "test")
        tracer.modeResolved(
            mode = "patch",
            plan = "PATCH_CHAIN",
            deliveryPatch = null,
            mirrorId = "auto",
            chainUsable = true,
            chainHops = 1,
        )
        val ev = tracer.allEvents().single()
        assertFalse(ev.extra.containsKey("chainReject"))
        assertFalse(ev.extra.containsKey("deliveryPatch"))
        assertEquals("true", ev.extra["chainUsable"])
        DiagnosticsLog.clear()
    }

    @Test
    fun `failed 事件带分类与耗时 —— 失败不再无痕`() {
        DiagnosticsLog.clear()
        val tracer = UpdateTracer(source = "test")
        val failure = UpdateFailureClassifier.classify(
            java.io.IOException("sha256 mismatch"),
        )
        tracer.failed(failure, mirrorId = "auto")
        val ev = tracer.allEvents().single()
        assertEquals(UpdateEvent.Phase.FAILED, ev.phase)
        assertEquals(UpdateFailureReason.CHECKSUM_MISMATCH, ev.error?.reason)
        assertTrue(ev.latencyMs >= 0)
        DiagnosticsLog.clear()
    }
}
