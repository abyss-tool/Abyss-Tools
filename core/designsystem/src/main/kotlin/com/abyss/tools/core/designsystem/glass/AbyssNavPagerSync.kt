package com.abyss.tools.core.designsystem.glass

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * N-UI-016 · 底栏拖动换页连续画布 —— Design Token（abyss-nav-pager-v1）。
 *
 * 动效参数单一事实源（DC-020 / M3E 纪律）：业务侧（:app）零硬编码时长 /
 * 阈值 / 阻尼。吸附弹簧与液态透镜 leadSpring 同参（resolveLeadSpring）——
 * 页面与透镜同一轨迹收敛；拖动跟随本身无动画（dispatchRawDelta 同帧应用），
 * 全程零弹簧介入、零分段。
 */
object AbyssNavPagerTokens {

    const val CONTRACT_VERSION: String = "abyss-nav-pager-v1"

    /**
     * 邻档预组合数（页）：拖动 / 吸附全程相邻页常驻布局与渲染 —— 画布
     * 进入段零组合跳变。对齐分页过渡壳（N-UI-004 VP2 offscreenPageLimit=1）
     * 的既有裁决；代价 = 邻档组合期效果随组合运行（如插件索引预取），
     * 与 VP2 壳同口径（规格 §6 行为差异登记）。
     */
    const val BEYOND_VIEWPORT_PAGE_COUNT: Int = 1

    /**
     * 惯性外推时间窗（秒）：松手速度 × 该窗 = 外推位移，round 出吸附目标。
     */
    const val FLING_PREDICTION_S: Float = 0.25f

    /**
     * 快甩越档上限（页）：惯性外推至多越过最近档一页 —— 松手快甩不失控
     * 长滑（阈值吸附的稳定性边界）。
     */
    const val FLING_MAX_ADVANCE_PAGES: Int = 1

    /** 底栏拖动速度采样窗（毫秒）：滑动平均测速的回看窗口。 */
    const val DRAG_VELOCITY_WINDOW_MS: Long = 100L

    /** 启动期校验：返回全部违规项；空列表 = 契约有效（fail-closed 同构）。 */
    fun validate(): List<String> = buildList {
        fun check(name: String, ok: Boolean) { if (!ok) add(name) }
        check("BEYOND_VIEWPORT_PAGE_COUNT", BEYOND_VIEWPORT_PAGE_COUNT in 0..2)
        check("FLING_PREDICTION_S", FLING_PREDICTION_S > 0f && FLING_PREDICTION_S <= 1f)
        check("FLING_MAX_ADVANCE_PAGES", FLING_MAX_ADVANCE_PAGES >= 1)
        check("DRAG_VELOCITY_WINDOW_MS", DRAG_VELOCITY_WINDOW_MS in 10L..500L)
    }
}

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-016 · 纯函数面（单测锚点：AbyssNavPagerSyncTest）
// ═══════════════════════════════════════════════════════════════════════

/** 底栏拖动测速：回看窗内滑动平均（纯类，单测锚点）。 */
internal class BarDragVelocityTracker(private val windowMs: Long) {

    private val samples = ArrayDeque<Pair<Long, Float>>() // (t, x) 累计位置

    fun reset() = samples.clear()

    /** 采样：x 为底栏坐标系累计横坐标（px）。 */
    fun add(timeMs: Long, xPx: Float) {
        samples.addLast(timeMs to xPx)
        // 回看窗外样本出队（同帧时间戳只保留最新，防零除）
        while (samples.size > 2 && timeMs - samples.first().first > windowMs) {
            samples.removeFirst()
        }
    }

    /** 平均速度（px/ms；正 = 手指向右 = 摄像头右移 = forward）。 */
    fun velocityPxPerMs(): Float {
        val first = samples.firstOrNull() ?: return 0f
        val last = samples.lastOrNull() ?: return 0f
        val dt = last.first - first.first
        if (dt <= 0L) return 0f
        return (last.second - first.second) / dt
    }
}

/**
 * 松手目标解析（N-UI-016 v2）：拖动窗口内挂起的外部目标优先（深链 /
 * 页内入口不丢失），否则惯性外推吸附目标。
 */
internal fun resolveDragEndTarget(
    pendingExternalTarget: Int?,
    positionPages: Float,
    velocityPagesPerS: Float,
    pageCount: Int,
): Int = pendingExternalTarget
    ?: resolvePagerSettleTarget(positionPages, velocityPagesPerS, pageCount)

/**
 * 吸附目标解析：位置 + 速度 → 外推 coasted → round → 越档上限钳制 →
 * 画布边界钳制。速度正 = forward（页索引增大方向）。
 */
internal fun resolvePagerSettleTarget(
    positionPages: Float,
    velocityPagesPerS: Float,
    pageCount: Int,
): Int {
    val last = (pageCount - 1).coerceAtLeast(0)
    val nearest = positionPages.roundToInt()
    val coasted =
        positionPages + velocityPagesPerS * AbyssNavPagerTokens.FLING_PREDICTION_S
    val advanced = coasted.roundToInt().coerceIn(
        nearest - AbyssNavPagerTokens.FLING_MAX_ADVANCE_PAGES,
        nearest + AbyssNavPagerTokens.FLING_MAX_ADVANCE_PAGES,
    )
    return advanced.coerceIn(0, last)
}

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-016 · 底栏 ↔ 连续画布同步器
// ═══════════════════════════════════════════════════════════════════════

/**
 * 底栏拖动换页同步器（N-UI-016）：HorizontalPager 连续画布的**唯一进度
 * 事实源** —— 底栏拖动、画布直滑、图标点按、外部路由（深链 / 页内入口）
 * 四路输入全部经 [pagerState] 汇流，透镜与页面自此共享同一连续位置：
 *
 * ```
 * 底栏拖动 ──dispatchRawDelta──▶ PagerState ◀── 画布原生手势（直滑）
 *                                  │  ├─ 位置流 → AbyssLiquidMotion.drivePosition（透镜）
 *                                  │  └─ settledPage 流 → onTabSettled（路由提交）
 * 图标点按 / 外部路由 ──animateScrollToPage──▶ PagerState
 * ```
 *
 * 摄像头语义：底栏手指右移 = 透镜右移 = 画布向前（页索引增大）—— 画布
 * 直滑与底栏拖动在同一镜头方向上严格一致（finger-left-on-content ≡
 * finger-right-on-bar = next）。拖动跟随 `dispatchRawDelta` 同帧应用，
 * 零协程延迟、零弹簧介入 —— 全程连续，无分段 / 无吸附打断跟手。
 *
 * 惯性：松手速度经 [BarDragVelocityTracker]（回看窗滑动平均）测得，
 * [resolvePagerSettleTarget] 外推出目标（越档上限钳制），吸附动画与
 * 液态透镜 leadSpring 同参 —— 页面与透镜同轨迹收敛（逐帧锁步）。
 *
 * 动效总闸（MotionPolicy 口径）：关闭 = 直切回退（scrollToPage / 点击
 * 即落位 / 画布直滑禁用）—— 既有行为逐字保留。
 */
@Stable
class AbyssNavPagerSync internal constructor(
    /** 连续画布滚动状态（唯一进度事实源；宿主经 [AbyssNavPagerCanvas] 消费）。 */
    internal val pagerState: PagerState,
    private val scope: CoroutineScope,
    private val onTabSettled: (Int) -> Unit,
    private val bounce: Boolean = false,
) {

    /** 画布直滑开关（总闸口径；底栏拖动经自身 enabled 门控）。 */
    internal val userScrollEnabled: State<Boolean>
        get() = scrollEnabledState

    private val scrollEnabledState = mutableStateOf(true)

    /**
     * 连续画布位置（页索引 + 页内偏移，0..pageCount−1）—— 实验栏液滴自有动效模型
     * （LG-NAV-002 LiquidDropMotion）的位置源；与旧透镜的 [attach] 管线互不影响。
     */
    val pagerPosition: State<Float> = derivedStateOf {
        pagerState.currentPage + pagerState.currentPageOffsetFraction
    }

    private var enabled = true
    private var motion: AbyssLiquidMotion? = null
    private var positionJob: Job? = null
    private var settleJob: Job? = null

    /**
     * 底栏拖动窗口标志（snapshot 可观察 —— 提交流据此门控）。
     *
     * N-UI-016 v2 手势锁死根治：dispatchRawDelta 不建 scroll session
     * （isScrollInProgress 恒 false）→ 拖动中 settledPage == currentPage，
     * 跨页中点即翻转 → v1 的提交流中途 selectTab → 外部选择观察者误杀
     * 活跃手势（dragging 置空后增量全部空转 = 只能拖一次）。v2：提交流
     * 只在静止窗口（非拖动 ∧ 非滚动）收口，拖动全程零提交零路由扰动。
     */
    private val draggingState = mutableStateOf(false)
    private val dragging: Boolean get() = draggingState.value

    /** 拖动窗口内挂起的外部目标（深链/页内入口）：松手收口后应用，不抢占手势。 */
    private var pendingExternalTarget: Int? = null

    /** 底栏槽宽（px；1 槽 = 1 页的归一基准）。 */
    private var barStridePx = 0f

    /** 画布页宽（px；PagerState.pageSize 为 androidx internal —— 画布自测宽上报）。 */
    private var pagerWidthPx = 0f

    private val velocity = BarDragVelocityTracker(AbyssNavPagerTokens.DRAG_VELOCITY_WINDOW_MS)

    init {
        // 落位提交单点（点按 / 拖动 / 直滑 / 外部路由四路收敛后的唯一提交
        // 口）—— **只在静止窗口收口**（N-UI-016 v2）：拖动中（dispatchRawDelta
        // 无 scroll session，settledPage 随最近档中途翻转）与滚动中（动画 /
        // 直滑未收敛）一律不提交，杜绝中途路由扰动误杀活跃手势。
        scope.launch {
            snapshotFlow {
                if (draggingState.value || pagerState.isScrollInProgress) {
                    null
                } else {
                    pagerState.settledPage
                }
            }.collect { page ->
                if (page != null) onTabSettled(page)
            }
        }
    }

    /** 挂接液态透镜（幂等）：画布位置流 → 透镜前缘（外部驱动模式）。 */
    fun attach(motion: AbyssLiquidMotion) {
        if (this.motion === motion) return
        this.motion = motion
        motion.externalDriven = true
        positionJob?.cancel()
        positionJob = scope.launch {
            snapshotFlow {
                pagerState.currentPage + pagerState.currentPageOffsetFraction
            }.collect { position ->
                motion.drivePosition(position)
            }
        }
    }

    fun detach() {
        positionJob?.cancel()
        positionJob = null
        settleJob?.cancel()
        settleJob = null
        motion?.externalDriven = false
        motion = null
    }

    /** 动效总闸：关闭即时直切回退（画布禁直滑 + 吸附落位 + 窗口复位）。 */
    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        scrollEnabledState.value = value
        if (!value) {
            draggingState.value = false
            pendingExternalTarget = null
            settleJob?.cancel()
            settleJob = scope.launch { pagerState.scrollToPage(pagerState.currentPage) }
        }
    }

    /** 底栏槽宽上报（AbyssGlassBottomBar 布局后调用；0 = 未量得，拖动空转）。 */
    fun onBarStrideMeasured(stridePx: Float) {
        barStridePx = stridePx
    }

    /** 画布页宽上报（AbyssNavPagerCanvas 布局后调用；PageSize.Fill = 容器宽）。 */
    fun onPagerWidthMeasured(widthPx: Int) {
        pagerWidthPx = widthPx.toFloat()
    }

    /**
     * 底栏拖动起跳（摄像头开镜：吸附动画让位，透镜按压起效）。
     * 幂等重臂 —— 上一手势若因异常未走 End/Cancel 收口，此处自愈复位
     *（拖动窗口 / 测速 / 吸附残留全部重置，绝不锁死）。
     */
    fun onBarDragStart() {
        if (!enabled) return
        draggingState.value = true
        pendingExternalTarget = null
        velocity.reset()
        settleJob?.cancel()
        settleJob = null
        motion?.onPress()
    }

    /**
     * 底栏拖动增量（px）：同帧 dispatchRawDelta —— 底栏一槽 = 画布一页，
     * 1:1（归一）连续平移，无弹簧、无分段、无吸附打断。
     */
    fun onBarDragDelta(dragAmountPx: Float, positionXPx: Float, timeMs: Long) {
        if (!enabled || !draggingState.value) return
        velocity.add(timeMs, positionXPx)
        if (barStridePx <= 0f || pagerWidthPx <= 0f) return
        val deltaPages = dragAmountPx / barStridePx
        pagerState.dispatchRawDelta(deltaPages * pagerWidthPx)
    }

    /**
     * 底栏松手：惯性外推 → 阈值吸附（与透镜同弹簧，逐帧锁步收敛）。
     * 拖动窗口内挂起的外部目标优先（深链/页内入口不丢失）；落位后静止
     * 窗口提交收口，拖动窗口即刻恢复可拖（下一手势零等待）。
     */
    fun onBarDragEnd() {
        if (!enabled || !draggingState.value) return
        draggingState.value = false
        motion?.releasePress()
        val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
        val velocityPagesPerS =
            (velocity.velocityPxPerMs() * 1000f) / barStridePx.coerceAtLeast(1f)
        animateSettle(
            resolveDragEndTarget(
                pendingExternalTarget = pendingExternalTarget,
                positionPages = position,
                velocityPagesPerS = velocityPagesPerS,
                pageCount = pagerState.pageCount,
            ),
        )
        pendingExternalTarget = null
    }

    /** 底栏手势被打断：保守平滑回最近档（挂起目标优先；静止窗口收口提交）。 */
    fun onBarDragCancel() {
        if (!enabled || !draggingState.value) return
        draggingState.value = false
        motion?.releasePress()
        val nearest =
            (pagerState.currentPage + pagerState.currentPageOffsetFraction).roundToInt()
                .coerceIn(0, (pagerState.pageCount - 1).coerceAtLeast(0))
        animateSettle(pendingExternalTarget ?: nearest)
        pendingExternalTarget = null
    }

    /** 图标点按：连续平移动画过渡（总闸关闭 = 直落位），不瞬切。 */
    fun onTabClick(index: Int) {
        if (!inCanvasRange(index)) return
        if (enabled) {
            animateSettle(index)
        } else {
            scope.launch { pagerState.scrollToPage(index) }
        }
    }

    /**
     * 外部路由选择（深链 / 页内入口 / rail·HUD 点按 → selectTab 回声）：
     *  - 拖动窗口内**挂起**（N-UI-016 v2：不抢占 —— v1 就地终止手势是
     *    锁死根因的第二半，深链/页内入口改为松手收口后应用，不丢失）；
     *  - 画布外索引（如 Anur 隐藏档）忽略；
     *  - settledPage 相同且静止 = 提交回声，直返；动画在途目标相同直返；
     *  - 其余连续滑向目标（总闸关闭直切）。
     */
    fun onExternalTabSelected(index: Int) {
        if (!inCanvasRange(index)) return
        if (draggingState.value) {
            pendingExternalTarget = index
            return
        }
        if (pagerState.settledPage == index && !pagerState.isScrollInProgress) return
        if (pagerState.targetPage == index && pagerState.isScrollInProgress) return
        if (enabled) {
            animateSettle(index)
        } else {
            scope.launch { pagerState.scrollToPage(index) }
        }
    }

    private fun inCanvasRange(index: Int): Boolean =
        index in 0 until pagerState.pageCount

    private fun animateSettle(target: Int) {
        settleJob?.cancel()
        val lead = resolveLeadSpring(bounce)
        settleJob = scope.launch {
            pagerState.animateScrollToPage(
                page = target,
                pageOffsetFraction = 0f,
                // 与液态透镜 leadSpring 同参 —— 页面与透镜同轨迹收敛（锁步）
                animationSpec = spring(
                    dampingRatio = lead.damping,
                    stiffness = lead.stiffness,
                ),
            )
        }
    }
}

/**
 * 同步器工厂（状态提升：AbyssRoot 持有，底栏与画布宿主共享）。
 *
 * PagerState 用普通 remember 构造（非 rememberSaveable）：同步器随画布
 * 可见性（顶层 ↔ 详情 / Anur）创建与销毁 —— 重建时按当时 tab 落位，
 * 杜绝陈旧恢复错位；页内滚动位置经 stateHolder 键控组合原位恢复（N-UI-003
 * R05 v2 纪律），不受画布重建影响。
 */
@Composable
fun rememberAbyssNavPagerSync(
    enabled: Boolean,
    initialPage: Int,
    pageCount: Int,
    selectedIndex: Int,
    bounce: Boolean = false,
    onTabSettled: (Int) -> Unit,
): AbyssNavPagerSync {
    val scope = rememberCoroutineScope()
    val currentOnTabSettled by rememberUpdatedState(onTabSettled)
    val sync = remember(scope, pageCount) {
        AbyssNavPagerSync(
            pagerState = PagerState(
                currentPage = initialPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
                pageCount = { pageCount },
            ),
            scope = scope,
            onTabSettled = { page -> currentOnTabSettled(page) },
            bounce = bounce,
        )
    }
    LaunchedEffect(enabled) { sync.setEnabled(enabled) }
    LaunchedEffect(selectedIndex) { sync.onExternalTabSelected(selectedIndex) }
    return sync
}

/**
 * 连续画布宿主：HorizontalPager 承载全部 tab 根 —— 四页同框常驻布局，
 * 拖动 / 吸附全程相邻页连续渲染（BEYOND_VIEWPORT_PAGE_COUNT 预组合）。
 * key 用 tab 根 stateKey（稳定页键，滚动位置与保存态按屏恢复）。
 */
@Composable
fun AbyssNavPagerCanvas(
    sync: AbyssNavPagerSync?,
    modifier: Modifier = Modifier,
    key: (page: Int) -> Any,
    pageContent: @Composable (page: Int) -> Unit,
) {
    if (sync == null) return
    HorizontalPager(
        state = sync.pagerState,
        modifier = modifier
            .fillMaxSize()
            // PageSize.Fill = 页宽即容器宽（PagerState.pageSize 为 androidx
            // internal，画布自测宽上报 —— 同步器换算 1:1 平移用）
            .onGloballyPositioned { sync.onPagerWidthMeasured(it.size.width) },
        beyondViewportPageCount = AbyssNavPagerTokens.BEYOND_VIEWPORT_PAGE_COUNT,
        userScrollEnabled = sync.userScrollEnabled.value,
        key = key,
    ) { page ->
        pageContent(page)
    }
}

// ═══════════════════════════════════════════════════════════════════════
//  N-UI-016 · 预览（连续画布几何 / 常驻邻档）
// ═══════════════════════════════════════════════════════════════════════

@Preview(name = "N-UI-016 · 连续画布（第 2 档常驻邻档）", showBackground = true)
@Composable
private fun AbyssNavPagerCanvasPreview() {
    androidx.compose.material3.MaterialTheme {
        val sync = rememberAbyssNavPagerSync(
            enabled = true,
            initialPage = 1,
            pageCount = 4,
            selectedIndex = 1,
            onTabSettled = {},
        )
        AbyssNavPagerCanvas(
            sync = sync,
            key = { page -> "preview-page-$page" },
        ) { page ->
            androidx.compose.foundation.layout.Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        when (page) {
                            0 -> androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer
                            1 -> androidx.compose.material3.MaterialTheme.colorScheme.surface
                            2 -> androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant
                            else -> androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer
                        },
                    ),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                androidx.compose.material3.Text(text = "画布第 ${page + 1} 页")
            }
        }
    }
}
