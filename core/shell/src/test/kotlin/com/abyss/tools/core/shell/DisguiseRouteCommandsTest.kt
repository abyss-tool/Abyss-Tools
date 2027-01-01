package com.abyss.tools.core.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多路命令编排纯逻辑：命令形态 / 白名单 fail-closed / 诚实输出解析。 */
class DisguiseRouteCommandsTest {

    // ── Demo Mode：命令形态 ────────────────────────────────────────────

    @Test
    fun `门禁位与进出命令形态`() {
        assertEquals("settings put global sysui_demo_allowed 1", DemoModeCommands.enableGate())
        assertEquals("settings get global sysui_demo_allowed", DemoModeCommands.readGate())
        assertEquals("am broadcast -a com.android.systemui.demo -e command enter", DemoModeCommands.enter())
        assertEquals("am broadcast -a com.android.systemui.demo -e command exit", DemoModeCommands.exit())
    }

    @Test
    fun `恢复门禁位未设则删除否则写回`() {
        assertEquals(
            "settings delete global sysui_demo_allowed",
            DemoModeCommands.restoreGate(null),
        )
        assertEquals(
            "settings delete global sysui_demo_allowed",
            DemoModeCommands.restoreGate("null"),
        )
        assertEquals(
            "settings put global sysui_demo_allowed 0",
            DemoModeCommands.restoreGate("0"),
        )
    }

    @Test
    fun `电量网络图标命令夹取合法区间`() {
        assertEquals(
            "am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged true -e powersave false",
            DemoModeCommands.battery(120, true, false),
        )
        assertEquals(
            "am broadcast -a com.android.systemui.demo -e command battery -e level 0 -e plugged false -e powersave true",
            DemoModeCommands.battery(-5, false, true),
        )
        assertTrue(DemoModeCommands.wifi(9).endsWith("-e level 4"))
        assertTrue(
            DemoModeCommands.mobile(DemoModeCommands.DataType.LTE, -1)
                .contains("-e datatype lte -e level 0"),
        )
    }

    @Test
    fun `时钟严格 24h 校验拒绝非法输入`() {
        assertEquals(
            "am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1231",
            DemoModeCommands.clock("1231"),
        )
        listOf("2460", "2360", "1", "abcd", "12:31", "12 31").forEach { bad ->
            assertFalse("非法时钟应被拒：$bad", runCatching { DemoModeCommands.clock(bad) }.isSuccess)
        }
    }

    @Test
    fun `槽位与固定图标命令形态`() {
        assertEquals(
            "am broadcast -a com.android.systemui.demo -e command status -e location show",
            DemoModeCommands.showSlot(DemoModeCommands.StatusSlot.LOCATION),
        )
        assertEquals(
            "am broadcast -a com.android.systemui.demo -e command status -e bluetooth connected",
            DemoModeCommands.bluetoothIcon(DemoModeCommands.BluetoothIcon.CONNECTED),
        )
        assertEquals(
            "am broadcast -a com.android.systemui.demo -e command bars -e mode opaque",
            DemoModeCommands.bars(DemoModeCommands.BarsMode.OPAQUE),
        )
    }

    // ── Demo Mode：诚实输出解析（result=0 ≠ 生效）────────────────────────

    @Test
    fun `result0 仅判送达不被当成生效`() {
        assertEquals(
            DemoModeCommands.BroadcastOutcome.DELIVERED,
            DemoModeCommands.parseBroadcast("Broadcast completed: result=0"),
        )
        assertEquals(
            DemoModeCommands.BroadcastOutcome.DENIED,
            DemoModeCommands.parseBroadcast("Permission Denial: sending com.android.systemui.demo"),
        )
        assertEquals(
            DemoModeCommands.BroadcastOutcome.UNKNOWN,
            DemoModeCommands.parseBroadcast(""),
        )
    }

    @Test
    fun `门禁位三态解析`() {
        assertEquals(true, DemoModeCommands.parseGateEnabled("1"))
        assertEquals(false, DemoModeCommands.parseGateEnabled("0"))
        assertEquals(false, DemoModeCommands.parseGateEnabled("null"))
        assertNull(DemoModeCommands.parseGateEnabled("garbage"))
    }

    // ── CarrierConfig：命令形态与白名单（AOSP cmd phone cc 真实语法）────────

    @Test
    fun `CarrierConfig 命令按 AOSP 语法生成`() {
        // 数组值按空格分词；-s 是卡槽号（省略 = 默认语音订阅）
        assertEquals(
            "cmd phone cc set-value 5g_nr_ssrsrp_thresholds_int_array -115 -105 -95 -85",
            CarrierConfigCommands.setValue(null, CarrierConfigCommands.KEY_SSRSRP, "-115 -105 -95 -85"),
        )
        assertEquals(
            "cmd phone cc set-value -s 1 inflate_signal_strength_bool true",
            CarrierConfigCommands.setValue(1, CarrierConfigCommands.KEY_INFLATE, "true"),
        )
        assertEquals("cmd -l", CarrierConfigCommands.probeCommands())
        assertEquals("cmd phone cc help", CarrierConfigCommands.probePhoneHelp())
        assertEquals("cmd phone cc get-value -s 1 5g_nr_ssrsrp_thresholds_int_array", CarrierConfigCommands.read(1, CarrierConfigCommands.KEY_SSRSRP))
    }

    @Test
    fun `CarrierConfig 非法 key 与值就地拒绝`() {
        assertFalse(
            runCatching { CarrierConfigCommands.setValue(null, "evil_key", "1") }.isSuccess,
        )
        listOf("1; rm -rf /", "$(id)", "a'b", "true|false").forEach { bad ->
            assertFalse("非法值应被拒：$bad", runCatching {
                CarrierConfigCommands.setValue(null, CarrierConfigCommands.KEY_INFLATE, bad)
            }.isSuccess)
        }
        assertFalse(runCatching { CarrierConfigCommands.setValue(null, CarrierConfigCommands.KEY_INFLATE, "   ") }.isSuccess)
    }

    @Test
    fun `卡槽号夹取在 0 到 3`() {
        assertEquals(
            "cmd phone cc get-value -s 0 inflate_signal_strength_bool",
            CarrierConfigCommands.read(-3, CarrierConfigCommands.KEY_INFLATE),
        )
        assertEquals(
            "cmd phone cc get-value -s 3 inflate_signal_strength_bool",
            CarrierConfigCommands.read(9, CarrierConfigCommands.KEY_INFLATE),
        )
    }

    // ── CarrierConfig：恢复快照与回读解析 ──────────────────────────────

    @Test
    fun `恢复只写回读到的原值，读不到原值返回 null`() {
        assertEquals(
            "cmd phone cc set-value inflate_signal_strength_bool false",
            CarrierConfigCommands.restore(
                null,
                CarrierConfigCommands.Snapshot(CarrierConfigCommands.KEY_INFLATE, "false"),
            ),
        )
        assertNull(
            CarrierConfigCommands.restore(
                null,
                CarrierConfigCommands.Snapshot(CarrierConfigCommands.KEY_INFLATE, null),
            ),
        )
    }

    @Test
    fun `回读解析认 KEY TYPE value 行且找不到返回 null`() {
        val dump = """
            Carrier Config Commands:
            inflate_signal_strength_bool                                  BOOLEAN         true
            5g_nr_ssrsrp_thresholds_int_array                             INT_ARRAY       -110 -90 -80 -65
        """.trimIndent()
        assertEquals("true", CarrierConfigCommands.parseValue(dump, CarrierConfigCommands.KEY_INFLATE))
        assertEquals(
            "-110 -90 -80 -65",
            CarrierConfigCommands.parseValue(dump, CarrierConfigCommands.KEY_SSRSRP),
        )
        // 白名单内但该输出未包含的 key → null（读不到 ≠ 未设，不猜）
        val partial = "inflate_signal_strength_bool  BOOLEAN  true"
        assertNull(CarrierConfigCommands.parseValue(partial, CarrierConfigCommands.KEY_SSRSRP))
    }

    @Test
    fun `写后回读逐字相等才通过`() {
        assertTrue(CarrierConfigCommands.verifyWritten("-115 -105 -95 -85", "-115  -105 -95 -85"))
        assertFalse(CarrierConfigCommands.verifyWritten("true", "false"))
        assertFalse(CarrierConfigCommands.verifyWritten("true", null))
    }

    @Test
    fun `能力探测解析`() {
        assertTrue(CarrierConfigCommands.parseCommandsAvailable("phone\ncarrier_config\nactivity"))
        assertFalse(CarrierConfigCommands.parseCommandsAvailable("activity\npackage"))
        assertTrue(CarrierConfigCommands.parseShellWritable("Usage: cc set-value ..."))
        assertFalse(CarrierConfigCommands.parseShellWritable("Usage: cc help"))
    }
}
