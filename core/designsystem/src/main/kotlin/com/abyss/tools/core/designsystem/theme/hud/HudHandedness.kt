package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme

/**
 * N-UI-008 §22 · 按键右手位批次 · 单点裁决。
 *
 * 用户指令（2026-12-14，电池与性能页截图反馈）：「把所有按键全部改为
 * 右手位，不仅是图片上的，所有都要改，仅限于赛博朋克2077主题开启时」
 * —— 与 §15 右舷舰轨 / §16 返回键右舷同源的右舷语汇收口：开启态全部
 * 按键（Button / OutlinedButton / TextButton / ElevatedButton /
 * FilledTonalButton / IconButton）推至其容器的**行尾右舷**，左手拇指
 * 可达性让位右手单手操作。
 *
 * 两个落点（配套使用，缺一不可）：
 *  - **Row 宿主**：首个按键语句前经 `if (hudRightHanded()) { Spacer(
 *    Modifier.weight(1f)) }` 推挤（§16 页头镜像同款 weight 技术）——
 *    首键之前的非按键内容保持左舷，首键起整簇右舷；
 *  - **Column / Box / LazyColumn 宿主**：按键本体挂 [hudRightHand]
 *    修饰符 —— 布局占满容器宽、内容包裹右对齐（fillMaxWidth +
 *    wrapContentSize(End)），同容器其余子件零感知。
 *
 * §24 Row 宿主键回收（2026-12-15，诊断页巨型胶囊遮挡病灶）：
 *  - [hudRightHand] 的 `fillMaxWidth()` 在 Row 作用域会吞满行宽 ——
 *    非权重键先测，饿死后续 weight 推挤 / weight(1f) 标题 / 信息列
 *    （仪表盘「快捷工具」标题逐字竖排即 v0.12.72 实证）；M3 组件
 *    **trailing / trailingContent 槽也是 Row 作用域**（SectionHeader /
 *    InfoRow / ListItem —— ListItem 先测 trailing 后测正文），同样
 *    禁挂：槽位天然位于行尾右舷，无需修饰；
 *  - **悬浮工具栏（FloatingToolbar / AbyssFloatingToolbar）内容槽即
 *    Row 作用域**：键挂 [hudRightHand] 会吞满宿主 Box 全约束，工具栏
 *    容器（CornerFull 容器形 + Surface 底）放大成整屏巨型胶囊遮挡
 *    页面主体，第二键被行耗尽宽度后不可见 —— 右手位改由容器锚点
 *    承载（HUD 开启态 BottomEnd，关闭态原锚点逐字保留，AC-1）；
 *  - 判定法（新增消费点自检）：写 `XxxButton(modifier =
 *    Modifier.hudRightHand(), …)` 前确认**按键的宿主容器不是 Row /
 *    RowScope 槽位**（含组件库 trailing 槽）；是则改用 weight 推挤
 *    或容器锚点，不挂本修饰符。
 *
 * 工程红线：
 *  - **关闭态零漂移（AC-1）**：[hudRightHanded] 返回 false 时 Spacer
 *    不组合、修饰符原样返回 `this`（与 `Modifier.hudHeaderDivider`
 *    早退模式同构）；本文件不改任何既有 pref / Local / 路由；
 *  - **mono 档早退**：与 `hudBranchActive` 同口径（HUD 契约 + mono
 *    双读），mono 整档接管时右手位不生效；
 *  - **边界**：AlertDialog 动作槽（M3 弹窗已右舷排布）、全宽按键 /
 *    分段选择器（右舷天然覆盖）、§16 已镜像页头、横向滚动条
 *    （滚动语义非定位语义）不在改造面；
 *  - **无行为面改动**：onClick / enabled / 触控目标 / 朗读语义全部
 *    原样，本裁决只回答「按键在哪一舷」（§16 同口径）。
 */

/**
 * 按键右手位是否接管 —— 唯一判定入口（消费面禁散落
 * `LocalHudTheme.current != null` 判定漂移，§16 单点裁决口径延续）。
 */
@Composable
fun hudRightHanded(): Boolean = LocalHudTheme.current != null &&
    !LocalMonoTheme.current

/**
 * 按键右手位修饰符（Column / Box / LazyColumn 宿主专用）。
 *
 * HUD 开启态：占满宿主宽 + 内容右对齐 —— 按键视觉落位容器右舷；
 * HUD 关闭态 / mono 档：原样返回（`this`，零漂移）。
 * Row 宿主勿用（RowScope 顺序布局无占位语义，weight 推挤由调用侧
 * Spacer 承担 —— 见文件头 §22/§24 说明；M3 组件 trailing 槽同属
 * Row 作用域，同样勿用）。
 */
@Composable
fun Modifier.hudRightHand(): Modifier {
    if (!hudRightHanded()) return this
    return this
        .fillMaxWidth()
        .wrapContentSize(Alignment.CenterEnd)
}
