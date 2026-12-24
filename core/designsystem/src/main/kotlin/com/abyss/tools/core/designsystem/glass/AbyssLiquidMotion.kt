package com.abyss.tools.core.designsystem.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * FR-TOUCH-002 长按形变幅度默认值（设置页 glass_press_deform，0~0.25）。
 * Apple 官方未公开任何 spring / 形变常数 —— 本值是工程起始值，真机可调。
 */
const val DEFAULT_PRESS_DEFORM = 0.10f

/** FR-TOUCH-002 回弹 spring 阻尼比默认值（设置页 glass_rebound_damping，0.3~1）。 */
const val DEFAULT_REBOUND_DAMPING = 0.5f

/** FR-TOUCH-002 形变通道刚度（起跳与回弹共用，WWDC 未公布数值的工程起始值）。 */
private const val DEFORM_STIFFNESS = 800f

/** 按压膨胀收口时长（松手 / 取消 / 拖动收尾共用）。 */
private const val PRESS_RELEASE_MS = 180

/** 按压起跳时长（按下即起效，不等长按阈值）。 */
private const val PRESS_ATTACK_MS = 90

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-013 · 液态透镜纯函数面（单测锚点：LiquidLensGeometryTest /
//  AbyssLiquidMotionTest）—— 绘制期逐帧调用，全部零分配-friendly 算术。
// ═══════════════════════════════════════════════════════════════════════

/** 弹簧参数（纯数据）：由 [resolveLeadSpring] / [resolveTrailSpring] 按档位给出。 */
internal data class LiquidSpringSpec(val damping: Float, val stiffness: Float)

/**
 * 前缘弹簧（跟随指尖 / 吸附目标）：
 *  - 平稳档（默认）= N-UI-003 R05 现状（阻尼 0.9 / 刚度 420，小幅无甩动）；
 *  - 弹动档（设置页「液态玻璃弹动」）= 过冲回弹（阻尼 0.62 / 刚度 380）。
 */
internal fun resolveLeadSpring(bounce: Boolean): LiquidSpringSpec =
    if (bounce) LiquidSpringSpec(damping = 0.62f, stiffness = 380f)
    else LiquidSpringSpec(damping = 0.90f, stiffness = 420f)

/**
 * 尾缘弹簧（透镜的「根部」—— 拉伸观感的唯一来源）：
 *  - 拖动跟随档：比吸附档更硬（刚度 300，包络时间常数 ≈ 59ms）—— 尾缘跟手
 *    但不黏手，跨过槽位中点后约 120ms 内让位到新锚点；
 *  - 吸附档（平稳）：阻尼 0.8 / 刚度 120（包络时间常数 ≈ 114ms）—— 前缘
 *    约 250ms 落位时尾缘只走到约 2/3，透镜肉眼可见地「先拉伸、后收拢」；
 *  - 吸附档（弹动）：阻尼 0.5 / 刚度 150 —— 尾缘首峰过冲约 16%，收拢后向
 *    对侧鼓一下再回来（参考视频里小米运动健康 / 酷安的果冻回弹）。
 */
internal fun resolveTrailSpring(bounce: Boolean, dragging: Boolean): LiquidSpringSpec = when {
    dragging -> LiquidSpringSpec(damping = 0.80f, stiffness = 300f)
    bounce -> LiquidSpringSpec(damping = 0.50f, stiffness = 150f)
    else -> LiquidSpringSpec(damping = 0.80f, stiffness = 120f)
}

/**
 * 透镜可见滞后上限（槽位数）：尾缘最多落后前缘半个槽位，拉伸胶囊最长 = 1.5 槽宽。
 *
 * N-UI-013 修订（2026-12-23 用户真机反馈「太长」）：原值 1（胶囊最长两槽宽）
 * 收紧为 0.5 —— 长距离切换 / 快甩时透镜不再被拉成横跨两槽的长胶囊；相邻槽
 * 点按的拉伸峰值（约 0.33，尾缘吸附档弹簧 0.8/120 的固有滞后）低于新上限，
 * 「拉伸 → 收拢」签名观感零影响。
 */
internal const val MAX_LENS_LAG_SLOTS = 0.5f

/** 拖动中尾缘锚点 = 前缘所在槽位（四舍五入 + 钳制）：跨过槽位中点即让位到新槽。 */
internal fun resolveTrailAnchor(leading: Float, itemCount: Int): Float =
    leading.roundToInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0)).toFloat()

/** 透镜左右边缘（px，栏内坐标系）。 */
internal data class LensEdges(val left: Float, val right: Float)

/**
 * 透镜边缘解析：尾缘 = 前缘 − clamp(前缘 − 尾缘, ±[MAX_LENS_LAG_SLOTS])。
 * 静止（前缘 == 尾缘）时恰为一槽宽；拉伸时胶囊横跨前缘与尾缘之间。
 * 跨多槽位的长距离切换 / 快甩拖动下，可见滞后被钳在半个槽位 ——
 * 透镜胶囊最长 1.5 槽宽，不会拉成横贯整栏的一根面条。
 */
internal fun resolveLensEdges(
    leading: Float,
    trailing: Float,
    padPx: Float,
    slotPx: Float,
    stridePx: Float,
): LensEdges {
    val lag = (leading - trailing).coerceIn(-MAX_LENS_LAG_SLOTS, MAX_LENS_LAG_SLOTS)
    val root = leading - lag
    val low = minOf(leading, root)
    val high = maxOf(leading, root)
    return LensEdges(
        left = padPx + low * stridePx,
        right = padPx + high * stridePx + slotPx,
    )
}

/** 归一化拉伸量 0..1（可见滞后 ÷ 上限）：驱动变薄 / 流光甩带。 */
internal fun resolveLensSpanNorm(leading: Float, trailing: Float): Float =
    (abs(leading - trailing) / MAX_LENS_LAG_SLOTS).coerceIn(0f, 1f)

/** 拉伸方向：前缘在尾缘右侧（向右行进）为 +1，向左 −1，静止 0。 */
internal fun resolveLensDirection(leading: Float, trailing: Float): Float =
    (leading - trailing).sign

/** 按压等轴膨胀上限（两轴同比例）。 */
internal const val LENS_PRESS_BULB = 0.06f

/** 拉伸变薄系数（体积守恒的体感近似）：跨度满档时纵向收窄 10%。 */
internal const val LENS_STRETCH_THIN = 0.10f

/** 长按形变的纵向收窄比（横向拉伸 1 份，纵向收窄 0.35 份）。 */
internal const val LENS_DEFORM_THIN_RATIO = 0.35f

/** 透镜缩放对（graphicsLayer 阶段读取）。 */
internal data class LensScale(val scaleX: Float, val scaleY: Float)

/**
 * 透镜缩放解析：按压膨胀 × 长按形变（FR-TOUCH-002）× 拉伸变薄三项相乘。
 * 各输入越界实夹到 [0,1]（Animatable 防御性契约），形变幅度夹到 [0,0.25]。
 */
internal fun resolveLensScale(
    press: Float,
    deform: Float,
    deformAmplitude: Float,
    spanNorm: Float,
): LensScale {
    val bulb = 1f + press.coerceIn(0f, 1f) * LENS_PRESS_BULB
    val stretch = deform.coerceIn(0f, 1f) * deformAmplitude.coerceIn(0f, 0.25f)
    return LensScale(
        scaleX = bulb * (1f + stretch),
        scaleY = bulb * (1f - stretch * LENS_DEFORM_THIN_RATIO) *
            (1f - LENS_STRETCH_THIN * spanNorm.coerceIn(0f, 1f)),
    )
}

/** 交接淡入软边（槽位数）：槽位中心离开透镜跨度多远算完全在透镜外。 */
internal const val LENS_HANDOFF_SOFT_SLOTS = 0.25f

/**
 * 交接覆盖度（0..1）：槽位中心落在透镜跨度内 = 1（透镜取景窗内满显该槽
 * 字形），离开跨度 [LENS_HANDOFF_SOFT_SLOTS] 槽位外 = 0（交还基础层）。
 * 基础层 alpha = 1 − 覆盖度，取景窗内字形 alpha = 覆盖度 —— 两者互补，
 * 同一槽位任意时刻只有一份可见字形（R03 单一图标源纪律的交接档形态）。
 */
internal fun resolveLensHandoffAlpha(
    leading: Float,
    trailing: Float,
    slotCenterPx: Float,
    padPx: Float,
    slotPx: Float,
    stridePx: Float,
): Float {
    val edges = resolveLensEdges(leading, trailing, padPx, slotPx, stridePx)
    val outside = maxOf(edges.left - slotCenterPx, slotCenterPx - edges.right, 0f)
    return (1f - outside / (stridePx * LENS_HANDOFF_SOFT_SLOTS)).coerceIn(0f, 1f)
}

// ═══════════════════════════════════════════════════════════════════════
//  AbyssLiquidMotion · 液态透镜运动状态
// ═══════════════════════════════════════════════════════════════════════

/**
 * 液态透镜运动状态 —— 底栏液态玻璃指示器的单一驱动源（N-UI-013）。
 *
 * 模型（对齐参考视频「iOS 27 液态玻璃」各家 App 的适配观感）：
 * 透镜有两条边 —— **前缘**（[visualIndex]，跟随指尖 / 吸附目标）与
 * **尾缘**（[anchorIndex]，透镜根部）。两条边各挂一条独立弹簧，尾缘弹簧
 * 更软（[resolveTrailSpring]）：
 *  1. 点按切 tab：前缘 ~250ms 落位，尾缘随后才跟到 —— 透镜先被拉成
 *     横跨至多 1.5 槽的胶囊，再收拢到目标槽（「拉伸 → 吸附」）；
 *  2. 拖动：前缘黏手（snapTo 零弹簧滞后），尾缘锚在原槽；跨过槽位中点后
 *     尾缘让位到新槽（iOS 的「过中点即吸附」）；松手 round 停哪落哪；
 *  3. 弹动档（设置页「液态玻璃弹动」）：尾缘弹簧欠阻尼，收拢后向对侧
 *     过冲鼓一下再回位 —— 果冻回弹。
 *
 * 设计要点（来自实机复刻教训，改动前务必读）：
 *  1. **状态只在 draw / layout / graphicsLayer 阶段读取**：本类对外只暴露
 *     State<T>，组件绝不把 .value 读进 Composable 函数体（否则每帧重组）。
 *  2. **静止不跑任何循环动画**：常驻底栏做无限缓动高光会让背景每帧重录
 *     （实机约 45fps 全屏重采样、耗电 ~400mA）。本类只在拖动 / 切 tab 时
 *     变值，静止时 State 不写 → 零 invalidate。
 *  3. **拉伸来自「边」而不是「速度」**：旧实现按速度做 scaleX（拖动时液滴
 *     被拉到 1.34×，2026-12-11 用户反馈「拖动会拉长」后下线）；本模型的
 *     拉伸 = 前缘与尾缘的位移差，静止时恒为 0、幅度被 [MAX_LENS_LAG_SLOTS]
 *     钳制，拖动跟手、点按有形。
 *  4. **长按形变走独立 deform 通道（FR-TOUCH-002）**：与 [visualIndex] /
 *     [press] 互不写对方属性 —— 两套动画绝不抢同一 Animatable；松手 /
 *     取消 / 拖动收尾一律 [endLongPressDeform] 回弹（幂等）。
 *  5. **参数同步不进 remember key**：弹动 / 形变幅度 / 回弹阻尼只换弹簧
 *     参数，绝不重建 motion（重建会清空拖动状态、弹簧从头起跳 ——
 *     FEAT-033 已登记教训）。
 */
@Stable
class AbyssLiquidMotion internal constructor(
    initialIndex: Float,
    /** 档位数（只读暴露：吸附目标的索引钳制上界）。 */
    val itemCount: Int,
    private val scope: CoroutineScope,
    /** 弹动档开关（设置页「液态玻璃弹动」经 [LocalGlassLiquidBounce] 下发）。 */
    var bounceEnabled: Boolean = false,
    /** FR-TOUCH-002 长按拉伸幅度（0 = 关闭，0~0.25）。 */
    var deformAmplitude: Float = DEFAULT_PRESS_DEFORM,
    /** FR-TOUCH-002 回弹 spring 阻尼比（0.3~1，<1 允许果冻式过冲）。 */
    var reboundDamping: Float = DEFAULT_REBOUND_DAMPING,
) {
    private val indexAnim = Animatable(initialIndex)
    private val trailAnim = Animatable(initialIndex)
    private val pressAnim = Animatable(0f)
    private val deformAnim = Animatable(0f)

    // Animatable.value 由 snapshot state 支撑 —— 经轻量 State 包装暴露
    // （本 Compose 版本无 Animatable.asState() 扩展）：draw / layout /
    // graphicsLayer 阶段读取时照常注册快照观察，失效语义不变。
    private fun <T> stateOf(read: () -> T): State<T> = object : State<T> {
        override val value: T get() = read()
    }

    /** 前缘连续位置（0 .. itemCount-1）：layout / draw 阶段读取。 */
    val visualIndex: State<Float> = stateOf { indexAnim.value }

    /** 尾缘连续位置（透镜根部）：与 [visualIndex] 之差即拉伸量。 */
    val anchorIndex: State<Float> = stateOf { trailAnim.value }

    /** 归一化拉伸量 0..1（[resolveLensSpanNorm]）：驱动变薄与流光甩带。 */
    val stretch: State<Float> = stateOf { resolveLensSpanNorm(indexAnim.value, trailAnim.value) }

    /** 有向拉伸 -1..1（拉伸量 × 行进方向）：流光被甩向运动反方向。 */
    val velocity: State<Float> = stateOf {
        resolveLensSpanNorm(indexAnim.value, trailAnim.value) * resolveLensDirection(indexAnim.value, trailAnim.value)
    }

    /** 按压体积 0..1，拖动 / 按下时膨胀。 */
    val press: State<Float> = stateOf { pressAnim.value }

    /** FR-TOUCH-002 长按形变进度 0..1（实际拉伸 = 该值 × deformAmplitude）。 */
    val deform: State<Float> = stateOf { deformAnim.value }

    /** 拖动中标志：阻止外部 selectedIndex 回灌打断手势。 */
    private val _isDragging = mutableStateOf(false)
    val isDragging: State<Boolean> get() = _isDragging

    /**
     * N-UI-016 外部驱动模式：位置由外部连续源（HorizontalPager 画布位置流）
     * 直写 —— 置位后 [select] 回灌停用（防双写抢占 indexAnim），透镜的
     * 拉伸 / 尾缘 / 按压 / 形变通道照常解析。
     */
    var externalDriven: Boolean = false

    /**
     * 吸附中标志（N-UI-003 R05）：松手 → 前缘吸附 spring 跑完的窗口。
     * 该窗口内外部 selectedIndex 仍不回灌（回灌会与吸附弹簧抢同一个
     * Animatable）。
     */
    private val _isSettling = mutableStateOf(false)
    val isSettling: State<Boolean> get() = _isSettling

    /** 拖动起点档（整数）：cancelDrag 的保守回位目标（不提交路由）。 */
    private val _dragFromIndex = mutableIntStateOf(initialIndex.roundToInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0)))
    val dragFromIndex: State<Int> get() = _dragFromIndex

    /** 拖动事件串行化：pointerInput 每帧回调都 launch 会并发 snapTo 同一 Animatable。 */
    private var dragJob: Job? = null

    /** 前缘吸附动画串行化：连续 endDrag / select 不并发抢 indexAnim。 */
    private var settleJob: Job? = null

    /** 尾缘跟随动画串行化：只在锚点换槽时重启（每帧重启弹簧永远追不上）。 */
    private var trailJob: Job? = null
    private var trailTarget: Float = initialIndex

    /** FR-TOUCH-002：长按形变动画串行化（begin / end 不并发抢 deformAnim）。 */
    private var deformJob: Job? = null

    private val maxIndex: Float get() = (itemCount - 1).coerceAtLeast(0).toFloat()
    private val maxSlot: Int get() = (itemCount - 1).coerceAtLeast(0)

    private fun leadSpring() = spring<Float>(
        dampingRatio = resolveLeadSpring(bounceEnabled).damping,
        stiffness = resolveLeadSpring(bounceEnabled).stiffness,
    )

    private fun trailSpring(dragging: Boolean) = spring<Float>(
        dampingRatio = resolveTrailSpring(bounceEnabled, dragging).damping,
        stiffness = resolveTrailSpring(bounceEnabled, dragging).stiffness,
    )

    /**
     * 外部 selectedIndex 变化时滑过去（单一事实源，不在手势里改路由）：
     * 前缘、尾缘各挂各的弹簧同时起跳 —— 尾缘更软，透镜先拉伸后收拢。
     */
    fun select(index: Int) {
        val target = index.coerceIn(0, maxSlot).toFloat()
        settleJob?.cancel()
        trailJob?.cancel()
        trailJob = null
        trailTarget = target
        _isSettling.value = false
        settleJob = scope.launch {
            launch { trailAnim.animateTo(target, trailSpring(dragging = false)) }
            indexAnim.animateTo(target, leadSpring())
        }
    }

    fun onPress() {
        scope.launch { pressAnim.animateTo(1f, tween(PRESS_ATTACK_MS)) }
    }

    /**
     * FR-TOUCH-002 按压收口：Release / Cancel 一律回弹（幂等）——
     * 膨胀归零 + 形变回弹。拖动中不收口：膨胀由 [beginDrag] 接管、
     * [endDrag] / [cancelDrag] 收口（拖动期间子项 Clickable 的
     * PressInteraction.Cancel 顺序不定，此处不与拖动膨胀打架）。
     */
    fun releasePress() {
        if (_isDragging.value) return
        endLongPressDeform()
        scope.launch { pressAnim.animateTo(0f, tween(PRESS_RELEASE_MS)) }
    }

    /** FR-TOUCH-002 长按起效：形变进度 0 → 1；幅度为 0 时幂等直接返回。 */
    fun beginLongPressDeform() {
        if (deformAmplitude <= 0f) return
        deformJob?.cancel()
        deformJob = scope.launch {
            deformAnim.animateTo(1f, spring(dampingRatio = 1f, stiffness = DEFORM_STIFFNESS))
        }
    }

    /** FR-TOUCH-002 回弹（幂等）：阻尼比 [reboundDamping] <1 允许果冻式过冲，静止后不留残影。 */
    fun endLongPressDeform() {
        deformJob?.cancel()
        deformJob = scope.launch {
            deformAnim.animateTo(0f, reboundSpring())
        }
    }

    /** FR-TOUCH-002 回弹 spring：阻尼比可调（0.3~1），刚度 800。 */
    private fun reboundSpring() = spring<Float>(
        dampingRatio = reboundDamping.coerceIn(0.3f, 1f),
        stiffness = DEFORM_STIFFNESS,
    )

    fun beginDrag() {
        _isDragging.value = true
        _isSettling.value = false
        // R05：记录拖动起点档 —— cancelDrag 保守回位目标
        _dragFromIndex.intValue = indexAnim.value.roundToInt().coerceIn(0, maxSlot)
        dragJob?.cancel()
        dragJob = null
        settleJob?.cancel()
        settleJob = null
        onPress()
        // 尾缘立即向当前锚点收口（可能正处在一次未完成的拉伸中途）
        followTrail(force = true)
    }

    /**
     * 拖动增量（单位：tab 个数）。用 snapTo 而非 animateTo：手势期间前缘
     * 必须黏手，不能有弹簧滞后。
     */
    fun onDrag(deltaIndex: Float) {
        val target = (indexAnim.value + deltaIndex).coerceIn(0f, maxIndex)
        dragJob?.cancel()
        dragJob = scope.launch {
            indexAnim.snapTo(target)
            followTrail(force = false)
        }
    }

    /**
     * N-UI-016 外部驱动：连续位置源（画布 PagerState 位置流）直写前缘 ——
     * 绝对位置 snapTo（零内部弹簧，透镜与画布逐帧锁步）；尾缘让位 /
     * 拉伸几何照常由 followTrail 解析。拖动 / 吸附窗口与自驱手势互斥
     *（dragJob / settleJob 就地取消）。
     */
    fun drivePosition(position: Float) {
        externalDriven = true
        val target = position.coerceIn(0f, maxIndex)
        dragJob?.cancel()
        settleJob?.cancel()
        settleJob = null
        dragJob = scope.launch {
            indexAnim.snapTo(target)
            followTrail(force = false)
        }
    }

    /**
     * 尾缘跟随：锚点 = 前缘所在槽位（[resolveTrailAnchor]）。只在锚点换槽
     * 时重启尾缘弹簧 —— 每帧重启会让弹簧永远从零初速起步、尾缘永远追不上。
     */
    private fun followTrail(force: Boolean) {
        val anchor = resolveTrailAnchor(indexAnim.value, itemCount)
        if (!force && anchor == trailTarget) return
        trailTarget = anchor
        trailJob?.cancel()
        trailJob = scope.launch {
            trailAnim.animateTo(anchor, trailSpring(dragging = true))
        }
    }

    /**
     * 松手：吸附 + 提交路由（N-UI-003 R05）。
     *
     *  - **禁用动量外推**：target = round(前缘)，快甩不越档（停在哪就落哪）；
     *  - 前缘吸附 spring 落位，尾缘同时用吸附档弹簧收拢到目标；
     *  - [onSettle] 在**前缘吸附动画收尾**时才回调（尾缘可能仍在收拢，
     *    路由提交不等果冻回弹结束 —— 页面切换不拖泥带水）。
     */
    fun endDrag(onSettle: (Int) -> Unit) {
        _isDragging.value = false
        dragJob?.cancel()
        dragJob = null
        endLongPressDeform()
        val target = indexAnim.value.roundToInt().coerceIn(0, maxSlot)
        _isSettling.value = true
        settleJob?.cancel()
        trailJob?.cancel()
        trailJob = null
        trailTarget = target.toFloat()
        settleJob = scope.launch {
            launch { trailAnim.animateTo(target.toFloat(), trailSpring(dragging = false)) }
            launch { pressAnim.animateTo(0f, tween(PRESS_RELEASE_MS)) }
            indexAnim.animateTo(target.toFloat(), leadSpring())
            _isSettling.value = false
            onSettle(target)
        }
    }

    /**
     * 取消：保守回 [dragFromIndex]（拖动起点档），不提交路由 —— 手势被打断
     * （系统返回 / 新手势抢占）时用户意图不可判定，回起点是最不惊讶的落点。
     */
    fun cancelDrag() {
        _isDragging.value = false
        _isSettling.value = false
        dragJob?.cancel()
        dragJob = null
        endLongPressDeform()
        scope.launch { pressAnim.animateTo(0f, tween(PRESS_RELEASE_MS)) }
        select(_dragFromIndex.intValue)
    }
}

@Composable
fun rememberAbyssLiquidMotion(
    selectedIndex: Int,
    itemCount: Int,
    /** 弹动档开关：组合期同步到既有 motion，不进 remember key。 */
    bounce: Boolean = false,
    /** FR-TOUCH-002 长按形变幅度：同步纪律同 bounce，不进 remember key。 */
    pressDeform: Float = DEFAULT_PRESS_DEFORM,
    /** FR-TOUCH-002 回弹阻尼比：同步纪律同 bounce，不进 remember key。 */
    reboundDamping: Float = DEFAULT_REBOUND_DAMPING,
): AbyssLiquidMotion {
    val scope = rememberCoroutineScope()
    // selectedIndex 只作初始动画起点：key 里绝不能带它，否则每次切 tab 都
    // 重建整个 motion（弹簧从头开始，拖动状态被清空）。
    // 弹动开关同理：只更新既有实例的弹簧档，切换当下立即生效且拖拽不中断。
    // FR-TOUCH-002 形变幅度 / 回弹阻尼同理：只同步参数，不重建 motion。
    val motion = remember(itemCount, scope) {
        AbyssLiquidMotion(selectedIndex.toFloat(), itemCount, scope, bounce)
    }
    motion.bounceEnabled = bounce
    motion.deformAmplitude = pressDeform.coerceIn(0f, 0.25f)
    motion.reboundDamping = reboundDamping.coerceIn(0.3f, 1f)
    val currentSelected by rememberUpdatedState(selectedIndex)

    // 外部状态 → 内部动画；拖动 / 吸附中不回灌（手势与吸附优先），松手
    // 收敛后由 select / endDrag 收口。N-UI-003 R05：isSettling 窗口内
    // 同样不回灌 —— 外部 selectedIndex 还是旧档，回灌会与吸附弹簧抢
    // indexAnim（液滴先弹回旧档再修正的实机退化）。
    // N-UI-016：外部驱动模式（画布位置流直写）下同样停用 —— 双写会与
    // drivePosition 抢 indexAnim。
    LaunchedEffect(motion.isDragging.value, motion.isSettling.value, currentSelected) {
        if (!motion.externalDriven &&
            !motion.isDragging.value &&
            !motion.isSettling.value
        ) {
            motion.select(currentSelected)
        }
    }
    return motion
}
