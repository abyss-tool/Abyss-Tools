package com.abyss.tools.core.designsystem.theme.stompbox

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-015 · Stompbox Gig 演出海报主题档 —— 统一设计令牌层
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：本文件 + DESIGN.md（仓库根，stringers.io《Stompbox Gig》
 * 风格卡逐字镜像）。Color / Dimens / Typography / Shape 四类令牌齐备，
 * 主题装配（Theme.kt）、组件分支（glass / component 包）与设置页预览
 * 全部从本层取值 —— ui_token_lint T1 的合法调色板定义层。
 *
 * 单位映射（风格卡 §0）：iOS 1px = 1pt；本仓按 **1pt ≈ 1dp** 逐字映射
 * （参考机 402pt 宽 ≈ 主流 393~411dp Android 机，误差 <2.5%）。
 * 字号 pt→sp 同比映射；SF Pro Compressed/Expanded 无授权字体，Android 化
 * 调整 = 字重 900（Black）+ 宽字距表达「宽窄对比」，等宽元数据用系统
 * Monospace —— 决策见 ARC-015 §3。
 *
 * 深色档（风格卡 Light-only 的 Android 化扩展）：画布↔墨色互换（奶油纸
 * →墨墙）、硬投影翻奶油色（剪影在墨底上仍可见）、次级文字提亮为钢灰。
 * 卡片恒白底 + 墨字（海报不因夜间翻面 —— 白纸海报钉在黑墙上）。
 */

/**
 * 浅色档色板（风格卡 §2 原值）。
 *
 * 语义：Ink=全部描边/硬投影/标题/slab；Canvas=唯一屏幕底；Surface=
 * 列表行/未选 tab 方格；Secondary=等宽小字与锁定内容；Steel=踏板开关
 * 与锁定标签；五张海报色（Cobalt/Tomato/Yellow/Pink/Green）恒 100%
 * 平涂 —— 禁渐变、禁 tint、禁透明混色（风格卡 §2 / §7）。
 */
object StompboxColors {
    /** 墨色：描边 / 硬投影 / 海报标题 / slab 主操作 / 旋钮。 */
    val Ink = Color(0xFF111111)

    /** 奶油画布：浅色档唯一屏幕底；亦为墨色 slab 上的文字色。 */
    val Canvas = Color(0xFFF4F0E4)

    /** 列表表面：白底（列表行 / 未选中 tab 方格 / chip）。 */
    val Surface = Color(0xFFFFFFFF)

    /** 次级文字：等宽小字与锁定内容专用。 */
    val Secondary = Color(0xFF5A574F)

    /** 钢灰：踏板脚开关与锁定标签。 */
    val Steel = Color(0xFFD9D9D9)

    /** 钴蓝：主海报场与屏幕标题眉标；其上文字白或黄。 */
    val Cobalt = Color(0xFF2743E8)

    /** 番茄红：now / tonight 语义（难档、今日、播放头）。 */
    val Tomato = Color(0xFFFF5A36)

    /** 荧光黄：action 色（墨 slab 上的标签、播放标签、图表基色）。 */
    val Yellow = Color(0xFFFFD21F)

    /** 粉：语音内容与次级贴纸。 */
    val Pink = Color(0xFFFF8FC7)

    /** 绿：完成 / 开启 / 通过（LED、对勾标签、live 贴纸）。 */
    val Green = Color(0xFF16C27A)

    /** 墨色面上的文字（on-ink = Canvas）。 */
    val OnInk = Canvas
}

/**
 * 深色档适配（ARC-015 §2 Android 化）：画布↔墨色互换 + 硬投影翻奶油。
 * 海报色不换 —— 卡片恒白底墨字（夜间 = 黑墙上的白纸海报）。
 */
object StompboxNightColors {
    /** 深色画布 = 墨墙。 */
    val Canvas = StompboxColors.Ink

    /** 深色档硬投影 = 奶油色（offset 剪影在墨底上可见，风格卡「投影即
     * 形状实体副本」的夜间保持）。 */
    val HardShadow = StompboxColors.Canvas

    /** 深色档次级文字提亮为钢灰（#5A574F 在墨底不可读）。 */
    val Secondary = StompboxColors.Steel
}

/**
 * 尺寸令牌（风格卡 front matter spacing / rounded / §4 原值，pt→dp）。
 */
object StompboxDimens {
    /** 屏幕边距（18pt）。 */
    val Margin: Dp = 18.dp

    /** 区块间距（14pt）。 */
    val BlockGap: Dp = 14.dp

    /** 盒内距（12pt）。 */
    val BoxPadding: Dp = 12.dp

    /** 海报内距（16pt）。 */
    val PosterPadding: Dp = 16.dp

    /** 踏板间距（12pt）。 */
    val PedalGap: Dp = 12.dp

    /** 盒描边（3pt）。 */
    val Border: Dp = 3.dp

    /** 小件描边（2pt）。 */
    val BorderSmall: Dp = 2.dp

    /** 贴纸描边（2.5pt）。 */
    val StickerBorder: Dp = 2.5.dp

    /** 硬投影偏移（5pt）。 */
    val ShadowOffset: Dp = 5.dp

    /** 海报硬投影偏移（6pt）。 */
    val PosterShadowOffset: Dp = 6.dp

    /** 贴纸硬投影偏移（4pt）。 */
    val StickerShadowOffset: Dp = 4.dp

    /** 底栏高度（50pt）。 */
    val BarHeight: Dp = 50.dp

    /** 底栏条目间距（10pt）。 */
    val BarItemGap: Dp = 10.dp

    /** 盒圆角（0pt —— 方角）。 */
    val BoxRadius: Dp = 0.dp

    /** 踏板圆角（10pt）。 */
    val PedalRadius: Dp = 10.dp

    /** 脚开关圆角（5pt）。 */
    val FootswitchRadius: Dp = 5.dp

    /** 旋钮直径（20pt）。 */
    val KnobSize: Dp = 20.dp

    /** 旋钮白指针线宽（2.5pt）。 */
    val KnobPointer: Dp = 2.5.dp

    /** LED 指示灯直径（9pt）。 */
    val LedSize: Dp = 9.dp

    /** 脚开关尺寸（22pt）。 */
    val FootswitchSize: Dp = 22.dp

    /** 贴纸旋转下限（−6°）。 */
    const val StickerRotationMin: Float = -6f

    /** 贴纸旋转上限（+7°）。 */
    const val StickerRotationMax: Float = 7f
}

/**
 * 形状阶梯（风格卡 §7 Don't：列表盒/海报/贴纸/tab 一律方角；仅踏板/
 * 放大器/旋钮可圆）。extraLarge 族映射踏板圆角（hero 容器），`full` 为
 * Shapes 只读属性保持 Circle（旋钮直接用 CircleShape）。
 */
val StompboxShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(StompboxDimens.BoxRadius),
    small = RoundedCornerShape(StompboxDimens.BoxRadius),
    medium = RoundedCornerShape(StompboxDimens.BoxRadius),
    large = RoundedCornerShape(StompboxDimens.BoxRadius),
    largeIncreased = RoundedCornerShape(StompboxDimens.BoxRadius),
    extraLarge = RoundedCornerShape(StompboxDimens.PedalRadius),
    extraLargeIncreased = RoundedCornerShape(StompboxDimens.PedalRadius),
    extraExtraLarge = RoundedCornerShape(StompboxDimens.PedalRadius),
)

/**
 * 排版阶梯（风格卡 §3 角色表 pt→sp 映射；行高 = 字号 × 卡内 lineHeight）。
 *
 * Android 化调整（无授权 SF Pro 字族，ARC-015 §3 裁决）：
 *  - 「Compressed 大字」→ 字重 900 + 行高贴字（bill 54×0.9=49）；
 *  - 「Expanded 小标」→ label 族字重 900 + 正字距 1~1.5sp；
 *  - 「SF Mono 元数据」→ bodySmall/labelSmall 挂系统 Monospace；
 *  - 中文界面无大小写之分，大写语汇由字重/字距/留白承担。
 */
val StompboxTypography: Typography = Typography(
    // bill 54pt/0.9 —— 海报主标（两三行堆叠，负行距语汇 = 行高 < 字号）
    displayLarge = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 54.sp,
        lineHeight = 49.sp,
        letterSpacing = 0.sp,
    ),
    // feed ticket 46pt（两行压缩标题）
    displayMedium = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 46.sp,
        lineHeight = 42.sp,
    ),
    // figure 40pt（统计数字）
    displaySmall = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 40.sp,
        lineHeight = 40.sp,
    ),
    // screen-title 50pt 的 Android 化收敛（全屏 50sp 过大，44 保留语汇）
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 44.sp,
        lineHeight = 41.sp,
    ),
    // 屏幕标题（既有页 headlineMedium 消费位）
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 32.sp,
    ),
    // row-number 26pt（行号 / 表盘读数）
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 26.sp,
        lineHeight = 26.sp,
    ),
    // action 22pt（slab 按钮 / 踏板名）
    titleLarge = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 22.sp,
        lineHeight = 22.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 17.sp,
        lineHeight = 21.sp,
    ),
    // row-title 15pt/800（唯一非大写语汇位）
    titleSmall = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 15.sp,
        lineHeight = 19.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    // stub 9~11pt 等宽（元数据一律 Monospace caps）
    bodySmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    // section 12pt Expanded（黑重 + 宽字距表达）
    labelLarge = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 14.sp,
        lineHeight = 17.sp,
        letterSpacing = 1.5.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.5.sp,
    ),
)

/**
 * ARC-015 D-4：Stompbox 主题档开关的 CompositionLocal —— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入，组件层
 * （玻璃面 / 底栏 / 卡 / 章节头 / 行卡）据此换海报观感，业务页零感知。
 * 动态（compositionOf）：设置页切换开关时整棵树即时重组（与
 * [com.abyss.tools.core.designsystem.theme.LocalMonoTheme] 同构）。
 */
val LocalStompboxTheme = compositionLocalOf { false }
