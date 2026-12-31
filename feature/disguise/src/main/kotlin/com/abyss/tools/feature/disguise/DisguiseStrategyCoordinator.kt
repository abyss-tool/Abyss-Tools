package com.abyss.tools.feature.disguise

import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.EffectEvidence
import com.abyss.tools.core.common.disguise.RouteExecution
import com.abyss.tools.core.common.disguise.RouteFailure
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.BatteryStatus
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.VerifiedShellActions

/**
 * N-DSG-005：策略路由执行与恢复协调器（首路真实闭环，纯 JVM 可单测）。
 *
 * 只把已具备「下发 → 读回断言 → 写前快照回滚」完整闭环的路由接入执行器；
 * 其余路由一律 fail-closed 返回 [RouteFailure.CAPABILITY_MISSING]（命令未
 * 下发，证据全 false），绝不把「还没接执行器」包装成「已生效」或「被系统拒绝」。
 *
 * 首路选择 [DisguiseRoute.BATTERY_DUMPSYS]：它复用 [VerifiedShellActions.batterySpoof]
 * 的官方 dumpsys battery 通道与逐字段读回断言，是全仓唯一能拿到真实消费方
 * 读数证据（[EffectEvidence.appReadOk]）的伪装动作；恢复走 [VerifiedShellActions.batteryReset]。
 */
class DisguiseStrategyCoordinator(
    private val runner: ActionRunner,
    private val gateway: ShellGateway,
) {

    /** 已接入真实执行与恢复闭环的路由白名单（其余诚实拒绝）。 */
    val supportedRoutes: Set<DisguiseRoute> = SUPPORTED_ROUTES

    suspend fun execute(
        route: DisguiseRoute,
        level: Int = DEFAULT_BATTERY_LEVEL,
    ): RouteExecution = when (route) {
        DisguiseRoute.BATTERY_DUMPSYS -> executeBatteryDumpsys(level)
        else -> RouteExecution(
            evidence = EffectEvidence(commandOk = false),
            failure = RouteFailure.CAPABILITY_MISSING,
        )
    }

    /** 按会话账本逆序恢复（后开先关）；未接入执行器的路由如实列为 unsupported。 */
    suspend fun restore(routes: List<DisguiseRoute>): RestoreOutcome {
        val restored = mutableListOf<DisguiseRoute>()
        val unsupported = mutableListOf<DisguiseRoute>()
        routes.reversed().forEach { route ->
            when (route) {
                DisguiseRoute.BATTERY_DUMPSYS -> {
                    val state = VerifiedShellActions.batteryReset(runner, gateway)
                    if (state is EffectState.Applied) restored += route else unsupported += route
                }
                else -> unsupported += route
            }
        }
        return RestoreOutcome(restored = restored, unsupported = unsupported)
    }

    private suspend fun executeBatteryDumpsys(level: Int): RouteExecution {
        val state = VerifiedShellActions.batterySpoof(
            runner = runner,
            gateway = gateway,
            level = level,
            status = BatteryStatus.NOT_CHARGING,
            unplug = true,
            acPower = false,
            usbPower = false,
        )
        return when (state) {
            // dumpsys battery 快照逐字段相等 = 系统电池服务（BatteryManager 消费方）读真值
            is EffectState.Applied -> RouteExecution(
                evidence = EffectEvidence(
                    commandOk = true,
                    configOk = true,
                    pixelOk = false,
                    appReadOk = true,
                ),
            )
            is EffectState.Reverted -> RouteExecution(
                evidence = EffectEvidence(commandOk = true, configOk = false),
                failure = RouteFailure.READBACK_MISMATCH,
                rolledBack = true,
            )
            is EffectState.Blocked -> RouteExecution(
                evidence = EffectEvidence(commandOk = false),
                failure = RouteFailure.CAPABILITY_MISSING,
            )
            is EffectState.ProfileOnly -> RouteExecution(
                evidence = EffectEvidence(commandOk = false),
                failure = RouteFailure.EXECUTION_ERROR,
            )
        }
    }

    companion object {
        val SUPPORTED_ROUTES: Set<DisguiseRoute> = setOf(DisguiseRoute.BATTERY_DUMPSYS)
        const val DEFAULT_BATTERY_LEVEL: Int = 77
    }
}

/** 恢复结果：成功项与未支持 / 未生效项分开计数，不混成「已全部恢复」。 */
data class RestoreOutcome(
    val restored: List<DisguiseRoute>,
    val unsupported: List<DisguiseRoute>,
)
