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
 * → N-UI-009 §5.1 · 稳定主题壳：修复「开 / 关主题强制返回首页」。
 *
 * ## 稳定壳裁决（N-UI-009 D-01 / D-04）
 *
 *  - **恒定结构**：active / inactive 两态都经过**同一个** [MaterialTheme]
 *    调用点，[content] 只有一个调用位置 —— 开关切换只换样式值，不改变
 *    内容树的 composition identity。旧实现 `if (hudActive) MaterialTheme
 *    { content() } else content()` 会在开关时把整棵内容树移入 / 移出
 *    composition group，`rememberSaveable` 以组合位置为键，组身份变化
 *    直接丢弃旧状态（返回栈被重置回 Dashboard、滚动位置丢失 —— 即
 *    「强制回首页」根因，§1.1）。
 *  - **关闭态逐字段等价**：inactive 的 colorScheme / typography / shapes
 *    与进入 wrapper 前逐字段相等（不要求同一实例）：scheme 经
 *    [animateHudScheme]（目标 = baseScheme，动画零帧直通）、typography /
 *    shapes 原实例回传；`LocalHudTheme == null`（AC-1 零漂移延续）。
 *  - **不使用 identity API**：内部不用 `key(active)` 包裹 content，不用
 *    `movableContentOf` 等改变 identity 的 API；主题动效由外层信号幕布
 *    （N-UI-009 §5.5）承担，不通过改变结构「制造动画」。
 *  - **系统栏单点**：`AbyssSystemBarIcons` 只保留本 wrapper 内这一处调用
 *    （HUD 黑底 / 普通底切换时同步系统栏图标；AbyssTheme 外层既有同款
 *    调用由本处覆盖，避免双写漂移）。
 *
 * ## snapScheme（N-UI-009 D-03 / §5.4 SWAPPING）
 *
 * 由主题转场控制器在 `COVERING` 起置 true、`IDLE` 置 false：主题开关时
 * 跳过 420ms 线族渐变直接落位，确保幕布揭示前颜色已就位（「幕布已开、
 * 颜色还在跳」根治）；**强调色随机换装仍走 420ms 渐变**（snapScheme
 * 恒 false，§12 风险表口径）。
 *
 * 其余裁决（合并批次）延续：只在本子树内 `provides` [LocalHudTheme]（旁路
 * Local，不改写既有 `LocalAbyssGlassPalette` / LocalMonoTheme）；mono 档
 * 整档优先（早退兜底防御延续）；强调色线族 + 随机字色（§15 去白）分发
 * 不变；赛博直角阶梯（HudNoRoundShapes）不变；不消费 Material You 取色
 * 结果。装配点：根 Composable（MainActivity）+ 三个独立 composition 宿主
 * （过渡壳背景宿主 / 分页 tab 宿主 / mpkg 打开页），四处均放在 AbyssTheme
 * **内侧**。
 */
@Composable
fun HudTheme(
    enabled: Boolean,
    motion: HudMotion = HudMotion.FULL,
    snapScheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    // mono 档为整档替换，早退优先；合并批次后赛博档即本主题（HUD 主线），
    // 互斥由 ThemeFlags 写入侧单点裁决，此处 mono 兜底防御延续。
    val mono = LocalMonoTheme.current
    val hudActive = enabled && !mono
    // 系统减弱动效的只读裁决不在此处内联 —— 消费方经 resolvedMotionProfile()
    // 单点解析（本 wrapper 只下发用户所选档位，保持契约纯数据）。

    // ── 稳定壳：进入 wrapper 前的主题值先快照，两态共用同一派生链 ──────
    val baseScheme = MaterialTheme.colorScheme
    val baseTypography = MaterialTheme.typography
    val baseShapes = MaterialTheme.shapes

    // 合并批次：强调色线族分发 + 420ms 换装过渡（骨架冻结共享，详见
    // HudColorScheme.kt / animateHudScheme）。
    val accent = LocalCyberpunkAccent.current
    // §15 去白批次：字色 = 未启用两强调色中随机选择（用户指令「不允许出现
    // 白色，字体颜色用强调色未被启用的两个颜色中随机选择」）——
    // rollTextAccent 纯裁决 + remember(accent) 挂接：强调色每次换装（随机
    // 界面随机触发）字色同批重掷，无第二持久化键 / 无第二数据链；
    // fail-closed 恒有值（永不白、永不当前档）。N-UI-009 §4.5 护栏：掷签
    // 粒度固定在 wrapper（同一 composition host 内一致，不逐行重掷）。
    val textAccent = remember(accent) {
        CyberpunkAccentRandomizer.rollTextAccent(accent, Random.nextFloat())
    }
    // 目标值：开启态 = HUD 派生色板；关闭态 = 进入 wrapper 前的原值。
    val targetScheme = if (hudActive) {
        hudColorScheme(accent, textAccent)
    } else {
        baseScheme
    }
    // 稳定壳派发链（§5.1）：
    //  - **animateHudScheme 恒调用**（动画节点恒在树内，规格红线）：条件组合
    //    调用会让后续 content 的组合槽位漂移 —— rememberSaveable 身份丢失 =
    //    「强制回首页」复发的结构性根因（HudThemeStateRetentionTest 钉死）；
    //  - 开启 + snapScheme（主题转场 SWAPPING）→ 直接落位 targetScheme，
    //    跳过 420ms 线族渐变（幕布揭示前颜色已就位，AC-04）；
    //  - 开启 + 非 snap（强调色随机换装 / fallback 直开）→ animatedScheme
    //    420ms 平滑过渡（换装链路零回归）；
    //  - 关闭态 → baseScheme **原实例**回传（material3 ColorScheme 未覆写
    //    equals，实例同一是「零漂移」的最强口径，AC-1；animateHudScheme
    //    结果弃用但调用保留 —— 槽位占用恒定）。
    val animatedScheme = animateHudScheme(targetScheme)
    val scheme = when {
        !hudActive -> baseScheme
        snapScheme -> targetScheme
        else -> animatedScheme
    }

    // N-UI-009 §4：字族映射改 role-aware（Rajdhani 标题 / 标签，正文系统
    // 字体，读数等宽经 HudTextRole）；关闭态原 typography 实例回传。
    val hudType = remember(baseTypography) { hudTypography(baseTypography) }
    val typography = if (hudActive) hudType else baseTypography
    // §15 赛博直角批次：HUD 作用域内 M3 形状阶梯整档替换为全零阶梯（用户
    // 裁决「赛博朋克2077开启时不允许有圆角」）；关闭态 AbyssShapes 基线
    // 实例回传（AC-1）。
    val shapes = if (hudActive) HudNoRoundShapes else baseShapes
    val rememberedContract = remember(motion) { DefaultHudTheme(motion) }
    val contract = if (hudActive) rememberedContract else null

    CompositionLocalProvider(LocalHudTheme provides contract) {
        // 稳定壳核心：MaterialTheme 恒在树内、content() 唯一调用点 ——
        // 开关只换 colorScheme / typography / shapes 的值，不换结构。
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = shapes,
            motionScheme = MaterialTheme.motionScheme,
        ) {
            // 唯一调用点：HUD 黑底 / 普通底切换时同步系统栏图标。
            AbyssSystemBarIcons(MaterialTheme.colorScheme.background)
            content()
        }
    }
}
