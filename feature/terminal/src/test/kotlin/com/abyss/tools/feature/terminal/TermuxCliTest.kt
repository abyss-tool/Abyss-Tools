package com.abyss.tools.feature.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `N-TAPI-001` 契约测试：动词识别 / 未知动词诚实拒绝 / 参数解析 / JSON 转义与
 * 字段形态 —— 这些**行为**是兼容面的契约（输出必须与 Termux:API 同形态，
 * 存量脚本才能零改迁移）。
 */
class TermuxCliTest {

    @Test
    fun `识别已实现的动词并拆出参数`() {
        val parsed = TermuxCli.parse("termux-torch on") as TermuxCli.Parsed.Known
        assertEquals(TermuxCli.Verb.TORCH, parsed.verb)
        assertEquals(listOf("on"), parsed.args)

        val multi = TermuxCli.parse("  termux-vibrate   -d 500  -f ") as TermuxCli.Parsed.Known
        assertEquals(listOf("-d", "500", "-f"), multi.args)
    }

    @Test
    fun `非 termux 命令不接管`() {
        assertEquals(TermuxCli.Parsed.NotShimmed, TermuxCli.parse("ls -la"))
        assertEquals(TermuxCli.Parsed.NotShimmed, TermuxCli.parse("echo termux-torch"))
        assertEquals(TermuxCli.Parsed.NotShimmed, TermuxCli.parse(""))
        // 前置 sudo 不接管（原样交给 Shizuku，不猜）
        assertEquals(TermuxCli.Parsed.NotShimmed, TermuxCli.parse("sudo termux-torch on"))
    }

    @Test
    fun `未知 termux 动词如实标注未实现`() {
        val parsed = TermuxCli.parse("termux-sms-send 10086") as TermuxCli.Parsed.Unknown
        assertEquals("termux-sms-send", parsed.verb)
    }

    @Test
    fun `文本动词去掉开关参数后拼接`() {
        assertEquals("hello world", TermuxCli.textOf(listOf("-s", "hello", "world")))
        assertEquals("", TermuxCli.textOf(listOf("-s")))
    }

    @Test
    fun `振动参数钳位`() {
        assertEquals(1_000L, TermuxCli.vibrationMillis(emptyList()))
        assertEquals(500L, TermuxCli.vibrationMillis(listOf("-d", "500")))
        assertEquals(10_000L, TermuxCli.vibrationMillis(listOf("-d", "999999")))
        assertEquals(1L, TermuxCli.vibrationMillis(listOf("-d", "0")))
        assertEquals(1_000L, TermuxCli.vibrationMillis(listOf("-d", "abc")))
        assertEquals(255, TermuxCli.vibrationAmplitude(listOf("-f")))
        assertEquals(-1, TermuxCli.vibrationAmplitude(emptyList()))
    }

    @Test
    fun `Toast 时长开关`() {
        assertTrue(TermuxCli.toastIsShort(listOf("-s", "x")))
        assertEquals(false, TermuxCli.toastIsShort(listOf("x")))
    }

    @Test
    fun `JSON 转义引号反斜杠与控制字符`() {
        assertEquals("{\"k\":\"a\\\"b\\\\c\\nd\\te\"}", TermuxCli.json("k" to "a\"b\\c\nd\te"))
        assertEquals("{\"k\":\"\\u0001\"}", TermuxCli.json("k" to "\u0001"))
        assertEquals("{\"n\":null,\"b\":true,\"i\":3}", TermuxCli.json("n" to null, "b" to true, "i" to 3))
    }

    @Test
    fun `电量输出与 Termux 同字段同义`() {
        val json = TermuxCli.batteryJson(
            health = 2,
            percentage = 87,
            plugged = true,
            status = 2,
            temperatureTenths = 297,
            currentNowMicroAmps = 382840,
        )
        assertEquals(
            "{\"health\":\"GOOD\",\"percentage\":87,\"plugged\":true,\"status\":\"CHARGING\"," +
                "\"temperature\":\"29.7\",\"current\":382840}",
            json,
        )
        val noCurrent = TermuxCli.batteryJson(4, 0, false, 3, 0, null)
        assertTrue(noCurrent.contains("\"current\":null"))
        assertTrue(noCurrent.contains("\"health\":\"DEAD\""))
    }

    @Test
    fun `健康与状态常量映射`() {
        assertEquals("OVERHEAT", TermuxCli.healthLabel(3))
        assertEquals("OVER_VOLTAGE", TermuxCli.healthLabel(5))
        assertEquals("COLD", TermuxCli.healthLabel(7))
        assertEquals("NOT_CHARGING", TermuxCli.healthLabel(8))
        assertEquals("UNKNOWN", TermuxCli.healthLabel(6))
        assertEquals("DISCHARGING", TermuxCli.statusLabel(3))
        assertEquals("FULL", TermuxCli.statusLabel(5))
        assertEquals("UNKNOWN", TermuxCli.statusLabel(0))
    }

    @Test
    fun `Wi-Fi 输出在 SSID 不可得时如实标注`() {
        val json = TermuxCli.wifiJson(ssid = null, bssid = null, rssi = -60, linkSpeedMbps = 433, frequencyMhz = 5180)
        assertEquals(
            "{\"ssid\":\"<unknown ssid>\",\"bssid\":\"<unknown bssid>\",\"rssi\":-60,\"linksspeed\":433,\"frequency\":5180}",
            json,
        )
        assertTrue(TermuxCli.wifiJson("Home", "aa:bb", -50, 100, null).contains("\"frequency\":null"))
    }

    @Test
    fun `动词名唯一且都带前缀`() {
        val names = TermuxCli.Verb.entries.map { it.command }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.all { it.startsWith(TermuxCli.PREFIX) })
        assertEquals(TermuxCli.Verb.TORCH, TermuxCli.Verb.of("termux-torch"))
        assertNull(TermuxCli.Verb.of("termux-none"))
    }
}
