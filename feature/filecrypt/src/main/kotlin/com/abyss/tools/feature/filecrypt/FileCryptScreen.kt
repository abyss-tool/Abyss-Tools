package com.abyss.tools.feature.filecrypt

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 文件加密页（N-ENCR-001）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - AES-256-GCM 流式加密，PBKDF2 派生 21 万迭代（OWASP 口径），abyssenc-v1
 *    容器；密码不落盘；
 *  - 错密码在探针块即拒（不用解完整个文件才知道错）；
 *  - 解密只认深渊容器魔数（不猜其他格式）；后半段损坏 → 完整性校验拒绝，
 *    半成品不落目标位置。
 */
@Composable
fun FileCryptScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf<Mode?>(null) }
    var pendingInput by remember { mutableStateOf<android.net.Uri?>(null) }
    var displayName by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var sizeKnown by remember { mutableStateOf(0L) }

    fun runJob(currentMode: Mode, input: android.net.Uri, output: android.net.Uri, pwd: String, encrypting: Boolean) {
        scope.launch {
            busy = true
            progress = 0f
            notice = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(input)?.use { source ->
                        context.contentResolver.openOutputStream(output, "wt")?.use { sink ->
                            val total = if (sizeKnown > 0) sizeKnown else 0L
                            if (encrypting) {
                                FileCryptKernel.encrypt(source, sink, pwd) { done ->
                                    if (total > 0) progress = done.toFloat() / total
                                }
                            } else {
                                FileCryptKernel.decrypt(source, sink, pwd) { done ->
                                    if (total > 0) progress = done.toFloat() / total
                                }
                            }
                        } ?: throw IOException("目标位置不可写")
                    } ?: throw IOException("无法读取所选文件")
                }
            }
            busy = false
            progress = null
            result.fold(
                onSuccess = {
                    notice = if (encrypting) "加密完成（abyssenc-v1 容器）" else "解密完成"
                    mode = null
                    pendingInput = null
                    displayName = null
                    password = ""
                    confirm = ""
                },
                onFailure = { notice = it.message ?: "操作失败（目标半成品已丢弃）" },
            )
        }
    }


    val pickInput = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingInput = uri
            displayName = queryName(context, uri)
            sizeKnown = querySize(context, uri)
            notice = null
            progress = null
        }
    }

    val saveEncrypted = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            runJob(mode!!, pendingInput!!, uri, password, true)
        }
    }

    val saveDecrypted = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            runJob(mode!!, pendingInput!!, uri, password, false)
        }
    }

    fun startEncrypt() {
        mode = Mode.ENCRYPT
        password = ""
        confirm = ""
        pickInput.launch(arrayOf("*/*"))
    }

    fun startDecrypt() {
        mode = Mode.DECRYPT
        password = ""
        confirm = ""
        pickInput.launch(arrayOf("*/*"))
    }

    fun validateAndRun() {
        val name = displayName ?: return
        if (password.isEmpty()) {
            notice = "密码为空，请输入"
            return
        }
        if (mode == Mode.ENCRYPT && password != confirm) {
            notice = "两次输入的密码不一致"
            return
        }
        if (mode == Mode.ENCRYPT && password.length < 6) {
            notice = "密码至少 6 位（太短的密码容易在离线攻击中试出）"
            return
        }
        if (mode == Mode.DECRYPT) {
            // 轻量预检：探针快失败（错密码不用解完整份）
            scope.launch {
                busy = true
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(pendingInput!!)!!.use { input ->
                            FileCryptKernel.verifyPassword(input, password)
                        }
                    }.getOrDefault(false)
                }
                busy = false
                if (ok) {
                    val target = name.removeSuffix(".abyssenc").ifEmpty { "decrypted.bin" }
                    saveDecrypted.launch(target)
                } else {
                    notice = "密码错误或文件已损坏（探针校验失败）"
                }
            }
        } else {
            saveEncrypted.launch("$name.abyssenc")
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CryptHeader(onBack)
        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (busy && progress != null) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .size(0.dp, 6.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth(progress!!.coerceIn(0f, 1f))
                            .size(0.dp, 6.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        when (mode) {
            null -> Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "文件加密与解密",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "AES-256-GCM 流式加密 · PBKDF2 21 万迭代 · 密码不落盘",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(14.dp))
                FilledTonalButton(
                    onClick = { startEncrypt() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = "加密一个文件",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                Spacer(Modifier.size(6.dp))
                FilledTonalButton(
                    onClick = { startDecrypt() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = "解密 .abyssenc 文件",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            else -> {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    displayName?.let {
                        InfoRow(label = "文件", value = it)
                        if (sizeKnown > 0) InfoRow(label = "大小", value = formatSize(sizeKnown))
                    }
                    InfoRow(
                        label = "动作",
                        value = if (mode == Mode.ENCRYPT) "加密 → .abyssenc" else "解密 abyssenc-v1",
                    )
                    LabeledStatusChip(
                        text = if (mode == Mode.ENCRYPT) "错密码在探针块即拒" else "只认深渊容器魔数",
                        tone = ChipTone.NEUTRAL,
                    )
                    Spacer(Modifier.size(8.dp))
                    PasswordField(
                        value = password,
                        onValueChange = { password = it },
                        label = if (mode == Mode.ENCRYPT) "密码（≥6 位）" else "密码",
                    )
                    if (mode == Mode.ENCRYPT) {
                        Spacer(Modifier.size(6.dp))
                        PasswordField(value = confirm, onValueChange = { confirm = it }, label = "再输一次密码")
                    }
                    Spacer(Modifier.size(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            enabled = !busy && pendingInput != null,
                            onClick = { validateAndRun() },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (mode == Mode.ENCRYPT) "选择保存位置并加密" else "校验密码并解密",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                mode = null
                                pendingInput = null
                                displayName = null
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("取消") }
                    }
                }
            }
        }
        if (mode == null && displayName == null) {
            Box(Modifier.fillMaxSize()) {
                EmptyState(
                    title = "SAF 进出",
                    message = "加密 / 解密都经 SAF 选档与保存，不留后台任务",
                )
            }
        }
    }
}

private enum class Mode { ENCRYPT, DECRYPT }

@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        label = { Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        trailingIcon = {
            TextButton(onClick = { visible = !visible }) {
                Text(if (visible) "隐藏" else "显示", color = MaterialTheme.colorScheme.primary)
            }
        },
    )
}

@Composable
private fun CryptHeader(onBack: () -> Unit) {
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
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
        }
        Text(
            text = "文件加密",
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回") }
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "$bytes B" else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
}

private fun queryName(context: android.content.Context, uri: android.net.Uri): String? =
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }

private fun querySize(context: android.content.Context, uri: android.net.Uri): Long =
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getLong(index) else 0L
        } ?: 0L
