package com.abyss.tools.core.designsystem.theme.tufttally

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.abyss.tools.core.designsystem.R

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-016 §3 补强（v0.12.x 精修批次）· 字族落位
 * ═══════════════════════════════════════════════════════════════════
 *
 * SF Pro Expanded / Rounded 无授权（原 Android 化调整 = 系统 Sans + 字重
 * 顶替，圆润感全靠字重硬撑）。精修批次引入开源可商用字体 **Baloo 2**
 * （OFL-1.1，Ek Type —— 圆润 Display 字族，天生毛线手作气质，静态
 * 600/700/800 三档全配齐）：
 *
 *  - 授权：OFL-1.1，可商用可再分发（仓库内随附全文，见
 *    `docs/design-cards/font-licenses/Baloo-2-OFL.txt`）；
 *  - 资产：`res/font/baloo2_{semibold,bold,extrabold}.ttf` —— Latin
 *    子集（每个约 44KB，保留全部排版特性，含 tnum 表格数字）；
 *  - 映射：[TuftTallyDisplayFont] 落 display / counter / figure 位
 *    （ExtraBold 800 实例登记为 Black(900) 与 ExtraBold(800) 两档 ——
 *    Baloo 2 上限即 800，900 请求就近落 800 字面）；[TuftTallyTextFont]
 *    落 title / button / body / meta / tag 位（600/700/800 全对齐
 *    风格卡字重表）；
 *  - 数字位 `tnum`：Baloo 2 原生支持（子集保留 tnum 特性）——
 *    counter / figure 的 `.monospacedDigit()` 语义在真字族上兑现；
 *  - 中文回退：CJK 字形经系统缺省回退链继续渲染，拉丁大字位
 *    （ROW COUNTER / 86 / TONIGHT 类数字与眉标）正是落位点。
 */
val TuftTallyDisplayFont: FontFamily = FontFamily(
    Font(R.font.baloo2_extrabold, weight = FontWeight.Black),
    Font(R.font.baloo2_extrabold, weight = FontWeight.ExtraBold),
)

/** 圆润行文字族：title / button / body / meta / tag 位的字重全档位。 */
val TuftTallyTextFont: FontFamily = FontFamily(
    Font(R.font.baloo2_semibold, weight = FontWeight.SemiBold),
    Font(R.font.baloo2_bold, weight = FontWeight.Bold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.ExtraBold),
    Font(R.font.baloo2_extrabold, weight = FontWeight.Black),
)
