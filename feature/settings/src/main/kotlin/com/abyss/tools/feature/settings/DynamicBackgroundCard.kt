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
import com.abyss.tools.core.common.background.BackgroundFileSignature
import com.abyss.tools.core.common.background.BackgroundQuality
import com.abyss.tools.core.common.background.MpkgKind
import com.abyss.tools.core.common.background.MpkgRecognizer
import com.abyss.tools.core.common.background.MpkgSignature
import com.abyss.tools.core.common.background.SamplePolicy
import com.abyss.tools.core.common.background.toHumanMessage
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.feature.background.PkgmPackageDecoder
import com.abyss.tools.feature.background.PosterExtractor
import com.abyss.tools.feature.background.SafBackgroundAssetGateway
import com.abyss.tools.feature.background.SourceResolver
import com.abyss.tools.feature.background.SystemWallpaperGateway
import com.abyss.tools.feature.background.readProbeHead
import com.abyss.tools.feature.background.zipHasSceneAt
import com.abyss.tools.feature.interactive.MpkgExtractor
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * N-BG-001 FR-009 · 「动态背景」设置卡；N-BG-007 改造（S1/S2/S3 闭环）。
 *
 *  - 导入入口统一全类型通配（FR-001）：「能不能选」交还系统、「能不能用」
 *    交还应用层内容判定（魔数决策表 fail-closed，R-01）；
 *  - URI 只读一次（FR-002）：[SourceResolver] → 魔数判定 → 媒体网关 /
 *    解包链分派（R-03：`isZipStream` 整族误判删除）；
 *  - 全链路失败 [toHumanMessage] 人话回执（FR-012：UI 无 `E_BG_*` 码）；
 *  - 开启开关同样写真实闸门快照（FR-010：导入 / 启用同口径）；
 *  - 采样策略 / 画质三档 / 播放列表 / GYRO 显式开关（默认关）；
 *  - 通道 B「设为系统壁纸」（显式二次确认，只写静帧）；
 *  - 三条能力边界声明（FR-018 / N-BG-001 FR-021）：「玻璃取低频帧」
 *    「玻璃取底栏区域画面」「手机端不运行桌面互动脚本」—— 不冒充实时
 *    折射或对等互动；
 *  - N-BG-006 FR-009：「浏览包内容」入口（PKGM 真实容器只读浏览器，
 *    独立 SAF 选择器；与 N-BG-005 ZIP 导入链互不触碰）；
 *  - N-BG-008：浏览入口统一 `*/*` + [MpkgRecognizer] 四态分派（FR-001/
 *    FR-010）；导入链遇 PKGM 给「清扫描页浏览」人话引导（FR-009，
 *    不再误报「认不出这个文件」）；新增「扫描本机壁纸包」入口。
 */
@Composable
fun DynamicBackgroundCard(
    settings: SettingsRepository,
    repo: BackgroundRepository,
    mpkg: MpkgExtractor,
    wallpaperGateway: SystemWallpaperGateway,
    onFeedback: (String) -> Unit,
    onOpenScan: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spec = repo.spec
    // N-BG-007：资产解析不再乘 enabled —— 关闭后仍可定位 activeId 再开启
    // （旧实现关闭即失焦，开关「打开」分支不可达）。
    val activeAsset = spec.assets.firstOrNull { it.id == spec.activeId }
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
        // N-BG-007 FR-002：渲染不依赖授权存活 —— 字节已在私有临时区）。
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        scope.launch {
            importBusy = true
            val outcome = withContext(Dispatchers.IO) {
                importBackgroundAsset(context, repo, mpkg, uri, settings.monoTheme)
            }
            importBusy = false
            outcome.fold(
                onSuccess = { kind ->
                    // 互斥（N-BG-001 §3.3）：动态生效即静态让位（偏好保留）。
                    if (settings.bgEnabled) settings.bgEnabled = false
                    onFeedback(importSuccessText(kind))
                },
                onFailure = { onFeedback(it.toHumanMessage()) },
            )
        }
    }

    // N-BG-006 FR-009 / N-BG-008 FR-001：浏览包内容（`*/*` ——「能不能选」
    // 交系统、「是不是包」交应用；四态分派见 [openBrowseTarget]）。
    val browsePkg = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            importBusy = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            importBusy = true
            val opened = withContext(Dispatchers.IO) {
                openBrowseTarget(context, uri, pkgmDecoder)
            }
            importBusy = false
            opened.fold(
                onSuccess = { browserPackage = it },
                onFailure = { onFeedback(it.toHumanMessage()) },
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
                    text = if (spec.enabled && activeAsset != null) "已启用" else "未启用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = spec.enabled,
                onCheckedChange = { checked ->
                    val asset = activeAsset
                    when {
                        checked && asset != null -> {
                            // N-BG-007 FR-010：开启同样写真实闸门快照（R-14：
                            // 不沿用清单旧值；LIVE ⇔ 闸门全 true）。
                            scope.launch {
                                importBusy = true
                                val gate = withContext(Dispatchers.IO) {
                                    SafBackgroundAssetGateway.importGate(
                                        context,
                                        settings.monoTheme,
                                        asset.mime.takeIf { it.startsWith("video/") },
                                    )
                                }
                                val outcome = withContext(Dispatchers.IO) {
                                    SafBackgroundAssetGateway.register(repo, asset, gate)
                                }
                                importBusy = false
                                outcome.onFailure { onFeedback(it.toHumanMessage()) }
                            }
                        }
                        checked -> onFeedback("先导入一张壁纸")
                        else -> confirmDisable = true
                    }
                },
            )
        }

        // 能力边界声明（N-BG-001 FR-021 两条 + N-BG-007 FR-018 一条；
        // 不冒充实时折射 / 对等互动；R1 采样面收敛后玻璃取底栏区域画面）。
        Text(
            text = "玻璃取低频帧",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "玻璃取底栏区域画面",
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
                        // N-BG-007 FR-001：`*/*` —— 系统只负责选文件，
                        // 应用层负责内容判定（OEM Provider 的 image/* /
                        // octet-stream 声明不再拦掉合法文件，R-01）。
                        importMedia.launch(arrayOf("*/*"))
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
                    importMedia.launch(arrayOf("*/*"))
                },
                enabled = !importBusy,
            ) {
                Text(if (importBusy) "导入中" else "导入动态壁纸")
            }
        }

        // N-BG-006 FR-009：浏览入口独立于播放态（未启用也可先看包内容）；
        // N-BG-008 FR-001：`*/*`（R-01：窄 MIME 硬过滤是 S1 直接来源）。
        OutlinedButton(
            onClick = {
                importBusy = true
                browsePkg.launch(arrayOf("*/*"))
            },
            enabled = !importBusy,
        ) {
            Text("浏览包内容")
        }

        // N-BG-008 FR-018 入口：扫描本机壁纸包（经返回栈 push 扫描页）。
        OutlinedButton(
            onClick = onOpenScan,
            enabled = !importBusy,
        ) {
            Text("扫描本机壁纸包")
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
                            onFailure = { onFeedback(it.toHumanMessage()) },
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
                        .onFailure { onFeedback(it.toHumanMessage()) }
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
                        .onFailure { onFeedback(it.toHumanMessage()) }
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
                    }.onFailure { onFeedback(it.toHumanMessage()) }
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
                    .onFailure { onFeedback(it.toHumanMessage()) }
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
                }.onFailure { onFeedback(it.toHumanMessage()) }
            },
        )
    }
}

// ── IO 动作 ─────────────────────────────────────────────────────────

/**
 * SAF 导入统一入口（N-BG-007 §5）：URI 读一次 → 魔数判定 → 媒体 /
 * 壁纸包分派（R-03：`isZipStream` 整族误判删除；D-2：`.mpkg` 判定 =
 * ZIP 结构 + 包内唯一路径安全 scene.json）。
 *
 * N-BG-008 FR-009：PKGM 真实容器在此拦下 —— 人话引导扫描页浏览，
 * 不进 `ZipFile` 解包链（不再误报「认不出这个文件」/「壁纸包打不开」）。
 * 公共可见（扫描页 / 外部打开入口共复用同一条导入链，FR-010）。
 */
fun importBackgroundAsset(
    context: android.content.Context,
    repo: BackgroundRepository,
    mpkg: MpkgExtractor,
    uri: Uri,
    mono: Boolean,
): Result<String> {
    return runCatching {
        // ① URI 只读一次（FR-002）：字节先进私有临时区，后续不再回读 URI。
        val snapshot = SourceResolver.resolve(context, uri, repo).getOrElse { throw it }
        try {
            // N-BG-008 FR-009：PKGM 真实容器 → 人话引导（AC-004）。
            if (MpkgSignature.isPkgmHead(snapshot.head)) {
                throw IllegalStateException(MpkgRecognizer.REASON_REAL_CONTAINER)
            }
            // ② 内容魔数判定（FR-003/004：魔数 > 扩展名 > 声明 MIME；
            //    zip 场景探测只枚举条目名，不解压）。
            val zipHead = snapshot.head.size >= 4 &&
                snapshot.head[0] == 'P'.code.toByte() && snapshot.head[1] == 'K'.code.toByte()
            val signature = BackgroundFileSignature.sniff(
                head = snapshot.head,
                displayName = snapshot.displayName,
                declaredMime = snapshot.declaredMime,
                zipHasScene = zipHead && SourceResolver.zipHasScene(snapshot.file),
            )
            when (signature.kind) {
                BackgroundFileSignature.SourceKind.MPKG -> {
                    val unpacked = mpkg.extract(snapshot).getOrElse { throw it }
                    val gate = SafBackgroundAssetGateway.importGate(
                        context,
                        mono,
                        unpacked.media.mime.takeIf { it.startsWith("video/") },
                    )
                    mpkg.register(unpacked, gate).getOrElse { throw it }
                    "MPKG"
                }
                BackgroundFileSignature.SourceKind.MEDIA -> {
                    val asset = SafBackgroundAssetGateway.import(snapshot, signature, repo)
                        .getOrElse { throw it }
                    val gate = SafBackgroundAssetGateway.importGate(
                        context,
                        mono,
                        asset.mime.takeIf { it.startsWith("video/") },
                    )
                    SafBackgroundAssetGateway.register(repo, asset, gate).getOrElse { throw it }
                    asset.kind
                }
                BackgroundFileSignature.SourceKind.REJECTED ->
                    throw IllegalStateException(
                        signature.reason
                            ?: SafBackgroundAssetGateway.errorText(
                                BackgroundErrorCode.E_BG_UNSUPPORTED_MIME,
                            ),
                    )
            }
        } finally {
            // 临时区清场（媒体成功路径已原子改名 / 去重即弃；解包链读完即弃）。
            runCatching { snapshot.file.delete() }
        }
    }
}

/** 导入成功回执（公共可见：扫描页 / 外部打开入口同口径）。 */
fun importSuccessText(kind: String): String = when (kind) {
    "ANIMATED_IMAGE" -> "动图已应用"
    "VIDEO" -> "视频已应用"
    "MPKG", "MPKG_MEDIA" -> "壁纸包已解包"
    else -> "背景已应用"
}

/**
 * N-BG-008 FR-010：浏览入口统一走 [MpkgRecognizer]（32 字节轻探读分派，
 * 不整包复制 —— 大包浏览不受导入链 32MiB 临时区上限影响）：
 * PKGM → 只读浏览器；ZIP 场景 / 媒体 → 人话引导导入入口；拒绝 → 人话。
 */
private fun openBrowseTarget(
    context: android.content.Context,
    uri: Uri,
    decoder: PkgmPackageDecoder,
): Result<PkgmPackageDecoder.OpenedPackage> = runCatching {
    val head = readProbeHead(context, uri)
        ?: throw IllegalStateException(
            SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_URI_REVOKED),
        )
    val isZip = head.size >= 4 &&
        head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
    val recognition = MpkgRecognizer.recognize(
        head = head,
        displayName = null,
        declaredMime = null,
        zipHasScene = isZip && zipHasSceneAt(context, uri),
    )
    when (recognition.kind) {
        MpkgKind.PKGM -> decoder.open(context, uri).getOrElse { throw it }
        MpkgKind.ZIP_SCENE -> throw IllegalStateException("场景包请用导入入口")
        MpkgKind.MEDIA -> throw IllegalStateException("媒体文件请用导入入口")
        MpkgKind.REJECTED -> throw IllegalStateException(
            recognition.reason
                ?: SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_UNSUPPORTED_MIME),
        )
    }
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
