package com.abyss.tools.core.appearance

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 外观背景聚合设置注入点（ARC-013 §5.2 生效链）：
 * SettingsRepository（Compose state，单一事实源）→ AbyssRoot 的
 * CompositionLocalProvider → [AppearanceBackdrop] 读取 → 即时重组，
 * 不重启、不重建 Activity。设置页 1:1 预览卡复用同一组件（§5.10），
 * 避免「设置里好看、页面里不对」。
 */
val LocalAppearanceSettings = compositionLocalOf { AppearanceSettings() }

/**
 * 自定义背景渲染层（ARC-013 §5.5）：位于内容层之下、采样源之内 ——
 * 必须是采样源 Box 的第一个子节点（底栏 backdrop 才能采到背景，
 * 玻璃 / 模糊联动），同时在 AnimatedContent 之下（转场不带背景）。
 *
 * 分层：背景位图（sharp，含灰度化）→（可选）区域模糊层（HEADER 顶部 /
 * BOTTOM_BAR 底部渐隐 / GLOBAL 全屏；CARDS v1 视同 GLOBAL，见 ARC-013
 * §5.5）→ scrim 遮罩（按主题明度自动黑 / 白，保证 §4.2 对比度指标）。
 *
 * 性能与降级（§5.8 / ADR-013-D / **N-WP-006 渲染缓存**）：解码 + 模糊
 * 全部走 Dispatchers.IO 的静态预模糊；冷启动延后到首帧之后
 * （LaunchedEffect 组合完成后才跑）；任何失败回落纯色（fail-closed）。
 *
 * N-WP-006 两处冷路径提速（用户反馈「壁纸在那一瞬间加载不出来」的
 * 渲染侧根因）：
 *  - **进程级缓存**：成功产物存 [AppearanceRenderCache]（键 =
 *    [renderCacheKey] 参数指纹），Activity 重建 / 回前台 / 页面导航后
 *    组合期同步命中，首帧即上屏（旧实现只存组合期 remember，重建后
 *    零状态、重走全量解码空窗）；
 *  - **去抖收敛**：120ms 只对「参数变化且旧结果还在屏上」的路径生效
 *    （滑杆连发合并重算），首渲染（result == null 且缓存 miss）直行
 *    —— 冷启动少 120ms 空窗。
 */
@Composable
fun AppearanceBackdrop(modifier: Modifier = Modifier) {
    val settings = LocalAppearanceSettings.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenW = with(density) { configuration.screenWidthDp.dp.toPx() }.roundToInt()
    val screenH = with(density) { configuration.screenHeightDp.dp.toPx() }.roundToInt()

    // N-WP-006 · 缓存键 = 需要重解码 / 模糊的参数指纹（旧八键的等价
    // 收敛，绘制期参数不入键，见 [renderCacheKey]）。remember 初值
    // 同步读进程缓存 —— Activity 重建后组合期首帧即恢复壁纸。
    val cacheKey = remember(settings, screenW, screenH) {
        renderCacheKey(settings, screenW, screenH)
    }
    var result by remember(cacheKey) {
        mutableStateOf(AppearanceRenderCache.peek(cacheKey))
    }

    // 重算键 = cacheKey + enabled（enabled 单列：入键不入指纹 —— 关闭态
    // 换图再开启时组合位未动、必须重跑 effect；指纹不含 enabled 则缓存
    // 与「关→开走渲染层闸」两不误）。命中缓存同帧返回零 IO；首渲染
    // 直行（无连续变化源，去抖只会拖慢首帧）。
    LaunchedEffect(cacheKey, settings.enabled) {
        if (!settings.enabled || settings.imageUri == null) {
            result = null
            return@LaunchedEffect
        }
        val cached = AppearanceRenderCache.peek(cacheKey)
        if (cached != null) {
            result = cached
            return@LaunchedEffect
        }
        // 去抖 120ms 只在「参数变化、旧结果还在屏」时生效（滑杆
        // onValueChangeFinished 后的二次保险）；首渲染直行。
        if (result != null) delay(120)
        val rendered = withContext(Dispatchers.IO) {
            // fail-closed：解码 / 非图片 / 超大图 / 授权撤销 → null → 回落纯色
            runCatching {
                AppearancePipeline.render(context, settings, screenW, screenH)
            }.getOrNull()
        }
        // 成功才入缓存（失败不缓存，下次组合重试 —— ADR-007 fail-closed）
        if (rendered != null) AppearanceRenderCache.store(cacheKey, rendered)
        result = rendered
    }

    val r = result ?: return
    if (!settings.enabled) return
    // scrim 按主题明度自动黑 / 白（ADR-013-C：背景不破坏 §4.2 对比度指标）
    val scrimColor = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        Color.Black
    } else {
        Color.White
    }
    Box(modifier.clipToBounds()) {
        // N-WP-005 · 填充 / 缩放 / 平移三合一变换（绘制期参数，零重解码）：
        // fit 决定 ContentScale 与内容基准尺寸；scale 在其上整体缩放；
        // offset 以内容超出容器的溢出量为基准 ±1 贴边（内容小于容器时
        // 忽略平移保持居中 —— FIT 留白态语义）。
        val srcW = r.sharp.width
        val srcH = r.sharp.height
        val fitContentScale = when (settings.fit) {
            WallpaperFit.CROP -> ContentScale.Crop
            WallpaperFit.FIT -> ContentScale.Fit
            WallpaperFit.STRETCH -> ContentScale.FillBounds
        }
        // 变换修饰符（sharp 与模糊层共用，保证像素级对齐）：FilterQuality
        // 显式 High（N-WP-005 画质修复：Image 缺省 Low 无 mipmap，缩放绘制
        // 颗粒 / 抖动感的主要绘制侧根因）
        val fitTransform: Modifier = Modifier
            .matchParentSize()
            .graphicsLayer {
                scaleX = settings.scale
                scaleY = settings.scale
                if (size.width > 0f && size.height > 0f && srcW > 0 && srcH > 0) {
                    val contentW: Float
                    val contentH: Float
                    when (settings.fit) {
                        WallpaperFit.CROP -> {
                            val cover = maxOf(size.width / srcW, size.height / srcH)
                            contentW = srcW * cover
                            contentH = srcH * cover
                        }
                        WallpaperFit.FIT -> {
                            val fit = minOf(size.width / srcW, size.height / srcH)
                            contentW = srcW * fit
                            contentH = srcH * fit
                        }
                        WallpaperFit.STRETCH -> {
                            contentW = size.width
                            contentH = size.height
                        }
                    }
                    val scaledW = contentW * settings.scale
                    val scaledH = contentH * settings.scale
                    // 平移只在溢出时生效（±1 贴边；留白态保持居中）
                    translationX = if (scaledW > size.width) {
                        settings.offsetX * (scaledW - size.width) / 2f
                    } else {
                        0f
                    }
                    translationY = if (scaledH > size.height) {
                        settings.offsetY * (scaledH - size.height) / 2f
                    } else {
                        0f
                    }
                }
            }
        Image(
            bitmap = r.sharp,
            contentDescription = null, // 装饰层，不承载语义
            contentScale = fitContentScale,
            filterQuality = FilterQuality.High,
            modifier = fitTransform,
        )
        val blurred = if (settings.blur.enabled) r.blurred else null
        if (blurred != null) {
            when (settings.blur.target) {
                BlurTarget.GLOBAL, BlurTarget.CARDS -> Image(
                    bitmap = blurred,
                    contentDescription = null,
                    contentScale = fitContentScale,
                    filterQuality = FilterQuality.High,
                    modifier = fitTransform,
                )
                // 区域档：模糊层按区域渐隐（顶部 45% / 底部 45%），
                // 图形层隔离 DstIn 遮罩（只作用于本层，不影响下层原图）；
                // 模糊层与原图层共用同一 fit 变换（像素级对位，N-WP-005）
                BlurTarget.HEADER -> Image(
                    bitmap = blurred,
                    contentDescription = null,
                    contentScale = fitContentScale,
                    filterQuality = FilterQuality.High,
                    modifier = fitTransform
                        .graphicsLayer { }
                        .drawWithCache {
                            val brush = Brush.verticalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.45f,
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(brush = brush, blendMode = BlendMode.DstIn)
                            }
                        },
                )
                BlurTarget.BOTTOM_BAR -> Image(
                    bitmap = blurred,
                    contentDescription = null,
                    contentScale = fitContentScale,
                    filterQuality = FilterQuality.High,
                    modifier = fitTransform
                        .graphicsLayer { }
                        .drawWithCache {
                            val brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startY = size.height * 0.55f,
                                endY = size.height,
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(brush = brush, blendMode = BlendMode.DstIn)
                            }
                        },
                )
            }
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(scrimColor.copy(alpha = settings.scrim)),
        )
    }
}
