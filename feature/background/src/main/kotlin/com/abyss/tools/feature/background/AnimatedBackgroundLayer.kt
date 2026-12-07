package com.abyss.tools.feature.background

import android.graphics.drawable.AnimatedImageDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.abyss.tools.core.common.background.BackgroundAsset
import com.abyss.tools.core.common.background.BackgroundErrorCode
import com.abyss.tools.core.common.background.BackgroundQuality
import com.abyss.tools.core.common.background.PlaybackMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * N-BG-002 §3.1 · 可见播放面（ADR-015 D-3 双平面之一）。
 *
 * **必须位于 `abyssBackdropSource` 采样源 Box 之外**（AbyssRoot 根 Box
 * 最底层）：30/24/15fps 全速播放动画与互动，帧更新**不得**使采样源
 * 玻璃重录（N-BG-002 FR-003）—— 玻璃折射由采样面 BackdropSnapshotBridge
 * 按 ≤4 次/秒低频快照独立供给，两平面共用同一资产 / 时钟。
 *
 * 承载（N-BG-003）：
 *  - LIVE：GIF 经 AnimatedImageDrawable（平台解码，静音）；视频经
 *    MediaMetadataRetriever 帧步进（平台白名单 API，不引第三方播放器）；
 *  - POSTER：能力闸门不满足 / 静态图 / MPKG_MEDIA —— poster 常驻静帧；
 *  - 播放列表切换（N-BG-003 FR-009）：调用方先在新 assetId 下生成新
 *    poster 再原子替换（本层对 asset?.id 的 LaunchedEffect 即「先生成
 *    后替换」—— 失败不清旧画面）。
 */
@Composable
fun AnimatedBackgroundLayer(
    repo: BackgroundRepository,
    asset: BackgroundAsset?,
    playback: PlaybackMode,
    quality: BackgroundQuality,
    state: BackgroundPlaybackState,
    scrim: Float,
    parallax: Offset,
    loop: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    // ── 资产装配 / 播放循环（IO 全部 Dispatchers.IO）──────────────────
    LaunchedEffect(asset?.id, playback, quality) {
        state.reset()
        if (asset == null) return@LaunchedEffect
        // ① poster + 统计（先生成再呈现 —— 切换无黑帧）。
        val posterResult = withContext(Dispatchers.IO) {
            PosterExtractor.extract(context, repo, asset, quality).getOrNull()
        }
        if (posterResult == null) {
            state.playbackNote = SafBackgroundAssetGateway.errorText(
                BackgroundErrorCode.E_BG_DECODE_FAILED,
            )
            return@LaunchedEffect
        }
        state.poster = posterResult.poster
        state.stats = posterResult.stats

        if (playback != PlaybackMode.LIVE) {
            return@LaunchedEffect
        }
        when (asset.kind) {
            "ANIMATED_IMAGE" -> attachGif(repo, asset, state)
            "VIDEO" -> runVideoLoop(repo, asset, quality, state, loop)
            else -> Unit // 静态图 / MPKG 静帧：poster 常驻。
        }
    }

    val poster = state.poster
    if (asset == null || poster == null) {
        // 失败 / 未装配：透明占位（根 Box 纯色底即背景，绝不黑帧）。
        Box(modifier)
        return
    }

    // ── 绘制（可见面：全速；不参与玻璃采样）──────────────────────────
    Box(
        modifier
            .clipToBounds()
            .graphicsLayer {
                // 互动视差（N-BG-005 TOUCH / GYRO 归一化偏移 × 屏幕边）。
                translationX = parallax.x * size.width
                translationY = parallax.y * size.height
            },
    ) {
        val latest = state.latestFrame
        when {
            playback == PlaybackMode.LIVE &&
                asset.kind == "ANIMATED_IMAGE" && state.gifDrawable != null ->
                GifCanvas(state = state, quality = quality)

            playback == PlaybackMode.LIVE &&
                asset.kind == "VIDEO" && latest != null ->
                Image(
                    bitmap = latest,
                    contentDescription = null, // 装饰层
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )

            else ->
                Image(
                    bitmap = poster,
                    contentDescription = null, // 装饰层
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
        }
        // scrim（FR-007：正文对比度 ≥4.5:1 由自适应 scrim 兜底；上限 0.55）。
        if (scrim > 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(scrimColor().copy(alpha = scrim)),
            )
        }
    }
}

/** GIF 可见面：共享 AnimatedImageDrawable + 帧率 tick 驱动重绘。 */
@Composable
private fun GifCanvas(state: BackgroundPlaybackState, quality: BackgroundQuality) {
    var tick by remember { mutableIntStateOf(0) }
    // tick 上升沿驱动 Canvas 重绘（AnimatedImageDrawable 内部时钟自走）。
    LaunchedEffect(state.gifDrawable, quality) {
        val interval = 1000L / quality.maxFps
        while (currentCoroutineContext().isActive) {
            tick += 1
            delay(interval)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        // 读 tick 建立订阅：tick 变化 → 本 draw 重执行 → 新帧呈现。
        if (tick >= 0) {
            val drawable = state.gifDrawable ?: return@Canvas
            drawIntoCanvas { canvas ->
                drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                drawable.draw(canvas.nativeCanvas)
            }
        }
    }
}

/** GIF LIVE 装配：解码共享 Drawable + 启动动画时钟。 */
private suspend fun attachGif(
    repo: BackgroundRepository,
    asset: BackgroundAsset,
    state: BackgroundPlaybackState,
) {
    val file = repo.assetFile(asset.file)
    val drawable = withContext(Dispatchers.IO) {
        PosterExtractor.gifDrawable(file) as? AnimatedImageDrawable
    }
    if (drawable == null) {
        state.playbackNote = SafBackgroundAssetGateway.errorText(
            BackgroundErrorCode.E_BG_DECODE_FAILED,
        )
        return
    }
    drawable.start()
    state.attachGif(drawable, durationMs = null)
}

/** 视频 LIVE 帧循环：画质档帧率上限，先生成再原子替换（FR-009 无黑帧）。 */
private suspend fun runVideoLoop(
    repo: BackgroundRepository,
    asset: BackgroundAsset,
    quality: BackgroundQuality,
    state: BackgroundPlaybackState,
    loop: Boolean,
) {
    val file = repo.assetFile(asset.file)
    val durationMs = withContext(Dispatchers.IO) {
        PosterExtractor.videoDurationMs(file) ?: asset.durationMs
    }
    state.attachVideoDuration(durationMs)
    if (durationMs == null || durationMs <= 0) {
        state.playbackNote = SafBackgroundAssetGateway.errorText(
            BackgroundErrorCode.E_BG_DECODE_FAILED,
        )
        return
    }
    val interval = 1000L / quality.maxFps
    var atUs = 0L
    while (currentCoroutineContext().isActive) {
        val frame = withContext(Dispatchers.IO) {
            runCatching { PosterExtractor.extractVideoFrameAt(file, atUs, quality) }.getOrNull()
        }
        if (frame != null) {
            // 先生成再替换（FR-009）：旧帧保留到新帧就绪，无黑帧。
            state.latestFrame = frame
        }
        atUs += interval * 1000
        if (atUs >= durationMs * 1000) {
            if (!loop) break
            atUs = 0L
        }
        delay(interval)
    }
}

/** scrim 色（背景层之上）：按主题明度黑 / 白（与 AppearanceBackdrop 同口径）。 */
@Composable
private fun scrimColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        Color.Black
    } else {
        Color.White
    }
