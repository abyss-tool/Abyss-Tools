package com.abyss.tools.ui.paging

import android.app.ActivityManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.view.ContextThemeWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.abyss.tools.R
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.PagingLabelVisibility
import com.abyss.tools.core.common.PagingMotionTokens
import com.abyss.tools.core.common.RenderSafeMode
import com.abyss.tools.core.common.background.WallpaperSourceInputs
import com.abyss.tools.core.common.background.WallpaperSourceKind
import com.abyss.tools.core.common.background.WallpaperSourceResolver
import com.abyss.tools.core.common.wallpaper.WallpaperSourceChoice
import com.abyss.tools.core.designsystem.component.ExecConsoleWindow
import com.abyss.tools.core.designsystem.glass.AbyssBottomBarHeight
import com.abyss.tools.core.designsystem.glass.AdaptiveGlass
import com.abyss.tools.core.designsystem.glass.GlassBackgroundProfile
import com.abyss.tools.core.designsystem.glass.GlassProfile
import com.abyss.tools.core.designsystem.glass.resolveGlassProfile
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.hud.HudOverlay
import com.abyss.tools.core.designsystem.theme.hud.HudTheme
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudBackdrop
import com.abyss.tools.core.designsystem.theme.emberribbon.emberTopGlow
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryTideCanvas
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampCanvas
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelCanvas
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.translucentBackdropSurfaces
import com.abyss.tools.core.appearance.AppearanceBackdrop
import com.abyss.tools.core.appearance.FrostSpec
import com.abyss.tools.core.appearance.LocalAppearanceSettings
import com.abyss.tools.core.appearance.monoEnforced
import com.abyss.tools.feature.background.AnimatedBackgroundLayer
import com.abyss.tools.feature.background.BackgroundPlaybackState
import com.abyss.tools.feature.background.rememberBackgroundEnv
import com.abyss.tools.feature.background.rememberPlaylistAssetId
import com.abyss.tools.feature.background.rememberResolvedBackground
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.wallpaper.InAppWallpaperLayer
import com.abyss.tools.feature.wallpaper.rememberCustomWallpaperPlayback
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.bottomnavigation.LabelVisibilityMode
import java.io.File

/**
 * 分页过渡壳装配（N-UI-004 §4.4 视图树）：
 *
 * ```
 * DecorView（setContent 的 Compose 内容）
 * └─ AndroidView → PagingShellRoot (FrameLayout, Theme.Abyss.Paging 包裹 inflate)
 *    ├─ AbyssBackdropHost (ComposeView, 全局唯一背景 composition)
 *    ├─ ElasticOverScrollLayout (NestedScrollingParent3)
 *    │   └─ ViewPager2 (offscreenPageLimit=1 / FlatPageTransformer / EdgeEffectFactory)
 *    │       └─ RecyclerView → ComposeTabFragment 的 itemView
 *    │           └─ ComposeView (透明根) → nestedScrollInterop → 子栈内容
 *    └─ BottomNavigationView (4 item / LABELED / 关闭选中位移)
 * ```
 *
 * flag 关闭（PAGING_BRIDGE_V1 = false）时 [install] 不可达（编译期消除），
 * 旧壳逐字保留（FR-001）。
 */
class PagingShellController private constructor(
    val rootView: FrameLayout,
    private val elasticLayout: ElasticOverScrollLayout,
    private val navController: NavLinkController,
    val wallpaperController: InAppWallpaperController,
    /** 玻璃降级档（AbyssBackdropHostContent 读取并经 BackdropBridge 发布）。 */
    val glassProfile: GlassProfile,
) {

    /** 依赖快照（MainActivity 主 composition 每次重组推入；跨 composition 传值不传生命周期）。 */
    var deps by mutableStateOf<PagingShellDeps?>(null)

    /** 当前 tab 索引镜像（NavLinkController 状态的稳定读口）。 */
    val currentTabIndex: Int get() = navController.currentTabIndex

    /** 动态背景链激活态（AbyssBackdropHost 发布；WallpaperScreen 消费）。 */
    var dynamicBackgroundActive by mutableStateOf(false)

    /** 动效总闸缓存（详情页 / 降级矩阵合算）。 */
    private var motionEnabled = true

    /** 当前 tab 顶层态缓存（详情页横滑禁用合算）。 */
    private var currentTabTopLevel = true

    /** 子栈读取（§5.3：tab:{index}: 命名空间的栈本体在 NavLinkController）。 */
    fun stack(index: Int) = navController.stack(index)

    /** 程序化切页（深链 / 返回键 / ToolScreen 直达）。 */
    fun selectTab(index: Int, smooth: Boolean) = navController.selectTab(index, smooth)

    /** 当前 tab 屏幕态上报（PagingTabContent 的 LaunchedEffect 驱动，§6.4）。 */
    fun onCurrentTabStateChanged(topLevel: Boolean, motionEnabled: Boolean) {
        currentTabTopLevel = topLevel
        this.motionEnabled = motionEnabled
        applyInputState()
        elasticLayout.setMotionEnabled(motionEnabled)
    }

    private fun applyInputState() {
        // §6.4 开关矩阵：横滑 = 顶层 ∧ 动效开（详情页 / reducedMotion / Mono /
        // SafeMode / LowRam 一律关闭横滑）
        navController.setUserInputEnabled(currentTabTopLevel && motionEnabled)
    }

    /** 状态保存（MainActivity.onSaveInstanceState 调用，§6.2）。 */
    fun saveState(outState: Bundle) = navController.saveState(outState)

    /** 壳卸载：复位全局单例（BackdropBridge / BarInsetPolicy / active 引用）。 */
    fun detach() {
        if (active === this) active = null
        BackdropBridge.reset()
        BarInsetPolicy.reset()
    }

    companion object {
        /** 当前挂载的壳（Fragment 侧读依赖快照；@Volatile 防 Fragment 重建瞬态读到旧引用）。 */
        @Volatile
        var active: PagingShellController? = null
            private set

        /**
         * 装配（MainActivity 派发层调用，仅 PAGING_BRIDGE_V1 && compactWidth 可达）。
         * ContextThemeWrapper(Theme.Abyss.Paging) 包裹整个 inflate（D1）——
         * Theme.Abyss（平台主题）与冷启动 windowBackground 零改动。
         */
        fun install(activity: FragmentActivity, savedState: Bundle?): PagingShellController {
            val themed = ContextThemeWrapper(activity, R.style.Theme_Abyss_Paging)
            val root = LayoutInflater.from(themed).inflate(R.layout.abyss_pager_shell, null) as FrameLayout
            val backdropHost = root.findViewById<ComposeView>(R.id.abyss_backdrop_host)
            val elastic = root.findViewById<ElasticOverScrollLayout>(R.id.abyss_elastic_host)
                ?: failClosed()
            val pager = root.findViewById<ViewPager2>(R.id.abyss_pager)
                ?: failClosed()
            val bottomNav = root.findViewById<BottomNavigationView>(R.id.abyss_bottom_nav)
                ?: failClosed()

            val tabs = PagerTabs.all()

            // BNV：四标签常显 + 关闭选中位移 + 原生 active indicator（FR-010 / §7.3）；
            // 透明底保背景平面透出（对齐旧壳三容器透明裁决）
            bottomNav.inflateMenu(R.menu.abyss_pager_tabs)
            bottomNav.labelVisibilityMode = when (PagingMotionTokens.BNV_LABEL_VISIBILITY) {
                PagingLabelVisibility.LABELED -> LabelVisibilityMode.LABEL_VISIBILITY_LABELED
            }
            bottomNav.isItemHorizontalTranslationEnabled = false
            bottomNav.setBackgroundColor(android.graphics.Color.TRANSPARENT)

            // VP2：offscreenPageLimit / 唯一 transformer / RV 零 item 动画（FR-009 / §7.2）
            val adapter = AbyssPagerAdapter(activity, tabs)
            pager.adapter = adapter
            pager.offscreenPageLimit = PagingMotionTokens.OFFSCREEN_PAGE_LIMIT
            pager.setPageTransformer(FlatPageTransformer())
            (pager.getChildAt(0) as? RecyclerView)?.apply {
                // 分页不需要 item 增删动画；横向边界弹性注入（§8.5：类型校验
                // fail-closed，取不到则降级纯分页）
                itemAnimator = null
                edgeEffectFactory = AbyssEdgeEffectFactory()
            }

            val controller = NavLinkController(
                pager = pager,
                bottomNav = bottomNav,
                tabs = tabs,
                savedState = savedState,
                motionGate = { active?.deps?.motionEnabled ?: true },
                onTabSettled = { index ->
                    // 落点提交：更新弹性层的刷新契约（D5）；IDLE 后恢复弹性
                    elastic.setRefreshable(tabs.getOrNull(index)?.refreshable ?: false)
                },
                onDragStateChanged = { dragging ->
                    // DRAGGING → 暂停顶部弹性（手势单一消费方，§6.1）；
                    // IDLE → 恢复（motionEnabled 闸门内联）
                    elastic.setMotionEnabled(!dragging && (active?.deps?.motionEnabled ?: true))
                },
            )

            // 进程重建原位恢复（§6.2：直切、不播推入动画）
            pager.setCurrentItem(controller.restoredTabIndex, false)
            bottomNav.selectedItemId = tabs[controller.restoredTabIndex].menuId
            controller.applyRestoredInputState()
            elastic.setRefreshable(tabs[controller.restoredTabIndex].refreshable)

            // inset 策略（FR-018）
            BarInsetPolicy(bottomNav).attach()

            val lowRam = isLowRamDevice(activity)
            val profile = resolveGlassProfile(
                pagingBridgeEnabled = true,
                safemodeEngaged = activeSafemodeEngaged(activity),
                lowMemory = lowRam,
            )

            val shell = PagingShellController(
                rootView = root,
                elasticLayout = elastic,
                navController = controller,
                wallpaperController = InAppWallpaperController(activity),
                glassProfile = profile,
            )
            active = shell

            // 全局背景 composition（D3 单点采样）：AbyssBackdropHost 独立 ComposeView
            backdropHost.setContent {
                // N-UI-008：深渊 HUD 旁路 wrapper 同构接线（背景 composition
                // 单点 —— 壳与 tab / 背景宿主同档，§5 状态机）。M5.1 起放在
                // AbyssTheme 内侧，读取 mono / cyber 档位并派生红黑色板。
                AbyssTheme(
                    dynamicColor = ServiceRegistry.settings.dynamicColor,
                    mono = ServiceRegistry.settings.monoTheme,
                    // ARC-014 D-3：赛博档同构接线（背景 composition 单点）。
                    cyberpunk = ServiceRegistry.settings.cyberpunkTheme,
                    // ARC-014 M3 D-13：强调色子档同构接线。
                    cyberpunkAccent = ServiceRegistry.settings.cyberpunkAccent,
                    // ARC-015 D-5：海报档同构接线（背景 composition 单点）。
                    stompbox = ServiceRegistry.settings.stompboxTheme,
                    // ARC-016 D-5：毛线计数档同构接线（背景 composition 单点）。
                    tuft = ServiceRegistry.settings.tuftTheme,
                    // ARC-017 D-5：花环月桂档同构接线（五档互斥，后开者胜）。
                    posy = ServiceRegistry.settings.posyTheme,
                    // ARC-018 D-5：余烬缎带档同构接线（六档互斥，后开者胜）。
                    ember = ServiceRegistry.settings.emberTheme,
                    // ARC-019 D-5：象牙潮汐档同构接线（七档互斥，后开者胜）。
                    ivory = ServiceRegistry.settings.ivoryTheme,
                    // ARC-020 D-5：潮灯档同构接线（八档互斥，后开者胜）。
                    tideLamp = ServiceRegistry.settings.tideLampTheme,
                    // ARC-021 D-5：糖果转盘档同构接线（九档互斥，后开者胜）。
                    candyWheel = ServiceRegistry.settings.candyWheelTheme,
                    candyWheelBody = ServiceRegistry.settings.candyWheelBody,
                ) {
                    HudTheme(
                        enabled = ServiceRegistry.settings.cyberpunkTheme,
                        motion = ServiceRegistry.hudTheme.effectiveMotion,
                    ) {
                        // N-APR-001 / FR-002：装配点色板与快照工厂同源比对。
                        com.abyss.tools.appearance.AppearanceSelfCheckAnchor()
                        AbyssBackdropHostContent(shell)
                    }
                }
            }
            return shell
        }

        private fun failClosed(): Nothing {
            // 布局缺失属工程错误（编译期资源已定），运行期 fail-closed 直接抛出
            throw IllegalStateException("abyss_pager_shell.xml 布局结构缺失（N-UI-004 §4.4 视图树）")
        }

        private fun isLowRamDevice(context: Context): Boolean =
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
                ?.isLowRamDevice == true

        /** RenderSafeMode engaged 态（CORE-006 断路器；MainActivity 侧另有会话内判定，此处读文件档）。 */
        private fun activeSafemodeEngaged(context: Context): Boolean = try {
            RenderSafeMode.currentDecision(
                File(context.filesDir, RenderSafeMode.FILE_NAME),
            ).engage
        } catch (_: Exception) {
            // 诊断态不可读：按降级处理（fail-closed 偏安全）
            true
        }
    }
}

/**
 * 过渡壳派发组件（MainActivity 双壳派发层消费，仅 PAGING_BRIDGE_V1 &&
 * compactWidth 可达）：装配 View 树（一次性）+ 每次重组推依赖快照
 * （SideEffect 写入 —— 首帧 fragment 组合前即就位）。
 *
 * 动效总闸（FR-021 双读）：Compose 侧 rememberReducedMotion / View 侧
 * ANIMATOR_DURATION_SCALE / Mono / RenderSafeMode / LowRam 任一命中即关。
 */
@Composable
fun PagingShellHost(
    activity: FragmentActivity,
    savedState: Bundle?,
    shizukuStatus: com.abyss.tools.core.shell.ShizukuStatus,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onReopenOnboarding: () -> Unit,
    privilegeSnapshot: com.abyss.tools.core.common.PrivilegeSnapshot,
    onOpenCapability: (com.abyss.tools.core.common.Capability) -> Unit,
    glassEnabled: Boolean,
    lensEnabled: Boolean,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // N-ANIM-002 FR-002 / FR-007 双壳一致：换页动效策略单点化 —— 此前
    // 过渡壳自持五源判定链（reducedMotion / animatorOff / mono /
    // safemode / lowRam）与旧壳各写一套，flag 一开即口径漂移；现统一
    // 读 MotionPolicy（ON_RESUME 重读自动恢复 / fail-open / 可观测），
    // 与灰度 flag 解耦（动效自动开启不依赖 PAGING_BRIDGE_V1）。
    val motionMode = com.abyss.tools.core.designsystem.motion.rememberAbyssMotionMode()
    val motionEnabled = motionMode == com.abyss.tools.core.designsystem.motion.AbyssMotionMode.FULL

    // 装配一次性（Activity + savedInstanceState 键控；配置变更重建即重装）
    val shell = remember(activity, savedState) {
        PagingShellController.install(activity, savedState)
    }
    androidx.compose.runtime.SideEffect {
        shell.deps = PagingShellDeps(
            shizukuStatus = shizukuStatus,
            onRequestShizukuPermission = onRequestShizukuPermission,
            onOpenShizuku = onOpenShizuku,
            onReopenOnboarding = onReopenOnboarding,
            privilegeSnapshot = privilegeSnapshot,
            onOpenCapability = onOpenCapability,
            glassEnabled = glassEnabled,
            lensEnabled = lensEnabled,
            motionEnabled = motionEnabled,
        )
    }
    androidx.compose.runtime.DisposableEffect(shell) {
        onDispose {
            // 壳离场：复位全局单例（active / BackdropBridge / BarInsetPolicy）
            shell.detach()
        }
    }
    // 执行输出小窗（可最小化）叠在 View 壳之上：与旧壳同一份状态、同一套修复动作。
    Box(modifier = Modifier.fillMaxSize()) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { shell.rootView },
            modifier = Modifier.fillMaxSize(),
        )
        ExecConsoleWindow(
            state = ServiceRegistry.execConsole,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = AbyssBottomBarHeight + 20.dp),
            onRequestPermission = onRequestShizukuPermission,
            onOpenShizuku = onOpenShizuku,
        )
    }
}

/**
 * 全局背景平面（N-UI-004 §4.4 AbyssBackdropHost）：静态外观 / 应用内壁纸 /
 * 动态背景三源让位裁决与渲染 —— 旧壳 AbyssRoot 同源镜像（双平面纪律 /
 * N-BG-010 单点裁决 / N-WP-002 让位语义），采样描述经 BackdropBridge 发布。
 * 玻璃降级档 [GlassProfile.PAGING_BRIDGE]：无实时 lens / blur（§4.5），
 * 采样桥只传纯状态（D3）。
 */
@Composable
private fun AbyssBackdropHostContent(controller: PagingShellController) {
    val registry = ServiceRegistry
    val settings = registry.settings
    val solidHudCanvas = LocalHudTheme.current != null
    val backgroundRepo = registry.backgroundRepository
    val backgroundSpec = backgroundRepo.spec
    val playlistAssetId = rememberPlaylistAssetId(backgroundSpec, backgroundSpec.enabled)
    val effectiveAssetId = playlistAssetId ?: backgroundSpec.activeId
    val effectiveAsset = backgroundSpec.assets.firstOrNull { it.id == effectiveAssetId }
    val backgroundEnv = rememberBackgroundEnv(
        mono = settings.monoTheme,
        // ARC-014 D-8（M2 修订）：过渡壳同口径 —— 赛博档背景本体保留，
        // 仅背景玻璃档位强制 NEUTRAL。
        cyberpunk = settings.cyberpunkTheme,
        solidCanvas = solidHudCanvas,
        videoMime = effectiveAsset?.mime?.takeIf { it.startsWith("video/") },
    )
    val resolvedBackground = rememberResolvedBackground(backgroundSpec, backgroundEnv)
    val playbackState = remember { BackgroundPlaybackState() }

    // 自适应玻璃：背景统计 → 乘性系数（旧壳同构；PAGING_BRIDGE 档只用于 scrim 合算）
    val bgStats = playbackState.stats
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glassProfileEnum = remember(backgroundSpec.render.glassProfile) {
        GlassBackgroundProfile.entries.firstOrNull {
            it.name.equals(backgroundSpec.render.glassProfile, ignoreCase = true)
        } ?: GlassBackgroundProfile.AUTO
    }
    val glassAdjustment = remember(bgStats, darkTheme, glassProfileEnum) {
        AdaptiveGlass.derive(
            luma = bgStats.luma,
            variance = bgStats.variance,
            darkTheme = darkTheme,
            profile = glassProfileEnum,
        )
    }
    val backgroundScrim = (
        backgroundSpec.render.scrim + glassAdjustment.scrimAlpha
        ).coerceIn(0f, 0.55f)

    // N-WP-002 / N-BG-010：壁纸源统一裁决单点（旧壳同源镜像）
    val wallpaperController = controller.wallpaperController

    // N-WP-008 M0 · 系统壁纸桥（旧壳同源镜像）：bridge 决策树产出 T0
    // 候选 + T1 语义快照；进入 resolver 终裁（AUTO 次位于动态媒体）。
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val wallpaperBridge = com.abyss.tools.core.wallpaperbridge.rememberWallpaperBridgeState(
        context = appContext,
        bridgeEnabled = settings.bridgeEnabled && !solidHudCanvas,
        monoTheme = settings.monoTheme || solidHudCanvas,
        userSelectedInApp = settings.wallpaperSourceChoice != WallpaperSourceChoice.AUTO &&
            settings.wallpaperSourceChoice != WallpaperSourceChoice.SYSTEM_BRIDGE,
        inAppWallpaperEnabled = wallpaperController.enabled,
    )
    val systemBridgeActive =
        wallpaperBridge.source == com.abyss.tools.core.wallpaperbridge.WallpaperSource.SYSTEM_TRANSPARENCY

    val sourceInputs = WallpaperSourceInputs(
        requested = if (solidHudCanvas) {
            WallpaperSourceKind.NONE
        } else if (settings.wallpaperSourceChoice == WallpaperSourceChoice.AUTO) {
            WallpaperSourceResolver.requestedOf(
                staticEnabled = settings.bgEnabled && !solidHudCanvas,
                inAppEnabled = wallpaperController.enabled && !solidHudCanvas,
                dynamicEnabled = backgroundSpec.enabled && !solidHudCanvas,
                systemBridgeActive = systemBridgeActive && !solidHudCanvas,
            )
        } else {
            settings.wallpaperSourceChoice.toKind()
        },
        staticEnabled = settings.bgEnabled && !solidHudCanvas,
        inAppEnabled = wallpaperController.enabled && !solidHudCanvas,
        dynamicEnabled = backgroundSpec.enabled && !solidHudCanvas,
        dynamicHasActiveAsset = resolvedBackground.active,
        env = backgroundEnv,
        // N-WP-008 M0：T0 候选进入终裁（旧壳同款）。
        systemBridgeActive = systemBridgeActive && !solidHudCanvas,
    )
    val sourceResolution = remember(sourceInputs) {
        WallpaperSourceResolver.resolve(sourceInputs)
    }
    val wallpaperRendered = sourceResolution.renderedSource == WallpaperSourceKind.IN_APP_LIVE
    val transparencyLive = sourceResolution.renderedSource == WallpaperSourceKind.SYSTEM_TRANSPARENCY

    // ARC-015 D-6：海报档实底画布让位（旧壳同源镜像）—— 静态外观背景
    // 让位 + 容器恒实底（平涂海报色禁半透，风格卡 §7）。
    val stompboxCanvas = settings.stompboxTheme
    // ARC-016 D-6：毛线计数档实底画布同款让位（旧壳同源镜像，风格卡 §7）。
    val tuftCanvas = settings.tuftTheme
    // ARC-017 D-6：花环月桂档实底画布同款让位（米白画布 + 日光放射优先，
    // 偏好保留；旧壳同源镜像）。
    val posyCanvas = settings.posyTheme
    // ARC-018 D-6：余烬缎带档实底画布同款让位（暖黑画布 + 顶缘辉光优先，
    // 偏好保留；旧壳同源镜像）。
    val emberCanvas = settings.emberTheme
    // ARC-019 D-6：象牙潮汐档实底画布同款让位（暖象牙纸 + 沙潮优先，
    // 偏好保留；旧壳同源镜像）。
    val ivoryCanvas = settings.ivoryTheme
    // ARC-020 D-6：潮灯档实底画布同款让位（三停渐变优先，偏好保留；
    // 旧壳同源镜像）。
    val tideLampCanvasActive = settings.tideLampTheme
    // ARC-021 D-6：糖果转盘档实底画布同款让位（机身画布优先，偏好保留；
    // 旧壳同源镜像）。
    val candyWheelCanvasActive = settings.candyWheelTheme
    val appearanceSnapshot = settings.appearanceSettings
        .monoEnforced(settings.monoTheme)
        .let {
            if (solidHudCanvas || resolvedBackground.active || wallpaperRendered || transparencyLive || stompboxCanvas || tuftCanvas || posyCanvas || emberCanvas || ivoryCanvas || tideLampCanvasActive || candyWheelCanvasActive) {
                it.copy(enabled = false)
            } else {
                it
            }
        }
    val backdropActive = (
        appearanceSnapshot.enabled || wallpaperRendered || resolvedBackground.active || transparencyLive
        ) && !stompboxCanvas && !tuftCanvas && !posyCanvas && !emberCanvas && !ivoryCanvas && !tideLampCanvasActive && !candyWheelCanvasActive && !solidHudCanvas

    // 发布（D3 单点采样描述）：tab 侧只读 BackdropBridge；动态链激活态另发
    // controller（WallpaperScreen 让位语义消费）—— SideEffect 保证组合成功
    // 后落盘，不往组合过程中写状态
    androidx.compose.runtime.SideEffect {
        BackdropBridge.publish(backdropActive, controller.glassProfile)
        controller.dynamicBackgroundActive = resolvedBackground.active
    }

    // 背景平面激活 → 容器色板半透明化（旧壳同款嵌套 MaterialTheme 透传 +
    // LocalAppearanceSettings 注入：AppearanceBackdrop 组合期读取）
    MaterialTheme(
        colorScheme = if (backdropActive) {
            MaterialTheme.colorScheme.translucentBackdropSurfaces()
        } else {
            MaterialTheme.colorScheme
        },
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        motionScheme = MaterialTheme.motionScheme,
    ) {
        CompositionLocalProvider(
            LocalAppearanceSettings provides appearanceSnapshot,
            // N-WP-008 M0 · T1 语义快照（旧壳同款注入，设置页消费）。
            com.abyss.tools.core.wallpaperbridge.LocalWallpaperThemeSnapshot provides wallpaperBridge.theme,
        ) {
        // N-WP-008 M0 §5.1 改动点 2/3：窗口侧透传同步 + 根 Box 零底色
        //（旧壳同款：SideEffect 幂等 add/clear flag + 背景透明/恢复）。
        val t0Scrim = com.abyss.tools.core.wallpaperbridge.wallpaperScrimOf(
            snapshot = wallpaperBridge.theme,
            darkTheme = darkTheme,
        )
        val activityWindow = (appContext as? android.app.Activity)?.window
        val fallbackBackgroundColor = androidx.core.content.ContextCompat.getColor(
            appContext,
            com.abyss.tools.R.color.abyss_background,
        )
        // 幂等同步（SideEffect 每次重组后执行 —— add/clear 幂等，旧壳同款）。
        androidx.compose.runtime.SideEffect {
            activityWindow?.let {
                com.abyss.tools.core.wallpaperbridge.WallpaperWindowController.apply(
                    it, transparencyLive, fallbackBackgroundColor,
                )
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .let { m ->
                    if (transparencyLive) {
                        // 黑纱 scrim 取 M3 scrim role（旧壳同款 + token 门禁）。
                        m.background(MaterialTheme.colorScheme.scrim.copy(alpha = t0Scrim))
                    } else if (LocalHudTheme.current != null) {
                        // N-UI-008 M5：背景宿主底色位换装 hudBackdrop（§5.1
                        // 锚点 7）—— 壳 / tab / 背景宿主同档，不再退回平铺近黑。
                        // 合并批次后即赛博档（HUD 主线）唯一底色位。
                        m.hudBackdrop()
                    } else if (com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme.current) {
                        // ARC-018 D-6：余烬缎带档底色位 —— 暖黑画布 + 顶缘 22%
                        // 径向辉光（风格卡 §1「one faint radial glow from the
                        // top edge」；旧壳同源镜像）。
                        m.background(MaterialTheme.colorScheme.background)
                            .emberTopGlow()
                    } else if (LocalIvoryTideTheme.current) {
                        // ARC-019 D-6：象牙潮汐档底色位 —— 暖象牙纸 +
                        // 底部 16% 沙潮（浏览面地平线，风格卡 §1「a warm
                        // horizon」；潮汐即状态 —— 工具箱恒静息沙金；
                        // 旧壳同源镜像）。
                        m.background(MaterialTheme.colorScheme.background)
                            .ivoryTideCanvas(
                                hue = com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHue.IDLE,
                                heightFraction = com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens.TideHeightBrowse,
                                dark = darkTheme,
                            )
                    } else if (LocalTideLampTheme.current) {
                        // ARC-020 D-6：潮灯档底色位 —— 每屏同一垂直三停
                        // 渐变（海玻璃水色 → 泡沫白，风格卡 §1；深档 =
                        // 深水夜潮三停；旧壳同源镜像）。
                        m.background(MaterialTheme.colorScheme.background)
                            .tideLampCanvas(dark = darkTheme)
                    } else if (LocalCandyWheelTheme.current) {
                        // ARC-021 D-6：糖果转盘档底色位 —— 机身画布（单色
                        // 糖果塑料 + 3% 颗粒 + 6pt 内缩 1pt 亮倒角 + 四角
                        // 螺丝，风格卡 §1；单模设备脸外观无关；机身子档经
                        // LocalCandyWheelBody 单通道下发；旧壳同源镜像）。
                        m.background(MaterialTheme.colorScheme.background)
                            .candyWheelCanvas()
                    } else {
                        m.background(MaterialTheme.colorScheme.background)
                    }
                },
        ) {
            // 可见播放面（动态背景，双平面之一：采样面语义在过渡壳收敛到
            // 静态 tint —— 无实时玻璃重录，帧更新零干扰）
            AnimatedBackgroundLayer(
                repo = backgroundRepo,
                // N-WP-008 M0：T0 接管时本层让位（旧壳同款，asset 置 null）。
                // ARC-015 D-6：海报档实底画布同款让位（旧壳同源镜像）。
                // ARC-016 D-6：毛线计数档实底画布同款让位。
                asset = if (solidHudCanvas || transparencyLive || stompboxCanvas || tuftCanvas) null else effectiveAsset,
                playback = resolvedBackground.playback,
                quality = resolvedBackground.quality,
                state = playbackState,
                scrim = backgroundScrim,
                parallax = Offset.Zero, // 过渡壳不做视差互动（GyroInteractionSource 旧壳资产，终态回归恢复）
                loop = backgroundSpec.playback.loop,
                modifier = Modifier.fillMaxSize(),
            )
            // 可见播放面（应用内壁纸；与动态背景互斥，优先级让位语义同旧壳）
            // ARC-015 D-6：海报档实底画布让位（旧壳同源镜像）。
            // ARC-016 D-6：毛线计数档实底画布同款让位。
            if (wallpaperRendered && !solidHudCanvas && !stompboxCanvas && !tuftCanvas) {
                InAppWallpaperLayer(
                    wallpaper = wallpaperController,
                    playback = rememberCustomWallpaperPlayback(),
                    modifier = Modifier.fillMaxSize(),
                    scrimLight = settings.inAppScrimLight,
                    onFrameTick = { /* 采样面已收敛静态 tint：帧心跳不计（§4.5 降级） */ },
                )
            }
            // 自定义静态外观背景（ARC-013；让位语义同旧壳）
            if (!solidHudCanvas) {
                AppearanceBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    frost = FrostSpec(
                        enabled = settings.frostEnabled,
                        intensity = settings.frostIntensity,
                    ),
                )
            }
            // N-UI-008 M5：背景宿主内容之上挂 HudOverlay（§5.1 锚点 7）——
            // 四个独立 composition 同档装配；纯装饰、不进无障碍树、穿透点击。
            HudOverlay()
        }
        }
    }
}
