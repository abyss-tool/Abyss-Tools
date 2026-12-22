package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * N-UI-009 §4.3 · HUD 补充文字角色（`HudTextRole`）。
 *
 * 设计系统内部的 [TextStyle] token，**不注册进 M3 Typography**（十五级
 * 字阶一个不动），仅供 HUD 作用域显式消费：
 *
 *  - [Hero]：首页 / 空态唯一主视觉（Rajdhani Bold 大字位，每屏至多一个）；
 *  - [Data] / [DataHero]：数值 / 百分比 / 状态读数（[HudJetBrainsMono]
 *    等宽 + tnum，逐位对齐；百分比 / 温度不得无意义补零，时间按 `HH:mm`
 *    自然补零 —— §4.4）；
 *  - [Micro]：纯装饰微码（9sp，`HudMono.Micro` 同源，[HudJetBrainsMono]）——
 *    不得承载语义、不得进入无障碍树（§2.3 治理）；
 *  - [Code]：终端 / JSON / 包名 / 校验和（[HudJetBrainsMono] 等宽 + tnum）。
 *
 * 语义标签继续走 [HudMono.Label]（11sp）/ [HudMono.Readout]（14sp）；
 * 9sp 只做装饰，不承载可朗读信息（§8.1 无障碍红线）。
 */
object HudTextRole {

    /** 首页 / 空态主视觉（每屏至多一个；Rajdhani Bold 36–40sp 档取中值）。 */
    val Hero: TextStyle = TextStyle(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = 0.3.sp,
    )

    /** 数值 / 百分比 / 状态读数（HUD 等宽字族 + tnum 逐位对齐）。 */
    val Data: TextStyle = TextStyle(
        fontFamily = HudJetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    )

    /** 仪表盘中心大读数（HUD 等宽 Bold 28–32sp 档取中值，tnum）。 */
    val DataHero: TextStyle = TextStyle(
        fontFamily = HudJetBrainsMono,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        fontFeatureSettings = "tnum",
    )

    /** 纯装饰微码（9sp / 12sp；不承载语义、不进无障碍树）。 */
    val Micro: TextStyle = TextStyle(
        fontFamily = HudJetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = HudMono.Micro,
        lineHeight = 12.sp,
    )

    /** 终端 / JSON / 包名 / 校验和（HUD 等宽 12–14sp 档取中值，tnum）。 */
    val Code: TextStyle = TextStyle(
        fontFamily = HudJetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        fontFeatureSettings = "tnum",
    )
}
