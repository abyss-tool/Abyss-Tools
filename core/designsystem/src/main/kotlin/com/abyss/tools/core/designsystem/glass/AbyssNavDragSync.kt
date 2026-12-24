package com.abyss.tools.core.designsystem.glass

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * N-UI-015 · 底栏拖动换页无缝过渡 —— Design Token（abyss-nav-drag-v1）。
 *
 * 动效参数单一事实源（对齐 PagingMotionTokens 纪律）：业务侧（:app）零硬编码
 * 时长 / 阈值 / 阻尼 —— 换页吸附不引入任何新弹簧，页面位置是透镜
 * [AbyssLiquidMotion.visualIndex] 的纯函数，吸附期与液态透镜共用同一弹簧
 * （resolveLeadSpring），逐帧锁步、零去同步可能。
 */
object AbyssNavDragTokens {

    const val CONTRACT_VERSION: String = "abyss-nav-drag-v1"

    /**
     * 激活阈值（槽位）：透镜越过槽位中点（round 边界，与
     * AbyssLiquidMotion.endDrag 的 roundToInt 吸附同一条判定线）后页面
     * 开始跟手平移。冻结契约：必须 == 0.5 —— 槽位翻转（round 边界）与
     * 几何段进出（P 过整数）由此精确重合，这是「吸附目标 ⟺ 组合页」
     * 不变式的结构前提（改值即破坏无缝）。
     */
    const val ACTIVATION_SLOTS: Float = 0.5f

    /**
     * 快照预拍：透镜对齐槽心（u 过整数）且该档在组合时预拍位图，使下一次
     * 槽位翻转零延迟。极速甩动跳过检查点时退化为按需补拍（阻塞一帧，
     * 阻塞帧停在档位回正中，几何上不可感知）。
     */
    const val CAPTURE_PREARM_AT_ALIGNED: Boolean = true

    /**
     * 动量外推快甩助力：默认关闭 —— 对齐 N-UI-003 R05「停哪落哪」真机
     * 裁决（快甩不越档）与 PagingMotionTokens.FLING_MOMENTUM_ENABLED
     * 的既有取向；开启时需同步修订 QA 回归项。
     */
    const val FLING_ASSIST_ENABLED: Boolean = false

    /**
     * 快甩助力触发线（槽位/秒，仅 FLING_ASSIST_ENABLED 时消费）：
     * 松手速度超过该值才外推一档。
     */
    const val FLING_VELOCITY_THRESHOLD_SLOTS_PER_S: Float = 2.2f

    /** 阻塞钳位边界内缩量（槽位）：防 p==0 下边界的组合页错配帧。 */
    internal const val BLOCK_EPSILON_SLOTS: Float = 0.0001f

    /**
     * 离场冻结层缓存容量（页）：起拖档钉住不逐出（段内反转唯一不可补拍
     * 的层 —— 非组合态无法记录），其余按 LRU 逐出；翻转闸门只对组合中
     * 的页补拍，缓存缺失只损失一帧（阻塞帧停在档位回正中）。
     */
    internal const val BITMAP_CACHE_MAX_PAGES: Int = 3

    /** 启动期校验：返回全部违规项；空列表 = 契约有效（fail-closed 同构）。 */
    fun validate(): List<String> = buildList {
        fun check(name: String, ok: Boolean) { if (!ok) add(name) }
        // 冻结不变式：激活阈值必须钉在 round 边界（结构性前提，非调优项）
        check("ACTIVATION_SLOTS", ACTIVATION_SLOTS == 0.5f)
        check(
            "FLING_VELOCITY_THRESHOLD_SLOTS_PER_S",
            FLING_VELOCITY_THRESHOLD_SLOTS_PER_S > 1f,
        )
        check("BLOCK_EPSILON_SLOTS", BLOCK_EPSILON_SLOTS > 0f && BLOCK_EPSILON_SLOTS < 0.01f)
        check("BITMAP_CACHE_MAX_PAGES", BITMAP_CACHE_MAX_PAGES >= 2)
    }
}

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-015 · 纯函数面（单测锚点：AbyssNavDragSyncTest）—— 全部零分配算术
// ═══════════════════════════════════════════════════════════════════════

/**
 * 拖动进度映射：透镜位移 r（槽位，带符号）→ 页面进度 P（带符号整数段）。
 *
 * 逐槽位单元格：意图区 [k, k+0.5) 钳位静止（页面等透镜过中点，round 边界
 * 翻转页），越过中点后 (k+0.5, k+1] 以 2× 灵敏度线性跟进 —— P(k) == k
 * 对一切整数 k 成立（吸附对齐不变式：透镜落槽心 ⟺ 页面回正中）。
 */
internal fun resolveNavDragProgress(r: Float): Float {
    if (r == 0f) return 0f
    val dir = r.sign
    val a = abs(r)
    val cell = floor(a)
    val inCell = a - cell
    val moved = (inCell - AbyssNavDragTokens.ACTIVATION_SLOTS)
        .coerceIn(0f, AbyssNavDragTokens.ACTIVATION_SLOTS)
    return dir * (cell + moved * (1f / AbyssNavDragTokens.ACTIVATION_SLOTS))
}

/** 分页几何（页面身份 + 平移量，单位：内容宽的分数）。 */
internal data class NavPagerGeometry(
    /** 组合中的页索引（吸附目标；拖动期恒为入页侧）。 */
    val liveIndex: Int,
    /** 入页平移分数：0 = 回正中，±1 = 整页在入页侧屏外。 */
    val liveOffsetFraction: Float,
    /** 位图承接的离场页索引。 */
    val frozenIndex: Int,
    /** 离场平移分数：0 = 回正中，∓1 = 整页在离场侧屏外。 */
    val frozenOffsetFraction: Float,
    /** 离场位图是否可见（进度处于开区间 (k, k+1) 的换页段内）。 */
    val frozenVisible: Boolean,
)

/**
 * 页面几何解析：P →（入页, 离场）双页平铺（VP2 语义：双页相接、零空洞、
 * 零重叠）。P 为整数（含 0）= 静止档：live = dragStart + dir·|P| 回正中，
 * 离场位图隐藏。
 */
internal fun resolveNavPagerGeometry(
    progress: Float,
    dragStartIndex: Int,
    itemCount: Int,
): NavPagerGeometry {
    val last = (itemCount - 1).coerceAtLeast(0)
    if (progress == 0f) {
        val rest = dragStartIndex.coerceIn(0, last)
        return NavPagerGeometry(rest, 0f, rest, 0f, frozenVisible = false)
    }
    val dir = progress.sign
    val a = abs(progress)
    val cell = floor(a)
    val inCell = a - cell
    // 已走完的整段数（带符号；dir ∈ {−1,+1}，dir·cell 恒整值浮点）
    val step = (dir * cell).roundToInt()
    if (inCell <= 0f) {
        // 静止档：P 落在整数段（意图区）—— 组合页即落位档
        val rest = (dragStartIndex + step).coerceIn(0, last)
        return NavPagerGeometry(rest, 0f, rest, 0f, frozenVisible = false)
    }
    val way = if (dir > 0f) 1 else -1
    val outgoing = (dragStartIndex + step).coerceIn(0, last)
    val incoming = (dragStartIndex + step + way).coerceIn(0, last)
    return NavPagerGeometry(
        liveIndex = incoming,
        liveOffsetFraction = dir * (1f - inCell),
        frozenIndex = outgoing,
        frozenOffsetFraction = -dir * inCell,
        frozenVisible = true,
    )
}

/**
 * 吸附目标解析：与 AbyssLiquidMotion.endDrag 的 roundToInt 同一条判定线
 * （快甩不越档，N-UI-003 R05）。越界 fail-closed 钳到边界档。
 */
internal fun resolveNavCommitTarget(
    dragStartIndex: Int,
    r: Float,
    itemCount: Int,
): Int {
    val last = (itemCount - 1).coerceAtLeast(0)
    return (dragStartIndex + r.roundToInt()).coerceIn(0, last)
}

/**
 * 阻塞钳位：组合档偏移 c（committed − dragStart）下，把 P 夹回
 * 「几何 live == committed」的一致区间 —— 快照未就绪翻转被阻塞时页面
 * 停在该档回正中（阻塞帧与翻转帧几何相邻，位移差为 eps 级，不可感知）。
 */
internal fun clampNavProgressToCommitted(
    progress: Float,
    dragStartIndex: Int,
    committedIndex: Int,
): Float {
    val c = (committedIndex - dragStartIndex).toFloat()
    if (c == 0f) return 0f
    val eps = AbyssNavDragTokens.BLOCK_EPSILON_SLOTS
    return if (c > 0f) {
        progress.coerceIn(c - 1f + eps, c)
    } else {
        progress.coerceIn(c, c + 1f - eps)
    }
}

/** 离场冻结层（draw 阶段消费）：GraphicsLayer 记录 + 平移分数。 */
@Stable
class FrozenNavPage internal constructor(
    val index: Int,
    internal val layer: GraphicsLayer,
    val offsetFraction: Float,
)

/**
 * 底栏拖动换页同步器（N-UI-015）：把 [AbyssLiquidMotion]（液态透镜唯一
 * 运动源）的连续位置翻译成页面内容平移 —— 拖动 / 吸附全程页面位置 =
 * f(visualIndex)，与透镜逐帧锁步（零新增弹簧、零去同步）。
 *
 * 单活组合纪律（N-UI-003 R05 v2 三重契约的根治面）：
 *  - 拖动期任意时刻**只有一页**在组合（吸附目标页，AnimatedContent 单槽），
 *    离场页由拖动期间捕获的冻结层（GraphicsLayer 记录，零拷贝）承接 ——
 *    同键 SaveableStateProvider 并存的结构性来源被拆除（「首拖必崩」不可能复现）；
 *  - 入页从起就持有真实状态（组合即恢复），吸附落位零状态跳变；
 *  - 不经 movableContent、不经 holder 接力 —— autoKey 跨调用点不匹配的
 *    「预览层 vs AnimatedContent」路径根本不存在。
 *
 * 状态只在 draw / graphicsLayer 阶段被读（State<T> 暴露，组合树零感知），
 * 静止零 invalidate（对齐 AbyssLiquidMotion 纪律）。
 */
@Stable
class AbyssNavDragSync internal constructor(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val onCommit: (Int) -> Unit,
) {

    // ── 对外可观察面（draw / graphicsLayer 阶段读取）────────────────────
    /** 入页平移分数（× 内容宽 = translationX；0 = 回正中）。 */
    val liveOffsetFraction: State<Float>
        get() = liveOffsetState

    /** 离场冻结页（null = 静止档，零绘制）。 */
    val frozen: State<FrozenNavPage?>
        get() = frozenState

    /** 捕获纪元：宿主 draw 闸门读取 —— 置拍即触发一次重绘内记录。 */
    internal val captureEpoch: State<Int>
        get() = captureEpochState

    // ── 内部状态 ────────────────────────────────────────────────────────
    private val liveOffsetState = mutableStateOf(0f)
    private val frozenState = mutableStateOf<FrozenNavPage?>(null)
    private val captureEpochState = mutableStateOf(0)

    /** 透镜运动源（attach 后单订阅）。 */
    private var motion: AbyssLiquidMotion? = null
    private var observer: kotlinx.coroutines.Job? = null

    /** 动效总闸（MotionPolicy 口径）：关闭 = 逐字回退既有行为。 */
    private var enabled = true

    /** 手势基准（透镜起拖档）。 */
    private var dragStartIndex = 0
    private var itemCount = 1

    /** 当前组合档（吸附目标；翻转即提交路由）。 */
    private var committed = 0

    /** 在拍档（armed 档 == 组合档才可记录）。 */
    private var armedIndex = -1

    /** 拖动 / 吸附窗口（isDragging ∨ isSettling）：窗口内页面跟随 u。 */
    private var active = false

    /** 换页段进行中（离场位图可见）：续拖延续同一过渡段，不重锚。 */
    private var inFlight = false

    /**
     * 离场冻结层池（LRU + 起拖档钉住）：起拖档是段内反转唯一无法补拍的
     * 冻结层（非组合态不可记录），永不出队；翻转闸门只对组合中的页补拍。
     *
     * 层实例来自宿主组合期的 [rememberGraphicsLayer] 池（GraphicsLayer
     * 构造为 androidx 内部 —— 组合外不可创建）；池容量即缓存容量，
     * 空闲槽复用、LRU 逐出非起拖档，永不超池。
     */
    private val layers = LinkedHashMap<Int, GraphicsLayer>()
    private val freeLayers = ArrayDeque<GraphicsLayer>()
    private var layerPoolSealed = false

    /** 挂接透镜运动源（幂等；AbyssGlassBottomBar 装配期调用）。 */
    fun attach(motion: AbyssLiquidMotion) {
        if (this.motion === motion) return
        this.motion = motion
        observer?.cancel()
        observer = scope.launch {
            snapshotFlow {
                Triple(
                    motion.isDragging.value,
                    motion.isSettling.value,
                    motion.visualIndex.value,
                )
            }.collect { (dragging, settling, u) ->
                reduce(dragging, settling, u)
            }
        }
    }

    fun detach() {
        observer?.cancel()
        observer = null
        motion = null
        resetTo(committed)
    }

    /** 动效总闸（MotionPolicy 口径）；关闭即时回退既有行为（直切）。 */
    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!value) {
            motion?.cancelDrag()
            resetTo(committed)
        }
    }

    /**
     * 外部路由重锚（AbyssRoot 侧消费 tabIndex 变化）：
     *  - 自身翻转回声（selectedIndex == committed，拖动中 selectTab 的
     *    回写）：直接忽略 —— 翻转即拖动语义的一部分，不得自我取消；
     *  - 真外部变化（深链 / 页内入口 / 点击）落在拖动 / 吸附窗口内：
     *    透镜保守回位（cancelDrag），路由归外部目标 —— 点击 = 直切的
     *    既有契约（N-ANIM-003）不受影响；
     *  - 静止：纯重锚（下一手势从新档起跳）。
     */
    fun reanchor(selectedIndex: Int) {
        if (!enabled) return
        if (selectedIndex == committed) return
        if (active) {
            motion?.cancelDrag()
            return
        }
        if (!inFlight) resetTo(selectedIndex)
    }

    /**
     * 宿主组合期注入冻结层池（幂等；池容量 == BITMAP_CACHE_MAX_PAGES）。
     * 重复注入（宿主重建）只在池未封口时接受 —— 池实例随宿主生命周期。
     */
    internal fun provideLayers(pool: List<GraphicsLayer>) {
        if (layerPoolSealed || pool.isEmpty()) return
        freeLayers.clear()
        layers.clear()
        freeLayers.addAll(pool)
        layerPoolSealed = true
    }

    /**
     * 宿主 draw 闸门：置拍层（armed 档 == 当前组合档才有效）。
     * 槽位获取：已持有触尾（LRU）；空闲槽直取；满则逐出最旧非起拖档
     * —— 起拖档（段内反转唯一不可补拍位）钉住永不出队。
     */
    internal fun armedLayerForLive(): GraphicsLayer? {
        if (armedIndex < 0 || armedIndex != committed) return null
        layers.remove(armedIndex)?.let { held ->
            layers[armedIndex] = held
            return held
        }
        val layer = freeLayers.removeFirstOrNull()
            ?: layers.entries.firstOrNull { it.key != dragStartIndex }?.let { eldest ->
                layers.remove(eldest.key)
                eldest.value
            }
            ?: return null
        layers[armedIndex] = layer
        return layer
    }

    /** 宿主 draw 闸门回调：记录完成（槽位已在 armedLayerForLive 落定）。 */
    internal fun onRecorded() {
        if (armedIndex < 0) return
        armedIndex = -1
    }

    private fun armCapture(index: Int) {
        if (armedIndex == index) return
        if (layers.containsKey(index)) return
        armedIndex = index
        // 纪元递增：宿主 draw 闸门读取该 State —— 静止页也保证触发一次
        // 重绘完成记录（置拍不丢）
        captureEpochState.value += 1
    }

    private fun bitmapReady(index: Int): Boolean = layers.containsKey(index)

    private fun resetTo(index: Int) {
        dragStartIndex = index
        committed = index
        active = false
        inFlight = false
        armedIndex = -1
        recycleAllLayers()
        liveOffsetState.value = 0f
        frozenState.value = null
    }

    /** 全部指派层回空闲池（手势收口 / 重锚时复用，池实例不重建）。 */
    private fun recycleAllLayers() {
        freeLayers.addAll(layers.values)
        layers.clear()
    }

    /** 状态机主入口（observer 协程串行调用，主线程）。 */
    private fun reduce(dragging: Boolean, settling: Boolean, u: Float) {
        val m = motion ?: return
        if (!enabled) return
        itemCount = m.itemCount

        val nowActive = dragging || settling
        if (nowActive && !active) {
            // 手势起跳：上一过渡已收口才重锚；进行中（吸附被打断续拖）
            // 延续同一过渡段（dragStart / committed / 位图缓存不动）
            if (!inFlight) {
                dragStartIndex = u.roundToInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0))
                committed = dragStartIndex
                recycleAllLayers()
                armCapture(dragStartIndex)
            }
        }
        active = nowActive

        if (!nowActive) {
            // 吸附收口（endDrag 弹簧到位：u == 目标整数）→ 静止几何
            publishRest()
            return
        }

        val r = u - dragStartIndex
        val target = resolveNavCommitTarget(dragStartIndex, r, itemCount)

        // 槽位翻转（位图就绪闸）：步进提交；未就绪就地补拍 + 阻塞一帧
        //（阻塞帧停在组合档回正中，与翻转帧几何相邻，不可感知）
        var blocked = false
        while (committed != target) {
            if (!bitmapReady(committed)) {
                armCapture(committed)
                blocked = true
                break
            }
            committed += (target - committed).sign
            onCommit(committed)
        }

        // 快照预拍：透镜对齐槽心（u 过整数）且该档在组合 —— 为下一次
        // 翻转备好位图（极速甩动跳过时由阻塞路径按需补拍兜底）
        if (AbyssNavDragTokens.CAPTURE_PREARM_AT_ALIGNED &&
            !blocked && committed == u.roundToInt()
        ) {
            armCapture(committed)
        }

        val progress = resolveNavDragProgress(r)
        publish(
            if (blocked) clampNavProgressToCommitted(progress, dragStartIndex, committed)
            else progress,
        )
    }

    private fun publish(progress: Float) {
        val geometry = resolveNavPagerGeometry(progress, dragStartIndex, itemCount)
        inFlight = geometry.frozenVisible
        liveOffsetState.value = geometry.liveOffsetFraction
        if (geometry.frozenVisible) {
            // 不变式：换页段的离场档冻结层必在池（翻转闸门 / 预拍 / 起拖拍
            // 三路保证）；防御性缺位则隐藏（静止观感，绝不画错页）
            val layer = layers[geometry.frozenIndex]
            frozenState.value = if (layer != null) {
                FrozenNavPage(geometry.frozenIndex, layer, geometry.frozenOffsetFraction)
            } else {
                null
            }
        } else {
            frozenState.value = null
        }
    }

    private fun publishRest() {
        liveOffsetState.value = 0f
        inFlight = false
        frozenState.value = null
    }
}

/**
 * 拖动换页同步器工厂（状态提升：AbyssRoot 持有，底栏与页面宿主共享）。
 *
 * 参数同步不进 remember key（重建会丢拖动状态 —— FEAT-033 已登记教训）；
 * onCommit 经 rememberUpdatedState 承接最新回调身份。
 */
@Composable
fun rememberAbyssNavDragSync(
    enabled: Boolean,
    selectedIndex: Int,
    onCommit: (Int) -> Unit,
): AbyssNavDragSync {
    val scope = rememberCoroutineScope()
    val currentOnCommit by rememberUpdatedState(onCommit)
    val sync = remember(scope) {
        AbyssNavDragSync(scope) { index -> currentOnCommit(index) }
    }
    LaunchedEffect(enabled) { sync.setEnabled(enabled) }
    LaunchedEffect(selectedIndex) { sync.reanchor(selectedIndex) }
    return sync
}

/**
 * 拖动换页宿主修饰符：入页（吸附目标页）纯 draw-phase 平移 + 冻结层记录闸。
 *
 * 修饰符序（外 → 内）：graphicsLayer 平移在外、记录闸在内 —— 冻结层记录
 * 的是未平移内容（离场平移在覆盖层按 offsetFraction 独立叠加）。
 */
@Composable
fun Modifier.abyssNavPagerHost(sync: AbyssNavDragSync?): Modifier {
    if (sync == null) return this
    // 冻结层池：组合期经 rememberGraphicsLayer 创建（GraphicsLayer 构造
    // 为 androidx 内部，组合外不可建）；容量即 BITMAP_CACHE_MAX_PAGES
    //（repeat 为 inline —— 组合上下文经内联传导到 lambda 体）。
    val layerPool = mutableListOf<GraphicsLayer>()
    repeat(AbyssNavDragTokens.BITMAP_CACHE_MAX_PAGES) {
        layerPool.add(rememberGraphicsLayer())
    }
    sync.provideLayers(layerPool)
    return this
        .graphicsLayer {
            translationX = sync.liveOffsetFraction.value * size.width
        }
        .drawWithCache {
            onDrawWithContent {
                // 纪元读取：置拍即失效重绘（保证静止页也能完成一次记录）
                val epoch = sync.captureEpoch.value
                val armed = sync.armedLayerForLive()
                if (epoch >= 0 && armed != null) {
                    armed.record(
                        density = this,
                        layoutDirection = this.layoutDirection,
                        size = size.toIntSize(),
                    ) {
                        this@onDrawWithContent.drawContent()
                    }
                    sync.onRecorded()
                }
                drawContent()
            }
        }
}

/**
 * 离场冻结页覆盖层：与宿主同构的 draw-phase 冻结层平移（drawLayer
 * 直接绘制 GraphicsLayer 记录 —— 零位图拷贝 / 零转换）。
 * 静止态零绘制（drawBehind 提前返回，零 invalidate 负担）。
 */
@Composable
fun AbyssNavPagerOverlay(sync: AbyssNavDragSync?, modifier: Modifier = Modifier) {
    if (sync == null) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val frozen = sync.frozen.value ?: return@drawBehind
                translate(left = frozen.offsetFraction * size.width) {
                    drawLayer(frozen.layer)
                }
            },
    )
}

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-015 · 预览（几何演示：双页平铺 / 意图区钳位 / 吸附对齐）
// ═══════════════════════════════════════════════════════════════════════

/**
 * 几何演示窗（@Preview 载体）：给定进度 P 展示入页 / 离场双页平铺 ——
 * 纯几何函数 [resolveNavPagerGeometry] 的可视化（token 层内自证）。
 */
@Composable
private fun NavDragGeometryDemoPane(progress: Float) {
    val geometry = remember(progress) {
        resolveNavPagerGeometry(progress, dragStartIndex = 1, itemCount = 5)
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 离场页（位图承接侧）
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = geometry.frozenOffsetFraction * size.width }
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "离场档 ${geometry.frozenIndex}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 入页（组合侧）
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = geometry.liveOffsetFraction * size.width }
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "组合档 ${geometry.liveIndex}",
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Preview(name = "N-UI-015 · 换页中（P=0.35 双页平铺）", showBackground = true)
@Composable
private fun NavDragGeometryMidTransitionPreview() {
    NavDragGeometryDemoPane(progress = 0.35f)
}

@Preview(name = "N-UI-015 · 意图区（P=0 静止档）", showBackground = true)
@Composable
private fun NavDragGeometryRestPreview() {
    NavDragGeometryDemoPane(progress = 0f)
}

/** 全循环演示：意图区 → 跟手 → 回正（预览交互态下可动画循环）。 */
@Preview(name = "N-UI-015 · 全循环（意图区→跟手→回正）", showBackground = true)
@Composable
private fun NavDragGeometryCyclePreview() {
    val cycle = rememberInfiniteTransition(label = "abyss_nav_drag_cycle")
    val r by cycle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "abyss_nav_drag_r",
    )
    NavDragGeometryDemoPane(progress = resolveNavDragProgress(r))
}
