package com.abyss.tools.ui.paging

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.designsystem.glass.AbyssBottomBarHeight
import com.abyss.tools.core.shell.EffectStateStore
import com.abyss.tools.core.shell.ShizukuMonitor
import com.abyss.tools.core.shell.ShizukuPermissionGuide
import com.abyss.tools.core.shell.ShizukuPermissionOutcome
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.privilege.CapabilityGuideIntents
import com.abyss.tools.feature.onboarding.OnboardingScreen
import com.abyss.tools.ui.AbyssScreenContent
import com.abyss.tools.ui.ScreenHost
import com.abyss.tools.ui.rememberPrivilegeSnapshot
import com.abyss.tools.ui.rememberShizukuStatus
import com.abyss.tools.ui.stateKey

/**
 * N-UI-004 P2 · 过渡壳 tab 内容：会话引导门 + 四 tab 子栈渲染 + 共享路由
 * [AbyssScreenContent]（既有 feature Composable 零改动，§5.4）。
 *
 * - 子栈 key 命名空间：`"tab:{i}:${screen.stateKey()}"`（§5.3 —— 禁止跨
 *   tab 同键并存；每个 tab 独立 `SaveableStateHolder`，与旧壳单栈
 *   `screen.stateKey()` 互不串扰）；
 * - 会话引导门：未完成（或设置页「重跑引导」）时本 tab composition 呈
 *   OnboardingScreen —— 与旧壳同一入口页与同一完成语义（FR-001，
 *   `settings.onboardingCompleted` 持久化 + 会话门翻转）；
 * - 深度观察（FR-006 / AC-027）由安装器侧 snapshotFlow 承担
 *   （currentTab / 子栈 size 都是 Compose 状态），本层零手动桥接；
 * - P2 边界：无 AnimatedContent 转场（§7.5 禁双转场 —— 子栈切页直切，
 *   Flat Paging 动效归 VP2 transformPage 与 P3 批次）；无背景平面 /
 *   玻璃降级（P4 BackdropBridge 批次）。
 */
@Composable
fun PagerTabContent(tabIndex: Int) {
    val session = PagingShellRegistry.session
        ?: return // fail-closed：无会话不渲染（安装器生命周期保证正常路径非空）
    val registry = ServiceRegistry

    // ── 会话引导门（FR-001：引导未完成不进过渡壳内容）──────────────────
    if (!session.onboardingDone) {
        val shizukuStatus by rememberShizukuStatus(ShizukuMonitor)
        val privilegeSnapshot by rememberPrivilegeSnapshot(registry.privilegeRepository)
        val appContext = LocalContext.current
        val actions = rememberPagerShellActions(appContext) { shizukuStatus }
        OnboardingScreen(
            shizukuStatus = shizukuStatus,
            onRequestShizukuPermission = actions.requestShizukuPermission,
            onOpenShizukuApp = actions.openShizuku,
            privilegeSnapshot = privilegeSnapshot,
            onOpenCapability = actions.openCapability,
            onDone = {
                registry.settings.onboardingCompleted = true
                session.onboardingDone = true
            },
        )
        return
    }

    // ── tab 子栈渲染（共享 ScreenHost + 每子栈独立 holder）─────────────
    val stack = session.stacks[tabIndex]
    val holder = rememberSaveableStateHolder()
    val shizukuStatus by rememberShizukuStatus(ShizukuMonitor)
    val privilegeSnapshot by rememberPrivilegeSnapshot(registry.privilegeRepository)
    val appContext = LocalContext.current
    val actions = rememberPagerShellActions(appContext) { shizukuStatus }

    // U3（M3E 改版 §6.1）：四态计数映射（与旧壳同一登记簿，共享路由消费）。
    val effectEntries by EffectStateStore.entries.collectAsState()

    val installedPluginIds = remember(session.pluginStateVersion.value) {
        registry.pluginInstaller.installed().map { it.id }.toSet()
    }

    val host = ScreenHost(
        shizukuStatus = shizukuStatus,
        privilegeSnapshot = privilegeSnapshot,
        effectEntries = effectEntries,
        pluginStateVersion = session.pluginStateVersion.value,
        bumpPluginState = { session.pluginStateVersion.value += 1 },
        installedPluginIds = installedPluginIds,
        wallpaperController = session.wallpaperController,
        // P2：过渡壳无背景平面（P4 BackdropBridge 批次接入全局采样源）
        dynamicBackgroundActive = false,
        bottomClearance = AbyssBottomBarHeight + 24.dp,
        onRequestShizukuPermission = actions.requestShizukuPermission,
        onOpenShizuku = actions.openShizuku,
        onOpenCapability = actions.openCapability,
        onReopenOnboarding = { session.onboardingDone = false },
    )

    // N-WP-003 裁决：页面根不自涂不透明底色由内容自持；此 Box 只提供
    // 主题背景色兜底（P2 无背景平面 —— 旧壳语义「无背景平面时原样」）。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        holder.SaveableStateProvider(key = "tab:$tabIndex:${stack.current.stateKey()}") {
            AbyssScreenContent(screen = stack.current, backStack = stack, host = host)
        }
    }
}

/** 过渡壳 shell 动作三件套（见 rememberPagerShellActions）。 */
private class PagerShellActions(
    val requestShizukuPermission: () -> Unit,
    val openShizuku: () -> Unit,
    val openCapability: (Capability) -> Unit,
)

/**
 * 与 MainActivity 旧壳 inline 实现**逐字等价**的动作三件套（NB-SH-001：
 * 授权结果可见 + 可自愈 —— Toast 人话 / DiagnosticsLog / 引导路由），
 * 以工厂收敛供过渡壳复用；旧壳 inline 保持不动（D2：flag 关路径零改动）。
 *
 * [shizukuStatus] 传值函数（组合期捕获 State 委托，调用期读当前值 ——
 * 与旧壳 lambda 捕获语义一致）；remember 键 = appContext（State 实例
 * 恒定，闭包内读值恒新）。
 */
@Composable
private fun rememberPagerShellActions(
    appContext: Context,
    shizukuStatus: () -> ShizukuStatus,
): PagerShellActions = remember(appContext) {
    val openShizuku: () -> Unit = {
        runCatching {
            appContext.startActivity(ShizukuMonitor.shizukuEntryIntent(appContext))
        }
    }
    val requestShizukuPermission: () -> Unit = {
        val outcome = ShizukuMonitor.requestPermission()
        val reason = ShizukuMonitor.lastFailure
        Toast.makeText(
            appContext,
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
    val openCapability: (Capability) -> Unit = { capability ->
        CapabilityGuideIntents.open(
            context = appContext,
            capability = capability,
            shizukuStatus = shizukuStatus(),
            onRequestShizukuPermission = requestShizukuPermission,
            onOpenShizuku = openShizuku,
        )
    }
    PagerShellActions(requestShizukuPermission, openShizuku, openCapability)
}
