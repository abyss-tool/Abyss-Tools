package com.abyss.tools.feature.polyglot

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.theme.hud.hudRightHanded
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 三段式 UI 状态机（工程叮嘱 3）：失败时保留阶段，供「查看原因 / 重新选择」。 */
enum class WorkStage(val label: String) {
    CONCAT("拼接中"),
    PATCH("ZIP 偏移修正中"),
    DETECT("有效性检测中"),
}

sealed interface PolyglotUiState {
    data object Idle : PolyglotUiState
    data class Working(val stage: WorkStage) : PolyglotUiState
    data class Success(val detection: PolyglotDetection, val sizeBytes: Long) : PolyglotUiState
    data class Failed(
        val stage: WorkStage?,
        val reason: String,
        val detail: String?,
    ) : PolyglotUiState
}

/**
 * FEAT-047 · Polyglot 生成器（高级 / 实验性）。
 *
 * 流程：选主格式 → 选附加格式 → 实时兼容性徽章 + 验证环境 → 选文件 →
 * 三段式生成（拼接 / ZIP 偏移修正 / 双轨检测）→ 结果页两个动作。
 * 所有 IO 走 Dispatchers.IO，UI 状态只在该协程内流转。
 */
@Composable
fun PolyglotScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var hostFormat by remember { mutableStateOf<HostFormat?>(null) }
    var attachmentFormat by remember { mutableStateOf(AttachmentFormat.ZIP) }
    var hostUri by remember { mutableStateOf<Uri?>(null) }
    var attachmentUri by remember { mutableStateOf<Uri?>(null) }
    var hostName by remember { mutableStateOf<String?>(null) }
    var attachmentName by remember { mutableStateOf<String?>(null) }
    var state by remember { mutableStateOf<PolyglotUiState>(PolyglotUiState.Idle) }
    var artifact by remember { mutableStateOf<File?>(null) }
    // 附加格式为 APK 时：内含的原 APK 另存为可安装的 .apk（合成产物本身不能安装）
    var embeddedApk by remember { mutableStateOf<File?>(null) }
    var cacheRoot by remember { mutableStateOf<File?>(null) }
    var showEnv by remember { mutableStateOf(false) }
    var showConditional by remember { mutableStateOf(false) }
    var showReason by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }

    val plan = hostFormat?.let { PolyglotPlan(it, attachmentFormat) }

    // 缓存清理防爆盘：进入页面清理历史残留；失败不阻断，生成时再兜底
    LaunchedEffect(Unit) {
        runCatching {
            withContext(Dispatchers.IO) { PolyglotIo.prepareCache(context) }
        }.onSuccess { cacheRoot = it }
    }

    val pickHost = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            hostUri = uri
            hostName = PolyglotIo.displayName(context, uri)
            artifact = null
            embeddedApk = null
            actionError = null
            state = PolyglotUiState.Idle
            persistPermission(context, uri)
        }
    }

    val pickAttachment = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            attachmentUri = uri
            attachmentName = PolyglotIo.displayName(context, uri)
            artifact = null
            embeddedApk = null
            actionError = null
            state = PolyglotUiState.Idle
            persistPermission(context, uri)
        }
    }

    fun launchHostPicker(format: HostFormat) {
        val mimeTypes = when (format) {
            HostFormat.BMP -> arrayOf("image/bmp", "image/x-ms-bmp", "image/*")
            HostFormat.WEBP -> arrayOf("image/webp", "image/*")
            HostFormat.WAV -> arrayOf("audio/wav", "audio/x-wav", "audio/*")
            else -> arrayOf(format.mime)
        }
        pickHost.launch(mimeTypes)
    }

    fun resetSelection() {
        hostUri = null
        attachmentUri = null
        hostName = null
        attachmentName = null
        artifact = null
        embeddedApk = null
        actionError = null
        state = PolyglotUiState.Idle
    }

    fun generateNow() {
        val host = hostFormat ?: return
        val hostUriValue = hostUri ?: return
        val attachmentUriValue = attachmentUri ?: return
        val attachment = attachmentFormat
        artifact?.delete()
        artifact = null
        embeddedApk = null
        actionError = null
        state = PolyglotUiState.Working(WorkStage.CONCAT)

        scope.launch {
            var session: File? = null
            var output: File? = null
            try {
                val root = cacheRoot
                    ?: withContext(Dispatchers.IO) { PolyglotIo.prepareCache(context) }
                val sessionDir = withContext(Dispatchers.IO) { PolyglotIo.newSession(root) }
                session = sessionDir
                val hostTmp = File(sessionDir, "host.bin")
                val attachmentTmp = File(sessionDir, "attachment.bin")
                withContext(Dispatchers.IO) {
                    PolyglotIo.copyUri(context, hostUriValue, hostTmp)
                    PolyglotIo.copyUri(context, attachmentUriValue, attachmentTmp)
                    PolyglotEngine.validateInputs(host, hostTmp, attachment, attachmentTmp)
                }
                // 合成产物不能安装（宿主前缀破坏签名摘要，偏移修正还会改写内含的
                // 中央目录）；可安装、可分享的是用户选的那个原 APK，这里把它另存为 .apk。
                embeddedApk = if (attachment == AttachmentFormat.APK) {
                    File(sessionDir, "polyglot${attachment.extension}").also { apkFile ->
                        withContext(Dispatchers.IO) { PolyglotIo.copyFile(attachmentTmp, apkFile) }
                    }
                } else {
                    null
                }
                val outputFile = File(sessionDir, "polyglot${host.extension}")
                output = outputFile
                val hostLen = withContext(Dispatchers.IO) {
                    PolyglotEngine.concatenate(hostTmp, attachmentTmp, outputFile)
                }

                state = PolyglotUiState.Working(WorkStage.PATCH)
                withContext(Dispatchers.IO) { PolyglotEngine.patchOffsets(outputFile, hostLen) }

                state = PolyglotUiState.Working(WorkStage.DETECT)
                val detection = withContext(Dispatchers.IO) {
                    PolyglotEngine.detect(outputFile, host, hostLen)
                }
                artifact = outputFile
                state = PolyglotUiState.Success(detection, outputFile.length())
            } catch (failure: Exception) {
                output?.delete()
                session?.deleteRecursively()
                embeddedApk = null
                val failedStage = (state as? PolyglotUiState.Working)?.stage
                state = PolyglotUiState.Failed(
                    stage = failedStage,
                    reason = when (failedStage) {
                        WorkStage.PATCH -> "ZIP 偏移修正失败"
                        WorkStage.DETECT -> "有效性检测失败"
                        else -> "拼接或前置校验失败"
                    },
                    detail = failure.message ?: failure.javaClass.simpleName,
                )
            }
        }
    }

    fun generate() {
        val currentPlan = plan ?: return
        when (currentPlan.level) {
            PolyglotLevel.BLOCKED -> Unit
            PolyglotLevel.CONDITIONAL -> showConditional = true
            PolyglotLevel.RELIABLE -> generateNow()
        }
    }

    fun openResult() {
        val file = artifact ?: return
        val currentPlan = plan ?: return
        runCatching { PolyglotShare.open(context, file, currentPlan.host.mime) }
            .onFailure { actionError = "无法打开：${it.message ?: "没有可打开该格式的应用"}" }
    }

    fun shareResult() {
        val currentPlan = plan ?: return
        // APK：分享另存的原 APK（而不是被标成 APK 的合成产物）
        val file = (if (currentPlan.attachment == AttachmentFormat.APK) embeddedApk else artifact)
            ?: return
        runCatching { PolyglotShare.share(context, file, currentPlan.attachment.mime) }
            .onFailure { actionError = "分享失败：${it.message ?: "请稍后重试"}" }
    }

    fun installEmbeddedApk() {
        val apkFile = embeddedApk ?: return
        // Android 8+：安装未知应用需用户先为本应用放行；未放行时带去设置页，回来再点一次
        if (!context.packageManager.canRequestPackageInstalls()) {
            actionError = PolyglotShare.openInstallSourcesSettings(context)
                ?: "请先允许安装未知应用，回来再点一次"
            return
        }
        actionError = PolyglotShare.installApk(context, apkFile)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = AbyssSpacing.Screen),
    ) {
        PolyglotHeader(onBack = onBack)

        Spacer(modifier = Modifier.size(AbyssSpacing.M))
        IntroCard()

        Spacer(modifier = Modifier.size(AbyssSpacing.Section))
        SectionHeader(title = "主格式（宿主）")
        HostPicker(
            selected = hostFormat,
            onSelect = { format ->
                hostFormat = format
                hostUri = null
                hostName = null
                artifact = null
                embeddedApk = null
                actionError = null
                state = PolyglotUiState.Idle
            },
        )

        Spacer(modifier = Modifier.size(AbyssSpacing.Section))
        SectionHeader(title = "附加格式")
        AttachmentPicker(
            selected = attachmentFormat,
            onSelect = { format ->
                attachmentFormat = format
                attachmentUri = null
                attachmentName = null
                artifact = null
                embeddedApk = null
                actionError = null
                state = PolyglotUiState.Idle
            },
        )

        plan?.let { currentPlan ->
            Spacer(modifier = Modifier.size(AbyssSpacing.Section))
            CompatibilityCard(
                plan = currentPlan,
                onShowEnv = { showEnv = true },
            )
        }

        Spacer(modifier = Modifier.size(AbyssSpacing.Section))
        FileCard(
            hostName = hostName,
            attachmentName = attachmentName,
            hostEnabled = hostFormat != null,
            onPickHost = {
                hostFormat?.let { launchHostPicker(it) }
            },
            onPickAttachment = {
                pickAttachment.launch(
                    arrayOf(
                        "application/zip",
                        "application/java-archive",
                        "application/vnd.android.package-archive",
                        "application/octet-stream",
                    ),
                )
            },
        )

        Spacer(modifier = Modifier.size(AbyssSpacing.Section))
        GenerateSection(
            plan = plan,
            hostSelected = hostUri != null,
            attachmentSelected = attachmentUri != null,
            working = state is PolyglotUiState.Working,
            onGenerate = { generate() },
        )

        Spacer(modifier = Modifier.size(AbyssSpacing.Section))
        when (val current = state) {
            is PolyglotUiState.Working -> WorkingCard(stage = current.stage)
            is PolyglotUiState.Success -> {
                val currentPlan = plan
                if (currentPlan != null) {
                    SuccessCard(
                        plan = currentPlan,
                        detection = current.detection,
                        sizeBytes = current.sizeBytes,
                        onOpen = { openResult() },
                        onShare = { shareResult() },
                        onInstall = { installEmbeddedApk() },
                    )
                }
            }

            is PolyglotUiState.Failed -> FailureCard(
                stage = current.stage,
                reason = current.reason,
                onShowReason = { showReason = true },
                onReset = { resetSelection() },
            )

            PolyglotUiState.Idle -> Unit
        }

        actionError?.let { message ->
            Spacer(modifier = Modifier.size(AbyssSpacing.S))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(modifier = Modifier.size(AbyssSpacing.XXXL))
    }

    if (showEnv && plan != null) {
        EnvDialog(plan = plan, onDismiss = { showEnv = false })
    }
    if (showConditional && plan != null) {
        ConditionalDialog(
            onConfirm = {
                showConditional = false
                generateNow()
            },
            onDismiss = { showConditional = false },
        )
    }
    val currentFailure = state
    if (showReason && currentFailure is PolyglotUiState.Failed) {
        ReasonDialog(
            detail = currentFailure.detail ?: currentFailure.reason,
            onDismiss = { showReason = false },
        )
    }
}

private fun persistPermission(context: android.content.Context, uri: Uri) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}

// ── 页头 ───────────────────────────────────────────────────────────────────

@Composable
private fun PolyglotHeader(onBack: () -> Unit) {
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
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
        }
        Text(
            text = "Polyglot 生成器",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        StatusChip(text = "高级 · 实验性", tone = ChipTone.WARN)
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

// ── 选择与说明 ─────────────────────────────────────────────────────────────

@Composable
private fun IntroCard() {
    AbyssCard {
        Text(
            text = "高级实验性工具",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = "宿主在前 + ZIP 类载体在后，流式拼接并修正目录偏移",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = "产物可能被安全软件标记，请勿用于绕过检测",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HostPicker(selected: HostFormat?, onSelect: (HostFormat) -> Unit) {
    val formats = HostFormat.entries.filter { it != HostFormat.EXE }
    Column(verticalArrangement = Arrangement.spacedBy(AbyssSpacing.S)) {
        formats.chunked(3).forEach { rowFormats ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
            ) {
                rowFormats.forEach { format ->
                    FilterChip(
                        selected = selected == format,
                        onClick = { onSelect(format) },
                        label = { Text(format.label) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - rowFormats.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AttachmentPicker(selected: AttachmentFormat, onSelect: (AttachmentFormat) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
    ) {
        AttachmentFormat.entries.forEach { format ->
            FilterChip(
                selected = selected == format,
                onClick = { onSelect(format) },
                label = { Text(format.label) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CompatibilityCard(plan: PolyglotPlan, onShowEnv: () -> Unit) {
    AbyssCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PolyglotBadge(plan.level)
            Spacer(modifier = Modifier.size(AbyssSpacing.S))
            Text(
                text = plan.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onShowEnv) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "兼容性说明",
                )
            }
        }
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = "验证环境：${plan.env}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PolyglotBadge(level: PolyglotLevel) {
    val tone = when (level) {
        PolyglotLevel.RELIABLE -> ChipTone.OK
        PolyglotLevel.CONDITIONAL -> ChipTone.WARN
        PolyglotLevel.BLOCKED -> ChipTone.ERROR
    }
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(tone.container)
            .padding(horizontal = AbyssSpacing.S, vertical = AbyssSpacing.XS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(tone.content),
        )
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = level.label,
            style = MaterialTheme.typography.labelSmall,
            color = tone.content,
        )
    }
}

@Composable
private fun FileCard(
    hostName: String?,
    attachmentName: String?,
    hostEnabled: Boolean,
    onPickHost: () -> Unit,
    onPickAttachment: () -> Unit,
) {
    AbyssCard {
        Text(
            text = "宿主文件",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = hostName ?: "未选择",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            OutlinedButton(onClick = onPickHost, enabled = hostEnabled) {
                Text(if (hostName == null) "选择" else "重选")
            }
        }

        Spacer(modifier = Modifier.size(AbyssSpacing.M))
        Text(
            text = "附加文件",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = attachmentName ?: "未选择",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            OutlinedButton(onClick = onPickAttachment) {
                Text(if (attachmentName == null) "选择" else "重选")
            }
        }
    }
}

@Composable
private fun GenerateSection(
    plan: PolyglotPlan?,
    hostSelected: Boolean,
    attachmentSelected: Boolean,
    working: Boolean,
    onGenerate: () -> Unit,
) {
    val enabled = plan != null &&
        plan.level != PolyglotLevel.BLOCKED &&
        hostSelected &&
        attachmentSelected &&
        !working
    Button(
        onClick = onGenerate,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (working) "生成中" else "生成")
    }
    if (plan?.level == PolyglotLevel.CONDITIONAL) {
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = "有条件组合需二次确认",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (plan?.level == PolyglotLevel.BLOCKED) {
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = plan.reason,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

// ── 三态与结果 ─────────────────────────────────────────────────────────────

@Composable
private fun WorkingCard(stage: WorkStage) {
    AbyssCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AbyssLoadingIndicator(modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.size(AbyssSpacing.S))
            Text(
                text = stage.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = when (stage) {
                WorkStage.CONCAT -> "流式写入 cacheDir/polyglot"
                WorkStage.PATCH -> "修正中央目录与 EOCD 偏移"
                WorkStage.DETECT -> "宿主轨 + ZIP 轨双轨校验"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FailureCard(
    stage: WorkStage?,
    reason: String,
    onShowReason: () -> Unit,
    onReset: () -> Unit,
) {
    AbyssCard {
        Text(
            text = "生成失败",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(modifier = Modifier.size(AbyssSpacing.XS))
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (stage != null) {
            Spacer(modifier = Modifier.size(AbyssSpacing.XS))
            Text(
                text = "阶段：${stage.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.size(AbyssSpacing.M))
        Row {
            if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
            OutlinedButton(onClick = onShowReason) {
                Text("查看原因")
            }
            Spacer(modifier = Modifier.size(AbyssSpacing.S))
            OutlinedButton(onClick = onReset) {
                Text("重新选择")
            }
        }
    }
}

@Composable
private fun SuccessCard(
    plan: PolyglotPlan,
    detection: PolyglotDetection,
    sizeBytes: Long,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onInstall: () -> Unit,
) {
    AbyssCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PolyglotBadge(plan.level)
            Spacer(modifier = Modifier.size(AbyssSpacing.S))
            Text(
                text = "生成完成",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.size(AbyssSpacing.S))
        InfoRow(label = "宿主轨", value = detection.hostTrack)
        InfoRow(label = "ZIP 轨", value = detection.zipTrack)
        InfoRow(label = "文件大小", value = formatBytes(sizeBytes))
        InfoRow(label = "验证环境", value = plan.env)
        Spacer(modifier = Modifier.size(AbyssSpacing.S))
        Text(
            text = "ZipInputStream 类解析器不适用，属预期行为",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "等级不是全平台承诺，产物可能被安全软件标记",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.size(AbyssSpacing.M))
        if (plan.attachment == AttachmentFormat.APK) {
            Text(
                text = "合成文件本身不能安装，可安装的是内含的原 APK",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.size(AbyssSpacing.S))
            Row {
                Button(onClick = onInstall, modifier = Modifier.weight(1f)) {
                    Text("安装内含 APK")
                }
                Spacer(modifier = Modifier.size(AbyssSpacing.S))
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Text("分享 APK")
                }
            }
            TextButton(onClick = onOpen) {
                Text("以主格式打开")
            }
        } else {
            Row {
                Button(onClick = onOpen, modifier = Modifier.weight(1f)) {
                    Text("以主格式打开")
                }
                Spacer(modifier = Modifier.size(AbyssSpacing.S))
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Text("以附加格式分享")
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    val kilobytes = bytes / 1024.0
    return if (kilobytes >= 1024.0) {
        "%.1f MB".format(Locale.US, kilobytes / 1024.0)
    } else {
        "%.1f KB".format(Locale.US, kilobytes)
    }
}

// ── 对话框 ─────────────────────────────────────────────────────────────────

@Composable
private fun EnvDialog(plan: PolyglotPlan, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("兼容性说明") },
        text = {
            Column {
                Text(
                    text = "等级：${plan.level.label}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.size(AbyssSpacing.S))
                Text(
                    text = "验证环境：${plan.env}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.size(AbyssSpacing.S))
                Text(
                    text = "等级不是全平台承诺，接收方解析器差异可能导致失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "ZIP 轨仅承诺中央目录完整，ZipInputStream 类解析器不适用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("知道了")
            }
        },
    )
}

@Composable
private fun ConditionalDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("有条件组合") },
        text = {
            Text(
                text = "该组合依赖接收方解析器容错，确认继续生成？",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("继续")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun ReasonDialog(detail: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("失败原因") },
        text = {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        },
    )
}
