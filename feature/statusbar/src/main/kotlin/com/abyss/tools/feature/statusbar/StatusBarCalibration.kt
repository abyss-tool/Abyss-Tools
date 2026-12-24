package com.abyss.tools.feature.statusbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.statusbar.BarGeometry
import com.abyss.tools.core.statusbar.TrustLevel
import com.abyss.tools.core.statusbar.ZoneKind
import com.abyss.tools.core.statusbar.ZoneSpec
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 校准草稿（N-SBAR-002 §6）：横向 dp 坐标上的占用区。左端固定 0、右端固定屏宽，
 * 用户只拖 4 条边界：左区右界 / 中区左右界 / 右区左界。纯 Kotlin、无 Android
 * 依赖，可单测；[toZones] 的产物必须过契约校验。
 */
internal data class CalibrationDraft(
    val leftEnd: Float,
    val centerOn: Boolean,
    val centerStart: Float,
    val centerEnd: Float,
    val rightStart: Float,
) {
    /**
     * 归一：各区非空、互不相交，相邻区之间至少留 [MIN_SPAN_DP] 的缝（取整后仍不相交），
     * 整体落在 `[0, widthDp]`。左侧先定、右侧次之、中间最后：拖动顺序即优先级，
     * 任何输入都收敛到合法草稿，不会产出互相压住的区间。
     */
    fun normalized(widthDp: Float): CalibrationDraft {
        val w = widthDp.coerceAtLeast(MIN_WIDTH_DP)
        val left = leftEnd.coerceIn(MIN_SPAN_DP, w - MIN_SPAN_DP * (if (centerOn) 5f else 3f))
        val right = rightStart.coerceIn(left + MIN_SPAN_DP * (if (centerOn) 3f else 1f), w - MIN_SPAN_DP)
        // 中区关着时左右区可以贴得很近（只隔 1 dp），此时中区没有合法区间：
        // 退化为把起止压到同一个点，重新打开时再按三块区的规则重新归一
        val start = centerStart.clampBetween(left + MIN_SPAN_DP, right - MIN_SPAN_DP * 2f)
        val end = centerEnd.clampBetween(start + MIN_SPAN_DP, right - MIN_SPAN_DP)
        return CalibrationDraft(left, centerOn, start, end, right)
    }

    /** `coerceIn` 的安全版：区间被挤空（上界 < 下界）时退化为单点，不抛异常。 */
    private fun Float.clampBetween(low: Float, high: Float): Float = coerceIn(minOf(low, high), maxOf(low, high))

    /** 转成契约区：起点向下取整、终点向上取整（区间只宽不窄，宁多避让不少避让）。 */
    fun toZones(fingerprint: String, widthDp: Float): List<ZoneSpec> {
        val w = widthDp.coerceAtLeast(MIN_WIDTH_DP)
        val n = normalized(w)
        val center = if (n.centerOn) {
            ZoneSpec(ZoneKind.CENTER_CLOCK, floor(n.centerStart).toInt(), ceil(n.centerEnd).toInt(), fingerprint)
        } else {
            null
        }
        return listOf(
            ZoneSpec(ZoneKind.LEADING_NOTIFICATION_ICON, 0, ceil(n.leftEnd).toInt(), fingerprint),
        ) + listOfNotNull(center) + listOf(
            ZoneSpec(ZoneKind.TRAILING_SYSTEM_ICON, floor(n.rightStart).toInt(), ceil(w).toInt(), fingerprint),
        )
    }

    companion object {
        const val MIN_SPAN_DP = 1f

        /** 窄到放不下三块最小占用区的窗口不给校准（如实说明，不硬塞）。 */
        const val MIN_WIDTH_DP = 16f

        /** 起始草稿：有旧校准沿用旧值，否则从保守估算起步（未校准时默认把中区间关掉）。 */
        fun initial(widthDp: Float, zones: List<ZoneSpec>): CalibrationDraft {
            fun span(kind: ZoneKind) = zones.firstOrNull { it.kind == kind }
            val leading = span(ZoneKind.LEADING_NOTIFICATION_ICON)
            val center = span(ZoneKind.CENTER_CLOCK)
            val trailing = span(ZoneKind.TRAILING_SYSTEM_ICON)
            return CalibrationDraft(
                leftEnd = leading?.endDp?.toFloat() ?: BarGeometry.ESTIMATED_LEADING_DP,
                centerOn = zones.isNotEmpty() && center != null,
                centerStart = center?.startDp?.toFloat() ?: (widthDp / 2f - BarGeometry.ESTIMATED_CLOCK_HALF_DP),
                centerEnd = center?.endDp?.toFloat() ?: (widthDp / 2f + BarGeometry.ESTIMATED_CLOCK_HALF_DP),
                rightStart = trailing?.startDp?.toFloat() ?: (widthDp - BarGeometry.ESTIMATED_TRAILING_DP),
            ).normalized(widthDp)
        }
    }
}

/** 校准所需事实（打开对话框时探测一次；保存时由调用方再探一次比对指纹）。 */
internal data class CalibrationFacts(
    val fingerprint: String,
    val widthPx: Float,
    val widthDp: Float,
    val trust: TrustLevel,
    val note: String,
) {
    val usable: Boolean get() = fingerprint.isNotEmpty() && widthDp >= CalibrationDraft.MIN_WIDTH_DP
}

/**
 * 状态栏占用区校准对话框（规格 §6）：贴着真实状态栏下方铺一把标尺，用户把三块
 * 着色区拖到与系统图标对齐。全屏 Dialog 只占状态栏以下，真实状态栏始终可见可比。
 * 只产出 [ZoneSpec]，由调用方重新探测指纹并走契约校验落盘（指纹不符即拒）。
 */
@Composable
internal fun CalibrationDialog(
    facts: CalibrationFacts,
    zones: List<ZoneSpec>,
    onSave: (List<ZoneSpec>) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(CalibrationDraft.initial(facts.widthDp, zones)) }
    var rulerWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val widthDp = facts.widthDp
    // 标尺必须与显示同宽，dp 坐标才逐点对得上（横屏三键导航 / 分屏时窗口比显示窄）
    val tolerancePx = 2f * density.density
    val windowMismatch = rulerWidthPx > 0 && kotlin.math.abs(rulerWidthPx - facts.widthPx) > tolerancePx
    val zoneFill = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val boundary = MaterialTheme.colorScheme.primary
    val rulerBase = MaterialTheme.colorScheme.surfaceVariant
    val tick = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(modifier = Modifier.padding(vertical = 12.dp)) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = "校准状态栏占用区",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            text = "拖动边界，让三块着色区正好盖住上方系统状态栏的图标占位",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(10.dp))
                    }
                    Ruler(
                        draft = draft,
                        widthDp = widthDp,
                        zoneFill = zoneFill,
                        boundary = boundary,
                        rulerBase = rulerBase,
                        tick = tick,
                        onWidth = { rulerWidthPx = it },
                        onChange = { draft = it },
                    )
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            text = "左 0–${ceil(draft.leftEnd).toInt()} dp" +
                                "　中 ${if (draft.centerOn) "${floor(draft.centerStart).toInt()}–${ceil(draft.centerEnd).toInt()}" else "关"}" +
                                "　右 ${floor(draft.rightStart).toInt()}–${ceil(widthDp).toInt()} dp",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (windowMismatch) {
                            NoteText("当前窗口比显示窄，标尺只按比例示意，请全屏后再校准", ChipTone.WARN)
                        }
                        Spacer(Modifier.size(4.dp))
                        FilterChip(
                            selected = draft.centerOn,
                            onClick = { draft = draft.copy(centerOn = !draft.centerOn).normalized(widthDp) },
                            label = { Text("中间有居中时钟或挖孔") },
                        )
                        Spacer(Modifier.size(4.dp))
                        NoteText("着色区 = 原状态栏占用区，本应用只画在着色区之外")
                        NoteText("保存时按当前显示几何记录指纹，旋转或换机后需重新校准")
                        Spacer(Modifier.size(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onDismiss) { Text("取消") }
                            Spacer(Modifier.size(4.dp))
                            Button(onClick = { onSave(draft.toZones(facts.fingerprint, widthDp)) }) { Text("保存校准") }
                        }
                    }
                }
            }
        }
    }
}

private const val RULER_HEIGHT_DP = 44
private const val TOUCH_WIDTH_DP = 28

/**
 * 标尺：着色区 + 边界线 + 可拖手柄。手柄比边界线宽得多（手指好抓），拖动量按
 * 「标尺像素宽 ÷ 屏宽 dp」换算回 dp 增量。
 */
@Composable
private fun Ruler(
    draft: CalibrationDraft,
    widthDp: Float,
    zoneFill: Color,
    boundary: Color,
    rulerBase: Color,
    tick: Color,
    onWidth: (Int) -> Unit,
    onChange: (CalibrationDraft) -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(0) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RULER_HEIGHT_DP.dp)
            .onSizeChanged { size ->
                widthPx = size.width
                onWidth(size.width)
            }
            .semantics { contentDescription = "占用区标尺" },
    ) {
        Canvas(modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.small)) {
            drawRect(rulerBase)
            val px = size.width / widthDp
            // 每 10 dp 一道浅刻度、每 50 dp 一道深刻度：给眼睛一个可数的参照
            var tickDp = 0f
            while (tickDp <= widthDp) {
                val major = tickDp % 50f == 0f
                drawLine(
                    color = tick,
                    start = Offset(tickDp * px, if (major) 0f else size.height * 0.6f),
                    end = Offset(tickDp * px, size.height),
                    strokeWidth = if (major) 2f else 1f,
                )
                tickDp += 10f
            }
            drawRect(zoneFill, Offset.Zero, Size(draft.leftEnd * px, size.height))
            if (draft.centerOn) {
                drawRect(zoneFill, Offset(draft.centerStart * px, 0f), Size((draft.centerEnd - draft.centerStart) * px, size.height))
            }
            drawRect(zoneFill, Offset(draft.rightStart * px, 0f), Size((widthDp - draft.rightStart) * px, size.height))
            listOf(
                draft.leftEnd,
                draft.centerStart.takeIf { draft.centerOn },
                draft.centerEnd.takeIf { draft.centerOn },
                draft.rightStart,
            ).forEach { x ->
                if (x != null) drawLine(boundary, Offset(x * px, 0f), Offset(x * px, size.height), strokeWidth = 2.dp.toPx())
            }
        }
        val widthProvider = { widthPx }
        Handle(draft.leftEnd, widthDp, widthProvider, boundary, "左区右界") { delta ->
            onChange(draft.copy(leftEnd = draft.leftEnd + delta).normalized(widthDp))
        }
        if (draft.centerOn) {
            Handle(draft.centerStart, widthDp, widthProvider, boundary, "中区左界") { delta ->
                onChange(draft.copy(centerStart = draft.centerStart + delta).normalized(widthDp))
            }
            Handle(draft.centerEnd, widthDp, widthProvider, boundary, "中区右界") { delta ->
                onChange(draft.copy(centerEnd = draft.centerEnd + delta).normalized(widthDp))
            }
        }
        Handle(draft.rightStart, widthDp, widthProvider, boundary, "右区左界") { delta ->
            onChange(draft.copy(rightStart = draft.rightStart + delta).normalized(widthDp))
        }
    }
}

/** 拖动手柄：以边界线为中心的竖条，横向拖动量换算成 dp 回传。 */
@Composable
private fun BoxScope.Handle(
    xDp: Float,
    widthDp: Float,
    widthPx: () -> Int,
    tint: Color,
    label: String,
    onDrag: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val touchPx = (TOUCH_WIDTH_DP * density.density).roundToInt()
    val touchDp = with(density) { touchPx.toDp() }
    val currentOnDrag by rememberUpdatedState(onDrag)
    // 手柄像素宽 ÷ 标尺像素宽 ÷ 屏宽 dp = 每 dp 多少像素
    fun pxPerDp() = widthPx().toFloat() / widthDp
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset((xDp * pxPerDp() - touchPx / 2f).roundToInt(), 0) }
            .width(touchDp)
            .fillMaxHeight()
            .background(tint.copy(alpha = 0.35f))
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    val scale = pxPerDp()
                    if (scale > 0f) currentOnDrag(amount.x / scale)
                }
            },
    )
}
