package com.abyss.tools.core.anur

/**
 * 触发器预设库（`N-ANG-001`）—— 把常见的「系统事件」映射到 anur 冻结文法里
 * 已有的 `broadcast:ACTION` 触发器字符串。
 *
 * 为什么是预设表而不是扩文法：[AnurTrigger] 的四种形态是 FROZEN 契约
 * （规范与宿主排期都依赖它），而 `broadcast:` 本就接受任意合法 action ——
 * Wi-Fi / 蓝牙 / 亮灭屏 / 解锁 / 电量 / 电源 / 飞行模式 / 时区 / 耳机等系统
 * 事件都是系统广播，直接用现有文法即可表达。本表是**作者速查与接线台复制
 * 来源**：每条 [trigger] 都必须被 [AnurTriggerParser] 解析成
 * [AnurTrigger.Broadcast]（对象初始化即校验，坏条目直接抛，fail-closed）。
 *
 * 诚实边界：[note] 写明各广播的实际限制（如后台投递受限 / 需要应用主动
 * 触发扫描）；带 data scheme 的广播（ PACKAGE_ADDED / MEDIA_MOUNTED）宿主
 * 接线不支持，不收录。
 */
object AnurTriggerPresets {

    data class Preset(
        val id: String,
        val label: String,
        val trigger: String,
        val note: String,
    )

    val all: List<Preset> = listOf(
        Preset("wifi_state", "Wi-Fi 状态变化", "broadcast:android.net.wifi.STATE_CHANGE", "Wi-Fi 开关与连接状态变化"),
        Preset("wifi_scan", "Wi-Fi 扫描结果", "broadcast:android.net.wifi.SCAN_RESULTS", "需有应用发起扫描才会广播"),
        Preset("connectivity", "网络连接变化", "broadcast:android.net.conn.CONNECTIVITY_CHANGE", "宿主动态注册可收，后台投递受系统限制"),
        Preset("screen_on", "亮屏", "broadcast:android.intent.action.SCREEN_ON", "只能动态注册，宿主正好是动态接线"),
        Preset("screen_off", "灭屏", "broadcast:android.intent.action.SCREEN_OFF", "只能动态注册，宿主正好是动态接线"),
        Preset("user_present", "用户解锁", "broadcast:android.intent.action.USER_PRESENT", "解锁后广播"),
        Preset("battery_low", "电量不足", "broadcast:android.intent.action.BATTERY_LOW", "系统判定电量低时广播"),
        Preset("battery_okay", "电量恢复", "broadcast:android.intent.action.BATTERY_OKAY", "电量脱离低电量后广播"),
        Preset("power_connected", "接通电源", "broadcast:android.intent.action.ACTION_POWER_CONNECTED", "插入充电器时广播"),
        Preset("power_disconnected", "断开电源", "broadcast:android.intent.action.ACTION_POWER_DISCONNECTED", "拔掉充电器时广播"),
        Preset("airplane_mode", "飞行模式切换", "broadcast:android.intent.action.AIRPLANE_MODE", "切换飞行模式时广播"),
        Preset("time_tick", "分钟节拍", "broadcast:android.intent.action.TIME_TICK", "系统每分钟广播一次"),
        Preset("date_changed", "日期变化", "broadcast:android.intent.action.DATE_CHANGED", "跨天时广播"),
        Preset("timezone_changed", "时区变化", "broadcast:android.intent.action.TIMEZONE_CHANGED", "系统时区改变时广播"),
        Preset("locale_changed", "语言区域变化", "broadcast:android.intent.action.LOCALE_CHANGED", "系统语言改变时广播"),
        Preset("bluetooth_state", "蓝牙开关变化", "broadcast:android.bluetooth.adapter.action.STATE_CHANGED", "蓝牙开启或关闭时广播"),
        Preset("bluetooth_acl", "蓝牙设备连接", "broadcast:android.bluetooth.device.action.ACL_CONNECTED", "蓝牙设备建立连接时广播"),
        Preset("headset_plug", "耳机插拔", "broadcast:android.intent.action.HEADSET_PLUG", "有线耳机插入或拔出时广播"),
        Preset("shutdown", "系统关机", "broadcast:android.intent.action.ACTION_SHUTDOWN", "系统开始关机时广播"),
    )

    init {
        // fail-closed：预设表是冻结文法的消费者，任何一条解析不成 Broadcast 都是契约错误。
        all.forEach { preset ->
            check(AnurTriggerParser.parse(preset.trigger) is AnurTrigger.Broadcast) {
                "触发器预设不符合冻结文法：${preset.id} → ${preset.trigger}"
            }
        }
    }

    fun byId(id: String): Preset? = all.firstOrNull { it.id == id }
}
