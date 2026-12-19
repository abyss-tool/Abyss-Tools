package com.abyss.tools.core.designsystem.theme.tidelamp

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
 *  ARC-020 · Tide Lamp 潮灯主题档 —— 统一设计令牌层
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：本文件 + DESIGN.md（仓库根，stringers.io《Tide Lamp》
 * 风格卡逐字镜像；前档 Ivory Tide 卡归档于 docs/design-cards/
 * ivory-tide.md）。Color / Dimens / Typography / Shape 四类令牌齐备，
 * 主题装配（Theme.kt）、组件分支（glass / component 包）与设置页预览
 * 全部从本层取值 —— ui_token_lint T1 的合法调色板定义层。
 *
 * 单位映射（风格卡首节）：iOS 1px = 1pt，参考机 iPhone 17 Pro 402pt
 * 宽；本仓按 **1pt ≈ 1dp** 逐字映射（402pt ≈ 主流 393~411dp Android
 * 机，误差 <2.5%）。字号 pt→sp 同比映射；行高 = 字号 × 卡内 lineHeight。
 *
 * 风格定位（风格卡 §1）：「浅水黄昏的家庭睡前伴侣」—— 每屏同一垂直
 * 渐变画布（海玻璃水色 #B2E4EB → 泡沫白 #F6FCFB，永不平白）；器物
 * 一律奶油 #FBFBF0 实底 + 1.2pt 海玻璃描边 #7CC5D2、零投影（描边而
 * 非高度分离器物与水）；排版单族圆几何无衬线、深青墨字（系统无黑
 * 无灰）；两块饱和色说话 —— 青蓝 #1E8FA8（进度 / 选中 / 唯一 hero）
 * + 黄油 #F4DC7A（唯一暖音：主操作板钮 / 今日标记）；粗壮顶铬
 *（34pt 白返回圆 + 20pt 药丸进度）；板钮 56pt / 10pt 圆角刻意比方卡
 * 更方；选中态反转青底白字 + 黄油数字徽章。
 *
 * Android 化裁决（相对 iOS 原值的标注，spec §2 登记）：
 *  - 字族：SF Pro Rounded → Baloo 2（本仓 res/font 已持有 OFL-1.1
 *    静态 600/700 档 —— 圆厚 Display 字族与「rounded geometric sans」
 *    同构，见 TideLampFonts.kt，零新字体资产）；
 *  - iOS「pill 9999px」→ PillShape（50% 全圆角）与 CircleShape 等价；
 *  - 等宽数字位（.monospacedDigit()）→ 消费点 FontFeatureSettings
 *    "tnum"（本层不持有，数据位登记）；
 *  - 描边 1.2pt → 1.2dp（Compose BorderStroke 接受小数 dp，逐字映射）；
 *  - 底栏软投影 ink 10% / r16 / y8 → tideLampTabBarShadow 修饰符
 *    （DrawScope + BlurMaskFilter 表达，Decor 层持有）。
 */

/**
 * 浅色档色板（设计档 —— 风格卡 colors.light 原值）。
 *
 * 语义：CanvasTop/Mid/Bottom=垂直渐变画布三停（每屏同一渐变，永不平
 * 白）；Surface=奶油卡面（卡 / 行 / chip / 底栏）；SurfaceWarm=暖奶油
 *（次级垫面）；Well=井位（图标片 / 环与柱轨道）；Outline=1.2pt 海玻璃
 * 描边（全部奶油器物 —— 描边分离而非投影）；Track=未填充进度 / 未选
 * 页点；Ink=深青墨（标题 / 行标题 / 板钮标签 / 数字）；Text=正文描述
 * / 眉题日期；Secondary=行详情 / 轴标 / 未选 tab；Primary=青蓝品牌
 * 实心（进度填充 / 选中行 / hero 块）；Butter=黄油（唯一暖音 —— 主
 * 操作板钮 / 今日柱 / 连胜药丸）；ButterDeep=黄油深（今日柱描边）；
 * OnPrimary=青蓝上白字（≥16pt semibold 限定，风格卡 §2 对比纪律）。
 */
object TideLampColors {
    /** 渐变画布顶（状态栏位海玻璃水色，风格卡 light.canvas-top）。 */
    val CanvasTop = Color(0xFFB2E4EB)

    /** 渐变画布中段。 */
    val CanvasMid = Color(0xFFD3F0F2)

    /** 渐变画布底（home indicator 位泡沫白）。 */
    val CanvasBottom = Color(0xFFF6FCFB)

    /** 奶油卡面：卡 / 行 / chip / 底栏（风格卡 light.surface）。 */
    val Surface = Color(0xFFFBFBF0)

    /** 暖奶油垫面（风格卡 light.surface-warm）。 */
    val SurfaceWarm = Color(0xFFF8F7DF)

    /** 卡面阶梯最低档（纯白 —— 最高抬升位）。 */
    val SurfaceHighest = Color(0xFFFFFFFF)

    /** 卡面阶梯低档。 */
    val SurfaceLow = Color(0xFFFDFDF6)

    /** 卡面阶梯高档。 */
    val SurfaceHigh = Color(0xFFF8F7DF)

    /** 卡面阶梯最高档（暖奶油加深一档）。 */
    val SurfaceDeepest = Color(0xFFF4F3D6)

    /** 井位：图标片 / 环与柱轨道（风格卡 light.well）。 */
    val Well = Color(0xFFD3F0F2)

    /** 1.2pt 海玻璃描边：全部奶油器物（风格卡 light.outline）。 */
    val Outline = Color(0xFF7CC5D2)

    /** 未填充进度 / 未选页点（风格卡 light.track）。 */
    val Track = Color(0xFF9AD3DC)

    /** 深青墨：标题 / 行标题 / 板钮标签 / 数字（on Surface 7.4:1 ——
     * 风格卡 §2 对比原值；on Butter 5.6:1）。 */
    val Ink = Color(0xFF0A5B70)

    /** 正文描述 / 眉题日期 /「2 of 4 done」。 */
    val Text = Color(0xFF14748B)

    /** 行详情 / 轴标 / 未选 tab 标签 / 脚注。 */
    val Secondary = Color(0xFF4F8C9A)

    /** 青蓝品牌实心：进度填充 / 完成✓ / 柱 / 选中行 / 每屏至多一块
     * hero（on 白 3.8:1 —— 仅 ≥16pt semibold 以上使用白字）。 */
    val Primary = Color(0xFF1E8FA8)

    /** 青蓝深档。 */
    val PrimaryDeep = Color(0xFF14748B)

    /** 黄油：唯一暖音 —— 主操作板钮 / 今日柱 / 连胜药丸 / hero 上一
     * 枚 tag（永不作奶油上的文字色，永不作卡面填充）。 */
    val Butter = Color(0xFFF4DC7A)

    /** 黄油深：今日柱描边。 */
    val ButterDeep = Color(0xFFE7C64A)

    /** 青蓝上的字形：白（风格卡 light.on-primary）。 */
    val OnPrimary = Color(0xFFFFFFFF)

    /** 禁用不透明度：45%（风格卡 §6 Disabled「45% opacity, same
     * colours」—— 色相同、透明度降，不换色）。 */
    const val DisabledOpacity: Float = 0.45f

    /** 进度轨道不透明度：track 75%（风格卡 §4 Progress chrome
     *「capsule track #9AD3DC 75%」）。 */
    const val TrackOpacity: Float = 0.75f

    // ── 插画语汇（风格卡 §6 Illustration —— Canvas 专用渐变带）──────

    /** 插画浪带最浅档（3–4 条正弦浪带的顶带，§6「from #8FD3DD」）。 */
    val WaveCrest = Color(0xFF8FD3DD)

    /** 插画浪带最深档（§6「down to #14748B」）。 */
    val WaveDeep = Color(0xFF14748B)

    /** 灯塔灯室：黄油灯 + 线性渐变光束的灯光源色。 */
    val LampGlow = Color(0xFFF4DC7A)
}

/**
 * 深色档色板（风格卡 colors.dark 原生给定 —— 深水夜潮：渐变三停转
 * 深青、奶油卡面转深青面、墨字转泡沫白；黄油两值不变〔暖音跨档恒定〕、
 * 青蓝提亮保对比）。
 */
object TideLampNightColors {
    /** 渐变画布顶。 */
    val CanvasTop = Color(0xFF0B3A47)

    /** 渐变画布中段。 */
    val CanvasMid = Color(0xFF0A2F3A)

    /** 渐变画布底。 */
    val CanvasBottom = Color(0xFF08252E)

    /** 深青卡面（风格卡 dark.surface）。 */
    val Surface = Color(0xFF103F4C)

    /** 暖垫面（风格卡 dark.surface-warm）。 */
    val SurfaceWarm = Color(0xFF16454F)

    /** 卡面阶梯最低档。 */
    val SurfaceHighest = Color(0xFF0C333E)

    /** 卡面阶梯低档。 */
    val SurfaceLow = Color(0xFF0E3A47)

    /** 卡面阶梯高档。 */
    val SurfaceHigh = Color(0xFF16454F)

    /** 卡面阶梯最高档。 */
    val SurfaceDeepest = Color(0xFF1B4C57)

    /** 井位（风格卡 dark.well）。 */
    val Well = Color(0xFF14505F)

    /** 1.2pt 描边（风格卡 dark.outline）。 */
    val Outline = Color(0xFF2E7F90)

    /** 未填充进度（风格卡 dark.track）。 */
    val Track = Color(0xFF1F6474)

    /** 泡沫白墨：标题 / 正文（风格卡 dark.ink —— 深档字色反转）。 */
    val Ink = Color(0xFFE6F7F8)

    /** 正文描述（风格卡 dark.text）。 */
    val Text = Color(0xFFBFE6EA)

    /** 行详情 / 未选 tab（风格卡 dark.secondary）。 */
    val Secondary = Color(0xFF7FB6C0)

    /** 青蓝提亮（风格卡 dark.primary —— 深底保对比）。 */
    val Primary = Color(0xFF3FB3CB)

    /** 青蓝深档（风格卡 dark.primary-deep）。 */
    val PrimaryDeep = Color(0xFF2B9DB4)

    /** 黄油：跨档恒定（风格卡 dark.butter 同值）。 */
    val Butter = Color(0xFFF4DC7A)

    /** 黄油深：跨档恒定。 */
    val ButterDeep = Color(0xFFE7C64A)

    /** 青蓝上的字形：深墨（风格卡 dark.on-primary #06313B）。 */
    val OnPrimary = Color(0xFF06313B)

    /** 深档浪带最浅档（色相随深档转暗）。 */
    val WaveCrest = Color(0xFF2E7F90)

    /** 深档浪带最深档。 */
    val WaveDeep = Color(0xFF08252E)
}

/**
 * 尺寸令牌（风格卡 front matter spacing / rounded / §4~§6 原值，pt→dp）。
 */
object TideLampDimens {
    /** 屏幕边距（20pt，风格卡 spacing.margin）。 */
    val PageMargin: Dp = 20.dp

    /** 卡内距（16pt，spacing.card-padding）。 */
    val CardPadding: Dp = 16.dp

    /** 卡圆角（14pt，rounded.card）。 */
    val CardRadius: Dp = 14.dp

    /** hero 圆角（20pt，rounded.hero）。 */
    val HeroRadius: Dp = 20.dp

    /** 板钮圆角（10pt，rounded.button —— 刻意比卡更方）。 */
    val ButtonRadius: Dp = 10.dp

    /** 行高（60pt，spacing.row-height —— 会话行）。 */
    val RowHeight: Dp = 60.dp

    /** 行间距（10pt，spacing.row-gap）。 */
    val RowGap: Dp = 10.dp

    /** 区块间距（22pt，spacing.section-gap）。 */
    val SectionGap: Dp = 22.dp

    /** 板钮高（56pt，spacing.button-height）。 */
    val ButtonHeight: Dp = 56.dp

    /** 药丸进度条高（20pt，spacing.progress-height）。 */
    val ProgressHeight: Dp = 20.dp

    /** 白返回圆直径（34pt，spacing.back-button）。 */
    val BackButton: Dp = 34.dp

    /** 返回圆粗体青蓝 chevron 字形（13pt，§4 Progress chrome）。 */
    val BackChevronGlyph: Dp = 13.dp

    /** 返回圆与进度条间距（10pt gap）。 */
    val ProgressChromeGap: Dp = 10.dp

    /** 进度填充最小宽（20pt，§4「minimum 20pt wide」）。 */
    val ProgressFillMin: Dp = 20.dp

    /** 井位图标片边长（38pt，§4 Session row）。 */
    val IconTile: Dp = 38.dp

    /** 图标片圆角（10pt，rounded.icon-tile）。 */
    val IconTileRadius: Dp = 10.dp

    /** 图标片内字形（15pt teal glyph）。 */
    val TileGlyph: Dp = 15.dp

    /** 行内距（12pt padding，§4 Session row）。 */
    val RowPadding: Dp = 12.dp

    /** 尾部青蓝完成✓圆片（24pt check disc）。 */
    val CheckDisc: Dp = 24.dp

    /** 选中步进行高（58pt，§4 Step row）。 */
    val StepRowHeight: Dp = 58.dp

    /** 选中行黄油数字圆片（30pt number disc）。 */
    val NumberDisc: Dp = 30.dp

    /** hero 卡高（204pt，§4 Featured card）。 */
    val HeroHeight: Dp = 204.dp

    /** 板钮前导字形（14pt leading glyph）。 */
    val ButtonGlyph: Dp = 14.dp

    /** 图表柱宽（26pt，§6 Bars）。 */
    val BarWidth: Dp = 26.dp

    /** 图表柱圆角（8pt radius）。 */
    val BarRadius: Dp = 8.dp

    /** 未来日虚线柱宽（22pt dashed stubs）。 */
    val UpcomingBarWidth: Dp = 22.dp

    /** 环形进度直径（64pt，§6 Ring）。 */
    val RingSize: Dp = 64.dp

    /** 环形进度描边（10pt stroke，round cap）。 */
    val RingStroke: Dp = 10.dp

    /** 底栏内距（6pt inner padding，§4 Tab bar）。 */
    val TabBarInnerPadding: Dp = 6.dp

    /** 选中 tab 瓷片圆角（14pt-radius tile）。 */
    val SelectedTileRadius: Dp = 14.dp

    /** 标题块距安全区（8pt，§5）。 */
    val TitleTopGap: Dp = 8.dp

    /** 眉题 chips 距标题（16pt，§5）。 */
    val ChipsGap: Dp = 16.dp

    /** hero 块距 chips（18pt，§5）。 */
    val HeroGap: Dp = 18.dp

    /** 区块头与内容间距（12pt，§5）。 */
    val SectionToContent: Dp = 12.dp

    /** 底锚主按钮距安全区（6pt，§5）。 */
    val ButtonBottomGap: Dp = 6.dp

    /** 底栏图标固定槽高（24dp —— 四 tab 标签共享同一基线，镜像前档）。 */
    val TabGlyphSlot: Dp = 24.dp

    /** 底栏内容高（64dp，镜像前档 TabBarContentHeight）。 */
    val TabBarContentHeight: Dp = 64.dp

    /** 描边宽（1.2pt —— 风格卡 §1「1.2pt outline」逐字映射）。 */
    val OutlineWidth: Dp = 1.2.dp

    /** 按压缩放（0.98，§6 Pressed「scale 0.98, no colour change」）。 */
    const val PressScale: Float = 0.98f

    /** 按压弹性（spring stiffness —— scale 0.98 的回弹物理）。 */
    const val PressSpringStiffness: Int = 600

    /** 底栏软投影模糊半径（r16，§4 Tab bar「ink 10% / r16 / y8」）。 */
    val TabBarShadowBlur: Dp = 16.dp

    /** 底栏软投影纵偏移（y8）。 */
    val TabBarShadowOffsetY: Dp = 8.dp
}

/**
 * 药丸形状（pill 9999px 的等比映射 —— 50% 全圆角）。
 */
val TideLampPillShape: RoundedCornerShape = RoundedCornerShape(50)

/**
 * 标本预览专用尺寸（设置页主题卡内嵌标本 / @Preview 样张 —— 持有于
 * 令牌层，与前档 PreviewDimens 同构）。
 */
object TideLampPreviewDimens {
    /** 标本画布高度。 */
    val CanvasHeight: Dp = 340.dp

    /** 标本标题字号（28sp 全尺寸 —— 签名位不缩水）。 */
    val TitleSize: TextUnit = 28.sp

    /** 标本浪带区高。 */
    val WavesHeight: Dp = 96.dp

    /** 标本图表高。 */
    val BarsHeight: Dp = 72.dp
}

/**
 * @Preview 注解背景色常量（注解参数须编译期常量 —— 令牌层唯一持有点）。
 */
object TideLampPreviewConsts {
    /** 浅色画布底（= CanvasMid #D3F0F2，设计档）。 */
    const val LIGHT_BG: Long = 0xFFD3F0F2L

    /** 深色画布底（= NightColors.CanvasMid #0A2F3A）。 */
    const val DARK_BG: Long = 0xFF0A2F3AL
}

/**
 * 形状阶梯（风格卡 rounded 原值 pt→dp）：card 14 / hero 20 / tab-bar
 * 20 / icon-tile 10 / button 10（板钮刻意比方卡更方的 10pt 角是风格
 * 本体，§7 Don't「Don't round the slab button into a capsule」）；
 * extraSmall = 10（图标片 / 小控件）、small = 10（板钮档）、medium =
 * 14（卡）、large = 14（卡 / 行 —— AbyssCard / ListRowCard 消费位）、
 * largeIncreased / extraLarge = 20（hero / 底栏）、胶囊与圆 = PillShape /
 * CircleShape（9999px 映射，`full` 为 Shapes 只读属性保持 Circle）。
 */
val TideLampShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(TideLampDimens.IconTileRadius),
    small = RoundedCornerShape(TideLampDimens.ButtonRadius),
    medium = RoundedCornerShape(TideLampDimens.CardRadius),
    large = RoundedCornerShape(TideLampDimens.CardRadius),
    largeIncreased = RoundedCornerShape(TideLampDimens.HeroRadius),
    extraLarge = RoundedCornerShape(TideLampDimens.HeroRadius),
    extraLargeIncreased = RoundedCornerShape(TideLampDimens.HeroRadius),
    extraExtraLarge = RoundedCornerShape(TideLampDimens.HeroRadius),
)

/**
 * 排版阶梯（风格卡 typography 角色表 pt→sp 映射；行高 = 字号 × 卡内
 * lineHeight；单族 Baloo 2 —— 字重做层级，Medium 是最轻字重〔§3
 *「Medium (500) is the lightest weight」〕，恒 sentence case 无全大写）。
 *
 * 层级要点（§3 表）：display 32/700/−0.6、title 28/700/−0.5、figure
 * 46/700/−1.0、card-title 25/700/−0.4、section 19/700、row-title
 * 16/600、body 15/500（行距 +3）、button 17/700、meta 13/500、
 * tab 11/500。
 *
 * M3 槽位映射说明：displayLarge = display（封面语，居中两行）；figure
 * 46/700 落 headlineLarge（连胜大数字位）；SectionHeader 消费位 =
 * titleMedium（= section 19/700）；labelLarge = button 17/700（板钮
 * 标签）；labelSmall = tab 11/500（底栏 tab 字面）。
 */
val TideLampTypography: Typography = Typography(
    // display 32pt/700/−0.6 × 1.12 —— 封面陈述句
    displayLarge = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
    ),
    // title 28pt/700/−0.5 × 1.15 —— 屏幕标题（左对齐）
    displayMedium = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
    ),
    // card-title 25pt/700/−0.4 × 1.15 —— hero 卡白标题位
    displaySmall = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 25.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.4).sp,
    ),
    // figure 46pt/700/−1.0 × 1.0 —— 青底连胜大数字
    headlineLarge = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 46.sp,
        lineHeight = 46.sp,
        letterSpacing = (-1.0).sp,
    ),
    // card-title 25pt/700/−0.4 —— 卡标题
    headlineMedium = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 25.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.4).sp,
    ),
    // section 19pt/700 × 1.2 —— 区块头
    headlineSmall = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 23.sp,
    ),
    // section 同位（titleLarge 大卡标题复用）
    titleLarge = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 23.sp,
    ),
    // section 19pt/700 —— SectionHeader 消费位（区块头）
    titleMedium = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 23.sp,
    ),
    // row-title 16pt/600 × 1.25 —— 会话 / 步进行标题
    titleSmall = TextStyle(
        fontFamily = TideLampTextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
    ),
    // body 16pt/500 × 1.4 —— 描述段（行距 +3 ≈ 1.4 倍）
    bodyLarge = TextStyle(
        fontFamily = TideLampTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    // body 15pt/500 × 1.4 —— 描述段
    bodyMedium = TextStyle(
        fontFamily = TideLampTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    // meta 13pt/500 × 1.3 —— 细节 / 眉题 / chip
    bodySmall = TextStyle(
        fontFamily = TideLampTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // button 17pt/700 × 1.0 —— 板钮标签
    labelLarge = TextStyle(
        fontFamily = TideLampDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 17.sp,
    ),
    // meta 13pt/500 —— 行详情 / 轴标
    labelMedium = TextStyle(
        fontFamily = TideLampTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // tab 11pt/500 × 1.0 —— 底栏 tab 字面
    labelSmall = TextStyle(
        fontFamily = TideLampTextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 11.sp,
    ),
)

/**
 * ARC-020 D-4：Tide Lamp 主题档开关的 CompositionLocal —— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入，组件层
 *（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）据此换潮灯观感，业务页零感知。
 * 动态（compositionOf）：设置页切换开关时整棵树即时重组（与前七档
 * Local*Theme 同构）。
 */
val LocalTideLampTheme = compositionLocalOf { false }
