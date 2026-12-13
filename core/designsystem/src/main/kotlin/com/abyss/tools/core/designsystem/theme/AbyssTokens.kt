package com.abyss.tools.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  语义间距 / 尺寸 / 容器 role token 层（N-UI-002，FR-002）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 设计裁决（N-UI-002 §4.3 形状与栅格 / D-01）：
 *  - 只收敛 token，不换主题体系：全部常量与 [Theme] 三档判定正交，
 *    深浅色 / 动态取色 / Mono 三档共用同一组间距与尺寸；
 *  - 业务页禁止再手写间距字面量梯度 —— 页面左右边距 20dp、卡片内边距
 *    16dp、区块间距 24dp（基线 8dp + 隔断 16dp）、组内行距 8~12dp；
 *  - 既有 `dp` 值按 PR-2 ~ PR-5 批次迁移，本文件只增不改。
 */

/**
 * 语义间距阶梯（§4.3）：4 / 8 / 12 / 16 / 20 / 24 / 32 七级。
 *
 * 命名规则与数字阶梯一一对应（XS=4 … XXXL=32），另含三个高频复合位：
 * [Screen]（页面左右边距 20dp）、[Card]（卡片内边距 16dp）、
 * [Section]（区块间距 24dp = 8dp 基线 + 16dp 隔断）。
 */
object AbyssSpacing {
    /** 4dp：图标内距 / 紧凑行距。 */
    val XS: Dp = 4.dp

    /** 8dp：栅格基线（组内行距下限 / 组件内距）。 */
    val S: Dp = 8.dp

    /** 12dp：组内行距上限 / 图标与文字间距。 */
    val M: Dp = 12.dp

    /** 16dp：卡片内边距（§4.3）。 */
    val L: Dp = 16.dp

    /** 20dp：页面左右边距（§4.3）。 */
    val XL: Dp = 20.dp

    /** 24dp：区块间距（基线 8dp + 隔断 16dp，§4.3）。 */
    val XXL: Dp = 24.dp

    /** 32dp：大区块 / 三态占位内距。 */
    val XXXL: Dp = 32.dp

    /** 页面左右边距（§4.3：20dp）—— 业务页 `padding(horizontal = AbyssSpacing.Screen)`。 */
    val Screen: Dp = XL

    /** 卡片内边距（§4.3：16dp）—— [com.abyss.tools.core.designsystem.component.AbyssCard] 默认消费。 */
    val Card: Dp = L

    /** 区块间距（§4.3：24dp）—— LazyColumn 区块间隔 / Column 分区间距。 */
    val Section: Dp = XXL
}

/**
 * 语义尺寸阶梯（§4.3 触控 / ARC-005 底栏 / ARC-012 Mono 底栏）。
 *
 * 合并批次：CyberpunkBottomBarHeight / CyberpunkBottomBarIndicatorHeight
 * 随夜之城 dock 底栏退役删除（HUD 底栏高度由 HudGlass.kt 的 HudBarChrome
 * 自持）。
 */
object AbyssDimens {
    /** 可点元素最小触控目标（§4.3：≥ 48dp × 48dp）。 */
    val MinTouchTarget: Dp = 48.dp

    /** 玻璃底栏高度（ARC-005 / FEAT-033：76dp + 安全区）。 */
    val GlassBottomBarHeight: Dp = 76.dp

    /** Mono 实底底栏高度（ARC-012：64dp + 顶部 2dp 白色指示条）。 */
    val MonoBottomBarHeight: Dp = 64.dp

    /** Mono 底栏顶部指示条高度（ARC-012：2dp）。 */
    val MonoBottomBarIndicatorHeight: Dp = 2.dp

    /**
     * 行卡图标边长（22dp）—— ListRowCard 图标芯片的缺省档尺寸
     * （精修批次：Stompbox / Tuft 档各有主题令牌，本值是 M3 缺省档的
     * 语义化落位，替代散落字面量）。
     */
    val ListRowIconSize: Dp = 22.dp
}

/**
 * 间距 / 尺寸注入通道（N-UI-002 §7.1：`object` 常量 + `CompositionLocal`）。
 *
 * 合并批次：ARC-014 赛博质感 token 层（HUD 扫描线 / 四角 L 角标 / glitch
 * 转场）与 FEAT-046 夜之城 HUD 皮肤 token 层（顶条微码 / 条码 / 雷达 /
 * dock 舱位 / 胶片条 / 红黑渐变底 / 页头分隔线等）随夜之城整档替换路线
 * 退役删除 —— 存续语义已迁入 theme/hud 命名空间（扫描线 →
 * HudBackdropChrome / HudBarChrome；结构线透明度与页头分隔线 → HudChrome；
 * dock 悬浮内缩 → HudChrome.DockFloat*（§14 赛博布局批次再退役，
 * 舰轨接管开启态导航）；换装时长 →
 * HudChrome.AccentSwapDurationMs），退役清单见 FEAT-046 §15 增补。
 */
val LocalAbyssSpacing = staticCompositionLocalOf { AbyssSpacing }
val LocalAbyssDimens = staticCompositionLocalOf { AbyssDimens }

/**
 * 容器 / 内容 role 解析层（N-UI-002 FR-002 / §4.1 颜色）。
 *
 * 只返回 `MaterialTheme.colorScheme.*`（§7.1 约束）—— Mono 档自动中性：
 * `AbyssTheme` 在 mono=true 时已把整张色板换成 [AbyssMonoColors]（全中性
 * role），本层零分支即得零色相投影（§4.1 三档自动投影的机制本身）。
 *
 * 业务页取色一律经本层或 `MaterialTheme.colorScheme`，禁止 `Color(0x…)`
 * 字面量（ui_token_lint T1）；调用侧显式 `color =` 纪律不变（N-UI-001 D-03）。
 */
object AbyssSurfaceRoles {
    /** 页面底（§4.1：background）。 */
    @Composable
    fun screen(): Color = MaterialTheme.colorScheme.background

    /** 卡片底 · 低档（§4.1：surfaceContainerLow）。 */
    @Composable
    fun cardLow(): Color = MaterialTheme.colorScheme.surfaceContainerLow

    /** 卡片底 · 中档（§4.1：surfaceContainer）。 */
    @Composable
    fun cardMedium(): Color = MaterialTheme.colorScheme.surfaceContainer

    /** 卡片底 · 高档（§4.1：surfaceContainerHigh）。 */
    @Composable
    fun cardHigh(): Color = MaterialTheme.colorScheme.surfaceContainerHigh

    /** 卡片底 · 最高档（§4.1：surfaceContainerHighest）。 */
    @Composable
    fun cardHighest(): Color = MaterialTheme.colorScheme.surfaceContainerHighest

    /** 主文字（§4.1：onSurface —— 信息承载一律显式取此值）。 */
    @Composable
    fun textPrimary(): Color = MaterialTheme.colorScheme.onSurface

    /** 次文字（§4.1：onSurfaceVariant）。 */
    @Composable
    fun textSecondary(): Color = MaterialTheme.colorScheme.onSurfaceVariant
}
