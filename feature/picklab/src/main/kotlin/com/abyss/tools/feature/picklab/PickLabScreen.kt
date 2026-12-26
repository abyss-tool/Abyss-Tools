package com.abyss.tools.feature.picklab

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 取色器页（N-COLP-001）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - v1 从图片取色（SAF 选图），不申请 MediaProjection（避免每次系统弹窗的
 *    体验歧义）—— 屏幕实时取色列入 backlog；
 *  - 拖动十字准星读位图像素；alpha 不参与展示（如实说明）；
 *  - 历史 20 条（相邻同色合并），落本应用 SharedPreferences。
 */
@Composable
fun PickLabScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var picked by remember { mutableStateOf<Int?>(null) }
    var cross by remember { mutableStateOf<Offset?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(loadHistory(context)) }

    suspend fun loadBitmap(context: Context, uri: Uri) {
        notice = null
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                // 两段解码：bounds 拿原始尺寸 → sampleSize 按 2048 边预算下采样
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    ?: throw IOException("无法读取所选图片")
                val decode = BitmapFactory.Options().apply {
                    inSampleSize = PickColor.sampleSizeFor(bounds.outWidth, bounds.outHeight, 2048)
                }
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decode)
                        ?: throw IOException("图片解码失败（可能格式不支持）")
                }
            }
        }
        outcome.fold(
            onSuccess = {
                bitmap = it
                picked = null
                cross = null
            },
            onFailure = { notice = it.message ?: "打开图片失败" },
        )
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) scope.launch { loadBitmap(context, uri) } }

    fun copy(text: String, label: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("abyss-pick", text))
        notice = "$label 已复制：$text"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PickHeader(onBack)
        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (bitmap == null) {
            Box(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "取色器",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "选择图片后在图上拖动取色，复制 HEX / RGB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(12.dp))
                    FilledTonalButton(
                        onClick = { picker.launch(arrayOf("image/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = "选择图片",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "屏幕实时取色列入后续批次（避免 MediaProjection 弹窗的体验歧义）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            return@Column
        }
        val bmp = bitmap!!
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f).padding(8.dp)) {
            val boxWidth = constraints.maxWidth.toFloat()
            val boxHeight = constraints.maxHeight.toFloat()
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.large)
                    .pointerInput(bmp) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                cross = offset
                                PickColor.toPixel(boxWidth, boxHeight, bmp.width, bmp.height, offset.x, offset.y)
                                    ?.let { (px, py) -> picked = bmp.getPixel(px, py) }
                            },
                            onDrag = { change, _ ->
                                cross = change.position
                                PickColor.toPixel(boxWidth, boxHeight, bmp.width, bmp.height, change.position.x, change.position.y)
                                    ?.let { (px, py) -> picked = bmp.getPixel(px, py) }
                            },
                        )
                    },
            ) {
                val scale = minOf(boxWidth / bmp.width, boxHeight / bmp.height)
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val offsetX = (boxWidth - drawW) / 2f
                val offsetY = (boxHeight - drawH) / 2f
                drawImage(
                    image = bmp.asImageBitmap(),
                    dstOffset = androidx.compose.ui.unit.IntOffset(offsetX.toInt(), offsetY.toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(drawW.toInt(), drawH.toInt()),
                )
                cross?.let { point ->
                    if (point.x >= offsetX && point.x <= offsetX + drawW &&
                        point.y >= offsetY && point.y <= offsetY + drawH
                    ) {
                        val ringColor = if (picked?.let(PickColor::isLight) == true) Color.Black else Color.White
                        drawCircle(color = ringColor, radius = 22f, center = point, style = Stroke(width = 3f))
                        drawCircle(color = ringColor.copy(alpha = 0.5f), radius = 34f, center = point, style = Stroke(width = 1.5f))
                        drawLine(ringColor, Offset(point.x - 46f, point.y), Offset(point.x - 28f, point.y), 2f)
                        drawLine(ringColor, Offset(point.x + 28f, point.y), Offset(point.x + 46f, point.y), 2f)
                        drawLine(ringColor, Offset(point.x, point.y - 46f), Offset(point.x, point.y - 28f), 2f)
                        drawLine(ringColor, Offset(point.x, point.y + 28f), Offset(point.x, point.y + 46f), 2f)
                    }
                }
            }
        }
        picked?.let { argb ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(Color(argb)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = PickColor.hex(argb),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "RGB ${PickColor.rgb(argb)} · INT ${PickColor.intText(argb)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AssistChip(
                    onClick = { copy(PickColor.hex(argb), "HEX") },
                    label = { Text("HEX", style = MaterialTheme.typography.labelLargeEmphasized) },
                )
                AssistChip(
                    onClick = { copy(PickColor.rgb(argb), "RGB") },
                    label = { Text("RGB", style = MaterialTheme.typography.labelLargeEmphasized) },
                )
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                FilledTonalButton(
                    onClick = {
                        history = PickColor.pushHistory(history, argb).also { saveHistory(context, it) }
                        notice = "已存入历史"
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = "存入历史",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
        if (history.isNotEmpty()) {
                Text(
                    text = "历史（${history.size}/${PickColor.HISTORY_LIMIT}，相邻同色合并）",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(history) { color ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(Color(color)),
                        )
                        Spacer(Modifier.size(10.dp))
                        Text(
                            text = "${PickColor.hex(color)} · ${PickColor.rgb(color)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { copy(PickColor.hex(color), "HEX") }) {
                            Text("复制", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.size(8.dp))
    }
}

// 历史用逗号拼接字符串持久化（StringSet 无序会丢入栈顺序 —— 契约要求 20 条保序）。
private fun loadHistory(context: Context): List<Int> {
    val raw = context.getSharedPreferences("abyss_picklab", Context.MODE_PRIVATE)
        .getString("history", null) ?: return emptyList()
    return raw.split(',').mapNotNull { it.trim().toIntOrNull() }
}

private fun saveHistory(context: Context, history: List<Int>) {
    context.getSharedPreferences("abyss_picklab", Context.MODE_PRIVATE)
        .edit().putString("history", history.joinToString(",")).apply()
}

@Composable
private fun PickHeader(onBack: () -> Unit) {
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
            text = "取色器",
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回") }
        }
    }
}
