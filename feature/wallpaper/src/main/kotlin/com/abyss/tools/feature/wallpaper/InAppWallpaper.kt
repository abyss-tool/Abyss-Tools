package com.abyss.tools.feature.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.wallpaper.DeviceScreenSpec
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * N-WP-002 · 应用内壁纸（移动端壁纸 App 形态）。
 *
 * 方向裁决（用户反馈「还是不行 + 太复杂」）：壁纸不再走系统动态壁纸链
 * （ACTION_CHANGE_LIVE_WALLPAPER 降级 / BIND_WALLPAPER 服务导出 —— 在
 * OEM ROM 上链路双双落空且依赖系统合作），改为**应用内自渲染**：
 * 深渊工具自己的根布局背景层播放壁纸，与液态玻璃底栏按既有
 * N-BG-002 双平面纪律联动。「设为壁纸」= 本地状态翻转，成功率恒定，
 * 零系统依赖、零权限。
 *
 * 分层（对齐 AnimatedBackgroundLayer / BackdropSnapshotBridge 的既有
 * ADR-015 D-3 双平面语义）：
 *  - [InAppWallpaperLayer]：可见播放面 —— 全屏 Compose Canvas 30fps
 *    播放光斑场景，必须位于 `abyssBackdropSource` 采样源 Box 之外
 *    （帧更新不触发玻璃重录）；
 *  - [WallpaperGlassBridge]：玻璃采样面 —— 采样源 Box 内底栏区域，
 *    以 ≤4 次/秒低频位图快照驱动玻璃重录（位图替换即整层失效即
 *    重录，与 BackdropSnapshotBridge 同口径）。
 *
 * 优先级：动态背景（.mpkg）> 应用内壁纸 > 静态外观背景 > 纯色；
 * Mono 主题下自动停用（ARC-012 D-8 零色相纪律，与动态背景同口径）。
 */
class InAppWallpaperController(context: Context) {

    init {
        live = this
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(WallpaperPrefs.PREFS_NAME, Context.MODE_PRIVATE)

    /** 应用内壁纸开关（Compose state —— 写入即扇出到 AbyssRoot 渲染层）。 */
    var enabled by mutableStateOf(WallpaperPrefs.readInAppEnabled(prefs))
        private set

    /** 当前主题 id（选主题即时预览 + 持久化）。 */
    var themeId by mutableStateOf(WallpaperPrefs.readThemeId(prefs))
        private set

    /** 速度因子（拖动即时生效，停止才持久化）。 */
    var speedFactor by mutableFloatStateOf(WallpaperPrefs.readSpeedFactor(prefs))
        private set

    /** 当前主题（未知 id 兜底深渊青）。 */
    val theme: WallpaperTheme get() = WallpaperThemes.byId(themeId)

    /** 选主题：即时切换（预览与生效层同帧响应）。 */
    fun selectTheme(id: String) {
        if (id !in WallpaperThemes.ids) return
        themeId = id
        WallpaperPrefs.writeThemeId(prefs, id)
    }

    /** 速度拖动中：只动内存态（滑杆逐帧跟手，不刷盘）。 */
    fun liveSpeed(factor: Float) {
        speedFactor = factor.coerceIn(WallpaperPrefs.SPEED_MIN, WallpaperPrefs.SPEED_MAX)
    }

    /** 速度拖动结束：持久化当前值。 */
    fun commitSpeed() {
        WallpaperPrefs.writeSpeedFactor(prefs, speedFactor)
    }

    /** 设为壁纸（应用内即时生效 —— 本地状态翻转，不依赖任何系统组件）。 */
    fun enable() {
        enabled = true
        WallpaperPrefs.writeInAppEnabled(prefs, true)
    }

    /** 关闭壁纸（回滚零成本：静态链路 / 纯色原样恢复）。 */
    fun disable() {
        enabled = false
        WallpaperPrefs.writeInAppEnabled(prefs, false)
    }

    companion object {

        /**
         * 存活实例登记（AbyssRoot 组合期构造即登记；控制器只持偏好与
         * Compose 状态，零 Context 引用 —— 进程级持有无泄漏面）。
         */
        private var live: InAppWallpaperController? = null

        /**
         * N-WP-003 §3.3 · 跨入口静态壁纸让位（MpkgOpenActivity 薄壳无
         * 控制器注入）：写偏好 + 同步存活实例 —— 主壳后台存活时同帧
         * 让位；未存活时下次构造读偏好即生效。替换语义与
         * [InAppWallpaperController.disable] 完全一致。
         */
        fun yieldToStaticWallpaper(context: Context) {
            val prefs = context.getSharedPreferences(WallpaperPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            WallpaperPrefs.writeInAppEnabled(prefs, false)
            live?.enabled = false
        }

        /**
         * N-BG-010（FR-010 · P4）：存活实例只读口 —— 总控卡「切换源」
         * 联动翻开关（主壳后台存活时同帧生效；未存活 null，下次构造读
         * 偏好即生效）。与 yieldToStaticWallpaper 的 live 模式同构。
         */
        fun liveOrNull(): InAppWallpaperController? = live
    }
}

/**
 * 渲染裁决（纯 JVM，可单测）：应用内壁纸是否落到渲染层。
 *
 * 三重闸门：开关本身 / Mono 主题（零色相纪律，ARC-012 D-8）/
 * 动态背景生效（.mpkg 导入资产优先，N-BG-001 §3.3 互斥语义同构）。
 */
fun inAppWallpaperRendered(
    enabled: Boolean,
    mono: Boolean,
    dynamicBackgroundActive: Boolean,
): Boolean = enabled && !mono && !dynamicBackgroundActive

/**
 * 可见面蒙层（纯 JVM，可单测）：按主题明度自动黑 / 白。
 * 深色主题光斑本身深底 —— 轻蒙层统一画面（DC-019 AC-004：0.12
 * 常量保留不参数化）；浅色主题蒙层可调（FR-006：硬编码 0.7 洗白
 * 根治为默认 0.25，AbyssRoot 从设置读入传参，值域 0..0.75）。
 */
fun inAppWallpaperScrim(darkTheme: Boolean, lightScrim: Float = IN_APP_SCRIM_LIGHT_DEFAULT): Float =
    if (darkTheme) IN_APP_SCRIM_DARK else lightScrim.coerceIn(0f, IN_APP_SCRIM_LIGHT_MAX)

/** DC-019（FR-006 / AC-004）：深色蒙层常量（不参数化）。 */
const val IN_APP_SCRIM_DARK = 0.12f

/** DC-019（FR-006 / AC-004）：浅色蒙层默认（0.7 硬编码根治）。 */
const val IN_APP_SCRIM_LIGHT_DEFAULT = 0.25f

/** DC-019：浅色蒙层值域上限（与 DC-013 scrim 同口径）。 */
const val IN_APP_SCRIM_LIGHT_MAX = 0.75f

/** 可见面帧率（与预览页 / 原引擎 30fps 对齐）。 */
internal const val WALLPAPER_FRAME_NANOS = 33_000_000L

/** 玻璃采样频率（毫秒）—— 与 SamplePolicy.SAMPLE_4FPS 的 250ms 同口径。 */
internal const val GLASS_SAMPLE_INTERVAL_MS = 250L

/**
 * 玻璃采样面降采样分母默认档（DC-019 FR-005 / AC-005：1 高清无 3×
 * 放大糊 / 2 默认 / 3 性能；旧硬编码 3 根治为可调，AbyssRoot 从设置
 * 读入传参；重录硬上限 ≤4fps 不变）。
 */
internal const val DEFAULT_GLASS_SNAPSHOT_SCALE = 2

/**
 * 光斑场景 Compose 绘制（可见面与预览页共享的单一后端 —— 同一几何
 * 同一参数，预览即所得）。从 WallpaperScreen 的 drawAbyssPreview 收敛
 * 为模块级函数：N-WP-002 起预览与应用内生效层必须逐参数一致。
 */
internal fun DrawScope.drawWallpaperFrame(
    theme: WallpaperTheme,
    orbs: List<Orb>,
    t: Float,
    sceneW: Int = size.width.toInt(),
    sceneH: Int = size.height.toInt(),
) {
    if (theme.colors.isEmpty() || orbs.isEmpty()) return
    if (sceneW <= 0 || sceneH <= 0) return
    // N-WP-007（P2b）：场景坐标系 = sceneW×sceneH（设备逻辑尺寸）；
    // Canvas 实际尺寸 ≠ 场景尺寸时等比缩放画布（预览面 / 分屏窗口），
    // 场景几何（半径 / 锚点 / 漂移幅度）不变 —— 三面同一场景。
    val sx = size.width / sceneW
    val sy = size.height / sceneH
    withTransform({ scale(sx, sy, pivot = Offset.Zero) }) {
        drawRect(color = Color(theme.base.toInt()))
        for (orb in orbs) {
            val glow = Color(theme.colors[orb.colorIndex.coerceIn(theme.colors.indices)].toInt())
            val fadeOut = glow.copy(alpha = 0f)
            val (cx, cy) = orbCenter(orb, t, sceneW, sceneH)
            val center = Offset(cx, cy)
            // 先外晕后内核 —— 与引擎端同参，液态玻璃双层柔光
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = ORB_OUTER_ALPHA / 255f), fadeOut),
                    center = center,
                    radius = orb.radius * ORB_OUTER_RADIUS_FACTOR,
                ),
                radius = orb.radius * ORB_OUTER_RADIUS_FACTOR,
                center = center,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = ORB_INNER_ALPHA / 255f), fadeOut),
                    center = center,
                    radius = orb.radius,
                ),
                radius = orb.radius,
                center = center,
            )
        }
    }
}

/** 场景缓存（普通对象：只在 主题/尺寸 变化时重建，不参与重组）。 */
private class WallpaperSceneCache {
    var key: String? = null
    var orbs: List<Orb> = emptyList()
}

/** 省电快照（probe 失败回落 false —— 降级为继续播放，不成为崩溃源）。 */
private fun probePowerSave(context: Context): Boolean = runCatching {
    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode ?: false
}.getOrDefault(false)

/**
 * 省电冻结：省电模式广播即时刷新（冻结 = 时钟停走，画面静止不耗帧，
 * 与 BackgroundPolicy 省电冻结语义同构；省电解除即原地续播）。
 * 返回 State 而非值 —— 帧时钟闭包读 .value 取实时值，避免捕获旧快照。
 */
@Composable
private fun rememberPowerSave(): androidx.compose.runtime.MutableState<Boolean> {
    val context = LocalContext.current
    val powerSave = remember { mutableStateOf(probePowerSave(context)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                powerSave.value = probePowerSave(context)
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return powerSave
}

/**
 * N-WP-002 §4.2 · 可见播放面（双平面之一）。
 *
 * 全屏 Compose Canvas 30fps 光斑漂移；帧时钟只在窗口可见时走帧
 * （withFrameNanos 挂起语义 —— 窗口不可见即挂起，零后台功耗）；
 * 省电冻结时钟。蒙层按主题明度自适应（黑 / 白同口径）。
 *
 * **必须位于 `abyssBackdropSource` 采样源 Box 之外**（AbyssRoot 接线）：
 * 30fps 帧更新不得使采样源玻璃重录。
 *
 * N-WP-007（P2b · FR-001）：[device] 非空时场景按设备逻辑尺寸建场
 * （`buildSceneForDevice`），Canvas 只做等比缩放绘制（全屏窗口下
 * 缩放比 ≈ 1:1；分屏 / 自由窗口下自动跟随）—— 与预览面 / 采样面
 * 同一场景。null = 旧路径（按自身 Canvas 尺寸建场，过渡兼容一个
 * 版本，P4 渲染层统一接线后移除）。
 */
@Composable
fun InAppWallpaperLayer(
    theme: WallpaperTheme,
    speedFactor: Float,
    modifier: Modifier = Modifier,
    scrimLight: Float = IN_APP_SCRIM_LIGHT_DEFAULT,
    device: DeviceScreenSpec? = null,
    // N-WP-007（FR-014 · P4）：帧心跳回调 —— 仅在 t 真实累加（省电冻结
    // / POSTER 静帧不跳）时触发；null = 零开销（默认）。
    onFrameTick: (() -> Unit)? = null,
) {
    val powerSaveState = rememberPowerSave()

    // 30fps 节流漂移时钟：t 只按帧间真实流逝累加（跳帧不偷时间）；
    // 省电冻结：帧照走但 t 不累计（画面静止；广播即时生效 —— 闭包读
    // State.value 取实时值，不捕获旧快照）。
    var tSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastEmitted = -1L
        while (true) {
            withFrameNanos { now ->
                if (lastEmitted < 0) lastEmitted = now
                if (now - lastEmitted >= WALLPAPER_FRAME_NANOS) {
                    if (!powerSaveState.value) {
                        tSeconds += (now - lastEmitted) / 1_000_000_000f
                        // 帧心跳：t 前进才算真动（省电冻结静帧不跳，不冒充）
                        onFrameTick?.invoke()
                    }
                    lastEmitted = now
                }
            }
        }
    }

    val sceneCache = remember { WallpaperSceneCache() }

    // 蒙层色（黑 / 白按主题明度，同 AppearanceBackdrop / AnimatedBackgroundLayer 口径）。
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scrimColor = if (darkTheme) Color.Black else Color.White
    val scrim = inAppWallpaperScrim(darkTheme, scrimLight)

    Box(modifier.clipToBounds()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width.toInt()
            val h = size.height.toInt()
            if (w > 0 && h > 0) {
                if (device != null) {
                    // N-WP-007：设备逻辑尺寸建场 + 等比缩放绘制（分屏 / 自由
                    // 窗口下 Canvas ≠ logical，缩放比自动跟随，场景不变）。
                    val key = "${theme.id}:dev:${device.logicalW}x${device.logicalH}"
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
                } else {
                    // 旧路径（按自身 Canvas 尺寸建场；P4 统一接线后移除）。
                    val key = "${theme.id}:$w:$h"
                    if (sceneCache.key != key) {
                        sceneCache.key = key
                        sceneCache.orbs = buildScene(theme, w, h)
                    }
                    val effectiveT = tSeconds * theme.driftSpeedFactor * speedFactor
                    drawWallpaperFrame(theme, sceneCache.orbs, effectiveT)
                }
            }
        }
        // 蒙层（对比度兜底）：深色轻蒙层统一画面，浅色重蒙层保正文对比度。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor.copy(alpha = scrim)),
        )
    }
}

/**
 * N-WP-002 §4.3 · 玻璃采样面（双平面之二，液态玻璃兼容的核心）。
 *
 * 以 ≤4 次/秒把光斑场景渲染成位图替换进采样源 Box 的底栏区域 ——
 * 位图替换即整层失效即重录，玻璃底栏折射到壁纸（相位差 ≤250ms，
 * 与 BackdropSnapshotBridge 的低频快照语义一致，不冒充实时折射）。
 *
 * 渲染走 [drawFrame]（android.graphics 后端，与原系统壁纸引擎同一
 * 绘制实现）—— 主线程低频调用（≤4fps），OrbPainter 单线程约定不破坏。
 * 快照分辨率 = 全屏 1/[snapshotScale]（玻璃高斯模糊后不可辨；默认
 * [DEFAULT_GLASS_SNAPSHOT_SCALE]，DC-019 可调）。
 *
 * N-WP-007（P2b · FR-001）：[device] 非空时场景按设备逻辑尺寸建场
 * （与预览面 / 可见面同一场景），快照位图 1/N 分辨率下等比缩放绘制
 * —— 三面同源根治（旧路径按快照尺寸另建场，半径 / 锚点与可见面
 * 漂移；null = 旧路径，过渡兼容一个版本）。
 */
@Composable
fun WallpaperGlassBridge(
    theme: WallpaperTheme,
    speedFactor: Float,
    modifier: Modifier = Modifier,
    snapshotScale: Int = DEFAULT_GLASS_SNAPSHOT_SCALE,
    device: DeviceScreenSpec? = null,
) {
    val scale = snapshotScale.coerceIn(1, 3)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenW = with(density) { configuration.screenWidthDp.dp.toPx() }.roundToInt()
    val screenH = with(density) { configuration.screenHeightDp.dp.toPx() }.roundToInt()
    val snapW = (screenW / scale).coerceAtLeast(1)
    val snapH = (screenH / scale).coerceAtLeast(1)

    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    // 时钟锚点在 remember —— 速度 / 主题变更重启 effect 时钟不归零
    //（漂移时间连续，乘入速度在渲染期完成，与可见面语义一致）。
    val startNanos = remember { System.nanoTime() }

    LaunchedEffect(theme.id, speedFactor, snapW, snapH, device) {
        // 三面同源：场景固定设备逻辑尺寸；快照位图（1/N）内等比缩放绘制。
        val orbs = if (device != null) {
            buildSceneForDevice(theme, device)
        } else {
            buildScene(theme, snapW, snapH)
        }
        // 首帧立即到位（不空白等待第一个周期）；位图替换即重组重绘。
        fun render() {
            val t = (System.nanoTime() - startNanos) / 1_000_000_000f *
                theme.driftSpeedFactor * speedFactor
            renderSnapshot(theme, orbs, t, snapW, snapH, device)?.let { rendered ->
                snapshot = rendered
            }
        }
        render()
        while (true) {
            delay(GLASS_SAMPLE_INTERVAL_MS)
            render()
        }
    }

    val current = snapshot ?: return
    Image(
        bitmap = current,
        contentDescription = null, // 采样面：只供玻璃折射，非可见内容
        contentScale = ContentScale.Crop,
        // DC-019 FR-005：采样面显式高质量绘制（1/N 位图放大 N× 不再
        // 双重损失）；重录频率 ≤4fps 硬上限不变。
        filterQuality = FilterQuality.High,
        alignment = Alignment.BottomCenter,
        modifier = modifier,
    )
}

/**
 * 快照位图渲染（主线程低频；任何失败返回 null 保持上一帧）。
 *
 * N-WP-007：[device] 非空时场景域 = device 逻辑尺寸，位图（1/N）内
 * `canvas.scale` 等比缩放绘制 —— 采样面与可见面同一场景几何。
 */
private fun renderSnapshot(
    theme: WallpaperTheme,
    orbs: List<Orb>,
    t: Float,
    w: Int,
    h: Int,
    device: DeviceScreenSpec? = null,
): ImageBitmap? = runCatching {
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    if (device != null && device.logicalW > 0 && device.logicalH > 0) {
        canvas.save()
        canvas.scale(w / device.logicalW.toFloat(), h / device.logicalH.toFloat())
        drawFrame(canvas, theme, orbs, t, device.logicalW, device.logicalH)
        canvas.restore()
    } else {
        drawFrame(canvas, theme, orbs, t, w, h)
    }
    bitmap.asImageBitmap()
}.getOrNull()
