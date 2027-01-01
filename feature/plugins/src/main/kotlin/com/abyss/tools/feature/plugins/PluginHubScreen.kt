// 插件中心列表页（已装行 / 筛选 / 插件卡）。N-ENG-012 拆分批自 PluginScreens.kt 迁出。
package com.abyss.tools.feature.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.MIRROR_AUTO
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.component.pressScale
import com.abyss.tools.core.designsystem.component.revealOriginCapture
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.hud.HudPullToRefreshBox
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.plugin.LinuxRuntimePhase
import com.abyss.tools.core.plugin.LinuxRuntimeStatus
import com.abyss.tools.core.plugin.PluginBroker
import com.abyss.tools.core.plugin.PluginChannelClient
import com.abyss.tools.core.plugin.PluginIndex
import com.abyss.tools.core.plugin.PluginIndexEntry
import com.abyss.tools.core.plugin.PluginInstaller
import com.abyss.tools.core.plugin.PluginPatch
import com.abyss.tools.core.plugin.PluginRepository
import com.abyss.tools.core.shell.ShizuposedStatus
import com.abyss.tools.core.update.AgentReleaseManager
import com.abyss.tools.core.update.MirrorRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 插件中心 —— 插件索引（Abyss-Plugins / plugins.json）的浏览页。
 *
 * v0.1.1 起「我的插件」分区落地：本机已装清单（installer.installed()）
 * 置顶展示；插件点击进入具体插件详情（APK / 数据双形态安装 AP 框架 +
 * 补丁通道应用闭环）。
 *
 * v0.7.0 起「下载镜像」分区落地：国内反代 + 延迟实测 + 手动锁定 /
 * 自动择优（见 [MirrorSection]）。
 *
 * @param stateVersion 插件本机状态版本号（安装 / 卸载 / 补丁应用后自增，
 *   驱动「我的插件」与安装徽章重读磁盘）。
 * @param onPluginsChanged 插件本机状态变化回调（AbyssRoot 持有并自增版本号）。
 * @param mirrorRouter 下载镜像路由器（探测缓存与下载管线共享）。
 * @param mirrorPreference 当前镜像偏好（"auto" 或镜像 id）。
 * @param onMirrorPreference 镜像偏好写回（持久化到设置存储）。
 * @param onBack 返回回调；顶层 tab 态传 null —— 不渲染返回箭头、不提供
 *   返回语义（FEAT-034 FR-006）；详情页态传 pop 闭包，外观与 v0.9.10 一致。
 * @param title 页头标题；顶层 tab 态传「插件」与 tab 文案一致，详情页缺省
 *   「插件中心」保持零回归。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginHubScreen(
    repository: PluginRepository,
    channelClient: PluginChannelClient,
    installer: PluginInstaller,
    onBack: (() -> Unit)?,
    onOpenPlugin: (String) -> Unit,
    stateVersion: Int = 0,
    onPluginsChanged: () -> Unit = {},
    mirrorRouter: MirrorRouter? = null,
    mirrorPreference: String = MIRROR_AUTO,
    onMirrorPreference: (String) -> Unit = {},
    title: String = "插件中心",
    /** 深渊agent 直达下载（FEAT-037）：null = 未装配（服务未初始化时隐藏置顶卡）。 */
    agentRelease: AgentReleaseManager? = null,
    /** Linux 运行环境状态流与 ShizuPosed 检测结果（null = 未装配，隐藏对应卡片）。 */
    linuxRuntimeStatus: StateFlow<LinuxRuntimeStatus>? = null,
    shizuposedStatus: StateFlow<ShizuposedStatus?>? = null,
    onRefreshRuntimeEnvironment: () -> Unit = {},
    onOpenShizuku: (() -> Unit)? = null,
    /** 底部导航栏 + 手势区的让位（宿主壳按实际栏高传入；列表内容在栏下方收尾，不被盖住）。 */
    bottomClearance: Dp = 0.dp,
) {
    var indexState by remember { mutableStateOf<UiState<PluginIndex>>(UiState.Loading) }
    var retryKey by remember { mutableStateOf(0) }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // 下拉刷新进度位：与 retryKey 同一条索引重取管线共用 —— 数据态刷新
    // 时列表原地保留（不闪全屏 Loading），进度交给 PullToRefreshBox 指示器；
    // 首载 / 错误重试仍走全屏 Loading（原行为不变）。
    var pullRefreshing by remember { mutableStateOf(false) }
    val linuxRuntime by (linuxRuntimeStatus
        ?: MutableStateFlow(LinuxRuntimeStatus(phase = LinuxRuntimePhase.NOT_INSTALLED))).collectAsState()
    val shizuposed = shizuposedStatus?.collectAsState()?.value

    LaunchedEffect(Unit) { onRefreshRuntimeEnvironment() }

    LaunchedEffect(retryKey) {
        if (indexState is UiState.Data) pullRefreshing = true else indexState = UiState.Loading
        indexState = repository.fetchIndex().toUiState()
        pullRefreshing = false
    }

    // 本机已装插件（stateVersion 变化时重读磁盘）
    val installedPlugins = remember(stateVersion) { installer.installed() }

    // ── 一键检查更新（v0.3.0）：遍历已装插件的补丁通道，
    //    找出 from 命中本机版本的可应用补丁 ────────────────────────
    var updatesState by remember { mutableStateOf<UiState<Map<String, PluginPatch>>>(UiState.Loading) }
    var updatesChecked by remember { mutableStateOf(false) }
    val checkUpdates: (PluginIndex) -> Unit = { index ->
        updatesChecked = true
        updatesState = UiState.Loading
        scope.launch {
            updatesState = withContext(Dispatchers.IO) {
                runCatching {
                    val installedIds = installedPlugins.map { it.id }.toSet()
                    index.plugins
                        .filter { it.id in installedIds }
                        .map { entry ->
                            // 每插件一通道，并发拉取；单通道失败不影响其余
                            async {
                                val url = entry.patchChannel
                                    ?: AbyssChannels.pluginPatchChannel(entry.id)
                                channelClient.fetchPatchChannel(url).getOrNull()
                                    ?.let { channel ->
                                        installer.updatablePatch(entry.id, channel)
                                            ?.let { patch -> entry.id to patch }
                                    }
                            }
                        }
                        .awaitAll()
                        .mapNotNull { it }
                        .toMap()
                }.toUiState()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .hudHeaderDivider(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 顶层 tab 态（FEAT-034 FR-006）：无返回语义 —— 不渲染返回箭头；
            // 占位 Spacer 让标题与详情页态的文本起点视觉对齐（页内容 20dp）。
            // §16 返回键右舷：HUD 开启态返回键镜像至行尾右舷（顶层 tab 态
            // 无返回语义仍不渲染）；关闭态左舷原布局逐字保留。
            val backOnEnd = hudBackMirrored()
            if (!backOnEnd) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                } else {
                    Spacer(Modifier.size(12.dp))
                }
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    // N-UI-001 D-03：页头标题显式取色（深色 / Mono 档可见性双保险）
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "索引源：abyss-tool/Abyss-Plugins · plugins.json",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // ARC-013 §4.5：页头通道健康徽章 —— UiState 三态派生（Loading 骨架 /
            // Error 人话 / Data 计数），加载中不显示上次缓存数字（ARC-007）。
            Spacer(Modifier.weight(1f))
            when (val s = indexState) {
                is UiState.Loading -> CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                )
                is UiState.Error -> Text(
                    text = "拉取失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                is UiState.Data -> Text(
                    text = "${s.value.plugins.size} 个插件",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (backOnEnd && onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回")
                }
            }
        }

        when (val state = indexState) {
            is UiState.Loading -> LoadingState("正在拉取插件索引…", Modifier.fillMaxSize())

            is UiState.Error -> ErrorState(
                message = "插件索引拉取失败：${state.message}",
                modifier = Modifier.fillMaxSize(),
                onRetry = { retryKey++ },
            )

            is UiState.Data -> {
                val entries = state.value.plugins
                val categories = entries.map { it.category }.distinct()
                // 下拉刷新（M3 PullToRefreshBox）：onRefresh 与错误态「重试」
                // 按钮共用同一条 retryKey 索引重取管线 —— 不另起网络逻辑；
                // 数据态触发时上方 LaunchedEffect 已保证列表原地保留，
                // 仅顶部指示器转圈。页头保留在刷新区之外（不随下拉位移）。
                HudPullToRefreshBox(
                    isRefreshing = pullRefreshing,
                    onRefresh = { retryKey++ },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            // 底部让位：此前固定 32dp，窄屏的悬浮底栏（约 80dp + 手势区）盖住列表最后一段，
                            // 排在末尾的插件卡与它们的操作都够不着 —— 「插件页滑不到最下面」的根因。
                            bottom = bottomClearance + 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // ── 深渊agent（FEAT-037）：置顶直达 —— 姊妹项目
                        //    Ultra-Guru/Android-Guru-Agent 独立 APK，多镜像
                        //    下载 + sha256 强校验 + 系统安装器。置顶于镜像区
                        //    之前（用户指定「插件页面置顶」）。────────────────
                        // ── Linux 运行环境与 ShizuPosed 状态卡：进入插件中心即刷新 ──────
                        item(key = "linux-runtime") {
                            LinuxRuntimeSectionCard(
                                status = linuxRuntime,
                                onInstall = { onOpenPlugin(PluginBroker.LINUX_BASE_PLUGIN_ID) },
                                onOpenPlugin = { onOpenPlugin(PluginBroker.LINUX_BASE_PLUGIN_ID) },
                                onOpenShizuku = onOpenShizuku,
                                onRetry = { onRefreshRuntimeEnvironment() },
                            )
                        }
                        if (shizuposed != null) {
                            item(key = "shizuposed") {
                                ShizuposedSectionCard(
                                    status = shizuposed,
                                    onRefresh = { onRefreshRuntimeEnvironment() },
                                    onOpenShizuku = onOpenShizuku,
                                )
                            }
                        }
                        if (agentRelease != null) {
                            // ARC-013 §4.3：分区标题先行（四级分区各有标题节奏）
                            item(key = "agent-pinned-header") {
                                Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                                    SectionHeader(title = "置顶 · 深渊agent")
                                }
                            }
                            item(key = "agent-pinned") {
                                Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                                    AgentPinnedCard(manager = agentRelease)
                                }
                            }
                        }

                        // ── 下载镜像（v0.7.0：国内反代 + 延迟实测）──────────
                        // 错峰入场（v0.7.6）：包裹 Box 挂 entranceStagger，区块零改动。
                        // ARC-013 §4.4：分区间距 24dp（LazyColumn 基线 spacedBy 8dp + 分区隔断 Spacer 16dp）
                        if (agentRelease != null || mirrorRouter != null) {
                            item(key = "section-gap-1") { Spacer(Modifier.size(16.dp)) }
                        }

                        if (mirrorRouter != null) {
                            item {
                                Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                                    MirrorSection(
                                        mirrorRouter = mirrorRouter,
                                        preference = mirrorPreference,
                                        onPreference = onMirrorPreference,
                                    )
                                }
                            }
                        }

                        // ARC-013 §4.4：分区间距 24dp
                        if (installedPlugins.isNotEmpty()) {
                            item(key = "section-gap-2") { Spacer(Modifier.size(16.dp)) }
                        }

                        // ── 我的插件（本机已装）───────────────────────────────
                        if (installedPlugins.isNotEmpty()) {
                            item {
                                Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                                    SectionHeader(
                                        title = "我的插件",
                                        trailing = {
                                            // §24 Row 宿主键回收：trailing 槽即 Row 作用域，
                                            // hudRightHand 吞满行宽会压塌 weight(1f) 标题；槽位天然行尾右舷。
                                            androidx.compose.material3.TextButton(
                                                onClick = { checkUpdates(state.value) },
                                            ) { Text(if (updatesChecked) "重新检查" else "检查更新") }
                                        },
                                    )
                                }
                            }
                            // 检查结果摘要（人话：N 个可更新 / 全部最新 / 检查失败可重试）
                            if (updatesChecked) {
                                item {
                                    when (val u = updatesState) {
                                        is UiState.Loading -> Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                            )
                                            Spacer(Modifier.size(8.dp))
                                            Text(
                                                "正在核对补丁通道…",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }

                                        is UiState.Error -> Text(
                                            text = "检查更新失败：${u.message}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )

                                        is UiState.Data ->
                                            if (u.value.isEmpty()) {
                                                Text(
                                                    "已装插件均为通道可应用链最新版本",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            } else {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    StatusChip("${u.value.size} 个可更新", ChipTone.WARN)
                                                    Spacer(Modifier.size(8.dp))
                                                    Text(
                                                        "进入对应插件详情页下载并应用补丁。",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                    }
                                }
                            }
                            val updatableIds = when (val u = updatesState) {
                                is UiState.Data -> u.value.keys
                                else -> emptySet()
                            }
                            items(
                                count = installedPlugins.size,
                                key = { "mine-$stateVersion-${installedPlugins[it].id}" },
                            ) { index ->
                                val manifest = installedPlugins[index]
                                Box(Modifier.fillMaxWidth().entranceStagger(2 + index)) {
                                    InstalledPluginRow(
                                        name = pluginDisplayName(manifest.id, manifest.name),
                                        id = manifest.id,
                                        localVersion = manifest.version,
                                        updatable = manifest.id in updatableIds,
                                        onClick = { onOpenPlugin(manifest.id) },
                                    )
                                }
                            }
                            item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                            item { Box(Modifier.size(4.dp)) }
                        }

                        item {
                            Box(Modifier.fillMaxWidth().entranceStagger(3)) {
                                // ARC-013 §4.3：「插件生态」标题补计数（trailing）
                                SectionHeader(
                                    title = "插件生态",
                                    trailing = {
                                        Text(
                                            text = "${entries.size} 个插件",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                )
                            }
                        }
                        item {
                            Box(Modifier.fillMaxWidth().entranceStagger(4)) {
                                // ARC-013 §4.7：大字模式 200% 下分类 chip 横向可滚动不截断
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilterChip(text = "全部 ${entries.size}", selected = categoryFilter == null) {
                                        categoryFilter = null
                                    }
                                    categories.forEach { cat ->
                                        FilterChip(
                                            text = categoryLabel(cat),
                                            selected = categoryFilter == cat,
                                        ) { categoryFilter = cat }
                                    }
                                }
                            }
                        }
                        val visible = entries.filter { categoryFilter == null || it.category == categoryFilter }
                        items(
                            count = visible.size,
                            key = { "hub-$stateVersion-${visible[it].id}" },
                        ) { index ->
                            val entry = visible[index]
                            Box(Modifier.fillMaxWidth().entranceStagger(5 + index)) {
                                PluginCard(
                                    entry = entry,
                                    installed = installer.isInstalled(entry.id),
                                    onClick = { onOpenPlugin(entry.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledPluginRow(
    name: String,
    id: String,
    localVersion: String,
    updatable: Boolean = false,
    onClick: () -> Unit,
) {
    // 点击接线修复（v0.7.6）：onClick 此前从未接线 —— 已装插件行点不进
    // 详情页（补丁更新入口）。接线方式与 PluginCard 一致。
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                // N-UI-001 D-03：已装插件名显式取色（深色 / Mono 档可见性双保险）
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = id,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (updatable) {
            StatusChip("可更新", ChipTone.WARN)
            Spacer(Modifier.size(6.dp))
        }
        StatusChip("本地 v$localVersion", ChipTone.OK)
    }
}

@Composable
private fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    // 点击接线修复（N-UI-001 D-02）：onClick 形参此前从未接线 —— 分类筛选
    // chip 只能看不能点（与 v0.7.6 修复的 InstalledPluginRow / PluginCard
    // 同族 R1 死点击 bug，此处漏网）。接线方式与同文件既有修复一致：
    // interactionSource 自持，同步喂给 clickable + pressScale，无涟漪果冻
    // 按压；semantics 暴露 selected 状态给 TalkBack。
    val interaction = remember { MutableInteractionSource() }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        // ARC-013 §4.5：选中 = 1dp 描边 + 主文字色（不再白底填块抢占
        // 「下载并安装」唯一主操作）；未选中 = 高档 surface 底 + 次要字色。
        color = if (selected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.medium)
            .background(
                if (selected) Color.Transparent
                else MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = MaterialTheme.shapes.medium,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun PluginCard(entry: PluginIndexEntry, installed: Boolean, onClick: () -> Unit) {
    // 点击接线修复（v0.7.6）：onClick 此前从未接线 —— 插件中心生态卡片
    // 整页点不进详情页（与导航页入口卡同族 bug）。interactionSource 自持
    // 同步喂给 clickable + pressScale，果冻按压反馈（与底栏同款纪律）。
    val interaction = remember { MutableInteractionSource() }
    // ARC-013 D-07：Mono 档 emoji 图标降级为「中性底 + 首字」单色字形，
    // 不改 plugins.json icon 契约（仅 UI 层映射）
    val mono = LocalMonoTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // N-ANIM-002 FR-004：插件卡 → 插件详情统一接圆形揭示 —— 点击
            // 圆心捕获（passive 不消费事件；未接线处零开销），壳侧
            // PluginHub 链路据此建 reveal 会话；容器变换已随零飞行规格
            // 下线（不再挂共享 bounds 键）。
            .revealOriginCapture()
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(
                    if (mono) MaterialTheme.colorScheme.surfaceContainerHighest
                    else MaterialTheme.colorScheme.primaryContainer,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (mono) {
                Text(
                    text = pluginDisplayName(entry.id, entry.name).take(1),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = pluginDisplayName(entry.id, entry.name),
                    style = MaterialTheme.typography.titleSmall,
                    // N-UI-001 D-03：插件名显式取色（深色 / Mono 档可见性双保险）
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.size(6.dp))
                StatusChip("v${entry.version}", ChipTone.NEUTRAL)
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // ARC-013 D-06：安装状态收编为「图标 + 形状 + 文案」三通道
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (installed) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (installed) ChipTone.OK.content else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = if (installed) "已安装" else "未安装",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (installed) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = categoryLabel(entry.category),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // 下载可用性：索引 apk 资产是否已发布（未发布时详情页安装按钮禁用）
            Text(
                text = if (installed) "可管理" else if (entry.apk != null) "可下载安装" else "APK 未发布",
                style = MaterialTheme.typography.labelSmall,
                color = if (!installed && entry.apk != null) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
