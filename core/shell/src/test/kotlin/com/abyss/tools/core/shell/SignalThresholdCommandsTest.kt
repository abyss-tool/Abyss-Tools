package com.abyss.tools.core.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SHL-007 L1 信号阈值覆盖单测（纯 JVM）：门限校验 / 命令形态 / 回读解析 /
 * 写后回读裁决 / 存活探测解析 / persistent 约束。
 */
class SignalThresholdCommandsTest {

    // ── 门限校验（fail-closed）─────────────────────────────────────────

    @Test
    fun `默认与覆盖门限都合法且为升序四元`() {
        assertTrue(SignalThresholdPolicy.validateThresholds(SignalThresholdPolicy.DEFAULT_SSRSRP_THRESHOLDS))
        assertTrue(SignalThresholdPolicy.validateThresholds(SignalThresholdPolicy.BOOSTED_SSRSRP_THRESHOLDS))
    }

    @Test
    fun `非法门限一律拒绝`() {
        // 降序 / 非四元 / 越域 / 含等值（非严格升序）
        assertFalse(SignalThresholdPolicy.validateThresholds(listOf(-65, -80, -90, -110)))
        assertFalse(SignalThresholdPolicy.validateThresholds(listOf(-110, -90, -80)))
        assertFalse(SignalThresholdPolicy.validateThresholds(listOf(-200, -90, -80, -65)))
        assertFalse(SignalThresholdPolicy.validateThresholds(listOf(-90, -90, -80, -65)))
    }

    @Test
    fun `非法门限构造命令即抛（fail-closed）`() {
        assertThrows(IllegalArgumentException::class.java) {
            SignalThresholdCommands.setSsrsrpThresholds(listOf(-90, -90, -80, -65))
        }
    }

    // ── 命令形态 ─────────────────────────────────────────────────────

    @Test
    fun `写入与读取命令走 cmd phone cc`() {
        assertEquals(
            "cmd phone cc set-value 5g_nr_ssrsrp_thresholds_int_array -115 -105 -95 -85",
            SignalThresholdCommands.setSsrsrpThresholds(listOf(-115, -105, -95, -85)),
        )
        assertEquals(
            "cmd phone cc get-value 5g_nr_ssrsrp_thresholds_int_array",
            SignalThresholdCommands.readSsrsrpThresholds(),
        )
        // 恢复 = 写回原值；没有快照时写 AOSP 默认门限
        assertEquals(
            "cmd phone cc set-value 5g_nr_ssrsrp_thresholds_int_array -110 -90 -80 -65",
            SignalThresholdCommands.resetSsrsrpThresholds(),
        )
        assertEquals(
            "cmd phone cc set-value 5g_nr_ssrsrp_thresholds_int_array -100 -90 -80 -70",
            SignalThresholdCommands.resetSsrsrpThresholds(listOf(-100, -90, -80, -70)),
        )
    }

    @Test
    fun `增强开关命令形态与重置`() {
        assertEquals("cmd phone cc set-value inflate_signal_strength_bool true", SignalThresholdCommands.setInflateSignalStrength(true))
        assertEquals("cmd phone cc set-value inflate_signal_strength_bool false", SignalThresholdCommands.setInflateSignalStrength(false))
        assertEquals("cmd phone cc get-value inflate_signal_strength_bool", SignalThresholdCommands.readInflateSignalStrength())
        assertEquals("cmd phone cc set-value inflate_signal_strength_bool false", SignalThresholdCommands.resetInflateSignalStrength())
        assertEquals("cmd phone cc set-value inflate_signal_strength_bool true", SignalThresholdCommands.resetInflateSignalStrength(true))
    }

    // ── 回读解析（坏值 null，不猜）────────────────────────────────────

    @Test
    fun `回读解析认 cmd phone cc 的 KEY TYPE value 行`() {
        val line = "5g_nr_ssrsrp_thresholds_int_array                              INT_ARRAY       -115 -105 -95 -85"
        assertEquals(listOf(-115, -105, -95, -85), SignalThresholdCommands.parseThresholds(line))
    }

    @Test
    fun `回读坏值返回 null（空值、非数字、缺省 null、元数不足）`() {
        assertNull(SignalThresholdCommands.parseThresholds("null"))
        assertNull(SignalThresholdCommands.parseThresholds("5g_nr_ssrsrp_thresholds_int_array  INT_ARRAY  null"))
        assertNull(SignalThresholdCommands.parseThresholds("5g_nr_ssrsrp_thresholds_int_array  INT_ARRAY  a b c d"))
        assertNull(SignalThresholdCommands.parseThresholds("5g_nr_ssrsrp_thresholds_int_array  INT_ARRAY  -115 -105 -85"))
    }

    @Test
    fun `布尔回读解析与 SignalCommands 同纪律`() {
        assertEquals(true, SignalThresholdCommands.parseFlag("inflate_signal_strength_bool  BOOLEAN  true"))
        assertEquals(false, SignalThresholdCommands.parseFlag("inflate_signal_strength_bool  BOOLEAN  false"))
        assertNull(SignalThresholdCommands.parseFlag("inflate_signal_strength_bool  BOOLEAN  null"))
        assertNull(SignalThresholdCommands.parseFlag(""))
    }

    // ── 写后回读裁决（fail-closed 核心语义）──────────────────────────

    @Test
    fun `回读与写入一致才判生效`() {
        val written = listOf(-115, -105, -95, -85)
        assertTrue(SignalThresholdCommands.verifyApplied(written, written))
        assertFalse(SignalThresholdCommands.verifyApplied(written, null))
        assertFalse(
            "OEM ROM 回读旧值 = 未生效",
            SignalThresholdCommands.verifyApplied(written, listOf(-110, -90, -80, -65)),
        )
    }

    // ── 存活探测 ─────────────────────────────────────────────────────

    @Test
    fun `pidof 输出解析 - 空输出即判不在`() {
        assertEquals("pidof com.android.phone", SignalThresholdCommands.checkPhoneAlive())
        assertTrue(SignalThresholdCommands.parseProcessAlive("1234"))
        assertTrue(SignalThresholdCommands.parseProcessAlive(" 1234\n"))
        assertFalse(SignalThresholdCommands.parseProcessAlive(""))
        assertFalse(SignalThresholdCommands.parseProcessAlive("\n"))
    }

    // ── persistent 约束（Android 16 安全补丁口径）──────────────────────

    @Test
    fun `API 36 起不允许 persistent=true 形态`() {
        assertTrue(SignalThresholdPolicy.allowPersistentTrue(35))
        assertTrue(SignalThresholdPolicy.allowPersistentTrue(30))
        assertFalse(SignalThresholdPolicy.allowPersistentTrue(36))
        assertFalse(SignalThresholdPolicy.allowPersistentTrue(37))
    }
}
