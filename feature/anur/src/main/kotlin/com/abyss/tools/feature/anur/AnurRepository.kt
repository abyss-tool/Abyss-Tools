package com.abyss.tools.feature.anur

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.abyss.tools.core.anur.AnurAuditEntry
import com.abyss.tools.core.anur.AnurAuditLog
import com.abyss.tools.core.anur.AnurCapabilities
import com.abyss.tools.core.anur.AnurCapAvailability
import com.abyss.tools.core.anur.AnurBus
import com.abyss.tools.core.anur.AnurCallContext
import com.abyss.tools.core.anur.AnurCallOutcome
import com.abyss.tools.core.anur.AnurCapabilityExecutor
import com.abyss.tools.core.anur.AnurCapabilityGateway
import com.abyss.tools.core.anur.AnurCapabilitySpec
import com.abyss.tools.core.anur.AnurCrashGuard
import com.abyss.tools.core.anur.AnurDecision
import com.abyss.tools.core.anur.AnurDegradeInfo
import com.abyss.tools.core.anur.AnurFallbackPlanner
import com.abyss.tools.core.anur.AnurHostException
import com.abyss.tools.core.anur.AnurInstallResult
import com.abyss.tools.core.anur.AnurKvView
import com.abyss.tools.core.anur.AnurL2Consent
import com.abyss.tools.core.anur.AnurManifest
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurModuleState
import com.abyss.tools.core.anur.AnurModuleStatus
import com.abyss.tools.core.anur.AnurModuleStore
import com.abyss.tools.core.anur.AnurParamValues
import com.abyss.tools.core.anur.AnurPinTable
import com.abyss.tools.core.anur.AnurPlanAction
import com.abyss.tools.core.anur.AnurRevertBook
import com.abyss.tools.core.anur.AnurRevertTicket
import com.abyss.tools.core.anur.AnurRisk
import com.abyss.tools.core.anur.AnurRunMode
import com.abyss.tools.core.anur.AnurRunPlan
import com.abyss.tools.core.anur.AnurScriptHost
import com.abyss.tools.core.anur.AnurScriptResult
import com.abyss.tools.core.anur.AnurScriptRuntime
import com.abyss.tools.core.anur.AnurScheduling
import com.abyss.tools.core.anur.AnurSelftestReport
import com.abyss.tools.core.anur.AnurSpec
import com.abyss.tools.core.anur.AnurTrigger
import com.abyss.tools.core.anur.AnurTriggerParser
import com.abyss.tools.core.anur.AnurBusResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** 容器 UI 事件：模块在自己的容器里渲染卡片 / 推状态补丁。 */
sealed interface AnurUiEvent {
    val moduleId: String
    val faceId: String

    data class Card(override val moduleId: String, override val faceId: String, val json: String) : AnurUiEvent
    data class State(override val moduleId: String, override val faceId: String, val json: String) : AnurUiEvent
}

/** L2 逐次确认的 UI 桥：没挂回调就拒绝 —— fail-closed，绝不「默认放行」。 */
class AnurConsentBroker : AnurL2Consent {

    @Volatile
    private var asker: (suspend (moduleId: String, tag: String, summary: String) -> Boolean)? = null

    /** UI 挂上确认回调（弹对话框，由用户点）。 */
    fun attach(ask: suspend (moduleId: String, tag: String, summary: String) -> Boolean) {
        asker = ask
    }

    /** 详情页离开时摘掉（回到 fail-closed 默认拒绝）。 */
    fun detach() {
        asker = null
    }

    override suspend fun confirm(moduleName: String, spec: AnurCapabilitySpec, argSummary: String): Boolean =
        asker?.invoke(moduleName, spec.tag, argSummary) ?: false
}

/**
 * 脚本宿主 API 的 Android 实现：一切特权操作都经能力网关（声明 / 风险 / 同意 /
 * 限速 / 回滚票全部由网关裁决），这里只是桥。脚本执行在解释器线程上同步跑，
 * 网关是 suspend 的 —— 用 runBlocking 桥接（网关内部的挂起都在自己的 IO 线程
 * 恢复，不依赖调用方线程，无死锁）。
 */
class AnurScriptHostImpl(
    private val id: String,
    private val manifest: AnurManifest,
    private val face: String?,
    private val resolvedParams: Map<String, String>,
    private val l1Consented: Set<String>,
    private val gateway: AnurCapabilityGateway,
    private val kv: AnurKvView,
    private val bus: AnurBus,
    private val uiEvents: MutableSharedFlow<AnurUiEvent>,
    private val logSink: (String) -> Unit,
    override val degrade: AnurDegradeInfo? = null,
) : AnurScriptHost {

    override val moduleId: String get() = id
    override val moduleVersion: String get() = manifest.version
    override val faceId: String? get() = face
    override val params: Map<String, String> get() = resolvedParams

    /** 动作用 ACTION、会话 / 事件用 SESSION —— 仓库在每次调用前后设置。 */
    @Volatile
    var runMode: AnurRunMode = AnurRunMode.SESSION

    private var runCounter = 0

    private fun ctx() = AnurCallContext(
        id, "run-${++runCounter}", manifest.capabilities.toSet(), l1Consented,
        runMode, manifest.autoRevert, manifest.isEphemeral,
    )

    private fun call(tag: String, args: Map<String, Any?> = emptyMap()): Any? = runBlocking {
        when (val outcome = gateway.call(ctx(), tag, args)) {
            is AnurCallOutcome.Granted ->
                if (outcome.result.ok) outcome.result.value ?: outcome.result.stdout
                else throw AnurHostException(outcome.result.error ?: "「$tag」执行失败")
            is AnurCallOutcome.Denied -> throw AnurHostException("「$tag」被拒：${outcome.reason}")
        }
    }

    override fun cap(tag: String, args: Map<String, Any?>): Any? = call(tag, args)

    override fun log(text: String) {
        logSink(text)
    }

    override fun emit(event: String, payload: Any?) {
        call("bus.emit", mapOf("event" to event, "payload" to toJsonText(payload ?: emptyMap<String, Any?>())))
    }

    override fun subscribe(event: String): String? = try {
        call("bus.subscribe", mapOf("event" to event)) as? String
    } catch (_: AnurHostException) {
        null
    }

    override fun storeGet(key: String): String? = kv[key]

    override fun storeSet(key: String, value: String?): String? = kv.put(key, value)

    override fun httpFetch(method: String, url: String, headers: Map<String, String>, body: String?): String? {
        if (method != "GET") throw AnurHostException("宿主 v1 只支持 GET（net.fetch）")
        return call("net.fetch", mapOf("url" to url)) as? String
    }

    override fun toast(text: String) {
        call("ui.toast", mapOf("text" to text))
    }

    override fun render(cardJson: String) {
        uiEvents.tryEmit(AnurUiEvent.Card(id, face ?: "default", cardJson))
    }

    override fun uiState(patchJson: String) {
        uiEvents.tryEmit(AnurUiEvent.State(id, face ?: "default", patchJson))
    }

    override fun notify(title: String, text: String) {
        call("ui.notify", mapOf("title" to title, "text" to text))
    }

    private fun toJsonText(value: Any?): String = jsonEl(value).toString()

    private fun jsonEl(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Int, is Long -> JsonPrimitive(v as Number)
        is Double -> if (v.isFinite() && v == kotlin.math.floor(v) && kotlin.math.abs(v) < 9.0e15) {
            JsonPrimitive(v.toLong())
        } else {
            JsonPrimitive(v)
        }
        is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to jsonEl(it.value) })
        is List<*> -> JsonArray(v.map { jsonEl(it) })
        else -> JsonPrimitive(v.toString())
    }
}

/**
 * 一个打开的模块会话：脚本运行时 + 宿主桥 + 会话级键值存储。
 * [faceId] 是实际在跑的入口（降级方案换了入口时可能不是用户点开的那个），
 * [plan] 是这次运行采用的方案。
 */
class AnurModuleSession(
    val moduleId: String,
    val faceId: String,
    val runtime: AnurScriptRuntime,
    val host: AnurScriptHostImpl,
    private val kv: AnurKvView,
    val plan: AnurRunPlan = AnurRunPlan(AnurPlanAction.RUN, faceId, host.params),
) {
    val actions: Set<String> get() = runtime.actions
    val subscriptions: Set<String> get() = runtime.subscriptions

    internal fun flushStore() {
        kv.flush()
    }

    internal fun close() {
        kv.flush()
        runtime.close()
    }
}

sealed interface AnurSessionResult {
    data class Opened(val session: AnurModuleSession) : AnurSessionResult
    data class Failed(val reason: String) : AnurSessionResult
}

/**
 * 模块仓库：安装 / 卸载 / 启停 / 会话生命周期 / 崩溃隔离 / 回滚票执行 /
 * 间隔触发。编排层零 Android 依赖（文件 + 协程 + core:anur），可纯 JVM 单测；
 * 平台触点在 [AnurPlatformExecutor] 与 Worker。
 */
class AnurModuleRepository(
    private val store: AnurModuleStore,
    private val gateway: AnurCapabilityGateway,
    private val executor: AnurCapabilityExecutor,
    private val reverts: AnurRevertBook,
    private val crashGuard: AnurCrashGuard,
    private val bus: AnurBus,
    private val pins: AnurPinTable = AnurPinTable.EMPTY,
    private val clock: () -> Long = System::currentTimeMillis,
    /** 开机触发跳过时写原因（没传就不写，编排逻辑不依赖它）。 */
    private val audit: AnurAuditLog? = null,
) {
    /** 模块存储目录：只用仓库的那一个 —— 卸载时仓库清的就是它，运行时不能写到别处去。 */
    private val kvDir: File = store.kvDirectory()

    private val _uiEvents = MutableSharedFlow<AnurUiEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val uiEvents: SharedFlow<AnurUiEvent> = _uiEvents.asSharedFlow()

    private val _modules = MutableStateFlow<List<AnurModuleRecord>>(emptyList())
    val modules: StateFlow<List<AnurModuleRecord>> = _modules.asStateFlow()

    /** 间隔模块的出现 / 消失通知（app 壳接 WorkManager 调度）。 */
    @Volatile
    var onIntervalNeedChanged: ((Boolean) -> Unit)? = null

    /** 装机记录每次变化后的通知（外壳据此同步广播接收器的注册，见 AnurBroadcastRegistry）。 */
    @Volatile
    var onRecordsChanged: ((List<AnurModuleRecord>) -> Unit)? = null

    private val sessions = ConcurrentHashMap<String, AnurModuleSession>()

    /**
     * 后台触发（interval / broadcast / boot）的单飞集合：同一模块上一次还没跑完
     * 就不再排队。模块的存储视图是「内存里改、跑完整份落盘」，同一模块并行跑
     * 两个运行时会互相覆盖 —— 所以会话打开期间后台触发一律让行。
     */
    private val backgroundRuns: ConcurrentHashMap.KeySetView<String, Boolean> = ConcurrentHashMap.newKeySet()
    private val lastBroadcastAtMs = ConcurrentHashMap<String, Long>()
    private val lastIntervalAtMs = ConcurrentHashMap<String, Long>()

    init {
        refresh()
    }

    fun refresh() {
        val before = AnurIntervalPlan.isNeeded(_modules.value)
        val records = store.records().sortedBy { it.installedAtMs }
        _modules.value = records
        val after = AnurIntervalPlan.isNeeded(records)
        if (before != after) onIntervalNeedChanged?.invoke(after)
        onRecordsChanged?.invoke(records)
    }

    // ── 安装 / 卸载 / 启停 ─────────────────────────────────────────────────

    fun install(bytes: ByteArray, l1Consented: Set<String> = emptySet()): AnurInstallResult {
        val result = store.install(bytes, pins, l1Consented)
        refresh()
        if (result is AnurInstallResult.Installed) {
            store.open(result.record.id).let { open ->
                if (open is AnurModuleStore.OpenResult.Open) selftestIfNeeded(open.module.pkg.manifest)
            }
            refresh()
        }
        return result
    }

    /** 装的时候就知道能不能用：声明了 selftest 的模块装完即实测一次。 */
    private fun selftestIfNeeded(m: AnurManifest) {
        val entry = m.selftest ?: return
        if (m.isEphemeral) return
        val source = store.open(m.id).let { open ->
            (open as? AnurModuleStore.OpenResult.Open)?.module?.pkg?.text(entry) ?: return
        }
        val host = hostFor(m, null, emptyMap(), AnurRunMode.SELFTEST, AnurKvView(kvDir, m.id, m.isEphemeral))
        val report = AnurScriptRuntime(host, clock = clock).runSelftest(source, entry)
        store.setSelftest(m.id, report)
    }

    fun uninstall(id: String): Boolean {
        closeSession(id)
        val removed = store.remove(id)
        lastBroadcastAtMs.remove(id)
        lastIntervalAtMs.remove(id)
        refresh()
        return removed
    }

    fun enable(id: String, enabled: Boolean) {
        if (!enabled) closeSession(id)
        store.record(id)?.let { record ->
            store.setStatus(
                id,
                when {
                    !enabled -> record.status.copy(enabled = false, state = AnurModuleState.DISABLED.name)
                    else -> record.status.copy(enabled = true, state = AnurModuleState.IDLE.name)
                },
            )
        }
        refresh()
    }

    /** 用户在启用对话里补同意的 L1 标签（已开的会话作废，下次运行重新装配）。 */
    fun grantL1(id: String, tags: List<String>) {
        closeSession(id)
        store.setL1Consented(id, tags)
        refresh()
    }

    // ── 会话与运行 ─────────────────────────────────────────────────────────

    fun openSession(
        moduleId: String,
        faceId: String? = null,
        params: Map<String, String> = emptyMap(),
        mode: AnurRunMode = AnurRunMode.SESSION,
    ): AnurSessionResult {
        closeSession(moduleId)
        val stored = when (val r = store.open(moduleId)) {
            is AnurModuleStore.OpenResult.Open -> r.module
            is AnurModuleStore.OpenResult.Missing -> return AnurSessionResult.Failed("没有安装「$moduleId」")
            is AnurModuleStore.OpenResult.Broken -> return AnurSessionResult.Failed("「$moduleId」的包已损坏：${r.reason}")
        }
        val record = stored.record
        val manifest = stored.pkg.manifest
        if (!record.status.enabled) return AnurSessionResult.Failed("「${record.name}」已停用，先在模块库里启用")
        val face = faceId?.let { manifest.faceById(it) } ?: manifest.sessionFace()
            ?: return AnurSessionResult.Failed("模块没有可打开的入口")
        // 显式传入的参数（深链 / 卡带 / 卡片控件回写）优先于该入口保存的参数。
        val base = (record.faceParams[face.id] ?: emptyMap()) + params
        return when (val opened = openRuntime(manifest, record, face.id, base, mode)) {
            is RuntimeOutcome.Opened -> {
                sessions[moduleId] = opened.session
                store.record(moduleId)?.let { store.setStatus(moduleId, it.status.withState(AnurModuleState.RUNNING)) }
                refresh()
                AnurSessionResult.Opened(opened.session)
            }
            is RuntimeOutcome.Failed -> AnurSessionResult.Failed(opened.reason)
        }
    }

    /**
     * 卡片参数控件回写（slider / switch / select）：值先按清单参数 schema 过一遍
     * （控件坏了也写不进脏数据），合并保存到该入口的参数里，再用新参数重开会话 ——
     * 入口顶层代码以新的 `anur.self.params` 重新执行，模块自己决定怎么呈现。
     */
    fun applyCardParam(moduleId: String, faceId: String, name: String, rawValue: String): AnurSessionResult {
        val manifest = faceManifest(moduleId, faceId) ?: return AnurSessionResult.Failed("没有安装「$moduleId」")
        if (!manifest.hasFace(faceId)) return AnurSessionResult.Failed("模块没有「$faceId」这个入口")
        val schema = manifest.params[name]
            ?: return AnurSessionResult.Failed("参数「$name」没有在清单里声明")
        val value = schema.coerce(JsonPrimitive(rawValue))
            ?: return AnurSessionResult.Failed("参数「$name」不接受「$rawValue」")
        return reopenWithParams(moduleId, faceId, mapOf(name to value))
    }

    /**
     * 深链 / 卡片带来的参数快照整单写入：清单没声明的参数名直接丢弃（链接是别人
     * 发的，不能信），声明了但取值不合法的同样丢弃，其余覆盖该入口已保存的参数。
     */
    fun applyParams(moduleId: String, faceId: String, values: Map<String, String>): AnurSessionResult {
        val manifest = faceManifest(moduleId, faceId) ?: return AnurSessionResult.Failed("没有安装「$moduleId」")
        if (!manifest.hasFace(faceId)) return AnurSessionResult.Failed("模块没有「$faceId」这个入口")
        val coerced = values.mapNotNull { (name, raw) ->
            manifest.params[name]?.coerce(JsonPrimitive(raw))?.let { name to it }
        }.toMap()
        return reopenWithParams(moduleId, faceId, coerced)
    }

    private fun faceManifest(moduleId: String, faceId: String): AnurManifest? = describe(moduleId)?.second

    // faces 省略时宿主推导一张 default 入口（见 AnurManifest.sessionFace），同样认。
    private fun AnurManifest.hasFace(faceId: String): Boolean =
        faceById(faceId) != null || sessionFace()?.id == faceId

    private fun reopenWithParams(moduleId: String, faceId: String, values: Map<String, String>): AnurSessionResult {
        val saved = store.record(moduleId)?.faceParams?.get(faceId).orEmpty()
        store.setFaceParams(moduleId, faceId, saved + values)
        refresh()
        return openSession(moduleId, faceId)
    }

    /** 一次运行装配的结果：开了会话，或者带着人话原因失败。 */
    private sealed interface RuntimeOutcome {
        class Opened(val session: AnurModuleSession) : RuntimeOutcome
        class Failed(val reason: String) : RuntimeOutcome
    }

    /**
     * 运行前先定方案（降级链落地的地方）：按这台设备的能力可用性问一次
     * [AnurFallbackPlanner] —— 核心能力不可用时，清单声明了降级就带着降级标记继续跑，
     * 声明了换入口就改跑另一个入口，声明了停止就明确失败并说明原因。
     * 自检不参与：它是「量这台设备」的尺子，本身不能被降级。
     */
    private fun openRuntime(
        manifest: AnurManifest,
        record: AnurModuleRecord,
        faceId: String,
        params: Map<String, String>,
        mode: AnurRunMode,
    ): RuntimeOutcome {
        var face = manifest.faceById(faceId) ?: manifest.sessionFace() ?: return RuntimeOutcome.Failed("入口「$faceId」不存在")
        var resolved = AnurParamValues.resolve(manifest, base = params)
        var plan = AnurRunPlan(AnurPlanAction.RUN, face.id, resolved)
        if (mode != AnurRunMode.SELFTEST) {
            plan = plan(manifest, face.id, resolved)
            if (plan.action == AnurPlanAction.ABORT) {
                auditPlan(record.id, plan)
                return RuntimeOutcome.Failed(plan.reason)
            }
            if (plan.degraded) {
                auditPlan(record.id, plan)
                face = manifest.faceById(plan.faceId) ?: return RuntimeOutcome.Failed("降级入口「${plan.faceId}」不存在")
                resolved = plan.params
            }
        }
        val entry = face.entry ?: manifest.entry
        val source = when (val r = store.open(record.id)) {
            is AnurModuleStore.OpenResult.Open -> r.module.pkg.text(entry) ?: return RuntimeOutcome.Failed("入口文件缺失")
            else -> return RuntimeOutcome.Failed("入口文件缺失")
        }
        val kv = AnurKvView(kvDir, record.id, manifest.isEphemeral)
        val host = hostFor(manifest, face.id, resolved, mode, kv, plan.degrade)
        val runtime = AnurScriptRuntime(host, clock = clock)
        store.setStatus(record.id, record.status.withState(AnurModuleState.RUNNING))
        val load = runtime.load(source, entry)
        if (!load.ok) {
            onScriptFailure(record.id, load)
            return RuntimeOutcome.Failed(load.error ?: "入口脚本加载失败")
        }
        return RuntimeOutcome.Opened(AnurModuleSession(record.id, face.id, runtime, host, kv, plan))
    }

    /**
     * 按这台设备当前的能力可用性定运行方案。详情页预览与 [openRuntime] 共用这一份判定，
     * 页面上写「会降级」的，真跑起来就是降级。
     */
    fun plan(manifest: AnurManifest, faceId: String, params: Map<String, String>): AnurRunPlan =
        AnurFallbackPlanner.plan(
            manifest,
            faceId,
            params,
            AnurCapAvailability.forManifest(manifest, AnurCapabilities, executor.availability),
        )

    /** 方案不是「正常跑」时记一笔审计：降级 / 换入口记放行，停止记不可用 —— 流水里看得出模块为什么打折。 */
    private fun auditPlan(moduleId: String, plan: AnurRunPlan) {
        audit?.record(
            AnurAuditEntry(
                atMs = clock(),
                moduleId = moduleId,
                runId = "plan",
                tag = "plan.${plan.action.name.lowercase()}",
                argSummary = plan.missingTag ?: "",
                decision = if (plan.action == AnurPlanAction.ABORT) AnurDecision.DENY_UNAVAILABLE else AnurDecision.ALLOW,
                detail = plan.reason,
                provider = null,
            ),
        )
    }

    private fun hostFor(
        m: AnurManifest,
        faceId: String?,
        params: Map<String, String>,
        mode: AnurRunMode,
        kv: AnurKvView,
        degrade: AnurDegradeInfo? = null,
    ): AnurScriptHostImpl {
        val record = store.record(m.id)
        val host = AnurScriptHostImpl(
            id = m.id,
            manifest = m,
            face = faceId,
            resolvedParams = params,
            l1Consented = record?.l1Consented?.toSet().orEmpty(),
            gateway = gateway,
            kv = kv,
            bus = bus,
            uiEvents = _uiEvents,
            logSink = { /* 会话日志 v1 走审计与 DiagnosticsLog，容器页接 uiEvents */ },
            degrade = degrade,
        )
        host.runMode = mode
        return host
    }

    fun sessionOf(moduleId: String): AnurModuleSession? = sessions[moduleId]

    /** 详情页用：装机记录 + 清单（一次性读，页面自己缓存；装机记录的后续变化看 [modules] 流）。 */
    fun describe(moduleId: String): Pair<AnurModuleRecord, AnurManifest>? =
        (store.open(moduleId) as? AnurModuleStore.OpenResult.Open)
            ?.let { it.module.record to it.module.pkg.manifest }

    /**
     * 模块图标：优先包内 `icon.png`，没有就看清单 `ui.icon` 指向的文件（只认带 PNG
     * 签名的 —— 它是要交给解码器的字节）。没装、包损坏或没有图标返回 null。
     */
    fun icon(moduleId: String): ByteArray? {
        val module = (store.open(moduleId) as? AnurModuleStore.OpenResult.Open)?.module ?: return null
        module.pkg.files[AnurSpec.ICON_ENTRY]?.let { return it }
        val declared = module.pkg.manifest.ui.icon?.let(module.pkg.files::get) ?: return null
        return declared.takeIf(::looksLikePng)
    }

    /**
     * 套用清单里的一组参数预设（`instances[]`）：预设写到的参数按 schema 校验后整组写入
     * 该入口（清单没声明的名字、越界的取值一律丢弃），其余参数保持不动，随后重开会话。
     */
    fun applyInstance(moduleId: String, faceId: String, instanceId: String): AnurSessionResult {
        val manifest = faceManifest(moduleId, faceId) ?: return AnurSessionResult.Failed("没有安装「$moduleId」")
        if (!manifest.hasFace(faceId)) return AnurSessionResult.Failed("模块没有「$faceId」这个入口")
        val instance = manifest.instances?.firstOrNull { it.id == instanceId }
            ?: return AnurSessionResult.Failed("模块没有预设「$instanceId」")
        return reopenWithParams(moduleId, faceId, AnurParamValues.normalize(manifest, instance.params))
    }

    /** Playground：在模块上下文里跑一段脚本（瞬态存储、ACTION 模式），取末表达式值。 */
    fun runSnippet(moduleId: String, source: String): AnurScriptResult {
        val stored = when (val r = store.open(moduleId)) {
            is AnurModuleStore.OpenResult.Open -> r.module
            else -> return AnurScriptResult(null, "没有安装「$moduleId」", 0)
        }
        if (!stored.record.status.enabled) return AnurScriptResult(null, "模块已停用", 0)
        val host = hostFor(stored.pkg.manifest, null, emptyMap(), AnurRunMode.ACTION, AnurKvView(null, moduleId, ephemeral = true))
        val result = AnurScriptRuntime(host, clock = clock).load(source, "playground.js")
        afterRun(moduleId, result)
        return result
    }

    fun runAction(moduleId: String, action: String, args: Map<String, String> = emptyMap()): AnurScriptResult {
        val session = sessions[moduleId] ?: when (val r = openSession(moduleId)) {
            is AnurSessionResult.Opened -> r.session
            is AnurSessionResult.Failed -> return AnurScriptResult(null, r.reason, 0)
        }
        session.host.runMode = AnurRunMode.ACTION
        // 动作条 / 卡片按钮点了没注册的动作：这是模块的缺陷，直接人话报错，
        // 不计入崩溃隔离（脚本根本没跑，谈不上崩溃）。
        if (action !in session.actions) {
            session.host.runMode = AnurRunMode.SESSION
            return AnurScriptResult(null, "模块没有注册动作「$action」", 0)
        }
        val result = session.runtime.runAction(action, args)
        session.host.runMode = AnurRunMode.SESSION
        session.flushStore()
        afterRun(moduleId, result)
        return result
    }

    /** 总线消息到达：转给订阅了它的会话。 */
    internal fun dispatchBusMessage(event: String, fromModuleId: String, payloadJson: String) {
        val session = sessions[fromModuleId] ?: return
        if (event !in session.runtime.subscriptions) return
        session.host.runMode = AnurRunMode.SESSION
        val result = session.runtime.dispatchEvent(event, plainValue(payloadJson))
        afterRun(fromModuleId, result)
    }

    private fun afterRun(moduleId: String, result: AnurScriptResult) {
        if (result.ok) {
            crashGuard.reset(moduleId)
            store.record(moduleId)?.let { store.setStatus(moduleId, it.status.withState(AnurModuleState.IDLE)) }
        } else {
            onScriptFailure(moduleId, result)
        }
    }

    private fun onScriptFailure(moduleId: String, result: AnurScriptResult) {
        val status = store.record(moduleId)?.status ?: AnurModuleStatus()
        when (crashGuard.record(moduleId)) {
            is AnurCrashGuard.Verdict.Disable -> {
                closeSession(moduleId)
                store.setStatus(
                    moduleId,
                    status.copy(state = AnurModuleState.DISABLED.name, enabled = false, lastError = result.error?.take(200), lastErrorAtMs = clock()),
                )
            }
            is AnurCrashGuard.Verdict.Tolerated -> {
                store.setStatus(moduleId, status.copy(state = AnurModuleState.CRASHED.name, lastError = result.error?.take(200), lastErrorAtMs = clock()))
            }
        }
        refresh()
    }

    fun closeSession(moduleId: String) {
        sessions.remove(moduleId)?.close()
    }

    // ── 回滚票与间隔触发 ─────────────────────────────────────────────────

    /** 进程重启后恢复落盘的回滚票（超期的会在下一次心跳被补执行）。 */
    fun restoreReverts() {
        store.loadReverts().forEach { reverts.register(it) }
    }

    /** 到期的回滚票执行恢复命令并销票。返回执行张数。 */
    suspend fun applyDueReverts(): Int = applyRevertTickets(reverts.due(clock()))

    /** 不等到期，立刻恢复某个模块登记的全部修改（详情页「立即恢复」）。返回恢复张数。 */
    suspend fun restoreNow(moduleId: String): Int = applyRevertTickets(reverts.forModule(moduleId))

    /** 不等到期，立刻恢复全部待恢复的修改（审计页「全部恢复」）。返回恢复张数。 */
    suspend fun restoreAll(): Int = applyRevertTickets(reverts.all())

    private suspend fun applyRevertTickets(tickets: List<AnurRevertTicket>): Int {
        var applied = 0
        for (ticket in tickets) {
            val ctx = AnurCallContext("host", "revert-${ticket.id}", emptySet(), emptySet(), AnurRunMode.DAEMON, null, false)
            val ok = ticket.restoreCommands.all { cmd ->
                executor.shell(cmd, com.abyss.tools.core.anur.AnurProvider.SHIZUKU, ctx).ok
            }
            if (ok) {
                reverts.remove(ticket.id)
                applied++
            }
        }
        if (applied > 0) store.saveReverts(reverts.all())
        return applied
    }

    /** 回滚心跳：到下一张票的最短 5s、最长 60s。挂在仓库的作用域里。 */
    fun startRevertTicker(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                val next = reverts.nextDueMs()
                val wait = ((next ?: clock() + 60_000) - clock()).coerceIn(5_000, 60_000)
                delay(wait)
                runCatching { applyDueReverts() }
            }
        }
    }

    /** 总线转发循环。 */
    fun startBusDispatch(scope: CoroutineScope) {
        scope.launch {
            bus.messages.collect { message ->
                runCatching { dispatchBusMessage(message.event, message.fromModuleId, message.payload) }
            }
        }
    }

    /**
     * 间隔触发（WorkManager 每 15 分钟敲一次门）：模块自己声明的周期到期才跑 ——
     * `interval:30m` 不会被 15 分钟的系统节拍偷偷加速。返回本轮跑过的模块。
     */
    suspend fun runIntervals(): List<String> {
        val now = clock()
        val ran = ArrayList<String>()
        for (record in store.records()) {
            if (!AnurIntervalPlan.isDue(record.triggers, lastIntervalAtMs[record.id], now)) continue
            val manifest = manifestOf(record) ?: continue
            if (runInBackground(record, manifest)) {
                // 记的是「上一次真正跑起来」的时刻：会话打开期间让行的那一轮不算数
                lastIntervalAtMs[record.id] = now
                ran += record.id
            }
        }
        refresh()
        return ran
    }

    /**
     * 广播触发：收到 action（category 可选匹配）就跑订阅了它的模块。限流与单飞见
     * [AnurBroadcastPolicy] —— 系统广播可能成风暴（BATTERY_CHANGED 一分钟好几次）。
     * 返回本轮跑过的模块。
     */
    suspend fun runBroadcast(action: String, categories: Set<String>): List<String> {
        val now = clock()
        val ran = ArrayList<String>()
        for (record in store.records()) {
            if (!record.status.enabled || !AnurBroadcastPolicy.matches(record.triggers, action, categories)) continue
            if (!AnurBroadcastPolicy.shouldRun(lastBroadcastAtMs[record.id], now, inFlight = record.id in backgroundRuns)) continue
            val manifest = manifestOf(record) ?: continue
            if (runInBackground(record, manifest)) {
                lastBroadcastAtMs[record.id] = now
                ran += record.id
            }
        }
        refresh()
        return ran
    }

    /** 有没有启用中的 boot 模块（开机接收器据此决定要不要排队，省一次无谓的 Worker）。 */
    fun hasBootModules(): Boolean = store.records().any { record ->
        record.status.enabled && record.triggers.any { AnurTriggerParser.parse(it) is AnurTrigger.Boot }
    }

    /**
     * 开机触发（BOOT_COMPLETED 后由 WorkManager 延迟调用）。规范：非特权源重启后失效
     * （Shizuku 无线调试不跨重启）—— 声明了写状态能力（L1 及以上）的模块在权限源
     * 不可用时不启动，原因进审计；纯 L0 模块照常后台运行。返回本轮跳过的模块。
     */
    suspend fun runBoot(): List<String> {
        val skipped = ArrayList<String>()
        val availability = executor.availability
        for (record in store.records()) {
            if (!record.status.enabled || record.triggers.none { AnurTriggerParser.parse(it) is AnurTrigger.Boot }) continue
            val manifest = manifestOf(record) ?: continue
            val privileged = manifest.capabilities.filter(::isAboveL0)
            if (privileged.isNotEmpty() && !availability.shizuku && !availability.root) {
                skipped += record.id
                audit?.record(
                    AnurAuditEntry(
                        atMs = clock(),
                        moduleId = record.id,
                        runId = "boot",
                        tag = "trigger.boot",
                        argSummary = "",
                        decision = AnurDecision.DENY_UNAVAILABLE,
                        detail = "权限源未就绪，开机触发跳过（模块声明了 ${privileged.joinToString("，")}）",
                        provider = null,
                    ),
                )
                continue
            }
            runInBackground(record, manifest)
        }
        refresh()
        return skipped
    }

    /** 清单里的标签是不是 L1 及以上（写状态：开机时权限源不在就不能起）。未知标签从严按特权算。 */
    private fun isAboveL0(tag: String): Boolean {
        val spec = AnurCapabilities.find(tag) ?: return true
        return spec.risk != AnurRisk.L0
    }

    private suspend fun manifestOf(record: AnurModuleRecord): AnurManifest? =
        (store.open(record.id) as? AnurModuleStore.OpenResult.Open)?.module?.pkg?.manifest

    /**
     * 后台触发（interval / broadcast / boot 共用）的一次运行：DAEMON 模式（网关只放行
     * L0），入口带着该入口已保存的参数整体执行一遍，跑完即收。会话打开期间让行、
     * 上一次还没跑完不排队 —— 返回 false 表示这次没有跑。
     */
    private suspend fun runInBackground(record: AnurModuleRecord, manifest: AnurManifest): Boolean {
        if (!record.status.enabled || sessions.containsKey(record.id)) return false
        if (!backgroundRuns.add(record.id)) return false
        return try {
            val faceId = manifest.sessionFace()?.id ?: "default"
            val opened = openRuntime(manifest, record, faceId, record.faceParams[faceId].orEmpty(), AnurRunMode.DAEMON)
            val session = (opened as? RuntimeOutcome.Opened)?.session ?: return false
            session.close()
            store.record(record.id)?.let { store.setStatus(record.id, it.status.withState(AnurModuleState.IDLE)) }
            true
        } finally {
            backgroundRuns.remove(record.id)
        }
    }

    private fun plainValue(json: String): Any? = runCatching { plain(Json.parseToJsonElement(json)) }.getOrNull()

    private fun plain(el: JsonElement): Any? = when (el) {
        is JsonNull -> null
        is JsonPrimitive -> when {
            el.isString -> el.content
            el.content == "true" -> true
            el.content == "false" -> false
            else -> el.content.toDoubleOrNull()
        }
        is JsonArray -> el.map { plain(it) }
        is JsonObject -> el.entries.associate { it.key to plain(it.value) }
    }
}

/** 间隔调度判定的纯函数（Worker / 仓储共用，可单测）。 */
object AnurIntervalPlan {
    fun isNeeded(records: List<AnurModuleRecord>): Boolean =
        records.any { it.status.enabled && it.triggers.any { t -> AnurTriggerParser.parse(t) is AnurTrigger.Interval } }

    /** 周期抬到系统下限（规范值低于 15 分钟的不在这儿偷偷跑）。 */
    fun periodMs(raw: String?): Long =
        (AnurTriggerParser.parse(raw ?: "") as? AnurTrigger.Interval)?.periodMs?.let(AnurScheduling::clampPeriod)
            ?: AnurScheduling.MIN_WORK_PERIOD_MS

    /** 模块声明的最短间隔周期（毫秒）；没有 interval 触发返回 null。 */
    fun periodOf(triggers: List<String>): Long? =
        triggers.mapNotNull { (AnurTriggerParser.parse(it) as? AnurTrigger.Interval)?.periodMs }.minOrNull()

    /** 本轮该不该跑：距上次运行满一个周期（进程启动后首次即跑）。 */
    fun isDue(triggers: List<String>, lastRunAtMs: Long?, now: Long): Boolean {
        val period = periodOf(triggers) ?: return false
        return lastRunAtMs == null || now - lastRunAtMs >= period
    }
}

/**
 * 广播触发的限流与匹配（纯函数，可单测）。系统广播可能成风暴 —— 同一模块
 * 两次触发至少隔 [MIN_GAP_MS]，上一次没跑完不排队。
 */
object AnurBroadcastPolicy {

    const val MIN_GAP_MS: Long = 1_000L

    fun shouldRun(lastRunAtMs: Long?, now: Long, inFlight: Boolean): Boolean =
        !inFlight && (lastRunAtMs == null || now - lastRunAtMs >= MIN_GAP_MS)

    /** 模块有没有订阅这次广播：action 必须相等；触发器写了 category 时，广播的 categories 里要有它。 */
    fun matches(triggers: List<String>, action: String?, categories: Set<String>): Boolean {
        if (action.isNullOrEmpty()) return false
        return triggers.any { raw ->
            val trigger = AnurTriggerParser.parse(raw) as? AnurTrigger.Broadcast
            trigger != null && trigger.action == action && (trigger.category == null || trigger.category in categories)
        }
    }
}

/** 仓库挂点（app 壳装配真实实现；null = 未装配，Worker 诚实失败）。 */
object AnurRuntimeHub {
    @Volatile
    var repository: AnurModuleRepository? = null

    private val _pendingOpen = MutableStateFlow<AnurOpenRequest?>(null)

    /** 外部打开请求（anur:// 深链 / .anurcard）：AnurOpenActivity 投递，主壳与详情页消费。 */
    val pendingOpen: StateFlow<AnurOpenRequest?> = _pendingOpen.asStateFlow()

    fun requestOpen(request: AnurOpenRequest) {
        _pendingOpen.value = request
    }

    fun clearOpen() {
        _pendingOpen.value = null
    }

    /** 详情页认领：模块 id 对得上才取走，取走即清空（同一请求只开一次）。 */
    fun claimOpen(moduleId: String): AnurOpenRequest? {
        val pending = _pendingOpen.value ?: return null
        if (pending.moduleId != moduleId) return null
        _pendingOpen.value = null
        return pending
    }

    private val _pendingInstall = MutableStateFlow<AnurInstallRequest?>(null)

    /** 文件管理器「打开方式」送来的安装包：AnurOpenActivity 投递，模块库页认领后走与手动安装相同的流程。 */
    val pendingInstall: StateFlow<AnurInstallRequest?> = _pendingInstall.asStateFlow()

    fun requestInstall(request: AnurInstallRequest) {
        _pendingInstall.value = request
    }

    /** 模块库页认领：取走即清空（同一个包只装一次）。 */
    fun claimInstall(): AnurInstallRequest? {
        val pending = _pendingInstall.value ?: return null
        return if (_pendingInstall.compareAndSet(pending, null)) pending else null
    }

    // 通知凭据：模块发通知时签一枚一次性令牌，用户点开通知时凭令牌直达发通知的模块，
    // 不再弹「要不要打开」。确认页防的是别人构造的链接；通知是本进程按已装模块的
    // 请求发的，点开它等于在模块库里点了一下这个模块 —— 链接不带任何参数。
    // 令牌只认本次进程：进程重启、过期、或对不上模块，都退回确认页。
    private val notificationTokens = HashMap<String, Pair<String, Long>>()
    private val tokenRandom = SecureRandom()

    /** 通知点击意图里放令牌的 extra 名。 */
    const val EXTRA_NOTIFICATION_TOKEN: String = "com.abyss.tools.anur.NOTIFICATION_TOKEN"

    /** 令牌有效期：通知可能躺很久才被点，过了这个时间退回确认页。 */
    const val NOTIFICATION_TOKEN_TTL_MS: Long = 30 * 60_000

    private const val MAX_NOTIFICATION_TOKENS = 64

    fun issueNotificationToken(moduleId: String, now: Long = System.currentTimeMillis()): String {
        val token = ByteArray(16).also(tokenRandom::nextBytes).joinToString("") { "%02x".format(it) }
        synchronized(notificationTokens) {
            notificationTokens.entries.removeAll { it.value.second <= now }
            // 通知发得勤的模块不至于把表撑大：过期的已清，仍满就丢最老的
            while (notificationTokens.size >= MAX_NOTIFICATION_TOKENS) {
                val oldest = notificationTokens.entries.minByOrNull { it.value.second }?.key ?: break
                notificationTokens.remove(oldest)
            }
            notificationTokens[token] = moduleId to (now + NOTIFICATION_TOKEN_TTL_MS)
        }
        return token
    }

    /** 核销令牌：存在、没过期、且就是该模块签的才算数；核销即作废（一次性）。 */
    fun consumeNotificationToken(token: String?, moduleId: String, now: Long = System.currentTimeMillis()): Boolean {
        if (token.isNullOrBlank()) return false
        return synchronized(notificationTokens) {
            val issued = notificationTokens.remove(token) ?: return@synchronized false
            issued.first == moduleId && issued.second > now
        }
    }
}

/** 间隔触发 Worker：跑到期模块 + 顺手补一次到期回滚。 */
class AnurIntervalWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = AnurRuntimeHub.repository ?: return Result.failure()
        runCatching { repository.runIntervals() }
        runCatching { repository.applyDueReverts() }
        return Result.success()
    }
}

/** 唯一周期任务管理：间隔模块存在才排队，全没了就取消（幂等）。 */
object AnurIntervalScheduler {

    const val UNIQUE_WORK_NAME = "abyss-anur-interval"

    fun sync(context: Context, needed: Boolean) {
        if (needed) {
            val request = PeriodicWorkRequestBuilder<AnurIntervalWorker>(AnurScheduling.MIN_WORK_PERIOD_MS, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

/** anurjs 的 Android 装配根：app 壳 ServiceRegistry.anurRegistry 持有。 */
class AnurRegistry(
    context: Context,
    shell: com.abyss.tools.core.shell.ShellGateway,
    availabilityProvider: () -> com.abyss.tools.core.anur.AnurAvailability,
    pins: AnurPinTable = AnurPinTable.EMPTY,
) {
    val bus = AnurBus()
    val audit = com.abyss.tools.core.anur.AnurAuditLog(512)
    val reverts = AnurRevertBook { System.currentTimeMillis() }
    val crashGuard = AnurCrashGuard()
    val consent = AnurConsentBroker()
    val store = AnurModuleStore(AnurStoreLayout.root(context))
    val executor = AnurPlatformExecutor(context.applicationContext, shell, bus, availabilityProvider)
    val gateway = AnurCapabilityGateway(
        executor = executor,
        consent = consent,
        reverts = reverts,
        audit = audit,
        selfPackageName = context.packageName,
    )
    val repository = AnurModuleRepository(
        store = store,
        gateway = gateway,
        executor = executor,
        reverts = reverts,
        crashGuard = crashGuard,
        bus = bus,
        pins = pins,
        audit = audit,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 广播触发接收器：按装机记录动态注册，记录一变就对账。 */
    private val broadcasts = AnurBroadcastRegistry(context.applicationContext, repository, scope)

    init {
        repository.restoreReverts()
        repository.startBusDispatch(scope)
        repository.startRevertTicker(scope)
        repository.onRecordsChanged = broadcasts::sync
        broadcasts.sync(repository.modules.value)
        installBuiltins(context)
    }

    /**
     * 开箱即玩（FEAT-048）：APK 内置的示例模块 —— 没装就装；装的是旧版本就升级到随包
     * 版本（同意过的 L1 能力与停用状态由安装流程保留）；同版本、用户自己装了更新的
     * 版本都不动。任何失败只记诊断，绝不阻断启动。
     */
    private fun installBuiltins(context: Context) {
        AnurBuiltinPins.installInto(
            store = store,
            repository = repository,
            readAsset = { file ->
                context.assets.open("${AnurBuiltinPins.ASSET_DIR}/$file").use { it.readBytes() }
            },
            warn = ::warnBuiltin,
        )
    }

    private fun warnBuiltin(file: String, error: Throwable) {
        com.abyss.tools.core.common.diagnostics.DiagnosticsLog.warn(
            com.abyss.tools.core.common.diagnostics.DiagnosticsLog.Kind.GENERAL,
            subject = "anur",
            message = "内置示例 $file 安装失败：${error.message ?: error::class.simpleName}",
        )
    }

    fun shutdown() {
        repository.onRecordsChanged = null
        broadcasts.unregisterAll()
        scope.cancel()
    }
}
