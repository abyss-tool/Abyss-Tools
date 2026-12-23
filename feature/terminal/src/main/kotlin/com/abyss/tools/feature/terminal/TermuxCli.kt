package com.abyss.tools.feature.terminal

/**
 * termux-api 兼容命令面（`N-TAPI-001`）—— 纯 Kotlin 命令解析与输出格式化
 * （零 Android 依赖，可单测）。
 *
 * 为什么要做兼容面：Termux 生态里大量脚本依赖 `termux-*` 命令取设备能力
 * （电量 / Wi-Fi / 剪贴板 / 手电筒 / 振动 / Toast / TTS）。这些命令原本由
 * Termux:API 应用提供，深渊终端里并不存在。本模块在内置终端的命令入口识别
 * 这批动词，改由本机 Android API 直接产出**同形态输出**，存量脚本无需改动
 * 即可迁移（调研报告 §7.3「成本最低的生态移植杠杆」）。
 *
 * 诚实边界：
 *  - 只覆盖免权限或既有权限即可实现的动词；需要系统签名权限的（Wi-Fi 开关 /
 *    定位 / 短信 / 通话记录）不实现，并给出人话原因；
 *  - `termux-clipboard-set` 原版从 stdin 读文本，本终端无管道输入面，改为
 *    接命令行参数（偏差在规格 §4 写明）；
 *  - 输出 JSON 字段与 Termux:API 同名同义（手写序列化，不引 JSON 库）。
 */
object TermuxCli {

    const val PREFIX = "termux-"

    /** 已实现的动词（[usage] 供帮助与错误提示）。 */
    enum class Verb(val command: String, val usage: String) {
        BATTERY_STATUS("termux-battery-status", "termux-battery-status"),
        WIFI_CONNECTIONINFO("termux-wifi-connectioninfo", "termux-wifi-connectioninfo"),
        CLIPBOARD_GET("termux-clipboard-get", "termux-clipboard-get"),
        CLIPBOARD_SET("termux-clipboard-set", "termux-clipboard-set <文本>"),
        TORCH("termux-torch", "termux-torch on|off"),
        VIBRATE("termux-vibrate", "termux-vibrate [-d 毫秒] [-f]"),
        TOAST("termux-toast", "termux-toast [-s] <文本>"),
        TTS_SPEAK("termux-tts-speak", "termux-tts-speak <文本>"),
        ;

        companion object {
            fun of(command: String): Verb? = entries.firstOrNull { it.command == command }
        }
    }

    /** 解析结果：非 termux 前缀 / 未知动词 / 已知动词。 */
    sealed interface Parsed {
        data object NotShimmed : Parsed
        data class Unknown(val verb: String) : Parsed
        data class Known(val verb: Verb, val args: List<String>) : Parsed
    }

    /**
     * 解析命令行：仅看首个 token 是否 `termux-` 前缀（支持前置 `sudo` /
     * 环境变量赋值不处理 —— 这些场景原样交给 Shizuku，诚实不猜）。
     */
    fun parse(command: String): Parsed {
        val tokens = command.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val head = tokens.firstOrNull() ?: return Parsed.NotShimmed
        if (!head.startsWith(PREFIX)) return Parsed.NotShimmed
        val verb = Verb.of(head) ?: return Parsed.Unknown(head)
        return Parsed.Known(verb, tokens.drop(1))
    }

    /**
     * 文本类动词的正文 = 去掉以 `-` 开头的开关参数后，剩余 token 以空格拼接
     * （本终端不做引号语法解析 —— 规格如实说明，不假装支持）。
     */
    fun textOf(args: List<String>): String =
        args.filterNot { it.startsWith("-") }.joinToString(" ")

    /** 振动时长：`-d N`（毫秒，钳位 1~10000），缺省 1000。 */
    fun vibrationMillis(args: List<String>): Long {
        val idx = args.indexOf("-d")
        val raw = idx.takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }?.toLongOrNull()
        return (raw ?: 1_000L).coerceIn(1L, 10_000L)
    }

    /** 振动强度：`-f` = 最强（255），否则系统默认（-1）。 */
    fun vibrationAmplitude(args: List<String>): Int = if ("-f" in args) 255 else -1

    /** Toast 时长：`-s` = 短，否则长。 */
    fun toastIsShort(args: List<String>): Boolean = "-s" in args

    /**
     * 手写 JSON 对象序列化：字符串值转义 `"` `\` 与控制字符；数值原样；
     * null 输出 `null`。字段顺序保持入参顺序（便于断言与人工比对）。
     */
    fun json(vararg fields: Pair<String, Any?>): String =
        fields.joinToString(prefix = "{", postfix = "}", separator = ",") { (key, value) ->
            "\"${escape(key)}\":${encode(value)}"
        }

    private fun encode(value: Any?): String = when (value) {
        null -> "null"
        is Number -> value.toString()
        is Boolean -> value.toString()
        else -> "\"${escape(value.toString())}\""
    }

    fun escape(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u").append(String.format("%04x", ch.code)) else append(ch)
            }
        }
    }

    /** 电量健康常量 → Termux:API 字符串（BatteryManager.BATTERY_HEALTH_*）。 */
    fun healthLabel(health: Int): String = when (health) {
        2 -> "GOOD"
        3 -> "OVERHEAT"
        4 -> "DEAD"
        5 -> "OVER_VOLTAGE"
        7 -> "COLD"
        8 -> "NOT_CHARGING"
        else -> "UNKNOWN"
    }

    /** 充电状态常量 → Termux:API 字符串（BatteryManager.BATTERY_STATUS_*）。 */
    fun statusLabel(status: Int): String = when (status) {
        2 -> "CHARGING"
        3 -> "DISCHARGING"
        4 -> "NOT_CHARGING"
        5 -> "FULL"
        else -> "UNKNOWN"
    }

    /**
     * `termux-battery-status` 输出：percentage 0~100、temperature 摄氏度
     * （一位小数，入参是十分之一摄氏度）、plugged 布尔、current 微安（读不到
     * 时如实输出 null）。
     */
    fun batteryJson(
        health: Int,
        percentage: Int,
        plugged: Boolean,
        status: Int,
        temperatureTenths: Int,
        currentNowMicroAmps: Int?,
    ): String = json(
        "health" to healthLabel(health),
        "percentage" to percentage,
        "plugged" to plugged,
        "status" to statusLabel(status),
        "temperature" to String.format(java.util.Locale.US, "%.1f", temperatureTenths / 10.0),
        "current" to currentNowMicroAmps,
    )

    /** `termux-wifi-connectioninfo` 输出（SSID 不可得时为 `<unknown ssid>`）。 */
    fun wifiJson(ssid: String?, bssid: String?, rssi: Int, linkSpeedMbps: Int, frequencyMhz: Int?): String = json(
        "ssid" to (ssid ?: "<unknown ssid>"),
        "bssid" to (bssid ?: "<unknown bssid>"),
        "rssi" to rssi,
        "linksspeed" to linkSpeedMbps,
        "frequency" to frequencyMhz,
    )

    /** 已实现动词的帮助文本（`termux-api 兼容层` 错误提示与规格同源）。 */
    fun supportedList(): String = Verb.entries.joinToString(", ") { it.usage }
}
