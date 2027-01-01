package com.abyss.tools.core.shell.agent

import com.abyss.tools.core.shell.BuiltinPrivilegeCommands
import com.abyss.tools.core.shell.BuiltinPrivilegeRunner
import com.abyss.tools.core.shell.ShellGateway
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * 代理工具执行器（ADR-026）：校验参数 → 编排命令 → 经 [ShellGateway] 顺序执行 → 如实汇总输出。
 *
 * 风险闸门在这里落地：[AgentRisk.CONFIRMATION_REQUIRED] 一律拒绝；[AgentRisk.PRIVILEGED] 在
 * [channelReady] 为 false 时拒绝并给出获得特权通道的指引；[AgentRisk.READ_ONLY] 直接执行。
 * 任何一步失败即停止（后续命令不再执行），失败原因与已执行的输出一并返回。
 */
class AgentToolExecutor(
    private val gateway: ShellGateway,
    private val privilegeChannelHint: String = DEFAULT_CHANNEL_HINT,
) {

    suspend fun execute(toolId: String, argumentsJson: String?, channelReady: Boolean): AgentToolResult {
        val tool = AgentToolCatalog.find(toolId) ?: return AgentToolResult.refused("未知工具：$toolId")
        if (tool.risk == AgentRisk.CONFIRMATION_REQUIRED) {
            return AgentToolResult.refused("「${tool.name}」需要用户在深渊工具内确认，代理不能直接执行：${tool.description}")
        }
        val args = parseArguments(argumentsJson)
            ?: return AgentToolResult.refused("arguments 须是 JSON 对象（键为参数名，值为字符串）")
        if (toolId == "privilege.status") {
            return privilegeStatus(channelReady)
        }
        if (tool.risk == AgentRisk.PRIVILEGED && !channelReady) {
            return AgentToolResult.refused("「${tool.name}」需要 shell 级特权通道，当前没有可用通道。$privilegeChannelHint")
        }
        return try {
            when (toolId) {
                "builtinPrivilege.grant" -> grantBuiltinPrivilege(args)
                else -> runCommands(AgentToolCatalog.commands(toolId, args))
            }
        } catch (invalid: IllegalArgumentException) {
            AgentToolResult.refused("参数不合法：${invalid.message}")
        }
    }

    /** 目录的文本清单（代理发现工具用）。 */
    fun describe(): String = AgentToolCatalog.tools.joinToString("\n") { tool ->
        val params = tool.params.joinToString(", ") { p -> "${p.name}${if (p.required) "" else "?"}" }
        "${tool.id}｜${tool.name}｜${tool.risk}｜${if (params.isEmpty()) "无参数" else params}｜${tool.description}"
    }

    fun describe(toolId: String): String? = AgentToolCatalog.find(toolId)?.let { tool ->
        val params = tool.params.joinToString("\n") { p -> "  - ${p.name}${if (p.required) "（必填）" else "（可选）"}：${p.description}" }
        "${tool.id}｜${tool.name}｜风险 ${tool.risk}\n${tool.description}\n参数：\n${params.ifEmpty { "  无" }}"
    }

    private suspend fun runCommands(commands: List<String>): AgentToolResult {
        if (commands.isEmpty()) return AgentToolResult(ok = true, summary = "无需执行命令", output = "")
        val outputs = mutableListOf<String>()
        commands.forEach { command ->
            // 理由：通道异常不是「命令失败」而是「没有执行」——单独归类并如实返回，不吞成成功
            val result = gateway.exec(command).getOrNull()
                ?: return AgentToolResult(ok = false, summary = "特权通道不可用：命令没有执行", output = outputs.joinToString("\n"))
            if (!result.isSuccess) {
                return AgentToolResult(
                    ok = false,
                    summary = "命令执行失败（退出码 ${result.exitCode}${if (result.timedOut) "，超时" else ""}）",
                    output = (outputs + result.stdout + result.stderr).joinToString("\n").trim(),
                )
            }
            val text = listOf(result.stdout, result.stderr).filter { it.isNotBlank() }.joinToString("\n")
            if (text.isNotBlank()) outputs += text
        }
        val combined = outputs.joinToString("\n").trim()
        return AgentToolResult(ok = true, summary = "执行完成（${commands.size} 条命令）", output = clip(combined))
    }

    private suspend fun grantBuiltinPrivilege(args: Map<String, String>): AgentToolResult {
        val name = args["privilege"]?.trim()?.uppercase()
            ?: return AgentToolResult.refused("参数不合法：缺少参数：privilege")
        val privilege = BuiltinPrivilegeCommands.Privilege.entries.firstOrNull { it.name == name }
        if (privilege == null) {
            val allowed = BuiltinPrivilegeCommands.Privilege.entries
                .filterNot { it == BuiltinPrivilegeCommands.Privilege.ACCESSIBILITY }
                .joinToString(" / ") { it.name }
            return AgentToolResult.refused("参数不合法：privilege 只能是 $allowed")
        }
        if (privilege == BuiltinPrivilegeCommands.Privilege.ACCESSIBILITY) {
            return AgentToolResult.refused("无障碍权限涉及具体服务组件，请在深渊工具的「归墟引擎 → 内置特权」里授予")
        }
        val outcome = BuiltinPrivilegeRunner(gateway).grant(privilege, HOST_PACKAGE)
        return when (outcome) {
            is BuiltinPrivilegeRunner.Outcome.Granted -> AgentToolResult(true, "已授予 ${privilege.label}（${outcome.how}）", "")
            is BuiltinPrivilegeRunner.Outcome.AlreadyGranted -> AgentToolResult(true, "${privilege.label} 此前已经授予", "")
            is BuiltinPrivilegeRunner.Outcome.Failed -> AgentToolResult(false, "${privilege.label} 没有授予成功：${outcome.reason}", "")
        }
    }

    private fun privilegeStatus(channelReady: Boolean): AgentToolResult = if (channelReady) {
        AgentToolResult(true, "特权通道可用：命令可以经内置特权或 Shizuku 执行", "")
    } else {
        AgentToolResult(false, "没有可用的特权通道。$privilegeChannelHint", "")
    }

    private fun parseArguments(raw: String?): Map<String, String>? {
        if (raw.isNullOrBlank()) return emptyMap()
        val element = runCatching { Json.parseToJsonElement(raw) }.getOrNull() // 理由：坏 JSON 按参数不合法处理，由调用方转人话
            as? JsonObject ?: return null
        return element.mapValues { (_, value) -> value.jsonPrimitive.contentOrNull ?: return null }
    }

    private fun clip(text: String): String =
        if (text.length <= AgentToolResult.OUTPUT_LIMIT) text else text.take(AgentToolResult.OUTPUT_LIMIT) + "\n…（输出过长，已截断）"

    companion object {
        /** 内置特权只为深渊工具自身授予（与界面上的「内置特权」卡同口径）。 */
        const val HOST_PACKAGE = "com.abyss.tools"

        const val DEFAULT_CHANNEL_HINT =
            "请在深渊工具的「归墟引擎」页启用内置特权（Root / 无线调试 / 电脑 ADB 启动），或启动 Shizuku 并授权本应用。"
    }
}
