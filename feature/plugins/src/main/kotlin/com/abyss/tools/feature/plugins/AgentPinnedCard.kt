// Agent 固定版本卡（下载 / 安装 / 时间线）。N-ENG-012 拆分批自 PluginScreens.kt 迁出。
package com.abyss.tools.feature.plugins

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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.update.AgentReleaseManager
import com.abyss.tools.core.update.AgentReleaseManifest
import com.abyss.tools.core.update.MirrorRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ═══════════════════════════════════════════════════════════════════════
//  深渊agent 置顶直达（FEAT-037）
// ═══════════════════════════════════════════════════════════════════════

/** 深渊agent 下载安装阶段（与自更新 SelfUpdate 同构的阶段语义）。 */
private enum class AgentPhase { IDLE, DOWNLOADING, INSTALLING, DONE, FAILED }

/** 体积人话（MB 级 APK 资产展示用；settings 侧同名函数不可跨模块私有复用）。 */
private fun agentBytesHuman(bytes: Long): String = when {
    bytes >= 1 shl 30 -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1073741824.0)
    bytes >= 1 shl 20 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
    bytes >= 1 shl 10 -> String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/**
 * 发布时间本地化（ARC-013 §4.6）：ISO-8601 → 本地时区 yyyy-MM-dd HH:mm；
 * 缺失 / 解析失败一律回落「未知时间」（fail-closed 的人话表达，不展示原始
 * ISO 串让用户自己换算时区）。
 */
private fun agentFormatTime(iso: String?): String {
    if (iso.isNullOrBlank()) return "未知时间"
    return runCatching {
        java.time.OffsetDateTime.parse(iso)
            .atZoneSameInstant(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }.getOrDefault("未知时间")
}

/**
 * 「深渊agent」置顶卡：姊妹项目 Ultra-Guru/Android-Guru-Agent 的独立 APK
 * 直达下载 —— 通道清单（Guru 发布仓 version.json）→ 多镜像下载
 * （MirrorRouter 自动择优回退）→ sha256 强校验（fail-closed）→ 系统安装器。
 *
 * UiState 三态纪律：清单 Loading / Error(重试) / Data，加载中禁止假数据；
 * 未知变体键不猜（assetOf 显式命中）。安装走 ApkInstallGateway（插件 APK
 * 同路径，无发布者指纹门禁），非插件、非自更新 —— 确认对话框如实声明。
 */
@Composable
internal fun AgentPinnedCard(manager: AgentReleaseManager) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var manifestState by remember { mutableStateOf<UiState<AgentReleaseManifest>>(UiState.Loading) }
    var retryKey by remember { mutableStateOf(0) }
    var variantKey by remember { mutableStateOf<String?>(null) }

    var phase by remember { mutableStateOf(AgentPhase.IDLE) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var failure by remember { mutableStateOf<String?>(null) }
    var showConfirm by remember { mutableStateOf(false) }
    // ARC-013 §4.6：SHA-256 完整摘要弹层（列表只展示前 8 位，弹层可复制全文）
    var showSha by remember { mutableStateOf(false) }

    LaunchedEffect(retryKey) {
        manifestState = UiState.Loading
        manifestState = withContext(Dispatchers.IO) {
            runCatching { manager.fetchManifest() }.toUiState()
        }
        // 设备 ABI 默认变体：arm64-v8a 设备优先 arm64（体积最小），否则 universal
        val manifest = (manifestState as? UiState.Data)?.value ?: return@LaunchedEffect
        variantKey = when {
            manifest.download.containsKey("arm64") &&
                android.os.Build.SUPPORTED_ABIS.any { it.startsWith("arm64-v8a") } -> "arm64"
            else -> manifest.defaultVariantKey()
        }
    }

    AbyssGlassSurface(
        backdrop = null,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Column(Modifier.padding(18.dp)) {
            // ARC-013 D-07：Mono 档 emoji 图标降级为「中性底 + 首字」单色字形
            val mono = LocalMonoTheme.current
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                            text = "深",
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Smartphone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "深渊agent",
                        style = MaterialTheme.typography.titleLarge,
                        // N-UI-001 D-03：置顶卡标题显式取色（深色 / Mono 档可见性双保险）
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Ultra-Guru/Android-Guru-Agent · 置顶直达",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // ARC-013 D-06：版本号从纯色点升级为可读文字（圆点在 Mono 档
                // 不承担语义，且用户实际需要读版本号）
                when (val s = manifestState) {
                    is UiState.Data -> Text(
                        text = "v" + s.value.versionName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> {}
                }
            }
            Spacer(Modifier.size(10.dp))

            when (val s = manifestState) {
                is UiState.Loading -> LoadingState("正在拉取深渊agent通道清单…", Modifier.fillMaxWidth())
                is UiState.Error -> ErrorState(
                    message = "深渊agent通道拉取失败：" + (s.message ?: ""),
                    modifier = Modifier.fillMaxWidth(),
                    onRetry = { retryKey++ },
                )
                is UiState.Data -> {
                    val manifest = s.value
                    val asset = manifest.assetOf(variantKey)
                    val busy = phase == AgentPhase.DOWNLOADING || phase == AgentPhase.INSTALLING

                    // 变体选择（通道内实际存在的键，未知键不猜）
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        manifest.download.keys.forEach { key ->
                            androidx.compose.material3.FilterChip(
                                selected = variantKey == key,
                                onClick = { if (!busy) variantKey = key },
                                label = { Text(key) },
                            )
                        }
                    }
                    Spacer(Modifier.size(8.dp))

                    InfoRow(
                        label = "版本 / 发布",
                        value = manifest.resolvedTag + " · " + agentFormatTime(manifest.publishedAt),
                    )
                    if (asset != null) {
                        val sha = asset.sha256
                        InfoRow(
                            label = "大小 / SHA-256",
                            value = agentBytesHuman(asset.sizeBytes) + " · sha256 " +
                                (sha?.take(8) ?: "—") + "…",
                            // ARC-013 §4.6：截断展示仅作人话缩略，弹层展示完整 64
                            // 位并可复制（校验仍在 downloadVerified 全量比对）
                            trailing = {
                                if (sha != null) {
                                    // §24 Row 宿主键回收：InfoRow trailing 槽即 Row 作用域，
                                    // hudRightHand 吞满行宽压塌 weighted 键值文本；槽位天然行尾右舷。
                                    TextButton(onClick = { showSha = true }) { Text("查看摘要") }
                                }
                            },
                        )
                    }

                    Spacer(Modifier.size(8.dp))
                    if (phase == AgentPhase.DOWNLOADING) {
                        if (progress >= 0f) {
                            // U2（M3E 改版 §5）：Agent 下载长任务 → 波浪进度
                            AbyssWavyProgress(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            AbyssWavyProgress(Modifier.fillMaxWidth())
                        }
                        Text(
                            text = "下载中（多镜像自动择优回退）…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (phase == AgentPhase.INSTALLING) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = "已交系统安装器，等待确认…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FilledTonalButton(
                            onClick = { showConfirm = true },
                            enabled = asset != null && !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                        ) {
                            Icon(
                                imageVector = AbyssIcons.icon("extension"),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (phase == AgentPhase.DONE) "再次下载安装" else "下载并安装",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                    if (phase == AgentPhase.DONE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = ChipTone.OK.content,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "安装流程已完成（若系统弹窗被取消，可重新安装）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                    if (phase == AgentPhase.FAILED && failure != null) {
                        Text(
                            text = failure.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    val a = asset
                    if (a != null && showConfirm && !busy) {
                        AlertDialog(
                            onDismissRequest = { showConfirm = false },
                            title = { Text("安装深渊agent " + manifest.resolvedTag) },
                            text = {
                                Text(
                                    text = "来源：Ultra-Guru/Android-Guru-Agent（姊妹项目独立 APK，非插件）\n" +
                                        "变体：" + variantKey + " · " + agentBytesHuman(a.sizeBytes) + "\n" +
                                        "SHA-256：" + a.sha256 + "\n\n" +
                                        "下载经多镜像加速并强校验摘要后交系统安装器",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showConfirm = false
                                        phase = AgentPhase.DOWNLOADING
                                        failure = null
                                        scope.launch {
                                            try {
                                                val file = withContext(Dispatchers.IO) {
                                                    manager.downloadVerified(a) { read, total ->
                                                        progress = if (total > 0) read.toFloat() / total else -1f
                                                    }
                                                }
                                                phase = AgentPhase.INSTALLING
                                                val installed = withContext(Dispatchers.IO) {
                                                    // B-18：携带清单期望（versionCode + 证书指纹），
                                                    // 网关提交安装器前硬校验
                                                    manager.install(file, manifest)
                                                }
                                                installed
                                                    .onSuccess { phase = AgentPhase.DONE }
                                                    .onFailure {
                                                        phase = AgentPhase.FAILED
                                                        failure = it.message ?: "安装失败"
                                                    }
                                            } catch (e: Exception) {
                                                phase = AgentPhase.FAILED
                                                failure = e.message ?: "下载失败"
                                            }
                                        }
                                    },
                                ) { Text("下载并安装") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showConfirm = false }) { Text("取消") }
                            },
                        )
                    }

                    // ARC-013 §4.6：SHA-256 完整摘要弹层 —— 64 位全文可选中可复制；
                    // 列表截断值仅作人话缩略，不当校验依据（校验在 downloadVerified）
                    val shaFull = a?.sha256
                    if (showSha && shaFull != null) {
                        AlertDialog(
                            onDismissRequest = { showSha = false },
                            title = { Text("SHA-256 摘要") },
                            text = {
                                SelectionContainer {
                                    Text(
                                        text = shaFull,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(shaFull))
                                        showSha = false
                                    },
                                ) { Text("复制") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showSha = false }) { Text("关闭") }
                            },
                        )
                    }
                }
            }
        }
    }
}
