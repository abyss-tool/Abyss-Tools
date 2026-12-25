package com.abyss.tools.feature.weblab

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.NetworkInterface
import kotlinx.coroutines.launch

/**
 * HTTP 文件服务器页（N-HFS-001）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - **页面可见才运行**：离开页面 / 熄屏（组合销毁）即停服务，无后台常驻
 *    （N-LSND-001 同款生命周期纪律）；
 *  - 一切请求必须带会话 token（页面生成一次随机 128bit），缺失 / 不符 → 403
 *    且不回目录结构；
 *  - 上传默认关（开启需二段确认），≤512 MiB 落共享根 `uploads/`；
 *  - 无 Wi-Fi / 热点地址 → 明示错误不开服务（不冒充可用）；
 *  - 请求日志仅会话内存，页面离开即清。
 */
@Composable
fun HttpShareScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var shareRoot by remember { mutableStateOf<String?>(null) } // SAF 授权树 uri
    var running by remember { mutableStateOf(false) }
    var sessionUrl by remember { mutableStateOf<String?>(null) }
    var uploadEnabled by remember { mutableStateOf(false) }
    var uploadFirstConfirm by remember { mutableStateOf(false) }
    var uploadSecondConfirm by remember { mutableStateOf(false) }
    var logs by remember { mutableStateOf(listOf<String>()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var serverRef by remember { mutableStateOf<HttpShareKernel.Server?>(null) }

    val treePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            shareRoot = uri.toString()
        }
    }

    fun start() {
        if (running) return
        val rootUri = shareRoot ?: run {
            notice = "先选择共享目录"
            return
        }
        val ip = localWifiAddress(context)
        if (ip == null) {
            notice = "未读到 Wi-Fi / 热点本机地址，服务未开启（不冒充可用）"
            return
        }
        val token = HttpShareKernel.newToken()
        val root = SafShareRoot(context, Uri.parse(rootUri))
        val server = try {
            HttpShareKernel.Server(
                port = 0, // 随机高位端口由内核分配
                token = token,
                root = root,
                uploadEnabled = uploadEnabled,
                log = { line -> logs = (logs + line).takeLast(200) },
            )
        } catch (error: IOException) {
            notice = "服务启动失败：${error.message}"
            return
        }
        serverRef = server
        sessionUrl = "http://$ip:${server.boundPort}/?t=$token"
        running = true
        DiagnosticsLog.info(
            DiagnosticsLog.Kind.NETWORK,
            subject = "http-share",
            message = "服务开启：$ip:${server.boundPort} · 上传${if (uploadEnabled) "开" else "关"}",
        )
    }

    fun stop() {
        serverRef?.stop()
        serverRef = null
        running = false
        sessionUrl = null
        logs = emptyList()
        DiagnosticsLog.info(
            DiagnosticsLog.Kind.NETWORK,
            subject = "http-share",
            message = "服务关闭",
        )
    }

    // 页面离开即停（生命周期绑定即停 —— 无后台常驻的结构性保证）
    DisposableEffect(Unit) {
        onDispose { stop() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ShareHeader(title = "HTTP 文件服务器", onBack = onBack)
        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .padding(14.dp),
        ) {
            Text(
                text = "页面可见才运行，离开即停 · 请求需带 token · 上传默认关",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            if (shareRoot == null) {
                TextButton(onClick = { treePicker.launch(null) }) {
                    Text("选择共享目录（SAF 授权树）", color = MaterialTheme.colorScheme.primary)
                }
            } else {
                InfoRow(label = "共享根", value = "已授权目录")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { treePicker.launch(null) }) {
                        Text("重选目录", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "允许上传（二段确认后生效）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = uploadEnabled,
                    onCheckedChange = { checked ->
                        if (checked) uploadFirstConfirm = true else uploadEnabled = false
                    },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!running) {
                    OutlinedButton(onClick = { start() }, enabled = shareRoot != null) { Text("开启服务") }
                } else {
                    OutlinedButton(onClick = { stop() }) { Text("停止服务") }
                }
            }
            sessionUrl?.let { url ->
                Spacer(Modifier.size(6.dp))
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("abyss-share-url", url))
                            notice = "访问地址已复制"
                        },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "在浏览器打开（点上方地址可复制）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Text(
            text = "请求日志（仅会话内存，离开即清）",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        if (logs.isEmpty()) {
            Box(Modifier.fillMaxSize()) {
                EmptyState(
                    title = if (running) "暂无请求" else "服务未开启",
                    message = if (running) "收到请求后会出现在这里" else "开启服务后可浏览与下载",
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (uploadFirstConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { uploadFirstConfirm = false },
            title = { Text("开启上传", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "局域网内任何拿到地址的人都能向 uploads/ 写入文件",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    uploadFirstConfirm = false
                    uploadSecondConfirm = true
                }) { Text("继续") }
            },
            dismissButton = { TextButton(onClick = { uploadFirstConfirm = false }) { Text("取消") } },
        )
    }
    if (uploadSecondConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { uploadSecondConfirm = false },
            title = { Text("再次确认", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "上传上限 512 MiB，超出将被拒绝",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    uploadSecondConfirm = false
                    uploadEnabled = true
                    notice = "上传已开启（下次启动服务生效）"
                }) { Text("确认开启") }
            },
            dismissButton = { TextButton(onClick = { uploadSecondConfirm = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun ShareHeader(title: String, onBack: () -> Unit) {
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
            text = title,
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

/** Wi-Fi / 热点本机地址（读不到返回 null —— 不猜，页面如实拒绝开启）。 */
private fun localWifiAddress(context: Context): String? =
    runCatching {
        // wlan 接口逐一探测（软ap 与 sta 都叫 wlan*；回环 / 移动网络不参与）
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (iface in interfaces) {
            if (!iface.isUp || !iface.name.startsWith("wlan")) continue
            val addresses = iface.inetAddresses
            while (addresses.hasMoreElements()) {
                val address = addresses.nextElement()
                if (address is java.net.Inet4Address && !address.isLoopbackAddress) {
                    return address.hostAddress
                }
            }
        }
        null
    }.getOrNull()

/**
 * SAF 授权树适配的共享根（N-HFS-001：Android IO 薄层，内核只认 [HttpShareKernel.ShareRoot]）。
 * 上传目标固定 `uploads/` 前缀（内核层已断言），写入用 `createDocument` + 流。
 */
private class SafShareRoot(
    private val context: Context,
    private val treeUri: Uri,
) : HttpShareKernel.ShareRoot {

    private val resolver = context.contentResolver

    override fun stat(rel: String): HttpShareKernel.Entry? {
        val documentId = findDocId(rel) ?: return null
        val uri = documentUri(documentId)
        return resolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val mime = if (mimeIndex >= 0) cursor.getString(mimeIndex) else null
            HttpShareKernel.Entry(
                name = if (nameIndex >= 0) cursor.getString(nameIndex) ?: "" else "",
                isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L,
                mimeType = if (mime == DocumentsContract.Document.MIME_TYPE_DIR) null else mime,
            )
        }
    }

    override fun list(rel: String): List<HttpShareKernel.Entry>? {
        val docId = findDocId(rel) ?: return null
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val cursor = resolver.query(childrenUri, PROJECTION, null, null, null) ?: return null
        return cursor.use { c ->
            val result = ArrayList<HttpShareKernel.Entry>()
            while (c.moveToNext()) {
                val idIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                if (idIndex < 0) continue
                val mime = if (mimeIndex >= 0) c.getString(mimeIndex) else null
                result += HttpShareKernel.Entry(
                    name = if (nameIndex >= 0) c.getString(nameIndex) ?: "" else "",
                    isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    size = if (sizeIndex >= 0 && !c.isNull(sizeIndex)) c.getLong(sizeIndex) else 0L,
                    mimeType = if (mime == DocumentsContract.Document.MIME_TYPE_DIR) null else mime,
                )
            }
            result.sortedWith(compareByDescending<HttpShareKernel.Entry> { it.isDirectory }.thenBy { it.name })
        }
    }

    override fun open(rel: String): InputStream =
        findDocId(rel)?.let { documentUri(it) }
            ?.let { resolver.openInputStream(it) }
            ?: throw IOException("文件不存在：$rel")

    override fun openWrite(rel: String, fileName: String?): OutputStream? {
        // 上传目录前缀处理：内核断言 rel 必为 uploads/ 形态；这里建目录（缺则建）后写
        val segments = rel.split('/').filter { it.isNotEmpty() }
        var parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
        for (segment in segments) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val existing = findChild(childrenUri, segment)
            parentDocId = existing ?: runCatching {
                val created = DocumentsContract.createDocument(
                    resolver,
                    documentUri(parentDocId),
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    segment,
                ) ?: throw IOException("无法创建目录：$segment")
                DocumentsContract.getDocumentId(created)
            }.getOrNull() ?: return null
        }
        val name = fileName?.takeIf { it.isNotBlank() } ?: "upload-${System.currentTimeMillis()}"
        val safe = name.replace('/', '_')
        val created = DocumentsContract.createDocument(
            resolver,
            documentUri(parentDocId),
            guessMime(safe),
            safe,
        ) ?: return null
        return resolver.openOutputStream(created, "w")
    }

    /** 相对路径 → documentId（沿段名逐层查；查不到 → null = 404）。 */
    private fun findDocId(rel: String): String? {
        val segments = rel.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return DocumentsContract.getTreeDocumentId(treeUri)
        var docId = DocumentsContract.getTreeDocumentId(treeUri)
        for (segment in segments) {
            docId = findChild(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId), segment)
                ?: return null
        }
        return docId
    }

    private fun findChild(childrenUri: Uri, name: String): String? {
        val cursor = resolver.query(childrenUri, PROJECTION, null, null, null) ?: return null
        return cursor.use { c ->
            val idIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            if (idIndex < 0 || nameIndex < 0) return null
            while (c.moveToNext()) {
                val child = c.getString(nameIndex) ?: continue
                if (child == name) return c.getString(idIndex)
            }
            null
        }
    }

    private fun documentUri(documentId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

    private fun guessMime(name: String): String =
        java.net.URLConnection.guessContentTypeFromName(name) ?: "application/octet-stream"

    private companion object {
        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
    }
}
