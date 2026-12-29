package com.abyss.tools.core.privilege.backend

import java.util.concurrent.atomic.AtomicReference

/**
 * U9 · 引擎状态机持有器（N-RTB-001 FR-014，P2-B 批次）。
 *
 * 并发纪律（任务书 §4.4「并发状态更新不会造成不一致」）：
 *  - 相位经 [AtomicReference] 单一事实源读写；[advance] 是 check-and-set 原子操作
 *    ——两个并发竞争者只有一个成功，落败者如实收到非法转换拒绝（不重试不猜测）；
 *  - 合法性由 [PrivilegeEnginePhase.TRANSITIONS] 全集表唯一裁决（非法转换必拒——
 *    D-001 单测矩阵；「不因 UI 展示或设备档案数据伪造状态」：本类不提供任何
 *    绕过转换表的 setter，终局态仅 [restart] 显式重开）；
 *  - 每次转换附人话 [reason]（快照可追溯——状态不能被无证据改写）；
 *  - 异常 / 中断 / 超时 / 后端失效：一律收敛到对应失败态（PERMISSION_DENIED /
 *    VERIFICATION_FAILED / ERROR——FR-015），绝不静默停留在过时相位。
 */
class EngineStateMachine(initial: PrivilegeEnginePhase = PrivilegeEnginePhase.INSPECTING) {

    private val phaseRef = AtomicReference(initial)
    private val reasonRef = AtomicReference<String?>(null)

    /** 当前相位（快照读——展示用；判定消费同一读数）。 */
    val phase: PrivilegeEnginePhase get() = phaseRef.get()

    /** 最近一次转换的人话原因（null = 初始态）。 */
    val lastReason: String? get() = reasonRef.get()

    /**
     * 原子推进：非法 / 未定义转换返回 null（调用方不得忽略——转换失败本身是
     * 需要处理的事实）。自转换（同相位刷新）允许（幂等去重由 StateFlow 消费方完成）。
     *
     * @return 成功后的新相位；null = 转换被拒（当前相位不变）。
     */
    fun advance(to: PrivilegeEnginePhase, reason: String): PrivilegeEnginePhase? {
        while (true) {
            val from = phaseRef.get()
            if (to !in PrivilegeEnginePhase.TRANSITIONS.getValue(from)) return null
            // 理由（CAS 失败重读）：并发竞争下仅一个推进成功——落败者按新当前态
            // 重新裁决（其 to 大概率已不合法 → 如实拒绝；不猜测不覆盖）
            if (phaseRef.compareAndSet(from, to)) {
                reasonRef.set(reason)
                return to
            }
        }
    }

    /**
     * 显式重开（终局态唯一出口）：回 INSPECTING 并清空原因——**不缓存任何旧结论**
     *（A-006 / FR-012：重启 / 重探后须全量重评估，不复活旧 AUTHORIZED）。
     */
    fun restart() {
        phaseRef.set(PrivilegeEnginePhase.INSPECTING)
        reasonRef.set(null)
    }
}
