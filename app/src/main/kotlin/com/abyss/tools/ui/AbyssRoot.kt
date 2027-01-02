package com.abyss.tools.ui
import android.content.ClipData
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.abyss.tools.MpkgOpenAssociation
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.glass.AbyssBottomBarHeight
import com.abyss.tools.core.designsystem.glass.AbyssGlassBottomBar
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.glass.AbyssNavPagerCanvas
import com.abyss.tools.core.designsystem.glass.rememberAbyssNavPagerSync
import com.abyss.tools.core.designsystem.glass.rememberLiquidGlassNavLink
import com.abyss.tools.core.designsystem.glass.AdaptiveGlass
import com.abyss.tools.core.designsystem.glass.GLASS_READABILITY_LUMA_DEAD_ZONE
import com.abyss.tools.core.designsystem.glass.GlassBackgroundProfile
import com.abyss.tools.core.designsystem.glass.GlassBackgroundStats
import com.abyss.tools.core.designsystem.glass.LiquidNavTuning
import com.abyss.tools.core.designsystem.glass.LocalBackdropSourcePolicy
import com.abyss.tools.core.designsystem.glass.LocalBackgroundGlassAdjustment
import com.abyss.tools.core.designsystem.glass.LocalBackgroundGlassProfile
import com.abyss.tools.core.designsystem.glass.LocalGlassBackgroundStats
import com.abyss.tools.core.designsystem.glass.LocalGlassBlurScale
import com.abyss.tools.core.designsystem.glass.LocalGlassChromatic
import com.abyss.tools.core.designsystem.glass.LocalGlassDropletMagnify
import com.abyss.tools.core.designsystem.glass.LocalGlassEdgeGlow
import com.abyss.tools.core.designsystem.glass.LocalGlassEdgeTint
import com.abyss.tools.core.designsystem.glass.LocalLiquidGlassNav
import com.abyss.tools.core.designsystem.glass.LocalGlassIntensity
import com.abyss.tools.core.designsystem.glass.LocalGlassLensEnabled
import com.abyss.tools.core.designsystem.glass.LocalGlassLensScale
import com.abyss.tools.core.designsystem.glass.LocalGlassLiquidBounce
import com.abyss.tools.core.designsystem.glass.LocalGlassPressDeform
import com.abyss.tools.core.designsystem.glass.LocalGlassReboundDamping
import com.abyss.tools.core.designsystem.glass.LocalGlassSamplingLive
import com.abyss.tools.core.designsystem.glass.LocalGlassTouchRim
import com.abyss.tools.core.designsystem.glass.LocalGlassZeroDisplacement
import com.abyss.tools.core.designsystem.glass.LocalGlassTintOpacity
import com.abyss.tools.core.designsystem.glass.LocalPlaybackMode
import com.abyss.tools.core.designsystem.glass.abyssBackdropSource
import com.abyss.tools.core.designsystem.glass.rememberAbyssBackdrop
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.translucentBackdropSurfaces
import com.abyss.tools.core.designsystem.theme.hud.HudChrome
import com.abyss.tools.core.designsystem.theme.hud.HudMotion
import com.abyss.tools.core.designsystem.theme.hud.HudMotionFusion
import com.abyss.tools.core.designsystem.theme.hud.HudOverlay
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudBackdrop
import com.abyss.tools.core.designsystem.theme.hud.HudDockBar
import com.abyss.tools.core.designsystem.theme.hud.HudGlassNavRail
import com.abyss.tools.core.designsystem.theme.hud.hudRailWidth
import com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme
import com.abyss.tools.core.designsystem.theme.emberribbon.emberTopGlow
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHue
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryTideCanvas
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampCanvas
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelCanvas
import com.abyss.tools.core.designsystem.theme.CyberpunkAccentRandomizer
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlin.random.Random
import com.abyss.tools.core.appearance.AppearanceBackdrop
import com.abyss.tools.core.appearance.LocalAppearanceSettings
import com.abyss.tools.core.appearance.monoEnforced
import com.abyss.tools.core.wallpaperbridge.LocalWallpaperThemeSnapshot
import com.abyss.tools.core.wallpaperbridge.PassthroughVeil
import com.abyss.tools.core.wallpaperbridge.resolvePassthroughDarkIcons
import com.abyss.tools.core.wallpaperbridge.resolvePassthroughVeil
import com.abyss.tools.core.wallpaperbridge.wallpaperScrimIsDark
import com.abyss.tools.core.wallpaperbridge.WallpaperSource as BridgeSource
import com.abyss.tools.core.wallpaperbridge.WallpaperWindowController
import com.abyss.tools.core.wallpaperbridge.rememberWallpaperBridgeState
import com.abyss.tools.core.wallpaperbridge.rememberSystemWallpaperMirror
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.EffectStateStore
import com.abyss.tools.core.shell.humanMessage
import com.abyss.tools.feature.background.AnimatedBackgroundLayer
import com.abyss.tools.feature.background.BackgroundPlaybackState
import com.abyss.tools.feature.background.BackdropSnapshotBridge
import com.abyss.tools.feature.background.rememberBackgroundEnv
import com.abyss.tools.feature.background.rememberPlaylistAssetId
import com.abyss.tools.feature.background.rememberResolvedBackground
import com.abyss.tools.feature.interactive.GyroInteractionSource
import com.abyss.tools.feature.interactive.touchParallax
import com.abyss.tools.feature.appmgr.AppDetailScreen
import com.abyss.tools.feature.appmgr.AppManagerScreen
import com.abyss.tools.feature.anur.AnurAuditScreen
import com.abyss.tools.feature.anur.AnurDetailScreen
import com.abyss.tools.feature.anur.AnurOpenRequests
import com.abyss.tools.feature.anur.AnurOpenResolution
import com.abyss.tools.feature.anur.AnurRuntimeHub
import com.abyss.tools.feature.anur.AnurScreen
import com.abyss.tools.feature.anur.userMessage
import com.abyss.tools.feature.appmgr.AbyssAppInfo
import com.abyss.tools.feature.appupdate.AppUpdateScreen
import com.abyss.tools.feature.backup.BackupScreen
import com.abyss.tools.feature.battery.BatteryDoctorScreen
import com.abyss.tools.feature.battery.TelemetryScreen
import com.abyss.tools.feature.blueprint.BlueprintScreen
import com.abyss.tools.feature.blueprint.BlueprintTab
import com.abyss.tools.feature.dashboard.DashboardScreen
import com.abyss.tools.feature.dashboard.EffectOverview
import com.abyss.tools.feature.dashboard.ShizukuUi
import com.abyss.tools.feature.disguise.BatterySpoofScreen
import com.abyss.tools.feature.disguise.LocationSpoofScreen
import com.abyss.tools.feature.archivelab.ArchiveLabScreen
import com.abyss.tools.feature.disguise.ModelSpoofScreen
import com.abyss.tools.feature.disguise.ProviderProbeScreen
import com.abyss.tools.feature.disguise.SignalSpoofScreen
import com.abyss.tools.feature.imagelab.ImageLabScreen
import com.abyss.tools.feature.island.IslandScreen
import com.abyss.tools.feature.cleaner.CleanerScreen
import com.abyss.tools.feature.filemgr.FileMgrScreen
import com.abyss.tools.feature.elflab.ElfLabScreen
import com.abyss.tools.feature.setedit.SetEditScreen
import com.abyss.tools.feature.sqllab.SqlLabScreen
import com.abyss.tools.feature.sysprobe.SysProbeScreen
import com.abyss.tools.feature.weblab.HttpShareScreen
import com.abyss.tools.feature.weblab.WebPreviewScreen
import com.abyss.tools.feature.filecrypt.FileCryptScreen
import com.abyss.tools.feature.mcplab.McpScreen
import com.abyss.tools.feature.picklab.PickLabScreen
import com.abyss.tools.feature.uianalyzer.UiaScreen
import com.abyss.tools.feature.lantransfer.LanTransferScreen
import com.abyss.tools.feature.clipboard.ClipboardScreen
import com.abyss.tools.feature.logcat.LogcatScreen
import com.abyss.tools.feature.debloat.DebloatScreen
import com.abyss.tools.feature.media.MediaLabScreen
import com.abyss.tools.feature.navhub.NavHubScreen
import com.abyss.tools.feature.statusbar.StatusBarTuningScreen
import com.abyss.tools.feature.netaudit.NetOptScreen
import com.abyss.tools.feature.downloader.DownloaderScreen
import com.abyss.tools.feature.plugins.PluginDetailScreen
import com.abyss.tools.feature.plugins.PluginHubScreen
import com.abyss.tools.feature.plugins.PluginAppLauncher
import com.abyss.tools.feature.privacyguard.PrivacyGuardScreen
import com.abyss.tools.feature.polyglot.PolyglotScreen
import com.abyss.tools.feature.qrcraft.QrCraftScreen
import com.abyss.tools.feature.sandbox.SandboxScreen
import com.abyss.tools.feature.settings.SettingsScreen
import com.abyss.tools.feature.settings.SettingsSectionScreen
import com.abyss.tools.feature.settings.SettingsSections
import com.abyss.tools.feature.settings.AppearanceDetailPages
import com.abyss.tools.feature.settings.AppearanceDetailScreen
import com.abyss.tools.feature.settings.ThemeHubScreen
import com.abyss.tools.feature.settings.ThemeSettingsScreen
import com.abyss.tools.feature.settings.MpkgScanScreen
import com.abyss.tools.feature.shizukukit.NexusConsoleScreen
import com.abyss.tools.feature.shizukukit.ShizukuKitScreen
import com.abyss.tools.nexus.applyPinAction
import com.abyss.tools.nexus.rememberNexusConsoleState
import com.abyss.tools.nexus.rememberNexusProviderSummary
import com.abyss.tools.nexus.rememberNexusPermissionSummary
import com.abyss.tools.privilege.UsageStatsForegroundSensor
import com.abyss.tools.privilege.rememberPrivilegeWorkbenchState
import com.abyss.tools.feature.syspower.DeviceAdminScreen
import com.abyss.tools.feature.syspower.ScenarioForegroundSource
import com.abyss.tools.feature.syspower.ScenarioScreen
import com.abyss.tools.feature.syspower.SysControlScreen
import com.abyss.tools.feature.terminal.TerminalScreen
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.wallpaper.InAppWallpaperLayer
import com.abyss.tools.feature.wallpaper.WallpaperGlassBridge
import com.abyss.tools.feature.wallpaper.WallpaperScreen
import com.abyss.tools.feature.wallpaper.inAppWallpaperRendered
import com.abyss.tools.feature.wallpaper.rememberCustomWallpaperPlayback
import com.abyss.tools.feature.wallpaper.LocalWallpaperResolution
import com.abyss.tools.feature.wallpaper.LocalWallpaperFrameHeartbeat
import com.abyss.tools.core.appearance.FrostSpec
import com.abyss.tools.core.common.background.WallpaperSourceInputs
import com.abyss.tools.core.common.background.WallpaperSourceResolver
import com.abyss.tools.core.common.background.WallpaperSourceKind
import com.abyss.tools.core.common.wallpaper.WallpaperSourceChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sign
import com.abyss.tools.feature.widgets.WidgetStudioScreen
import com.abyss.tools.core.designsystem.component.ExecConsoleWindow
import com.abyss.tools.core.designsystem.glass.GlassLayerBackdrop
import com.abyss.tools.ui.paging.BottomClearanceBox

/**
 * N-UI-009 §5.2 · 导航状态上提注入：返回栈与页面状态 holder 均由
 * MainActivity 在主题壳（AbyssTheme / HudTheme）之外创建后传入 —— 主题
 * 开关只换样式不换结构，返回栈 / 滚动位置不再被重建（FR-001/FR-002）。
 */
@Composable
fun AbyssRoot(
    backStack: AbyssBackStack,
    stateHolder: SaveableStateHolder,
    shizukuStatus: ShizukuStatus,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onReopenOnboarding: () -> Unit,
    glassEnabled: Boolean = true,
    lensEnabled: Boolean = true,
    /** ARC-011 / FEAT-038/039：权限能力快照（仪表盘 / 功能页 / 门禁裁决共用）。 */
    privilegeSnapshot: PrivilegeSnapshot = PrivilegeSnapshot(),
    /** 「去授权」统一落点（能力 → 系统页 / 请求）。 */
    onOpenCapability: (Capability) -> Unit = {},
    /** LG-WP-001：透传态系统栏图标明暗上提（null = 回主题自动；AbyssTheme 单点裁决）。 */
    onSystemBarsDarkIcons: (Boolean?) -> Unit = {},
) {
    val registry = ServiceRegistry
    // 内置特权为主：「去授权」缺少 shell 级通道时落到归墟控制台（取走即清空）
    val pendingScreen by ServiceRegistry.pendingScreen.collectAsState()
    LaunchedEffect(pendingScreen) {
        if (pendingScreen == ServiceRegistry.PENDING_SCREEN_NEXUS) {
            ServiceRegistry.pendingScreen.value = null
            backStack.push(Screen.Nexus)
        }
    }
    // v0.9.6：glassEnabled 保留参数位用于 API 能力降级；单次会话内 runCatching
    // 单项降级（blur/lens/renderEffect 各自守卫），不再由跨会话断路器控制。
    val backdrop: GlassLayerBackdrop? = if (glassEnabled) rememberAbyssBackdrop() else null
    // N-UI-009 §5.2：backStack / stateHolder 改由 MainActivity 上提注入
    //（主题壳之外）—— 主题开关、底栏 ⇄ 右舷舰轨布局切换时栈深与滚动
    // 位置保持；冷启动 / 进程重建仍由既有序列化恢复（ saver 逻辑随参数
    // 上移，不新增 pref 键）。
    val settings = registry.settings
    // LG-NAV-002：液态玻璃导航栏实验版的采样链接（设置开关关闭 = null，零节点）；
    // 外观档与调优在链接里一次裁决成规格（与原版玻璃调校分离，键互不串用）。
    val liquidNavLink = rememberLiquidGlassNavLink(
        enabled = settings.liquidNav.enabled,
        glassEnabled = glassEnabled,
        container = settings.liquidNav.container,
        drop = settings.liquidNav.drop,
        iconLens = settings.liquidNav.iconLens,
        tuning = LiquidNavTuning(
            clarity = settings.liquidNav.clarity,
            iconLensStrength = settings.liquidNav.lensStrength,
            fluidity = settings.liquidNav.fluidity,
            rimGain = settings.liquidNav.rim,
            // LG-NAV-003：染色强度 / 液滴大小 / 图标放大 / 触碰弹性。
            tint = settings.liquidNav.tint,
            dropSize = settings.liquidNav.dropSize,
            magnify = settings.liquidNav.magnify,
            impact = settings.liquidNav.impact,
        ),
        labels = settings.liquidNav.labelMode,
        haptics = settings.liquidNav.haptics,
    )
    // HUD 实底画布：背景三源在渲染层整体让位，偏好保留，退出即恢复。
    val solidHudCanvas = LocalHudTheme.current != null

    // ── 合并批次 · 强调色「随机界面随机触发」换装（N-UI-008 合并批次）────
    // 观察返回栈页变更（一级 tab / 二级 / 三级页 / 闸门全覆盖）：每次界面
    // 变更都是一次裁决机会 —— CyberpunkAccentRandomizer 以 1/3 概率换装、
    // 目标档在其余两强调色（义眼红 / 霓虹青 / 荧光黄）中均匀随机；结果写
    // 入既有 theme_cyberpunk_accent 持久化键（与设置页展示态同源，重启
    // 保持最近档），换装过渡由 HudTheme wrapper 的 animateHudScheme 承接
    //（420ms 线族平滑渐变，减弱动效降级直切）。仅赛博朋克2077（HUD 主
    // 线）开启时裁决；snapshotFlow 自带 distinctUntilChanged，drop(1)
    // 跳过首帧初值 —— 冷启动不换色。
    LaunchedEffect(backStack) {
        snapshotFlow { backStack.current }
            .drop(1)
            .collect {
                if (settings.cyberpunkTheme) {
                    CyberpunkAccentRandomizer.roll(
                        current = settings.cyberpunkAccent,
                        trigger = Random.nextFloat(),
                        pick = Random.nextFloat(),
                    )?.let { settings.cyberpunkAccent = it }
                    // ── 融合动效批次（2026-12-14 用户指令「把四个动效融合为
                    // 一个，随机触发切换」）：四档收敛为唯一「融合动效」入口，
                    // 四档成为随机池；与强调色同导航节拍，以 1/3 概率换档
                    //（目标在其余三档均匀随机），结果经 fusionMotion 持久化，
                    // 四装配点经 effectiveMotion 即时换装。
                    if (registry.hudTheme.hudMotion == HudMotion.FUSION) {
                        HudMotionFusion.roll(
                            current = registry.hudTheme.fusionMotion,
                            trigger = Random.nextFloat(),
                            pick = Random.nextFloat(),
                        )?.let { registry.hudTheme.fusionMotion = it }
                    }
                }
            }
    }

    // ── N-BG-001/002 · 动态背景双平面（ADR-015 D-3）───────────────────
    // 环境快照（省电 / 低内存 / 可见 / 解码探测）+ 纯函数裁决，均由
    // feature:background 提供；背景层零 LayerBackdrop 语义（R4 玻璃归口）。
    val backgroundRepo = registry.backgroundRepository
    val backgroundSpec = backgroundRepo.spec
    val playlistAssetId = rememberPlaylistAssetId(backgroundSpec, backgroundSpec.enabled)
    val effectiveAssetId = playlistAssetId ?: backgroundSpec.activeId
    val effectiveAsset = backgroundSpec.assets.firstOrNull { it.id == effectiveAssetId }
    val backgroundEnv = rememberBackgroundEnv(
        mono = settings.monoTheme,
        // ARC-014 D-8（M2 修订）：赛博档环境快照进裁决层 —— 背景本体保留，
        // 仅背景玻璃档位强制 NEUTRAL（液态玻璃像 Mono 档一样不再生效）。
        cyberpunk = settings.cyberpunkTheme,
        solidCanvas = solidHudCanvas,
        videoMime = effectiveAsset?.mime?.takeIf { it.startsWith("video/") },
    )
    val resolvedBackground = rememberResolvedBackground(backgroundSpec, backgroundEnv)
    val playbackState = remember { BackgroundPlaybackState() }

    // 自适应玻璃：背景统计（luma / 方差，poster 抽帧时产出）→ 乘性系数。
    // 任何异常回落 NEUTRAL（AdaptiveGlass 内部 fail-open，不得成为崩溃源）。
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
    // N-UI-014 F1 · 可读性守恒输入：背景统计 ±0.05 死区滞回（R1 —— 只在
    // 死区外更新自动层下限的输入，防采样抖动引起膜下限闪烁；节流仍由
    // SamplePolicy 既有链承担，零新增探针 / 零 GPU 回读，裁决 A）。
    var glassFloorStats by remember { mutableStateOf(bgStats) }
    LaunchedEffect(bgStats) {
        if (abs(bgStats.luma - glassFloorStats.luma) > GLASS_READABILITY_LUMA_DEAD_ZONE ||
            abs(bgStats.variance - glassFloorStats.variance) > GLASS_READABILITY_LUMA_DEAD_ZONE
        ) {
            glassFloorStats = bgStats
        }
    }
    // 可见面 scrim = 用户值 + 自适应加深（上限 0.55；用户 FEAT-044 偏好优先）。
    val backgroundScrim = (
        backgroundSpec.render.scrim + glassAdjustment.scrimAlpha
        ).coerceIn(0f, 0.55f)

    // TOUCH / GYRO 轻量互动（N-BG-005 §5：只作用于可见播放面，不触发重录）。
    val interactionEnabled = resolvedBackground.active &&
        backgroundSpec.interaction.enabled &&
        backgroundSpec.interaction.kinds.contains("TOUCH")
    var touchParallaxOffset by remember { mutableStateOf(Offset.Zero) }
    val appContext = LocalContext.current

    // ── N-WP-002 · 应用内壁纸（InAppWallpaperController 单点状态）──────
    // 状态扇出：壁纸页（选图 / 选视频 / 开关）与渲染层（双平面）读同一
    // 实例即时重组；优先级 = 动态背景 > 应用内壁纸 > 静态外观背景 > 纯色
    //（与 N-BG-001 §3.3 互斥语义同构 —— 让位只影响渲染层，静态偏好值
    // 不动，回滚零成本）。
    val wallpaperController = remember { InAppWallpaperController(appContext) }
    // N-WP-009 v3：播放态（可见面与玻璃采样面共享单一帧源 —— 视频只
    // 解码一次，玻璃低频取帧，与 BackdropSnapshotBridge 同构 ADR-015 D-3）。
    val wallpaperPlayback = rememberCustomWallpaperPlayback()

    // ── N-WP-008 M0 · 系统壁纸桥（T0 透传 + T1 语义色）────────────
    // bridge 决策树（§4.3）：开关开 + 自检过 + 非 Mono + 未显式选应用内源
    // → SYSTEM_TRANSPARENCY 候选；T1 语义快照常驻并行（scrim / 状态行）。
    val wallpaperBridge = rememberWallpaperBridgeState(
        context = appContext,
        bridgeEnabled = settings.bridgeEnabled && !solidHudCanvas,
        monoTheme = settings.monoTheme || solidHudCanvas,
        userSelectedInApp = settings.wallpaperSourceChoice != WallpaperSourceChoice.AUTO &&
            settings.wallpaperSourceChoice != WallpaperSourceChoice.SYSTEM_BRIDGE,
        inAppWallpaperEnabled = wallpaperController.enabled,
    )
    // T0 透传候选（进入 resolver 终裁 —— AUTO 下次位于动态媒体，
    // 显式「系统桥」时最高，见 WallpaperSourceResolver §③）。
    val systemBridgeActive = wallpaperBridge.source == BridgeSource.SYSTEM_TRANSPARENCY

    // ── N-BG-010（第七轮 FR-009 · P4）：壁纸源统一裁决单点接线 ──────
    // 旧三源互斥散落表达式（inAppWallpaperRendered / appearanceSnapshot
    // 强制关 / backdropActive 拼接）收敛为 resolveWallpaperSource 一次
    // 调用 —— 状态卡与渲染层共用同一结论（「想要的 vs 实际的」同源，
    // S3/S5 根治）。渲染语义与旧表达式逐字一致（P0 单测钉死）；
    // inAppWallpaperRendered 保留为兼容包装一个版本（FR-022）。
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
        // 动态链占用渲染平面（含 POSTER 静帧）—— 与 resolvedBackground.active
        // 同口径（BackgroundPolicy 裁决，闸门静帧不降源）。
        dynamicHasActiveAsset = resolvedBackground.active,
        env = backgroundEnv,
        // N-WP-008 M0：T0 候选进入终裁（默认 false 时三源裁决逐字不变）。
        systemBridgeActive = systemBridgeActive && !solidHudCanvas,
    )
    val sourceResolution = remember(sourceInputs) {
        WallpaperSourceResolver.resolve(sourceInputs)
    }
    // 渲染层开关只认 renderedSource（闸门静帧不降源；让位不画本层）。
    val wallpaperRendered = sourceResolution.renderedSource == WallpaperSourceKind.IN_APP_LIVE
    // N-WP-008 M0 · T0 透传生效 = resolver 终裁输出 SYSTEM_TRANSPARENCY
    //（显式选桥但自检失败 → TRANSPARENCY_UNAVAILABLE，透传不挂）。
    val transparencyLive = sourceResolution.renderedSource == WallpaperSourceKind.SYSTEM_TRANSPARENCY

    // N-WP-008 补丁二轮 → M1 修订（2026-12-11 用户反馈「玻璃与液滴面板
    // 所有功能失效」）：T0 透传接管渲染平面时，系统壁纸由 WMS 合成在 App
    // 窗口之下，应用侧 GraphicsLayer 采不到壁纸像素 —— 旧实现让玻璃采样链
    // 整条下线（重影根治），代价是桥模式下设置页全部玻璃调校在真机上
    // 不可见。M1 落地规格既定的 T2 位图镜像（ADR-019 最小实现）：
    //  - 透传态把系统壁纸读成低分辨率位图镜像（[rememberSystemWallpaperMirror]，
    //    事件驱动刷新：换壁纸 / 回前台），画进底栏采样区 —— 玻璃链保持
    //    活态，底栏 / 液滴折射壁纸镜像（模糊后与实况不可辨），真透传
    //    观感不变（背景仍由窗口直透）；
    //  - 镜像不可得（动态壁纸无快照 / OEM 拒读）→ 回落旧让位行为
    //    （M3 半透卡面，同 FROSTED 断路路径），不阻塞透传。
    val bridgeMirror = rememberSystemWallpaperMirror(
        active = transparencyLive,
        wallpaperId = wallpaperBridge.theme?.wallpaperId ?: 0,
    )
    val effectiveBackdrop = if (transparencyLive && bridgeMirror == null) null else backdrop
    // LG-WP-001：透传态系统栏图标随壁纸明暗（状态栏 / 导航栏背后是壁纸而非
    // 应用底色）；明暗口径与 T1 语义层同源（wallpaperScrimIsDark），经回调
    // 上提由 AbyssTheme 单点裁决 —— 不与主题效果抢写系统栏。
    val themeDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val wallpaperDark = wallpaperScrimIsDark(wallpaperBridge.theme, themeDark)
    LaunchedEffect(transparencyLive, wallpaperDark, onSystemBarsDarkIcons) {
        onSystemBarsDarkIcons(resolvePassthroughDarkIcons(transparencyLive, wallpaperDark))
    }
    // LG-WP-001：透传纱罩裁决（默认强度 0 = 不画，「壁纸本色直出」零回归）。
    val veilStrength = settings.passthroughVeilStrength
    val veilWhite = settings.passthroughVeilWhite
    val passthroughVeil = remember(transparencyLive, veilStrength, veilWhite, wallpaperDark) {
        if (transparencyLive) resolvePassthroughVeil(veilStrength, veilWhite, wallpaperDark) else PassthroughVeil.None
    }

    // ── N-WP-007（FR-014 · P4）：帧心跳 —— 最近 1s 渲染帧数（内存计数，
    // 零网络零落盘）；t 真实累加才跳（省电冻结静帧不冒充播放）。
    var wallpaperFrameTicks by remember { mutableStateOf(0) }
    var wallpaperFrameHeartbeat by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(wallpaperRendered) {
        if (!wallpaperRendered) {
            wallpaperFrameHeartbeat = 0
            return@LaunchedEffect
        }
        while (true) {
            val start = wallpaperFrameTicks
            delay(1000)
            wallpaperFrameHeartbeat = wallpaperFrameTicks - start
        }
    }
    // N-WP-004 · 外观背景最终快照（互斥裁决后）：供 LocalAppearanceSettings
    // 注入与「背景平面激活」判定共用（容器色板半透明化的开关）。
    // ARC-015 D-6：海报档实底画布优先 —— 静态外观背景让位（与「其他
    // 平面激活即让位」同构扩展；用户偏好不删，关档即回）。
    val stompboxCanvas = settings.stompboxTheme
    // ARC-016 D-6：毛线计数档实底画布同款让位（奶油画布优先，偏好保留）。
    val tuftCanvas = settings.tuftTheme
    // ARC-017 D-6：花环月桂档实底画布同款让位（米白画布 + 日光放射优先，
    // 偏好保留）。
    val posyCanvas = settings.posyTheme
    // ARC-018 D-6：余烬缎带档实底画布同款让位（暖黑画布 + 顶缘辉光优先，
    // 偏好保留）。
    val emberCanvas = settings.emberTheme
    // ARC-019 D-6：象牙潮汐档实底画布同款让位（暖象牙纸 + 沙潮优先，
    // 偏好保留，关档即回）。
    val ivoryCanvas = settings.ivoryTheme
    // ARC-020 D-6：潮灯档实底画布同款让位（水色→泡沫白三停渐变优先，
    // 偏好保留，关档即回）。
    val tideLampCanvasActive = settings.tideLampTheme
    // ARC-021 D-6：糖果转盘档实底画布同款让位（机身画布优先，偏好保留，
    // 关档即回）。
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
    // 背景平面激活 = 静态壁纸 / 应用内壁纸 / 动态背景 / 系统透传任一生效。
    // ARC-015 D-6：海报档容器恒实底（translucentBackdropSurfaces 不接管 ——
    // 平涂海报色禁半透，风格卡 §7「Don't use transparency tints」）。
    // ARC-016 D-6：毛线计数档同款裁决（贴纸平涂色禁半透，风格卡 §7）。
    // ARC-019 D-6：象牙潮汐档同款裁决（纸面平涂禁半透，风格卡 §7「no
    // cards / no boxes」—— 容器靠发丝线分离，不靠半透）。
    val backdropActive = (
        appearanceSnapshot.enabled || wallpaperRendered || resolvedBackground.active || transparencyLive
        ) && !stompboxCanvas && !tuftCanvas && !posyCanvas && !emberCanvas && !ivoryCanvas && !tideLampCanvasActive && !candyWheelCanvasActive && !solidHudCanvas
    val gyroSource = remember { GyroInteractionSource(appContext) }
    val gyroEnabled = resolvedBackground.active &&
        backgroundSpec.interaction.enabled &&
        backgroundSpec.interaction.gyroUserOptIn &&
        backgroundSpec.interaction.kinds.contains("GYRO")
    DisposableEffect(gyroEnabled) {
        if (gyroEnabled) {
            gyroSource.start()
        } else {
            gyroSource.close()
        }
        onDispose { gyroSource.close() }
    }
    val gyroTiltX by gyroSource::tiltX
    val gyroTiltY by gyroSource::tiltY
    val parallaxOffset = remember(touchParallaxOffset, gyroTiltX, gyroTiltY) {
        Offset(
            (touchParallaxOffset.x + gyroTiltX * 0.08f).coerceIn(-0.2f, 0.2f),
            (touchParallaxOffset.y + gyroTiltY * 0.08f).coerceIn(-0.2f, 0.2f),
        )
    }

    // U3（M3E 改版 §6.1）：生效态四分类计数 —— app 壳从 core:shell 登记簿
    // 映射（与 shizukuUi 的壳层映射模式同构，dashboard 零 shell 依赖）。
    val effectEntries by EffectStateStore.entries.collectAsState()
    val effectOverview = remember(effectEntries) {
        effectEntries.values.groupingBy { it.outcome }.eachCount().let { byOutcome ->
            EffectOverview(
                applied = byOutcome[EffectStateStore.Outcome.APPLIED] ?: 0,
                reverted = byOutcome[EffectStateStore.Outcome.REVERTED] ?: 0,
                blocked = byOutcome[EffectStateStore.Outcome.BLOCKED] ?: 0,
                profileOnly = byOutcome[EffectStateStore.Outcome.PROFILE_ONLY] ?: 0,
            )
        }
    }

    // 恢复出的待重挂应用详情（一次性消费）
    // NB-15：key 不能挂 pendingAppDetailPackage —— effect 开头就把它置
    // null，期间任意一次重组（如 ShizukuMonitor 立即回调把状态从
    // NotRunning 翻成 Running —— 本应用核心场景必现）会让 key 变 null
    // → 正在挂起的 effect 被取消 → 进程死亡恢复的应用详情页静默丢失。
    // LaunchedEffect(Unit) 只跑一次，不受该 var 重组波动影响。
    LaunchedEffect(Unit) {
        val pkg = backStack.pendingAppDetailPackage ?: return@LaunchedEffect
        backStack.pendingAppDetailPackage = null
        val onAppManager = (backStack.current as? Screen.Tool)?.toolId == ToolCatalog.ID_APP_MANAGER
        if (!onAppManager) return@LaunchedEffect
        val app = registry.appInfoProvider.installedApps()
            .firstOrNull { it.packageName == pkg }
        if (app != null) backStack.push(Screen.AppManagerDetail(app))
    }

    // FEAT-048：外部打开请求（anur:// 深链 / .anurcard 卡带，AnurOpenActivity
    // 经用户确认后投递）。这里只裁决「能不能开」：已安装且已启用 → 回到「脚本」
    // tab 并进入详情页，由详情页认领请求（带入口与参数重开会话，不替用户点动作）；
    // 其余情况清掉请求、人话提示、停在模块库（不替用户装东西）。
    val pendingAnurOpen by AnurRuntimeHub.pendingOpen.collectAsState()
    LaunchedEffect(pendingAnurOpen) {
        val request = pendingAnurOpen ?: return@LaunchedEffect
        val described = withContext(Dispatchers.Default) {
            runCatching { registry.anurRegistry.repository.describe(request.moduleId) }.getOrNull()
        }
        when (val resolution = AnurOpenRequests.resolve(request, described)) {
            is AnurOpenResolution.Ready -> {
                backStack.selectTab(4)
                if (backStack.current != Screen.AnurDetail(request.moduleId)) {
                    backStack.push(Screen.AnurDetail(request.moduleId))
                }
            }
            else -> {
                AnurRuntimeHub.clearOpen()
                Toast.makeText(appContext, resolution.userMessage(), Toast.LENGTH_LONG).show()
                backStack.selectTab(4)
            }
        }
    }

    // FEAT-048：文件管理器「打开方式」送来的模块包（AnurOpenActivity 经用户确认后
    // 投递）。回到「脚本」tab 的模块库根页，由模块库页认领 —— 验签、自检、L1 同意
    // 都走与手动点「安装」相同的流程；主壳这里不碰包字节。
    val pendingAnurInstall by AnurRuntimeHub.pendingInstall.collectAsState()
    LaunchedEffect(pendingAnurInstall) {
        if (pendingAnurInstall != null) backStack.selectTab(4)
    }

    // 插件本机状态版本号：安装 / 卸载 / 补丁应用后自增 —— 驱动插件中心
    // 「我的插件」分区、安装徽章与仪表盘统计重读磁盘。
    var pluginStateVersion by remember { mutableStateOf(0) }
    val bumpPluginState = { pluginStateVersion += 1 }
    val installedPluginIds = remember(pluginStateVersion) {
        registry.pluginInstaller.installed().map { it.id }.toSet()
    }

    BackHandler(enabled = backStack.canPop) { backStack.pop() }

    // 屏幕级状态保持（v0.8.5）：每个屏幕在 SaveableStateHolder 下组合 ——
    // push 详情页时旧屏的 rememberSaveable（列表滚动位置 / 入场已播标记）
    // 自动存入 holder；pop 回来时原位恢复（此前直接换内容会销毁旧屏，
    // 返回后列表一律跳回顶部 —— 用户明确反馈的痛点）。
    // N-UI-009 §5.2：holder 改由 MainActivity 注入（主题壳之外创建，
    // 主题开关不再丢弃键控滚动位置）。

    // U2 收口③（M3E 改版 §5 导航壳行）：窗口宽度分级断点（600dp，
    // material3 窗口尺寸分级同源）—— 窄屏保留玻璃底栏布局（方案裁决：
    // 手机不换壳，玻璃只做装饰层）；中等/展开宽度走 NavigationSuite
    // Scaffold（rail 族），底栏让位后内容不再为悬浮胶囊预留大额底部净空
    // （保留 24dp 基础呼吸位，手势导航不误触）。
    val compactWidth = LocalConfiguration.current.screenWidthDp < 600
    // N-UI-008 §14 赛博布局批次（§15 修订为右舷）：开启态导航迁至右舷舰轨，
    // 窄屏不再组合底栏 —— 内容舱无需为悬浮胶囊预留大额底部净空（与中/
    // 宽屏同口径 24dp 呼吸位）；关闭态（HUD 未启用 / mono 档）底栏照常组合，
    // 净空原样。
    val bottomClearance = when {
        !compactWidth -> 24.dp
        LocalHudTheme.current != null -> 24.dp
        else -> AbyssBottomBarHeight + 24.dp
    }

    CompositionLocalProvider(
        LocalLiquidGlassNav provides liquidNavLink,
        LocalGlassIntensity provides settings.glassIntensity,
        // 分级降级（v0.7.8）：NO_LENS 档全玻璃件跳过 AGSL lens，其余效果保留
        LocalGlassLensEnabled provides lensEnabled,
        // 玻璃采样链在位标记（用户反馈「玻璃与液滴面板选项无法生效」）：
        // 透传态壁纸镜像不可得或系统低于 Android 12 时，底栏整条玻璃链
        // 回落 M3 卡面，全部调校失效却没有状态反馈 —— 现在单点提供给
        // 设置页如实告知（CORE-006 v2 断路器可见性收口同款纪律）。
        LocalGlassSamplingLive provides (
            effectiveBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ),
        // FEAT-042 精调三参：色散 / 边缘光泽 / 膜浓度（设置页实时可调，重启保持）
        LocalGlassChromatic provides settings.glassChromatic,
        // v0.11.17：边缘渐变光总开关 = 0 才是真的关 —— 整栏 top rim、液滴
        // 4d 流光与 Highlight 共用这一个系数（此前滑杆 0 仍见光带）。
        LocalGlassEdgeGlow provides if (settings.glassEdgeLightEnabled) {
            settings.glassEdgeGlow
        } else {
            0f
        },
        LocalGlassTintOpacity provides settings.glassTintOpacity,
        // v0.11.22：液态玻璃精调扩展（模糊 / 折射 / 液滴放大 / 色温）
        LocalGlassBlurScale provides settings.glassBlurScale,
        LocalGlassLensScale provides settings.glassLensScale,
        LocalGlassDropletMagnify provides settings.glassDropletMagnify,
        LocalGlassEdgeTint provides settings.glassEdgeTint,
        // 液滴弹动效果：设置页「液态玻璃弹动」→ AbyssLiquidMotion 弹簧档
        //（组合期同步，不进 remember key，拖拽中不重建 motion）。
        LocalGlassLiquidBounce provides settings.glassLiquidBounce,
        // FR-TOUCH-001 / FR-TOUCH-002 触感反馈批次：图标零位移开关、
        // 触碰弧光强度、长按形变幅度、回弹阻尼（单一事实源仍 =
        // SettingsRepository，resetGlassSettings 同步复位）。
        LocalGlassZeroDisplacement provides settings.glassZeroDisplacement,
        LocalGlassTouchRim provides settings.glassTouchRim,
        LocalGlassPressDeform provides settings.glassPressDeform,
        LocalGlassReboundDamping provides settings.glassReboundDamping,
        // ARC-013 §5.2 生效链：外观背景聚合快照（DC-013 单一事实源 =
        // SettingsRepository）→ 渲染层；Mono 档在快照上强制灰度（ADR-013-C）。
        // N-BG-001 §3.3 互斥：动态背景生效时静态层强制关（双背景不叠加），
        // 静态偏好值不动 —— 动态关闭即原样恢复（回滚零成本）。
        LocalAppearanceSettings provides appearanceSnapshot,
        // N-BG-010（FR-009/013/014 · P4）：裁决结论 + 帧心跳注入
        //（设置页状态诊断卡消费同一结论）。
        LocalWallpaperResolution provides sourceResolution,
        LocalWallpaperFrameHeartbeat provides wallpaperFrameHeartbeat,
        // N-WP-008 M0 · T1 语义快照（设置页色点 / 状态行消费；桥关 = null）。
        LocalWallpaperThemeSnapshot provides wallpaperBridge.theme,
        // N-BG-002 §3.2：背景派生玻璃档 / 采样策略 / 播放模式（单点 provide）。
        LocalBackgroundGlassProfile provides glassProfileEnum,
        LocalBackgroundGlassAdjustment provides glassAdjustment,
        // N-UI-014 F1：背景统计注入（与 glassAdjustment 同源同批 —— 效果链
        // 与设置页提示态共用同一事实源；滞回见上，如需新 local 仍在本处提供）。
        LocalGlassBackgroundStats provides GlassBackgroundStats(
            luma = glassFloorStats.luma,
            variance = glassFloorStats.variance,
        ),
        LocalBackdropSourcePolicy provides resolvedBackground.samplePolicy,
        LocalPlaybackMode provides resolvedBackground.playback,
    ) {
        // 更新后首启「作者公告 → 更新日志」序列（每版一次；设置 → 更新 可复看 / 清除）
        com.abyss.tools.feature.settings.WhatsNewHost(
            store = settings.whatsNew,
            announcements = registry.announcements,
            updateManager = registry.updateManager,
            currentVersion = com.abyss.tools.core.common.AppInfo.VERSION_NAME,
        )
        // N-WP-004 · 背景平面激活（静态壁纸 / 应用内壁纸 / 动态背景任一）
        // → 容器色板半透明化（壁纸从卡片下透出，「不透明的地方太多」修复）。
        // 嵌套 MaterialTheme 显式透传 typography / shapes / motionScheme
        //（嵌套不传即回落默认值，会静默丢失 M3E 排版与动效 —— N-WP-005
        // 补透传 motionScheme，恢复屏幕转场动效与外层主题的一致性）。
        // 无背景平面时色板原样。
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
        // N-WP-008 M0 §5.1 改动点 3：T0 透传生效时根 Box 不绘制不透明底色
        //（窗口透明 + FLAG_SHOW_WALLPAPER，系统壁纸层直接透进来）。
        // N-WP-008 补丁二轮（用户反馈「颜色太淡 / 雾蒙蒙 / 背景变白」）：
        // 透传态整屏纱罩全量下线 —— 旧实现铺 0.25 白纱 / 0.12 黑纱
        //（wallpaperScrimOf 口径），亮壁纸被白纱盖出发淡发雾，卡片密集页
        // 再叠 0.55 半透容器观感即「背景发白」；透传的价值就是壁纸本色
        // 直出（§3.1「视觉完全一致」），正文可读性由 translucentBackdrop
        // Surfaces 半透容器与底栏 M3 卡面承载，不再整屏压纱。
        // wallpaperScrimOf / wallpaperScrimIsDark 保留为 T1 / M3 语义契约
        //（WallpaperBridgeDecisionTest 钉死），透传态不再消费。
        // N-WP-008 M0 §5.1 改动点 2：窗口侧透传同步（Activity 级 flag，
        // 与 MainActivity secureScreen 的 SideEffect 同款即时同步模式；
        // 透明 → WMS 合成系统壁纸窗口，含动态壁纸实时帧）。
        val activityWindow = (LocalContext.current as? android.app.Activity)?.window
        val fallbackBackgroundColor = androidx.core.content.ContextCompat.getColor(
            LocalContext.current,
            com.abyss.tools.R.color.abyss_background,
        )
        // 幂等同步（SideEffect 每次重组后执行 —— add/clear 幂等，频次无关；
        // 与 MainActivity secureScreen 同款模式）。
        androidx.compose.runtime.SideEffect {
            activityWindow?.let {
                WallpaperWindowController.apply(it, transparencyLive, fallbackBackgroundColor)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                // N-WP-008 补丁三轮（用户反馈「切界面互相遮挡 / 拖影会一直
                // 叠加 / 滑后台再打开才正常」残影根治）：T0 透传态根 Box 首笔
                // 全屏清屏。窗口侧 format 同步（WallpaperWindowController 补丁
                // 三轮，setFormat(TRANSLUCENT)）在冷开桥会话下让渲染器按半
                // 透明窗口逐帧原生清屏；但运行中开桥时渲染器 opacity 已在
                // 窗口挂载时定型，OEM 实现仍可能保留缓冲区旧像素（AOSP
                // HardwareRenderer.setOpaque 语义：不透明渲染器「app 自证每
                // 像素全覆盖，否则 corruption」，透传态恰恰大量像素故意不画）
                // —— 切页旧屏残影盖住新屏（互相遮挡）、液滴拖动每帧留一份旧
                // 像（拖影叠加）、滑后台重建 Surface 才清零。此修饰符把「每个
                // 绘制帧首笔把窗口清成全透明」变成 Compose 侧显式动作：清屏
                // 后壁纸直透（WMS 合成在窗口之下），本帧内容在其上重画，被
                // 上一帧占据的脏区随重画同步清零 —— 残影的成因链断在源头。
                // 仅透传态启用；桥关时根 Box 有不透明底色逐字覆盖，零开销。
                .then(if (transparencyLive) Modifier.clearWindowStalePixels() else Modifier)
                // T0 生效：零底色零纱罩（壁纸本色直出）；
                // 否则：现状底色逐字不变（透传关闭时回滚零变化）。
                // N-UI-008 M5 → 合并批次：HUD 底色位（近黑底 + 结构线栅格
                // + 辉光 + 粗横带，色随强调色换装）—— 顶层 tab 之下的全页
                // 共享同一底色层；透传态（壁纸桥）不挂载，用户壁纸偏好原样
                // 生效。非 HUD 档逐字保留现状。
                .let { m ->
                    if (transparencyLive) {
                        m
                    } else if (LocalHudTheme.current != null) {
                        // N-UI-008 M1：深渊 HUD 底色位（旁路分支，在既有
                        // mono / 赛博分支之后 —— 渲染共存裁决：既有档位优先，
                        // 深渊 HUD 仅在默认档上生效，档位值本身零读写）。
                        m.hudBackdrop()
                    } else if (LocalEmberRibbonTheme.current) {
                        // ARC-018 D-6：余烬缎带档底色位 —— 暖黑画布 + 顶缘 22%
                        // 径向辉光（风格卡 §1「one faint radial glow from
                        // the top edge」；辉光画在底色之上、内容之下）。
                        m.background(MaterialTheme.colorScheme.background)
                            .emberTopGlow()
                    } else if (LocalIvoryTideTheme.current) {
                        // ARC-019 D-6：象牙潮汐档底色位 —— 暖象牙纸 +
                        // 底部 16% 沙潮（浏览面地平线，风格卡 §1「a warm
                        // horizon」；潮汐即状态 —— 工具箱恒静息沙金，深档
                        // 夜纸 + 潮汐 70% 发光）。
                        m.background(MaterialTheme.colorScheme.background)
                            .ivoryTideCanvas(
                                hue = IvoryTideHue.IDLE,
                                heightFraction = IvoryTideDimens.TideHeightBrowse,
                                dark = darkTheme,
                            )
                    } else if (LocalTideLampTheme.current) {
                        // ARC-020 D-6：潮灯档底色位 —— 每屏同一垂直三停
                        // 渐变（海玻璃水色 #B2E4EB → #D3F0F2 → 泡沫白
                        // #F6FCFB，风格卡 §1「Every screen sits on the
                        // same vertical gradient」；深档 = 深水夜潮三停；
                        // 渐变画在一切之下 —— 含底栏之后）。
                        m.background(MaterialTheme.colorScheme.background)
                            .tideLampCanvas(dark = darkTheme)
                    } else if (LocalCandyWheelTheme.current) {
                        // ARC-021 D-6：糖果转盘档底色位 —— 机身画布（单色
                        // 糖果塑料 + 3% 颗粒 + 6pt 内缩 1pt 亮倒角 + 四角
                        // 螺丝，风格卡 §1「The screen is the moulded shell
                        // of a pocket player」；单模设备脸外观无关；机身
                        // 子档经 LocalCandyWheelBody 单通道下发）。
                        m.background(MaterialTheme.colorScheme.background)
                            .candyWheelCanvas()
                    } else {
                        m.background(MaterialTheme.colorScheme.background)
                    }
                }
                // N-BG-005 §5 TOUCH：空白区拖动驱动背景视差（子内容消费的
                // 事件不扰动；只作用于可见播放面，不触发玻璃重录）。
                .touchParallax(enabled = interactionEnabled) { delta ->
                    touchParallaxOffset = Offset(
                        (touchParallaxOffset.x + delta.x).coerceIn(-0.2f, 0.2f),
                        (touchParallaxOffset.y + delta.y).coerceIn(-0.2f, 0.2f),
                    )
                },
        ) {
            // ── N-UI-016 · 底栏拖动换页连续画布 ─────────────────────────
            // 四主页面同框 HorizontalPager（摄像头式 1:1 连续平移）：底栏拖
            // 动 / 画布直滑 / 图标点按 / 外部路由四路输入全部汇流 PagerState
            // （唯一连续进度事实源），透镜与页面共享同一位置流。同步器随
            // 「画布可见性」条件创建（顶层四根之一 ⟺ 画布在位）：详情 /
            // Anur 离开即销毁、返回即按当时 tab 重建落位 —— 无陈旧恢复错位。
            // 动效总闸（MotionPolicy 口径）关闭时直切回退：点击即落位、画布
            // 禁直滑、拖动增量空转。
            val navMotionMode =
                com.abyss.tools.core.designsystem.motion.rememberAbyssMotionMode()
            val onCanvasRoot = backStack.current in NavPagerRootScreens
            val pagerSync = if (onCanvasRoot) {
                rememberAbyssNavPagerSync(
                    enabled = navMotionMode ==
                        com.abyss.tools.core.designsystem.motion.AbyssMotionMode.FULL,
                    initialPage = backStack.tabIndex,
                    pageCount = NavPagerRootScreens.size,
                    selectedIndex = backStack.tabIndex,
                    bounce = com.abyss.tools.core.designsystem.glass.LocalGlassLiquidBounce.current,
                    onTabSettled = { index -> backStack.selectTab(index) },
                )
            } else {
                null
            }

            // ── N-BG-002 §3.1 可见播放面（ADR-015 D-3 双平面之一）──────
            // 必须在采样源 Box 之外：30/24/15fps 全速播放，帧更新不使
            // 采样源玻璃重录；玻璃折射由采样面 BackdropSnapshotBridge
            // 按 ≤4 次/秒低频快照独立供给（重录仅由 SamplePolicy 驱动）。
            AnimatedBackgroundLayer(
                repo = backgroundRepo,
                // N-WP-008 M0：T0 透传接管渲染平面时本层让位（asset 置 null
                // —— 不与闸门静帧不降源冲突：透传是更高优先级源的接管，
                // 而非闸门拒绝；偏好不动，回滚零成本，§4.3 让位语义同构）。
                // ARC-015 D-6：海报档实底画布同款让位（动态背景偏好保留，
                // 关档即回）。
                // ARC-016 D-6：毛线计数档实底画布同款让位（奶油贴纸画布优先）。
                asset = if (solidHudCanvas || transparencyLive || stompboxCanvas || tuftCanvas) null else effectiveAsset,
                playback = resolvedBackground.playback,
                quality = resolvedBackground.quality,
                state = playbackState,
                scrim = backgroundScrim,
                parallax = parallaxOffset,
                loop = backgroundSpec.playback.loop,
                modifier = Modifier.fillMaxSize(),
            )
            // ── N-WP-009 v3 可见播放面（应用内壁纸：用户自选图 / 视频）─────────────────────
            // 与 AnimatedBackgroundLayer 同平面同纪律：在采样源 Box 之外
            // 全速渲染（视频 30fps 抽帧），帧更新不触发玻璃重录；动态背景
            // 生效时本层不渲染（优先级：动态背景 > 应用内壁纸）。
            // ARC-015 D-6：海报档实底画布让位（壁纸偏好保留，关档即回）。
            // ARC-016 D-6：毛线计数档实底画布同款让位。
            if (wallpaperRendered && !solidHudCanvas && !stompboxCanvas && !tuftCanvas) {
                InAppWallpaperLayer(
                    wallpaper = wallpaperController,
                    playback = wallpaperPlayback,
                    modifier = Modifier.fillMaxSize(),
                    // DC-019（FR-006 / AC-004）：浅色蒙层从设置读入
                    //（默认 0.25，替代硬编码 0.7 洗白；深色 0.12 常量在
                    // 层内自理）。
                    scrimLight = settings.inAppScrimLight,
                    // FR-014：帧心跳回调（视频出新帧才跳，静态图 / 省电
                    // 静帧不冒充）。
                    onFrameTick = { wallpaperFrameTicks += 1 },
                )
            }
            // 内容层 = 玻璃采样源：内容滚过底栏下方时被真实采样（采样源
            // 本体保留 —— 底栏折射需要它；页内玻璃卡不接 backdrop）。
            // （安全模式下无采样源 —— 修饰符链保持空操作，玻璃件全 Frosted）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (effectiveBackdrop != null) Modifier.abyssBackdropSource(effectiveBackdrop) else Modifier)
                    // LG-NAV-001：实验栏的 Haze 采样源（同一内容层；无消费方时不录制）。
                    .then(liquidNavLink?.source ?: Modifier),
            ) {
                // ── N-WP-008 M1 · T2 玻璃采样面（透传态系统壁纸镜像）────
                // 采样源 Box 第一个子节点（z 序最底）：透传态底栏玻璃
                // 折射系统壁纸位图镜像（详见上方 effectiveBackdrop 接线处
                // 注释；镜像不可得时 effectiveBackdrop 已为 null，本分支
                // 不占位）。位图静态常驻 —— 镜像刷新（换壁纸 / 回前台）
                // 即位图替换即重录，零常驻循环。
                if (transparencyLive && bridgeMirror != null) {
                    Image(
                        bitmap = bridgeMirror,
                        contentDescription = null, // 采样面：只供玻璃折射，非可见内容
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        alignment = Alignment.BottomCenter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(AbyssBottomBarHeight + 24.dp)
                            .align(Alignment.BottomCenter),
                    )
                }
                // LG-WP-001 · 透传纱罩：壁纸（含 T2 镜像）之上、内容与各采样面
                // 之下 —— 屏幕所见与玻璃折射（Backdrop / Haze 源均挂本 Box）
                // 是同一画面。默认强度 0 不组合（「壁纸本色直出」零回归）。
                if (transparencyLive && passthroughVeil.isActive) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                (if (passthroughVeil.light) Color.White else MaterialTheme.colorScheme.scrim)
                                    .copy(alpha = passthroughVeil.alpha),
                            ),
                    )
                }
                // ── N-BG-002 §3.1 玻璃采样面（双平面之二）──────────────
                // 采样源 Box 第一个子节点：按 SamplePolicy ≤1/≤4 次/秒把
                // 低频快照画进采样层（重录仅由采样档驱动）；动态背景关闭时
                // 零内容 —— 既有静态 AppearanceBackdrop 链路原样接管。
                //
                // N-BG-007 FR-017（R1，R-10 修复）：采样面收敛到**底栏采样
                // 区**（宽满 / 高 = 底栏 + 24dp）—— 旧全屏不透明快照把采样
                // 源 Box 之下 1mm 的可见播放面整层盖住，用户只能看到 ≤1fps
                // 低频快照；收敛后其余区域透出下层全速播放面，底栏玻璃仍
                // 录到背景快照（AC-008）；重录仍由 SamplePolicy 驱动不变。
                if (!solidHudCanvas) {
                    BackdropSnapshotBridge(
                        asset = if (resolvedBackground.active) effectiveAsset else null,
                        policy = resolvedBackground.samplePolicy,
                        quality = resolvedBackground.quality,
                        state = playbackState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(AbyssBottomBarHeight + 24.dp)
                            .align(Alignment.BottomCenter),
                    )
                }
                // ── N-WP-002 玻璃采样面（应用内壁纸）─────────────────
                // 与 BackdropSnapshotBridge 同位同口径：底栏采样区内以
                // ≤4 次/秒位图替换驱动玻璃重录（液态玻璃折射到壁纸，
                // 相位差 ≤250ms）；仅应用内壁纸渲染时占位，与
                // BackdropSnapshotBridge 互斥（动态背景优先）。
                if (wallpaperRendered && !solidHudCanvas) {
                    WallpaperGlassBridge(
                        wallpaper = wallpaperController,
                        playback = wallpaperPlayback,
                        // DC-019（FR-005 / AC-005）：采样档从设置读入
                        //（1 高清 / 2 默认 / 3 性能；重录 ≤4fps 不变）。
                        snapshotScale = settings.glassSnapshotScale,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(AbyssBottomBarHeight + 24.dp)
                            .align(Alignment.BottomCenter),
                    )
                }
                // ARC-013 §5.5：自定义背景层 —— 必须是采样源 Box 的第一个子
                // 节点（底栏 backdrop 才能采到背景，玻璃 / 模糊联动不丢层）；
                // 同时位于 AnimatedContent 之下，转场不带着背景一起动画化。
                // 解码 + 模糊全部 IO 后台静态预计算（ADR-013-B），零 GPU pass。
                // （N-BG-001 互斥：动态背景生效时本层由上方 LocalAppearanceSettings
                //  强制关，静态位图不再叠加。N-WP-002 同构：应用内壁纸渲染时
                //  本层同样强制关 —— 双背景不叠加。）
                // N-WP-007 / DC-019（P2b · FR-016）：L2 磨霜层参数从
                // 设置读入（默认关 = 零打扰；P4 落开关 UI 后用户可调）。
                if (!solidHudCanvas) {
                    AppearanceBackdrop(
                        modifier = Modifier.fillMaxSize(),
                        frost = FrostSpec(
                            enabled = settings.frostEnabled,
                            intensity = settings.frostIntensity,
                        ),
                    )
                }
                // 屏幕内容槽（N-ANIM-003 换页动效已整体删除）：换页一律直切
                //（EnterTransition.None togetherWith ExitTransition.None，见下方
                // AnimatedContent），零位移零缩放零双页并存：旧页立即退场、新页
                // 立即接管。
                val composeScreen: @Composable (Screen) -> Unit = { screen ->
                    stateHolder.SaveableStateProvider(key = screen.stateKey()) {
                        BottomClearanceBox(screen, bottomClearance) {
                            when (screen) {
                                Screen.Dashboard -> DashboardScreen(
                                    // 玻璃采样收敛（v0.8.0）：真实液态玻璃仅底栏一处 ——
                                    // 页内玻璃卡全 Frosted（GPU 驱动崩溃排查中，页内玻璃
                                    // 后续再设计；恢复 = 本参数传回 backdrop 即可）
                                    backdrop = null,
                                    updateManager = registry.updateManager,
                                    onOpenTool = {
                                        backStack.push(Screen.Tool(it))
                                    },
                                    // N-UI-003 R07：统计/插件生态/路线图下线，仪表盘
                                    // 不再拉插件索引（省一次首页网络请求）；插件入口
                                    // 统一底部「插件」tab。
                                    bottomClearance = bottomClearance,
                                    // N-UI-003 R08：快捷工具自定义（abyss_settings 单一
                                    // 事实源；读写均经 SettingsRepository）。
                                    quickToolIds = settings.quickToolIds,
                                    onQuickToolsChange = { settings.quickToolIds = it },
                                    autoCheckUpdates = settings.checkOnLaunch,
                                    shizukuUi = shizukuStatus.toShizukuUi(),
                                    installPermGranted = registry.installPermGranted(),
                                    snapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                    // U3（M3E 改版 §6.1）：app 壳从 core:shell 登记簿映射
                                    // 四态计数（与 shizukuUi 的壳层映射模式同构）。
                                    effectOverview = effectOverview,
                                    // U3 收口（M3E 改版 §6.1）：概览格 → 诊断中心
                                    // （N-EXP-003 v0.3 时间线页）
                                    onOpenDiagnostics = {
                                        backStack.push(
                                            Screen.SettingsSection(SettingsSections.DIAGNOSTICS),
                                        )
                                    },
                                    // N-NXS-001 M4：归墟引擎卡（原权限管理）—— Provider
                                    // 读数 + 控制台独立页入口 + 重新探测（双壳同构）。
                                    nexusProviders = rememberNexusProviderSummary(shizukuStatus),
                                    onOpenNexus = { backStack.push(Screen.Nexus) },
                                    onRefreshNexus = { registry.refreshNexus() },
                                )

                                Screen.NavHub -> NavHubScreen(
                                    bottomClearance = bottomClearance,
                                    onOpenTool = { id ->
                                        backStack.push(Screen.Tool(id))
                                    },
                                    snapshot = privilegeSnapshot,
                                )

                                Screen.Settings -> SettingsScreen(
                                    settings = registry.settings,
                                    // FEAT-035：分区入口 → push 子页（栈深 2、底栏隐藏）
                                    onOpenSection = { backStack.push(Screen.SettingsSection(it)) },
                                    launcherIcons = registry.launcherIconGateway,
                                    bottomClearance = bottomClearance,
                                    githubAuth = registry.githubAuth,
                                )

                                is Screen.SettingsSection -> SettingsSectionScreen(
                                    sectionId = screen.sectionId,
                                    settings = registry.settings,
                                    updateManager = registry.updateManager,
                                    versionName = AppInfo.VERSION_NAME,
                                    launcherIcons = registry.launcherIconGateway,
                                    onClearPluginCache = { registry.pluginInstaller.clearCache() },
                                    // N-UPD-005：更新分区镜像可选（共享路由器，probeCache 互通）
                                    mirrorRouter = registry.mirrorRouter,
                                    onRestartOnboarding = onReopenOnboarding,
                                    // N-EXP-002：会话分区接线（全局单例 + 撤销中心人话出口）
                                    sessionLog = registry.sessionLog,
                                    onUndoEvent = { eventId ->
                                        registry.undoCenter.undo(eventId).humanMessage()
                                    },
                                    onBack = { backStack.pop() },
                                    // N-NXS-001：归墟引擎摘要与控制台入口（设置 → 权限分区；
                                    // M4 起直达控制台独立页）
                                    nexusSummary = rememberNexusPermissionSummary(),
                                    onOpenNexus = { backStack.push(Screen.Nexus) },
                                    // N-PRW-001：提权工作台（归墟卡之后 · 五档阶梯 / Shizuku 四态）
                                    workbench = rememberPrivilegeWorkbenchState(shizukuStatus, privilegeSnapshot),
                                    workbenchSnapshot = privilegeSnapshot,
                                    onOpenWorkbenchCapability = onOpenCapability,
                                    // N-BG-001 §3.2：动态背景仓储（系统壁纸桥一键启动消费；
                                    // N-WP-009 v2：壁纸与背景页/壁纸源总控卡下线后仅桥卡需要）。
                                    backgroundRepository = registry.backgroundRepository,
                                    // N-UI-006：自定义壁纸状态注入（应用内壁纸控制器单点扇出）。
                                    wallpaper = wallpaperController,
                                    // N-UI-008：深渊 HUD 独立主题控制器（独立 pref，不读写既有键）。
                                    hudTheme = registry.hudTheme,
                                    // N-UI-005：外观三级详情页入口（返回栈 push）。
                                    onOpenAppearanceDetail = { pageId ->
                                        backStack.push(Screen.AppearanceDetail(pageId))
                                    },
                                    onOpenThemeHub = { backStack.push(Screen.ThemeHub) },
                                    announcements = registry.announcements,
                                    githubAuth = registry.githubAuth,
                                )

                                // 主题中心（设置 → 界面 → 主题汇聚页）与主题设置页
                                Screen.ThemeHub -> ThemeHubScreen(
                                    settings = registry.settings,
                                    onBack = { backStack.pop() },
                                    onOpenThemeSettings = { id ->
                                        backStack.push(Screen.ThemeSettings(id.name))
                                    },
                                    onOpenAppearanceDetail = { pageId ->
                                        backStack.push(Screen.AppearanceDetail(pageId))
                                    },
                                )
                                is Screen.ThemeSettings -> ThemeSettingsScreen(
                                    themeId = screen.themeId,
                                    settings = registry.settings,
                                    hudTheme = registry.hudTheme,
                                    onBack = { backStack.pop() },
                                    onOpenAppearanceDetail = { pageId ->
                                        backStack.push(Screen.AppearanceDetail(pageId))
                                    },
                                )

                                // N-UI-005 · 外观三级详情页（设置 → 界面 → 详情）
                                is Screen.AppearanceDetail -> AppearanceDetailScreen(
                                    pageId = screen.pageId,
                                    settings = registry.settings,
                                    launcherIcons = registry.launcherIconGateway,
                                    onBack = { backStack.pop() },
                                    // N-UI-006 · 自定义壁纸页注入（应用内壁纸控制器 +
                                    // 静态/动态背景状态 + 让位接线，与渲染层同源；
                                    // N-WP-009 v2：壁纸与背景页下线，本页承载自定义壁纸）。
                                    wallpaper = wallpaperController,
                                    staticBackgroundActive = settings.bgEnabled && settings.bgUri != null,
                                    dynamicBackgroundActive = resolvedBackground.active,
                                    onYieldDynamicBackground = {
                                        // N-WP-002：替换语义 —— 应用时动态背景让位
                                        //（失败留诊断不静默，不影响本地状态翻转）。
                                        backgroundRepo.disable()
                                            .onFailure { failure ->
                                                com.abyss.tools.core.common.diagnostics.DiagnosticsLog.warn(
                                                    com.abyss.tools.core.common.diagnostics.DiagnosticsLog.Kind.GENERAL,
                                                    subject = "in-app-wallpaper",
                                                    message = "动态背景让位失败：${failure.javaClass.simpleName}",
                                                )
                                            }
                                    },
                                )

                                // N-NXS-001 M4：归墟引擎控制台独立页（仪表盘首屏卡 /
                                // 工具箱页头 / 设置权限分区三处入口，双壳同构）。
                                Screen.Nexus -> {
                                    val nexusConsole = rememberNexusConsoleState(shizukuStatus, privilegeSnapshot)
                                    // FR-008：页面进入即重探设备读数（不跨会话缓存旧读数）
                                    LaunchedEffect(Unit) { registry.deviceRepositoryOrNull()?.refresh() }
                                    // P4：权限中心后端分区——进入即重探 su 可用性 + 会话快照
                                    LaunchedEffect(Unit) {
                                        registry.privilegeCenterOrNull()?.run {
                                            refreshAvailability()
                                            refreshSessions()
                                        }
                                    }
                                    // P5：进入即刷新远程签名档案链（接收后组合层自动重算）
                                    LaunchedEffect(Unit) { registry.refreshCompatArchive() }
                                    NexusConsoleScreen(
                                        state = nexusConsole,
                                        onBack = { backStack.pop() },
                                        onRefresh = { registry.refreshNexus() },
                                        onStartRoot = { registry.startNexus() },
                                        onOpenShizuku = onOpenShizuku,
                                        onReprobeDevice = { registry.deviceRepositoryOrNull()?.refresh() },
                                        onRunIdentityProbe = { registry.privilegeCenterOrNull()?.runIdentityProbe() },
                                        onAnswerConfirmation = { registry.privilegeCenterOrNull()?.answerConfirmation(it) },
                                        shellChannelReady = privilegeSnapshot.has(com.abyss.tools.core.common.Capability.SHIZUKU_SHELL),
                                        onPairWireless = { host, port, code -> registry.pairWireless(host, port, code) },
                                        onStartWireless = { host, port -> registry.startViaWireless(host, port) },
                                        onGrantPrivilege = { registry.grantBuiltinPrivilege(it) },
                                        onAuthorizeBuiltin = { kindKey, host, port -> registry.authorizeBuiltin(kindKey, host, port) },
                                        onVerifyBuiltin = { registry.verifyBuiltin() },
                                        onRevokeBuiltin = { registry.revokeBuiltin() },
                                        onAuthorizeWirelessChannel = { host, connectPort, pairingPort, code ->
                                            registry.authorizeWirelessChannel(host, connectPort, pairingPort, code)
                                        },
                                        onDisconnectWirelessChannel = { registry.disconnectWirelessChannel() },
                                        onRevokeWirelessPairingChannel = { registry.revokeWirelessPairingChannel() },
                                        onPinAction = { action -> registry.privilegeCenterOrNull()?.applyPinAction(action) }, // P11-E：钉选管理（双壳成对）
                                    )
                                }

                                // FEAT-048 anurjs：模块库 / 详情与运行容器 / 审计接线台
                                //（第 5 个 tab「脚本」，双壳同构）。
                                Screen.Anur -> AnurScreen(
                                    repository = registry.anurRegistry.repository,
                                    store = registry.anurStoreRepository,
                                    onOpenModule = { backStack.push(Screen.AnurDetail(it)) },
                                    onOpenAudit = { backStack.push(Screen.AnurAudit) },
                                    bottomClearance = bottomClearance,
                                    onBack = null,
                                )

                                is Screen.AnurDetail -> AnurDetailScreen(
                                    moduleId = screen.moduleId,
                                    registry = registry.anurRegistry,
                                    onBack = { backStack.pop() },
                                )

                                Screen.AnurAudit -> AnurAuditScreen(
                                    registry = registry.anurRegistry,
                                    onBack = { backStack.pop() },
                                )

                                // N-BG-009：.mpkg 全机扫描与扫描件预览（手动 DI：
                                // 扫描内核 / 索引仓储 / 导入链均来自 ServiceRegistry；
                                // 纯用户发起前台协程，零 FGS 零后台任务）。
                                Screen.MpkgScan -> MpkgScanScreen(
                                    settings = registry.settings,
                                    repo = registry.backgroundRepository,
                                    mpkg = registry.mpkgExtractor,
                                    scanner = registry.mpkgScanner,
                                    store = registry.mpkgScanStore,
                                    // N-WP-002：图片壁纸应用接线（替换语义单点裁决）。
                                    wallpaper = wallpaperController,
                                    applyOpenAssociation = { enabled ->
                                        MpkgOpenAssociation.apply(appContext, enabled)
                                    },
                                    onBack = { backStack.pop() },
                                )

                                // FEAT-034 FR-004：插件中心升为顶层 tab —— onBack = null
                                //（无返回箭头），标题与 tab 文案一致；详情页语义零变化。
                                Screen.PluginHub -> PluginHubScreen(
                                    repository = registry.pluginRepository,
                                    channelClient = registry.channelClient,
                                    installer = registry.pluginInstaller,
                                    onBack = null,
                                    onOpenPlugin = { pluginId ->
                                        backStack.push(Screen.PluginDetail(pluginId))
                                    },
                                    stateVersion = pluginStateVersion,
                                    onPluginsChanged = bumpPluginState,
                                    mirrorRouter = registry.mirrorRouter,
                                    mirrorPreference = settings.downloadMirror,
                                    onMirrorPreference = { settings.downloadMirror = it },
                                    title = "插件",
                                    // FEAT-037：深渊agent 置顶直达
                                    agentRelease = registry.agentRelease,
                                    linuxRuntimeStatus = registry.linuxRuntime.status,
                                    shizuposedStatus = registry.shizuposedStatus,
                                    onRefreshRuntimeEnvironment = { registry.refreshRuntimeEnvironment() },
                                    onOpenShizuku = onOpenShizuku,
                                    // 内容在悬浮底栏下方收尾（与首页 / 设置页同一让位口径）
                                    bottomClearance = bottomClearance,
                                )

                                is Screen.PluginDetail -> PluginDetailScreen(
                                    pluginId = screen.pluginId,
                                    repository = registry.pluginRepository,
                                    channelClient = registry.channelClient,
                                    installer = registry.pluginInstaller,
                                    bottomClearance = bottomClearance,
                                    // 玻璃采样收敛（v0.8.0）：同 Dashboard —— 页内玻璃全 Frosted
                                    backdrop = null,
                                    onBack = { backStack.pop() },
                                    onPluginsChanged = bumpPluginState,
                                    // 统一病毒拦截（v0.12.154）：插件自带 Material 3 拦截页，安装后直接拉起插件应用
                                    onEnterPlugin = if (screen.pluginId == "abyss-plugin-virus-guard") {
                                        { PluginAppLauncher.launch(appContext, "com.abyss.plugin.virusguard") }
                                    } else {
                                        null
                                    },
                                )

                                is Screen.AppManagerDetail -> AppDetailScreen(
                                    app = screen.app,
                                    provider = registry.appInfoProvider,
                                    gateway = registry.nexusShellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                is Screen.Tool -> {
                                    // 「以受限模式进入」已取消：工具页一律直达；缺少特权通道时由功能页与
                                    // 执行流水如实给出输出提示（不再在路由层拦截）。
                                    AbyssToolRoute(
                                        screen = screen,
                                        backStack = backStack,
                                        registry = registry,
                                        settings = settings,
                                        shizukuStatus = shizukuStatus,
                                        onRequestShizukuPermission = onRequestShizukuPermission,
                                        onOpenShizuku = onOpenShizuku,
                                        onOpenCapability = onOpenCapability,
                                        privilegeSnapshot = privilegeSnapshot,
                                        installedPluginIds = installedPluginIds,
                                        appContext = appContext,
                                        backgroundRepo = backgroundRepo,
                                        resolvedBackground = resolvedBackground,
                                        wallpaperController = wallpaperController,
                                    )
                                }
                            }
                        }
                    }
                }
                // U2 收口③（M3E 改版 §5 导航壳行）+ N-UI-003 R04/R05：内容槽
                // 提取为 lambda，供窄屏直排与 NavigationSuiteScaffold 两分支
                // 共用 —— AnimatedContent / 返回栈 / SaveableStateHolder 语义
                // 零改动；内部组合统一走 composeScreen（预览层同源）。
                val screenHost: @Composable () -> Unit = {
                    AbyssScreenHost(
                        backStack = backStack,
                        pagerSync = pagerSync,
                        transparencyLive = transparencyLive,
                        composeScreen = composeScreen,
                    )
                }
                AbyssChromeDispatch(
                    backStack = backStack,
                    screenHost = screenHost,
                    bottomItems = bottomItems,
                    compactWidth = compactWidth,
                )
            }

            AbyssChromeOverlayBar(
                backStack = backStack,
                bottomItems = bottomItems,
                compactWidth = compactWidth,
                pagerSync = pagerSync,
                effectiveBackdrop = effectiveBackdrop,
                navIndicatorStyle = settings.navIndicatorStyle,
            )

            // 执行输出小窗（可最小化）：任何经特权通道执行的命令都有可见的逐行输出与
            // 失败原因；有底部玻璃栏时让出栏位。
            val consoleLift = when {
                !(backStack.showBottomBar && compactWidth) -> 0.dp
                LocalMonoTheme.current -> 76.dp
                LocalHudTheme.current != null -> 0.dp
                else -> AbyssBottomBarHeight + 20.dp
            }
            ExecConsoleWindow(
                state = registry.execConsole,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = consoleLift),
                onRequestPermission = onRequestShizukuPermission,
                onOpenShizuku = onOpenShizuku,
                onOpenNexus = { backStack.push(Screen.Nexus) },
            )
        }
        }
    }
}


