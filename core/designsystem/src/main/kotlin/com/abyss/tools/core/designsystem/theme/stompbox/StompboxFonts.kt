package com.abyss.tools.core.designsystem.theme.stompbox

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.abyss.tools.core.designsystem.R

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-015 §3 补强（v0.12.x 精修批次）· 大标题字族落位
 * ═══════════════════════════════════════════════════════════════════
 *
 * SF Pro Compressed 无授权（原 Android 化调整 = 系统 Sans + 字重 900 顶替，
 * 观感始终「差一口气」）。精修批次引入开源可商用字体 **Archivo Black**
 * （OFL-1.1，Omnibus-Type —— 海报工业风黑体，单字重但天生 Black 字面）
 * 作为海报档大标题 / 标签字族的落位方案：
 *
 *  - 授权：OFL-1.1，可商用可再分发（仓库内随附全文，见
 *    `docs/design-cards/font-licenses/Archivo-Black-OFL.txt`）；
 *  - 资产：`res/font/archivo_black.ttf` —— Latin 子集（47KB，
 *    保留全部排版特性；工具链细节见同目录字体精修说明）；
 *  - 映射：字重统一以 [FontWeight.Black] 登记 —— 900 请求直落，
 *    档内其余字重请求就近落同一字面（海报档「黑重即层级」纪律）；
 *  - 中文回退：CJK 字形不在子集内，经系统缺省回退链继续渲染 ——
 *    海报语汇的大写 / 大字位（TONIGHT / LIVE FEEDBACK / 数字）为拉丁
 *    字符，正是 Archivo Black 的落位点；中文正文观感不受影响。
 *
 * 与 [StompboxTypography] 的分工：body / 等宽元数据位不换字族（海报的
 * 行文可读性优先），display / headline / title / label 位一律经本字族。
 */
val StompboxDisplayFont: FontFamily = FontFamily(
    Font(R.font.archivo_black, weight = FontWeight.Black),
)
