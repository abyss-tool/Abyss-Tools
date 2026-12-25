package com.abyss.tools.feature.setedit

import com.abyss.tools.core.shell.ShizukuCommands

/**
 * SetEdit 指令编排与解析内核（N-SETE-001，纯 Kotlin 零 Android 依赖 —— 可单测）。
 *
 * 口径（诚实边界，与规格 `N-SETE-001` §4 同源）：
 *  - 三命名空间（system / global / secure）的**结构化**键值编辑，键名过
 *    `requireSafeToken` 白名单（注入面收敛），值一律 shellQuote；
 *  - 写入走 VerifiedAction：`settings put` → `settings get` 读回断言 → 不符
 *    自动回滚（回滚含 null → delete 语义）；「系统未接受，已回滚」如实上屏；
 *  - 类型推断（null / int / float / string）只服务**输入校验**，不猜测语义；
 *    int 键的新值必须是整数、float 键必须是数字 —— 不符拒绝提交；
 *  - 危险键红名单只**追加确认**（不拦截 —— 用户对自己设备的最终决定权），
 *    哨兵键路由到对应功能页而非就地编辑。
 */
object SetEditCommands {

    /** 命名空间。 */
    enum class Namespace(val arg: String, val label: String) {
        SYSTEM("system", "system"),
        GLOBAL("global", "global"),
        SECURE("secure", "secure"),
    }

    /** 值类型推断（null / 整数 / 浮点 / 字符串；推断不出如实归字符串）。 */
    enum class ValueType(val label: String) {
        NULL("null"), INT("整数"), FLOAT("浮点"), STRING("字符串"),
    }

    /** 一行键值。 */
    data class SettingsKey(
        val namespace: Namespace,
        val key: String,
        val value: String?,
    ) {
        val type: ValueType get() = inferType(value)
    }

    // ── 命令面 ──────────────────────────────────────────────────────

    fun list(namespace: Namespace): String = "settings list ${namespace.arg}"

    fun get(namespace: Namespace, key: String): String =
        "settings get ${namespace.arg} " + ShizukuCommands.requireSafeToken(key, "键名")

    fun put(namespace: Namespace, key: String, value: String): String =
        "settings put ${namespace.arg} " + ShizukuCommands.requireSafeToken(key, "键名") + " " +
            ShizukuCommands.shellQuote(value)

    fun delete(namespace: Namespace, key: String): String =
        "settings delete ${namespace.arg} " + ShizukuCommands.requireSafeToken(key, "键名")

    // ── 解析与推断 ──────────────────────────────────────────────────

    /** `settings list` 输出 → 键值表（首个 `=` 后全部归值；坏行跳过计数）。 */
    fun parseList(output: String, namespace: Namespace): Pair<List<SettingsKey>, Int> {
        val rows = ArrayList<SettingsKey>()
        var skipped = 0
        output.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            if (line.isBlank()) return@forEach
            val sep = line.indexOf('=')
            val key: String
            val value: String?
            if (sep < 0) {
                key = line.trim()
                value = null
            } else {
                key = line.substring(0, sep)
                value = line.substring(sep + 1)
            }
            if (key.isBlank() || key.contains(' ')) {
                skipped++
                return@forEach
            }
            rows += SettingsKey(namespace = namespace, key = key, value = normalize(value))
        }
        rows.sortBy { it.key }
        return rows to skipped
    }

    /** `settings get` stdout → 值（"null" 字面量归 null）。 */
    fun parseGet(output: String): String? = normalize(output.trim())

    private fun normalize(raw: String?): String? =
        if (raw == null || raw == "null") null else raw

    fun inferType(raw: String?): ValueType {
        val value = normalize(raw)
        return when {
            value == null -> ValueType.NULL
            INT.matches(value) -> ValueType.INT
            FLOAT.matches(value) -> ValueType.FLOAT
            else -> ValueType.STRING
        }
    }

    private val INT = Regex("-?\\d+")
    private val FLOAT = Regex("-?\\d+\\.\\d+(e-?\\d+)?", RegexOption.IGNORE_CASE)

    /**
     * 新值校验：int 键只接受整数，float 键接受数字（整数形态按可转浮点放行）；
     * 其余（字符串 / null 当前值）自由输入。
     */
    fun validateNewValue(current: SettingsKey, newValue: String): String? {
        val trimmed = newValue.trim()
        if (trimmed.isEmpty()) return "新值为空（删除请用删除动作）"
        return when (current.type) {
            ValueType.INT -> if (!INT.matches(trimmed)) "当前值是整数，新值必须是整数" else null
            ValueType.FLOAT -> if (!FLOAT.matches(trimmed) && !INT.matches(trimmed)) "当前值是数字，新值必须是数字" else null
            else -> null
        }
    }

    // ── 红名单与哨兵键 ──────────────────────────────────────────────

    /** 危险键红名单：编辑需追加确认（不拦截，最终决定权在用户）。 */
    val dangerousKeys: Map<String, String> = mapOf(
        "adb_enabled" to "关闭后 USB 调试断开，可能断开 Shizuku（无线调试）链路",
        "usb_debugging" to "关闭后 USB 调试断开，可能断开 Shizuku（无线调试）链路",
        "install_non_market_apps" to "影响未知来源安装通道",
        "device_provisioned" to "设备开通状态位，误改可能触发开箱向导",
        "user_setup_complete" to "引导完成标记，误改可能触发开箱向导",
    )

    /** 哨兵键 → 归口功能工具 id（路由跳转，不就地编辑）。 */
    val sentinelKeys: Map<String, String> = mapOf(
        // mock_location 由「位置伪装」功能管辖（含自己的生效态断言与回滚）
        "mock_location" to "location-disguise",
    )

    /** 常用键说明速查（高频静态表；未收录的键显示通用说明，不猜语义）。 */
    val keyHints: Map<String, String> = mapOf(
        "window_animation_scale" to "窗口动画倍率（0 关闭动画）",
        "transition_animation_scale" to "过渡动画倍率",
        "animator_duration_scale" to "动画时长倍率",
        "screen_brightness" to "屏幕亮度（secure 里常为已迁移位）",
        "screen_brightness_mode" to "亮度模式（0 手动 / 1 自动）",
        "screen_off_timeout" to "息屏超时（毫秒）",
        "airplane_mode_on" to "飞行模式位",
        "bluetooth_on" to "蓝牙开关位",
        "wifi_sleep_policy" to "Wi-Fi 睡眠策略",
        "data_roaming" to "数据漫游开关",
        "mode_ringer" to "铃声模式",
        "volume_music" to "媒体音量",
        "volume_ring" to "铃声音量",
        "font_scale" to "字体缩放倍率",
        "stay_on_while_plugged_in" to "插电常亮",
        "accelerometer_rotation" to "自动旋转",
        "pointer_speed" to "指针速度",
        "show_touches" to "显示触摸轨迹（开发者选项）",
        "pointer_location" to "指针位置（开发者选项）",
        "debug_app" to "调试应用（开发者选项）",
        "adb_enabled" to "USB 调试开关位",
        "development_settings_enabled" to "开发者选项可见位",
        "tether_supported" to "热点支持能力位（只读语义）",
        "wifi_scan_always_enabled" to "后台 Wi-Fi 扫描节流（网络优化同源键）",
        "netpolicy_" to "网络策略（由网络优化页管辖）",
        "location_mode" to "定位模式位",
        "lock_screen_lock_after_timeout" to "锁屏延后秒数",
        "long_press_timeout" to "长按超时（毫秒，无障碍相关）",
        "multi_press_timeout" to "多击超时（毫秒，无障碍相关）",
        "default_input_method" to "默认输入法组件名",
        "enabled_input_methods" to "已启用输入法列表",
        "install_non_market_apps" to "未知来源安装位",
        "device_name" to "设备名（蓝牙广播）",
        "time_12_24" to "时间制式（12 / 24）",
        "end_button_behavior" to "电源键行为",
        "haptic_feedback_enabled" to "触感反馈",
        "notification_light_pulse" to "呼吸灯闪烁",
        "dtmf_tone_when_dialing" to "拨号按键音",
        "sound_effects_enabled" to "触音效",
    )
}
