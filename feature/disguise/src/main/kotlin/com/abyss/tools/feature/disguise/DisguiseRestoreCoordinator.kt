package com.abyss.tools.feature.disguise

import android.content.Context
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.SignalThresholdCommands
import com.abyss.tools.core.shell.VerifiedShellActions
import java.io.File

/**
 * 一键恢复单项结果四分类（FR-002：如实报告 —— SKIPPED 也是结果，
 * DONE 之外一律不得呈现成功语气，与 EffectState 的纪律同源）。
 */
enum class RestoreOutcome { DONE, SKIPPED, FAILED }

/** 单项结果行（结果卡直接消费：短名 + 结果 + 人话说明）。 */
data class RestoreItemResult(
    val action: RestoreAllAction,
    val outcome: RestoreOutcome,
    /** 人话结果（成功语气 / 失败原因 —— 与各页既有按钮文案同源）。 */
    val headline: String,
)

/**
 * 一键恢复执行编排（FEAT-027 FR-002）—— 逐项执行、如实报告：
 *  - 每项独立裁决，单项失败不阻断其余项（各项之间无依赖）；
 *  - 失败语义 fail-closed：电量 reset 未通过读回断言时不停守护、
 *    不清事实位（伪装态如实保持「未恢复」，绝不假装成功）；
 *  - 陈旧事实位清理：信号覆盖层进程被杀时 onDestroy 不执行、落盘位
 *    残留 true —— 开机恢复链（opt-in × active 双条件）会让覆盖层在
 *    下次重启时复活，「一键恢复」就被静默撤销。服务已死时由本编排
 *    就地清位（服务活着则仍由 onDestroy 单写者清位，不双写）。
 *
 * 恢复原语全部复用既有通道（不新造命令）：
 *  - 机型 / 电量：VerifiedShellActions 的 *Reset（写后读回断言 + 回滚）；
 *  - 信号 / 定位：各前台服务的 stop（与页内「停止并恢复」按钮同一入口）；
 *  - 门限：SignalThresholdCommands.resetSsrsrpThresholds（与阈值卡同一入口）。
 */
object DisguiseRestoreCoordinator {

    /** 机型档案导出路径（与 ModelSpoofScreen 同一常量语义）。 */
    private const val MODEL_PROFILE_FILE = "disguise-model-profile.json"

    /** 现场采集事实位（落盘位 ∪ 进程级运行态 —— 见决策内核文件头）。 */
    fun collectFacts(settings: DisguiseSettings): DisguiseRestoreFacts = DisguiseRestoreFacts(
        batterySpoofActive = settings.batterySpoofActive || BatteryGuardService.isGuarding,
        signalOverlayActive = settings.signalActive || SignalOverlayService.isRunning,
        locationSpoofActive = LocationSpoofService.isSpoofing,
        thresholdApplied = settings.thresholdApplied,
    )

    /**
     * 逐项执行恢复计划并收集结果（调用方须在协程内调用：shell 项经
     * 网关挂起）。机型身份项即使全部静默也会执行（幂等 + 读回断言）。
     */
    suspend fun restoreAll(
        context: Context,
        settings: DisguiseSettings,
        gateway: ShellGateway,
        runner: ActionRunner,
    ): List<RestoreItemResult> {
        val plan = DisguiseRestorePlanner.plan(collectFacts(settings))
        val results = mutableListOf<RestoreItemResult>()
        plan.toExecute.forEach { action ->
            results += execute(action, context, settings, gateway, runner)
        }
        plan.skipped.forEach { action ->
            results += RestoreItemResult(
                action = action,
                outcome = RestoreOutcome.SKIPPED,
                headline = DisguiseRestorePlanner.skipReason(action),
            )
        }
        return results
    }

    private suspend fun execute(
        action: RestoreAllAction,
        context: Context,
        settings: DisguiseSettings,
        gateway: ShellGateway,
        runner: ActionRunner,
    ): RestoreItemResult = when (action) {
        // 机型：与「恢复真实身份」按钮同语义（删除覆写 + 清档案），幂等。
        RestoreAllAction.RESET_MODEL_IDENTITY -> {
            val devState = VerifiedShellActions.deviceNameReset(runner, gateway)
            val btState = VerifiedShellActions.bluetoothNameReset(runner, gateway)
            File(context.filesDir, MODEL_PROFILE_FILE).delete()
            if (devState is EffectState.Applied && btState is EffectState.Applied) {
                RestoreItemResult(action, RestoreOutcome.DONE, "已恢复真实身份（读回确认：覆写项已删除，档案已清理）")
            } else {
                val failed = listOf(devState, btState).firstOrNull { it !is EffectState.Applied }
                RestoreItemResult(action, RestoreOutcome.FAILED, failed.failureHeadlineOrUnknown())
            }
        }

        // 电量：reset 读回断言通过才停守护 + 清位（fail-closed，镜像页内按钮）。
        RestoreAllAction.RESET_BATTERY -> {
            when (val state = VerifiedShellActions.batteryReset(runner, gateway)) {
                is EffectState.Applied -> {
                    BatteryGuardService.stop(context)
                    settings.batterySpoofActive = false
                    RestoreItemResult(action, RestoreOutcome.DONE, "已恢复真实电量（读回确认：更新流已重启）")
                }
                else -> RestoreItemResult(action, RestoreOutcome.FAILED, state.failureHeadlineOrUnknown())
            }
        }

        // 信号覆盖层：走服务 stop（通知栏 / 页内停止同一入口）。
        RestoreAllAction.STOP_SIGNAL_OVERLAY -> {
            val wasRunning = SignalOverlayService.isRunning
            SignalOverlayService.stop(context)
            if (!wasRunning && settings.signalActive) {
                // 服务已死（进程被杀，onDestroy 未执行）——落盘位就地清，
                // 否则开机链会让覆盖层复活、静默撤销本次恢复（见文件头）。
                settings.signalActive = false
            }
            RestoreItemResult(action, RestoreOutcome.DONE, "已停止并恢复真实状态栏显示")
        }

        // 定位：停服务即停喂模拟位置；appops 授权保留（撤销属独立用户决策）。
        RestoreAllAction.STOP_LOCATION_SPOOF -> {
            LocationSpoofService.stop(context)
            RestoreItemResult(action, RestoreOutcome.DONE, "已停止位置伪装（模拟位置授权保留）")
        }

        // 门限：settings delete 用户覆写项（与阈值卡「恢复默认」同一命令）。
        RestoreAllAction.RESET_SIGNAL_THRESHOLD -> {
            val reset = gateway.exec(SignalThresholdCommands.resetSsrsrpThresholds())
            val result = reset.getOrNull()
            when {
                result != null && result.isSuccess -> {
                    settings.thresholdApplied = false
                    RestoreItemResult(action, RestoreOutcome.DONE, "已恢复默认门限（settings delete 用户覆写项）")
                }
                // 通道层失败（Shizuku 未就绪 / 未授权）与系统拒绝分开说清。
                result == null -> RestoreItemResult(
                    action,
                    RestoreOutcome.FAILED,
                    "命令下发失败（Shizuku 未就绪或系统拒绝），详见诊断中心", // keep-text: 结果反馈（fail-closed 通道失败）
                )
                else -> RestoreItemResult(action, RestoreOutcome.FAILED, "恢复默认被系统拒绝")
            }
        }
    }

    private fun EffectState<*>?.failureHeadlineOrUnknown(): String =
        this?.failureHeadline() ?: "未知原因"
}
