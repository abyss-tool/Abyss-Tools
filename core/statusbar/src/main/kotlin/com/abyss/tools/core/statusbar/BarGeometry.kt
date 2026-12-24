package com.abyss.tools.core.statusbar

import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * N-SBAR-002 · 状态栏重叠裁决内核（纯 JVM）。
 *
 * 根因：覆盖层窗口与系统状态栏同区域，而系统图标的占用区没有公开真值 ——
 * 此前只靠「默认关掉时钟 / 电量」与「按常见 ROM 估算遮罩槽位」回避，既没有运行时
 * 几何裁决，也没有「挂上 ≠ 不重叠」的读回断言。本文件给出三件东西：
 *  1. 几何模型：[RectPx] / [BarZone] / [StatusBarGeometry]（占用区 `O` 与安全空档 `S`）；
 *  2. 信任分级：[TrustLevel] —— 越不确定画得越少，L2 估算一律按 L3 保守处理；
 *  3. 裁决出口：[OverlapResolver.resolve] 是「画不画 / 画在哪」的唯一裁决点。
 *
 * 诚实边界（ADR-021）：覆盖层 Z 序在系统状态栏窗口之下，这里不做任何 Z 序绕过；
 * 只保证「若可见则不与原状态栏占用区相交」。估算口径**只用于避让**，绝不用于遮罩
 * （估算当真值正是遮罩盖错位置的根因）。
 */

/** 矩形（px；坐标原点 = 覆盖层窗口左上角，向右为 x 正方向）。 */
data class RectPx(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        // fail-closed：NaN / 逆序矩形一律拒绝构造 —— 几何坏了就是坏了，不带病排布
        require(
            !left.isNaN() && !top.isNaN() && !right.isNaN() && !bottom.isNaN() &&
                left <= right && top <= bottom,
        ) { "矩形坐标非法：left=$left top=$top right=$right bottom=$bottom" }
    }

    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f

    /** 与 [other] 是否有面积重叠（相切不算相交）。 */
    fun intersects(other: RectPx): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    /** [other] 是否完整落在本矩形内（含边界）。 */
    fun contains(other: RectPx): Boolean =
        left <= other.left && other.right <= right && top <= other.top && other.bottom <= bottom

    fun offsetBy(dx: Float, dy: Float): RectPx = RectPx(left + dx, top + dy, right + dx, bottom + dy)

    /** 裁到 [bounds] 内；无面积重叠返回 null。 */
    fun clippedTo(bounds: RectPx): RectPx? {
        val l = max(left, bounds.left)
        val t = max(top, bounds.top)
        val r = min(right, bounds.right)
        val b = min(bottom, bounds.bottom)
        return if (l < r && t < b) RectPx(l, t, r, b) else null
    }
}

/** 原状态栏占用区种类（禁绘区 `O` 的成员）。 */
@Serializable
enum class ZoneKind(val label: String) {
    /** 左侧通知小图标区（含本应用通知小图标落点；左置时钟的 ROM 也由用户校准在此）。 */
    LEADING_NOTIFICATION_ICON("左侧通知图标区"),
    /** `DisplayCutout` 避让区（平台真值，API 28+；只由探测产出，不进契约）。 */
    CENTER_CUTOUT("挖孔避让区"),
    /** 居中时钟区（无挖孔时的保守估算，或用户校准）。 */
    CENTER_CLOCK("居中时钟区"),
    /** 右侧系统图标区（信号 / Wi-Fi / 电池 / 蓝牙…）。 */
    TRAILING_SYSTEM_ICON("右侧系统图标区"),
    /** 保留种类：校准区按业务种类登记，本值既不进契约也不由探测产出。 */
    USER_CALIBRATED("用户校准区"),
}

/** 几何真值来源。 */
enum class GeometrySource {
    /** 平台 insets 口径（当前只提供高度真值，不单独成区）。 */
    PLATFORM_INSETS,
    /** `DisplayCutout` 包围矩形（API 28+，平台真值）。 */
    DISPLAY_CUTOUT,
    /** 按常见 ROM 排布估算 —— 只可用于避让，不可用于遮罩或放行复刻项。 */
    ESTIMATED_ROM,
    /** 用户显式校准（带几何指纹，指纹不符即作废）。 */
    USER_CALIBRATED,
    /** 探测失败，无从得知。 */
    UNKNOWN,
}

/**
 * 几何信任分级（N-SBAR-002 §3.2）。L2 估算一律按 L3 处理：估算曾被
 * `N-SBAR-001` 明写「位置可能与本机不符」，把它当真值正是遮罩错配的根因。
 */
enum class TrustLevel(val label: String) {
    L0_CALIBRATED("已校准"),
    L1_PLATFORM("平台真值"),
    L2_ESTIMATED("估算"),
    L3_UNKNOWN("未知"),
}

/** 一块占用区：种类 + 矩形 + 来源。 */
data class BarZone(val kind: ZoneKind, val rect: RectPx, val source: GeometrySource)

/** 原状态栏几何快照（Android 侧探测后产出；纯数据，可单测）。 */
data class StatusBarGeometry(
    val widthPx: Float,
    val heightPx: Float,
    val statusBarHeightPx: Int,
    val zones: List<BarZone>,
    val rtl: Boolean,
    val rotation: Int,
    val density: Float,
    val trust: TrustLevel,
    /** `sha256(W | H | status_bar_height | density | rotation | rtl | cutout)`，不含设备标识、不落日志。 */
    val fingerprint: String,
    val probedAtMs: Long,
    /** 探测附注（估算口径 / 失败人话；进诊断与裁决卡）。 */
    val note: String? = null,
) {
    val valid: Boolean get() = widthPx > 0f && heightPx > 0f && density > 0f

    val calibratedZones: List<BarZone> get() = zones.filter { it.source == GeometrySource.USER_CALIBRATED }

    /** 几何缓存是否过期（`ttlMs < 0` = 永不过期）。 */
    fun isExpired(nowMs: Long, ttlMs: Long): Boolean = ttlMs >= 0 && nowMs - probedAtMs > ttlMs
}

/** 用户校准区（契约 `overlap.calibratedZones`，DC-023 v1.1.0）：横向 dp 区间，贯穿整条高度。 */
@Serializable
data class ZoneSpec(
    val kind: ZoneKind,
    val startDp: Int,
    val endDp: Int,
    /** 校准时的 [StatusBarGeometry.fingerprint]；显示几何变化（旋转 / 密度 / 换机）即不匹配。 */
    val geometryFingerprint: String,
) {
    /** 换算成 px 矩形；完全落在屏外返回 null（不猜）。 */
    fun toRect(widthPx: Float, heightPx: Float, density: Float): RectPx? {
        if (widthPx <= 0f || density <= 0f) return null
        val left = (startDp * density).coerceIn(0f, widthPx)
        val right = (endDp * density).coerceIn(0f, widthPx)
        return if (right - left > 0f) RectPx(left, 0f, right, heightPx) else null
    }
}

/** Android 侧采集的平台事实（纯数据；任一项采不到按「未知」传 null，不猜）。 */
data class PlatformFacts(
    val widthPx: Float,
    val heightPx: Float,
    val statusBarHeightPx: Int,
    val density: Float,
    val rtl: Boolean,
    val rotation: Int,
    /** `DisplayCutout` 的包围矩形（display 坐标）；null = 平台不提供（API < 28 / 读取失败）。 */
    val cutout: List<RectPx>?,
)

object BarGeometry {

    /**
     * 估算占用区（「越不确定画得越少」的保守口径，单位 dp；只用于避让）：
     *  - 左：通知小图标 ≈ 3 个 22dp 槽位 + 起始内边距；
     *  - 右：电池 + Wi-Fi + 信号 ≈ 4 个 22dp 槽位 + 结束内边距；
     *  - 中：居中时钟半宽（无挖孔真值时按居中时钟留出，宁可少画）；
     *  - L3（未知）左右各再加宽一档。
     * 窄屏按比例收敛，三区合计最多占 90% 宽度 —— 再窄也给中间留缝。
     */
    const val ESTIMATED_LEADING_DP = 88f
    const val ESTIMATED_TRAILING_DP = 96f
    const val UNKNOWN_LEADING_DP = 112f
    const val UNKNOWN_TRAILING_DP = 120f
    const val ESTIMATED_CLOCK_HALF_DP = 28f
    private const val SIDE_MAX_FRACTION = 0.30f
    private const val CENTER_MAX_FRACTION = 0.15f

    /**
     * 几何指纹（§3.3）。**不含设备标识、不落日志**。校准区不带任何估算 / 校准
     * 成分 —— 校准区自身的指纹依赖它，带进去就成了循环依赖；窗宽变化（多窗口 /
     * 分屏）由 `W` 直接体现，无需单独的多窗口标志位。
     */
    fun fingerprintOf(facts: PlatformFacts): String {
        val cutout = facts.cutout?.joinToString(";") { rect ->
            "${rect.left.roundToInt()},${rect.top.roundToInt()},${rect.right.roundToInt()},${rect.bottom.roundToInt()}"
        } ?: "?"
        val raw = listOf(
            facts.widthPx.roundToInt().toString(),
            facts.heightPx.roundToInt().toString(),
            facts.statusBarHeightPx.toString(),
            (facts.density * 1000f).roundToInt().toString(),
            facts.rotation.toString(),
            if (facts.rtl) "rtl" else "ltr",
            cutout,
        ).joinToString("|")
        return sha256Hex(raw)
    }

    /**
     * 合成几何快照（纯函数）：
     *  - 校准区齐全（左右两侧都有）且全部与当前指纹一致 → L0（校准区 + 平台挖孔区）；
     *  - 否则校准整体作废（不拿旧校准硬画），回落平台真值：有挖孔 → L1；挖孔信息不可得 → L2。
     */
    fun compose(
        facts: PlatformFacts,
        calibrated: List<ZoneSpec>,
        cutoutSidePaddingDp: Int,
        nowMs: Long,
    ): StatusBarGeometry {
        if (facts.widthPx <= 0f || facts.heightPx <= 0f || facts.density <= 0f) {
            return unknown(facts.widthPx, facts.heightPx, facts.density, facts.rtl, "状态栏尺寸不可得", nowMs)
        }
        val fingerprint = fingerprintOf(facts)
        val cutoutZone = cutoutZone(facts, cutoutSidePaddingDp)
        val fresh = calibrated.filter { it.geometryFingerprint == fingerprint }
        // 只校准一侧无法保证另一侧不冲突：两侧齐全才算 L0
        val usable = fresh.isNotEmpty() &&
            fresh.any { it.kind == ZoneKind.LEADING_NOTIFICATION_ICON } &&
            fresh.any { it.kind == ZoneKind.TRAILING_SYSTEM_ICON }
        val userZones = if (usable) {
            fresh.mapNotNull { spec -> spec.toRect(facts.widthPx, facts.heightPx, facts.density)?.let { BarZone(spec.kind, it, GeometrySource.USER_CALIBRATED) } }
        } else {
            emptyList()
        }
        val trust: TrustLevel
        val zones: List<BarZone>
        val note: String
        if (usable) {
            trust = TrustLevel.L0_CALIBRATED
            zones = userZones + listOfNotNull(cutoutZone)
            note = "按校准区精确避让"
        } else {
            trust = if (facts.cutout != null) TrustLevel.L1_PLATFORM else TrustLevel.L2_ESTIMATED
            // 有挖孔真值时居中区由挖孔承担；无挖孔才留出居中时钟估算区
            val estimated = estimatedZones(facts.widthPx, facts.heightPx, facts.density, facts.rtl, GeometrySource.ESTIMATED_ROM)
            val centerZone = cutoutZone ?: estimated.first { it.kind == ZoneKind.CENTER_CLOCK }
            zones = estimated.filter { it.kind != ZoneKind.CENTER_CLOCK } + listOfNotNull(centerZone)
            val stale = calibrated.size - fresh.size
            note = when {
                stale > 0 -> "$stale 块校准区与当前显示几何指纹不符，校准已作废（请重新校准）"
                calibrated.isNotEmpty() -> "校准区须同时包含左侧区与右侧区，本次未采用（请重新校准）"
                trust == TrustLevel.L1_PLATFORM -> "按平台挖孔真值与保守估算避让（估算只用于避让，不用于遮罩）"
                else -> "挖孔信息不可得（API < 28 或读取失败），占用区全部为估算"
            }
        }
        return StatusBarGeometry(
            widthPx = facts.widthPx,
            heightPx = facts.heightPx,
            statusBarHeightPx = facts.statusBarHeightPx,
            zones = zones,
            rtl = facts.rtl,
            rotation = facts.rotation,
            density = facts.density,
            trust = trust,
            fingerprint = fingerprint,
            probedAtMs = nowMs,
            note = note,
        )
    }

    /** 探测失败：L3 未知 —— 不猜尺寸之外的事，占用区按最宽保守口径。 */
    fun unknown(
        widthPx: Float,
        heightPx: Float,
        density: Float,
        rtl: Boolean,
        reason: String,
        nowMs: Long,
    ): StatusBarGeometry = StatusBarGeometry(
        widthPx = widthPx,
        heightPx = heightPx,
        statusBarHeightPx = 0,
        zones = estimatedZones(widthPx, heightPx, density, rtl, GeometrySource.UNKNOWN),
        rtl = rtl,
        rotation = -1,
        density = density,
        trust = TrustLevel.L3_UNKNOWN,
        // 尺寸不可得时无从算指纹（空串即「无指纹」，读回断言据此判不可用）
        fingerprint = if (widthPx > 0f && heightPx > 0f && density > 0f) {
            fingerprintOf(PlatformFacts(widthPx, heightPx, 0, density, rtl, -1, null))
        } else {
            ""
        },
        probedAtMs = nowMs,
        note = reason,
    )

    /** 禁绘区 `O`：全部占用区裁到条内（零面积的不算）。 */
    fun forbidden(geometry: StatusBarGeometry): List<RectPx> {
        if (!geometry.valid) return emptyList()
        val bar = RectPx(0f, 0f, geometry.widthPx, geometry.heightPx)
        return geometry.zones.mapNotNull { it.rect.clippedTo(bar) }.distinct()
    }

    /**
     * 安全空档 `S`（§3.1）：整条减去禁区、左右内边距与间隙。占用区按「贯穿整条
     * 高度」处理（只挡住半高的区也整列禁画 —— 保守），禁区两侧各按 [gapPx] 留缝。
     */
    fun safeBoxes(
        widthPx: Float,
        heightPx: Float,
        forbidden: List<RectPx>,
        paddingPx: Float,
        gapPx: Float,
    ): List<RectPx> {
        if (widthPx <= 0f || heightPx <= 0f) return emptyList()
        val pad = paddingPx.coerceIn(0f, widthPx / 2f)
        val gap = gapPx.coerceAtLeast(0f)
        val spans = forbidden
            .mapNotNull { it.clippedTo(RectPx(0f, 0f, widthPx, heightPx)) }
            .map { max(0f, it.left - gap) to min(widthPx, it.right + gap) }
            .sortedBy { it.first }
        val merged = ArrayList<Pair<Float, Float>>()
        for ((start, end) in spans) {
            val last = merged.lastOrNull()
            if (last != null && start <= last.second) {
                merged[merged.size - 1] = last.first to max(last.second, end)
            } else {
                merged += start to end
            }
        }
        val out = ArrayList<RectPx>()
        var cursor = pad
        for ((start, end) in merged) {
            if (start > cursor) {
                val boxRight = min(start, widthPx - pad)
                if (boxRight > cursor) out += RectPx(cursor, 0f, boxRight, heightPx)
            }
            cursor = max(cursor, end)
        }
        if (cursor < widthPx - pad) out += RectPx(cursor, 0f, widthPx - pad, heightPx)
        return out
    }

    /**
     * 估算占用区（RTL 镜像：通知图标在右、系统图标在左）。窄屏按比例收敛：
     * 两侧各不超过 30% 宽、居中半宽不超过 15%，三区合计 ≤ 90% 宽度。
     */
    fun estimatedZones(
        widthPx: Float,
        heightPx: Float,
        density: Float,
        rtl: Boolean,
        source: GeometrySource,
    ): List<BarZone> {
        if (widthPx <= 0f || heightPx <= 0f || density <= 0f) return emptyList()
        val unknown = source == GeometrySource.UNKNOWN
        val leading = min((if (unknown) UNKNOWN_LEADING_DP else ESTIMATED_LEADING_DP) * density, widthPx * SIDE_MAX_FRACTION)
        val trailing = min((if (unknown) UNKNOWN_TRAILING_DP else ESTIMATED_TRAILING_DP) * density, widthPx * SIDE_MAX_FRACTION)
        val half = min(ESTIMATED_CLOCK_HALF_DP * density, widthPx * CENTER_MAX_FRACTION)
        val leadingRect = if (rtl) RectPx(widthPx - leading, 0f, widthPx, heightPx) else RectPx(0f, 0f, leading, heightPx)
        val trailingRect = if (rtl) RectPx(0f, 0f, trailing, heightPx) else RectPx(widthPx - trailing, 0f, widthPx, heightPx)
        val center = widthPx / 2f
        return listOf(
            BarZone(ZoneKind.LEADING_NOTIFICATION_ICON, leadingRect, source),
            BarZone(ZoneKind.TRAILING_SYSTEM_ICON, trailingRect, source),
            BarZone(ZoneKind.CENTER_CLOCK, RectPx(center - half, 0f, center + half, heightPx), source),
        )
    }

    /** 安全空档合计宽度（px）；几何无效时为 0（裁决卡「安全空档 X dp」的人话出处）。 */
    fun totalSafePx(
        geometry: StatusBarGeometry,
        paddingPx: Float,
        gapPx: Float,
    ): Float = if (geometry.valid) {
        safeBoxes(geometry.widthPx, geometry.heightPx, forbidden(geometry), paddingPx, gapPx).sumOf { it.width.toDouble() }.toFloat()
    } else {
        0f
    }

    fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    /** 挖孔避让区：挖孔包围矩形并集两侧各留 `sidePaddingDp`（时钟骑挖孔时的留白口径）。 */
    private fun cutoutZone(facts: PlatformFacts, sidePaddingDp: Int): BarZone? {
        val rects = facts.cutout ?: return null
        val union = rects
            .mapNotNull { it.clippedTo(RectPx(0f, 0f, facts.widthPx, facts.heightPx)) }
            .reduceOrNull { acc, rect ->
                RectPx(min(acc.left, rect.left), min(acc.top, rect.top), max(acc.right, rect.right), max(acc.bottom, rect.bottom))
            }
            ?: return null
        val pad = sidePaddingDp.coerceIn(0, TokenBounds.CUTOUT_PADDING_DP_MAX) * facts.density
        return RectPx(
            max(0f, union.left - pad), union.top,
            min(facts.widthPx, union.right + pad), union.bottom,
        ).let { BarZone(ZoneKind.CENTER_CUTOUT, it, GeometrySource.DISPLAY_CUTOUT) }
    }
}
