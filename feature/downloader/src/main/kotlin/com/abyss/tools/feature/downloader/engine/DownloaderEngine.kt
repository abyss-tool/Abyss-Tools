package com.abyss.tools.feature.downloader.engine

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * N-DL-001 §3 —— 多线程下载引擎（纯 JVM 编排内核，上游 FR-GEN / FR-DL
 * 全机制的落点）。Android 侧只经 [HttpRangeTransport] 接口注入 I/O。
 *
 * 端到端链路：探测 → 双文件持久化 → 抢占式调度 → 分级重试 →
 * 完成断言 → 快照流（StateFlow 扇出，§5 唯一 UI 契约）。
 *
 * 并发纪律：
 *  - worker = 任务 job 的子协程 × [EngineConfig.threads]；领块走
 *    [ChunkTable.claim]（抢占语义：谁下完谁领下一块）；
 *  - 每源并发连接上限在选源时过滤（[SourceState.inFlight]）；
 *  - 暂停 / 取消 = 请求位 + 关闭在途响应（底层断连 → 读抛 IO）双保险，
 *    不依赖协程取消时序；取消保留 .part 与控制文件（FR-007）。
 *  - 控制文件 / 块表持久化收口在每任务 [TaskHandle.controlMutex] 内
 *    （全量重下发号与节流写盘互斥，杜绝「旧块表覆盖新代际」的竞态）。
 */
class DownloaderEngine(
    private val transport: HttpRangeTransport,
    private val dataDir: File,
    private val scope: CoroutineScope,
    private val config: EngineConfig = EngineConfig(),
    private val random: Random = Random.Default,
    /** 全局限速桶（跨任务共享；0 = 不限速）。单任务桶在 config（FR-007 双旋钮）。 */
    private val globalLimiter: RateLimiter = RateLimiter(0L),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /** N-DL-005：场景限速（0 = 无场景限制；与 config.perTaskBps 谁严谁生效）。 */
    @Volatile
    private var sceneBps: Long = 0L

    /** N-DL-007：下载目录容量配额（字节；0 = 不限）。 */
    @Volatile
    private var quotaBytes: Long = config.storageQuotaBytes.coerceAtLeast(0L)

    /**
     * N-DL-007：改容量配额（字节；0 = 不限）。只改阈值，不立即删 —— 需要立刻收敛时
     * 随后调 [enforceQuotaNow]（或在 IO 线程调用；文件删除是阻塞 IO）。
     */
    fun setStorageQuota(bytes: Long) {
        quotaBytes = bytes.coerceAtLeast(0L)
    }

    /** N-DL-007：当前容量配额（字节；0 = 不限）。 */
    val storageQuotaBytes: Long
        get() = quotaBytes

    /**
     * N-DL-007：立即按 LRU 清理已完成产物直到回到配额内（保护全部活跃任务；
     * 返回清理条数）。**阻塞 IO**（删成品 / 控制文件），调用方切出主线程。
     */
    fun enforceQuotaNow(): Int = enforceQuotaInternal(protectTaskId = null)

    /** 在跑任务的任务限速桶（场景切换时就地改速率，不打断在途连接）。 */
    private val activeTaskLimiters = ConcurrentHashMap.newKeySet<RateLimiter>()

    /**
     * N-DL-005：套用当前设备场景的单任务限速（字节/秒；0 = 放开）。
     * 幂等；对已启动的任务**就地**生效（蜂窝 / 省电 / 充电切换无需重启任务）。
     */
    fun setSceneRateLimit(bytesPerSecond: Long) {
        val next = bytesPerSecond.coerceAtLeast(0L)
        if (sceneBps == next) return
        sceneBps = next
        val effective = SceneRatePolicy.combine(config.perTaskBps, next)
        activeTaskLimiters.forEach { it.updateBps(effective) }
    }

    /** 当前生效的单任务限速（字节/秒；0 = 不限）—— 手动配置与场景限速取更严者。 */
    val effectiveTaskBps: Long
        get() = SceneRatePolicy.combine(config.perTaskBps, sceneBps)

    data class EngineConfig(
        val threads: Int = 4,
        val perSourceConnections: Int = 2,
        val perTaskBps: Long = 0L,
        /** 退避基值（默认 500ms；测试注入 1ms 加速失败路径）。 */
        val backoffBaseMs: Long = 500L,
        /** N-DL-002 U3：并发上限（多源时按活源数弹性扩线程，但绝不越界）。 */
        val maxThreads: Int = 8,
        /** N-DL-002 U4：死源半开复活冷却（0 = 禁用复活，保持旧语义）。 */
        val reviveCooldownMs: Long = 60_000L,
        /** N-DL-002 U4：单次失败的健康度衰减因子（下限 [MIN_HEALTH]）。 */
        val healthDecay: Double = 0.5,
        /**
         * N-DL-003：空闲 worker 从「剩余最多的 INFLIGHT 块」切走一半尾段的最小尾长
         * 门槛（字节；0 = 关闭工作窃取）。只对无强校验清单的 Range 任务生效。
         */
        val stealMinTailBytes: Long = 256L * 1024,
        /**
         * N-DL-004：自适应块大小（按实测吞吐重切尾部待领区；false = 永远沿用初始
         * 静态块大小 [ChunkPlanner.chunkSize]）。
         */
        val adaptiveChunk: Boolean = true,
        /** N-DL-004：两次自适应评估的最小间隔（毫秒；测试注入 0 逐块评估）。 */
        val adaptIntervalMs: Long = 2_000L,
        /**
         * N-DL-007：下载目录容量配额（字节；`0` = 不限）。超限时完成即按 LRU 清理最久未用的
         * 已完成产物（保护活跃任务与刚完成的这一条）；在途 `.part` 计入占用但永不清理。
         */
        val storageQuotaBytes: Long = QuotaPolicy.DEFAULT_QUOTA_BYTES,
    )

    /** 新建任务的输入面（UI → 引擎唯一入口参数；强校验清单随任务走）。 */
    data class TaskSpec(
        val url: String,
        val mirrors: List<String> = emptyList(),
        val fileNameOverride: String? = null,
        val chunkSha256s: List<String>? = null,
        /**
         * N-DL-002 U5：整文件 SHA-256 期望值（开源下载中心签名索引提供）。
         * 非空时完成断言后必须比对，不匹配即 fail-closed，不得改名放行。
         */
        val sha256: String? = null,
        /**
         * N-DL-002 U6：冷启动吞吐先验（url → BPS，来自 MirrorLatencyProbe
         * 的 TTFB 反推或历史 EWMA）。避免前几块在所有源间等权随机试错。
         */
        val priorBps: Map<String, Long> = emptyMap(),
        /**
         * N-DL-002 U12：可选通道守卫（仅签名索引任务启用）。传给
         * GuardedHttpRangeTransport 后对每一跳重定向生效，抛异常即拒绝。
         */
        val hostGuard: ((String) -> Unit)? = null,
    )

    /** 源运行态（EWMA 吞吐 + 失败衰减 + 连续成功 8 次清零，FR-011）。 */
    private class SourceState(
        val url: String,
        @Volatile var dead: Boolean = false,
        @Volatile var rejectReason: String? = null,
        @Volatile var health: Double = 1.0,
        @Volatile var ewmaBps: Long = 0L,
        @Volatile var inFlight: Int = 0,
        @Volatile var successStreak: Int = 0,
        /** N-DL-002 U4：最近一次失效时刻（半开复活计时基准；0 = 从未失效）。 */
        @Volatile var failedAt: Long = 0L,
    ) {
        fun snapshot() = SourceHealthSnapshot(url, health, ewmaBps, dead, rejectReason)

        /** 半开复活：冷却到期后以最低健康度重新入场（不冒充从未失败）。 */
        fun revive(now: Long, cooldownMs: Long, floor: Double): Boolean {
            if (!dead || cooldownMs <= 0L || failedAt == 0L || now - failedAt < cooldownMs) return false
            dead = false
            rejectReason = null
            failedAt = 0L
            successStreak = 0
            health = floor
            ewmaBps = 0L
            return true
        }
    }

    /**
     * 任务运行态（引擎私有；[snapshot] 是唯一对外视图）。
     * partFile / table / control 在探测落位后整体替换 —— 探测前是占位模型
     * （total=1 的单块表），不落盘。
     */
    private inner class TaskHandle(
        val taskId: String,
        @Volatile var spec: TaskSpec,
        @Volatile var control: ControlFileStore.ControlFileV1,
        @Volatile var table: ChunkTable,
        @Volatile var partFile: File,
        @Volatile var phase: DownloadPhase,
        val sources: MutableList<SourceState>,
        /** 探测已落位（占位 → 真值的唯一闸门，防重复探测）。 */
        @Volatile var probed: Boolean = false,
        @Volatile var error: String? = null,
        @Volatile var job: Job? = null,
        /** 全量重下代际：发号后旧代 worker 不得 markDone（FR-006）。 */
        @Volatile var generation: Int = 0,
        @Volatile var pauseRequested: Boolean = false,
        @Volatile var cancelRequested: Boolean = false,
        /** 删除中标记：终态持久化见此位即跳（防删后文件复活）。 */
        @Volatile var deleted: Boolean = false,
        /** 事件序号（快照 seq，FR-012：每任务单调递增）。 */
        val eventSeq: AtomicLong = AtomicLong(0L),
        /** 控制文件 / 块表持久化收口互斥（写盘与全量重下互斥）。 */
        val controlMutex: Mutex = Mutex(),
        /** 本任务的控制文件节流时钟（每任务独立，不跨任务共享）。 */
        @Volatile var lastPersistAt: Long = 0L,
        /** N-DL-004：上次自适应评估时刻 / 上次实际目标块长（迟滞用）。 */
        @Volatile var lastAdaptAt: Long = 0L,
        @Volatile var lastAdaptTarget: Long = 0L,
        /** N-DL-007：本进程内最近一次「使用」成品时刻（completedFile 打开 / 分享 / 安装触发）。 */
        @Volatile var lastAccessAt: Long = 0L,
        /** 在途响应登记表（暂停 / 取消时统一 close 断连）。 */
        val openResponses: ConcurrentHashMap<HttpRangeResponse, Boolean> = ConcurrentHashMap(),
        @Volatile var speedBps: Long = 0L,
        private var speedMarkReceived: Long = 0L,
        private var speedMarkAt: Long = 0L,
        private val speedMutex: Any = Any(),
    ) {
        val totalBytes: Long get() = control.total
        val fileName: String get() = control.outName

        internal fun tickSpeed(now: Long) {
            synchronized(speedMutex) {
                val received = table.receivedBytes()
                if (phase == DownloadPhase.DOWNLOADING && speedMarkAt in 1 until now) {
                    val inst = (received - speedMarkReceived) * 1000L / (now - speedMarkAt)
                    speedBps = if (speedBps == 0L) inst else (speedBps * 2 + inst) / 3
                }
                if (phase != DownloadPhase.DOWNLOADING) speedBps = 0L
                speedMarkReceived = received
                speedMarkAt = now
            }
        }

        fun snapshot(): TaskSnapshot = TaskSnapshot(
            taskId = taskId,
            seq = eventSeq.get(),
            state = phase,
            fileName = fileName,
            totalBytes = totalBytes,
            receivedBytes = table.receivedBytes(),
            speedBps = if (phase == DownloadPhase.DOWNLOADING) speedBps else 0L,
            chunksDone = table.doneCount(),
            chunksTotal = table.totalCount(),
            sources = sources.map { it.snapshot() },
            verifyState = runCatching { VerifyState.valueOf(control.verifyState) }
                .getOrElse { VerifyState.NONE },
            rangesSupported = control.ranges,
            degraded = control.degraded,
            error = error,
            // N-DL-002 U1：速度 EWMA > 0 且仍在下载才给 ETA，其余一律 null
            etaMs = if (phase == DownloadPhase.DOWNLOADING && speedBps > 0L) {
                (totalBytes - table.receivedBytes()).coerceAtLeast(0L) * 1000L / speedBps
            } else {
                null
            },
            activeSources = sources.count { !it.dead },
        )
    }

    private val tasks = ConcurrentHashMap<String, TaskHandle>()

    private val _snapshots = MutableStateFlow<List<TaskSnapshot>>(emptyList())
    val snapshots: StateFlow<List<TaskSnapshot>> = _snapshots.asStateFlow()

    private val changeSignal = Channel<Unit>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        // 快照泵：phase 变化 / 块边界推进即发信号；节流重建快照并刷新速度
        // EWMA（FR-012 进度事件节流 ≥500ms）。
        scope.launch {
            while (true) {
                changeSignal.receive()
                var more = true
                while (more) {
                    delay(SNAPSHOT_THROTTLE_MS)
                    more = changeSignal.tryReceive().isSuccess
                }
                val now = System.currentTimeMillis()
                tasks.values.forEach { it.tickSpeed(now) }
                publish()
            }
        }
    }

    // ── 对外 API ────────────────────────────────────────────────────────

    /** 冷启重建任务清单：控制文件扫描 → COMPLETED / PAUSED / FAILED 三态落座。 */
    fun restoreFromDisk(): List<TaskSnapshot> {
        dataDir.mkdirs()
        ControlFileStore.listControlFiles(dataDir).forEach { file ->
            val outName = file.name.removeSuffix(ControlFileStore.CONTROL_SUFFIX)
            try {
                val control = ControlFileStore.load(file)
                if (tasks.containsKey(control.taskId)) return@forEach
                val partFile = ControlFileStore.partFile(dataDir, control.outName)
                val finalFile = ControlFileStore.finalFile(dataDir, control.outName)
                val partUsable = partFile.exists() && partFile.length() == control.total
                val finished = finalFile.exists()

                var effective = control
                var phase = DownloadPhase.PAUSED
                when {
                    finished -> {
                        phase = DownloadPhase.COMPLETED
                        // 崩溃窗口（改名后未及持久化）：无校验依据的完成件
                        // 如实降级 UNVERIFIED，绝不冒充校验通过（FR-009）。
                        if (effective.verifyState == VerifyState.NONE.name) {
                            effective = effective.copy(verifyState = VerifyState.UNVERIFIED.name)
                            runCatching { ControlFileStore.write(dataDir, effective) }
                        }
                    }
                    partUsable -> Unit
                    else -> {
                        // 数据文件缺失：控制文件仍是真值，但字节没了 ——
                        // 块表清零全量重下 + degraded 告警（FR-004 降级语义）
                        effective = effective.copy(
                            degraded = true,
                            seq = control.seq + 1,
                            updatedAt = System.currentTimeMillis(),
                            chunks = ControlFileStore.toSpanJson(
                                ControlFileStore.fromSpanJson(control.chunks).map {
                                    ChunkSpan(it.start, it.endInclusive, ChunkState.PENDING, it.start)
                                },
                            ),
                        )
                        runCatching { ControlFileStore.write(dataDir, effective) }
                    }
                }
                val handle = TaskHandle(
                    taskId = effective.taskId,
                    spec = TaskSpec(effective.url, effective.mirrors, effective.outName, null),
                    control = effective,
                    table = ChunkTable.fromPersisted(
                        ControlFileStore.fromSpanJson(effective.chunks),
                        effective.total,
                    ),
                    partFile = partFile,
                    phase = phase,
                    sources = ArrayList(),
                    probed = true,
                )
                tasks[handle.taskId] = handle
            } catch (e: ControlFileException) {
                // 坏控制文件：不猜进度（fail-closed）—— FAILED 占位可删，人话回执
                val placeholder = brokenControl(outName)
                val handle = TaskHandle(
                    taskId = placeholder.taskId,
                    spec = TaskSpec(url = placeholder.url),
                    control = placeholder,
                    table = ChunkTable.fromPersisted(
                        listOf(ChunkSpan(0L, 0L, ChunkState.PENDING, 0L)), 1L,
                    ),
                    partFile = ControlFileStore.partFile(dataDir, outName),
                    phase = DownloadPhase.FAILED,
                    sources = ArrayList(),
                    probed = true,
                ).also { it.error = e.message }
                tasks[handle.taskId] = handle
            }
        }
        // N-DL-007：冷启即入配额账 —— 历史完成件超配额时按 LRU 清最旧的（保护在途 / 暂停任务）
        enforceQuotaInternal(protectTaskId = null)
        publish()
        return _snapshots.value
    }

    /** 新建任务（QUEUED 起，立即开跑；参数错误直接抛给 UI，不落任务表）。 */
    fun submit(spec: TaskSpec): TaskSnapshot {
        require(spec.url.isNotBlank()) { "下载地址不能为空" }
        dataDir.mkdirs()
        val taskId = UUID.randomUUID().toString()
        val placeholderName = "pending-${taskId.take(8)}"
        val placeholder = ControlFileStore.ControlFileV1(
            ver = ControlFileStore.FORMAT,
            seq = 0L,
            taskId = taskId,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            url = spec.url,
            mirrors = spec.mirrors,
            outName = placeholderName,
            total = 1L,
            chunkSize = 1L,
            chunks = listOf(ControlFileStore.ChunkSpanJson(0L, 0L, "pending", 0L)),
        )
        val handle = TaskHandle(
            taskId = taskId,
            spec = spec,
            control = placeholder,
            table = ChunkTable.fromPersisted(listOf(ChunkSpan(0L, 0L, ChunkState.PENDING, 0L)), 1L),
            partFile = ControlFileStore.partFile(dataDir, placeholderName),
            phase = DownloadPhase.QUEUED,
            sources = ArrayList(),
        )
        tasks[taskId] = handle
        handle.eventSeq.incrementAndGet()
        signalChange()
        startJob(handle)
        return handle.snapshot()
    }

    fun pause(taskId: String): Boolean = withHandle(taskId) { h ->
        if (h.phase.isActive) {
            h.pauseRequested = true
            closeOpenResponses(h)
            true
        } else {
            false
        }
    }

    fun resume(taskId: String): Boolean = withHandle(taskId) { h ->
        if (h.phase == DownloadPhase.PAUSED || h.phase == DownloadPhase.CANCELED) {
            if (h.spec.url == "about:blank") return@withHandle false
            h.pauseRequested = false
            h.cancelRequested = false
            startJob(h)
            true
        } else {
            false
        }
    }

    /**
     * N-DL-002 U5：为冷启恢复 / 续传任务重新注入索引期望值。
     * 期望值属「索引信任」不属下载进度，故不写进 abyssdl-v1 控制文件
     * （避免格式升级破坏存量任务）；宿主在 resume 前调用即可恢复强校验。
     */
    fun setExpectedSha(taskId: String, sha256: String?): Boolean = withHandle(taskId) { h ->
        h.spec = h.spec.copy(sha256 = sha256)
        true
    }

    fun cancel(taskId: String): Boolean = withHandle(taskId) { h ->
        if (h.phase.isActive) {
            h.cancelRequested = true
            closeOpenResponses(h)
            true
        } else {
            false
        }
    }

    /** 删除任务：停协程 + 清 .part / 控制文件 / 成品（FR-016）。 */
    fun delete(taskId: String): Boolean = withHandle(taskId) { h ->
        h.cancelRequested = true
        h.deleted = true
        closeOpenResponses(h)
        tasks.remove(taskId)
        // 文件清理尽力而为（占位任务可能根本没有 .part），任务行移除即成功
        runCatching { h.partFile.delete() }
        runCatching { ControlFileStore.controlFile(dataDir, h.fileName).delete() }
        runCatching { ControlFileStore.finalFile(dataDir, h.fileName).delete() }
        publish()
        true
    }

    /** 成品文件（COMPLETED 任务交付物；FileProvider 分享 / 打开用，FR-016）。 */
    fun completedFile(taskId: String): File? =
        tasks[taskId]?.let { h ->
            if (h.phase == DownloadPhase.COMPLETED) {
                val file = ControlFileStore.finalFile(dataDir, h.fileName).takeIf { it.exists() }
                // N-DL-007：打开 / 分享 / 安装都算「最近使用」—— 让 LRU 淘汰避开刚用过的成品
                if (file != null) h.lastAccessAt = System.currentTimeMillis()
                file
            } else {
                null
            }
        }

    /** 任意任务是否活跃（前台服务存活判定，FR-014）。 */
    fun hasActiveTask(): Boolean = tasks.values.any { it.phase.isActive }

    // ── 任务主流程 ──────────────────────────────────────────────────────

    private fun startJob(handle: TaskHandle) {
        handle.job?.cancel()
        handle.job = scope.launch {
            runCatching { taskMain(handle) }
                .onFailure { e ->
                    // 取消不是失败（结构化并发纪律）：resume 的 startJob 会先
                    // cancel 仍在收尾（终态持久化 / IO 挂起点）的旧 job —— 旧
                    // job 的 CancellationException 若被这里吞成 failTask(FAILED)，
                    // 会毒化刚被 resume 重新拉起新 job 的任务（worker 见
                    // error != null 即退出 → 续传任务莫名 FAILED，main CI
                    // #48252892785 实证 flaky：取消后继续偶发失败）。取消
                    // 原样上抛，不冒充任务失败。
                    if (e is CancellationException) throw e
                    // 兜底：任何未分类异常 → 任务失败（人话），绝不静默吞掉
                    failTask(handle, humanError(e))
                }
        }
    }

    private suspend fun taskMain(handle: TaskHandle) {
        setPhase(handle, DownloadPhase.PROBING)

        if (!handle.probed) {
            probeAndPlan(handle)
        } else if (!handle.partFile.exists() || handle.partFile.length() != handle.control.total) {
            // 恢复任务但数据文件缺失 / 长度不符：字节不可信（截断 / 篡改）——
            // 预分配 + 块表清零全量重下（FR-004 降级语义，不当作真值）
            handle.controlMutex.withLock {
                withContext(ioDispatcher) { preallocate(handle.partFile, handle.control.total) }
                handle.table.resetAll()
                handle.control = handle.control.copy(degraded = true)
            }
        }

        // 源清单重建（恢复任务：主源 + 控制文件里准入过的镜像）
        if (handle.sources.isEmpty()) {
            handle.sources.add(SourceState(handle.control.url))
            handle.control.mirrors.forEach { handle.sources.add(SourceState(it)) }
        }

        setPhase(handle, DownloadPhase.DOWNLOADING)

        // N-DL-002 U3：多镜像时把分片摊到更多连接，但受 maxThreads 与
        // perSourceConnections 双重约束（反代按连接整形，虚增线程只会惊群）。
        val threads = if (handle.control.ranges) effectiveThreads(handle) else 1
        // N-DL-005：任务限速桶 = 手动配置与设备场景限速取更严者；登记到活跃表，
        // 场景切换时就地改速率（updateBps），不打断在途连接。
        val taskLimiter = RateLimiter(effectiveTaskBps)
        activeTaskLimiters.add(taskLimiter)
        try {
            coroutineScope {
                repeat(threads) { workerId ->
                    launch { workerLoop(handle, workerId, taskLimiter) }
                }
            }
        } finally {
            activeTaskLimiters.remove(taskLimiter)
        }

        when {
            handle.cancelRequested -> {
                handle.table.releaseAllInflight()
                handle.error = null
                // 终态持久化先于相位发布（N-DL-001 §0.3，与 COMPLETED 同纪律）：
                // 快照可见 CANCELED 时控制文件必已落盘；旧 job 在相位发布后
                // 只剩非挂起收尾 —— resume 的 startJob cancel 旧 job 不会再
                // 打断终态持久化（取消异常毒化新任务的竞态窗口收口）。
                persistControl(handle)
                setPhase(handle, DownloadPhase.CANCELED)
            }
            handle.pauseRequested -> {
                handle.table.releaseAllInflight()
                persistControl(handle)
                setPhase(handle, DownloadPhase.PAUSED)
            }
            handle.error != null -> {
                persistControl(handle)
                setPhase(handle, DownloadPhase.FAILED)
            }
            else -> verifyCompletion(handle) // 终态持久化已在内部先于 COMPLETED 发布
        }
        signalChange()
    }

    /** 探测 + 长度准入 + 块规划 + 双文件初始化（FR-002/003/004/007）。 */
    private suspend fun probeAndPlan(handle: TaskHandle) {
        val spec = handle.spec
        // N-DL-002 U7：主源 + 全镜像**并发**探测（旧实现串行，最坏
        // N × 15s 连接超时才进下载页）。总耗时 = 最慢一个探测的超时，
        // 与 core:update/MirrorLatencyProbe.probeAll 同构。
        val (main, mirrorProbes) = coroutineScope {
            val mainDeferred = async {
                withContext(ioDispatcher) {
                    runCatching { RangeProbe.probe(transport, spec.url, spec.hostGuard) }
                        .getOrElse { throw IllegalStateException("探测失败：${humanError(it)}", it) }
                }
            }
            val mirrorDeferred = spec.mirrors.map { mirror ->
                async {
                    mirror to withContext(ioDispatcher) {
                        runCatching { RangeProbe.probe(transport, mirror, spec.hostGuard) }.getOrNull()
                    }
                }
            }
            mainDeferred.await() to mirrorDeferred.awaitAll()
        }

        // 多源长度一致性准入（FR-003）：长度不一致的镜像记录原因并忽略
        val admitted = ArrayList<String>()
        val sources = ArrayList<SourceState>()
        // N-DL-002 U6：先验吞吐只影响首轮选源权重，首块成功后被真实 EWMA 覆盖
        sources.add(SourceState(spec.url).also { it.ewmaBps = spec.priorBps[spec.url] ?: 0L })
        for ((mirror, probe) in mirrorProbes) {
            if (probe != null && probe.totalBytes == main.totalBytes) {
                admitted.add(mirror)
                sources.add(SourceState(mirror).also { it.ewmaBps = spec.priorBps[mirror] ?: 0L })
            } else {
                // 准入失败为「源本身不适用」：failedAt 保持 0，不参与半开复活
                sources.add(SourceState(mirror).also {
                    it.dead = true
                    it.rejectReason = "长度不一致或探测失败"
                })
            }
        }
        handle.sources.clear()
        handle.sources.addAll(sources)

        val fileName = spec.fileNameOverride
            ?: main.suggestedName
            ?: "download-${handle.taskId.take(8)}"
        val chunkSize = if (main.ranged) {
            ChunkPlanner.chunkSize(main.totalBytes, config.threads)
        } else {
            main.totalBytes
        }
        val spans = if (main.ranged) {
            ChunkPlanner.spans(main.totalBytes, chunkSize)
        } else {
            ChunkPlanner.singleSpan(main.totalBytes)
        }

        // 强校验清单与块边界对齐（FR-009 ①：错位即拒收，fail-closed）
        val shaList = spec.chunkSha256s
        if (shaList != null && shaList.size != spans.size) {
            throw IllegalStateException("SHA-256 清单与块边界不符")
        }

        handle.controlMutex.withLock {
            handle.control = ControlFileStore.ControlFileV1(
                ver = ControlFileStore.FORMAT,
                seq = handle.control.seq + 1,
                taskId = handle.taskId,
                createdAt = handle.control.createdAt,
                updatedAt = System.currentTimeMillis(),
                url = spec.url,
                mirrors = admitted,
                outName = fileName,
                total = main.totalBytes,
                etag = main.etag,
                lastModified = main.lastModified,
                ranges = main.ranged,
                chunkSize = chunkSize,
                chunks = ControlFileStore.toSpanJson(spans),
                wholeFileSha256 = null,
                verifyState = VerifyState.NONE.name,
            )
            withContext(ioDispatcher) {
                // 占位 part 清理 + 正式预分配 + 控制文件首写
                handle.partFile.delete()
                val partFile = ControlFileStore.partFile(dataDir, fileName)
                preallocate(partFile, main.totalBytes)
                ControlFileStore.write(dataDir, handle.control)
                handle.partFile = partFile
            }
            handle.table = ChunkTable.fromPersisted(spans, main.totalBytes)
            handle.probed = true
        }
        handle.eventSeq.incrementAndGet()
        signalChange()
    }

    // ── worker ─────────────────────────────────────────────────────────

    /**
     * N-DL-003：领块 —— 无 PENDING 时尝试工作窃取（从剩余最多的 INFLIGHT 块
     * 切走一半尾段），把「一个慢源拖尾块让其余连接干等」的尾延迟摊给空闲 worker。
     * 窃取不改变控制文件结构（块表本就持久化任意切分），故 abyssdl-v1 零改动。
     */
    private fun claimOrSteal(handle: TaskHandle): Int? {
        handle.table.claim()?.let { return it }
        if (!canSteal(handle)) return null
        handle.table.stealTail(config.stealMinTailBytes) ?: return null
        // 切出的 PENDING 块紧跟受害者；被并发 worker 抢先领走时返回 null 回外层轮询
        return handle.table.claim()
    }

    /** 窃取闸门：开关 / 是否 Range / 是否强校验清单 / 块数翻倍上限（防碎片化）。 */
    private fun canSteal(handle: TaskHandle): Boolean {
        if (config.stealMinTailBytes <= 0L) return false
        if (!handle.control.ranges) return false
        if (handle.spec.chunkSha256s != null) return false
        val chunkSize = handle.control.chunkSize.coerceAtLeast(1L)
        val total = handle.control.total
        val nominal = (total + chunkSize - 1) / chunkSize
        return handle.table.totalCount() < nominal * 2
    }

    private suspend fun workerLoop(handle: TaskHandle, workerId: Int, taskLimiter: RateLimiter) {
        val raf = RandomAccessFile(handle.partFile, "rw")
        val channel = raf.channel
        try {
            while (true) {
                if (handle.cancelRequested || handle.pauseRequested || handle.error != null) return
                // N-DL-002 U4：冷却到期先做半开复活，再判「全源死亡」——
                // 长任务里镜像恢复后能重新入场，且不会立刻判任务失败。
                reviveSourcesIfDue(handle)
                val anyAlive = handle.sources.any { !it.dead }
                if (!anyAlive) {
                    failTask(handle, "全部下载源均不可用")
                    return
                }
                val source = pickSource(handle)
                if (source == null) {
                    // 活源全在连接上限上 —— 让位等一拍再试（不判死，FR-007）
                    delay(PICK_SOURCE_BACKOFF_MS)
                    continue
                }
                val index = claimOrSteal(handle)
                if (index == null) {
                    // N-DL-003：本 worker 无块可领 —— 若有在途块（可能是慢源上的
                    // 尾块），留场轮询等待窃取机会（每次 50ms），绝不提前退场把
                    // 慢块拖成单连接；在途块归零即证明全任务收口，正常退出。
                    if (handle.table.hasInflight()) {
                        delay(STEAL_POLL_MS)
                        continue
                    }
                    return
                }
                val generation = handle.generation
                val chunkDone = downloadChunk(handle, source, index, channel, taskLimiter)
                if (!chunkDone) {
                    // 块被放弃（暂停/取消/换源）：归还。代际已变（全量重下）
                    // 时跳过 —— 块已被 resetAll 归还，且可能被其他 worker
                    // 重新认领，误降级会打断新主。
                    if (handle.generation == generation) {
                        handle.table.releaseInflight(index)
                    }
                } else {
                    // N-DL-004：块成功后才评估自适应块大小（此时 EWMA 有真值）
                    maybeAdaptChunk(handle)
                }
            }
        } finally {
            runCatching { channel.close() }
            runCatching { raf.close() }
        }
    }

    /**
     * 下载一块（块内续传 + 分类重试 + 逐缓冲取消检查）。
     * @return true = 块完成（已 markDone）；false = 块被放弃（调用方归还）。
     */
    private suspend fun downloadChunk(
        handle: TaskHandle,
        source: SourceState,
        index: Int,
        channel: FileChannel,
        taskLimiter: RateLimiter,
    ): Boolean {
        var connectAttempt = 0
        var forbiddenAttempt = 0
        val generation = handle.generation
        source.inFlight++
        try {
            while (true) {
                if (handle.cancelRequested || handle.pauseRequested) return false
                // N-DL-002 U8b（Flaky 修复）：代际守卫 —— 全量重下发号后，旧代
                // worker 不得再领命重试（旧实现在此缺守卫：旧代 206 流中被
                // resetAll 打断 → advance 抛 ISE → classify 兜底 CONNECT →
                // 重试读到的已是 PENDING 块 → 再抛 ISE → 八次耗尽 FAIL_TASK，
                // 即 CI 偶发的「ETag 重校验」红灯；守卫后旧代直切放弃，新代
                // worker 领新块，任务确定性收敛）。
                if (generation != handle.generation) return false
                var span = handle.table.spanAt(index)
                // 非 Range 单连接模式：服务端只从头给 —— 续传位不可信，归零
                if (!handle.control.ranges && span.pos != span.start) {
                    handle.table.resetPos(index)
                    span = span.copy(pos = span.start)
                }
                var pos = span.pos
                val ifRange = handle.control.etag ?: handle.control.lastModified
                val attemptStart = System.currentTimeMillis()
                try {
                    val response = withContext(ioDispatcher) {
                        val guard = handle.spec.hostGuard
                        if (guard != null && transport is GuardedHttpRangeTransport) {
                            // U12：守卫型传输把校验带进重定向链内部
                            transport.get(
                                url = source.url,
                                rangeStart = if (handle.control.ranges) pos else null,
                                rangeEndInclusive = if (handle.control.ranges) span.endInclusive else null,
                                ifRange = if (handle.control.ranges) ifRange else null,
                                guard = guard,
                            )
                        } else {
                            transport.get(
                                url = source.url,
                                rangeStart = if (handle.control.ranges) pos else null,
                                rangeEndInclusive = if (handle.control.ranges) span.endInclusive else null,
                                ifRange = if (handle.control.ranges) ifRange else null,
                            )
                        }
                    }
                    handle.openResponses[response] = true
                    response.use { resp ->
                        if (handle.cancelRequested || handle.pauseRequested) return false
                        val rangeTotal = resp.contentRangeTotal()
                        when {
                            // 206 命中且总长一致（-1 = 无 Content-Range 头，按不判死处理）
                            resp.statusCode == 206 &&
                                (rangeTotal == -1L || rangeTotal == handle.control.total) -> Unit

                            // 206 但总长不一致：该源立即失效（上游 FR-DL-05）
                            resp.statusCode == 206 -> throw DownloadTransportException(
                                kind = DownloadErrorKind.LENGTH_MISMATCH,
                                statusCode = 206,
                                message = "206总长不一致",
                            )

                            // 200 = 内容变更（If-Range 未命中）→ 全量重下（FR-006）
                            resp.statusCode == 200 && handle.control.ranges -> {
                                // N-DL-002 U8：吸收新响应的校验器。旧实现只清块表，
                                // control.etag 仍是旧值 → 重下继续带旧 If-Range，
                                // 可能反复 200 / 反复全量重下。
                                restartTask(handle, resp.etag(), resp.lastModified())
                                return false
                            }

                            // 单连接模式的正常 200
                            resp.statusCode == 200 -> Unit

                            else -> throw DownloadTransportException(
                                kind = RangeProbe.kindOf(resp.statusCode),
                                statusCode = resp.statusCode,
                                message = "HTTP ${resp.statusCode}",
                            )
                        }
                        val body = resp.body ?: throw IOException("响应无 body")
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            if (handle.cancelRequested || handle.pauseRequested) return false
                            // N-DL-002 U9：读 + 定长写合并进一次 IO 切换（旧实现每
                            // 缓冲两次 withContext；16KiB 时每 MB 约 128 次无谓调度）。
                            val n = withContext(ioDispatcher) {
                                val read = body.read(buffer)
                                if (read > 0) channel.write(ByteBuffer.wrap(buffer, 0, read), pos)
                                read
                            }
                            if (n < 0) break
                            if (n == 0) continue
                            if (handle.cancelRequested || handle.pauseRequested) return false
                            // N-DL-002 U8b（Flaky 修复）：读后写前代际守卫 ——
                            // 旧代 worker 的 body 读阻塞期间发号（200 重下）
                            // 时，读返回后立即放弃，不再对已被 resetAll 归还
                            // 的 PENDING 块 advance（否则 ISE 走 CONNECT 退避
                            // 风暴）。与重试循环顶守卫双保险：即使守卫与发号
                            // 之间存在极窄窗口，恢复路径也在下一轮退出。
                            if (generation != handle.generation) return false
                            // 令牌按已读字节结算；下一轮读前必然先过桶，稳态与
                            // 旧「读后限速」等价，且 TCP 背压不会被写盘放大。
                            taskLimiter.acquire(n)
                            globalLimiter.acquire(n)
                            // N-DL-003：尾段被空闲 worker 切走后，本 worker 的写前缀
                            // 会越过新边界 —— TRUNCATED 不是错误，而是「本块剩余
                            // 区间已让出」：若已连续写到新边界即钳位收口，绝不抛
                            // 异常打断在途连接（否则会退避重试甚至误判源失效）。
                            when (handle.table.tryAdvance(index, n.toLong())) {
                                ChunkTable.AdvanceResult.ADVANCED -> pos += n
                                ChunkTable.AdvanceResult.TRUNCATED -> {
                                    if (generation != handle.generation) return false
                                    if (handle.table.markShortenedDone(index, pos + n)) {
                                        onChunkSuccess(handle, source, handle.table.spanAt(index), attemptStart)
                                        maybePersist(handle)
                                        return true
                                    }
                                    throw IOException("块被切尾但未覆盖新边界")
                                }
                                ChunkTable.AdvanceResult.REJECTED -> {
                                    // 块已非 INFLIGHT（代际重置 / 被让出）：放弃本次认领
                                    return false
                                }
                            }
                        }
                        // 连接提前中断：块没读满（FR-010 ② 的前置收口）
                        if (pos != span.endInclusive + 1) {
                            throw IOException("连接中断于${pos - span.start}/${span.length}")
                        }
                        // 代际校验：全量重下发号后旧数据不得 markDone
                        if (generation != handle.generation) return false
                        // 强校验（FR-009 ①）：逐块 SHA-256，坏块只重取本块
                        val expected = handle.spec.chunkSha256s
                        if (expected != null) {
                            val digest = withContext(ioDispatcher) { digestChunk(channel, span) }
                            if (!digest.equals(expected[index], ignoreCase = true)) {
                                throw IOException("块 SHA-256 不匹配")
                            }
                        }
                        handle.table.markDone(index)
                        onChunkSuccess(handle, source, span, attemptStart)
                        maybePersist(handle)
                        return true
                    }
                } catch (e: Exception) {
                    if (handle.cancelRequested || handle.pauseRequested) return false
                    val kind = classify(e)
                    val attempt = if (kind == DownloadErrorKind.FORBIDDEN) forbiddenAttempt else connectAttempt
                    val plan = RetryPolicy.decide(kind, attempt, random, config.backoffBaseMs)
                    when (plan.decision) {
                        RetryPolicy.Decision.PROPAGATE_CANCEL -> return false

                        RetryPolicy.Decision.RETRY_SAME_SOURCE -> {
                            if (kind == DownloadErrorKind.FORBIDDEN) forbiddenAttempt++ else connectAttempt++
                            delay(plan.backoffMs)
                        }

                        RetryPolicy.Decision.RETRY_OTHER_SOURCE -> {
                            if (plan.sourceDead) killSource(source, plan.reason ?: "源失效")
                            return false
                        }

                        RetryPolicy.Decision.FAIL_TASK -> {
                            failTask(handle, plan.reason ?: humanError(e))
                            return false
                        }
                    }
                }
            }
        } finally {
            source.inFlight--
        }
    }

    /** 块成功：EWMA 吞吐更新 + 连续成功 8 次清零失败衰减（FR-011）。 */
    private fun onChunkSuccess(handle: TaskHandle, source: SourceState, span: ChunkSpan, attemptStart: Long) {
        val elapsed = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L)
        val inst = span.length * 1000L / elapsed
        source.ewmaBps = if (source.ewmaBps == 0L) inst else (source.ewmaBps * 2 + inst) / 3
        source.successStreak++
        if (source.successStreak >= SUCCESS_STREAK_RESET) {
            source.health = 1.0
        }
        handle.eventSeq.incrementAndGet()
        signalChange()
    }

    /** 加权选源：weight = ewma × health；每源连接上限过滤（FR-007 / FR-011）。 */
    private fun pickSource(handle: TaskHandle): SourceState? {
        val candidates = handle.sources.filter {
            !it.dead && it.inFlight < config.perSourceConnections
        }
        if (candidates.isEmpty()) return null
        val weights = candidates.map { s ->
            maxOf(s.ewmaBps, 1L).toDouble() * s.health.coerceAtLeast(MIN_HEALTH)
        }
        val total = weights.sum()
        if (total <= 0.0) return candidates.first()
        var pick = random.nextDouble(total)
        for (i in candidates.indices) {
            pick -= weights[i]
            if (pick <= 0.0) return candidates[i]
        }
        return candidates.last()
    }

    /** FR-006：200 → 块表清零 + 代际 +1（全量重下，绝不拼接新旧字节）。 */
    private suspend fun restartTask(
        handle: TaskHandle,
        etag: String? = null,
        lastModified: String? = null,
    ) {
        handle.controlMutex.withLock {
            handle.generation++
            handle.table.resetAll()
            handle.control = handle.control.copy(
                // N-DL-002 U8：以触发 200 的新响应的校验器为准；两者皆无则清空，
                // 后续不带 If-Range 直接请求 206，避免旧 validator 反复触发重启。
                etag = etag,
                lastModified = lastModified,
                degraded = true,
                seq = handle.control.seq + 1,
                updatedAt = System.currentTimeMillis(),
            )
            if (!handle.deleted) {
                withContext(ioDispatcher) { ControlFileStore.write(dataDir, handle.control) }
            }
        }
        handle.eventSeq.incrementAndGet()
        signalChange()
    }

    private fun killSource(source: SourceState, reason: String) {
        // N-DL-002 U4：FR-011 注释承诺的「失败衰减」此前从未落地，health 恒 1.0
        // → 加权选源实际只由 ewma 决定；补齐衰减并写入半开复活计时基准。
        source.health = (source.health * config.healthDecay).coerceAtLeast(MIN_HEALTH)
        source.dead = true
        source.rejectReason = reason
        source.successStreak = 0
        source.failedAt = System.currentTimeMillis()
    }

    /** N-DL-002 U4：冷却到期的死源以最低健康度半开复活（一次只放一个，防惊群）。 */
    private fun reviveSourcesIfDue(handle: TaskHandle) {
        if (config.reviveCooldownMs <= 0L) return
        val now = System.currentTimeMillis()
        val revived = handle.sources.any { it.revive(now, config.reviveCooldownMs, MIN_HEALTH) }
        if (revived) {
            handle.eventSeq.incrementAndGet()
            signalChange()
        }
    }

    /**
     * N-DL-004：按实测吞吐自适应重切「尾部待领区」（合并偏小的待领块 / 拆开偏大的）。
     *
     *  - 目标块长 = clamp(单连接实测吞吐 × [TARGET_CHUNK_SECONDS], MIN_SPLIT, MAX_CHUNK)：
     *    快链块变大（请求与落盘次数少），慢链块变小（尾块粒度细、失败重取代价低）；
     *  - 只动 PENDING 尾段：[ChunkTable.resliceTail] 不碰 INFLIGHT/DONE 的槽索引；
     *  - 25% 迟滞：目标与上次实际目标偏差不足 25% 不重切（防 EWMA 抖动来回切）；
     *  - 闸门与窃取一致：Range ∧ 无强校验清单（切边界会让逐块哈希索引错位）；
     *  - `config.adaptiveChunk = false` 一键关回静态块大小。
     */
    private fun maybeAdaptChunk(handle: TaskHandle) {
        if (!config.adaptiveChunk) return
        if (!handle.control.ranges) return
        if (handle.spec.chunkSha256s != null) return
        val now = System.currentTimeMillis()
        if (handle.lastAdaptAt in 1..now && now - handle.lastAdaptAt < config.adaptIntervalMs) return
        val agg = handle.sources.filter { !it.dead }.sumOf { it.ewmaBps }
        if (agg <= 0L) return
        val perConn = agg / effectiveThreads(handle).coerceAtLeast(1)
        val raw = (perConn.toDouble() * TARGET_CHUNK_SECONDS).toLong()
        val target = raw.coerceIn(ChunkPlanner.MIN_SPLIT, ChunkPlanner.MAX_CHUNK)
        val prev = handle.lastAdaptTarget
        if (prev > 0L && abs(target - prev) * 4 < prev) return // 波动 < 25%：不折腾
        handle.lastAdaptAt = now
        handle.lastAdaptTarget = target
        if (handle.table.resliceTail(target)) {
            handle.eventSeq.incrementAndGet()
            signalChange()
        }
    }

    /**
     * N-DL-002 U3：worker 数随活源弹性增长，受每源连接数与全局上限双重约束。
     *
     * 单源时保持调用方给定的 threads —— 不得因 perSourceConnections 虚增连接
     * （否则「一个源 1 条连接」的既有语义被改，416 类用例的首请求计数漂移）。
     */
    private fun effectiveThreads(handle: TaskHandle): Int {
        val alive = handle.sources.count { !it.dead }
        if (alive <= 1) return config.threads
        return maxOf(config.threads, alive * config.perSourceConnections)
            .coerceAtMost(config.maxThreads)
    }

    /** 任务失败：置位 + 落终态（幂等；首个错误胜出）。 */
    private fun failTask(handle: TaskHandle, message: String) {
        if (handle.error == null) {
            handle.error = message
            handle.table.releaseAllInflight()
            setPhase(handle, DownloadPhase.FAILED)
        }
    }

    // ── 完成断言（FR-010 三重断言）────────────────────────────────────

    private suspend fun verifyCompletion(handle: TaskHandle) {
        setPhase(handle, DownloadPhase.VERIFYING)

        val coverage = handle.table.coverageOk()
        val bytesOk = handle.table.receivedBytes() == handle.control.total
        val sizeOk = handle.partFile.length() == handle.control.total
        if (!coverage || !bytesOk || !sizeOk) {
            // 不改名、不删 .part、任务失败（上游 FR-DL-07 铁律）
            handle.error = when {
                !coverage -> "完成断言失败：块表覆盖不闭合"
                !bytesOk -> "完成断言失败：字节总量不符"
                else -> "完成断言失败：数据文件长度异常"
            }
            setPhase(handle, DownloadPhase.FAILED)
            return
        }

        handle.controlMutex.withLock {
            // ③ 强校验已在逐块完成；此处收口校验态（三级降级，FR-009）
            // N-DL-002 U5：整文件 SHA-256 一律计算（供签名索引期望值比对与回填）。
            val digest = withContext(ioDispatcher) { digestWholeFile(handle.partFile) }
            val expected = handle.spec.sha256
            if (expected != null && !digest.equals(expected.trim(), ignoreCase = true)) {
                // fail-closed：不改名、不标 COMPLETED、保留 .part 供排查；
                // 如实标 UNVERIFIED，终态控制文件先落盘再发布 FAILED。
                handle.control = handle.control.copy(
                    wholeFileSha256 = digest,
                    verifyState = VerifyState.UNVERIFIED.name,
                    seq = handle.control.seq + 1,
                    updatedAt = System.currentTimeMillis(),
                )
                withContext(ioDispatcher) {
                    if (!handle.deleted) ControlFileStore.write(dataDir, handle.control)
                }
                handle.error = "校验失败：SHA-256 与索引不符，文件已保留未放行"
                setPhase(handle, DownloadPhase.FAILED)
                return
            }
            val verifyState = if (handle.spec.chunkSha256s != null) {
                VerifyState.STRONG
            } else {
                // 自洽校验：整文件 SHA-256 回填控制文件（供复用）
                handle.control = handle.control.copy(wholeFileSha256 = digest)
                VerifyState.SELF_CONSISTENT
            }
            handle.table.markAllVerified()
            handle.control = handle.control.copy(verifyState = verifyState.name)
            withContext(ioDispatcher) {
                if (!handle.deleted) {
                    // fsync 数据文件后原子改名（FR-004：仅完成断言通过才改名）
                    RandomAccessFile(handle.partFile, "rw").use { it.channel.force(true) }
                    val finalFile = ControlFileStore.finalFile(dataDir, handle.fileName)
                    FileMoves.move(handle.partFile, finalFile)
                }
                // 终态持久化先于 COMPLETED 相位发布：快照可见 COMPLETED 时，
                // 控制文件必已是终态（否则冷启 restore 会把节流期的中间态
                // 误判为「改名后未持久化」降级 UNVERIFIED —— CI #561 实证）。
                // 块态必须从内存真值刷新（markAllVerified 后全 VERIFIED）——
                // handle.control.chunks 还是上一次节流持久化的旧快照，直写
                // 会把终态文件落成「verifyState=终态 + 块态=下载中间态」的
                // 自相矛盾体（旧实现靠 taskMain 末尾的 persistControl 补救，
                // 该补写曾把窗口藏在相位发布之后 —— 本轮收口为单次真值落盘）
                if (!handle.deleted) {
                    handle.control = handle.control.copy(
                        seq = handle.control.seq + 1,
                        updatedAt = System.currentTimeMillis(),
                        chunks = ControlFileStore.toSpanJson(handle.table.toSpans()),
                    )
                    ControlFileStore.write(dataDir, handle.control)
                }
            }
        }
        handle.error = null
        setPhase(handle, DownloadPhase.COMPLETED)
        // N-DL-007：完成即入配额账 —— 超限按 LRU 清最久未用的旧完成件（保护本任务与活跃任务）
        if (!handle.deleted) {
            withContext(ioDispatcher) { enforceQuotaInternal(protectTaskId = handle.taskId) }
        }
    }

    // ── N-DL-007：容量配额与 LRU 清理 ────────────────────────────────────

    /**
     * 按配额清理已完成产物（调用方保证已切到 IO 线程或处于冷启单线程段）。
     * 返回清理条数；`protectTaskId` = 刚完成的那个任务（绝不立刻删自己）。
     */
    private fun enforceQuotaInternal(protectTaskId: String?): Int {
        val quota = quotaBytes
        if (quota <= 0L) return 0
        val completed = tasks.values.filter { it.phase == DownloadPhase.COMPLETED && !it.deleted }
        val entries = completed.mapNotNull { h ->
            val file = ControlFileStore.finalFile(dataDir, h.fileName)
            if (!file.exists()) return@mapNotNull null
            QuotaPolicy.QuotaEntry(
                taskId = h.taskId,
                bytes = file.length(),
                lastUsedAt = maxOf(h.control.updatedAt, h.lastAccessAt),
            )
        }
        // 在途 / 暂停 / 失败的 .part 计入占用但不可清理（不把用户未完成的进度清掉）
        val fixedBytes = tasks.values
            .filter { it.phase != DownloadPhase.COMPLETED && !it.deleted }
            .sumOf { h ->
                ControlFileStore.partFile(dataDir, h.fileName).takeIf { it.exists() }?.length() ?: 0L
            }
        val protectedIds = buildSet {
            tasks.values.filter { it.phase.isActive }.forEach { add(it.taskId) }
            protectTaskId?.let { add(it) }
        }
        val victims = QuotaPolicy.evictions(entries, fixedBytes, quota, protectedIds)
        victims.forEach { id ->
            val h = tasks.remove(id) ?: return@forEach
            h.deleted = true
            h.cancelRequested = true
            runCatching { ControlFileStore.finalFile(dataDir, h.fileName).delete() }
            runCatching { ControlFileStore.partFile(dataDir, h.fileName).delete() }
            runCatching { ControlFileStore.controlFile(dataDir, h.fileName).delete() }
        }
        if (victims.isNotEmpty()) publish()
        return victims.size
    }

    // ── 持久化 / 杂项 ─────────────────────────────────────────────────

    /** 节流写控制文件（每块 done 触发，2s 内合并；终态前必写）。 */
    private suspend fun maybePersist(handle: TaskHandle) {
        val now = System.currentTimeMillis()
        if (now - handle.lastPersistAt >= PERSIST_THROTTLE_MS) {
            // N-DL-002 U10：控制文件是真值，先刷数据再落控制文件。否则掉电后
            // 控制文件记 DONE、.part 字节还在 page cache —— 恢复出「长度对、
            // 内容空洞」的假进度，且无逐块强校验时根本发现不了。
            val synced = withContext(ioDispatcher) {
                runCatching {
                    RandomAccessFile(handle.partFile, "rw").use { it.channel.force(false) }
                }.isSuccess
            }
            // fsync 失败就跳过本次写盘，绝不写一个超前于数据的控制文件
            if (synced) {
                handle.lastPersistAt = now
                persistControl(handle)
            }
        }
    }

    private suspend fun persistControl(handle: TaskHandle) {
        if (handle.deleted) return
        handle.controlMutex.withLock {
            if (handle.deleted) return
            val control = handle.control.copy(
                seq = handle.control.seq + 1,
                updatedAt = System.currentTimeMillis(),
                chunks = ControlFileStore.toSpanJson(handle.table.toSpans()),
            )
            handle.control = control
            withContext(ioDispatcher) { ControlFileStore.write(dataDir, control) }
        }
    }

    private fun closeOpenResponses(handle: TaskHandle) {
        handle.openResponses.keys.forEach { runCatching { it.close() } }
        handle.openResponses.clear()
    }

    private fun setPhase(handle: TaskHandle, phase: DownloadPhase) {
        handle.phase = phase
        handle.eventSeq.incrementAndGet()
        // 相位迁移即时发布（快照泵只节流进度刻度）：暂停 / 继续 / 终态的
        // UI 反馈不等 500ms 节流窗，也消除 resume 后读到旧终态的竞态窗口。
        publish()
        signalChange()
    }

    private fun signalChange() {
        changeSignal.trySend(Unit)
    }

    private fun publish() {
        _snapshots.value = tasks.values
            .sortedByDescending { it.control.updatedAt }
            .map { it.snapshot() }
    }

    private inline fun <T> withHandle(taskId: String, block: (TaskHandle) -> T): T =
        tasks[taskId]?.let(block) ?: throw IllegalArgumentException("任务不存在")

    private fun classify(e: Throwable): DownloadErrorKind = when (e) {
        is DownloadTransportException -> e.kind
        is IOException -> DownloadErrorKind.CONNECT
        else -> DownloadErrorKind.CONNECT
    }

    private fun humanError(e: Throwable): String = when (e) {
        is DownloadTransportException -> "HTTP ${e.statusCode}"
        is ControlFileException -> e.message ?: "控制文件损坏"
        is IllegalStateException -> e.message ?: "任务初始化失败"
        else -> e.message?.take(60) ?: e.javaClass.simpleName
    }

    private fun preallocate(file: File, totalBytes: Long) {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { it.setLength(totalBytes) }
    }

    private fun digestChunk(channel: FileChannel, span: ChunkSpan): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteBuffer.allocate(DIGEST_BUFFER_BYTES)
        var pos = span.start
        while (pos <= span.endInclusive) {
            buffer.clear()
            val limit = minOf(span.endInclusive - pos + 1, DIGEST_BUFFER_BYTES.toLong()).toInt()
            buffer.limit(limit)
            channel.read(buffer, pos)
            md.update(buffer.array(), 0, limit)
            pos += limit
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun digestWholeFile(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DIGEST_BUFFER_BYTES)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (n > 0) md.update(buffer, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** 坏控制文件的占位模型（仅承载文件名与人话错误，不参与下载）。 */
    private fun brokenControl(outName: String): ControlFileStore.ControlFileV1 =
        ControlFileStore.ControlFileV1(
            ver = ControlFileStore.FORMAT,
            seq = 0L,
            taskId = UUID.randomUUID().toString(),
            createdAt = 0L,
            updatedAt = 0L,
            url = "about:blank",
            mirrors = emptyList(),
            outName = outName,
            total = 1L,
            chunkSize = 1L,
            chunks = listOf(ControlFileStore.ChunkSpanJson(0L, 0L, "pending", 0L)),
            degraded = true,
        )

    companion object {
        /** N-DL-002 U9：64 KiB（原 16 KiB）—— 减少系统调用与令牌桶结算次数。 */
        const val BUFFER_BYTES = 64 * 1024
        const val DIGEST_BUFFER_BYTES = 64 * 1024
        /** N-DL-002 U4：健康度下限（衰减 / 半开复活的地板，与 pickSource 同值）。 */
        const val MIN_HEALTH = 0.05
        const val SNAPSHOT_THROTTLE_MS = 500L
        const val PERSIST_THROTTLE_MS = 2_000L
        const val PICK_SOURCE_BACKOFF_MS = 50L
        /** N-DL-003：空闲 worker 留场等窃取机会的轮询间隔。 */
        const val STEAL_POLL_MS = 50L
        /** N-DL-004：自适应块大小的目标块时长（秒）：目标块长 = 单连接吞吐 × 该值。 */
        const val TARGET_CHUNK_SECONDS = 2.0
        /** FR-011：连续成功 K 次清零失败衰减。 */
        const val SUCCESS_STREAK_RESET = 8
    }
}

/** java.nio Files.move 兼容薄封装（REPLACE_EXISTING + ATOMIC 优先）。 */
private object FileMoves {
    fun move(src: File, dst: File) {
        try {
            java.nio.file.Files.move(
                src.toPath(),
                dst.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(
                src.toPath(),
                dst.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
