package com.abyss.tools.core.designsystem.theme.posylaurel

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.abyss.tools.core.designsystem.R

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-017 §3 · 字族落位（SF Pro Rounded → Baloo 2）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡全排版位写 SF Pro Rounded（600/700/800 重）—— 无授权字体，
 * Android 化落位与 Tuft Tally（ARC-016 §3 补强）同一先例：开源可商用
 * 字族 **Baloo 2**（OFL-1.1，Ek Type —— 圆厚 Display 字族，字面圆润
 * 宽厚，正合风格卡「heavy rounded type」的庆祝贺卡气质；静态 600/700/
 * 800 三档全配齐，本仓 res/font 已持有、OFL 全文随附
 * `docs/design-cards/font-licenses/Baloo-2-OFL.txt`）：
 *
 *  - [PosyLaurelDisplayFont]：figure / figure-small / display / title /
 *    card-title / section 位（700/800 —— hero 数字与标题的「重圆」）；
 *  - [PosyLaurelTextFont]：row-title / button / body / meta / kicker /
 *    tab 位（600/700 —— 行文与标签的次级圆厚）；
 *  - 中文回退：CJK 字形经系统缺省回退链渲染；拉丁数字位（40 / 164 /
 *    +7.2 之类大数字）正是落位点，Baloo 2 圆润数字与参考图气质一致；
 *  - 风格卡 §7 Don't「不混入尖角字族」—— 全档仅此一字族，无第二族。
 */
val PosyLaurelDisplayFont: FontFamily = FontFamily(
    Font(R.font.baloo2_bold, weight = FontWeight.Bold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.ExtraBold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.Black),
)

/** 圆厚行文字族：row-title / button / body / meta / kicker / tab 位。 */
val PosyLaurelTextFont: FontFamily = FontFamily(
    Font(R.font.baloo2_semibold, weight = FontWeight.SemiBold),
    Font(R.font.baloo2_bold, weight = FontWeight.Bold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.ExtraBold),
)
