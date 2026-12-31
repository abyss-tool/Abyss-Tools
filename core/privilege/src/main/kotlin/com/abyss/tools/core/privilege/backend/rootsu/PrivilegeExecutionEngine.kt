package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.backend.BackendRegistry
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.CompatibilityRejectionReason
import com.abyss.tools.core.privilege.backend.EngineStateMachine
import com.abyss.tools.core.privilege.backend.PreFlight
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase
import com.abyss.tools.core.privilege.NexusStartSpec
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import java.util.concurrent.ConcurrentHashMap

/**
 * U10 · 权限执行引擎（任务书 §六 16 阶段闭环，P4 批次）——把 P2-B 状态机
 * 前置能力落成实际执行流。
 *
 * 一次 [execute] = 完整闭环：设备环境（调用方探测，传入）→ PreFlight 资格门
 * → 后端发现（registry）→ 可用性实查 → 并发互斥 → 显式重开状态机 → 用户
 * 确认（显式回调——未经确认不执行）→ requestAuthorization（su 弹窗授权）→
 * 身份断言（ElevationJudge 判级）→ 后置验证 → 会话记录 + 审计。
 *
 * 纪律（任务书 §六）：
 *  - 未通过 PreFlight 不得进入执行阶段；未获明确授权不得执行；
 *  - **同后端并发互斥**：互斥先于任何状态机推进——在途请求独占状态机，
 *    后到请求如实拒绝（BUSY_IN_FLIGHT），不排队重放、不污染在途相位；
 *  - **每次闭环显式重开**（[EngineStateMachine.restart]，A-006 / FR-012）：
 *    不缓存旧结论、不复活旧 AUTHORIZED——终局态无出边，重开是唯一入口；
 *  - 非法转换被 [EngineStateMachine] 拒绝（转换表唯一裁决——本引擎不绕过）；
 *  - 后端失败绝不标记成功（五态口径：SUBMITTED → RETURNED → EXIT_ZERO →
 *    VERIFIED 逐级判定，退出码零 ≠ 目标实现）；
 *  - 引擎中断 / 应用退出 → 会话 INCOMPLETE（恢复后如实展示，不误记成功）。
 *
 * **零任意命令面**：引擎只执行 [RootOperation] 注册表的固定命令——不接收
 * 外部命令字符串；UI / 外部调用方经 [ExecutionRequest]（值对象）发起。
 */
class PrivilegeExecutionEngine(
    private val registry: BackendRegistry,
    private val sessionStore: ExecutionSessionStore,
    private val audit: (ExecutionSession) -> Unit = {},
    private val clockMs: () -> Long = System::currentTimeMillis,
    /**
     * P11-C（F-4）：载荷执行器——引擎私有装配注入（不进 ServiceRegistry、
     * 无 getter；引擎是唯一调用方，调用点在授权闭环内：身份断言 ≥ 操作
     * [RootOperation.minElevation] 之后、终态会话落账之前）。未接线而请求
     * 带载荷 → fail-closed 拒绝（绝不静默跳过）。
     */
    private val payloadExecutor: OperationPayloadExecutor? = null,
    /**
     * P11-D（F-4 NOTE-1）：apkPath 等值断言的宿主事实源（装配层注入——Android 侧
     * = `packageCodePath`）。载荷操作的 `apkPath` 必须与本包代码路径规范化后逐段
     * 相同（类路径 = 本 APK 是唯一允许的 root app_process 类路径）。未接线而请求
     * 带载荷 → fail-closed 拒绝（与 payloadExecutor 缺失同款语义）。
     */
    private val apkPathPolicy: ApkPathPolicy? = null,
) {

    /** 执行请求（值对象——操作白名单 + 目标后端 + 上下文）。 */
    data class ExecutionRequest(
        val operation: RootOperation,
        val backendId: String,
        val deviceProfile: DeviceProfile?,
        val compatVerdicts: List<CompatVerdict>,
        val compatRecords: List<CompatProfile>,
        /** 用户确认（任务书 §六.9：展示操作与风险 → 用户明确确认——引擎绝不代答）。 */
        val userConfirmation: UserConfirmation,
        /** 设备摘要（DeviceDigest——会话记录引用用）。 */
        val deviceDigest: String,
        /** P11-C（F-4）：执行载荷（封闭 sealed——操作匹配与合规性由引擎前置校验）。 */
        val payload: OperationPayload? = null,
    )

    /** 用户确认交互（宿主实现 UI 对话框；引擎只消费结论）。 */
    fun interface UserConfirmation {
        /** 展示操作内容与风险，等待用户明确确认（true / false）。 */
        suspend fun confirm(operation: RootOperation, backendDisplayName: String): Boolean
    }

    /** 执行结论（终态 + 相位 + 原因 + 会话引用）。 */
    sealed interface ExecutionResult {
        /** 成功（唯一路径：身份断言 + 后置条件双双通过——恒 AUTHORIZED 终态）。 */
        data class Success(
            val sessionId: String,
            val elevation: PrivilegeElevation,
        ) : ExecutionResult

        data class Rejected(
            val phase: PrivilegeEnginePhase?,
            val reason: RejectionKind,
            val humanDetail: String,
            val sessionId: String,
        ) : ExecutionResult
    }

    /** 拒绝原因分类（可追溯——任务书 §八「提供可追溯原因」）。 */
    enum class RejectionKind {
        BACKEND_NOT_REGISTERED,   // 后端未注册（发现失败）
        BACKEND_UNAVAILABLE,      // 后端不可用（探测 / 状态实查失败）
        PREFLIGHT_REJECTED,       // 资格门拒绝（兼容性不具资格 / 设备读数未就绪）
        USER_DENIED,              // 用户拒绝确认
        AUTHORIZATION_FAILED,     // 后端授权失败（su 拒绝 / 超时）
        IDENTITY_FAILED,          // 身份断言失败
        POST_CONDITION_FAILED,    // 后置条件验证失败
        OPERATION_PAYLOAD_INVALID, // P11-C（F-4）：操作 ↔ 载荷不匹配 / 启动规格环境不合规（前置校验拒绝）
        OPERATION_EXECUTION_FAILED, // P11-C（F-4）：载荷提交失败（执行面未接线 / su 早退 / 通道异常）
        BUSY_IN_FLIGHT,           // 同后端并发请求互斥（未进入闭环——终相位为 null）
    }

    /** 同后端互斥（并发不绕过授权检查 / 不重复执行——任务书 §六）。 */
    private val inFlight = ConcurrentHashMap<String, Boolean>()

    /** 引擎状态机（每后端一台，互不串扰；在途请求独占本后端状态机）。 */
    private val machines = ConcurrentHashMap<String, EngineStateMachine>()

    /** 当前相位快照（后端未执行过 = INSPECTING 初始态）。 */
    fun currentState(backendId: String): PrivilegeEnginePhase =
        machines[backendId]?.phase ?: PrivilegeEnginePhase.INSPECTING

    /**
     * P11-B · 在途互斥只读查询（能力矩阵运行时轴输入——纯观察面，零行为变化）。
     * true = 该后端已有执行在途（BUSY_IN_FLIGHT 事实）。
     */
    fun isInFlight(backendId: String): Boolean = inFlight[backendId] == true

    /**
     * 执行完整闭环。任何拒绝 / 失败路径都会落会话记录 + 审计——**结论与
     * 记录原子对应**（先记录后返回，返回时记录必然已写）。
     *
     * 排序纪律：互斥先于状态机推进——阶段 1~4（资格评估 / 发现 / 可用性 /
     * 互斥）全部完成后才 restart + 推进状态机；在途请求的状态机不被后到
     * 请求触碰。
     */
    suspend fun execute(request: ExecutionRequest): ExecutionResult {
        val sessionId = SessionId.generate()
        val startMs = clockMs()
        val sm = machines.computeIfAbsent(request.backendId) { EngineStateMachine() }

        // 阶段 0（P11-C · F-4）：操作 ↔ 载荷一致性前置校验（fail-closed）——
        // 坏载荷绝不进闭环（连用户确认都不打扰）；拒绝同样落会话 + 审计
        // （endPhase=null 形态与 BUSY_IN_FLIGHT 同款——不触碰状态机）。
        when (val check = validatePayload(request)) {
            is PayloadCheck.Reject -> return reject(
                sessionId, request, null,
                RejectionKind.OPERATION_PAYLOAD_INVALID,
                check.reason,
                ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, startMs,
            )
            PayloadCheck.Ok -> Unit
        }
        // 载荷请求但执行面未接线：fail-closed（同前置拒绝——不进闭环）。
        if (request.payload != null && payloadExecutor == null) {
            return reject(
                sessionId, request, null,
                RejectionKind.OPERATION_EXECUTION_FAILED,
                "执行面未接线（payloadExecutor 缺失）——拒绝执行载荷操作",
                ExecutionSession.ErrorKind.EXECUTION_ERROR, startMs,
            )
        }

        // 阶段 1：PreFlight 资格评估（纯函数，不碰状态机——未通过不进入执行阶段）
        val pre = PreFlight.evaluate(
            profile = request.deviceProfile,
            verdicts = request.compatVerdicts,
            records = request.compatRecords,
            adapterId = request.backendId,
            registry = AdapterRegistryQuery { registry.isRegistered(it) },
        )

        // 阶段 2：后端发现（未注册不能假定可用）
        val backend: PrivilegeBackend = registry.find(request.backendId)
            ?: return reject(
                sessionId, request, PrivilegeEnginePhase.UNKNOWN_DEVICE,
                RejectionKind.BACKEND_NOT_REGISTERED,
                "后端未注册（adapterId=${request.backendId}）",
                ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, startMs,
            )

        // 阶段 3：可用性实查（每次都查——状态不缓存）
        when (backend.status()) {
            BackendStatus.AVAILABLE -> Unit
            BackendStatus.REGISTERED -> return reject(
                sessionId, request, PrivilegeEnginePhase.ERROR,
                RejectionKind.BACKEND_UNAVAILABLE,
                "后端仅占位登记（研究轨道，不可执行）",
                ExecutionSession.ErrorKind.BACKEND_UNAVAILABLE, startMs,
            )
            else -> return reject(
                sessionId, request, PrivilegeEnginePhase.ERROR,
                RejectionKind.BACKEND_UNAVAILABLE,
                "后端不可用（未探测到可用 Root 环境）",
                ExecutionSession.ErrorKind.BACKEND_UNAVAILABLE, startMs,
            )
        }

        // 阶段 4：并发互斥（在途请求独占状态机；后到请求不进入闭环——终相位 null）
        if (inFlight.putIfAbsent(request.backendId, true) != null) {
            return reject(
                sessionId, request, null,
                RejectionKind.BUSY_IN_FLIGHT,
                "该后端已有执行在途（并发请求被拒）",
                null, startMs,
            )
        }
        try {
            // 阶段 4.5：闭环开启即落 INCOMPLETE 初始行（任务书 §七 / FR-012：
            // 引擎中断 / 应用退出 → 会话 INCOMPLETE——恢复扫描按**末次记录**判别，
            // 终态行到达后自然覆盖；本行不进审计——审计只记终态）。
            // SUBMITTED 语义持久化：未到终态的会话在恢复时如实展示「上次未完成」。
            sessionStore.append(
                ExecutionSession(
                    sessionId = sessionId,
                    operationId = request.operation.operationId,
                    backendId = request.backendId,
                    deviceDigestShort = request.deviceDigest.take(8),
                    startedAtEpochMs = startMs,
                    endedAtEpochMs = null,
                    endPhase = null,
                    userAuthorized = false,
                    outcome = ExecutionSession.Outcome.INCOMPLETE,
                    elevation = null,
                    backendReturnSummary = null,
                    postCondition = ExecutionSession.PostCondition.UNVERIFIED,
                    errorKind = null,
                    errorDetail = null,
                    anomaly = null,
                ),
            )

            // 阶段 5：显式重开 + 前置段推进（A-006：全量重评估，不复活旧结论）
            sm.restart()
            if (pre.nextPhase == PrivilegeEnginePhase.INSPECTING) {
                // 设备读数未就绪（探测在途）——状态机停留 INSPECTING，不冒进
                return reject(
                    sessionId, request, PrivilegeEnginePhase.INSPECTING,
                    RejectionKind.PREFLIGHT_REJECTED,
                    "设备读数未就绪（探测在途），稍后重试",
                    ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, startMs,
                )
            }
            sm.advance(PrivilegeEnginePhase.DEVICE_IDENTIFIED, "设备读数就绪")
            sm.advance(PrivilegeEnginePhase.COMPATIBILITY_CHECKING, "兼容性资格评估（组合层 verdict）")
            when (pre.nextPhase) {
                PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED ->
                    sm.advance(PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED, "资格门通过（VERIFIED ∧ 具资格来源）")
                PrivilegeEnginePhase.UNSUPPORTED -> {
                    sm.advance(PrivilegeEnginePhase.UNSUPPORTED, "档案声明式排除")
                    return reject(
                        sessionId, request, PrivilegeEnginePhase.UNSUPPORTED,
                        RejectionKind.PREFLIGHT_REJECTED,
                        "资格门拒绝：设备在此档案中被声明式排除",
                        ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, startMs,
                    )
                }
                else -> {
                    val reason = pre.rejection ?: CompatibilityRejectionReason.NO_PROFILE
                    sm.advance(PrivilegeEnginePhase.UNKNOWN_DEVICE, "资格门拒绝：${reason.humanText}")
                    return reject(
                        sessionId, request, PrivilegeEnginePhase.UNKNOWN_DEVICE,
                        RejectionKind.PREFLIGHT_REJECTED,
                        "资格门拒绝：${reason.humanText}",
                        ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, startMs,
                    )
                }
            }

            // 阶段 6：用户显式确认（引擎绝不代答——未确认不执行）
            sm.advance(PrivilegeEnginePhase.AUTHORIZATION_PENDING, "待用户确认操作")
            val approved = request.userConfirmation.confirm(request.operation, backend.metadata().displayName)
            if (!approved) {
                sm.advance(PrivilegeEnginePhase.PERMISSION_DENIED, "用户在确认对话框拒绝")
                return reject(
                    sessionId, request, PrivilegeEnginePhase.PERMISSION_DENIED,
                    RejectionKind.USER_DENIED,
                    "用户拒绝了本次操作",
                    ExecutionSession.ErrorKind.USER_DENIED, startMs, userAuthorized = false,
                )
            }

            // 阶段 7：后端授权（su 弹窗 = 用户动作；拒绝 / 超时 → PERMISSION_DENIED）
            sm.advance(PrivilegeEnginePhase.AUTHORIZING, "等待 root 管理器授权（su 弹窗）")
            val handle = backend.requestAuthorization()
            handle.fold(
                onSuccess = { sm.advance(PrivilegeEnginePhase.VERIFYING, "su 调用被接受，进入身份断言") },
                onFailure = {
                    sm.advance(PrivilegeEnginePhase.PERMISSION_DENIED, it.message ?: "后端授权失败")
                    return reject(
                        sessionId, request, PrivilegeEnginePhase.PERMISSION_DENIED,
                        RejectionKind.AUTHORIZATION_FAILED,
                        it.message ?: "授权失败",
                        ExecutionSession.ErrorKind.AUTHORIZATION_TIMEOUT,
                        startMs, userAuthorized = true,
                    )
                },
            )

            // 阶段 8：身份断言（ElevationJudge——唯一可信源；失败绝不进 AUTHORIZED）
            val elevation = backend.verifyGrantedCapabilities().fold(
                onSuccess = { it },
                onFailure = {
                    sm.advance(PrivilegeEnginePhase.VERIFICATION_FAILED, it.message ?: "身份断言失败")
                    return reject(
                        sessionId, request, PrivilegeEnginePhase.VERIFICATION_FAILED,
                        RejectionKind.IDENTITY_FAILED,
                        it.message ?: "身份断言失败",
                        ExecutionSession.ErrorKind.IDENTITY_FAILED,
                        startMs, userAuthorized = true,
                    )
                },
            )

            // 阶段 9：后置条件验证（IDENTITY_PROBE 的后置 = 判级证据链完整；
            // P11-C（F-4）起业务操作在此挂各自后置——无法验证记 UNVERIFIED 不伪造）
            val post = verifyPostCondition(request.operation, elevation)
            if (post == ExecutionSession.PostCondition.UNVERIFIED) {
                sm.advance(PrivilegeEnginePhase.ERROR, "后置条件无法验证（不伪造成功）")
                return reject(
                    sessionId, request, PrivilegeEnginePhase.ERROR,
                    RejectionKind.POST_CONDITION_FAILED,
                    "后置条件无法验证（授权通过但身份未达 Root）",
                    ExecutionSession.ErrorKind.POST_CONDITION_FAILED,
                    startMs, userAuthorized = true,
                )
            }

            // 阶段 9.5（P11-C · F-4）：载荷提交——身份断言 ≥ 操作 minElevation
            // 之后、终态会话落账之前（引擎是执行器唯一调用方）。提交失败如实
            // OPERATION_EXECUTION_FAILED（fail-closed，绝不伪造成功）。
            if (request.payload != null) {
                val executor = requireNotNull(payloadExecutor) // 阶段 0 已校验非空——防御性断言
                val submitted = executor.execute(request.payload)
                if (submitted.isFailure) {
                    val cause = submitted.exceptionOrNull()
                    sm.advance(
                        PrivilegeEnginePhase.ERROR,
                        "载荷提交失败（${cause?.message ?: cause?.javaClass?.simpleName ?: "未知"}）",
                    )
                    return reject(
                        sessionId, request, PrivilegeEnginePhase.ERROR,
                        RejectionKind.OPERATION_EXECUTION_FAILED,
                        "启动载荷提交失败：${cause?.message ?: cause?.javaClass?.simpleName ?: "未知原因"}",
                        ExecutionSession.ErrorKind.EXECUTION_ERROR,
                        startMs, userAuthorized = true,
                    )
                }
            }

            // 阶段 10：终态 + 会话 + 审计
            sm.advance(PrivilegeEnginePhase.AUTHORIZED, "身份断言通过（等级=${elevation.label}）")
            val session = ExecutionSession(
                sessionId = sessionId,
                operationId = request.operation.operationId,
                backendId = request.backendId,
                deviceDigestShort = request.deviceDigest.take(8),
                startedAtEpochMs = startMs,
                endedAtEpochMs = clockMs(),
                endPhase = PrivilegeEnginePhase.AUTHORIZED,
                userAuthorized = true,
                outcome = ExecutionSession.Outcome.VERIFIED,
                elevation = elevation,
                backendReturnSummary = terminalSummary(request.operation, elevation),
                postCondition = post,
                errorKind = null,
                errorDetail = null,
                anomaly = null,
            )
            sessionStore.append(session)
            audit(session)
            return ExecutionResult.Success(sessionId, elevation)
        } finally {
            inFlight.remove(request.backendId)
        }
    }

    /**
     * 后置条件（任务书 §八：区分「请求已提交 / 已返回 / 退出码零 / 目标已验证 /
     * 最终成功」）。P4 操作集（IDENTITY_PROBE）的后置 = 断言读回完整可解析——
     * 断言已由阶段 8 保证；故本操作按判级结果裁决。P11-C（F-4）起业务操作
     * 按各自 [RootOperation.minElevation] 裁决（nexus-daemon-start = ROOT_UID）。
     */
    private fun verifyPostCondition(
        operation: RootOperation,
        elevation: PrivilegeElevation,
    ): ExecutionSession.PostCondition = when (operation) {
        RootOperation.IDENTITY_PROBE ->
            // 身份断言操作的后置即断言本身：uid=0 才算目标达成（授权了但身份
            // 未达 root——如实 UNVERIFIED，绝不记成功）——现役语义零变化
            if (elevation.rank >= PrivilegeElevation.ROOT_UID.rank) {
                ExecutionSession.PostCondition.VERIFIED
            } else {
                ExecutionSession.PostCondition.UNVERIFIED
            }

        RootOperation.NEXUS_DAEMON_START ->
            // daemon 启动的引擎侧后置 = 身份断言达操作下限（ROOT_UID）；
            // 「命令已提交」由阶段 9.5 载荷执行保证，「daemon 已就绪」不在
            // 引擎裁决面（NexusRuntimeMonitor Binder 探测独立裁决——不伪造）
            if (elevation.rank >= operation.minElevation.rank) {
                ExecutionSession.PostCondition.VERIFIED
            } else {
                ExecutionSession.PostCondition.UNVERIFIED
            }
    }

    /** P11-D（F-4 NOTE-2）：载荷前置校验结论（sealed——无布尔兜底，调用方穷尽处理）。 */
    private sealed interface PayloadCheck {
        data object Ok : PayloadCheck
        data class Reject(val reason: String) : PayloadCheck
    }

    /**
     * P11-C（F-4）/ P11-D（NOTE-2）：载荷前置校验——**结构化穷尽 when**。
     *
     * 外层 `when (operation)` 对 [RootOperation] 枚举穷尽、内层 `when (payload)`
     * 对 sealed [OperationPayload] 穷尽：新增操作或载荷类型时编译器强制补分支，
     * 不存在「else → 放行」兜底；任何未显式允许的组合都是拒绝。
     */
    private fun validatePayload(request: ExecutionRequest): PayloadCheck {
        val payload = request.payload
        return when (request.operation) {
            RootOperation.IDENTITY_PROBE -> when (payload) {
                // 只读身份断言无载荷——走完闭环即目标达成
                null -> PayloadCheck.Ok
                is OperationPayload.NexusDaemonStart ->
                    PayloadCheck.Reject("操作 ${request.operation.operationId} 不接受任何载荷（实际 NexusDaemonStart）——拒绝")
            }

            RootOperation.NEXUS_DAEMON_START -> when (payload) {
                // 无载荷走完闭环等于免载荷执行——fail-closed 前置拒绝
                null -> PayloadCheck.Reject("操作 nexus-daemon-start 必须携带 NexusDaemonStart 载荷（实际 无载荷）——拒绝")
                is OperationPayload.NexusDaemonStart -> validateDaemonStartPayload(payload)
            }
        }
    }

    /** daemon 启动载荷：环境合规（ADR-020 starter 红线）→ apkPath 等值（NOTE-1）。 */
    private fun validateDaemonStartPayload(payload: OperationPayload.NexusDaemonStart): PayloadCheck {
        if (!OperationPayload.validateNexusDaemonSpec(payload.spec)) {
            return PayloadCheck.Reject("启动规格环境不合规（ADR-020 starter 红线：BOOTCLASSPATH 须保留、仅可 unset CLASSPATH）——拒绝")
        }
        // 主类与进程名钉死为规格默认常量：类路径已是本 APK，但 root 身份下不得经载荷
        // 改跑其它入口类或伪装进程名（独立审查加固项）
        if (payload.spec.mainClass != NexusStartSpec.DEFAULT_MAIN_CLASS || payload.spec.niceName != NexusStartSpec.DEFAULT_NICE_NAME) {
            return PayloadCheck.Reject("启动规格 mainClass / niceName 须为默认常量（不接受自定义入口类或进程名）——拒绝")
        }
        return when (val check = checkApkPath(payload.spec.apkPath)) {
            ApkPathInvariant.Check.Match -> PayloadCheck.Ok
            is ApkPathInvariant.Check.Mismatch -> PayloadCheck.Reject(
                "载荷 apkPath 与本包代码路径不一致（期望 ${check.expected}…，实际 ${check.actual}…）——拒绝（类路径必须 = 本 APK）",
            )
            is ApkPathInvariant.Check.IllegalActual -> PayloadCheck.Reject("${check.reason}——拒绝")
            is ApkPathInvariant.Check.IllegalExpected -> PayloadCheck.Reject("${check.reason}——拒绝")
        }
    }

    /** NOTE-1：等值断言须有宿主事实源——未接线 / 不可得均拒绝（fail-closed，不猜）。 */
    private fun checkApkPath(apkPath: String): ApkPathInvariant.Check {
        val policy = apkPathPolicy
            ?: return ApkPathInvariant.Check.IllegalExpected("apkPath 等值断言未接线（ApkPathPolicy 缺失）——无法确认类路径 = 本 APK")
        val expected = policy.expectedApkPath()
            ?: return ApkPathInvariant.Check.IllegalExpected("宿主包代码路径不可得——无法确认类路径 = 本 APK")
        return ApkPathInvariant.check(expected, apkPath)
    }

    /** P11-C（F-4）：终态会话人话摘要（逐操作诚实分层——VERIFIED 契约写明）。 */
    private fun terminalSummary(
        operation: RootOperation,
        elevation: PrivilegeElevation,
    ): String = when (operation) {
        RootOperation.IDENTITY_PROBE -> "身份断言通过（${elevation.label}）"
        // VERIFIED 契约 = 「已验证 Root 身份下提交了启动命令」；daemon 就绪
        // 由 Binder 探测独立裁决——不写「已就绪」（测试断言本措辞防漂移）
        RootOperation.NEXUS_DAEMON_START ->
            "启动命令已提交（Root 身份已验证：${elevation.label}）；daemon 就绪由 Binder 探测独立裁决"
    }

    /**
     * 拒绝收口：先落会话记录 + 审计，后返回结论（原子对应）。[endPhase] 为
     * null = 未进入闭环（BUSY_IN_FLIGHT——不动状态机）。
     */
    private fun reject(
        sessionId: String,
        request: ExecutionRequest,
        endPhase: PrivilegeEnginePhase?,
        kind: RejectionKind,
        humanDetail: String,
        errorKind: ExecutionSession.ErrorKind?,
        startMs: Long,
        // 默认 false：授权事实 = 用户已明确确认过本操作（fail-closed——
        // 从未发起确认的拒绝路径绝不记「用户已授权」）
        userAuthorized: Boolean = false,
    ): ExecutionResult.Rejected {
        val session = ExecutionSession(
            sessionId = sessionId,
            operationId = request.operation.operationId,
            backendId = request.backendId,
            deviceDigestShort = request.deviceDigest.take(8),
            startedAtEpochMs = startMs,
            endedAtEpochMs = clockMs(),
            endPhase = endPhase,
            userAuthorized = userAuthorized,
            outcome = ExecutionSession.Outcome.FAILED,
            elevation = null,
            backendReturnSummary = null,
            postCondition = ExecutionSession.PostCondition.NOT_APPLICABLE,
            errorKind = errorKind,
            errorDetail = humanDetail,
            anomaly = when (kind) {
                RejectionKind.AUTHORIZATION_FAILED -> ExecutionSession.Anomaly.TIMEOUT
                else -> null
            },
        )
        sessionStore.append(session)
        audit(session)
        return ExecutionResult.Rejected(endPhase, kind, humanDetail, sessionId)
    }
}
