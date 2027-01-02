package com.abyss.tools.feature.settings

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abyss.tools.core.designsystem.glass.LiquidContainerStyle
import com.abyss.tools.core.designsystem.glass.LiquidDropStyle
import com.abyss.tools.core.designsystem.glass.LiquidNavDefaults
import com.abyss.tools.core.designsystem.glass.LiquidNavLabelMode
import com.abyss.tools.core.designsystem.glass.resolveLiquidContainerStyle
import com.abyss.tools.core.designsystem.glass.resolveLiquidDropStyle
import com.abyss.tools.core.designsystem.glass.resolveLiquidNavLabelMode

/*
 * LG-NAV-002 / LG-NAV-003 · 液态玻璃导航栏（实验版）设置组。
 *
 * 从 SettingsRepository 拆出（N-ENG-012：该文件 1494 行，逼近 1500 行门禁线，
 * 新增调优前必须拆）。由 SettingsRepository 以 `val liquidNav` 持有同一份 prefs；
 * 键名沿用 `glass_liquid_nav_*`——存量用户的值零迁移。
 * 如实口径：只作用于实验栏；原版玻璃调校 = `glass_*` 键，两者分离。
 */
class LiquidNavSettings internal constructor(private val prefs: SharedPreferences) {

    private var _enabled by mutableStateOf(prefs.getBoolean(KEY_ENABLED, false))

    /** 实验栏整栏开关（默认关 = 灰度惯例）；开启后默认玻璃档底栏由实验栏整栏接管。 */
    var enabled: Boolean
        get() = _enabled
        set(value) {
            _enabled = value
            prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        }

    private var _container by mutableStateOf(resolveLiquidContainerStyle(prefs.getString(KEY_CONTAINER, null)))
    private var _drop by mutableStateOf(resolveLiquidDropStyle(prefs.getString(KEY_DROP, null)))
    private var _iconLens by mutableStateOf(prefs.getBoolean(KEY_ICON_LENS, LiquidNavDefaults.ICON_LENS))
    private var _clarity by mutableFloatStateOf(prefs.getFloat(KEY_CLARITY, LiquidNavDefaults.CLARITY).coerceIn(0f, 1f))
    private var _lensStrength by mutableFloatStateOf(prefs.getFloat(KEY_LENS_STRENGTH, LiquidNavDefaults.ICON_LENS_STRENGTH).coerceIn(0f, 1f))
    private var _fluidity by mutableFloatStateOf(prefs.getFloat(KEY_FLUIDITY, LiquidNavDefaults.FLUIDITY).coerceIn(0f, 1f))
    private var _rim by mutableFloatStateOf(prefs.getFloat(KEY_RIM, LiquidNavDefaults.RIM_GAIN).coerceIn(0f, 2f))
    // LG-NAV-003：更多调优与新特性。
    private var _tint by mutableFloatStateOf(prefs.getFloat(KEY_TINT, LiquidNavDefaults.TINT).coerceIn(0f, 1f))
    private var _dropSize by mutableFloatStateOf(prefs.getFloat(KEY_DROP_SIZE, LiquidNavDefaults.DROP_SIZE).coerceIn(0f, 1f))
    private var _magnify by mutableFloatStateOf(prefs.getFloat(KEY_MAGNIFY, LiquidNavDefaults.MAGNIFY).coerceIn(0f, 1f))
    private var _impact by mutableFloatStateOf(prefs.getFloat(KEY_IMPACT, LiquidNavDefaults.IMPACT).coerceIn(0f, 1f))
    private var _labelMode by mutableStateOf(resolveLiquidNavLabelMode(prefs.getString(KEY_LABEL_MODE, null)))
    private var _haptics by mutableStateOf(prefs.getBoolean(KEY_HAPTICS, LiquidNavDefaults.HAPTICS))

    /** 外层容器外观（档 id 未知 / 空值 fail-closed 回默认档）。 */
    var container: LiquidContainerStyle
        get() = _container
        set(value) { _container = value; prefs.edit().putString(KEY_CONTAINER, value.name).apply() }

    /** 液滴外观。 */
    var drop: LiquidDropStyle
        get() = _drop
        set(value) { _drop = value; prefs.edit().putString(KEY_DROP, value.name).apply() }

    /** 图标透镜开关。 */
    var iconLens: Boolean
        get() = _iconLens
        set(value) { _iconLens = value; prefs.edit().putBoolean(KEY_ICON_LENS, value).apply() }

    /** 容器清晰度（0 最磨砂 → 1 全清）。 */
    var clarity: Float
        get() = _clarity
        set(value) { _clarity = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_CLARITY, _clarity).apply() }

    /** 图标透镜强度（0..1）。 */
    var lensStrength: Float
        get() = _lensStrength
        set(value) { _lensStrength = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_LENS_STRENGTH, _lensStrength).apply() }

    /** 液感（0 紧致 → 1 最液态）。 */
    var fluidity: Float
        get() = _fluidity
        set(value) { _fluidity = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_FLUIDITY, _fluidity).apply() }

    /** 边缘亮边倍率（0 关 → 2 最亮）。 */
    var rim: Float
        get() = _rim
        set(value) { _rim = value.coerceIn(0f, 2f); prefs.edit().putFloat(KEY_RIM, _rim).apply() }

    /** 染色强度滑杆值（0..1，默认 0.5 = 档位基准 ×1）。 */
    var tint: Float
        get() = _tint
        set(value) { _tint = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_TINT, _tint).apply() }

    /** 液滴大小滑杆值（0..1，默认 0.5 = ×1）。 */
    var dropSize: Float
        get() = _dropSize
        set(value) { _dropSize = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_DROP_SIZE, _dropSize).apply() }

    /** 图标放大加成滑杆值（0..1，默认 0 = 不加成）。 */
    var magnify: Float
        get() = _magnify
        set(value) { _magnify = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_MAGNIFY, _magnify).apply() }

    /** 触碰弹性滑杆值（0..1，默认 0.5 = 冲量 ×1）。 */
    var impact: Float
        get() = _impact
        set(value) { _impact = value.coerceIn(0f, 1f); prefs.edit().putFloat(KEY_IMPACT, _impact).apply() }

    /** 标签模式（图标 + 文字 / 仅图标）。 */
    var labelMode: LiquidNavLabelMode
        get() = _labelMode
        set(value) { _labelMode = value; prefs.edit().putString(KEY_LABEL_MODE, value.name).apply() }

    /** 换页触感反馈（新特性，默认关）。 */
    var haptics: Boolean
        get() = _haptics
        set(value) { _haptics = value; prefs.edit().putBoolean(KEY_HAPTICS, value).apply() }

    /** 恢复实验栏全部外观 / 调优 / 新特性默认值（只动本组键；整栏开关不动）。 */
    fun reset() {
        container = LiquidNavDefaults.CONTAINER
        drop = LiquidNavDefaults.DROP
        iconLens = LiquidNavDefaults.ICON_LENS
        clarity = LiquidNavDefaults.CLARITY
        lensStrength = LiquidNavDefaults.ICON_LENS_STRENGTH
        fluidity = LiquidNavDefaults.FLUIDITY
        rim = LiquidNavDefaults.RIM_GAIN
        tint = LiquidNavDefaults.TINT
        dropSize = LiquidNavDefaults.DROP_SIZE
        magnify = LiquidNavDefaults.MAGNIFY
        impact = LiquidNavDefaults.IMPACT
        labelMode = LiquidNavDefaults.LABELS
        haptics = LiquidNavDefaults.HAPTICS
    }

    private companion object {
        // LG-NAV-001：整栏开关（存量键名不变）
        const val KEY_ENABLED = "glass_liquid_nav_bar_enabled"
        // LG-NAV-002：外观 / 调优
        const val KEY_CONTAINER = "glass_liquid_nav_container"
        const val KEY_DROP = "glass_liquid_nav_drop"
        const val KEY_ICON_LENS = "glass_liquid_nav_icon_lens"
        const val KEY_CLARITY = "glass_liquid_nav_clarity"
        const val KEY_LENS_STRENGTH = "glass_liquid_nav_lens_strength"
        const val KEY_FLUIDITY = "glass_liquid_nav_fluidity"
        const val KEY_RIM = "glass_liquid_nav_rim"
        // LG-NAV-003：更多调优与新特性
        const val KEY_TINT = "glass_liquid_nav_tint"
        const val KEY_DROP_SIZE = "glass_liquid_nav_drop_size"
        const val KEY_MAGNIFY = "glass_liquid_nav_magnify"
        const val KEY_IMPACT = "glass_liquid_nav_impact"
        const val KEY_LABEL_MODE = "glass_liquid_nav_label_mode"
        const val KEY_HAPTICS = "glass_liquid_nav_haptics"
    }
}
