package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

/**
 * 屏幕级共享元素过渡基建 —— **已下线（no-op 保留一代）**。
 *
 * N-ANIM-002（用户产品指令 2026-12-10：「有模块飞过去，不要了」）：
 * 容器变换（Material Container Transform / `sharedBounds`）是「模块
 * 飞过去」的唯一来源 —— 卡片被拉伸成整页、bounds 空间连续跨页飞行。
 * 本文件降级为 **no-op**（修饰符原样返回，零效果零开销）保留一个发布
 * 版本，随后整文件删除（规格 §8.2 三级回滚：P1 可原样恢复）。
 *
 * 卡片 → 详情的视觉连续性由 **Circular Reveal**（`abyssCircularReveal`，
 * 点击点为圆心水波式扩散，`N-ANIM-001` 资产）承接；无圆心入口诚实直切，
 * 不编造动效（§1 决策摘要）。
 *
 * 以下符号保留仅为编译兼容（消费点已全部删除），下一发布批次随本文件
 * 一并删除；`motion_transition_lint` M1 在 no-op 期间命中本文件属预期
 * （P0 TODO 形态），P4 删除后转 strict 清零。
 */
object AbyssSharedBoundsKeys {
    fun tool(id: String): String = "abyss:tool:$id"
    fun plugin(id: String): String = "abyss:plugin:$id"
}

/** 已下线：壳层不再提供；保留定义仅供存量编译（下一批次随文件删除）。 */
@Suppress("unused")
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** 已下线：壳层不再提供；保留定义仅供存量编译（下一批次随文件删除）。 */
@Suppress("unused")
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 容器变换修饰符 —— **no-op（N-ANIM-002 FR-005 零飞行）**：原样返回，
 * 零效果零开销。跨页元素飞行 / 拉伸 / 形变已全链路下线；卡片 → 详情
 * 视觉连续性由 [abyssCircularReveal] 圆形揭示承接。
 */
@Composable
fun Modifier.abyssSharedBounds(key: String): Modifier = this
