package com.abyss.tools.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.background.BackgroundErrorCode
import com.abyss.tools.core.common.background.BackgroundQuality
import com.abyss.tools.core.common.background.SamplePolicy
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.feature.background.PkgmPackageDecoder
import com.abyss.tools.feature.background.PosterExtractor
import com.abyss.tools.feature.background.SafBackgroundAssetGateway
import com.abyss.tools.feature.background.SystemWallpaperGateway
import com.abyss.tools.feature.interactive.MpkgExtractor
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * N-BG-001 FR-009 · 「动态背景」设置卡（FEAT-044「背景与模糊」卡之后）。
 *
 *  - SAF 导入（GIF / MP4 / WEBM / `.mpkg`）+ 生效模式 / 采样策略 / 画质三档；
 *  - 播放列表（间隔循环开关）；GYRO 互动显式开关（默认关）；
 *  - 通道 B「设为系统壁纸」（显式二次确认，只写静帧）；
 *  - 两条能力边界声明（FR-021）：「玻璃取低频帧」「手机端不运行桌面
 *    互动脚本」—— 不冒充实时折射或对等互动；
 *  - N-BG-006 FR-009：「浏览包内容」入口（PKGM 真实容器只读浏览器，
 *    独立 SAF 选择器；与 N-BG-005 ZIP 导入链互不触碰）；
 *  - 全部动作 Snackbar 人话回执（FEAT-005 FR-001 / UI-001 文案预算）。
 */
@Composable
fun DynamicBackgroundCard(
    settings: SettingsRepository,
    repo: BackgroundRepository,
    mpkg: MpkgExtractor,
    wallpaperGateway: SystemWallpaperGateway,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spec = repo.spec
    val activeAsset = if (spec.enabled) spec.assets.firstOrNull { it.id == spec.activeId } else null
    var importBusy by remember { mutableStateOf(false) }
    var confirmWallpaper by remember { mutableStateOf(false) }
    var confirmDisable by remember { mutableStateOf(false) }

    // N-BG-006 §3.3：PKGM 真实容器只读浏览器（解码器无状态，卡片内构造；
    // 零落盘零 DI 链改动）。
    val pkgmDecoder = remember { PkgmPackageDecoder() }
    var browserPackage by remember {
        mutableStateOf<PkgmPackageDecoder.OpenedPackage?>(null)
    }

    // SAF 导入（D-5 同款纪律：OpenDocument + 持久化授权 best-effort，
    // 不申请存储权限；用户取消保持安静）。
    val importMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            importBusy = false
            return@rememberLauncherForActivityResult
        }
        // 持久化授权 best-effort（Photo Picker 等来源无此语义，失败不阻塞；
        // 渲染不依赖授权存活 —— 字节已复制到私有目录）。
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        scope.launch {
            importBusy = true
            val outcome = withContext(Dispatchers.IO) { importAsset(context, repo, mpkg, uri) }
            importBusy = false
            outcome.fold(
                onSuccess = { kind ->
                    // 互斥（N-BG-001 §3.3）：动态生效即静态让位（偏好保留）。
                    if (settings.bgEnabled) settings.bgEnabled = false
                    onFeedback(importSuccessText(kind))
                },
                onFailure = { onFeedback(it.message ?: "导入失败") },
            )
        }
    }

    // N-BG-006 FR-009：浏览包内容（独立 SAF 选择器；PKGM 解码失败 Snackbar 人话）。
    val browsePkg = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importBusy = true
            val opened = withContext(Dispatchers.IO) { pkgmDecoder.open(context, uri) }
            importBusy = false
            opened.fold(
                onSuccess = { browserPackage = it },
                onFailure = { onFeedback(it.message ?: "壁纸包打不开") },
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "动态背景",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (activeAsset != null) "已启用" else "未启用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = spec.enabled,
                onCheckedChange = { checked ->
                    if (checked && activeAsset != null) {
                        repo.enable(activeAsset.id, gate = true)
                            .onFailure { onFeedback(it.message ?: "开启失败") }
                    } else if (!checked) {
                        confirmDisable = true
                    }
                },
            )
        }

        // 能力边界声明（FR-021，两条；不冒充实时折射 / 对等互动）。
        Text(
            text = "玻璃取低频帧",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "手机端不运行桌面互动脚本",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (spec.enabled && activeAsset != null) {
            QualityRow(spec, repo, onFeedback)
            SamplePolicyRow(spec, repo, onFeedback)
            PlaylistRow(spec, repo, onFeedback)
            GyroRow(spec, repo, onFeedback)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        importBusy = true
                        importMedia.launch(arrayOf("image/gif", "video/mp4", "video/webm", "application/zip", "application/octet-stream"))
                    },
                    enabled = !importBusy,
                ) {
                    Text("更换动态壁纸")
                }
                OutlinedButton(onClick = { confirmWallpaper = true }) {
                    Text("设为系统壁纸")
                }
            }
        } else {
            OutlinedButton(
                onClick = {
                    importBusy = true
                    importMedia.launch(arrayOf("image/gif", "video/mp4", "video/webm", "application/zip", "application/octet-stream"))
                },
                enabled = !importBusy,
            ) {
                Text(if (importBusy) "导入中" else "导入动态壁纸")
            }
        }

        // N-BG-006 FR-009：浏览入口独立于播放态（未启用也可先看包内容）。
        OutlinedButton(
            onClick = {
                importBusy = true
                browsePkg.launch(arrayOf("application/octet-stream", "application/zip"))
            },
            enabled = !importBusy,
        ) {
            Text("浏览包内容")
        }
    }

    // N-BG-006 §3.3：只读浏览器（关闭即无痕，零落盘 FR-008）。
    browserPackage?.let { pkg ->
        PkgmBrowserSheet(
            opened = pkg,
            decoder = pkgmDecoder,
            onDismiss = { browserPackage = null },
        )
    }

    // 通道 B 二次确认（FR-003：明示写入位置 / 只写静帧 / 可改回）。
    if (confirmWallpaper) {
        AlertDialog(
            onDismissRequest = { confirmWallpaper = false },
            title = { Text("写入系统壁纸") },
            text = { Text("只写入当前静帧到桌面与锁屏，动画与互动不会写入，可随时在系统设置改回") },
            confirmButton = {
                TextButton(onClick = {
                    confirmWallpaper = false
                    val asset = activeAsset ?: return@TextButton
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) {
                            applySystemWallpaper(context, repo, wallpaperGateway, asset)
                        }
                        outcome.fold(
                            onSuccess = { onFeedback("系统壁纸已更新") },
                            onFailure = { onFeedback(it.message ?: "系统壁纸未写入") },
                        )
                    }
                }) { Text("确认写入") }
            },
            dismissButton = {
                TextButton(onClick = { confirmWallpaper = false }) { Text("取消") }
            },
        )
    }

    // 关闭确认（关闭即回到静态 / 纯色链路 —— 回滚零成本）。
    if (confirmDisable) {
        AlertDialog(
            onDismissRequest = { confirmDisable = false },
            title = { Text("关闭动态背景") },
            text = { Text("关闭后回到静态背景或纯色") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisable = false
                    repo.disable()
                        .onFailure { onFeedback(it.message ?: "关闭失败") }
                }) { Text("关闭") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisable = false }) { Text("取消") }
            },
        )
    }
}

// ── 子行 ─────────────────────────────────────────────────────────────

@Composable
private fun QualityRow(
    spec: com.abyss.tools.core.common.background.BackgroundSpec,
    repo: BackgroundRepository,
    onFeedback: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "画质",
            style = MaterialTheme.typography.bodyMedium,
            // N-UI-002 FR-003：行标签显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        BackgroundQuality.entries.forEach { q ->
            AssistChip(
                onClick = {
                    repo.update { it.copy(render = it.render.copy(quality = q.name)) }
                        .onFailure { onFeedback(it.message ?: "画质切换失败") }
                },
                label = {
                    Text(
                        when (q) {
                            BackgroundQuality.HIGH -> "高清 ${q.maxFps}fps"
                            BackgroundQuality.BALANCED -> "均衡 ${q.maxFps}fps"
                            BackgroundQuality.PERFORMANCE -> "流畅 ${q.maxFps}fps"
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun SamplePolicyRow(
    spec: com.abyss.tools.core.common.background.BackgroundSpec,
    repo: BackgroundRepository,
    onFeedback: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "玻璃采样",
            style = MaterialTheme.typography.bodyMedium,
            // N-UI-002 FR-003：行标签显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        listOf(
            SamplePolicy.SAMPLE_1FPS to "低频",
            SamplePolicy.SAMPLE_4FPS to "高配",
            SamplePolicy.SAMPLE_PAUSED to "暂停",
        ).forEach { (policy, label) ->
            AssistChip(
                onClick = {
                    // SAMPLE_4FPS 需闸门全 true（DC-014 FR-014），闸门不足即拒。
                    repo.update { current ->
                        if (policy == SamplePolicy.SAMPLE_4FPS && !current.playbackGate.all) {
                            throw IllegalStateException(
                                SafBackgroundAssetGateway.errorText(
                                    BackgroundErrorCode.E_BG_PLAYBACK_GATE_DENIED,
                                ),
                            )
                        }
                        current.copy(samplePolicy = policy.name)
                    }.onFailure { onFeedback(it.message ?: "采样切换失败") }
                },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun PlaylistRow(
    spec: com.abyss.tools.core.common.background.BackgroundSpec,
    repo: BackgroundRepository,
    onFeedback: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "播放列表",
                style = MaterialTheme.typography.bodyMedium,
                // N-UI-002 FR-003：行主文本显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "多张壁纸按间隔轮换",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = spec.playlist.enabled,
            onCheckedChange = { checked ->
                repo.update { it.copy(playlist = it.playlist.copy(enabled = checked)) }
                    .onFailure { onFeedback(it.message ?: "播放列表切换失败") }
            },
        )
    }
}

@Composable
private fun GyroRow(
    spec: com.abyss.tools.core.common.background.BackgroundSpec,
    repo: BackgroundRepository,
    onFeedback: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "倾斜视差",
                style = MaterialTheme.typography.bodyMedium,
                // N-UI-002 FR-003：行主文本显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "陀螺仪驱动背景偏移",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = spec.interaction.gyroUserOptIn,
            onCheckedChange = { checked ->
                // N-BG-005 FR-007：GYRO 必须用户显式开关（默认关）。
                repo.update {
                    it.copy(
                        interaction = it.interaction.copy(
                            gyroUserOptIn = checked,
                            kinds = (
                                it.interaction.kinds.toSet() +
                                    if (checked) setOf("GYRO") else emptySet()
                                ).sorted(),
                        ),
                    )
                }.onFailure { onFeedback(it.message ?: "互动切换失败") }
            },
        )
    }
}

// ── IO 动作 ─────────────────────────────────────────────────────────

/** SAF 导入统一入口：`.mpkg`（zip 魔数 / 扩展名）走解包链，其余走媒体网关。 */
private fun importAsset(
    context: android.content.Context,
    repo: BackgroundRepository,
    mpkg: MpkgExtractor,
    uri: Uri,
): Result<String> {
    return runCatching {
        val isMpkg = uri.lastPathSegment?.endsWith(".mpkg", ignoreCase = true) == true ||
            isZipStream(context, uri)
        if (isMpkg) {
            val unpacked = mpkg.extract(context, uri).getOrElse { throw it }
            mpkg.register(unpacked, gate = true).getOrElse { throw it }
            return@runCatching "MPKG"
        }
        val asset = SafBackgroundAssetGateway.import(context, uri, repo)
            .getOrElse { throw it }
        SafBackgroundAssetGateway.register(repo, asset, gate = true)
            .getOrElse { throw it }
        asset.kind
    }
}

/** zip 魔数探测（PK\x03\x04；不按扩展名猜 MIME 的同款纪律）。 */
private fun isZipStream(context: android.content.Context, uri: Uri): Boolean {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val head = ByteArray(4)
            input.read(head) == 4 && head[0] == 'P'.code.toByte() &&
                head[1] == 'K'.code.toByte()
        } ?: false
    }.getOrDefault(false)
}

private fun importSuccessText(kind: String): String = when (kind) {
    "ANIMATED_IMAGE" -> "动图已应用"
    "VIDEO" -> "视频已应用"
    "MPKG", "MPKG_MEDIA" -> "壁纸包已解包"
    else -> "背景已应用"
}

/** 通道 B：poster 重抽帧 + setStream（Binder 链路必须非主线程）。 */
private fun applySystemWallpaper(
    context: android.content.Context,
    repo: BackgroundRepository,
    gateway: SystemWallpaperGateway,
    asset: com.abyss.tools.core.common.background.BackgroundAsset,
): Result<Unit> {
    return runCatching {
        val posterResult = PosterExtractor.extract(
            context,
            repo,
            asset,
            BackgroundQuality.BALANCED,
        ).getOrElse { throw it }
        gateway.applyStatic(asset, posterResult.poster.asAndroidBitmap())
            .getOrElse { throw it }
        // 通道 B 结果回填（本地审计回显，DC-014 systemWallpaper；
        // 回填失败不影响主结果 —— 壁纸已写入）。
        repo.update { spec ->
            spec.copy(
                systemWallpaper = spec.systemWallpaper.copy(
                    appliedAt = java.time.OffsetDateTime.now().toString(),
                    flags = listOf("SYSTEM", "LOCK"),
                    lastResult = "OK",
                ),
            )
        }.getOrNull()
        Unit
    }
}
