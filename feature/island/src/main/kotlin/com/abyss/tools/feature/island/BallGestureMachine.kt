package com.abyss.tools.feature.island

import kotlin.math.hypot

/**
 * 悬浮球手势状态机（纯 Kotlin，JVM 可测）。
 *
 * 悬浮球是 WindowManager overlay，拿不到 GestureDetector 的双击 / 长按
 * 语义（球体 Compose 纯展示，所有触摸都在 Service 的 OnTouchListener 消费），
 * 所以把判定抽成无 Android 依赖的状态机：Service 只负责把 MotionEvent
 * 喂进来、按 [BallGesture] 分发动作，并按 [deadlineMs] 挂一个定时器回调
 * [advance]（长按 / 单击确认都是「时间到」才有结论的事件）。
 *
 * 判定规则（时间阈值与位移阈值全部是常量，见 companion）：
 *  - 拖拽：按下后位移超过 [slopPx] → [BallGesture.DRAG_START]，此后每次
 *    move 产出 [BallGesture.DRAG]（累计位移，相对本次按下的起点）；抬起 /
 *    取消产出 [BallGesture.DRAG_END]；
 *  - 单击：抬起时位移 < slop 且按压时长 < [TAP_MAX_MS] → 先进入「待确认」，
 *    [DOUBLE_TAP_MS] 内没有第二次点击才从 [advance] 产出 [BallGesture.TAP]
 *    （单击延迟确认 —— 保证不会先触发单击动作再触发双击）；
 *  - 双击：待确认窗口内再次 down + up 且位移 < slop → 第二次抬起即产出
 *    [BallGesture.DOUBLE_TAP]，被吞掉的单击不再产出；
 *  - 长按：按住 ≥ [LONG_PRESS_MS] 且位移 < slop → [advance] 产出一次
 *    [BallGesture.LONG_PRESS]（只触发一次；之后仍可转为拖拽）。
 */
internal class BallGestureMachine(private val slopPx: Float) {

    private enum class Phase { IDLE, PRESSED, PENDING_TAP, SECOND_PRESSED, DRAGGING, LONG_PRESSED }

    private var phase = Phase.IDLE
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var pendingTapAt = 0L

    /** 是否处于拖拽中（Service 据此决定偏好变更时是否重算吸边）。 */
    val isDragging: Boolean get() = phase == Phase.DRAGGING

    /** 拖拽中相对本次按下起点的累计位移（DRAG_START 当帧也可直接读取）。 */
    var dragDx: Float = 0f
        private set
    var dragDy: Float = 0f
        private set

    /** 按下（ACTION_DOWN）。可能返回迟到的 [BallGesture.TAP]（见实现内注释）。 */
    fun down(x: Float, y: Float, tMs: Long): BallGesture {
        val lateTap = if (phase == Phase.PENDING_TAP && tMs - pendingTapAt >= DOUBLE_TAP_MS) {
            // 定时器尚未派发但确认窗口已过：上一记单击按单击结算，不吞掉
            phase = Phase.IDLE
            BallGesture.TAP
        } else {
            BallGesture.NONE
        }
        phase = if (phase == Phase.PENDING_TAP) Phase.SECOND_PRESSED else Phase.PRESSED
        downX = x
        downY = y
        downAt = tMs
        dragDx = 0f
        dragDy = 0f
        return lateTap
    }

    /** 移动（ACTION_MOVE）：越过阈值的那一帧产出 DRAG_START，之后产出 DRAG。 */
    fun move(x: Float, y: Float, tMs: Long): BallGesture {
        val dx = x - downX
        val dy = y - downY
        return when (phase) {
            Phase.PRESSED, Phase.SECOND_PRESSED, Phase.LONG_PRESSED -> {
                dragDx = dx
                dragDy = dy
                if (hypot(dx, dy) > slopPx) {
                    // 长按后继续拖动同样转为拖拽（Android 长按拖动的惯例）
                    phase = Phase.DRAGGING
                    BallGesture.DRAG_START
                } else {
                    BallGesture.NONE
                }
            }

            Phase.DRAGGING -> {
                dragDx = dx
                dragDy = dy
                BallGesture.DRAG(dx, dy)
            }

            Phase.IDLE, Phase.PENDING_TAP -> BallGesture.NONE
        }
    }

    /** 抬起（ACTION_UP）：拖拽收尾产出 DRAG_END；短按进入待确认或产出双击。 */
    fun up(tMs: Long): BallGesture {
        val pressed = tMs - downAt
        if (phase == Phase.PRESSED && pressed < TAP_MAX_MS) {
            // 单击延迟确认：进入待确认，交给 advance 在 DOUBLE_TAP_MS 后结算
            phase = Phase.PENDING_TAP
            pendingTapAt = tMs
            return BallGesture.NONE
        }
        val result = when (phase) {
            Phase.DRAGGING -> BallGesture.DRAG_END
            // 第二次点击的抬起：短按即双击（长按 / 拖走已在 move / advance 改相）
            Phase.SECOND_PRESSED -> if (pressed < TAP_MAX_MS) BallGesture.DOUBLE_TAP else BallGesture.NONE
            else -> BallGesture.NONE
        }
        finish()
        return result
    }

    /**
     * 取消（ACTION_CANCEL）：拖拽中按拖拽收尾（Service 仍要吸边防丢球）；
     * 待确认的单击一并作废（不产出任何点击动作）。
     */
    fun cancel(): BallGesture {
        val wasDragging = phase == Phase.DRAGGING
        finish()
        return if (wasDragging) BallGesture.DRAG_END else BallGesture.NONE
    }

    /**
     * 定时器回调：到点后产出 LONG_PRESS 或迟到的 TAP；未到点 / 无待决事件
     * 返回 NONE。可重入：提前调用只是返回 NONE，状态不变。
     */
    fun advance(tMs: Long): BallGesture {
        if ((phase == Phase.PRESSED || phase == Phase.SECOND_PRESSED) && tMs - downAt >= LONG_PRESS_MS) {
            phase = Phase.LONG_PRESSED
            return BallGesture.LONG_PRESS
        }
        if (phase == Phase.PENDING_TAP && tMs - pendingTapAt >= DOUBLE_TAP_MS) {
            phase = Phase.IDLE
            return BallGesture.TAP
        }
        return BallGesture.NONE
    }

    /** 下一个需要调用 [advance] 的时刻（单调时钟 ms）；没有待决事件时为 null。 */
    fun deadlineMs(): Long? = when (phase) {
        Phase.PRESSED, Phase.SECOND_PRESSED -> downAt + LONG_PRESS_MS
        Phase.PENDING_TAP -> pendingTapAt + DOUBLE_TAP_MS
        else -> null
    }

    private fun finish() {
        phase = Phase.IDLE
    }

    companion object {
        /** 短按上限：抬起时按压时长小于此值才算点击候选。 */
        const val TAP_MAX_MS = 250L

        /** 长按阈值：按住达到此时长且未越出 slop 即触发一次长按。 */
        const val LONG_PRESS_MS = 500L

        /** 双击窗口：单击延迟此时长确认，期间再次点击改判为双击。 */
        const val DOUBLE_TAP_MS = 300L
    }
}

/** 手势状态机的输出；Service 按类型分发到用户配置的 [BallAction]。 */
internal sealed interface BallGesture {
    /** 单击（已过双击确认窗口）。 */
    data object TAP : BallGesture

    /** 双击（第二次短按抬起时产出；第一记单击已被吞掉）。 */
    data object DOUBLE_TAP : BallGesture

    /** 长按（每次按下最多产出一次）。 */
    data object LONG_PRESS : BallGesture

    /** 位移首次越过 slop。 */
    data object DRAG_START : BallGesture

    /** 拖拽中：相对按下起点的累计位移。 */
    data class DRAG(val dx: Float, val dy: Float) : BallGesture

    /** 拖拽结束（抬起或取消）。 */
    data object DRAG_END : BallGesture

    /** 本次事件没有结论。 */
    data object NONE : BallGesture
}
