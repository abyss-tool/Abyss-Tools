package com.abyss.tools.feature.disguise

import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.EffectEvidence
import com.abyss.tools.core.common.disguise.RouteExecution
import com.abyss.tools.core.common.disguise.RouteFailure
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.BatteryStatus
import com.abyss.tools.core.shell.DeviceIdentityCommands
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.SignalCommands
import com.abyss.tools.core.shell.VerifiedShellActions

/**
 * N-DSG-005 首路闭环 / N-DSG-006 白名单扩展：策略路由执行与恢复协调器（纯 JVM 可单测）。
 *
 * 只把已具备「下发 → 读回断言 → 写前快照回滚」完整闭环的三条路由接入执行器：
 *  - [DisguiseRoute.BATTERY_DUMPSYS]：R 层，dumpsys battery 逐字段读回 = 消费方读真值，
 *    恢复走 `batteryReset`；
 *  - [DisguiseRoute.MODEL_SETTINGS_NAMES]：C 层，`settings get` 逐字相等，写前快照
 *    逐字写回（原本未设才 `deviceNameReset`）；
 *  - [DisguiseRoute.SIGNAL_REAL_CONNECTIVITY]：R 层真实开关，执行前必须读到写前原值
 *    才能快照恢复；`needsConfirm` 纪律由 UI 层强制（须用户显式锁定）。
 *
 * 其余 11 条路由一律 fail-closed 返回 [RouteFailure.CAPABILITY_MISSING]（零命令下发、
 * 证据全 false）：Demo Mode 缺像素证据会被 ActionRunner 自动回滚，CarrierConfig 缺
 * App 读数证据同理，Overlay / 委托 / 档案 / 开发者交还各有独立服务，不在此制造假动作。
 */
class DisguiseStrategyCoordinator(
    private val runner: ActionRunner,
    private val gateway: ShellGateway,
) {

    /** 写前设备名原始快照（"null" 字面量 = 未设覆写项）；重复执行不覆盖首次原值。 */
    private var deviceNameBefore: String? = null

    /** 写前飞行模式快照：仅在 [DisguiseRoute.SIGNAL_REAL_CONNECTIVITY] 成功执行后登记。 */
    private var connectivityBefore: Boolean? = null

    /** 已接入真实执行与恢复闭环的路由白名单（其余诚实拒绝）。 */
    val supportedRoutes: Set<DisguiseRoute> = SUPPORTED_ROUTES

    suspend fun execute(
        route: DisguiseRoute,
        level: Int = DEFAULT_BATTERY_LEVEL,
        deviceName: String = DEFAULT_DEVICE_NAME,
    ): RouteExecution = when (route) {
        DisguiseRoute.BATTERY_DUMPSYS -> executeBatteryDumpsys(level)
        DisguiseRoute.MODEL_SETTINGS_NAMES -> executeDeviceName(deviceName)
        DisguiseRoute.SIGNAL_REAL_CONNECTIVITY -> executeConnectivity()
        else -> RouteExecution(
            evidence = EffectEvidence(commandOk = false),
            failure = RouteFailure.CAPABILITY_MISSING,
        )
    }

    /** 按会话账本逆序恢复（后开先关）；未接入执行器或无法恢复的路由如实列入 unsupported。 */
    suspend fun restore(routes: List<DisguiseRoute>): RestoreOutcome {
        val restored = mutableListOf<DisguiseRoute>()
        val unsupported = mutableListOf<DisguiseRoute>()
        routes.reversed().forEach { route ->
            when (route) {
                DisguiseRoute.BATTERY_DUMPSYS -> {
                    val state = VerifiedShellActions.batteryReset(runner, gateway)
                    if (state is EffectState.Applied) restored += route else unsupported += route
                }
                DisguiseRoute.MODEL_SETTINGS_NAMES -> {
                    val before = deviceNameBefore
                    if (before == null) {
                        unsupported += route
                    } else {
                        // 原值存在则逐字写回；原本未设覆写项才删除，避免抹掉用户自定义设备名
                        val state = if (before == SETTINGS_NULL) {
                            VerifiedShellActions.deviceNameReset(runner, gateway)
                        } else {
                            VerifiedShellActions.deviceName(runner, gateway, before)
                        }
                        if (state is EffectState.Applied) {
                            deviceNameBefore = null
                            restored += route
                        } else {
                            unsupported += route
                        }
                    }
                }
                DisguiseRoute.SIGNAL_REAL_CONNECTIVITY -> {
                    val before = connectivityBefore
                    if (before == null) {
                        unsupported += route
                    } else {
                        val state = VerifiedShellActions.connectivity(
                            runner = runner,
                            gateway = gateway,
                            toggle = VerifiedShellActions.ConnectivityToggle.AIRPLANE,
                            enable = before,
                        )
                        if (state is EffectState.Applied) {
                            connectivityBefore = null
                            restored += route
                        } else {
                            unsupported += route
                        }
                    }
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

    private suspend fun readDeviceNameBefore(): String? {
        val result = gateway.exec(DeviceIdentityCommands.readDeviceName()).getOrNull() ?: return null
        if (!result.isSuccess) return null
        return result.stdout.trim().ifBlank { null }
    }

    private suspend fun executeDeviceName(deviceName: String): RouteExecution {
        // 写前原值读不到即拒绝执行：无法对称恢复，绝不覆盖未知的设备名
        val before = readDeviceNameBefore()
            ?: return RouteExecution(
                evidence = EffectEvidence(commandOk = false),
                failure = RouteFailure.CAPABILITY_MISSING,
            )
        val state = VerifiedShellActions.deviceName(
            runner = runner,
            gateway = gateway,
            newName = deviceName.trim().ifBlank { DEFAULT_DEVICE_NAME },
        )
        return when (state) {
            // C 层：settings 读回逐字相等即决定性配置证据，不宣称 App 读数变化
            is EffectState.Applied -> {
                if (deviceNameBefore == null) deviceNameBefore = before
                RouteExecution(
                    evidence = EffectEvidence(
                        commandOk = true,
                        configOk = true,
                        pixelOk = false,
                        appReadOk = false,
                    ),
                )
            }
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

    private suspend fun readAirplaneBefore(): Boolean? {
        val result = gateway.exec(SignalCommands.readAirplaneMode()).getOrNull() ?: return null
        if (!result.isSuccess) return null
        return when (result.stdout.trim()) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }

    private suspend fun executeConnectivity(): RouteExecution {
        // 写前原值读不到即拒绝执行：无法对称恢复，绝不留下不可回滚的真开关改动
        val before = readAirplaneBefore()
            ?: return RouteExecution(
                evidence = EffectEvidence(commandOk = false),
                failure = RouteFailure.CAPABILITY_MISSING,
            )
        val state = VerifiedShellActions.connectivity(
            runner = runner,
            gateway = gateway,
            toggle = VerifiedShellActions.ConnectivityToggle.AIRPLANE,
            enable = true,
        )
        return when (state) {
            // R 层但决定性证据只到 settings 开关读回，appReadOk 保持 false → CONFIG_WRITTEN_ONLY
            is EffectState.Applied -> {
                if (connectivityBefore == null) connectivityBefore = before
                RouteExecution(
                    evidence = EffectEvidence(
                        commandOk = true,
                        configOk = true,
                        pixelOk = false,
                        appReadOk = false,
                    ),
                )
            }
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
        val SUPPORTED_ROUTES: Set<DisguiseRoute> = setOf(
            DisguiseRoute.BATTERY_DUMPSYS,
            DisguiseRoute.MODEL_SETTINGS_NAMES,
            DisguiseRoute.SIGNAL_REAL_CONNECTIVITY,
        )
        const val DEFAULT_BATTERY_LEVEL: Int = 77
        const val DEFAULT_DEVICE_NAME: String = "Abyss Phone"
        /** `settings get` 未设覆写项时的字面输出，与 VerifiedShellActions 同口径。 */
        private const val SETTINGS_NULL = "null"
    }
}

/** 恢复结果：成功项与未支持 / 未生效项分开计数，不混成「已全部恢复」。 */
data class RestoreOutcome(
    val restored: List<DisguiseRoute>,
    val unsupported: List<DisguiseRoute>,
)
