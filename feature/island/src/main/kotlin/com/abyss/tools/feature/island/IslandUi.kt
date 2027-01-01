package com.abyss.tools.feature.island

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.rememberBreathAlpha
import kotlin.math.min

/**
 * 灵动岛 UI 层：悬浮球 / 自绘电池指示器（快捷面板见 [IslandPanel.kt]）。
 *
 * Service 的两个 overlay 窗口与本页预览共用这里的同一套 composable。
 *
 * 球体内容按 [IslandPrefs.contentMode] 切换：网速（两行 ↓ / ↑）/ 电量 /
 * 时间 / 媒体（歌名）。所有读数都是真实 API 快照，UI 不做任何估算。
 *
 * 图标说明：material-icons-core 的核心集不含 Battery / Skip 系列，按仓库纪律
 * 不引 extended —— 电池用 Canvas 自绘；播放 / 暂停经 core:designsystem 的
 * AbyssIcons 取（designsystem 已持有 extended，业务模块零新增依赖）。
 */

// 局部视觉令牌（衬底 / 描边这类「效果色」，主题色一律由 AbyssTheme 派生）
private val BallEdgeLight = Color.White.copy(alpha = 0.35f)
private val BallContentScrim = Color.Black.copy(alpha = 0.16f)

/**
 * 悬浮球（纯展示，无内部手势 —— 拖拽 / 点击 / 长按判定全部在 Service 层的
 * View.OnTouchListener 处理，返回 true 消费，与 Compose 互不抢事件）。
 *
 * @param net 网速状态（采样中 / 不支持 / 就绪）；就绪时两行显示下行与上行
 * @param media 当前媒体会话；null = 无会话（MEDIA 模式显示「无播放」）
 */
@Composable
internal fun FloatingBall(
    prefs: IslandPrefs,
    battery: BatteryInfo,
    timeText: String,
    net: NetUiState,
    media: MediaNow?,
    modifier: Modifier = Modifier,
) {
    val ballColor = prefs.ballRenderColor()

    // 充电呼吸：外圈光环 alpha 0.6 ↔ 1.0 循环（非充电态静止）。
    // N-UI-002 FR-005（D-04）：自写 duration tween → 动效系统统一载体
    // rememberBreathAlpha（ambient 循环弹簧不适用 —— infiniteRepeatable 要求
    // DurationBased，按 MonoSkeleton 呼吸同款裁决收口在 Motion.kt；业务页零
    // 直接动画 API）。
    val ringAlpha = rememberBreathAlpha(enabled = battery.charging)
    val ballSize = prefs.ballSizeDp.dp

    Box(modifier = modifier.size(ballSize), contentAlignment = Alignment.Center) {
        // 充电呼吸外圈（贴边细光）
        if (battery.charging) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 2.dp,
                        color = ballColor.copy(alpha = ringAlpha),
                        shape = CircleShape,
                    ),
            )
        }
        // 球体：预设色 × 用户透明度 + 1dp 细光描边
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(ballColor)
                .border(width = 1.dp, color = BallEdgeLight, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // 中心读数：轻衬底保证任意壁纸上可读（内缩 2dp 不盖住细光描边）
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
                    .background(BallContentScrim, CircleShape),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // 文字可用宽度按球体内缩后的弦长估算（文字块居中，上下各留一半行高）
                val fitWidth = ballSize - FIT_HORIZONTAL_INSET
                when (prefs.contentMode) {
                    BallContent.NET_SPEED -> NetSpeedContent(net, fitWidth)
                    BallContent.BATTERY -> BatteryContent(prefs, battery)
                    BallContent.TIME -> BallFitText(
                        text = timeText,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxWidth = fitWidth,
                    )
                    BallContent.MEDIA -> MediaContent(media)
                }
            }
        }
    }
}

/** 网速：两行小字「↓ 1.2 MB/s」「↑ 30 KB/s」；采样中显示占位，不编造 0。 */
@Composable
private fun NetSpeedContent(net: NetUiState, fitWidth: Dp) {
    val style = MaterialTheme.typography.labelSmall
    when (net) {
        NetUiState.Sampling -> {
            BallFitText(RateSample.DOWN_PREFIX + "--", style, Color.White, fitWidth)
            BallFitText(RateSample.UP_PREFIX + "--", style, Color.White, fitWidth)
        }

        NetUiState.Unsupported -> {
            // N-UI-002 FR-003：状态占位显式取色（球体固定白字）
            Text(text = "网速", style = style, color = Color.White, maxLines = 1)
            Text(text = "不可用", style = style, color = Color.White, maxLines = 1)
        }

        is NetUiState.Ready -> {
            val rate = net.rate
            BallFitText(
                RateSample.DOWN_PREFIX + NetSpeedTracker.formatRate(rate.rxBytesPerSec),
                style,
                Color.White,
                fitWidth,
            )
            BallFitText(
                RateSample.UP_PREFIX + NetSpeedTracker.formatRate(rate.txBytesPerSec),
                style,
                Color.White,
                fitWidth,
            )
        }
    }
}

/** 电量：自绘电池 + 百分比（沿用电池球时期的布局）。 */
@Composable
private fun BatteryContent(prefs: IslandPrefs, battery: BatteryInfo) {
    val large = prefs.ballSizeDp >= 56
    BatteryIndicator(
        levelPercent = battery.percent,
        charging = battery.charging,
        color = Color.White,
        modifier = Modifier.size(
            width = if (large) 22.dp else 18.dp,
            height = if (large) 12.dp else 10.dp,
        ),
    )
    Spacer(Modifier.size(2.dp))
    Text(
        text = if (battery.percent >= 0) "${battery.percent}%" else "--%",
        style = if (large) {
            MaterialTheme.typography.labelLarge
        } else {
            MaterialTheme.typography.labelMedium
        },
        fontWeight = FontWeight.Bold,
        // N-UI-002 FR-003：电量大字显式取色（球体固定白字）
        color = Color.White,
    )
}

/** 媒体：有会话显示音符图标 + 歌名（截断），无会话显示「无播放」。 */
@Composable
private fun MediaContent(media: MediaNow?) {
    if (media == null) {
        Text(text = "无播放", style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
        return
    }
    Icon(
        imageVector = AbyssIcons.icon(if (media.isPlaying) "pause" else "play"),
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(14.dp),
    )
    Spacer(Modifier.size(2.dp))
    // N-UI-002 FR-003：歌名显式取色（球体固定白字）
    Text(
        text = media.displayTitle(),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 球体内文字两侧的内缩量（衬底 padding 2dp × 2 + 圆弧余量）。 */
private val FIT_HORIZONTAL_INSET = 10.dp

/**
 * 球体内自适应文字：先用 TextMeasurer 量出自然宽度，超过 [maxWidth] 时整体
 * 等比缩小（而非裁切或省略 —— 网速 / 时间这类短读数不能丢字符）。
 *
 * 实现：[wrapContentSize] unbounded 让 Text 按自然宽度布局（否则 Compose 会
 * 先把超宽文本裁到父约束，再缩放就缺字），外层 graphicsLayer 以中心为原点缩放。
 */
@Composable
private fun BallFitText(
    text: String,
    style: TextStyle,
    color: Color,
    maxWidth: Dp,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val scale = remember(text, style, maxWidth) {
        val naturalPx = measurer.measure(text = AnnotatedString(text), style = style).size.width.toFloat()
        val maxPx = with(density) { maxWidth.toPx() }
        if (naturalPx > 0f && maxPx > 0f) min(1f, maxPx / naturalPx) else 1f
    }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .wrapContentSize(Alignment.Center, unbounded = true),
    )
}

/**
 * 自绘电池指示器：横置外壳 + 正极小盖 + 按真实电量比例的填充 + 充电闪电
 * （深色描边保证满电白底上也可辨）。[levelPercent] < 0 视为未知 —— 只画壳不填充。
 */
@Composable
internal fun BatteryIndicator(
    levelPercent: Int,
    charging: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
) {
    Canvas(modifier = modifier) {
        val strokeW = size.height * 0.13f
        val bodyW = size.width * 0.80f
        val bodyH = size.height - strokeW * 2f
        val bodyTop = strokeW

        // 外壳
        drawRoundRect(
            color = color.copy(alpha = 0.85f),
            topLeft = Offset(0f, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(size.height * 0.16f),
            style = Stroke(width = strokeW),
        )
        // 正极小盖
        drawRoundRect(
            color = color.copy(alpha = 0.85f),
            topLeft = Offset(bodyW + size.height * 0.14f, size.height * 0.30f),
            size = Size(size.width * 0.08f, size.height * 0.40f),
            cornerRadius = CornerRadius(size.width * 0.02f),
        )
        // 电量填充（真实读数；未知 → 不填充）
        if (levelPercent >= 0) {
            val level = levelPercent.coerceIn(0, 100) / 100f
            val fillW = (bodyW - strokeW * 3f) * level
            if (fillW > 0f) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(strokeW * 1.5f, bodyTop + strokeW * 1.5f),
                    size = Size(fillW, bodyH - strokeW * 3f),
                    cornerRadius = CornerRadius(size.height * 0.08f),
                )
            }
        }
        // 充电闪电
        if (charging) {
            val cx = bodyW / 2f
            val cy = size.height / 2f
            val bolt = Path().apply {
                moveTo(cx + size.width * 0.045f, cy - size.height * 0.34f)
                lineTo(cx - size.width * 0.175f, cy + size.height * 0.07f)
                lineTo(cx - size.width * 0.020f, cy + size.height * 0.07f)
                lineTo(cx - size.width * 0.055f, cy + size.height * 0.34f)
                lineTo(cx + size.width * 0.175f, cy - size.height * 0.07f)
                lineTo(cx + size.width * 0.020f, cy - size.height * 0.07f)
                close()
            }
            drawPath(
                path = bolt,
                color = Color.Black.copy(alpha = 0.55f),
                style = Stroke(width = size.height * 0.10f),
            )
            drawPath(path = bolt, color = color)
        }
    }
}
