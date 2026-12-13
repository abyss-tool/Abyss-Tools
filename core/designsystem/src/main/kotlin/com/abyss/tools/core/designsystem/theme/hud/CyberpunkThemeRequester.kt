package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * N-UI-009 §5.3 · 主题切换请求接口。
 *
 * 设置页开关不再直写偏好，而是经 requester 走「请求 → 覆盖 → 提交 →
 * 揭示」状态机（D-03）：设置写入发生在全屏幕布不透明之后（SWAPPING），
 * 用户不再看到中间态。宿主中不存在有效 requester 时（预览 / 单测 /
 * 旧宿主），调用方 fallback 直写 `settings.cyberpunkTheme` —— 稳定壳
 * 仍然生效，不再强制回首页。
 */
@Stable
interface CyberpunkThemeRequester {

    /** 转场进行中（COVERING / SWAPPING / REVEALING 任一）。 */
    val isTransitioning: State<Boolean>

    /** 请求切换主题；转场期间调用被忽略（快速重复点击不双提交，FR-006）。 */
    fun requestCyberpunkTheme(enabled: Boolean)
}

/** 主题切换请求通道；缺省 null = 宿主未接线（调用方 fallback 直写）。 */
val LocalCyberpunkThemeRequester = compositionLocalOf<CyberpunkThemeRequester?> { null }

/**
 * N-UI-009 §5.4 · 主题幕布状态机（COVERING → SWAPPING → REVEALING → IDLE）。
 *
 *  - `settings.cyberpunkTheme` 只在 SWAPPING 阶段写入（幕布完全覆盖后）；
 *  - SWAPPING 期间 [snapScheme] = true：跳过 420ms 线族渐变，等
 *    [HudTransitionTokens.SwapSettleMs]（≥1 帧、建议 2 帧）新主题组合
 *    提交后再进入 REVEALING（揭示开始时颜色已就位，AC-04）；
 *  - 每次 request 递增 generation；`onCovered` / `onRevealed` 回执携带
 *    generation，与当前值不符则忽略（防过期回调）；
 *  - fail-open（D-10）：COVERING 回执超时 [HudTransitionTokens.CoverTimeoutMs]
 *    → 立即提交目标主题进入 REVEALING；REVEALING 回执超时
 *    [HudTransitionTokens.RevealTimeoutMs] → 直接 IDLE；协程取消时已提交
 *    保持新主题、未提交保持旧主题，两种情况都清除幕布回 IDLE —— 动效
 *    异常绝不放大为导航异常（不 recreate / 不 popBackStack / 不 selectTab）。
 */
@Stable
class CyberpunkThemeTransitionController(
    private val scope: CoroutineScope,
    private val currentValue: () -> Boolean,
    private val commit: (Boolean) -> Unit,
    private val awaitSettleFrames: suspend () -> Unit = {
        delay(HudTransitionTokens.SwapSettleMs.toLong())
    },
) : CyberpunkThemeRequester {

    private val _phase = mutableStateOf(HudThemeCurtainPhase.IDLE)
    /** 当前状态机相位（幕布消费）。 */
    val phase: State<HudThemeCurtainPhase> get() = _phase

    private val _target = mutableStateOf<Boolean?>(null)
    /** 本次转场目标（true = 开启；IDLE 时为 null）。 */
    val target: State<Boolean?> get() = _target

    private val _generation = mutableIntStateOf(0)
    /** 转场代次令牌（防过期回调，§5.4）。 */
    val generation: State<Int> get() = _generation
    private val _snapScheme = mutableStateOf(false)
    /** 主题换装直落位信号（COVERING 起 true、IDLE 置 false，接 HudTheme.snapScheme）。 */
    val snapScheme: State<Boolean> get() = _snapScheme

    override val isTransitioning: State<Boolean> =
        derivedStateOf { _phase.value != HudThemeCurtainPhase.IDLE }

    private var coveredSignal: CompletableDeferred<Int>? = null
    private var revealedSignal: CompletableDeferred<Int>? = null

    override fun requestCyberpunkTheme(enabled: Boolean) {
        // FR-006：转场期间忽略重复请求（不并发第二个转场、不双重提交）。
        if (isTransitioning.value) return
        // 目标 == 当前值：无意义幕布直接返回（§5.3）。
        if (enabled == currentValue()) return
        val gen = _generation.intValue + 1
        _generation.intValue = gen
        scope.launch {
            try {
                _phase.value = HudThemeCurtainPhase.COVERING
                _target.value = enabled
                val covered = CompletableDeferred<Int>()
                coveredSignal = covered
                // COVERING 回执超时 → fail-open 提交（§5.4）。
                withTimeoutOrNull(HudTransitionTokens.CoverTimeoutMs.toLong()) { covered.await() }
                _phase.value = HudThemeCurtainPhase.SWAPPING
                _snapScheme.value = true
                // 设置写入只发生在幕布不透明之后（同主线程调度，无「设置已变
                // 但幕布尚未覆盖」窗口）。
                commit(enabled)
                // 等待至少 1 帧（建议 2 帧）确保新主题已组合并提交。
                awaitSettleFrames()
                _phase.value = HudThemeCurtainPhase.REVEALING
                val revealed = CompletableDeferred<Int>()
                revealedSignal = revealed
                // REVEALING 回执超时 → 直接 IDLE（不移除页面、不改导航）。
                withTimeoutOrNull(HudTransitionTokens.RevealTimeoutMs.toLong()) { revealed.await() }
            } finally {
                // 取消 / 完成 / 超时统一收口：清除幕布回 IDLE；已提交保持新
                // 主题、未提交保持旧主题（fail-open，D-10）。
                _phase.value = HudThemeCurtainPhase.IDLE
                _snapScheme.value = false
                _target.value = null
                coveredSignal = null
                revealedSignal = null
            }
        }
    }

    /** 幕布覆盖完成回执（generation 不符则忽略，防过期回调）。 */
    fun onCovered(generation: Int) {
        if (generation == _generation.intValue) coveredSignal?.complete(generation)
    }

    /** 幕布揭示完成回执（generation 不符则忽略，防过期回调）。 */
    fun onRevealed(generation: Int) {
        if (generation == _generation.intValue) revealedSignal?.complete(generation)
    }

    /** 释放协程作用域（宿主 onDispose 调用）。 */
    fun dispose() {
        scope.cancel()
    }
}

/** 主题幕布状态机相位（§5.4）。 */
enum class HudThemeCurtainPhase {
    /** 空闲：无转场。 */
    IDLE,

    /** 幕布覆盖中：完成回执 [CyberpunkThemeTransitionController.onCovered]。 */
    COVERING,

    /** 幕布不透明：提交设置值 + 换帧等待（snapScheme=true）。 */
    SWAPPING,

    /** 幕布揭示中：完成回执 [CyberpunkThemeTransitionController.onRevealed]。 */
    REVEALING,
}

/**
 * 便捷装配（宿主 MainActivity / 未来 PagingShell 接线共用）：创建控制器
 * 并随组合销毁自动 dispose。主题开关写入仍由 [commit] 单点承接（经
 * ThemeFlags 后开者胜裁决）。
 */
@Composable
fun rememberCyberpunkThemeTransitionController(
    scope: CoroutineScope,
    currentValue: () -> Boolean,
    commit: (Boolean) -> Unit,
): CyberpunkThemeTransitionController {
    val controller = androidx.compose.runtime.remember(scope) {
        CyberpunkThemeTransitionController(
            scope = scope,
            currentValue = currentValue,
            commit = commit,
        )
    }
    androidx.compose.runtime.DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    return controller
}
