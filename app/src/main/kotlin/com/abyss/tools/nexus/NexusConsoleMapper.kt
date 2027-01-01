package com.abyss.tools.nexus

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.privilege.NexusPhase
import com.abyss.tools.core.shell.ProviderDetector
import com.abyss.tools.core.shell.ShizuposedProbe
import com.abyss.tools.core.shell.ShizukuMonitor
import com.abyss.tools.core.shell.ProviderId
import com.abyss.tools.core.shell.ProviderStatus
import com.abyss.tools.core.shell.ProviderState
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.ShizukuVariant
import com.abyss.tools.core.shell.ShizukuVariants
import com.abyss.tools.core.common.NexusProviderSummary
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.feature.settings.NexusPermissionSummary
import com.abyss.tools.feature.shizukukit.DeviceArchiveTexts
import com.abyss.tools.feature.shizukukit.NexusAuditRow
import com.abyss.tools.feature.shizukukit.NexusConsoleLogic
import com.abyss.tools.feature.shizukukit.NexusConsoleState

/**
 * 归墟控制台状态装配（N-NXS-001）：把 `NexusRuntimeMonitor`、Shizuku 通道状态、
 * ARC-011 权限快照与 SessionLog 审计映射为 `feature:shizukukit` 的
 * `NexusConsoleState`，避免 feature 模块反向依赖 app。
 *
 * Provider 矩阵是**展示 hint**（SHL-006 纪律）：binder 通道与授权态来自同一份
 * ShizukuMonitor，归墟自身来自 monitor；不做「活跃 Provider」硬判定。
 */
@Composable
fun rememberNexusConsoleState(
    shizukuStatus: ShizukuStatus,
    privilegeSnapshot: PrivilegeSnapshot = PrivilegeSnapshot(),
): NexusConsoleState {
    val registry = ServiceRegistry
    val context = LocalContext.current
    val runtime by registry.nexusRuntime.state.collectAsState()
    // P3：设备读数 / 兼容性组合层流（N-DPR-001 FR-008）——装配顺序防御：
    // 仓储晚于本组合函数首调时按未探测态展示，isInitialized 后自动恢复。
    val deviceProfile by (registry.deviceRepositoryOrNull()?.profile ?: UNPROBED_PROFILE).collectAsState()
    val compatibility by (registry.deviceRepositoryOrNull()?.compatibility ?: EMPTY_COMPAT).collectAsState()
    // P4：权限中心后端分区流（FR-016——控制器未装配时整卡不出现）
    val centerModel by (registry.privilegeCenterOrNull()?.state ?: NO_CENTER).collectAsState()
    // P5：档案链快照流（FR-006 数据源与时间——链未装配时按无档案展示）
    val archiveState by (registry.compatArchiveChainOrNull()?.state ?: NO_ARCHIVE).collectAsState()
    // P10：本机设备档案流（档案仓库未装配时按「尚无档案」展示）
    val deviceArchiveState by (registry.deviceRepositoryOrNull()?.deviceArchive?.state ?: NO_DEVICE_ARCHIVE).collectAsState()
    return remember(runtime, shizukuStatus, privilegeSnapshot, deviceProfile, compatibility, centerModel, archiveState, deviceArchiveState) {
        buildConsoleState(context, shizukuStatus, privilegeSnapshot, runtime, deviceProfile, compatibility, centerModel, archiveState, deviceArchiveState)
    }
}

/** 未探测态空流（装配顺序防御；稳定单例避免每次重组新建）。 */
private val UNPROBED_PROFILE =
    kotlinx.coroutines.flow.MutableStateFlow<com.abyss.tools.core.device.model.DeviceProfile?>(null)
private val EMPTY_COMPAT =
    kotlinx.coroutines.flow.MutableStateFlow<List<com.abyss.tools.core.device.compat.CompatVerdict>>(emptyList())
private val NO_CENTER =
    kotlinx.coroutines.flow.MutableStateFlow<com.abyss.tools.backend.PrivilegeCenterController.Model?>(null)
private val NO_ARCHIVE =
    kotlinx.coroutines.flow.MutableStateFlow<com.abyss.tools.core.device.archive.CompatArchiveChain.ArchiveState?>(
        null,
    )
private val NO_DEVICE_ARCHIVE =
    kotlinx.coroutines.flow.MutableStateFlow<com.abyss.tools.core.device.archive.DeviceArchiveState?>(null)

/** 设置页权限分区的归墟摘要（轻量：相位 / Binder / uid）。 */
@Composable
fun rememberNexusPermissionSummary(): NexusPermissionSummary {
    val registry = ServiceRegistry
    val runtime by registry.nexusRuntime.state.collectAsState()
    return remember(runtime) {
        NexusPermissionSummary(
            phase = runtime.phase.name,
            binderAlive = runtime.binderAlive,
            uid = runtime.uid,
        )
    }
}

/**
 * 七变体 Provider 探测（控制台 Provider 卡与仪表盘读数共用同一口径）：
 * Shizuku 兼容家族由「已安装 / Binder 在线 / 已授权 / uid」四元探测；归墟
 * 自身（ABYSS_NEXUS）读运行态。归墟自身没有对应的 ShizukuVariant，走 probeById。
 */
private fun probeProviders(
    context: Context,
    shizukuStatus: ShizukuStatus,
    runtime: NexusRuntimeState,
): List<ProviderState> {
    val installed = ShizukuVariants.installed(context)
    val running = shizukuStatus as? ShizukuStatus.Running
    val binderAlive = running != null
    val authorized = running?.authorized == true
    val uid = running?.serverUid

    return ProviderId.entries.map { id ->
        val variant = ShizukuVariant.entries.firstOrNull { it.providerId == id }
        if (variant != null) {
            ProviderDetector.probe(
                variant = variant,
                installedPackage = installed.contains(variant),
                binderAlive = binderAlive,
                authorized = authorized,
                uid = uid,
            )
        } else {
            ProviderDetector.probeById(
                id = id,
                installedPackage = true,
                binderAlive = runtime.binderAlive,
                authorized = runtime.phase == NexusPhase.Ready,
                uid = runtime.uid,
            )
        }
    }
}

/**
 * 仪表盘归墟引擎卡的 Provider 读数（N-NXS-001 M4）：轻量口径 —— 只跑七变体
 * 探测并计数「可用」，不读审计 / 激活命令。Provider 矩阵仍是**展示 hint**
 * （SHL-006：不做「活跃 Provider」硬判定）。
 */
@Composable
fun rememberNexusProviderSummary(shizukuStatus: ShizukuStatus): NexusProviderSummary {
    val registry = ServiceRegistry
    val context = LocalContext.current
    val runtime by registry.nexusRuntime.state.collectAsState()
    return remember(runtime, shizukuStatus) {
        val providers = probeProviders(context, shizukuStatus, runtime)
        NexusProviderSummary(
            available = providers.count { it.status == ProviderStatus.AVAILABLE },
            total = providers.size,
        )
    }
}

private fun buildConsoleState(
    context: Context,
    shizukuStatus: ShizukuStatus,
    privilegeSnapshot: PrivilegeSnapshot,
    runtime: NexusRuntimeState,
    deviceProfile: com.abyss.tools.core.device.model.DeviceProfile?,
    compatibility: List<com.abyss.tools.core.device.compat.CompatVerdict>,
    centerModel: com.abyss.tools.backend.PrivilegeCenterController.Model?,
    archiveState: com.abyss.tools.core.device.archive.CompatArchiveChain.ArchiveState?,
    deviceArchiveState: com.abyss.tools.core.device.archive.DeviceArchiveState? = null,
): NexusConsoleState {
    val providers = probeProviders(context, shizukuStatus, runtime)

    // 归墟审计：SessionLog 里 toolId=nexus 的最近事件（新到旧，至多 8 条）。
    // 只读快照 + 人话 note；绝不包含命令明文（N-NXS-002 FR-010）。
    val audit = runCatching {
        ServiceRegistry.sessionLog.events()
            .filter { it.toolId == "nexus" }
            .takeLast(8)
            .reversed()
            .map { NexusAuditRow(atMs = it.atMs, text = it.note) }
    }.getOrDefault(emptyList())

    val adbCommand = NexusStarter.adbCommand(context.packageCodePath)
    // P3：设备环境读数 + 兼容性组合层输出（N-DPR-001 FR-008；N-DCP-001 §3.6 强制句②
    // ——UI 只读组合层输出，绝不直读裁决器 / 档案声明状态）。
    val channelNote = deviceProfile?.fieldNotes?.values?.firstOrNull { it == com.abyss.tools.device.NEED_GRANT }
    return NexusConsoleState(
        phase = runtime.phase.name,
        binderAlive = runtime.binderAlive,
        uid = runtime.uid,
        capabilities = runtime.capabilities.map { it.name },
        note = runtime.note,
        providers = providers,
        adbCommand = adbCommand,
        hookEnabled = false,
        tier = privilegeSnapshot.tier.label,
        tierCapabilities = privilegeSnapshot.capabilities.map { it.label },
        tierMissing = privilegeSnapshot.toNextTier?.second?.map { it.label } ?: emptyList(),
        audit = audit,
        activationChannels = NexusConsoleLogic.activationChannels(adbCommand),
        execReady = runtime.execReady,
        sdkInt = Build.VERSION.SDK_INT,
        // ShizuPosed 检测失败按「暂不可读」展示，不猜状态
        shizuposed = runCatching {
            ShizuposedProbe(context) { ShizukuMonitor.current() is ShizukuStatus.Running }.probe()
        }.getOrNull(), // 理由：ShizuPosed 探测是可选能力，读不到按「暂不可读」展示，不参与任何放行
        deviceEnvironment = deviceProfile,
        deviceChannelNote = channelNote,
        compatibility = compatibility,
        backendPanel = centerModel?.let(::mapBackendPanel),
        builtinAuthorization = centerModel?.let(::mapBuiltinAuthorization),
        archiveSource = archiveState?.let(::mapArchiveSource),
        // 本机档案 = 与当前读数匹配的那条（全键 → 弱键 → null，不猜测）；档案流变化即重算
        deviceArchive = if (deviceArchiveState == null) null else deviceProfile?.let { p ->
            ServiceRegistry.deviceRepositoryOrNull()?.deviceArchive?.current(p)
        },
        // 当前读数是否足以归档（厂商 / 型号 / 代号齐全且识别结果非空）——决定空态文案
        deviceArchiveArchivable = deviceProfile?.let { DeviceArchiveTexts.isArchivable(it) } ?: false,
        deviceArchiveStatus = deviceArchiveState?.storeStatus ?: com.abyss.tools.core.device.archive.StoreStatus.OK,
        deviceArchiveNote = deviceArchiveState?.note,
    )
}

/** ADR-025 内置特权授权向导映射：控制器结论 → feature 值类型（零推断）。 */
private fun mapBuiltinAuthorization(
    m: com.abyss.tools.backend.PrivilegeCenterController.Model,
): com.abyss.tools.feature.shizukukit.BuiltinAuthorizationUi =
    com.abyss.tools.feature.shizukukit.BuiltinAuthorizationUi(
        phase = m.daemon.phase,
        lastReason = m.daemon.lastReason,
        asserted = m.daemon.asserted,
        ready = m.daemon.ready,
        busy = m.daemon.busy,
        routes = m.daemon.routes.map { r ->
            com.abyss.tools.feature.shizukukit.BuiltinRouteUi(
                kindKey = r.kind.name,
                label = r.kind.label,
                detail = r.kind.detail,
                suPath = r.suPath,
                command = r.command,
            )
        },
        wireless = com.abyss.tools.feature.shizukukit.WirelessChannelUi(
            pairedKeyPresent = m.wireless.pairedKeyPresent,
            connected = m.wireless.connected,
            endpoint = m.wireless.endpoint,
            asserted = m.wireless.asserted,
            busy = m.wireless.busy,
            migrationNote = m.wireless.migrationNote,
        ),
        hint = m.lastResultHint,
    )

/** P5 档案来源层映射（FR-006：直译链快照——零推断，降级原因如实展示）。 */
private fun mapArchiveSource(
    s: com.abyss.tools.core.device.archive.CompatArchiveChain.ArchiveState,
): com.abyss.tools.feature.shizukukit.ArchiveSourceUi =
    com.abyss.tools.feature.shizukukit.ArchiveSourceUi(
        label = when (s.dataSource) {
            is com.abyss.tools.core.device.compat.DataSource.RemoteCurrent -> "远程签名档案（本会话验签接收）"
            is com.abyss.tools.core.device.compat.DataSource.RemoteCached -> "缓存档案（上次会话接收——不具授权资格）"
            is com.abyss.tools.core.device.compat.DataSource.LocalBuiltin -> "内置兜底档案（随 APK 分发）"
            com.abyss.tools.core.device.compat.DataSource.None -> "无档案（默认拒绝）"
        },
        revision = s.revision,
        generatedAt = s.generatedAt,
        note = s.note,
    )

/**
 * P4 权限后端分区映射（FR-016/017）：核心层结论 → feature 值类型。
 * 全部字段直译（零推断——状态 / 等级 / 会话 / 未完成都来自核心层裁决）。
 */
private fun mapBackendPanel(
    m: com.abyss.tools.backend.PrivilegeCenterController.Model,
): com.abyss.tools.feature.shizukukit.BackendPanelState =
    com.abyss.tools.feature.shizukukit.BackendPanelState(
        rootBackend = m.availability?.let { a ->
            com.abyss.tools.feature.shizukukit.RootBackendInfo(
                suSummary = a.suPath ?: "未找到 su",
                families = a.families,
                statusText = if (a.probeUsable) "可用" else "不可用",
                available = a.probeUsable,
            )
        } ?: com.abyss.tools.feature.shizukukit.RootBackendInfo(
            // 探测在途（进入页面即触发采集）——如实「探测中」，不猜可用性
            suSummary = "探测中",
            families = emptyList(),
            statusText = "探测中",
            available = false,
        ),
        researchBackends = m.research.map { (name, status) ->
            com.abyss.tools.feature.shizukukit.ResearchBackendInfo(
                displayName = name,
                verificationText = status,
            )
        },
        enginePhase = m.enginePhase,
        lastElevation = m.lastElevation,
        identityHint = m.lastResultHint,
        sessions = m.sessions.map { s ->
            com.abyss.tools.feature.shizukukit.SessionRow(summary = formatSessionRow(s))
        },
        pendingConfirmation = m.pending?.let { p ->
            com.abyss.tools.feature.shizukukit.PendingConfirmation(
                operationTitle = p.operationTitle,
                riskNote = p.riskNote,
                backendName = p.backendName,
            )
        },
        // P11-B：全后端五层总览（值类型直译——feature 零后端类型，I-12）
        overviews = m.overviews.map { o ->
            com.abyss.tools.feature.shizukukit.BackendOverviewInfo(
                backendId = o.backendId,
                displayName = o.displayName,
                trackLabel = o.trackLabel,
                statusText = o.statusText,
                layerLines = o.layerLines,
                s5Lines = o.s5Lines,
                unavailableReason = o.unavailableReason,
                honestyNote = o.honestyNote,
            )
        },
        // P11-E：钉选管理 + 调度轨迹（值类型直译——回退可见性 / 诚实结果 / 审计落账状态）
        pins = mapPinsUi(m.pins),
        lastDispatch = m.lastDispatch?.let(::mapDispatchTraceUi),
        dispatchHistory = m.dispatchHistory.map(::mapDispatchTraceUi),
        // P11-F 后续（F-POST-01）：审计存储健康提示直译（null = 健康 / 未装配）
        auditStorageNote = m.auditStorageNote,
    )

/** P11-E：钉选状态直译（纯函数，供 JVM 单测）。 */
internal fun mapPinsUi(
    pins: List<com.abyss.tools.backend.PrivilegeCenterController.OperationPinUi>,
): List<com.abyss.tools.feature.shizukukit.OperationPinInfo> = pins.map { p ->
    com.abyss.tools.feature.shizukukit.OperationPinInfo(
        operationId = p.operationId,
        operationTitle = p.operationTitle,
        effectiveChoiceText = p.effectiveChoiceText,
        operationOverride = p.operationOverride,
        options = p.options.map { o ->
            com.abyss.tools.feature.shizukukit.PinOptionInfo(
                backendId = o.backendId,
                displayName = o.displayName,
                eligible = o.eligible,
                rejectionReason = o.rejectionReason,
            )
        },
    )
}

/** P11-E：调度轨迹直译（纯函数，供 JVM 单测；零推断——回退 / 淘汰原因 / 可否重试 / 审计是否落账全部来自核心层）。 */
internal fun mapDispatchTraceUi(
    t: com.abyss.tools.backend.PrivilegeCenterController.DispatchTraceUi,
): com.abyss.tools.feature.shizukukit.DispatchTraceInfo =
    com.abyss.tools.feature.shizukukit.DispatchTraceInfo(
        operationId = t.operationId,
        operationTitle = t.operationTitle,
        outcome = t.outcome,
        selectedBackendId = t.selectedBackendId,
        selectionReason = t.selectionReason,
        rejectedCandidates = t.rejectedCandidates,
        // P11-F：回退记录按结构化字段直译（feature 层不再解析核心层字符串格式）
        fallbacks = t.fallbacks.map { f ->
            com.abyss.tools.feature.shizukukit.FallbackInfo(f.fromBackendId, f.toBackendId, f.cause, f.decision)
        },
        executionRequestSent = t.executionRequestSent,
        sideEffects = t.sideEffects,
        retryAllowed = t.retryAllowed,
        failureKind = t.failureKind,
        humanDetail = t.humanDetail,
        auditDurable = t.auditDurable,
        endedAtEpochMs = t.endedAtEpochMs,
    )


/** 会话行（紧凑人话；不含命令明文——INCOMPLETE 如实展示「未完成」）。 */
private fun formatSessionRow(
    s: com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession,
): String = buildString {
    append(s.sessionId.take(10))
    append(" · ").append(s.operationId)
    append(" · ").append(
        when (s.outcome) {
            com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession.Outcome.VERIFIED ->
                "通过（${s.elevation?.label ?: "未知等级"}）"
            com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession.Outcome.INCOMPLETE -> "未完成"
            com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession.Outcome.FAILED ->
                s.errorDetail?.let { "失败：$it" } ?: "失败"
            else -> s.outcome.name
        },
    )
}

/**
 * P11-E：钉选管理的用户动作 → 控制器（双壳宿主共用的唯一映射）。返回是否已受理——
 * 不合法的操作 / 后端标识或偏好存储未装配时为 false（同步，UI 状态不变）；受理后的写入在
 * IO 线程异步完成，写入失败由控制器写入人话提示。宿主不依赖返回值。
 */
fun com.abyss.tools.backend.PrivilegeCenterController.applyPinAction(
    action: com.abyss.tools.feature.shizukukit.PinAction,
): Boolean = when (action) {
    is com.abyss.tools.feature.shizukukit.PinAction.PinBackend ->
        setDispatchChoice(action.operationId, com.abyss.tools.core.privilege.backend.schedule.DispatchChoice.Pin(action.backendId))
    is com.abyss.tools.feature.shizukukit.PinAction.UseAuto ->
        setDispatchChoice(action.operationId, com.abyss.tools.core.privilege.backend.schedule.DispatchChoice.Auto)
    is com.abyss.tools.feature.shizukukit.PinAction.ResetToDefault ->
        clearDispatchChoice(action.operationId)
}
