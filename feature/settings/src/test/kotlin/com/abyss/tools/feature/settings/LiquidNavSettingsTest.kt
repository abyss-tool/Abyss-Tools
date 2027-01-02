package com.abyss.tools.feature.settings

import android.content.SharedPreferences
import com.abyss.tools.core.designsystem.glass.LiquidContainerStyle
import com.abyss.tools.core.designsystem.glass.LiquidDropStyle
import com.abyss.tools.core.designsystem.glass.LiquidNavDefaults
import com.abyss.tools.core.designsystem.glass.LiquidNavLabelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LG-NAV-002 / LG-NAV-003 · 实验栏设置组（从 SettingsRepository 拆出）契约（纯 JVM，
 * 内存版 SharedPreferences 替身）：默认值 = LiquidNavDefaults 单一默认值源；写入即钳位、
 * 落盘键名沿用 `glass_liquid_nav_*`；未知档位 id fail-closed；恢复默认只动本组、不动整栏开关。
 */
class LiquidNavSettingsTest {

    @Test
    fun defaultsComeFromLiquidNavDefaults() {
        val prefs = InMemoryPrefs()
        val cut = LiquidNavSettings(prefs)
        assertFalse(cut.enabled)
        assertEquals(LiquidNavDefaults.CONTAINER, cut.container)
        assertEquals(LiquidNavDefaults.DROP, cut.drop)
        assertEquals(LiquidNavDefaults.ICON_LENS, cut.iconLens)
        assertEquals(LiquidNavDefaults.CLARITY, cut.clarity, 0f)
        assertEquals(LiquidNavDefaults.ICON_LENS_STRENGTH, cut.lensStrength, 0f)
        assertEquals(LiquidNavDefaults.FLUIDITY, cut.fluidity, 0f)
        assertEquals(LiquidNavDefaults.RIM_GAIN, cut.rim, 0f)
        assertEquals(LiquidNavDefaults.TINT, cut.tint, 0f)
        assertEquals(LiquidNavDefaults.DROP_SIZE, cut.dropSize, 0f)
        assertEquals(LiquidNavDefaults.MAGNIFY, cut.magnify, 0f)
        assertEquals(LiquidNavDefaults.IMPACT, cut.impact, 0f)
        assertEquals(LiquidNavDefaults.LABELS, cut.labelMode)
        assertEquals(LiquidNavDefaults.HAPTICS, cut.haptics)
    }

    @Test
    fun writesClampPersistAndReload() {
        val prefs = InMemoryPrefs()
        val cut = LiquidNavSettings(prefs)
        cut.enabled = true
        cut.container = LiquidContainerStyle.DOCK
        cut.drop = LiquidDropStyle.BEAD
        cut.tint = 7f
        cut.dropSize = -3f
        cut.magnify = 0.4f
        cut.impact = 1f
        cut.labelMode = LiquidNavLabelMode.ICON
        cut.haptics = true
        assertEquals(1f, cut.tint, 0f)
        assertEquals(0f, cut.dropSize, 0f)
        assertEquals(1f, cut.impact, 0f)
        assertEquals("DOCK", prefs.values["glass_liquid_nav_container"])
        assertEquals("ICON", prefs.values["glass_liquid_nav_label_mode"])
        assertEquals(true, prefs.values["glass_liquid_nav_haptics"])
        assertEquals(0.4f, prefs.values["glass_liquid_nav_magnify"])
        val reloaded = LiquidNavSettings(prefs)
        assertTrue(reloaded.enabled)
        assertEquals(LiquidContainerStyle.DOCK, reloaded.container)
        assertEquals(LiquidDropStyle.BEAD, reloaded.drop)
        assertEquals(1f, reloaded.tint, 0f)
        assertEquals(LiquidNavLabelMode.ICON, reloaded.labelMode)
        assertTrue(reloaded.haptics)
        assertEquals(0.4f, reloaded.magnify, 0f)
    }

    @Test
    fun unknownIdsFallBackToDefaults() {
        val prefs = InMemoryPrefs()
        prefs.values["glass_liquid_nav_container"] = "??"
        prefs.values["glass_liquid_nav_drop"] = ""
        prefs.values["glass_liquid_nav_label_mode"] = "nonsense"
        val cut = LiquidNavSettings(prefs)
        assertEquals(LiquidNavDefaults.CONTAINER, cut.container)
        assertEquals(LiquidNavDefaults.DROP, cut.drop)
        assertEquals(LiquidNavDefaults.LABELS, cut.labelMode)
    }

    @Test
    fun resetRestoresDefaultsAndKeepsTheMasterSwitch() {
        val prefs = InMemoryPrefs()
        val cut = LiquidNavSettings(prefs)
        cut.enabled = true
        cut.tint = 1f
        cut.dropSize = 0f
        cut.magnify = 1f
        cut.impact = 0f
        cut.labelMode = LiquidNavLabelMode.ICON
        cut.haptics = true
        cut.clarity = 0f
        cut.reset()
        assertTrue("整栏开关不随恢复默认关闭", cut.enabled)
        assertEquals(LiquidNavDefaults.TINT, cut.tint, 0f)
        assertEquals(LiquidNavDefaults.DROP_SIZE, cut.dropSize, 0f)
        assertEquals(LiquidNavDefaults.MAGNIFY, cut.magnify, 0f)
        assertEquals(LiquidNavDefaults.IMPACT, cut.impact, 0f)
        assertEquals(LiquidNavDefaults.LABELS, cut.labelMode)
        assertEquals(LiquidNavDefaults.HAPTICS, cut.haptics)
        assertEquals(LiquidNavDefaults.CLARITY, cut.clarity, 0f)
    }

    /** 内存版 SharedPreferences（纯 JVM 单测替身；只实现本组用到的读写面）。 */
    private class InMemoryPrefs : SharedPreferences {
        val values = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values

        override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue

        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? Set<*>)?.filterIsInstance<String>()?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor()

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class Editor : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearFirst = false

            private fun put(key: String?, value: Any?): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = put(key, value)
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = put(key, values)
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = put(key, value)
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = put(key, value)
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = put(key, value)
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = put(key, value)
            override fun remove(key: String?): SharedPreferences.Editor = put(key, null)
            override fun clear(): SharedPreferences.Editor = apply { clearFirst = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearFirst) values.clear()
                for ((k, v) in pending) {
                    if (v == null) values.remove(k) else values[k] = v
                }
                pending.clear()
                clearFirst = false
            }
        }
    }
}
