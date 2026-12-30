package com.abyss.tools.ui

/**
 * P8-A · AbyssRoot.kt 拆分产物（N-ENG-012 台账销记批）。
 * 提取式迁移：代码逐字保留，行为零变化；可见性仅按跨文件引用最小放宽。
 */
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.abyss.tools.core.designsystem.glass.AbyssNavPagerCanvas
import com.abyss.tools.core.designsystem.theme.translucentBackdropSurfaces
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudBackdrop
import com.abyss.tools.core.designsystem.glass.AbyssNavPagerSync

@Composable
internal fun AbyssScreenHost(
    backStack: AbyssBackStack,
    pagerSync: AbyssNavPagerSync?,
    transparencyLive: Boolean,
    composeScreen: @Composable (Screen) -> Unit,
) {
                    // N-UI-016 · 连续画布分页壳：四主页面同框 HorizontalPager，
                    // 拖动 / 吸附 / 点击全程连续平移（摄像头 1:1，零分段）。
                    // AnimatedContent 语义收窄为「画布 ↔ 画布外屏幕」两级派发：
                    // tab 间切换在画布内部完成 —— 目标态在四画布根之间变化时
                    // 键恒为 [AbyssNavPagerShellKey]，本层不重组合（零重建跳变）；
                    // SaveableStateProvider 键控组合语义不变（composeScreen 内
                    // stateHolder 按屏键控，画布重建 / 详情往返滚动位置原位恢复）。
                    AnimatedContent(
                        targetState = if (pagerSync != null) AbyssNavPagerShellKey else backStack.current,
                        transitionSpec = {
                            EnterTransition.None togetherWith ExitTransition.None
                        },
                        label = "abyss-screen",
                    ) { target ->
                        // N-UI-016 v3（issue #374 崩溃根治）：派发只认 target 身份，
                        // 不再并列读当下 pagerSync。旧判式
                        // `target === 壳键 && pagerSync != null` 在过渡窗口内必然
                        // 失配：出向内容（target === 壳键）由 AnimatedContent 过渡
                        // 保留组合，读的是**当下** pagerSync —— 离开四主根（push
                        // 二级页 / Anur）的同一帧里 pagerSync 已翻空，壳键被旧判式
                        // 漏进 else 分支执行 `target as Screen`，即
                        // ClassCastException。修复：壳键分支内部处理同步器缺位 ——
                        // 缺位 = 画布已离场的过渡帧，以当前 tab 根屏兜底直渲染
                        //（页键同 stateKey）；None/None 直切收口后 targetState 落回
                        // Screen，画布重建 / 零跳变语义不变。
                        if (target === AbyssNavPagerShellKey) {
                            val sync = pagerSync
                            if (sync != null) {
                                AbyssNavPagerCanvas(
                                    sync = sync,
                                    key = { page -> NavPagerRootScreens[page].stateKey() },
                                ) { page ->
                                    composeScreen(NavPagerRootScreens[page])
                                }
                            } else {
                                // 过渡帧兜底：画布已离场，直渲染当前 tab 根屏
                                //（透明玻璃观感与画布在位时一致 —— 不透明底色
                                // 语义只属详情页，根屏不铺底色）。
                                composeScreen(navPagerShellExitFallbackScreen(backStack.tabIndex))
                            }
                        } else {
                            // 画布外屏幕：push 栈详情页 + Anur 根（栏外直达档）
                            // —— N-WP-003 0.4 起二级界面不透明语义逐字保留。
                            val screen = target as Screen
                            // N-WP-003 变更记录 0.4（用户反馈收口）：二级界面（详情页）不再透明 ——
                            // 点开二级界面时整页透明是用户明确反馈的问题；顶层 tab 保留
                            // 「背景从卡片下透出」的既有玻璃设计，push 进栈的详情页在壳层
                            // 铺不透明底色（background role 不受 translucentBackdropSurfaces
                            // 影响、恒不透明），恢复「实页」观感。直切换页下无转场期叠影，
                            // 该底色不承担防叠影职责，只承载详情页不透明语义。
                            // N-WP-008 补丁二轮（用户反馈「点开二级界面壁纸桥无法生效」）：
                            // 透传生效时详情页让位 —— 不透明底色会整屏盖住系统壁纸层，
                            // 桥开时壁纸应直达详情页（与顶层 tab 同一观感），仅桥关 /
                            // 透传未生效时保留 N-WP-003 0.4 的不透明语义（回滚零变化）。
                            // N-UI-008 M5 → 合并批次：HUD 档下该不透明底色位换装
                            // hudBackdrop（结构与顶层 tab 同源同观感，详情页不再是
                            // 平铺近黑）；其余档位逐字保留现状。
                            val detailOpaqueScreen = isDetailOpaqueScreen(screen)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (detailOpaqueScreen && !transparencyLive) {
                                            if (LocalHudTheme.current != null) {
                                                // N-UI-008 M5：详情页不透明底色位换装
                                                // hudBackdrop —— 一层 colorScheme.background
                                                // 会盖住根 Box 的 HUD 栅格（全局覆盖
                                                // 断点，§5.1 锚点 6）。
                                                Modifier.hudBackdrop()
                                            } else {
                                                Modifier.background(
                                                    MaterialTheme.colorScheme.background,
                                                )
                                            }
                                        } else {
                                            Modifier
                                        },
                                    ),
                            ) {
                                composeScreen(screen)
                            }
                        }
                    }
}

/**
 * 二级页（push 进栈的详情页）不透明底色判定 —— N-WP-003 0.4 / N-UI-008 M5 语义逐字保留：
 * 仅四个根 tab 透明（背景从卡片下透出），其余屏幕铺不透明底色。
 */
internal fun isDetailOpaqueScreen(screen: Screen): Boolean = screen !is Screen.Dashboard &&
    screen !is Screen.NavHub &&
    screen !is Screen.Settings &&
    screen !is Screen.PluginHub
