package com.abyss.tools.feature.disguise

import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.EffectJudgement
import com.abyss.tools.core.common.disguise.EffectVerdict
import com.abyss.tools.core.common.disguise.RouteFailure
import com.abyss.tools.core.common.disguise.SessionEntry
import com.abyss.tools.core.common.disguise.SessionLedger
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.BatteryCommands
import com.abyss.tools.core.shell.BatteryStatus
import com.abyss.tools.core.shell.DeviceIdentityCommands
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.core.shell.SignalCommands
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-DSG-005 首路闭环 / N-DSG-006 白名单扩展：三条已接执行器路由的证据、判定与逆序恢复。 */
class DisguiseStrategyCoordinatorTest {

    private class FakeGateway(
        private val failApply: Boolean = false,
        private val romWriteback: Boolean = false,
        private val failReadDeviceName: Boolean = false,
        private val failReadAirplane: Boolean = false,
        private val initialDeviceName: String? = null,
        private val initialAirplane: Boolean = false,
    ) : ShellGateway {
        var level: Int = 50
        var status: BatteryStatus = BatteryStatus.DISCHARGING
        var ac: Boolean = false
        var usb: Boolean = false
        var stopped: Boolean = false
        var deviceName: String? = initialDeviceName
        var airplane: Boolean = initialAirplane
        val writes = mutableListOf<String>()

        private fun ok(stdout: String = "") =
            Result.success(ShellResult(exitCode = 0, stdout = stdout, stderr = ""))

        private fun denied() =
            Result.success(ShellResult(exitCode = 1, stdout = "", stderr = "denied"))

        override suspend fun exec(command: String): Result<ShellResult> {
            writes += command
            if (command == DeviceIdentityCommands.readDeviceName() && failReadDeviceName) return denied()
            if (command == SignalCommands.readAirplaneMode() && failReadAirplane) return denied()
            when (command) {
                BatteryCommands.read() -> {
                    val shownLevel = if (romWriteback) 50 else level
                    val shownStatus = if (romWriteback) BatteryStatus.DISCHARGING else status
                    val dump = buildString {
                        append("Current Battery Service state:\n")
                        append("  AC powered: $ac\n")
                        append("  USB powered: $usb\n")
                        append("  status: ${shownStatus.code}\n")
                        append("  level: $shownLevel\n")
                        if (stopped) append("UPDATES STOPPED\n")
                    }
                    return ok(dump)
                }
                DeviceIdentityCommands.readDeviceName() ->
                    return ok(if (romWriteback) (initialDeviceName ?: "null") else (deviceName ?: "null"))
                SignalCommands.readAirplaneMode() ->
                    return ok(if (romWriteback) if (initialAirplane) "1" else "0" else if (airplane) "1" else "0")
            }
            if (failApply) return denied()
            when {
                command.startsWith("dumpsys battery set level ") -> {
                    level = command.removePrefix("dumpsys battery set level ").trim().toInt()
                    stopped = true
                }
                command.startsWith("dumpsys battery set status ") -> {
                    status = BatteryStatus.fromCode(
                        command.removePrefix("dumpsys battery set status ").trim().toIntOrNull() ?: -1,
                    ) ?: BatteryStatus.DISCHARGING
                    stopped = true
                }
                command == BatteryCommands.unplug() -> {
                    ac = false
                    usb = false
                    stopped = true
                }
                command == BatteryCommands.reset() -> {
                    level = 50
                    status = BatteryStatus.DISCHARGING
                    ac = false
                    usb = false
                    stopped = false
                }
                command.startsWith("settings put global device_name ") -> {
                    deviceName = command.removePrefix("settings put global device_name ").trim('\'', '"')
                }
                command == DeviceIdentityCommands.resetDeviceName() -> deviceName = null
                command == SignalCommands.setAirplaneMode(true) -> airplane = true
                command == SignalCommands.setAirplaneMode(false) -> airplane = false
            }
            return ok()
        }
    }

    private fun runner() = ActionRunner(verifyDelaysMs = listOf(0L))

    private fun ledger(route: DisguiseRoute) = SessionLedger.restorePlan(
        listOf(SessionEntry(route, 1, 100L, EffectVerdict.APPLIED)),
    )

    @Test
    fun `未接入执行器的路由诚实拒绝且不产出证据`() = runTest {
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeGateway())
        val execution = coordinator.execute(DisguiseRoute.BATTERY_DEMO)
        assertFalse(execution.evidence.commandOk)
        assertEquals(RouteFailure.CAPABILITY_MISSING, execution.failure)
        assertEquals(
            EffectVerdict.BLOCKED,
            EffectJudgement.judge(DisguiseRoute.BATTERY_DEMO.maxLayer, execution.evidence, execution.rolledBack),
        )
        assertEquals(
            setOf(
                DisguiseRoute.BATTERY_DUMPSYS,
                DisguiseRoute.MODEL_SETTINGS_NAMES,
                DisguiseRoute.SIGNAL_REAL_CONNECTIVITY,
            ),
            coordinator.supportedRoutes,
        )
    }

    @Test
    fun `电量首路闭环产出四层证据并可恢复`() = runTest {
        val gateway = FakeGateway()
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        val execution = coordinator.execute(DisguiseRoute.BATTERY_DUMPSYS, level = 77)
        assertTrue(execution.evidence.commandOk)
        assertTrue(execution.evidence.configOk)
        assertTrue(execution.evidence.appReadOk)
        assertFalse(execution.evidence.pixelOk)
        assertEquals(
            EffectVerdict.APPLIED,
            EffectJudgement.judge(DisguiseRoute.BATTERY_DUMPSYS.maxLayer, execution.evidence, execution.rolledBack),
        )
        assertEquals(77, gateway.level)

        val entries = listOf(
            SessionEntry(DisguiseRoute.BATTERY_DUMPSYS, 1, 100L, EffectVerdict.APPLIED),
        )
        assertEquals(listOf(DisguiseRoute.BATTERY_DUMPSYS), SessionLedger.restorePlan(entries))
        val outcome = coordinator.restore(SessionLedger.restorePlan(entries))
        assertEquals(listOf(DisguiseRoute.BATTERY_DUMPSYS), outcome.restored)
        assertTrue(outcome.unsupported.isEmpty())
        assertEquals(50, gateway.level)
    }

    @Test
    fun `ROM 回写触发回滚且不虚报生效`() = runTest {
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeGateway(romWriteback = true))
        val execution = coordinator.execute(DisguiseRoute.BATTERY_DUMPSYS, level = 77)
        assertTrue(execution.rolledBack)
        assertEquals(RouteFailure.READBACK_MISMATCH, execution.failure)
        assertEquals(
            EffectVerdict.REVERTED,
            EffectJudgement.judge(DisguiseRoute.BATTERY_DUMPSYS.maxLayer, execution.evidence, execution.rolledBack),
        )
    }

    @Test
    fun `下发被拒时证据全假不得称生效`() = runTest {
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeGateway(failApply = true))
        val execution = coordinator.execute(DisguiseRoute.BATTERY_DUMPSYS)
        assertFalse(execution.evidence.commandOk)
        assertFalse(execution.evidence.configOk)
        assertFalse(execution.evidence.appReadOk)
        assertEquals(RouteFailure.CAPABILITY_MISSING, execution.failure)
    }

    @Test
    fun `恢复结果把未支持路由单列不混入已恢复`() = runTest {
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeGateway())
        val outcome = coordinator.restore(listOf(DisguiseRoute.BATTERY_DUMPSYS, DisguiseRoute.BATTERY_DEMO))
        assertEquals(listOf(DisguiseRoute.BATTERY_DUMPSYS), outcome.restored)
        assertEquals(listOf(DisguiseRoute.BATTERY_DEMO), outcome.unsupported)
    }

    @Test
    fun `设备名写前快照逐字恢复不抹掉原有自定义名`() = runTest {
        val gateway = FakeGateway(initialDeviceName = "Real Custom Name")
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        val execution = coordinator.execute(
            DisguiseRoute.MODEL_SETTINGS_NAMES,
            deviceName = "Pixel 10 Pro",
        )
        assertTrue(execution.evidence.commandOk)
        assertTrue(execution.evidence.configOk)
        assertFalse(execution.evidence.pixelOk)
        assertFalse(execution.evidence.appReadOk)
        assertEquals(
            EffectVerdict.APPLIED,
            EffectJudgement.judge(DisguiseRoute.MODEL_SETTINGS_NAMES.maxLayer, execution.evidence, execution.rolledBack),
        )
        assertEquals("Pixel 10 Pro", gateway.deviceName)

        val outcome = coordinator.restore(ledger(DisguiseRoute.MODEL_SETTINGS_NAMES))
        assertEquals(listOf(DisguiseRoute.MODEL_SETTINGS_NAMES), outcome.restored)
        assertTrue(outcome.unsupported.isEmpty())
        assertEquals("Real Custom Name", gateway.deviceName)
    }

    @Test
    fun `设备名原本未设覆写项时恢复删除覆写`() = runTest {
        val gateway = FakeGateway()
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        val execution = coordinator.execute(DisguiseRoute.MODEL_SETTINGS_NAMES, deviceName = "Pixel 10 Pro")
        assertEquals(
            EffectVerdict.APPLIED,
            EffectJudgement.judge(DisguiseRoute.MODEL_SETTINGS_NAMES.maxLayer, execution.evidence, execution.rolledBack),
        )
        assertEquals("Pixel 10 Pro", gateway.deviceName)
        val outcome = coordinator.restore(ledger(DisguiseRoute.MODEL_SETTINGS_NAMES))
        assertEquals(listOf(DisguiseRoute.MODEL_SETTINGS_NAMES), outcome.restored)
        assertNull(gateway.deviceName)
    }

    @Test
    fun `设备名写前快照读不到即拒绝执行`() = runTest {
        val gateway = FakeGateway(failReadDeviceName = true)
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        val execution = coordinator.execute(DisguiseRoute.MODEL_SETTINGS_NAMES, deviceName = "Pixel 10 Pro")
        assertFalse(execution.evidence.commandOk)
        assertEquals(RouteFailure.CAPABILITY_MISSING, execution.failure)
        assertFalse(gateway.writes.any { it.startsWith("settings put global device_name ") })
    }

    @Test
    fun `真断网路由标记需确认且仅产出配置写入态并可写回原开关`() = runTest {
        assertTrue(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY.needsConfirm)
        val gateway = FakeGateway(initialAirplane = false)
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        val execution = coordinator.execute(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY)
        assertTrue(execution.evidence.commandOk)
        assertTrue(execution.evidence.configOk)
        assertFalse(execution.evidence.pixelOk)
        assertFalse(execution.evidence.appReadOk)
        assertEquals(
            EffectVerdict.CONFIG_WRITTEN_ONLY,
            EffectJudgement.judge(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY.maxLayer, execution.evidence, execution.rolledBack),
        )
        assertTrue(gateway.airplane)

        val outcome = coordinator.restore(ledger(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY))
        assertEquals(listOf(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY), outcome.restored)
        assertTrue(outcome.unsupported.isEmpty())
        assertFalse(gateway.airplane)
    }

    @Test
    fun `真断网路由原本已开飞行模式时恢复保持开启`() = runTest {
        val gateway = FakeGateway(initialAirplane = true)
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        assertEquals(
            EffectVerdict.CONFIG_WRITTEN_ONLY,
            EffectJudgement.judge(
                DisguiseRoute.SIGNAL_REAL_CONNECTIVITY,
                coordinator.execute(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY).evidence,
            ),
        )
        assertTrue(gateway.airplane)
        assertEquals(listOf(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY),
            coordinator.restore(ledger(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY)).restored)
        assertTrue(gateway.airplane)
    }

    @Test
    fun `真断网路由写前快照读不到即拒绝执行`() = runTest {
        val gateway = FakeGateway(failReadAirplane = true)
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        val execution = coordinator.execute(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY)
        assertFalse(execution.evidence.commandOk)
        assertEquals(RouteFailure.CAPABILITY_MISSING, execution.failure)
        assertFalse(gateway.writes.any { it.startsWith("cmd connectivity airplane-mode ") })
    }

    @Test
    fun `重复执行不覆盖首次写前快照`() = runTest {
        val gateway = FakeGateway(initialDeviceName = "Original Name", initialAirplane = false)
        val coordinator = DisguiseStrategyCoordinator(runner(), gateway)
        coordinator.execute(DisguiseRoute.MODEL_SETTINGS_NAMES, deviceName = "First Spoof")
        coordinator.execute(DisguiseRoute.MODEL_SETTINGS_NAMES, deviceName = "Second Spoof")
        coordinator.execute(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY)

        // 账本按执行先后登记，restore 逆序回滚（后开先关）
        val outcome = coordinator.restore(
            listOf(DisguiseRoute.MODEL_SETTINGS_NAMES, DisguiseRoute.SIGNAL_REAL_CONNECTIVITY),
        )
        assertEquals(listOf(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY, DisguiseRoute.MODEL_SETTINGS_NAMES), outcome.restored)
        assertFalse(gateway.airplane)
        assertEquals("Original Name", gateway.deviceName)
    }

    @Test
    fun `设备名与连接性读回不一致均回滚为 REVERTED`() = runTest {
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeGateway(romWriteback = true))
        val name = coordinator.execute(DisguiseRoute.MODEL_SETTINGS_NAMES, deviceName = "Pixel 10 Pro")
        assertTrue(name.rolledBack)
        assertEquals(RouteFailure.READBACK_MISMATCH, name.failure)
        assertEquals(
            EffectVerdict.REVERTED,
            EffectJudgement.judge(DisguiseRoute.MODEL_SETTINGS_NAMES.maxLayer, name.evidence, name.rolledBack),
        )

        val connectivity = coordinator.execute(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY)
        assertTrue(connectivity.rolledBack)
        assertEquals(RouteFailure.READBACK_MISMATCH, connectivity.failure)
        assertEquals(
            EffectVerdict.REVERTED,
            EffectJudgement.judge(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY.maxLayer, connectivity.evidence, connectivity.rolledBack),
        )
    }
}
