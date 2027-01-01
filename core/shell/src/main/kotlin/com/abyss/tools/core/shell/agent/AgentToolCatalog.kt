package com.abyss.tools.core.shell.agent

import com.abyss.tools.core.shell.BatteryCommands
import com.abyss.tools.core.shell.BatteryStatus
import com.abyss.tools.core.shell.DemoModeCommands
import com.abyss.tools.core.shell.ShizukuCommands

/**
 * 代理工具目录（ADR-026）：每个工具都映射到既有命令工厂或已审计的只读命令。
 *
 * 这里只做「参数校验 → 命令」的纯函数编排，零 Android 依赖，可全 Mock 单测。
 * 需要在应用内由用户确认的工具只登记、不编排命令（执行器一律拒绝）。
 */
object AgentToolCatalog {

    /** 系统设置命名空间白名单。 */
    private val SETTINGS_NAMESPACES = setOf("system", "secure", "global")

    /** 设置键名：字母、数字、下划线。 */
    private val SETTINGS_KEY = Regex("^[A-Za-z0-9_]+$")

    /** 包名：与 [ShizukuCommands.requireSafeToken] 同口径之外再要求至少一个点。 */
    private val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    /** 待机桶的 CLI 写法（AOSP am set-standby-bucket）。 */
    private val STANDBY_BUCKETS = setOf("active", "working_set", "frequent", "rare", "restricted")

    val tools: List<AgentTool> = listOf(
        AgentTool(
            id = "device.info",
            name = "设备信息",
            description = "读取机型、厂商、系统版本与构建号（getprop，只读）。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "battery.status",
            name = "电池状态",
            description = "读取当前电量、电压、温度、充电状态（dumpsys battery，只读）。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "settings.get",
            name = "读取系统设置",
            description = "读取一条系统设置（settings get，只读）。namespace 取 system / secure / global。",
            params = listOf(
                AgentParam("namespace", "system / secure / global"),
                AgentParam("key", "设置键名（字母、数字、下划线）"),
            ),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "process.list",
            name = "进程列表",
            description = "列出当前进程（ps，只读；输出较长时返回开头一段）。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "storage.summary",
            name = "存储概况",
            description = "读取 /data 分区用量（df，只读）。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "app.list",
            name = "应用列表",
            description = "列出当前用户的已装应用包名（pm list packages，只读）。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "app.info",
            name = "应用信息",
            description = "读取某个应用的版本与安装信息（dumpsys package 的关键行，只读）。",
            params = listOf(AgentParam("pkg", "应用包名")),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "logcat.tail",
            name = "日志尾部",
            description = "读取最近 N 行系统日志（logcat -d，只读；N 最多 500）。",
            params = listOf(AgentParam("lines", "行数，1～500", required = false)),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "netpolicy.background",
            name = "后台流量限制状态",
            description = "读取「后台数据限制」是否开启（cmd netpolicy get restrict-background，只读）。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "statusbar.icons",
            name = "状态栏图标黑名单",
            description = "读取当前隐藏的状态栏图标（settings get secure icon_blacklist，只读）。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "privilege.status",
            name = "特权通道状态",
            description = "查询深渊工具当前有没有可用的 shell 级特权通道（内置特权 / Shizuku），以及怎么获得。",
            params = emptyList(),
            risk = AgentRisk.READ_ONLY,
        ),
        AgentTool(
            id = "battery.spoof",
            name = "电量伪装",
            description = "让系统显示指定的电量与充电状态（dumpsys battery set，重启或 reset 后恢复）。level 必填；status / ac / usb 可选。",
            params = listOf(
                AgentParam("level", "显示的电量，0～100"),
                AgentParam("status", "电池状态码，可选：2 充电中 / 3 放电中 / 4 未充电 / 5 已充满", required = false),
                AgentParam("ac", "是否显示为 AC 充电，可选 true / false", required = false),
                AgentParam("usb", "是否显示为 USB 充电，可选 true / false", required = false),
            ),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "battery.spoof.reset",
            name = "恢复真实电量",
            description = "撤销电量伪装，回到真实电池读数（dumpsys battery reset）。",
            params = emptyList(),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "app.standbyBucket",
            name = "应用待机桶",
            description = "设置某个应用的待机桶并读回（am set-standby-bucket；系统会按使用习惯自行迁移）。",
            params = listOf(
                AgentParam("pkg", "应用包名"),
                AgentParam("bucket", "active / working_set / frequent / rare / restricted"),
            ),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "builtinPrivilege.grant",
            name = "授予内置特权",
            description = "为深渊工具自身授予一项只需 shell 身份的系统权限（悬浮窗 / 安装未知应用 / 使用情况访问 / 通知访问），写入后读回确认。",
            params = listOf(AgentParam("privilege", "OVERLAY / INSTALL_UNKNOWN / USAGE_STATS / NOTIFICATION_ACCESS")),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "demoMode.enter",
            name = "进入演示模式",
            description = "进入系统状态栏演示模式（AOSP Demo Mode；仅类原生系统支持），之后可固定状态栏显示。",
            params = emptyList(),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "demoMode.battery",
            name = "演示模式：固定电量显示",
            description = "在演示模式下固定状态栏的电量与充电图标。",
            params = listOf(
                AgentParam("level", "显示的电量，0～100"),
                AgentParam("plugged", "是否显示充电图标，true / false"),
                AgentParam("powerSave", "是否显示省电图标，true / false"),
            ),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "demoMode.network",
            name = "演示模式：固定信号与 Wi-Fi",
            description = "在演示模式下固定状态栏的移动信号格数与 Wi-Fi 图标。",
            params = listOf(
                AgentParam("mobileLevel", "移动信号格数，0～4；-1 表示隐藏", required = false),
                AgentParam("wifiLevel", "Wi-Fi 信号格数，0～4；-1 表示隐藏", required = false),
            ),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "demoMode.exit",
            name = "退出演示模式",
            description = "退出演示模式，状态栏恢复真实状态。",
            params = emptyList(),
            risk = AgentRisk.PRIVILEGED,
        ),
        AgentTool(
            id = "shell.exec",
            name = "执行任意 shell 命令",
            description = "任意命令面。代理不得直接执行：请引导用户在深渊工具的内置终端里运行。",
            params = listOf(AgentParam("command", "命令")),
            risk = AgentRisk.CONFIRMATION_REQUIRED,
        ),
        AgentTool(
            id = "settings.put",
            name = "写入系统设置",
            description = "写入任意系统设置。代理不得直接执行：请在深渊工具的「设置编辑器」里由用户确认后写入。",
            params = listOf(
                AgentParam("namespace", "system / secure / global"),
                AgentParam("key", "设置键名"),
                AgentParam("value", "新值"),
            ),
            risk = AgentRisk.CONFIRMATION_REQUIRED,
        ),
        AgentTool(
            id = "app.uninstall",
            name = "卸载应用",
            description = "卸载或停用应用。代理不得直接执行：请在深渊工具的「预装应用清理」里由用户确认后操作。",
            params = listOf(AgentParam("pkg", "应用包名")),
            risk = AgentRisk.CONFIRMATION_REQUIRED,
        ),
    )

    fun find(toolId: String): AgentTool? = tools.firstOrNull { it.id == toolId }

    /**
     * 把参数编排成命令序列（纯函数）。参数不合法时抛 [IllegalArgumentException]（执行器转人话）。
     * [AgentRisk.CONFIRMATION_REQUIRED] 的工具没有命令面，调用即抛。
     */
    fun commands(toolId: String, args: Map<String, String>): List<String> {
        val tool = find(toolId) ?: throw IllegalArgumentException("未知工具：$toolId")
        require(tool.risk != AgentRisk.CONFIRMATION_REQUIRED) { "「${tool.name}」需要用户在深渊工具内确认，代理不能直接执行" }
        return when (toolId) {
            "device.info" -> listOf(
                "getprop ro.product.manufacturer",
                "getprop ro.product.model",
                "getprop ro.build.version.release",
                "getprop ro.build.version.sdk",
                "getprop ro.build.display.id",
            )
            "battery.status" -> listOf("dumpsys battery")
            "settings.get" -> listOf("settings get ${namespace(args)} ${settingsKey(args)}")
            "process.list" -> listOf("ps -A -o PID,PPID,UID,NAME,RSS,STATE")
            "storage.summary" -> listOf("df -h /data")
            "app.list" -> listOf("pm list packages --user 0")
            "app.info" -> listOf(
                "dumpsys package ${pkg(args)} | grep -E 'versionName|versionCode|firstInstallTime|lastUpdateTime|installerPackageName'",
            )
            "logcat.tail" -> listOf("logcat -d -v time -t ${lines(args)}")
            "netpolicy.background" -> listOf("cmd netpolicy get restrict-background")
            "statusbar.icons" -> listOf("settings get secure icon_blacklist")
            "privilege.status" -> emptyList()
            "battery.spoof" -> listOf(BatteryCommands.unplug()) + batterySpoofCommands(args)
            "battery.spoof.reset" -> listOf("dumpsys battery reset")
            "app.standbyBucket" -> listOf(
                "am set-standby-bucket ${pkg(args)} ${bucket(args)}",
                "am get-standby-bucket ${pkg(args)}",
            )
            "builtinPrivilege.grant" -> emptyList()
            "demoMode.enter" -> listOf(DemoModeCommands.enableGate(), DemoModeCommands.enter())
            "demoMode.battery" -> listOf(
                DemoModeCommands.battery(int(args, "level", 0..100), bool(args, "plugged"), bool(args, "powerSave")),
            )
            "demoMode.network" -> listOf(demoNetwork(args))
            "demoMode.exit" -> listOf(DemoModeCommands.exit())
            else -> throw IllegalArgumentException("工具「${tool.name}」没有可执行的命令面")
        }
    }

    private fun batterySpoofCommands(args: Map<String, String>): List<String> = buildList {
        add(BatteryCommands.setLevel(int(args, "level", 0..100)))
        args["status"]?.let { raw ->
            val code = raw.trim().toIntOrNull() ?: throw IllegalArgumentException("status 须是数字")
            val status = BatteryStatus.fromCode(code) ?: throw IllegalArgumentException("status 不是支持的电池状态码：$code")
            add(BatteryCommands.setStatus(status))
        }
        args["ac"]?.let { add(BatteryCommands.setAc(bool(args, "ac"))) }
        args["usb"]?.let { add(BatteryCommands.setUsb(bool(args, "usb"))) }
        add("dumpsys battery")
    }

    private fun demoNetwork(args: Map<String, String>): String {
        val mobile = args["mobileLevel"]?.let { int(args, "mobileLevel", -1..4) }
        val wifi = args["wifiLevel"]?.let { int(args, "wifiLevel", -1..4) }
        return when {
            mobile != null && wifi != null -> demoNetworkRaw(mobile, wifi)
            mobile != null -> "am broadcast -a ${DemoModeCommands.ACTION} -e command network -e mobile show -e level $mobile"
            wifi != null -> "am broadcast -a ${DemoModeCommands.ACTION} -e command network -e wifi show -e level $wifi"
            else -> throw IllegalArgumentException("mobileLevel 与 wifiLevel 至少填一个")
        }
    }

    private fun demoNetworkRaw(mobile: Int, wifi: Int): String = buildString {
        append("am broadcast -a ${DemoModeCommands.ACTION} -e command network")
        if (mobile >= 0) append(" -e mobile show -e level $mobile") else append(" -e mobile hide")
        if (wifi >= 0) append(" -e wifi show -e level $wifi") else append(" -e wifi hide")
    }

    private fun namespace(args: Map<String, String>): String {
        val value = required(args, "namespace")
        require(value in SETTINGS_NAMESPACES) { "namespace 只能是 system / secure / global" }
        return value
    }

    private fun settingsKey(args: Map<String, String>): String {
        val value = required(args, "key")
        require(SETTINGS_KEY.matches(value)) { "key 只能包含字母、数字、下划线" }
        return value
    }

    private fun pkg(args: Map<String, String>): String {
        val value = required(args, "pkg")
        require(PACKAGE_NAME.matches(value)) { "pkg 不是合法的包名" }
        return value
    }

    private fun bucket(args: Map<String, String>): String {
        val value = required(args, "bucket")
        val allowed = STANDBY_BUCKETS.joinToString(" / ")
        require(value in STANDBY_BUCKETS) { "bucket 只能是 $allowed" }
        return value
    }

    private fun lines(args: Map<String, String>): Int = args["lines"]?.let { int(args, "lines", 1..500) } ?: 100

    private fun bool(args: Map<String, String>, name: String): Boolean = when (required(args, name).trim().lowercase()) {
        "true", "1" -> true
        "false", "0" -> false
        else -> throw IllegalArgumentException("$name 只能是 true / false")
    }

    private fun int(args: Map<String, String>, name: String, range: IntRange): Int {
        val raw = required(args, name).trim()
        val value = raw.toIntOrNull() ?: throw IllegalArgumentException("$name 须是整数：$raw")
        require(value in range) { "$name 须在 ${range.first}～${range.last} 之间：$value" }
        return value
    }

    private fun required(args: Map<String, String>, name: String): String =
        args[name]?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("缺少参数：$name")
}
