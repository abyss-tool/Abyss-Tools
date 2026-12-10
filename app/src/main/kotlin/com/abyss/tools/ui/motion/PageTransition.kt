package com.abyss.tools.ui.motion

import android.graphics.Bitmap
import android.graphics.Camera
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import com.abyss.tools.core.common.PageTransitionMath
import com.abyss.tools.core.common.PageTransitionStyle
import com.abyss.tools.core.appearance.StackBlurKernel
import com.abyss.tools.core.designsystem.glass.NavDragState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * N-ANIM-003 · 六种换页动效覆盖层（TAB 切换 / 底栏拖动专用）。
 *
 * ## 架构裁决（§3.3 快照覆盖层，取代双页实时组合）
 *
 * #231 换页直切收口的根因之一是「转场期双页并存」：AnimatedContent
 * 转场让新旧两页同帧组合，半透容器透出背景成重影。本覆盖层反其道：
 *  - **同一时刻有且只有一页活组合**（AnimatedContent 恒 `None/None`
 *    直切，语义不动）；
 *  - 旧页在提交路由**前**由 [Modifier.pageTransitionCapture] 录成位图
 *    （GraphicsLayer.record，一帧成本）；新页在提交**后**一帧内补录；
 *  - 覆盖层 [PageTransitionOverlay] 只画两张位图 + 按样式施加变换，
 *    绘制期间压住活页（suppressContent）—— 背景平面（应用内壁纸 /
 *    动态背景 / 系统透传）在下层照常实时渲染，不参与快照；
 *  - 双页实时组合（N-UI-003 R05 三重契约证死）、转场期半透双页透叠
 *    （#231「重影」）均无复发面。
 *
 * ## 硬约束
 *
 *  - 参数单一事实源：动画 spec 由 `MaterialTheme.motionScheme` 供给
 *    （装配期传入），本文件零 tween/spring 字面量（motion_transition_lint
 *    M4 扫描面含本文件）；
 *  - 3D / 波浪类双页有同帧并存区域 —— 每页先铺不透明背板（主题底色，
 *    组合期注入 draw）再画内容（#231 二级界面不透明语义同构），
 *    半透页永不裸叠；
 *  - REDUCED（系统移除动画 / Mono / SafeMode / LowRam）→ 一切直切，
 *    覆盖层零激活（enabled 装配期判定，N-ANIM-002 FR-002 纪律）；
 *  - 拖动跟手：拖动期进度 = |连续索引 − 起拖档|（NavDragState draw
 *    阶段读，零重组纪律）；松手吸附 / 取消由液滴收敛曲线自然驱动，
 *    `endDrag → onSelect` 提交路由后播入页动画；
 *  - 位图生命周期 = 转场生命周期：入场动画结束即清空引用（一个转场
 *    至多两张全屏位图 + 玻璃窗两张 1/8 模糊副本，短命对象交 GC）。
 */

/** 转场阶段（覆盖层与压页的语义状态机；任何翻转伴随一次快照态写入驱动重绘）。 */
internal enum class PagePhase {
    /** 静止：覆盖层不绘制、活页正常直画（含一切 PUSH/POP）。 */
    IDLE,

    /** 采集中（旧页位图未就绪）：覆盖层尚未接管。 */
    PREP,

    /** 覆盖层已接管：拖动跟手（连续索引驱动）或提交前保持（旧页静帧）。 */
    OUT,

    /** 入页动画：新页位图就绪，progress 0→1（旧页按 oldAnimates 同步或冻结）。 */
    PLAY,
}

/** 覆盖层运行时状态（全部短命运行态，零 rememberSaveable、零序列化）。 */
internal class PageTransitionState {
    /** 装配期写入：MotionPolicy FULL 才激活（REDUCED 一切直切）。 */
    var enabled: Boolean by mutableStateOf(true)
        internal set

    /** 装配期写入：用户样式偏好（转场会话开始时定格使用）。 */
    var stylePref: PageTransitionStyle by mutableStateOf(PageTransitionStyle.CLASSIC_SMOOTH)
        internal set

    /** 装配期写入：motionScheme spec（参数单一事实源）。 */
    var spec: AnimationSpec<Float> by mutableStateOf(snap())
        internal set

    /** 背板色（组合期读主题注入 draw —— draw 阶段不读 MaterialTheme；默认值于首次组合的 SideEffect 即被覆盖，仅类型占位）。 */
    var backingColor: Color by mutableStateOf(Color.Black)
        internal set

    /** 覆盖层可见（draw 读；phase != IDLE 即真）。 */
    var visible: Boolean by mutableStateOf(false)
        internal set

    /** 压住活页直画（采集仍允许 —— record 不上屏）。 */
    var suppressContent: Boolean by mutableStateOf(false)
        internal set

    /** draw 读：本帧是否要录位图（只由当前页节点消费，录毕即复位）。 */
    var captureWanted: Boolean by mutableStateOf(false)
        internal set

    /** 采集握手纪元：请求自增 / draw 端回执对齐（防读到陈旧层）。 */
    var captureRequestEpoch: Int = 0
        internal set
    var captureDoneEpoch: Int by mutableIntStateOf(0)
        internal set

    /** 当前阶段。 */
    var phase: PagePhase = PagePhase.IDLE
        internal set

    /** 本次转场会话定格的样式 / 方向（会话内不变，避免中途跳变）。 */
    var style: PageTransitionStyle = PageTransitionStyle.CLASSIC_SMOOTH
        internal set
    var forward: Boolean = true
        internal set

    /** OUT 阶段进度：拖动会话由连续索引实时驱动；点按保持 = 0f；拖动提交后 = 1f。 */
    var outHoldF: Float = 0f
        internal set

    /** 旧页 / 新页位图（玻璃窗附 1/8 预模糊副本；转场结束即清空）。 */
    var oldBitmap: ImageBitmap? = null
        internal set
    var newBitmap: ImageBitmap? = null
        internal set
    var oldBlur: ImageBitmap? = null
        internal set
    var newBlur: ImageBitmap? = null
        internal set

    /** 拖动态（快照引用：起拖 / 拖动布尔翻转发 snapshotFlow）。 */
    var drag: NavDragState? by mutableStateOf(null)
        internal set

    /** OUT 阶段进度由连续索引驱动（拖动跟手）。 */
    var dragDriven: Boolean = false
        internal set

    /** 点按路径：旧页与新页同进度对向动画；拖动提交路径：旧页冻结、只播新页。 */
    var oldAnimates: Boolean = false
        internal set

    /** 入页动画进度（Animatable 背书，draw 读）。 */
    val progress = Animatable(1f)

    /** 主会话协程（新请求抵达即取消旧会话 —— 快速连点安全收口）。 */
    var job: Job? = null
}

/** 装配期创建：覆盖层状态 + 拖动观察 + 壳接线面。 */
@Composable
fun rememberPageTransition(
    enabled: Boolean,
    style: PageTransitionStyle,
    spec: AnimationSpec<Float>,
): PageTransitionHandle {
    val state = remember { PageTransitionState() }
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()

    // 组合期读主题（@Composable getter 只能在组合期调用），经 SideEffect 写入
    // draw 消费态 —— 覆盖层 draw 阶段零 MaterialTheme 依赖。
    val themeBacking = androidx.compose.material3.MaterialTheme.colorScheme.background
    SideEffect {
        state.enabled = enabled
        state.stylePref = style
        state.spec = spec
        state.backingColor = themeBacking
    }

    // 拖动会话观察：起拖建会话、松手收敛后无提交即回位释放。
    LaunchedEffect(state) {
        snapshotFlow {
            val d = state.drag ?: return@snapshotFlow null
            Triple(d, d.dragging, d.settling)
        }.collect { triple ->
            if (triple == null) return@collect
            val drag = triple.first
            val dragging = triple.second
            val settling = triple.third
            if (dragging && state.phase == PagePhase.IDLE && state.enabled) {
                startDragSession(state, scope, layer)
            } else if (!dragging && !settling && state.phase == PagePhase.OUT && state.dragDriven) {
                // 取消判定带两帧宽限：液滴 endDrag 收敛在即，若紧随
                // onSelect 提交（phase 离开 OUT / dragDriven 翻 false），
                // 本次检查自然落空；真取消则回位释放（f≈0 时位图与
                // 活页逐像素一致，零跳变）。
                scope.launch {
                    withFrameNanos { }
                    withFrameNanos { }
                    if (state.phase == PagePhase.OUT && state.dragDriven &&
                        !drag.dragging && !drag.settling
                    ) {
                        resetIdle(state)
                    }
                }
            }
        }
    }

    return remember { PageTransitionHandle(state, scope, layer) }
}

/** 壳接线面（AbyssRoot 消费）。 */
class PageTransitionHandle internal constructor(
    internal val state: PageTransitionState,
    internal val scope: CoroutineScope,
    internal val layer: GraphicsLayer,
) {
    /** 底栏拖动态上抛（bar 每次组合上抛一次实例，恒定引用）。 */
    fun attachNavDrag(drag: NavDragState?) {
        state.drag = drag
    }

    /**
     * TAB 提交入口（底栏点按 / 拖动吸附收尾 / rail 点按共用）：
     * `commit` = `backStack.selectTab(target)`（覆盖层在提交前录旧页、
     * 提交后一帧补录新页）。目标与当前同 tab → 直提（零幽灵转场）；
     * REDUCED → 直提。
     */
    fun switchTab(target: Int, currentIndex: Int, commit: () -> Unit) {
        if (target == currentIndex) {
            commit()
            return
        }
        if (!state.enabled) {
            commit()
            return
        }
        state.job?.cancel()
        val fromDrag = state.phase == PagePhase.OUT && state.dragDriven
        state.job = scope.launch {
            state.style = state.stylePref
            state.forward = target > currentIndex
            if (fromDrag) {
                // 拖动提交：旧页位图已就绪、覆盖层在位 —— 冻结在完全离场位，
                // 提交后补录新页再播入页动画。
                state.dragDriven = false
                state.outHoldF = 1f
                state.oldAnimates = false
                state.phase = PagePhase.OUT
                commit()
                if (!captureNew(state, layer)) {
                    resetIdle(state)
                    return@launch
                }
            } else {
                // 点按路径：取消任何在途会话，采旧 → 保持旧页静帧 → 提交 → 补采新。
                resetIdle(state)
                state.phase = PagePhase.PREP
                // BUG 修复（换页动效无法使用）：采集修饰符以 `visible` 为第一道
                // 门控（IDLE 快路径原样直画），而旧实现先采集、后置 visible ——
                // captureWanted 永远等不到 draw 端回执，六帧超时后一律退化成
                // 直切，六种样式全部「选了没反应」。必须先让覆盖层进入接管态
                // （visible=true）再请求采集；采集失败由 resetIdle 收口回直切。
                state.visible = true
                if (!captureOld(state, layer)) {
                    resetIdle(state)
                    commit()
                    return@launch
                }
                state.outHoldF = 0f
                state.phase = PagePhase.OUT
                state.suppressContent = true
                commit()
                if (!captureNew(state, layer)) {
                    resetIdle(state)
                    return@launch
                }
                state.oldAnimates = true
            }
            // 入页动画：motionScheme spec 单一来源（过冲回弹由数学收口）。
            state.phase = PagePhase.PLAY
            state.progress.snapTo(0f)
            state.progress.animateTo(1f, state.spec)
            resetIdle(state)
        }
    }
}

/** 拖动会话：起拖即采旧页，OUT 阶段由连续索引驱动出页变换。 */
private fun startDragSession(
    state: PageTransitionState,
    scope: CoroutineScope,
    layer: GraphicsLayer,
) {
    state.job?.cancel()
    state.job = scope.launch {
        state.style = state.stylePref
        state.phase = PagePhase.PREP
        // BUG 修复（换页动效无法使用）：与点按路径同因 —— 采集前必须先让
        // 覆盖层 visible=true，否则 pageTransitionCapture 走 IDLE 快路径，
        // 永不回执采集纪元。拖动会话同样先接管、失败 resetIdle 回位。
        state.visible = true
        if (!captureOld(state, layer)) {
            resetIdle(state)
            return@launch
        }
        state.dragDriven = true
        state.oldAnimates = false
        state.forward = true
        state.phase = PagePhase.OUT
        state.suppressContent = true
        // 拖动会话不设主动画：进度恒由 NavDragState.continuousIndex 驱动，
        // 松手取消 = 液滴回位曲线自然带回 f→0；吸附提交走 switchTab。
    }
}

/** 采旧页（提交路由前 / 起拖时调用；失败即放弃覆盖层走直切）。 */
private suspend fun captureOld(state: PageTransitionState, layer: GraphicsLayer): Boolean {
    val ok = captureInto(state, layer) { state.oldBitmap = it }
    state.oldBlur = if (ok && state.style == PageTransitionStyle.GLASS) {
        blurVariant(state.oldBitmap)
    } else {
        null
    }
    return ok
}

/** 采新页（提交路由后调用；新页活组合在压页状态下录一帧）。 */
private suspend fun captureNew(state: PageTransitionState, layer: GraphicsLayer): Boolean {
    val ok = captureInto(state, layer) { state.newBitmap = it }
    state.newBlur = if (ok && state.style == PageTransitionStyle.GLASS) {
        blurVariant(state.newBitmap)
    } else {
        null
    }
    return ok
}

/**
 * 位图采集：请求 → 等帧 → draw 端回执对齐 → 读层。六帧超时
 * fail-safe 放弃（覆盖层不激活，外观退化为直切 —— 动效绝不能
 * 成为故障源）。
 */
private suspend fun captureInto(
    state: PageTransitionState,
    layer: GraphicsLayer,
    assign: (ImageBitmap) -> Unit,
): Boolean {
    state.captureRequestEpoch += 1
    val epoch = state.captureRequestEpoch
    state.captureWanted = true
    // 等帧直到 draw 端回执对齐（repeat lambda 不支持 break —— 用 for 循环）。
    for (i in 0 until 6) {
        withFrameNanos { }
        if (state.captureDoneEpoch == epoch) break
    }
    if (state.captureDoneEpoch != epoch) {
        state.captureWanted = false
        return false
    }
    val bitmap = runCatching { layer.toImageBitmap() }.getOrNull()
    if (bitmap == null) {
        state.captureWanted = false
        return false
    }
    assign(bitmap)
    return true
}

/** 玻璃窗预模糊副本：1/8 降采样 + StackBlur（core:appearance 单一内核）→ 放大即磨砂。 */
private fun blurVariant(src: ImageBitmap?): ImageBitmap? {
    if (src == null) return null
    return runCatching {
        val bmp = src.asAndroidBitmap()
        val ds = PageTransitionMath.GLASS_BLUR_DOWNSCALE.coerceAtLeast(1)
        val w = (bmp.width / ds).coerceAtLeast(1)
        val h = (bmp.height / ds).coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bmp, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        val blurred = StackBlurKernel.blur(pixels, w, h, PageTransitionMath.GLASS_BLUR_RADIUS)
        Bitmap.createBitmap(blurred, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }.getOrNull()
}

/** 一切收口：覆盖层让位、活页恢复直画、位图引用清空（短命对象交 GC）。 */
private fun resetIdle(state: PageTransitionState) {
    state.phase = PagePhase.IDLE
    state.visible = false
    state.suppressContent = false
    state.captureWanted = false
    state.oldBitmap = null
    state.newBitmap = null
    state.oldBlur = null
    state.newBlur = null
    state.dragDriven = false
    state.oldAnimates = false
    state.outHoldF = 0f
}

// ── 采集修饰符 ────────────────────────────────────────────────────────────

/**
 * 页内容采集 + 压页修饰符（挂 AnimatedContent 内容 Box）：
 *
 *  - IDLE 快路径：`drawContent()` 原样直画，零额外开销；
 *  - 覆盖层接管期：当前页（[isCurrent]）在 captureWanted 时录层
 *    （record 不上屏）、且被压住不直画；非当前页（AnimatedContent
 *    直切同帧互换的残留节点）整页跳过 —— 覆盖层位图是唯一可见来源；
 *  - isCurrent 由壳提供（`screen.stateKey() == backStack.current.stateKey()`），
 *    draw 阶段读取（零重组，NavDragState 同款纪律）。
 */
fun Modifier.pageTransitionCapture(
    handle: PageTransitionHandle,
    isCurrent: () -> Boolean,
): Modifier = drawWithContent {
    val state = handle.state
    if (!state.visible) {
        drawContent()
        return@drawWithContent
    }
    if (!isCurrent()) {
        return@drawWithContent
    }
    if (state.captureWanted) {
        state.captureWanted = false
        state.captureDoneEpoch = state.captureRequestEpoch
        handle.layer.record(
            density = this,
            layoutDirection = layoutDirection,
            size = size.toIntSize(),
        ) {
            this@drawWithContent.drawContent()
        }
    }
    if (!state.suppressContent) {
        drawContent()
    }
}

// ── 覆盖层绘制 ─────────────────────────────────────────────────────────────

/** 覆盖层：z 序由挂载点决定（页内容之上、玻璃底栏之下）。 */
@Composable
fun PageTransitionOverlay(
    handle: PageTransitionHandle,
    modifier: Modifier = Modifier,
) {
    val state = handle.state
    if (!state.visible) return
    Canvas(modifier = modifier.fillMaxSize()) {
        drawTransitionFrame(state)
    }
}

/** 单帧绘制总分派（Canvas draw 阶段执行，全部状态为 draw 读）。 */
private fun DrawScope.drawTransitionFrame(state: PageTransitionState) {
    val old = state.oldBitmap ?: return
    when (state.phase) {
        PagePhase.IDLE, PagePhase.PREP -> return
        PagePhase.OUT -> {
            val f = if (state.dragDriven) dragFraction(state) else state.outHoldF
            drawPageBitmap(state, old, exiting = true, f01 = f)
        }
        PagePhase.PLAY -> {
            val f = state.progress.value.coerceIn(0f, 1f)
            if (state.style == PageTransitionStyle.GLASS) {
                drawGlassFrame(state, old, f)
            } else {
                val fOld = if (state.oldAnimates) f else 1f
                if (fOld < 1f || state.oldAnimates) {
                    drawPageBitmap(state, old, exiting = true, f01 = fOld)
                }
                val new = state.newBitmap
                if (new != null) {
                    drawPageBitmap(state, new, exiting = false, f01 = f)
                } else {
                    // 新页未就绪兜底：保持旧页完全离场静帧，会话收口即直切。
                    drawPageBitmap(state, old, exiting = true, f01 = 1f)
                }
            }
        }
    }
}

/** 拖动期进度 = |连续索引 − 起拖档|（收口 0..1；方向随过零翻转）。 */
private fun DrawScope.dragFraction(state: PageTransitionState): Float {
    val drag = state.drag ?: return 0f
    val delta = drag.continuousIndex - drag.fromIndex
    if (delta != 0f) state.forward = delta > 0f
    return abs(delta).coerceIn(0f, 1f)
}

/** 单页位图按样式绘制（玻璃窗不出页变换，由 [drawGlassFrame] 分裁）。 */
private fun DrawScope.drawPageBitmap(
    state: PageTransitionState,
    bitmap: ImageBitmap,
    exiting: Boolean,
    f01: Float,
) {
    val style = state.style
    if (style == PageTransitionStyle.GLASS) {
        // 玻璃窗在 OUT 阶段：整页静帧位图（扫掠待新页位图到位后启动）。
        drawImage(bitmap, IntOffset.Zero, IntSize(bitmap.width, bitmap.height))
        return
    }
    val transform = if (exiting) {
        PageTransitionMath.outgoing(style, f01, state.forward)
    } else {
        PageTransitionMath.incoming(style, f01, state.forward)
    }
    val w = size.width
    val h = size.height
    val tx = transform.translationXFrac * w
    if (transform.rotationYDeg != 0f) {
        drawRotatedPage(bitmap, transform, tx, state.backingColor.toArgb())
    } else if (style == PageTransitionStyle.WAVE) {
        drawWavePage(state, bitmap, exiting, f01)
    } else {
        if (transform.opaqueBacking) {
            drawRect(
                color = state.backingColor,
                topLeft = Offset(tx, 0f),
                size = Size(w, h),
            )
        }
        drawImage(
            image = bitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(bitmap.width, bitmap.height),
            dstOffset = IntOffset(tx.roundToInt(), 0),
            dstSize = IntSize(w.roundToInt(), h.roundToInt()),
            alpha = transform.alpha,
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** 3D 页（外盒 / 内盒 / 十字）：Camera 透视 + 轴心 + 不透明背板同变换共转。 */
private fun DrawScope.drawRotatedPage(
    bitmap: ImageBitmap,
    transform: PageTransitionMath.PageLayerTransform,
    tx: Float,
    backingArgb: Int,
) {
    val w = size.width
    val h = size.height
    val pivotX = transform.pivotXFrac * w + tx
    val pivotY = h / 2f
    val camera = Camera()
    val matrix = Matrix()
    camera.save()
    camera.translate(0f, 0f, -w * 0.15f)
    camera.rotateY(transform.rotationYDeg)
    camera.getMatrix(matrix)
    camera.restore()
    matrix.preTranslate(-pivotX, -pivotY)
    matrix.postTranslate(pivotX, pivotY)
    val bmp = bitmap.asAndroidBitmap()
    val backingPaint = Paint().apply { color = backingArgb }
    val contentPaint = Paint().apply { alpha = (transform.alpha * 255).roundToInt().coerceIn(0, 255) }
    drawIntoCanvas { c ->
        val native = c.nativeCanvas
        native.save()
        native.concat(matrix)
        if (transform.opaqueBacking) {
            native.drawRect(tx, 0f, tx + w, h, backingPaint)
        }
        native.drawBitmap(bmp, tx, 0f, contentPaint)
        native.restore()
    }
}

/** 波浪页：条带级 [PageTransitionMath.stripTranslation] 位移 + 每条带不透明背板。 */
private fun DrawScope.drawWavePage(
    state: PageTransitionState,
    bitmap: ImageBitmap,
    entering: Boolean,
    f01: Float,
) {
    val strips = PageTransitionMath.WAVE_STRIPS
    val stripH = (size.height / strips).coerceAtLeast(1f)
    val srcRow = (bitmap.height.toFloat() / strips).coerceAtLeast(1f)
    val forward = state.forward
    val dstW = size.width.roundToInt()
    for (i in 0 until strips) {
        val phase = if (strips <= 1) 0f else i.toFloat() / (strips - 1)
        val tx = PageTransitionMath.stripTranslation(state.style, f01, phase, forward, entering) *
            size.width
        val top = i * stripH
        val srcTop = (i * srcRow).roundToInt()
        val srcH = (srcRow * 1.2f).roundToInt().coerceAtMost(bitmap.height - srcTop)
        if (srcH <= 0) continue
        // 每条带背板：条带始终有内容可读（半透页不裸叠）。
        drawRect(
            color = state.backingColor,
            topLeft = Offset(tx, top),
            size = Size(size.width, stripH * 1.02f),
        )
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(0, srcTop),
            srcSize = IntSize(bitmap.width, srcH),
            dstOffset = IntOffset(tx.roundToInt(), top.roundToInt()),
            dstSize = IntSize(dstW, (stripH * 1.02f).roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/**
 * 玻璃窗帧：页不动、磨砂带扫掠揭页。
 *  - split 前侧 = 新页清晰；后侧 = 旧页清晰；带内 = 双页 1/8 预模糊
 *    混合 + cos 高光包络 + 带缘发丝亮线（玻璃拟物）；
 *  - 新页未就绪（拖动中）：新页侧只铺背板，视觉为「玻璃带扫过尚无新页」。
 */
private fun DrawScope.drawGlassFrame(
    state: PageTransitionState,
    old: ImageBitmap,
    f01: Float,
) {
    val w = size.width
    val h = size.height
    val new = state.newBitmap
    val split = PageTransitionMath.glassSplit(state.style, f01, state.forward) * w
    val bandHalf = PageTransitionMath.GLASS_BAND_HALF * w
    val backing = state.backingColor
    val bandLeft = (split - bandHalf).coerceAtLeast(0f)
    val bandRight = (split + bandHalf).coerceAtMost(w)
    val wPx = w.roundToInt()
    val hPx = h.roundToInt()
    val fullSrc = IntSize(old.width, old.height)

    fun drawClipped(image: ImageBitmap, left: Float, right: Float) {
        if (right <= left) return
        clipRect(left = left, top = 0f, right = right, bottom = h) {
            drawImage(image, IntOffset.Zero, fullSrc, IntOffset.Zero, IntSize(wPx, hPx))
        }
    }

    if (state.forward) {
        if (new != null) {
            drawClipped(new, 0f, bandLeft)
        } else {
            drawRect(color = backing, topLeft = Offset.Zero, size = Size(bandLeft, h))
        }
        drawClipped(old, bandRight, w)
    } else {
        drawClipped(old, 0f, bandLeft)
        if (new != null) {
            drawClipped(new, bandRight, w)
        } else {
            drawRect(
                color = backing,
                topLeft = Offset(bandRight, 0f),
                size = Size((w - bandRight).coerceAtLeast(0f), h),
            )
        }
    }

    // 磨砂带：双页预模糊副本混合（无副本时以清晰页兜底）+ 高光包络。
    if (bandRight > 0f && bandLeft < w) {
        clipRect(left = bandLeft, top = 0f, right = bandRight, bottom = h) {
            drawImage(
                image = state.oldBlur ?: old,
                srcOffset = IntOffset.Zero,
                srcSize = fullSrc,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(wPx, hPx),
                alpha = 0.85f,
                filterQuality = FilterQuality.Medium,
            )
            if (new != null) {
                drawImage(
                    image = state.newBlur ?: new,
                    srcOffset = IntOffset.Zero,
                    srcSize = fullSrc,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(wPx, hPx),
                    alpha = 0.55f,
                    filterQuality = FilterQuality.Medium,
                )
            }
            // 高光斜坡：玻璃带内柔光（cos 包络，纯装饰零语义）。
            var x = bandLeft
            while (x < bandRight) {
                val sheen = PageTransitionMath.glassSheen(split / w, x / w)
                drawRect(
                    color = Color.White.copy(alpha = 0.10f * sheen),
                    topLeft = Offset(x, 0f),
                    size = Size(4f.coerceAtMost(bandRight - x), h),
                )
                x += 4f
            }
        }
        // 带缘发丝亮线（玻璃截面高光）。
        drawRect(
            color = Color.White.copy(alpha = 0.25f),
            topLeft = Offset((bandLeft - 1f).coerceAtLeast(0f), 0f),
            size = Size(1.5f, h),
        )
        drawRect(
            color = Color.White.copy(alpha = 0.25f),
            topLeft = Offset(bandRight, 0f),
            size = Size(1.5f, h),
        )
    }
}
