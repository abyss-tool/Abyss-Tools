package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentBar
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme

/**
 * M3E 进度指示族（U2 收口，方案 §5「LoadingState / 进度」行 + §7 动效编排）：
 *
 *  - [AbyssLoadingIndicator]：短等待（<2s，如读回断言 / 单命令执行 / 检查更新）
 *    —— material3 1.5.0 稳定的 shape-morphing `LoadingIndicator`；
 *  - [AbyssWavyProgress]：长任务（备份导出 / 恢复、深度扫描、转码作业、
 *    APK 与补丁下载、整包自更新）—— 1.5.0 稳定的 `LinearWavyProgressIndicator`；
 *  - [AbyssFloatingToolbar]：悬浮工具栏（终端页等 64dp 高、48dp 触控目标，
 *    方案 §6.3）—— 1.5.0 稳定的 `HorizontalFloatingToolbar` 薄封装。
 *
 * 三条禁令的组件侧落地（方案 §7）：
 *  ① 不用无限转圈代表「等系统接受」—— 有进度就走 determinate（调用方
 *     负责阶段文案，组件不编造阶段）；
 *  ② `rememberReducedMotion()` 命中时一律直切为静态确定态（1.5.0 的
 *     morph / wave 动画不随 reduced motion 自动关闭，必须显式降级 ——
 *     方案 §5 验收「reduced motion 下显示静态确定态而非无限转圈」），
 *     fail-open 策略沿用 Motion.kt 既有语义；
 *  ③ 零新依赖：三个 API 全部来自既钉 BOM 2026.12.00（material3 1.5.0）。
 *     实验性登记（ARC-006 FR-004，CI run #47921657754 实证）：仅
 *     LoadingIndicator 带 @ExperimentalMaterial3ExpressiveApi（ERROR 级）
 *     —— 在本组件集中 OptIn，业务页零扩散；LinearWavyProgressIndicator
 *     与 HorizontalFloatingToolbar 均已转稳定，无需登记。
 *
 * N-UPD-005（P0）：进度条末端 stop indicator 小圆点根治 —— material3 1.5.0
 * 确定态 LinearProgressIndicator / LinearWavyProgressIndicator 默认在轨道
 * 末端绘制 stop indicator 小圆点（LinearTrackStopIndicatorSize），全部下载
 * 类进度条末端常驻一个小点，用户可见缺陷。本封装显式关闭：
 *  - LinearProgressIndicator → drawStopIndicator = {}（空 lambda 即禁用）；
 *  - LinearWavyProgressIndicator determinate → stopSize = 0.dp。
 * 一处收口全仓生效（20 个调用点全部经此封装，无裸调）；不定态 wavy 无
 * stopSize 参数、无末端小点，不动。StatusChip 状态圆点与文案省略号不受
 * 影响（那是语义载体，不是装饰）。防回潮门禁：tools/progress_indicator_lint.py
 * （local_gate [18/18]）—— 业务页裸调 M3 进度条且未显式关闭 stop 参数即红。
 *
 * 颜色 / 形状 / 动效全部走主题 token（组件不自带 colorScheme 覆盖）；
 * 本文件位于 core:designsystem 调色板定义层（ui_token_lint 豁免面）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AbyssLoadingIndicator(
    modifier: Modifier = Modifier,
    /** 确定进度（0f..1f）；null = 不定态（morph 循环）。 */
    progress: (() -> Float)? = null,
) {
    // N-UI-008 §17 · HUD 档确定态 → 分段式数据条（参考图弹药/生命条语汇；
    // 静态直画零新增动画，四档动效全兼容，reduced-motion 无需降级分支）。
    // 不定态不接管（morph 循环无分段等价物，颜色随 HUD 派生色板自动适配）。
    if (progress != null && LocalHudTheme.current != null) {
        HudSegmentBar(progress = progress, modifier = modifier)
        return
    }
    if (rememberReducedMotion()) {
        // 直切语义（Motion.kt 总闸）：静态确定态 —— 有进度显示进度，
        // 无进度停在轨道起点（不播任何循环动画）。
        // N-UPD-005（P0）：drawStopIndicator 空 lambda —— 关闭确定态轨道末端的
        // stop indicator 小圆点（1.5.0 默认 drawStopIndicator(...) 会画 4dp 圆点）。
        LinearProgressIndicator(
            progress = progress ?: { 0f },
            modifier = modifier,
            drawStopIndicator = {},
        )
    } else if (progress != null) {
        LoadingIndicator(progress = progress, modifier = modifier)
    } else {
        LoadingIndicator(modifier = modifier)
    }
}

/** 长任务波浪进度（方案 §5 长任务清单）；reduced motion 直切静态确定态。 */
@Composable
fun AbyssWavyProgress(
    modifier: Modifier = Modifier,
    /** 确定进度（0f..1f）；null = 不定态（波幅往复）。 */
    progress: (() -> Float)? = null,
    /** 轨道高度；默认 4dp 与 M3 基线一致，主下载进度可传 10~12dp 加粗。 */
    trackHeight: Dp = 4.dp,
) {
    // N-UI-008 §17 · HUD 档确定态 → 分段式数据条（与 AbyssLoadingIndicator
    // 同口径；20 个下载/备份/扫描类调用点经两封装自动继承）。
    if (progress != null && LocalHudTheme.current != null) {
        HudSegmentBar(progress = progress, modifier = modifier, barHeight = trackHeight)
        return
    }
    val thick = trackHeight > 4.dp
    val strokePx = with(LocalDensity.current) { (trackHeight - 2.dp).toPx() }
    val thickStroke = if (thick) remember(strokePx) {
        Stroke(width = strokePx, cap = StrokeCap.Round)
    } else null
    val sizedMod = if (thick) modifier.height(trackHeight) else modifier
    if (rememberReducedMotion()) {
        // N-UPD-005（P0）：与 AbyssLoadingIndicator 同款 —— 关闭确定态末端
        // stop indicator 小圆点（reduced motion 降级路径同样不能带点）。
        LinearProgressIndicator(
            progress = progress ?: { 0f },
            modifier = sizedMod,
            drawStopIndicator = {},
        )
    } else if (progress != null) {
        // N-UPD-005（P0）：stopSize = 0.dp —— determinate 默认
        // WavyProgressIndicatorDefaults.LinearTrackStopIndicatorSize 会在轨道
        // 末端画小圆点（20 个下载类调用点全部经此封装收口）。
        LinearWavyProgressIndicator(
            progress = progress,
            modifier = sizedMod,
            stopSize = 0.dp,
            stroke = thickStroke ?: WavyProgressIndicatorDefaults.linearIndicatorStroke,
            trackStroke = thickStroke ?: WavyProgressIndicatorDefaults.linearTrackStroke,
        )
    } else {
        // 不定态无 stopSize 参数、无末端小点（波幅往复形态），保持默认。
        LinearWavyProgressIndicator(
            modifier = sizedMod,
            stroke = thickStroke ?: WavyProgressIndicatorDefaults.linearIndicatorStroke,
            trackStroke = thickStroke ?: WavyProgressIndicatorDefaults.linearTrackStroke,
        )
    }
}

/**
 * 悬浮工具栏（方案 §6.3 终端页底部工具栏位）：64dp 高、16dp 外边距由
 * 调用方编排（与 M3 toolbar 规范一致）；内部条目触控目标由调用方保证
 * ≥48dp（方案 §8 无障碍红线）。仅薄封装 —— 不吸收 API 面，1.5.0 后续
 * 参数（scrollBehavior / colors 等）按需在调用点透传，避免本仓二次
 * 封装漂移。reduced motion 下工具栏本身无进场动画（M3 默认），无需降级。
 */
@Composable
fun AbyssFloatingToolbar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    // expanded：1.5.0 悬浮工具栏为可展开形态（leadingContent / trailingContent
    // 随展开揭示）—— 本封装不使用展开位，恒传 false（收起态 = 经典 64dp 条）。
    HorizontalFloatingToolbar(expanded = false, modifier = modifier, content = content)
}
