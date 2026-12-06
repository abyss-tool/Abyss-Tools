package com.abyss.tools.feature.disguise

/**
 * 「一键恢复全部伪装」决策内核（FEAT-027 FR-002，纯 Kotlin 零 Android
 * 依赖可单测 —— 与 [DisguiseBootPolicy] 同构：决策纯函数化，执行编排
 * 薄壳归 [DisguiseRestoreCoordinator]）。
 *
 * 决策输入 = 各引擎「现在是否在伪装」的事实位（落盘位 ∪ 进程级运行态，
 * 两者取或：进程被杀时 onDestroy 不执行、落盘位会陈旧为 true；运行态
 * 则可能先于落盘就位）。事实为否的引擎裁剪出执行集、归入「无需恢复」，
 * 不烧 Shizuku 命令。
 *
 * 机型身份是唯一无条件执行的项：设备名 / 蓝牙名覆写走系统 settings，
 * **没有本地事实位**（NAME_ONLY 档只写 Settings.Global，本 App 无痕；
 * 档案文件存在与否不足以判定），恢复动作本身幂等且读回断言（未覆写 =
 * 无事可做，见 VerifiedShellActions.deviceNameReset）—— 宁可多查一次
 * 也不漏恢复（panic-button 语义：用户怀疑「还有什么在伪装」时，这一项
 * 必须给确定性答案）。
 */
enum class RestoreAllAction {
    /** 机型身份：设备名 / 蓝牙名覆写删除（读回断言）+ 导出档案清理。 */
    RESET_MODEL_IDENTITY,

    /** 电量伪装：dumpsys battery reset（读回断言）+ 停守护 + 事实位清零。 */
    RESET_BATTERY,

    /** 信号覆盖层：停服务（事实位由服务 onDestroy 清零；陈旧位就地清）。 */
    STOP_SIGNAL_OVERLAY,

    /** 定位伪装：停服务（appops 授权保留 —— 撤销属用户独立决策）。 */
    STOP_LOCATION_SPOOF,

    /** L1 信号门限：settings delete 用户覆写项（SHL-008 会话级）。 */
    RESET_SIGNAL_THRESHOLD,
}

/** 决策输入：各引擎「现在是否在伪装」（由编排层现场采集）。 */
data class DisguiseRestoreFacts(
    val batterySpoofActive: Boolean,
    val signalOverlayActive: Boolean,
    val locationSpoofActive: Boolean,
    val thresholdApplied: Boolean,
)

/** 决策输出：执行集（有序）+ 跳过集（同样有序，结果报告可预测）。 */
data class RestoreAllPlan(
    val toExecute: List<RestoreAllAction>,
    val skipped: List<RestoreAllAction>,
)

object DisguiseRestorePlanner {

    /** 恢复项短名（预览行 / 结果行共用；与四件套页面既有用语一致）。 */
    fun label(action: RestoreAllAction): String = when (action) {
        RestoreAllAction.RESET_MODEL_IDENTITY -> "机型身份"
        RestoreAllAction.RESET_BATTERY -> "电量伪装"
        RestoreAllAction.STOP_SIGNAL_OVERLAY -> "信号覆盖层"
        RestoreAllAction.STOP_LOCATION_SPOOF -> "定位伪装"
        RestoreAllAction.RESET_SIGNAL_THRESHOLD -> "信号门限"
    }

    /** 跳过原因（结果行如实展示：「无需恢复」也是一种结果，不是失败）。 */
    fun skipReason(action: RestoreAllAction): String = when (action) {
        // 机型身份无条件执行（见文件头），不会出现在跳过集 —— 兜底不适用。
        RestoreAllAction.RESET_MODEL_IDENTITY -> "不适用"
        RestoreAllAction.RESET_BATTERY -> "未在伪装"
        RestoreAllAction.STOP_SIGNAL_OVERLAY -> "未在运行"
        RestoreAllAction.STOP_LOCATION_SPOOF -> "未在运行"
        RestoreAllAction.RESET_SIGNAL_THRESHOLD -> "未覆写"
    }

    /**
     * 事实位 → 执行 / 跳过两集。顺序固定（机型 → 电量 → 信号 → 定位 →
     * 门限）：各项之间无依赖，固定顺序只为结果报告可预测、单测可钉住。
     */
    fun plan(facts: DisguiseRestoreFacts): RestoreAllPlan {
        val toExecute = buildList {
            add(RestoreAllAction.RESET_MODEL_IDENTITY)
            if (facts.batterySpoofActive) add(RestoreAllAction.RESET_BATTERY)
            if (facts.signalOverlayActive) add(RestoreAllAction.STOP_SIGNAL_OVERLAY)
            if (facts.locationSpoofActive) add(RestoreAllAction.STOP_LOCATION_SPOOF)
            if (facts.thresholdApplied) add(RestoreAllAction.RESET_SIGNAL_THRESHOLD)
        }
        val skipped = RestoreAllAction.entries.filter { it !in toExecute }
        return RestoreAllPlan(toExecute, skipped)
    }
}
