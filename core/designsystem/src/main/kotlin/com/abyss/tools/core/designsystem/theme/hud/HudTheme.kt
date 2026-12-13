package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.abyss.tools.core.designsystem.theme.AbyssSystemBarIcons
import com.abyss.tools.core.designsystem.theme.CyberpunkAccentRandomizer
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkAccent
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import kotlin.random.Random

/**
 * N-UI-008 §2.1 / M5.1 · 深渊 HUD 主题 wrapper —— 唯一装配通道
 * → 合并批次（赛博朋克2077 = 深渊HUD主线）唯一主题入口。
 *
 * 只在本子树内 `provides` [LocalHudTheme]（旁路 Local）；**不**改写既有
 * `LocalAbyssGlassPalette` / LocalMonoTheme。HUD 作用域内由本 wrapper
 * 派生独立的 MaterialTheme typography（等宽标题/标签）与直角 shapes。
 *
 * M5.1 全局覆盖修复（用户反馈「一级界面 / 二级页面 / 三级页面无法适配」）：
 * 九处锚点改造只能覆盖 `AbyssCard` / `Components` / `Glass` 等组件，页面里
 * 大量 `Surface` / `Scaffold` / `ListItem` 仍直接消费 `MaterialTheme.colorScheme`，
 * 于是页面仍是默认蓝黑。现 wrapper 在 HUD 作用域内以 [hudColorScheme]
 * 派生一层**新的** `MaterialTheme`，让全部 M3 组件自动获得红黑战术色：
 *  - 派生的是新实例，**不回写** AbyssTheme 原 colorScheme / 任何既有 pref；
 *  - 仅 `enabled && !mono` 时派生 —— mono 档整档优先，HUD 不接管（渲染
 *    共存裁决，档位值零读写）。合并批次：`enabled` 由四装配点接
 * `settings.cyberpunkTheme`（赛博朋克2077 唯一主题卡开关，与 mono 经
 *    ThemeFlags「后开者胜」互斥），原深渊 HUD 独立开关键（theme_hud_
 *    enabled）不再读取；
 *  - 关闭态 `LocalHudTheme = null` 且不包 `MaterialTheme`，默认路径逐字
 *    不变（AC-1 零漂移）。
 *
 * 合并批次 · 强调色线族换装：wrapper 读取 [LocalCyberpunkAccent]（AbyssTheme
 * 注入 —— 义眼红 / 霓虹青 / 荧光黄），以 [hudColorScheme] 分发线族并以
 * [animateHudScheme] 平滑过渡（420ms，减弱动效降级直切）；强调色随机
 * 翻转由 [com.abyss.tools.core.designsystem.theme.CyberpunkAccentRandomizer]
 * 在 App 壳（随机界面随机触发）与设置页展示共同驱动 —— 换装经同一数据
 * 链（SettingsRepository → AbyssTheme → 本 wrapper）收敛，无第二通道。
 *
 * 装配点：根 Composable（MainActivity）+ 三个独立 composition 宿主
 * （过渡壳背景宿主 / 分页 tab 宿主 / mpkg 打开页）—— 四处均放在
 * `AbyssTheme` **内侧**，以读取 mono 档位与强调色。
 *
 * 注意：本 wrapper **不消费** Material You 取色结果（HudTokens 骨架 +
 * 线族冻结表固定口径，§2.2）；`dynamicColor` 等既有开关保持用户原值，由
 * AbyssTheme 原样装配（赛博档开启时动态取色照旧短路失效）。
 */
@Composable
fun HudTheme(
    enabled: Boolean,
    motion: HudMotion = HudMotion.FULL,
    content: @Composable () -> Unit,
) {
    // mono 档为整档替换，早退优先；合并批次后赛博档即本主题（HUD 主线），
    // 互斥由 ThemeFlags 写入侧单点裁决，此处 mono 兜底防御延续。
    val mono = LocalMonoTheme.current
    val hudActive = enabled && !mono
    // 系统减弱动效的只读裁决不在此处内联 —— 消费方经 resolvedMotionProfile()
    // 单点解析（本 wrapper 只下发用户所选档位，保持契约纯数据）。
    val contract = if (hudActive) {
        remember(motion) { DefaultHudTheme(motion) }
    } else {
        null
    }
    CompositionLocalProvider(LocalHudTheme provides contract) {
        if (hudActive) {
            // 合并批次：强调色线族分发 + 420ms 换装过渡（骨架冻结共享，
            // 详见 HudColorScheme.kt / animateHudScheme）。
            val accent = LocalCyberpunkAccent.current
            // §15 去白批次：字色 = 未启用两强调色中随机选择（用户指令
            // 「不允许出现白色，字体颜色用强调色未被启用的两个颜色中随机
            // 选择」）—— rollTextAccent 纯裁决 + remember(accent) 挂接：
            // 强调色每次换装（随机界面随机触发）字色同批重掷，无第二
            // 持久化键 / 无第二数据链；fail-closed 恒有值（永不白、永不
            // 当前档）。
            val textAccent = remember(accent) {
                CyberpunkAccentRandomizer.rollTextAccent(accent, Random.nextFloat())
            }
            val baseTypography = MaterialTheme.typography
            val hudType = remember(baseTypography) { hudTypography(baseTypography) }
            MaterialTheme(
                colorScheme = animateHudScheme(hudColorScheme(accent, textAccent)),
                typography = hudType,
                // §15 赛博直角批次：HUD 作用域内 M3 形状阶梯整档替换为
                // 全零阶梯（用户裁决「赛博朋克2077开启时不允许有圆角」）——
                // 关闭态不进本分支，AbyssShapes 基线逐字保留（AC-1）。
                shapes = HudNoRoundShapes,
                motionScheme = MaterialTheme.motionScheme,
                content = {
                    // HUD 派生色板恒为近黑底；按派生后的实际背景同步系统栏
                    // 图标，覆盖 AbyssTheme 外层基于普通色板做出的初判。
                    AbyssSystemBarIcons(MaterialTheme.colorScheme.background)
                    content()
                },
            )
        } else {
            content()
        }
    }
}
