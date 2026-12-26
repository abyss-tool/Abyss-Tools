package com.abyss.tools.feature.archivelab

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** SAF 选择结果经状态转发给工作协程（每次选择都是新实例，同一个文件重选也会重新处理）。 */
private class Request<T>(val value: T)

private enum class LabTab(val label: String) {
    EXTRACT("解压"),
    COMPRESS("压缩"),
}

/** 把异常翻译成上屏人话：内核异常原样，其余如实带出原因。 */
private fun humanMessage(error: Throwable): String = when (error) {
    is ArchiveLabException -> error.message
    is SecurityException -> "没有读取所选文件的权限"
    else -> "操作失败：${error.message ?: error.javaClass.simpleName}"
}

/**
 * N-ZIP-001 · 压缩档实验室。
 *
 * 两个页签：
 *  - 解压：SAF 选档 → 暂存到专属目录 → 魔数识别 → 条目清单 → 安全闸 →
 *    解压到 `filesDir/archivelab/extract/<批次>/` → 逐个文件分享；
 *  - 压缩：SAF 多选文件或选目录 → zip（可选 AES-256 密码）/ tar.gz →
 *    系统对话框选保存位置 → 显示进度与成品体积。
 *
 * 诚实边界（页面文案同步声明）：RAR / zstd / 分卷 / 加密 7z 不支持；解压受
 * 条目数 / 单条目 / 总量 / 压缩比四道上限约束；解压结果是临时文件，离开页面后清理。
 *
 * 数据纪律：选档与创建走 UiState 三态；任何失败都落 UiState.Error 或横幅，
 * 不静默吞错；密码只存在于组合态内存，不落盘不记日志。
 */
@Composable
fun ArchiveLabScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cancelFlag = remember { AtomicBoolean(false) }
    // 工作区互斥：进入页面的清理与选档 / 解压 / 创建串行，避免「边清边写」。
    val ioMutex = remember { Mutex() }

    var tab by remember { mutableStateOf(LabTab.EXTRACT) }
    var actionError by remember { mutableStateOf<String?>(null) }

    // 解压页签
    var archive by remember { mutableStateOf<UiState<LoadedArchive>?>(null) }
    var stagedBytes by remember { mutableStateOf(0L) }
    var stagedTotal by remember { mutableStateOf(-1L) }
    var parsing by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var extract by remember { mutableStateOf<UiState<ExtractOutcome>?>(null) }
    var extractProgress by remember { mutableStateOf<ExtractProgress?>(null) }

    // N-PWV-001：压缩包密码库（Keystore 加密 vault.bin，失败如实禁用）+ §6.4 自动填充
    val vault = remember {
        runCatching { ArchiveVault.openStore(context) }.getOrNull()
    }
    var vaultDisabledReason by remember { mutableStateOf<String?>(
        if (vault == null) "密码库不可用（Keystore 异常），自动填充已禁用" else null,
    ) }
    var autofillFrom by remember { mutableStateOf<String?>(null) }
    var rememberedArchive by remember { mutableStateOf<LoadedArchive?>(null) }

    // 压缩页签
    var sources by remember { mutableStateOf<List<PickedSource>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    var createFormat by remember { mutableStateOf(CreateFormat.ZIP) }
    var usePassword by remember { mutableStateOf(false) }
    var createPassword by remember { mutableStateOf("") }
    var createPasswordVisible by remember { mutableStateOf(false) }
    var awaitingSave by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf<UiState<CreateOutcome>?>(null) }
    var createProgress by remember { mutableStateOf<CreateProgress?>(null) }

    // 离开页面即请求停止后台读写：阻塞 IO 会在下一个检查点停下并清理半成品。
    DisposableEffect(Unit) {
        onDispose { cancelFlag.set(true) }
    }

    // 进入页面即清掉上一轮的暂存与解压结果：解压结果只在本次停留期间有效，
    // 需要保留的文件应当分享出去。清理失败如实上横幅。
    LaunchedEffect(Unit) {
        val failure = withContext(Dispatchers.IO) {
            ioMutex.withLock { ArchiveLabIo.prune(context) }
        }
        if (failure != null) actionError = "清理上一轮暂存文件失败：${humanMessage(failure)}"
    }

    var archiveRequest by remember { mutableStateOf<Request<Uri>?>(null) }
    var filesRequest by remember { mutableStateOf<Request<List<Uri>>?>(null) }
    var treeRequest by remember { mutableStateOf<Request<Uri>?>(null) }
    var saveRequest by remember { mutableStateOf<Request<Uri>?>(null) }

    val pickArchive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) archiveRequest = Request(uri)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) filesRequest = Request(uris)
    }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) treeRequest = Request(uri)
    }
    // SAF 回调只改状态：局部函数不能前向引用，真正的处理由下方 LaunchedEffect 发起。
    val saveZip = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(CreateFormat.ZIP.mime),
    ) { uri ->
        awaitingSave = false
        if (uri != null) saveRequest = Request(uri)
    }
    val saveTarGz = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(CreateFormat.TAR_GZ.mime),
    ) { uri ->
        awaitingSave = false
        if (uri != null) saveRequest = Request(uri)
    }

    fun resetCreateResult() {
        create = null
        createProgress = null
    }

    /** 选档 → 暂存 → 嗅探 → 清单 → 安全闸；失败落 UiState.Error（不可重试，重选即可）。 */
    fun loadArchive(uri: Uri) {
        cancelFlag.set(false)
        archive = UiState.Loading
        extract = null
        extractProgress = null
        stagedBytes = 0L
        stagedTotal = -1L
        parsing = false
        password = ""
        passwordVisible = false
        actionError = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    ioMutex.withLock {
                        ArchiveLabIo.load(
                            context = context,
                            uri = uri,
                            isCancelled = cancelFlag::get,
                            onStaged = { done, total ->
                                stagedBytes = done
                                if (total >= 0) stagedTotal = total
                            },
                            onStagedDone = { parsing = true },
                        )
                    }
                }
            }
            outcome.fold(
                onSuccess = { result ->
                    actionError = result.pruneWarning
                    archive = UiState.Data(result.archive)
                    // N-PWV-001 §6.4：按档案指纹查库自动填充（Keystore 正常时才做）
                    val store = vault
                    val loaded = result.archive
                    if (store != null && loaded.verdict.requiresPassword) {
                        scope.launch {
                            val hit = withContext(Dispatchers.IO) {
                                runCatching {
                                    store.findByFingerprint(ArchiveVault.fingerprint(loaded.source))
                                }.getOrNull()
                            }
                            if (hit != null) {
                                password = hit.password
                                autofillFrom = hit.archiveName
                            }
                        }
                    }
                },
                onFailure = { error -> archive = UiState.Error(humanMessage(error), retryable = false) },
            )
        }
    }

    fun extractNow(loaded: LoadedArchive) {
        if (extract is UiState.Loading) return
        actionError = null
        val secret = if (loaded.verdict.requiresPassword && password.isNotEmpty()) password.toCharArray() else null
        if (loaded.verdict.requiresPassword && secret == null) {
            extract = UiState.Error("该压缩包已加密，请先输入密码")
            return
        }
        cancelFlag.set(false)
        extract = UiState.Loading
        extractProgress = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    ioMutex.withLock {
                        val batchDir = ArchiveLabIo.newExtractDir(context)
                        val summary = ArchiveExtractor.extract(
                            source = loaded.source,
                            format = loaded.format,
                            password = secret,
                            targetDir = batchDir,
                            verdict = loaded.verdict,
                            fallbackName = ArchiveLabIo.gzipFallbackName(loaded.displayName),
                            isCancelled = cancelFlag::get,
                            onProgress = { extractProgress = it },
                        )
                        ExtractOutcome(summary = summary, batchDir = batchDir)
                    }
                }
            }
            // 密码用完即抹除，不让明文在堆上多停留。
            // N-PWV-001：成功解出即证明密码正确 —— 记住入口亮起。
            val passwordWorked = secret != null
            secret?.fill('\u0000')
            extractProgress = null
            outcome.fold(
                onSuccess = {
                    extract = UiState.Data(it)
                    if (passwordWorked && vault != null) {
                        rememberedArchive = loaded
                    }
                },
                onFailure = { error -> extract = UiState.Error(humanMessage(error)) },
            )
        }
    }

    fun shareExtracted(batchDir: File, relativePath: String) {
        runCatching { ArchiveLabIo.share(context, File(batchDir, relativePath)) }
            .onFailure { error -> actionError = "分享失败：${humanMessage(error)}" }
    }

    fun addFiles(uris: List<Uri>) {
        picking = true
        actionError = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { ArchiveLabIo.describeFiles(context, uris, sources.map { it.entryName }) }
            }
            picking = false
            outcome.fold(
                onSuccess = { added ->
                    sources = sources + added
                    resetCreateResult()
                },
                onFailure = { error -> actionError = humanMessage(error) },
            )
        }
    }

    fun addTree(uri: Uri) {
        picking = true
        actionError = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { ArchiveLabIo.walkTree(context, uri) }
            }
            picking = false
            outcome.fold(
                onSuccess = { added ->
                    sources = sources + added
                    resetCreateResult()
                },
                onFailure = { error -> actionError = humanMessage(error) },
            )
        }
    }

    fun requestCreate() {
        if (sources.isEmpty()) return
        if (createFormat.supportsPassword && usePassword && createPassword.isEmpty()) {
            create = UiState.Error("已开启密码保护，请输入密码")
            return
        }
        actionError = null
        resetCreateResult()
        awaitingSave = true
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val name = "archive-$stamp.${createFormat.extension}"
        if (createFormat == CreateFormat.ZIP) saveZip.launch(name) else saveTarGz.launch(name)
    }

    fun runCreate(target: Uri) {
        cancelFlag.set(false)
        create = UiState.Loading
        createProgress = null
        val secret = if (createFormat.supportsPassword && usePassword && createPassword.isNotEmpty()) {
            createPassword.toCharArray()
        } else {
            null
        }
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    ioMutex.withLock {
                        ArchiveLabIo.create(
                            context = context,
                            target = target,
                            sources = sources,
                            format = createFormat,
                            password = secret,
                            isCancelled = cancelFlag::get,
                            onProgress = { createProgress = it },
                        )
                    }
                }
            }
            secret?.fill('\u0000')
            createProgress = null
            outcome.fold(
                onSuccess = { result ->
                    actionError = result.warning
                    create = UiState.Data(result)
                },
                onFailure = { error -> create = UiState.Error(humanMessage(error)) },
            )
        }
    }

    LaunchedEffect(archiveRequest) {
        archiveRequest?.let { loadArchive(it.value) }
    }
    LaunchedEffect(filesRequest) {
        filesRequest?.let { addFiles(it.value) }
    }
    LaunchedEffect(treeRequest) {
        treeRequest?.let { addTree(it.value) }
    }
    LaunchedEffect(saveRequest) {
        saveRequest?.let { runCreate(it.value) }
    }

    val declaredTotal = sources.sumOf { if (it.size > 0) it.size else 0L }
    val extractedFiles: Map<String, ExtractedFile> =
        (extract as? UiState.Data)?.value?.summary?.files?.associateBy { it.relativePath }.orEmpty()
    val extractedDir: File? = (extract as? UiState.Data)?.value?.batchDir
    // 清单里的原始条目名 → 判定后的规范化相对路径（写出与分享都按后者定位）。
    val plannedPaths: Map<String, String> = (archive as? UiState.Data)?.value
        ?.verdict?.planned
        ?.associate { it.name to it.relativePath }
        .orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        ArchiveLabHeader(title = "压缩档实验室", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "tabs") {
                TabChips(selected = tab, onSelect = { tab = it })
            }

            item(key = "boundary") { BoundaryCard() }

            actionError?.let { message ->
                item(key = "action-error") { Banner(tone = ChipTone.WARN, title = "操作未完成", message = message) }
            }

            if (tab == LabTab.EXTRACT) {
                // v2 流程化：选择 → 检查与密码 → 解压 三步分级（原为条件卡片河）
                item(key = "extract-step1") { SectionHeader(title = "第一步 · 选择压缩包") }
                item(key = "extract-source") {
                    SourceCard(
                        title = "压缩包",
                        summary = when (val state = archive) {
                            null -> "尚未选择压缩包"
                            is UiState.Data -> "${state.value.displayName} · ${ByteFormat.format(state.value.stagedBytes)}"
                            is UiState.Error -> "读取失败，请重新选择"
                            UiState.Loading -> "正在读取所选文件"
                        },
                        actionLabel = if (archive == null) "选择压缩包" else "重选",
                        busy = archive is UiState.Loading,
                        onAction = { pickArchive.launch(arrayOf("*/*")) },
                    )
                }

                when (val state = archive) {
                    null -> Unit

                    UiState.Loading -> item(key = "extract-loading") {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            LoadingState(
                                message = if (parsing) "正在解析条目清单…" else "正在读取压缩包…",
                            )
                            if (!parsing && stagedTotal > 0) {
                                AbyssWavyProgress(
                                    modifier = Modifier.fillMaxWidth(),
                                    progress = { (stagedBytes.toDouble() / stagedTotal).toFloat().coerceIn(0f, 1f) },
                                )
                            } else {
                                AbyssLoadingIndicator()
                            }
                        }
                    }

                    is UiState.Error -> item(key = "extract-error") {
                        ErrorState(message = "读取压缩包失败：${state.message}")
                    }

                    is UiState.Data -> {
                        val loaded = state.value
                        item(key = "extract-summary") { ArchiveSummaryCard(loaded = loaded) }

                        if (!loaded.verdict.accepted) {
                            item(key = "guard-rejected") {
                                Banner(
                                    tone = ChipTone.ERROR,
                                    title = "已拒绝解压",
                                    message = loaded.verdict.rejection?.message ?: "压缩包未通过安全检查",
                                )
                            }
                        } else {
                            item(key = "extract-step2") {
                                SectionHeader(
                                    title = if (loaded.verdict.requiresPassword) {
                                        "第二步 · 输入密码"
                                    } else {
                                        "第二步 · 检查通过"
                                    },
                                )
                            }
                            if (loaded.verdict.requiresPassword) {
                                item(key = "extract-password") {
                                    Column {
                                        PasswordField(
                                            value = password,
                                            visible = passwordVisible,
                                            enabled = extract !is UiState.Loading,
                                            onValueChange = { text ->
                                                password = text
                                                autofillFrom = null // 手改后自动填充标记撤销
                                            },
                                            onToggleVisible = { passwordVisible = !passwordVisible },
                                        )
                                        autofillFrom?.let { source ->
                                            Text(
                                                text = "已按档案指纹自动填充（$source）",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        vaultDisabledReason?.let { reason ->
                                            Text(
                                                text = reason,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            // N-PWV-001：解压成功且带密码 → 记住入口（Keystore 加密库）
                            if (rememberedArchive === loaded && vault != null) {
                                item(key = "vault-remember") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                            .clip(MaterialTheme.shapes.large)
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "密码已验证正确，记住到密码库？",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = {
                                            if (password.isEmpty()) {
                                                rememberedArchive = null
                                                return@TextButton
                                            }
                                            runCatching {
                                                val fp = withIOFingerprint(loaded)
                                                vault.upsert(
                                                    ArchiveVault.VaultEntry(
                                                        fingerprint = fp,
                                                        archiveName = loaded.displayName,
                                                        password = password,
                                                        addedAtMs = System.currentTimeMillis(),
                                                    ),
                                                )
                                            }.fold(
                                                onSuccess = {
                                                    rememberedArchive = null
                                                    actionError = null
                                                    vaultDisabledReason = null
                                                },
                                                onFailure = {
                                                    vaultDisabledReason = "密码库写入失败：${it.message}"
                                                },
                                            )
                                        }) { Text("记住", color = MaterialTheme.colorScheme.primary) }
                                        TextButton(onClick = { rememberedArchive = null }) { Text("不记住") }
                                    }
                                }
                            }
                            item(key = "extract-action") {
                                ExtractActionCard(
                                    state = extract,
                                    progress = extractProgress,
                                    canStart = !loaded.verdict.requiresPassword || password.isNotEmpty(),
                                    onStart = { extractNow(loaded) },
                                    onCancel = { cancelFlag.set(true) },
                                )
                            }
                        }

                        if (loaded.listing.entries.isEmpty()) {
                            item(key = "entries-empty") {
                                EmptyState(title = "压缩包内没有条目", message = "这是一个空压缩包")
                            }
                        } else {
                            item(key = "entries-header") {
                                SectionHeader(
                                    title = "条目清单",
                                    trailing = {
                                        StatusChip(
                                            text = "${loaded.listing.entries.size} 项",
                                            tone = ChipTone.NEUTRAL,
                                        )
                                    },
                                )
                            }
                            itemsIndexed(
                                loaded.listing.entries,
                                key = { index, _ -> "entry-$index" },
                            ) { _, entry ->
                                // 压缩包里的原始条目名（如 ./a//b.txt）与写出用的规范化路径可能不同，
                                // 分享入口按规范化路径对上已解出的文件。
                                val extracted = plannedPaths[entry.name]?.let { extractedFiles[it] }
                                EntryRow(
                                    entry = entry,
                                    onShare = if (extracted != null && extractedDir != null) {
                                        { shareExtracted(extractedDir, extracted.relativePath) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                // v2 流程化：选择 → 配置 → 执行 三步分级
                item(key = "compress-step1") { SectionHeader(title = "第一步 · 选择文件") }
                item(key = "compress-source") {
                    CompressSourceCard(
                        count = sources.size,
                        totalLabel = if (declaredTotal > 0) ByteFormat.format(declaredTotal) else "大小未知",
                        busy = picking || create is UiState.Loading,
                        onPickFiles = { pickFiles.launch(arrayOf("*/*")) },
                        onPickTree = { pickTree.launch(null) },
                        onClear = {
                            sources = emptyList()
                            resetCreateResult()
                        },
                    )
                }

                item(key = "compress-step2") { SectionHeader(title = "第二步 · 压缩选项") }
                item(key = "compress-options") {
                    CompressOptionsCard(
                        format = createFormat,
                        usePassword = usePassword,
                        password = createPassword,
                        passwordVisible = createPasswordVisible,
                        enabled = create !is UiState.Loading,
                        onFormat = {
                            createFormat = it
                            resetCreateResult()
                        },
                        onUsePassword = { usePassword = it },
                        onPassword = { createPassword = it },
                        onToggleVisible = { createPasswordVisible = !createPasswordVisible },
                    )
                }

                item(key = "compress-step3") { SectionHeader(title = "第三步 · 执行") }
                item(key = "compress-action") {
                    CreateActionCard(
                        state = create,
                        progress = createProgress,
                        hasSources = sources.isNotEmpty(),
                        awaitingSave = awaitingSave,
                        overExtractLimit = declaredTotal > ArchiveEntryGuard.MAX_TOTAL_BYTES,
                        onStart = { requestCreate() },
                        onCancel = { cancelFlag.set(true) },
                    )
                }

                if (sources.isNotEmpty()) {
                    item(key = "sources-header") {
                        SectionHeader(
                            title = "待打包文件",
                            trailing = {
                                StatusChip(text = "${sources.size} 个文件", tone = ChipTone.NEUTRAL)
                            },
                        )
                    }
                    itemsIndexed(sources, key = { index, _ -> "source-$index" }) { index, source ->
                        SourceRow(
                            source = source,
                            onRemove = {
                                sources = sources.filterIndexed { i, _ -> i != index }
                                resetCreateResult()
                            },
                        )
                    }
                }
            }
        }
    }
}

// ── 页头（navhub DetailHeader 的模块内拷贝 —— 那边 internal 跨模块不可见）────────

@Composable
private fun ArchiveLabHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // §16 返回键右舷：HUD 开启态返回键镜像至行尾右舷（关闭态左舷逐字保留）。
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "返回",
                )
            }
        }
    }
}

// ── 通用卡片 ─────────────────────────────────────────────────────────────

/** 页签切换（解压 / 压缩，chip 单选）。 */
@OptIn(ExperimentalMaterial3Api::class) // FilterChip：material3 实验标记按需 OptIn
@Composable
private fun TabChips(selected: LabTab, onSelect: (LabTab) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabTab.entries.forEach { candidate ->
            FilterChip(
                selected = selected == candidate,
                onClick = { onSelect(candidate) },
                label = { Text(candidate.label) },
            )
        }
    }
}

/** 能力边界卡（诚实声明常驻，文案短句，不用长文本标点）。 */
@Composable
private fun BoundaryCard() {
    AbyssCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(AbyssSpacing.S))
            Text(
                text = "能力边界",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.size(AbyssSpacing.XS))
        Text(
            text = "可解压：zip / 7z / tar / tar.gz / tar.xz / gzip 单文件",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "不支持：RAR / zstd / 分卷 / 加密 7z",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "解压上限：2000 条目，单条目 512 MB，合计 2 GB",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "解压结果是临时文件，离开页面后清理，需保留请分享",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 横幅：标题 chip + 人话正文（失败上屏，不静默吞错）。 */
@Composable
private fun Banner(tone: ChipTone, title: String, message: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(tone.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        StatusChip(text = title, tone = tone)
        Spacer(Modifier.size(AbyssSpacing.XS))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 文件来源卡：一行摘要 + 一个动作按钮。 */
@Composable
private fun SourceCard(
    title: String,
    summary: String,
    actionLabel: String,
    busy: Boolean,
    onAction: () -> Unit,
) {
    AbyssCard {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(AbyssSpacing.XS))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            OutlinedButton(onClick = onAction, enabled = !busy) {
                Text(actionLabel)
            }
        }
    }
}

/**
 * 密码输入（仅内存持有；显示 / 隐藏切换用文字按钮，不引扩展图标）。
 *
 * Compose 1.13 把带 VisualTransformation 的输入框列为废弃，替代品是
 * TextFieldState + OutputTransformation 的新重载；本仓尚无该新重载的真机验证，
 * 密码遮罩这种安全相关行为不在未验证的 API 上首吃螃蟹，先沿用久经考验的旧写法。
 */
@Suppress("DEPRECATION") // VisualTransformation：见上方说明，待新重载真机验证后迁移
@Composable
private fun PasswordField(
    value: String,
    visible: Boolean,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onToggleVisible: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        label = { Text("密码") },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            TextButton(onClick = onToggleVisible) {
                Text(if (visible) "隐藏" else "显示")
            }
        },
    )
}

/** 进度行：确定进度走波浪进度条，总量未知时走不定态。 */
@Composable
private fun WorkingBlock(label: String, detail: String, progress: (() -> Float)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (progress != null) {
            AbyssWavyProgress(modifier = Modifier.weight(1f), progress = progress)
        } else {
            AbyssLoadingIndicator(modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.size(AbyssSpacing.S))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(Modifier.size(AbyssSpacing.XS))
    Text(
        text = detail,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

// ── 解压 ─────────────────────────────────────────────────────────────────

@Composable
private fun ArchiveSummaryCard(loaded: LoadedArchive) {
    AbyssCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(text = loaded.format.label, tone = ChipTone.INFO)
            if (loaded.verdict.requiresPassword) {
                StatusChip(text = "已加密", tone = ChipTone.WARN)
            }
        }
        Spacer(Modifier.size(AbyssSpacing.XS))
        InfoRow(label = "条目数", value = "${loaded.listing.entries.size}")
        InfoRow(label = "解压总量", value = ByteFormat.format(loaded.verdict.declaredTotalBytes))
        InfoRow(label = "压缩后体积", value = ByteFormat.format(loaded.stagedBytes))
    }
}

@Composable
private fun ExtractActionCard(
    state: UiState<ExtractOutcome>?,
    progress: ExtractProgress?,
    canStart: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    when (state) {
        null -> Button(onClick = onStart, enabled = canStart, modifier = Modifier.fillMaxWidth()) {
            Text("解压")
        }

        UiState.Loading -> AbyssCard {
            WorkingBlock(
                label = "正在解压",
                detail = progress?.let { "${it.currentEntry} / ${it.totalEntries} · ${it.currentName}" } ?: "准备中",
                progress = progress
                    ?.takeIf { it.totalEntries > 0 }
                    ?.let { current -> { current.currentEntry.toFloat() / current.totalEntries } },
            )
            Spacer(Modifier.size(AbyssSpacing.S))
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("取消")
            }
        }

        is UiState.Error -> AbyssCard {
            Banner(tone = ChipTone.ERROR, title = "解压未完成", message = state.message)
            Spacer(Modifier.size(AbyssSpacing.S))
            Button(onClick = onStart, enabled = canStart, modifier = Modifier.fillMaxWidth()) {
                Text("重试")
            }
        }

        is UiState.Data -> AbyssCard {
            val summary = state.value.summary
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(text = "解压完成", tone = ChipTone.OK)
                Spacer(Modifier.size(AbyssSpacing.S))
                Text(
                    text = "可分享 ${summary.files.size} 个文件",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(AbyssSpacing.XS))
            InfoRow(label = "文件", value = "${summary.files.size} 个 · ${ByteFormat.format(summary.totalBytes)}")
            if (summary.directoryCount > 0) {
                InfoRow(label = "目录", value = "${summary.directoryCount} 个")
            }
            if (summary.skippedLinks > 0) {
                InfoRow(label = "已跳过链接", value = "${summary.skippedLinks} 个（不解出链接，防越界）")
            }
            if (summary.skippedSpecial > 0) {
                InfoRow(label = "已跳过特殊条目", value = "${summary.skippedSpecial} 个")
            }
        }
    }
}

private fun entryDetail(entry: ArchiveEntryInfo): String = when (entry.kind) {
    EntryKind.DIRECTORY -> "目录"
    EntryKind.SYMBOLIC_LINK -> "符号链接，已跳过"
    EntryKind.HARD_LINK -> "硬链接，已跳过"
    EntryKind.SPECIAL -> "特殊条目，已跳过"
    EntryKind.REGULAR ->
        if (entry.compressedSize >= 0) {
            "${ByteFormat.format(entry.size)} · 压缩后 ${ByteFormat.format(entry.compressedSize)}"
        } else {
            ByteFormat.format(entry.size)
        }
}

@Composable
private fun EntryRow(entry: ArchiveEntryInfo, onShare: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entryDetail(entry),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (entry.encrypted) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "已加密",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        if (onShare != null) {
            IconButton(onClick = onShare) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = "分享 ${entry.name}",
                )
            }
        }
    }
}

// ── 压缩 ─────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class) // FilterChip：material3 实验标记按需 OptIn
@Composable
private fun CompressOptionsCard(
    format: CreateFormat,
    usePassword: Boolean,
    password: String,
    passwordVisible: Boolean,
    enabled: Boolean,
    onFormat: (CreateFormat) -> Unit,
    onUsePassword: (Boolean) -> Unit,
    onPassword: (String) -> Unit,
    onToggleVisible: () -> Unit,
) {
    AbyssCard {
        Text(
            text = "压缩格式",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(AbyssSpacing.XS))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CreateFormat.entries.forEach { candidate ->
                FilterChip(
                    selected = format == candidate,
                    onClick = { onFormat(candidate) },
                    label = { Text(candidate.label) },
                )
            }
        }

        Spacer(Modifier.size(AbyssSpacing.M))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (format.supportsPassword) "密码保护（AES-256）" else "密码保护（tar.gz 不支持）",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = usePassword && format.supportsPassword,
                onCheckedChange = onUsePassword,
                enabled = enabled && format.supportsPassword,
            )
        }
        if (format.supportsPassword && usePassword) {
            Spacer(Modifier.size(AbyssSpacing.S))
            PasswordField(
                value = password,
                visible = passwordVisible,
                enabled = enabled,
                onValueChange = onPassword,
                onToggleVisible = onToggleVisible,
            )
        }
    }
}

@Composable
private fun CompressSourceCard(
    count: Int,
    totalLabel: String,
    busy: Boolean,
    onPickFiles: () -> Unit,
    onPickTree: () -> Unit,
    onClear: () -> Unit,
) {
    AbyssCard {
        Text(
            text = if (count == 0) "尚未选择文件" else "已选 $count 个文件 · $totalLabel",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(AbyssSpacing.M))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickFiles, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("选择文件")
            }
            OutlinedButton(onClick = onPickTree, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("选择目录")
            }
        }
        if (count > 0) {
            Spacer(Modifier.size(AbyssSpacing.S))
            TextButton(onClick = onClear, enabled = !busy) {
                Text("清空已选")
            }
        }
    }
}

@Composable
private fun SourceRow(source: PickedSource, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.entryName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = ByteFormat.format(source.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "移除 ${source.entryName}",
            )
        }
    }
}

@Composable
private fun CreateActionCard(
    state: UiState<CreateOutcome>?,
    progress: CreateProgress?,
    hasSources: Boolean,
    awaitingSave: Boolean,
    overExtractLimit: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    when (state) {
        null -> Column {
            Button(
                onClick = onStart,
                enabled = hasSources && !awaitingSave,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (awaitingSave) "请在系统对话框中选择保存位置" else "创建压缩包")
            }
            if (overExtractLimit) {
                Spacer(Modifier.size(AbyssSpacing.XS))
                Text(
                    text = "源文件合计超过本工具的解压上限 2 GB，成品需用其他工具解压",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        UiState.Loading -> AbyssCard {
            WorkingBlock(
                label = "正在压缩",
                detail = progress?.let { "${it.fileIndex} / ${it.fileCount} · ${it.currentName}" } ?: "准备中",
                progress = null,
            )
            Spacer(Modifier.size(AbyssSpacing.XS))
            Text(
                text = "已读入 ${ByteFormat.format(progress?.bytesDone ?: 0L)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(AbyssSpacing.S))
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("取消")
            }
        }

        is UiState.Error -> AbyssCard {
            Banner(tone = ChipTone.ERROR, title = "创建未完成", message = state.message)
            Spacer(Modifier.size(AbyssSpacing.S))
            Button(onClick = onStart, enabled = hasSources && !awaitingSave, modifier = Modifier.fillMaxWidth()) {
                Text("重试")
            }
        }

        is UiState.Data -> AbyssCard {
            val outcome = state.value
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(AbyssSpacing.S))
                StatusChip(text = "创建完成", tone = ChipTone.OK)
            }
            Spacer(Modifier.size(AbyssSpacing.XS))
            InfoRow(label = "成品", value = outcome.name ?: "已保存到所选位置")
            InfoRow(label = "成品体积", value = ByteFormat.format(outcome.bytes))
            InfoRow(label = "文件数", value = "${outcome.fileCount}")
        }
    }
}

/** N-PWV-001：指纹计算挂在调用处（blocking IO 需在 IO 协程内完成）。 */
private fun withIOFingerprint(loaded: LoadedArchive): String =
    ArchiveVault.fingerprint(loaded.source)

/** N-PWV-001：密码库管理卡（条目列表 + 单条删除；密码明文不回显）。 */
@Composable
private fun VaultManageCard(
    vault: ArchiveVault.VaultStore?,
    onEntryDeleted: (String) -> Unit,
) {
    val store = vault ?: return
    val entries = remember { store.snapshot() }.toMutableStateList()
    if (entries.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = "密码库（Keystore 加密，${entries.size} 条）",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        entries.forEach { entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.archiveName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${entry.fingerprint.take(12)}…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                TextButton(onClick = {
                    onEntryDeleted(entry.fingerprint)
                    entries.remove(entry)
                }) { Text("删除", color = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}
