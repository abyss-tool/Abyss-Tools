package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme

/**
 * 屏幕级共享元素过渡基建（过渡动画优化：卡片 → 详情「容器变换」）。
 *
 * 动效参数全部取共享元素库默认（enter/exit = 库内 fadeIn/fadeOut、
 * boundsTransform = 库默认弹簧）—— 本文件零自写 tween/spring（ui_token_lint
 * T3a/T3b 同口径；与 Motion.kt 的 motionScheme 归口互补：sharedBounds 的
 * bounds 动画规格由库内 motion token 供给，业务侧不持有任何动效常量）。
 *
 *  - 无障碍：[rememberReducedMotion] 命中（系统「移除动画」）→ 不挂
 *    sharedBounds，转场退回既有 PUSH/POP 滑动淡切 / 直切语义，零新增闪屏；
 *  - Mono 档（ARC-012「不引入新动效」）：同上直落既有转场，容器变换
 *    只在非 Mono 档生效（与 entranceStagger 的 Mono 收敛同款裁决）；
 *  - 缺 scope 优雅降级：两个 CompositionLocal 由 app 壳（AbyssRoot）
 *    提供；预览 / 分页壳（Fragment 独立组合树）等未接线处读到 null →
 *    修饰符原样返回，零崩溃、零重复键。
 *
 * 消费面（业务页零直接动画 API，与玻璃纪律同构）：
 *   来源卡：GatedToolCard / PluginCard 容器上挂 [abyssSharedBounds]；
 *   目标页：AbyssRoot 内容槽同 key —— push/pop 期间 bounds 空间连续
 *   （Material 容器变换：列表卡无缝展开成全屏详情）；无匹配来源
 *   （横幅直进 / 进程恢复 / 搜索外入口）时 sharedBounds 自动零效果，
 *   转场退回既有滑动淡切，零特殊分支。
 */

/** 卡片 → 详情共享 bounds 的匹配键（来源卡与目标页的单一事实源）。 */
object AbyssSharedBoundsKeys {
    fun tool(id: String): String = "abyss:tool:$id"
    fun plugin(id: String): String = "abyss:plugin:$id"
}

/** 屏幕壳提供的共享过渡作用域；null = 未接线（降级为普通转场）。 */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** 当前屏的转场作用域（AnimatedContent 内容槽提供）；null = 未接线。 */
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 容器变换修饰符：同 key 的来源卡与目标页在 push/pop 转场期间共享
 * bounds —— 卡片「无缝展开」成详情页，pop 反向收回原卡位。挂载顺序
 * 约定：置于尺寸修饰符之后、clip/背景之前 —— bounds 取卡片完整槽位，
 * 圆角裁剪留在 child 侧（overlay 渲染时仍生效，见 sharedBounds 文档）。
 *
 * 匹配不到来源、或无障碍 / Mono / 缺 scope 命中时无任何效果（等同未挂）。
 */
@Composable
fun Modifier.abyssSharedBounds(key: String): Modifier {
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val navScope = LocalNavAnimatedVisibilityScope.current ?: return this
    if (rememberReducedMotion()) return this
    if (LocalMonoTheme.current) return this
    return with(sharedScope) {
        sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = navScope,
        )
    }
}
