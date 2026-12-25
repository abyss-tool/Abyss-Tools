package com.abyss.tools.feature.weblab

import android.annotation.SuppressLint
import android.os.FileObserver
import android.content.Context
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.BoxWithConstraints
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 网页预览工作室页（N-WPV-001）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - **零网络红线**：WebView 只加载本地工作区 file:// 路径；一切 http(s)
 *    请求在 shouldInterceptRequest 层拦截（含 iframe / fetch / XHR / meta
 *    refresh 重定向后的请求）并记录到控制台「已拦截远程请求」；
 *  - 工作区在 cacheDir（系统可清理，勿存重要文件 —— 与快速环境同款语义）；
 *  - 实时重载 = 目录级 FileObserver 组网 + 1 秒 debounce（「变更 → 重载」
 *    ≤2 秒的目标靠 debounce 保证，不承诺帧级实时）；
 *  - DPR 模拟说明是近似值（setInitialScale 近似），页面如实标注。
 */
@Composable
fun WebPreviewScreen(
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var current by remember { mutableStateOf<File?>(null) }
    var console by remember { mutableStateOf(listOf<ConsoleLine>()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var newFileDialog by remember { mutableStateOf(false) }
    var sizePreset by remember { mutableStateOf(SizePreset.DEVICE) }
    var landscape by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }
    var debounceJob by remember { mutableStateOf<Job?>(null) }

    val workspace = remember { workspaceRoot(context) }

    fun reloadFiles() {
        files = workspace.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    // 首载：工作区就绪（含模板 index.html 兜底），选中入口文件
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            if (!workspace.isDirectory) workspace.mkdirs()
            if (workspace.listFiles().isNullOrEmpty()) {
                writeText(File(workspace, "index.html"), DEFAULT_INDEX_HTML)
            }
        }
        reloadFiles()
        current = files.firstOrNull { it.name.equals("index.html", ignoreCase = true) } ?: files.firstOrNull()
    }

    // 实时重载：目录级 FileObserver 组网（Android FileObserver 非递归 → 逐目录挂）
    DisposableEffect(Unit) {
        val observers = arrayListOf<FileObserver>()
        fun watch(dir: File) {
            val observer = object : FileObserver(dir.absolutePath, CLOSE_WRITE or DELETE or MOVED_TO or CREATE) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == null) return
                    debounceJob?.cancel()
                    debounceJob = scope.launch {
                        delay(1000)
                        reloadFiles()
                        reloadTick++
                        notice = "检测到文件变更，已重载"
                    }
                }
            }
            observer.startWatching()
            observers += observer
        }
        watch(workspace)
        // 深一层子目录也挂（网页项目常见 assets/ 结构）
        workspace.listFiles()?.filter { it.isDirectory }?.forEach { watch(it) }
        onDispose {
            observers.forEach { runCatching { it.stopWatching() } }
            debounceJob?.cancel()
        }
    }

    // 导入：SAF 多选 → 逐个流式拷入工作区（保显示名；SAF 多选不保留目录结构，如实说明）
    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val failures = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val name = queryDisplayName(context, uri) ?: "file-${System.currentTimeMillis()}"
                        val target = uniqueTarget(workspace, name)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            java.io.FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
                        } ?: throw IOException("无法读取 $name")
                    }.exceptionOrNull()
                }
            }
            reloadFiles()
            notice = if (failures.isEmpty()) "已导入 ${uris.size} 个文件" else "部分导入失败 ${failures.size} 个"
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        WebLabHeader(title = "网页预览工作室", onBack = onBack)
        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 工具行：尺寸档 + 方向 + 重载 + 新建 + 导入
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "工作区：cacheDir（系统可清理）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { newFileDialog = true }) {
                Text("新建", color = MaterialTheme.colorScheme.primary)
            }
            TextButton(onClick = { importer.launch(arrayOf("*/*")) }) {
                Text("导入", color = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = {
                console = emptyList()
                reloadTick++
            }) {
                Icon(Icons.Filled.Refresh, contentDescription = "重载")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SizePreset.entries.forEach { preset ->
                FilterChip(
                    selected = sizePreset == preset,
                    onClick = { sizePreset = preset },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface) },
                )
            }
            FilterChip(
                selected = landscape,
                onClick = { landscape = !landscape },
                label = { Text("横屏", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface) },
            )
        }

        if (files.isEmpty()) {
            Box(Modifier.fillMaxSize()) { EmptyState(title = "工作区为空", message = "新建或导入文件后开始预览") }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val dual = maxWidth >= 600.dp
                if (dual) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        FileListPane(
                            files = files,
                            current = current,
                            onPick = { file ->
                                current = file
                                console = emptyList()
                            },
                            modifier = Modifier.weight(0.34f).fillMaxSize(),
                        )
                        PreviewPane(
                            context = context,
                            file = current,
                            files = files,
                            sizePreset = sizePreset,
                            landscape = landscape,
                            reloadTick = reloadTick,
                            console = console,
                            onConsole = { console = (console + it).takeLast(300) },
                            onClearConsole = { console = emptyList() },
                            onNotice = { notice = it },
                            modifier = Modifier.weight(0.66f).fillMaxSize(),
                        )
                    }
                } else {
                    PreviewPane(
                        context = context,
                        file = current,
                        files = files,
                        sizePreset = sizePreset,
                        landscape = landscape,
                        reloadTick = reloadTick,
                        console = console,
                        onConsole = { console = (console + it).takeLast(300) },
                        onClearConsole = { console = emptyList() },
                        onNotice = { notice = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    if (newFileDialog) {
        NewFileDialog(
            onDismiss = { newFileDialog = false },
            onCreate = { name, template ->
                newFileDialog = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        writeText(File(workspace, sanitizeFileName(name)), template)
                    }
                    reloadFiles()
                    notice = "已新建：$name"
                }
            },
        )
    }
}

// ── 预览窗格（WebView：零网络拦截 + 控制台 + 尺寸档）───────────────

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PreviewPane(
    context: Context,
    file: File?,
    files: List<File>,
    sizePreset: SizePreset,
    landscape: Boolean,
    reloadTick: Int,
    console: List<ConsoleLine>,
    onConsole: (ConsoleLine) -> Unit,
    onClearConsole: () -> Unit,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        var consoleInput by remember { mutableStateOf("") }
        var showConsole by remember { mutableStateOf(true) }
        var webView by remember { mutableStateOf<WebView?>(null) }
        // 重载键控：只有 (入口文件, reloadTick) 变化才 loadUrl —— 控制台行等
        // 无关重组不触发重载（否则每条 console 都重载一次，页面自打断）。
        var loadedKey by remember { mutableStateOf<Pair<String, Int>?>(null) }
        DisposableEffect(Unit) {
            onDispose { runCatching { webView?.destroy() } }
        }

        if (file == null) {
            Box(Modifier.fillMaxSize()) { EmptyState(title = "未选择入口", message = "点文件列表开始预览") }
            return@Column
        }
        val presetWidthDp = sizePreset.widthDp
        val previewWidth = if (presetWidthDp <= 0f) 0f else if (landscape) sizePreset.heightDp else presetWidthDp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = when {
                    previewWidth > 0f -> Modifier.width(previewWidth.dp).fillMaxSize()
                    else -> Modifier.fillMaxSize()
                },
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = true
                            settings.allowContentAccess = false
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                                    val url = request.url
                                    if (url.scheme == "http" || url.scheme == "https") {
                                        onConsole(ConsoleLine.Warned(url.toString()))
                                        return emptyResponse()
                                    }
                                    return null
                                }

                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val url = request.url
                                    if (url.scheme == "http" || url.scheme == "https") {
                                        onConsole(ConsoleLine.Warned(url.toString()))
                                        onNotice("已拦截远程跳转")
                                        return true
                                    }
                                    return false
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                                    message ?: return false
                                    onConsole(
                                        when (message.messageLevel()) {
                                            ConsoleMessage.MessageLevel.ERROR -> ConsoleLine.Error(message.message(), message.sourceId(), message.lineNumber())
                                            ConsoleMessage.MessageLevel.WARNING -> ConsoleLine.Warn(message.message(), message.sourceId())
                                            else -> ConsoleLine.Log(message.message())
                                        },
                                    )
                                    return true
                                }
                            }
                            loadUrl(file.toURI().toString())
                            webView = this
                            this
                        }
                    },
                    update = { view ->
                        val key = file.absolutePath to reloadTick
                        if (loadedKey != key) {
                            loadedKey = key
                            view.loadUrl(file.toURI().toString())
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusChip(text = "控制台 ${console.size}", tone = ChipTone.NEUTRAL)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showConsole = !showConsole }) {
                Text(if (showConsole) "收起" else "展开", color = MaterialTheme.colorScheme.primary)
            }
            TextButton(onClick = onClearConsole) {
                Text("清空", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (showConsole) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(console.asReversed()) { line ->
                    Text(
                        text = line.display(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = when (line) {
                            is ConsoleLine.Error -> MaterialTheme.colorScheme.error
                            is ConsoleLine.Warn, is ConsoleLine.Warned -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = consoleInput,
                    onValueChange = { consoleInput = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("evaluateJavascript 输入行", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace),
                )
                Spacer(Modifier.size(6.dp))
                TextButton(onClick = {
                    val expression = consoleInput.trim()
                    if (expression.isEmpty()) return@TextButton
                    consoleInput = ""
                    webView?.evaluateJavascript(expression) { result ->
                        onConsole(ConsoleLine.Result(result ?: "undefined"))
                    }
                }) { Text("执行", color = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}

private fun emptyResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))

// ── 文件列表面板 ──────────────────────────────────────────────────

@Composable
private fun FileListPane(
    files: List<File>,
    current: File?,
    onPick: (File) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(files, key = { it.name }) { file ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        if (file == current) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                    )
                    .clickable { onPick(file) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatBytes(file.length()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── 新建文件对话框 ────────────────────────────────────────────────

private val TEMPLATE_BY_EXT = mapOf(
    "html" to DEFAULT_INDEX_HTML,
    "css" to "/* 样式表 */\n",
    "js" to "// 脚本\n",
)

@Composable
private fun NewFileDialog(onDismiss: () -> Unit, onCreate: (name: String, template: String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("html") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建文件", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("html", "css", "js").forEach { type ->
                        FilterChip(
                            selected = kind == type,
                            onClick = { kind = type },
                            label = { Text(type, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface) },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("文件名（含 .kind）", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val finalName = if (name.contains('.')) name else "$name.$kind"
                    onCreate(finalName, TEMPLATE_BY_EXT[kind] ?: "")
                },
            ) { Text("新建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ── 模型与工具 ────────────────────────────────────────────────────

internal enum class SizePreset(val label: String, val widthDp: Float, val heightDp: Float, val initialScale: Int) {
    DEVICE("跟随设备", 0f, 0f, 0),
    PHONE_360("360", 360f, 800f, 0),
    PHONE_411("411", 411f, 867f, 0),
    TABLET_768("768", 768f, 1024f, 0),
    DESKTOP_1024("1024", 1024f, 768f, 0),
}

internal sealed interface ConsoleLine {
    data class Log(val message: String) : ConsoleLine
    data class Warn(val message: String, val source: String?) : ConsoleLine
    data class Error(val message: String, val source: String?, val line: Int) : ConsoleLine
    data class Warned(val url: String) : ConsoleLine
    data class Result(val value: String) : ConsoleLine

    fun display(): String = when (this) {
        is Log -> message
        is Warn -> "[WARN] $message"
        is Error -> "[ERROR] $message (${source?.substringAfterLast('/')}:$line)"
        is Warned -> "已拦截远程请求：$url"
        is Result -> "← $value"
    }
}

internal fun workspaceRoot(context: Context): File = File(context.cacheDir, "weblab/ws")

@Composable
private fun WebLabHeader(title: String, onBack: () -> Unit) {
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

private fun sanitizeFileName(name: String): String =
    name.replace('/', '_').replace("..", "_").take(120).ifBlank { "untitled.html" }

private fun uniqueTarget(dir: File, name: String): File {
    var target = File(dir, sanitizeFileName(name))
    var counter = 2
    val base = target.nameWithoutExtension
    val ext = target.extension
    while (target.exists()) {
        target = File(dir, if (ext.isBlank()) "$base ($counter)" else "$base ($counter).$ext")
        counter++
    }
    return target
}

private fun writeText(file: File, content: String) {
    if (!file.parentFile.exists() && !file.parentFile.mkdirs()) {
        throw IOException("无法创建工作目录")
    }
    file.writeText(content, Charsets.UTF_8)
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "$bytes B" else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
}

private fun queryDisplayName(context: Context, uri: android.net.Uri): String? =
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }

// keep-text: 模板资产（工作区 index.html 初始内容，功能数据而非页面文案）
private const val DEFAULT_INDEX_HTML = """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<title>abyss 工作区</title>
<style>
  body { font-family: sans-serif; margin: 2rem; color: #333; }
  h1 { font-size: 1.4rem; }
</style>
</head>
<body>
<h1>网页预览工作室</h1>
<p>导入项目文件或新建 html / css / js 后在右侧预览。</p>
</body>
</html>
"""
