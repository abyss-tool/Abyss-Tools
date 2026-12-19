package com.abyss.tools.core.designsystem.theme.posylaurel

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
 *  ARC-017 · Posy Laurel 花环月桂主题档 —— 统一设计令牌层
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：本文件 + DESIGN.md（仓库根，stringers.io《Posy Laurel》
 * 风格卡逐字镜像；前档 Tuft Tally 卡归档于 docs/design-cards/
 * tuft-tally.md）。Color / Dimens / Typography / Shape 四类令牌齐备，
 * 主题装配（Theme.kt）、组件分支（glass / component 包）与设置页预览
 * 全部从本层取值 —— ui_token_lint T1 的合法调色板定义层。
 *
 * 单位映射（风格卡首节）：iOS 1px = 1pt，参考机 iPhone 17 Pro 402pt
 * 宽；本仓按 **1pt ≈ 1dp** 逐字映射（402pt ≈ 主流 393~411dp Android
 * 机，误差 <2.5%）。字号 pt→sp 同比映射。
 *
 * 风格定位（风格卡 §1）：「一张碰巧是 App 的祝贺卡」—— 冷调米白画布
 * + 白色日光放射（读作光而非图案）+ 无描边白卡 + 每屏唯一珊瑚粉主操
 * 作与大数字 + 淡粉描边月桂对 + 扇贝形家族（向阳吉祥物 / 丁香坐垫 /
 * 徽章勾选）+ 一条环游红丝带。浅色档为设计档，深色档为派生回落档。
 *
 * Android 化修正（仅两处，对齐 ARC-016 Tuft Tally 深色档 Flame 提亮
 * 的同款纪律 —— 风格卡原值差 WCAG 线时收一档，spec §2 记录实测值）：
 *  - [PosyLaurelColors.CoralAction] #E9576B：主按钮底。原值 Coral
 *    #FF8796 白字仅 2.29:1（<3:1 大字线），修正后 3.48:1；
 *  - [PosyLaurelColors.CoralDeep] #CE3D55：白底文字位（kicker / 选中
 *    tab / 内联动词）。原值 #F4667A on white 仅 2.99:1（<4.5:1 小字
 *    线），修正后 4.75:1。深色档 #FF9BA8 on surface 8.11:1 原值保留。
 *  - [PosyLaurelColors.SunnyInk] #8F6000：sunny 徽章文字。原值
 *    #B07A00 on SunnySoft 3.32:1，修正后 4.87:1。
 */

/**
 * 浅色档色板（风格卡 colors.light 原值 + 上述三处 Android 化修正）。
 *
 * 语义：Ink=墨（标题 / 数值 / 行标题 / 吉祥物眼与笑弧）；Secondary=
 * 次级文字（正文 / 单位 / 卡说明）；Tertiary=三级（轴标 / 未选 tab /
 * chevron / 未记录日字母）；Coral=动作与成就色（按钮 / hero 数字 /
 * 选中日签 / 进度填充 —— 其上恒白字）；CoralDeep=白底上的珊瑚文字；
 * CoralSoft=徽章标签底；Laurel=月桂描边淡粉；Ribbon=丝带与通知点
 *（唯一饱和红，风格卡 §2「Nothing else」）；Lilac/LilacSoft=丁香
 * 坐垫 / hero 卡底 / 健康区间带（其上文字用 Plum，禁珊瑚字）；Plum=
 * 丁香上的文字 / 水化圆环 / 阴影 tint；Sunny/SunnySoft/SunnyInk=
 * 吉祥物 / 今日柱 / 徽章三件套。
 */
object PosyLaurelColors {
    /** 墨：标题 / 数值 / 行标题 / 吉祥物眼睛与笑弧（on Surface 16.7:1）。 */
    val Ink = Color(0xFF1F1D24)

    /** 冷调米白画布：浅色档唯一屏幕底。 */
    val Canvas = Color(0xFFF4F3F6)

    /** 白卡面：无描边白卡 / 底栏 / 白色底部 sheet（靠填充分离，§7 禁描边）。 */
    val Surface = Color(0xFFFFFFFF)

    /** 次级文字：正文 / 单位 / 卡说明（on Surface 5.1:1）。 */
    val Secondary = Color(0xFF6F6C78)

    /** 三级文字：轴标 / 未选 tab / chevron / 未记录日字母（非激活语义）。 */
    val Tertiary = Color(0xFFA9A6B2)

    /** 发丝线：卡内分隔 / 网格线（风格卡 §6 line chart hairline gridlines）。 */
    val Hairline = Color(0xFFE7E5EC)

    /** 珊瑚粉（风格卡原值）：hero 数字 / 选中日签 / 进度填充 / 图表线。 */
    val Coral = Color(0xFFFF8796)

    /** 主操作底（Android 化修正 #FF8796→#E9576B）：每屏唯一全宽按钮
     * 填充，其上恒白字（17/600，3.48:1 ≥ 3:1 大字线）。 */
    val CoralAction = Color(0xFFE9576B)

    /** 白底珊瑚文字（Android 化修正 #F4667A→#CE3D55）：kicker / 选中
     * tab / 内联动词（on Surface 4.75:1 ≥ 4.5:1 小字线）。 */
    val CoralDeep = Color(0xFFCE3D55)

    /** 珊瑚软底：徽章 / 标签底 / 困倦吉祥物。 */
    val CoralSoft = Color(0xFFFFE4E8)

    /** 月桂粉：月桂枝描边（装饰性图形，对比度不作文字要求）。 */
    val Laurel = Color(0xFFFFC6CE)

    /** 丝带红：环游丝带描边 + 11pt 通知点，别无他用（§2「Nothing
     * else」—— 禁用于按钮 / 文字 / 图表）。 */
    val Ribbon = Color(0xFFF0525C)

    /** 丁香：坐垫扇贝 / hero 卡底 / 健康区间带。 */
    val Lilac = Color(0xFFD9D0F3)

    /** 丁香软底：hero 卡 / 详情 hero 背景的浅化位。 */
    val LilacSoft = Color(0xFFEFEBFA)

    /** 李紫：丁香上的文字 / 水化圆环 / 小芽点缀 / 阴影 tint（on Lilac
     * 6.4:1、on LilacSoft 8.1:1 —— §2「Never coral text on lilac;
     * use plum」）。 */
    val Plum = Color(0xFF4B4066)

    /** 向阳黄：吉祥物主体 / 今日柱 / 睡眠与社区徽章底。 */
    val Sunny = Color(0xFFFFC53D)

    /** 向阳软底：徽章底浅化位。 */
    val SunnySoft = Color(0xFFFFF1CC)

    /** 向阳墨（Android 化修正 #B07A00→#8F6000）：sunny 徽章文字
     *（on SunnySoft 4.87:1）。 */
    val SunnyInk = Color(0xFF8F6000)

    /** 珊瑚面上的文字（on-coral 恒白，风格卡 §4 Coral button）。 */
    val OnCoral = Color(0xFFFFFFFF)

    /** 卡片阴影 tint：plum 5% / r16 / y6（风格卡 §4 Cards —— 表面靠
     * 填充 + 极淡紫影分离，§7 禁描边与发丝边框）。 */
    val ShadowTint = Plum
}

/**
 * 深色档色板（风格卡 colors.dark 原值 —— 本风格卡原生给定整套深色伴
 * 生档，与 Tuft Tally 同源、与 Stompbox 的 Light-only 推导不同源）。
 *
 * 关键翻转：ink 翻亮（深色档「墨」= #F5F3F8 浅色剪影）；coral-deep
 * 派生档提亮为 #FF9BA8（on surface 8.11:1，替代浅色档修正深值的角色）；
 * plum 翻丁香亮色（丁香上的文字在深色档为浅紫）；按钮底沿用
 * [PosyLaurelColors.CoralAction]（on 深画布 5.2:1 高可见）。
 */
object PosyLaurelNightColors {
    /** 深色画布。 */
    val Canvas = Color(0xFF17151C)

    /** 深色卡面。 */
    val Surface = Color(0xFF221F29)

    /** 深色档 ink = 亮白紫（标题 / 数值 / 行标题的夜间形态）。 */
    val Ink = Color(0xFFF5F3F8)

    /** 深色档次级文字（on Surface 6.4:1）。 */
    val Secondary = Color(0xFFA5A1AF)

    /** 深色档三级文字（未选 tab / 轴标，非激活语义）。 */
    val Tertiary = Color(0xFF6E6A79)

    /** 深色档发丝线。 */
    val Hairline = Color(0xFF322E3B)

    /** 深色档珊瑚（hero 数字 / 选中日签 —— 风格卡原值）。 */
    val Coral = Color(0xFFFF8796)

    /** 深色档白底珊瑚文字（风格卡 dark 原值，on Surface 8.11:1）。 */
    val CoralDeep = Color(0xFFFF9BA8)

    /** 深色档珊瑚软底。 */
    val CoralSoft = Color(0xFF4A2A31)

    /** 深色档月桂粉（低亮度剪影）。 */
    val Laurel = Color(0xFF6B3D45)

    /** 丝带红（深色档不变）。 */
    val Ribbon = Color(0xFFF0525C)

    /** 深色档丁香。 */
    val Lilac = Color(0xFF5A4F7E)

    /** 深色档丁香软底。 */
    val LilacSoft = Color(0xFF2C2740)

    /** 深色档 plum = 丁香亮色（丁香上的文字翻浅紫剪影，on LilacSoft
     * 9.7:1）。 */
    val Plum = Color(0xFFD9D0F3)

    /** 深色档向阳黄（不变）。 */
    val Sunny = Color(0xFFFFC53D)

    /** 深色档向阳软底。 */
    val SunnySoft = Color(0xFF423616)

    /** 深色档向阳墨 = 亮黄（on SunnySoft 8.7:1）。 */
    val SunnyInk = Color(0xFFFFD877)
}

/**
 * 尺寸令牌（风格卡 front matter spacing / rounded / §4~§6 原值，pt→dp）。
 */
object PosyLaurelDimens {
    /** 屏幕边距（20pt）。 */
    val Margin: Dp = 20.dp

    /** 卡内距（18pt）。 */
    val CardPadding: Dp = 18.dp

    /** 卡间距（12pt）。 */
    val CardGap: Dp = 12.dp

    /** 区块间距（18pt）。 */
    val SectionGap: Dp = 18.dp

    /** 主按钮高度（56pt，风格卡 §4「56pt tall」）。 */
    val ButtonHeight: Dp = 56.dp

    /** 丝带描边宽（15pt，round cap）。 */
    val RibbonWidth: Dp = 15.dp

    /** 月桂描边宽（2.4pt）。 */
    val LaurelStroke: Dp = 2.4.dp

    /** 底栏高度含指示条（84pt）。 */
    val TabHeight: Dp = 84.dp

    /** 底栏内容高度（84pt 含 home indicator 区，内容位取 64）。 */
    val TabBarContentHeight: Dp = 64.dp

    /** 按钮圆角（18pt continuous）。 */
    val ButtonRadius: Dp = 18.dp

    /** 日签圆角（18pt）。 */
    val DayChipRadius: Dp = 18.dp

    /** 小块圆角（24pt —— tile / 行卡）。 */
    val TileRadius: Dp = 24.dp

    /** 统计卡圆角（28pt）。 */
    val CardRadius: Dp = 28.dp

    /** 主视觉卡圆角（32pt）。 */
    val HeroCardRadius: Dp = 32.dp

    /** 底部 sheet 顶圆角（38pt）。 */
    val SheetTopRadius: Dp = 38.dp

    /** 底栏顶圆角（30pt，风格卡 §4 Tab bar）。 */
    val TabBarRadius: Dp = 30.dp

    /** 卡片阴影模糊半径（r16）。 */
    val ShadowBlur: Dp = 16.dp

    /** 卡片阴影 Y 偏移（y6）。 */
    val ShadowOffsetY: Dp = 6.dp

    /** 卡片阴影 alpha（plum 5%）。 */
    const val ShadowAlpha: Float = 0.05f

    /** 进度条高度（10pt capsule，§6）。 */
    val ProgressHeight: Dp = 10.dp

    /** 折线图描边（3.5pt round join，§6）。 */
    val ChartStroke: Dp = 3.5.dp

    /** 圆环描边（11pt round cap，§6）。 */
    val RingStroke: Dp = 11.dp

    /** 吉祥物最小边长（36pt，§4「Minimum size 36pt」）；默认展示位 40。 */
    val MascotSize: Dp = 40.dp

    /** 吉祥物最小边长硬线（36pt）。 */
    val MascotMinSize: Dp = 36.dp

    /** 坐垫扇贝边长（恒大于前方吉祥物，标本位取 96）。 */
    val CushionSize: Dp = 96.dp

    /** 扇贝徽章边长（§4「9 lobes at 28–50pt」，取中值 40）。 */
    val BadgeSize: Dp = 40.dp

    /** 月桂对单枝高度（宽 ≈ 高 × 52%，§4）。 */
    val LaurelHeight: Dp = 64.dp

    /** 通知点直径（11pt，§2 Ribbon「the 11pt notification dot」）。 */
    val Dot: Dp = 11.dp

    /** 底栏图标固定槽高（24pt —— 四 tab 标签共享同一基线，§4）。 */
    val TabGlyphSlot: Dp = 24.dp

    /** sheet 顶内距（30pt top，§4 Bottom sheet）。 */
    val SheetTopPadding: Dp = 30.dp

    /** hero 数字与 caption 的负间距锁扣（§3「negative spacing so they
     * read as one lockup」）。负值只能以 offset 消费 —— padding 拒收负值
     * （v0.12.93 崩溃报告 20261219-234249 实证：padding(top = 负值)
     * 直接 IllegalArgumentException 整进程崩溃）。 */
    val FigureLockupGap: Dp = (-4).dp

    /** 日光放射默认射线数（§1 sunburst rays —— 读作光而非图案）。 */
    const val SunburstRays: Int = 12

    /** 日光放射默认透明度（白 on 米白，一眼即逝）。 */
    const val SunburstAlpha: Float = 0.6f
}

/**
 * 胶囊形状（capsule 9999px 的等比映射 —— 50% 全圆角）。
 */
val PosyLaurelPillShape: RoundedCornerShape = RoundedCornerShape(50)

/**
 * 标本预览专用尺寸（设置页主题卡内嵌标本 / @Preview 样张 —— 持有于
 * 令牌层，与 Tuft Tally PreviewDimens 同构）。
 */
object PosyLaurelPreviewDimens {
    /** 标本画布高度。 */
    val CanvasHeight: Dp = 340.dp

    /** 标本 hero 卡顶部内距。 */
    val HeroTop: Dp = 16.dp

    /** 标本 hero 数字字号（figure-small 44sp）。 */
    val FigureSize: TextUnit = 44.sp

    /** 标本 hero caption 字号（17sp semibold，§3 数字锁扣）。 */
    val CaptionSize: TextUnit = 17.sp

    /** 标本吉祥物边长（40pt 展示位）。 */
    val MascotSize: Dp = 40.dp

    /** 标本坐垫边长。 */
    val CushionSize: Dp = 88.dp

    /** 标本月桂对高度。 */
    val LaurelHeight: Dp = 52.dp

    /** 统计行卡内距。 */
    val RowPadding: Dp = 12.dp

    /** 统计行图标边长。 */
    val RowIconSize: Dp = 22.dp

    /** 标本扇贝徽章边长。 */
    val BadgeSize: Dp = 40.dp
}

/**
 * @Preview 注解背景色常量（注解参数须编译期常量 —— 令牌层唯一持有点）。
 */
object PosyLaurelPreviewConsts {
    /** 浅色画布底（= Canvas #F4F3F6）。 */
    const val CANVAS_BG: Long = 0xFFF4F3F6L

    /** 深色画布底（= NightColors.Canvas #17151C）。 */
    const val NIGHT_BG: Long = 0xFF17151CL
}

/**
 * 形状阶梯（风格卡 rounded 原值 pt→dp）：extraSmall=12（行内小控件）、
 * small=18（按钮 / 日签）、medium=24（tile / 行卡）、large=28（统计卡
 * —— [com.abyss.tools.core.designsystem.component.AbyssCard] 默认消费
 * 位）、largeIncreased=32（hero 卡）、extraLarge=32（hero 同位）、
 * extraLargeIncreased=38（sheet 顶角）、extraExtraLarge=48（极少数
 * hero 时刻）；胶囊标签 / 通知点直接 CircleShape/Pill（`full` 为 Shapes
 * 只读属性保持 Circle）。
 */
val PosyLaurelShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(PosyLaurelDimens.ButtonRadius),
    medium = RoundedCornerShape(PosyLaurelDimens.TileRadius),
    large = RoundedCornerShape(PosyLaurelDimens.CardRadius),
    largeIncreased = RoundedCornerShape(PosyLaurelDimens.HeroCardRadius),
    extraLarge = RoundedCornerShape(PosyLaurelDimens.HeroCardRadius),
    extraLargeIncreased = RoundedCornerShape(PosyLaurelDimens.SheetTopRadius),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

/**
 * 排版阶梯（风格卡 typography 角色表 pt→sp 映射；行高 = 字号 × 卡内
 * lineHeight；负字距随重字号位）。
 *
 * 层级要点（§3）：句式大小写（sentence case，无全大写）；每屏恰一个
 * 数字戴月桂（figure 位）；figure 恒与 17~18pt semibold 墨色 caption
 * 负间距锁扣成组。
 */
val PosyLaurelTypography: Typography = Typography(
    // figure 62pt/800/−1.5 × 1.0 —— 月桂 hero 数字（coral）
    displayLarge = TextStyle(
        fontFamily = PosyLaurelDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 62.sp,
        lineHeight = 62.sp,
        letterSpacing = (-1.5).sp,
    ),
    // figure-small 44pt/800/−1 × 1.0 —— 次级大数字 / 统计数字
    displayMedium = TextStyle(
        fontFamily = PosyLaurelDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 44.sp,
        letterSpacing = (-1).sp,
    ),
    // display 33pt/700/−0.6 × 1.12 —— 封面标题（居中两行）
    displaySmall = TextStyle(
        fontFamily = PosyLaurelDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 33.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.6).sp,
    ),
    // title 28pt/700/−0.5 × 1.15 —— 屏问候 / 详情大标题
    headlineLarge = TextStyle(
        fontFamily = PosyLaurelDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
    ),
    // card-title 24pt/700/−0.4 × 1.18 —— hero 卡陈述句
    headlineMedium = TextStyle(
        fontFamily = PosyLaurelDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
    ),
    // section 20pt/700 × 1.2 —— 区块头（「For you today」位）
    headlineSmall = TextStyle(
        fontFamily = PosyLaurelDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
    ),
    // row-title 16pt/600 × 1.25 —— 行卡 / 清单标题
    titleMedium = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
    ),
    // row-title 小号位 14pt/600
    titleSmall = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    // body 15pt/400 × 1.4 —— 段落（+3pt 额外行距语汇）
    bodyLarge = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp,
    ),
    // body 14pt/400 —— 副行 / 说明
    bodyMedium = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    // meta 13pt/500 × 1.3 —— 时间戳 / 单位 / 图表轴标
    bodySmall = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // button 17pt/600 × 1.0 —— 珊瑚按钮白标签（M3 Button 缺省消费位）
    labelLarge = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 17.sp,
    ),
    // meta 13pt/500 —— 徽章 / 标签位
    labelMedium = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // kicker 12pt/700 × 1.0 —— 行标题上方的 coral-deep 眉标
    labelSmall = TextStyle(
        fontFamily = PosyLaurelTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 12.sp,
    ),
)

/**
 * ARC-017 D-4：Posy Laurel 主题档开关的 CompositionLocal —— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入，组件层
 *（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）据此换花环月桂观感，业务页
 * 零感知。动态（compositionOf）：设置页切换开关时整棵树即时重组
 *（与 [com.abyss.tools.core.designsystem.theme.tufttally.
 * LocalTuftTallyTheme] 四档同构）。
 */
val LocalPosyLaurelTheme = compositionLocalOf { false }
