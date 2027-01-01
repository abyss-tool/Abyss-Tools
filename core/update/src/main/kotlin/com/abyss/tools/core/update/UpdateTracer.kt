package com.abyss.tools.core.update

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * N-UPD-003 · 更新链埋点器
 *
 * - 每个更新会话一个 UpdateTracer 实例，记录全链路结构化事件
 * - 事件同时写入 DiagnosticsLog（落盘）与内存 listeners（供UI消费）
 * - 失败时自动归类并汇总本次会话统计
 */
class UpdateTracer(
    private val source: String = "app", // "app" | "plugin" | "patch"
    private val kind: DiagnosticsLog.Kind = DiagnosticsLog.Kind.UPDATE_CHECK
) {
    private val events = CopyOnWriteArrayList<UpdateEvent>()
    private val startedAt = AtomicLong(System.currentTimeMillis())
    private val sessionId = nextSessionId()

    private fun logInfo(msg: String) =
        DiagnosticsLog.info(kind, "UpdateTracer", "[sess=$sessionId src=$source] $msg")
    private fun logWarn(msg: String) =
        DiagnosticsLog.warn(kind, "UpdateTracer", "[sess=$sessionId src=$source] $msg")

    fun emit(event: UpdateEvent) {
        events.add(event)
        logInfo(event.toJson())
        listeners.forEach { runCatching { it(event) } }
        if (event.phase == UpdateEvent.Phase.FAILED) {
            val err = event.error
            if (err != null) {
                logWarn("FAILED reason=${err.reason.name} recoverable=${err.reason.recoverable} msg=${err.message.take(200)}")
            }
        }
    }

    fun start() {
        startedAt.set(System.currentTimeMillis())
        events.clear()
        emit(UpdateEvent(phase = UpdateEvent.Phase.CHECK_STARTED,
            extra = mapOf("session" to sessionId)))
    }

    fun mirrorProbeStarted() =
        emit(UpdateEvent(phase = UpdateEvent.Phase.MIRROR_PROBE_STARTED))

    fun mirrorSelected(id: String, latencyMs: Long) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.MIRROR_SELECTED,
            mirrorId = id, latencyMs = latencyMs))

    fun indexFetched(mirrorId: String, latencyMs: Long, httpStatus: Int? = null) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.INDEX_FETCHED,
            mirrorId = mirrorId, latencyMs = latencyMs, httpStatus = httpStatus))

    fun signatureVerified(mirrorId: String) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.INDEX_SIGNATURE_VERIFIED, mirrorId = mirrorId))

    fun downloadStarted(mirrorId: String, bytesTotal: Long) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.DOWNLOAD_STARTED,
            mirrorId = mirrorId, bytesTotal = bytesTotal))

    fun downloadProgress(mirrorId: String, downloaded: Long, total: Long) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.DOWNLOAD_PROGRESS,
            mirrorId = mirrorId, bytesDownloaded = downloaded, bytesTotal = total))

    fun downloadResumed(mirrorId: String, existing: Long, total: Long) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.DOWNLOAD_RESUMED,
            mirrorId = mirrorId, bytesDownloaded = existing, bytesTotal = total,
            extra = mapOf("mode" to "resume")))

    fun downloadRestarted(mirrorId: String, retry: Int, max: Int) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.DOWNLOAD_RESTARTED,
            mirrorId = mirrorId, retryCount = retry, maxRetries = max,
            extra = mapOf("mode" to "restart")))

    fun downloadCompleted(mirrorId: String, bytes: Long, latencyMs: Long, retry: Int) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.DOWNLOAD_COMPLETED,
            mirrorId = mirrorId, bytesDownloaded = bytes, latencyMs = latencyMs, retryCount = retry))

    fun chunkVerified(mirrorId: String, bytes: Long, latencyMs: Long) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.CHUNK_VERIFIED,
            mirrorId = mirrorId, bytesDownloaded = bytes, latencyMs = latencyMs))

    // ── N-UPD-005（§5.8 可观测）：模式 / 交付 / 回退进 extra（Phase 不变）──
    // INDEX_FETCHED 复用语义：清单拉取完成即裁决出 [UpdatePlan]；
    // DOWNLOAD_RESTARTED 复用语义：下载换资产重下（AUTO 静默回退整包 /
    // 期望违约回退）—— fallbackReason 可证「说好的补丁究竟走了哪条路」。

    fun modeResolved(
        mode: String,
        plan: String,
        deliveryPatch: Boolean?,
        mirrorId: String? = null,
        planReason: String? = null,
        chainUsable: Boolean? = null,
        chainReject: String? = null,
        chainHops: Int? = null,
        latencyMs: Long = 0L,
    ) = emit(UpdateEvent(
        phase = UpdateEvent.Phase.INDEX_FETCHED,
        mirrorId = mirrorId,
        latencyMs = latencyMs,
        extra = buildMap {
            put("updateMode", mode)
            put("updatePlan", plan)
            deliveryPatch?.let { put("deliveryPatch", it.toString()) }
            // N-UPD-005 诊断归因：chainUsable=false 时 chainReject 指出四判据
            // 里到底哪一条失败（chain-empty / missing-digest / tail-drift /
            // base-unavailable）—— 否则 deliveryPatch=true 却走整包时无从查证。
            planReason?.let { put("planReason", it) }
            chainUsable?.let { put("chainUsable", it.toString()) }
            chainReject?.let { put("chainReject", it) }
            chainHops?.let { put("chainHops", it.toString()) }
        },
    ))

    fun planFallback(reason: String, mode: String, mirrorId: String? = null) = emit(UpdateEvent(
        phase = UpdateEvent.Phase.DOWNLOAD_RESTARTED,
        mirrorId = mirrorId,
        extra = mapOf(
            "mode" to "fallback",
            "updateMode" to mode,
            "fallbackReason" to reason,
        ),
    ))

    // N-UPD-004 v3（v0.12.20）· 实验下线裁决：批量并发 / 竞速 / 分片 /
    // 流式摘要 / 合成 / 预热六类实验埋点随实验链一并移除（调用方已不存在），
    // 基线埋点（N-UPD-003 全集）零改动。

    // ── N-UPD-006（Phase 0 基线采集）：校验 / 合成耗时 ──────────────────
    // 这两项是「差分是否比整包更快」的决策口径：省下的下载时间必须大于
    // 「基 APK 全盘摘要 + vcdiff 解码 + 目标摘要复核」的固定开销。由
    // UpdateManager 经 eventListener 汇入（核心层不持有 tracer）。

    /** 整包摘要校验完成（[verifyMs] = 校验耗时；[cacheHit] = 命中已校验缓存）。 */
    fun verifyCompleted(verifyMs: Long, bytes: Long, cacheHit: Boolean = false) = emit(UpdateEvent(
        phase = UpdateEvent.Phase.VERIFY_COMPLETED,
        latencyMs = verifyMs,
        bytesDownloaded = bytes,
        extra = mapOf("cacheHit" to cacheHit.toString()),
    ))

    /** 单跳合成完成（[synthMs] = 基摘要 + 解码 + 目标摘要复核总耗时）。 */
    fun patchSynthesized(hop: Int, hops: Int, toTag: String?, synthMs: Long, bytes: Long) = emit(UpdateEvent(
        phase = UpdateEvent.Phase.PATCH_SYNTHESIZED,
        latencyMs = synthMs,
        bytesDownloaded = bytes,
        extra = mapOf("hop" to hop.toString(), "hops" to hops.toString(), "toTag" to (toTag ?: "?")),
    ))

    fun installStarted() =
        emit(UpdateEvent(phase = UpdateEvent.Phase.INSTALL_STARTED))

    fun installCompleted(latencyMs: Long) =
        emit(UpdateEvent(phase = UpdateEvent.Phase.INSTALL_COMPLETED, latencyMs = latencyMs))

    fun failed(failure: UpdateFailure, mirrorId: String? = null, retry: Int = 0, max: Int = 0) {
        val total = System.currentTimeMillis() - startedAt.get()
        emit(UpdateEvent(phase = UpdateEvent.Phase.FAILED,
            mirrorId = mirrorId, retryCount = retry, maxRetries = max,
            latencyMs = total, error = failure))
    }

    fun allEvents(): List<UpdateEvent> = events.toList()

    fun summary(): UpdateSessionSummary {
        val totalLatency = events.lastOrNull()?.let { it.ts - startedAt.get() } ?: 0
        val mirrorId = events.firstNotNullOfOrNull { it.mirrorId }
        val totalBytes = events.filter { it.bytesTotal > 0 }.lastOrNull()?.bytesTotal ?: 0
        val retries = events.count { it.phase == UpdateEvent.Phase.DOWNLOAD_RESTARTED }
        val error = events.firstOrNull { it.phase == UpdateEvent.Phase.FAILED }?.error
        // N-UPD-004（FR-017）：§1.2 全量指标 —— 下载字节 / 墙钟 / 有效吞吐 /
        // 重试数 / 镜像切换数（诊断中心与导出消费）
        val downloadBytes = events
            .filter { it.phase == UpdateEvent.Phase.DOWNLOAD_COMPLETED }
            .maxOfOrNull { it.bytesDownloaded } ?: 0L
        val effectiveKbps = if (totalLatency > 0 && downloadBytes > 0) {
            downloadBytes / 1024L * 1000L / totalLatency
        } else 0L
        val mirrorSwitch = events
            .mapNotNull { it.mirrorId }
            .zipWithNext()
            .count { (a, b) -> a != b }
        // N-UPD-006（Phase 0）：T_check / verify_ms / 合成耗时 / D_ratio ——
        // 阈值标定所需的四项口径，全部可由既有事件导出（零新增采集面）。
        val checkMs = events.firstOrNull { it.phase == UpdateEvent.Phase.INDEX_FETCHED && it.latencyMs > 0 }?.latencyMs ?: 0L
        val verifyMs = events.firstOrNull { it.phase == UpdateEvent.Phase.VERIFY_COMPLETED }?.latencyMs ?: 0L
        val synthMs = events.filter { it.phase == UpdateEvent.Phase.PATCH_SYNTHESIZED }.sumOf { it.latencyMs }
        val dRatio = if (totalBytes > 0) downloadBytes.toDouble() / totalBytes else 0.0
        return UpdateSessionSummary(
            sessionId = sessionId, source = source,
            success = error == null && events.any { it.phase == UpdateEvent.Phase.INSTALL_COMPLETED },
            mirrorId = mirrorId, totalLatencyMs = totalLatency,
            totalBytes = totalBytes, retries = retries,
            error = error, eventCount = events.size,
            downloadBytes = downloadBytes, wallMs = totalLatency,
            effectiveKbps = effectiveKbps, mirrorSwitchCount = mirrorSwitch,
            checkMs = checkMs, verifyMs = verifyMs, patchSynthMs = synthMs, dRatio = dRatio,
        )
    }

    private val listeners = CopyOnWriteArrayList<(UpdateEvent) -> Unit>()
    fun addListener(l: (UpdateEvent) -> Unit) { listeners.add(l) }

    companion object {
        private val counter = AtomicLong(0)
        private fun nextSessionId(): String {
            val n = counter.incrementAndGet()
            return "U${System.currentTimeMillis().toString(36).takeLast(6)}-$n"
        }
    }
}

data class UpdateSessionSummary(
    val sessionId: String,
    val source: String,
    val success: Boolean,
    val mirrorId: String?,
    val totalLatencyMs: Long,
    val totalBytes: Long,
    val retries: Int,
    val error: UpdateFailure?,
    val eventCount: Int,
    /** N-UPD-004（FR-017）：本次会话实际下载字节（差分生效时 ≪ totalBytes）。 */
    val downloadBytes: Long = 0L,
    /** 墙钟总耗时（= totalLatencyMs 别名，§1.2 口径名）。 */
    val wallMs: Long = 0L,
    /** 有效吞吐 KB/s = downloadBytes / 墙钟（R_eff 口径）。 */
    val effectiveKbps: Long = 0L,
    /** 镜像切换次数（§1.2 mirror_switch：切换不导致整包重下）。 */
    val mirrorSwitchCount: Int = 0,
    /** N-UPD-006（T_check）：检查开始 → 清单拉取并裁决完成（INDEX_FETCHED latency）。 */
    val checkMs: Long = 0L,
    /** N-UPD-006（verify_ms）：整包摘要校验耗时（含缓存命中时的校验）。 */
    val verifyMs: Long = 0L,
    /** N-UPD-006：补丁链各跳合成耗时之和（基摘要 + 解码 + 目标摘要复核）。 */
    val patchSynthMs: Long = 0L,
    /** N-UPD-006（D_ratio）：实际下载字节 / 整包字节（0..1；无整包参照时为 0）。 */
    val dRatio: Double = 0.0,
)
