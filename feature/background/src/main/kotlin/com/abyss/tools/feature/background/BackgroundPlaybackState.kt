package com.abyss.tools.feature.background

import android.graphics.Bitmap
import android.graphics.drawable.AnimatedImageDrawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.abyss.tools.core.common.background.BackgroundAsset
import com.abyss.tools.core.common.background.BackgroundQuality
import com.abyss.tools.core.common.background.SamplePolicy
import kotlin.math.max

/**
 * N-BG-002 §3.1 / ADR-015 D-3 · 双平面共享播放状态。
 *
 * 可见播放面（AnimatedBackgroundLayer，全速）与玻璃采样面
 * （BackdropSnapshotBridge，≤4 次/秒）共用同一份资产与时钟：
 *  - [poster]：导入即抽好的静帧（POSTER 降级档 / 静态图 / 快照兜底）；
 *  - [stats]：亮度 / 方差统计（AdaptiveGlass 派生输入）；
 *  - [gifDrawable]：GIF 共享动画实例（内部分钟共享，两平面同相位）；
 *  - [latestFrame]：视频当前帧（可见面解码，采样面直接引用 —— 零重复解码）。
 *
 * 采样快照按策略频率**重绘**而非重解码：视频帧复用 [latestFrame]；
 * GIF 在 ≤720 长边的缩略画布上重绘当前帧（玻璃本就模糊，低分辨率
 * 采样不可辨），避免全尺寸位图以采样频率制造 LOS 垃圾。
 */
class BackgroundPlaybackState {

    /** 静帧（导入即抽好；静态图 / POSTER / 快照兜底）。 */
    var poster: ImageBitmap? by mutableStateOf(null)

    /** 背景统计（AdaptiveGlass 输入）。 */
    var stats: PosterExtractor.BackgroundStats by mutableStateOf(
        PosterExtractor.BackgroundStats(0.5f, 0.02f),
    )

    /** GIF 动画实例（可见面与采样面共享 —— 同一动画时钟）。 */
    var gifDrawable: AnimatedImageDrawable? = null
        private set

    /** 视频当前帧（可见面解码产出；采样面零成本引用）。 */
    var latestFrame: ImageBitmap? by mutableStateOf(null)

    /** 当前媒体时长（ms；null = 无限 / 静态）。 */
    var durationMs: Long? = null
        private set

    /** 解码失败 / 能力不达标的回执（人话；非错误态，能力说明）。 */
    var playbackNote: String? by mutableStateOf(null)

    /** 重置（资产切换 / 关闭时清引用，位图交给 GC）。 */
    fun reset() {
        poster = null
        latestFrame = null
        gifDrawable = null
        durationMs = null
        playbackNote = null
        stats = PosterExtractor.BackgroundStats(0.5f, 0.02f)
    }

    /** 可见面装配 GIF 实例（start 由渲染侧调用，共享时钟）。 */
    fun attachGif(drawable: AnimatedImageDrawable?, durationMs: Long?) {
        gifDrawable = drawable
        this.durationMs = durationMs
    }

    fun attachVideoDuration(durationMs: Long?) {
        this.durationMs = durationMs
    }

    /**
     * 采样面捕获当前帧（按策略频率调用；返回缩略位图）：
     *  - 视频帧已是缩放位图 → 直接引用（零拷贝）；
     *  - GIF → ≤720 长边缩略画布重绘当前帧（零重复解码）；
     *  - 静态 / 兜底 → poster。
     */
    fun captureSnapshot(quality: BackgroundQuality, policy: SamplePolicy): ImageBitmap? {
        if (policy == SamplePolicy.SAMPLE_PAUSED) return poster
        latestFrame?.let { return it }
        gifDrawable?.let { gif ->
            val srcW = gif.intrinsicWidth.coerceAtLeast(1)
            val srcH = gif.intrinsicHeight.coerceAtLeast(1)
            val target = max(SNAPSHOT_LONG_EDGE, quality.maxLongEdge / 2).coerceAtMost(SNAPSHOT_LONG_EDGE)
            val scale = minOf(
                target.toFloat() / srcW,
                target.toFloat() / srcH,
                1f,
            )
            val w = (srcW * scale).toInt().coerceAtLeast(1)
            val h = (srcH * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            gif.setBounds(0, 0, w, h)
            gif.draw(canvas)
            return bitmap.asImageBitmap()
        }
        return poster
    }

    companion object {
        /** 采样快照长边上限（玻璃本就模糊；低分辨率采样不可辨）。 */
        const val SNAPSHOT_LONG_EDGE = 720
    }
}
