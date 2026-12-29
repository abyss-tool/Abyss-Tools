package com.abyss.tools.backend

import android.content.Context
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.device.compose.DeviceDigest
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession
import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSessionStore
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe
import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * U10 · 权限中心后端分区宿主控制器（N-RTB-001 FR-016/017，P4 批次）。
 *
 * 职责边界（I-12：feature 零直连后端——本类是 :app 装配桥）：
 *  - **只读状态扇出**：su 存在性 / 家族 / 引擎相位 / 最近断言等级 / 会话记录，
 *    全部消费核心层正式结论（RootAvailabilityProbe / 引擎状态机 / ExecutionSession），
 *    本类零推断、零缓存权限结论；
 *  - **执行发起**：唯一入口 [runIdentityProbe]（用户点击触发——无任何自动 /
 *    启动执行路径）；用户确认经 [PendingUi] + [CompletableDeferred] 挂起等待
 *    UI 对话框结论——引擎绝不代答；
 *  - **审计桥**：引擎会话终态 → SessionLog（toolId=privilege，与归墟审计同构
 *    通道）+ DiagnosticsLog；**不写命令明文**（auditLine 已保证）。
 */
class PrivilegeCenterController(
    private val appContext: Context,
    private val registry: com.abyss.tools.core.privilege.backend.BackendRegistry,
    private val backend: RootSuBackend,
    private val engine: PrivilegeExecutionEngine,
    private val sessionStore: ExecutionSessionStore,
    private val deviceRepository: DeviceRepository,
    /** 组合层同源档案集（P5 档案源落地前为空集——诚实 UNKNOWN，不伪造 VERIFIED）。 */
    private val compatRecords: () -> List<com.abyss.tools.core.device.compat.CompatProfile> = { emptyList() },
) {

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
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(Model())
    val state: StateFlow<Model> = _state.asStateFlow()

    /** 挂起中的确认（null = 无在途确认——同一时刻至多一个对话框）。 */
    @Volatile
    private var pendingGate: CompletableDeferred<Boolean>? = null

    init {
        refreshAvailability()
        refreshSessions()
        refreshResearch()
    }

    /** su 存在性 / 家族探测（IO 采集 + 纯判定；进入页面与执行后调用）。 */
    fun refreshAvailability() {
        scope.launch {
            val inputs = withContext(Dispatchers.IO) {
                runCatching { RootBackendAssembly.probeInputs(appContext) }.getOrNull() // 理由：探测失败保持上一拍状态（不猜可用）
            } ?: return@launch
            val availability = RootAvailabilityProbe.evaluate(inputs)
            _state.value = _state.value.copy(
                availability = AvailabilityUi(
                    suPath = availability.suPath,
                    families = availability.detectedFamilies.map { it.displayName },
                    probeUsable = availability.probeUsable,
                ),
            )
        }
    }

    /**
     * 用户确认回调（确认对话框按钮）：结论送达挂起中的引擎调用。
     * 无在途确认时忽略（对话框关闭竞态——不误伤下一次执行）。
     */
    fun answerConfirmation(approved: Boolean) {
        val gate = pendingGate ?: return
        pendingGate = null
        _state.value = _state.value.copy(pending = null)
        gate.complete(approved)
    }

    /**
     * 发起身份验证闭环（用户点击触发——引擎 16 阶段闭环的唯一 UI 入口；
     * 未经用户点击不会发生任何后端调用）。
     */
    fun runIdentityProbe() {
        scope.launch {
            val profile: DeviceProfile? = deviceRepository.profile.value
            val request = PrivilegeExecutionEngine.ExecutionRequest(
                operation = RootOperation.IDENTITY_PROBE,
                backendId = RootSuBackend.BACKEND_ID,
                deviceProfile = profile,
                compatVerdicts = deviceRepository.compatibility.value,
                compatRecords = compatRecords(),
                userConfirmation = PrivilegeExecutionEngine.UserConfirmation { operation, backendName ->
                    // 展示操作内容与风险 → 挂起等待用户明确结论（true / false）
                    val gate = CompletableDeferred<Boolean>()
                    pendingGate = gate
                    _state.value = _state.value.copy(
                        pending = PendingUi(
                            operationTitle = operation.displayName,
                            riskNote = operation.riskNote,
                            backendName = backendName,
                        ),
                    )
                    val answer = gate.await()
                    _state.value = _state.value.copy(pending = null)
                    pendingGate = null
                    answer
                },
                deviceDigest = profile?.let { runCatching { DeviceDigest.of(it) }.getOrNull() } ?: "", // 理由：摘要计算失败按空串（会话仅少一个引用位）
            )
            when (val result = engine.execute(request)) {
                is PrivilegeExecutionEngine.ExecutionResult.Success -> _state.value = _state.value.copy(
                    lastElevation = result.elevation.label,
                    lastResultHint = "身份断言通过：${result.elevation.label}（会话 ${result.sessionId}）",
                )
                is PrivilegeExecutionEngine.ExecutionResult.Rejected -> _state.value = _state.value.copy(
                    lastResultHint = "未完成：${result.humanDetail}",
                )
            }
            refreshSessions()
            refreshAvailability()
        }
    }

    /** 会话快照刷新（执行后 / 进入页面）。 */
    fun refreshSessions() {
        _state.value = _state.value.copy(
            enginePhase = engine.currentState(RootSuBackend.BACKEND_ID).name,
            sessions = runCatching { sessionStore.recent(8) }.getOrDefault(emptyList()), // 理由：读档失败按空列表（不阻断展示）
        )
    }

    /** 研究登记刷新（注册表快照——只读展示，无执行面）。 */
    fun refreshResearch() {
        _state.value = _state.value.copy(
            research = registry.byTrack(BackendTrack.TEMPORARY_ROOT_RESEARCH).map {
                it.metadata().displayName to it.metadata().verificationStatus.name
            },
        )
    }

    /** 审计桥：引擎会话终态 → SessionLog + DiagnosticsLog（无命令明文）。 */
    companion object {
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
