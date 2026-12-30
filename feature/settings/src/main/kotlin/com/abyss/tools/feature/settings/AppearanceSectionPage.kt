// 界面分区页（外观总览 + 壁纸 / 玻璃 / 图标三级详情）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.LauncherIconGateway
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.wallpaper.CustomWallpaperBody
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import java.util.Locale
import kotlinx.coroutines.launch
import com.abyss.tools.core.designsystem.theme.hud.HudSnackbarHost

@Composable
internal fun AppearanceSectionPage(
    settings: SettingsRepository,
    launcherIcons: LauncherIconGateway,
    onOpenAppearanceDetail: ((String) -> Unit)? = null,
    // N-BG-001 §3.2：动态背景仓储（系统壁纸桥一键启动的源联动消费）。
    backgroundRepository: BackgroundRepository? = null,
    // N-UI-006：自定义壁纸状态徽章（应用内壁纸控制器注入；null = 未接线）。
    wallpaper: InAppWallpaperController? = null,
    // N-UI-008：深渊 HUD 独立主题控制器（旁路皮肤，不互斥不联动不重置）。
    hudTheme: HudThemeController? = null,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(title = "外观")
            // ARC-012 §12.4：单色 Mono 开关（灰度入口，theme_mono_v1 控制
            // 可见性；关闭即回滚，无需回滚二进制）
            if (THEME_MONO_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                    MonoThemeCard(settings)
                }
            }
            // ARC-014 §9（FEAT-046 M2 命名）→ N-UI-008 合并批次：赛博朋克
            // 2077 唯一主题卡（灰度入口，theme_cyberpunk_v1 控制可见性；
            // 与单色界面互斥 —— 后开者胜，裁决在仓储写入侧）。合并批次：
            // 「深渊 HUD」独立卡并入本卡（动效四档 + 内嵌预览随迁），HUD
            // 渲染主线；强调色随界面导航随机换装。
            if (THEME_CYBERPUNK_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                    CyberpunkThemeCard(settings, hudTheme)
                }
            }
            // ARC-015 §9：演出海报（Stompbox Gig）主题卡 —— 第三主题档，
            // 灰度入口同构（与单色 / 赛博互斥 —— 后开者胜，写入侧裁决）。
            if (THEME_STOMPBOX_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(2)) {
                    StompboxThemeCard(settings)
                }
            }
            // ARC-016 §9：毛线计数（Tuft Tally）主题卡 —— 第四主题档，
            // 灰度入口同构（与单色 / 赛博 / 海报互斥 —— 后开者胜，写入侧裁决）。
            if (THEME_TUFT_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(3)) {
                    TuftTallyThemeCard(settings)
                }
            }
            // ARC-017 §9：花环月桂（Posy Laurel）主题卡 —— 第五主题档，
            // 灰度入口同构（与单色 / 赛博 / 海报 / 毛线计数互斥 —— 后开者胜）。
            if (THEME_POSY_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(4)) {
                    PosyLaurelThemeCard(settings)
                }
            }
            // ARC-018 §9：余烬缎带（Ember Ribbon）主题卡 —— 第六主题档，
            // 灰度入口同构（与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂互斥
            // —— 后开者胜）。
            if (THEME_EMBER_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(5)) {
                    EmberRibbonThemeCard(settings)
                }
            }
            // ARC-019 §9：象牙潮汐（Ivory Tide）主题卡 —— 第七主题档，
            // 灰度入口同构（与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂 /
            // 余烬缎带互斥 —— 后开者胜）。
            if (THEME_IVORY_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(6)) {
                    IvoryTideThemeCard(settings)
                }
            }
            // ARC-020 §9：潮灯（Tide Lamp）主题卡 —— 第八主题档，灰度
            // 入口同构（与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂 /
            // 余烬缎带 / 象牙潮汐互斥 —— 后开者胜）。
            if (THEME_TIDELAMP_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(7)) {
                    TideLampThemeCard(settings)
                }
            }
            // ARC-021 §9：糖果转盘（Candy Wheel）主题卡 —— 第九主题档，
            // 灰度入口同构（与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂 /
            // 余烬缎带 / 象牙潮汐 / 潮灯互斥 —— 后开者胜）。
            if (THEME_CANDYWHEEL_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(8)) {
                    CandyWheelThemeCard(settings)
                }
            }
            // N-WP-008 补丁（用户反馈）：系统壁纸桥独立一键启动卡 —— 与
            // 「单色界面」同级的专属入口：一键启动 = 显式选「系统桥」
            //（透传最高优先级，AUTO 下动态媒体在位时让位的规则不再挡路）；
            // 一键停止 = 回 AUTO 显式回滚（旧源参数偏好保留，零成本切回）。
            // N-WP-009 v2（2026-12-11 · 用户指令「删掉壁纸与背景、壁纸源
            // 整个模块」）：壁纸源总控卡随分区重组下线，本卡保留为唯一
            // 壁纸源快捷开关。
            if (WALLPAPER_BRIDGE_V1) {
                Box(Modifier.fillMaxWidth().entranceStagger(4)) {
                    WallpaperBridgeCard(
                        settings = settings,
                        backgroundRepository = backgroundRepository,
                        onFeedback = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                    )
                }
            }
            // N-WP-009 v2 · 三级详情入口：壁纸链收敛为「自定义壁纸」三级页
            //（应用内壁纸主体，N-UI-006 迁入）+ 玻璃与液滴 / 应用图标；
            // 壁纸源总控卡与「壁纸与背景」页随用户指令下线；
            // 「换页动效」页随 N-ANIM-003 整体下线（2026-12-11 用户指令）。
            AppearanceDetailPages.ALL.forEachIndexed { index, entry ->
                Box(Modifier.fillMaxWidth().entranceStagger(5 + index)) {
                    AppearanceDetailEntryCard(
                        entry = entry,
                        settings = settings,
                        wallpaper = wallpaper,
                        onClick = { onOpenAppearanceDetail?.invoke(entry.id) },
                    )
                }
            }
        }

        HudSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/**
 * N-UI-005 · 外观分区三级页面目录（设置 → 界面 → 详情）。
 *
 * pageId 进返回栈 token（`appearance:` 前缀）与 SaveableStateProvider 键
 * —— 未知 id fail-closed 丢弃（与 SettingsSections 同纪律）；app 壳
 * 序列化恢复时经 [byId] 校验，本对象是唯一事实源。
 *
 * N-WP-009 v2（2026-12-11）：WALLPAPER 页由「壁纸与背景」改为「自定义壁纸」
 *（应用内壁纸主体迁入，pageId 字符串不变 —— 返回栈 token / 键存量兼容）；
 * N-ANIM-003 `motion` 换页动效页已随换页动效整体下线删除（2026-12-11
 * 用户指令「删掉换页动效」，存量 token fail-closed 丢弃）。
 */
object AppearanceDetailPages {
    /** 自定义壁纸：用户自选本地图片 / 视频（预览即所得 → 一键应用）。 */
    const val WALLPAPER = "wallpaper"

    /** 玻璃与液滴：强度三参 / 色散 / 边缘光 / 指示器 / 采样档。 */
    const val GLASS = "glass"

    /** 应用图标：少女 / 自定义图片 / 隐匿模式（N-ICON-002 精简版）。 */
    const val ICONS = "icons"

    data class Entry(
        val id: String,
        val iconKey: String,
        val title: String,
    )

    val ALL: List<Entry> = listOf(
        Entry(WALLPAPER, "wallpaper", "自定义壁纸"),
        Entry(GLASS, "brush", "玻璃与液滴"),
        Entry(ICONS, "apps", "应用图标"),
    )

    fun byId(id: String): Entry? = ALL.firstOrNull { it.id == id }
}

/**
 * N-UI-005 · 三级入口卡：图标 + 标题 + 实时状态徽章（ListRowCard 形制，
 * 与设置分区入口同款按压反馈；徽章读各自域的 Compose 状态即时刷新）。
 */
@Composable
private fun AppearanceDetailEntryCard(
    entry: AppearanceDetailPages.Entry,
    settings: SettingsRepository,
    wallpaper: InAppWallpaperController? = null,
    onClick: () -> Unit,
) {
    val mono = LocalMonoTheme.current
    ListRowCard(
        icon = AbyssIcons.icon(entry.iconKey),
        title = entry.title,
        badge = {
            StatusChip(
                text = when (entry.id) {
                    // N-UI-006：自定义壁纸徽章 = 应用内壁纸生效态（Mono 让位诚实展示）。
                    AppearanceDetailPages.WALLPAPER ->
                        if (wallpaper != null && wallpaper.enabled && !mono) "生效中" else "未启用"
                    AppearanceDetailPages.GLASS ->
                        String.format(Locale.ROOT, "%.1f×", settings.glassIntensity)
                    // N-ICON-002：图标区徽章自定义态感知（偏好缓存口径）
                    else -> if (settings.iconCustomMode) "自定义" else settings.launcherIcon.label
                },
                tone = ChipTone.INFO,
            )
        },
        onClick = onClick,
    )
}

/**
 * N-UI-005 · 外观三级详情页（FEAT-035 分区页之下再一级）：
 *  - 自定义壁纸：用户自选本地图片 / 视频（N-WP-009 v3，预览即所得）；
 *  - 玻璃与液滴：玻璃调校卡（含断路器横幅）+ 采样档 / 浅色蒙层；
 *  - 应用图标：少女 + 自定义图片 + 隐匿模式（N-ICON-002 精简版）。
 * 未知 pageId 诚实报错（fail-closed，与 SettingsSectionScreen 同纪律）。
 */
@Composable
fun AppearanceDetailScreen(
    pageId: String,
    settings: SettingsRepository,
    launcherIcons: LauncherIconGateway,
    onBack: () -> Unit,
    // N-UI-006 · 自定义壁纸页注入（feature:settings → feature:wallpaper 既有依赖，
    // app 壳单点接线；null = 未接线诚实报错，不静默空白）。
    wallpaper: InAppWallpaperController? = null,
    staticBackgroundActive: Boolean = false,
    dynamicBackgroundActive: Boolean = false,
    onYieldDynamicBackground: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsDetailHeader(
            title = AppearanceDetailPages.byId(pageId)?.title ?: "外观",
            onBack = onBack,
        )
        when (pageId) {
            AppearanceDetailPages.WALLPAPER -> if (wallpaper != null) {
                CustomWallpaperPage(
                    wallpaper = wallpaper,
                    staticBackgroundActive = staticBackgroundActive,
                    dynamicBackgroundActive = dynamicBackgroundActive,
                    onYieldDynamicBackground = onYieldDynamicBackground,
                )
            } else {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        text = "壁纸控制器未接线",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            AppearanceDetailPages.GLASS -> GlassDetailPage(settings)
            AppearanceDetailPages.ICONS -> IconsDetailPage(
                settings = settings,
                launcherIcons = launcherIcons,
            )
            else -> Column(Modifier.padding(20.dp)) {
                Text(
                    text = "未知外观详情页：$pageId",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * 三级页 · 自定义壁纸（N-WP-009 v2：应用内壁纸主体迁入设置，页头由设置壳承载）。
 * 旧「壁纸与背景」页（背景与模糊卡 + 动态背景卡）随 2026-12-11 用户指令
 * 「删掉壁纸与背景、壁纸源整个模块」显式下线，由本页接续承载壁纸入口。
 */
@Composable
private fun CustomWallpaperPage(
    wallpaper: InAppWallpaperController,
    staticBackgroundActive: Boolean,
    dynamicBackgroundActive: Boolean,
    onYieldDynamicBackground: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        CustomWallpaperBody(
            wallpaper = wallpaper,
            staticBackgroundActive = staticBackgroundActive,
            dynamicBackgroundActive = dynamicBackgroundActive,
            onYieldDynamicBackground = onYieldDynamicBackground,
        )
    }
}

/** 三级页 · 玻璃与液滴（断路器横幅 + 强度三参 + 边缘光 + 指示器 + 采样档）。 */
@Composable
private fun GlassDetailPage(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "玻璃与液滴")
        Box(Modifier.fillMaxWidth().entranceStagger(0)) {
            GlassIntensityCard(settings)
        }
    }
}

/** 三级页 · 应用图标（少女 + 自定义图片 + 隐匿模式，N-ICON-002 精简版）。 */
@Composable
private fun IconsDetailPage(
    settings: SettingsRepository,
    launcherIcons: LauncherIconGateway,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(title = "应用图标")
            Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                LauncherIconCard(
                    settings = settings,
                    launcherIcons = launcherIcons,
                    onFeedback = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    },
                )
            }
        }

        HudSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
