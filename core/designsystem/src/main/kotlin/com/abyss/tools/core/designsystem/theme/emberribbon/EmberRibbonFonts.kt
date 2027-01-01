package com.abyss.tools.core.designsystem.theme.emberribbon

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.abyss.tools.core.designsystem.R

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-018 §3 · 字族落位（SF Pro Rounded → Baloo 2）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡全排版位写 SF Pro Rounded（500–800 重）—— 无授权字体，
 * Android 化落位与 Posy Laurel（ARC-017 §3）/ Tuft Tally（ARC-016
 * §3 补强）同一先例：开源可商用字族 **Baloo 2**（OFL-1.1，Ek Type
 * —— 圆厚 Display 字族），静态 600/700/800 三档本仓 res/font 已持有、
 * OFL 全文随附 `docs/design-cards/font-licenses/Baloo-2-OFL.txt`：
 *
 *  - [EmberRibbonDisplayFont]：figure / display / title / section 位
 *    （800 —— 「anything named」的重圆，缎带场上的大数字与大标题）；
 *  - [EmberRibbonTextFont]：row-title / button / chip / meta / eyebrow
 *    / tab 位（600/700 —— 「anything described」的次级圆厚）；
 *  - 中文回退：CJK 字形经系统缺省回退链渲染；拉丁数字位（1,284 /
 *    38% / 1:36 之类大数字与百分比）正是落位点；
 *  - 风格卡 §3「one rounded family」—— 全档仅此一字族，无第二族。
 */
val EmberRibbonDisplayFont: FontFamily = FontFamily(
    Font(R.font.baloo2_bold, weight = FontWeight.Bold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.ExtraBold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.Black),
)

/** 圆厚行文字族：row-title / button / chip / meta / eyebrow / tab 位。 */
val EmberRibbonTextFont: FontFamily = FontFamily(
    Font(R.font.baloo2_semibold, weight = FontWeight.SemiBold),
    Font(R.font.baloo2_bold, weight = FontWeight.Bold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.ExtraBold),
)
