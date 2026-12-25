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

    // ── N-UPD-006（Phase 0）：T_check / verify_ms / 合成耗时 / D_ratio 导出 ──

    @Test
    fun `summary derives checkMs verifyMs patchSynthMs and dRatio from events`() {
        DiagnosticsLog.clear()
        val tracer = UpdateTracer(source = "test")
        tracer.start()
        tracer.modeResolved(mode = "auto", plan = "PATCH_CHAIN", deliveryPatch = true, latencyMs = 321)
        tracer.downloadStarted("direct", 26_000_000)
        tracer.downloadCompleted("direct", 9_000_000, 5_000, 0)
        tracer.verifyCompleted(120, 26_000_000)
        tracer.patchSynthesized(hop = 1, hops = 1, toTag = "v0.12.139", synthMs = 2_400, bytes = 26_000_000)
        val summary = tracer.summary()
        assertEquals(321L, summary.checkMs)
        assertEquals(120L, summary.verifyMs)
        assertEquals(2_400L, summary.patchSynthMs)
        assertEquals(9_000_000.0 / 26_000_000, summary.dRatio, 1e-9)
        val synthesized = tracer.allEvents().single { it.phase == UpdateEvent.Phase.PATCH_SYNTHESIZED }
        assertEquals("1", synthesized.extra["hops"])
        assertEquals("v0.12.139", synthesized.extra["toTag"])
        DiagnosticsLog.clear()
    }
}
