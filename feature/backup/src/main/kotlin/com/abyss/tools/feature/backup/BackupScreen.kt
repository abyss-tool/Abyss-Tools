package com.abyss.tools.feature.backup

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// ── 屏幕侧常量（与 BackupEngine 的 zip 布局口径一致）──────────────────

/** APK 的标准 MIME。 */
internal const val APK_MIME = "application/vnd.android.package-archive"

/** zip 的标准 MIME（选择备份包 / 发布备份包共用）。 */
internal const val ZIP_MIME = "application/zip"

/** 公共下载目录下的子目录（MediaStore 相对路径 / 旧版公共目录共用名）。 */
internal const val BACKUP_DIR_NAME = "AbyssBackup"

/** FileProvider authority 约定（主壳已接线 filesDir/extracted/ 白名单路径）。 */
internal const val FILE_PROVIDER_AUTHORITY_SUFFIX = ".fileprovider"

// ── 屏幕侧数据模型（屏幕私有，不进引擎）──────────────────────────────

/** 已装应用行（APK 资料库列表用；icon 为引用语义 —— 一律以 packageName 为键）。 */
internal data class ApkEntry(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val sourceDir: String,
    val icon: Drawable?,
)

/** 一次成功的 APK 导出（uri：API 29+ 的 MediaStore 内容 Uri；file：旧版公共目录文件）。 */
internal data class ExportedApk(
    val packageName: String,
    val displayName: String,
    val uri: Uri?,
    val file: File?,
)

/** 已发布到下载库的备份包（zip）。 */
internal data class PublishedZip(
    val displayName: String,
    val sizeBytes: Long,
    val uri: Uri?,
    val file: File?,
)

/** 会话日志行（内存态，退出即清 —— 如实，不假装是持久历史）。 */
internal data class LogEntry(val timestamp: Long, val message: String)

/**
 * 备份迁移 —— 主壳内置级备份的诚实边界页。
 *
 * 能做（内置级）：APK 资料库（提取安装包归档）、主壳配置与插件清单包
 * （zip 导出）、恢复（ZipGuard 三道闸 + 暂存区合并，带回滚安全防护）。
 * 不能做（插件级，无 Root 系统边界）：应用私有数据 /data/data/&lt;pkg&gt;
 * 的完整抽取与跨设备迁移 —— 顶部边界卡如实告知，不装作在路线图内。
 *
 * 状态纪律：重活全部经 BackupEngine（内部强制 Dispatchers.IO）；
 * 按钮执行中一律置 busy 并禁用；失败内联 StatusChip(ERROR) 给人话
 * message，绝不静默；导出 / 备份 / 恢复的每个动作都进会话日志。
 */

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ── 资产盘点（null = 加载中）──────────────────────────────────
    var installedCount by remember { mutableStateOf<Int?>(null) }
    var pluginCount by remember { mutableStateOf<Int?>(null) }
    var blueprintCount by remember { mutableStateOf<Int?>(null) }

    // ── APK 资料库 ─────────────────────────────────────────────────
    var apps by remember { mutableStateOf<List<ApkEntry>>(emptyList()) }
    var appsLoading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    // ── APK 导出执行态 ─────────────────────────────────────────────
    var exportBusy by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf(0f) }
    var exported by remember { mutableStateOf<List<ExportedApk>>(emptyList()) }
    var exportError by remember { mutableStateOf<String?>(null) }

    // ── 配置与插件备份 ─────────────────────────────────────────────
    var backupBusy by remember { mutableStateOf(false) }
    var backupResult by remember { mutableStateOf<PublishedZip?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }

    // ── 恢复 ───────────────────────────────────────────────────────
    var restoreState by remember { mutableStateOf<UiState<BackupEngine.RestorePreview>?>(null) }
    var restoreBusy by remember { mutableStateOf(false) }
    var restoreReport by remember { mutableStateOf<BackupEngine.RestoreReport?>(null) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var pickedZip by remember { mutableStateOf<File?>(null) }

    // ── 会话日志（内存态，最新在前）────────────────────────────────
    val sessionLog = remember { mutableStateListOf<LogEntry>() }

    fun appendLog(message: String) {
        sessionLog.add(0, LogEntry(System.currentTimeMillis(), message))
    }

    // ── 盘点 + 应用列表加载（一次拉全量，IO 派发在 LaunchedEffect 内）──
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            // getInstalledPackages(0)：targetSdk 28（本仓钉死）不受 Android 11+
            // 包可见性过滤影响，flags=0 即全量 —— 与 spec 口径一致
            val installed = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
            installedCount = installed.size
            pluginCount = countPluginManifests(File(context.filesDir, "plugins"))
            blueprintCount = countBlueprintFiles(File(context.filesDir, "blueprints"))
            apps = installed
                .mapNotNull { packageInfo -> runCatching { packageInfo.toApkEntry(pm) }.getOrNull() }
                .filter { it.sourceDir.isNotBlank() }
                .sortedWith(compareBy({ it.label.lowercase(Locale.getDefault()) }, { it.packageName }))
            appsLoading = false
        }
    }

    // ── APK 导出（旧版 Android 公共目录写需运行时权限，qrcraft 同款闸门）──
    var pendingExport by remember { mutableStateOf<(() -> Unit)?>(null) }
    val writePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingExport
        pendingExport = null
        if (granted) {
            action?.invoke()
        } else {
            exportError = "未获存储写入权限 —— Android 9 及以下写公共下载目录需要它"
            appendLog("APK 导出未开始：缺存储写入权限（旧版 Android）")
        }
    }

    fun performExport() {
        if (exportBusy || selected.isEmpty()) return
        exportBusy = true
        exportError = null
        exportProgress = 0f
        exported = emptyList()
        scope.launch {
            val byPackage = apps.associateBy { it.packageName }
            val targets = selected.mapNotNull { byPackage[it] }
            if (targets.isEmpty()) {
                exportBusy = false
                return@launch
            }
            val results = mutableListOf<ExportedApk>()
            var ok = 0
            var fail = 0
            targets.forEachIndexed { index, entry ->
                val result = withContext(Dispatchers.IO) { exportApkToDownloads(context, entry) }
                result.fold(
                    onSuccess = { apk ->
                        results.add(apk)
                        ok++
                        appendLog("APK 导出成功：${apk.displayName}")
                    },
                    onFailure = { e ->
                        fail++
                        appendLog("APK 导出失败：${entry.label} —— ${e.message ?: e.javaClass.simpleName}")
                    },
                )
                exportProgress = (index + 1) / targets.size.toFloat()
            }
            exported = results
            appendLog("APK 导出完成：成功 $ok 个 / 失败 $fail 个（Download/$BACKUP_DIR_NAME）")
            exportBusy = false
        }
    }

    fun launchExport() {
        if (exportBusy || selected.isEmpty()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingExport = { performExport() }
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            performExport()
        }
    }

    // ── 配置与插件备份（引擎生成 → 发布到下载库）────────────────────
    fun performConfigBackup() {
        if (backupBusy) return
        backupBusy = true
        backupError = null
        scope.launch {
            val temp = File(File(context.cacheDir, "backup"), "config-backup.zip")
            // 引擎生成（IO）→ 发布（IO）：两级 Result 用 fold 串接（stdlib 的
            // Result 无 flatMap —— 不引额外扩展，保持依赖口径干净）
            val published: Result<PublishedZip> =
                BackupEngine.buildConfigBackup(context, temp).fold(
                    onSuccess = { built ->
                        withContext(Dispatchers.IO) { publishZipToDownloads(context, built) }
                    },
                    onFailure = { Result.failure(it) },
                )
            published.fold(
                onSuccess = { zip ->
                    backupResult = zip
                    appendLog(
                        "备份包已生成：${zip.displayName}" +
                            "（${Formatter.formatFileSize(context, zip.sizeBytes)}）",
                    )
                },
                onFailure = { e ->
                    backupError = e.message ?: e.javaClass.simpleName
                    appendLog("备份包生成失败：$backupError")
                },
            )
            backupBusy = false
        }
    }

    // ── 恢复：选择 → 拷贝进缓存 → 预校验 → 确认 → 执行 ──────────────
    fun performRestore() {
        val zip = pickedZip ?: return
        if (restoreBusy) return
        restoreBusy = true
        restoreError = null
        scope.launch {
            BackupEngine.restore(context, zip).fold(
                onSuccess = { report ->
                    restoreReport = report
                    restoreState = null
                    pickedZip = null
                    appendLog("恢复完成：写入 ${report.restoredFiles} 个文件 / 跳过 ${report.skippedFiles} 项")
                },
                onFailure = { e ->
                    restoreError = e.message ?: e.javaClass.simpleName
                    appendLog("恢复失败：$restoreError")
                },
            )
            restoreBusy = false
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult // 用户取消，保持安静
        restoreState = UiState.Loading
        restoreReport = null
        restoreError = null
        scope.launch {
            val temp = pickedZipFile(context)
            // SAF Uri → 缓存 File（IO）→ 引擎预校验（IO）：两级 Result 用 fold 串接
            val validated: Result<BackupEngine.RestorePreview> =
                withContext(Dispatchers.IO) { copyUriToCache(context, uri, temp) }.fold(
                    onSuccess = { file -> BackupEngine.validateForRestore(file) },
                    onFailure = { Result.failure(it) },
                )
            validated.fold(
                onSuccess = { preview ->
                    pickedZip = temp
                    restoreState = UiState.Data(preview)
                    appendLog("备份包校验通过：${preview.manifest.appVersion} / ${preview.fileCount} 个文件")
                },
                onFailure = { e ->
                    pickedZip = null
                    restoreState = UiState.Error(e.message ?: e.javaClass.simpleName, retryable = false)
                },
            )
        }
    }

    // ── 列表筛选 / 全选（口径：只对当前可见（搜索后）列表生效）──────
    val filtered = remember(apps, query) {
        if (query.isBlank()) {
            apps
        } else {
            apps.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
        }
    }
    val allFilteredSelected = remember(filtered, selected) {
        filtered.isNotEmpty() && filtered.all { it.packageName in selected }
    }

    fun toggleSelectAll() {
        selected = if (allFilteredSelected) emptySet() else filtered.map { it.packageName }.toSet()
    }

    // ── UI 树 ──────────────────────────────────────────────────────
    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        BackupHeader(title = "备份迁移", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") { HonestIntroCard() }

            item(key = "inventory-header") {
                SectionHeader(title = "资产盘点")
            }
            item(key = "inventory") {
                StatCardsRow(
                    installedCount = installedCount,
                    pluginCount = pluginCount,
                    blueprintCount = blueprintCount,
                )
            }

            item(key = "apk-header") {
                SectionHeader(
                    title = "APK 资料库",
                )
            }
            item(key = "apk-library") {
                ApkLibraryCard(
                    query = query,
                    onQueryChange = { query = it },
                    appsLoading = appsLoading,
                    filtered = filtered,
                    selected = selected,
                    onToggle = { packageName, checked ->
                        selected = if (checked) selected + packageName else selected - packageName
                    },
                    allSelected = allFilteredSelected,
                    exportBusy = exportBusy,
                    exportProgress = exportProgress,
                    exportError = exportError,
                    onExport = { launchExport() },
                    onToggleSelectAll = { toggleSelectAll() },
                )
            }
            if (exported.isNotEmpty()) {
                item(key = "apk-export-result") {
                    ExportResultCard(
                        exported = exported,
                        onShare = { apk ->
                            shareApk(context, apk).onFailure { e ->
                                appendLog("分享失败：${e.message ?: e.javaClass.simpleName}")
                            }
                        },
                    )
                }
            }

            item(key = "config-header") {
                SectionHeader(
                    title = "配置与插件备份",
                )
            }
            item(key = "config-backup") {
                ConfigBackupCard(
                    busy = backupBusy,
                    result = backupResult,
                    error = backupError,
                    onBuild = { performConfigBackup() },
                    onShare = { zip ->
                        shareZip(context, zip).onFailure { e ->
                            appendLog("分享失败：${e.message ?: e.javaClass.simpleName}")
                        }
                    },
                    onOpen = { zip ->
                        openZip(context, zip).onFailure { e ->
                            appendLog("打开失败：${e.message ?: e.javaClass.simpleName}")
                        }
                    },
                )
            }

            item(key = "restore-header") {
                SectionHeader(
                    title = "恢复",
                )
            }
            item(key = "restore") {
                RestoreCard(
                    state = restoreState,
                    report = restoreReport,
                    busy = restoreBusy,
                    error = restoreError,
                    onPick = { zipPicker.launch(arrayOf(ZIP_MIME)) },
                    onConfirm = { showRestoreDialog = true },
                )
            }

            item(key = "session-log") { SessionLogCard(sessionLog) }
        }
    }

    // 确认弹窗：预览在场才允许确认（fail-closed：没看清就不给恢复入口）
    val preview: BackupEngine.RestorePreview? = when (val state = restoreState) {
        is UiState.Data -> state.value
        else -> null
    }
    if (showRestoreDialog && preview != null) {
        RestoreConfirmDialog(
            preview = preview,
            onConfirm = {
                showRestoreDialog = false
                performRestore()
            },
            onDismiss = { showRestoreDialog = false },
        )
    }
}

// ── 通用小件 ────────────────────────────────────────────────────────

/** 页头（navhub 的 DetailHeader 是 internal 跨模块不可复用 —— 按 DetailBar 模式自写，视觉同构）。 */
