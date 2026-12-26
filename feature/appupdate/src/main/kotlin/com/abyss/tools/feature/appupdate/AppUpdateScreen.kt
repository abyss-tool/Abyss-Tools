package com.abyss.tools.feature.appupdate

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.update.ApkInstallGateway
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 已装应用的展示信息（应用选择器与签名基线说明共用）。 */
data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val isSystem: Boolean,
)

/** 应用选择器的发起方：添加跟踪源时选择，或为既有跟踪源更换关联。 */
sealed interface AppPickerTarget {
    data object ForNewSource : AppPickerTarget
    data class ForSource(val key: String) : AppPickerTarget
}

/** 一次「检查更新」的产物：Release 数据 + 可比对时的版本判定。 */
data class ReleaseCheck(
    /** Release 数据的实际来源仓库（仓库改名时为跳转后的新名），资产归属按它校验。 */
    val source: SourceRef,
    val release: GitHubRelease,
    val installedVersionName: String?,
    /** null = 没有可比对的已装版本（未关联或已卸载）。 */
    val verdict: VersionVerdict?,
)

/** 读取单个已装应用；未安装返回 null（页面如实显示「应用未安装」）。 */
private fun readInstalledApp(pm: PackageManager, packageName: String?): InstalledAppInfo? {
    if (packageName == null || !SourceRef.isValidPackageName(packageName)) return null
    return try {
        val info = pm.getPackageInfo(packageName, 0)
        val appInfo = pm.getApplicationInfo(packageName, 0)
        // loadLabel 官方文档明示可能抛异常：失败退回包名，不因标签资源损坏丢掉整个应用
        val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(packageName)
        InstalledAppInfo(
            packageName = packageName,
            label = label,
            versionName = info.versionName,
            isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
        )
    } catch (_e: PackageManager.NameNotFoundException) {
        null
    }
}

/** 已装应用列表（IO 线程调用）。 */
private fun loadInstalledApps(pm: PackageManager): List<InstalledAppInfo> =
    pm.getInstalledPackages(0)
        .map { readInstalledApp(pm, it.packageName) }
        .filterNotNull()
        .sortedWith(compareBy({ it.isSystem }, { it.label.lowercase() }, { it.packageName }))

/**
 * 应用更新跟踪器 —— 从 GitHub Releases 直接获取已装应用的更新（对标 Obtainium 的
 * GitHub 源子集）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 只支持 GitHub Releases 源，其它托管平台与商店不在范围；
 *  - 版本先后只在两侧都是语义化版本时自动判定，否则并列展示两个版本号请用户判断；
 *  - 一键安装只在「已关联应用 + 包名一致 + 签名证书指纹完全一致」时放行，
 *    最终仍由系统安装器向用户确认；
 *  - 检查更新由用户手动触发（GitHub 匿名接口每小时 60 次，不做后台轮询与通知）。
 *
 * 数据纪律：跟踪清单 / 检查结果 / 已装应用列表全部走 UiState 三态；网络出口
 * `Result → toUiState()`。安装通道复用 [ApkInstallGateway]。
 */
@Composable
fun AppUpdateScreen(
    installGateway: ApkInstallGateway,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pm = remember { context.packageManager }
    val storeFile = remember { File(context.filesDir, "appupdate/sources.json") }
    val api = remember { GitHubReleaseApi() }
    val installer = remember { AppUpdateInstaller(pm, api, installGateway, context.cacheDir) }

    var sources by remember { mutableStateOf<UiState<List<TrackedSource>>>(UiState.Loading) }
    var installedInfos by remember { mutableStateOf<Map<String, InstalledAppInfo?>>(emptyMap()) }
    var checks by remember { mutableStateOf<Map<String, UiState<ReleaseCheck>>>(emptyMap()) }
    var checkErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var checking by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedAssets by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var installKey by remember { mutableStateOf<String?>(null) }
    var installBusy by remember { mutableStateOf(false) }
    var installState by remember { mutableStateOf<UiState<InstallStage>>(UiState.Loading) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var needsInstallPermission by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var addInput by remember { mutableStateOf("") }
    var addPickedApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var addError by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var removeTarget by remember { mutableStateOf<TrackedSource?>(null) }
    var pickerTarget by remember { mutableStateOf<AppPickerTarget?>(null) }
    var apps by remember { mutableStateOf<UiState<List<InstalledAppInfo>>>(UiState.Loading) }

    val currentSources: List<TrackedSource> = (sources as? UiState.Data)?.value.orEmpty()

    fun refreshInstalledInfos(list: List<TrackedSource> = currentSources) {
        scope.launch {
            val infos = withContext(Dispatchers.IO) {
                list.associate { it.key to readInstalledApp(pm, it.packageName) }
            }
            installedInfos = infos
        }
    }

    fun loadSources() {
        sources = UiState.Loading
        scope.launch {
            val loaded: Result<Pair<List<TrackedSource>, Map<String, InstalledAppInfo?>>> = runCatching {
                withContext(Dispatchers.IO) {
                    val list = TrackedStore.load(storeFile).getOrThrow()
                    list to list.associate { it.key to readInstalledApp(pm, it.packageName) }
                }
            }
            loaded.fold(
                onSuccess = { (list, infos) ->
                    sources = UiState.Data(list)
                    installedInfos = infos
                },
                onFailure = { e -> sources = UiState.Error(e.message ?: "读取跟踪清单失败") },
            )
        }
    }

    /** 落盘成功才更新页面状态；失败则报错并回读磁盘，内存与文件不漂移。 */
    fun persist(next: List<TrackedSource>) {
        scope.launch {
            withContext(Dispatchers.IO) { TrackedStore.save(storeFile, next) }.fold(
                onSuccess = {
                    sources = UiState.Data(next)
                    val removed = currentSources.filter { s -> next.none { it.key == s.key } }
                    checks = checks.filterKeys { key -> removed.none { it.key == key } }
                    checkErrors = checkErrors.filterKeys { key -> removed.none { it.key == key } }
                    refreshInstalledInfos(next)
                },
                onFailure = { e ->
                    pageError = "保存跟踪清单失败：${e.message ?: "未知错误"}（已恢复为磁盘上的清单）"
                    loadSources()
                },
            )
        }
    }

    fun check(tracked: TrackedSource) {
        val key = tracked.key
        if (key in checking) return
        checking = checking + key
        if (checks[key] !is UiState.Data) checks = checks + (key to UiState.Loading)
        scope.launch {
            val outcome: UiState<ReleaseCheck> = runCatching {
                val fetched = withContext(Dispatchers.IO) { api.fetchLatestRelease(tracked.source) }
                val installed = withContext(Dispatchers.IO) { readInstalledApp(pm, tracked.packageName) }
                ReleaseCheck(
                    source = fetched.source,
                    release = fetched.release,
                    installedVersionName = installed?.versionName,
                    verdict = installed?.versionName?.let { VersionJudge.evaluate(it, fetched.release.tagName) },
                )
            }.toUiState()
            val previous = checks[key]
            // 已有真实数据时保留旧数据，失败以横幅呈现；没有数据时才整体进入 Error 态
            checks = checks + (
                key to if (outcome is UiState.Data || previous !is UiState.Data) outcome else previous
                )
            checkErrors = if (outcome is UiState.Error) checkErrors + (key to outcome.message) else checkErrors - key
            checking = checking - key
            if (outcome is UiState.Data) {
                selectedAssets = selectedAssets +
                    (key to (ReleaseAssetSelector.pick(outcome.value.release.assets)?.name ?: ""))
            }
        }
    }

    fun downloadAndInstall(tracked: TrackedSource, releaseCheck: ReleaseCheck, asset: ReleaseAsset) {
        // 防重入只看「是否正在安装」：失败后结果仍挂在本卡片上，重试必须能再次发起
        if (installBusy) return
        if (!pm.canRequestPackageInstalls()) {
            needsInstallPermission = true
            return
        }
        installKey = tracked.key
        installBusy = true
        installState = UiState.Loading
        scope.launch {
            // 安装结果以 Result 返回、阶段经 onStage 回调上报：成功时最后一次回调已把状态
            // 置为 Done，这里只需在失败时用错误态覆盖
            val outcome = withContext(Dispatchers.IO) {
                installer.install(
                    anchor = releaseCheck.source,
                    tracked = tracked,
                    asset = asset,
                    onStage = { stage -> installState = UiState.Data(stage) },
                    isCancelled = { !isActive },
                )
            }.toUiState()
            installBusy = false
            if (outcome is UiState.Error) installState = UiState.Error(outcome.message)
            if (outcome is UiState.Data) {
                // 已装版本已变化：刷新基线并复查，让版本判定与实际一致
                refreshInstalledInfos()
                check(tracked)
            }
        }
    }

    fun openReleasePage(url: String) {
        if (!GitHubReleasePolicy.isReleasePageUrl(url)) {
            pageError = "发布页地址不在 GitHub 网页域内，已拒绝打开"
            return
        }
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { e -> pageError = "无法打开发布页：${e.message ?: "没有可打开网页的应用"}" }
    }

    fun openInstallSourcesSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
            )
        }.onFailure { e -> pageError = "无法打开「安装未知应用」设置页：${e.message ?: "未知错误"}" }
    }

    fun loadApps() {
        apps = UiState.Loading
        scope.launch {
            apps = runCatching { withContext(Dispatchers.IO) { loadInstalledApps(pm) } }.toUiState()
        }
    }

    LaunchedEffect(Unit) { loadSources() }
    LaunchedEffect(pickerTarget) {
        if (pickerTarget != null && apps !is UiState.Data) loadApps()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppUpdateHeader(title = "应用更新跟踪", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "scope-note") { ScopeNote() }

            pageError?.let { message ->
                item(key = "page-error") {
                    WarnBanner(message = message, actionLabel = "知道了", onAction = { pageError = null })
                }
            }

            if (needsInstallPermission) {
                item(key = "install-permission") {
                    InstallPermissionBanner(
                        onOpenSettings = {
                            needsInstallPermission = false
                            openInstallSourcesSettings()
                        },
                        onDismiss = { needsInstallPermission = false },
                    )
                }
            }

            when (val state = sources) {
                UiState.Loading -> item(key = "loading") {
                    LoadingState(message = "正在读取跟踪清单…")
                }

                is UiState.Error -> item(key = "store-error") {
                    ErrorState(
                        message = "跟踪清单读取失败：${state.message}",
                        onRetry = { loadSources() },
                    )
                    Button(
                        onClick = { confirmReset = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    ) { Text("重置跟踪清单") }
                }

                is UiState.Data -> {
                    if (state.value.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                title = "还没有跟踪任何应用",
                                message = "添加 GitHub 仓库并关联已装应用后，即可在这里检查并安装更新",
                            )
                        }
                    }
                    items(state.value, key = { it.key }) { tracked ->
                        val key = tracked.key
                        TrackedSourceCard(
                            tracked = tracked,
                            installed = installedInfos[key],
                            check = checks[key],
                            checkError = checkErrors[key],
                            checking = key in checking,
                            selectedAssetName = selectedAssets[key],
                            installState = if (installKey == key) installState else null,
                            onCheck = { check(tracked) },
                            onRemove = { removeTarget = tracked },
                            onPickApp = { pickerTarget = AppPickerTarget.ForSource(key) },
                            onSelectAsset = { name -> selectedAssets = selectedAssets + (key to name) },
                            onInstall = { releaseCheck, asset -> downloadAndInstall(tracked, releaseCheck, asset) },
                            onDismissInstall = { installKey = null },
                            onOpenReleasePage = ::openReleasePage,
                        )
                    }
                }
            }

            if (sources is UiState.Data) {
                item(key = "add") {
                    Button(
                        onClick = { showAdd = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("添加跟踪源")
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddSourceDialog(
            input = addInput,
            pickedApp = addPickedApp,
            error = addError,
            onInput = { addInput = it },
            onPickApp = { pickerTarget = AppPickerTarget.ForNewSource },
            onConfirm = {
                val ref = SourceRef.parse(addInput).getOrNull() ?: return@AddSourceDialog
                val next = TrackedStore.add(currentSources, TrackedSource(ref, addPickedApp?.packageName))
                next.fold(
                    onSuccess = {
                        showAdd = false
                        addInput = ""
                        addPickedApp = null
                        addError = null
                        persist(it)
                    },
                    onFailure = { e -> addError = e.message ?: "添加失败" },
                )
            },
            onDismiss = {
                showAdd = false
                addError = null
            },
        )
    }

    removeTarget?.let { target ->
        ConfirmDialog(
            title = "移除跟踪",
            message = "移除后不再跟踪 ${target.source.slug}，已装的应用不受影响",
            confirmLabel = "移除",
            onConfirm = {
                removeTarget = null
                persist(TrackedStore.remove(currentSources, target.key))
            },
            onDismiss = { removeTarget = null },
        )
    }

    if (confirmReset) {
        ConfirmDialog(
            title = "重置跟踪清单",
            message = "清单文件已损坏，重置会清空全部跟踪源并覆盖原文件",
            confirmLabel = "重置",
            onConfirm = {
                confirmReset = false
                persist(emptyList())
            },
            onDismiss = { confirmReset = false },
        )
    }

    pickerTarget?.let { target ->
        AppPickerDialog(
            apps = apps,
            onRetry = { loadApps() },
            onPick = { app ->
                when (target) {
                    AppPickerTarget.ForNewSource -> addPickedApp = app
                    is AppPickerTarget.ForSource -> {
                        // 签名基线换了，旧的版本判定随之失效
                        checks = checks - target.key
                        checkErrors = checkErrors - target.key
                        persist(TrackedStore.link(currentSources, target.key, app.packageName))
                    }
                }
                pickerTarget = null
            },
            onDismiss = { pickerTarget = null },
        )
    }
}

// ── 页头 ──────────────────────────────────────────────────────────────

@Composable
private fun AppUpdateHeader(title: String, onBack: () -> Unit) {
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

// ── 通用小件 ──────────────────────────────────────────────────────────

/** 能力边界声明（常驻，不随加载状态消失）。 */
@Composable
private fun ScopeNote() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.INFO.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = "只支持 GitHub Releases 源，检查更新由你手动触发",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "安装前会核对包名与签名证书，与已装应用不一致时拒绝安装",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 警示横幅：人话原因 + 可选动作（失败必须上屏，SHL-009 V2）。 */
@Composable
private fun WarnBanner(message: String, actionLabel: String?, onAction: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** 「安装未知应用」未授权：指路系统设置页。 */
@Composable
private fun InstallPermissionBanner(onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = "安装需要「安装未知应用」授权，授权后回到本页重新点击下载并安装",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            TextButton(onClick = onOpenSettings) { Text("去授权") }
            TextButton(onClick = onDismiss) { Text("稍后") }
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

// ── 跟踪源卡片 ────────────────────────────────────────────────────────

@Composable
private fun TrackedSourceCard(
    tracked: TrackedSource,
    installed: InstalledAppInfo?,
    check: UiState<ReleaseCheck>?,
    checkError: String?,
    checking: Boolean,
    selectedAssetName: String?,
    installState: UiState<InstallStage>?,
    onCheck: () -> Unit,
    onRemove: () -> Unit,
    onPickApp: () -> Unit,
    onSelectAsset: (String) -> Unit,
    onInstall: (ReleaseCheck, ReleaseAsset) -> Unit,
    onDismissInstall: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tracked.source.slug,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onCheck, enabled = !checking) {
                if (checking) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "检查更新")
                }
            }
            IconButton(onClick = onRemove) {
                Icon(imageVector = Icons.Rounded.Delete, contentDescription = "移除跟踪")
            }
        }

        AppAssociationRow(installed = installed, packageName = tracked.packageName, onPickApp = onPickApp)

        checkError?.let { error ->
            Spacer(Modifier.size(8.dp))
            WarnBanner(
                message = "检查更新失败：$error",
                actionLabel = "重试",
                onAction = onCheck,
            )
        }

        when (check) {
            null -> {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "尚未检查，点击右上角按钮获取最新 Release",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            UiState.Loading -> {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "正在获取 GitHub 最新 Release…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            is UiState.Error -> ErrorState(
                message = "检查更新失败：${check.message}",
                onRetry = onCheck,
            )

            is UiState.Data -> ReleasePanel(
                check = check.value,
                installed = installed,
                selectedAssetName = selectedAssetName,
                installState = installState,
                onSelectAsset = onSelectAsset,
                onInstall = onInstall,
                onDismissInstall = onDismissInstall,
                onOpenReleasePage = onOpenReleasePage,
            )
        }
    }
}

/** 已关联应用的说明行：有基线 / 未关联 / 已卸载三种事实如实呈现。 */
@Composable
private fun AppAssociationRow(installed: InstalledAppInfo?, packageName: String?, onPickApp: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            val headline = when {
                packageName == null -> "未关联已装应用"
                installed == null -> "关联的应用已卸载：$packageName"
                else -> installed.label
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = when {
                packageName == null -> "只能查看 Release 信息，不提供一键安装"
                installed == null -> "没有签名基线可比对，不提供一键安装"
                else -> buildString {
                    append(installed.packageName)
                    installed.versionName?.let { append(" · 已装 ").append(it) }
                }
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onPickApp) { Text(if (packageName == null) "选择应用" else "更换") }
    }
}

// ── Release 面板 ──────────────────────────────────────────────────────

@Composable
private fun ReleasePanel(
    check: ReleaseCheck,
    installed: InstalledAppInfo?,
    selectedAssetName: String?,
    installState: UiState<InstallStage>?,
    onSelectAsset: (String) -> Unit,
    onInstall: (ReleaseCheck, ReleaseAsset) -> Unit,
    onDismissInstall: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
) {
    val release = check.release
    // 选择收弹层：安装包单选从横滚 chips 收进弹层，页面只留摘要行
    var showAssetSheet by remember { mutableStateOf(false) }
    Spacer(Modifier.size(8.dp))
    HorizontalDivider()
    Spacer(Modifier.size(8.dp))

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = release.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(8.dp))
        StatusChip(text = AppUpdateFormat.verdictLabel(check.verdict), tone = verdictTone(check.verdict))
    }

    InfoLine(label = "最新版本", value = release.tagName)
    val published = GitHubReleaseParser.formatPublishedAt(release.publishedAt)
    if (published.isNotEmpty()) {
        InfoLine(label = "发布时间", value = published)
    }
    if (check.installedVersionName != null) {
        InfoLine(label = "已装版本", value = check.installedVersionName)
    }

    val manual = check.verdict as? VersionVerdict.NeedsManualCheck
    if (manual != null) {
        Text(
            text = "${AppUpdateFormat.manualCheckReason(manual)}，无法自动判断先后，请对照上面两个版本自行决定",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    TextButton(onClick = { onOpenReleasePage(release.htmlUrl) }) { Text("在浏览器打开发布页") }

    val apkAssets = ReleaseAssetSelector.rank(release.assets).filter { ReleaseAssetSelector.isApk(it.name) }
    if (apkAssets.isEmpty()) {
        Text(
            text = "该 Release 没有提供 APK 附件，请打开发布页查看其它形式的安装包",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    val selected = apkAssets.firstOrNull { it.name == selectedAssetName } ?: apkAssets.first()

    // 配置摘要行：当前安装包一句话 + 展开箭头（点击进弹层）
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable { showAssetSheet = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "安装包",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "已选 ${assetChipLabel(selected)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "打开安装包选择",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Text(
        text = assetSummary(selected),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    InstallPanel(
        asset = selected,
        canInstall = installed != null,
        state = installState,
        onInstall = { onInstall(check, selected) },
        onDismiss = onDismissInstall,
    )

    val notes = GitHubReleaseParser.shortenBody(release.body)
    if (notes.isNotEmpty()) {
        Spacer(Modifier.size(8.dp))
        Text(
            text = "更新说明（纯文本，已截断长文）",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = notes,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    if (showAssetSheet) {
        ReleaseAssetSheet(
            assets = apkAssets,
            selectedAssetName = selectedAssetName,
            onSelect = { assetName ->
                showAssetSheet = false
                onSelectAsset(assetName)
            },
            onDismiss = { showAssetSheet = false },
        )
    }
}

/** 安装包选择弹层：APK 资产单选列表（点选即定并关闭，页面摘要行回显当前项）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReleaseAssetSheet(
    assets: List<ReleaseAsset>,
    selectedAssetName: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "选择安装包",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "共 ${assets.size} 个 APK · 点选后回页面安装",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(assets) { asset ->
                    val selected = asset.name == selectedAssetName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                },
                            )
                            .clickable { onSelect(asset.name) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = assetChipLabel(asset),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = asset.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selected) {
                            StatusChip(text = "当前", tone = ChipTone.INFO)
                        }
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    }
}

private fun verdictTone(verdict: VersionVerdict?): ChipTone = when (verdict) {
    null -> ChipTone.NEUTRAL
    is VersionVerdict.Decided -> when (verdict.relation) {
        VersionVerdict.Relation.UPDATE_AVAILABLE -> ChipTone.INFO
        VersionVerdict.Relation.UP_TO_DATE -> ChipTone.OK
        VersionVerdict.Relation.INSTALLED_NEWER -> ChipTone.NEUTRAL
    }
    is VersionVerdict.NeedsManualCheck -> ChipTone.WARN
}

private fun assetChipLabel(asset: ReleaseAsset): String =
    ReleaseAssetSelector.abiOf(asset.name).let { abi ->
        if (abi == ReleaseAssetSelector.Abi.UNKNOWN) asset.name else "${abi.label} · ${AppUpdateFormat.formatBytes(asset.sizeBytes)}"
    }

private fun assetSummary(asset: ReleaseAsset): String {
    val digestNote = if (asset.sha256 == null) "GitHub 未提供摘要，安装前仅核对签名证书" else "下载后校验 SHA-256"
    return "${asset.name} · ${AppUpdateFormat.formatBytes(asset.sizeBytes)} · $digestNote"
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

// ── 安装面板 ──────────────────────────────────────────────────────────

@Composable
private fun InstallPanel(
    asset: ReleaseAsset,
    canInstall: Boolean,
    state: UiState<InstallStage>?,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (state) {
        null -> {
            Button(onClick = onInstall, enabled = canInstall) {
                Text("下载并安装")
            }
            if (!canInstall) {
                Text(
                    text = "需要已关联且已安装的应用作为签名基线，才能一键安装",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        UiState.Loading -> Text(
            text = "正在准备下载…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        is UiState.Error -> {
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(onClick = onInstall) { Text("重试") }
        }

        is UiState.Data -> {
            val stage = state.value
            if (stage is InstallStage.Downloading) {
                val fraction = if (stage.totalBytes > 0) {
                    (stage.receivedBytes.toFloat() / stage.totalBytes).coerceIn(0f, 1f)
                } else {
                    null
                }
                AbyssWavyProgress(modifier = Modifier.fillMaxWidth(), progress = fraction?.let { { it } })
            }
            Text(
                text = AppUpdateFormat.stageLabel(stage),
                style = MaterialTheme.typography.bodySmall,
                color = if (stage is InstallStage.Done) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (stage is InstallStage.Done) {
                // 安装已结束：这里只收起结果，不能再触发一次安装
                TextButton(onClick = onDismiss) { Text("知道了") }
            }
        }
    }
}

// ── 对话框 ────────────────────────────────────────────────────────────

@Composable
private fun AddSourceDialog(
    input: String,
    pickedApp: InstalledAppInfo?,
    error: String?,
    onInput: (String) -> Unit,
    onPickApp: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 输入即校验：确认按钮只在地址合法时可用；不合法时把人话原因显示在输入框下方。
    // 空输入不算错误（刚打开对话框时不应该一片红）。
    val parsed = remember(input) { SourceRef.parse(input) }
    val inputProblem = if (input.isBlank()) null else parsed.exceptionOrNull()?.message
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加跟踪源") },
        text = {
            Column {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInput,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("GitHub 仓库") },
                    placeholder = { Text("owner/repo 或仓库网址") },
                    supportingText = {
                        if (inputProblem != null) Text(inputProblem)
                    },
                    isError = inputProblem != null,
                    singleLine = true,
                )
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "关联已装应用（可选）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = pickedApp?.let { "${it.label} · ${it.packageName}" } ?: "未选择时只能查看 Release 信息",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onPickApp) { Text(if (pickedApp == null) "选择" else "更换") }
                }
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = input.isNotBlank() && parsed.isSuccess) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class) // FilterChip：material3 实验标记按需 OptIn
@Composable
private fun AppPickerDialog(
    apps: UiState<List<InstalledAppInfo>>,
    onRetry: () -> Unit,
    onPick: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var includeSystem by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择要关联的应用") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("按名称或包名过滤") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                    },
                    singleLine = true,
                )
                FilterChip(
                    selected = includeSystem,
                    onClick = { includeSystem = !includeSystem },
                    label = { Text("含系统应用") },
                )
                when (apps) {
                    UiState.Loading -> LoadingState(message = "正在读取已装应用…")
                    is UiState.Error -> ErrorState(message = "读取已装应用失败：${apps.message}", onRetry = onRetry)
                    is UiState.Data -> {
                        val keyword = query.trim()
                        val visible = apps.value.filter { app ->
                            (includeSystem || !app.isSystem) &&
                                (keyword.isEmpty() || app.label.contains(keyword, true) ||
                                    app.packageName.contains(keyword, true))
                        }
                        if (visible.isEmpty()) {
                            Text(
                                text = "没有匹配的应用",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                                items(visible, key = { it.packageName }) { app ->
                                    HudListItem(
                                        headlineContent = { Text(app.label) },
                                        supportingContent = {
                                            Text("${app.packageName} · ${app.versionName ?: "版本未知"}")
                                        },
                                        modifier = Modifier.clickable { onPick(app) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
