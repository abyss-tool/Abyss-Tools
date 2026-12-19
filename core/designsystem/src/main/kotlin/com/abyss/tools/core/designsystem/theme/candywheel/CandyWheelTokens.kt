package com.abyss.tools.core.designsystem.theme.candywheel

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-021 · Candy Wheel 糖果转盘主题档 —— 统一设计令牌层
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：本文件 + DESIGN.md（仓库根，stringers.io《Candy Wheel》
 * 风格卡逐字镜像；前档 Tide Lamp 卡归档于 docs/design-cards/
 * tide-lamp.md）。Color / Dimens / Typography / Shape 四类令牌齐备，
 * 主题装配（Theme.kt）、组件分支（glass / component 包）与设置页预览
 * 全部从本层取值 —— ui_token_lint T1 的合法调色板定义层。
 *
 * 单位映射（风格卡首节）：iOS 1px = 1pt，参考机 iPhone 17 Pro 402pt
 * 宽；本仓按 **1pt ≈ 1dp** 逐字映射。字号 pt→sp 同比映射；行高 =
 * 字号 × 卡内 lineHeight。
 *
 * 风格定位（风格卡 §1）：「整屏是一台掌上糖果机」—— 全屏单色糖果
 * 塑料机身（青 / 洋红 / 葡萄 / 青柠 / 枪灰五选一，3% 单色颗粒 + 6pt
 * 内缩 1pt 亮倒角 + 四角螺丝），上三分之一一块近黑显示窗 #16161A
 *（350×300pt r14，左半像素画 / 右半读出），下半部 200pt 控制转盘
 *（浅一档环色 + 84pt 珍珠中心键）。像素位图大标题 + 全大写硬件
 * 小字；色彩只来自机身与一枚浅环色。
 *
 * Android 化裁决（相对 iOS 原值的调整，spec §2 登记）：
 *  - 单模设备脸（appearance-invariant）：明暗双档 ColorScheme 同值
 *    （风格卡 §1「unchanged by system appearance」）—— 深色模式不
 *    换脸，仅系统栏图标按画布亮度自适应；
 *  - 机身可选五色（风格卡五机身）经 CandyWheelBody 枚举 + 持久化键
 *    落位（CyberpunkAccent 同构先例），环色按卡内映射：cyan→冰
 *    #A8DDF5 / magenta→糖粉 #F4B4D0 / grape→青柠 #A0D068 /
 *    gunmetal→洋红 #C01868；lime 机身卡内未给环色 → 对称取葡萄
 *    #6E2276（spec §2 登记）；浅环上字形用 on-body-ink、深环用白
 *   （风格卡 §2「on-body-ink #1F2224 for glyphs on light rings」）；
 *  - 青柠机身 on-body 字色改墨 #1F2224（WCAG AA 白字于 #A0D068 仅
 *    1.6:1，不可用 —— Android 化修正，spec §2 登记）；
 *  - Pixel Mono 无授权位图字族 → FontFamily.Monospace 系统等宽近似
 *    （真·像素字族如 VT323〔OFL〕为待补素材，见 spec §7）；
 *  - SF Pro / SF Mono → FontFamily.Default / FontFamily.Monospace；
 *  - 等宽数字位 .monospacedDigit() → 消费点 fontFeatureSettings
 *    "tnum"（本层 figure 位直接携带）；
 *  - iOS「9999px」胶囊 → PillShape（50% 全圆角）与 CircleShape 等价。
 */

/**
 * 糖果机身五色（风格卡 §1 五塑料 + §2 环色映射）。
 *
 * 每个机身携带：机身色 / 环色（浅一档或对比糖色）/ 环上字形色 /
 * 机身上的字色（on-body —— 青柠档按 WCAG 改墨，Android 化修正）。
 */
enum class CandyWheelBody(
    /** 持久化 id（fail-closed 解析）。 */
    val id: String,
    /** 机身塑料色（风格卡 colors.light.body-*）。 */
    val color: Color,
    /** 控制环色（风格卡 §2 Ring tints 映射）。 */
    val tint: Color,
    /** 环上字形色（浅环墨 / 深环白，风格卡 §2）。 */
    val onTint: Color,
    /** 机身塑料上的字色（on-body —— 青柠档改墨）。 */
    val onBody: Color,
) {
    /** 青机身（缺省档，风格卡 primary #08A8E0）。 */
    CYAN("cyan", Color(0xFF08A8E0), Color(0xFFA8DDF5), Color(0xFF1F2224), Color(0xFFFFFFFF)),

    /** 洋红机身。 */
    MAGENTA("magenta", Color(0xFFC01868), Color(0xFFF4B4D0), Color(0xFF1F2224), Color(0xFFFFFFFF)),

    /** 葡萄机身。 */
    GRAPE("grape", Color(0xFF6E2276), Color(0xFFA0D068), Color(0xFF1F2224), Color(0xFFFFFFFF)),

    /** 青柠机身（on-body 改墨 —— WCAG AA）。 */
    LIME("lime", Color(0xFFA0D068), Color(0xFF6E2276), Color(0xFFFFFFFF), Color(0xFF1F2224)),

    /** 枪灰机身。 */
    GUNMETAL("gunmetal", Color(0xFF6E6A6C), Color(0xFFC01868), Color(0xFFFFFFFF), Color(0xFFFFFFFF));

    /** 窗框色（机身 −25%，风格卡 §2「window frame body −25%」）。 */
    val frame: Color get() = lerp(color, Color.Black, 0.25f)

    /** 机身井位色（机身 −35%，风格卡 §2「wells body −35%」）。 */
    val well: Color get() = lerp(color, Color.Black, 0.35f)

    /** 转盘沉井色（环色 −15%，风格卡 §4「recessed well (tint −15%)」）。 */
    val ringWell: Color get() = lerp(tint, Color.Black, 0.15f)

    /** 倒角色（亮一档塑料，风格卡 §1「1pt lighter bevel」）。 */
    val bevel: Color get() = lerp(color, Color.White, 0.22f)

    /** 扬声器格栅孔色（机身 −30%，风格卡 §4「body −30%」）。 */
    val grille: Color get() = lerp(color, Color.Black, 0.30f)

    /** fail-closed 解析：未知 / 损坏持久化值回落青机身。 */
    companion object {
        fun parse(raw: String?): CandyWheelBody =
            entries.firstOrNull { it.id == raw } ?: CYAN
    }
}

/**
 * 显示窗 / 设置页色板（风格卡 colors 原值 —— 单模设备脸，明暗同值）。
 *
 * 语义：Window=近黑显示窗（卡面 / 行 / 底栏的「窗」语汇）；
 * WindowText=窗上主字 17.2:1；WindowSecondary=窗上次字 7.9:1；
 * WindowHairline=发丝线与空格；KeyButton=珍珠中心键；Accent=状态
 * 黄点与电池格（唯二用途）；Destructive=破坏性操作唯一色；SaveBar=
 * 保存操作石墨条；Settings*=设置页面布（浅档画布 #F9F9F9 / 井
 * #EBEAEA，深档 #141414 / #262626 —— 卡内原生给定）。
 */
object CandyWheelColors {
    /** 近黑显示窗（风格卡 colors.light.window）。 */
    val Window = Color(0xFF16161A)

    /** 窗上主字（17.2:1，风格卡 window-text）。 */
    val WindowText = Color(0xFFF4F4F4)

    /** 窗上次字（7.9:1，风格卡 window-secondary）。 */
    val WindowSecondary = Color(0xFFA9A9A9)

    /** 窗内发丝线 / 空格 / 井位（风格卡 window-hairline）。 */
    val WindowHairline = Color(0xFF2E2E34)

    /** 机身塑料上的字（风格卡 on-body，青柠档经 [CandyWheelBody.onBody] 改墨）。 */
    val OnBody = Color(0xFFFFFFFF)

    /** 浅环上的字形墨（风格卡 on-body-ink）。 */
    val OnBodyInk = Color(0xFF1F2224)

    /** 珍珠中心键（风格卡 key-button）。 */
    val KeyButton = Color(0xFFF2F1EE)

    /** 状态黄点 / 电池格唯一色（风格卡 accent）。 */
    val Accent = Color(0xFFF5D442)

    /** 破坏性操作唯一色（风格卡 destructive）。 */
    val Destructive = Color(0xFFF04848)

    /** 保存操作石墨条（风格卡 save-bar）。 */
    val SaveBar = Color(0xFF3A3A3A)

    // ── 窗面阶梯（#16161A 的 M3 容器族派生 —— spec §2 登记的 Android 化派生）──

    /** 窗面阶梯最低档（比窗更深一档）。 */
    val WindowDeepest = Color(0xFF101014)

    /** 窗面阶梯低档。 */
    val WindowLow = Color(0xFF131317)

    /** 窗面阶梯高档。 */
    val WindowHigh = Color(0xFF1A1A1F)

    /** 窗面阶梯最高档。 */
    val WindowHighest = Color(0xFF1F1F25)

    /** 描边变体（发丝线深一档）。 */
    val WindowHairlineDeep = Color(0xFF26262C)

    // ── 设置页布（风格卡 settings-*，浅档原值；深档同名列登记于 Night）──

    /** 设置页画布（浅档 #F9F9F9）。 */
    val SettingsCanvas = Color(0xFFF9F9F9)

    /** 设置页井位（浅档 #EBEAEA）。 */
    val SettingsWell = Color(0xFFEBEAEA)

    /** 设置页墨字（浅档 #1F2224）。 */
    val SettingsInk = Color(0xFF1F2224)

    /** 设置页次字（浅档 #6B6B6B）。 */
    val SettingsSecondary = Color(0xFF6B6B6B)

    /** 设置页三字（浅档 #A3A3A3）。 */
    val SettingsTertiary = Color(0xFFA3A3A3)

    /** 禁用不透明度：40%（风格卡 §6 Disabled「40% opacity」）。 */
    const val DisabledOpacity: Float = 0.40f

    /** 单色颗粒强度：3%（风格卡 §1「3% mono grain」）。 */
    const val GrainAlpha: Float = 0.03f
}

/**
 * 设置页深档色板（风格卡 colors.dark.settings-* 原值）—— 本档设备
 * 脸外观无关，仅设置内嵌面（标本）与状态栏图标位按深档取值。
 */
object CandyWheelNightColors {
    /** 设置页画布（深档 #141414）。 */
    val SettingsCanvas = Color(0xFF141414)

    /** 设置页井位（深档 #262626）。 */
    val SettingsWell = Color(0xFF262626)

    /** 设置页墨字（深档 #F4F4F4）。 */
    val SettingsInk = Color(0xFFF4F4F4)

    /** 设置页次字（深档 #A9A9A9）。 */
    val SettingsSecondary = Color(0xFFA9A9A9)

    /** 设置页三字（深档 #6B6B6B）。 */
    val SettingsTertiary = Color(0xFF6B6B6B)
}

/**
 * 尺寸令牌（风格卡 front matter spacing / rounded / §4~§6 原值，pt→dp）。
 */
object CandyWheelDimens {
    /** 屏幕边距（26pt，风格卡 spacing.margin）。 */
    val PageMargin: Dp = 26.dp

    /** 显示窗宽（350pt，§1「one window: 350×300pt」）。 */
    val WindowWidth: Dp = 350.dp

    /** 显示窗高（300pt，spacing.window-height）。 */
    val WindowHeight: Dp = 300.dp

    /** 窗内距（12pt，spacing.window-padding）。 */
    val WindowPadding: Dp = 12.dp

    /** 窗圆角（14pt，rounded.window）。 */
    val WindowRadius: Dp = 14.dp

    /** 窗框圆角（18pt，rounded.window-frame）。 */
    val WindowFrameRadius: Dp = 18.dp

    /** 窗框宽（2pt，§4「2pt body-darker frame」）。 */
    val WindowFrameWidth: Dp = 2.dp

    /** 窗左半像素画宽（165pt，§4「picture fills left 165pt」）。 */
    val PictureHalfWidth: Dp = 165.dp

    /** 控制环直径（200pt，spacing.ring-diameter）。 */
    val RingDiameter: Dp = 200.dp

    /** 珍珠中心键直径（84pt，spacing.center-key）。 */
    val CenterKey: Dp = 84.dp

    /** 中心键沉井直径（100pt，§4「in a 100pt recessed well」）。 */
    val RingWellDiameter: Dp = 100.dp

    /** 环标签距环顶（18pt，§4「label 18pt from top」）。 */
    val RingLabelOffset: Dp = 18.dp

    /** 环侧键距环侧（22pt，§4「10pt ◀ ▶ 22pt from sides」）。 */
    val RingGlyphOffset: Dp = 22.dp

    /** 胶囊开关宽（52pt，§4「52×26pt well」）。 */
    val ToggleWidth: Dp = 52.dp

    /** 胶囊开关高（26pt，spacing.toggle-height）。 */
    val ToggleHeight: Dp = 26.dp

    /** 开关标签与开关间距（14pt，§4「14pt gap」）。 */
    val ToggleLabelGap: Dp = 14.dp

    /** 开关旋钮握持脊数（3 条，§4「three grip ridges」）。 */
    const val ToggleRidges: Int = 3

    /** 窗内行高（27pt，spacing.row-height）。 */
    val RowHeight: Dp = 27.dp

    /** 选中行高（44pt，§4「Selected row inverted…44pt」）。 */
    val SelectedRowHeight: Dp = 44.dp

    /** 区块间距（32pt，spacing.section-gap）。 */
    val SectionGap: Dp = 32.dp

    /** 窗→开关间距（20pt，§5「window→toggles 20pt」）。 */
    val WindowToToggleGap: Dp = 20.dp

    /** 环→格栅间距（40pt，§5「ring→grille 40pt」）。 */
    val RingToGrilleGap: Dp = 40.dp

    /** 电池 / 音量药丸宽（18pt，§4「18×54pt pills」）。 */
    val BatteryPillWidth: Dp = 18.dp

    /** 电池 / 音量药丸高（54pt）。 */
    val BatteryPillHeight: Dp = 54.dp

    /** 电池格数（4 格黄，§4「4 yellow cells」）。 */
    const val BatteryCells: Int = 4

    /** 扬声器格栅宽（120pt，§4「120×30pt」）。 */
    val GrilleWidth: Dp = 120.dp

    /** 扬声器格栅高（30pt）。 */
    val GrilleHeight: Dp = 30.dp

    /** 格栅孔径（2pt，§4「2pt holes」）。 */
    val GrilleHole: Dp = 2.dp

    /** 机身色板圆直径（30pt，§4「5 × 30pt circles」）。 */
    val SwatchSize: Dp = 30.dp

    /** 机身色板间距（18pt gap）。 */
    val SwatchGap: Dp = 18.dp

    /** 色板距窗（18pt under window）。 */
    val SwatchUnderWindowGap: Dp = 18.dp

    /** 当前机身白环宽（2pt white ring）。 */
    val SwatchRingWidth: Dp = 2.dp

    /** 倒角内缩（6pt，§1「1pt lighter bevel 6pt inside the edge」）。 */
    val BevelInset: Dp = 6.dp

    /** 倒角宽（1pt）。 */
    val BevelWidth: Dp = 1.dp

    /** 设备圆角（44pt，rounded.device）。 */
    val DeviceRadius: Dp = 44.dp

    /** 四角螺丝直径（8pt，§5「8pt screws at corners」）。 */
    val ScrewSize: Dp = 8.dp

    /** 螺丝距角（10dp —— spec §3 登记的 Android 化派生：屏幕圆角内让位）。 */
    val ScrewInset: Dp = 10.dp

    /** 颗粒点距（4dp —— spec §3 登记的 Android 化派生：3% 颗粒的栅格步长）。 */
    val GrainStep: Dp = 4.dp

    /** 状态黄点直径（6pt，§1「6pt yellow dot」）。 */
    val StatusDot: Dp = 6.dp

    /** 状态点与计数间距（6dp —— spec §3 派生：chip 内部节奏）。 */
    val StatusGap: Dp = 6.dp

    /** 分段表宽（8pt，§4「8 cells 8×5pt」）。 */
    val MeterCellWidth: Dp = 8.dp

    /** 分段表高（5pt）。 */
    val MeterCellHeight: Dp = 5.dp

    /** 分段表格数（8 格）。 */
    const val MeterCells: Int = 8

    /** 分段表格距（2pt gap）。 */
    val MeterGap: Dp = 2.dp

    /** 七日柱宽（10pt，§6「7 × 10pt」）。 */
    val BarWidth: Dp = 10.dp

    /** 七日柱距（8pt gap）。 */
    val BarGap: Dp = 8.dp

    /** 保存条高（44dp —— spec §3 派生：卡内未给定，取选中行同高）。 */
    val SaveBarHeight: Dp = 44.dp

    /** 底栏图标固定槽高（24dp —— 四 tab 标签共享同一基线，镜像前档）。 */
    val TabGlyphSlot: Dp = 24.dp

    /** 底栏内容高（64dp，镜像前档 TabBarContentHeight）。 */
    val TabBarContentHeight: Dp = 64.dp

    /** 底栏内距（6dp，镜像前档 TabBarInnerPadding）。 */
    val TabBarInnerPadding: Dp = 6.dp

    /** 转盘投影模糊半径（r12，§2「Drop black 25% / r12 / y6」）。 */
    val RingShadowBlur: Dp = 12.dp

    /** 转盘投影纵偏移（y6）。 */
    val RingShadowOffsetY: Dp = 6.dp

    /** 按压缩放（0.97，§6「Pressed: keys scale 0.97」）。 */
    const val PressScale: Float = 0.97f

    /** 按压弹性（spring stiffness —— scale 0.97 的回弹物理）。 */
    const val PressSpringStiffness: Int = 600

    /** 转盘投影不透明度（black 25%）。 */
    const val RingShadowAlpha: Float = 0.25f
}

/**
 * 胶囊形状（9999px 的等比映射 —— 50% 全圆角）。
 */
val CandyWheelPillShape: RoundedCornerShape = RoundedCornerShape(50)

/**
 * 标本预览专用尺寸（设置页主题卡内嵌标本 / @Preview 样张）。
 */
object CandyWheelPreviewDimens {
    /** 标本画布高度。 */
    val CanvasHeight: Dp = 360.dp

    /** 标本标题字号（32sp 全尺寸 —— 签名位不缩水）。 */
    val TitleSize: TextUnit = 32.sp

    /** 标本窗高（缩比标本位）。 */
    val WindowHeight: Dp = 150.dp

    /** 标本格栅高。 */
    val GrilleHeight: Dp = 30.dp
}

/**
 * @Preview 注解背景色常量（注解参数须编译期常量 —— 令牌层唯一持有点）。
 */
object CandyWheelPreviewConsts {
    /** 标本画布底（= 青机身 #08A8E0，缺省机身）。 */
    const val LIGHT_BG: Long = 0xFF08A8E0L

    /** 深档标本画布底（= 枪灰机身 #6E6A6C —— 深档观感展示位）。 */
    const val DARK_BG: Long = 0xFF6E6A6CL
}

/**
 * 形状阶梯（风格卡 rounded 原值 pt→dp）：row 2 / meter-cell 1（窗内
 * 信息密集件刻意方角，§3 分层裁决：信息密集组件不得用大圆角）、
 * window 14（卡 / 行 —— AbyssCard / ListRowCard 消费位）、
 * window-frame 18（抬升位）、device 44（hero 位）、胶囊与圆 =
 * PillShape / CircleShape（9999px 映射，`full` 为 Shapes 只读属性
 * 保持 Circle）。
 */
val CandyWheelShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(1.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(CandyWheelDimens.WindowRadius),
    large = RoundedCornerShape(CandyWheelDimens.WindowRadius),
    largeIncreased = RoundedCornerShape(CandyWheelDimens.WindowFrameRadius),
    extraLarge = RoundedCornerShape(CandyWheelDimens.WindowFrameRadius),
    extraLargeIncreased = RoundedCornerShape(CandyWheelDimens.DeviceRadius),
    extraExtraLarge = RoundedCornerShape(CandyWheelDimens.DeviceRadius),
)

/**
 * 像素字族位（Pixel Mono 的 Android 化落位 —— 系统等宽近似；真·像素
 * 位图字族为待补素材，spec §7 登记）。仅 headline / window-title /
 * window-figure 三位使用（风格卡 §3「Pixel face only for headline,
 * hero word, hero figure」）；CJK 经系统回退链渲染（卡内「Chinese:
 * PingFang SC … at the same sizes」的 Android 化）。
 */
val CandyWheelPixelFont: FontFamily = FontFamily.Monospace

/**
 * 排版阶梯（风格卡 typography 角色表 pt→sp 逐字映射；行高 = 字号 ×
 * 卡内 lineHeight；字距逐字映射）。
 *
 * 层级要点（§3 表）：headline 32/400/+1、window-title 34/400/+1、
 * window-figure 30/400/+0.5（三位像素等宽）；window-subtitle
 * 13/500/×1.3、window-label 12/400/×1.3、row 13/400/×1.25、
 * row-index 12 mono/×1.25、ring-label 11/600/+0.8、status
 * 10/600/+0.8、toggle-label 10/700/+1、micro 7/600/+1.2。
 *
 * M3 槽位映射说明：displayLarge = headline（屏幕词）；displayMedium
 * = window-title（hero 词）；displaySmall / headlineMedium =
 * window-figure（大数字，tnum 等宽数字位）；headlineSmall /
 * titleLarge = window-subtitle（读出描述）；titleMedium = ring-label
 *（区块头全大写位 —— SectionHeader 消费位）；titleSmall / bodyLarge
 * = row（行标题）；bodyMedium = window-label（眉题 / 键值）；
 * bodySmall = row-index（等宽索引）；labelLarge = row 500（按钮 /
 * 保存条标签）；labelMedium = status（状态计数）；labelSmall =
 * toggle-label（底栏 tab / 开关标签全大写位）。
 */
val CandyWheelTypography: Typography = Typography(
    // headline 32pt/400/+1 × 1.0 —— 屏幕词（左上像素大标题）
    displayLarge = TextStyle(
        fontFamily = CandyWheelPixelFont,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 32.sp,
        letterSpacing = 1.sp,
    ),
    // window-title 34pt/400/+1 × 1.0 —— hero 词（RAIN / GUNMETAL）
    displayMedium = TextStyle(
        fontFamily = CandyWheelPixelFont,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 34.sp,
        letterSpacing = 1.sp,
    ),
    // window-figure 30pt/400/+0.5 × 1.0 —— 窗内大数字
    displaySmall = TextStyle(
        fontFamily = CandyWheelPixelFont,
        fontWeight = FontWeight.Normal,
        fontSize = 30.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.5.sp,
        fontFeatureSettings = "tnum",
    ),
    // window-title 34pt —— hero 词（卡内主位）
    headlineLarge = TextStyle(
        fontFamily = CandyWheelPixelFont,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 34.sp,
        letterSpacing = 1.sp,
    ),
    // window-figure 30pt —— 计时数字
    headlineMedium = TextStyle(
        fontFamily = CandyWheelPixelFont,
        fontWeight = FontWeight.Normal,
        fontSize = 30.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.5.sp,
        fontFeatureSettings = "tnum",
    ),
    // window-subtitle 13pt/500 × 1.3 —— 读出描述
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // window-subtitle 13pt/500 —— 卡标题位
    titleLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // ring-label 11pt/600/+0.8 —— 区块头全大写（SectionHeader 消费位）
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 11.sp,
        letterSpacing = 0.8.sp,
    ),
    // row 13pt/400 × 1.25 —— 行标题
    titleSmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    ),
    // row 13pt/400 —— 列表标题与时长
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    ),
    // window-label 12pt/400 × 1.3 —— 眉题 / 表名 / 键值
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    // row-index 12pt mono × 1.25 —— 01–12 索引（等宽）
    bodySmall = TextStyle(
        fontFamily = CandyWheelPixelFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 15.sp,
    ),
    // row 13pt/500 —— 保存条 / 板钮标签
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    ),
    // status 10pt/600/+0.8 —— 右上计数 chip
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 10.sp,
        letterSpacing = 0.8.sp,
    ),
    // toggle-label 10pt/700/+1 —— 开关 / 底栏 tab 全大写字面
    labelSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 10.sp,
        letterSpacing = 1.sp,
    ),
)

/**
 * ARC-021 D-4：Candy Wheel 主题档开关的 CompositionLocal —— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入，组件层
 *（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）据此换糖果机观感，业务页
 * 零感知。动态（compositionOf）：设置页切换开关时整棵树即时重组
 *（与前八档 Local*Theme 同构）。
 */
val LocalCandyWheelTheme = compositionLocalOf { false }

/**
 * ARC-021 D-4：当前糖果机身色（五选一子档）—— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入（缺省青
 * 机身），画布 / 卡框 / 底栏环色分支与设置页机身选择器共用单一数据
 * 链（CyberpunkAccent 同构先例）。
 */
val LocalCandyWheelBody = compositionLocalOf { CandyWheelBody.CYAN }
