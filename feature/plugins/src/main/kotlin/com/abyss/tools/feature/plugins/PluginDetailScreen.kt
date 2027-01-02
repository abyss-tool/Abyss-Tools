// 插件详情页（安装状态机 / 数据安装 / 补丁通道 / 安装流）。N-ENG-012 拆分批自 PluginScreens.kt 迁出。
package com.abyss.tools.feature.plugins

import android.content.Intent
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import android.content.Context
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.glass.GlassBackdrop
import com.abyss.tools.core.plugin.PluginChannelClient
import com.abyss.tools.core.plugin.PluginIndex
import com.abyss.tools.core.plugin.PluginIndexEntry
import com.abyss.tools.core.plugin.PluginInstaller
import com.abyss.tools.core.plugin.PluginPatch
import com.abyss.tools.core.plugin.PluginPatchChannel
import com.abyss.tools.core.plugin.PluginRepository
import com.abyss.tools.core.update.PatchReport
import com.abyss.tools.plugin.api.PluginContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * N-EXP-006：安装前权限审阅的目标形态（数据层/APK层）。
 *
 * 放在文件顶层而非 Composable 内部，因为 Kotlin 不允许在局部作用域
 * 内声明 enum class（"Modifier 'enum' is not applicable to 'local class'"）。
 */
private enum class ReviewTarget { DATA, APK }

/**
 * 插件详情 —— 具体插件的安装 AP 流水线（APK / 数据双形态）与补丁更新通道。
 */
@Composable
fun PluginDetailScreen(
    pluginId: String,
    repository: PluginRepository,
    channelClient: PluginChannelClient,
    installer: PluginInstaller,
    backdrop: GlassBackdrop?,
    onBack: () -> Unit,
    onPluginsChanged: () -> Unit = {},
    /** 已安装插件的「进入插件页面」动作（宿主路由到真实功能页）。 */
    onEnterPlugin: (() -> Unit)? = null,
    /** 底部导航栏 + 手势区的让位（宿主壳按实际栏高传入）。 */
    bottomClearance: Dp = 0.dp,
) {
    // 列表页已拉到的索引先上屏（免白屏），后台仍重拉一次保证新鲜
    var indexState by remember {
        mutableStateOf<UiState<PluginIndex>>(repository.peekIndex()?.let { UiState.Data(it) } ?: UiState.Loading)
    }
    var retryKey by remember { mutableStateOf(0) }
    LaunchedEffect(retryKey) {
        if (repository.peekIndex() == null) indexState = UiState.Loading
        val fresh = repository.fetchIndex().toUiState()
        // 刷新失败且手头已有好快照：保留好快照（不把已渲染内容打回错误页）
        if (fresh is UiState.Data || indexState !is UiState.Data) indexState = fresh
    }

    when (val state = indexState) {
        is UiState.Loading -> Column(Modifier.fillMaxSize()) {
            DetailBar(title = "插件", onBack = onBack)
            LoadingState("正在拉取插件索引…", Modifier.fillMaxSize())
        }

        is UiState.Error -> Column(Modifier.fillMaxSize()) {
            DetailBar(title = "插件", onBack = onBack)
            ErrorState("索引拉取失败：${state.message}", Modifier.fillMaxSize()) { retryKey++ }
        }

        is UiState.Data -> {
            val entry = state.value.plugins.firstOrNull { it.id == pluginId }
            if (entry == null) {
                Column(Modifier.fillMaxSize()) {
                    DetailBar(title = pluginId, onBack = onBack)
                    // 索引中已下架 / 未登记的插件：本机若已装仍可管理
                    val local = remember { installer.installedManifest(pluginId) }
                    if (local != null) {
                        EmptyState(
                            title = "索引中不存在：$pluginId",
                            message = "该插件已从插件中心下架，但本机仍保留安装登记（卸载请见设置页清理）。",
                        )
                    } else {
                        ErrorState("索引中不存在插件：$pluginId", Modifier.fillMaxSize())
                    }
                }
            } else {
                PluginDetailContent(
                    entry = entry,
                    index = state.value,
                    channelClient = channelClient,
                    installer = installer,
                    backdrop = backdrop,
                    onBack = onBack,
                    onPluginsChanged = onPluginsChanged,
                    onEnterPlugin = onEnterPlugin,
                    bottomClearance = bottomClearance,
                )
            }
        }
    }
}

@Composable
private fun DetailBar(title: String, onBack: () -> Unit) {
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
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
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回")
            }
        }
    }
}

/** APK 安装流水线阶段（下载 → 校验 → 提交系统安装器 → 版本账本同步）。 */
private enum class InstallPhase {
    IDLE, DOWNLOADING, VERIFYING, INSTALLING, REGISTERING, DONE, FAILED,
}

/** 数据插件安装阶段（manifest 校验 → 原子落盘）。 */
private enum class DataInstallPhase { IDLE, WORKING, DONE, FAILED }

/** 插件补丁应用阶段（下载 → 校验 → 应用 → 回滚保护）。 */
private enum class PatchPhase { IDLE, DOWNLOADING, VERIFYING, APPLYING, DONE, FAILED }

@Composable
private fun PluginDetailContent(
    entry: PluginIndexEntry,
    index: PluginIndex,
    channelClient: PluginChannelClient,
    installer: PluginInstaller,
    backdrop: GlassBackdrop?,
    onBack: () -> Unit,
    onPluginsChanged: () -> Unit,
    onEnterPlugin: (() -> Unit)? = null,
    bottomClearance: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // ── 本机安装态（安装 / 卸载 / 补丁应用后重读）──────────────────────
    var localManifest by remember { mutableStateOf(installer.installedManifest(entry.id)) }
    val refreshLocal = {
        localManifest = installer.installedManifest(entry.id)
        onPluginsChanged()
    }

    // v0.11.22：安装后「进入插件页面」的两条路径 ——
    //  1) 数据层插件 + 宿主内置页（如深渊守护）→ onEnterPlugin 路由；
    //  2) 独立 APK 插件 → 从缓存 APK 解析包名后拉起插件自己的 Launcher。
    val cachedApk = remember(localManifest) { installer.cachedApkFile(entry) }
    // 包名优先取索引的 packageName（hub 0.5.0 起透传）；缓存 APK 只作旧索引兜底 ——
    // 此前只认缓存 APK，用户清理下载缓存后「打开插件应用」按钮会凭空消失。
    val apkPackage = entry.packageName ?: remember(cachedApk) {
        cachedApk?.let {
            runCatching {
                context.packageManager.getPackageArchiveInfo(it.path, 0)?.packageName
            }.getOrNull()
        }
    }
    val pluginLaunchIntent = remember(apkPackage) {
        apkPackage?.let { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)
                // N-APR-001 · D-2：拉起时附加外观修订号提示（仅白名单三引擎插件，
                // 16 hex 索引提示，不携带主题 JSON）。
                ?.also { intent -> PluginAppLauncher.attachAppearanceHint(intent, pkg) }
        }
    }

    // ── 补丁通道 ─────────────────────────────────────────────────────
    var channelState by remember {
        mutableStateOf<UiState<PluginPatchChannel>>(UiState.Loading)
    }
    val channelUrl = entry.patchChannel
        ?: AbyssChannels.pluginPatchChannel(entry.id)
    LaunchedEffect(entry.id) {
        channelState = channelClient.fetchPatchChannel(channelUrl).toUiState()
    }

    // ── APK 安装流水线状态机 ─────────────────────────────────────────
    var phase by remember { mutableStateOf(InstallPhase.IDLE) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var failure by remember { mutableStateOf<String?>(null) }

    // ── 「安装未知应用」权限 ─────────────────────────────────────────
    // 没有这项权限时，系统对本次安装会话只回一次「待用户操作」就把它丢弃，
    // 最终结果广播永远不会来，120 秒后以「安装超时」收场 —— 用户看到的就是
    // 「点了安装没反应」。所以先引导去系统设置开权限，回来后自动继续安装。
    var installPermissionGranted by remember { mutableStateOf(unknownSourcesAllowed(context)) }
    var awaitingInstallPermission by remember { mutableStateOf(false) }

    val startInstall: () -> Unit = {
        if (phase != InstallPhase.DOWNLOADING && phase != InstallPhase.VERIFYING &&
            phase != InstallPhase.INSTALLING && phase != InstallPhase.REGISTERING
        ) {
            if (!unknownSourcesAllowed(context)) {
                awaitingInstallPermission = true
                installPermissionGranted = false
                openUnknownSourcesSettings(context)
            } else {
                phase = InstallPhase.DOWNLOADING
                failure = null
                scope.launch {
                    // v0.3.0：一条龙安装（下载 → 校验 → 系统安装器 → 版本账本同步）
                    installer.installApkPlugin(
                        entry,
                        onProgress = { read, total ->
                            progress = if (total > 0) read.toFloat() / total else -1f
                        },
                        onPhase = { p ->
                            phase = when (p) {
                                PluginInstaller.ApkPipelinePhase.DOWNLOADING -> InstallPhase.DOWNLOADING
                                PluginInstaller.ApkPipelinePhase.VERIFYING -> InstallPhase.VERIFYING
                                PluginInstaller.ApkPipelinePhase.INSTALLING -> InstallPhase.INSTALLING
                                PluginInstaller.ApkPipelinePhase.REGISTERING -> InstallPhase.REGISTERING
                            }
                        },
                    ).onSuccess {
                        phase = InstallPhase.DONE
                        refreshLocal()
                    }.onFailure {
                        phase = InstallPhase.FAILED
                        failure = it.message ?: "安装失败"
                    }
                }
            }
        }
    }

    // 从系统设置回来：权限已开且之前是因此中断的 → 自动开始安装；没开则如实保持提示
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = unknownSourcesAllowed(context)
                installPermissionGranted = granted
                if (granted && awaitingInstallPermission) {
                    awaitingInstallPermission = false
                    startInstall()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ── 数据插件安装状态机（manifest 校验 + 原子落盘）──────────────────
    var dataPhase by remember { mutableStateOf(DataInstallPhase.IDLE) }
    var dataFailure by remember { mutableStateOf<String?>(null) }
    val startDataInstall: () -> Unit = {
        if (dataPhase != DataInstallPhase.WORKING) {
            dataPhase = DataInstallPhase.WORKING
            dataFailure = null
            scope.launch {
                val result = withContext(Dispatchers.IO) { installer.installDataPlugin(entry) }
                result
                    .onSuccess {
                        dataPhase = DataInstallPhase.DONE
                        refreshLocal()
                    }
                    .onFailure {
                        dataPhase = DataInstallPhase.FAILED
                        dataFailure = it.message ?: "安装失败"
                    }
            }
        }
    }

    // ── 卸载 ─────────────────────────────────────────────────────────
    var uninstallConfirm by remember { mutableStateOf(false) }
    val doUninstall: () -> Unit = {
        uninstallConfirm = false
        scope.launch {
            withContext(Dispatchers.IO) { installer.uninstall(entry.id) }
            refreshLocal()
        }
    }

    // ── 补丁应用状态机（下载 → 校验 → 应用 → 结果报告）─────────────────
    var patchPhase by remember { mutableStateOf(PatchPhase.IDLE) }
    var patchProgress by remember { mutableFloatStateOf(-1f) }
    var patchFailure by remember { mutableStateOf<String?>(null) }
    var patchReport by remember { mutableStateOf<PatchReport?>(null) }

    // ── 安装前权限审阅（N-EXP-006 FR-004：未审阅不允许一键安装）───────
    // null = 对话框关闭；DATA/APK = 针对数据层/APK层安装进行审阅。
    var reviewFor by remember { mutableStateOf<ReviewTarget?>(null) }
    val onReviewConfirm: () -> Unit = {
        when (reviewFor) {
            ReviewTarget.DATA -> startDataInstall()
            ReviewTarget.APK -> startInstall()
            null -> Unit
        }
        reviewFor = null
    }
    val requestReview: (ReviewTarget) -> Unit = { target -> reviewFor = target }

    val applyPatch: (PluginPatch) -> Unit = { patch ->
        if (patchPhase != PatchPhase.DOWNLOADING && patchPhase != PatchPhase.VERIFYING &&
            patchPhase != PatchPhase.APPLYING
        ) {
            patchPhase = PatchPhase.DOWNLOADING
            patchFailure = null
            patchReport = null
            scope.launch {
                installer.downloadPatch(entry.id, patch) { read, total ->
                    patchProgress = if (total > 0) read.toFloat() / total else -1f
                }.onSuccess { file ->
                    patchPhase = PatchPhase.VERIFYING
                    // NB-23：全文件 SHA-256 哈希是重 IO —— 必须在 IO 线程
                    // （与下方 applyDataPatch 同款），此前在主线程逐字节
                    // 读整个补丁包（多 MB 时可感知卡顿）。
                    val verified = withContext(Dispatchers.IO) { installer.verifyPatch(patch, file) }
                    if (!verified) {
                        patchPhase = PatchPhase.FAILED
                        patchFailure = "SHA-256 校验失败 —— 拒绝应用（fail-closed）"
                    } else {
                        patchPhase = PatchPhase.APPLYING
                        val applied = withContext(Dispatchers.IO) {
                            runCatching { installer.applyDataPatch(entry.id, file) }
                        }
                        applied
                            .onSuccess { report ->
                                patchPhase = PatchPhase.DONE
                                patchReport = report
                                refreshLocal()
                            }
                            .onFailure {
                                patchPhase = PatchPhase.FAILED
                                patchFailure = it.message ?: "补丁应用失败（已回滚）"
                            }
                    }
                }.onFailure {
                    patchPhase = PatchPhase.FAILED
                    patchFailure = it.message ?: "补丁下载失败"
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        DetailBar(title = pluginDisplayName(entry.id, entry.name), onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp,
                end = 20.dp,
                // 底部让位：安装按钮等信息此前会被窄屏的悬浮底栏盖住，够不着
                bottom = bottomClearance + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── Hero（液态玻璃，采样主内容）────────────────────────────
            item {
                AbyssGlassSurface(
                    backdrop = backdrop,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                            Spacer(Modifier.size(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = pluginDisplayName(entry.id, entry.name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = entry.id,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.size(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusChip("通道 v${entry.version}", ChipTone.OK)
                            StatusChip(categoryLabel(entry.category), ChipTone.INFO)
                            if (localManifest != null) {
                                StatusChip("本机 v${localManifest!!.version}", ChipTone.OK)
                            } else {
                                StatusChip("未安装", ChipTone.WARN)
                            }
                        }
                    }
                }
            }

            // ── 描述 ─────────────────────────────────────────────────
            // UI-001：entry.summary 通道字段保留在 PluginIndexEntry（渠道
            // 数据契约不动），但插件卡片不再渲染描述段。

            // ── 安装（AP：数据框架 + APK 双形态）───────────────────────
            item {
                InfoCard(title = "安装插件（AP）") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // 数据层安装（真实可用：manifest 原子落盘 + 版本账本）
                        // N-EXP-006 FR-004：未审阅不允许一键静默安装，点击按钮
                        // 先走权限审阅对话框，用户勾选确认后才真正启动安装管线。
                        DataInstallUi(
                            phase = dataPhase,
                            failure = dataFailure,
                            installed = localManifest != null,
                            onInstall = { requestReview(ReviewTarget.DATA) },
                            onRetry = startDataInstall,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        // APK 层安装（资产发布后全链路生效）
                        InstallFlowUi(
                            phase = phase,
                            progress = progress,
                            failure = failure,
                            apkPublished = entry.apk != null,
                            permissionMissing = !installPermissionGranted,
                            onOpenInstallPermission = {
                                awaitingInstallPermission = true
                                openUnknownSourcesSettings(context)
                            },
                            onInstall = { requestReview(ReviewTarget.APK) },
                            onRetry = startInstall,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        InfoRow(label = "仓库", value = entry.repo)
                        InfoRow(label = "最低宿主", value = "v${entry.minApp}")
                        InfoRow(
                            label = "资产状态",
                            value = if (entry.apk != null) "APK 已发布" else "APK 待发布",
                        )
                        if (localManifest != null) {
                            InfoRow(label = "本机版本", value = "v${localManifest!!.version}")
                            InfoRow(label = "安装目录", value = "filesDir/plugins/${entry.id}/")
                        }
                    }
                }
            }

            // ── 已安装管理（卸载）──────────────────────────────────────
            if (localManifest != null) {
                item {
                    InfoCard(title = "已安装管理") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "移除本机安装登记与数据目录（补丁产物一并清除）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.size(10.dp))
                            OutlinedButton(onClick = { uninstallConfirm = true }) { Text("卸载") }
                        }

                        // v0.11.22：安装后直达插件页面（数据层 → 宿主内置页；
                        // APK → 插件自己的 Launcher），不再只能回插件详情。
                        if (onEnterPlugin != null) {
                            Spacer(Modifier.size(10.dp))
                            Button(
                                onClick = onEnterPlugin,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("进入插件页面") }
                        }
                        if (pluginLaunchIntent != null) {
                            Spacer(Modifier.size(6.dp))
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            pluginLaunchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("打开插件应用") }
                        }

                        // APK 本体卸载引导（v0.3.0）：独立 APK 插件经系统安装器
                        // 安装，需在系统侧卸载 —— 从缓存 APK 解析包名直达系统卸载页；
                        // 缓存已清时降级为系统应用设置列表
                        if (entry.apk != null) {
                            Spacer(Modifier.size(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.size(10.dp))
                            Text(
                                text = "APK 本体卸载（系统安装器管理）：" +
                                    if (apkPackage != null) {
                                        "已识别包名 $apkPackage，点击直达系统卸载确认页"
                                    } else {
                                        "本地缓存已清理，无法解析包名，请到系统应用管理手动卸载"
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(8.dp))
                            if (apkPackage != null) {
                                OutlinedButton(modifier = Modifier.hudRightHand(), onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_UNINSTALL_PACKAGE,
                                                Uri.parse("package:$apkPackage"),
                                            ),
                                        )
                                    }
                                }) { Text("卸载 APK 本体") }
                            } else {
                                OutlinedButton(modifier = Modifier.hudRightHand(), onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS))
                                    }
                                }) { Text("打开系统应用设置") }
                            }
                        }
                    }
                }
            }

            // ── 权限 ─────────────────────────────────────────────────
            // N-EXP-006：结构化权限透明化卡（分组展示 + 外传标注 +
            // 审阅并安装入口）。已装插件不显示安装入口，仅展示权限明细。
            item {
                PermissionAuditCard(
                    entry = entry,
                    onReviewForInstall = if (localManifest == null) { {
                        reviewFor = ReviewTarget.DATA
                    } } else null,
                )
            }

            // ── Shizuku 独立授权（独立 APK 插件的 per-app 授权声明）────
            entry.shizuku?.let { decl ->
                item {
                    InfoCard(title = "Shizuku 授权") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip(
                                text = if (decl.ownAuth) "需要独立授权" else "随宿主授权",
                                tone = if (decl.ownAuth) ChipTone.WARN else ChipTone.OK,
                            )
                            Text(
                                text = if (decl.ownAuth) {
                                    "本插件为独立 APK，Shizuku 授权按应用包名逐一发放 —— " +
                                        "安装后需在 Shizuku 内单独授权一次（宿主的授权不能继承给插件）。"
                                } else {
                                    "本插件的 Shizuku 调用运行在宿主进程内，宿主授权后即可间接使用。"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (decl.reason.isNotBlank()) {
                                Text(
                                    text = "用途：${decl.reason}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // ── N-APR-001 · 界面外观跟随声明（D-7 / FR-008 诚实边界）──────
            //  只认索引下发的 appearance 声明：未声明 = 如实标注「不跟随」，
            //  绝不冒称已生效。
            item {
                InfoCard(title = "界面外观跟随") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val followsHost = entry.appearance == "abyss-appearance-v1"
                        StatusChip(
                            text = if (followsHost) "跟随主壳界面设置" else "不跟随主壳界面设置",
                            tone = if (followsHost) ChipTone.OK else ChipTone.NEUTRAL,
                        )
                        Text(
                            text = if (followsHost) {
                                "跟随：主题 / 明暗 / 玻璃调校"
                            } else {
                                "未声明 abyss-appearance-v1"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ── 补丁更新通道（含应用闭环）─────────────────────────────
            item {
                SectionHeader(
                    title = "补丁更新",
                )
                when (val ch = channelState) {
                    is UiState.Loading -> LoadingState("读取补丁通道…")

                    is UiState.Error -> ErrorState("补丁通道读取失败：${ch.message}") {
                        channelState = UiState.Loading
                        scope.launch {
                            channelState = channelClient.fetchPatchChannel(channelUrl).toUiState()
                        }
                    }

                    is UiState.Data -> PatchChannelCard(
                        channel = ch.value,
                        installer = installer,
                        pluginId = entry.id,
                        localVersion = localManifest?.version,
                        patchPhase = patchPhase,
                        patchProgress = patchProgress,
                        patchFailure = patchFailure,
                        patchReport = patchReport,
                        onApply = applyPatch,
                    )
                }
            }

            // ── 扩展点（abyss-extension-v1）：宿主只认槽位，不硬编码工具页 ──
            item {
                // LazyColumn 的内容lambda 不是 @Composable 作用域：remember 只能落在 item {} 里。
                val installedIds = remember(localManifest) { installer.installed().map { it.id }.toSet() }
                ExtensionPointsSection(
                    entry = entry,
                    index = index,
                    installedIds = installedIds,
                    onOpen = { bound ->
                        val packageName = bound.provider.packageName ?: return@ExtensionPointsSection
                        val targeted = Intent(PluginContract.ACTION_EXTENSION_OPEN)
                            .setPackage(packageName)
                            .putExtra(PluginContract.EXTRA_EXTENSION_ID, bound.declaration.id)
                        val resolves = runCatching {
                            context.packageManager.resolveActivity(Intent(targeted.action).setPackage(packageName), 0)
                        }.getOrNull() != null
                        // 插件未声明扩展点动作串时回退到它的启动入口（兼容承载，N-PLG-003）。
                        val launch = if (resolves) {
                            targeted
                        } else {
                            context.packageManager.getLaunchIntentForPackage(packageName)
                        }
                        launch?.let {
                            // N-APR-001 · D-2：扩展点拉起同款外观提示（白名单三包）。
                            PluginAppLauncher.attachAppearanceHint(it, packageName)
                            runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    },
                )
            }

            // ── 路线图 ───────────────────────────────────────────────
            if (entry.roadmap.isNotEmpty()) {
                item {
                    InfoCard(title = "插件路线图") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            entry.roadmap.forEach { step ->
                                Text(
                                    text = "· $step",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (uninstallConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { uninstallConfirm = false },
            title = { Text("卸载「${pluginDisplayName(entry.id, entry.name)}」？") },
            text = {
                Text(
                    "将移除本机安装登记（plugin.json）与插件数据目录（含补丁产物与备份）。" +
                        "插件仓库侧的通道数据不受影响，可随时重新安装。",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = doUninstall) { Text("卸载") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { uninstallConfirm = false }) { Text("取消") }
            },
        )
    }

    // ── 安装前权限审阅对话框（N-EXP-006 FR-004）────────────────────
    // 点击「审阅并安装」/「安装插件（数据框架）」/「安装插件（APK）」时打开；
    // 用户必须勾选「我已逐条阅读并接受」复选框，「确认安装」按钮才会启用。
    if (reviewFor != null) {
        PermissionReviewDialog(
            entry = entry,
            onDismiss = { reviewFor = null },
            onConfirm = onReviewConfirm,
        )
    }
}

@Composable
private fun DataInstallUi(
    phase: DataInstallPhase,
    failure: String?,
    installed: Boolean,
    onInstall: () -> Unit,
    onRetry: () -> Unit = onInstall,
) {
    Column {
        Text(
            text = "数据层框架安装：索引项 manifest 经校验（id 形态 / SemVer / 宿主下限）后" +
                "原子落盘为本机安装登记（版本账本与补丁通道随即可用）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(10.dp))
        when (phase) {
            DataInstallPhase.IDLE -> {
                if (installed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusChip("已登记", ChipTone.OK)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "数据层已安装（可在下方应用补丁或升级版本）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Button(modifier = Modifier.hudRightHand(), onClick = onInstall) { Text("安装插件（数据框架）") }
                }
            }

            DataInstallPhase.WORKING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "校验并落盘 manifest…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            DataInstallPhase.DONE -> Text(
                "数据层安装完成，本机登记已建立",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )

            DataInstallPhase.FAILED -> Column {
                Text(
                    text = failure ?: "安装失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(8.dp))
                Button(modifier = Modifier.hudRightHand(), onClick = onRetry) { Text("重试") }
            }
        }
    }
}

@Composable
private fun PatchChannelCard(
    channel: PluginPatchChannel,
    installer: PluginInstaller,
    pluginId: String,
    localVersion: String?,
    patchPhase: PatchPhase,
    patchProgress: Float,
    patchFailure: String?,
    patchReport: PatchReport?,
    onApply: (PluginPatch) -> Unit,
) {
    InfoCard(title = "通道 · 最新 v${channel.latest}") {
        if (channel.patches.isEmpty()) {
            Text(
                text = "补丁通道已建立（首发版本）" +
                    "后续以 abyss-patch-v1 数据补丁增量下发（失败自动回滚）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // 可应用补丁（from 命中本机版本）置顶，带应用按钮
                val applicable = if (localVersion != null) {
                    installer.updatablePatch(pluginId, channel)
                } else {
                    null
                }

                if (applicable != null) {
                    PatchApplyUi(
                        patch = applicable,
                        phase = patchPhase,
                        progress = patchProgress,
                        failure = patchFailure,
                        report = patchReport,
                        onApply = { onApply(applicable) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                } else if (localVersion == null) {
                    Text(
                        text = "安装数据层框架后，此处将出现可应用的增量补丁",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(2.dp))
                } else {
                    Text(
                        text = "本机 v$localVersion 已是通道可应用链最新（通道最新 v${channel.latest}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(2.dp))
                }

                channel.patches.take(8).forEach { patch ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusChip("v${patch.from} → v${patch.to}", ChipTone.INFO)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = patch.notes ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PatchApplyUi(
    patch: PluginPatch,
    phase: PatchPhase,
    progress: Float,
    failure: String?,
    report: PatchReport?,
    onApply: () -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusChip("v${patch.from} → v${patch.to}", ChipTone.WARN)
            Spacer(Modifier.size(8.dp))
            Text(
                text = patch.notes ?: "增量补丁",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.size(8.dp))
        when (phase) {
            PatchPhase.IDLE -> Button(modifier = Modifier.hudRightHand(), onClick = onApply) { Text("下载并应用补丁") }

            PatchPhase.DOWNLOADING -> {
                Text(
                    "下载补丁包…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                if (progress >= 0f) {
                    // U2（M3E 改版 §5）：补丁下载长任务 → 波浪进度
                    AbyssWavyProgress(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    AbyssWavyProgress(modifier = Modifier.fillMaxWidth())
                }
            }

            PatchPhase.VERIFYING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "SHA-256 校验中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            PatchPhase.APPLYING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "应用补丁（备份 → 替换 → 失败回滚）…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            PatchPhase.DONE -> Column {
                Text(
                    text = buildString {
                        append("补丁应用完成：v")
                        append(report?.toVersion ?: patch.to)
                        if (report != null) {
                            append("（替换 ")
                            append(report.replaced.size)
                            append(" · 新增 ")
                            append(report.added.size)
                            append(" · 删除 ")
                            append(report.deleted.size)
                            append("）")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            PatchPhase.FAILED -> Column {
                Text(
                    text = failure ?: "补丁应用失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(8.dp))
                Button(modifier = Modifier.hudRightHand(), onClick = onApply) { Text("重试应用") }
            }
        }
    }
}

/** 是否已允许本应用安装未知来源应用（查询失败按未授权处理，走引导）。 */
private fun unknownSourcesAllowed(context: Context): Boolean =
    runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

/** 打开系统「安装未知应用」设置页（定位到本应用）。 */
private fun openUnknownSourcesSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun InstallFlowUi(
    phase: InstallPhase,
    progress: Float,
    failure: String?,
    apkPublished: Boolean,
    permissionMissing: Boolean = false,
    onOpenInstallPermission: () -> Unit = {},
    onInstall: () -> Unit,
    onRetry: () -> Unit = onInstall,
) {
    Column {
        if (permissionMissing && apkPublished) {
            Text(
                text = "需先允许「安装未知应用」",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(6.dp))
            OutlinedButton(onClick = onOpenInstallPermission) { Text("去开启安装权限") }
            Spacer(Modifier.size(10.dp))
        }
        when (phase) {
            InstallPhase.IDLE -> {
                Text(
                    text = if (apkPublished) {
                        "APK 层安装：下载 → SHA-256 校验 → 系统安装器（同签名门禁 + 未知来源确认）"
                    } else {
                        "APK 层安装：仓库 APK 资产尚未发布（流水线已就绪，资产发布后即全链路生效）"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(10.dp))
                Button(modifier = Modifier.hudRightHand(), onClick = onInstall, enabled = apkPublished) { Text("安装插件（APK）") }
            }

            InstallPhase.DOWNLOADING -> {
                Text(
                    "下载安装包…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                if (progress >= 0f) {
                    // U2（M3E 改版 §5）：APK 下载长任务 → 波浪进度
                    AbyssWavyProgress(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    AbyssWavyProgress(modifier = Modifier.fillMaxWidth())
                }
            }

            InstallPhase.VERIFYING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "SHA-256 校验中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            InstallPhase.INSTALLING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "提交系统安装器（确认页如弹出请允许）…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            InstallPhase.REGISTERING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "同步版本账本（plugin.json）…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            InstallPhase.DONE -> Text(
                "安装完成（APK 已就位，版本登记同步至通道）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )

            InstallPhase.FAILED -> Column {
                Text(
                    text = failure ?: "安装失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(8.dp))
                Button(modifier = Modifier.hudRightHand(), onClick = onRetry, enabled = apkPublished) { Text("重试安装") }
            }
        }
    }
}
