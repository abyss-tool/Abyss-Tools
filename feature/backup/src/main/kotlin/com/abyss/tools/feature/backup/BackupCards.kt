package com.abyss.tools.feature.backup
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import com.abyss.tools.core.designsystem.theme.hud.HudBadge
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.theme.hud.hudRightHanded

@Composable
internal fun BackupHeader(title: String, onBack: () -> Unit) {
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
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "返回",
                )
            }
        }
    }
}

/** 通用卡容器（appmgr AppCard 同款视觉：surfaceVariant 半透明家族）。 */
@Composable
private fun BackupCard(
    modifier: Modifier = Modifier,
    tone: ChipTone? = null,
    content: @Composable () -> Unit,
) {
    val containerColor = if (tone != null) {
        tone.container.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(containerColor)
            .padding(16.dp),
    ) {
        content()
    }
}

/** 内联失败行：StatusChip(ERROR) + 人话 message（绝不静默）。 */
@Composable
private fun ErrorChipRow(message: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusChip(text = "失败", tone = ChipTone.ERROR)
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
    }
}

// ── 诚实边界卡 ──────────────────────────────────────────────────────

/** 顶部边界卡：内置级能做什么 / 插件级为什么不能 —— 系统边界而非工程取舍。 */
@Composable
internal fun HonestIntroCard() {
    BackupCard {
        Text(
            text = "内置级备份：APK 资料库 / 配置、插件清单包与 anurjs 模块 / 恢复",
            style = MaterialTheme.typography.bodyMedium,
            // N-UI-002 FR-003：边界说明显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        // UI-001：插件级边界说明段删除（能力边界走 FEAT-018 规格）
    }
}

// ── 资产盘点 ─────────────────────────────────────────────────────────

/** 三卡盘点行（null = 加载中，显示省略号而非猜测值）。 */
@Composable
internal fun StatCardsRow(
    installedCount: Int?,
    pluginCount: Int?,
    blueprintCount: Int?,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatCard(value = installedCount, label = "已装应用", modifier = Modifier.weight(1f))
        StatCard(value = pluginCount, label = "插件", modifier = Modifier.weight(1f))
        StatCard(value = blueprintCount, label = "蓝图", modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StatCard(value: Int?, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value?.toString() ?: "…",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            // N-UI-002 FR-003：统计大字显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ── APK 资料库 ───────────────────────────────────────────────────────

@Composable
internal fun ApkLibraryCard(
    query: String,
    onQueryChange: (String) -> Unit,
    appsLoading: Boolean,
    filtered: List<ApkEntry>,
    selected: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    allSelected: Boolean,
    exportBusy: Boolean,
    exportProgress: Float,
    exportError: String?,
    onExport: () -> Unit,
    onToggleSelectAll: () -> Unit,
) {
    BackupCard {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("按名称 / 包名搜索") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "清空搜索")
                    }
                }
            },
        )
        Spacer(Modifier.size(10.dp))
        // 高度封顶的内层列表：固定上限 320dp —— 可滚动且不吞掉整页
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (appsLoading) {
                item(key = "apk-loading") {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // U2（M3E 改版 §5）：短等待 → LoadingIndicator（morph）
                        AbyssLoadingIndicator(modifier = Modifier.size(20.dp))
                        Text(
                            text = "正在读取应用列表…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (filtered.isEmpty()) {
                item(key = "apk-empty") {
                    Text(
                        text = "无匹配应用",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                items(filtered, key = { it.packageName }) { entry ->
                    AppRow(
                        entry = entry,
                        checked = entry.packageName in selected,
                        onCheckedChange = { checked -> onToggle(entry.packageName, checked) },
                    )
                }
            }
        }
        Spacer(Modifier.size(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
            FilledTonalButton(
                onClick = onExport,
                enabled = !exportBusy && selected.isNotEmpty(),
            ) {
                Text(if (selected.isEmpty()) "导出选中 APK" else "导出 ${selected.size} 个 APK")
            }
            TextButton(
                onClick = onToggleSelectAll,
                enabled = !exportBusy && filtered.isNotEmpty(),
            ) {
                Text(if (allSelected) "清空选择" else "全选列表")
            }
        }
        if (exportBusy) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = "正在导出（逐个复制，进度见下条）…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(4.dp))
            // U2（M3E 改版 §5）：备份导出长任务 → 波浪进度
            AbyssWavyProgress(
                progress = { exportProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        exportError?.let { message ->
            Spacer(Modifier.size(8.dp))
            ErrorChipRow(message)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRow(
    entry: ApkEntry,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    HudListItem(
        leadingContent = {
            BadgedBox(
                badge = {
                    val version = entry.versionName
                    if (!version.isNullOrBlank()) {
                        HudBadge { Text(text = version, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                },
            ) {
                AppAvatar(entry = entry)
            }
        },
        headlineContent = {
            Text(text = entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                text = entry.packageName,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        },
    )
}

/** 应用图标位：优先 loadIcon 位图（remember 按 pkg 缓存 + runCatching 兜底），
 *  失败 / 无图标 → 首字母方块 —— 绝不因图标问题丢行。 */
@Composable
private fun AppAvatar(entry: ApkEntry) {
    val bitmap = remember(entry.packageName, entry.icon) {
        entry.icon?.let { icon ->
            runCatching { icon.toBitmap(72, 72).asImageBitmap() }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier
                .size(36.dp)
                .clip(MaterialTheme.shapes.medium),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Text(
                text = initialLetter(entry.label),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** 导出结果卡：逐文件一行 + 分享动作（安装包是文件级分享 —— 文件夹整体分享不可行）。 */
@Composable
internal fun ExportResultCard(
    exported: List<ExportedApk>,
    onShare: (ExportedApk) -> Unit,
) {
    BackupCard {
        Text(
            text = "导出结果（Download/$BACKUP_DIR_NAME）",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(6.dp))
        exported.forEach { apk ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = apk.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        // N-UI-002 FR-003：行主文本显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = apk.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onShare(apk) }) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "分享 ${apk.displayName}",
                    )
                }
            }
        }
    }
}

// ── 配置与插件备份 ───────────────────────────────────────────────────

@Composable
internal fun ConfigBackupCard(
    busy: Boolean,
    result: PublishedZip?,
    error: String?,
    onBuild: () -> Unit,
    onShare: (PublishedZip) -> Unit,
    onOpen: (PublishedZip) -> Unit,
) {
    val context = LocalContext.current
    BackupCard {
        // UI-001：打包范围说明段删除 —— manifest 内含全部条目语义
        Spacer(Modifier.size(10.dp))
        FilledTonalButton(onClick = onBuild, enabled = !busy, modifier = Modifier.hudRightHand()) { // §23 按键右手位：BackupCard 内容键
            Text(if (busy) "正在生成…" else "生成备份包 (.zip)")
        }
        if (busy) {
            Spacer(Modifier.size(8.dp))
            // U2（M3E 改版 §5）：备份包生成长任务 → 波浪进度（不定态）
            AbyssWavyProgress(modifier = Modifier.fillMaxWidth())
        }
        result?.let { zip ->
            Spacer(Modifier.size(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = zip.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：行卡标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = Formatter.formatFileSize(context, zip.sizeBytes) +
                            " · Download/$BACKUP_DIR_NAME",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onShare(zip) }) {
                    Icon(imageVector = Icons.Rounded.Share, contentDescription = "分享备份包")
                }
                IconButton(onClick = { onOpen(zip) }) {
                    Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = "打开备份包")
                }
            }
        }
        error?.let { message ->
            Spacer(Modifier.size(8.dp))
            ErrorChipRow(message)
        }
    }
}

// ── 恢复 ─────────────────────────────────────────────────────────────

@Composable
internal fun RestoreCard(
    state: UiState<BackupEngine.RestorePreview>?,
    report: BackupEngine.RestoreReport?,
    busy: Boolean,
    error: String?,
    onPick: () -> Unit,
    onConfirm: () -> Unit,
) {
    BackupCard {
        Button(onClick = onPick, enabled = !busy, modifier = Modifier.hudRightHand()) { // §23 按键右手位：BackupCard 内容键
            Text("选择备份包")
        }
        Spacer(Modifier.size(8.dp))
        when (state) {
            is UiState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // U2（M3E 改版 §5）：恢复校验短等待 → LoadingIndicator
                    AbyssLoadingIndicator(modifier = Modifier.size(20.dp))
                    Text(
                        text = "校验中（条目名 / 体量 / 根目录三道闸）…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            is UiState.Error -> {
                ErrorChipRow(message = state.message)
                Text(
                    text = "换一个深渊工具的备份包再试 —— 不合规的包就地拒绝，绝不「尽力恢复」。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is UiState.Data -> RestorePreviewCard(preview = state.value, busy = busy, onConfirm = onConfirm)
            null -> Text(
                // keep-text: 空态一句（校验失败会整包拒绝的 fail-closed 提示）
                text = "选择 .zip 备份包，先校验再恢复",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        report?.let { restoreReport ->
            Spacer(Modifier.size(10.dp))
            RestoreReportCard(report = restoreReport)
        }
        error?.let { message ->
            Spacer(Modifier.size(8.dp))
            ErrorChipRow(message)
        }
    }
}

/** 预校验通过后的「看清再动刀」卡：manifest 字段 + 体量 + 根 chips + 确认入口。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RestorePreviewCard(
    preview: BackupEngine.RestorePreview,
    busy: Boolean,
    onConfirm: () -> Unit,
) {
    val context = LocalContext.current
    Column {
        Text(
            text = "校验通过 —— 备份包预览",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(4.dp))
        InfoRow(label = "来源版本", value = preview.manifest.appVersion)
        InfoRow(label = "创建时间", value = formatTimestamp(preview.manifest.createdAt))
        InfoRow(label = "文件数", value = preview.fileCount.toString())
        InfoRow(label = "体量", value = Formatter.formatFileSize(context, preview.totalBytes))
        InfoRow(label = "插件数", value = preview.manifest.pluginCount.toString())
        if (preview.anurModules > 0) {
            InfoRow(label = "anurjs 模块", value = "${preview.anurModules} 个（重装时逐个重新校验）")
        }
        InfoRow(label = "含设置", value = if (preview.manifest.settingsIncluded) "是（重启后生效）" else "否")
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(vertical = 6.dp),
        ) {
            preview.roots.forEach { root ->
                // 信息性标签,不可交互 —— AssistChip 空 onClick 是本仓
                // 「收了回调却不接线」bug 族的变体(点击无任何反馈)
                StatusChip(rootLabel(root), ChipTone.NEUTRAL)
            }
        }
        Spacer(Modifier.size(6.dp))
        Button(modifier = Modifier.hudRightHand(), onClick = onConfirm, enabled = !busy) {
            Text(if (busy) "恢复中…" else "恢复这份备份")
        }
    }
}

/** 根分区的展示名：zip 里的原始目录名（plugins / anur）对用户不够直白。 */
internal fun rootLabel(root: String): String = when (root) {
    "manifest.json" -> "清单"
    "plugins" -> "插件"
    "blueprints" -> "蓝图"
    "prefs" -> "设置"
    "anur" -> "anurjs 模块"
    else -> root
}

/** 确认弹窗：把合并语义说清楚才给「恢复」按钮。 */
@Composable
internal fun RestoreConfirmDialog(
    preview: BackupEngine.RestorePreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认恢复？") },
        text = {
            Text(
                // keep-text: 高危确认（恢复合并语义，同名覆盖不删本机文件）
                text = "合并插件与蓝图：同名文件覆盖，本机现有文件一律保留" +
                    (
                        if (preview.manifest.settingsIncluded) {
                            "；含设置文件（写入 abyss_settings.xml，重启生效）"
                        } else {
                            ""
                        }
                        ) +
                    (
                        if (preview.anurModules > 0) {
                            "；重装 ${preview.anurModules} 个 anurjs 模块（逐个重新校验，授权不随备份迁移）"
                        } else {
                            ""
                        }
                        ) + "。来源 v${preview.manifest.appVersion}，共 ${preview.fileCount} 个文件",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("恢复") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 恢复报告卡：restored / skipped + 引擎 notes（含重启生效说明）。 */
@Composable
private fun RestoreReportCard(report: BackupEngine.RestoreReport) {
    Column {
        Text(
            text = "恢复完成 —— 执行报告",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(4.dp))
        InfoRow(label = "写入文件", value = report.restoredFiles.toString())
        InfoRow(label = "跳过项", value = report.skippedFiles.toString())
        Spacer(Modifier.size(4.dp))
        report.notes.forEach { note ->
            Text(
                text = "· $note",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ── 会话日志 ─────────────────────────────────────────────────────────

/** 内存态动作记录（最新在前；退出即清 —— 如实，不假装是持久历史）。 */
@Composable
internal fun SessionLogCard(sessionLog: List<LogEntry>) {
    BackupCard {
        Text(
            text = "本次会话记录",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "仅本页内存记录，退出即清（不入盘、不上报）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(6.dp))
        if (sessionLog.isEmpty()) {
            Text(
                text = "暂无动作",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            sessionLog.forEach { entry ->
                Text(
                    text = "${formatClock(entry.timestamp)}　${entry.message}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── 屏幕侧 IO（MediaStore / 公共目录 / FileProvider —— 引擎之外的第二层）──

/**
 * 单个 APK 导出到下载库（QrImageIo 同款双分支纪律）：
 *  - API 29+：MediaStore.Downloads + RELATIVE_PATH Download/AbyssBackup（免权限）；
 *  - API 26–28：公共下载目录直写 + MediaScanner 扫描入库（运行时写权限由 UI 层闸门）。
 */
