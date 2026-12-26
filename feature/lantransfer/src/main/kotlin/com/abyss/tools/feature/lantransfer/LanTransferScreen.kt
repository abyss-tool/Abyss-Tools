package com.abyss.tools.feature.lantransfer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.feature.lantransfer.core.LsBytes
import com.abyss.tools.feature.lantransfer.core.LsDeviceType
import com.abyss.tools.feature.lantransfer.core.LsFingerprintFormat
import com.abyss.tools.feature.lantransfer.core.LsIpv4
import com.abyss.tools.feature.lantransfer.core.LsPeer
import com.abyss.tools.feature.lantransfer.core.LsPeerSource
import com.abyss.tools.feature.lantransfer.core.LsProtocol
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val FILE_PROVIDER_AUTHORITY = "com.abyss.tools.fileprovider"

private val receivedTimeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

/**
 * 局域网互传（N-LSND-001）—— LocalSend 协议 v2.2 兼容收发端的功能页。
 *
 * v2 流程化改版：收 / 发两侧语义拆分（旧版 10 张卡片混排一列）——
 *  - 接收请求与传输进度常驻置顶（任何页签下都不漏接）；
 *  - 顶部「方式」分段选择：接收（已收文件）/ 发送（选择文件 → 选择
 *    设备 → 发送 三步流程）；
 *  - 分享链接（浏览器拉取）独立分区，归发送侧。
 *
 * 引擎语义逐字保留：页面可见才启停服务（DisposableEffect 生命周期），
 * 只监听局域网地址；浏览器打开分享地址需要先忽略自签名证书警告。
 */
@Composable
fun LanTransferScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { LanTransferRepository.get(context) }
    val state by repository.state.collectAsState()
    val clipboard = LocalClipboardManager.current

    var picked by remember { mutableStateOf<List<LanPickedFile>>(emptyList()) }
    var target by remember { mutableStateOf<LsPeer?>(null) }
    var manualAddress by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }
    var showQr by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    // 方式分段：0 = 接收 / 1 = 发送（rememberSaveable 旋转不丢）
    var pane by rememberSaveable { mutableIntStateOf(0) }

    // 页面可见才起服务；退后台 / 离开页面即停（不使用前台服务）。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> repository.start()
                Lifecycle.Event.ON_STOP -> repository.stop()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            repository.stop()
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val (accepted, rejected) = repository.resolvePicked(uris)
        picked = (picked + accepted).distinctBy { it.uri }
        notice = rejected.joinToString("，").ifEmpty { if (accepted.isEmpty()) "没有可发送的文件" else null }
    }

    fun copy(label: String, text: String) {
        clipboard.setText(AnnotatedString(text))
        notice = "已复制$label"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LanTransferHeader(title = "局域网互传", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "status") {
                StatusCard(
                    state = state,
                    showQr = showQr,
                    onToggleQr = { showQr = !showQr },
                    onAliasChange = { repository.setAlias(it) },
                    onRetry = { if (state.server is LanServerStatus.Failed) repository.start() else repository.rescan() },
                    onCopy = ::copy,
                )
            }

            if (state.warnings.isNotEmpty()) {
                item(key = "warnings") { WarningsCard(warnings = state.warnings) }
            }

            // 接收请求与传输进度常驻置顶：任何页签下都可见，不因分段而漏接
            state.incoming?.let { request ->
                item(key = "incoming-${request.sessionId}") {
                    IncomingCard(
                        request = request,
                        onAccept = { ids -> repository.accept(request.sessionId, ids) },
                        onReject = { repository.reject(request.sessionId) },
                    )
                }
            }

            state.transfer?.let { transfer ->
                item(key = "transfer-${transfer.sessionId}") {
                    TransferCard(transfer = transfer)
                }
            }

            // ── 方式分段（v2：收 / 发两侧分级）──────────────────────
            item(key = "pane") {
                SectionHeader(title = "互传方式")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = pane == 0,
                        onClick = { pane = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) {
                        Text(
                            "接收（${state.received.size}）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    SegmentedButton(
                        selected = pane == 1,
                        onClick = { pane = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) {
                        Text(
                            "发送（${picked.size}）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (pane == 0) {
                // ══ 接收侧：已接收文件清单 ═════════════════════════════
                item(key = "received-header") {
                    SectionHeader(
                        title = "已接收文件",
                        trailing = {
                            Text(
                                text = "${state.received.size} 个",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
                if (state.received.isEmpty()) {
                    item(key = "received-empty") {
                        EmptyState(
                            title = "还没有收到文件",
                            message = "对方发送并经你确认后，文件会保存在这里",
                        )
                    }
                } else {
                    items(state.received, key = { it.absolutePath }) { file ->
                        ReceivedRow(
                            file = file,
                            onOpen = { notice = openReceived(context, file) },
                            onShare = { notice = shareReceived(context, file) },
                        )
                    }
                }
            } else {
                // ══ 发送侧：选择文件 → 选择设备 → 发送 三步流程 ══════════

                item(key = "send-files") {
                    SendFilesCard(
                        picked = picked,
                        busy = state.send.busy,
                        notice = notice,
                        onPick = { filePicker.launch(arrayOf("*/*")) },
                        onRemove = { file -> picked = picked - file },
                    )
                }

                item(key = "send-target") {
                    SendTargetsCard(
                        state = state,
                        target = target,
                        manualAddress = manualAddress,
                        manualError = manualError,
                        onRescan = { repository.rescan() },
                        onSelectPeer = { peer -> target = peer.takeIf { it.isUsable } },
                        onManualAddressChange = { manualAddress = it; manualError = null },
                        onManualUse = {
                            val parsed = parseManualAddress(manualAddress)
                            if (parsed == null) {
                                manualError = "地址须形如 192.168.1.8 或 192.168.1.8:53317"
                            } else {
                                target = parsed
                                manualError = null
                                notice = "已选为发送目标，首次连接请与对方核对指纹"
                            }
                        },
                    )
                }

                item(key = "send-execute") {
                    SendExecuteCard(
                        state = state,
                        picked = picked,
                        target = target,
                        running = state.server is LanServerStatus.Running,
                        onSend = { target?.let { repository.send(it, picked) } },
                        onCancelSend = { repository.cancelSend() },
                        onShare = { repository.share(picked); notice = null },
                        onStopSharing = { repository.stopSharing() },
                    )
                }
            }
        }
    }
}

// ── 页头（navhub DetailHeader 的模块内拷贝，netaudit 同款）────────────────

@Composable
private fun LanTransferHeader(title: String, onBack: () -> Unit) {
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
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回")
            }
        }
    }
}

// ── 本机状态 ────────────────────────────────────────────────────────────

@Composable
private fun StatusCard(
    state: LanTransferState,
    showQr: Boolean,
    onToggleQr: () -> Unit,
    onAliasChange: (String) -> Unit,
    onRetry: () -> Unit,
    onCopy: (label: String, text: String) -> Unit,
) {
    val (label, tone) = when (state.server) {
        LanServerStatus.Stopped -> "服务已停止" to ChipTone.NEUTRAL
        LanServerStatus.Starting -> "正在启动服务" to ChipTone.INFO
        is LanServerStatus.Running -> "服务运行中" to ChipTone.OK
        is LanServerStatus.Failed -> "启动失败" to ChipTone.ERROR
    }
    AbyssCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusChip(text = label, tone = tone)
            Spacer(Modifier.size(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRetry) {
                Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "重新扫描")
            }
        }
        Text(
            text = "仅局域网内可达，离开页面或切到后台即停止",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        (state.server as? LanServerStatus.Failed)?.let { failed ->
            Spacer(Modifier.size(8.dp))
            Text(
                text = failed.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = state.alias,
            onValueChange = onAliasChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("本机名称", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            singleLine = true,
        )
        val running = state.server as? LanServerStatus.Running
        if (running != null) {
            Spacer(Modifier.size(8.dp))
            InfoRow(
                label = "本机地址",
                value = running.url,
                trailing = {
                    IconButton(onClick = { onCopy("本机地址", running.url) }) {
                        Icon(imageVector = AbyssIcons.icon("copy"), contentDescription = "复制地址")
                    }
                },
            )
            InfoRow(
                label = "设备指纹",
                value = LsFingerprintFormat.group(state.fingerprint),
                trailing = {
                    IconButton(onClick = { onCopy("设备指纹", state.fingerprint) }) {
                        Icon(imageVector = AbyssIcons.icon("copy"), contentDescription = "复制指纹")
                    }
                },
            )
            TextButton(onClick = onToggleQr) {
                Text(if (showQr) "收起二维码" else "显示二维码")
            }
            if (showQr) {
                val matrix = remember(running.url) { encodeQr(running.url) }
                matrix.fold(
                    onSuccess = { QrCode(matrix = it) },
                    onFailure = { e ->
                        Text(
                            text = "二维码生成失败：${e.message ?: e.javaClass.simpleName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                )
            }
        }
    }
}

/** 二维码：模块间取色走主题（模块黑 = onSurface，底 = surface），最近邻放大不留缝。 */
@Composable
private fun QrCode(matrix: BitMatrix, modifier: Modifier = Modifier) {
    val moduleColor = MaterialTheme.colorScheme.onSurface
    val background = MaterialTheme.colorScheme.surface
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.medium),
    ) {
        drawRect(color = background)
        val modulePx = (size.width / matrix.width).toInt().coerceAtLeast(1)
        val totalPx = modulePx * matrix.width
        val offsetX = (size.width - totalPx) / 2f
        val offsetY = (size.height - totalPx) / 2f
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) {
                    drawRect(
                        color = moduleColor,
                        topLeft = androidx.compose.ui.geometry.Offset(offsetX + x * modulePx, offsetY + y * modulePx),
                        size = androidx.compose.ui.geometry.Size(modulePx.toFloat(), modulePx.toFloat()),
                    )
                }
            }
        }
    }
}

private fun encodeQr(content: String): Result<BitMatrix> = runCatching {
    val hints = mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 2,
        EncodeHintType.CHARACTER_SET to "UTF-8",
    )
    QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
}

@Composable
private fun WarningsCard(warnings: List<String>) {
    AbyssCard {
        warnings.forEach { warning ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = AbyssIcons.icon("warning"),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(6.dp))
        }
    }
}

// ── 接收 ────────────────────────────────────────────────────────────────

@Composable
private fun IncomingCard(
    request: LanIncomingView,
    onAccept: (Set<String>) -> Unit,
    onReject: () -> Unit,
) {
    var selected by remember(request.sessionId) { mutableStateOf(request.files.filter { it.acceptable }.map { it.dto.id }.toSet()) }
    AbyssCard {
        SectionHeader(title = "收到传输请求", trailing = { StatusChip(text = "等待确认", tone = ChipTone.WARN) })
        Text(
            text = request.sender.alias,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = buildString {
                append(request.sender.host)
                request.sender.deviceModel?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                append(" · ").append(deviceTypeLabel(request.sender.deviceType))
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "对方指纹 " + LsFingerprintFormat.short(request.sender.fingerprint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        request.files.forEach { entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = entry.dto.id in selected,
                    enabled = entry.acceptable,
                    onCheckedChange = { checked ->
                        selected = if (checked) selected + entry.dto.id else selected - entry.dto.id
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.dto.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (entry.acceptable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = LsBytes.format(entry.dto.size) + (entry.reason?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onAccept(selected) }, enabled = selected.isNotEmpty()) {
                Text(if (selected.size == 1) "接收 1 个文件" else "接收 ${selected.size} 个文件")
            }
            OutlinedButton(onClick = onReject) { Text("拒绝") }
        }
    }
}

@Composable
private fun TransferCard(transfer: LanTransferView) {
    AbyssCard {
        Text(
            text = "正在接收第 ${transfer.finishedFiles + 1} / ${transfer.totalFiles} 个文件",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (transfer.fileName.isNotEmpty()) {
            Text(
                text = transfer.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(8.dp))
        AbyssWavyProgress(
            modifier = Modifier.fillMaxWidth(),
            progress = if (transfer.totalBytes > 0) {
                { (transfer.receivedBytes.toFloat() / transfer.totalBytes).coerceIn(0f, 1f) }
            } else {
                null
            },
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = "${LsBytes.format(transfer.receivedBytes)} / ${LsBytes.format(transfer.totalBytes)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReceivedRow(file: File, onOpen: () -> Unit, onShare: () -> Unit) {
    HudListItem(
        headlineContent = {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = "${LsBytes.format(file.length())} · ${receivedTimeFormat.format(Date(file.lastModified()))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = {
            Icon(
                imageVector = AbyssIcons.icon("download"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        trailingContent = {
            Row {
                IconButton(onClick = onOpen) {
                    Icon(imageVector = AbyssIcons.icon("open"), contentDescription = "打开")
                }
                IconButton(onClick = onShare) {
                    Icon(imageVector = AbyssIcons.icon("send"), contentDescription = "分享")
                }
            }
        },
    )
}

// ── 发送侧三步（v2：旧 SendCard 单卡 11 段拆为 文件 → 设备 → 执行）─────

/** 第一步 · 选择文件：SAF 多选 + 已选清单（逐项移除）。 */
@Composable
private fun SendFilesCard(
    picked: List<LanPickedFile>,
    busy: Boolean,
    notice: String?,
    onPick: () -> Unit,
    onRemove: (LanPickedFile) -> Unit,
) {
    AbyssCard {
        SectionHeader(
            title = "第一步 · 选择文件",
            trailing = {
                Text(
                    text = "${picked.size} 个",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        OutlinedButton(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
            Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text(if (picked.isEmpty()) "选择文件" else "继续选择文件")
        }
        picked.forEach { file ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = LsBytes.format(file.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onRemove(file) }, enabled = !busy) {
                    Icon(imageVector = Icons.Rounded.Close, contentDescription = "移除 ${file.name}")
                }
            }
        }
        if (notice != null) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 第二步 · 选择设备：扫描三态 + 设备单选 + 手动地址兜底。 */
@Composable
private fun SendTargetsCard(
    state: LanTransferState,
    target: LsPeer?,
    manualAddress: String,
    manualError: String?,
    onRescan: () -> Unit,
    onSelectPeer: (LsPeer) -> Unit,
    onManualAddressChange: (String) -> Unit,
    onManualUse: () -> Unit,
) {
    AbyssCard {
        SectionHeader(
            title = "第二步 · 选择设备",
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                    }
                    IconButton(onClick = onRescan) {
                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "重新扫描")
                    }
                }
            },
        )
        when (val peers = state.peers) {
            UiState.Loading -> LoadingState(message = "正在扫描局域网…")
            is UiState.Error -> ErrorState(message = "查找设备失败：${peers.message}", onRetry = onRescan)
            is UiState.Data<List<LsPeer>> -> {
                if (peers.value.isEmpty()) {
                    EmptyState(
                        title = "没有发现设备",
                        message = "确认对方已打开 LocalSend 或本工具，或在下方手动输入地址",
                    )
                } else {
                    peers.value.forEach { peer ->
                        PeerRow(peer = peer, selected = target?.key == peer.key, onSelect = { onSelectPeer(peer) })
                    }
                }
            }
        }
        if (state.scanLimited) {
            Text(
                text = "当前网段较大，仅探测了邻近主机",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        ManualTargetCard(
            address = manualAddress,
            error = manualError,
            onAddressChange = onManualAddressChange,
            onUse = onManualUse,
        )
    }
}

/** 第三步 · 发送：目标摘要 + 发送按钮 + 发送进度 + 分享链接。 */
@Composable
private fun SendExecuteCard(
    state: LanTransferState,
    picked: List<LanPickedFile>,
    target: LsPeer?,
    running: Boolean,
    onSend: () -> Unit,
    onCancelSend: () -> Unit,
    onShare: () -> Unit,
    onStopSharing: () -> Unit,
) {
    AbyssCard {
        SectionHeader(title = "第三步 · 发送")
        if (target != null) {
            InfoRow(label = "发送目标", value = "${target.alias} · ${target.host}")
        } else {
            Text(
                text = "先在上方选择目标设备",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onSend,
                enabled = running && target?.isUsable == true && picked.isNotEmpty() && !state.send.busy,
            ) {
                Text(if (target == null) "未选设备" else "发送到 ${target.alias}")
            }
            if (state.send.busy) {
                TextButton(onClick = onCancelSend) { Text("取消发送") }
            }
        }
        when (val send = state.send) {
            LanSendView.Idle -> {}
            LanSendView.Preparing -> {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "正在等待对方确认…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is LanSendView.Uploading -> {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "正在发送 ${send.fileIndex + 1} / ${send.fileCount}：${send.fileName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AbyssWavyProgress(
                    modifier = Modifier.fillMaxWidth(),
                    progress = if (send.total > 0) {
                        { (send.sent.toFloat() / send.total).coerceIn(0f, 1f) }
                    } else {
                        null
                    },
                )
                Text(
                    text = "${LsBytes.format(send.sent)} / ${LsBytes.format(send.total)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is LanSendView.Done -> {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = if (send.skipped == 0) "已发送 ${send.sent} 个文件" else "已发送 ${send.sent} 个，${send.skipped} 个未被对方接收",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (send.skipped == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            is LanSendView.Failed -> {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = send.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        // 分享链接（浏览器拉取）独立分区：与设备直发并列的另一种出站方式
        Spacer(Modifier.size(10.dp))
        HorizontalDivider()
        Spacer(Modifier.size(10.dp))
        if (state.shared.isEmpty()) {
            OutlinedButton(onClick = onShare, enabled = running && picked.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Icon(imageVector = AbyssIcons.icon("lan"), contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("开启分享链接（浏览器拉取）")
            }
        } else {
            Button(onClick = onStopSharing, modifier = Modifier.fillMaxWidth()) {
                Icon(imageVector = AbyssIcons.icon("stop"), contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("停止分享（${state.shared.size} 个文件）")
            }
            Text(
                text = "浏览器打开本机地址即可下载这些文件，需忽略证书警告",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ── 发现 ────────────────────────────────────────────────────────────────

@Composable
private fun PeerRow(peer: LsPeer, selected: Boolean, onSelect: () -> Unit) {
    // 关闭加密的对端只展示不可选（宿主应用未开明文流量许可，连不上）。
    val selectable = peer.isUsable
    HudListItem(
        modifier = Modifier.clickable(enabled = selectable, onClick = onSelect),
        headlineContent = {
            Text(
                text = peer.alias,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = buildString {
                    append(peer.host).append(':').append(peer.port)
                    peer.deviceModel?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                    append(" · ").append(deviceTypeLabel(peer.deviceType))
                    if (peer.source == LsPeerSource.MANUAL) append(" · 手动输入")
                    if (!peer.tls) append(" · 未启用加密，无法连接")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Icon(
                imageVector = deviceTypeIcon(peer.deviceType),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        trailingContent = {
            RadioButton(selected = selected, onClick = onSelect, enabled = selectable)
        },
    )
}

@Composable
private fun ManualTargetCard(
    address: String,
    error: String?,
    onAddressChange: (String) -> Unit,
    onUse: () -> Unit,
) {
    OutlinedTextField(
        value = address,
        onValueChange = onAddressChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("手动输入对方地址", color = MaterialTheme.colorScheme.onSurfaceVariant) },
        placeholder = { Text("例如 192.168.1.8 或 192.168.1.8:53317") },
        isError = error != null,
        supportingText = error?.let { message ->
            { Text(message, color = MaterialTheme.colorScheme.error) }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        trailingIcon = {
            TextButton(onClick = onUse) { Text("使用") }
        },
    )
}

/** `host[:port]` → 发送目标（HTTPS；指纹未知 = 首次信任）。 */
internal fun parseManualAddress(raw: String): LsPeer? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val schemeStripped = text.removePrefix("https://").removePrefix("http://")
    if (schemeStripped.contains("://") || schemeStripped.contains('/')) return null
    val colon = schemeStripped.lastIndexOf(':')
    val host = if (colon >= 0) schemeStripped.substring(0, colon) else schemeStripped
    val port = if (colon >= 0) schemeStripped.substring(colon + 1).toIntOrNull() ?: return null else LsProtocol.DEFAULT_PORT
    if (LsIpv4.parse(host) == null || port !in 1..65535) return null
    return LsPeer(
        host = host,
        port = port,
        tls = true,
        alias = host,
        fingerprint = null,
        source = LsPeerSource.MANUAL,
    )
}

internal fun deviceTypeLabel(type: LsDeviceType): String = when (type) {
    LsDeviceType.MOBILE -> "手机"
    LsDeviceType.DESKTOP -> "电脑"
    LsDeviceType.WEB -> "网页"
    LsDeviceType.HEADLESS -> "命令行"
    LsDeviceType.SERVER -> "服务器"
}

internal fun deviceTypeIcon(type: LsDeviceType): ImageVector = when (type) {
    LsDeviceType.MOBILE -> AbyssIcons.icon("smartphone")
    LsDeviceType.DESKTOP -> AbyssIcons.icon("dns")
    LsDeviceType.WEB -> AbyssIcons.icon("explore")
    LsDeviceType.HEADLESS -> AbyssIcons.icon("terminal")
    LsDeviceType.SERVER -> AbyssIcons.icon("storage")
}

// ── 已接收文件的打开 / 分享（统一 FileProvider）──────────────────────────

private fun providerUri(context: Context, file: File): Uri? = runCatching {
    FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file)
}.getOrNull()

private fun mimeOf(file: File): String {
    val extension = file.name.substringAfterLast('.', "").lowercase(Locale.US)
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
}

/** 返回值：失败原因（null = 成功）。 */
private fun openReceived(context: Context, file: File): String? {
    val uri = providerUri(context, file) ?: return "无法生成本文件的访问链接"
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeOf(file))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        context.startActivity(intent)
        null
    } catch (e: ActivityNotFoundException) {
        "没有应用能打开此文件"
    }
}

private fun shareReceived(context: Context, file: File): String? {
    val uri = providerUri(context, file) ?: return "无法生成本文件的访问链接"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeOf(file)
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        context.startActivity(Intent.createChooser(intent, "分享文件"))
        null
    } catch (e: ActivityNotFoundException) {
        "没有应用能分享此文件"
    }
}
