package com.abyss.tools.agent

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import com.abyss.tools.core.shell.ShellGatewayHub
import com.abyss.tools.core.shell.agent.AgentToolExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 深渊工具的 AppFunctions 入口（Android MCP，ADR-026）：把本应用登记为 Android 智能系统的
 * 「原生工具提供者」，设备上的代理（Gemini 等持有 EXECUTE_APP_FUNCTIONS 的系统助手，或经
 * `adb shell cmd app_function execute-app-function` 的电脑代理）即可发现并调用深渊工具的能力。
 *
 * 只有四个函数：列工具、看说明、执行工具、查特权通道。每个工具映射到 `core:shell` 里已经
 * 审计过的命令（见 `docs/qa/命令真实性审计.md`），风险闸门在 [AgentToolExecutor] 里落地：
 * 只读工具直接执行；需要特权通道的工具在没有内置特权 / Shizuku 时如实拒绝并指路；
 * 任意命令、任意设置写入、卸载应用一律拒绝（须由用户在应用内确认）。
 *
 * 生成的具体服务类名：`com.abyss.tools.agent.AbyssAppFunctionService`（清单里登记的就是它）。
 */
@RequiresApi(Build.VERSION_CODES.BAKLAVA)
@AppFunctionServiceEntryPoint(
    serviceName = "AbyssAppFunctionService",
    appFunctionXmlFileName = "abyss_app_function_service",
)
abstract class BaseAbyssAppFunctionService : AppFunctionService() {

    /** 列出深渊工具可以被代理调用的全部工具：每行「工具 ID｜名称｜风险｜参数｜说明」。 */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listTools(): String = withContext(Dispatchers.IO) { executor().describe() }

    /**
     * 查看一个工具的详细说明与参数。
     *
     * @param toolId 工具 ID（listTools 输出每行的第一列，例如 battery.spoof）
     * @return 工具说明；未知工具返回「未知工具」
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun describeTool(toolId: String): String = withContext(Dispatchers.IO) {
        executor().describe(toolId) ?: "未知工具：$toolId"
    }

    /**
     * 执行一个工具并返回真实输出。
     *
     * @param toolId 工具 ID（见 listTools）
     * @param arguments 参数，JSON 对象字符串（键为参数名，值为字符串，例如 {"level":"80"}）；没有参数时传 null
     * @return 第一行是结论，之后是命令的真实输出；被拒绝或失败时第一行写明原因
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun executeTool(toolId: String, arguments: String?): String = withContext(Dispatchers.IO) {
        val result = executor().execute(toolId, arguments, channelReady = ShellGatewayHub.isReady())
        buildString {
            append(result.summary)
            if (result.output.isNotBlank()) {
                append('\n')
                append(result.output)
            }
        }
    }

    /** 查询深渊工具当前有没有可用的 shell 级特权通道（内置特权 / Shizuku），以及怎样获得。 */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getPrivilegeStatus(): String = withContext(Dispatchers.IO) {
        val result = executor().execute("privilege.status", null, channelReady = ShellGatewayHub.isReady())
        result.summary
    }

    private fun executor(): AgentToolExecutor = AgentToolExecutor(ShellGatewayHub.gateway())
}
