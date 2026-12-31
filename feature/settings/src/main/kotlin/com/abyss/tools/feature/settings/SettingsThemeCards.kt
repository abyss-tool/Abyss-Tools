// 主题卡片族（壁纸桥 / 单色 / 赛博 / 七档静态主题）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.ThemeFlags
import com.abyss.tools.core.common.wallpaper.WallpaperSourceChoice
import com.abyss.tools.core.wallpaperbridge.LocalWallpaperThemeSnapshot
import com.abyss.tools.core.common.background.WallpaperSourceKind
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.wallpaper.LocalWallpaperResolution
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxPosterPreview
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelHeroPreview
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonHeroPreview
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHeroPreview
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampHeroPreview
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelHeroPreview
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelSwatches
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyHeroPreview
import com.abyss.tools.core.designsystem.theme.hud.HudMotion
import com.abyss.tools.core.designsystem.theme.hud.LocalCyberpunkThemeRequester
import com.abyss.tools.core.designsystem.theme.hud.HudDecor
import com.abyss.tools.core.designsystem.theme.hud.HudMono
import com.abyss.tools.core.designsystem.theme.hud.hudMonoStyle

/**
 * ARC-012 §12.4 · theme_mono_v1 灰度 flag：控制设置页「单色界面」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即回
 * 到现有 M3E 玻璃主题，无需回滚二进制）。稳定后再讨论是否默认开启。
 */
internal const val THEME_MONO_V1 = true

/**
 * ARC-014 §9 · theme_cyberpunk_v1 灰度 flag：控制设置页「霓虹夜城」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即
 * 回到现有主题，无需回滚二进制）。与 THEME_MONO_V1 相互独立：两卡同屏
 * 可见，档位互斥由仓储写入侧裁决（后开者胜）。
 */
internal const val THEME_CYBERPUNK_V1 = true

/**
 * N-WP-009 v2（2026-12-11）· wallpaper_bridge_v1 灰度 flag：控制设置页
 * 「系统壁纸桥」一键启动卡可见性（编译期开关；出现回归置 false 即整卡
 * 下线，回滚零成本）。appearance_bg_v1 / dynamic_bg_v1 / wallpaper_v2_v1
 * 三 flag 随「壁纸与背景」页与壁纸源总控卡下线同批删除。
 */
internal const val WALLPAPER_BRIDGE_V1 = true

/**
 * N-WP-009 v2（2026-12-11 · 用户指令「删掉壁纸与背景、壁纸源整个模块」）：
 * `WallpaperSourceCard`（壁纸源总控卡，四选一 + 状态诊断 + 一键修复）显式
 * 删除 —— 壁纸源快捷入口收敛为系统壁纸桥一键启动卡；裁决内核
 * （WallpaperSourceResolver）与存量偏好原样生效，状态诊断行保留在诊断中心。
 */

/**
 * N-WP-008 补丁（用户反馈）· 系统壁纸桥独立一键启动卡（与「单色界面」同级）。
 *
 *  - 一键启动 = [startWallpaperBridge] 显式选「系统桥」：透传升为最高优先级
 *    （AUTO 推导下动态媒体在位时桥让位 ——「开了桥没反应」的让位规则
 *    不再挡路）、旧源开关联动关闭（旧源参数偏好保留，回滚 = 切回零
 *    成本）、桥开关联动打开（探针因 bridgeEnabled 键控即时重跑）；
 *  - 一键停止 = 桥关 + 回 AUTO：不动其他源偏好，按钮语境下给人话反馈；
 *  - 状态行 + T1 色点保留（resolver 终裁结论同源回显，§5.5 文案表）；
 *  - 诚实口径（M1 更新）：透传态玻璃经 T2 位图镜像折射系统壁纸
 *    （静态快照，玻璃调校照常生效）；镜像不可得（动态壁纸无快照 /
 *    OEM 拒读）时玻璃回落 M3 卡面 —— 不冒充实时折射。
 */
@Composable
internal fun WallpaperBridgeCard(
    settings: SettingsRepository,
    backgroundRepository: BackgroundRepository?,
    onFeedback: (String) -> Unit,
) {
    val resolution = LocalWallpaperResolution.current
    val theme = LocalWallpaperThemeSnapshot.current
    val bridgeOn = settings.bridgeEnabled

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "系统壁纸桥（透传）",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "一键把桌面壁纸透入应用背景，动态壁纸照常动",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = {
                    if (bridgeOn) {
                        // 停止：桥关 + 回 AUTO（不动其他源偏好；按钮语境给人话反馈）。
                        settings.bridgeEnabled = false
                        settings.wallpaperSourceChoice = WallpaperSourceChoice.AUTO
                        onFeedback("已停止透传：回退到既有背景链（偏好保留）")
                    } else {
                        startWallpaperBridge(
                            settings = settings,
                            backgroundRepository = backgroundRepository,
                            onFeedback = onFeedback,
                        )
                    }
                },
            ) {
                Text(if (bridgeOn) "停止" else "一键启动")
            }
        }

        if (bridgeOn) {
            // 状态行：resolver 终裁结论（同源状态卡，S3/S5 纪律）。
            val status = when {
                resolution == null -> "裁决未接线"
                resolution.renderedSource == WallpaperSourceKind.SYSTEM_TRANSPARENCY ->
                    "透传壁纸中（含动态壁纸）"
                resolution.requested == WallpaperSourceKind.SYSTEM_TRANSPARENCY ->
                    "本机型不支持透传，已按壁纸配色显示"
                else -> "透传候选待命中（动态背景优先时让位）"
            }
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // T1 语义色点（零权限 WallpaperColors；26 无通道时如实缺席）。
            if (theme != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (theme.isLive) "动态壁纸 · 语义色" else "语义色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    listOfNotNull(
                        theme.primaryColor,
                        theme.secondaryColor,
                        theme.tertiaryColor,
                    ).forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    androidx.compose.ui.graphics.Color(argb)
                                        .copy(alpha = 1f),
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** 系统壁纸桥一键启动（N-WP-009 v2：applySourceChoice 桥分支收口单助手）。 */
private fun startWallpaperBridge(
    settings: SettingsRepository,
    backgroundRepository: BackgroundRepository?,
    onFeedback: (String) -> Unit,
) {
    val controller = InAppWallpaperController.liveOrNull()
    // 源联动：关旧源（开新源 = 桥；旧源参数偏好保留不删，回滚零成本）。
    settings.bgEnabled = false
    controller?.disable()
    backgroundRepository?.update { it.copy(enabled = false) }
    settings.bridgeEnabled = true
    settings.wallpaperSourceChoice = WallpaperSourceChoice.SYSTEM_BRIDGE
    onFeedback("系统桥已启用：桌面壁纸将透入应用背景")
}

/**
 * N-WP-009 v2：`DynamicBackgroundUnavailableCard` 与 `BackgroundBlurCard`
 * （背景与模糊卡）随「壁纸与背景」页下线同批删除；静态背景仍可经壁纸包
 * 直通（MpkgOpenActivity / MpkgScanScreen）设置，调校项回默认值。
 */

/**
 * 单色界面开关（ARC-012 D-8）：零色相黑白灰主题档 —— 开启后动态取色
 * 自动失效、玻璃底栏收敛为中性实底；关闭即回到现有玻璃主题。
 */
@Composable
internal fun MonoThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "单色界面",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "零色相黑白灰主题 · 开启后动态取色自动失效",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.monoTheme,
                onCheckedChange = { settings.monoTheme = it },
            )
        }
    }
}

/** §28 设置卡「区域 // ZONE」展示序：公共区 → 限制区 → 危险区（参考视频升序）。 */
private val HudZoneOrder: List<CyberpunkAccent> = listOf(
    CyberpunkAccent.NEON_CYAN,
    CyberpunkAccent.FLUX_YELLOW,
    CyberpunkAccent.EYE_RED,
)

/**
 * 赛博朋克2077主题卡（ARC-014 D-3 → FEAT-046 M2 命名 → N-UI-008 合并
 * 批次）：「赛博朋克2077」与「深渊 HUD」两主题卡合并后的唯一主题卡 ——
 * 深渊 HUD 渲染主线（近黑底 + 结构线栅格 + 切角卡面 + 四档动效），开启
 * 后动态取色自动失效；与单色界面互斥（后开者胜，写入侧经 ThemeFlags
 * 单点裁决）；关闭即回到现有主题。
 *
 * 合并批次（用户指令「合并赛博朋克2077和深渊HUD为赛博朋克2077，以深渊
 * HUD为主，将强调色切换改为随机界面随机触发」）：
 *  - 原深渊 HUD 独立卡的动效四档与内嵌预览随卡并入（独立 pref
 *    abyss_hud_theme 存储不动，AC-10 隔离延续）；
 *  - 强调色（义眼红 / 霓虹青 / 荧光黄）改**随机界面随机触发**换装 ——
 *    CyberpunkAccentRandomizer 在界面导航时以 1/3 概率随机翻转（结果
 *    写入 theme_cyberpunk_accent，与展示态同源）；FEAT-046 M4 的单控
 *    点击轮换 UI 退役，本卡只读展示当前档（色样平滑换色 + 换装说明）。
 */
@Composable
internal fun CyberpunkThemeCard(
    settings: SettingsRepository,
    hudTheme: HudThemeController?,
) {
    // N-UI-009 §5.3：开关经主题切换请求通道（请求 → 覆盖 → 提交 → 揭示）
    //—— 设置写入发生在幕布不透明后；无宿主（预览 / 单测 / 旧宿主）时
    // fallback 直写，稳定壳仍生效（不再强制回首页）。
    val requester = LocalCyberpunkThemeRequester.current
    val themeTransitioning = requester?.isTransitioning?.value ?: false
    val accent = settings.cyberpunkAccent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    // v0.12.32（FEAT-046 M2 命名裁决）：主题档用户面命名对齐参考
                    // 图口径 —— 「赛博朋克2077」（设置卡唯一命名点；档内皮肤卡与
                    // ARC-014 规格术语不变，代码零改名）。
                    text = "赛博朋克2077",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "实底画布让位壁纸 · 底部舰坞 · 区域随机换装",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.cyberpunkTheme,
                // N-UI-009 FR-017：转场期间 disabled（TalkBack 可读），
                // 不得双重提交；快速重复点击由控制器忽略（FR-006）。
                enabled = !themeTransitioning,
                onCheckedChange = { enabled ->
                    val r = requester
                    if (r != null) {
                        r.requestCyberpunkTheme(enabled)
                    } else {
                        settings.cyberpunkTheme = enabled
                    }
                },
            )
        }
        // N-UI-009 FR-017：转场期间旁路状态行（同步中；完成态由 Switch
        // 真实状态朗读，不依赖颜色单独表意）。
        if (themeTransitioning) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = "LINK SYNC // 同步中",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (settings.cyberpunkTheme) {
            // ── 合并批次 · 动效四档（原深渊 HUD 卡内嵌项随卡并入）─────────
            // 独立 pref abyss_hud_theme 存储（AC-10 隔离延续）；fail-closed
            // 解析回落 FULL；null = 宿主未接线不渲染（缺省零破坏）。
            if (hudTheme != null) {
                Spacer(Modifier.size(12.dp))
                Text(
                    text = "动效 // MOTION",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                // ── 融合批次（2026-12-14 用户指令「把四个动效融合为一个，随机
                // 触发切换」）：四档收敛为唯一「融合动效」入口；四档成为随机池，
                // App 壳在界面导航时以 1/3 概率随机换档（HudMotionFusion）。
                FilterChip(
                    selected = hudTheme.hudMotion == HudMotion.FUSION,
                    onClick = { hudTheme.hudMotion = HudMotion.FUSION },
                    label = {
                        Text(
                            text = HudMotion.FUSION.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "四档随机切换 · 当前 ${hudTheme.effectiveMotion.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
            }
            // 合并批次（用户指令「将强调色切换改为随机界面随机触发」）延续：
            // 随机换装结果写入 theme_cyberpunk_accent，与展示态同源 —— 换装后
            // 本面板即时刷新；整树换装过渡由 HudTheme wrapper 的
            // animateHudScheme 承接（420ms 线族 + 面板阶梯渐变）。
            // ── §28 视频贴近重构 · 区域 // ZONE（参考视频「区域设置」面板）──
            // 只读展示态：强调色 = 区域状态（危险区 / 公共区 / 限制区），换装
            // 仍由 CyberpunkAccentRandomizer 在界面导航时随机触发（用户指令
            // 「将强调色切换改为随机界面随机触发」延续，本面板不新增点击换装）；
            // 当前行即时刷新（随机换装后 theme_cyberpunk_accent 同源）。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "区域 // ZONE",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = HudDecor.ZONE_ACTIVE,
                    style = hudMonoStyle(HudMono.Label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
            Spacer(Modifier.size(8.dp))
            // 展示序 = 参考视频「公共区 → 限制区 → 危险区」升序
            HudZoneOrder.forEach { entry ->
                HudZoneRow(entry = entry, current = entry == accent)
                Spacer(Modifier.size(6.dp))
            }
            Text(
                text = "随机换装中 · 随界面导航触发",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            // ── 合并批次 · 内嵌预览（预览即所得，令牌同源）────────────────
            if (hudTheme != null) {
                Spacer(Modifier.size(12.dp))
                HudPreviewPanel(
                    hudTheme.effectiveMotion,
                    fusion = hudTheme.hudMotion == HudMotion.FUSION,
                )
            }
        }
    }
}

/**
 * ARC-015 §9 · theme_stompbox_v1 灰度 flag：控制设置页「演出海报」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即整卡
 * 下线，回滚零成本）。与 THEME_MONO_V1 / THEME_CYBERPUNK_V1 相互独立：三卡
 * 同屏可见，档位互斥由仓储写入侧裁决（后开者胜）。
 */
internal const val THEME_STOMPBOX_V1 = true

/**
 * ARC-016 §9 · theme_tuft_v1 灰度 flag：控制设置页「毛线计数」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即整卡
 * 下线，回滚零成本）。与 THEME_MONO_V1 / THEME_CYBERPUNK_V1 /
 * THEME_STOMPBOX_V1 相互独立：四卡同屏可见，档位互斥由仓储写入侧裁决
 *（后开者胜）。
 */
internal const val THEME_TUFT_V1 = true

/**
 * ARC-017 §9 · theme_posy_v1 灰度 flag：控制设置页「花环月桂」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即
 * 整卡下线，回滚零成本）。与 THEME_MONO_V1 / THEME_CYBERPUNK_V1 /
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 相互独立：五卡同屏可见，档位互斥
 * 由仓储写入侧裁决（后开者胜）。
 */
internal const val THEME_POSY_V1 = true

/**
 * ARC-018 §9：余烬缎带（Ember Ribbon）主题卡灰度位 —— 与
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 / THEME_POSY_V1 相互独立：六卡
 * 同屏可见，档位互斥经 ThemeFlags 六档单点裁决。
 */
internal const val THEME_EMBER_V1 = true

/**
 * ARC-019 §9：象牙潮汐（Ivory Tide）主题卡灰度位 —— 与
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 / THEME_POSY_V1 / THEME_EMBER_V1
 * 相互独立：七卡同屏可见，档位互斥经 ThemeFlags 七档单点裁决（出现
 * 对比度 / 门禁 / 真机回归问题时置 false 即整卡下线，回滚零成本）。
 */
internal const val THEME_IVORY_V1 = true

/**
 * ARC-020 §9：潮灯（Tide Lamp）主题卡灰度位 —— 与 THEME_STOMPBOX_V1 /
 * THEME_TUFT_V1 / THEME_POSY_V1 / THEME_EMBER_V1 / THEME_IVORY_V1 相互
 * 独立：八卡同屏可见，档位互斥经 ThemeFlags 八档单点裁决（出现对比度 /
 * 门禁 / 真机回归问题时置 false 即整卡下线，回滚零成本）。
 */
internal const val THEME_TIDELAMP_V1 = true

/**
 * ARC-021 §9：糖果转盘（Candy Wheel）主题卡灰度位 —— 与
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 / THEME_POSY_V1 / THEME_EMBER_V1 /
 * THEME_IVORY_V1 / THEME_TIDELAMP_V1 相互独立：九卡同屏可见，档位互斥
 * 经 ThemeFlags 九档单点裁决（出现对比度 / 门禁 / 真机回归问题时置
 * false 即整卡下线，回滚零成本）。
 */
internal const val THEME_CANDYWHEEL_V1 = true

/**
 * 演出海报（Stompbox Gig）主题卡（ARC-015）：奶油画布 + 墨描边 + 硬投影
 * + 方角字阶的海报墙档 —— 卡内嵌 [StompboxPosterPreview] 海报标本（预览
 * 即所得：令牌同源自 designsystem 调色板层）；与单色 / 赛博互斥（后开
 * 者胜，写入侧经 ThemeFlags 三档单点裁决）；关闭即回到现有主题。
 */
@Composable
internal fun StompboxThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "演出海报 · Stompbox Gig",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "奶油画布 · 黑描边硬投影 · 与单色/赛博互斥",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.stompboxTheme,
                onCheckedChange = { settings.stompboxTheme = it },
            )
        }
        // ARC-015 §9：内嵌海报标本（预览即所得，令牌同源）
        StompboxPosterPreview()
    }
}

/**
 * 毛线计数（Tuft Tally）主题卡（ARC-016）：奶油画布 + 玫瑰波浪 + 深红
 * 描边贴纸卡 + 实心投影边 + 火焰橙唯一主操作的贴纸档 —— 卡内嵌
 * [TuftTallyHeroPreview] 贴纸标本（预览即所得：令牌同源自 designsystem
 * 调色板层）；与单色 / 赛博 / 海报互斥（后开者胜，写入侧经 ThemeFlags
 * 四档单点裁决）；关闭即回到现有主题。
 */
@Composable
internal fun TuftTallyThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "毛线计数 · Tuft Tally",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "奶油贴纸 · 深红描边投影边 · 与单色/赛博/海报互斥",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.tuftTheme,
                onCheckedChange = { settings.tuftTheme = it },
            )
        }
        // ARC-016 §9：内嵌贴纸标本（预览即所得，令牌同源）
        TuftTallyHeroPreview()
    }
}

/**
 * 花环月桂（Posy Laurel）主题卡（ARC-017）：冷调米白画布 + 白色日光
 * 放射 + 无描边白卡淡紫柔影 + 珊瑚唯一主操作 + 月桂对加冕大数字 +
 * 扇贝形家族的贺卡档 —— 卡内嵌 [PosyLaurelHeroPreview] 贺卡标本
 *（预览即所得：令牌同源自 designsystem 调色板层）；与单色 / 赛博 /
 * 海报 / 毛线计数互斥（后开者胜，写入侧经 ThemeFlags 五档单点裁决）；
 * 关闭即回到现有主题。
 */
@Composable
internal fun PosyLaurelThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "花环月桂 · Posy Laurel",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "米白贺卡 · 珊瑚月桂 · 与单色/赛博/海报/毛线计数互斥",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.posyTheme,
                onCheckedChange = { settings.posyTheme = it },
            )
        }
        // ARC-017 §9：内嵌贺卡标本（预览即所得，令牌同源）
        PosyLaurelHeroPreview()
    }
}

/**
 * 余烬缎带（Ember Ribbon）主题卡（ARC-018）：暖黑画布 + 顶缘辉光 +
 * 熔岩声波缎带（紫→洋红→珊瑚→橙→金，1pt 白峰线，模糊+清晰双层）+
 * 琥珀渐变唯一主操作 + 金=选中态的暗房档 —— 卡内嵌
 * [EmberRibbonHeroPreview] 缎带标本（预览即所得：令牌同源自
 * designsystem 调色板层）；与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂
 * 互斥（后开者胜，写入侧经 ThemeFlags 六档单点裁决）；关闭即回到
 * 现有主题。
 */
@Composable
internal fun EmberRibbonThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "余烬缎带 · Ember Ribbon",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "暖黑暗房 · 熔岩缎带 · 与单色/赛博/海报/毛线/月桂互斥",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.emberTheme,
                onCheckedChange = { settings.emberTheme = it },
            )
        }
        // ARC-018 §9：内嵌缎带标本（预览即所得，令牌同源）
        EmberRibbonHeroPreview()
    }
}

/**
 * 象牙潮汐（Ivory Tide）主题卡（ARC-019）：暖象牙纸 + 衬线正文 +
 * 潮汐即状态（粉蓝聆听 / 腮红播讲 / 沙金静息）+ 半透白胶囊三圆主
 * 控制器 + 发丝线分隔的纸面档 —— 卡内嵌 [IvoryTideHeroPreview]
 * 标本（预览即所得：令牌同源自 designsystem 调色板层）；与单色 /
 * 赛博 / 海报 / 毛线计数 / 花环月桂 / 余烬缎带互斥（后开者胜，写入侧
 * 经 ThemeFlags 七档单点裁决）；关闭即回到现有主题。
 */
@Composable
internal fun IvoryTideThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "象牙潮汐 · Ivory Tide",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "象牙纸衬线 · 潮汐即状态 · 与单色/赛博/海报/毛线/月桂/缎带互斥",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.ivoryTheme,
                onCheckedChange = { settings.ivoryTheme = it },
            )
        }
        // ARC-019 §9：内嵌潮汐标本（预览即所得，令牌同源）
        IvoryTideHeroPreview()
    }
}

/**
 * 潮灯（Tide Lamp）主题卡（ARC-020）：水色→泡沫白渐变画布 + 奶油
 * 卡面 1.2dp 海玻璃描边 + 深青墨圆体字阶 + 青蓝品牌实心 + 黄油唯一
 * 暖音 + 浮动奶油底栏的睡前浅水档 —— 卡内嵌 [TideLampHeroPreview]
 * 标本（预览即所得：令牌同源自 designsystem 调色板层）；与单色 /
 * 赛博 / 海报 / 毛线计数 / 花环月桂 / 余烬缎带 / 象牙潮汐互斥（后开者
 * 胜，写入侧经 ThemeFlags 八档单点裁决）；关闭即回到现有主题。
 */
@Composable
internal fun TideLampThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "潮灯 · Tide Lamp",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "浅水渐变 · 奶油描边卡 · 黄油唯一暖音 · 与单色/赛博/海报/毛线/月桂/缎带/象牙互斥",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.tideLampTheme,
                onCheckedChange = { settings.tideLampTheme = it },
            )
        }
        // ARC-020 §9：内嵌潮灯标本（预览即所得，令牌同源）
        TideLampHeroPreview()
    }
}

/**
 * 糖果转盘（Candy Wheel）主题卡（ARC-021）：掌上糖果机档 —— 单色
 * 糖果塑料机身画布（3% 颗粒 + 亮倒角 + 四角螺丝）+ 近黑显示窗卡面 +
 * 环色 accent + 黄状态点 / 珊瑚破坏 / 石墨保存的色彩纪律 —— 卡内嵌
 * [CandyWheelHeroPreview] 标本（预览即所得：令牌同源自 designsystem
 * 调色板层）与 [CandyWheelSwatches] 机身五选一选择器（风格卡 §4
 *「Swatches: 5 × 30pt circles … current body = 2pt white ring」）；
 * 与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂 / 余烬缎带 / 象牙潮汐 /
 * 潮灯互斥（后开者胜，写入侧经 ThemeFlags 九档单点裁决）；关闭即回
 * 到现有主题。
 */
@Composable
internal fun CandyWheelThemeCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "糖果转盘 · Candy Wheel",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "糖果机身 · 近黑显示窗 · 环色控制条 · 与单色/赛博/海报/毛线/月桂/缎带/象牙/潮灯互斥",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.candyWheelTheme,
                onCheckedChange = { settings.candyWheelTheme = it },
            )
        }
        // ARC-021 §9：内嵌糖果机标本（预览即所得，令牌同源；机身随选择器即时换色）
        CandyWheelHeroPreview(body = settings.candyWheelBody)
        // ARC-021 §4.12：机身五选一色板（30pt 圆 + 当前 2pt 白环；44dp 触达区）
        CandyWheelSwatches(
            selected = settings.candyWheelBody,
            onPick = { settings.candyWheelBody = it },
        )
    }
}
