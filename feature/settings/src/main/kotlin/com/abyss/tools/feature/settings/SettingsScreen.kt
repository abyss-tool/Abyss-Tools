package com.abyss.tools.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.Manifest
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.MIRROR_AUTO
import com.abyss.tools.core.common.MirrorCatalog
import com.abyss.tools.core.common.UpdateMode
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.CrashGuard
import com.abyss.tools.core.common.RenderSafeMode
import com.abyss.tools.core.common.QuickToolsPrefs
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.WorkbenchState
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.AbyssEdgeTint
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.abyss.tools.core.common.LauncherIcon
import com.abyss.tools.core.common.LauncherIconGateway
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.common.ThemeFlags
import com.abyss.tools.core.common.withCyberpunk
import com.abyss.tools.core.common.withEmber
import com.abyss.tools.core.common.withIvory
import com.abyss.tools.core.common.withCandyWheel
import com.abyss.tools.core.common.withTideLamp
import com.abyss.tools.core.common.withMono
import com.abyss.tools.core.common.withPosy
import com.abyss.tools.core.common.withStompbox
import com.abyss.tools.core.common.withTuft
import com.abyss.tools.core.common.wallpaper.WallpaperSourceChoice
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.theme.hud.hudRightHanded
import com.abyss.tools.core.wallpaperbridge.LocalWallpaperThemeSnapshot
import com.abyss.tools.core.common.background.WallpaperSourceKind
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.wallpaper.CustomWallpaperBody
import com.abyss.tools.feature.wallpaper.LocalWallpaperResolution
import com.abyss.tools.feature.wallpaper.LocalWallpaperFrameHeartbeat
import com.abyss.tools.core.appearance.AppearanceBackdrop
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.core.appearance.LocalAppearanceSettings
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.PrivilegeWorkbenchCard
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import com.abyss.tools.core.designsystem.glass.GlassTuningState
import com.abyss.tools.core.designsystem.glass.LocalAbyssGlassPalette
import com.abyss.tools.core.designsystem.glass.LocalBackgroundGlassAdjustment
import com.abyss.tools.core.designsystem.glass.LocalGlassBackgroundStats
import com.abyss.tools.core.designsystem.glass.LocalGlassBlurScale
import com.abyss.tools.core.designsystem.glass.LocalGlassIntensity
import com.abyss.tools.core.designsystem.glass.LocalGlassSamplingLive
import com.abyss.tools.core.designsystem.glass.LocalGlassTintOpacity
import com.abyss.tools.core.designsystem.glass.resolveEdgeMembraneAlpha
import com.abyss.tools.core.designsystem.glass.resolveGlassTuningState
import com.abyss.tools.core.designsystem.glass.resolveReadabilityFloor
import com.abyss.tools.core.appearance.AppearanceSettings
import com.abyss.tools.core.appearance.BlurQuality
import com.abyss.tools.core.appearance.BlurSpec
import com.abyss.tools.core.appearance.BlurTarget
import com.abyss.tools.core.appearance.WallpaperFit
import com.abyss.tools.core.appearance.AppearancePrefsV2Migration
import com.abyss.tools.core.appearance.FrostSpec
import com.abyss.tools.core.appearance.GaussianBlurProfile
import com.abyss.tools.core.appearance.GlassSampleSpec
import com.abyss.tools.core.appearance.InAppWallpaperScrimPolicy
import com.abyss.tools.core.appearance.legacyScrimMigrates
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxPosterPreview
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelHeroPreview
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonHeroPreview
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHeroPreview
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampHeroPreview
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelHeroPreview
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelSwatches
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyHeroPreview
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.update.ChainVerdict
import com.abyss.tools.core.update.ChangelogManifest
import com.abyss.tools.core.update.InstallExpectation
import com.abyss.tools.core.update.InstallExpectationViolation
import com.abyss.tools.core.update.MirrorRouter
import com.abyss.tools.core.update.PatchInfo
import com.abyss.tools.core.update.PlannedUpdate
import com.abyss.tools.core.update.UpdateCheckResult
import com.abyss.tools.core.update.UpdateFailureClassifier
import com.abyss.tools.core.update.UpdateManager
import com.abyss.tools.core.update.UpdateModeResolver
import com.abyss.tools.core.update.UpdatePlan
import com.abyss.tools.core.update.UpdateTracer
import com.abyss.tools.core.update.VersionManifest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.abyss.tools.core.shell.SessionEvent
import com.abyss.tools.core.shell.SessionLog
import com.abyss.tools.core.shell.SessionOutcome
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.HudMotion
import com.abyss.tools.core.designsystem.theme.hud.HudSnackbarHost
import com.abyss.tools.core.designsystem.theme.hud.LocalCyberpunkThemeRequester
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.designsystem.theme.hud.HudDecor
import com.abyss.tools.core.designsystem.theme.hud.HudMono
import com.abyss.tools.core.designsystem.theme.hud.hudMonoStyle
import java.io.File
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

/**
 * 设置仓储（SharedPreferences + Compose 状态直读直写）。
 * 手动 DI：app 壳构造单例注入，不引 Hilt —— 框架期保持零代码生成依赖。
 */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("abyss_settings", Context.MODE_PRIVATE)

    init {
        // N-WP-006 · 存量蒙层一次性迁移（升级即全彩，用户三图对照反馈的
        // 直接根因）：N-WP-005 只改了默认值与四入口落值，存量用户 prefs
        // 里的历史程序足迹值（0.45 初代默认 / 0.25 N-WP-004 默认 /
        // 0.2 N-WP-004 入口落值）升级后原样生效 —— 壁纸继续被罩。等值
        // 迁移到 0f（全彩直出）；用户主动调过的任意其他值原样保留
        //（偏好不被程序覆盖）。flag 幂等，全进程只跑一次。
        // 必须先于下方所有 _bg* 属性初始化执行（属性声明序 = 初始化序）。
        if (!prefs.getBoolean(KEY_BG_SCRIM_V3_MIGRATED, false)) {
            prefs.edit().putBoolean(KEY_BG_SCRIM_V3_MIGRATED, true).apply()
            val legacy = prefs.getFloat(KEY_BG_SCRIM, Float.NaN)
            if (legacyScrimMigrates(legacy)) {
                prefs.edit().putFloat(KEY_BG_SCRIM, 0f).apply()
            }
        }
        // DC-019 · v2 效果分层一次性迁移（第七轮方案 §6，P1）：旧
        // blur_enabled 等值拷入 gaussian_enabled，四层新键落程序足迹
        // 默认值；幂等 flag + 已有值不覆盖 + 旧键保留一版 —— 决策纯函数
        // 在 core:appearance 全组合单测，此处仅执行 I/O。同样必须先于
        // 下方 _* 属性初始化执行。
        val v2Writes = AppearancePrefsV2Migration.migrate { key ->
            when (key) {
                AppearancePrefsV2Migration.KEY_MIGRATED_FLAG ->
                    if (prefs.contains(key)) prefs.getBoolean(key, false) else null
                else -> if (prefs.contains(key)) prefs.all[key] else null
            }
        }
        if (v2Writes.isNotEmpty()) {
            val editor = prefs.edit()
            for ((k, v) in v2Writes) {
                when (v) {
                    is Boolean -> editor.putBoolean(k, v)
                    is Float -> editor.putFloat(k, v)
                    is Int -> editor.putInt(k, v)
                    is String -> editor.putString(k, v)
                }
            }
            editor.apply()
        }
    }

    private var _glassIntensity by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_INTENSITY, 1f)
    )

    /** 液态玻璃强度（0.4 弱 ~ 1.6 强）：实时驱动 blur / lens 参数。 */
    var glassIntensity: Float
        get() = _glassIntensity
        set(value) {
            _glassIntensity = value.coerceIn(0.4f, 1.6f)
            prefs.edit().putFloat(KEY_GLASS_INTENSITY, _glassIntensity).apply()
        }

    // ── FEAT-042 精调三参：色散 / 边缘光泽 / 膜浓度 ────────────────────

    private var _glassChromatic by androidx.compose.runtime.mutableStateOf(
        prefs.getBoolean(KEY_GLASS_CHROMATIC, true)
    )

    /** 折射色散总开关：与件级 AbyssGlassStyle.chromaticAberration 取与。 */
    var glassChromatic: Boolean
        get() = _glassChromatic
        set(value) {
            _glassChromatic = value
            prefs.edit().putBoolean(KEY_GLASS_CHROMATIC, value).apply()
        }

    private var _glassEdgeGlow by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_EDGE_GLOW, 1f)
    )

    /** 边缘光泽系数（0 无光泽 ~ 1 默认）：乘进 Highlight alpha。 */
    var glassEdgeGlow: Float
        get() = _glassEdgeGlow
        set(value) {
            _glassEdgeGlow = value.coerceIn(0f, 1f)
            prefs.edit().putFloat(KEY_GLASS_EDGE_GLOW, _glassEdgeGlow).apply()
        }

    private var _glassEdgeLightEnabled by mutableStateOf(
        prefs.getBoolean(KEY_GLASS_EDGE_LIGHT_ENABLED, true)
    )

    /**
     * 边缘渐变光总开关（v0.11.12）：关闭后整条边缘光链下线 —— 栏顶 1px
     * 三段式 rim、液滴 4d 流光、Highlight 描边同受一个闸门（经
     * LocalGlassEdgeGlow = 0 下发），不再出现「滑杆归零光带还亮」。
     */
    var glassEdgeLightEnabled: Boolean
        get() = _glassEdgeLightEnabled
        set(value) {
            _glassEdgeLightEnabled = value
            prefs.edit().putBoolean(KEY_GLASS_EDGE_LIGHT_ENABLED, value).apply()
        }

    private var _glassTintOpacity by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_TINT_OPACITY, 1f)
    )

    /** 玻璃膜浓度（0.1 极透 ~ 1 默认）：缩放整栏渐变 tint alpha。 */
    var glassTintOpacity: Float
        get() = _glassTintOpacity
        set(value) {
            _glassTintOpacity = value.coerceIn(0.1f, 1f)
            prefs.edit().putFloat(KEY_GLASS_TINT_OPACITY, _glassTintOpacity).apply()
        }

    // ── v0.11.22 液态玻璃精调扩展：模糊 / 折射 / 色温 / 液滴放大 ────────

    private var _glassBlurScale by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_BLUR_SCALE, 1f)
    )

    /** 模糊强度系数（0.4 弱 ~ 1.6 强）：乘进 blur 半径。 */
    var glassBlurScale: Float
        get() = _glassBlurScale
        set(value) {
            _glassBlurScale = value.coerceIn(0.4f, 1.6f)
            prefs.edit().putFloat(KEY_GLASS_BLUR_SCALE, _glassBlurScale).apply()
        }

    private var _glassLensScale by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_LENS_SCALE, 1f)
    )

    /** 折射强度系数（0.4 弱 ~ 1.6 强）：乘进 lens 高度与位移。 */
    var glassLensScale: Float
        get() = _glassLensScale
        set(value) {
            _glassLensScale = value.coerceIn(0.4f, 1.6f)
            prefs.edit().putFloat(KEY_GLASS_LENS_SCALE, _glassLensScale).apply()
        }

    private var _glassDropletMagnify by mutableStateOf(
        prefs.getBoolean(KEY_GLASS_DROPLET_MAGNIFY, true)
    )

    /** 液滴放大图标开关：关闭后液滴只保留玻璃透镜与选中色薄膜。 */
    var glassDropletMagnify: Boolean
        get() = _glassDropletMagnify
        set(value) {
            _glassDropletMagnify = value
            prefs.edit().putBoolean(KEY_GLASS_DROPLET_MAGNIFY, value).apply()
        }

    private var _glassEdgeTint by mutableStateOf(
        com.abyss.tools.core.common.AbyssEdgeTint.from(
            prefs.getString(KEY_GLASS_EDGE_TINT, null),
        )
    )

    /** 边缘光色温档位（冷白 / 暖金 / 极光）。 */
    var glassEdgeTint: com.abyss.tools.core.common.AbyssEdgeTint
        get() = _glassEdgeTint
        set(value) {
            _glassEdgeTint = value
            prefs.edit().putString(KEY_GLASS_EDGE_TINT, value.storageValue).apply()
        }

    private var _glassLiquidBounce by mutableStateOf(
        prefs.getBoolean(KEY_GLASS_LIQUID_BOUNCE, false)
    )

    /**
     * 液滴弹动效果开关：true = 切换 tab / 松手吸附恢复弹性回弹，
     * false = N-UI-003 R05 现状平稳吸附；只换弹簧参数，不重建
     * AbyssLiquidMotion（拖动中切换即时生效、不打断手势）。
     */
    var glassLiquidBounce: Boolean
        get() = _glassLiquidBounce
        set(value) {
            _glassLiquidBounce = value
            prefs.edit().putBoolean(KEY_GLASS_LIQUID_BOUNCE, value).apply()
        }

    // ── FR-TOUCH-001 / FR-TOUCH-002 触感反馈批次（液态玻璃指示器）──────

    private var _glassZeroDisplacement by mutableStateOf(
        prefs.getBoolean(KEY_GLASS_ZERO_DISPLACEMENT, true)
    )

    /**
     * 图标零位移开关（默认开）：指示器滑近 / 停靠 / 长按时图标节点零位移，
     * 触碰反馈只在玻璃材质绘制层；关闭后逐字还原旧交接观感（③ 淡出 +
     * 4c 淡入的跨层字形交接）。
     */
    var glassZeroDisplacement: Boolean
        get() = _glassZeroDisplacement
        set(value) {
            _glassZeroDisplacement = value
            prefs.edit().putBoolean(KEY_GLASS_ZERO_DISPLACEMENT, value).apply()
        }

    private var _glassTouchRim by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_TOUCH_RIM, 0.75f)
    )

    /** 触碰弧光强度（0 无 ~ 1 默认 0.75）：指示器滑近图标的边缘高光。 */
    var glassTouchRim: Float
        get() = _glassTouchRim
        set(value) {
            _glassTouchRim = value.coerceIn(0f, 1f)
            prefs.edit().putFloat(KEY_GLASS_TOUCH_RIM, _glassTouchRim).apply()
        }

    private var _glassPressDeform by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_PRESS_DEFORM, 0.10f)
    )

    /**
     * 长按形变幅度（0 关闭 ~ 0.25 默认 0.10）：液滴沿水平拉伸 / 纵向
     * 收窄的比例上限；0 = 功能关闭。
     */
    var glassPressDeform: Float
        get() = _glassPressDeform
        set(value) {
            _glassPressDeform = value.coerceIn(0f, 0.25f)
            prefs.edit().putFloat(KEY_GLASS_PRESS_DEFORM, _glassPressDeform).apply()
        }

    private var _glassReboundDamping by androidx.compose.runtime.mutableFloatStateOf(
        prefs.getFloat(KEY_GLASS_REBOUND_DAMPING, 0.5f)
    )

    /**
     * 回弹 spring 阻尼比（0.3 果冻 ~ 1 无过冲，默认 0.5）：长按形变
     * 松手回弹的弹簧阻尼，<1 允许果冻式过冲。
     */
    var glassReboundDamping: Float
        get() = _glassReboundDamping
        set(value) {
            _glassReboundDamping = value.coerceIn(0.3f, 1f)
            prefs.edit().putFloat(KEY_GLASS_REBOUND_DAMPING, _glassReboundDamping).apply()
        }

    /**
     * 恢复「玻璃与液滴」面板全部精调项默认值（不含滑动指示器样式 ——
     * 独立域；同面板的玻璃采样清晰度与应用内壁纸浅色蒙层一并纳入 ——
     * 面板内所见即所复）。
     */
    fun resetGlassSettings() {
        glassIntensity = 1f
        glassChromatic = true
        glassEdgeLightEnabled = true
        glassEdgeGlow = 1f
        glassTintOpacity = 1f
        glassBlurScale = 1f
        glassLensScale = 1f
        glassDropletMagnify = true
        glassLiquidBounce = false
        glassEdgeTint = com.abyss.tools.core.common.AbyssEdgeTint.DEFAULT
        // FR-TOUCH-001 / FR-TOUCH-002 触感反馈默认值
        glassZeroDisplacement = true
        glassTouchRim = 0.75f
        glassPressDeform = 0.10f
        glassReboundDamping = 0.5f
        glassSnapshotScale = GlassSampleSpec.DEFAULT_SNAPSHOT_SCALE
        inAppScrimLight = InAppWallpaperScrimPolicy.LIGHT_DEFAULT
    }

    // ── 外观背景（ARC-013 / DC-013 · abyss-appearance-prefs-v1）──────
    // 偏好单一事实源仍是本仓储（D-5：不新建第二份 SharedPreferences）；
    // 非法持久化值一律读取侧回落默认（fail-closed），不静默当作成功。

    private var _bgEnabled by mutableStateOf(prefs.getBoolean(KEY_BG_ENABLED, false))

    /** 自定义背景总开关（默认关闭，D-4：新增项零打扰）。 */
    var bgEnabled: Boolean
        get() = _bgEnabled
        set(value) {
            _bgEnabled = value
            prefs.edit().putBoolean(KEY_BG_ENABLED, value).apply()
        }

    private var _bgUri by mutableStateOf(prefs.getString(KEY_BG_URI, null))

    /** 背景图片 content:// 持久化 URI（渲染首选私有缓存，不依赖授权存活）。 */
    var bgUri: String?
        get() = _bgUri
        set(value) {
            _bgUri = value
            // putString(key, null) 按平台契约删除该键（等价 remove）
            prefs.edit().putString(KEY_BG_URI, value).apply()
        }

    private var _bgScale by mutableFloatStateOf(
        prefs.getFloat(KEY_BG_SCALE, 1f).coerceIn(0.8f, 3f),
    )

    /** 背景缩放（0.8 ~ 3.0，绘制期参数；N-WP-004 扩域支持壁纸裁切构图）。 */
    var bgScale: Float
        get() = _bgScale
        set(value) {
            _bgScale = value.coerceIn(0.8f, 3f)
            prefs.edit().putFloat(KEY_BG_SCALE, _bgScale).apply()
        }

    private var _bgGrayscale by mutableStateOf(prefs.getBoolean(KEY_BG_GRAYSCALE, false))

    /** 背景灰度化（Mono 档强制 true，ADR-013-C）。 */
    var bgGrayscale: Boolean
        get() = _bgGrayscale
        set(value) {
            _bgGrayscale = value
            prefs.edit().putBoolean(KEY_BG_GRAYSCALE, value).apply()
        }

    private var _blurEnabled by mutableStateOf(prefs.getBoolean(KEY_BG_BLUR_ENABLED, false))

    /** 静态高斯模糊开关（默认关闭；开启后走纯 Kotlin 预模糊，零 GPU pass）。 */
    var blurEnabled: Boolean
        get() = _blurEnabled
        set(value) {
            _blurEnabled = value
            prefs.edit().putBoolean(KEY_BG_BLUR_ENABLED, value).apply()
        }

    private var _blurRadius by mutableStateOf(
        prefs.getInt(KEY_BG_BLUR_RADIUS, BlurSpec.DEFAULT_RADIUS)
            .coerceIn(0, BlurSpec.MAX_RADIUS),
    )

    /** 模糊半径（0 ~ 32，降采样后像素；写入侧即校验，非法值拒绝）。 */
    var blurRadius: Int
        get() = _blurRadius
        set(value) {
            _blurRadius = value.coerceIn(0, BlurSpec.MAX_RADIUS)
            prefs.edit().putInt(KEY_BG_BLUR_RADIUS, _blurRadius).apply()
        }

    private var _blurTarget by mutableStateOf(
        BlurTarget.fromStorage(prefs.getString(KEY_BG_BLUR_TARGET, null)),
    )

    /** 模糊应用范围（global / header / bottombar / cards，fail-closed 回落 GLOBAL）。 */
    var blurTarget: BlurTarget
        get() = _blurTarget
        set(value) {
            _blurTarget = value
            prefs.edit().putString(KEY_BG_BLUR_TARGET, value.name.lowercase()).apply()
        }

    private var _bgScrim by mutableFloatStateOf(
        prefs.getFloat(KEY_BG_SCRIM, 0.1f).coerceIn(0f, 0.75f),
    )

    /** 背景蒙层不透明度（0 ~ 0.75，保证文字对比度；N-WP-005 默认 0.1 轻蒙）。 */
    var bgScrim: Float
        get() = _bgScrim
        set(value) {
            _bgScrim = value.coerceIn(0f, 0.75f)
            prefs.edit().putFloat(KEY_BG_SCRIM, _bgScrim).apply()
        }

    // ── DC-019 · v2 效果分层四层（第七轮方案 §4.5 / §6，P1 契约层）──
    // 高斯 / 磨砂 / 蒙层 / 玻璃采样各自独立开关 + 独立强度（FR-015/
    // FR-020）；渲染层接线在 P2，总控卡 UI 在 P4 —— 本段只落偏好读写
    // 与 fail-closed 值域，不触既有 v1 行为。

    private var _gaussianEnabled by mutableStateOf(
        if (prefs.contains(KEY_BG_GAUSSIAN_ENABLED)) {
            prefs.getBoolean(KEY_BG_GAUSSIAN_ENABLED, false)
        } else {
            prefs.getBoolean(KEY_BG_BLUR_ENABLED, false)
        },
    )

    /**
     * L1 高斯模糊独立开关（v2）：迁移自旧 blur_enabled（等值继承，
     * 观感连续）；旧键回退读取仅防御迁移失败场景，写入一律走新键
     * （旧键保留一版不删，P6 再清理）。
     */
    var gaussianEnabled: Boolean
        get() = _gaussianEnabled
        set(value) {
            _gaussianEnabled = value
            prefs.edit().putBoolean(KEY_BG_GAUSSIAN_ENABLED, value).apply()
        }

    private var _gaussianProfile by mutableStateOf(
        GaussianBlurProfile.fromStorage(prefs.getString(KEY_BG_GAUSSIAN_PROFILE, null)),
    )

    /**
     * L1 高斯档位（baseline / light / standard / strong / reference）；
     * REFERENCE 未标定前置灰（FR-019），UI 在 P4 接。
     */
    var gaussianProfile: GaussianBlurProfile
        get() = _gaussianProfile
        set(value) {
            _gaussianProfile = value
            prefs.edit().putString(KEY_BG_GAUSSIAN_PROFILE, value.name.lowercase()).apply()
        }

    private var _frostEnabled by mutableStateOf(prefs.getBoolean(KEY_BG_FROST_ENABLED, false))

    /** L2 磨砂/霜面独立开关（默认关，零打扰；FR-015/FR-016）。 */
    var frostEnabled: Boolean
        get() = _frostEnabled
        set(value) {
            _frostEnabled = value
            prefs.edit().putBoolean(KEY_BG_FROST_ENABLED, value).apply()
        }

    private var _frostIntensity by mutableFloatStateOf(
        prefs.getFloat(KEY_BG_FROST_INTENSITY, FrostSpec.DEFAULT_INTENSITY).coerceIn(0f, 1f),
    )

    /** L2 磨砂强度（0 ~ 1，写入侧 coerce；即时预览 + 去抖在 P4 UI）。 */
    var frostIntensity: Float
        get() = _frostIntensity
        set(value) {
            _frostIntensity = value.coerceIn(0f, 1f)
            prefs.edit().putFloat(KEY_BG_FROST_INTENSITY, _frostIntensity).apply()
        }

    private var _scrimEnabled by mutableStateOf(prefs.getBoolean(KEY_BG_SCRIM_ENABLED, true))

    /**
     * L3 蒙层总开关（默认开，保持既有 scrim 值语义；v2 起不再随高斯
     * 开关一起隐藏 —— S4 根治）。
     */
    var scrimEnabled: Boolean
        get() = _scrimEnabled
        set(value) {
            _scrimEnabled = value
            prefs.edit().putBoolean(KEY_BG_SCRIM_ENABLED, value).apply()
        }

    private var _glassSnapshotScale by mutableStateOf(
        GlassSampleSpec.snapshotScaleFromStorage(
            prefs.getInt(KEY_WALLPAPER_GLASS_SNAPSHOT_SCALE, GlassSampleSpec.DEFAULT_SNAPSHOT_SCALE),
        ),
    )

    /**
     * L4 玻璃采样面分辨率档（1 高清 / 2 默认 / 3 性能；fail-closed
     * 回落 2；采样面接线在 P2 —— FR-005 / AC-005）。
     */
    var glassSnapshotScale: Int
        get() = _glassSnapshotScale
        set(value) {
            _glassSnapshotScale = GlassSampleSpec.snapshotScaleFromStorage(value)
            prefs.edit().putInt(KEY_WALLPAPER_GLASS_SNAPSHOT_SCALE, _glassSnapshotScale).apply()
        }

    private var _inAppScrimLight by mutableFloatStateOf(
        prefs.getFloat(
            KEY_WALLPAPER_IN_APP_SCRIM_LIGHT,
            InAppWallpaperScrimPolicy.LIGHT_DEFAULT,
        ).coerceIn(0f, InAppWallpaperScrimPolicy.LIGHT_MAX),
    )

    /**
     * 应用内壁纸浅色蒙层（FR-006 / AC-004）：替代硬编码 0.7f（S1
     * 洗白根因）；深色 0.12 常量保留不参数化。消费方接线在 P2。
     */
    var inAppScrimLight: Float
        get() = _inAppScrimLight
        set(value) {
            _inAppScrimLight = value.coerceIn(0f, InAppWallpaperScrimPolicy.LIGHT_MAX)
            prefs.edit().putFloat(KEY_WALLPAPER_IN_APP_SCRIM_LIGHT, _inAppScrimLight).apply()
        }

    private var _wallpaperSourceChoice by mutableStateOf(
        WallpaperSourceChoice.fromStorage(prefs.getString(KEY_WALLPAPER_SOURCE_CHOICE, null)),
    )

    /**
     * N-BG-010（FR-010 · P4）· 壁纸源总控卡四选一：
     * AUTO（默认，按三源开关推导 —— 存量用户零打扰）/ 显式四选一
     * （选择 + 联动翻源开关，旧源参数偏好保留不删，回滚零成本）。
     * fail-closed：非法值回落 AUTO（FR-018）。
     */
    var wallpaperSourceChoice: WallpaperSourceChoice
        get() = _wallpaperSourceChoice
        set(value) {
            _wallpaperSourceChoice = value
            prefs.edit().putString(KEY_WALLPAPER_SOURCE_CHOICE, value.storage).apply()
        }

    private var _bridgeEnabled by mutableStateOf(prefs.getBoolean(KEY_WALLPAPER_BRIDGE_ENABLED, false))

    /**
     * N-WP-008 M0（§6.4）· 系统壁纸桥总开关（bridge_enabled，默认 false
     * —— 存量用户零打扰，AC-6 回滚零成本）。开 = T0 透传候选 + T1 语义
     * 色常驻（AUTO 下次位于动态媒体，显式选「系统桥」时最高）。
     */
    var bridgeEnabled: Boolean
        get() = _bridgeEnabled
        set(value) {
            _bridgeEnabled = value
            prefs.edit().putBoolean(KEY_WALLPAPER_BRIDGE_ENABLED, value).apply()
        }

    private var _bgFit by mutableStateOf(
        WallpaperFit.fromStorage(prefs.getString(KEY_BG_FIT, null)),
    )

    /** 壁纸填充方式（crop / fit / stretch，fail-closed 回落 CROP；N-WP-005）。 */
    var bgFit: WallpaperFit
        get() = _bgFit
        set(value) {
            _bgFit = value
            prefs.edit().putString(KEY_BG_FIT, value.name.lowercase()).apply()
        }

    private var _bgOffsetX by mutableFloatStateOf(
        prefs.getFloat(KEY_BG_OFFSET_X, 0f).coerceIn(-1f, 1f),
    )

    /** 壁纸水平平移（-1 ~ 1 归一化，绘制期参数；N-WP-005）。 */
    var bgOffsetX: Float
        get() = _bgOffsetX
        set(value) {
            _bgOffsetX = value.coerceIn(-1f, 1f)
            prefs.edit().putFloat(KEY_BG_OFFSET_X, _bgOffsetX).apply()
        }

    private var _bgOffsetY by mutableFloatStateOf(
        prefs.getFloat(KEY_BG_OFFSET_Y, 0f).coerceIn(-1f, 1f),
    )

    /** 壁纸垂直平移（-1 ~ 1 归一化，绘制期参数；N-WP-005）。 */
    var bgOffsetY: Float
        get() = _bgOffsetY
        set(value) {
            _bgOffsetY = value.coerceIn(-1f, 1f)
            prefs.edit().putFloat(KEY_BG_OFFSET_Y, _bgOffsetY).apply()
        }

    private var _blurQuality by mutableStateOf(
        BlurQuality.fromStorage(prefs.getString(KEY_BG_QUALITY, null)),
    )

    /** 解码画质（low / balanced / high，fail-closed 回落 BALANCED）。 */
    var blurQuality: BlurQuality
        get() = _blurQuality
        set(value) {
            _blurQuality = value
            prefs.edit().putString(KEY_BG_QUALITY, value.name.lowercase()).apply()
        }

    /**
     * 外观背景聚合快照（ARC-013 §5.2 生效链）：AbyssRoot 经
     * LocalAppearanceSettings 注入渲染层；设置页 1:1 预览卡同构消费。
     */
    val appearanceSettings: AppearanceSettings
        get() = AppearanceSettings(
            enabled = bgEnabled,
            imageUri = bgUri,
            blur = BlurSpec(
                enabled = blurEnabled,
                radius = blurRadius,
                target = blurTarget,
                quality = blurQuality,
            ),
            // N-WP-007 / DC-019（FR-015 · P4）：L3 蒙层独立开关折算 ——
            // 关 = 渲染层按 0（AppearanceBackdrop scrim 段），滑杆值
            // 保留可调（偏好不丢）。
            scrim = if (scrimEnabled) bgScrim else 0f,
            grayscale = bgGrayscale,
            scale = bgScale,
            fit = bgFit,
            offsetX = bgOffsetX,
            offsetY = bgOffsetY,
        )

    /** 恢复外观背景全部默认值（不触碰玻璃精调项；缓存文件由调用方清理）。 */
    fun resetAppearanceBackground() {
        bgEnabled = false
        bgUri = null
        bgScale = 1f
        bgGrayscale = false
        blurEnabled = false
        blurRadius = BlurSpec.DEFAULT_RADIUS
        blurTarget = BlurTarget.GLOBAL
        bgScrim = 0.1f
        blurQuality = BlurQuality.BALANCED
        bgFit = WallpaperFit.CROP
        bgOffsetX = 0f
        bgOffsetY = 0f
        // DC-019（FR-020）：v2 四层新键同步归位（高斯 / 磨砂 / 蒙层 /
        // 玻璃采样 + 应用内浅色蒙层）—— reset 不留半套旧值。
        gaussianEnabled = false
        gaussianProfile = GaussianBlurProfile.BASELINE
        frostEnabled = false
        frostIntensity = FrostSpec.DEFAULT_INTENSITY
        scrimEnabled = true
        glassSnapshotScale = GlassSampleSpec.DEFAULT_SNAPSHOT_SCALE
        inAppScrimLight = InAppWallpaperScrimPolicy.LIGHT_DEFAULT
    }

    private var _checkOnLaunch by mutableStateOf(prefs.getBoolean(KEY_CHECK_ON_LAUNCH, false))

    /** 启动时自动检查补丁更新。 */
    var checkOnLaunch: Boolean
        get() = _checkOnLaunch
        set(value) {
            _checkOnLaunch = value
            prefs.edit().putBoolean(KEY_CHECK_ON_LAUNCH, value).apply()
        }

    // ── N-UI-003 R08：快捷工具自定义（abyss_settings 单一事实源，禁止第二份 prefs）──

    /**
     * 快捷工具有序 id 列表：读 = 存储串经 [QuickToolsPrefs.normalize]
     * 归一化（未知 id 丢弃 / 去重 / 截断 8 / 坏值 fail-closed 回默认表，
     * 绝不抛）；写 = 逗号串落盘。旧版本 / 坏数据升级零崩溃（AC-008）。
     */
    private var _quickToolIds by mutableStateOf(
        QuickToolsPrefs.normalize(prefs.getString(KEY_QUICK_TOOLS, null), ToolCatalog.allIds),
    )

    /** 仪表盘快捷工具（有序，≤ [QuickToolsPrefs.MAX]；编辑面板退出时一次性回写）。 */
    var quickToolIds: List<String>
        get() = _quickToolIds
        set(value) {
            _quickToolIds = value
            prefs.edit().putString(KEY_QUICK_TOOLS, value.joinToString(",")).apply()
        }

    // ── N-UPD-004 v3（v0.12.20）· 实验全量下线裁决（用户指令：「下载速度
    //    还没之前快，恢复之前的下载方式，实验性内容直接不要了」）：加速
    //    机制整体移除，下载回退 v0.11.49 基线（单连接断点续传 + 整包缓存
    //    命中秒回 + 跨版本补丁链一次合成）。旧键 update_fast_* / 自动预热
    //    残值停读停写（SharedPreferences 残值无害，自然过期）。

    private var _lastCheckSummary by mutableStateOf(prefs.getString(KEY_LAST_CHECK, null) ?: "尚未检查")

    /** 上次检查结果摘要（人话）。 */
    var lastCheckSummary: String
        get() = _lastCheckSummary
        set(value) {
            _lastCheckSummary = value
            prefs.edit().putString(KEY_LAST_CHECK, value).apply()
        }

    private var _lastCheckAt by mutableStateOf(prefs.getLong(KEY_LAST_CHECK_AT, 0L))

    var lastCheckAt: Long
        get() = _lastCheckAt
        set(value) {
            _lastCheckAt = value
            prefs.edit().putLong(KEY_LAST_CHECK_AT, value).apply()
        }

    private var _onboardingCompleted by mutableStateOf(prefs.getBoolean(KEY_ONBOARDING_DONE, false))

    /** 首启新手引导（权限一站式）是否已完成 —— 未完成不进主界面。 */
    var onboardingCompleted: Boolean
        get() = _onboardingCompleted
        set(value) {
            _onboardingCompleted = value
            prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()
        }

    private var _downloadMirror by mutableStateOf(
        prefs.getString(KEY_DOWNLOAD_MIRROR, com.abyss.tools.core.common.MIRROR_AUTO)
            ?: com.abyss.tools.core.common.MIRROR_AUTO,
    )

    private var _dynamicColor by mutableStateOf(prefs.getBoolean(KEY_DYNAMIC_COLOR, false))

    private var _monoTheme by mutableStateOf(prefs.getBoolean(KEY_MONO_THEME, false))

    private var _cyberpunkTheme by mutableStateOf(prefs.getBoolean(KEY_CYBERPUNK_THEME, false))

    private var _cyberpunkAccent by mutableStateOf(
        CyberpunkAccent.parse(prefs.getString(KEY_CYBERPUNK_ACCENT, null))
    )

    private var _stompboxTheme by mutableStateOf(prefs.getBoolean(KEY_THEME_STOMPBOX, false))

    private var _tuftTheme by mutableStateOf(prefs.getBoolean(KEY_THEME_TUFT, false))

    private var _posyTheme by mutableStateOf(prefs.getBoolean(KEY_THEME_POSY, false))

    private var _emberTheme by mutableStateOf(prefs.getBoolean(KEY_THEME_EMBER, false))

    private var _ivoryTheme by mutableStateOf(prefs.getBoolean(KEY_THEME_IVORY, false))

    private var _tideLampTheme by mutableStateOf(prefs.getBoolean(KEY_THEME_TIDELAMP, false))

    private var _candyWheelTheme by mutableStateOf(prefs.getBoolean(KEY_THEME_CANDYWHEEL, false))

    private var _candyWheelBody by mutableStateOf(CandyWheelBody.parse(prefs.getString(KEY_CANDY_WHEEL_BODY, null)))

    /**
     * 单色 Mono 主题档（ARC-012 D-8，v0.11.x）：默认关闭 —— 可选档 +
     * 灰度开关上线，关闭即回到现有 M3E 玻璃主题（回滚零成本）；开启时
     * 动态取色自动失效（零色相优先于壁纸种子色），玻璃收敛为中性实底。
     * ARC-014 D-1：与赛博档互斥（后开者胜）—— 写入侧经 [ThemeFlags]
     * 单点裁决，全局仅 默认 / Mono / 赛博 三合法态。
     */
    var monoTheme: Boolean
        get() = _monoTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withMono(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 霓虹夜城赛博主题档（ARC-014，v0.12.x）：默认关闭 —— 可选档 + 灰度
     * 开关上线，关闭即回到现有主题（回滚零成本）；开启时动态取色自动
     * 失效（主题语义优先于壁纸种子色），底栏换近黑实底 + 2dp 荧光黄指示
     * 条。互斥裁决同 [monoTheme]（后开者胜）。不强制灰度（ARC-014 裁决
     * 三）：外观背景用户偏好原样生效 —— 与 Mono 档 ADR-013-C 形成对照，
     * 赛博档靠霓虹三色 role 映射表达，不靠背景让位。
     */
    var cyberpunkTheme: Boolean
        get() = _cyberpunkTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withCyberpunk(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 演出海报（Stompbox Gig）主题档（ARC-015 D-1，v0.12.x）：默认关闭 ——
     * 奶油画布 + 墨描边 + 硬投影 + 方角字阶的海报墙观感；开启时动态取色
     * 自动失效（海报色优先于壁纸种子色），玻璃收敛为平涂实底。互斥裁决
     * 同 [monoTheme]（后开者胜 —— 与单色 / 赛博经 ThemeFlags 三档单点
     * 裁决）；关闭即回到现有主题（回滚零成本）。
     */
    var stompboxTheme: Boolean
        get() = _stompboxTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withStompbox(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 毛线计数（Tuft Tally）主题档（ARC-016 D-1，v0.12.x）：默认关闭 ——
     * 奶油画布 + 玫瑰波浪 + 深红描边贴纸卡 + 实心投影边 + 火焰橙唯一主
     * 操作的贴纸观感；开启时动态取色自动失效（贴纸色优先于壁纸种子色），
     * 玻璃收敛为平涂实底。互斥裁决同 [monoTheme]（后开者胜 —— 与单色 /
     * 赛博 / 海报经 ThemeFlags 四档单点裁决）；关闭即回到现有主题
     *（回滚零成本）。
     */
    var tuftTheme: Boolean
        get() = _tuftTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withTuft(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 花环月桂（Posy Laurel）主题档（ARC-017 D-1，v0.12.x）：默认关闭 ——
     * 冷调米白画布 + 白色日光放射 + 无描边白卡淡紫柔影 + 珊瑚唯一主操
     * 作 + 月桂对加冕大数字 + 扇贝形家族的贺卡观感；开启时动态取色
     * 自动失效（贺卡色优先于壁纸种子色），玻璃收敛为平涂实底。互斥
     * 裁决同 [monoTheme]（后开者胜 —— 与单色 / 赛博 / 海报 / 毛线计数
     * 经 ThemeFlags 五档单点裁决）；关闭即回到现有主题（回滚零成本）。
     */
    var posyTheme: Boolean
        get() = _posyTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withPosy(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 余烬缎带（Ember Ribbon）主题档（ARC-018 D-1，v0.12.x）：默认关闭 ——
     * 暖黑画布 + 顶缘辉光 + 熔岩声波缎带（紫→洋红→珊瑚→橙→金）+ 琥珀渐变
     * 唯一主操作 + 金=选中态的暗房观感；开启时动态取色自动失效（缎带色优先
     * 于壁纸种子色），玻璃收敛为平涂实底。互斥裁决同 [monoTheme]（后开者
     * 胜 —— 与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂经 ThemeFlags 六档
     * 单点裁决）；关闭即回到现有主题（回滚零成本）。
     */
    var emberTheme: Boolean
        get() = _emberTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withEmber(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 象牙潮汐（Ivory Tide）主题档（ARC-019 D-1，v0.12.x）：默认关闭 ——
     * 暖象牙纸 + 衬线正文 + 潮汐即状态（粉蓝聆听 / 腮红播讲 / 沙金静息）+
     * 半透白胶囊三圆主控制器 + 发丝线分隔的纸面观感；开启时动态取色
     * 自动失效（潮汐色优先于壁纸种子色），玻璃收敛为平涂实底。互斥
     * 裁决同 [monoTheme]（后开者胜 —— 与单色 / 赛博 / 海报 / 毛线计数 /
     * 花环月桂 / 余烬缎带经 ThemeFlags 七档单点裁决）；关闭即回到现有
     * 主题（回滚零成本）。
     */
    var ivoryTheme: Boolean
        get() = _ivoryTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withIvory(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 潮灯（Tide Lamp）主题档（ARC-020 D-1，v0.12.x）：默认关闭 ——
     * 水色→泡沫白渐变画布 + 奶油卡面 1.2dp 海玻璃描边 + 深青墨圆体
     * 字阶 + 青蓝品牌实心 + 黄油唯一暖音 + 浮动奶油底栏（全系统唯一
     * 软投影）的睡前浅水观感；开启时动态取色自动失效（潮灯色优先于
     * 壁纸种子色），玻璃收敛为平涂实底。互斥裁决同 [monoTheme]
     *（后开者胜 —— 与单色 / 赛博 / 海报 / 毛线计数 / 花环月桂 /
     * 余烬缎带 / 象牙潮汐经 ThemeFlags 八档单点裁决）；关闭即回到现有
     * 主题（回滚零成本）。
     */
    var tideLampTheme: Boolean
        get() = _tideLampTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withTideLamp(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 糖果转盘（Candy Wheel）主题档（ARC-021 D-1，v0.12.x）：默认关闭
     * —— 掌上糖果机观感：单色糖果塑料机身画布（五选一 + 3% 颗粒 +
     * 亮倒角 + 四角螺丝）+ 近黑显示窗卡面 + 环色 accent + 黄状态点 /
     * 珊瑚破坏 / 石墨保存的色彩纪律；开启时动态取色自动失效（糖果色
     * 优先于壁纸种子色），玻璃收敛为平涂实底（风格卡 §7 封禁毛玻璃）。
     * 互斥裁决同 [monoTheme]（后开者胜 —— 与单色 / 赛博 / 海报 / 毛线
     * 计数 / 花环月桂 / 余烬缎带 / 象牙潮汐 / 潮灯经 ThemeFlags 九档单点
     * 裁决）；关闭即回到现有主题（回滚零成本）。
     */
    var candyWheelTheme: Boolean
        get() = _candyWheelTheme
        set(value) {
            val next = ThemeFlags(_monoTheme, _cyberpunkTheme, _stompboxTheme, _tuftTheme, _posyTheme, _emberTheme, _ivoryTheme, _tideLampTheme, _candyWheelTheme).withCandyWheel(value)
            _monoTheme = next.mono
            _cyberpunkTheme = next.cyberpunk
            _stompboxTheme = next.stompbox
            _tuftTheme = next.tuft
            _posyTheme = next.posy
            _emberTheme = next.ember
            _ivoryTheme = next.ivory
            _tideLampTheme = next.tideLamp
            _candyWheelTheme = next.candyWheel
            prefs.edit()
                .putBoolean(KEY_MONO_THEME, next.mono)
                .putBoolean(KEY_CYBERPUNK_THEME, next.cyberpunk)
                .putBoolean(KEY_THEME_STOMPBOX, next.stompbox)
                .putBoolean(KEY_THEME_TUFT, next.tuft)
                .putBoolean(KEY_THEME_POSY, next.posy)
                .putBoolean(KEY_THEME_EMBER, next.ember)
                .putBoolean(KEY_THEME_IVORY, next.ivory)
                .putBoolean(KEY_THEME_TIDELAMP, next.tideLamp)
                .putBoolean(KEY_THEME_CANDYWHEEL, next.candyWheel)
                .apply()
        }

    /**
     * 糖果机身五选一子档（ARC-021 D-4）：青（缺省）/ 洋红 / 葡萄 /
     * 青柠 / 枪灰 —— 画布 / 卡框 / 底栏环色与设置页标本同一数据链；
     * 仅糖果转盘档开启时生效；未知 / 损坏持久化值经
     * [CandyWheelBody.parse] fail-closed 回落青机身（CyberpunkAccent
     * 同构先例）。
     */
    var candyWheelBody: CandyWheelBody
        get() = _candyWheelBody
        set(value) {
            _candyWheelBody = value
            prefs.edit().putString(KEY_CANDY_WHEEL_BODY, value.id).apply()
        }

    /**
     * 赛博强调色（ARC-014 M3 D-13 → FEAT-046 M4 → N-UI-008 合并批次）：
     * 义眼红（默认）/ 霓虹青 / 荧光黄 —— 骨架冻结共享，线族随强调色换装
     *（hudColorScheme 线族分发）。仅赛博档开启时生效；未知 / 损坏持久化值
     * 经 [CyberpunkAccent.parse] fail-closed 回落义眼红档。合并批次：换装
     * 改**随机界面随机触发**（CyberpunkAccentRandomizer，App 壳观察返回
     * 栈页变更以 1/3 概率随机翻转，M4 单控点击轮换退役）；写入即经
     * LocalCyberpunkAccent 下发，展示态与本属性同源。
     */
    var cyberpunkAccent: CyberpunkAccent
        get() = _cyberpunkAccent
        set(value) {
            _cyberpunkAccent = value
            prefs.edit().putString(KEY_CYBERPUNK_ACCENT, value.key).apply()
        }

    private var _secureScreen by mutableStateOf(prefs.getBoolean(KEY_SECURE_SCREEN, false))

    /**
     * 防截屏 FLAG_SECURE（N-PRV-001 FR-001）：作用于本 App 窗口，
     * 状态持久化；MainActivity 按此值重算窗口 flag（开关即时生效）。
     */
    var secureScreen: Boolean
        get() = _secureScreen
        set(value) {
            _secureScreen = value
            prefs.edit().putBoolean(KEY_SECURE_SCREEN, value).apply()
        }

    /**
     * 跟随壁纸动态取色（v0.8.0，Material You）：Android 12+ 生效 ——
     * 整套 M3 色板从壁纸种子色派生；老系统 / 关闭时回落深渊默认色板。
     * 学习 Google 的个性化色彩语言，装饰层 fail-open（能力缺失不闪退）。
     */
    var dynamicColor: Boolean
        get() = _dynamicColor
        set(value) {
            _dynamicColor = value
            prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, value).apply()
        }

    /**
     * 下载镜像偏好（v0.7.0）：镜像 id 或 "auto"（延迟择优）。
     * 插件中心与更新通道共用；MirrorRouter 实时读取。
     */
    var downloadMirror: String
        get() = _downloadMirror
        set(value) {
            _downloadMirror = value
            prefs.edit().putString(KEY_DOWNLOAD_MIRROR, value).apply()
        }

    private var _updateMode by mutableStateOf(
        com.abyss.tools.core.common.UpdateMode.parse(
            prefs.getString(KEY_UPDATE_MODE, null),
        )
    )

    /**
     * 更新模式三档（N-UPD-005 · FR-001）：AUTO 默认 = 基线行为。
     * 损坏 / 未知持久化值经 [com.abyss.tools.core.common.UpdateMode.parse]
     * fail-closed 回落 AUTO（不写回覆盖原值）；选择即刻持久化，下一次
     * 「检查更新」即按新模式裁决，无需重启。
     */
    var updateMode: com.abyss.tools.core.common.UpdateMode
        get() = _updateMode
        set(value) {
            _updateMode = value
            prefs.edit().putString(KEY_UPDATE_MODE, value.storageKey).apply()
        }

    private var _navIndicatorStyle by mutableStateOf(
        com.abyss.tools.core.common.AbyssIndicatorStyle.from(
            prefs.getString(KEY_NAV_INDICATOR_STYLE, null),
        ),
    )

    /**
     * 底栏滑动指示器渲染档位（FEAT-033）：只存字符串 "frosted"/"clear"
     * （不存 ordinal / 类名）；读取端 fail-closed —— 任何非两值字符串
     * （含空串 / 旧版残留 / 被篡改）经 AbyssIndicatorStyle.from 回退
     * FROSTED，不抛、不写回覆盖用户原值（下次读仍回退）。
     */
    var navIndicatorStyle: com.abyss.tools.core.common.AbyssIndicatorStyle
        get() = _navIndicatorStyle
        set(value) {
            _navIndicatorStyle = value
            prefs.edit().putString(KEY_NAV_INDICATOR_STYLE, value.storageValue).apply()
        }

    private var _launcherIcon by mutableStateOf(
        com.abyss.tools.core.common.LauncherIcon.from(prefs.getString(KEY_LAUNCHER_ICON, null)),
    )

    /**
     * 桌面图标档位（FEAT-036）：只存字符串
     * "girl"/"boy"/"cyan"/"red"/"blue"；fail-closed 回退默认档。显示缓存 ——
     * 真值以 LauncherIconGateway 的组件启停态为准（apply 成功后才写回）。
     */
    var launcherIcon: com.abyss.tools.core.common.LauncherIcon
        get() = _launcherIcon
        set(value) {
            _launcherIcon = value
            prefs.edit().putString(KEY_LAUNCHER_ICON, value.storageValue).apply()
        }

    // ── N-ICON-002：自定义图片模式（用户意图标记，真值以组件态为准）──

    private var _iconCustomMode by mutableStateOf(
        prefs.getBoolean(KEY_ICON_CUSTOM_MODE, false),
    )

    /**
     * 自定义图片模式（FR-004）：true = 用户已确认「钉自定义图 + 隐匿原图标」。
     * 恢复三入口（深链 / 隐匿开关 / 点少女）均清零；显示真值仍以
     * LauncherIconGateway 组件态（全部别名 DISABLED）为准。
     */
    var iconCustomMode: Boolean
        get() = _iconCustomMode
        set(value) {
            _iconCustomMode = value
            prefs.edit().putBoolean(KEY_ICON_CUSTOM_MODE, value).apply()
        }

    // ── N-BG-009：.mpkg 全机扫描与关联打开 ──────────────────────

    /**
     * 通道 B 已授权目录树（≤8 棵；SAF 持久授权 URI —— 扫描发起时读取，
     * 非响应式：新增 / 删除目录后重扫即可生效）。
     */
    var mpkgScanTreeUris: List<String>
        get() = prefs.getStringSet(KEY_MPKG_SCAN_TREES, emptySet())?.toList() ?: emptyList()
        set(value) {
            prefs.edit().putStringSet(KEY_MPKG_SCAN_TREES, value.toSet()).apply()
        }

    /**
     * 「取消关联」开关（默认开；实际组件启停由 app 壳网关执行，
     * 本仓只存偏好）。
     */
    var mpkgOpenAssociation: Boolean
        get() = prefs.getBoolean(KEY_MPKG_OPEN_ASSOCIATION, true)
        set(value) {
            prefs.edit().putBoolean(KEY_MPKG_OPEN_ASSOCIATION, value).apply()
        }

    private companion object {
        const val KEY_GLASS_INTENSITY = "glass_intensity"
        const val KEY_GLASS_CHROMATIC = "glass_chromatic"
        const val KEY_GLASS_EDGE_GLOW = "glass_edge_glow"
        const val KEY_GLASS_EDGE_LIGHT_ENABLED = "glass_edge_light_enabled"
        const val KEY_GLASS_TINT_OPACITY = "glass_tint_opacity"
        const val KEY_GLASS_BLUR_SCALE = "glass_blur_scale"
        const val KEY_GLASS_LENS_SCALE = "glass_lens_scale"
        const val KEY_GLASS_DROPLET_MAGNIFY = "glass_droplet_magnify"
        const val KEY_GLASS_EDGE_TINT = "glass_edge_tint"
        /** 液滴弹动效果开关（设置页「液态玻璃弹动」；缺省 false = 现状平稳吸附）。 */
        const val KEY_GLASS_LIQUID_BOUNCE = "glass_liquid_bounce"
        const val KEY_GLASS_ZERO_DISPLACEMENT = "glass_zero_displacement"
        const val KEY_GLASS_TOUCH_RIM = "glass_touch_rim"
        const val KEY_GLASS_PRESS_DEFORM = "glass_press_deform"
        const val KEY_GLASS_REBOUND_DAMPING = "glass_rebound_damping"
        const val KEY_CHECK_ON_LAUNCH = "check_updates_on_launch"
        const val KEY_LAST_CHECK = "last_check_summary"
        const val KEY_LAST_CHECK_AT = "last_check_at"

        // N-UPD-004 v3：update_fast_* 五键与加速机制全量下线（停读停写）。
        const val KEY_ONBOARDING_DONE = "onboarding_completed"

        // ── N-UI-003 R08：快捷工具自定义 ──────────────────
        const val KEY_QUICK_TOOLS = "quick_tool_ids"
        const val KEY_DOWNLOAD_MIRROR = "download_mirror"
        // N-UPD-005（FR-001）：更新模式三档（auto / patch / full，只存字符串 key）。
        const val KEY_UPDATE_MODE = "update_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_MONO_THEME = "theme_mono"
        const val KEY_CYBERPUNK_THEME = "theme_cyberpunk"

        /** ARC-015 D-1：演出海报（Stompbox Gig）档持久化键。 */
        const val KEY_THEME_STOMPBOX = "theme_stompbox"

        /** ARC-016 D-1：毛线计数（Tuft Tally）档持久化键。 */
        const val KEY_THEME_TUFT = "theme_tuft"

        /** ARC-017 D-1：花环月桂（Posy Laurel）档持久化键。 */
        const val KEY_THEME_POSY = "theme_posy"

        /** ARC-018 D-1：余烬缎带（Ember Ribbon）档持久化键。 */
        const val KEY_THEME_EMBER = "theme_ember"

        /** ARC-019 D-1：象牙潮汐（Ivory Tide）档持久化键。 */
        const val KEY_THEME_IVORY = "theme_ivory"

        /** ARC-020 D-1：潮灯（Tide Lamp）档持久化键。 */
        const val KEY_THEME_TIDELAMP = "theme_tide_lamp"

        /** ARC-021 D-1：糖果转盘（Candy Wheel）档持久化键。 */
        const val KEY_THEME_CANDYWHEEL = "theme_candy_wheel"

        /** ARC-021 D-4：糖果机身五选一子档持久化键（cyan/magenta/grape/lime/gunmetal）。 */
        const val KEY_CANDY_WHEEL_BODY = "theme_candy_wheel_body"

        /** ARC-014 M3 D-13：强调色子档持久化键（eye_red / neon_cyan / flux_yellow）。 */
        const val KEY_CYBERPUNK_ACCENT = "theme_cyberpunk_accent"

        const val KEY_SECURE_SCREEN = "secure_screen"
        const val KEY_NAV_INDICATOR_STYLE = "nav_indicator_style"
        const val KEY_LAUNCHER_ICON = "launcher_icon"
        const val KEY_ICON_CUSTOM_MODE = "icon_custom_mode"

        // ── N-BG-009：扫描目录树 + 外部关联打开 ──────────
        const val KEY_MPKG_SCAN_TREES = "mpkg_scan_tree_uris"
        const val KEY_MPKG_OPEN_ASSOCIATION = "mpkg_open_association"

        // ── DC-013 · abyss-appearance-prefs-v1（ARC-013 §5.2 全表）──────
        const val KEY_BG_ENABLED = "appearance_bg_enabled"
        const val KEY_BG_URI = "appearance_bg_uri"
        const val KEY_BG_SCALE = "appearance_bg_scale"
        const val KEY_BG_GRAYSCALE = "appearance_bg_grayscale"
        const val KEY_BG_BLUR_ENABLED = "appearance_bg_blur_enabled"
        const val KEY_BG_BLUR_RADIUS = "appearance_bg_blur_radius"
        const val KEY_BG_BLUR_TARGET = "appearance_bg_blur_target"
        const val KEY_BG_SCRIM = "appearance_bg_scrim"
        // N-WP-006 · 存量蒙层一次性迁移幂等 flag（只跑一次）
        const val KEY_BG_SCRIM_V3_MIGRATED = "appearance_bg_scrim_v3_migrated"
        const val KEY_BG_QUALITY = "appearance_bg_quality"
        const val KEY_BG_FIT = "appearance_bg_fit"
        const val KEY_BG_OFFSET_X = "appearance_bg_offset_x"
        const val KEY_BG_OFFSET_Y = "appearance_bg_offset_y"

        // ── DC-019 · abyss-appearance-prefs-v2（第七轮方案 §6，P1）──
        // 四层效果分层新键（高斯 / 磨砂 / 蒙层 / 玻璃采样）+ 应用内壁纸
        // 浅色蒙层；旧键（blur_enabled / blur_radius 等）保留一版不删。
        const val KEY_BG_GAUSSIAN_ENABLED = "appearance_bg_gaussian_enabled"
        const val KEY_BG_GAUSSIAN_PROFILE = "appearance_bg_gaussian_profile"
        const val KEY_BG_FROST_ENABLED = "appearance_bg_frost_enabled"
        const val KEY_BG_FROST_INTENSITY = "appearance_bg_frost_intensity"
        const val KEY_BG_SCRIM_ENABLED = "appearance_bg_scrim_enabled"
        const val KEY_WALLPAPER_GLASS_SNAPSHOT_SCALE = "wallpaper_glass_snapshot_scale"
        const val KEY_WALLPAPER_IN_APP_SCRIM_LIGHT = "wallpaper_in_app_scrim_light"

        // N-BG-010（FR-010 · P4）：壁纸源总控卡选择（AUTO = 推导模式默认）。
        const val KEY_WALLPAPER_SOURCE_CHOICE = "wallpaper_source_choice"

        // N-WP-008 M0（§6.4）：系统壁纸桥总开关（默认 false）。
        const val KEY_WALLPAPER_BRIDGE_ENABLED = "bridge_enabled"
    }
}

private sealed interface CheckUi {
    data object Idle : CheckUi
    data object Checking : CheckUi
    data object UpToDate : CheckUi
    data class Available(
        val manifest: VersionManifest,
        val patchApplicable: Boolean,
        /** BUG-P1（补丁更新排查报告 §三）：可用补丁不再在映射时丢弃。 */
        val patch: PatchInfo? = null,
        /** P0 硬卡死修复（N-UPD-004 0.4）：补丁链全路径 —— 调用方沿链一次
         * 合成到终态后安装（首跳中间产物会被期望门禁拒且旧链无回退）。 */
        val patchChain: List<PatchInfo> = emptyList(),
        /**
         * N-UPD-005：模式裁决后的执行计划（文案 / 按钮形态 / 下载分支的
         * 单一事实源）；null = 尚未裁决（防御性兜底，展示按 AUTO 口径）。
         */
        val plan: UpdatePlan? = null,
    ) : CheckUi
    data class Failed(val message: String) : CheckUi
}

/** 自更新整包下载安装阶段。 */
private enum class SelfUpdatePhase { IDLE, DOWNLOADING, INSTALLING, DONE, FAILED }

/**
 * 设置分区注册表（FEAT-035，设计语言参考 Ultra-Guru/Android-Guru-Agent
 * 设置中心 —— 用户自有项目授权借鉴；实现贴合深渊工具手动 DI 轻壳）。
 *
 * sectionId 是返回栈序列化 token 的一部分（`settings:<sectionId>`），
 * 未知 id 在 AbyssRoot restore 处 fail-closed 丢弃。
 */
object SettingsSections {
    const val PERMISSION = "permission"
    const val APPEARANCE = "appearance"
    const val UPDATE = "update"
    const val SESSION = "session"
    const val DIAGNOSTICS = "diagnostics"
    const val ABOUT = "about"

    data class Entry(
        val id: String,
        val iconKey: String,
        val title: String,
    )

    // UI-001：Entry.summary 装饰字段删除 —— 分区入口卡只留图标 + 标题。
    val ALL: List<Entry> = listOf(
        Entry(PERMISSION, "security", "权限"),
        Entry(APPEARANCE, "wallpaper", "界面"),
        Entry(UPDATE, "update", "更新"),
        Entry(SESSION, "history", "会话"),
        // U3 收口（M3E 改版 §5 诊断中心行）：DiagnosticsLog 首个真实渲染页
        Entry(DIAGNOSTICS, "bug_report", "诊断"),
        Entry(ABOUT, "info", "关于"),
    )

    fun byId(id: String): Entry? = ALL.firstOrNull { it.id == id }
}

@Composable
fun SettingsScreen(
    settings: SettingsRepository,
    onOpenSection: (String) -> Unit,
    launcherIcons: LauncherIconGateway,
    bottomClearance: Dp,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp)) {
                Spacer(Modifier.size(10.dp))
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(10.dp))
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = bottomClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 分区入口卡（FEAT-035）：错峰 Box 只包卡片（标题在页头，
                // 不与卡片同框 —— v0.9.x「文字重叠」病灶防线）。
                items(
                    count = SettingsSections.ALL.size,
                    key = { index -> "section-${SettingsSections.ALL[index].id}" },
                ) { index ->
                    val entry = SettingsSections.ALL[index]
                    Box(Modifier.fillMaxWidth().entranceStagger(index)) {
                        ListRowCard(
                            icon = AbyssIcons.icon(entry.iconKey),
                            title = entry.title,
                            onClick = { onOpenSection(entry.id) },
                        )
                    }
                }
            }
        }

        // 沉在悬浮玻璃底栏上方（bottomClearance 与列表底部预留同一基准），
        // 瞬时确认不遮挡列表关键内容。
        HudSnackbarHost(
            hostState = remember { SnackbarHostState() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = bottomClearance),
        )
    }
}

/** 设置分区子页公共页头（与 NavHub DetailHeader 同构；settings 模块独立持有）。 */
@Composable
internal fun SettingsDetailHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // §16 返回键右舷：HUD 开启态返回键镜像至行尾右舷（关闭态左舷逐字保留）。
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回")
            }
        }
    }
}

/**
 * 设置分区子页（FEAT-035 FR-003）：能力零删减重组 —— 全部既有设置项
 * 语义与行为逐字不变（FR-005 零回归底线）；未知 sectionId 诚实报错
 * （fail-closed，不猜）。
 */
@Composable
fun SettingsSectionScreen(
    sectionId: String,
    settings: SettingsRepository,
    updateManager: UpdateManager,
    versionName: String,
    launcherIcons: LauncherIconGateway,
    onClearPluginCache: () -> Unit,
    /**
     * N-UPD-005（FR-006）：共享镜像路由器（宿主 ServiceRegistry 单例注入）——
     * 更新分区镜像可选卡与插件中心共用 probeCache；null = 不渲染镜像卡
     * （缺省零破坏，双壳调用方均已接线）。
     */
    mirrorRouter: MirrorRouter? = null,
    onRestartOnboarding: (() -> Unit)?,
    /** N-EXP-002：统一会话日志（撤销中心数据源，app 壳注入全局单例）。 */
    sessionLog: SessionLog? = null,
    /** N-EXP-002：撤销回调（app 壳接 UndoCenter，返回人话结果）。 */
    onUndoEvent: (suspend (String) -> String)? = null,
    onBack: () -> Unit,
    // N-BG-001 §3.2：动态背景仓储注入（系统壁纸桥一键启动的源联动；
    // N-WP-009 v2 后壁纸与背景页/壁纸源总控卡下线，仅桥卡消费）。
    backgroundRepository: BackgroundRepository? = null,
    // N-UI-006：自定义壁纸状态注入（应用内壁纸控制器；app 壳单点接线）。
    wallpaper: InAppWallpaperController? = null,
    /** N-UI-008：深渊 HUD 独立主题控制器（独立 pref，不读写既有外观键；null = 不渲染该卡） */
    hudTheme: HudThemeController? = null,
    /** N-UI-005：外观三级详情页入口（app 壳 push Screen.AppearanceDetail）。 */
    onOpenAppearanceDetail: ((String) -> Unit)? = null,
    /** N-NXS-001：归墟引擎摘要（null = 权限分区不渲染归墟卡）。 */
    nexusSummary: NexusPermissionSummary? = null,
    /** N-NXS-001：前往归墟控制台（app 壳 push 独立路由 Screen.Nexus，M4 起）。 */
    onOpenNexus: (() -> Unit)? = null,
    /** N-PRW-001：提权工作台派生态（null = 权限分区不渲染工作台卡）。 */
    workbench: WorkbenchState? = null,
    /** N-PRW-001：工作台行渲染所需的权限快照（与 workbench 同源同刻，app 壳注入）。 */
    workbenchSnapshot: PrivilegeSnapshot? = null,
    /** N-PRW-001：工作台「去授权」统一落点（app 壳 CapabilityGuideIntents 单点派发）。 */
    onOpenWorkbenchCapability: ((Capability) -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        SettingsDetailHeader(
            title = SettingsSections.byId(sectionId)?.title ?: "设置",
            onBack = onBack,
        )
        when (sectionId) {
            SettingsSections.PERMISSION -> PermissionSectionPage(
                settings = settings,
                onRestartOnboarding = onRestartOnboarding,
                nexus = nexusSummary,
                onOpenNexus = onOpenNexus,
                workbench = workbench,
                workbenchSnapshot = workbenchSnapshot,
                onOpenWorkbenchCapability = onOpenWorkbenchCapability,
            )
            SettingsSections.APPEARANCE -> AppearanceSectionPage(
                settings = settings,
                launcherIcons = launcherIcons,
                onOpenAppearanceDetail = onOpenAppearanceDetail,
                backgroundRepository = backgroundRepository,
                wallpaper = wallpaper,
                hudTheme = hudTheme,
            )
            SettingsSections.UPDATE -> UpdateSectionPage(
                settings = settings,
                updateManager = updateManager,
                versionName = versionName,
                onClearPluginCache = onClearPluginCache,
                mirrorRouter = mirrorRouter,
            )
            SettingsSections.ABOUT -> AboutSectionPage(
                versionName = versionName,
            )
            SettingsSections.SESSION -> if (sessionLog != null && onUndoEvent != null) {
                SessionSectionPage(
                    sessionLog = sessionLog,
                    onUndoEvent = onUndoEvent,
                )
            } else {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        text = "会话日志未初始化",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            // U3 收口（M3E 改版 §5 诊断中心行）：诊断时间线（ListItem 三行 +
            // 级别徽章 + 筛选 + FloatingToolbar 导出）
            SettingsSections.DIAGNOSTICS -> DiagnosticsSectionPage()
            else -> Column(Modifier.padding(20.dp)) {
                Text(
                    text = "未知设置分区：$sectionId",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * 归墟引擎设置区摘要（N-NXS-001 §2.1：归墟挂在设置 → 权限下）。
 *
 * 只携带相位 / Binder / uid 三个事实；控制台详情在 feature:shizukukit 二级页。
 */
data class NexusPermissionSummary(
    val phase: String,
    val binderAlive: Boolean,
    val uid: Int?,
)

@Composable
private fun PermissionSectionPage(
    settings: SettingsRepository,
    onRestartOnboarding: (() -> Unit)?,
    nexus: NexusPermissionSummary? = null,
    onOpenNexus: (() -> Unit)? = null,
    workbench: WorkbenchState? = null,
    workbenchSnapshot: PrivilegeSnapshot? = null,
    onOpenWorkbenchCapability: ((Capability) -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "权限与引导")
        // N-NXS-001：归墟引擎卡（第 7 Provider 状态一览，前往控制台入口）
        if (nexus != null) {
            Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                NexusSectionCard(nexus, onOpenNexus)
            }
        }
        // N-PRW-001：提权工作台（归墟卡之后 · 五档阶梯 / 下一档缺失 /
        // 已解锁工具计数 / Shizuku 四态 / 系统事实折叠区）
        if (workbench != null && workbenchSnapshot != null && onOpenWorkbenchCapability != null) {
            Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                PrivilegeWorkbenchCard(
                    state = workbench,
                    snapshot = workbenchSnapshot,
                    onOpenCapability = onOpenWorkbenchCapability,
                )
            }
        }
        // N-PRV-001：防截屏开关（零授权；隐私守卫页同款状态源）
        Box(Modifier.fillMaxWidth().entranceStagger(2)) {
            SecureScreenCard(settings)
        }
        if (onRestartOnboarding != null) {
            Box(Modifier.fillMaxWidth().entranceStagger(3)) {
                OnboardingSectionCard(onRestart = onRestartOnboarding)
            }
        }
    }
}

/** 归墟引擎卡：相位徽章 + uid + 前往控制台（独立路由页，主入口在仪表盘首屏卡）。 */
@Composable
private fun NexusSectionCard(
    nexus: NexusPermissionSummary,
    onOpenNexus: (() -> Unit)?,
) {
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
                    text = "归墟引擎",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "uid ${nexus.uid ?: "未知"} · 唯一取权入口",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LabeledStatusChip(
                text = nexus.phase,
                tone = if (nexus.binderAlive) ChipTone.OK else ChipTone.WARN,
            )
        }
        if (onOpenNexus != null) {
            Spacer(Modifier.size(8.dp))
            OutlinedButton(modifier = Modifier.hudRightHand(), onClick = onOpenNexus) {
                Text(
                    text = "前往控制台",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun SecureScreenCard(settings: SettingsRepository) {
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
                    text = "防截屏（FLAG_SECURE）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "系统截图 / 录屏 / 最近任务缩略图无法捕获本 App 内容",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.secureScreen,
                onCheckedChange = { settings.secureScreen = it },
            )
        }
    }
}

@Composable
private fun AppearanceSectionPage(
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
            // 功能页分级改版：外观页不再平铺九张主题开关卡（十档全在一屏）
            // —— 主题选择收进三级页「主题画廊」（pageId = themes，分组
            // 分级 + 预览即所得），本页只保留当前主题摘要卡与画廊入口；
            // 各主题卡实现（MonoThemeCard 等）原样迁入画廊页，互斥裁决
            // 仍在仓储写入侧（ThemeFlags 后开者胜）。
            if (onOpenAppearanceDetail != null) {
                Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                    CurrentThemeCard(
                        settings = settings,
                        onOpenGallery = { onOpenAppearanceDetail(AppearanceDetailPages.THEMES) },
                    )
                }
            } else {
                // 未接线画廊路由的宿主（预览 / 旧测试）退化平铺兜底。
                if (THEME_MONO_V1) {
                    Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                        MonoThemeCard(settings)
                    }
                }
                if (THEME_CYBERPUNK_V1) {
                    Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                        CyberpunkThemeCard(settings, hudTheme)
                    }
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
            // 主题画廊入口由上方当前主题卡承载（ALL 仍登记 themes 供
            // 返回栈 token 恢复校验），入口列表跳过避免双入口。
            AppearanceDetailPages.ALL
                .filter { it.id != AppearanceDetailPages.THEMES }
                .forEachIndexed { index, entry ->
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
    /** 主题画廊：十档主题分组分级选择（玻璃经典 / 战术 HUD / 皮肤包）。 */
    const val THEMES = "themes"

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
        Entry(THEMES, "tune", "主题画廊"),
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
 * 功能页分级改版 · 当前主题摘要卡：外观页顶部的主题入口（替代九张平铺
 * 开关卡）—— 显示当前生效主题名 + 「更换主题」直达画廊；画廊内按
 * 「玻璃经典 / 战术 HUD / 皮肤包」三级分组选择。
 */
@Composable
private fun CurrentThemeCard(
    settings: SettingsRepository,
    onOpenGallery: () -> Unit,
) {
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
                    text = "主题",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "当前：${currentThemeLabel(settings)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onOpenGallery) { Text("更换主题") }
        }
    }
}

/** 当前生效主题名（互斥裁决后的读侧真值；十档全关 = 默认玻璃）。 */
private fun currentThemeLabel(settings: SettingsRepository): String = when {
    settings.monoTheme -> "单色界面"
    settings.cyberpunkTheme -> "赛博朋克2077"
    settings.stompboxTheme -> "演出海报"
    settings.tuftTheme -> "毛线计数"
    settings.posyTheme -> "花环月桂"
    settings.emberTheme -> "余烬缎带"
    settings.ivoryTheme -> "象牙潮汐"
    settings.tideLampTheme -> "潮灯"
    settings.candyWheelTheme -> "糖果转盘"
    else -> "默认玻璃（深渊）"
}

/**
 * 功能页分级改版 · 三级页「主题画廊」：十档主题按三级分组（玻璃经典 /
 * 战术 HUD / 皮肤包），卡片实现原样复用各主题卡（预览即所得 + 互斥语义
 * 由仓储写入侧裁决），新增「默认玻璃」卡补齐读侧闭环（十档全关即默认）。
 */
@Composable
private fun ThemeGalleryPage(
    settings: SettingsRepository,
    hudTheme: HudThemeController?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── 玻璃与经典 ─────────────────────────────────────────────
        SectionHeader(title = "玻璃与经典")
        Box(Modifier.fillMaxWidth().entranceStagger(0)) {
            DefaultGlassThemeCard(settings)
        }
        if (THEME_MONO_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                MonoThemeCard(settings)
            }
        }

        // ── 战术 HUD ───────────────────────────────────────────────
        SectionHeader(title = "战术 HUD")
        if (THEME_CYBERPUNK_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(2)) {
                CyberpunkThemeCard(settings, hudTheme)
            }
        }

        // ── 皮肤包 ─────────────────────────────────────────────────
        SectionHeader(title = "皮肤包")
        if (THEME_STOMPBOX_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(3)) {
                StompboxThemeCard(settings)
            }
        }
        if (THEME_TUFT_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(4)) {
                TuftTallyThemeCard(settings)
            }
        }
        if (THEME_POSY_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(5)) {
                PosyLaurelThemeCard(settings)
            }
        }
        if (THEME_EMBER_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(6)) {
                EmberRibbonThemeCard(settings)
            }
        }
        if (THEME_IVORY_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(7)) {
                IvoryTideThemeCard(settings)
            }
        }
        if (THEME_TIDELAMP_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(8)) {
                TideLampThemeCard(settings)
            }
        }
        if (THEME_CANDYWHEEL_V1) {
            Box(Modifier.fillMaxWidth().entranceStagger(9)) {
                CandyWheelThemeCard(settings)
            }
        }
    }
}

/**
 * 默认玻璃卡（功能页分级改版新增）：十档全关 = 默认玻璃（深渊 M3E）；
 * 点击「回默认」即关闭全部风格档（写入侧单点，无需回滚二进制）。
 * 动态取色（Material You）是默认档专属变体，仅默认档选中时可调。
 */
@Composable
private fun DefaultGlassThemeCard(settings: SettingsRepository) {
    val isDefault = !settings.monoTheme && !settings.cyberpunkTheme &&
        !settings.stompboxTheme && !settings.tuftTheme && !settings.posyTheme &&
        !settings.emberTheme && !settings.ivoryTheme && !settings.tideLampTheme &&
        !settings.candyWheelTheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "默认玻璃（深渊）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = if (isDefault) "● 使用中" else "○ 未使用",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isDefault) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Text(
                    text = "近黑深渊底 · 冷青主色 · 液态玻璃",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!isDefault) {
                OutlinedButton(onClick = {
                    settings.monoTheme = false
                    settings.cyberpunkTheme = false
                    settings.stompboxTheme = false
                    settings.tuftTheme = false
                    settings.posyTheme = false
                    settings.emberTheme = false
                    settings.ivoryTheme = false
                    settings.tideLampTheme = false
                    settings.candyWheelTheme = false
                }) { Text("回默认") }
            }
        }
        if (isDefault) {
            Spacer(Modifier.size(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "动态取色（Material You）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "壁纸种子色主题（Android 12+）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.dynamicColor,
                    onCheckedChange = { settings.dynamicColor = it },
                )
            }
        }
    }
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
    // 主题画廊页注入（功能页分级改版）：赛博档卡需要 HUD 控制器
    //（动效档 / 随机换装）；null = 未接线，画廊页如实标注。
    hudTheme: HudThemeController? = null,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsDetailHeader(
            title = AppearanceDetailPages.byId(pageId)?.title ?: "外观",
            onBack = onBack,
        )
        when (pageId) {
            AppearanceDetailPages.THEMES -> ThemeGalleryPage(settings, hudTheme)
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

/**
 * ARC-012 §12.4 · theme_mono_v1 灰度 flag：控制设置页「单色界面」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即回
 * 到现有 M3E 玻璃主题，无需回滚二进制）。稳定后再讨论是否默认开启。
 */
private const val THEME_MONO_V1 = true

/**
 * ARC-014 §9 · theme_cyberpunk_v1 灰度 flag：控制设置页「霓虹夜城」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即
 * 回到现有主题，无需回滚二进制）。与 THEME_MONO_V1 相互独立：两卡同屏
 * 可见，档位互斥由仓储写入侧裁决（后开者胜）。
 */
private const val THEME_CYBERPUNK_V1 = true

/**
 * N-WP-009 v2（2026-12-11）· wallpaper_bridge_v1 灰度 flag：控制设置页
 * 「系统壁纸桥」一键启动卡可见性（编译期开关；出现回归置 false 即整卡
 * 下线，回滚零成本）。appearance_bg_v1 / dynamic_bg_v1 / wallpaper_v2_v1
 * 三 flag 随「壁纸与背景」页与壁纸源总控卡下线同批删除。
 */
private const val WALLPAPER_BRIDGE_V1 = true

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
private fun WallpaperBridgeCard(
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
private fun MonoThemeCard(settings: SettingsRepository) {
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
private fun CyberpunkThemeCard(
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
private const val THEME_STOMPBOX_V1 = true

/**
 * ARC-016 §9 · theme_tuft_v1 灰度 flag：控制设置页「毛线计数」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即整卡
 * 下线，回滚零成本）。与 THEME_MONO_V1 / THEME_CYBERPUNK_V1 /
 * THEME_STOMPBOX_V1 相互独立：四卡同屏可见，档位互斥由仓储写入侧裁决
 *（后开者胜）。
 */
private const val THEME_TUFT_V1 = true

/**
 * ARC-017 §9 · theme_posy_v1 灰度 flag：控制设置页「花环月桂」入口
 * 可见性（编译期开关，出现对比度 / 门禁 / 真机回归问题时置 false 即
 * 整卡下线，回滚零成本）。与 THEME_MONO_V1 / THEME_CYBERPUNK_V1 /
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 相互独立：五卡同屏可见，档位互斥
 * 由仓储写入侧裁决（后开者胜）。
 */
private const val THEME_POSY_V1 = true

/**
 * ARC-018 §9：余烬缎带（Ember Ribbon）主题卡灰度位 —— 与
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 / THEME_POSY_V1 相互独立：六卡
 * 同屏可见，档位互斥经 ThemeFlags 六档单点裁决。
 */
private const val THEME_EMBER_V1 = true

/**
 * ARC-019 §9：象牙潮汐（Ivory Tide）主题卡灰度位 —— 与
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 / THEME_POSY_V1 / THEME_EMBER_V1
 * 相互独立：七卡同屏可见，档位互斥经 ThemeFlags 七档单点裁决（出现
 * 对比度 / 门禁 / 真机回归问题时置 false 即整卡下线，回滚零成本）。
 */
private const val THEME_IVORY_V1 = true

/**
 * ARC-020 §9：潮灯（Tide Lamp）主题卡灰度位 —— 与 THEME_STOMPBOX_V1 /
 * THEME_TUFT_V1 / THEME_POSY_V1 / THEME_EMBER_V1 / THEME_IVORY_V1 相互
 * 独立：八卡同屏可见，档位互斥经 ThemeFlags 八档单点裁决（出现对比度 /
 * 门禁 / 真机回归问题时置 false 即整卡下线，回滚零成本）。
 */
private const val THEME_TIDELAMP_V1 = true

/**
 * ARC-021 §9：糖果转盘（Candy Wheel）主题卡灰度位 —— 与
 * THEME_STOMPBOX_V1 / THEME_TUFT_V1 / THEME_POSY_V1 / THEME_EMBER_V1 /
 * THEME_IVORY_V1 / THEME_TIDELAMP_V1 相互独立：九卡同屏可见，档位互斥
 * 经 ThemeFlags 九档单点裁决（出现对比度 / 门禁 / 真机回归问题时置
 * false 即整卡下线，回滚零成本）。
 */
private const val THEME_CANDYWHEEL_V1 = true

/**
 * 演出海报（Stompbox Gig）主题卡（ARC-015）：奶油画布 + 墨描边 + 硬投影
 * + 方角字阶的海报墙档 —— 卡内嵌 [StompboxPosterPreview] 海报标本（预览
 * 即所得：令牌同源自 designsystem 调色板层）；与单色 / 赛博互斥（后开
 * 者胜，写入侧经 ThemeFlags 三档单点裁决）；关闭即回到现有主题。
 */
@Composable
private fun StompboxThemeCard(settings: SettingsRepository) {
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
private fun TuftTallyThemeCard(settings: SettingsRepository) {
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
private fun PosyLaurelThemeCard(settings: SettingsRepository) {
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
private fun EmberRibbonThemeCard(settings: SettingsRepository) {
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
private fun IvoryTideThemeCard(settings: SettingsRepository) {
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
private fun TideLampThemeCard(settings: SettingsRepository) {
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
private fun CandyWheelThemeCard(settings: SettingsRepository) {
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

@Composable
private fun UpdateSectionPage(
    settings: SettingsRepository,
    updateManager: UpdateManager,
    versionName: String,
    onClearPluginCache: () -> Unit,
    // N-UPD-005（FR-006）：镜像可选进更新分区 —— 宿主注入共享路由器
    // （probeCache 互通）；缺省 null 时镜像卡不渲染（旧调用零破坏）。
    mirrorRouter: MirrorRouter? = null,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var checkUi by remember { mutableStateOf<CheckUi>(CheckUi.Idle) }

    // N-UPD-005：最近一次 Available 结果（模式切换时就地重裁决，零网络重查）。
    var lastAvailable by remember { mutableStateOf<UpdateCheckResult.Available?>(null) }

    // ── 更新日志查看 ─────────────────────────────────────────────────
    var showChangelog by remember { mutableStateOf(false) }
    var changelogState by remember { mutableStateOf<UiState<ChangelogManifest>>(UiState.Loading) }
    val openChangelog: () -> Unit = {
        showChangelog = true
        scope.launch {
            changelogState = updateManager.fetchChangelog().toUiState()
        }
    }

    // ── 自更新整包流水线 ─────────────────────────────────────────────
    var selfPhase by remember { mutableStateOf(SelfUpdatePhase.IDLE) }
    var selfProgress by remember { mutableFloatStateOf(-1f) }
    var selfFailure by remember { mutableStateOf<String?>(null) }
    // N-UPD-004（P4）：分阶段进度文本（清单 → 下载 → 校验 → 增量合成 → 安装）
    var selfStage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    // ── N-UPD-005（§5.8 可观测）：更新会话 tracer（诊断中心 UPDATE_CHECK
    //    时间线可查 updateMode / updatePlan / deliveryPatch / mirrorId /
    //    fallbackReason ——「说好的补丁究竟走了哪条路」就地可证）。
    val tracer = remember { UpdateTracer(source = "self-update") }
    // N-UPD-006（Phase 0 基线采集）：核心层整包校验 / 补丁合成耗时事件汇入本会话
    // tracer —— verify_ms 与合成耗时是「差分是否比整包更快」的决策口径。
    DisposableEffect(updateManager) {
        updateManager.eventListener = tracer::emit
        onDispose { updateManager.eventListener = null }
    }

    /** 本机安装包基线可得（ARC-008：Android 依赖隔离在调用点，core 纯 JVM）。 */
    fun baseApkAvailable(): Boolean = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)
            .applicationInfo?.sourceDir?.let(::File)?.isFile == true
    }.getOrDefault(false)

    /** 当前镜像偏好 id（诊断 extra 用；auto 或锁定镜像 id）。 */
    fun currentMirrorId(): String {
        val pref = settings.downloadMirror
        return if (pref == MIRROR_AUTO) MIRROR_AUTO else MirrorCatalog.byId(pref)?.id ?: MIRROR_AUTO
    }

    val downloadAndInstall: () -> Unit = {
        val state = checkUi as? CheckUi.Available
        val download = state?.manifest?.download
        // N-UPD-005：plan 即执行计划（chainUsable 判据已上移 UpdateModeResolver，
        // UI 不再内联三条件 —— 杜绝 UI 与 core 两处漂移）。
        val plan = state?.plan
        val busy = selfPhase == SelfUpdatePhase.DOWNLOADING ||
            selfPhase == SelfUpdatePhase.INSTALLING
        if (state != null && plan != null && !busy && !plan.isUnavailable) {
            selfPhase = SelfUpdatePhase.DOWNLOADING
            selfFailure = null
            selfStage = "清单已验签，准备下载" // keep-text: N-UPD-004 阶段进度（清单阶段）
            scope.launch {
                // v0.7.8 管线：下载（.part 断点续传 + 原子落盘）→ SHA-256
                // 内聚校验（失败即弃缓存，不留 30 MB 坏文件占坑）→ 缓存命中
                // 秒回（安装失败重试不重付流量）；期望门禁在网关侧 ——
                // APK versionCode 必须与通道清单一致 + 拒绝降级包。
                val expectation = InstallExpectation(
                    expectedVersionCode = state.manifest.versionCode.toLong(),
                )
                // P0 硬卡死修复（N-UPD-004 0.4）：期望违约回退闩 —— 只允许
                // 自动改走整包一次；若整包也违约（通道级资产错位），如实
                // 失败展示，绝不无限「回退→安装→回退」循环。
                // Kotlin 局部函数不允许前向引用：installVerified 回退调用
                // 后声明的 downloadWholePackage 经由此变量间接分发。
                var expectationFallbackUsed = false
                var fallbackToWholePackage: suspend () -> Unit = {}
                suspend fun installVerified(file: File) {
                    selfPhase = SelfUpdatePhase.INSTALLING
                    val installStartedAt = System.currentTimeMillis()
                    tracer.installStarted()
                    val result = withContext(Dispatchers.IO) {
                        updateManager.installApk(file, expectation)
                    }
                    result
                        .onSuccess {
                            tracer.installCompleted(System.currentTimeMillis() - installStartedAt)
                            selfPhase = SelfUpdatePhase.DONE
                        }
                        .onFailure {
                            // P0 硬卡死修复（N-UPD-004 0.4）：装前期望违约（清单
                            // 声明与 APK 版本不一致）不再死胡同 —— 同一清单的
                            // 整包资产与声明恒一致，自动回退整包下载即自救
                            //（v0.11.89 → v0.11.91 跨版本链首跳被拒且无回退
                            // 的事故复盘；其余安装失败仍如实展示人话原因）。
                            // N-UPD-005：期望违约自动回退整包只属 AUTO（plan.
                            // allowSilentFallback）—— PATCH 模式同归 FAILED +
                            // 显式「改用完整包」，杜绝「用户选补丁被静默改整包」
                            // （R7）。
                            if (it is InstallExpectationViolation && !expectationFallbackUsed &&
                                plan.allowSilentFallback
                            ) {
                                expectationFallbackUsed = true
                                tracer.planFallback("装前期望违约", plan.mode.storageKey)
                                selfPhase = SelfUpdatePhase.DOWNLOADING
                                selfStage = "版本校验未过，改走整包下载" // keep-text: N-UPD-004 阶段进度（期望违约回退）
                                fallbackToWholePackage()
                            } else {
                                tracer.failed(UpdateFailureClassifier.classify(it), currentMirrorId())
                                selfPhase = SelfUpdatePhase.FAILED
                                // BUG-P0(补丁更新排查报告 §三):原始 message(含
                                // status=-2147483648 之类)直出 —— 改经分类器映射
                                // 为人话 + 可行动提示(UpdateFailureClassifier 的
                                // INSTALL_* 映射此前全仓无调用点)
                                selfFailure = UpdateFailureClassifier
                                    .classify(it).formatUserMessage()
                            }
                        }
                }
                suspend fun downloadWholePackage() {
                    val dl = download ?: run {
                        // 通道只有补丁资产而无整包时的诚实兜底文案
                        tracer.failed(
                            UpdateFailureClassifier.classify(
                                IllegalStateException("通道未发布整包资产，且增量合成不可用"),
                            ),
                            currentMirrorId(),
                        )
                        selfPhase = SelfUpdatePhase.FAILED
                        selfFailure = "通道未发布整包资产，且增量合成不可用 —— 请稍后重试" // keep-text: 错误：fail-closed 兼底反馈（无整包资产时的人话提示）
                        return
                    }
                    selfStage = "下载整包（镜像择优 / 断点续传）" // keep-text: N-UPD-004 阶段进度（下载）
                    val dlStartedAt = System.currentTimeMillis()
                    tracer.downloadStarted(currentMirrorId(), dl.sizeBytes)
                    updateManager.downloadVerifiedApk(dl) { read, total ->
                        selfProgress = if (total > 0) read.toFloat() / total else -1f
                    }.onSuccess { file ->
                        tracer.downloadCompleted(
                            currentMirrorId(), file.length(),
                            System.currentTimeMillis() - dlStartedAt, 0,
                        )
                        selfStage = "校验完成，提交安装" // keep-text: N-UPD-004 阶段进度（校验→安装）
                        installVerified(file)
                    }
                        .onFailure {
                            tracer.failed(UpdateFailureClassifier.classify(it), currentMirrorId())
                            selfPhase = SelfUpdatePhase.FAILED
                            selfFailure = UpdateFailureClassifier
                                .classify(it).formatUserMessage()
                        }
                }
                // 间接分发接线（installVerified → downloadWholePackage 的后向
                // 引用经 fallbackToWholePackage 变量；赋值先于任何调用发生）。
                fallbackToWholePackage = { downloadWholePackage() }
                // N-UPD-005（§4.2 矩阵）：分支单一事实源 = UpdatePlan ——
                // AUTO 保持既有自动回退语义（allowSilentFallback=true）；
                // PATCH 失败不静默改走整包（R7「可选」语义），人话原因 +
                // FAILED 分支显式「改用完整包」动作；FULL 不碰补丁资产。
                when {
                    plan.isPatchChain -> {
                        val baseApk = context.packageManager
                            .getPackageInfo(context.packageName, 0)
                            .applicationInfo?.sourceDir?.let(::File)
                        if (baseApk == null) {
                            if (plan.allowSilentFallback) {
                                tracer.planFallback("无法定位本机安装包基线", plan.mode.storageKey)
                                downloadWholePackage()
                            } else {
                                tracer.failed(
                                    UpdateFailureClassifier.classify(
                                        IllegalStateException("无法定位本机安装包基线"),
                                    ),
                                    currentMirrorId(),
                                )
                                selfPhase = SelfUpdatePhase.FAILED
                                selfFailure = "无法定位本机安装包基线，无法合成增量补丁" // keep-text: 错误：PATCH 模式无基线时的人话提示
                            }
                        } else {
                            selfStage = if (plan.chain.size > 1) {
                                "下载增量补丁链并逐跳合成（${plan.chain.size} 跳）" // keep-text: N-UPD-004 阶段进度（多跳链合成）
                            } else {
                                "下载增量补丁并合成（vcdiff）" // keep-text: N-UPD-004 阶段进度（增量合成）
                            }
                            val chainStartedAt = System.currentTimeMillis()
                            tracer.downloadStarted(currentMirrorId(), plan.sizeBytes)
                            updateManager.downloadAndSynthesizeChain(
                                chain = plan.chain,
                                // 终态双重锚点：通道整包摘要（version.json.download
                                // .sha256）；链尾 targetSha256 已在跳内校验，此处再对齐
                                // 整包声明，防清单漂移（都缺时链内已拒绝合成）。
                                finalSha256 = download?.sha256 ?: plan.chain.last().targetSha256 ?: "",
                                finalSizeBytes = download?.sizeBytes ?: 0L,
                                baseApk = baseApk,
                            ) { read, total ->
                                selfProgress = if (total > 0) read.toFloat() / total else -1f
                            }.onSuccess { synthesized ->
                                tracer.downloadCompleted(
                                    currentMirrorId(), synthesized.length(),
                                    System.currentTimeMillis() - chainStartedAt, 0,
                                )
                                selfFailure = null
                                selfStage = "合成完成，提交安装" // keep-text: N-UPD-004 阶段进度（合成→安装）
                                installVerified(synthesized)
                            }.onFailure {
                                if (plan.allowSilentFallback) {
                                    tracer.planFallback("增量合成失败", plan.mode.storageKey)
                                    selfPhase = SelfUpdatePhase.DOWNLOADING
                                    selfStage = "合成失败，回退整包下载" // keep-text: N-UPD-004 阶段进度（回退）
                                    downloadWholePackage()
                                } else {
                                    // PATCH：不静默改走整包（用户知情后自行切换）。
                                    tracer.failed(UpdateFailureClassifier.classify(it), currentMirrorId())
                                    selfPhase = SelfUpdatePhase.FAILED
                                    selfFailure = UpdateFailureClassifier
                                        .classify(it).formatUserMessage()
                                }
                            }
                        }
                    }

                    plan.isFullApk -> downloadWholePackage()
                    // UNAVAILABLE：主按钮已禁用（防御性不触发任何下载）。
                    else -> Unit
                }
            }
        }
    }

    // N-UPD-005（FR-001/002）：模式切换就地重裁决 —— UpdateModeResolver 是
    // 纯函数，直接用最近一次 Available 结果重算 plan，零网络重查、零重启。
    val onModeChange: (UpdateMode) -> Unit = { mode ->
        settings.updateMode = mode
        val available = lastAvailable
        val state = checkUi as? CheckUi.Available
        if (available != null && state != null) {
            val newPlan = UpdateModeResolver.resolve(
                mode = mode,
                result = available,
                delivery = available.manifest.delivery,
                baseApkAvailable = baseApkAvailable(),
            )
            checkUi = state.copy(plan = newPlan)
            // 模式变了，失败态清零（新计划可能重新可用，例：PATCH 失败 → 切 FULL）。
            if (selfPhase == SelfUpdatePhase.FAILED) {
                selfPhase = SelfUpdatePhase.IDLE
                selfFailure = null
            }
            tracer.modeResolved(
                mode = mode.storageKey,
                plan = newPlan.kind.name,
                deliveryPatch = available.manifest.delivery?.patch,
                mirrorId = currentMirrorId(),
                planReason = newPlan.reason,
                chainUsable = newPlan.chainVerdict == ChainVerdict.USABLE,
                chainReject = newPlan.chainVerdict
                    .takeIf { it != ChainVerdict.USABLE }?.storageKey,
                chainHops = newPlan.chainHops,
            )
        }
    }

    val checkUpdate: () -> Unit = {
        if (checkUi !is CheckUi.Checking) {
            checkUi = CheckUi.Checking
            selfPhase = SelfUpdatePhase.IDLE
            selfFailure = null
            selfStage = "拉取并验签通道清单" // keep-text: N-UPD-004 阶段进度（清单）
            scope.launch {
                tracer.start()
                val checkStartedAt = System.currentTimeMillis()
                // N-UPD-005：检查 + 模式裁决一步到位（core 层单点裁决，
                // UI 不再内联 chainUsable 三判据）。
                val planned: PlannedUpdate = updateManager.plan(
                    AppInfo.version,
                    settings.updateMode,
                    baseApkAvailable = baseApkAvailable(),
                )
                val checkLatencyMs = System.currentTimeMillis() - checkStartedAt
                val mirrorId = currentMirrorId()
                lastAvailable = planned.check as? UpdateCheckResult.Available
                checkUi = when (val r = planned.check) {
                    is UpdateCheckResult.UpToDate -> {
                        tracer.indexFetched(mirrorId, checkLatencyMs)
                        tracer.signatureVerified(mirrorId)
                        CheckUi.UpToDate
                    }
                    is UpdateCheckResult.Available -> {
                        val plan = planned.plan ?: UpdateModeResolver.resolve(
                            settings.updateMode, r, baseApkAvailable = baseApkAvailable(),
                        )
                        // 检查链埋点收口：清单/裁决与验签事件落齐，日志不再
                        // 停在 CHECK_STARTED（无法区分用户没点下载与链路
                        // 静默挂了）。先 INDEX_FETCHED（含裁决）后验签。
                        tracer.modeResolved(
                            mode = settings.updateMode.storageKey,
                            plan = plan.kind.name,
                            deliveryPatch = r.manifest.delivery?.patch,
                            mirrorId = mirrorId,
                            planReason = plan.reason,
                            chainUsable = plan.chainVerdict == ChainVerdict.USABLE,
                            chainReject = plan.chainVerdict
                                .takeIf { it != ChainVerdict.USABLE }?.storageKey,
                            chainHops = plan.chainHops,
                            latencyMs = checkLatencyMs,
                        )
                        tracer.signatureVerified(mirrorId)
                        CheckUi.Available(
                            manifest = r.manifest,
                            patchApplicable = r.patchApplicable,
                            patch = r.patch,
                            patchChain = r.patchChain,
                            plan = plan,
                        )
                    }

                    is UpdateCheckResult.Failed -> {
                        tracer.failed(UpdateFailureClassifier.classify(r.error), mirrorId)
                        CheckUi.Failed(
                            r.error.message ?: r.error.javaClass.simpleName
                        )
                    }
                }
                settings.lastCheckAt = System.currentTimeMillis()
                settings.lastCheckSummary = when (val state = checkUi) {
                    CheckUi.UpToDate -> "已是最新（v${AppInfo.VERSION_NAME}）"
                    is CheckUi.Available -> "发现 v${state.manifest.versionName}"
                    is CheckUi.Failed -> "检查失败：${state.message}"
                    else -> "—"
                }
                selfStage = null
                // N-UPD-004 v3（v0.12.20）· 实验下线裁决：检查到新版本后的
                // WiFi 闲时预热（prefetchBest）随实验链移除 —— 回退 v0.11.49
                // 基线行为（用户点击「下载并安装」才发生下载，零后台流量）。
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(title = "补丁更新")
            Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                UpdateSectionCard(
                    checkUi = checkUi,
                    settings = settings,
                    selfPhase = selfPhase,
                    selfProgress = selfProgress,
                    selfFailure = selfFailure,
                    selfStage = selfStage,
                    onCheck = checkUpdate,
                    onDownloadAndInstall = downloadAndInstall,
                    onOpenChangelog = openChangelog,
                    // N-UPD-005：模式三档 + plan 驱动文案 / 按钮 / 失败分支。
                    onModeChange = onModeChange,
                    onSwitchToFull = {
                        // PATCH 失败后的显式自救动作：切 FULL 并立即重新触发
                        //（用户知情，非静默改道 —— R7 语义收口）。
                        onModeChange(UpdateMode.FULL)
                        downloadAndInstall()
                    },
                )
            }

            // N-UPD-005（FR-006）：更新分区的镜像可选 —— 与插件中心共用同一
            // 偏好（settings.downloadMirror）与同一路由器（probeCache 互通），
            // 选择即刻生效（MirrorRouter 经 provider 闭包实时读取）。
            if (mirrorRouter != null) {
                SectionHeader(title = "下载通道")
                Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                    MirrorPickerCard(
                        mirrorRouter = mirrorRouter,
                        preference = settings.downloadMirror,
                        onPreference = { settings.downloadMirror = it },
                    )
                }
            }

            SectionHeader(title = "插件")
            Box(Modifier.fillMaxWidth().entranceStagger(2)) {
                PluginSectionCard(
                    onClearPluginCache = {
                        onClearPluginCache()
                        // 清的是磁盘目录，界面上零可见变化 —— 不补一句确认，
                        // 用户无法判断动作是否生效。
                        scope.launch { snackbarHostState.showSnackbar("插件缓存已清除") }
                    },
                )
            }
        }

        HudSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    if (showChangelog) {
        ChangelogDialog(
            state = changelogState,
            onDismiss = { showChangelog = false },
            onRetry = {
                scope.launch {
                    changelogState = UiState.Loading
                    changelogState = updateManager.fetchChangelog().toUiState()
                }
            },
        )
    }
}

/**
 * N-UPD-004 v2（v0.12.17）：更新加速实验开关卡已删除 ── 加速内置到补丁
 * 更新流程，每次更新自动检测最佳下载方案（批量并发验签 / 镜像竞速 /
 * 条件分片 / 聚合直达增量 / WiFi 预热），用户侧无需任何手动设置。
 * 自动选型结果可通过「诊断导出」的 update 链路事件查看（autoScheme 字段）。
 */

@Composable
private fun AboutSectionPage(versionName: String) {
    var showLicense by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "关于")
        Box(Modifier.fillMaxWidth().entranceStagger(0)) {
            AboutCard(
                versionName = versionName,
                onShowLicense = { showLicense = true },
            )
        }
        // 诊断（v0.7.0：崩溃防护网本地取证）—— 关于区副项（FEAT-035 归组）
        SectionHeader(title = "诊断")
        Box(Modifier.fillMaxWidth().entranceStagger(1)) {
            DiagnosticsCard()
        }
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("许可与免责声明") },
            text = {
                Text(
                    // keep-text: 免责声明（UGRL 许可全文，用户主动展开阅读）
                    text = "深渊工具为受限许可（UGRL）软件：仅供个人学习与安全研究，" +
                        "在你拥有全部控制权或已获书面授权的设备上编译、运行与测试。\n\n" +
                        "禁止再分发、商业使用与未授权测试。本软件内置系统级能力（Shell 执行、" +
                        "沙箱虚拟化、设备伪装），滥用可能违反你所在司法辖区的法律 —— 由此产生" +
                        "的一切风险与合规义务由使用者独自承担。\n\n" +
                        "完整协议见仓库根目录 LICENSE。",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicense = false }) { Text("我已阅读") }
            },
        )
    }
}

/**
 * 应用图标卡（FEAT-036 + N-ICON-002 精简版）：选择网格只保留「少女」+
 * 「自定义图片」两选项；切换走 LauncherIconGateway（PackageManager 别名
 * 互斥启停，阻塞调用切 IO 线程），成功才写偏好，失败人话回执不崩。
 *
 * N-ICON-002（2026-12-10）：
 *  - 档位精简：旧四档（少年/碧眼/绯眼/隐眼）UI 下线，legacy 组件态由
 *    启动自愈线程迁回默认档（本卡只呈现 selectable 档）；
 *  - 自定义图片：SAF 选图 → 居中裁方落盘 → 全别名 DISABLED +
 *    ShortcutManager 钉图标（确认对话框先行，FR-004）；
 *  - 场景化自动切换整体下线（UI / 键位 / 引擎删除，FR-003）；
 *  - 隐匿模式零改动（N-ICON-001 双确认 + 深链恢复，FR-007）—— 自定义
 *    模式与其共享「全部别名 DISABLED」底层态，恢复三入口共用。
 */
@Composable
private fun LauncherIconCard(
    settings: SettingsRepository,
    launcherIcons: LauncherIconGateway,
    onFeedback: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 真值源：gateway 组件态（切换成功后本地刷新 —— 组件态非 Compose state，
    // 用本地快照驱动选中描边重绘）。
    var currentIcon by remember { mutableStateOf(launcherIcons.current()) }
    val busy = remember { mutableStateOf(false) }
    var hiddenNow by remember { mutableStateOf(launcherIcons.currentHidden()) }

    // N-ICON-002：自定义图预览（已落盘图 / 刚选图共用）+ 桌面钉图支持探测
    var customPreview by remember { mutableStateOf<Bitmap?>(null) }
    var pinSupported by remember { mutableStateOf(true) }
    var customConfirm by remember { mutableStateOf(false) }
    var hideConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        pinSupported = CustomIconPinner.isSupported(context)
        customPreview = withContext(Dispatchers.IO) { CustomIconPinner.loadSaved(context) }
    }
    val customActive = settings.iconCustomMode && hiddenNow

    // SAF 图片选择（与背景选图同款纪律：免存储权限；取消保持安静）
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy.value = true
            val decoded = withContext(Dispatchers.IO) { CustomIconPinner.decodeAndSave(context, uri) }
            busy.value = false
            decoded.fold(
                onSuccess = { bitmap ->
                    customPreview = bitmap
                    customConfirm = true
                },
                onFailure = { onFeedback(it.message ?: "这张图片无法读取，请换一张") },
            )
        }
    }

    AbyssGlassSurface(
        backdrop = null,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "应用图标",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = if (customActive) "自定义" else if (hiddenNow) "隐匿" else currentIcon.label,
                    tone = ChipTone.INFO,
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = "图标随选随换（刷新可能延迟数秒）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            // N-ICON-002 两选项：少女（selectable 档唯一）+ 自定义图片
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // ── 少女（默认档；点按 = 立即应用，FR-002 裁决沿承 FEAT-036）──
                val girlSelected = !hiddenNow && !customActive && currentIcon == LauncherIcon.GIRL
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(enabled = !busy.value && !girlSelected) {
                            if (busy.value || girlSelected) return@clickable
                            busy.value = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    launcherIcons.apply(LauncherIcon.GIRL)
                                }
                                busy.value = false
                                result
                                    .onSuccess {
                                        currentIcon = LauncherIcon.GIRL
                                        settings.launcherIcon = LauncherIcon.GIRL
                                        settings.iconCustomMode = false
                                        hiddenNow = false
                                        onFeedback("已切换为「少女」，桌面图标稍后刷新")
                                    }
                                    .onFailure {
                                        onFeedback(it.message ?: "图标切换失败")
                                    }
                            }
                        }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .then(
                                if (girlSelected) {
                                    Modifier.border(
                                        width = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = MaterialTheme.shapes.large,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(
                                com.abyss.tools.core.designsystem.R.drawable.ic_launcher_foreground_girl,
                            ),
                            contentDescription = LauncherIcon.GIRL.label,
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = LauncherIcon.GIRL.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (girlSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                // ── 自定义图片（选图 → 确认 → 钉到桌面 + 原图标隐匿）──
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(enabled = !busy.value) {
                            if (busy.value) return@clickable
                            if (!pinSupported) {
                                onFeedback("当前桌面不支持添加自定义图标")
                                return@clickable
                            }
                            runCatching { pickImage.launch(arrayOf("image/*")) }
                                .onFailure { onFeedback("无法打开系统选图器") }
                        }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .then(
                                if (customActive) {
                                    Modifier.border(
                                        width = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = MaterialTheme.shapes.large,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val preview = customPreview
                        if (preview != null) {
                            Image(
                                bitmap = preview.asImageBitmap(),
                                contentDescription = "自定义图片",
                                modifier = Modifier.size(48.dp),
                            )
                        } else {
                            Icon(
                                imageVector = AbyssIcons.icon("image"),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "自定义图片",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (customActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // ── N-ICON-001：隐匿模式（hide）+ 深链恢复入口 ──────────
            Spacer(Modifier.size(14.dp))
            HorizontalDivider()
            Spacer(Modifier.size(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "隐匿模式",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = hiddenNow,
                    enabled = !busy.value,
                    onCheckedChange = { want ->
                        if (want) hideConfirm = true
                        else scope.launch {
                            busy.value = true
                            val result = withContext(Dispatchers.IO) { launcherIcons.restore() }
                            busy.value = false
                            result.onSuccess {
                                hiddenNow = false
                                currentIcon = LauncherIcon.DEFAULT
                                settings.launcherIcon = LauncherIcon.DEFAULT
                                settings.iconCustomMode = false
                                onFeedback("已恢复默认图标")
                            }.onFailure { onFeedback(it.message ?: "恢复失败") }
                        }
                    },
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = "桌面图标全部隐藏，深链 abyss://restore 一键恢复（先记下该链接）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // 自定义图标确认（FR-004：影响 + 恢复路径先行告知，与隐匿双确认同纪律）
    if (customConfirm) {
        AlertDialog(
            onDismissRequest = { customConfirm = false },
            title = { Text("钉自定义图标？") },
            text = {
                Column {
                    Text("选好的图片将钉到桌面作为图标，原图标同时隐藏")
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "图片按桌面默认形状裁边显示，桌面弹窗若取消可经深链恢复",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "abyss://restore",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    customConfirm = false
                    if (busy.value) return@TextButton
                    busy.value = true
                    scope.launch {
                        // 先隐匿原图标（与隐匿模式同一底层态），再请求钉图
                        //（系统弹窗由用户最终决定；取消即隐匿态，恢复三入口可达）
                        val hidden = withContext(Dispatchers.IO) { launcherIcons.hide() }
                        hidden.fold(
                            onSuccess = {
                                hiddenNow = true
                                settings.iconCustomMode = true
                                val pinned = CustomIconPinner.requestPin(context)
                                pinned.fold(
                                    onSuccess = {
                                        onFeedback("已发起添加，请在桌面弹窗中确认")
                                    },
                                    onFailure = { onFeedback(it.message ?: "钉图标失败") },
                                )
                            },
                            onFailure = { onFeedback(it.message ?: "隐匿失败") },
                        )
                        busy.value = false
                    }
                }) { Text("钉到桌面") }
            },
            dismissButton = {
                TextButton(onClick = { customConfirm = false }) { Text("取消") }
            },
        )
    }

    // 隐匿双确认（FR-002：影响 + 恢复路径先行告知；不可达恢复 = 拒绝隐匿）
    if (hideConfirm) {
        AlertDialog(
            onDismissRequest = { hideConfirm = false },
            title = { Text("隐匿桌面图标？") },
            text = {
                Column {
                    Text("隐藏后桌面与本页都将成为无图标状态，只能经深链恢复：")
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "abyss://restore",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "请先把该链接保存到笔记或浏览器书签（浏览器地址栏直输会被当搜索，须从可点击链接进入）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    hideConfirm = false
                    if (busy.value) return@TextButton
                    busy.value = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { launcherIcons.hide() }
                        busy.value = false
                        result.onSuccess {
                            hiddenNow = true
                            onFeedback("已隐匿，深链 abyss://restore 可恢复")
                        }.onFailure { onFeedback(it.message ?: "隐匿失败") }
                    }
                }) { Text("确认隐匿") }
            },
            dismissButton = {
                TextButton(onClick = { hideConfirm = false }) { Text("取消") }
            },
        )
    }
}

/**
 * CORE-006 v2 · 断路器降级横幅（玻璃调校页专用）：调校被启动档位冻结时
 * 的可见解释 —— 纯展示（无 onClick，pr_guard R1 死点击族合规）。
 * 取色全部走 colorScheme 语义角色（N-UI-002 FR-003 / ui_contrast_lint）。
 */
@Composable
private fun GlassSafeModeBanner(text: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.error, CircleShape),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.size(10.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlassIntensityCard(settings: SettingsRepository) {
    // CORE-006 v2（断路器可见性收口）：玻璃调校页必须如实告知「为什么调了
    // 不生效」—— 断路器降级档（NO_LENS / FROSTED）下本页参数被启动档位钉死，
    // 用户看到的却是滑杆全失效。横幅只读启动时档位（与 MainActivity 同一
    // Decision 快照语义，不重复计数）；读取失败 fail-open（横幅不显示，
    // 不阻设置页可用）。
    val context = LocalContext.current
    val safeGlassMode = remember {
        runCatching {
            RenderSafeMode.currentDecision(
                File(context.filesDir, RenderSafeMode.FILE_NAME),
            ).glassMode
        }.getOrNull()
    }
    AbyssGlassSurface(
        backdrop = null,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            if (safeGlassMode == RenderSafeMode.GlassMode.NO_LENS) {
                GlassSafeModeBanner(
                    text = "检测到近期异常退出，折射（lens）已临时停用 —— 本页折射 / 色散调校暂不生效；正常使用后自动恢复", // keep-text: 断路器降级状态反馈（NO_LENS 档）——调校不生效必须可解释
                )
            } else if (safeGlassMode == RenderSafeMode.GlassMode.FROSTED) {
                GlassSafeModeBanner(
                    text = "渲染安全模式已启用：为保主壳可用，玻璃效果已整体降级，本页调校暂不生效；正常使用一段时间自动恢复，或到 设置 → 诊断 立即重置", // keep-text: 断路器降级状态反馈（FROSTED 档）——调校不生效必须可解释 + 可自愈路径
                )
            } else if (!LocalGlassSamplingLive.current) {
                // 采样链降级横幅（用户反馈「玻璃与液滴面板选项无法生效」）：
                // 透传态壁纸镜像不可得（动态壁纸无快照 / OEM 拒读）或系统低于
                // Android 12 时，底栏整条玻璃链回落 M3 卡面 —— 滑杆全部失效
                // 却无任何提示，用户只能盲调。CORE-006 v2 同款纪律：降级必须
                // 可见可解释 + 可恢复路径。
                GlassSafeModeBanner(
                    text = "玻璃采样链未激活（系统低于 Android 12，或透传态壁纸镜像不可得），底栏已回落 M3 卡面，本页调校暂不生效，停止透传或换静态壁纸即可恢复", // keep-text: 降级状态反馈（透传镜像缺失 / API 不足）——调校不生效必须可解释 + 可恢复路径
                )
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                // 能力边界横幅（诚实声明，不冒充）：AGSL lens 需 API 33+，
                // 31/32 上折射与色散被 vendored lens() 整体跳过 —— 折射类
                // 调校不生效必须告知，其余（模糊 / 膜浓度 / 边缘光）照常。
                GlassSafeModeBanner(
                    text = "本机系统低于 Android 13，透镜折射与色散暂不可用，模糊 / 膜浓度 / 边缘光调校照常生效", // keep-text: 能力边界反馈（API 31/32 无 AGSL lens）——折射类调校不生效必须可解释
                )
            }

            // ── N-UI-014 F1/F2 · 玻璃感守恒提示态（只提示不钳位，裁决 B）──
            // 采样链在位且未被断路器接管时实时计算三层判定（E-21 分层）：
            // F2 玻璃感联合阈值 / 实底条软上限经 [resolveGlassTuningState]；
            // F1 自动层下限独立叠加提示（CORE-006：守恒层生效必须可见可解释，
            // 不静默）。用户 FEAT-042 偏好值与 SettingsRepository 范围夹取
            // 零改写 —— 复用本卡既有横幅与 StatusChip 提示通道（E-07）。
            if (safeGlassMode == null && LocalGlassSamplingLive.current) {
                val glassPalette = LocalAbyssGlassPalette.current
                val bgAdjustment = LocalBackgroundGlassAdjustment.current
                val bgStats = LocalGlassBackgroundStats.current
                val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
                // 整栏默认半径口径（resolveBarGlassStyle().blurRadius = 14dp）；
                // 有效半径 = 14dp × intensity × blurScale（与底栏效果链同式）。
                val effectiveBlurRadius =
                    14.dp * LocalGlassIntensity.current * LocalGlassBlurScale.current
                val edgePeak = resolveEdgeMembraneAlpha(
                    palette = glassPalette,
                    tintOpacity = LocalGlassTintOpacity.current,
                    tintScale = bgAdjustment.tintScale,
                ).edgePeak
                val autoFloor = resolveReadabilityFloor(
                    backgroundLuminance = bgStats.luma,
                    variance = bgStats.variance,
                    effectiveBlurRadius = effectiveBlurRadius,
                    darkTheme = darkCanvas,
                )
                when (
                    resolveGlassTuningState(
                        effectiveBlurRadius = effectiveBlurRadius,
                        tintAlpha = edgePeak,
                        darkTheme = darkCanvas,
                        autoFloor = autoFloor,
                    )
                ) {
                    GlassTuningState.WARN_SOLID_BAR -> GlassSafeModeBanner(
                        text = "玻璃感将失效：染色过深叠加模糊过重会把底栏压成实底条，调低膜浓度或模糊强度即可恢复", // keep-text: 实底条软上限提示（D3 守恒）——玻璃感失效必须可解释 + 可恢复路径
                    )
                    GlassTuningState.WARN_GLASS_FEEL -> GlassSafeModeBanner(
                        text = "当前模糊与膜浓度都过低，底栏接近全透，背景文字会透出与 Tab 重叠，调高任一即可恢复", // keep-text: 玻璃感联合下限提示（D1/D2 守恒）——调校风险必须可解释 + 可恢复路径
                    )
                    GlassTuningState.AUTO_FLOOR_ACTIVE, GlassTuningState.ACTIVE -> Unit
                }
                if (autoFloor > 0f) {
                    // 自动层下限独立叠加（弱组合告警同时命中时两条并列呈现）。
                    GlassSafeModeBanner(
                        text = "当前背景下已自动抬升底栏膜浓度下限（可读性守恒），Tab 文字与图标有被背景穿透的风险，换中性背景或调高模糊 / 膜浓度即可恢复极透观感", // keep-text: 自动可读性下限生效提示（F1）——守恒层生效必须可解释 + 可恢复路径
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "玻璃强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = String.format(Locale.ROOT, "%.1f×", LocalGlassIntensity.current),
                    tone = ChipTone.INFO,
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = "实时驱动底部导航与卡片的 blur / lens 折射参数（0.4 弱 ~ 1.6 强）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Slider(
                value = settings.glassIntensity,
                onValueChange = { settings.glassIntensity = it },
                valueRange = 0.4f..1.6f,
            )

            // ── v0.11.22：模糊 / 折射拆开调，不再绑在同一个强度滑杆上 ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "模糊强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassBlurScale * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassBlurScale,
                onValueChange = { settings.glassBlurScale = it },
                valueRange = 0.4f..1.6f,
            )
            Text(
                text = "只影响磨砂半径，0.4 弱 ~ 1.6 强",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "折射强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassLensScale * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassLensScale,
                onValueChange = { settings.glassLensScale = it },
                valueRange = 0.4f..1.6f,
            )
            Text(
                text = "只影响边缘透镜折射，0.4 弱 ~ 1.6 强",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ── FEAT-042 液态玻璃精调三参：色散 / 边缘光泽 / 膜浓度 ──
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "折射色散",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = settings.glassChromatic,
                    onCheckedChange = { settings.glassChromatic = it },
                )
            }

            Spacer(Modifier.size(10.dp))

            // v0.11.12：边缘渐变光总开关。此前只有一个 0~100% 光泽滑杆，
            // 归零也只压 Highlight —— 栏顶 1px 光带与液滴 4d 流光仍常亮，
            // 用户无从关闭"边缘渐变光"。现在开关是总闸、滑杆只调强弱。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "边缘渐变光",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "关闭后栏顶光带与液滴边缘流光一并隐藏",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassEdgeLightEnabled,
                    onCheckedChange = { settings.glassEdgeLightEnabled = it },
                )
            }

            Spacer(Modifier.size(6.dp))

            Text(
                text = "边缘光色温",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AbyssEdgeTint.entries.forEachIndexed { index, tint ->
                    HudSegmentedButton(
                        selected = settings.glassEdgeTint == tint,
                        onClick = { settings.glassEdgeTint = tint },
                        shape = SegmentedButtonDefaults.itemShape(index, AbyssEdgeTint.entries.size),
                        label = {
                            Text(
                                when (tint) {
                                    AbyssEdgeTint.COLD -> "冷白"
                                    AbyssEdgeTint.WARM -> "暖金"
                                    AbyssEdgeTint.AURORA -> "极光"
                                },
                            )
                        },
                    )
                }
            }

            Spacer(Modifier.size(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "边缘光泽",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = if (settings.glassEdgeLightEnabled) {
                        "${(settings.glassEdgeGlow * 100).roundToInt()}%"
                    } else {
                        "已关闭"
                    },
                    tone = if (settings.glassEdgeLightEnabled) ChipTone.INFO else ChipTone.NEUTRAL,
                )
            }
            Slider(
                value = settings.glassEdgeGlow,
                onValueChange = { settings.glassEdgeGlow = it },
                valueRange = 0f..1f,
                enabled = settings.glassEdgeLightEnabled,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "玻璃膜浓度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassTintOpacity * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassTintOpacity,
                onValueChange = { settings.glassTintOpacity = it },
                valueRange = 0.1f..1f,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "液滴放大图标",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "开启后选中图标放大 1.18 倍，关闭恢复原尺寸",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassDropletMagnify,
                    onCheckedChange = { settings.glassDropletMagnify = it },
                )
            }

            // 液滴弹动效果开关：与「液滴放大图标」同域，随时互切、重启保持；
            // 只换 AbyssLiquidMotion 的弹簧档，不重建 motion、不打断拖拽。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "液态玻璃弹动",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "开启后吸附带回弹",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassLiquidBounce,
                    onCheckedChange = { settings.glassLiquidBounce = it },
                )
            }

            // ── FR-TOUCH-001 / FR-TOUCH-002 触感反馈（液态玻璃指示器）────
            // 零位移开关 + 触碰弧光 / 长按形变 / 回弹阻尼三滑杆；即时生效、
            // 重启保持（SharedPreferences 单一事实源，恢复默认值一并复位）。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "图标零位移",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "关闭后回退旧交接观感",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.glassZeroDisplacement,
                    onCheckedChange = { settings.glassZeroDisplacement = it },
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "触碰弧光强度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassTouchRim * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassTouchRim,
                onValueChange = { settings.glassTouchRim = it },
                valueRange = 0f..1f,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "长按形变幅度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassPressDeform * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassPressDeform,
                onValueChange = { settings.glassPressDeform = it },
                valueRange = 0f..0.25f,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "回弹阻尼",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = "${(settings.glassReboundDamping * 100).roundToInt()}%",
                    tone = ChipTone.INFO,
                )
            }
            Slider(
                value = settings.glassReboundDamping,
                onValueChange = { settings.glassReboundDamping = it },
                valueRange = 0.3f..1f,
            )
            Text(
                text = "长按拉伸松手回弹，阻尼越小越Q弹",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            // ── N-WP-007 / DC-019（FR-005 · P4）：L4 玻璃采样档 ──────────
            // 1 高清 / 2 默认 / 3 性能（重录 ≤4fps 硬上限不变；AC-005：
            // 高清档底栏玻璃不再 3× 放大糊）。
            // N-UI-005：自「背景与模糊」卡迁入 —— 采样档调的是底栏玻璃
            // 折射壁纸的分辨率，语义归玻璃域，不再与静态背景卡混排。
            Text(
                text = "玻璃采样清晰度",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    1 to "高清",
                    2 to "均衡",
                    3 to "性能",
                ).forEach { (scaleValue, label) ->
                    val selected = settings.glassSnapshotScale == scaleValue
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.medium)
                            .background(
                                if (selected) Color.Transparent
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface
                                else Color.Transparent,
                                shape = MaterialTheme.shapes.medium,
                            )
                            .clickable { settings.glassSnapshotScale = scaleValue }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Text(
                text = "底栏玻璃折射壁纸的采样分辨率（重录频率不变）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.size(12.dp))

            // ── N-WP-007（FR-006 · P4）：应用内壁纸浅色蒙层 ──────────────
            // 0 ~ 75% 可调（默认 0.25，替代硬编码 0.7 洗白；深色 0.12
            // 常量不参数化 —— AC-004）。N-UI-005：自「背景与模糊」卡迁入
            //（作用对象是应用内壁纸渲染面，与静态背景无关）。
            var inAppScrimDraft by remember(settings.inAppScrimLight) {
                mutableFloatStateOf(settings.inAppScrimLight)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "应用内壁纸浅色蒙层",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${(inAppScrimDraft * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Slider(
                value = inAppScrimDraft,
                onValueChange = { inAppScrimDraft = it },
                onValueChangeFinished = { settings.inAppScrimLight = inAppScrimDraft },
                valueRange = 0f..0.75f,
            )

            TextButton(modifier = Modifier.hudRightHand(), onClick = { settings.resetGlassSettings() }) {
                Text("恢复玻璃默认值")
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            // ── 滑动指示器双样式（FEAT-033）：两档互斥、随时互切、当前帧
            //    即时生效、重启保持；切换样式不重建 AbyssLiquidMotion。──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "滑动指示器样式",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = when (settings.navIndicatorStyle) {
                        AbyssIndicatorStyle.FROSTED -> "霜面液滴"
                        AbyssIndicatorStyle.CLEAR -> "清透玻璃"
                    },
                    tone = ChipTone.INFO,
                )
            }
            Spacer(Modifier.size(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AbyssIndicatorStyle.entries.forEachIndexed { index, style ->
                    HudSegmentedButton(
                        selected = settings.navIndicatorStyle == style,
                        onClick = { settings.navIndicatorStyle = style },
                        shape = SegmentedButtonDefaults.itemShape(index, AbyssIndicatorStyle.entries.size),
                        label = {
                            Text(
                                when (style) {
                                    AbyssIndicatorStyle.FROSTED -> "霜面液滴"
                                    AbyssIndicatorStyle.CLEAR -> "清透玻璃"
                                },
                            )
                        },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "跟随壁纸动态取色",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Switch(
                    checked = settings.dynamicColor,
                    onCheckedChange = { settings.dynamicColor = it },
                )
            }
        }
    }
}

@Composable
private fun UpdateSectionCard(
    checkUi: CheckUi,
    settings: SettingsRepository,
    selfPhase: SelfUpdatePhase,
    selfProgress: Float,
    selfFailure: String?,
    selfStage: String? = null,
    onCheck: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onOpenChangelog: () -> Unit,
    // N-UPD-005（FR-001/003）：模式三档就地切换（下一次检查 / 当前计划即时生效）。
    onModeChange: (UpdateMode) -> Unit,
    // N-UPD-005（FR-003）：PATCH 失败后的显式「改用完整包」动作。
    onSwitchToFull: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "更新渠道",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            when (checkUi) {
                CheckUi.Checking -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                CheckUi.UpToDate -> StatusChip("已是最新", ChipTone.OK)
                is CheckUi.Available -> StatusChip("有新版本", ChipTone.WARN)
                is CheckUi.Failed -> StatusChip("失败", ChipTone.ERROR)
                CheckUi.Idle -> StatusChip("待检查", ChipTone.NEUTRAL)
            }
        }
        Spacer(Modifier.size(8.dp))
        InfoRow(label = "发布仓", value = AbyssChannels.RELEASE_REPO)
        InfoRow(label = "清单", value = "version.json / patches.json / changelog.json")
        // N-UPD-004 v3（v0.12.20）· 实验下线裁决：「下载方案：自动检测」
        // 信息行随加速实验移除 —— 下载方式回退 v0.11.49 基线（单连接
        // 断点续传 + 整包缓存命中秒回 + 跨版本补丁链一次合成）。
        InfoRow(label = "当前版本", value = "v${AppInfo.VERSION_NAME}（${AppInfo.VERSION_CODE}）")

        // ── N-UPD-005：更新方式三档（自动 / 优先补丁 / 完整包）────────
        //   选择即刻持久化 + 当前已检出的 Available 就地重裁决（零网络）。
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "更新方式",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            StatusChip(
                text = when (settings.updateMode) {
                    UpdateMode.AUTO -> "自动"
                    UpdateMode.PATCH -> "优先补丁"
                    UpdateMode.FULL -> "完整包"
                },
                tone = ChipTone.INFO,
            )
        }
        Spacer(Modifier.size(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            UpdateMode.entries.forEachIndexed { index, mode ->
                HudSegmentedButton(
                    selected = settings.updateMode == mode,
                    onClick = { onModeChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, UpdateMode.entries.size),
                    label = {
                        Text(
                            when (mode) {
                                UpdateMode.AUTO -> "自动"
                                UpdateMode.PATCH -> "优先补丁"
                                UpdateMode.FULL -> "完整包"
                            },
                        )
                    },
                )
            }
        }

        // 通道交付声明（发布侧 delivery 元数据；旧清单无此字段则不展示）。
        (checkUi as? CheckUi.Available)?.manifest?.delivery?.let { delivery ->
            InfoRow(
                label = "通道交付",
                value = if (delivery.patch) {
                    if (delivery.patchFromTag != null) "补丁 + 整包（自 ${delivery.patchFromTag}）"
                    else "补丁 + 整包"
                } else {
                    "整包"
                },
            )
        }
        val time = settings.lastCheckAt
        InfoRow(
            label = "上次检查",
            value = if (time > 0) {
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(time))
            } else {
                "尚未检查"
            } + " · ${settings.lastCheckSummary}",
        )

        val available = checkUi as? CheckUi.Available
        // N-UPD-005（FR-009）：详情文案与实际执行策略一致 —— plan 驱动；
        // 旧「vcdiff 尚未接入」口径已删除（合成引擎 v0.12 起已接入）。
        val detail = when {
            selfPhase != SelfUpdatePhase.IDLE && selfPhase != SelfUpdatePhase.FAILED -> null
            checkUi is CheckUi.Checking -> "正在读取发布仓 version.json…"
            checkUi is CheckUi.UpToDate -> "当前已是通道最新版本。"
            available != null -> buildString {
                append("发现 v")
                append(available.manifest.versionName)
                append("：")
                append(available.manifest.notes ?: "（未附说明）")
                append(" · ")
                val plan = available.plan
                append(
                    when {
                        plan == null -> if (available.patchApplicable) {
                            "含增量补丁资产，将优先合成后安装"
                        } else {
                            "本次为整包更新（通道暂无增量补丁资产）"
                        }
                        plan.isUnavailable -> plan.reason ?: "通道暂无可用更新资产"
                        plan.isPatchChain -> "增量补丁可用（${plan.chain.size} 跳合成后安装）"
                        else -> "本次为整包覆盖更新"
                    }
                )
            }

            checkUi is CheckUi.Failed ->
                "检查失败：${(checkUi as CheckUi.Failed).message}"

            else -> null
        }
        if (detail != null) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // N-UPD-004（P4）：分阶段进度文本（与 SelfUpdateUi 的阶段条互补）
        if (selfStage != null) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = selfStage,
                style = MaterialTheme.typography.labelMedium,
                // N-UI-002 FR-003：行主文本显式取色（onSurfaceVariant）
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ── 自更新整包流水线（下载 → 校验 → PackageInstaller 安装）────
        if (available != null) {
            Spacer(Modifier.size(10.dp))
            SelfUpdateUi(
                phase = selfPhase,
                progress = selfProgress,
                failure = selfFailure,
                plan = available.plan,
                downloadUrl = available.manifest.download?.url,
                sizeBytes = available.manifest.download?.sizeBytes ?: 0L,
                onInstall = onDownloadAndInstall,
                onSwitchToFull = onSwitchToFull,
            )
        }

        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
            Button(onClick = onCheck, enabled = checkUi !is CheckUi.Checking) {
                Text("检查更新")
            }
            Spacer(Modifier.size(10.dp))
            OutlinedButton(onClick = onOpenChangelog) { Text("更新日志") }
        }
        Spacer(Modifier.size(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "启动时自动检查",
                style = MaterialTheme.typography.bodySmall,
                // N-UI-002 FR-003：行主文本显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = settings.checkOnLaunch,
                onCheckedChange = { settings.checkOnLaunch = it },
            )
        }
    }
}

@Composable
private fun SelfUpdateUi(
    phase: SelfUpdatePhase,
    progress: Float,
    failure: String?,
    // N-UPD-005：执行计划 —— 按钮 / 阶段文案 / 失败分支的单一事实源。
    plan: UpdatePlan?,
    downloadUrl: String?,
    sizeBytes: Long,
    onInstall: () -> Unit,
    // N-UPD-005（FR-003）：PATCH 失败后的显式「改用完整包」动作。
    onSwitchToFull: () -> Unit,
) {
    Column {
        when (phase) {
            SelfUpdatePhase.IDLE -> {
                when {
                    // PATCH 档链不可用：不渲染整包按钮（防误触发整包下载），
                    // 人话原因 + 显式切模式入口。
                    plan?.isUnavailable == true -> Column {
                        Text(
                            text = plan.reason ?: "通道暂无可用更新资产",
                            style = MaterialTheme.typography.bodySmall,
                            // N-UI-002 FR-003：行主文本显式取色（onSurfaceVariant）
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(modifier = Modifier.hudRightHand(), onClick = onSwitchToFull) { Text("改用完整包更新") }
                    }

                    plan?.isPatchChain == true -> Button(
                        modifier = Modifier.hudRightHand(), // §25 深度自检：右舷（同卡「改用完整包更新」键）
                        onClick = onInstall,
                    ) {
                        Text(
                            if (plan.sizeBytes > 0) {
                                "下载并安装补丁（${humanizeBytes(plan.sizeBytes)}）"
                            } else {
                                "下载并安装补丁"
                            }
                        )
                    }

                    else -> if (downloadUrl != null) {
                        Button(
                            modifier = Modifier.hudRightHand(), // §25 深度自检：右舷（补丁链 / 整包两支同口径）
                            onClick = onInstall,
                        ) {
                            Text(
                                if (sizeBytes > 0) {
                                    "下载并安装整包（${humanizeBytes(sizeBytes)}）"
                                } else {
                                    "下载并安装整包"
                                }
                            )
                        }
                    } else {
                        Text(
                            text = "通道尚未发布 APK 资产（download 为空）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SelfUpdatePhase.DOWNLOADING -> {
                Text(
                    // N-UPD-005（FR-009）：阶段文案与实际管线一致 —— 补丁链
                    // 下载不再谎称「下载整包」。
                    if (plan?.isPatchChain == true) {
                        if (plan.chain.size > 1) {
                            "下载增量补丁…（${plan.chain.size} 跳一次合成）"
                        } else {
                            "下载增量补丁…（合成后安装）"
                        }
                    } else {
                        "下载整包…（中断自动续传）"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    // N-UI-002 FR-003：进度叙述显式取色（onSurfaceVariant）
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                if (progress >= 0f) {
                    // U2（M3E 改版 §5）：整包下载长任务 → 波浪进度
                    AbyssWavyProgress(progress = { progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    AbyssWavyProgress(modifier = Modifier.fillMaxWidth())
                }
            }

            SelfUpdatePhase.INSTALLING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "校验通过 · 提交系统安装器（确认页如弹出请允许）…",
                    style = MaterialTheme.typography.bodySmall,
                    // N-UI-002 FR-003：进度叙述显式取色（onSurfaceVariant）
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SelfUpdatePhase.DONE -> Text(
                "安装完成，重启后生效",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )

            SelfUpdatePhase.FAILED -> Column {
                Text(
                    text = failure ?: "安装失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
                    if (downloadUrl != null) {
                        Button(onClick = onInstall) { Text("重试下载并安装") }
                    }
                    // N-UPD-005：PATCH 模式失败不静默回退 —— 用户知情后自行
                    // 切整包（R7 语义收口；FULL/AUTO 模式下不渲染）。
                    if (plan != null && plan.mode == UpdateMode.PATCH && downloadUrl != null) {
                        OutlinedButton(onClick = onSwitchToFull) { Text("改用完整包") }
                    }
                }
            }
        }
    }
}

/** 更新日志弹层：latest + history 全量条目（标题 / 日期 / 要点）。 */
@Composable
private fun ChangelogDialog(
    state: UiState<ChangelogManifest>,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("更新日志") },
        text = {
            when (state) {
                is UiState.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
                    LoadingState("正在读取发布仓 changelog.json…")
                }

                is UiState.Error -> Column {
                    Text(
                        text = "更新日志拉取失败：${state.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.size(8.dp))
                    TextButton(modifier = Modifier.hudRightHand(), onClick = onRetry) { Text("重试") }
                }

                is UiState.Data -> Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (state.value.entries.isEmpty()) {
                        Text(
                            "通道暂无更新日志条目。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.value.entries.forEachIndexed { index, entry ->
                        if (index > 0) {
                            Spacer(Modifier.size(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.size(10.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "v${entry.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            entry.date?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        entry.title?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        entry.notes.forEach { note ->
                            Text(
                                text = "· $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun OnboardingSectionCard(onRestart: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        InfoRow(label = "Shizuku", value = "系统级功能钥匙（伪装四件套 / 提权指令）")
        InfoRow(label = "安装未知应用", value = "插件安装 / App 自更新")
        InfoRow(label = "可选权限", value = "定位基准（伪装定位）/ 通知")
        Spacer(Modifier.size(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "换机 / 授权失效 / 新增权限？重跑一遍新手引导即可",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onRestart) { Text("重新运行") }
        }
    }
}

@Composable
private fun PluginSectionCard(onClearPluginCache: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        InfoRow(label = "索引源", value = AbyssChannels.PLUGIN_HUB_REPO)
        InfoRow(label = "补丁引擎", value = "abyss-patch-v1 · 备份 + 回滚 + SHA-256")
        InfoRow(label = "插件目录", value = "filesDir/plugins/<id>/plugin.json")
        Spacer(Modifier.size(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "本地插件缓存（下载中的补丁 / 安装包）",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onClearPluginCache) { Text("清除") }
        }
    }
}

@Composable
private fun AboutCard(versionName: String, onShowLicense: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Text(
            text = "深渊工具 Abyss Tools",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(8.dp))
        InfoRow(label = "版本", value = "v$versionName")
        InfoRow(label = "开发仓库", value = AbyssChannels.DEV_REPO)
        InfoRow(label = "发布仓库", value = AbyssChannels.RELEASE_REPO)
        InfoRow(label = "插件中心", value = AbyssChannels.PLUGIN_HUB_REPO)
        Spacer(Modifier.size(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.size(10.dp))
        TextButton(modifier = Modifier.hudRightHand(), onClick = onShowLicense) { Text("许可与免责声明（UGRL）") }
    }
}


/**
 * 诊断卡片（v0.7.0）：崩溃防护网（CrashGuard）本地取证入口。
 *
 *  - 无崩溃：显示「运行稳定」状态徽章；
 *  - 有崩溃：最近一次崩溃摘要（时间 / 版本 / 异常首行）+「查看完整报告」
 *    （AlertDialog 展示全文，可长按选择复制）+「下载报告」（CORE-007
 *    FR-003：一键导出到系统下载库，附件场景不用手抄堆栈）+「清除全部
 *    诊断记录」。
 *
 * 纯读文件（files/crash/），不触网 —— 侧载渠道闪退排障的唯一现场来源。
 * API 26–28 写公共下载目录需 WRITE_EXTERNAL_STORAGE 运行时权限（按需
 * 申请，拒绝就如实说）；API 29+ MediaStore 免权限。
 */
@Composable
private fun DiagnosticsCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val crashRoot = remember { context.filesDir }
    var lastReport by remember { mutableStateOf(CrashGuard.lastReport(crashRoot)) }
    var reportCount by remember { mutableStateOf(CrashGuard.allReports(crashRoot).size) }
    var showFullReport by remember { mutableStateOf(false) }

    // ── CORE-007 FR-003：崩溃报告一键下载（导出结果就地一行人话反馈）──
    var downloadNote by remember { mutableStateOf<String?>(null) }
    var downloadNoteError by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var pendingDownload by remember { mutableStateOf<(() -> Unit)?>(null) }
    val downloadScope = rememberCoroutineScope()

    // API 26–28 写公共下载目录的运行时权限闸门（QrCraft / MpkgScan 同款：
    // 授权后接续被拦下的动作，拒绝给人话，不静默降级）。
    val writePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingDownload
        pendingDownload = null
        if (granted) {
            action?.invoke()
        } else {
            downloadNoteError = true
            // keep-text: 授权引导（低版本写公共下载目录的权限前置说明）
            downloadNote = "未获存储写入权限 —— Android 9 及以下写入下载库需要它"
        }
    }

    fun performDownloadReport() {
        val report = lastReport ?: return
        downloading = true
        downloadScope.launch {
            withContext(Dispatchers.IO) {
                CrashReportIo.saveText(context, report)
            }.onSuccess { name ->
                downloadNoteError = false
                downloadNote = "已保存到下载库 Download/$name"
            }.onFailure { e ->
                downloadNoteError = true
                downloadNote = "下载失败：${e.message ?: e.javaClass.simpleName}"
            }
            downloading = false
        }
    }

    fun downloadReport() {
        if (downloading) return
        if (lastReport == null) return
        // API 29+ 走 MediaStore 免权限；API 26–28 公共目录直写需运行时权限
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = { performDownloadReport() }
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            performDownloadReport()
        }
    }

    AbyssGlassSurface(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "崩溃报告",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (lastReport == null) {
                    StatusChip("运行稳定", ChipTone.OK)
                } else {
                    StatusChip("$reportCount 份记录", ChipTone.WARN)
                }
            }

            // N-WP-007 / N-BG-010（FR-014 · P4）：壁纸帧行 —— 最近 1s 渲染
            // 帧数（内存计数，零网络零落盘）；null = 未接线（动态媒体链
            // 帧心跳未接线，如实标注）；0 = 暂停 / 静帧 / 让位（不冒充播放）。
            val wallpaperHeartbeat = LocalWallpaperFrameHeartbeat.current
            val wallpaperResolution = LocalWallpaperResolution.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "壁纸帧",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        wallpaperResolution == null -> "未接线"
                        wallpaperHeartbeat == null -> "未接线"
                        wallpaperHeartbeat > 0 -> "${'$'}{wallpaperHeartbeat}/s"
                        else -> wallpaperResolution.humanReason
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (lastReport == null) {
                Text(
                    text = "自本版本安装以来未捕获到崩溃",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                // 摘要：报告头五行（时间 / 版本 / 线程 / 设备 / 分隔线前）
                val summary = lastReport!!.lines()
                    .filter { it.isNotBlank() && !it.startsWith("═") }
                    .take(4)
                    .joinToString("\n")
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 主动作行（查看 / 下载）。清除是破坏性操作，单独一行与
                // 主动作拉开 —— 三键同行在 360dp 级窄屏会溢出。
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
                    OutlinedButton(onClick = { showFullReport = true }) {
                        Text("查看完整报告")
                    }
                    OutlinedButton(
                        enabled = !downloading,
                        onClick = { downloadReport() },
                    ) {
                        Text("下载报告")
                    }
                }
                Row {
                    if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 同款：清除键单独成行也保右手位
                    TextButton(
                        onClick = {
                            if (CrashGuard.clear(crashRoot)) {
                                lastReport = null
                                reportCount = 0
                            }
                        },
                    ) {
                        Text("清除记录", color = MaterialTheme.colorScheme.error)
                    }
                }
                // 导出结果反馈（成功 / 失败各一行人话，失败取 error 色）。
                if (downloadNote != null) {
                    Text(
                        text = downloadNote ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (downloadNoteError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }

    if (showFullReport && lastReport != null) {
        AlertDialog(
            onDismissRequest = { showFullReport = false },
            title = { Text("崩溃报告全文") },
            text = {
                Text(
                    text = lastReport!!,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
            // 读全文时随手带走：dismiss 槽放「下载」，弹窗不自动关（导出
            // 结果反馈在卡片上，用户看完再关）。
            dismissButton = {
                TextButton(onClick = { downloadReport() }) { Text("下载") }
            },
            confirmButton = {
                TextButton(onClick = { showFullReport = false }) { Text("关闭") }
            },
        )
    }

}

/** 字节量人话化（v0.7.8）：整包体积显示在安装按钮上 —— 用户知道要下多大。 */
private fun humanizeBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / 1024f / 1024f / 1024f)
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / 1024f / 1024f)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024f)
    else -> "$bytes B"
}

// ── N-EXP-002：会话分区（统一会话日志 + 撤销中心 UI）─────────────────

/** 终态 → 徽章语气（四态与 EffectBadge 口径对齐：仅成功是绿）。 */
private fun SessionOutcome.tone(): ChipTone = when (this) {
    SessionOutcome.APPLIED -> ChipTone.OK
    SessionOutcome.REVERTED -> ChipTone.WARN
    SessionOutcome.BLOCKED -> ChipTone.ERROR
    SessionOutcome.PROFILE_ONLY -> ChipTone.NEUTRAL
    SessionOutcome.PURGED -> ChipTone.NEUTRAL
}

/**
 * 会话分区页：倒序渲染统一会话事件（时间 / 归属域 / 终态徽章 / 人话）；
 * 可撤销事件逐条撤销入口（高危二次确认由撤销链自身的人话结果承担）；
 * 清空为显式动作 + 双确认（FR-006）。
 */
@Composable
private fun SessionSectionPage(
    sessionLog: SessionLog,
    onUndoEvent: suspend (String) -> String,
) {
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<SessionEvent>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var purgeConfirm by remember { mutableStateOf(false) }
    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    LaunchedEffect(Unit) { events = sessionLog.events() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "会话日志与撤销中心")

        // FR 失败语义：落盘失败时 UI 必须标注（不静默假装已入账）
        sessionLog.lastWriteError?.let { err ->
            Text(
                text = "上次写入失败：$err",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        feedback?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val current = events
        when {
            current == null -> LoadingState(message = "正在读取会话日志…")
            current.isEmpty() -> EmptyState(
                title = "暂无会话记录",
                message = "系统写入动作的终态会自动入账（仅本机保存，可随时清空）",
            )
            else -> current.asReversed().forEach { event ->
                SessionEventRow(
                    event = event,
                    timeText = timeFormat.format(Date(event.atMs)),
                    canUndo = !busy && event.reversible && event.rollbackRef != null,
                    onUndo = {
                        if (busy) return@SessionEventRow
                        busy = true
                        scope.launch {
                            feedback = onUndoEvent(event.id)
                            events = sessionLog.events()
                            busy = false
                        }
                    },
                )
            }
        }

        if (!current.isNullOrEmpty()) {
            OutlinedButton(
                enabled = !busy,
                onClick = { purgeConfirm = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("清空会话日志") }
        }
    }

    if (purgeConfirm) {
        AlertDialog(
            onDismissRequest = { purgeConfirm = false },
            title = { Text(text = "清空会话日志？", fontWeight = FontWeight.SemiBold) },
            text = {
                // keep-text: 高危确认（清空会话日志的不可恢复后果与留痕语义）
                Text(
                    text = "删除后不可恢复（清理动作本身会留一条 PURGED 痕迹）；撤销引用同时失效",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    purgeConfirm = false
                    if (busy) return@TextButton
                    busy = true
                    scope.launch {
                        sessionLog.purge()
                            .onSuccess { feedback = "已清空（保留清理痕迹）" }
                            .onFailure { feedback = "清空失败：${it.message ?: it.javaClass.simpleName}" }
                        events = sessionLog.events()
                        busy = false
                    }
                }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { purgeConfirm = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SessionEventRow(
    event: SessionEvent,
    timeText: String,
    canUndo: Boolean,
    onUndo: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "$timeText · ${event.toolId}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            LabeledStatusChip(text = event.outcome.label, tone = event.outcome.tone())
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = event.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (event.actor != com.abyss.tools.core.shell.SessionActor.USER) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = "发起方：${event.actor.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canUndo) {
            Spacer(Modifier.size(8.dp))
            TextButton(modifier = Modifier.hudRightHand(), onClick = onUndo) { Text("撤销") }
        } else if (event.reversible && event.rollbackRef == null) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = "撤销引用缺失，无法撤销",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
