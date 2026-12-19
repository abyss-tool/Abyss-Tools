package com.abyss.tools.core.designsystem.theme.emberribbon

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-018 · Ember Ribbon 余烬缎带主题档 —— 统一设计令牌层
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：本文件 + DESIGN.md（仓库根，stringers.io《Ember Ribbon》
 * 风格卡逐字镜像；前档 Posy Laurel 卡归档于 docs/design-cards/
 * posy-laurel.md）。Color / Dimens / Typography / Shape 四类令牌齐备，
 * 主题装配（Theme.kt）、组件分支（glass / component 包）与设置页预览
 * 全部从本层取值 —— ui_token_lint T1 的合法调色板定义层。
 *
 * 单位映射（风格卡首节）：iOS 1px = 1pt，参考机 iPhone 17 Pro 402pt
 * 宽；本仓按 **1pt ≈ 1dp** 逐字映射（402pt ≈ 主流 393~411dp Android
 * 机，误差 <2.5%）。字号 pt→sp 同比映射。
 *
 * 风格定位（风格卡 §1）：「一间暗房，只有一样东西在发光」—— 暖黑画布
 * `#0C0807`（禁中性灰 / 纯黑）+ 顶缘 22% 单一径向辉光 + 签名「熔岩声波
 * 缎带」（紫→洋红→珊瑚→橙→金六七条正弦带，1pt 白色峰线，先模糊后清
 * 晰双层绘制）+ 琥珀渐变唯一主操作（金→橙对角、暖黑标签、橙辉光）+
 * 金=选中/播放/正增量 + 细缎带三带线是系统唯一装饰线（分隔 / 进度 /
 * 占比）。深色档为设计档（风格卡「Dark mode only」），浅色档为派生
 * 回落档（对齐 ARC-015 Stompbox 浅档设计 / 深档派生的反向先例）。
 *
 * Android 化修正（仅浅色派生档四处文字位；深色设计档全表原值过线
 * —— WCAG 实测见各令牌注释，spec §2 记录全表）：
 *  - [EmberRibbonDayColors.GoldInk] #9A6200：浅档金色文字位（选中
 *    tab / 正增量 / 眉标）。原值 Gold #FFC56B on 白卡 1.38:1 远低于
 *    4.5:1 小字线，修正后 on Surface 5.10:1；
 *  - [EmberRibbonDayColors.OrangeInk] #C25500：浅档橙色文字位（能量
 *    语汇 / 波形字 / 通知点旁注）。原值 Orange #FF7A1A on 白卡
 *    2.82:1，修正后 4.57:1；
 *  - [EmberRibbonDayColors.CoralInk] #C93044：浅档珊瑚文字位（红心 /
 *    错误）。原值 Coral #FF4D5E on 白卡 3.28:1，修正后 5.26:1；
 *  - [EmberRibbonDayColors.OnAmber] #241307：浅档琥珀填充上的暖黑
 *    标签（与深档 Canvas 标签 #0C0807 同语义 —— 金底上 11.48:1）。
 */

/**
 * 深色档色板（风格卡 colors.dark 原值 —— 本卡为 dark-only 设计档，
 * 此即设计正档）。
 *
 * 语义：Text=暖白（标题 / 行标题 / 字形）；Secondary=次级文字（元数据
 * / 未选 tab / 时间戳）；Gold=状态色（选中 / 播放中 / 正增量 / 图表峰
 * ——「live or selected and nothing else」）；Orange=能量色（波形字形
 * / 通知点 / 离线保存字形 / 按钮辉光）；Coral=情感色（红心 / mini
 * player 珊瑚洗染）；Magenta/Violet=缎带冷端（每条缎带必含，§7 Do）；
 * Canvas=画布兼琥珀 / 金填充上的标签色（§2）；Surface=卡 / tile /
 * 未选 chip / 圆形图标按钮底；SurfaceHi=mini player 底（上叠珊瑚 42% →
 * 紫罗兰 14% 洗染）；Hairline=白 6–10% 发丝线（hero 10% / 胶囊 8% /
 * tile 6%）；Glass=白 12% 平涂玻璃（缎带上的控件底，风格卡的「玻璃」
 * 是平涂半透 + 14% 描边，非本仓液态玻璃 blur/lens 管线 —— 结构性失效
 * 同 Stompbox/Tuft/Posy 先例）。
 */
object EmberRibbonColors {
    /** 暖黑画布：唯一屏幕底（禁中性灰 / 纯黑 —— 每个暗色都含红棕）。 */
    val Canvas = Color(0xFF0C0807)

    /** 卡面：卡 / tile / 未选 chip / 圆形图标按钮底。 */
    val Surface = Color(0xFF1B1311)

    /** 高一档卡面：mini player 底（其上叠珊瑚→紫罗兰洗染）。 */
    val SurfaceHi = Color(0xFF2A1C18)

    /** 发丝线基准（白 8% —— 胶囊档；hero 10% / tile 6% 见
     * [HairlineStrong] / [HairlineSoft]）。 */
    val Hairline = Color(0x14FFFFFF)

    /** 发丝线强档：hero 卡 10%（白 1A）。 */
    val HairlineStrong = Color(0x1AFFFFFF)

    /** 发丝线弱档：tile 6%（白 0F）。 */
    val HairlineSoft = Color(0x0FFFFFFF)

    /** 平涂玻璃：白 12% + 14% 描边（缎带上的控件 / tab 胶囊底）。 */
    val Glass = Color(0x1FFFFFFF)

    /** 平涂玻璃描边：白 14%。 */
    val GlassStroke = Color(0x24FFFFFF)

    /** 暖白正文（on Canvas 18.28:1 / on Surface 16.78:1 /
     * on SurfaceHi 15.07:1）。 */
    val Text = Color(0xFFFFF3EA)

    /** 次级文字（on Canvas 7.53:1 / on Surface 6.91:1）。 */
    val Secondary = Color(0xFFB39A8E)

    /** 金 = 状态色：选中 chip / tab、播放标题、正增量、图表峰
     *（on Canvas 12.77:1 / on Surface 11.72:1 / on SurfaceHi 10.53:1）。 */
    val Gold = Color(0xFFFFC56B)

    /** 橙 = 能量色：波形字形 / 通知点 / 离线保存字形 / 按钮辉光
     *（on Canvas 7.64:1）。 */
    val Orange = Color(0xFFFF7A1A)

    /** 珊瑚 = 情感色：红心与 mini player 洗染（on Canvas 6.15:1）。 */
    val Coral = Color(0xFFFF4D5E)

    /** 洋红：缎带冷端第二色（on Canvas 4.80:1 —— 装饰图形位）。 */
    val Magenta = Color(0xFFE0348F)

    /** 紫罗兰：缎带冷端第一色，每条缎带必含（§7 Do；on Canvas 3.70:1
     * —— 装饰图形位，不作文字）。 */
    val Violet = Color(0xFF7A3BFF)

    /** 细缎带单色轨道：白 11%（进度的未播段底轨）。 */
    val StrandTrack = Color(0x1CFFFFFF)

    /** 琥珀 / 金填充上的标签：暖黑（on Gold 12.77:1 / on Orange 7.64:1）。 */
    val OnAmber = Canvas

    /** 琥珀按钮辉光 tint：橙 55%（r16 / y6，§4 amber pill）。 */
    val OrangeGlow = Orange.copy(alpha = 0.55f)

    /** 顶缘径向辉光色（22%，420pt 半径，§1「one faint radial glow」）。 */
    val TopGlow = Gold.copy(alpha = 0.22f)

    /** 珊瑚洗染（mini player：珊瑚 42% → 紫罗兰 14%）。 */
    val CoralWash = Coral.copy(alpha = 0.42f)

    /** 紫罗兰洗染尾（mini player 洗染第二停）。 */
    val VioletWash = Violet.copy(alpha = 0.14f)
}

/**
 * 浅色档色板（Android 化派生回落档 —— 风格卡 dark-only，浅档按
 * Stompbox 反向先例派生：暖纸画布 + 白卡 + 发丝线翻墨）。
 *
 * 关键翻转：文字翻暖墨 #2A1B15（on Canvas 15.07:1 / on 白卡 16.59:1）；
 * 金 / 橙 / 珊瑚的文字位分别压深为 GoldInk / OrangeInk / CoralInk
 *（浅底上原值对比度不足，见文件头 Android 化修正）；填充位（缎带五
 * 色 / 琥珀渐变）沿用深档原值 —— 金底上暖黑标签 11.48:1 照常成立。
 */
object EmberRibbonDayColors {
    /** 暖纸画布（深档暖黑的浅色对偶 —— 恒带暖调，禁冷灰白）。 */
    val Canvas = Color(0xFFFAF3EB)

    /** 白卡面。 */
    val Surface = Color(0xFFFFFFFF)

    /** 高一档卡面（浅档暖沙）。 */
    val SurfaceHi = Color(0xFFF5E9DF)

    /** 发丝线基准：墨 8%（胶囊档）。 */
    val Hairline = Color(0x14241B15)

    /** 发丝线强档：hero 卡（墨 10%）。 */
    val HairlineStrong = Color(0x1A2A1B15)

    /** 发丝线弱档：tile（墨 6%）。 */
    val HairlineSoft = Color(0x0F2A1B15)

    /** 平涂玻璃对偶：白 88% 实底（浅底上白 12% 不可见，翻白卡语义）。 */
    val Glass = Color(0xE0FFFFFF)

    /** 平涂玻璃描边：墨 14%。 */
    val GlassStroke = Color(0x242A1B15)

    /** 暖墨正文（on Canvas 15.07:1 / on Surface 16.59:1）。 */
    val Ink = Color(0xFF2A1B15)

    /** 次级文字（on Canvas 4.66:1 / on Surface 4.95:1）。 */
    val Secondary = Color(0xFF7D6A5E)

    /** 三级文字（未选 tab / 轴标，非激活语义；on Canvas 3.4:1 ——
     * 12sp 以下辅助位）。 */
    val Tertiary = Color(0xFFA8988E)

    /** 金色文字位（Android 化修正 #FFC56B→#9A6200：on Surface
     * 5.10:1 / on Canvas 4.63:1）。 */
    val GoldInk = Color(0xFF9A6200)

    /** 橙色文字位（Android 化修正 #FF7A1A→#C25500：on Surface
     * 4.57:1 / on Canvas 4.15:1）。 */
    val OrangeInk = Color(0xFFC25500)

    /** 珊瑚文字位（Android 化修正 #FF4D5E→#C93044：on Surface
     * 5.26:1 / on Canvas 4.78:1）。 */
    val CoralInk = Color(0xFFC93044)

    /** 细缎带单色轨道：墨 11%。 */
    val StrandTrack = Color(0x1C2A1B15)

    /** 琥珀 / 金填充上的标签：深暖墨（on Gold 11.48:1）。 */
    val OnAmber = Color(0xFF241307)

    /** 琥珀按钮辉光 tint：橙 40%（浅底收敛一档，防糊边）。 */
    val OrangeGlow = Color(0xFFFF7A1A).copy(alpha = 0.40f)

    /** 顶缘径向辉光色（浅档收敛为 14% 金）。 */
    val TopGlow = Color(0xFFFFC56B).copy(alpha = 0.14f)
}

/**
 * 尺寸令牌（风格卡 front matter spacing / rounded / §4~§6 原值，pt→dp）。
 */
object EmberRibbonDimens {
    /** 屏幕边距（16pt；Now Playing 20pt 位见 [MarginWide]）。 */
    val Margin: Dp = 16.dp

    /** Now Playing 屏边距（20pt）。 */
    val MarginWide: Dp = 20.dp

    /** hero 卡内距（18pt）。 */
    val HeroPadding: Dp = 18.dp

    /** tile 间距（8pt）。 */
    val TileGap: Dp = 8.dp

    /** 行间距（12pt，「12pt of air divides rows」）。 */
    val RowGap: Dp = 12.dp

    /** 区块头上距（24pt）。 */
    val SectionTop: Dp = 24.dp

    /** 区块头下距（12pt）。 */
    val SectionBottom: Dp = 12.dp

    /** chip 高度（36pt）。 */
    val ChipHeight: Dp = 36.dp

    /** 主按钮高度（46pt，琥珀药丸）。 */
    val ButtonHeight: Dp = 46.dp

    /** 细缎带高度（12pt 三带）。 */
    val StrandHeight: Dp = 12.dp

    /** 底部留白（170pt，浮动底栈让位）。 */
    val BottomInset: Dp = 170.dp

    /** 列表行封面边长（54pt，圆角 14）。 */
    val RowArtSize: Dp = 54.dp

    /** 圆形图标按钮边长（46pt，action row 同高）。 */
    val IconButtonSize: Dp = 46.dp

    /** 试听者圆点（26pt，重叠排布）。 */
    val ListenerDot: Dp = 26.dp

    /** Now Playing 播放盘（76pt 圆盘）。 */
    val PlayDisc: Dp = 76.dp

    /** 圆角：列表行封面（14pt）。 */
    val ArtRowRadius: Dp = 14.dp

    /** 圆角：tile（18pt）。 */
    val TileRadius: Dp = 18.dp

    /** 圆角：mini player（20pt）。 */
    val MiniPlayerRadius: Dp = 20.dp

    /** 圆角：统计 tile（22pt）。 */
    val StatTileRadius: Dp = 22.dp

    /** 圆角：卡（30pt）。 */
    val CardRadius: Dp = 30.dp

    /** 圆角：hero（34pt）。 */
    val HeroRadius: Dp = 34.dp

    /** 细缎带波长（~130pt 一周期，§4 strand）。 */
    val StrandWaveSpan: Dp = 130.dp

    /** 细缎带振幅（高的 24%，§4 strand）。 */
    const val StrandAmplitude: Float = 0.24f

    /** 细缎带带数（三带，§4）。 */
    const val StrandBands: Int = 3

    /** 缎带场每带采样数（72，§4 ribbon field）。 */
    const val FieldSamples: Int = 72

    /** 缎带场带数（六带，§1「Six or seven sine bands」取 6）。 */
    const val FieldBands: Int = 6

    /** 缎带场模糊层半径下限（26pt）。 */
    val FieldBlurMin: Dp = 26.dp

    /** 缎带场模糊层半径上限（34pt）。 */
    val FieldBlurMax: Dp = 34.dp

    /** 缎带峰线（1pt 白 28% crest，§4）。 */
    val CrestStroke: Dp = 1.dp

    /** 峰线透明度（白 28%）。 */
    const val CrestAlpha: Float = 0.28f

    /** hero 卡高度（336pt，§4 hero card）。 */
    val HeroHeight: Dp = 336.dp

    /** 顶缘径向辉光半径（420pt）。 */
    val GlowRadius: Dp = 420.dp

    /** 琥珀按钮辉光：模糊半径（r16）。 */
    val AmberShadowBlur: Dp = 16.dp

    /** 琥珀按钮辉光：Y 偏移（y6）。 */
    val AmberShadowOffsetY: Dp = 6.dp

    /** 发丝线宽（1pt）。 */
    val Hairline: Dp = 1.dp

    /** 周图表卡高（296pt / 34pt 圆角，图表占底部 150pt）。 */
    val StatCardHeight: Dp = 296.dp

    /** 周图表区高（底部 150pt）。 */
    val WeekChartHeight: Dp = 150.dp

    /** 周图表峰点（9pt 金点 + 画布描圈 + 虚线茎，§6）。 */
    val PeakDot: Dp = 9.dp

    /** 三层峰（100% / 68% / 38%，§6 week chart）。 */
    val WeekCrestLevels: List<Float> = listOf(1.0f, 0.68f, 0.38f)

    /** 进度表（scrubber）高度（26pt 带 14pt 奶油旋钮橙辉光）。 */
    val ScrubberHeight: Dp = 26.dp

    /** 旋钮（14pt 奶油点，仅 scrubber 有 —— 表计无）。 */
    val ScrubberKnob: Dp = 14.dp

    /** 表计量计高度（14pt，无旋钮）。 */
    val MeterHeight: Dp = 14.dp

    /** 激活 toggle 指示点（4pt）。 */
    val ActiveDot: Dp = 4.dp

    /** 底栏图标固定槽高（24pt —— 四 tab 标签共享同一基线）。 */
    val TabGlyphSlot: Dp = 24.dp

    /** 底栏胶囊内容高（64pt）。 */
    val TabBarContentHeight: Dp = 64.dp

    /** 底部画布地板顶缘渐隐（26pt，内容不透底）。 */
    val BottomFadeHeight: Dp = 26.dp

    /** 按压缩放（0.97，§6「Pressed scales to 0.97」—— 与本仓
     * [com.abyss.tools.core.designsystem.component] 既有 pressScale
     * (1f→0.97) 逐字一致，直接复用）。 */
    const val PressScale: Float = 0.97f
}

/**
 * 胶囊形状（capsule 9999px 的等比映射 —— 50% 全圆角）。
 */
val EmberRibbonPillShape: RoundedCornerShape = RoundedCornerShape(50)

/**
 * 标本预览专用尺寸（设置页主题卡内嵌标本 / @Preview 样张 —— 持有于
 * 令牌层，与 Posy Laurel PreviewDimens 同构）。
 */
object EmberRibbonPreviewDimens {
    /** 标本画布高度。 */
    val CanvasHeight: Dp = 340.dp

    /** 标本 hero 卡高（336pt 的紧凑标本位）。 */
    val HeroHeight: Dp = 168.dp

    /** 标本 eyebrow 字号（11sp 700 +1.4）。 */
    val EyebrowSize: TextUnit = 11.sp

    /** 标本 display 字号（38sp 800 −0.8 的紧凑标本位）。 */
    val DisplaySize: TextUnit = 26.sp

    /** 标本 figure 字号（56sp 800 的紧凑标本位）。 */
    val FigureSize: TextUnit = 40.sp

    /** 标本 figure 单位字号（18sp 700，§3「unit 18pt 700」）。 */
    val UnitSize: TextUnit = 18.sp

    /** 标本周图高。 */
    val WeekChartHeight: Dp = 56.dp

    /** 标本琥珀药丸宽（非全宽标本位）。 */
    val PillWidth: Dp = 132.dp
}

/**
 * @Preview 注解背景色常量（注解参数须编译期常量 —— 令牌层唯一持有点）。
 */
object EmberRibbonPreviewConsts {
    /** 深色画布底（= Canvas #0C0807，设计档）。 */
    const val CANVAS_BG: Long = 0xFF0C0807L

    /** 浅色画布底（= DayColors.Canvas #FAF3EB，派生档）。 */
    const val DAY_BG: Long = 0xFFFAF3EBL
}

/**
 * 形状阶梯（风格卡 rounded 原值 pt→dp）：extraSmall=14（列表行封面 /
 * 行内小控件）、small=18（tile）、medium=20（mini player）、large=22
 *（统计 tile —— [com.abyss.tools.core.designsystem.component.AbyssCard]
 * 默认消费位）、largeIncreased=30（卡）、extraLarge=34（hero）、
 * extraLargeIncreased=34（hero 同位）、extraExtraLarge=48（极少数 hero
 * 时刻）；胶囊标签直接 CircleShape/Pill（`full` 为 Shapes 只读属性
 * 保持 Circle）。
 */
val EmberRibbonShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(EmberRibbonDimens.TileRadius),
    medium = RoundedCornerShape(EmberRibbonDimens.MiniPlayerRadius),
    large = RoundedCornerShape(EmberRibbonDimens.StatTileRadius),
    largeIncreased = RoundedCornerShape(EmberRibbonDimens.CardRadius),
    extraLarge = RoundedCornerShape(EmberRibbonDimens.HeroRadius),
    extraLargeIncreased = RoundedCornerShape(EmberRibbonDimens.HeroRadius),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

/**
 * 排版阶梯（风格卡 typography 角色表 pt→sp 映射；行高 = 字号 × 卡内
 * lineHeight；负字距随重字号位）。
 *
 * 层级要点（§3）：单一圆体字族；「有名字的用 800，描述性的用 500–600」
 *（anything named → 800，anything described → 500-600）；全大写仅
 * eyebrow；时间与百分比用等宽数字位。figure 恒与 18pt/700 单位位成组
 *（§3「The one big stat numeral; unit 18pt 700」）。
 *
 * M3 槽位映射说明：本卡角色表无 figure-small / card-title / body 位
 *（对照 Posy Laurel 卡）——displayMedium 复用 display 38 同位、
 * headlineMedium 复用 section 21 同位、bodyLarge 由 meta 族放大位
 * 15/500 承担（派生位，spec §3 登记），其余槽位逐字原值。
 */
val EmberRibbonTypography: Typography = Typography(
    // figure 56pt/800/−1.6 × 1.0 —— 每屏唯一大数字（金）+ 18pt/700 单位
    displayLarge = TextStyle(
        fontFamily = EmberRibbonDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 56.sp,
        lineHeight = 56.sp,
        letterSpacing = (-1.6).sp,
    ),
    // display 38pt/800/−0.8 × 1.08 同位复用（本卡无 figure-small 位）
    displayMedium = TextStyle(
        fontFamily = EmberRibbonDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 38.sp,
        lineHeight = 41.sp,
        letterSpacing = (-0.8).sp,
    ),
    // display 38pt/800/−0.8 × 1.08 —— hero 卡标题（缎带场上）
    displaySmall = TextStyle(
        fontFamily = EmberRibbonDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 38.sp,
        lineHeight = 41.sp,
        letterSpacing = (-0.8).sp,
    ),
    // title 26pt/800/−0.5 × 1.1 —— 屏标题 / 播放曲目
    headlineLarge = TextStyle(
        fontFamily = EmberRibbonDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.5).sp,
    ),
    // section 21pt/800 × 1.15 同位复用（本卡无 card-title 位）
    headlineMedium = TextStyle(
        fontFamily = EmberRibbonDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 21.sp,
        lineHeight = 24.sp,
    ),
    // section 21pt/800 × 1.15 —— 区块头
    headlineSmall = TextStyle(
        fontFamily = EmberRibbonDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 21.sp,
        lineHeight = 24.sp,
    ),
    // row-title 15.5pt/700 × 1.2 —— 库行 / tile / mini player
    titleMedium = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 15.5.sp,
        lineHeight = 19.sp,
    ),
    // row-title 小号位 14pt/700
    titleSmall = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 17.sp,
    ),
    // body 15pt/500 × 1.35 —— 段落（meta 族放大位，派生）
    bodyLarge = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    // chip 13.5pt/700 × 1.0 —— 筛选 chip 标签
    bodyMedium = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp,
        lineHeight = 14.sp,
    ),
    // meta 12.5pt/500 × 1.3 —— 副标题 / 计数 / 时间戳
    bodySmall = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
    ),
    // button 16pt/700 × 1.0 —— 琥珀药丸暖黑标签（M3 Button 缺省消费位）
    labelLarge = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 16.sp,
    ),
    // chip 13.5pt/700 —— 徽章 / 标签位
    labelMedium = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp,
        lineHeight = 14.sp,
    ),
    // eyebrow 11pt/700/+1.4 × 1.0 —— 全大写眉标（唯一全大写位）
    labelSmall = TextStyle(
        fontFamily = EmberRibbonTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 11.sp,
        letterSpacing = 1.4.sp,
    ),
)

/**
 * ARC-018 D-4：Ember Ribbon 主题档开关的 CompositionLocal —— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入，组件层
 *（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）据此换余烬缎带观感，业务页
 * 零感知。动态（compositionOf）：设置页切换开关时整棵树即时重组
 *（与 [com.abyss.tools.core.designsystem.theme.posylaurel.
 * LocalPosyLaurelTheme] 五档同构）。
 */
val LocalEmberRibbonTheme = compositionLocalOf { false }
