package com.abyss.tools.core.designsystem.theme.tufttally

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-016 · Tuft Tally 毛线计数主题档 —— 统一设计令牌层
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：本文件 + DESIGN.md（仓库根，stringers.io《Tuft Tally》
 * 风格卡逐字镜像）。Color / Dimens / Typography / Shape 四类令牌齐备，
 * 主题装配（Theme.kt）、组件分支（glass / component 包）与设置页预览
 * 全部从本层取值 —— ui_token_lint T1 的合法调色板定义层。
 *
 * 单位映射（风格卡首节）：iOS 1px = 1pt；本仓按 **1pt ≈ 1dp** 逐字映射
 * （参考机 402pt 宽 ≈ 主流 393~411dp Android 机，误差 <2.5%）。
 * 字号 pt→sp 同比映射；SF Pro Expanded/Rounded 无授权字体，Android 化
 * 调整 = Expanded 用字重 900（Black）+ 负字距表达、Rounded 用字重
 * 600~800 + 系统默认 Sans 表达；数字位 `tnum`（tabular figures）表达
 * `.monospacedDigit()` —— 决策见 ARC-016 §3。
 *
 * 深色档（风格卡 dark 块原生给定，非本仓扩展）：奶油画布 → 深酒红画布、
 * 卡面 → 深档 Surface、ink（唯一「黑」）翻奶白 —— 深红描边/投影在深底
 * 上不可见，翻转成浅色剪影保持「描边即形状边界」语义；纱线三色同步
 * 降饱和提亮。火焰橙提亮一档保对比。
 */

/**
 * 浅色档色板（风格卡 colors.light 原值）。
 *
 * 语义：Ink=牛血红（唯一「黑」：描边 / 投影边 / 标题 / 选中标签填充）；
 * Canvas=奶油画布（唯一屏幕底）；Surface=贴纸卡面；Wave=玫瑰粉波浪头 /
 * 过去日柱 / 线仓段；Blush=进度轨道 / 减号按钮 / 中性标签；Flame=火焰
 * 橙（每屏唯一主操作，其上恒白字）；三纱线色（Butter/Sage/Sky）仅内容
 * 用（样本 / 线仓分段 / 图标芯片）—— 禁渐变、禁 tint、禁透明混色、
 * 禁模糊投影（风格卡 §7 Don't）。
 */
object TuftTallyColors {
    /** 牛血红墨色：全部描边 / 投影边 / 标题 / 图标 / 选中筛选标签填充。 */
    val Ink = Color(0xFF5E1A1E)

    /** 奶油画布：浅色档唯一屏幕底。 */
    val Canvas = Color(0xFFF8EBE2)

    /** 贴纸卡面：卡 / 次级按钮 / 底栏填充。 */
    val Surface = Color(0xFFFFFDFA)

    /** 玫瑰粉波浪：头部波浪 / 过去日柱 / 线仓段。 */
    val Wave = Color(0xFFF5AFAB)

    /** 柔粉：波浪的柔和变体（大面积浅化位）。 */
    val WaveSoft = Color(0xFFFAD3CE)

    /** 腮红：进度轨道 / 减号按钮 / 中性标签底。 */
    val Blush = Color(0xFFFCE4DC)

    /** 次级文字：副行 / 单位 / 说明。 */
    val Secondary = Color(0xFF8A4A4C)

    /** 三级文字：时间戳 / 待定值 / 虚线预测轮廓。 */
    val Tertiary = Color(0xFFB98C89)

    /** 发丝线：卡内 1pt 分隔线专用。 */
    val Hairline = Color(0xFFEBD3C8)

    /** 火焰橙：每屏唯一主操作（主按钮 / 加号 / 今日柱 / 进行中章节标记 /
     * 主进度填充）。其上文字恒白。 */
    val Flame = Color(0xFFF9531B)

    /** 砖红：吉祥物绕线 / 语义降级错误色。 */
    val Brick = Color(0xFFB8474A)

    /** 黄油纱线色：内容专用（样本 / 线仓段 / 图标芯片）。 */
    val Butter = Color(0xFFF7CE6B)

    /** 鼠尾草纱线色：内容专用。 */
    val Sage = Color(0xFFA9C29A)

    /** 天空纱线色：内容专用。 */
    val Sky = Color(0xFFA9C6DC)

    /** 火焰橙面上的文字（on-flame 恒白，风格卡 §2）。 */
    val OnFlame = Color(0xFFFFFFFF)
}

/**
 * 深色档色板（风格卡 colors.dark 原值 —— 与 stompbox 的「Light-only
 * Android 化扩展」不同，本风格卡原生给定整套深色伴生档）。
 *
 * 关键翻转：ink 翻奶白（深色档的唯一「黑」= 浅奶白 —— 描边 / 投影边 /
 * 标题全走浅色剪影）；卡面随画布走深档 Surface（贴纸不翻白，风格卡
 * dark.surface ≠ 白 —— 与 stompbox「海报钉黑墙恒白卡」裁决不同源）。
 */
object TuftTallyNightColors {
    /** 深色画布：深酒红。 */
    val Canvas = Color(0xFF241214)

    /** 深色卡面：贴纸卡在深色档的填充。 */
    val Surface = Color(0xFF321A1C)

    /** 深色档波浪。 */
    val Wave = Color(0xFF7A3A3D)

    /** 深色档柔波浪。 */
    val WaveSoft = Color(0xFF55282B)

    /** 深色档腮红（轨道 / 中性标签底）。 */
    val Blush = Color(0xFF43242A)

    /** 深色档 ink = 奶白（唯一「黑」语义的夜间形态：描边 / 标题 / 投影边）。 */
    val Ink = Color(0xFFFBE9E1)

    /** 深色档次级文字。 */
    val Secondary = Color(0xFFD5A9A5)

    /** 深色档三级文字。 */
    val Tertiary = Color(0xFF96706E)

    /** 深色档发丝线。 */
    val Hairline = Color(0xFF4A2B2D)

    /** 深色档火焰橙（白字标签 18pt ExtraBold 大字号语义，WCAG AA 大
     * 字号下限 3.0:1 —— 风格卡原值 #FF6A36 白字实测 2.85:1 差一口气，
     * Android 化修正收至 #FF5C24 = 3.08:1；对深画布仍 5.81:1 高可见）。 */
    val Flame = Color(0xFFFF5C24)

    /** 深色档砖红。 */
    val Brick = Color(0xFFD56A6C)

    /** 深色档黄油纱线色。 */
    val Butter = Color(0xFFE0B552)

    /** 深色档鼠尾草纱线色。 */
    val Sage = Color(0xFF8FAA80)

    /** 深色档天空纱线色。 */
    val Sky = Color(0xFF8DAEC6)

    /**
     * 深色档描边 / 投影边可见色 = 深色 ink（奶白剪影在深底上保持
     * 「描边即形状边界」语义，与 [TuftTallyColors.Ink] 同构角色）。
     */
    val Edge = Ink
}

/**
 * 尺寸令牌（风格卡 front matter spacing / rounded / §4 原值，pt→dp）。
 */
object TuftTallyDimens {
    /** 屏幕边距（20pt）。 */
    val Margin: Dp = 20.dp

    /** 卡内距（18pt）。 */
    val CardPadding: Dp = 18.dp

    /** 列表行内距（12pt）。 */
    val RowPadding: Dp = 12.dp

    /** 卡间距（14pt）。 */
    val CardGap: Dp = 14.dp

    /** 区块间距（26pt）。 */
    val SectionGap: Dp = 26.dp

    /** 贴纸描边（1.5pt）。 */
    val Outline: Dp = 1.5.dp

    /** 标签描边（1.2pt）。 */
    val TagBorder: Dp = 1.2.dp

    /** 投影边偏移（4pt —— 卡 / 按钮 / 底栏）。 */
    val DropEdge: Dp = 4.dp

    /** 主视觉卡投影边偏移（5pt）。 */
    val HeroDropEdge: Dp = 5.dp

    /** 行卡 / 小控件投影边偏移（3pt）。 */
    val RowDropEdge: Dp = 3.dp

    /** 主按钮高度（58pt）。 */
    val ButtonHeight: Dp = 58.dp

    /** 底栏高度（60pt）。 */
    val TabHeight: Dp = 60.dp

    /** 标签胶囊高度（24pt）。 */
    val TagHeight: Dp = 24.dp

    /** 圆按钮直径（44pt）。 */
    val RoundButton: Dp = 44.dp

    /** 计数器加减按钮直径（56~58pt 取 56）。 */
    val CounterButton: Dp = 56.dp

    /** 织片样本边长（62~84pt 取中值 64）。 */
    val SwatchSize: Dp = 64.dp

    /** 织片样本圆角（16pt）。 */
    val SwatchRadius: Dp = 16.dp

    /** 按钮圆角（20pt）。 */
    val ButtonRadius: Dp = 20.dp

    /** 卡圆角（22pt）。 */
    val CardRadius: Dp = 22.dp

    /** 主视觉卡圆角（26pt）。 */
    val HeroRadius: Dp = 26.dp

    /** 底栏胶囊圆角（30pt）。 */
    val TabBarRadius: Dp = 30.dp

    /** 底栏左右留边（22pt）。 */
    val TabSideMargin: Dp = 22.dp

    /** 底栏内距（7pt）。 */
    val TabInnerPadding: Dp = 7.dp

    /** 波浪头高度（190~250pt 取 200）。 */
    val WaveHeight: Dp = 200.dp

    /** 波浪底缘 S 曲线深度（34pt，左低右高不对称）。 */
    val WaveDepth: Dp = 34.dp

    /** 波浪上缘虚线针迹线宽（1.5pt）。 */
    val StitchLine: Dp = 1.5.dp

    /** 虚线针迹的针距（6pt 实线段）。 */
    val StitchDash: Dp = 6.dp

    /** 虚线针迹的针隙（4pt 间隔）。 */
    val StitchGap: Dp = 4.dp

    /** 吉祥物（线轴）默认边长。 */
    val MascotSize: Dp = 40.dp

    /** 章节头火焰圆点（8pt —— 风格卡 §2「in-progress section marker =
     * Flame」的尺寸位；精修批次前散落 Components 字面量）。 */
    val SectionDot: Dp = 8.dp

    /** 胶囊标签水平内距（10pt）。 */
    val TagHPadding: Dp = 10.dp

    /** 进度条高度（10pt —— 风格卡 §6 计数器）。 */
    val ProgressHeight: Dp = 10.dp

    /** 底栏条目间距（4pt）。 */
    val TabItemGap: Dp = 4.dp

    /** 底栏角标火焰点直径（4pt）。 */
    val BadgeDot: Dp = 4.dp

    /** 未选中底栏字形边长（20pt）。 */
    val BarGlyphSize: Dp = 20.dp

    /** 选中药丸内字形边长（18pt）。 */
    val PillGlyphSize: Dp = 18.dp

    /** 药丸内字形与标签间距（4pt）。 */
    val BarGlyphGap: Dp = 4.dp

    /** 行卡图标芯片内距（8pt）。 */
    val RowIconInset: Dp = 8.dp

    /** 行卡图标边长（22pt）。 */
    val RowIconSize: Dp = 22.dp

    /** 行卡图标与标题间距（12pt）。 */
    val RowGap: Dp = 12.dp
}

/**
 * 药丸形状（底栏选中项展开态）：风格卡 rounded `tag/round-button: 9999px`
 * 的等比映射（50% 全圆角胶囊 —— Compose 的 percent 圆角表达）。
 */
val TuftTallyPillShape: RoundedCornerShape = RoundedCornerShape(50)

/**
 * 标本预览专用尺寸（设置页主题卡内嵌标本 / @Preview 样张 —— 此前散落
 * Decor 文件的字面量，精修批次统一收口至令牌层）。
 */
object TuftTallyPreviewDimens {
    /** 标本波浪头高度（118pt）。 */
    val WaveHeight: Dp = 118.dp

    /** 标本标题块顶部内距（16pt —— 风格卡 §5「标题块起点 = 安全区下
     * 10pt」在卡片化标本里的收敛位）。 */
    val TitleTop: Dp = 16.dp

    /** 标本标题字号（30sp）。 */
    val TitleSize: TextUnit = 30.sp

    /** 标本标题行高（28sp —— 负行距堆叠语汇）。 */
    val TitleLineHeight: TextUnit = 28.sp

    /** 吉祥物顶部内距（10pt）。 */
    val MascotTop: Dp = 10.dp

    /** 标本吉祥物边长（36pt）。 */
    val MascotSize: Dp = 36.dp

    /** 词表样张吉祥物边长（44pt —— 词汇标本里的放大展示位）。 */
    val VocabularyMascotSize: Dp = 44.dp

    /** 首卡上压波浪下缘量（88pt —— 风格卡 §5「first card overlaps
     * the wave's lower edge」在标本里的落位）。 */
    val CardOverlap: Dp = 88.dp

    /** 卡内行间距（10pt）。 */
    val RowGap: Dp = 10.dp

    /** 标本计数大数字字号（44sp）。 */
    val CounterSize: TextUnit = 44.sp

    /** 标本计数大数字行高（44sp）。 */
    val CounterLineHeight: TextUnit = 44.sp

    /** 标本计数大数字字距（−2sp —— counter 语汇的标本位收敛）。 */
    val CounterTracking: TextUnit = (-2).sp

    /** 标签行间距（8pt）。 */
    val TagGap: Dp = 8.dp

    /** 标签行尾部留白（4pt）。 */
    val TagSpacer: Dp = 4.dp

    /** 标本织片样本边长（28pt）。 */
    val SwatchSize: Dp = 28.dp
}

/**
 * @Preview 注解背景色常量（注解参数须编译期常量 —— 令牌层唯一持有点）。
 */
object TuftTallyPreviewConsts {
    /** 浅色画布底（= Canvas #F8EBE2）。 */
    const val CANVAS_BG: Long = 0xFFF8EBE2L

    /** 深色画布底（= NightColors.Canvas #241214）。 */
    const val INK_BG: Long = 0xFF241214L
}

/**
 * 形状阶梯（风格卡 rounded 原值 pt→dp）：extraSmall=行内小控件 12、
 * small=织片样本 16、medium=按钮 20、large=卡 22（[com.abyss.tools.core.
 * designsystem.component.AbyssCard] 默认消费位）、largeIncreased=主视觉
 * 卡 26、extraLarge 族=底栏胶囊 30；胶囊标签直接 CircleShape/Pill
 * （`full` 为 Shapes 只读属性保持 Circle）。
 */
val TuftTallyShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(TuftTallyDimens.SwatchRadius),
    medium = RoundedCornerShape(TuftTallyDimens.ButtonRadius),
    large = RoundedCornerShape(TuftTallyDimens.CardRadius),
    largeIncreased = RoundedCornerShape(TuftTallyDimens.HeroRadius),
    extraLarge = RoundedCornerShape(TuftTallyDimens.HeroRadius),
    extraLargeIncreased = RoundedCornerShape(TuftTallyDimens.TabBarRadius),
    extraExtraLarge = RoundedCornerShape(TuftTallyDimens.TabBarRadius),
)

/**
 * 排版阶梯（风格卡 typography 角色表 pt→sp 映射；行高 = 字号 × 卡内
 * lineHeight）。
 *
 * 精修批次（v0.12.x）：字族落位（ARC-016 §3 补强）——「SF Pro
 * Expanded」→ [TuftTallyDisplayFont]（Baloo 2 ExtraBold，OFL）、
 * 「SF Pro Rounded」→ [TuftTallyTextFont]（Baloo 2 600/700/800），
 * 并按真字面重调字距 / 行高：
 *  - Baloo 2 字面圆润宽厚：counter / figure 负字距从 −3/−2sp 收至
 *    −2/−1.5sp（圆弧笔画贴太近会糊成团），tnum 数字位真字族原生支持；
 *  - 行高整体按卡内比率保留，button / tag 的 ×1.0 直落（Baloo 2 的
 *    ascender 较高，视觉下沉感天然成立，不再需要行高补偿）；
 *  - 中文界面无大小写之分，大写语汇由字重 / 字距 / 留白承担。
 */
val TuftTallyTypography: Typography = Typography(
    // counter 68pt/900/−2 —— 当前行大数字（数字位 tnum，Baloo 2 原生支持）
    displayLarge = TextStyle(
        fontFamily = TuftTallyDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 68.sp,
        lineHeight = 68.sp,
        letterSpacing = (-2).sp,
        fontFeatureSettings = "tnum",
    ),
    // figure 52pt/900/−1.5 —— 统计数字
    displayMedium = TextStyle(
        fontFamily = TuftTallyDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 52.sp,
        lineHeight = 52.sp,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = "tnum",
    ),
    // wordmark 50pt/900/−1 × 0.86 —— 封面标两行堆叠（负行距语汇）
    displaySmall = TextStyle(
        fontFamily = TuftTallyDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 50.sp,
        lineHeight = 43.sp,
        letterSpacing = (-1.5).sp,
    ),
    // display 34pt/900/−1 × 0.92 —— 大屏标题（全大写语汇位）
    headlineLarge = TextStyle(
        fontFamily = TuftTallyDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 31.sp,
        letterSpacing = (-1).sp,
    ),
    // display 32pt（屏标题 —— 既有页 headlineMedium 消费位）
    headlineMedium = TextStyle(
        fontFamily = TuftTallyDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 32.sp,
        lineHeight = 30.sp,
        letterSpacing = (-1).sp,
    ),
    // 小数字 / 行号（counter 语汇的小号位，tnum）
    headlineSmall = TextStyle(
        fontFamily = TuftTallyDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 26.sp,
        lineHeight = 26.sp,
        letterSpacing = (-1).sp,
        fontFeatureSettings = "tnum",
    ),
    // card-title 22pt/800 × 1.15 —— 主视觉项目名
    titleLarge = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 25.sp,
    ),
    // row-title 17pt/800 —— 列表名 / 章节头
    titleMedium = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 17.sp,
        lineHeight = 20.sp,
    ),
    // row-title 小号位 15pt/800
    titleSmall = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 15.sp,
        lineHeight = 18.sp,
    ),
    // instruction 18pt/600 × 1.35 —— 行说明文
    bodyLarge = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    // body 14pt/600 × 1.35 —— 副行
    bodyMedium = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    // meta 13pt/700 × 1.3 —— 时间戳 / 元数据
    bodySmall = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // button 18pt/800 × 1.0 —— 全部按钮标签（M3 Button 缺省消费位）
    labelLarge = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 18.sp,
        lineHeight = 18.sp,
    ),
    // meta 小号位 13pt/700
    labelMedium = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // tag 12pt/700 × 1.0 —— 胶囊标签
    labelSmall = TextStyle(
        fontFamily = TuftTallyTextFont,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 12.sp,
    ),
)

/**
 * ARC-016 D-4：Tuft Tally 主题档开关的 CompositionLocal —— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入，组件层
 * （玻璃面 / 底栏 / 卡 / 章节头 / 行卡）据此换毛线计数观感，业务页
 * 零感知。动态（compositionOf）：设置页切换开关时整棵树即时重组（与
 * [com.abyss.tools.core.designsystem.theme.LocalMonoTheme] /
 * [com.abyss.tools.core.designsystem.theme.stompbox.LocalStompboxTheme]
 * 同构）。
 */
val LocalTuftTallyTheme = compositionLocalOf { false }
