// 设置仓储（SharedPreferences + Compose 状态直读直写；手动 DI 单例）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import android.content.Context
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import com.abyss.tools.core.common.MIRROR_AUTO
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.common.UpdateMode
import com.abyss.tools.core.common.QuickToolsPrefs
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.common.AbyssEdgeTint
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.abyss.tools.core.common.LauncherIcon
import com.abyss.tools.core.common.LauncherIconGateway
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
import com.abyss.tools.core.appearance.AppearanceBackdrop
import com.abyss.tools.core.appearance.LocalAppearanceSettings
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
import com.abyss.tools.core.wallpaperbridge.PassthroughVeilPolicy
import com.abyss.tools.core.appearance.legacyScrimMigrates
import com.abyss.tools.core.designsystem.glass.LiquidContainerStyle
import com.abyss.tools.core.designsystem.glass.LiquidDropStyle
import com.abyss.tools.core.designsystem.glass.LiquidNavDefaults
import com.abyss.tools.core.designsystem.glass.resolveLiquidContainerStyle
import com.abyss.tools.core.designsystem.glass.resolveLiquidDropStyle
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody
import com.abyss.tools.core.update.MirrorRouter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 设置仓储（SharedPreferences + Compose 状态直读直写）。
 * 手动 DI：app 壳构造单例注入，不引 Hilt —— 框架期保持零代码生成依赖。
 */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("abyss_settings", Context.MODE_PRIVATE)

    /**
     * 主题可玩选项仓库（主题完全隔离批）：独立 prefs 文件 abyss_theme_options，
     * 与九档开关（abyss_settings）分离 —— 选项是宿主私有的视觉玩法，不进外观
     * 跨进程快照契约（AppearanceContract.APPLICABILITY 不收录）。
     */
    val themeOptions = ThemeOptionsRepository(context)

    /** 更新后「作者公告 → 更新日志」序列的已读账本（设置 → 更新 可复看 / 清除）。 */
    val whatsNew = WhatsNewStore(context)

    /** 反馈提交历史（冷却 / 同文去重）。 */
    val feedbackHistory = FeedbackHistoryStore(context)

    /** 当前主题投影（与外观快照工厂同源 themeIdOf；装配点经此取 themeId）。 */
    val themeId: AppearanceThemeId
        get() = AppearanceContract.themeIdOf(
            monoTheme, cyberpunkTheme, stompboxTheme, tuftTheme, posyTheme,
            emberTheme, ivoryTheme, tideLampTheme, candyWheelTheme,
        )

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
    private var _liquidNavBarEnabled by mutableStateOf(
        prefs.getBoolean(KEY_LIQUID_NAV_BAR_ENABLED, false)
    )

    /**
     * LG-NAV-001：液态玻璃导航栏实验版整栏开关（默认关 = 灰度惯例）。开启后
     * 默认玻璃档底栏由 Haze 材质实验栏整栏接管；主题专属底栏与 HUD 舰坞不受影响。
     */
    var liquidNavBarEnabled: Boolean
        get() = _liquidNavBarEnabled
        set(value) {
            _liquidNavBarEnabled = value
            prefs.edit().putBoolean(KEY_LIQUID_NAV_BAR_ENABLED, value).apply()
        }

    private var _passthroughVeilStrength by mutableFloatStateOf(
        prefs.getFloat(KEY_PASSTHROUGH_VEIL_STRENGTH, PassthroughVeilPolicy.STRENGTH_DEFAULT)
            .coerceIn(0f, PassthroughVeilPolicy.STRENGTH_MAX)
    )

    /**
     * LG-WP-001：透传纱罩强度（0..0.6，默认 0 = 壁纸本色直出零回归）。
     * 仅 T0 透传态（系统壁纸桥生效）可见；画面直接压在壁纸上时可按需调高。
     */
    var passthroughVeilStrength: Float
        get() = _passthroughVeilStrength
        set(value) {
            _passthroughVeilStrength = value.coerceIn(0f, PassthroughVeilPolicy.STRENGTH_MAX)
            prefs.edit().putFloat(KEY_PASSTHROUGH_VEIL_STRENGTH, _passthroughVeilStrength).apply()
        }

    private var _passthroughVeilWhite by mutableStateOf(
        prefs.getBoolean(KEY_PASSTHROUGH_VEIL_WHITE, PassthroughVeilPolicy.WHITE_FOR_LIGHT_DEFAULT)
    )

    /** LG-WP-001：亮壁纸盖白纱（关 = 一律黑纱）。暗壁纸恒为黑纱。 */
    var passthroughVeilWhite: Boolean
        get() = _passthroughVeilWhite
        set(value) {
            _passthroughVeilWhite = value
            prefs.edit().putBoolean(KEY_PASSTHROUGH_VEIL_WHITE, value).apply()
        }

    // ── LG-NAV-002：实验栏外观 / 调优（只作用于实验栏；原版玻璃调校 = glass_* 键，两者分离）──
    // 本文件逼近 1500 行门禁线：这组属性用紧凑写法（一行一个写回），说明见 LiquidNavSettingCards.kt。
    // 档位 0..1（边缘亮边 0..2）读取即钳位；外观档 id 未知 / 空值 fail-closed 回默认档。
    private var _liquidNavContainer by mutableStateOf(resolveLiquidContainerStyle(prefs.getString(KEY_LIQUID_NAV_CONTAINER, null)))
    private var _liquidNavDrop by mutableStateOf(resolveLiquidDropStyle(prefs.getString(KEY_LIQUID_NAV_DROP, null)))
    private var _liquidNavIconLens by mutableStateOf(prefs.getBoolean(KEY_LIQUID_NAV_ICON_LENS, LiquidNavDefaults.ICON_LENS))
    private var _liquidNavClarity by mutableFloatStateOf(prefs.getFloat(KEY_LIQUID_NAV_CLARITY, LiquidNavDefaults.CLARITY).coerceIn(0f, 1f))
    private var _liquidNavLensStrength by mutableFloatStateOf(prefs.getFloat(KEY_LIQUID_NAV_LENS_STRENGTH, LiquidNavDefaults.ICON_LENS_STRENGTH).coerceIn(0f, 1f))
    private var _liquidNavFluidity by mutableFloatStateOf(prefs.getFloat(KEY_LIQUID_NAV_FLUIDITY, LiquidNavDefaults.FLUIDITY).coerceIn(0f, 1f))
    private var _liquidNavRim by mutableFloatStateOf(prefs.getFloat(KEY_LIQUID_NAV_RIM, LiquidNavDefaults.RIM_GAIN).coerceIn(0f, 2f))

    /** 实验栏外层容器外观。 */
    var liquidNavContainer: LiquidContainerStyle
        get() = _liquidNavContainer
        set(value) { _liquidNavContainer = value; prefs.edit().putString(KEY_LIQUID_NAV_CONTAINER, value.name).apply() }
    /** 实验栏液滴外观。 */
    var liquidNavDrop: LiquidDropStyle
        get() = _liquidNavDrop
        set(value) { _liquidNavDrop = value; prefs.edit().putString(KEY_LIQUID_NAV_DROP, value.name).apply() }
    /** 图标透镜开关。 */
    var liquidNavIconLens: Boolean
        get() = _liquidNavIconLens
        set(value) { _liquidNavIconLens = value; prefs.edit().putBoolean(KEY_LIQUID_NAV_ICON_LENS, value).apply() }
    /** 容器清晰度（0 最磨砂 → 1 全清）。 */
    var liquidNavClarity: Float
        get() = _liquidNavClarity
        set(value) { _liquidNavClarity = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_LIQUID_NAV_CLARITY, _liquidNavClarity).apply() }
    /** 图标透镜强度（0..1）。 */
    var liquidNavLensStrength: Float
        get() = _liquidNavLensStrength
        set(value) { _liquidNavLensStrength = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_LIQUID_NAV_LENS_STRENGTH, _liquidNavLensStrength).apply() }
    /** 液感（0 紧致 → 1 最液态）：尾缘弹簧相对前缘的滞后量。 */
    var liquidNavFluidity: Float
        get() = _liquidNavFluidity
        set(value) { _liquidNavFluidity = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_LIQUID_NAV_FLUIDITY, _liquidNavFluidity).apply() }
    /** 边缘亮边倍率（0 关 → 2 最亮）。 */
    var liquidNavRim: Float
        get() = _liquidNavRim
        set(value) { _liquidNavRim = value.coerceIn(0f, 2f); prefs.edit().putFloat(KEY_LIQUID_NAV_RIM, _liquidNavRim).apply() }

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
    /**
     * 主题切换单入口（主题中心 / 主题设置页）：BASE = 关闭当前开启的档位；
     * 其余 = 打开对应档位（互斥由写入侧 ThemeFlags 后开者胜裁决）。
     * 赛博档在 UI 侧优先走幕布请求通道，本方法是预览 / 无宿主时的直写兜底。
     */
    fun applyTheme(themeId: AppearanceThemeId) {
        when (themeId) {
            AppearanceThemeId.BASE -> {
                if (monoTheme) monoTheme = false
                if (cyberpunkTheme) cyberpunkTheme = false
                if (stompboxTheme) stompboxTheme = false
                if (tuftTheme) tuftTheme = false
                if (posyTheme) posyTheme = false
                if (emberTheme) emberTheme = false
                if (ivoryTheme) ivoryTheme = false
                if (tideLampTheme) tideLampTheme = false
                if (candyWheelTheme) candyWheelTheme = false
            }
            AppearanceThemeId.MONO -> monoTheme = true
            AppearanceThemeId.CYBERPUNK -> cyberpunkTheme = true
            AppearanceThemeId.STOMPBOX -> stompboxTheme = true
            AppearanceThemeId.TUFT -> tuftTheme = true
            AppearanceThemeId.POSY -> posyTheme = true
            AppearanceThemeId.EMBER -> emberTheme = true
            AppearanceThemeId.IVORY -> ivoryTheme = true
            AppearanceThemeId.TIDELAMP -> tideLampTheme = true
            AppearanceThemeId.CANDYWHEEL -> candyWheelTheme = true
        }
    }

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

    /**
     * N-APR-001 · 外观域组合读数（appearancePulse）。
     *
     * 一次性读取**全部跨进程生效**的外观偏好（FOLLOW + MAPPED 全集，
     * 与 AppearanceContract.APPLICABILITY 矩阵对齐 —— tools/appearance_scope_gate.py
     * A7 断言零遗漏）：组合期读取即建立 Compose 观察关系，任一元素变化
     * → AppearancePublishObserver 的 recompose scope 失效 → 快照重算发布。
     * 这是对「给几十个 setter 各加通知回调」的结构性替代：覆盖面由矩阵
     * 单点定义，新增外观键只需在此追加一个元素 + 矩阵一行（门禁断言两侧
     * 同步）。HOST_ONLY 键不出现在这里（不影响快照内容）。
     */
    val appearancePulse: List<Any?>
        get() = listOf(
            // FOLLOW：主题档与动态取色（themeId 投影源）
            dynamicColor, monoTheme, cyberpunkTheme, stompboxTheme, tuftTheme, posyTheme,
            emberTheme, ivoryTheme, tideLampTheme, candyWheelTheme, candyWheelBody, cyberpunkAccent,
            // #467：主题可玩选项值（宿主私有，不进 APPLICABILITY 契约，但触发快照重发）
            themeOptions.snapshot,
            // FOLLOW：玻璃 16 项调校 + 指示器 + 壁纸玻璃参数
            glassIntensity, glassChromatic, glassEdgeGlow, glassEdgeLightEnabled,
            glassTintOpacity, glassBlurScale, glassLensScale, glassDropletMagnify,
            glassEdgeTint, glassLiquidBounce, glassZeroDisplacement,
            glassTouchRim, glassPressDeform, glassReboundDamping,
            navIndicatorStyle, glassSnapshotScale, inAppScrimLight,
            // MAPPED：身份与背景语义结论
            launcherIcon, iconCustomMode,
            bgEnabled, bgGrayscale, bgScrim, wallpaperSourceChoice, bridgeEnabled,
        )

    private companion object {
        const val KEY_GLASS_INTENSITY = "glass_intensity"
        const val KEY_GLASS_CHROMATIC = "glass_chromatic"
        const val KEY_GLASS_EDGE_GLOW = "glass_edge_glow"
        const val KEY_GLASS_EDGE_LIGHT_ENABLED = "glass_edge_light_enabled"
        // LG-WP-001：透传纱罩强度 / 亮壁纸白纱（宿主主窗口透传态显示，HOST_ONLY 语义）
        const val KEY_PASSTHROUGH_VEIL_STRENGTH = "wallpaper_passthrough_veil_strength"
        const val KEY_PASSTHROUGH_VEIL_WHITE = "wallpaper_passthrough_veil_white"
        // LG-NAV-001：液态玻璃导航栏实验版整栏开关
        const val KEY_LIQUID_NAV_BAR_ENABLED = "glass_liquid_nav_bar_enabled"
        // LG-NAV-002：实验栏外观 / 调优（容器 / 液滴 / 图标透镜 / 清晰度 / 透镜强度 / 液感 / 亮边）
        const val KEY_LIQUID_NAV_CONTAINER = "glass_liquid_nav_container"
        const val KEY_LIQUID_NAV_DROP = "glass_liquid_nav_drop"
        const val KEY_LIQUID_NAV_ICON_LENS = "glass_liquid_nav_icon_lens"
        const val KEY_LIQUID_NAV_CLARITY = "glass_liquid_nav_clarity"
        const val KEY_LIQUID_NAV_LENS_STRENGTH = "glass_liquid_nav_lens_strength"
        const val KEY_LIQUID_NAV_FLUIDITY = "glass_liquid_nav_fluidity"
        const val KEY_LIQUID_NAV_RIM = "glass_liquid_nav_rim"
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
