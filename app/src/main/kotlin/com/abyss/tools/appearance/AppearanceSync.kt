package com.abyss.tools.appearance

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.feature.settings.SettingsRepository

/**
 * N-APR-001 · 外观发布观察者与装配点自检锚（app 壳接线，FR-002 / FR-006）。
 *
 *  [AppearancePublishObserver]：组合期一次性读取设置仓储全部外观域偏好
 *  （appearancePulse），任一变化 → SideEffect 重算并发布快照（revision
 *  变化才 notifyChange → 已打开的插件页经 ContentObserver 实时重组）。
 *  读的是全局 Compose 快照态：设置无论在哪个组合里写入，本观察者都会
 *  失效重组 —— 单点接线覆盖全部外观键（替代给几十个 setter 各加回调）。
 *
 *  [AppearanceSelfCheckAnchor]：四装配点（MainActivity / PagingShellRoot /
 *  ComposeTabFragment / MpkgOpenActivity）HudTheme 内侧各挂一个 —— 把
 *  MaterialTheme 实际色板与快照工厂按同一设置重算的结果比对，漂移落
 *  DiagnosticsLog（不抛、不改导航，N-UI-009 状态上提纪律不动）。
 */
@Composable
fun AppearancePublishObserver(publisher: AppearancePublisher, settings: SettingsRepository) {
    val pulse = settings.appearancePulse
    SideEffect {
        // pulse 任一元素变化 → 本 recompose scope 失效 → 此处重发布。
        publisher.refresh()
    }
}

@Composable
fun AppearanceSelfCheckAnchor() {
    if (!ServiceRegistry.ready) return
    val publisher = ServiceRegistry.appearancePublisher
    val scheme = MaterialTheme.colorScheme
    SideEffect {
        publisher.selfCheck(scheme)
    }
}
