package com.abyss.tools.ui.paging

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.ui.AbyssBackStack
import com.abyss.tools.ui.Screen
import com.abyss.tools.feature.wallpaper.InAppWallpaperController

/**
 * N-UI-004 §5.3 / §6.2 · 分页过渡壳会话状态：四个 tab 子栈 + 全局 tab 索引 +
 * 共享的插件版本号 / 壁纸控制器（旧壳里这两者由 AbyssRoot 单点持有 —— 过渡壳
 * 归本会话持有，多 composition 共享同一实例）。
 *
 * - 子栈复用既有 `AbyssBackStack.serialize()/restore()` token 语义（零改动）；
 * - `currentTab` 用 Compose 状态承载：View 侧（BNV/VP2 回调）写、Compose 侧
 * （snapshotFlow 深度观察）读，双向经同一实例；
 * - 状态保存双层归属单一（§5.3 / AC-028）：**栈只存 Activity Bundle**
 *   （key 前缀 `paging:`），页面内 rememberSaveable 表单态只归各 Fragment
 *   的 SavedStateRegistry，两处不同时序列化同一份栈数据。
 */
class PagingShellSession(
    val stacks: List<AbyssBackStack>,
    val wallpaperController: InAppWallpaperController,
    initialTab: Int,
    initialOnboardingDone: Boolean,
) {
    init {
        require(stacks.size == 4) { "过渡壳四 tab 子栈固定：实际 ${stacks.size}" }
    }

    /** 全局 tab 索引（0..3；Compose 状态 —— snapshotFlow 深度观察消费）。 */
    var currentTab by mutableStateOf(initialTab.coerceIn(0, 3))

    /** 会话内引导门（FR-001：引导未完成不进过渡壳内容；重跑引导回落本门）。 */
    var onboardingDone by mutableStateOf(initialOnboardingDone)

    /** 插件本机状态版本号（安装 / 卸载 / 补丁后自增，四 tab 共享）。 */
    val pluginStateVersion = mutableStateOf(0)

    /** 当前 tab 子栈（越界 fail-closed 回 tab 0 —— AC-024 不猜测）。 */
    val currentStack: AbyssBackStack get() = stacks[coerceIndex(currentTab)]

    /** 当前 tab 是否处于顶层（栈深 1；> 1 时 VP2 横滑闸关闭，FR-006 / AC-027）。 */
    val currentAtTopLevel: Boolean get() = currentStack.showBottomBar

    fun coerceIndex(index: Int): Int = if (index in 0..3) index else 0

    // ── 状态保存 / 恢复（§6.2 key 契约，与既有 token 命名空间不冲突）──────

    fun saveState(outState: Bundle) {
        outState.putInt(KEY_TAB, currentTab)
        stacks.forEachIndexed { i, stack ->
            outState.putStringArrayList("${KEY_STACKS_PREFIX}$i", ArrayList(stack.serialize()))
        }
        // 横滑总闸快照：进程重建后由深度观察恢复，此处只存会话级开关基线。
        outState.putBoolean(KEY_INPUT, inputSnapshot)
    }

    /** View 侧横滑总闸快照（P2：true 基线；深度观察按 §6.4 矩阵实时覆写）。 */
    var inputSnapshot: Boolean = true

    companion object {
        private const val KEY_TAB = "paging:tab"
        private const val KEY_STACKS_PREFIX = "paging:stacks:"
        private const val KEY_INPUT = "paging:input"

        /**
         * 恢复（fail-closed，AC-024）：未知 token 整条丢弃（AbyssBackStack.restore
         * 既有语义）；tabIndex 缺失 / 越界 → 0；栈缺失 → 该 tab 根页重建。
         */
        fun restore(
            savedInstanceState: Bundle?,
            wallpaperController: InAppWallpaperController,
        ): PagingShellSession {
            val savedTab = savedInstanceState?.getInt(KEY_TAB, 0) ?: 0
            val tab = if (savedTab in 0..3) savedTab else 0
            val stacks = PagerTabs.all.mapIndexed { i, tabSpec ->
                val tokens = savedInstanceState?.getStringArrayList("${KEY_STACKS_PREFIX}$i")
                if (tokens != null) AbyssBackStack.restore(tokens) else AbyssBackStack(listOf(tabSpec.rootScreen))
            }
            return PagingShellSession(
                stacks = stacks,
                wallpaperController = wallpaperController,
                initialTab = tab,
                initialOnboardingDone = ServiceRegistry.settings.onboardingCompleted,
            )
        }
    }
}

/** 深链统一落点（§6.3 / FR-026）：经控制器切 tab + 目标页入栈，禁止直接操作 VP2。 */
fun PagingShellSession.navigateDeepLink(tabIndex: Int, target: Screen) {
    coerceIndex(tabIndex)
    if (tabIndex in 0..3) currentTab = tabIndex
    stacks[coerceIndex(tabIndex)].push(target)
}
