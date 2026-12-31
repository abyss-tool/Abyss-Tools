package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * daemon 启动命令的固定载体前缀（ADR-020 D-5：仅 unset CLASSPATH，保留
 * BOOTCLASSPATH）。顶层 const——枚举构造期可引用（编译期内联）；执行串 =
 * 本前缀 + NexusStartSpec 单引号包裹的运行时参数（单测断言前缀锚）。
 */
const val SPAWN_CARRIER_PREFIX: String = "env -u CLASSPATH /system/bin/app_process"

/**
 * U10 · Root 操作白名单注册表（任务书 §5.3：每个受支持操作必须有明确的
 * 操作标识 / 参数校验 / 授权条件 / 执行策略和结果判定；N-RTB-001 FR-011）。
 *
 * P4 支持的操作集 = **身份断言类**（只读验证：`id` / `id -Z` / `CapEff` 读回
 * ——FR-006/007 断言动作）。不提供任意命令操作面——「将未定义的操作伪装成
 * 已支持能力」是红线；后续业务操作（如具体提权动作）须逐个评审扩表。
 *
 * P11-C（F-4）新增 `nexus-daemon-start`：归墟 daemon 的 su 启动调用收口进
 * 引擎授权点（原 `NexusStarter` 直接 `Runtime.exec("su -c …")` 属旁路）。
 * 该操作按 G-7 全额走 L1 资格门（root 轨不设例外——minElevation=ROOT_UID
 * 即死锁方案 §1.2 的「恒 REQUIRED」类；空档案设备如实拒绝，见 OPEN-3）。
 */
enum class RootOperation(
    /** 操作标识（审计与会话记录引用）。 */
    val operationId: String,
    /** 用户可见的操作名称（授权确认对话框展示）。 */
    val displayName: String,
    /** 风险说明（用户确认前必读——任务书 §六.8「向用户展示操作内容和风险」）。 */
    val riskNote: String,
    /** 执行命令（固定常量——零参数拼接，SEC-003 注入面 = 空）。 */
    val commands: List<FixedCommand>,
    /** P11-C（F-4）：断言身份下限（引擎后置裁决——uid 读回 < 此档即拒绝）。 */
    val minElevation: PrivilegeElevation = PrivilegeElevation.NORMAL_APP,
) {
    /** 身份断言（FR-006/007）：三段只读读回 → ElevationJudge 判级。 */
    IDENTITY_PROBE(
        operationId = "identity-probe",
        displayName = "Root 身份验证（只读）",
        riskNote = "将以 su 请求 Root 身份并执行 id / id -Z / 能力位三条只读命令，用于验证设备 Root 身份与等级。不修改任何系统设置。",
        commands = listOf(
            FixedCommand("id", "读回进程 uid（uid=0 才是 root 进程）"),
            FixedCommand("id -Z", "读回 SELinux 域（受限域判定依据）"),
            FixedCommand("grep CapEff /proc/self/status", "读回有效能力位（FULL 级判定依据）"),
        ),
    ),

    /**
     * 归墟 daemon Root 启动（P11-C · F-4 旁路收口）。
     *
     * 执行语义：**已验证 Root 身份下提交启动命令**——命令由载荷（[OperationPayload.NexusDaemonStart]
     * 携带的 `NexusStartSpec`）经 `shellCommand()`（POSIX 单引号包裹）派生，
     * 经 `RootShellGateway.spawn` 提交（不等待——daemon 保活）；**是否就绪由
     * `NexusRuntimeMonitor` 的 Binder 探测独立裁决**，本操作的会话 VERIFIED
     * 契约 = 「身份断言 ≥ ROOT_UID ∧ 启动命令已提交」，不是「daemon 已就绪」。
     *
     * commands 字段为**载体前缀描述**（非执行字面量）：实际执行串 = 载体前缀
     * + 单引号包裹的运行时参数（类路径 = 本 APK 路径、主类、nice-name）——
     * 单测断言执行串以 [SPAWN_CARRIER_PREFIX] 开头（防声明与实现静默漂移）。
     * 每次 activate 最多 5 次 su 调用（授权 id + 三段断言 + spawn）——「每次
     * 询问」型管理器下会弹多次授权框，属预期行为（riskNote 如实告知）。
     */
    NEXUS_DAEMON_START(
        operationId = "nexus-daemon-start",
        displayName = "归墟 daemon Root 启动",
        riskNote = "将以 Root 身份启动归墟守护进程（app_process，类路径=本 APK；保留 BOOTCLASSPATH、仅 unset CLASSPATH）。" +
            "daemon 启动后常驻保活，是否就绪由 Binder 探测独立裁决。每次激活最多 5 次 su 调用" +
            "（「每次询问」型管理器会多次弹授权框）+ 本 App 一次确认框。命令提交后不设看门狗（保活语义）。",
        commands = listOf(
            FixedCommand(SPAWN_CARRIER_PREFIX, "启动载体前缀（固定常量段）；类路径与主类为 NexusStartSpec 单引号包裹的运行时参数"),
        ),
        minElevation = PrivilegeElevation.ROOT_UID,
    ),
    ;

    /** 固定命令（不可变；`timeoutMs` 由执行策略统一给定）。 */
    data class FixedCommand(val command: String, val purpose: String)
}

/** 执行策略常量（超时预算：断言类只读命令毫秒级完成，给足弹窗等待余量）。 */
object RootOperationPolicy {
    /** 授权探测 + 单命令超时（su 弹窗期间进程挂起等待用户——预算单独放宽）。 */
    const val AUTHORIZATION_TIMEOUT_MS: Long = 60_000
    const val READBACK_TIMEOUT_MS: Long = 15_000
}
