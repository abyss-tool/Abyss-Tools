package com.abyss.tools.feature.battery

import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.core.shell.ShizukuUnavailableException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 性能优化引擎：每个开关都是「读回 → 下发 → 再读回」，读回不一致要恢复原值并如实报告。
 * 用按命令脚本化的假网关断言命令序列与结论。
 */
class PerfTuneEngineTest {

    private class ScriptedGateway : ShellGateway {
        private val scripts = LinkedHashMap<String, MutableList<ShellResult>>()
        private val failing = mutableSetOf<String>()
        private val failAt = HashMap<String, MutableSet<Int>>()
        private val calls = HashMap<String, Int>()
        val executed = mutableListOf<String>()

        fun on(command: String, vararg results: ShellResult) {
            scripts.getOrPut(command) { mutableListOf() }.addAll(results)
        }

        fun fail(command: String) {
            failing += command
        }

        /** 让同一条命令的第 [occurrence] 次调用（从 1 数起）以通道失败返回。 */
        fun failCall(command: String, occurrence: Int) {
            failAt.getOrPut(command) { mutableSetOf() } += occurrence
        }

        override suspend fun exec(command: String): Result<ShellResult> {
            executed += command
            val call = (calls[command] ?: 0) + 1
            calls[command] = call
            if (command in failing || call in failAt[command].orEmpty()) {
                return Result.failure(ShizukuUnavailableException("Shizuku 未运行"))
            }
            val queue = scripts[command]
            val result = when {
                queue == null -> ShellResult(0, "", "")
                queue.size > 1 -> queue.removeAt(0)
                else -> queue.first()
            }
            return Result.success(result)
        }
    }

    private fun ok(stdout: String) = ShellResult(exitCode = 0, stdout = stdout, stderr = "")

    private fun mem(availableKb: Long) = "MemTotal:  8000000 kB\nMemAvailable:  $availableKb kB\nMemFree:  100000 kB\n"

    private val pkg = "com.example.app"
    private val backgroundGet = "appops get $pkg RUN_IN_BACKGROUND"
    private val backgroundIgnore = "appops set $pkg RUN_IN_BACKGROUND ignore"
    private val backgroundAllow = "appops set $pkg RUN_IN_BACKGROUND allow"
    private val bucketGet = "am get-standby-bucket $pkg"
    private val bucketRare = "am set-standby-bucket $pkg rare"
    private val bucketActive = "am set-standby-bucket $pkg active"

    @Test
    fun `读取应用现状 - 后台模式与待机桶都来自设备读回`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("RUN_IN_BACKGROUND: ignore"))
        gateway.on(bucketGet, ok("40"))
        val state = runBlocking { PerfTuneEngine(gateway).probeApp(pkg) }
        assertEquals(BackgroundMode.IGNORE, state.background)
        assertEquals(true, state.backgroundRestricted)
        assertEquals(StandbyBucket.RARE, state.bucket)
    }

    @Test
    fun `读取应用现状 - 读不懂时不下结论`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("Error: package not found"))
        gateway.on(bucketGet, ok("Standby bucket for AppName: not a number"))
        val state = runBlocking { PerfTuneEngine(gateway).probeApp(pkg) }
        assertNull(state.background)
        assertNull(state.backgroundRestricted)
        assertNull(state.bucket)
    }

    @Test
    fun `后台限制 - 下发后读回一致才算开启`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("No operations."), ok("RUN_IN_BACKGROUND: ignore"))
        gateway.on(backgroundIgnore, ok(""))
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, true) }
        assertTrue(outcome.summary, outcome.ok)
        assertEquals(listOf(backgroundGet, backgroundIgnore, backgroundGet), gateway.executed)
        assertTrue("真实输出随结果带回", outcome.output.first().contains("No operations."))
    }

    @Test
    fun `后台限制 - 读回不一致时恢复原模式并报告`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("RUN_IN_BACKGROUND: allow"), ok("RUN_IN_BACKGROUND: allow"))
        gateway.on(backgroundIgnore, ok(""))
        gateway.on(backgroundAllow, ok(""))
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("读回为 allow"))
        assertTrue(outcome.summary, outcome.summary.contains("恢复为 allow"))
        assertEquals(
            listOf(backgroundGet, backgroundIgnore, backgroundGet, backgroundAllow),
            gateway.executed,
        )
    }

    @Test
    fun `后台限制 - 读回失败不算生效`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("No operations."), ok("Error: unknown operation"))
        gateway.on(backgroundIgnore, ok(""))
        gateway.on(backgroundAllow, ok(""))
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("读回失败"))
    }

    @Test
    fun `后台限制 - 关闭后读回不再受限`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("RUN_IN_BACKGROUND: ignore"), ok("RUN_IN_BACKGROUND: allow"))
        gateway.on(backgroundAllow, ok(""))
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, false) }
        assertTrue(outcome.summary, outcome.ok)
        assertEquals(listOf(backgroundGet, backgroundAllow, backgroundGet), gateway.executed)
    }

    @Test
    fun `后台限制 - 命令被系统拒绝时如实报告退出码与错误输出`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("No operations."))
        gateway.on(backgroundIgnore, ShellResult(1, "", "Error: Bad call\n"))
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("退出码 1"))
        assertTrue(outcome.summary, outcome.summary.contains("Bad call"))
    }

    @Test
    fun `待机极少 - 开启后可恢复到原分档`() {
        val gateway = ScriptedGateway()
        gateway.on(bucketGet, ok("20"), ok("40"), ok("20"))
        gateway.on(bucketRare, ok(""))
        gateway.on("am set-standby-bucket $pkg working_set", ok(""))
        val engine = PerfTuneEngine(gateway)

        val on = runBlocking { engine.pinRare(pkg, true) }
        assertTrue(on.summary, on.ok)
        assertEquals(listOf(bucketGet, bucketRare, bucketGet), gateway.executed)

        gateway.executed.clear()
        val off = runBlocking { engine.pinRare(pkg, false) }
        assertTrue(off.summary, off.ok)
        assertTrue(off.summary, off.summary.contains("工作集"))
        assertEquals("先读原分档，再恢复，再读回", listOf(bucketGet, "am set-standby-bucket $pkg working_set", bucketGet), gateway.executed)
    }

    @Test
    fun `待机极少 - 关闭且不知道原分档时恢复为活跃`() {
        val gateway = ScriptedGateway()
        gateway.on(bucketGet, ok("40"), ok("10"))
        gateway.on(bucketActive, ok(""))
        val outcome = runBlocking { PerfTuneEngine(gateway).pinRare(pkg, false) }
        assertTrue(outcome.summary, outcome.ok)
        assertEquals("先读原分档，再恢复为活跃，再读回", listOf(bucketGet, bucketActive, bucketGet), gateway.executed)
    }

    @Test
    fun `待机极少 - 读回不是目标分档时恢复原分档并报告`() {
        val gateway = ScriptedGateway()
        gateway.on(bucketGet, ok("20"), ok("20"), ok("20"))
        gateway.on(bucketRare, ok(""))
        gateway.on("am set-standby-bucket $pkg working_set", ok(""))
        val outcome = runBlocking { PerfTuneEngine(gateway).pinRare(pkg, true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("恢复为 工作集"))
        assertEquals(gateway.executed.last(), "am set-standby-bucket $pkg working_set")
    }

    @Test
    fun `动画加速 - 三项都读回为半速才算开启，关闭恢复原速`() {
        val gateway = ScriptedGateway()
        PerfTuneCommands.ANIMATION_KEYS.forEach { key ->
            // 依次供：探测 / 开启前读回 / 开启后读回 / 关闭前读回 / 关闭后读回
            gateway.on("settings get global $key", ok("1.0"), ok("1.0"), ok("0.5"), ok("0.5"), ok("1.0"))
        }
        val engine = PerfTuneEngine(gateway)

        val before = runBlocking { engine.probeAnimation() }
        assertEquals(false, before.fast)

        val on = runBlocking { engine.setAnimationFast(true) }
        assertTrue(on.summary, on.ok)
        val puts = gateway.executed.filter { it.startsWith("settings put global") }
        assertEquals(3, puts.size)
        assertTrue(puts.all { it.endsWith(" 0.5") })

        val off = runBlocking { engine.setAnimationFast(false) }
        assertTrue(off.summary, off.ok)
        assertTrue(gateway.executed.filter { it.startsWith("settings put global") }.takeLast(3).all { it.endsWith(" 1.0") })
    }

    @Test
    fun `动画加速 - 未设置的项按系统默认计，读不到则不下结论`() {
        val unset = AnimationState(
            mapOf(
                "window_animation_scale" to null,
                "transition_animation_scale" to 0.5f,
                "animator_duration_scale" to 0.5f,
            ),
        )
        assertNull("有一项读不到：不下结论", unset.fast)

        val fast = AnimationState(
            mapOf(
                "window_animation_scale" to 0.5f,
                "transition_animation_scale" to 0.0f,
                "animator_duration_scale" to 0.5f,
            ),
        )
        assertEquals(true, fast.fast)

        val slow = AnimationState(
            mapOf(
                "window_animation_scale" to 0.5f,
                "transition_animation_scale" to 1.0f,
                "animator_duration_scale" to 0.5f,
            ),
        )
        assertEquals(false, slow.fast)
    }

    @Test
    fun `动画加速 - 读回不一致时恢复原值并报告`() {
        val gateway = ScriptedGateway()
        PerfTuneCommands.ANIMATION_KEYS.forEach { key ->
            // 读回：开启前 1.0，写入后仍是 1.0，恢复后再读不再需要
            gateway.on("settings get global $key", ok("1.0"), ok("1.0"))
        }
        val outcome = runBlocking { PerfTuneEngine(gateway).setAnimationFast(true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("恢复"))
        val puts = gateway.executed.filter { it.startsWith("settings put global") }
        assertEquals("3 条 0.5 + 3 条恢复 1.0", 6, puts.size)
        assertTrue(puts.takeLast(3).all { it.endsWith(" 1.0") })
    }

    @Test
    fun `释放内存 - 对比前后可用内存`() {
        val gateway = ScriptedGateway()
        gateway.on("cat /proc/meminfo", ok(mem(2_097_152L)), ok(mem(3_145_728L)))
        gateway.on("am kill-all", ok(""))
        val outcome = runBlocking { PerfTuneEngine(gateway).releaseMemory() }
        assertTrue(outcome.summary, outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("2.0 GB → 3.0 GB"))
        assertTrue(outcome.summary, outcome.summary.contains("增加 1.0 GB"))
        assertEquals(listOf("cat /proc/meminfo", "am kill-all", "cat /proc/meminfo"), gateway.executed)
    }

    @Test
    fun `释放内存 - 清理命令失败时不报告成功`() {
        val gateway = ScriptedGateway()
        gateway.on("cat /proc/meminfo", ok(mem(2_097_152L)))
        gateway.on("am kill-all", ShellResult(1, "", "Error: permission denied\n"))
        val outcome = runBlocking { PerfTuneEngine(gateway).releaseMemory() }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("permission denied"))
    }

    @Test
    fun `通道不可用 - 原因随输出带回且不再下发后续命令`() {
        val gateway = ScriptedGateway()
        gateway.fail(backgroundGet)
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.output.single(), outcome.output.single().contains("Shizuku 未运行"))
        assertEquals(listOf(backgroundGet), gateway.executed)
    }

    @Test
    fun `下发成功但读回时通道断开 - 如实说当前状态未能确认`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("No operations."))
        gateway.on(backgroundIgnore, ok(""))
        gateway.failCall(backgroundGet, 2)
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("未能确认"))
        assertEquals(listOf(backgroundGet, backgroundIgnore, backgroundGet), gateway.executed)
    }

    @Test
    fun `读回不一致且恢复命令没有执行 - 不说已恢复`() {
        val gateway = ScriptedGateway()
        gateway.on(backgroundGet, ok("RUN_IN_BACKGROUND: allow"), ok("RUN_IN_BACKGROUND: allow"))
        gateway.on(backgroundIgnore, ok(""))
        gateway.fail(backgroundAllow)
        val outcome = runBlocking { PerfTuneEngine(gateway).restrictBackground(pkg, true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("恢复为 allow 的命令没有执行"))
        assertTrue("不说「已恢复」", !outcome.summary.contains("已恢复"))
        assertEquals(gateway.executed.last(), backgroundAllow)
    }

    @Test
    fun `动画加速 - 通道在读原值时就不可用，不再往下写`() {
        val gateway = ScriptedGateway()
        PerfTuneCommands.ANIMATION_KEYS.forEach { key -> gateway.on("settings get global $key", ok("1.0")) }
        gateway.failCall("settings get global ${PerfTuneCommands.ANIMATION_KEYS[1]}", 1)
        val outcome = runBlocking { PerfTuneEngine(gateway).setAnimationFast(true) }
        assertFalse(outcome.ok)
        assertTrue(outcome.summary, outcome.summary.contains("命令没有执行"))
        assertTrue("一条写命令都不该发", gateway.executed.none { it.startsWith("settings put global") })
        assertEquals(2, gateway.executed.size)
    }

    @Test
    fun `读回解析 - 各种形态`() {
        assertEquals(BackgroundMode.IGNORE, PerfTuneCommands.parseBackgroundMode("RUN_IN_BACKGROUND: ignore"))
        assertEquals(BackgroundMode.FOREGROUND, PerfTuneCommands.parseBackgroundMode("RUN_IN_BACKGROUND: foreground"))
        assertEquals(BackgroundMode.ALLOW, PerfTuneCommands.parseBackgroundMode("run_in_background: ALLOW"))
        assertEquals(BackgroundMode.DEFAULT, PerfTuneCommands.parseBackgroundMode("No operations."))
        assertNull(PerfTuneCommands.parseBackgroundMode("Error: package not found"))
        assertNull(PerfTuneCommands.parseBackgroundMode(""))
        assertTrue(BackgroundMode.FOREGROUND.restricted)
        assertTrue(BackgroundMode.IGNORE.restricted)
        assertFalse(BackgroundMode.ALLOW.restricted)

        assertEquals(0.5f, PerfTuneCommands.parseScale("0.5"))
        assertNull(PerfTuneCommands.parseScale("null"))
        assertNull(PerfTuneCommands.parseScale("Error"))
        assertEquals("1.0", PerfTuneCommands.scaleText(1.0f))
        assertEquals("2.0 GB", PerfTuneCommands.gib(2_097_152L))
    }

    @Test
    fun `包名门禁 - 选项形态与空包名在构造命令时即拒绝`() {
        var rejected = false
        try {
            PerfTuneCommands.backgroundGet("--help")
        } catch (expected: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
        rejected = false
        try {
            PerfTuneCommands.backgroundGet("   ")
        } catch (expected: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
    }

}
