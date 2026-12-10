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
import com.abyss.tools.core.common.background.toHumanMessage
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.feature.background.ImportRoute
import com.abyss.tools.feature.background.MpkgImportRouter
import com.abyss.tools.feature.background.PkgmMediaImporter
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
 * N-BG-001 FR-009 · 「动态背景」设置卡；N-BG-007 改造（S1/S2/S3 闭环）；
 * N-BG-008 改造（双形态统一识别与路由，S1~S4 闭环）。
 *
 *  - 导入 / 浏览两个入口统一全类型通配（N-BG-007 FR-001 + N-BG-008
 *    FR-012 / R-23）：「能不能选」交还系统、「能不能用」交还应用层内容判定；
 *  - N-BG-008 D-4：两入口共用 [MpkgImportRouter] 单路由分派（Stage 0~2），
 *    删除 `zipHead` 手判与「浏览入口独立解码」两套分叉（R-20）；浏览入口
 *    只受理 PKGM，其余回执「请用导入入口」；
 *  - Stage 3（§5.3）：`ImportRoute.mutatesBackground` 决定静态让位与成功
 *    文案 —— PKGM 浏览零状态变更、回执「已打开包内容」（FR-013 / R-25）；
 *  - 全链路失败 [toHumanMessage] 人话回执（FR-014：UI 无 `E_BG_*` 码）；
 *  - 开启开关同样写真实闸门快照（FR-010：导入 / 启用同口径）；
 *  - 采样策略 / 画质三档 / 播放列表 / GYRO 显式开关（默认关）；
 *  - 通道 B「设为系统壁纸」（显式二次确认，只写静帧）；
 *  - 四条能力边界声明（N-BG-001 FR-021 两条 + N-BG-007 FR-018 一条 +
 *    N-BG-011「场景包可提取媒体」）—— 不冒充实时折射、对等互动或
 *    可设为壁纸的桌面包；
 *  - N-BG-006 FR-009：「浏览包内容」入口（PKGM 真实容器只读浏览器，
 *    与导入链共享识别内核，不再独立解码）。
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
    // 零落盘零 DI 链改动）。N-BG-008：由路由器产出（导入 / 浏览两入口同源）。
    val pkgmDecoder = remember { PkgmPackageDecoder() }
    var browserPackage by remember {
        mutableStateOf<PkgmPackageDecoder.OpenedPackage?>(null)
    }

    // 持久化授权 best-effort（Photo Picker 等来源无此语义，失败不阻塞；
    // N-BG-007 FR-002：渲染不依赖授权存活 —— 字节已在私有临时区；
    // N-BG-008 §5.3 Stage-0：PKGM 浏览链条目级读取同受此惠）。
    fun takePersistableBestEffort(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    // N-BG-008 §5.3 Stage 3：单路由分派执行（IO 线程跑完路由与收口，
    // importBusy 全分支复位；回执四态见 RouteDispatch）。
    suspend fun handleRoute(uri: Uri, fromBrowse: Boolean) {
        importBusy = true
        val dispatch = withContext(Dispatchers.IO) {
            MpkgImportRouter.resolve(context, uri, repo).fold(
                onSuccess = { route ->
                    executeRoute(context, repo, mpkg, route, settings.monoTheme, fromBrowse)
                },
                onFailure = { RouteDispatch.Failed(it) },
            )
        }
        importBusy = false
        when (dispatch) {
            is RouteDispatch.Browsed -> {
                // FR-022：两入口对同一 PKGM 文件给同一成功结果 —— 拉起只读
                // 浏览器（零状态变更、零落盘）。
                browserPackage = dispatch.opened
                onFeedback("已打开包内容")
            }
            is RouteDispatch.Imported -> {
                // 互斥（N-BG-001 §3.3）：动态生效即静态让位（偏好保留）——
                // 仅 mutatesBackground 路由执行（FR-013：PKGM 浏览零变更）。
                if (dispatch.mutates && settings.bgEnabled) settings.bgEnabled = false
                onFeedback(importSuccessText(dispatch.kind))
            }
            is RouteDispatch.Feedback -> onFeedback(dispatch.human)
            is RouteDispatch.Failed -> onFeedback(dispatch.error.toHumanMessage())
        }
    }

    // SAF 导入（D-5 同款纪律：OpenDocument + 持久化授权 best-effort，
    // 不申请存储权限；用户取消保持安静）。N-BG-008 D-4：导入与浏览两入口
    // 统一 */* 并共用 handleRoute（R-20 / R-23）。
    val importMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            importBusy = false
            return@rememberLauncherForActivityResult
        }
        takePersistableBestEffort(uri)
        scope.launch { handleRoute(uri, fromBrowse = false) }
    }

    // N-BG-008 FR-012：浏览包内容 —— 同样 */*（R-23：OEM 把 .mpkg 报成
    // application/vnd.* / null 时窄 MIME 会被系统选择器拦掉）；只受理
    // MPKG_PKGM，媒体 / ZIP 场景回执「请用导入入口」，状态零变更。
    val browsePkg = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            importBusy = false
            return@rememberLauncherForActivityResult
        }
        takePersistableBestEffort(uri)
        scope.launch { handleRoute(uri, fromBrowse = true) }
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

        // 能力边界声明（N-BG-001 FR-021 两条 + N-BG-007 FR-018 一条 +
        // N-BG-008 FR-015 一条；不冒充实时折射 / 对等互动 / 可设为壁纸的
        // 桌面包；R1 采样面收敛后玻璃取底栏区域画面）。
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
        // N-BG-011：PKG 容器可提取现成图片/视频；场景脚本仍不在手机端运行。
        Text(
            text = "场景包可提取媒体",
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

        // N-BG-006 FR-009 / N-BG-008 FR-012：浏览入口独立于播放态（未启用
        // 也可先看包内容）；统一 */*（R-23），只受理 PKGM，其余引导导入入口。
        OutlinedButton(
            onClick = {
                importBusy = true
                browsePkg.launch(arrayOf("*/*"))
            },
            enabled = !importBusy,
        ) {
            Text("浏览包内容")
        }

        // N-BG-009 入口：扫描本机壁纸包（设置页 push 扫描页；S3/S4 闭环）。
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

// ── 路由执行（N-BG-008 §5.3 Stage 3，IO 侧收口）────────────────────

/** 路由执行结果（UI 分派四态：浏览就绪 / 导入完成 / 引导回执 / 失败）。 */
internal sealed interface RouteDispatch {
    /** PKG 只读浏览就绪（零状态变更，拉起 PkgmBrowserSheet）。 */
    data class Browsed(val opened: PkgmPackageDecoder.OpenedPackage) : RouteDispatch

    /** 媒体 / ZIP 导入完成（kind → 成功文案；mutates 决定静态让位）。 */
    data class Imported(val kind: String, val mutates: Boolean) : RouteDispatch

    /** 人话回执（拒收 / 引导，零状态变更）。 */
    data class Feedback(val human: String) : RouteDispatch

    /** 失败（人话收敛在 UI 侧 toHumanMessage）。 */
    data class Failed(val error: Throwable) : RouteDispatch
}

/**
 * Stage 3 执行（IO 线程）：Media / ZipScene 沿用 N-BG-007 的网关 / 解包器
 * + 真实闸门快照（零改动收口）；浏览入口选到非 PKGM 时回执引导并丢弃已
 * 搬运的整包产物（FR-012 / FR-016）；全部失败交 [RouteDispatch.Failed]。
 * N-BG-009 起 internal：扫描页 / 外部打开入口经 [importViaRouter] 共用。
 */
internal fun executeRoute(
    context: android.content.Context,
    repo: BackgroundRepository,
    mpkg: MpkgExtractor,
    route: ImportRoute,
    mono: Boolean,
    fromBrowse: Boolean,
): RouteDispatch = try {
    when (route) {
        is ImportRoute.Rejected -> RouteDispatch.Feedback(route.human)
        is ImportRoute.PkgmPackage ->
            if (fromBrowse) {
                RouteDispatch.Browsed(route.opened)
            } else {
                val imported = PkgmMediaImporter()
                    .import(context, repo, route.opened, mono)
                    .getOrElse { throw it }
                RouteDispatch.Imported(imported.kind, mutates = true)
            }
        is ImportRoute.Media ->
            if (fromBrowse) {
                runCatching { route.snapshot.file.delete() }
                RouteDispatch.Feedback("请用导入入口")
            } else {
                RouteDispatch.Imported(
                    finishMediaImport(context, repo, route, mono),
                    route.mutatesBackground,
                )
            }
        is ImportRoute.ZipScene ->
            if (fromBrowse) {
                runCatching { route.snapshot.file.delete() }
                RouteDispatch.Feedback("请用导入入口")
            } else {
                RouteDispatch.Imported(
                    finishZipImport(context, repo, mpkg, route, mono),
                    route.mutatesBackground,
                )
            }
    }
} catch (t: Throwable) {
    RouteDispatch.Failed(t)
}

/** 媒体收口（沿用 N-BG-007 语义：import → 导入时刻真实闸门快照 → register）。 */
internal fun finishMediaImport(
    context: android.content.Context,
    repo: BackgroundRepository,
    route: ImportRoute.Media,
    mono: Boolean,
): String {
    try {
        val asset = SafBackgroundAssetGateway.import(route.snapshot, route.signature, repo)
            .getOrElse { throw it }
        val gate = SafBackgroundAssetGateway.importGate(
            context,
            mono,
            asset.mime.takeIf { it.startsWith("video/") },
        )
        SafBackgroundAssetGateway.register(repo, asset, gate).getOrElse { throw it }
        return asset.kind
    } finally {
        // 临时区清场（媒体成功路径已原子改名 / 去重即弃；失败即删半份文件）。
        runCatching { route.snapshot.file.delete() }
    }
}

/** ZIP 场景包收口（N-BG-005 链零改动：extract → 真实闸门快照 → register）。 */
internal fun finishZipImport(
    context: android.content.Context,
    repo: BackgroundRepository,
    mpkg: MpkgExtractor,
    route: ImportRoute.ZipScene,
    mono: Boolean,
): String {
    try {
        val unpacked = mpkg.extract(route.snapshot).getOrElse { throw it }
        val gate = SafBackgroundAssetGateway.importGate(
            context,
            mono,
            unpacked.media.mime.takeIf { it.startsWith("video/") },
        )
        mpkg.register(unpacked, gate).getOrElse { throw it }
        return "MPKG"
    } finally {
        // 临时区清场（解包链读完即弃）。
        runCatching { route.snapshot.file.delete() }
    }
}


/** N-BG-011：PKG 容器媒体提取 → 同一 DC-014 注册链；返回播放资产 kind。 */
internal fun finishPkgmImport(
    context: android.content.Context,
    repo: BackgroundRepository,
    route: ImportRoute.PkgmPackage,
    mono: Boolean,
): String {
    return PkgmMediaImporter()
        .import(context, repo, route.opened, mono)
        .getOrElse { throw it }
        .kind
}

/** 导入成功回执（N-BG-009 起公共可见：扫描页 / 外部打开入口同口径）。 */
fun importSuccessText(kind: String): String = when (kind) {
    "ANIMATED_IMAGE" -> "动图已应用"
    "VIDEO" -> "视频已应用"
    "MPKG", "MPKG_MEDIA" -> "壁纸包已解包"
    else -> "背景已应用"
}

/**
 * N-BG-009 · 外部入口统一导入（扫描页预览「导入为动态壁纸」/ 系统关联
 * 打开 ACTION_VIEW 的 ZIP 场景包导入）：与主卡两入口共用
 * [MpkgImportRouter] 单路由与收口（零第二套判定）。
 *
 * 返回值 = [importSuccessText] 的 kind；浏览分支由 UI 直接打开浏览器；导入分支提取媒体并返回资产 kind；拒收 / 失败 → Result.failure 人话。
 */
fun importViaRouter(
    context: android.content.Context,
    repo: BackgroundRepository,
    mpkg: MpkgExtractor,
    uri: Uri,
    mono: Boolean,
): Result<String> = runCatching {
    val route = MpkgImportRouter.resolve(context, uri, repo).getOrElse { original ->
        throw original
    }
    when (route) {
        is ImportRoute.Rejected -> throw IllegalStateException(route.human)
        is ImportRoute.PkgmPackage -> finishPkgmImport(context, repo, route, mono)
        is ImportRoute.Media -> finishMediaImport(context, repo, route, mono)
        is ImportRoute.ZipScene -> finishZipImport(context, repo, mpkg, route, mono)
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
