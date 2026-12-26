package com.abyss.tools.core.common

/**
 * 归墟引擎在统一权限快照里的运行态（N-NXS-001 FR-003 / ADR-020 迁移序列第 4 步）。
 *
 * 为什么放在 `core:common`：归墟运行态必须**并入** [PrivilegeSnapshot] 这一份
 * StateFlow，不得另起第二份权限 Flow；而 [PrivilegeSnapshot] 住在 `core:common`，
 * 且 `core:common` 不能反向依赖 `:core:privilege`。因此这里只保留展示与判定所需的
 * 值类型（字符串形态的相位 / 能力名），由 app 侧从 `NexusRuntimeMonitor` 映射进来。
 *
 * 判定纪律：[ready] 只反映「归墟常驻服务是否就绪」，**不参与**功能放行 ——
 * 放行仍唯一走 [PrivilegeSnapshot.allows]；它只决定仪表盘 / 控制台 / 诊断文本
 * 如何描述归墟这一路权限源。
 */
data class NexusFacet(
    /** 归墟相位名（与 `NexusPhase.name` 同值：Idle / EnvMissing / Preserved / Spawning / Bound / Ready / Dead / Reconnecting / Failed）。 */
    val phase: String = PHASE_IDLE,
    /** 常驻服务进程 uid（0 = root / 2000 = shell；null = 未知）。 */
    val serverUid: Int? = null,
    val pid: Int? = null,
    val niceName: String? = null,
    /** 常驻服务自报的能力名（与 `NexusCapability.name` 同值）。 */
    val capabilities: Set<String> = emptySet(),
    /** 人话说明（未激活原因 / 死亡原因 / 重连进度）。 */
    val note: String? = null,
    /** 自动重连的第几次重试（0 = 未处于重连中）。 */
    val reconnectAttempt: Int = 0,
    val probedAtEpochMs: Long = 0L,
) {
    /** 常驻服务是否就绪：相位 Ready、已探测且自报了能力（fail-closed，缺一不算）。 */
    val ready: Boolean
        get() = phase == PHASE_READY && probedAtEpochMs > 0L && capabilities.isNotEmpty()

    /**
     * 归墟是否就绪到可以执行命令：就绪且自报 NEW_PROCESS（能起新进程）。
     * 成立时 shell 级能力由归墟提供，不依赖 Shizuku。
     */
    val execReady: Boolean
        get() = ready && CAP_NEW_PROCESS in capabilities

    /** 是否已探测过归墟（未探测 = 归墟装配前或首帧空窗）。 */
    val probed: Boolean get() = probedAtEpochMs > 0L

    /** 人话状态（控制台 / 诊断导出直接展示）。 */
    val summary: String
        get() = when {
            !probed -> "未探测"
            ready -> "已就绪（${serverIdentity ?: "身份未知"}）"
            reconnectAttempt > 0 -> "重连中（第 $reconnectAttempt 次）"
            phase == PHASE_IDLE -> "未激活"
            else -> phase
        }

    /**
     * 相位短标签（N-NXS-001 M4 · 仪表盘归墟引擎卡的徽章文案，四字以内）。
     * 与 [summary] 的分工：summary 是完整句（控制台 / 诊断导出用），这里是徽章位。
     * 未知相位名如实回落原名，不猜、不并入「未激活」。
     */
    val phaseLabel: String
        get() = when {
            !probed -> "未探测"
            ready -> "就绪"
            reconnectAttempt > 0 -> "重连中"
            else -> when (phase) {
                PHASE_IDLE -> "未激活"
                "EnvMissing" -> "环境缺失"
                "Preserved", "Spawning", "Bound" -> "启动中"
                PHASE_DEAD -> "已断开"
                PHASE_FAILED -> "启动失败"
                else -> phase
            }
        }

    /** 服务端身份的人话（null = 未知）。 */
    val serverIdentity: String?
        get() = when (serverUid) {
            null -> null
            0 -> "root"
            2000 -> "shell"
            else -> "uid $serverUid"
        }

    companion object {
        const val PHASE_IDLE: String = "Idle"
        const val PHASE_READY: String = "Ready"

        /** 与 `NexusCapability.NEW_PROCESS.name` 同值（core:common 不依赖 core:privilege，按名字对齐）。 */
        const val CAP_NEW_PROCESS: String = "NEW_PROCESS"
        const val PHASE_DEAD: String = "Dead"
        const val PHASE_FAILED: String = "Failed"

        /** 尚未探测时的空面（默认值，首帧 fail-closed）。 */
        val UNPROBED: NexusFacet = NexusFacet()
    }
}
