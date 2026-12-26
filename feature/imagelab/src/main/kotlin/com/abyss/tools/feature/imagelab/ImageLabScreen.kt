@file:OptIn(ExperimentalMaterial3Api::class) // Slider / SegmentedButton：material3 实验标记按需 OptIn

package com.abyss.tools.feature.imagelab

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 选图过滤：系统文档选择器的图片通配 MIME（零存储权限）。 */
private const val IMAGE_MIME: String = "image/*"

/** 管线重算去抖：滑杆与裁剪拖动的连续变更只在停顿后渲染一次。 */
private const val PIPELINE_DEBOUNCE_MS: Long = 150L

private val PREVIEW_MIN_HEIGHT = 180.dp
private val PREVIEW_MAX_HEIGHT = 320.dp
private val CROP_HANDLE_TOUCH = 24.dp

/** 缩放档位 chip 的选项（百分比档单独带滑杆）。 */
private enum class ScaleChoice(val label: String) {
    ORIGINAL("原图"),
    EDGE_1920("1920"),
    EDGE_1080("1080"),
    EDGE_720("720"),
    PERCENT("百分比"),
    ;

    fun matches(mode: ScaleMode): Boolean = when (this) {
        PERCENT -> mode is ScaleMode.Percent
        else -> mode == ScaleMode.Tier(tier())
    }

    private fun tier(): LongEdgeTier = when (this) {
        ORIGINAL -> LongEdgeTier.ORIGINAL
        EDGE_1920 -> LongEdgeTier.EDGE_1920
        EDGE_1080 -> LongEdgeTier.EDGE_1080
        EDGE_720 -> LongEdgeTier.EDGE_720
        PERCENT -> LongEdgeTier.ORIGINAL
    }

    fun mode(percent: Int): ScaleMode = if (this == PERCENT) ScaleMode.percent(percent) else ScaleMode.Tier(tier())
}

/** 处理结果统计：导出目标尺寸 + 体积估算。 */
private data class OutputStats(val target: PixelSize, val estimate: ImageBytes.SizeEstimate)

/**
 * 图像实验室页 —— 纯平台 API 的本地图片处理（规格 `N-IMG-001`）。
 *
 * 处理管线：选图（SAF）→ 解码降采样 → 缩放 / 格式与质量 / 裁剪 / EXIF →
 * 导出分享。每个参数变更都触发真实的位图重渲染，预览即时更新。
 *
 * 能力与诚实边界（页面文案同步声明，不藏在代码里）：
 *  - 图片全程在本机处理：不联网、不申请存储权限、不修改原图，只生成新文件；
 *  - 重编码必然丢失原文件的元数据：「去除 EXIF」是默认且确定的结果，去除后
 *    不可恢复；关闭开关时尽力把时间 / 相机 / 位置写回导出文件，是否成功
 *    以导出结果为准（部分格式系统不支持写回）；
 *  - 体积是估算值：预览结果与导出目标同尺寸时取编码值，否则按像素比例外推，
 *    真实体积以导出文件为准；
 *  - 原图档位按原分辨率解码，超大图可能内存不足，届时页面给出降档提示。
 *
 * 数据纪律：源图加载 / 处理结果 / 导出三处全部走 UiState 三态
 * （Loading / Error / Data），重算期间保留上一次的真实结果位图。
 */
@Composable
fun ImageLabScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    /** null = 尚未选图（空态引导）。 */
    var sourceState by remember { mutableStateOf<UiState<ImageLabIo.Source>?>(null) }

    /** 已转正的预览源位图（裁剪编辑器的底图，也是预览渲染的输入）。 */
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var plan by remember { mutableStateOf(ImagePlan()) }
    var cropEditing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var stats by remember { mutableStateOf<UiState<OutputStats>?>(null) }
    var exportState by remember { mutableStateOf<UiState<ImageLabIo.ExportResult>?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    /**
     * 唯一选图动作：复制到缓存 → 探测尺寸与 EXIF → 降采样解码并转正。
     * 任一步失败都落到 UiState.Error（人话 + 可重新选图），旧源在解码结束后
     * 才释放，中途失败不影响已加载的图片。
     */
    fun loadSource(uri: Uri) {
        val previous = (sourceState as? UiState.Data)?.value
        sourceState = UiState.Loading
        sourceBitmap = null
        preview = null
        stats = null
        exportState = null
        actionError = null
        cropEditing = false
        plan = ImagePlan()
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { ImageLabIo.importSource(context, uri) }
            outcome.fold(
                onSuccess = { loaded ->
                    val prepared = withContext(Dispatchers.Default) {
                        runCatching {
                            val raw = ImageLabIo.decodePreview(loaded)
                            val upright = ImageLabIo.orient(raw, loaded.info.orientation) ?: raw
                            if (upright !== raw) raw.recycle()
                            upright
                        }
                    }
                    prepared.fold(
                        onSuccess = { bitmap ->
                            sourceBitmap = bitmap
                            sourceState = UiState.Data(loaded)
                        },
                        onFailure = { failure ->
                            ImageLabIo.release(loaded)
                            sourceState = UiState.Error(ImageLabIo.describeFailure(failure))
                        },
                    )
                },
                onFailure = { failure ->
                    sourceState = UiState.Error(ImageLabIo.describeFailure(failure))
                },
            )
            previous?.let(ImageLabIo::release)
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadSource(uri)
    }

    fun pick() {
        pickImage.launch(arrayOf(IMAGE_MIME))
    }

    /** 参数变更的统一入口：退出裁剪编辑并清掉上一次导出结果。 */
    fun updatePlan(transform: (ImagePlan) -> ImagePlan) {
        plan = transform(plan)
        cropEditing = false
        exportState = null
        actionError = null
    }

    /** 选择裁剪预设：比例预设重置为最大居中矩形，自由预设沿用当前框。 */
    fun selectCrop(preset: CropPreset, upright: PixelSize) {
        plan = if (preset == CropPreset.NONE) {
            plan.copy(crop = null)
        } else {
            val rect = if (preset == CropPreset.FREE) {
                plan.crop?.rect ?: ImageOpsPlanner.defaultCropRect(upright, preset)
            } else {
                ImageOpsPlanner.defaultCropRect(upright, preset)
            }
            plan.copy(crop = CropSpec(preset = preset, rect = rect))
        }
        cropEditing = preset != CropPreset.NONE
        exportState = null
        actionError = null
    }

    // 离开页面释放源图缓存副本；进入页面清理过期缓存残留。
    DisposableEffect(Unit) {
        onDispose { (sourceState as? UiState.Data)?.value?.let(ImageLabIo::release) }
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { ImageLabIo.pruneCache(context) }
    }

    val loadedSource = (sourceState as? UiState.Data)?.value

    /**
     * 处理管线：参数或源图变化即重渲染（去抖）。渲染与体积估算在后台线程
     * 完成，失败时清空预览并给出人话，不保留与当前参数不符的旧结果。
     */
    LaunchedEffect(loadedSource, plan) {
        val source = loadedSource ?: return@LaunchedEffect
        val input = sourceBitmap ?: return@LaunchedEffect
        delay(PIPELINE_DEBOUNCE_MS)
        stats = UiState.Loading
        val outcome = withContext(Dispatchers.Default) {
            runCatching {
                val target = ImageOpsPlanner.targetSize(source.info.uprightSize, plan.crop, plan.scale)
                val bitmap = ImageLabIo.renderPreview(input, plan, target)
                val measured = ImageLabIo.measureEncodedBytes(bitmap, plan.format, plan.quality)
                val estimate = ImageBytes.estimateExportBytes(
                    measuredBytes = measured,
                    measuredPixels = bitmap.width.toLong() * bitmap.height.toLong(),
                    targetPixels = target.pixels,
                )
                bitmap to OutputStats(target = target, estimate = estimate)
            }
        }
        outcome.fold(
            onSuccess = { (bitmap, output) ->
                preview = bitmap.asImageBitmap()
                stats = UiState.Data(output)
            },
            onFailure = { failure ->
                preview = null
                stats = UiState.Error(ImageLabIo.describeFailure(failure), retryable = false)
            },
        )
    }

    /** 导出并分享：导出失败落 UiState.Error；导出成功但分享失败时文件保留，可再次分享。 */
    fun exportNow() {
        val source = loadedSource ?: return
        if (exportState == UiState.Loading) return
        exportState = UiState.Loading
        actionError = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { ImageLabIo.export(context, source, plan) }
            outcome.fold(
                onSuccess = { result ->
                    exportState = UiState.Data(result)
                    ImageLabIo.share(context, result).onFailure { failure ->
                        actionError = "文件已导出，但分享失败：${ImageLabIo.describeFailure(failure)}"
                    }
                },
                onFailure = { failure ->
                    exportState = UiState.Error(ImageLabIo.describeFailure(failure))
                },
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ImageLabHeader(title = "图像实验室", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val state = sourceState) {
                null -> item(key = "idle") {
                    IdleCard(onPick = ::pick)
                }

                UiState.Loading -> item(key = "loading") {
                    LoadingState(message = "正在读取图片…")
                }

                is UiState.Error -> item(key = "error") {
                    ErrorState(
                        message = "无法读取图片：${state.message}",
                        onRetry = ::pick,
                    )
                }

                is UiState.Data -> {
                    val source = state.value
                    val info = source.info
                    val upright = info.uprightSize
                    val editor = sourceBitmap
                    val cropSpec = plan.crop
                    val cropAspect = cropSpec?.let { ImageOpsPlanner.presetAspect(it.preset, upright) }

                    item(key = "source") {
                        SourceCard(info = info, onPick = ::pick)
                    }

                    // ── 预览：裁剪编辑时显示源图 + 裁剪框，否则显示处理结果 ──
                    item(key = "preview") {
                        val editorImage = remember(editor) { editor?.asImageBitmap() }
                        if (cropEditing && cropSpec != null && editorImage != null) {
                            CropOverlay(
                                bitmap = editorImage,
                                rect = cropSpec.rect,
                                aspect = cropAspect,
                                source = upright,
                                onRectChange = { rect ->
                                    plan = plan.copy(crop = cropSpec.copy(rect = rect))
                                },
                            )
                        } else {
                            ResultPreview(preview = preview, stats = stats)
                        }
                    }

                    item(key = "scale") {
                        ScaleCard(
                            source = upright,
                            crop = cropSpec,
                            scale = plan.scale,
                            onScaleChange = { mode -> updatePlan { it.copy(scale = mode) } },
                        )
                    }

                    item(key = "format") {
                        FormatCard(
                            format = plan.format,
                            quality = plan.quality,
                            onFormatChange = { format -> updatePlan { it.copy(format = format) } },
                            onQualityChange = { quality -> updatePlan { it.copy(quality = quality) } },
                        )
                    }

                    item(key = "crop") {
                        CropCard(
                            preset = cropSpec?.preset ?: CropPreset.NONE,
                            editing = cropEditing,
                            rect = cropSpec?.rect,
                            source = upright,
                            onSelect = { preset -> selectCrop(preset, upright) },
                            onEdit = { cropEditing = true },
                            onDone = { cropEditing = false },
                        )
                    }

                    item(key = "exif") {
                        ExifCard(
                            info = info,
                            stripExif = plan.stripExif,
                            onStripExifChange = { strip ->
                                plan = plan.copy(stripExif = strip)
                                exportState = null
                                actionError = null
                            },
                        )
                    }

                    item(key = "export") {
                        ExportCard(
                            stats = stats,
                            exportState = exportState,
                            sourceBytes = info.byteSize,
                            onExport = ::exportNow,
                            onShare = { result ->
                                ImageLabIo.share(context, result).onFailure { failure ->
                                    actionError = "分享失败：${ImageLabIo.describeFailure(failure)}"
                                }
                            },
                        )
                    }

                    item(key = "boundary") {
                        Text(
                            text = "图片全程在本机处理，不联网，不修改原图，只生成新文件",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ── 页头（navhub DetailHeader 的模块内拷贝 —— 那边 internal 跨模块不可见，
//    appmgr / netaudit / logcat 同款处理）────────────────────────────────────

@Composable
private fun ImageLabHeader(title: String, onBack: () -> Unit) {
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

/** 空态：选图引导 + 入口按钮。 */
@Composable
private fun IdleCard(onPick: () -> Unit) {
    AbyssCard(modifier = Modifier.fillMaxWidth()) {
        EmptyState(
            title = "还没有选择图片",
            message = "选择一张图片开始处理，支持 JPEG、PNG、WebP 等常见格式",
        )
        Button(onClick = onPick, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.size(4.dp))
            Text(text = "选择图片")
        }
    }
}

/** 源图信息行：文件名 / 原始尺寸 / 体积 + 更换图片。 */
@Composable
private fun SourceCard(info: ImageLabIo.SourceInfo, onPick: () -> Unit) {
    AbyssCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "原始 ${info.rawSize.width} × ${info.rawSize.height} · ${ImageBytes.humanize(info.byteSize)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onPick) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "更换图片",
                )
            }
        }
    }
}

/** 分区卡：标题 + 右侧补充信息 + 正文（AbyssCard 是色彩与形状的唯一入口）。 */
@Composable
private fun SectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    AbyssCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        Spacer(Modifier.size(8.dp))
        content()
    }
}

/**
 * 参数在外部被重置（换图 / 切回档位）时把滑杆拉回对应位置。
 * 拖动中滑杆值与取整后的参数相差不超过半格，不与手势争抢。
 */
@Composable
private fun SyncSliderState(state: SliderState, value: Int) {
    LaunchedEffect(state, value) {
        if (abs(state.value - value.toFloat()) > 0.5f) state.value = value.toFloat()
    }
}

/** 单选分段行：互斥档位经 SingleChoiceSegmentedButtonRow（HUD 档自动换装，不再横滚平铺）。 */
@Composable
private fun <T> ChipRow(
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            HudSegmentedButton(
                selected = selected(option),
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) {
                Text(label(option))
            }
        }
    }
}

/**
 * 处理结果预览。重算期间保留上一次的真实结果位图并叠加小菊花；没有可用
 * 结果时按 UiState 显示骨架等待或失败原因（不显示占位假图）。
 */
@Composable
private fun ResultPreview(preview: ImageBitmap?, stats: UiState<OutputStats>?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PREVIEW_MIN_HEIGHT, max = PREVIEW_MAX_HEIGHT)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        val current = preview
        if (current == null) {
            val error = stats as? UiState.Error
            if (error == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "预览失败：${error.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "调整缩放档位或裁剪范围后自动重试",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Image(
                bitmap = current,
                contentDescription = "处理结果预览",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(
                        ratio = current.width.toFloat() / current.height.toFloat(),
                        matchHeightConstraintsFirst = current.height > current.width,
                    ),
            )
            if (stats == UiState.Loading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

/**
 * 裁剪编辑器：源图铺满与图片同比例的框，叠加压暗遮罩与裁剪框。
 * 手势：框内拖动移动，拖动四角缩放；框外不响应。坐标在归一化空间运算
 * （[CropGeometry]），与显示尺寸无关。
 */
@Composable
private fun CropOverlay(
    bitmap: ImageBitmap,
    rect: CropRect,
    aspect: Double?,
    source: PixelSize,
    onRectChange: (CropRect) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val maxWidthPx = constraints.maxWidth.toFloat().takeIf { it.isFinite() && it > 0f }
            ?: with(density) { 360.dp.toPx() }
        val maxHeightPx = with(density) { PREVIEW_MAX_HEIGHT.toPx() }
        val fit = minOf(maxWidthPx / bitmap.width, maxHeightPx / bitmap.height).coerceAtLeast(0f)
        val boxWidthPx = (bitmap.width * fit).roundToInt()
        val boxHeightPx = (bitmap.height * fit).roundToInt()
        val slopPx = with(density) { CROP_HANDLE_TOUCH.toPx() }
        var handle by remember { mutableStateOf<CropGeometry.Handle?>(null) }
        // 手势块不以 rect 为 key：拖动中每帧都在变，重建手势块会打断进行中的拖动。
        val currentRect by rememberUpdatedState(rect)
        val scrim = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)
        val frame = MaterialTheme.colorScheme.primary
        val strokePx = with(density) { 2.dp.toPx() }
        val handleRadiusPx = with(density) { 6.dp.toPx() }

        Box(
            modifier = Modifier
                .size(with(density) { boxWidthPx.toDp() }, with(density) { boxHeightPx.toDp() })
                .clip(MaterialTheme.shapes.large)
                .pointerInput(aspect, source, boxWidthPx, boxHeightPx) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            handle = CropGeometry.hitTest(
                                rect = currentRect,
                                x = offset.x / boxWidthPx,
                                y = offset.y / boxHeightPx,
                                slopX = slopPx / boxWidthPx,
                                slopY = slopPx / boxHeightPx,
                            )
                        },
                        onDragEnd = { handle = null },
                        onDragCancel = { handle = null },
                    ) { change, dragAmount ->
                        change.consume()
                        val active = handle ?: return@detectDragGestures
                        onRectChange(
                            CropGeometry.drag(
                                rect = currentRect,
                                handle = active,
                                dx = dragAmount.x / boxWidthPx,
                                dy = dragAmount.y / boxHeightPx,
                                aspect = aspect,
                                source = source,
                            ),
                        )
                    }
                },
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = "裁剪编辑",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCropFrame(
                    rect = rect,
                    scrim = scrim,
                    frame = frame,
                    stroke = strokePx,
                    handleRadius = handleRadiusPx,
                )
            }
        }
    }
}

/** 裁剪框绘制：框外四条边带压暗 + 边框 + 四个角柄（颜色全部来自主题 role）。 */
private fun DrawScope.drawCropFrame(
    rect: CropRect,
    scrim: Color,
    frame: Color,
    stroke: Float,
    handleRadius: Float,
) {
    val width = size.width
    val height = size.height
    val left = rect.left * width
    val right = rect.right * width
    val top = rect.top * height
    val bottom = rect.bottom * height
    drawRect(color = scrim, topLeft = Offset(0f, 0f), size = Size(width, top))
    drawRect(color = scrim, topLeft = Offset(0f, bottom), size = Size(width, height - bottom))
    drawRect(color = scrim, topLeft = Offset(0f, top), size = Size(left, bottom - top))
    drawRect(color = scrim, topLeft = Offset(right, top), size = Size(width - right, bottom - top))
    drawRect(
        color = frame,
        topLeft = Offset(left, top),
        size = Size(right - left, bottom - top),
        style = Stroke(width = stroke),
    )
    listOf(
        Offset(left, top),
        Offset(right, top),
        Offset(left, bottom),
        Offset(right, bottom),
    ).forEach { corner -> drawCircle(color = frame, radius = handleRadius, center = corner) }
}

/** 缩放卡：长边档位 chip + 百分比滑杆 + 输出尺寸读数。 */
@Composable
private fun ScaleCard(
    source: PixelSize,
    crop: CropSpec?,
    scale: ScaleMode,
    onScaleChange: (ScaleMode) -> Unit,
) {
    val target = ImageOpsPlanner.targetSize(source, crop, scale)
    val percent = (scale as? ScaleMode.Percent)?.percent
    SectionCard(
        title = "缩放",
        trailing = {
            Text(
                text = "${target.width} × ${target.height}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        },
    ) {
        ChipRow(
            options = ScaleChoice.entries,
            selected = { it.matches(scale) },
            label = { it.label },
            onSelect = { choice -> onScaleChange(choice.mode(percent ?: DEFAULT_PERCENT)) },
        )
        if (percent != null) {
            val slider = rememberSliderState(value = percent.toFloat(), trackRange = 1f..100f)
            SyncSliderState(state = slider, value = percent)
            Text(
                text = "缩放比例：$percent%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                state = slider,
                onValueChange = { value -> onScaleChange(ScaleMode.percent(value.roundToInt())) },
            )
        }
        val base = ImageOpsPlanner.cropBaseSize(source, crop)
        if (scale == ScaleMode.ORIGINAL && ImageOpsPlanner.isLargeForOriginal(base)) {
            Text(
                text = "原图档位按原分辨率解码，超大图可能内存不足，失败请改用 1920 档位",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** 格式卡：格式 chip + 质量滑杆（仅有损格式显示）+ 旧系统的 WebP 无损说明。 */
@Composable
private fun FormatCard(
    format: ImageFormat,
    quality: Int,
    onFormatChange: (ImageFormat) -> Unit,
    onQualityChange: (Int) -> Unit,
) {
    val formats = remember {
        ImageFormat.entries.filter { it != ImageFormat.WEBP_LOSSLESS || ImageLabIo.supportsLosslessWebp }
    }
    SectionCard(
        title = "格式",
        trailing = {
            Text(
                text = if (format.supportsQuality) "质量 $quality" else "无损",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        },
    ) {
        ChipRow(
            options = formats,
            selected = { it == format },
            label = { it.label },
            onSelect = onFormatChange,
        )
        if (format.supportsQuality) {
            val slider = rememberSliderState(value = quality.toFloat(), trackRange = 1f..100f)
            SyncSliderState(state = slider, value = quality)
            Slider(
                state = slider,
                onValueChange = { value -> onQualityChange(value.roundToInt().coerceIn(1, 100)) },
            )
        }
        if (!ImageLabIo.supportsLosslessWebp) {
            Text(
                text = "WebP 无损编码需要 Android 11 及以上系统",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 裁剪卡：预设 chip + 编辑状态（编辑中显示完成，已裁剪显示调整入口）。 */
@Composable
private fun CropCard(
    preset: CropPreset,
    editing: Boolean,
    rect: CropRect?,
    source: PixelSize,
    onSelect: (CropPreset) -> Unit,
    onEdit: () -> Unit,
    onDone: () -> Unit,
) {
    val cropped = if (preset == CropPreset.NONE || rect == null) source else ImageOpsPlanner.cropRectPixels(rect, source).size
    SectionCard(
        title = "裁剪",
        trailing = {
            Text(
                text = if (preset == CropPreset.NONE) "整幅" else "${cropped.width} × ${cropped.height}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        },
    ) {
        ChipRow(
            options = CropPreset.entries,
            selected = { it == preset },
            label = { it.label },
            onSelect = onSelect,
        )
        if (editing) {
            Text(
                text = "拖动框内移动裁剪框，拖动四角调整大小",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onDone) {
                Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
                Spacer(Modifier.size(4.dp))
                Text(text = "完成")
            }
        } else if (preset != CropPreset.NONE) {
            OutlinedButton(onClick = onEdit) {
                Icon(imageVector = Icons.Rounded.Edit, contentDescription = null)
                Spacer(Modifier.size(4.dp))
                Text(text = "调整裁剪框")
            }
        }
    }
}

/** EXIF 卡：五行摘要 + 去除开关（默认去除，诚实标注不可恢复）。 */
@Composable
private fun ExifCard(
    info: ImageLabIo.SourceInfo,
    stripExif: Boolean,
    onStripExifChange: (Boolean) -> Unit,
) {
    val lines = remember(info) {
        ExifSummary.summarize(info.exif, info.rawSize.width, info.rawSize.height, info.orientation.code)
    }
    SectionCard(
        title = "EXIF 元数据",
        trailing = {
            LabeledStatusChip(
                text = "${info.exif.size} 项",
                tone = ChipTone.NEUTRAL,
            )
        },
    ) {
        if (info.exif.isEmpty()) {
            Text(
                text = "未发现 EXIF 元数据，导出文件不会包含任何元数据",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            lines.forEach { line ->
                InfoRow(label = line.label, value = line.value)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "去除 EXIF",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (stripExif) {
                        "导出文件不含拍摄时间、位置与相机信息，去除后不可恢复"
                    } else {
                        "尽力把时间、相机与位置写回导出文件，是否成功以导出结果为准"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = stripExif,
                onCheckedChange = onStripExifChange,
            )
        }
    }
}

/** 导出卡：输出参数 → 导出并分享 → 导出前后体积对比与元数据处置结果。 */
@Composable
private fun ExportCard(
    stats: UiState<OutputStats>?,
    exportState: UiState<ImageLabIo.ExportResult>?,
    sourceBytes: Long,
    onExport: () -> Unit,
    onShare: (ImageLabIo.ExportResult) -> Unit,
) {
    SectionCard(title = "导出") {
        when (val state = stats) {
            is UiState.Data -> {
                val output = state.value
                InfoRow(label = "输出尺寸", value = "${output.target.width} × ${output.target.height}")
                InfoRow(
                    label = "预估体积",
                    value = "${ImageBytes.humanize(output.estimate.bytes)}（${output.estimate.kind.label}）",
                )
            }
            is UiState.Error -> Text(
                text = "无法按当前参数导出：${state.message}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            else -> Text(
                text = "正在计算输出参数…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.size(4.dp))
        Button(
            onClick = onExport,
            enabled = stats is UiState.Data && exportState != UiState.Loading,
        ) {
            if (exportState == UiState.Loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(imageVector = Icons.Rounded.Share, contentDescription = null)
            }
            Spacer(Modifier.size(4.dp))
            Text(text = "导出并分享")
        }

        when (val state = exportState) {
            is UiState.Error -> Text(
                text = "导出失败：${state.message}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )

            is UiState.Data -> {
                val result = state.value
                val change = ImageBytes.changePercent(sourceBytes, result.byteSize)
                InfoRow(label = "原图体积", value = ImageBytes.humanize(sourceBytes))
                InfoRow(label = "导出体积", value = ImageBytes.humanize(result.byteSize))
                InfoRow(
                    label = "体积变化",
                    value = when {
                        change == null -> "无法比较"
                        change < 0 -> "减少 ${-change}%"
                        change > 0 -> "增大 $change%"
                        else -> "持平"
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LabeledStatusChip(
                        text = metadataLabel(result),
                        tone = metadataTone(result),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { onShare(result) }) {
                        Icon(imageVector = Icons.Rounded.Share, contentDescription = null)
                        Spacer(Modifier.size(4.dp))
                        Text(text = "分享")
                    }
                }
            }

            else -> Unit
        }
    }
}

private const val DEFAULT_PERCENT: Int = 50

private fun metadataLabel(result: ImageLabIo.ExportResult): String = when (val outcome = result.metadata) {
    is ImageLabIo.MetadataOutcome.Stripped -> "已去除 ${outcome.removed} 项元数据"
    is ImageLabIo.MetadataOutcome.Preserved -> "已保留 ${outcome.count} 项元数据"
    ImageLabIo.MetadataOutcome.NothingToPreserve -> "原图没有可保留的元数据"
    is ImageLabIo.MetadataOutcome.PreserveFailed -> "元数据保留失败（${outcome.reason}），导出文件不含 EXIF"
}

private fun metadataTone(result: ImageLabIo.ExportResult): ChipTone = when (result.metadata) {
    is ImageLabIo.MetadataOutcome.Stripped, is ImageLabIo.MetadataOutcome.Preserved -> ChipTone.OK
    ImageLabIo.MetadataOutcome.NothingToPreserve -> ChipTone.NEUTRAL
    is ImageLabIo.MetadataOutcome.PreserveFailed -> ChipTone.WARN
}
