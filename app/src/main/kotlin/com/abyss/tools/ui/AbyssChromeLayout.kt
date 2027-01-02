package com.abyss.tools.ui

/**
 * P8-A · AbyssRoot.kt 拆分产物（N-ENG-012 台账销记批）。
 * 提取式迁移：代码逐字保留，行为零变化；可见性仅按跨文件引用最小放宽。
 */
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.glass.AbyssGlassBottomBar
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.hud.HudChrome
import com.abyss.tools.core.designsystem.theme.hud.HudOverlay
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.HudDockBar
import com.abyss.tools.core.designsystem.theme.hud.HudGlassNavRail
import com.abyss.tools.core.designsystem.theme.hud.hudRailWidth
import com.abyss.tools.core.appearance.AppearanceBackdrop
import com.abyss.tools.core.designsystem.glass.GlassLayerBackdrop
import com.abyss.tools.core.designsystem.glass.activeLiquidNavHost
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.abyss.tools.core.designsystem.glass.AbyssNavPagerSync
import androidx.compose.foundation.layout.BoxScope

@Composable
internal fun AbyssChromeDispatch(
    backStack: AbyssBackStack,
    screenHost: @Composable () -> Unit,
    bottomItems: List<AbyssNavItem>,
    compactWidth: Boolean,
) {
                // ── U2 收口③：窗口自适应导航派发（§5 验收：三种窗口切换不丢栈）──
                // 窄屏（<600dp）保留既有玻璃底栏布局（方案裁决：手机不换壳，
                // 玻璃只做装饰层）；中等/展开宽度包进 NavigationSuiteScaffold
                // （material3-adaptive-navigation-suite 1.5.0，BOM 既带）——
                // 按 WindowAdaptiveInfo 自动在六型导航形态间切换（1.5.0 起
                // shortNavigationBar* / wideNavigationRail* 官方裁决，不硬编码
                // 单型）；详情页（stack > 1）沿用「导航隐藏」既有语义。
                //
                // ── N-UI-008 §14 · 赛博布局批次（2026-12-13 用户裁决）──────
                // 「我允许你更改应用整体布局，不过仅限于赛博朋克2077开启时。
                // 不开启时还是原来那样」：开启态（HUD 作用域）整体布局为
                // 「内容舱 + 右舷舰轨」（§15 修订：用户指令「把导航栏移到
                // 右边」—— 导航迁至右侧全高编号舰轨，全宽度统一（不再按
                // compactWidth 双形态派发）；详情页舰轨隐藏，与「导航隐藏」
                // 既有语义同构；关闭态本分支不组合，下方两条原路径逐字保留
                // （AC-1 零漂移口径延续）。布局切换无过渡动画（N-ANIM-003
                // 换页动效下线裁决延续：一律直切）。
                val cyberpunkLayout = LocalHudTheme.current != null
                if (cyberpunkLayout) {
                    // §18 去遮挡（用户指令「有些装饰互相遮挡，修复问题」）：
                    // 开启态内容舱顶部净空 —— 页顶装饰条（读数条 + 启动文本
                    // + 阶梯线 + 点阵带 = HudOverlayChrome.Height）与页面
                    // 标题自此互不遮挡；关闭态不进分支（原布局逐字保留，AC-1）。
                    val hudTopInset = HudChrome.ContentTopClearance
                    if (backStack.showBottomBar && compactWidth) {
                        // §28 视频贴近重构（2026-12-21 用户指令「让其更加贴近
                        // 这段视频，允许完全重构结构，UI，风格」）：紧凑宽度导航
                        // 迁至**底部舰坞**（参考视频底部括号页签行）—— 舰坞占
                        // 真实布局位（内容舱在其上，不遮挡内容）；右舷舰轨
                        // 自此只在展开宽度派发（下方分支）。
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(top = hudTopInset),
                            ) {
                                screenHost()
                            }
                            HudDockBar(
                                items = bottomItems,
                                selectedIndex = backStack.tabIndex,
                                // 换页动效已下线（N-ANIM-003）：舰坞点按
                                // 直提 selectTab，直切换页。
                                onSelect = { index -> backStack.selectTab(index) },
                            )
                        }
                    } else if (backStack.showBottomBar) {
                        // 展开宽度（≥600dp）：内容舱 + 右舷舰轨（§15 右舷裁决延续）。
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .padding(top = hudTopInset),
                            ) {
                                screenHost()
                            }
                            // §15 右舷舰轨：内容舱在左，舰轨靠右舷（Row 尾槽）。
                            HudGlassNavRail(
                                items = bottomItems,
                                selectedIndex = backStack.tabIndex,
                                // 换页动效已下线（N-ANIM-003）：舰轨点按
                                // 直提 selectTab，直切换页。
                                onSelect = { index -> backStack.selectTab(index) },
                                expanded = !compactWidth,
                                modifier = Modifier.fillMaxHeight(),
                            )
                        }
                    } else {
                        // 详情页：舰轨隐藏（沉浸语义），内容舱整屏（顶部净空
                        // 同口径 —— 页顶装饰条仍在位）。
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = hudTopInset),
                        ) {
                            screenHost()
                        }
                    }
                } else if (!compactWidth && backStack.showBottomBar) {
                // ── N-UI-003 R05 v2（回退方案落地，v0.11.82 P0 崩溃修正）────
                // 双页拖动预览被三重 runtime 契约证死（N-UI-003 0.4 变更记录
                // 有完整裁决）：① 同键 SaveableStateProvider 并存触发
                // require(key !in registries) 卫语句 —— 首拖必崩；② provider
                // 恢复在组合期读 savedStates、退场落笔在应用期 onDispose，
                // 同帧互换必读空 map；③ rememberSaveable autoKey 源自组合位置
                // 复合键哈希，跨调用点（预览层 vs AnimatedContent）永不匹配，
                // holder 接力成功、内层状态仍全新（Robolectric 实证），而
                // movableContent 与 AnimatedContent 转场不兼容（同时调用非法）。
                // 故拖动页反馈降级为 draw-phase 缩淡形变（历史裁决）；N-ANIM-003
                // 起拖动页反馈整体下线 —— 拖动只动底栏液滴指示器，页面纹丝不动，
                // 路由提交发生在吸附动画收尾（endDrag onSettle → selectTab）。
                // （§14 赛博布局批次：以下 NavigationSuiteScaffold / 窄屏底栏
                // 双形态仅关闭态可达 —— 开启态由上方舰轨分支整体接管。）
                    NavigationSuiteScaffold(
                        navigationSuiteItems = {
                            bottomItems.forEachIndexed { index, item ->
                                item(
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(item.label) },
                                    selected = backStack.tabIndex == index,
                                    // 换页动效已下线（N-ANIM-003 整体删除）：
                                    // rail 点按直提 selectTab，直切换页。
                                    onClick = { backStack.selectTab(index) },
                                )
                            }
                        },
                        // N-BG-002 §3.1 层级语义修复（U2③ 缺陷收口）：scaffold
                        // 容器必须透明 —— 默认 containerColor =
                        // colorScheme.background（不透明 Surface）会把采样源 Box
                        // 下方的背景平面（动态背景 / 应用内壁纸 / 静态
                        // AppearanceBackdrop）整层盖住，中/宽屏（≥600dp）丢失
                        // 全部背景能力，与窄屏玻璃底栏「背景可见」的层级语义
                        // 冲突。透明化后背景透出；rail 语义层（选中指示器 /
                        // item 配色）仍走 M3 默认，M3 语义与玻璃装饰各归其位。
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        // rail / 底栏容器同口径透明：calculateFromAdaptiveInfo
                        // 在宽屏矮窗口（minHeight compact）或 tabletop 姿态
                        // 派发 NavigationBar 型 —— 该型容器色也必须让背景透出。
                        navigationSuiteColors = NavigationSuiteDefaults.colors(
                            wideNavigationRailColors = WideNavigationRailDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onBackground,
                            ),
                            navigationBarContainerColor = Color.Transparent,
                        ),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            screenHost()
                        }
                    }
                } else {
                    screenHost()
                }
}

/**
 * P8-A 拆分 · HUD 页顶装饰覆盖层 + 窄屏液态玻璃底栏（原 AbyssRoot.kt 采样源 Box 之后的两段，逐字迁移）。
 */
@Composable
internal fun BoxScope.AbyssChromeOverlayBar(
    backStack: AbyssBackStack,
    bottomItems: List<AbyssNavItem>,
    compactWidth: Boolean,
    pagerSync: AbyssNavPagerSync?,
    effectiveBackdrop: GlassLayerBackdrop?,
    navIndicatorStyle: AbyssIndicatorStyle,
) {
            // ── N-UI-008 M1 → 合并批次 · HUD 页顶装饰条覆盖层 ─────────────
            // 仅主题开启时组合（非该态 if 早退零成本）：微码 / ZONE 状态 /
            // 警示三角 / 结构分隔线；纯装饰不进无障碍树、穿透点击；z 序：
            // 内容之上（§14 赛博布局批次：开启态舰轨之上、底栏不组合 ——
            // 舰轨顶部簇由 TopClearance 让位；穿透点击不拦截槽位触控）。
            // 合并批次：原赛博档双覆盖层与 glitch 宿主随夜之城整档替换
            // 路线退役删除（换装瞬间由 animateHudScheme 420ms 线族渐变承接）。
            // §18 去遮挡：右舷舰轨在位（展开宽度的顶层 tab 态）时传舰轨宽度
            // （hudRailWidth）—— 页顶装饰簇收缩到内容舱内绘制，不再越过舰轨
            // 分界与舰轨装饰互相遮挡；§28 舰坞态（紧凑宽度）/ 详情页 / 关闭态
            // 整宽原样（AC-1）。
            HudOverlay(contentInsetEnd = if (LocalHudTheme.current != null && backStack.showBottomBar && !compactWidth) {
                hudRailWidth(expanded = true)
            } else {
                0.dp
            })

            // 液态玻璃底栏（悬浮于内容之上，真实折射背后内容）—— U2 收口③：
            // 仅窄屏渲染；中/宽屏由 NavigationSuiteScaffold 的 rail 族接管。
            // N-UI-008 §14 赛博布局批次（§15 修订为右舷）：开启态导航由右舷
            // 舰轨接管，底栏（含 HUD 悬浮模块档）不再组合 —— 原「悬浮模块」用户指令在
            // 关闭态原样成立（HUD 档不存在第二消费方，无死分支）。直接读
            // LocalHudTheme（舰轨派发 val 在采样源 Box 内层作用域，不跨层）。
            if (LocalHudTheme.current == null && backStack.showBottomBar && compactWidth) {
                // ARC-012 §7.5：Mono 档底栏为全宽实底栏（非悬浮胶囊）—— 去掉
                // 玻璃胶囊的悬浮边距，紧贴屏幕边缘 + 安全区（零回归不变）；
                // 默认玻璃档保留胶囊悬浮边距（16/10dp）。
                val solidBar = LocalMonoTheme.current
                // LG-NAV-002：实验栏的宿主边距随容器外观（悬浮胶囊 / 贴底坞 / 紧凑岛）；
                // Mono / 主题专属底栏优先接管时链接为空 → 边距回到实际渲染者。
                val liquidNav = activeLiquidNavHost()
                AbyssGlassBottomBar(
                    backdrop = effectiveBackdrop,
                    items = bottomItems,
                    selectedIndex = backStack.tabIndex,
                    // N-UI-016：点按 → 画布连续平移动画（animateScrollToPage，
                    // 落位提交由 settledPage 流统一收口）；同步器缺位（画布
                    // 外 / 重建窗口）回退直提 selectTab。
                    onSelect = { index ->
                        val sync = pagerSync
                        if (sync != null) sync.onTabClick(index) else backStack.selectTab(index)
                    },
                    pagerSync = pagerSync,
                    // FEAT-033：滑动指示器双样式（FROSTED 默认 / CLEAR 清透玻璃）；
                    // 档位只换 droplet 绘制参数，不进 motion 的 remember key。
                    indicatorStyle = navIndicatorStyle,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .then(
                            when {
                                solidBar -> Modifier
                                // 实验栏：容器外观自报边距（贴底坞贴边、悬浮胶囊留边）。
                                liquidNav != null -> Modifier.padding(
                                    horizontal = liquidNav.horizontalInset,
                                    vertical = liquidNav.bottomInset,
                                )
                                else -> Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            },
                        ),
                )
            }
}
