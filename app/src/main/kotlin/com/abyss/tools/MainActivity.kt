package com.abyss.tools

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.system.OsConstants
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.GlassProbe
import com.abyss.tools.core.common.PagingShellMode
import com.abyss.tools.core.common.RenderSafeMode
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.common.pagingShellMode
import com.abyss.tools.core.wallpaperbridge.WallpaperWindowController
import com.abyss.tools.core.shell.ShizukuMonitor
import com.abyss.tools.core.shell.ShizukuPermissionGuide
import com.abyss.tools.core.shell.ShizukuPermissionOutcome
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.hud.HudSignalCurtainHost
import com.abyss.tools.core.designsystem.theme.hud.HudTheme
import com.abyss.tools.core.designsystem.theme.hud.LocalCyberpunkThemeRequester
import com.abyss.tools.core.designsystem.theme.hud.rememberCyberpunkThemeTransitionController
import com.abyss.tools.feature.onboarding.OnboardingScreen
import com.abyss.tools.privilege.CapabilityGuideIntents
import com.abyss.tools.appearance.AppearancePublishObserver
import com.abyss.tools.appearance.AppearanceSelfCheckAnchor
import com.abyss.tools.ui.AbyssBackStack
import com.abyss.tools.ui.AbyssRoot
import com.abyss.tools.ui.Screen
import com.abyss.tools.ui.paging.PagingShellController
import com.abyss.tools.ui.paging.PagingShellFlags
import com.abyss.tools.ui.paging.PagingShellHost
import com.abyss.tools.ui.rememberPrivilegeSnapshot
import com.abyss.tools.ui.rememberShizukuStatus
import com.abyss.tools.privilege.BuiltinPrivilegeGranter
import com.abyss.tools.core.shell.ShizukuStatus
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

// D7（N-UI-004 P1）：父类 ComponentActivity → FragmentActivity —— 后者是前者
// 的子类，setContent / enableEdgeToEdge / OnBackPressedDispatcher 语义全部保留；
// FragmentStateAdapter 需要 FragmentActivity 宿主。仅改此一行，不新增
// Activity、不动 Manifest / activity-alias / 深链路径（AC-003）。
class MainActivity : FragmentActivity() {

    /**
     * 进程门闩（CORE-006 v2 语义）：温重建（旋转 / 进程内 Activity 重建）
     * 不重复计数 —— onColdStart / markStable 全进程只走一次。
     */
    private companion object {
        @Volatile
        var coldStartHandled = false

        /** N-UI-005：崩溃类致命信号（SIGKILL 系统杀不在此列 —— 非崩溃）。 */
        val FATAL_SIGNALS = intArrayOf(
            OsConstants.SIGILL,
            OsConstants.SIGABRT,
            OsConstants.SIGBUS,
            OsConstants.SIGFPE,
            OsConstants.SIGSEGV,
        )
    }

    /** 本次会话断路器判定（冷启动一次成型，温重建沿用；Compose 侧只读）。 */
    private lateinit var safemodeDecision: RenderSafeMode.Decision

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // CORE-006 v2（v0.11.81 恢复接线）：跨会话闪退循环断路器 —— 从
        // 「进程死亡 → 快速重启」的外部行为特征识别闪退循环（Java / 原生
        // 崩溃全适用，不依赖崩溃类型），engaged 后本会话强制降级渲染档，
        // 保主壳可用、诊断可读（历史 #1 RenderThread 栈溢出剧本的最后一道
        // 防线）。v0.9.6 曾以「单会话 runCatching 降级」为由切断接线 —— 但
        // 单会话降级拦不住跨会话循环：任何渲染链在真机崩溃（OEM 差异 /
        // OOM / AGSL）时用户将陷入无限闪退、连诊断页都进不去。
        if (!coldStartHandled) {
            coldStartHandled = true
            // N-UI-005 取证：玻璃管线探针挂载（早于任何玻璃组合）。崩溃后
            // 下一会话据此读「上一会话最后到达的阶段」—— 停止在
            // blur-applied 还是 lens-applied 决定 NO_LENS 中间档该砍哪层。
            GlassProbe.install(File(filesDir, GlassProbe.FILE_NAME))
            GlassProbe.mark(GlassProbe.STAGE_SESSION_START)
            val stateFile = File(filesDir, RenderSafeMode.FILE_NAME)
            // v3（N-UI-005）：exit-info 感知 —— API 30+ 查询上一进程真实
            // 死因，崩溃类才计数；滑卡 / LRU 回收 / 系统杀不再误触 FROSTED
            //（国产 ROM 误伤链根治，详见 RenderSafeMode v3 语义表）。
            safemodeDecision = RenderSafeMode.onColdStart(
                stateFile,
                previousExitAbnormal = previousExitAbnormal(),
            )
            // 会话存活达标 → 清快速计数与 engaged（慢性 crashStreak 保留，
            // 由 RenderSafeMode 语义控制 —— 一次干净退出才归零）。
            Handler(Looper.getMainLooper()).postDelayed(
                { RenderSafeMode.markStable(stateFile) },
                RenderSafeMode.STABLE_AFTER_MS,
            )
            // FR-003：进入安全模式必须给人话提示（降级可见、可自愈、可解除）。
            if (safemodeDecision.engage) {
                // 最严重的降级档必须留痕（此前只弹 Toast 不写诊断日志 ——
                // 用户导出日志时 FROSTED 降级无任何记录）。
                DiagnosticsLog.error(
                    DiagnosticsLog.Kind.CRASH,
                    "render-safemode",
                    "检测到连续异常退出，本会话进入 FROSTED 全降级" +
                        "（连崩 ${safemodeDecision.crashStreak}/${RenderSafeMode.TRIGGER_CRASH_STREAK}，" +
                        "阈值见 CORE-006 v3 exit-info 感知计数；设置 → 诊断可重置）",
                )
                Toast.makeText(
                    this@MainActivity,
                    "检测到连续异常退出，已临时降级渲染效果保主壳可用；" +
                        "正常使用一段时间或到 设置 → 诊断 重置即可恢复",
                    Toast.LENGTH_LONG,
                ).show()
            }
            if (safemodeDecision.glassMode == RenderSafeMode.GlassMode.NO_LENS) {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.CRASH,
                    "render-safemode",
                    "检测到近期异常终止，本会话已停 AGSL lens 档（NO_LENS 中间档止血；" +
                        "连崩 ${safemodeDecision.crashStreak}/${RenderSafeMode.TRIGGER_CRASH_STREAK}，" +
                        "一次干净退出自愈，阈值见 CORE-006 v3 exit-info 感知计数）",
                )
            }
        } else {
            // 温重建：只读判定，不计数（档位与冷启动一致 —— 状态文件可能已被
            // markStable 清零 engaged，currentDecision 按实时状态报告）。
            safemodeDecision = RenderSafeMode.currentDecision(
                File(filesDir, RenderSafeMode.FILE_NAME),
            )
        }

        // N-PRV-001 FR-001：防截屏开关 —— 首帧即生效（设置仓储在
        // Application.onCreate 已就绪，ServiceRegistry.ready 先于 Activity）。
        if (ServiceRegistry.ready && ServiceRegistry.settings.secureScreen) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        // N-WP-008 补丁二轮（用户反馈「冷启瞬间背景变白」）：桥开着时窗口
        // 预热进透传形态 —— Theme.Abyss 的 windowBackground 是浅色近白冷启
        // 底色（v0.9.6 改浅），透传用户冷启会先见一帧近白、待 Compose 侧
        // WallpaperWindowController 翻透明才露出壁纸（§5.1.1 冷启门禁
        // 「无白/黑闪」的透传态漏洞）。此处只做预热不做裁决：按
        // bridgeEnabled 单开关提前挂 FLAG_SHOW_WALLPAPER + 透明底（幂等去重
        // 见 WallpaperWindowController），探针 / 让位 / Mono 终裁仍由
        // AbyssRoot 的 SideEffect 收口 —— 探针失败会翻回既有底色，语义
        // 不变（回滚零变化）。
        if (ServiceRegistry.ready && ServiceRegistry.settings.bridgeEnabled) {
            WallpaperWindowController.apply(
                window = window,
                active = true,
                fallbackColor = ContextCompat.getColor(this, R.color.abyss_background),
            )
        }

        setContent {
            // N-UI-005 取证：首帧已绘制里程碑（仅进程内首次）—— 与
            // lens-applied / blur-applied 配合区分「效果链挂载期死」与
            // 「会话中期崩溃」。
            LaunchedEffect(Unit) {
                withFrameNanos { }
                GlassProbe.markOnce(GlassProbe.STAGE_FIRST_FRAME)
            }
            // v0.8.0：动态取色（Material You）—— 读取设置仓储的 Compose 状态，
            // 开关切换即时重换整套色板；老系统 / 关闭档回落深渊默认色板。
            val registry = ServiceRegistry

            // FR-001 后半：开关变更即时生效（隐私守卫页 / 设置页切换 →
            // 窗口 flag 同步重算；幂等 add/clear，重组频次无关紧要）。
            val secureScreen = registry.settings.secureScreen
            SideEffect {
                if (secureScreen) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            // ── N-UI-009 §5.2 · 导航状态上提（P0 根因修复）──────────────────
            // 返回栈与页面状态 holder 原先在 AbyssRoot 内部、HudTheme 的
            // content() 之下：主题开关时 content 在两个组合分支间迁移，
            // composition identity 变化 → rememberSaveable 直接丢弃旧状态
            //（返回栈重置回 Dashboard、列表滚动位置丢失）。现上提到
            // setContent 顶层（AbyssTheme / HudTheme 之外）：主题开关不
            // 触碰导航栈与页面状态（FR-001/FR-002）；key 只用于区分未来
            // 迁移，不新增 pref 键。
            val backStack = rememberSaveable(
                key = "abyss-navigation-v1",
                saver = listSaver<AbyssBackStack, String>(
                    save = { it.serialize() },
                    restore = { tokens -> AbyssBackStack.restore(tokens) },
                ),
            ) { AbyssBackStack(listOf(Screen.Dashboard)) }
            val stateHolder = rememberSaveableStateHolder()

            // ── N-UI-009 §5.3 · 主题切换控制器（请求 → 覆盖 → 提交 → 揭示）──
            // 设置写入只发生在幕布不透明后（SWAPPING）；快速重复点击被
            // 忽略；超时 fail-open（绝不把动效异常放大为导航异常，D-10）。
            val themeRequester = rememberCyberpunkThemeTransitionController(
                scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) },
                currentValue = { registry.settings.cyberpunkTheme },
                commit = { registry.settings.cyberpunkTheme = it },
            )
            val themeTransitioning = themeRequester.isTransitioning.value

            // N-APR-001：外观域任一设置变化 → 重算并发布跨进程快照
            //（已打开插件页 ContentObserver 实时刷新的唯一触发源）。
            AppearancePublishObserver(
                publisher = registry.appearancePublisher,
                settings = registry.settings,
            )

            Box(modifier = Modifier.fillMaxSize()) {
            // N-UI-009 §8.1：幕布期间底层语义隔离（TalkBack 不可达；幕布
            // 自身 clearAndSetSemantics，真实状态由设置页 Switch 朗读）。
            Box(
                modifier = if (themeTransitioning) {
                    Modifier.clearAndSetSemantics { }
                } else {
                    Modifier
                },
            ) {
            CompositionLocalProvider(LocalCyberpunkThemeRequester provides themeRequester) {
            // ARC-012 D-8：mono 单色主题档 —— 读设置仓储的 Compose 状态，
            // 开关切换即时重换整套中性色板；关闭时 M3E 玻璃主题零回归。
            // ARC-014 D-3：cyberpunk 赛博主题档同构接线 —— 霓虹三色 role
            // 映射 + 实底底栏；与 mono 经仓储写入侧互斥（后开者胜）。
            // N-UI-008：深渊 HUD 旁路 wrapper —— M5.1 起放在 AbyssTheme
            // 内侧，读取 mono / cyber 档位；HUD 作用域内派生红黑色板，让
            // 一级 / 二级 / 三级页面的全部 M3 组件自动适配（关闭态仍为 null，
            // 默认路径与基线逐字节一致）。
            // N-UI-009 §5.1：HudTheme 稳定壳 + snapScheme —— 主题转场期间
            // 跳过 420ms 线族渐变直接落位（幕布揭示前颜色已就位）。
            AbyssTheme(
                dynamicColor = registry.settings.dynamicColor,
                mono = registry.settings.monoTheme,
                // 合并批次（赛博朋克2077 = 深渊HUD主线）：theme_cyberpunk 键
                // 即合并后唯一主题开关（与 mono 经 ThemeFlags 后开者胜互斥）。
                cyberpunk = registry.settings.cyberpunkTheme,
                // 合并批次：强调色同源接线（随机界面随机触发 / 设置页展示态
                // 同一数据链；详见 CyberpunkAccentRandomizer）。
                cyberpunkAccent = registry.settings.cyberpunkAccent,
                // ARC-015 D-5：演出海报（Stompbox Gig）档同构接线 —— 与
                // mono / cyberpunk 经 ThemeFlags 三档互斥（后开者胜）；
                // 设置页开关切换即时重换整档色板 / 字阶 / 形状。
                stompbox = registry.settings.stompboxTheme,
                // ARC-016 D-5：毛线计数（Tuft Tally）档同构接线 —— 四档经
                // ThemeFlags 互斥（后开者胜）；设置页开关切换即时重换整档
                // 色板 / 字阶 / 形状 / 组件贴纸观感。
                tuft = registry.settings.tuftTheme,
                // ARC-017 D-5：花环月桂（Posy Laurel）档同构接线 —— 五档经
                // ThemeFlags 互斥（后开者胜）；设置页开关切换即时重换整档
                // 色板 / 字阶 / 形状 / 组件贺卡观感。
                posy = registry.settings.posyTheme,
                // ARC-018 D-5：余烬缎带（Ember Ribbon）档同构接线 —— 六档经
                // ThemeFlags 互斥（后开者胜）；设置页开关切换即时重换整档
                // 色板 / 字阶 / 形状 / 组件缎带观感。
                ember = registry.settings.emberTheme,
                // ARC-019 D-5：象牙潮汐（Ivory Tide）档同构接线 —— 七档经
                // ThemeFlags 互斥（后开者胜）；设置页开关切换即时重换整档
                // 色板 / 字阶 / 形状 / 组件潮汐观感。
                ivory = registry.settings.ivoryTheme,
                // ARC-020 D-5：潮灯（Tide Lamp）档同构接线 —— 八档经
                // ThemeFlags 互斥（后开者胜）；设置页开关切换即时重换整档
                // 色板 / 字阶 / 形状 / 组件潮灯观感。
                tideLamp = registry.settings.tideLampTheme,
                // ARC-021 D-5：糖果转盘（Candy Wheel）档同构接线 —— 九档经
                // ThemeFlags 互斥（后开者胜）；机身子档单通道下发。
                candyWheel = registry.settings.candyWheelTheme,
                candyWheelBody = registry.settings.candyWheelBody,
            ) {
                HudTheme(
                    enabled = registry.settings.cyberpunkTheme,
                    motion = registry.hudTheme.effectiveMotion,
                    snapScheme = themeRequester.snapScheme.value,
                ) {
                // N-APR-001 / FR-002：装配点色板与快照工厂同源比对（漂移仅落日志）。
                AppearanceSelfCheckAnchor()
                val shizukuStatus by rememberShizukuStatus(ShizukuMonitor)
                // ARC-011（v0.10.2）：权限能力快照 —— 仪表盘档位徽章 / 功能页门禁 /
                // 引导页档位中心 / 伪装模式卡共用的单一事实源。
                val privilegeSnapshot by rememberPrivilegeSnapshot(registry.privilegeRepository)

                val openShizuku: () -> Unit = {
                    runCatching {
                        startActivity(ShizukuMonitor.shizukuEntryIntent(this@MainActivity))
                    }
                }
                // NB-SH-001：授权结果必须可见 + 可自愈。旧实现仅一行
                // `{ ShizukuMonitor.requestPermission() }`，任何失败都被吞成一次
                // 无响应的点击 —— 仪表盘能力片 / 门禁页 / 引导页全部共用这里。
                val requestShizukuPermission: () -> Unit = {
                    val outcome = ShizukuMonitor.requestPermission()
                    val reason = ShizukuMonitor.lastFailure
                    Toast.makeText(
                        this@MainActivity,
                        ShizukuPermissionGuide.message(outcome) +
                            (reason?.let { "\n$it" } ?: ""),
                        Toast.LENGTH_LONG,
                    ).show()
                    if (!ShizukuPermissionGuide.isDelivered(outcome)) {
                        DiagnosticsLog.warn(
                            DiagnosticsLog.Kind.SHIZUKU,
                            "shizuku-permission",
                            "${outcome.name} ${reason ?: ""}",
                        )
                    }
                    // 不会再弹窗的场景直接把用户送到能修的地方，而不是干等。
                    if (ShizukuPermissionGuide.openManager(outcome) ||
                        ShizukuPermissionGuide.openDownloadPage(outcome)
                    ) {
                        openShizuku()
                    }
                    if (outcome == ShizukuPermissionOutcome.ALREADY_GRANTED) {
                        ShizukuMonitor.refresh()
                    }
                }
                // 「去授权」统一落点：能力 → 系统设置页 / 授权请求（FEAT-038 FR-007）
                val capabilityScope = rememberCoroutineScope()
                val openCapability: (Capability) -> Unit = { capability ->
                    fun openSettings() = CapabilityGuideIntents.open(
                        context = this@MainActivity,
                        capability = capability,
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = requestShizukuPermission,
                        onOpenShizuku = openShizuku,
                    )
                    // shell 通道就绪 = Shizuku 已授权或归墟常驻服务可执行（统一权限快照是同一份事实）
                    val shellReady = registry.privilegeRepository.current.has(Capability.SHIZUKU_SHELL)
                    if (shellReady && BuiltinPrivilegeGranter.isGrantable(capability)) {
                        // 有 shell 通道：能经 shell 授予的权限就地授予并读回，省得去系统设置里找开关；
                        // 不成就照旧送到系统设置页（没有授予成功的原因见执行输出小窗）
                        capabilityScope.launch {
                            val granted = withContext(Dispatchers.Default) {
                                BuiltinPrivilegeGranter.grant(
                                    gateway = registry.nexusShellGateway,
                                    capability = capability,
                                    pkg = packageName,
                                )
                            }
                            registry.privilegeRepository.refresh()
                            if (!granted) openSettings()
                        }
                    } else if (capability == Capability.SHIZUKU_SHELL) {
                        // 内置特权为主：缺少 shell 级通道时先到归墟控制台（Root / 无线调试 / 电脑 ADB），
                        // Shizuku 作为外部提供方在控制台里继续可用
                        registry.pendingScreen.value = ServiceRegistry.PENDING_SCREEN_NEXUS
                    } else {
                        openSettings()
                    }
                }

                // 首启新手引导（权限一站式申请）：完成前不进主界面；
                // 设置页「重新运行新手引导」可随时重开。
                var onboardingDone by remember { mutableStateOf(registry.settings.onboardingCompleted) }

                if (!onboardingDone) {
                    OnboardingScreen(
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = requestShizukuPermission,
                        onOpenShizukuApp = openShizuku,
                        privilegeSnapshot = privilegeSnapshot,
                        onOpenCapability = openCapability,
                        onDone = {
                            registry.settings.onboardingCompleted = true
                            onboardingDone = true
                        },
                    )
                } else {
                    // N-UI-004 P2 · 双壳派发（P1 骨架消费接线）：pagingShellMode
                    // 纯函数内核裁决（FR-002/§6.4/§6.5）。flag 默认 false ——
                    // 编译期常量分支消除，旧壳逐字保留（FR-001）。派发层
                    // detailDepth 恒 1：详情页深度由过渡壳内部 §6.4 矩阵裁决
                    //（留壳 + 横滑禁用 + 底栏常显，O-7），MainActivity 不感知。
                    val compactWidth = LocalConfiguration.current.screenWidthDp < 600
                    when (
                        pagingShellMode(
                            flagEnabled = PagingShellFlags.PAGING_BRIDGE_V1,
                            compactWidth = compactWidth,
                            detailDepth = 1,
                        )
                    ) {
                        PagingShellMode.VIEW_PAGING -> PagingShellHost(
                            activity = this@MainActivity,
                            savedState = savedInstanceState,
                            shizukuStatus = shizukuStatus,
                            onRequestShizukuPermission = requestShizukuPermission,
                            onOpenShizuku = openShizuku,
                            onReopenOnboarding = { onboardingDone = false },
                            privilegeSnapshot = privilegeSnapshot,
                            onOpenCapability = openCapability,
                            glassEnabled = safemodeDecision.glassMode != RenderSafeMode.GlassMode.FROSTED,
                            lensEnabled = safemodeDecision.glassMode == RenderSafeMode.GlassMode.FULL,
                        )

                        PagingShellMode.COMPOSE_LEGACY -> AbyssRoot(
                            // N-UI-009 §5.2：导航状态由 MainActivity 上提注入
                            //（主题开关不再重建返回栈 / 滚动位置，FR-001/FR-002）。
                            backStack = backStack,
                            stateHolder = stateHolder,
                            shizukuStatus = shizukuStatus,
                            onRequestShizukuPermission = requestShizukuPermission,
                            onOpenShizuku = openShizuku,
                            onReopenOnboarding = { onboardingDone = false },
                            privilegeSnapshot = privilegeSnapshot,
                            onOpenCapability = openCapability,
                            // CORE-006 v2（v0.11.81 恢复接线）：断路器档位映射 ——
                            // FROSTED = 全玻璃下线（glassEnabled=false 即采样源
                            // backdrop=null，AbyssRoot 既有语义）；NO_LENS = 只停
                            // AGSL lens（GPU 驱动最脆弱面，代价最小中间档）；
                            // FULL = 全效果。单会话内的 runCatching 单项降级
                            //（blur/lens/renderEffect 各自守卫）保持不变，跨会话
                            // 断路器只做分级止血。
                            glassEnabled = safemodeDecision.glassMode != RenderSafeMode.GlassMode.FROSTED,
                            lensEnabled = safemodeDecision.glassMode == RenderSafeMode.GlassMode.FULL,
                        )
                    }
                }
                }
            }
            }
            }
            // N-UI-009 §5.4：转场期间返回全拦截（FR-006；幕布揭示完成前不响应，
            // 不 pop 返回栈）。
            BackHandler(enabled = themeTransitioning) { }
            // N-UI-009 §5.5：顶层信号幕布（setContent 顶层 Box 内 fillMaxSize +
            // zIndex，不进 AbyssRoot 内容层 —— 避免被 HUD 背景 / 底栏遮挡；
            // edge-to-edge 下延伸到系统栏下方）。
            HudSignalCurtainHost(
                controller = themeRequester,
                motion = registry.hudTheme.effectiveMotion,
            )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // N-UI-004 §6.2：过渡壳状态保存（paging:* 前缀：tabIndex + 四子栈
        // token + 横滑总闸）。flag 关闭时壳永不挂载（active 恒 null），
        // 零写入、旧壳行为逐字不变（FR-001 / ADR-018 §7 一级回滚）。
        PagingShellController.active?.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        // ARC-011 FR-008：从系统设置返回（安装未知应用 / 悬浮窗 / Dhizuku 授权 /
        // 无障碍 / 设备管理员）后重读真值 —— 这几项没有通用广播可用。
        if (ServiceRegistry.ready) ServiceRegistry.privilegeRepository.refresh()
    }

    override fun onDestroy() {
        super.onDestroy()
        // CORE-006 v2：干净退出标记 —— 用户主动离开（isFinishing 销毁）才补写；
        // 崩溃 / 被杀走不到这里，下次冷启动按异常终止计数（连崩阈值 3）。
        if (isFinishing) {
            RenderSafeMode.markCleanExit(File(filesDir, RenderSafeMode.FILE_NAME))
        }
    }

    /**
     * N-UI-005 · 上一进程死因三态查询（RenderSafeMode v3 接线）。
     *
     * API 30+ 经 [ApplicationExitInfo] 拿到系统记录的上一进程真实死因：
     *  - 崩溃类（REASON_CRASH / CRASH_NATIVE / ANR / SIGSEGV 等致命信号）
     *    → `true`（连崩 +1，真防护）；
     *  - 非崩溃类（REASON_USER_REQUESTED 滑卡清理 / REASON_LOW_MEMORY LRU
     *    回收 / SIGKILL 系统杀 / REASON_EXIT_SELF / REASON_OTHER）→ `false`
     *    （连崩归零 + 释放粘滞 engaged —— v2 已知误伤在国产 ROM 上成为
     *    常态：滑卡三次 = FROSTED 三连降级，用户看到「进 App 弹提示 +
     *    液态玻璃变哑光 + 调校页全冻结」）；
     *  - 查不到（API < 30 / 无记录 / 查询异常）→ `null`（维持 v2
     *    lastCleanExit 启发式，保守方向不变）。
     *
     * 查询自身 runCatching 兜底（fail-open：查不到 ≠ 崩溃，交给断路器
     * 既有启发式），绝不成为新的崩溃源。
     */
    private fun previousExitAbnormal(): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val am = getSystemService(ActivityManager::class.java) ?: return null
            val last = am.getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull()
                ?: return null
            // 致命信号集合：崩溃类 SIGILL / SIGABRT / SIGBUS / SIGFPE /
            // SIGSEGV；SIGKILL 是系统杀 / LMK，归非崩溃。
            when (last.reason) {
                ApplicationExitInfo.REASON_CRASH,
                ApplicationExitInfo.REASON_CRASH_NATIVE,
                ApplicationExitInfo.REASON_ANR,
                -> true
                ApplicationExitInfo.REASON_SIGNALED ->
                    last.status in FATAL_SIGNALS
                else -> false
            }
        }.getOrNull()
    }
}
