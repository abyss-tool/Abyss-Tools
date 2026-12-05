package com.abyss.tools.feature.blueprint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-BP-002 触发器总线纯逻辑单测（零 Android 依赖）：
 * 判定内核（TriggerMatcher）、登记表（TriggerRegistry）、冷却闸
 * （TriggerCooldownGate）、事件选择（TriggerArbiter），以及解析器对触发器
 * 字段的 fail-closed 校验闸（互斥 / 值域 / 类型去重 / 字段适用范围）。
 */
class BlueprintTriggerTest {

    private fun manifest(
        id: String = "triggered",
        schedule: BlueprintSchedule? = null,
        triggers: List<BlueprintTrigger> = emptyList(),
    ) = BlueprintManifest(
        id = id,
        name = "事件蓝图",
        steps = listOf(BlueprintStep(type = StepType.SHELL, content = "dumpsys battery reset")),
        schedule = schedule,
        triggers = triggers,
    )

    // ── TriggerMatcher ────────────────────────────────────────────────

    @Test
    fun `类型不同不命中`() {
        assertFalse(
            TriggerMatcher.matches(
                BlueprintTrigger(TriggerType.POWER_CONNECTED),
                TriggerEvent(TriggerType.POWER_DISCONNECTED),
            ),
        )
    }

    @Test
    fun `接通充电达阈值才命中（AC-001 核心）`() {
        val trigger = BlueprintTrigger(TriggerType.POWER_CONNECTED, batteryThresholdPercent = 80)
        assertTrue(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.POWER_CONNECTED, batteryPercent = 80)))
        assertTrue(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.POWER_CONNECTED, batteryPercent = 95)))
        assertFalse(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.POWER_CONNECTED, batteryPercent = 79)))
    }

    @Test
    fun `缺电量时带阈值的触发器不命中`() {
        val trigger = BlueprintTrigger(TriggerType.POWER_CONNECTED, batteryThresholdPercent = 50)
        assertFalse(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.POWER_CONNECTED, batteryPercent = null)))
    }

    @Test
    fun `低电量阈值为不大于`() {
        val trigger = BlueprintTrigger(TriggerType.BATTERY_LOW, batteryThresholdPercent = 20)
        assertTrue(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.BATTERY_LOW, batteryPercent = 20)))
        assertTrue(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.BATTERY_LOW, batteryPercent = 5)))
        assertFalse(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.BATTERY_LOW, batteryPercent = 21)))
    }

    @Test
    fun `包名过滤仅对指定包命中`() {
        val trigger = BlueprintTrigger(TriggerType.PACKAGE_ADDED, packageFilter = "com.example.app")
        assertTrue(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.PACKAGE_ADDED, packageName = "com.example.app")))
        assertFalse(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.PACKAGE_ADDED, packageName = "com.other.app")))
        assertFalse(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.PACKAGE_ADDED, packageName = null)))
    }

    @Test
    fun `无阈值的充电触发器任意电量命中`() {
        val trigger = BlueprintTrigger(TriggerType.POWER_CONNECTED)
        assertTrue(TriggerMatcher.matches(trigger, TriggerEvent(TriggerType.POWER_CONNECTED)))
        assertTrue(TriggerMatcher.matchesAny(listOf(trigger), TriggerEvent(TriggerType.POWER_CONNECTED)))
    }

    // ── TriggerRegistry ───────────────────────────────────────────────

    @Test
    fun `免权限类型恒可注册`() {
        assertTrue(TriggerRegistry.available(TriggerType.BOOT, isGranted = { false }))
        assertNull(TriggerRegistry.degradation(TriggerType.BOOT))
        assertEquals("开机启动", TriggerRegistry.label(TriggerType.BOOT))
    }

    // ── TriggerCooldownGate ───────────────────────────────────────────

    @Test
    fun `冷却窗口内至多触发一次`() {
        val gate = TriggerCooldownGate(60_000)
        assertTrue(gate.shouldFire("bp", TriggerType.POWER_CONNECTED, 1_000))
        assertFalse(gate.shouldFire("bp", TriggerType.POWER_CONNECTED, 1_000))
        assertFalse(gate.shouldFire("bp", TriggerType.POWER_CONNECTED, 30_000))
        assertTrue(gate.shouldFire("bp", TriggerType.POWER_CONNECTED, 61_000))
    }

    @Test
    fun `不同类型与不同蓝图各有独立窗口`() {
        val gate = TriggerCooldownGate(60_000)
        assertTrue(gate.shouldFire("a", TriggerType.POWER_CONNECTED, 1_000))
        assertTrue(gate.shouldFire("a", TriggerType.BATTERY_LOW, 1_000))
        assertTrue(gate.shouldFire("b", TriggerType.POWER_CONNECTED, 1_000))
        assertEquals(3, gate.size())
    }

    @Test
    fun `过期条目可清理`() {
        val gate = TriggerCooldownGate(60_000)
        gate.shouldFire("a", TriggerType.POWER_CONNECTED, 1_000)
        gate.shouldFire("b", TriggerType.POWER_CONNECTED, 40_000)
        assertEquals(1, gate.prune(70_000))
        assertEquals(1, gate.size())
    }

    @Test
    fun `窗口键单射`() {
        assertEquals("bp|POWER_CONNECTED", TriggerCooldownGate.windowKey("bp", TriggerType.POWER_CONNECTED))
    }

    @Test
    fun `负窗口被拒`() {
        val thrown = runCatching { TriggerCooldownGate(-1) }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
    }

    // ── TriggerArbiter ────────────────────────────────────────────────

    @Test
    fun `定时蓝图不参与事件触发`() {
        val scheduled = manifest(id = "sched", schedule = BlueprintSchedule(intervalMinutes = 30))
        val triggered = manifest(id = "evt", triggers = listOf(BlueprintTrigger(TriggerType.POWER_CONNECTED)))
        val armed = TriggerArbiter.armed(listOf(scheduled, triggered))
        assertEquals(listOf("evt"), armed.map { it.id })
    }

    @Test
    fun `仅命中事件的蓝图被选出`() {
        val charging = manifest(id = "charging", triggers = listOf(BlueprintTrigger(TriggerType.POWER_CONNECTED)))
        val installing = manifest(
            id = "installing",
            triggers = listOf(BlueprintTrigger(TriggerType.PACKAGE_ADDED, packageFilter = "com.example.app")),
        )
        val event = TriggerEvent(TriggerType.POWER_CONNECTED, batteryPercent = 90)
        assertEquals(listOf("charging"), TriggerArbiter.triggered(listOf(charging, installing), event).map { it.id })
    }

    // ── 解析器校验闸（fail-closed）────────────────────────────────────

    @Test
    fun `触发器与 schedule 互斥`() {
        val raw = """
            { "id": "both", "name": "冲突",
              "steps": [ { "type": "TOAST", "content": "hi" } ],
              "schedule": { "intervalMinutes": 30 },
              "triggers": [ { "type": "BOOT" } ] }
        """.trimIndent()
        assertTrue(parseError(raw).contains("互斥"))
    }

    @Test
    fun `触发器阈值越界被拒`() {
        assertTriggerRejected(
            """{ "type": "POWER_CONNECTED", "batteryThresholdPercent": 0 }""",
            "batteryThresholdPercent",
        )
        assertTriggerRejected(
            """{ "type": "BATTERY_LOW", "batteryThresholdPercent": 101 }""",
            "batteryThresholdPercent",
        )
    }

    @Test
    fun `不支持阈值的类型给阈值被拒`() {
        assertTriggerRejected("""{ "type": "BOOT", "batteryThresholdPercent": 50 }""", "不支持电量阈值")
    }

    @Test
    fun `不支持包名过滤的类型给过滤被拒`() {
        assertTriggerRejected("""{ "type": "BOOT", "packageFilter": "com.example.app" }""", "不支持包名过滤")
    }

    @Test
    fun `触发器类型重复被拒`() {
        val raw = """
            { "id": "dup", "name": "重复",
              "steps": [ { "type": "TOAST", "content": "hi" } ],
              "triggers": [ { "type": "BOOT" }, { "type": "BOOT" } ] }
        """.trimIndent()
        assertTrue(parseError(raw).contains("重复"))
    }

    @Test
    fun `合法触发器随清单解析出且无调度`() {
        val raw = """
            { "id": "evt", "name": "事件",
              "steps": [ { "type": "SHELL", "content": "svc data enable" } ],
              "triggers": [ { "type": "POWER_CONNECTED", "batteryThresholdPercent": 80 } ] }
        """.trimIndent()
        val manifest = BlueprintParser.parse(raw).getOrThrow()
        assertEquals(1, manifest.triggers.size)
        assertEquals(TriggerType.POWER_CONNECTED, manifest.triggers[0].type)
        assertEquals(80, manifest.triggers[0].batteryThresholdPercent)
        assertNull(manifest.schedule)
    }

    // ── 断言助手 ──────────────────────────────────────────────────────

    private fun parseError(raw: String): String {
        val error = BlueprintParser.parse(raw).exceptionOrNull()
        assertTrue("应被拒：$raw", error is IllegalArgumentException)
        return error!!.message ?: ""
    }

    private fun assertTriggerRejected(triggerJson: String, expectedFragment: String) {
        val raw = """
            { "id": "bad", "name": "坏触发器",
              "steps": [ { "type": "TOAST", "content": "hi" } ],
              "triggers": [ $triggerJson ] }
        """.trimIndent()
        val message = parseError(raw)
        assertTrue("错误应含「$expectedFragment」，实际：$message", message.contains(expectedFragment))
    }
}
