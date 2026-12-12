package com.abyss.tools.core.designsystem.theme

import androidx.compose.foundation.shape.CutCornerShape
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

    /** 赛博实底底栏高度（ARC-014：64dp + 顶部 2dp 荧光黄指示条，与 Mono 同高）。 */
    val CyberpunkBottomBarHeight: Dp = 64.dp

    /** 赛博底栏顶部指示条高度（ARC-014：2dp）。 */
    val CyberpunkBottomBarIndicatorHeight: Dp = 2.dp
}

/**
 * ARC-014 M2 · 赛博档质感深化 token 层（HUD 装饰 / glitch 换档转场）。
 *
 * 全部常量只供本档消费（[com.abyss.tools.core.designsystem.component.CyberpunkHudOverlay] /
 * [com.abyss.tools.core.designsystem.component.CyberpunkGlitchHost]），与
 * 明暗 / 动态取色 / Mono 三档判定正交，业务页零感知。
 */
object CyberpunkDecor {
    /** HUD 扫描线间距（§6.2：每 4dp 一条 1dp 横线，CRT 静态纹理）。 */
    val ScanlineSpacing: Dp = 4.dp

    /** HUD 扫描线粗细（1dp）。 */
    val ScanlineHeight: Dp = 1.dp

    /** HUD 扫描线透明度（§6.2 红线：≤ 0.06 —— 装饰层禁止承载信息）。 */
    const val ScanlineAlpha: Float = 0.05f

    /** 四角 L 角标臂长（义眼 HUD 瞄准框语义，装饰层）。 */
    val HudBracketArm: Dp = 18.dp

    /** 四角 L 角标描边粗细。 */
    val HudBracketStroke: Dp = 1.5.dp

    /** 四角 L 角标与屏幕边缘内缩（避开状态栏图标与底栏安全区）。 */
    val HudBracketInset: Dp = 12.dp

    /** 四角 L 角标透明度（冷青 13.98:1 on Bg，仅装饰）。 */
    const val HudBracketAlpha: Float = 0.85f

    /** 换档 glitch 转场时长（§6.3：约 250ms 一次性切片位移 + 通道分离）。 */
    const val GlitchDurationMs: Int = 250

    /** glitch 切片最大水平位移振幅（绘制期正弦抖动上限，非布局位移）。 */
    val GlitchSliceMaxShift: Dp = 14.dp

    /** glitch 切片条带基色透明度（乘进度包络，峰值不超此值）。 */
    const val GlitchSliceAlpha: Float = 0.16f

    // ── M3（v0.12.20）· HUD 密度深化 token（ARC-014 D-14，视频条码装饰复刻）──

    /** 顶部条码装饰条厚度（视频口径 ~3dp 等比换算；全宽、装饰层禁承载信息）。 */
    val BarcodeStripHeight: Dp = 3.dp

    /** 条码亮段透明度（primary 消费 —— 强调色子档跟随；装饰可见但不抢信息）。 */
    const val BarcodeBrightAlpha: Float = 0.22f

    /** 条码暗段透明度（Track 装饰层 —— 明暗交替制造「条码」节律）。 */
    const val BarcodeDimAlpha: Float = 0.10f

    /** 右缘刻度线间距（视频右缘竖排刻度线复刻；装饰层）。 */
    val EdgeTickSpacing: Dp = 24.dp

    /** 右缘刻度线长度（横向 6dp 短线）。 */
    val EdgeTickLength: Dp = 6.dp

    /** 右缘刻度线粗细。 */
    val EdgeTickStroke: Dp = 1.dp

    /** 右缘刻度线透明度（primary 消费，子档跟随）。 */
    const val EdgeTickAlpha: Float = 0.18f

    // FEAT-046 M4（v0.12.37 · 无框色块批次）：CardAccentStrokeAlpha /
    // CardAccentStrokeWidth（D-14 赛博档卡面 1dp 强调描边 token）随「取消
    // 所有边框」用户指令退役 —— AbyssCard 卡面改实色块底座（M3 描边消费
    // 点同批删除）；历史裁决见 FEAT-046 §14。

    /** 底栏选中指示条辉光透明度（视频霓虹辉光复刻；同色低透明度纵向渐隐）。 */
    const val IndicatorGlowAlpha: Float = 0.35f
}

/**
 * FEAT-046 · 夜之城 HUD 皮肤装饰 token 层（v0.12.29 M1，§2.5 形状与装饰语言）。
 *
 * 全部常量只供 NCITY_HUD 皮肤消费（[com.abyss.tools.core.designsystem.component.NightCityHudOverlay]
 * 与 HudPanel 族词汇组件），与明暗 / 动态取色 / Mono / 赛博三子档判定正交，
 * 业务页零感知。装饰层红线（FEAT-046 §8）：纯视觉、无语义、不进无障碍树、
 * 禁承载信息 —— 透明度档位全部压在「可见但不抢信息」区间。
 */
object NightCityDecor {
    /** 顶部 HUD 条整体高度（微码 / 条码 / 雷达 / DANGER 一行的容器高）。 */
    val TopStripHeight: Dp = 28.dp

    /** 微码文字高度（labelSmall 口径；`//SYS.NCITY` 装饰行）。 */
    val MicrocodeTextHeight: Dp = 14.dp

    /** 微码行与条码行的纵向间距。 */
    val MicrocodeSpacing: Dp = 3.dp

    /** 条码段宽表一循环的基线段宽（确定性常量，无运行期随机）。 */
    val BarcodeSegmentBase: Dp = 3.dp

    /** 条码段高（装饰层）。 */
    val BarcodeSegmentHeight: Dp = 6.dp

    /** 雷达圆盘直径（顶条右侧，静态）。 */
    val RadarDiscSize: Dp = 18.dp

    /** 雷达盘环描边粗细。 */
    val RadarRingStroke: Dp = 1.dp

    /** 雷达扫描针长度（盘半径内，固定角度 —— M1 全静态，动效随 M2 批次）。 */
    val RadarNeedleLength: Dp = 7.dp

    /** DANGER 三角边长（等边三角装饰）。 */
    val DangerTriangleSize: Dp = 10.dp

    /** HUD 条底缘结构分隔线粗细（1dp LineDim，参考图「顶部红色分隔线」）。 */
    val StripDividerStroke: Dp = 1.dp

    /** 全屏斜切装饰线透明度（LineDim 消费，装饰层 ≤0.10 上限）。 */
    const val SlashAlpha: Float = 0.10f

    /** 斜切装饰线粗细。 */
    val SlashStroke: Dp = 1.dp

    /** HudPanel 编号徽标字高（HUD 编号 `01 / C1` 语汇）。 */
    val PanelIndexTextHeight: Dp = 12.dp

    // FEAT-046 M4（v0.12.37 · 无框色块批次）：PanelStrokeWidth / PanelBracket* /
    // PanelHeavyStroke 描边族 token 随「取消所有边框」用户指令整体退役
    //（历史：FEAT-046 §2.5 统一 1dp 描边 → M3 升 2dp 粗描边 → M4 色块底座）。

    /** HudPanel 切角尺寸（左上 + 右下 8dp 斜切，仿游戏 UI）。 */
    val PanelNotch: Dp = 8.dp

    /** HudHexButton 六边形外接圆半径（边长 28dp 口径的内切控件尺寸）。 */
    val HexRadius: Dp = 28.dp

    // ── v0.12.32（FEAT-046 M2 · 全局骨架增量 token）──────────────────

    /** HUD 切角面板共享形状工厂：Glass.kt HUD 卡面分支与 HudPanel 同源单点。 */
    fun panelShape(): CutCornerShape = CutCornerShape(topStart = PanelNotch, bottomEnd = PanelNotch)

    /** 仪表条行高（微码行下的青/红双仪表条装饰，参考图顶条双进度条语汇）。 */
    val GaugeStripHeight: Dp = 3.dp

    /** 青色细仪表条宽（参考图「青色细进度条」，确定性定宽零随机）。 */
    val GaugeCyanWidth: Dp = 72.dp

    /** 红色粗仪表条宽（参考图「红色粗电量条」，确定性定宽零随机）。 */
    val GaugeRedWidth: Dp = 140.dp

    /** 仪表条透明度（AccentCyan / Line 消费，装饰层档位）。 */
    const val GaugeAlpha: Float = 0.7f

    /** 刻度行竖线高（参考图「红色竖线刻度条码」装饰）。 */
    val GaugeTickHeight: Dp = 5.dp

    /** 刻度竖线宽。 */
    val GaugeTickWidth: Dp = 1.dp

    /** 刻度竖线间距。 */
    val GaugeTickSpacing: Dp = 3.dp

    /** 刻度行透明度（LineDim 消费）。 */
    const val GaugeTickAlpha: Float = 0.55f

    /** 仪表条组与微码行的纵向间距。 */
    val GaugeRowSpacing: Dp = 2.dp

    /** 侧缘竖排微码文案（参考图左缘旋转 90° 装饰文字，纯装饰零语义不承载信息）。 */
    const val SideMicrocode: String = "//NCITY.CH-07 //EST-08 //FLATLINE-2077"

    /** 侧缘竖排微码透明度（TextGhost 消费，装饰层「可见但不抢信息」档）。 */
    const val SideMicrocodeAlpha: Float = 0.8f

    // ── v0.12.33（FEAT-046 合并批次 · UI 重构增量 token）──────────────
    // 用户指令「按参考图改 UI 与布局」：底栏换编号 HUD 舱位 dock、卡面加
    // 四角 L 角标、顶条加胶片条行 —— 全部只进赛博档（关闭态零漂移）。
    // M4（v0.12.37）：PanelBracketArm / PanelBracketStroke 随「取消所有边框」
    // 指令退役（四角 L 角标 chrome 整体下线，卡面改实色块底座）。

    /** 底栏 HUD 舱位 dock 整体高度（编号行 + 切角舱位 + 标签行）。 */
    val DockHeight: Dp = 88.dp

    /** 底栏 HUD 舱位切角尺寸（topStart + bottomEnd 斜切，panelShape 同族）。 */
    val DockSlotNotch: Dp = 6.dp

    /** 底栏 HUD 舱位高度（切角方框本体，图标 + 反白选中态容器）。 */
    val DockSlotHeight: Dp = 44.dp

    /** 底栏 HUD 舱位形状工厂：topStart + bottomEnd 斜切（与 panelShape 同族单点）。 */
    fun dockSlotShape(): CutCornerShape = CutCornerShape(topStart = DockSlotNotch, bottomEnd = DockSlotNotch)

    /** 胶片条装饰方块边长（顶条 / dock 顶部 chrome 行，参考图 film-strip 语汇）。 */
    val FilmSquareSize: Dp = 3.dp

    /** 胶片条方块间距。 */
    val FilmSquareSpacing: Dp = 4.dp

    /** 胶片条亮方块透明度（primary 消费，装饰层「可见但不抢信息」档）。 */
    const val FilmBrightAlpha: Float = 0.45f

    /** 胶片条暗方块透明度（outline 消费，明暗交替制造节律）。 */
    const val FilmDimAlpha: Float = 0.18f

    /** 胶片条默认方块数（确定性常量，无运行期随机 —— 截图可复现）。 */
    const val FilmSquareCount: Int = 16

    // ── v0.12.35（FEAT-046 M3 · 全页适配批次）────────────────────────
    // 用户指令「二级 / 三级界面等全部更改；整体更模块化（底栏不紧贴边界、
    // 悬浮在下方）；背景从上到下从红到黑 + 大量粗线条混合其中」：
    // 红黑渐变底 / 粗线族 / dock 悬浮模块 / 面板粗描边 / 页头粗分隔线
    // 六组增量 token —— 全部只进赛博档（关闭态零漂移不变）。

    /** 背景渐变顶部辉光透明度（primary 消费 —— 义眼红态即「顶部红」）。 */
    const val BackdropGlowTopAlpha: Float = 0.32f

    /** 背景渐变中段辉光透明度（渐变行程 ~31% 高度处）。 */
    const val BackdropGlowMidAlpha: Float = 0.10f

    /** 背景渐变终止高度占比（此高度以下回落近黑本底 = 「到底黑」）。 */
    const val BackdropGlowEndFraction: Float = 0.55f

    /** 背景粗横线粗细（参考图 3~6px 粗线语汇的 dp 口径）。 */
    val BackdropLineStroke: Dp = 4.dp

    /** 背景次级横线粗细（双线 motif 的伴行细线）。 */
    val BackdropLineSubStroke: Dp = 2.dp

    /** 背景侧缘竖粗线 / 斜切粗线粗细。 */
    val BackdropEdgeStroke: Dp = 3.dp

    /** 背景粗横线透明度（primary 消费，装饰层「可见但不抢信息」档）。 */
    const val BackdropLineAlpha: Float = 0.50f

    /** 背景次级线透明度（outline 消费）。 */
    const val BackdropLineDimAlpha: Float = 0.80f

    // FEAT-046 M4（v0.12.37 · 无框色块批次）：PanelHeavyStroke（M3 2dp 粗描
    // 边）随「取消所有边框、原边框内用色块填充」指令退役 —— 卡面改实色块底座。

    /** dock 悬浮模块左右内缩（不紧贴边界 —— 模块浮岛语汇）。 */
    val DockFloatHorizontal: Dp = 14.dp

    /** dock 悬浮模块底部内缩（安全区之上的悬浮高度）。 */
    val DockFloatBottom: Dp = 10.dp

    /** dock 悬浮模块外框切角尺寸。 */
    val DockModuleNotch: Dp = 10.dp

    /** dock 悬浮模块形状工厂：外框 topStart + bottomEnd 斜切（panelShape 同族）。 */
    fun dockModuleShape(): CutCornerShape = CutCornerShape(
        topStart = DockModuleNotch,
        bottomEnd = DockModuleNotch,
    )

    /** dock 顶部 chrome 分隔粗线（胶片条行之下的结构线，粗线族）。 */
    val DockChromeDivider: Dp = 2.dp

    /** 页头粗分隔线粗细（二级 / 三级界面页头模块收口，primary 装饰档）。 */
    val HeaderDividerStroke: Dp = 2.dp

    /** 页头粗分隔线透明度。 */
    const val HeaderDividerAlpha: Float = 0.55f

    /** 信息行左侧竖条宽（参考图「每行左侧彩色竖条」语汇，outline 装饰档）。 */
    val InfoRowTickWidth: Dp = 2.dp

    /** 信息行左侧竖条高。 */
    val InfoRowTickHeight: Dp = 14.dp

    // ── v0.12.37（FEAT-046 M4 · 无框色块批次）──────────────────────────
    // 用户指令「取消所有边框，原边框内用符合整体风格的色块填充；三个强调色
    // 选项整合成一个，由点击触发切换并增加过渡动画」：模块方格全部换实色块
    // 底座（描边 / 角标 token 族整体退役），强调色换装加 ColorScheme 过渡。

    /** 强调色换装过渡时长（Theme 装配层 animateNightCityScheme 消费；减弱动效降级直切）。 */
    const val AccentSwapDurationMs: Int = 420

    /** dock 舱位未选中态色块透明度（outline 消费 —— 近黑 idle 色块，与选中 accent 色块构成方格）。 */
    const val DockSlotIdleAlpha: Float = 0.35f
}

/**
 * 间距 / 尺寸注入通道（N-UI-002 §7.1：`object` 常量 + `CompositionLocal`）。
 *
 * static（而非 compositionOf）：token 是纯常量，永不随主题档切换 ——
 * 读值不参与重组，与 `LocalMonoTheme`（动态注入）语义互补。业务页经
 * `LocalAbyssSpacing.current` / `LocalAbyssDimens.current` 消费，
 * 迁移既有 `dp` 字面量时只替换取值来源，不动布局结构。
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
