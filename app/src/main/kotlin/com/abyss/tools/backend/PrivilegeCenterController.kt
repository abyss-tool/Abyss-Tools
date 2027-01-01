package com.abyss.tools.backend

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.DeviceDigest
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.BackendOverview
import com.abyss.tools.core.privilege.backend.BackendOverviewFactory
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.BackendOverviewAssembler
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.adbwireless.AdbWirelessBackend
import com.abyss.tools.core.privilege.backend.devadmin.DeviceAdminBackend
import com.abyss.tools.core.privilege.backend.dhizuku.DhizukuBackend
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix
import com.abyss.tools.core.privilege.backend.nexusd.ActivationDeclined
import com.abyss.tools.core.privilege.backend.nexusd.ActivationRoute
import com.abyss.tools.core.privilege.backend.nexusd.ActivationRouteKind
import com.abyss.tools.core.privilege.backend.nexusd.NexusDaemonBackend
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession
import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSessionStore
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe
import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.privilege.backend.schedule.AuthorizationState
import com.abyss.tools.core.privilege.backend.schedule.AuditDurabilityGate
import com.abyss.tools.core.privilege.backend.schedule.DispatchChoice
import com.abyss.tools.core.privilege.backend.schedule.AUDIT_NOT_DURABLE_NOTE
import com.abyss.tools.core.privilege.backend.schedule.DispatchChoiceResolution
import com.abyss.tools.core.privilege.backend.schedule.DispatchPreferenceStore
import com.abyss.tools.core.privilege.backend.schedule.toDispatchMode
import com.abyss.tools.core.privilege.backend.schedule.BackendCandidateState
import com.abyss.tools.core.privilege.backend.schedule.BackendFactsProvider
import com.abyss.tools.core.privilege.backend.schedule.CapabilityEvidence
import com.abyss.tools.core.privilege.backend.schedule.DispatchAuditSink
import com.abyss.tools.core.privilege.backend.schedule.DispatchMode
import com.abyss.tools.core.privilege.backend.schedule.DispatchRequest
import com.abyss.tools.core.privilege.backend.schedule.DispatchResult
import com.abyss.tools.core.privilege.backend.schedule.EngineDispatcher
import com.abyss.tools.core.privilege.backend.schedule.FallbackAuditSink
import com.abyss.tools.core.privilege.backend.schedule.JsonlDispatchAuditJournal
import com.abyss.tools.core.privilege.backend.schedule.PrivilegeScheduler
import com.abyss.tools.core.privilege.backend.shell.ShellProviderBackend
import com.abyss.tools.core.shell.SessionLogHub
import com.abyss.tools.core.shell.SessionOutcome
import com.abyss.tools.device.DeviceRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 调度轨迹的操作标题：目录内操作用其展示名，其余原样（不猜测）。 */
private fun traceTitle(operationId: String): String =
    RootOperation.entries.firstOrNull { it.operationId == operationId }?.displayName ?: operationId

/**
 * P11-F：核心层调度结果 → 宿主 UI 轨迹（[PrivilegeCenterController] 记录调度轨迹的唯一入口，纯函数——测试与生产同一入口）。
 *  - 回退记录转结构化字段（来源 / 去向 / 失败类型 / 决策——feature 层按字段直译，不再解析核心层字符串格式）；
 *  - 「审计未落账」由 [PrivilegeCenterController.DispatchTraceUi.auditDurable] 单独承载：说明文字里的同义后缀按核心层
 *    唯一事实源常量 [AUDIT_NOT_DURABLE_NOTE] 剥离（不抄字面量、不用正则；`NexusConsoleMapper` 的「UI 轨迹 → feature
 *    值类型」搬运层不再二次剥离）。
 */
internal fun DispatchResult.toDispatchTraceUi(): PrivilegeCenterController.DispatchTraceUi {
    val t = trace
    return PrivilegeCenterController.DispatchTraceUi(
        operationId = t.operationId,
        operationTitle = traceTitle(t.operationId),
        outcome = kindName,
        selectedBackendId = t.selectedBackendId,
        selectionReason = t.selectionReason,
        rejectedCandidates = t.rejectedCandidates.map { it.backendId to it.reason },
        fallbacks = t.fallbacks.map { f -> PrivilegeCenterController.FallbackUi(f.fromBackendId, f.toBackendId, f.cause.name, f.decision) },
        executionRequestSent = t.executionRequestSent,
        sideEffects = t.sideEffects.name,
        retryAllowed = t.retryAllowed,
        failureKind = t.failureKind?.name,
        humanDetail = t.humanDetail.removeSuffix(AUDIT_NOT_DURABLE_NOTE),
        auditDurable = t.auditDurable,
        endedAtEpochMs = t.endedAtEpochMs,
    )
}

/**
 * U10 · 权限中心后端分区宿主控制器（N-RTB-001 FR-016/017，P4 批次；
 * P11-B 扩展：多模式后端总览——FR-023/024 五层状态扇出）。
 *
 * 职责边界（I-12：feature 零直连后端——本类是 :app 装配桥）：
 *  - **只读状态扇出**：su 存在性 / 家族 / 引擎相位 / 最近断言等级 / 会话记录，
 *    全部消费核心层正式结论（RootAvailabilityProbe / 引擎状态机 / ExecutionSession），
 *    本类零推断、零缓存权限结论；
 *  - **P11-B 后端总览**：注册表全量后端的五层状态（S1~S5）只读扇出——
 *    「一屏可见全部后端真实状态」；事实全部来自后端自身只读快照 + 六轴矩阵，
 *    本类零放行面、零授权动作发起；
 *  - **执行发起**：唯一入口 [runIdentityProbe]（用户点击触发——无任何自动 /
 *    启动执行路径）；用户确认经 [PendingUi] + [CompletableDeferred] 挂起等待
 *    UI 对话框结论——引擎绝不代答；
 *  - **审计桥**：引擎会话终态 → SessionLog（toolId=privilege，与归墟审计同构
 *    通道）+ DiagnosticsLog；**不写命令明文**（auditLine 已保证）。
 */
class PrivilegeCenterController(
    /**
     * su 探测输入采集（宿主注入）。本类唯一的 Android 触点此前是 `Context`（仅用于后台 su 探测）——
     * P11-F 把它收成注入口后本类可在纯 JVM 下单测（钉选管理 / 损坏拒绝 / 恢复默认），
     * 与 AGENTS.md 模块纪律 5「Android 侧依赖一律隔离在接口后面」同款。宿主注入的实现在 IO 线程上被调用
     * （`withContext(Dispatchers.IO)`）。采集抛异常时本次不更新可用性状态（保持上一拍；首次采集即失败则界面仍显示
     * 「探测中」）；采集成功但 `suPath=null` 才是「无 su」。
     */
    private val suProbe: suspend () -> com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe.RootProbeInputs,
    private val registry: com.abyss.tools.core.privilege.backend.BackendRegistry,
    private val backend: RootSuBackend,
    private val engine: PrivilegeExecutionEngine,
    private val sessionStore: ExecutionSessionStore,
    private val deviceRepository: DeviceRepository,
    /** 组合层同源档案集（P5 档案源落地前为空集——诚实 UNKNOWN，不伪造 VERIFIED）。 */
    private val compatRecords: () -> List<com.abyss.tools.core.device.compat.CompatProfile> = { emptyList() },
    /** DL-029 工作包 A：无线密钥迁移「须重新配对」提示（宿主注入——控制器零 Android 依赖，JVM 测试默认无提示）。 */
    private val wirelessMigrationNote: () -> String? = { null },
    /** P11-B：操作目录（identity-probe 现役迁移——总览 S5 与矩阵消费同一目录）。 */
    private val catalog: OperationCatalog = OperationCatalog.createDefault(),
    /** P11-B：grant 轴能力快照（NexusSnapshot.capabilities——矩阵输入，只读）。 */
    private val nexusCapabilities: suspend () -> Set<NexusCapability> = { emptySet() },
    /** ADR-025：电脑 ADB 激活命令（宿主注入，控制器零 Android 依赖）；null = 拿不到 APK 路径，不展示命令。 */
    private val adbCommand: () -> String? = { null },
    /**
     * P11-D：调度审计出口——非空即启用统一权限调度器路径（现役 identity-probe /
     * nexus-daemon-start 经调度器派发，钉选 root-su；引擎 16 相位闭环仍是唯一执行入口）。
     * null = 保持直连引擎路径（测试 / 旧装配）。
     */
    private val dispatchAudit: DispatchAuditSink? = null,
    private val fallbackAudit: FallbackAuditSink? = null,
    /** P11-D：是否经统一调度器派发（默认 = 审计出口已接线；测试 / 旧装配显式传 false 保持直连引擎路径）。 */
    private val useScheduler: Boolean = dispatchAudit != null,
    /**
     * P11-E：钉选偏好（本地持久化，不进档案、不上传）。null = 无持久化，恒用装配默认
     * （`Pin(root-su)`，与 P11-D 行为一致）。偏好只决定 DispatchMode，不参与放行判定。
     */
    private val preferences: DispatchPreferenceStore? = null,
    /** P11-E：审计耐久门（进入引擎前落 STARTED 审计；写失败即拒绝执行）。null = 不设门（P11-D 行为）。 */
    private val auditGate: AuditDurabilityGate? = null,
    /**
     * P11-F 后续（F-POST-01）：调度审计日志的轮转健康状态入口（装配层注入 `journal::rotationState`）。
     * null = 未装配（无日志装配的测试 / 旧装配）——状态恒无审计存储提示。
     * 只读消费（呈现用），不参与任何放行判定。
     */
    private val auditRotationState: (() -> JsonlDispatchAuditJournal.AuditRotationState?)? = null,
) {

    /**
     * P11-D · 引擎派发器：构造与直连路径**逐字段一致**的 ExecutionRequest 并调用引擎——
     * 调度器不建立第二套执行路径；操作由目录 id 映射回 RootOperation 白名单（单源）。
     */
    private val engineDispatcher = EngineDispatcher { backendId, requirement, payload, confirmation ->
        val profile: DeviceProfile? = deviceRepository.profile.value
        val operation = RootOperation.entries.first { it.operationId == requirement.spec.operationId }
        engine.execute(
            PrivilegeExecutionEngine.ExecutionRequest(
                operation = operation,
                backendId = backendId,
                deviceProfile = profile,
                compatVerdicts = deviceRepository.compatibility.value,
                compatRecords = compatRecords(),
                userConfirmation = confirmation,
                deviceDigest = profile?.let { runCatching { DeviceDigest.of(it) }.getOrNull() } ?: "", // 理由：摘要计算失败按空串（会话仅少一个引用位）
                payload = payload,
            ),
        )
    }

    /**
     * P11-D · 后端事实源（按通道事实逐项填充——零推断）：
     *  - root-su：通道 = su 探测可用；授权 = 执行时用户动作（su 弹窗）；证据 = 通道探测；
     *    断言 = 本进程最近成功断言（lastRootAssertion）
     *  - shizuku-shell：通道 = binder 在线；授权 = 已授权 / 未授权；**不支持任何目录操作**
     *    （真实执行面未接线——未实现能力保持未实现）
     *  - 其余后端：无执行通道、未授权、不支持——如实不可选
     */
    private val controllerFacts = object : BackendFactsProvider {
        override suspend fun candidates(operationId: String): List<BackendCandidateState> =
            registry.all().mapIndexed { idx, b -> candidateStateOf(b, operationId, idx) }

        override suspend fun matrixCells(operationId: String): Map<String, BackendCapabilityMatrix.CellVerdict> {
            val spec = catalog.find(operationId) ?: return emptyMap()
            return registry.all().associate { b ->
                val id = b.metadata().id
                val declared = if (id == RootSuBackend.BACKEND_ID) BackendOverviewFactory.rootSuDeclaredOperations(catalog) else emptySet<String>()
                id to BackendCapabilityMatrix.evaluate(b, spec, matrixInput(b, assertedOf(b), declared))
            }
        }

        override suspend fun reverify(backendId: String, operationId: String): BackendCandidateState? =
            registry.find(backendId)?.let { candidateStateOf(it, operationId, 0) }
    }

    /** 统一权限调度器（审计出口接线时启用）。 */
    private val scheduler: PrivilegeScheduler? = if (useScheduler) dispatchAudit?.let { audit ->
        PrivilegeScheduler(catalog, controllerFacts, engineDispatcher, audit, fallbackAudit ?: FallbackAuditSink { _, _, _ -> }, auditGate = auditGate)
    } else null

    private fun assertedOf(b: com.abyss.tools.core.privilege.backend.PrivilegeBackend): PrivilegeElevation? = when {
        b is RootSuBackend -> lastRootAssertion
        b is ShellProviderBackend -> b.asserted
        // ADR-025：归墟 daemon 与无线调试通道的读回断言（经各自执行通道 id 读回）
        b is NexusDaemonBackend -> b.asserted
        b is AdbWirelessBackend -> b.asserted
        else -> null
    }

    private fun candidateStateOf(
        b: com.abyss.tools.core.privilege.backend.PrivilegeBackend,
        operationId: String,
        order: Int,
    ): BackendCandidateState {
        val id = b.metadata().id
        val availability = _state.value.availability
        val isRoot = id == RootSuBackend.BACKEND_ID
        val shell = (b as? ShellProviderBackend)?.channelSnapshot()
        val daemon = (b as? NexusDaemonBackend)?.daemonSnapshot()
        val wireless = (b as? AdbWirelessBackend)?.channelSnapshot()
        val liveStatus = b.status()
        val connected = when {
            // 缓存的探测结果优先；缓存尚未建立（初始化前 / 刷新中）时退回实时 status()——与引擎阶段 3 同源
            isRoot -> availability?.probeUsable == true || (availability == null && liveStatus == BackendStatus.AVAILABLE)
            shell != null -> shell.binderAlive
            daemon != null -> daemon.binderAlive
            wireless != null -> wireless.connected
            else -> false
        }
        val supports = isRoot && operationId in BackendOverviewFactory.rootSuDeclaredOperations(catalog)
        val evidence = if (connected) CapabilityEvidence(operationId, CapabilityEvidence.Source.PROBED, System.currentTimeMillis(), null) else null
        return BackendCandidateState(
            backendId = id,
            displayName = b.metadata().displayName,
            track = b.metadata().track,
            registered = true,
            initialized = true,
            channelConnected = connected,
            authorization = when {
                isRoot -> AuthorizationState.EXECUTION_TIME_USER_ACTION
                shell != null && shell.authorized -> AuthorizationState.GRANTED
                // ADR-025：归墟 daemon / 无线调试通道以读回断言为授权证据（未断言不算已授权）
                (daemon != null || wireless != null) && assertedOf(b) != null -> AuthorizationState.GRANTED
                else -> AuthorizationState.NOT_GRANTED
            },
            supportsOperation = supports,
            capabilityEvidence = evidence,
            assertedElevation = assertedOf(b),
            compatDeterminable = deviceRepository.profile.value != null,
            status = liveStatus,
            inFlight = engine.isInFlight(id),
            registrationOrder = order,
        )
    }

    /** 用户确认门（pending UI——两条路径共用；引擎绝不代答）。 */
    private fun gateConfirmation(): PrivilegeExecutionEngine.UserConfirmation = PrivilegeExecutionEngine.UserConfirmation { operation, backendName ->
        val gate = CompletableDeferred<Boolean>()
        pendingGate = gate
        _state.update { it.copy(
            pending = PendingUi(operationTitle = operation.displayName, riskNote = operation.riskNote, backendName = backendName),
        ) }
        // 取消安全：等待期间若调度被取消（作用域销毁等），对话框与悬挂的门引用必须一并清理
        try {
            gate.await()
        } finally {
            if (pendingGate === gate) {
                pendingGate = null
                _state.update { it.copy(pending = null) }
            }
        }
    }

    /** su 探测结论（null = 尚未探测）。 */
    data class AvailabilityUi(
        val suPath: String?,
        val families: List<String>,
        val probeUsable: Boolean,
    )

    /** 用户授权确认（挂起等待 UI 对话框——引擎不代答）。 */
    data class PendingUi(
        val operationTitle: String,
        val riskNote: String,
        val backendName: String,
    )

    /**
     * P11-B · 后端总览行（值类型镜像——feature 零后端类型；五层状态逐行真值）。
     */
    data class OverviewUi(
        val backendId: String,
        val displayName: String,
        val trackLabel: String,
        val statusText: String,
        /** S1~S4 逐行人话（五层模型的前四层——通道/身份事实）。 */
        val layerLines: List<String>,
        /** S5 逐操作行（六轴矩阵判定——「该操作可用」唯一可信来源）。 */
        val s5Lines: List<String>,
        val unavailableReason: String?,
        val compatibilityNote: String,
        val confirmedCapabilities: List<String>,
        val honestyNote: String?,
    )

    /** 只读展示模型（核心层结论的值类型镜像——feature 零后端类型）。 */
    data class Model(
        val availability: AvailabilityUi? = null,
        val enginePhase: String = "INSPECTING",
        val lastElevation: String? = null,
        val lastResultHint: String? = null,
        val sessions: List<ExecutionSession> = emptyList(),
        val pending: PendingUi? = null,
        /** Track B 研究登记（只读展示——四关准入未过，无执行面）。 */
        val research: List<Pair<String, String>> = emptyList(),
        /** P11-B：全后端五层总览（注册序呈现——一屏可见全部后端真实状态）。 */
        val overviews: List<OverviewUi> = emptyList(),
        /** ADR-025：归墟 daemon 授权闭环（引擎相位 / 可走路线 / 读回断言）。 */
        val daemon: DaemonUi = DaemonUi(),
        /** ADR-025：无线调试通道（配对 / 连接 / 断言）。 */
        val wireless: WirelessUi = WirelessUi(),
        /**
         * P11-F 后续（F-POST-01）：审计存储健康提示——调度审计日志轮转失败时非空
         * （审计行仍在追加、历史未删；恢复后自动清空）。null = 健康或未装配。
         */
        val auditStorageNote: String? = null,
        /** P11-E：按操作的钉选状态与可选通道（钉选管理）。 */
        val pins: List<OperationPinUi> = emptyList(),
        /** P11-E：最近一次调度轨迹 + 近期调度记录（最新在前；诚实结果对用户可见）。 */
        val lastDispatch: DispatchTraceUi? = null,
        val dispatchHistory: List<DispatchTraceUi> = emptyList(),
    )

    /** 无线调试通道的展示模型。 */
    data class WirelessUi(
        val pairedKeyPresent: Boolean = false,
        val connected: Boolean = false,
        val endpoint: String? = null,
        /** 读回断言等级（null = 未断言）。 */
        val asserted: String? = null,
        /** 授权动作在途（界面禁用按钮）。 */
        val busy: Boolean = false,
        /** DL-029 工作包 A：迁移期「须重新配对」提示（null = 无迁移事件；非空时卡片如实解释为何变回未配对）。 */
        val migrationNote: String? = null,
    )

    /** 归墟 daemon 授权闭环的展示模型（内置特权替代 Shizuku 的授权过程）。 */
    data class DaemonUi(
        /** 权限引擎相位名（INSPECTING … AUTHORIZED / 失败态）。 */
        val phase: String = "INSPECTING",
        /** 最近一次相位转换的人话原因。 */
        val lastReason: String? = null,
        /** 可走的激活路线（用户选择；null 地址由界面收集）。 */
        val routes: List<RouteUi> = emptyList(),
        /** 读回断言等级（null = 未断言）。 */
        val asserted: String? = null,
        /** 授权动作在途（界面禁用按钮）。 */
        val busy: Boolean = false,
        /** daemon 激活就绪（可执行命令——与 daemonSnapshot.activatedReady 同源）。 */
        val ready: Boolean = false,
    )

    /** 一条激活路线的展示模型。 */
    data class RouteUi(
        val kind: ActivationRouteKind,
        /** Root 路线的 su 路径（仅展示；null = 非 Root 路线）。 */
        val suPath: String? = null,
        /** 电脑 ADB 路线要执行的命令（仅展示；null = 其他路线）。 */
        val command: String? = null,
    )

    /** P11-F：一条回退记录的值类型镜像（来源 / 去向 / 失败类型枚举名 / 决策类型名——全部直译核心层字段）。 */
    data class FallbackUi(
        val fromBackendId: String?,
        val toBackendId: String?,
        val cause: String,
        val decision: String,
    )

    /** P11-E：某操作的一个可选通道及其当前资格（资格来自六轴矩阵——零推断）。 */
    data class PinOptionUi(
        val backendId: String,
        val displayName: String,
        val eligible: Boolean,
        val rejectionReason: String?,
    )

    /** P11-E：某操作的钉选状态。 */
    data class OperationPinUi(
        val operationId: String,
        val operationTitle: String,
        val effectiveChoiceText: String,
        val operationOverride: Boolean,
        val options: List<PinOptionUi>,
    )

    /** P11-E：一次调度的轨迹镜像（核心层 [com.abyss.tools.core.privilege.backend.schedule.DispatchTrace] 的值类型镜像）。 */
    data class DispatchTraceUi(
        val operationId: String,
        val operationTitle: String,
        val outcome: String,
        val selectedBackendId: String?,
        val selectionReason: String?,
        val rejectedCandidates: List<Pair<String, String>>,
        /** 实际发生的回退（结构化镜像——feature 层按字段直译，不再解析核心层字符串格式）。 */
        val fallbacks: List<FallbackUi>,
        val executionRequestSent: Boolean,
        val sideEffects: String,
        val retryAllowed: Boolean,
        val failureKind: String?,
        val humanDetail: String,
        val auditDurable: Boolean,
        val endedAtEpochMs: Long,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * P11-F 后续（F-POST-03，OPEN-8 落地）：钉选动作互斥——「写入 / 解析 / 提示 / 刷新钉选行」整段串行化。
     * 旧实现两次钉选动作落在一次 IO 写延迟内交错时，提示可能与钉选行短暂矛盾（后写者先刷新）。
     * 偏好仍只决定 DispatchMode、不参与放行；损坏记录拒绝执行的语义不变（[resolveDispatchMode] 不在本锁内——
     * 它是只读解析，存储自身有锁）。不扩大到调度引擎（不重构调度）。
     */
    private val pinMutex = kotlinx.coroutines.sync.Mutex()

    private val _state = MutableStateFlow(Model())
    val state: StateFlow<Model> = _state.asStateFlow()

    /** 挂起中的确认（null = 无在途确认——同一时刻至多一个对话框）。 */
    @Volatile
    private var pendingGate: CompletableDeferred<Boolean>? = null

    /**
     * P11-B · root-su S4 断言缓存（进程生命周期内存态——重启清零，D2-3；
     * 仅 [runIdentityProbe] 成功路径写入，总览只读消费）。
     */
    @Volatile
    private var lastRootAssertion: PrivilegeElevation? = null

    /** P11-E：现役装配默认（与 P11-D 行为一致：钉选 root-su）——须在 init 之前初始化（init 内协程会读取）。 */
    private val defaultChoice: DispatchChoice = DispatchChoice.Pin(RootSuBackend.BACKEND_ID)

    init {
        refreshAvailability()
        refreshSessions()
        refreshResearch()
        refreshOverviews() // 内含 P11-E 钉选状态刷新
        refreshDaemon()
        refreshWireless()
    }

    /** su 存在性 / 家族探测（IO 采集 + 纯判定；进入页面与执行后调用）。 */
    fun refreshAvailability() {
        scope.launch {
            val inputs = withContext(Dispatchers.IO) {
                runCatching { suProbe() }.getOrNull() // 理由：探测失败保持上一拍状态（不猜可用）
            } ?: return@launch
            val availability = RootAvailabilityProbe.evaluate(inputs)
            _state.update { it.copy(
                availability = AvailabilityUi(
                    suPath = availability.suPath,
                    families = availability.detectedFamilies.map { it.displayName },
                    probeUsable = availability.probeUsable,
                ),
            ) }
        }
    }

    /**
     * 用户确认回调（确认对话框按钮）：结论送达挂起中的引擎调用。
     * 无在途确认时忽略（对话框关闭竞态——不误伤下一次执行）。
     */
    fun answerConfirmation(approved: Boolean) {
        val gate = pendingGate ?: return
        pendingGate = null
        _state.update { it.copy(pending = null) }
        gate.complete(approved)
    }

    /**
     * 发起身份验证闭环（用户点击触发——引擎 16 阶段闭环的唯一 UI 入口；
     * 未经用户点击不会发生任何后端调用）。
     */
    fun runIdentityProbe() {
        scope.launch {
            val s = scheduler
            if (s != null) {
                // P11-D：经统一调度器；P11-E：模式来自钉选偏好（默认 Pin(root-su)——与 P11-D 行为一致）
                val (mode, _) = resolveDispatchMode(RootOperation.IDENTITY_PROBE.operationId)
                if (mode == null) {
                    // 钉选记录损坏：不执行、不改用其它模式（提示已写入 lastResultHint）
                    refreshSessions()
                    refreshAvailability()
                    refreshOverviews()
                    return@launch
                }
                val r = s.dispatch(DispatchRequest(operationId = RootOperation.IDENTITY_PROBE.operationId, mode = mode, requestId = java.util.UUID.randomUUID().toString()), gateConfirmation())
                recordDispatch(r)
                when (r) {
                    is DispatchResult.Success -> {
                        // P11-B D2-3：S4 断言缓存 = 进程生命周期内存态（重启清零；仅成功路径写入）
                        lastRootAssertion = r.elevation
                        _state.update { it.copy(
                            lastElevation = r.elevation.label,
                            lastResultHint = "身份断言通过：${r.elevation.label}（会话 ${r.sessionId}）",
                        ) }
                    }
                    else -> _state.update { it.copy(lastResultHint = "未完成：${r.trace.humanDetail}") }
                }
            } else {
                legacyIdentityProbe()
            }
            refreshSessions()
            refreshAvailability()
            refreshOverviews() // S4 变化 → S5 六轴重判（五层状态即时反映断言事实）
        }
    }

    /** 直连引擎路径（未接线调度审计时的原路径——行为零变化）。 */
    private suspend fun legacyIdentityProbe() {
        val profile: DeviceProfile? = deviceRepository.profile.value
        val request = PrivilegeExecutionEngine.ExecutionRequest(
            operation = RootOperation.IDENTITY_PROBE,
            backendId = RootSuBackend.BACKEND_ID,
            deviceProfile = profile,
            compatVerdicts = deviceRepository.compatibility.value,
            compatRecords = compatRecords(),
            userConfirmation = gateConfirmation(),
            deviceDigest = profile?.let { runCatching { DeviceDigest.of(it) }.getOrNull() } ?: "", // 理由：摘要计算失败按空串（会话仅少一个引用位）
        )
        when (val result = engine.execute(request)) {
            is PrivilegeExecutionEngine.ExecutionResult.Success -> {
                // P11-B D2-3：S4 断言缓存 = 进程生命周期内存态（重启清零；仅成功路径写入）
                lastRootAssertion = result.elevation
                _state.update { it.copy(
                    lastElevation = result.elevation.label,
                    lastResultHint = "身份断言通过：${result.elevation.label}（会话 ${result.sessionId}）",
                ) }
            }
            is PrivilegeExecutionEngine.ExecutionResult.Rejected -> _state.update { it.copy(
                lastResultHint = "未完成：${result.humanDetail}",
            ) }
        }
    }

    /**
     * P11-C · F-4 · 发起归墟 daemon Root 启动闭环（用户点击「Root 启动」触发）。
     *
     * 经引擎完整 16 相位闭环（资格门 → 用户确认对话框（[PendingUi] 复用既有
     * pending 门——由「权限后端」分区渲染）→ su 管理器授权 → 身份断言
     * ≥ ROOT_UID → 载荷提交 `RootShellGateway.spawn`）；启动规格由调用方
     * 组装（`NexusStarter.buildStartSpec`），本类零推断。结果人话经
     * [onFinished] 回调（落诊断 + 宿主重探 Binder）+ lastResultHint 呈现。
     */
    fun runNexusDaemonStart(
        spec: com.abyss.tools.core.privilege.NexusStartSpec,
        onFinished: (String) -> Unit = {},
    ) {
        scope.launch {
            val s = scheduler
            val note = if (s != null) {
                // P11-D：经统一调度器（载荷封闭——引擎阶段 0 校验 apkPath 等值）；P11-E：模式来自钉选偏好
                val (mode, corrupted) = resolveDispatchMode(RootOperation.NEXUS_DAEMON_START.operationId)
                val r = if (mode == null) {
                    // 钉选记录损坏：不执行、不改用其它模式（提示已写入 lastResultHint；回调取同一次解析的结果，不回读状态）
                    refreshSessions()
                    refreshAvailability()
                    refreshOverviews()
                    onFinished(corrupted ?: "钉选记录损坏——未执行")
                    return@launch
                } else s.dispatch(
                    DispatchRequest(
                        operationId = RootOperation.NEXUS_DAEMON_START.operationId,
                        params = mapOf("apkPath" to spec.apkPath, "mainClass" to spec.mainClass, "niceName" to spec.niceName),
                        mode = mode,
                        requestId = java.util.UUID.randomUUID().toString(),
                        payload = com.abyss.tools.core.privilege.backend.rootsu.OperationPayload.NexusDaemonStart(spec),
                    ),
                    gateConfirmation(),
                )
                recordDispatch(r)
                when (r) {
                    is DispatchResult.Success -> "Root 启动已提交（会话 ${r.sessionId}）——daemon 就绪由 Binder 探测裁决"
                    else -> "Root 启动未完成：${r.trace.humanDetail}" +
                        (if (r is DispatchResult.EligibilityInsufficient) "——可改用下方「无线调试 / 电脑 ADB」激活命令" else "")
                }
            } else {
                val profile: DeviceProfile? = deviceRepository.profile.value
                val request = PrivilegeExecutionEngine.ExecutionRequest(
                    operation = RootOperation.NEXUS_DAEMON_START,
                    backendId = RootSuBackend.BACKEND_ID,
                    deviceProfile = profile,
                    compatVerdicts = deviceRepository.compatibility.value,
                    compatRecords = compatRecords(),
                    userConfirmation = gateConfirmation(),
                    deviceDigest = profile?.let { runCatching { DeviceDigest.of(it) }.getOrNull() } ?: "", // 理由：摘要计算失败按空串（会话仅少一个引用位）
                    payload = com.abyss.tools.core.privilege.backend.rootsu.OperationPayload.NexusDaemonStart(spec),
                )
                when (val result = engine.execute(request)) {
                    is PrivilegeExecutionEngine.ExecutionResult.Success ->
                        "Root 启动已提交（会话 ${result.sessionId}）——daemon 就绪由 Binder 探测裁决"
                    is PrivilegeExecutionEngine.ExecutionResult.Rejected ->
                        "Root 启动未完成：${result.humanDetail}" +
                            (if (result.reason == PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED) {
                                "——可改用下方「无线调试 / 电脑 ADB」激活命令"
                            } else {
                                ""
                            })
                }
            }
            _state.update { it.copy(lastResultHint = note) }
            onFinished(note)
            refreshSessions()
            refreshAvailability()
            refreshOverviews()
            refreshDaemon()
        }
    }

    /**
     * Root 激活的执行面（ADR-025：供归墟 daemon 后端的 Root 路线复用——同一引擎闭环、
     * 同一确认门）。成功返回会话 id；用户拒绝抛 [ActivationDeclined]。
     * 已接线统一调度器时经调度器（P11-D / P11-E，模式来自钉选偏好），否则直连引擎。
     */
    suspend fun executeNexusDaemonStart(spec: com.abyss.tools.core.privilege.NexusStartSpec): Result<String> {
        val s = scheduler
        if (s != null) {
            // P11-E：模式来自钉选偏好；记录损坏时不执行、不改用其它模式
            val (mode, corrupted) = resolveDispatchMode(RootOperation.NEXUS_DAEMON_START.operationId)
            if (mode == null) {
                return Result.failure(IllegalStateException(corrupted ?: "钉选记录损坏——未执行"))
            }
            val r = s.dispatch(
                DispatchRequest(
                    operationId = RootOperation.NEXUS_DAEMON_START.operationId,
                    params = mapOf("apkPath" to spec.apkPath, "mainClass" to spec.mainClass, "niceName" to spec.niceName),
                    mode = mode,
                    requestId = java.util.UUID.randomUUID().toString(),
                    payload = com.abyss.tools.core.privilege.backend.rootsu.OperationPayload.NexusDaemonStart(spec),
                ),
                gateConfirmation(),
            )
            recordDispatch(r)
            return when (r) {
                is DispatchResult.Success -> Result.success(r.sessionId)
                is DispatchResult.UserDenied -> Result.failure(ActivationDeclined("用户取消了 Root 启动确认"))
                is DispatchResult.Cancelled -> Result.failure(ActivationDeclined("Root 启动已取消"))
                is DispatchResult.EligibilityInsufficient -> Result.failure(IllegalStateException("资格门：${r.trace.humanDetail}"))
                else -> Result.failure(IllegalStateException(r.trace.humanDetail))
            }
        }
        val profile: DeviceProfile? = deviceRepository.profile.value
        val request = PrivilegeExecutionEngine.ExecutionRequest(
            operation = RootOperation.NEXUS_DAEMON_START,
            backendId = RootSuBackend.BACKEND_ID,
            deviceProfile = profile,
            compatVerdicts = deviceRepository.compatibility.value,
            compatRecords = compatRecords(),
            userConfirmation = gateConfirmation(),
            deviceDigest = profile?.let { runCatching { DeviceDigest.of(it) }.getOrNull() } ?: "", // 理由：摘要计算失败按空串（会话仅少一个引用位）
            payload = com.abyss.tools.core.privilege.backend.rootsu.OperationPayload.NexusDaemonStart(spec),
        )
        return when (val result = engine.execute(request)) {
            is PrivilegeExecutionEngine.ExecutionResult.Success -> Result.success(result.sessionId)
            is PrivilegeExecutionEngine.ExecutionResult.Rejected -> {
                if (result.reason == PrivilegeExecutionEngine.RejectionKind.USER_DENIED) {
                    Result.failure(ActivationDeclined("用户取消了 Root 启动确认"))
                } else {
                    val prefix = if (result.reason == PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED) "资格门：" else ""
                    Result.failure(IllegalStateException(prefix + result.humanDetail))
                }
            }
        }
    }

    /**
     * ADR-025 · 归墟 daemon 授权闭环（内置特权）：激活 → id 读回断言 → AUTHORIZED。
     * 路线由用户明示选择；结果人话同时落 lastResultHint 与 [Model.daemon]。
     */
    fun authorizeNexusDaemon(route: ActivationRoute) {
        val daemon = daemonBackend() ?: return updateDaemon("归墟 daemon 后端未登记——无法发起授权")
        scope.launch {
            _state.value = _state.value.copy(daemon = _state.value.daemon.copy(busy = true))
            val note = daemon.requestAuthorization(route).fold(
                onSuccess = { "内置特权已授权：身份断言 ${daemon.asserted?.label ?: "已通过"}（相位 ${daemon.phase}）" },
                onFailure = { "内置特权授权未完成：${it.message ?: it.javaClass.simpleName}（相位 ${daemon.phase}）" },
            )
            _state.value = _state.value.copy(
                lastResultHint = note,
                daemon = _state.value.daemon.copy(busy = false),
            )
            refreshDaemon()
            refreshOverviews()
        }
    }

    /** 只重新读回身份（已激活时；不复活旧断言）。 */
    fun verifyNexusDaemon() {
        val daemon = daemonBackend() ?: return
        scope.launch {
            _state.value = _state.value.copy(daemon = _state.value.daemon.copy(busy = true))
            val note = daemon.verifyGrantedCapabilities().fold(
                onSuccess = { "身份断言通过：${it.label}" },
                onFailure = { "身份断言未通过：${it.message ?: it.javaClass.simpleName}" },
            )
            _state.value = _state.value.copy(lastResultHint = note, daemon = _state.value.daemon.copy(busy = false))
            refreshDaemon()
            refreshOverviews()
        }
    }

    /** 停用并撤销：吊销全部 grant、常驻服务退出；断言缓存清零。 */
    fun revokeNexusDaemon() {
        val daemon = daemonBackend() ?: return
        scope.launch {
            _state.value = _state.value.copy(daemon = _state.value.daemon.copy(busy = true))
            val note = daemon.revokeAuthorization().fold(
                onSuccess = { "内置特权已停用：grant 全部吊销，常驻服务已退出" },
                onFailure = { "停用未完成：${it.message ?: it.javaClass.simpleName}" },
            )
            _state.value = _state.value.copy(lastResultHint = note, daemon = _state.value.daemon.copy(busy = false))
            refreshDaemon()
            refreshOverviews()
        }
    }

    /** 归墟 daemon 授权态扇出（相位 / 路线 / 断言——全部来自后端自身事实，零推断）。 */
    fun refreshDaemon() {
        val daemon = daemonBackend() ?: return
        _state.value = _state.value.copy(
            daemon = _state.value.daemon.copy(
                phase = daemon.phase.name,
                lastReason = daemon.lastReason,
                routes = daemon.activationRoutes().map { route ->
                    RouteUi(
                        kind = route.kind,
                        suPath = if (route.kind == ActivationRouteKind.ROOT_SU) _state.value.availability?.suPath else null,
                        command = if (route.kind == ActivationRouteKind.COMPUTER_ADB) nexusAdbCommand() else null,
                    )
                },
                asserted = daemon.asserted?.label,
                ready = daemon.daemonSnapshot().activatedReady,
            ),
        )
    }

    /** ADR-025 · 无线调试授权闭环：配对（可选）→ 连接 → id 读回断言。 */
    fun authorizeWireless(host: String, connectPort: Int, pairingPort: Int?, pairingCode: String?) {
        val wireless = wirelessBackend() ?: return updateDaemon("无线调试后端未登记——无法发起授权")
        scope.launch {
            _state.value = _state.value.copy(wireless = _state.value.wireless.copy(busy = true))
            val note = wireless.authorize(host, connectPort, pairingPort, pairingCode).fold(
                onSuccess = { "无线调试通道已就绪：身份断言 ${wireless.asserted?.label ?: "已通过"}" },
                onFailure = { "无线调试授权未完成：${it.message ?: it.javaClass.simpleName}" },
            )
            // M7 C5：配对/授权事件入诊断审计（无命令明文、无地址以外敏感值——配对码与密钥不入日志）
            runCatching {
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.NEXUS,
                    subject = "wireless-channel",
                    message = "无线调试通道授权动作：结论=${wireless.asserted?.label ?: "未完成"}（${if (pairingPort != null) "含配对" else "仅连接"}）",
                )
            }
            _state.value = _state.value.copy(lastResultHint = note, wireless = _state.value.wireless.copy(busy = false))
            refreshWireless()
            refreshOverviews()
        }
    }

    /** 断开无线调试通道（忘记连接地址；配对密钥保留）。 */
    fun disconnectWireless() {
        val wireless = wirelessBackend() ?: return
        scope.launch {
            val note = wireless.revokeAuthorization().fold(
                onSuccess = { "无线调试通道已断开（配对密钥保留，下次无需重新配对）" },
                onFailure = { "断开未完成：${it.message ?: it.javaClass.simpleName}" },
            )
            runCatching {
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.NEXUS,
                    subject = "wireless-channel",
                    message = "无线调试通道断开（配对密钥保留）",
                )
            }
            _state.value = _state.value.copy(lastResultHint = note)
            refreshWireless()
            refreshOverviews()
        }
    }

    /** 撤销配对（彻底，M7 C5-D）：断开 + 删除配对密钥；重新连接必须重新配对。 */
    fun revokeWirelessPairing() {
        val wireless = wirelessBackend() ?: return
        scope.launch {
            val note = wireless.revokePairing().fold(
                onSuccess = { "配对已撤销并删除本机配对密钥——重新连接须重新配对（输入新的六位配对码）" },
                onFailure = { "撤销配对未完成：${it.message ?: it.javaClass.simpleName}" },
            )
            runCatching {
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.NEXUS,
                    subject = "wireless-channel",
                    message = "无线调试配对撤销（断开 + 删除配对密钥）",
                )
            }
            _state.value = _state.value.copy(lastResultHint = note)
            refreshWireless()
            refreshOverviews()
        }
    }

    /** 无线调试通道事实扇出（零推断转发后端快照）。 */
    fun refreshWireless() {
        val wireless = wirelessBackend() ?: return
        val s = wireless.channelSnapshot()
        _state.value = _state.value.copy(
            wireless = _state.value.wireless.copy(
                pairedKeyPresent = s.pairedKeyPresent,
                connected = s.connected,
                endpoint = s.endpoint,
                asserted = wireless.asserted?.label,
                migrationNote = wirelessMigrationNote(),
            ),
        )
    }

    private fun wirelessBackend(): AdbWirelessBackend? = registry.find(AdbWirelessBackend.BACKEND_ID) as? AdbWirelessBackend

    private fun daemonBackend(): NexusDaemonBackend? = registry.find(NexusDaemonBackend.BACKEND_ID) as? NexusDaemonBackend

    /** 电脑 ADB 路线要执行的命令（展示 / 复制用；APK 路径拿不到时返回 null）。 */
    private fun nexusAdbCommand(): String? =
        runCatching { adbCommand() }.getOrNull() // 理由：拿不到 APK 路径就不展示命令，由界面如实提示

    private fun updateDaemon(note: String) {
        _state.value = _state.value.copy(lastResultHint = note)
    }

    // ── P11-E：钉选管理 + 调度轨迹 ───────────────────────────────────────

    /**
     * 解析钉选偏好 → 调度模式（按操作钉选 → 全局默认 → 装配默认；偏好不参与资格判定）。返回「模式 + 损坏提示」：
     * 记录损坏时模式为 null——**不执行**、不改用其它模式，提示已写入 lastResultHint
     * **并同时返回**给调用方——回调不得回读状态里的提示（写入与回读之间可能被并发写入的其它提示串台）。
     */
    private fun resolveDispatchMode(operationId: String): Pair<DispatchMode?, String?> =
        when (val r = preferences?.resolveStrict(operationId)) {
            null -> defaultChoice.toDispatchMode() to null
            is DispatchChoiceResolution.Resolved -> r.choice.toDispatchMode() to null
            is DispatchChoiceResolution.Corrupted -> {
                val hint = "钉选记录损坏（${r.key}）——未执行；请在「通道钉选」中重新设置后再试"
                _state.update { it.copy(lastResultHint = hint) }
                null to hint
            }
        }

    /**
     * 设置某操作的钉选（UI 显式动作）。只接受目录内操作与已注册后端——不合法即拒绝、不写入。
     * 钉选一个当前不可用的后端是允许的（调度器会如实失败并提示换选，不静默切换）。
     */
    fun setDispatchChoice(operationId: String, choice: DispatchChoice): Boolean {
        if (catalog.find(operationId) == null) return rejectPinChange("未知操作")
        if (choice is DispatchChoice.Pin && registry.all().none { it.metadata().id == choice.backendId }) return rejectPinChange("未注册的通道")
        return persistChoice(operationId, choice, "已设置为「${choiceText(choice)}」")
    }

    /**
     * 恢复默认（UI「恢复默认」）：清除本操作的单独钉选，回落全局默认 / 装配默认。
     *
     * P11-F · F-02：**全局默认记录损坏时一并清除**——此前只清按操作键，全局键损坏时界面显示
     * 「恢复默认」却恢复不了，且仍提示「已恢复默认」。恢复结果经重新解析核实后才提示成功；写入失败 /
     * 恢复不完整如实提示，不假装成功。只接受目录内操作。
     *
     * @return 请求已受理（写入与核实在后台协程进行，结果经 `lastResultHint` 如实呈现）；目录外操作 / 偏好存储
     * 未装配时返回 false 且不写入。
     */
    fun clearDispatchChoice(operationId: String): Boolean {
        if (catalog.find(operationId) == null) return rejectPinChange("未知操作")
        val store = preferences ?: return rejectPinChange("偏好存储未装配")
        scope.launch {
            // F-POST-03：写入 / 核实 / 提示 / 刷新整段串行化——并发动作按到达序完整执行，提示与钉选行不再矛盾
            pinMutex.withLock {
                // 理由：恢复写入失败须转成用户可见提示而非崩溃——失败在下方如实呈现，不吞没
                val written = withContext(Dispatchers.IO) { runCatching { store.restoreDefault(operationId) } }
                val title = operationTitle(operationId)
                // 核实：恢复后该操作必须解析到「非单独钉选」的有效选择（全局键损坏也已清除）才算恢复成功
                when (val resolution = store.resolveStrict(operationId)) {
                    is DispatchChoiceResolution.Resolved if written.isSuccess && !resolution.overridden ->
                        _state.update { it.copy(lastResultHint = "已恢复默认（$title）") }
                    else -> _state.update { it.copy(lastResultHint = "恢复默认未完成（$title）：${restoreFailureNote(written, resolution)}") }
                }
                refreshPinsLocked()
            }
        }
        return true
    }

    /** 恢复失败人话：写入失败 / 记录仍损坏 / 单独钉选未清除——如实组合，不猜测。 */
    private fun restoreFailureNote(written: Result<Unit>, resolution: DispatchChoiceResolution): String {
        val writeNote = written.exceptionOrNull()?.let { "写入失败（${it::class.simpleName ?: "Exception"}），请重试" }
        val stateNote = when (resolution) {
            is DispatchChoiceResolution.Corrupted -> "钉选记录仍损坏（${resolution.key}）"
            is DispatchChoiceResolution.Resolved -> if (resolution.overridden) "单独钉选未被清除" else null
        }
        return listOfNotNull(writeNote, stateNote).joinToString("；").ifBlank { "结果未核实，请重试" }
    }

    /** 输入校验失败：如实写入提示（UI 立即可见），不写入偏好。 */
    private fun rejectPinChange(reason: String): Boolean {
        _state.update { it.copy(lastResultHint = "钉选未更改：$reason") }
        return false
    }

    /** 持久化在 IO 线程执行（SharedPreferences.commit 为磁盘写）；结果如实写入提示，不让 UI 崩溃。 */
    private fun persistChoice(operationId: String, choice: DispatchChoice?, doneText: String): Boolean {
        val store = preferences ?: return rejectPinChange("偏好存储未装配")
        scope.launch {
            // F-POST-03：与恢复默认同一把互斥——写入 / 提示 / 刷新整段串行化（并发「设钉选 + 恢复默认」不再交错）
            pinMutex.withLock {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        store.setOperationChoice(operationId, choice)
                        true
                    } catch (e: RuntimeException) {
                        false // 理由：标识不合法 / 持久化失败由存储层抛出——如实反馈，不写入
                    }
                }
                val title = operationTitle(operationId)
                _state.update { it.copy(lastResultHint = if (ok) "$doneText（$title）" else "钉选未更改：写入失败，请重试（$title）") }
                refreshPinsLocked()
            }
        }
        return true
    }

    private fun operationTitle(operationId: String): String = traceTitle(operationId)

    /**
     * 钉选状态刷新（只读装配：注册后端 × 目录操作，资格直译六轴矩阵）。
     * F-POST-03：刷新与钉选动作同锁串行（外部入口 [refreshPins] 持锁后进本函数）。
     */
    private fun refreshPins() {
        scope.launch {
            pinMutex.withLock { refreshPinsLocked() }
        }
    }

    /** 持锁刷新钉选行（调用方必须持有 [pinMutex]——写入与刷新在同一临界区内，读到的必是本动作的持久化结果）。 */
    private suspend fun refreshPinsLocked() {
        val pins = catalog.all().map { spec ->
            val cells = controllerFacts.matrixCells(spec.operationId)
            val resolution = preferences?.resolveStrict(spec.operationId)
            OperationPinUi(
                operationId = spec.operationId,
                operationTitle = operationTitle(spec.operationId),
                effectiveChoiceText = when (resolution) {
                    null -> choiceText(defaultChoice)
                    is DispatchChoiceResolution.Resolved -> choiceText(resolution.choice)
                    is DispatchChoiceResolution.Corrupted -> "钉选记录损坏——请重新设置"
                },
                // 单独设置或记录损坏时都显示「恢复默认」（损坏记录需要可被用户清除）
                operationOverride = (resolution as? DispatchChoiceResolution.Resolved)?.overridden == true || resolution is DispatchChoiceResolution.Corrupted,
                options = registry.all().map { b ->
                    val id = b.metadata().id
                    val cell = cells[id]
                    val failing = cell?.axes?.firstOrNull { !it.passed }
                    PinOptionUi(
                        backendId = id,
                        displayName = b.metadata().displayName,
                        eligible = cell?.state == BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE,
                        rejectionReason = failing?.reason ?: if (cell == null) "无矩阵判定" else null,
                    )
                },
            )
        }
        _state.update { it.copy(pins = pins) }
    }

    private fun choiceText(choice: DispatchChoice): String = when (choice) {
        is DispatchChoice.Pin -> "已钉选 ${choice.backendId}"
        DispatchChoice.Auto -> "自动选择"
    }

    /** 调度轨迹入模型（最新在前，最多 [MAX_DISPATCH_HISTORY] 条）；核心结果 → UI 轨迹的换算只有 [toDispatchTraceUi] 一个入口。 */
    private fun recordDispatch(r: DispatchResult) {
        val ui = r.toDispatchTraceUi()
        _state.update { it.copy(lastDispatch = ui, dispatchHistory = (listOf(ui) + it.dispatchHistory).take(MAX_DISPATCH_HISTORY)) }
    }

    /** 会话快照刷新（执行后 / 进入页面）。 */
    fun refreshSessions() {
        // 理由：`update` 的 lambda 在 CAS 竞争下可能被重跑——读档放在 lambda 外，lambda 内只做拷贝
        val phase = engine.currentState(RootSuBackend.BACKEND_ID).name
        val recent = runCatching { sessionStore.recent(8) }.getOrDefault(emptyList()) // 理由：读档失败按空列表（不阻断展示）
        _state.update { it.copy(enginePhase = phase, sessions = recent) }
    }

    /** 研究登记刷新（注册表快照——只读展示，无执行面）。 */
    fun refreshResearch() {
        // 同上：注册表快照在 lambda 外读取
        val research = registry.byTrack(BackendTrack.TEMPORARY_ROOT_RESEARCH).map {
            it.metadata().displayName to it.metadata().verificationStatus.name
        }
        _state.update { it.copy(research = research) }
    }

    /**
     * P11-B · 全后端五层总览刷新（只读——注册表快照逐后端装配；探测类事实
     * 采集下沉 IO，任何单后端失败不阻断其余行——fail-soft 落「实查异常」行）。
     */
    fun refreshOverviews() {
        scope.launch {
            val rows = registry.all().mapNotNull { backend ->
                runCatching { buildOverview(backend) }.getOrElse { e ->
                    // 理由：单后端总览失败不阻断其余后端（其余行如实呈现）
                    DiagnosticsLog.warn(
                        DiagnosticsLog.Kind.GENERAL,
                        subject = "privilege-backend",
                        message = "后端总览装配失败（${backend.metadata().id}）：${e.message ?: e.javaClass.simpleName}",
                    )
                    null
                }
            }
            // F-POST-01：审计存储健康一并刷新（只读；失败可见、不伪装成功）
            _state.update { it.copy(overviews = rows, auditStorageNote = auditStorageNote()) }
            refreshPins()
        }
    }

    /** 审计存储提示：轮转失败时说明现状与去向（行不丢、不删数据、自动重试）；健康 / 未装配恒 null。 */
    private fun auditStorageNote(): String? {
        val s = auditRotationState?.invoke() ?: return null
        if (s.succeeded) return null
        return "审计存储异常：日志轮转失败（${s.diagnosis ?: "原因未识别"}）——审计行仍在追加、历史记录未删除；恢复后自动重试轮转"
    }

    /** 单后端总览行装配（后台线程——Dhizuku/包管理探测不出主线程）。 */
    private suspend fun buildOverview(
        backend: com.abyss.tools.core.privilege.backend.PrivilegeBackend,
    ): OverviewUi = withContext(Dispatchers.IO) {
        val overview = assembleOverview(backend)
        OverviewUi(
            backendId = overview.backendId,
            displayName = overview.displayName,
            trackLabel = trackLabelOf(overview.track),
            statusText = statusTextOf(overview.status),
            layerLines = listOf(
                "S1 通道存在：${overview.s1.value?.let { if (it) "是" else "否" } ?: "不可判定"}（${overview.s1.note}）",
                "S2 通道就绪：${overview.s2.value?.let { if (it) "是" else "否" } ?: "不可判定"}（${overview.s2.note}）",
                "S3 通道已授权：${overview.s3.value?.let { if (it) "是" else "否" } ?: "不适用 / 不可判定"}（${overview.s3.note}）",
                "S4 执行已断言：${overview.s4.value?.let { if (it) "是" else "否" } ?: "不可判定"}（${overview.s4.note}）",
            ),
            s5Lines = overview.s5.map { "${it.operationId}：${it.note}" },
            unavailableReason = overview.unavailableReason,
            compatibilityNote = overview.compatibilityNote,
            confirmedCapabilities = overview.confirmedCapabilities,
            honestyNote = overview.honestyNote,
        )
    }

    /** 逐后端类型装配五层事实（类型分派消费后端自身只读快照——零推断）。 */
    private suspend fun assembleOverview(
        backend: com.abyss.tools.core.privilege.backend.PrivilegeBackend,
    ): BackendOverview {
        val compatNote = compatibilityNoteFor(backend.metadata().id)
        return when (backend) {
            is RootSuBackend -> {
                val a = _state.value.availability
                // 探测在途（availability 尚未采集完成）：S1/S2 如实「不可判」——
                // 绝不把「还没探测」误标成「未找到 su / 不可用」（诚实纪律）
                val facts = if (a == null) {
                    com.abyss.tools.core.privilege.backend.ChannelLayerFacts(
                        s1Presence = com.abyss.tools.core.privilege.backend.LayerFact.unknown("探测中（进入页面即采集，稍候重试）"),
                        s2Readiness = com.abyss.tools.core.privilege.backend.LayerFact.unknown("探测中"),
                        s3Authorization = com.abyss.tools.core.privilege.backend.LayerFact.unknown("su 授权在执行时经管理器弹窗完成（无独立授权态可查）"),
                    )
                } else {
                    BackendOverviewFactory.rootSuFacts(suPath = a.suPath, probeUsable = a.probeUsable)
                }
                BackendOverviewAssembler.assemble(
                    backend = backend,
                    facts = facts,
                    s4Asserted = BackendOverviewFactory.rootSuS4(lastRootAssertion),
                    s5 = BackendOverviewFactory.s5Rows(backend, catalog, matrixInput(backend, lastRootAssertion, BackendOverviewFactory.rootSuDeclaredOperations(catalog))),
                    compatibilityNote = compatNote,
                    confirmedCapabilities = lastRootAssertion?.let { listOf("身份断言：${it.label}") } ?: emptyList(),
                    honestyNote = "identity-probe 经现役引擎路径执行（P11-B 零回归）",
                )
            }
            is ShellProviderBackend -> {
                val s = backend.channelSnapshot()
                BackendOverviewAssembler.assemble(
                    backend = backend,
                    facts = BackendOverviewFactory.shellFacts(s),
                    s4Asserted = BackendOverviewFactory.shellS4(backend.asserted),
                    s5 = BackendOverviewFactory.s5Rows(backend, catalog, matrixInput(backend, backend.asserted, emptySet())),
                    compatibilityNote = compatNote,
                    honestyNote = "P11-B 仅视图与身份断言（操作执行面 P11-D 接线——不扩大 Shell 真实执行范围）",
                )
            }
            is DhizukuBackend -> {
                val s = backend.channelSnapshot()
                val cross = s.deviceOwnerInPlace && s.providerInstalled && s.initConnected && s.permissionGranted
                BackendOverviewAssembler.assemble(
                    backend = backend,
                    facts = BackendOverviewFactory.dhizukuFacts(s),
                    s4Asserted = BackendOverviewFactory.policyS4(cross, s.let { "三方交叉（DO ∧ init ∧ 委托）" }),
                    s5 = BackendOverviewFactory.s5Rows(backend, catalog, matrixInput(backend, null, emptySet())),
                    compatibilityNote = compatNote,
                    honestyNote = "P11-B 仅视图——不登记真实执行能力（接口/依赖/占位不冒充能力）",
                )
            }
            is DeviceAdminBackend -> {
                val s = backend.channelSnapshot()
                BackendOverviewAssembler.assemble(
                    backend = backend,
                    facts = BackendOverviewFactory.devAdminFacts(s),
                    s4Asserted = BackendOverviewFactory.policyS4(s.adminActive, "isAdminActive 系统真值（${s.levelNote}）"),
                    s5 = BackendOverviewFactory.s5Rows(backend, catalog, matrixInput(backend, null, emptySet())),
                    compatibilityNote = compatNote,
                    honestyNote = "P11-B 仅视图；高风险 DPM 操作 OPEN-5 维持排除",
                )
            }
            is NexusDaemonBackend -> {
                val s = backend.daemonSnapshot()
                BackendOverviewAssembler.assemble(
                    backend = backend,
                    facts = BackendOverviewFactory.daemonFacts(s),
                    s4Asserted = BackendOverviewFactory.daemonS4(backend.asserted),
                    s5 = BackendOverviewFactory.s5Rows(backend, catalog, matrixInput(backend, backend.asserted, emptySet())),
                    compatibilityNote = compatNote,
                    honestyNote = BackendOverviewFactory.DAEMON_HONESTY_NOTE,
                )
            }
            is AdbWirelessBackend -> {
                val s = backend.channelSnapshot()
                BackendOverviewAssembler.assemble(
                    backend = backend,
                    facts = BackendOverviewFactory.wirelessFacts(s),
                    s4Asserted = BackendOverviewFactory.wirelessS4(backend.asserted),
                    s5 = BackendOverviewFactory.s5Rows(backend, catalog, matrixInput(backend, backend.asserted, emptySet())),
                    compatibilityNote = compatNote,
                    honestyNote = BackendOverviewFactory.ADB_HONESTY_NOTE,
                )
            }
            else -> {
                // 研究占位（×4）：登记态如实（REGISTERED + 零可执行）
                BackendOverviewAssembler.assemble(
                    backend = backend,
                    facts = BackendOverviewFactory.placeholderFacts("占位登记（零可执行）"),
                    s4Asserted = com.abyss.tools.core.privilege.backend.LayerFact.unknown("占位无断言面"),
                    s5 = BackendOverviewFactory.placeholderS5Rows(catalog),
                    compatibilityNote = compatNote,
                    honestyNote = "四关准入（公开来源/许可证/安全审查/真机验证）未过——零可执行",
                )
            }
        }
    }

    /** 矩阵输入装配（grant 轴能力快照 + 引擎在途事实 + 组合层同源 verdict）。 */
    private suspend fun matrixInput(
        backend: com.abyss.tools.core.privilege.backend.PrivilegeBackend,
        asserted: PrivilegeElevation?,
        declared: Set<String>,
    ): BackendCapabilityMatrix.MatrixInput = BackendCapabilityMatrix.MatrixInput(
        assertedElevation = asserted,
        availableCapabilities = runCatching { nexusCapabilities() }.getOrDefault(emptySet()), // 理由：快照读取失败按空集（grant 轴 fail-closed）
        declaredOperations = declared,
        backendInFlight = engine.isInFlight(backend.metadata().id),
        budgetExceeded = false,
        deviceProfile = deviceRepository.profile.value,
        compatVerdicts = deviceRepository.compatibility.value,
        compatRecords = compatRecords(),
        registry = AdapterRegistryQuery { registry.isRegistered(it) },
    )

    /** 作用域档案事实注记（只数记录——判定语义归组合层，此处不复刻）。 */
    private fun compatibilityNoteFor(backendId: String): String {
        val count = compatRecords().count { it.adapterId == backendId }
        return if (count == 0) {
            "无该后端作用域档案（UNKNOWN 如实——不伪造 VERIFIED）"
        } else {
            "作用域档案 $count 条（组合层裁决见兼容性分区）"
        }
    }

    /** 轨道人话（四轨道三面区分的展示面）。 */
    private fun trackLabelOf(track: BackendTrack): String = when (track) {
        BackendTrack.EXISTING_ROOT -> "既有 Root 接入"
        BackendTrack.SHELL_CHANNEL -> "Shell 通道"
        BackendTrack.POLICY_DELEGATION -> "策略委托"
        BackendTrack.TEMPORARY_ROOT_RESEARCH -> "临时提权研究（登记）"
    }

    private fun statusTextOf(status: BackendStatus): String = when (status) {
        BackendStatus.AVAILABLE -> "可用"
        BackendStatus.REGISTERED -> "仅登记"
        BackendStatus.UNAVAILABLE -> "不可用"
        BackendStatus.ERROR -> "实查异常"
    }

    /** 审计桥：引擎会话终态 → SessionLog + DiagnosticsLog（无命令明文）。 */
    companion object {
        private const val MAX_DISPATCH_HISTORY = 8

        /** 引擎 audit 回调的装配入口（AbyssApplication 接线，单点分账）。 */
        fun auditBridge(): (ExecutionSession) -> Unit = { session ->
            runCatching { // 理由：审计落账失败不反噬执行结论（DiagnosticsLog 仍有兜底记录）
                SessionLogHub.log?.let { log ->
                    log.append(
                        log.newEvent(
                            actionId = "privilege.${session.backendId}",
                            toolId = "privilege",
                            outcome = if (session.outcome == ExecutionSession.Outcome.VERIFIED) {
                                SessionOutcome.APPLIED
                            } else {
                                SessionOutcome.BLOCKED
                            },
                            note = session.auditLine(),
                        ),
                    )
                }
            }
            DiagnosticsLog.info(
                DiagnosticsLog.Kind.GENERAL,
                subject = "privilege-backend",
                message = session.auditLine(),
            )
        }
    }
}
