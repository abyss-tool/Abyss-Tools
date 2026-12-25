package com.abyss.tools.feature.mcplab

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 工具白名单（N-MCP-001 FR-002，硬编码表 —— 版本受控，新增能力 = 改表走 PR）。
 *
 * 纪律：只有 L0（本地读数）与 L1（shell 只读命令**枚举值**）—— L2+ 一律
 * 不进表；`verdict` 是每个工具的入参裁决（越权 args → 人话拒绝）。
 * **`tools/call` 不接受任何自由文本命令** —— `shell.exec.readonly` 的
 * `command` 参数只认 [ShellCommands] 枚举名字符串，匹配后按预注册的命令
 * 模板执行（无拼接面）。
 */
object ToolWhitelist {

    /** L1 白名单命令枚举：名字 → 实际命令模板（不可注入——整串固定）。 */
    enum class ShellCommands(val template: String, val label: String) {
        PS("ps -A -o PID,PPID,UID,NAME,RSS,STATE", "进程列表"),
        DF("df -P", "卷占用"),
        MEMINFO("cat /proc/meminfo", "内存总览"),
        BATTERY("dumpsys battery", "电池读数"),
    }

    data class Tool(
        val name: String,
        val description: String,
        val riskLevel: String,
    )

    /** 白名单全表（L0 平台读数 + L1 shell 只读枚举）。 */
    val tools: List<Tool> = listOf(
        Tool("battery.read", "读取电池状态读数（电量 / 充电状态 / 温度）", "L0"),
        Tool("storage.usage", "读取共享存储与内部数据卷占用", "L0"),
        Tool("device.info", "读取设备型号 / 系统版本 / 屏幕密度", "L0"),
        Tool("network.linkinfo", "读取当前网络链路类型与是否计量", "L0"),
        Tool("shell.exec.readonly", "执行白名单只读命令（command ∈ ps/df/meminfo/battery）", "L1"),
    )

    /**
     * 入参裁决：返回 null = 放行；非 null = 人话拒绝理由。
     * L1 的 command 参数必须是枚举名（大小写敏感），其余参数一律拒绝。
     */
    fun verdict(tool: Tool, args: JsonObject): String? = when (tool.name) {
        "shell.exec.readonly" -> {
            val command = (args["command"] as? JsonPrimitive)?.content
                ?: return "shell.exec.readonly 需要 command 参数（白名单枚举名）"
            val known = ShellCommands.entries.any { it.name.equals(command, ignoreCase = true) }
            if (!known) {
                "command 只接受白名单枚举：${ShellCommands.entries.joinToString("/") { it.name.lowercase() }}"
            } else {
                // 只允许 command 一个参数 —— 其余（哪怕未知键）不进执行面
                val extra = args.keys.filter { !it.equals("command", ignoreCase = true) }
                if (extra.isNotEmpty()) "不接受多余参数：${extra.joinToString(",")}" else null
            }
        }
        else -> if (args.isEmpty()) null else "${tool.name} 不接受参数"
    }

    /** 白名单与「L2+」语义断言：表内永远没有 L2 以上风险级（单测钉死）。 */
    fun highestRiskLevel(): String = tools.maxOfOrNull { it.riskLevel } ?: "L0"
}
