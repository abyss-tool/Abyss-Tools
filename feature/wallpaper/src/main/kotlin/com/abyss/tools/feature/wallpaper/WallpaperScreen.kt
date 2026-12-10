package com.abyss.tools.feature.wallpaper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import com.abyss.tools.core.common.wallpaper.DeviceScreenSpec
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * N-WP-002 · 应用内壁纸页（工具页壳：页头 + 主体）。
 *
 * N-WP-009 v2（2026-12-11）：主体拆出 [CustomWallpaperBody] —— 设置 →
 * 外观 →「自定义壁纸」三级页与工具页共用同一主体（预览即所得 → 一键
 * 应用）；本壳只保留功能页页头（返回键 + 标题 + 生效徽章）。
 *
 * @param wallpaper 应用内壁纸控制器（AbyssRoot 注入，Compose state 扇出）
 * @param staticBackgroundActive 静态外观背景是否生效（状态卡诚实展示）
 * @param dynamicBackgroundActive 动态背景（.mpkg）是否生效
 * @param onYieldDynamicBackground 应用时让位动态背景（AbyssRoot 接线）
 * @param onBack 返回上级路由
 */
@Composable
fun WallpaperScreen(
    wallpaper: InAppWallpaperController,
    staticBackgroundActive: Boolean,
    dynamicBackgroundActive: Boolean,
    onYieldDynamicBackground: () -> Unit,
    onBack: () -> Unit,
) {
    val mono = LocalMonoTheme.current
    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        WallpaperHeader(onBack = onBack, active = wallpaper.enabled && !mono)

        // N-WP-009 v2：主体下沉共用件（weight 占满页头以下空间）。
        CustomWallpaperBody(
            wallpaper = wallpaper,
            staticBackgroundActive = staticBackgroundActive,
            dynamicBackgroundActive = dynamicBackgroundActive,
            onYieldDynamicBackground = onYieldDynamicBackground,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * N-WP-002 · 自定义壁纸主体（N-WP-009 v2：设置三级页与工具页共用）。
 *
 * 与原「设为动态壁纸」系统链的根本差异：应用与生效完全在本应用内
 * 闭环 —— 点「设为壁纸」即写入本地偏好并翻转渲染层（无系统 Intent、
 * 无权限、无降级链，任何 ROM 上行为一致）。预览与应用内生效层共享
 * [drawWallpaperFrame] 单一绘制后端与 WallpaperScene 全部几何常量，
 * 预览看到的即主页得到的。
 *
 * 优先级语义（诚实展示）：动态背景（.mpkg）> 应用内壁纸 > 静态背景；
 * Mono 主题自动停用（ARC-012 D-8）。应用时按替换语义让位动态背景。
 */
@Composable
fun CustomWallpaperBody(
    wallpaper: InAppWallpaperController,
    staticBackgroundActive: Boolean,
    dynamicBackgroundActive: Boolean,
    onYieldDynamicBackground: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mono = LocalMonoTheme.current
    val themeId = wallpaper.themeId
    val speedFactor = wallpaper.speedFactor
    val theme = remember(themeId) { WallpaperThemes.byId(themeId) }

    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }

    /** 一键应用（移动端壁纸 App 主行动作：本地翻转，恒成功）。 */
    fun applyAsInAppWallpaper() {
        // 替换语义：动态背景在位时先让位（用户意图 =「这就是我的壁纸」；
        // 让位由 AbyssRoot 接线执行，失败留诊断不静默）。
        if (dynamicBackgroundActive) onYieldDynamicBackground()
        wallpaper.enable()
        feedbackMessage = "已设为自定义壁纸，返回主页即可看到"
        feedbackError = false
    }

    fun disableWallpaper() {
        wallpaper.disable()
        feedbackMessage = "已关闭，静态背景或纯色恢复"
        feedbackError = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
            Spacer(Modifier.size(12.dp))

            SectionHeader(title = "实时预览")
            // N-WP-007（P3 · FR-002）：设备屏幕镜像预览（比例 / insets /
            // 圆角示意随设备实时刷新）；场景按设备逻辑尺寸建场 ——
            // 与主页生效层同一场景（预览即所得，S2 根治）。
            WallpaperPreviewCard(
                theme = theme,
                speedFactor = speedFactor,
                device = rememberDeviceScreenSpec(),
            )

            Spacer(Modifier.size(18.dp))

            SectionHeader(title = "主题")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WallpaperThemes.presets.forEach { preset ->
                    WallpaperThemeChip(
                        theme = preset,
                        selected = preset.id == themeId,
                        onClick = { wallpaper.selectTheme(preset.id) },
                    )
                }
            }

            Spacer(Modifier.size(18.dp))

            SectionHeader(title = "漂移速度")
            SpeedCard(
                speedFactor = speedFactor,
                onValueChange = { wallpaper.liveSpeed(it) },
                onValueChangeFinished = { wallpaper.commitSpeed() },
            )

            Spacer(Modifier.size(18.dp))

            if (wallpaper.enabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { disableWallpaper() },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text(text = "关闭壁纸", style = MaterialTheme.typography.titleMedium)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(MaterialTheme.shapes.large),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    text = "应用内生效中",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    // N-UI-002 FR-003：Surface 容器内仍显式取色
                                    // （对比度门禁 C1：非 Button 族托管面）
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
            } else {
                Button(
                    onClick = { applyAsInAppWallpaper() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    // N-BG-010（FR-021 · P4）：文案分化 —— 应用内动态壁纸
                    // 明示「动态生效」，不冒充系统壁纸（B 通道静帧语义另册）。
                    Text(text = "设为壁纸（应用内动态生效）", style = MaterialTheme.typography.titleMedium)
                }
            }

            Spacer(Modifier.size(10.dp))
            FeedbackBar(message = feedbackMessage, isError = feedbackError)

            Spacer(Modifier.size(18.dp))

            SectionHeader(title = "当前状态")
            StatusCard(
                mono = mono,
                wallpaperEnabled = wallpaper.enabled,
                themeName = theme.name,
                staticBackgroundActive = staticBackgroundActive,
                dynamicBackgroundActive = dynamicBackgroundActive,
            )

            Spacer(Modifier.size(18.dp))

            SectionHeader(title = "工作方式")
            HowItWorksCard()

            Spacer(Modifier.size(32.dp))
    }
}

// ── 页头 ────────────────────────────────────────────────────────────────────

/** 页头（返回键 + 标题 + 生效徽章，与兄弟模块页头同构）。 */
@Composable
private fun WallpaperHeader(onBack: () -> Unit, active: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
            )
        }
        Text(
            text = "应用内壁纸",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        StatusChip(
            text = if (active) "生效中" else "应用内",
            tone = if (active) ChipTone.OK else ChipTone.INFO,
        )
    }
}

// ── 实时预览（与生效层共享 drawWallpaperFrame 单一后端）──────────────────────

/** 预览帧间隔：与生效层 30 fps 对齐，预览即所得。 */
private const val PREVIEW_FRAME_NANOS = WALLPAPER_FRAME_NANOS

/** 预览场景缓存（普通对象：只在 主题/尺寸 变化时重建，无需参与重组）。 */
private class PreviewSceneCache {
    var key: String? = null
    var orbs: List<Orb> = emptyList()
}

private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun clockNow(): String = LocalTime.now().format(CLOCK_FORMAT)

/**
 * 实时预览大卡（N-WP-007 · P3 设备屏幕镜像）：容器比例 = [device.aspect]
 * （真实设备比例，旋转 / 折叠 / 分屏实时刷新）；场景按设备逻辑尺寸建场
 * （`buildSceneForDevice`），Canvas 等比缩放绘制 —— 与主页生效层同一
 * 后端同一几何，逐参数一致（P2b 三面同源，S2「尺寸没有适配」根治）。
 * 状态岛（时间 + 「预览」徽章）位于系统栏示意层之上，不跟手。
 */
@Composable
private fun WallpaperPreviewCard(
    theme: WallpaperTheme,
    speedFactor: Float,
    device: DeviceScreenSpec,
) {
    // 30 fps 节流的漂移时钟：t 只按帧间真实流逝累加（跳帧不偷时间）
    var tSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastEmitted = -1L
        while (true) {
            withFrameNanos { now ->
                if (lastEmitted < 0) lastEmitted = now
                if (now - lastEmitted >= PREVIEW_FRAME_NANOS) {
                    tSeconds += (now - lastEmitted) / 1_000_000_000f
                    lastEmitted = now
                }
            }
        }
    }

    // 状态岛时钟（分钟级刷新足够示意）
    var clock by remember { mutableStateOf(clockNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            clock = clockNow()
            delay(60_000)
        }
    }

    val sceneCache = remember { PreviewSceneCache() }

    Box(modifier = Modifier.fillMaxWidth()) {
        DeviceScreenPreview(
            device = device,
            content = {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // 三面同源：场景按设备逻辑尺寸建场，Canvas 等比缩放绘制。
                    val key = "${'$'}{theme.id}:dev:${'$'}{device.logicalW}x${'$'}{device.logicalH}"
                    if (sceneCache.key != key) {
                        sceneCache.key = key
                        sceneCache.orbs = buildSceneForDevice(theme, device)
                    }
                    val effectiveT = tSeconds * theme.driftSpeedFactor * speedFactor
                    drawWallpaperFrame(
                        theme = theme,
                        orbs = sceneCache.orbs,
                        t = effectiveT,
                        sceneW = device.logicalW,
                        sceneH = device.logicalH,
                    )
                }
            },
        )

        // 状态岛：时间 + 预览徽章（模拟主页时钟卡；位于系统栏示意层之上，
        // 不随手势缩放 —— 前景演示内容与背景画面分层）。
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = (device.statusBarDp + 12).dp)
                .clip(MaterialTheme.shapes.large)
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = clock,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.92f),
            )
            Spacer(Modifier.size(10.dp))
            Text(
                text = "预览",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

// ── 主题选择 / 速度 ─────────────────────────────────────────────────────────

/** 主题 chip：名称 + 色点 Row（底色 + 光斑色，一眼读懂整套色板）。 */
@Composable
private fun WallpaperThemeChip(
    theme: WallpaperTheme,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                (listOf(theme.base) + theme.colors).forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt())),
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            Text(
                text = theme.name,
                style = MaterialTheme.typography.labelLarge,
                // N-UI-002 FR-003：预设名显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (selected) {
                Spacer(Modifier.size(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "当前主题",
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** 速度卡：0.1 步进 Slider + 慢 / 标准 / 快标注。 */
@Composable
private fun SpeedCard(
    speedFactor: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        val pace = when {
            speedFactor < 0.85f -> "慢"
            speedFactor <= 1.15f -> "标准"
            else -> "快"
        }
        Text(
            text = "当前 ${formatSpeed(speedFactor)} · $pace",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：读数显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(4.dp))
        Slider(
            value = speedFactor,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = WallpaperPrefs.SPEED_MIN..WallpaperPrefs.SPEED_MAX,
            steps = 14, // 0.1 步进（0.5–2.0），标准档 1.0× 好对准
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "慢",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "标准",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = "快",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatSpeed(factor: Float): String =
    String.format(Locale.ROOT, "%.1f×", factor)

// ── 反馈条 / 状态卡 / 说明卡 ────────────────────────────────────────────────

@Composable
private fun FeedbackBar(message: String?, isError: Boolean) {
    if (message == null) return
    val tone = if (isError) ChipTone.ERROR else ChipTone.OK
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(tone.container.copy(alpha = 0.45f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = tone.content,
        )
    }
}

/** 状态卡（诚实展示生效链：谁在位 / 谁让位 / 为何停用）。 */
@Composable
private fun StatusCard(
    mono: Boolean,
    wallpaperEnabled: Boolean,
    themeName: String,
    staticBackgroundActive: Boolean,
    dynamicBackgroundActive: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val primary = when {
            dynamicBackgroundActive -> "动态背景生效中，本壁纸已让位"
            mono -> "Mono 主题下自动停用"
            wallpaperEnabled -> "$themeName · 应用内生效中"
            staticBackgroundActive -> "静态图片背景生效中"
            else -> "未启用"
        }
        Text(
            text = primary,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：状态主行显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (mono && !dynamicBackgroundActive) {
            Text(
                text = "关闭 Mono 主题后自动恢复",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (dynamicBackgroundActive) {
            Text(
                text = "关闭动态背景后即恢复本壁纸",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 人话说明卡：应用内生效 / 玻璃联动 / 优先级。 */
@Composable
private fun HowItWorksCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "说明",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Bullet("壁纸作用于本应用内，返回主页即时可见")
        Bullet("液态玻璃底栏折射壁纸（低频采样不耗帧）")
        Bullet("主题与速度改动立即生效并保持")
        Bullet("Mono 主题与动态背景优先级更高")
    }
}

@Composable
private fun Bullet(text: String) {
    Text(
        text = "· $text",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
