package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.runtime.Composable

/**
 * N-UI-008 §16 · 赛博收口二批 · 返回键右舷镜像裁决。
 *
 * 用户指令（2026-12-13，截图反馈 v0.12.53 真机）：「为什么界面的返回键
 * 还在左边，解决这个问题」—— §15 已把开启态导航迁至右舷舰轨，但各二级 /
 * 三级页头的返回键仍在左舷，与右舷导航语汇自相矛盾。
 *
 * 裁决落点：
 *  - **开启态（HUD 作用域）**：详情页头返回键镜像至**行尾右舷**，箭头改指
 *    右舷（`Icons.AutoMirrored.Filled.ArrowForward` —— 返回 = 回到右舷
 *    舰轨；与 RTL 语汇下 AutoMirrored.ArrowBack 自动右指同构）；
 *  - **关闭态**：本函数返回 `false`，各页头左舷原布局**逐字保留**
 *    （AC-1 零漂移 —— 与 §14/§15 舰轨 / 直角 / 字色批次同源纪律）；
 *  - **单点裁决**：全部消费页头（26 处 `*Header` 同构件）经本函数取镜像
 *    态，杜绝各页散落 `LocalHudTheme.current != null` 判定漂移。
 *
 * 工程红线：
 *  - 本函数只回答「返回键在哪一舷」，不承载点击语义（`onBack` 回调由
 *    各页头原样持有，零行为面改动）；
 *  - 无新 pref 键、无新 Local、无路由变更（N-ANIM-003 直切纪律延续：
 *    舷侧切换无过渡动画）。
 */
@Composable
fun hudBackMirrored(): Boolean = LocalHudTheme.current != null
