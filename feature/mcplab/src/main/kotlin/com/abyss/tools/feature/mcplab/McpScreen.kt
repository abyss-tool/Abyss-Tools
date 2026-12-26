package com.abyss.tools.feature.mcplab

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ShellGateway
import java.net.NetworkInterface

/**
 * MCP 设备能力服务页（N-MCP-001 · 默认关闭）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 该功能把本机**只读**读数（电池 / 存储 / 设备 / 网络 / 白名单只读命令）
 *    经 MCP 暴露给局域网 AI 客户端 —— 写能力一律不进白名单；
 *  - 配对码六位（每次开启重新生成）；连错 10 次自动关停；会话 token 5 分钟
 *    （活跃续期）；调用限速 10 次/分钟；全程审计进诊断中心；
 *  - **页面可见才运行，离开即停**；无 wlan / 热点地址如实不开服务。
 */
@Composable
fun McpScreen(
    gateway: ShellGateway,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var pairCode by remember { mutableStateOf<String?>(null) }
    var serverUrl by remember { mutableStateOf<String?>(null) }
    var logs by remember { mutableStateOf(listOf<String>()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var openFirstConfirm by remember { mutableStateOf(false) }
    var openSecondConfirm by remember { mutableStateOf(false) }

    val holder = remember { ServerHolder() }

    fun start() {
        val address = wlanAddress()
        if (address == null) {
            notice = "未读到 Wi-Fi / 热点本机地址，服务未开启（不冒充可用）"
            return
        }
        val code = McpKernel.newPairCode()
        val server = try {
            McpServer(
                address = address,
                session = holder.session,
                pairCode = code,
                tools = holder.tools(context, gateway),
                log = { line -> logs = (logs + line).takeLast(200) },
            )
        } catch (error: Exception) {
            notice = "服务启动失败：${error.message}"
            return
        }
        holder.attach(server)
        pairCode = code
        serverUrl = "http://${address.hostAddress}:${server.port}/mcp"
        running = true
        DiagnosticsLog.info(
            DiagnosticsLog.Kind.MCP,
            subject = "mcp",
            message = "服务开启：${address.hostAddress}:${server.port}（配对码已生成）",
        )
    }

    fun stop() {
        holder.detach()
        running = false
        pairCode = null
        serverUrl = null
        logs = emptyList()
        DiagnosticsLog.info(DiagnosticsLog.Kind.MCP, subject = "mcp", message = "服务关闭（页面离开或手动停止）")
    }

    // 页面离开即停 + 一键全撤语义（会话与配对码随停服作废）
    DisposableEffect(Unit) {
        onDispose { stop() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        McpHeader(onBack)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .padding(14.dp),
        ) {
            // 卡头：免责声明 + 运行状态圆点（TalkBack 朗读 运行中 / 未开启）
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    // keep-text: 免责声明（外联能力常驻说明）
                    Text(
                        text = "本功能把本机只读读数暴露给局域网 AI 客户端，写能力一律不进白名单",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "白名单工具：" + ToolWhitelist.tools.joinToString("、") { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(10.dp))
                StatusChip(
                    text = if (running) "运行中" else "未开启",
                    tone = if (running) ChipTone.OK else ChipTone.NEUTRAL,
                )
            }
            Spacer(Modifier.size(10.dp))
            // 条件分区：连错关停提示（原卡外碎片状态收进卡内）
            if (holder.session.isShutDown) {
                Text(
                    text = "服务因配对码连续错误已关停，请重新开启",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(10.dp))
            }
            if (!running) {
                // 条件分区：开启失败提示（仅未开启态显示）
                notice?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.size(10.dp))
                }
                OutlinedButton(onClick = { openFirstConfirm = true }) { Text("开启服务（默认关闭）") }
            } else {
                InfoRow(label = "端点", value = serverUrl ?: "")
                InfoRow(
                    label = "配对码",
                    value = pairCode ?: "",
                )
                // keep-text: 授权引导（配对流程与限额一句话）
                Text(
                    text = "AI 客户端先 POST initialize 携带 pairCode 换会话 token，"
                        + "之后 Authorization: Bearer 调用；会话 5 分钟（活跃续期），"
                        + "限速 10 次/分钟，连错 10 次自动关停",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { stop() }) { Text("停止并全撤会话") }
                }
            }
        }
        SectionHeader(
            title = "会话审计",
            modifier = Modifier.padding(horizontal = 20.dp),
            trailing = {
                Text(
                    text = "${logs.size} 条 · 仅会话内存",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        if (logs.isEmpty()) {
            Box(Modifier.fillMaxSize()) {
                EmptyState(
                    title = if (running) "暂无调用" else "服务未开启",
                    message = "开启后，每次调用都会在这里留痕并进诊断中心",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(logs.asReversed()) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (openFirstConfirm) {
        AlertDialog(
            onDismissRequest = { openFirstConfirm = false },
            title = { Text("开启 MCP 服务", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "局域网内任何设备拿到端点与配对码后，都能读取白名单只读读数",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    openFirstConfirm = false
                    openSecondConfirm = true
                }) { Text("继续") }
            },
            dismissButton = { TextButton(onClick = { openFirstConfirm = false }) { Text("取消") } },
        )
    }
    if (openSecondConfirm) {
        AlertDialog(
            onDismissRequest = { openSecondConfirm = false },
            title = { Text("再次确认", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                // keep-text: 高危确认（开启外联服务二段确认的边界声明）
                Text(
                    text = "只读白名单 · 配对码鉴权 · 限速 · 全程审计；页面离开即停",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    openSecondConfirm = false
                    start()
                }) { Text("确认开启") }
            },
            dismissButton = { TextButton(onClick = { openSecondConfirm = false }) { Text("取消") } },
        )
    }
}

/** 服务持有（remember 容器：会话 + 工具 + 服务实例的生命周期归页面）。 */
private class ServerHolder {
    val session = McpKernel.newSession()
    private var server: McpServer? = null
    private var tools: McpTools? = null

    fun tools(context: Context, gateway: ShellGateway): McpTools =
        tools ?: AndroidMcpTools(context.applicationContext, gateway).also { tools = it }

    fun attach(instance: McpServer) {
        server = instance
    }

    fun detach() {
        server?.stop()
        server = null
    }
}

@Composable
private fun McpHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
        }
        Text(
            text = "MCP 能力服务",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回") }
        }
    }
}

private fun wlanAddress(): java.net.InetAddress? = runCatching {
    val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
    while (interfaces.hasMoreElements()) {
        val iface = interfaces.nextElement()
        if (!iface.isUp || !iface.name.startsWith("wlan")) continue
        val addresses = iface.inetAddresses
        while (addresses.hasMoreElements()) {
            val address = addresses.nextElement()
            if (address is java.net.Inet4Address && !address.isLoopbackAddress) return address
        }
    }
    null
}.getOrNull()
