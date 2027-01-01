package com.abyss.tools.feature.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-SBX-001（B2）· [BuildFieldOverride.fieldMap] 的纯函数契约。
 *
 * 反射写入本身（apply / snapshot / restore）需要真实的 android.os.Build，由
 * app/androidTest 的 BuildFieldOverrideInstrumentedTest 在 CI 模拟器上证明；
 * 这里只钉「档案 → 字段表」这层映射：键集固定、值与档案逐项对应、永不产出
 * VERSION.SDK_INT。
 */
class BuildFieldOverrideTest {

    private val profile = DeviceProfiles.byId("pixel-9-pro")
        ?: error("预置档案 pixel-9-pro 缺失（DeviceProfiles 被改动？）")

    @Test
    fun `标准层恰好 6 个键且顺序固定`() {
        val keys = BuildFieldOverride.fieldMap(profile, deep = false).keys.toList()
        assertEquals(
            listOf("BRAND", "MANUFACTURER", "MODEL", "DEVICE", "PRODUCT", "FINGERPRINT"),
            keys,
        )
        assertEquals(BuildFieldOverride.STANDARD_FIELDS, keys)
    }

    @Test
    fun `标准层取值与档案逐项对应`() {
        val map = BuildFieldOverride.fieldMap(profile, deep = false)
        assertEquals("google", map["BRAND"])
        assertEquals("Google", map["MANUFACTURER"])
        assertEquals("Pixel 9 Pro", map["MODEL"])
        assertEquals("tokay", map["DEVICE"])
        assertEquals("tokay", map["PRODUCT"])
        assertEquals(profile.fingerprint, map["FINGERPRINT"])
    }

    @Test
    fun `深度层恰好 14 个键 = 标准 6 + 追加 8`() {
        val map = BuildFieldOverride.fieldMap(profile, deep = true)
        assertEquals(14, map.size)
        assertEquals(BuildFieldOverride.ALL_FIELDS, map.keys.toList())
        assertEquals(BuildFieldOverride.STANDARD_FIELDS + BuildFieldOverride.DEEP_EXTRA_FIELDS, map.keys.toList())
    }

    @Test
    fun `深度层追加字段取值与档案逐项对应`() {
        val map = BuildFieldOverride.fieldMap(profile, deep = true)
        assertEquals(profile.hardware, map["HARDWARE"])
        assertEquals(profile.board, map["BOARD"])
        assertEquals(profile.bootloader, map["BOOTLOADER"])
        assertEquals(profile.buildId, map["ID"])
        assertEquals(profile.tags, map["TAGS"])
        assertEquals(profile.display.ifBlank { profile.buildId }, map["DISPLAY"])
        // 指纹第 5 段「12838999:user」→ 只取冒号前的真实增量版本号
        assertEquals("12838999", map["VERSION.INCREMENTAL"])
        assertEquals(profile.versionIncremental.substringBefore(':'), map["VERSION.INCREMENTAL"])
        assertEquals(profile.androidRelease, map["VERSION.RELEASE"])
        assertEquals("15", map["VERSION.RELEASE"])
    }

    @Test
    fun `深度层是标准层的超集（不丢核心字段）`() {
        val standard = BuildFieldOverride.fieldMap(profile, deep = false)
        val deep = BuildFieldOverride.fieldMap(profile, deep = true)
        standard.forEach { (key, value) -> assertEquals("$key 在深度层应保持同值", value, deep[key]) }
    }

    @Test
    fun `任何档位都不含 VERSION.SDK_INT`() {
        val standardKeys = BuildFieldOverride.fieldMap(profile, deep = false).keys
        val deepKeys = BuildFieldOverride.fieldMap(profile, deep = true).keys
        assertFalse(standardKeys.contains(BuildFieldOverride.FORBIDDEN_SDK_INT))
        assertFalse(deepKeys.contains(BuildFieldOverride.FORBIDDEN_SDK_INT))
        assertFalse(BuildFieldOverride.ALL_FIELDS.contains(BuildFieldOverride.FORBIDDEN_SDK_INT))
        assertFalse(deepKeys.any { it.contains("SDK") })
    }

    @Test
    fun `26 款预置档案在深度层下全部无空值（apply 会拒绝空值，下发前在此兜底）`() {
        assertEquals(26, DeviceProfiles.presets.size)
        DeviceProfiles.presets.forEach { preset ->
            val map = BuildFieldOverride.fieldMap(preset, deep = true)
            assertEquals("${preset.id} 深度层应为 14 键", 14, map.size)
            map.forEach { (key, value) ->
                assertTrue("${preset.id}.$key 不应为空（会被 apply 拒绝）", value.isNotBlank())
            }
        }
    }
}
