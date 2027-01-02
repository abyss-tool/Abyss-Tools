package com.abyss.tools.core.designsystem.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * LG-NAV-002 · 液滴动效模型（从零设计，不沿用原版液态玻璃的 AbyssLiquidMotion）。
 *
 * 模型 = 前缘 / 尾缘两个质点 + 固定步长弹簧积分（半隐式欧拉）：
 *  - 位置源（画布连续位置 / 外部选中）是两条弹簧的共同目标；前缘快弹簧
 *    （临界阻尼，2.6 Hz）、尾缘慢弹簧（欠阻尼，频率 = 前缘 / 液感比值）
 *    —— 运动中前缘先到、尾缘后到 → 液滴被拉长，静止时两者重合 = 恰一槽宽；
 *  - 拉伸时按面积守恒折算等比例变薄（resolveDropSquash），上限 0.6 槽
 *    （沿用 2026-12-23 用户反馈「太长」后的口径，不回潮）；
 *  - 触碰冲量：任一缘跨过槽位中心（= 碰到图标）→ 冲量质点获得初速度，
 *    欠阻尼回弹衰减 → 液滴纵向压一下再回弹（图标透镜同帧读这个量）；
 *  - 刚度全部由频率反推：k = ω² = (2πf)²（质量取 1），不手填 stiffness。
 *
 * 动效纪律：动画总闸 / 减弱动效 → 直切（质点瞬时落位），交互链不变。
 * 积分循环按需运行：静止（三质点全部收敛）即退出，下次 follow 再起 —— 栏闲置时零帧回调。
 * 积分器为纯算术，LiquidDropMotionTest 在固定时钟下钉死其收敛 / 无过冲 / 耗散。
 */

/** 半隐式欧拉质点：a = −2ζω·v − ω²(x − 目标)。 */
internal class DropParticle(var x: Float, var v: Float) {
    fun step(target: Float, omega: Float, zeta: Float, dt: Float) {
        val a = -2f * zeta * omega * v - omega * omega * (x - target)
        v += a * dt
        x += v * dt
    }
}

/**
 * 弹簧档：频率（Hz）→ 刚度 k = (2πf)²，阻尼比 ζ。前缘临界阻尼无过冲；
 * 尾缘欠阻尼（ζ 0.85）带一点回弹；冲量强欠阻尼（ζ 0.35）看得见回弹。
 */
internal data class LiquidMotionProfile(
    val headHz: Float,
    val tailHz: Float,
    val impactHz: Float,
    val headZeta: Float = HEAD_ZETA,
    val tailZeta: Float = TAIL_ZETA,
    val impactZeta: Float = IMPACT_ZETA,
) {
    val headOmega: Float get() = omega(headHz)
    val tailOmega: Float get() = omega(tailHz)
    val impactOmega: Float get() = omega(impactHz)

    /** 刚度 k = ω²（质量 1）。 */
    val headStiffness: Float get() = headOmega * headOmega
    val tailStiffness: Float get() = tailOmega * tailOmega

    companion object {
        const val HEAD_ZETA = 1f
        const val TAIL_ZETA = 0.85f
        const val IMPACT_ZETA = 0.35f

        /** 前缘频率：约 0.25 s 收敛到 98%，拖动中带出可见滞后。 */
        const val HEAD_HZ = 2.6f
        const val IMPACT_HZ = 1.6f

        fun omega(hz: Float): Float = (2.0 * PI * hz).toFloat()
    }
}

/** 冲量初速度增益：欠阻尼弹簧峰值解析式 x_peak ≈ 0.636·v0/ω → 峰值到 1 需 v0 = 1.57ω。 */
internal const val IMPACT_VELOCITY_GAIN = 1.57f

/** 液滴最大拉伸（槽）：胶囊最长 1.6 槽宽。 */
internal const val MAX_STRETCH_SLOTS = 0.6f

/** 触碰冲量的纵向压扁增益。 */
internal const val IMPACT_SQUASH = 0.12f

/**
 * 面积守恒折算系数：纯守恒在 0.6 槽拉伸时会把 48dp 液滴压到 29dp（观感过薄），
 * 表面张力只让高度回缩一部分 —— 宽度增长的 35% 计入守恒。
 */
internal const val AREA_CONSERVATION_FRACTION = 0.35f

/** 固定积分步长与单帧上限（后台回来不跳变）。 */
private const val STEP_SECONDS = 1f / 240f
private const val MAX_FRAME_DT = 1f / 20f
private const val MAX_STEPS = 12

/** 位置质点收敛阈值（槽）：0.003 槽 ≈ 100px 槽宽下 0.3px，亚像素不可见。 */
internal const val POSITION_SETTLE_SLOTS = 3e-3f

/** 冲量质点收敛阈值：残余压扁 = 0.12 × 0.02 ≈ 0.24% 高度（48dp 液滴上 0.1dp），不可见。 */
internal const val IMPACT_SETTLE = 2e-2f

/**
 * 收敛判据（能量口径）：残余位移上界 √(x² + (v/ω)²) 低于可见阈值 [eps] → 精确落位。
 * 速度先除以 ω 再比较，否则速度项会把收敛拖到数秒（ζ·ω ≈ 3.5/s 的冲量质点尤其明显）。
 */
internal fun dropParticleSettled(particle: DropParticle, goal: Float, omega: Float, eps: Float): Boolean {
    val dx = particle.x - goal
    val reachOverOmega = particle.v / omega
    return sqrt(dx * dx + reachOverOmega * reachOverOmega) < eps
}

/** 液滴左右缘（px）：宽 = 1 槽 + |前缘 − 尾缘|·步距。 */
internal data class LiquidEdges(val left: Float, val right: Float)

internal fun resolveDropEdges(head: Float, tail: Float, padPx: Float, slotPx: Float, stridePx: Float): LiquidEdges {
    val low = minOf(head, tail)
    val high = maxOf(head, tail)
    return LiquidEdges(left = padPx + low * stridePx, right = padPx + high * stridePx + slotPx)
}

/**
 * 高度缩放（面积守恒按 [AREA_CONSERVATION_FRACTION] 折算：宽随拉伸增长 → 等比例变薄）× 触碰冲量（纵向压一下，可为负 = 轻微拉高）。
 * [strideOverSlot] = 步距 / 槽宽（拉伸 1 槽时宽度的相对增长）。
 * [impactGain] = 触碰弹性倍率（LG-NAV-003：0 = 不压扁，1 = 基准，2 = 最明显；NaN → 1）。
 */
internal fun resolveDropSquash(stretchSlots: Float, strideOverSlot: Float, impact: Float, impactGain: Float = 1f): Float {
    val stretch = if (stretchSlots.isFinite()) abs(stretchSlots).coerceIn(0f, MAX_STRETCH_SLOTS) else 0f
    val widthScale = 1f + AREA_CONSERVATION_FRACTION * stretch * strideOverSlot.coerceAtLeast(0f)
    val area = 1f / widthScale
    val gain = if (impactGain.isFinite()) impactGain.coerceIn(0f, 2f) else 1f
    val impulse = 1f - IMPACT_SQUASH * gain * (if (impact.isFinite()) impact.coerceIn(-1f, 1f) else 0f)
    return (area * impulse).coerceIn(0.5f, 1.5f)
}

/**
 * 是否跨过一个槽位中心（[from] = 上一帧位置，[to] = 当前位置）：
 * 取运动方向上的下一个整数中心（恰在中心上时取再下一个）是否落在 [from, to] 内 ——
 * 不留盲窗（「差 1e-4 到中心」的那一帧也算跨过）。
 */
internal fun crossesSlotCentre(from: Float, to: Float): Boolean {
    if (from == to) return false
    return if (from < to) {
        val next = if (from == ceil(from)) from + 1f else ceil(from)
        next <= to
    } else {
        val previous = if (from == floor(from)) from - 1f else floor(from)
        previous >= to
    }
}

/** 动效档：由液滴外观的液感比值推导尾缘频率。 */
internal fun resolveMotionProfile(drop: LiquidDropSpec): LiquidMotionProfile = LiquidMotionProfile(
    headHz = LiquidMotionProfile.HEAD_HZ,
    tailHz = (LiquidMotionProfile.HEAD_HZ / drop.tailFrequencyRatio.coerceIn(0.5f, 4f)),
    impactHz = LiquidMotionProfile.IMPACT_HZ,
)

/**
 * 液滴运动状态机（作用域 = 组合协程；随组合创建 / 销毁）。
 * 位置 / 冲量以 Float 状态发布 —— layout / graphicsLayer / draw 阶段直读，零重组。
 */
@Stable
internal class LiquidDropMotion internal constructor(
    initialIndex: Int,
    private val slotCount: Int,
    val profile: LiquidMotionProfile,
    private val scope: CoroutineScope,
) {
    private val maxIndex = (slotCount - 1).coerceAtLeast(0).toFloat()
    private val headState = mutableFloatStateOf(initialIndex.toFloat())
    private val tailState = mutableFloatStateOf(initialIndex.toFloat())
    private val impactState = mutableFloatStateOf(0f)

    val head: Float get() = headState.floatValue
    val tail: Float get() = tailState.floatValue
    val impact: Float get() = impactState.floatValue

    private val headParticle = DropParticle(initialIndex.toFloat(), 0f)
    private val tailParticle = DropParticle(initialIndex.toFloat(), 0f)
    private val impactParticle = DropParticle(0f, 0f)

    private var target = initialIndex.toFloat()
    private var animated = true
    private var loopJob: Job? = null

    /** 动效总闸 / 减弱动效：关闭 = 直切落位（并停掉积分循环）。 */
    fun setAnimated(value: Boolean) {
        if (animated == value) return
        animated = value
        if (!value) {
            loopJob?.cancel()
            loopJob = null
            snap()
        }
    }

    /** 位置源更新（画布连续位置 / 外部选中索引）：按需启动积分循环。 */
    fun follow(position: Float) {
        target = if (position.isFinite()) position.coerceIn(0f, maxIndex) else 0f
        if (!animated) {
            snap()
            return
        }
        if (loopJob?.isActive == true) return
        loopJob = scope.launch { frameLoop() }
    }

    /** 独立管线（未挂画布，如预览）：拖动按步距增量拉动液滴。 */
    fun dragBy(deltaSlots: Float) {
        follow(target + deltaSlots)
    }

    /** 独立管线松手：就近吸附，返回落位索引（调用方据此提交路由）。 */
    fun endDrag(): Int {
        val settled = target.roundToInt().coerceIn(0, slotCount - 1)
        follow(settled.toFloat())
        return settled
    }

    /** 独立管线被打断：回最近档。 */
    fun cancelDrag() {
        follow(target.roundToInt().toFloat())
    }

    /** 组合销毁 / 规格更换：停掉积分循环（作用域取消之外的显式收口，旧状态机不再驱动帧回调）。 */
    fun cancel() {
        loopJob?.cancel()
        loopJob = null
    }

    private fun snap() {
        headParticle.x = target
        headParticle.v = 0f
        tailParticle.x = target
        tailParticle.v = 0f
        impactParticle.x = 0f
        impactParticle.v = 0f
        publish()
    }

    private fun publish() {
        headState.floatValue = headParticle.x
        tailState.floatValue = tailParticle.x
        impactState.floatValue = impactParticle.x.coerceIn(-1f, 1f)
    }

    /** 收敛判据：残余位移上界低于可见阈值 → 精确落位（停止无意义的逐帧失效）。 */
    private fun settleParticles() {
        settle(headParticle, target, profile.headOmega, POSITION_SETTLE_SLOTS)
        settle(tailParticle, target, profile.tailOmega, POSITION_SETTLE_SLOTS)
        settle(impactParticle, 0f, profile.impactOmega, IMPACT_SETTLE)
    }

    private fun settle(particle: DropParticle, goal: Float, omega: Float, eps: Float) {
        if (dropParticleSettled(particle, goal, omega, eps)) {
            particle.x = goal
            particle.v = 0f
        }
    }

    private fun isSettled(): Boolean =
        dropParticleSettled(headParticle, target, profile.headOmega, POSITION_SETTLE_SLOTS) &&
            dropParticleSettled(tailParticle, target, profile.tailOmega, POSITION_SETTLE_SLOTS) &&
            dropParticleSettled(impactParticle, 0f, profile.impactOmega, IMPACT_SETTLE)

    private fun clampStretch() {
        val stretch = headParticle.x - tailParticle.x
        if (stretch > MAX_STRETCH_SLOTS) tailParticle.x = headParticle.x - MAX_STRETCH_SLOTS
        if (stretch < -MAX_STRETCH_SLOTS) tailParticle.x = headParticle.x + MAX_STRETCH_SLOTS
    }

    private suspend fun frameLoop() {
        var lastNanos = -1L
        var running = true
        while (running) {
            withFrameNanos { now ->
                if (lastNanos < 0L) lastNanos = now
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, MAX_FRAME_DT)
                lastNanos = now
                if (!animated) {
                    snap()
                    running = false
                    return@withFrameNanos
                }
                val steps = ceil(dt / STEP_SECONDS).toInt().coerceIn(1, MAX_STEPS)
                val h = dt / steps
                val headBefore = headParticle.x
                val tailBefore = tailParticle.x
                repeat(steps) {
                    headParticle.step(target, profile.headOmega, profile.headZeta, h)
                    tailParticle.step(target, profile.tailOmega, profile.tailZeta, h)
                    impactParticle.step(0f, profile.impactOmega, profile.impactZeta, h)
                }
                settleParticles()
                clampStretch()
                if (crossesSlotCentre(headBefore, headParticle.x) || crossesSlotCentre(tailBefore, tailParticle.x)) {
                    impactParticle.v = IMPACT_VELOCITY_GAIN * profile.impactOmega
                }
                publish()
                // 三质点全部收敛到不可见阈值 → 退出循环（闲置零帧回调），下次 follow 再起。
                running = !isSettled()
            }
        }
    }
}

@Composable
internal fun rememberLiquidDropMotion(
    initialIndex: Int,
    slotCount: Int,
    drop: LiquidDropSpec,
    reducedMotion: Boolean,
): LiquidDropMotion {
    val profile = resolveMotionProfile(drop)
    val scope = rememberCoroutineScope()
    val motion = remember(slotCount, profile) {
        LiquidDropMotion(
            initialIndex = initialIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0)),
            slotCount = slotCount,
            profile = profile,
            scope = scope,
        )
    }
    SideEffect { motion.setAnimated(!reducedMotion) }
    // 换档（remember 键变化）或组合销毁时，旧状态机的积分循环一并停掉。
    DisposableEffect(motion) { onDispose { motion.cancel() } }
    return motion
}
