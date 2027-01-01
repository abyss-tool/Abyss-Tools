package com.abyss.tools.feature.mcplab

import android.content.Context
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.abyss.tools.core.shell.ShellGateway
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 工具执行面（N-MCP-001 FR-002）：[McpTools] 抽象 —— 内核只认接口，单测注入
 * 伪造实现；Android 实现 [AndroidMcpTools] 接平台读数（L0）与 ShellGateway
 * 只读命令枚举（L1）。**不进任何写通道** —— 全部只读。
 */
interface McpTools {
    /** 执行一个白名单工具 → 文本结果（抛错 = -32603 内部错误）。 */
    suspend fun call(tool: ToolWhitelist.Tool, args: JsonObject): String
}

/** Android 平台读数实现（L0 本地零权限 + L1 经 ShellGateway）。 */
class AndroidMcpTools(
    private val context: Context,
    private val gateway: ShellGateway,
) : McpTools {

    override suspend fun call(tool: ToolWhitelist.Tool, args: JsonObject): String = when (tool.name) {
        "battery.read" -> batteryRead()
        "storage.usage" -> storageUsage()
        "device.info" -> deviceInfo()
        "network.linkinfo" -> networkLinkInfo()
        "shell.exec.readonly" -> shellExecReadonly(args)
        else -> throw IllegalArgumentException("未知工具：${tool.name}")
    }

    private fun batteryRead(): String {
        val intent = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            ?: return "电池读数未读到（系统未回复 BATTERY_CHANGED）"
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "充电中"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "放电"
            BatteryManager.BATTERY_STATUS_FULL -> "已满"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "未充电"
            else -> "未知($status)"
        }
        return buildString {
            append("电量: ").append(if (percent >= 0) "$percent%" else "未读到").append('\n')
            append("状态: ").append(statusText).append('\n')
            append("温度: ").append(if (temp != Int.MIN_VALUE) "${temp / 10f} ℃" else "未读到")
        }
    }

    private fun storageUsage(): String {
        fun stat(path: java.io.File?): String = path?.let {
            runCatching {
                val fs = StatFs(it.absolutePath)
                val total = fs.totalBytes
                val avail = fs.availableBytes
                "${it.absolutePath}: 共 ${total / 1024 / 1024} MiB · 可用 ${avail / 1024 / 1024} MiB"
            }.getOrElse { error -> "${it.absolutePath}: 读不到（${error.message}）" }
        } ?: "（目录不可用）"
        return listOf(
            stat(Environment.getExternalStorageDirectory()),
            stat(context.filesDir),
        ).joinToString("\n")
    }

    private fun deviceInfo(): String = buildString {
        appendLine("型号: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(",")}")
        append("密度: ${context.resources.displayMetrics.densityDpi}dpi")
    }

    private fun networkLinkInfo(): String {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetworkInfo
        return if (network == null || !network.isConnected) {
            "当前无活动网络"
        } else {
            "类型: ${network.typeName}\n计量: ${manager.isActiveNetworkMetered}"
        }
    }

    private suspend fun shellExecReadonly(args: JsonObject): String {
        val wanted = (args["command"] as? JsonPrimitive)?.content
            ?: throw IllegalArgumentException("缺少 command 参数")
        val entry = ToolWhitelist.ShellCommands.entries.firstOrNull {
            it.name.equals(wanted, ignoreCase = true)
        } ?: throw IllegalArgumentException("command 不在白名单")
        val result = gateway.exec(entry.template).getOrNull()
            ?: throw IllegalStateException("shell 通道不可用（Shizuku 未授权或未运行）")
        if (!result.isSuccess) {
            throw IllegalStateException("命令未成功：${result.stderr.take(120).ifBlank { "exit ${result.exitCode}" }}")
        }
        return result.stdout.ifBlank { "(无输出)" }
    }
}
