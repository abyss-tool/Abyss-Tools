package com.abyss.tools.core.designsystem.theme.ivorytide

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
 *  ARC-019 · Ivory Tide 象牙潮汐主题档 —— 统一设计令牌层
 * ═══════════════════════════════════════════════════════════════════
 *
 * 单一事实源：本文件 + DESIGN.md（仓库根，stringers.io《Ivory Tide》
 * 风格卡逐字镜像；前档 Ember Ribbon 卡归档于 docs/design-cards/
 * ember-ribbon.md）。Color / Dimens / Typography / Shape 四类令牌齐备，
 * 主题装配（Theme.kt）、组件分支（glass / component 包）与设置页预览
 * 全部从本层取值 —— ui_token_lint T1 的合法调色板定义层。
 *
 * 单位映射（风格卡首节）：iOS 1px = 1pt，参考机 iPhone 17 Pro 402pt
 * 宽；本仓按 **1pt ≈ 1dp** 逐字映射（402pt ≈ 主流 393~411dp Android
 * 机，误差 <2.5%）。字号 pt→sp 同比映射；行高 = 字号 × 卡内 lineHeight。
 *
 * 风格定位（风格卡 §1）：「一张暖象牙纸，纸上只有左对齐的衬线句子；
 * 色彩住在底部三分之一的潮汐里」—— 潮汐即状态：粉蓝 = 聆听、陶土
 * 腮红 = 播讲、沙金 = 静息浏览；一枚半透白胶囊浮在潮上，内含三颗
 * 66pt 圆钮（白加 / 墨心主操作 / 白关）；无卡片、无内容图标、无潮汐
 * 之外的任何颜色（§7 Don't）。浅色档为设计档（风格卡 light 原生给
 * 定），深色档同卡原生给定（夜纸 #17161A + 潮汐 70% 发光 + 墨心圆
 * 反转为象牙）—— 双档均零修正过线（对比度实测见各令牌注释，spec
 * §2 记录全表）。
 *
 * Android 化裁决（相对 iOS 原值的四处标注，spec §2 登记）：
 *  - 字族：New York → [FontFamily.Serif]（系统衬线，零新资产）；
 *    SF Pro → [FontFamily.SansSerif]（见 IvoryTideFonts.kt）；
 *  - iOS「capsule 9999px」→ [IvoryTidePillShape]（50% 全圆角）与
 *    CircleShape 等价映射；
 *  - 等宽数字位（.monospacedDigit()）→ 消费点 FontFeatureSettings
 *    "tnum"（本层不持有，meta / 计时位登记）；
 *  - 深档潮汐「70% opacity」→ 色相不变 alpha=0.7（发光而非灌水，
 *    风格卡 dark 节原值）。
 */

/**
 * 浅色档色板（设计档 —— 风格卡 colors.light 原值）。
 *
 * 语义：Paper=唯一画布（一张纸铺满全屏，无第二底色）；Ink=墨（标题 /
 * 你说的话 / 唯一实心主操作圆钮的填充色 —— 暖近黑，永不纯黑）；Reply=
 * 应用的话（衬线常规、比 Ink 安静一档）；Secondary=状态说明 / 元信息 /
 * 未选筛词；Tertiary=计数 / 图表轴标 / 未选提示语；Glyph=顶栏细线图标
 * 的暖灰；Hairline=1pt 发丝线（行分隔与图表基线）；CapsuleShell=胶囊
 * 壳（白 42% + 1pt 白 70% 描边 —— 在蓝潮上读作灰白、在沙潮上读作暖
 * 白）；CapsuleButton=白圆钮与紧凑药丸底；Tide 三态色对（crest→deep，
 * 只用于潮汐与其数据回声：行内 3pt 细条 / 图表柱 / 7pt 线程点）。
 */
object IvoryTideColors {
    /** 暖象牙纸：唯一屏幕底（风格卡 light.paper 原值）。 */
    val Paper = Color(0xFFFAF8F3)

    /** 卡面阶梯（纸的暖阶 —— 纸上「无容器」的 Android 化让步：信息
     * 密集页容器取纸 ±2% 暖阶 + 发丝线分离，视觉仍读作一张纸）。 */
    val Card = Color(0xFFF6F3EB)

    /** 卡面阶梯低档。 */
    val CardLow = Color(0xFFFBF9F4)

    /** 卡面阶梯高档。 */
    val CardHigh = Color(0xFFF1EDE3)

    /** 卡面阶梯最高档（= 发丝线邻阶）。 */
    val CardHighest = Color(0xFFEDE9DF)

    /** 1pt 发丝线：行分隔与图表基线（风格卡 light.hairline）。 */
    val Hairline = Color(0xFFE9E5DC)

    /** 胶囊壳填充：白 42%（风格卡 capsule-shell rgba 原值）。 */
    val CapsuleShell = Color.White.copy(alpha = 0.42f)

    /** 胶囊壳描边：白 70% × 1pt（风格卡 §4 The Capsule）。 */
    val CapsuleShellStroke = Color.White.copy(alpha = 0.70f)

    /** 白圆钮 / 紧凑药丸底（风格卡 light.capsule-button）。 */
    val CapsuleButton = Color(0xFFFFFFFF)

    /** 墨：标题 / 你说的话 / 唯一实心主操作圆（on Paper 15.71:1 /
     * on Card 15.03:1 / on 白圆钮 16.67:1 —— 暖近黑，永不 #000000）。 */
    val Ink = Color(0xFF1F1E1B)

    /** 墨上的标签：白（墨心圆钮内的字形 —— on Ink 16.67:1）。 */
    val OnInk = Color(0xFFFFFFFF)

    /** 应用的话：衬线常规位（on Paper 5.30:1 / on Card 5.08:1）。 */
    val Reply = Color(0xFF6B675F)

    /** 次级文字：状态说明 / 元信息 / 未选筛词（on Paper 3.42:1 ——
     * 15sp 图注位，AA 大字边界，风格卡原值如实登记）。 */
    val Secondary = Color(0xFF8A867E)

    /** 三级文字：计数 / 图表轴标 / 未选提示（on Paper 2.08:1 —— 辅助
     * 装饰位，不作正文，风格卡原值）。 */
    val Tertiary = Color(0xFFB3AEA5)

    /** 顶栏细线图标暖灰（on Paper 4.51:1）。 */
    val Glyph = Color(0xFF76726A)

    /** 禁用墨：墨 38%（禁用态主操作圆 / 未激活筛词）。 */
    val InkDim = Ink.copy(alpha = 0.38f)

    // ── 潮汐三态（风格卡 tide-* 原值；只用于潮汐与数据回声）──────────

    /** 潮汐 · 聆听：粉蓝 crest（Ink on 粉蓝 10.89:1）。 */
    val TideListening = Color(0xFFBFD3EA)

    /** 潮汐 · 聆听：粉蓝 deep swell（模糊椭圆涌）。 */
    val TideListeningDeep = Color(0xFF9DB9DC)

    /** 潮汐 · 播讲：陶土腮红 crest（Ink on 腮红 8.07:1）。 */
    val TideSpeaking = Color(0xFFE9A48E)

    /** 潮汐 · 播讲：腮红 deep swell。 */
    val TideSpeakingDeep = Color(0xFFDE8C73)

    /** 潮汐 · 静息：沙金 crest（Ink on 沙金 11.73:1）。 */
    val TideIdle = Color(0xFFE6D7B8)

    /** 潮汐 · 静息：沙金 deep swell。 */
    val TideIdleDeep = Color(0xFFD9C59C)

    /** 胶囊投影色：#3A4250 @ 10%（风格卡 §4 shadow 原值）。 */
    val CapsuleShadow = Color(0xFF3A4250).copy(alpha = 0.10f)

    /** 白圆钮微投影：黑 5% × r3（风格卡 §4 micro-shadow）。 */
    val MicroShadow = Color.Black.copy(alpha = 0.05f)
}

/**
 * 深色档色板（风格卡 colors.dark 原生给定 —— 夜纸无蓝调、潮汐同色相
 * 70% 发光、墨心圆反转为象牙 #F2EEE6 + 墨字形）。
 */
object IvoryTideNightColors {
    /** 夜纸：软墨黑无蓝调（风格卡 dark.paper）。 */
    val Paper = Color(0xFF17161A)

    /** 卡面阶梯（夜纸暖阶）。 */
    val Card = Color(0xFF1D1C20)

    /** 卡面阶梯低档。 */
    val CardLow = Color(0xFF141318)

    /** 卡面阶梯高档。 */
    val CardHigh = Color(0xFF222126)

    /** 卡面阶梯最高档（= 发丝线邻阶）。 */
    val CardHighest = Color(0xFF2C2A27)

    /** 1pt 发丝线（风格卡 dark.hairline）。 */
    val Hairline = Color(0xFF2C2A27)

    /** 胶囊壳填充：白 8%（风格卡 dark.capsule-shell）。 */
    val CapsuleShell = Color.White.copy(alpha = 0.08f)

    /** 胶囊壳描边：白 14%（深档白 70% 过亮，按发丝线语汇收敛）。 */
    val CapsuleShellStroke = Color.White.copy(alpha = 0.14f)

    /** 深档圆钮底（风格卡 dark.capsule-button；on 12.55:1）。 */
    val CapsuleButton = Color(0xFF2A2928)

    /** 象牙墨：标题 / 正文 / 反转后的主操作圆填充（on Paper 15.56:1）。 */
    val Ink = Color(0xFFF2EEE6)

    /** 象牙圆上的字形：墨（on Ink 15.56:1 —— 反转裁决）。 */
    val OnInk = Color(0xFF17161A)

    /** 应用的话（on Paper 8.17:1）。 */
    val Reply = Color(0xFFB4AEA3)

    /** 次级文字（on Paper 5.25:1）。 */
    val Secondary = Color(0xFF8F8A81)

    /** 三级文字（on Paper 2.67:1 —— 辅助位）。 */
    val Tertiary = Color(0xFF5F5B55)

    /** 顶栏细线图标（on Paper 6.68:1）。 */
    val Glyph = Color(0xFFA29D94)

    /** 禁用象牙：38%。 */
    val InkDim = Ink.copy(alpha = 0.38f)

    /** 潮汐 · 聆听：色相同浅档，70% 发光（「glow rather than flood」）。 */
    val TideListening = IvoryTideColors.TideListening.copy(alpha = 0.70f)

    /** 潮汐 · 聆听 deep swell（70%）。 */
    val TideListeningDeep = IvoryTideColors.TideListeningDeep.copy(alpha = 0.70f)

    /** 潮汐 · 播讲（70%）。 */
    val TideSpeaking = IvoryTideColors.TideSpeaking.copy(alpha = 0.70f)

    /** 潮汐 · 播讲 deep swell（70%）。 */
    val TideSpeakingDeep = IvoryTideColors.TideSpeakingDeep.copy(alpha = 0.70f)

    /** 潮汐 · 静息（70%）。 */
    val TideIdle = IvoryTideColors.TideIdle.copy(alpha = 0.70f)

    /** 潮汐 · 静息 deep swell（70%）。 */
    val TideIdleDeep = IvoryTideColors.TideIdleDeep.copy(alpha = 0.70f)

    /** 胶囊投影色（深档同值 —— 暗面上投影本就克制）。 */
    val CapsuleShadow = Color(0xFF3A4250).copy(alpha = 0.10f)

    /** 白圆钮微投影（深档收敛为 3%）。 */
    val MicroShadow = Color.Black.copy(alpha = 0.03f)
}

/**
 * 尺寸令牌（风格卡 front matter spacing / rounded / §4~§8 原值，pt→dp）。
 */
object IvoryTideDimens {
    /** 页边距（26pt，全档唯一边距「no exceptions」）。 */
    val PageMargin: Dp = 26.dp

    /** 提示句间距（22pt）。 */
    val PromptGap: Dp = 22.dp

    /** 提示栈距顶栏（34pt，§4 Prompt Stack）。 */
    val PromptTopGap: Dp = 34.dp

    /** 旁白距提示栈（30pt，§4 Prompt Stack）。 */
    val AsideGap: Dp = 30.dp

    /** 行垂直内距（18pt，§4 Conversation Row）。 */
    val RowPadding: Dp = 18.dp

    /** 状态说明距胶囊（18pt）。 */
    val CaptionToCapsule: Dp = 18.dp

    /** 胶囊距底部安全区（18pt，§8「bottom safe area plus 18pt」）。 */
    val CapsuleBottom: Dp = 18.dp

    /** 胶囊圆钮边长（66pt，§4 The Capsule）。 */
    val CapsuleButton: Dp = 66.dp

    /** 圆钮间距（22pt）。 */
    val CapsuleGap: Dp = 22.dp

    /** 胶囊壳内缩（5pt inset）。 */
    val CapsuleInset: Dp = 5.dp

    /** 白圆钮字形（21pt light，plus / xmark）。 */
    val CapsuleSideGlyph: Dp = 21.dp

    /** 墨心圆字形（16–18pt medium，取 17）。 */
    val CapsulePrimaryGlyph: Dp = 17.dp

    /** 紧凑药丸墨圆（44pt，§4 Compact Pill）。 */
    val CompactPillCircle: Dp = 44.dp

    /** 顶栏高（48pt，§4 Top Bar）。 */
    val TopBarHeight: Dp = 48.dp

    /** 顶栏细线图标（19pt）。 */
    val TopBarGlyph: Dp = 19.dp

    /** 图标命中区（44pt）。 */
    val GlyphHitArea: Dp = 44.dp

    /** 发丝线宽（1pt）。 */
    val Hairline: Dp = 1.dp

    /** 行内结果细条宽（3pt，§4 Conversation Row）。 */
    val SliverWidth: Dp = 3.dp

    /** 细条与文字间距（14pt）。 */
    val SliverGap: Dp = 14.dp

    /** 线程点（7pt，§4 Threads）。 */
    val ThreadDot: Dp = 7.dp

    /** 筛词间距（22pt，§4 Filter Row）。 */
    val FilterGap: Dp = 22.dp

    /** 激活筛词下划线（1.5pt ink）。 */
    val FilterUnderline: Dp = 1.5.dp

    /** 图表柱圆角（10pt continuous，§4 Data）。 */
    val BarRadius: Dp = 10.dp

    /** 图表柱间距（12pt）。 */
    val TideBarGap: Dp = 12.dp

    /** 潮汐高度 · 语音面（屏高 44–46%，取 45%，§1）。 */
    const val TideHeightVoice: Float = 0.45f

    /** 潮汐高度 · 浏览面（屏高 12–20%，取 16%，§1）。 */
    const val TideHeightBrowse: Float = 0.16f

    /** 深涌模糊（20pt 椭圆 blur，§6 Tide 层）。 */
    val TideSwellBlur: Dp = 20.dp

    /** 潮汐换色过渡（0.6s ease-in-out，§6 Motion）。 */
    const val TideCrossFadeMs: Int = 600

    /** 换屏交叉淡入（0.35s ease-in-out，§6 Motion）。 */
    const val ScreenCrossFadeMs: Int = 350

    /** 聆听呼吸周期（4s 循环，§6 Motion）。 */
    const val BreatheCycleMs: Int = 4000

    /** 呼吸振幅（±4% 高度，§6 Motion）。 */
    const val BreatheAmplitude: Float = 0.04f

    /** 按压不透明度（0.6，无缩放回弹 —— §6「0.6 opacity on press,
     * no scale bounce」）。 */
    const val PressOpacity: Float = 0.6f

    /** 转录轮次间距（22pt，§4 Transcript）。 */
    val TranscriptGap: Dp = 22.dp

    /** 转录附加行距（+5pt，§4 Transcript）。 */
    val TranscriptExtraSpacing: Dp = 5.dp

    /** 底栏图标固定槽高（24dp —— 四 tab 标签共享同一基线，镜像前档）。 */
    val TabGlyphSlot: Dp = 24.dp

    /** 底栏胶囊内容高（64dp，镜像前档 TabBarContentHeight）。 */
    val TabBarContentHeight: Dp = 64.dp
}

/**
 * 胶囊形状（capsule 9999px 的等比映射 —— 50% 全圆角）。
 */
val IvoryTidePillShape: RoundedCornerShape = RoundedCornerShape(50)

/**
 * 标本预览专用尺寸（设置页主题卡内嵌标本 / @Preview 样张 —— 持有于
 * 令牌层，与 Ember Ribbon PreviewDimens 同构）。
 */
object IvoryTidePreviewDimens {
    /** 标本画布高度。 */
    val CanvasHeight: Dp = 340.dp

    /** 标本提示句字号（25sp 全尺寸 —— 签名位不缩水）。 */
    val PromptSize: TextUnit = 25.sp

    /** 标本潮汐高度比（浏览面中位）。 */
    const val TideFraction: Float = 0.42f

    /** 标本图表高。 */
    val TideBarsHeight: Dp = 64.dp
}

/**
 * @Preview 注解背景色常量（注解参数须编译期常量 —— 令牌层唯一持有点）。
 */
object IvoryTidePreviewConsts {
    /** 浅色画布底（= Paper #FAF8F3，设计档）。 */
    const val LIGHT_BG: Long = 0xFFFAF8F3L

    /** 深色画布底（= NightColors.Paper #17161A）。 */
    const val DARK_BG: Long = 0xFF17161AL
}

/**
 * 形状阶梯（风格卡 rounded 原值 pt→dp）：**纸面无盒（radius 0）**——
 * small/medium/large/extraLarge 全系 0dp（风格卡 §5「0 for everything
 * on paper (there are no boxes)」）；extraSmall = 10（bar 档 —— 图表
 * 柱 / 进度轨道 / 小控件，「10pt continuous」）；胶囊与圆 = PillShape /
 * CircleShape（9999px 映射，`full` 为 Shapes 只读属性保持 Circle）。
 */
val IvoryTideShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(IvoryTideDimens.BarRadius),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    largeIncreased = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
    extraLargeIncreased = RoundedCornerShape(0.dp),
    extraExtraLarge = RoundedCornerShape(0.dp),
)

/**
 * 排版阶梯（风格卡 typography 角色表 pt→sp 映射；行高 = 字号 × 卡内
 * lineHeight；衬线 = 嗓音、无衬线 = 舞台手）。
 *
 * 层级要点（§3）：
 *  - 内容位全衬线（[IvoryTideVoiceFont]）：page-title 32/600、summary
 *    27/600、prompt 25/600、transcript-you 23/600、transcript-reply
 *    22/400、thread-title 20/500、list-line 19/500、aside 17/400；
 *  - 小 UI 位全无衬线（[IvoryTideUiFont]，恒 ≤16sp）：label 15.5、
 *    status-caption 15、meta 13.5、chart-label 12.5；
 *  - 字重分离说话人（你 = SemiBold Ink / 应用 = Regular Reply）；
 *    强调靠墨阶不靠颜色（summary 关键数字从 Reply 升到 Ink）。
 *
 * M3 槽位映射说明：本卡角色表无 displayLarge 以上位 —— displayLarge =
 * page-title 同位（每屏唯一大标题）；labelLarge 由 button 位（紧凑药丸
 * 16pt/500）承担；status-caption 与 label 同族（bodyMedium/labelMedium
 * 复用）。
 */
val IvoryTideTypography: Typography = Typography(
    // page-title 32pt/600/−0.5 × 1.12 —— 浏览面大标题（衬线）
    displayLarge = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    // summary-sentence 27pt/600/−0.3 × 1.3 —— 句先行的结论位（衬线）
    displayMedium = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 27.sp,
        lineHeight = 35.sp,
        letterSpacing = (-0.3).sp,
    ),
    // prompt 25pt/600/−0.3 × 1.2 —— 语音面提示句（衬线）
    displaySmall = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 25.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    // transcript-you 23pt/600/−0.2 × 1.35 —— 你的话（衬线半粗墨）
    headlineLarge = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.2).sp,
    ),
    // transcript-reply 22pt/400/−0.2 × 1.38 —— 应用的话（衬线常规灰）
    headlineMedium = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    ),
    // thread-title 20pt/500 × 1.25 —— 排位行标题（衬线 Medium）
    headlineSmall = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 25.sp,
    ),
    // thread-title 同位（titleLarge 大卡标题复用）
    titleLarge = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 25.sp,
    ),
    // list-line 19pt/500 × 1.3 —— 列表行（衬线 Medium，最多两行）
    titleMedium = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 25.sp,
    ),
    // aside 17pt/400 × 1.35 —— 旁白（衬线常规）
    titleSmall = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.sp,
    ),
    // aside 同位（bodyLarge 段落复用 —— 段落也是「说出的话」）
    bodyLarge = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.sp,
    ),
    // label 15.5pt/400 × 1.2 —— 筛词 / 标签（无衬线）
    bodyMedium = TextStyle(
        fontFamily = IvoryTideUiFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 19.sp,
    ),
    // meta 13.5pt/400 × 1.3 —— 元信息行（无衬线）
    bodySmall = TextStyle(
        fontFamily = IvoryTideUiFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    // button 16pt/500 × 1.2 —— 紧凑药丸标签「New conversation」位
    labelLarge = TextStyle(
        fontFamily = IvoryTideUiFont,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 19.sp,
    ),
    // label / status-caption 15.5pt/400 —— 图注与状态说明（无衬线）
    labelMedium = TextStyle(
        fontFamily = IvoryTideUiFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 19.sp,
    ),
    // chart-label 12.5pt/400 × 1.2 —— 图表值 / 日字母 / 计时（无衬线）
    labelSmall = TextStyle(
        fontFamily = IvoryTideUiFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 15.sp,
    ),
)

/**
 * ARC-019 D-4：Ivory Tide 主题档开关的 CompositionLocal —— 由
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 注入，组件层
 *（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）据此换象牙潮汐观感，业务页
 * 零感知。动态（compositionOf）：设置页切换开关时整棵树即时重组
 *（与 [com.abyss.tools.core.designsystem.theme.emberribbon.
 * LocalEmberRibbonTheme] 七档同构）。
 */
val LocalIvoryTideTheme = compositionLocalOf { false }
