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
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-DSG-005：策略执行与恢复链首路闭环（只接 BATTERY_DUMPSYS，其余 fail-closed）。 */
class DisguiseStrategyCoordinatorTest {

    private class FakeBatteryGateway(
        private val failApply: Boolean = false,
        private val romWriteback: Boolean = false,
    ) : ShellGateway {
        var level: Int = 50
        var status: BatteryStatus = BatteryStatus.DISCHARGING
        var ac: Boolean = false
        var usb: Boolean = false
        var stopped: Boolean = false

        override suspend fun exec(command: String): Result<ShellResult> {
            if (command == BatteryCommands.read()) {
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
                return Result.success(ShellResult(exitCode = 0, stdout = dump, stderr = ""))
            }
            if (failApply) return Result.success(ShellResult(exitCode = 1, stdout = "", stderr = "denied"))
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
            }
            return Result.success(ShellResult(exitCode = 0, stdout = "", stderr = ""))
        }
    }

    private fun runner() = ActionRunner(verifyDelaysMs = listOf(0L))

    @Test
    fun `未接入执行器的路由诚实拒绝且不产出证据`() = runTest {
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeBatteryGateway())
        val execution = coordinator.execute(DisguiseRoute.BATTERY_DEMO)
        assertFalse(execution.evidence.commandOk)
        assertEquals(RouteFailure.CAPABILITY_MISSING, execution.failure)
        assertEquals(
            EffectVerdict.BLOCKED,
            EffectJudgement.judge(DisguiseRoute.BATTERY_DEMO.maxLayer, execution.evidence, execution.rolledBack),
        )
        assertEquals(setOf(DisguiseRoute.BATTERY_DUMPSYS), coordinator.supportedRoutes)
    }

    @Test
    fun `电量首路闭环产出四层证据并可恢复`() = runTest {
        val gateway = FakeBatteryGateway()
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
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeBatteryGateway(romWriteback = true))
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
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeBatteryGateway(failApply = true))
        val execution = coordinator.execute(DisguiseRoute.BATTERY_DUMPSYS)
        assertFalse(execution.evidence.commandOk)
        assertFalse(execution.evidence.configOk)
        assertFalse(execution.evidence.appReadOk)
        assertEquals(RouteFailure.CAPABILITY_MISSING, execution.failure)
    }

    @Test
    fun `恢复结果把未支持路由单列不混入已恢复`() = runTest {
        val coordinator = DisguiseStrategyCoordinator(runner(), FakeBatteryGateway())
        val outcome = coordinator.restore(listOf(DisguiseRoute.BATTERY_DUMPSYS, DisguiseRoute.BATTERY_DEMO))
        assertEquals(listOf(DisguiseRoute.BATTERY_DUMPSYS), outcome.restored)
        assertEquals(listOf(DisguiseRoute.BATTERY_DEMO), outcome.unsupported)
    }
}
