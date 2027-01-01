package com.abyss.tools.core.designsystem.theme.tidelamp

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.abyss.tools.core.designsystem.R

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-020 §3 · 字族落位（SF Pro Rounded → Baloo 2）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡全排版位写 SF Pro Rounded（500/600/700 重）—— 无授权字体，
 * Android 化落位与花环月桂（ARC-017 §3）/ 余烬缎带（ARC-018 §3）同一
 * 先例：开源可商用字族 **Baloo 2**（OFL-1.1，Ek Type —— 圆厚几何
 * Display 字族，字面圆润宽厚，正合风格卡「a single rounded geometric
 * sans」与「family-friendly」的潮灯气质；静态 600/700 档本仓 res/font
 * 已持有、OFL 全文随附 `docs/design-cards/font-licenses/Baloo-2-OFL.txt`
 * —— 零新字体资产、零 APK 体积增量）：
 *
 *  - [TideLampDisplayFont]：display / title / figure / card-title /
 *    section / button 位（700 Bold —— 标题与大数字的「重圆」）；
 *  - [TideLampTextFont]：row-title / body / meta / tab 位（500/600 ——
 *    行文与标签的次级圆厚；风格卡 §3「Medium (500) is the lightest
 *    weight —— regular looks thin on the gradient」，Baloo 2 无 500
 *    静态档，Medium 位由 SemiBold 600 近似承载〔字面圆厚，视觉重量
 *    与 SF Pro Rounded Medium 同档〕，spec §3 登记）；
 *  - 中文回退：CJK 字形经系统缺省回退链渲染；拉丁数字位（12 / 4/7
 *    之类数据）正是落位点，Baloo 2 圆润数字与参考图气质一致；
 *  - 风格卡 §3「one family, weight does the hierarchy」—— 全档仅此
 *    一字族，无第二族；恒 sentence case、无全大写眉题。
 */
val TideLampDisplayFont: FontFamily = FontFamily(
    Font(R.font.baloo2_bold, weight = FontWeight.Bold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.ExtraBold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.Black),
)

/** 圆厚行文字族：row-title / body / meta / tab 位（500/600）。 */
val TideLampTextFont: FontFamily = FontFamily(
    Font(R.font.baloo2_semibold, weight = FontWeight.Medium),
    Font(R.font.baloo2_semibold, weight = FontWeight.SemiBold),
    Font(R.font.baloo2_bold, weight = FontWeight.Bold),
)
