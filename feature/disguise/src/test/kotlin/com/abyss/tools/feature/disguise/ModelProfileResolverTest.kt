package com.abyss.tools.feature.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-SBX-001（B4）· 自定义档案拼装（[ModelProfileResolver.custom]）的纯函数契约。
 *
 * 页面「下发自定义档案」与 Provider 查询共用这条规则：型号为空 = 无自定义档案；
 * 品牌 / 指纹缺省有确定的占位值；拼出来的档案必须能走通深度层字段表（无空值），
 * 否则会在目标进程里被 apply 拒绝。
 */
class ModelProfileResolverTest {

    @Test
    fun `型号为空 → 无自定义档案`() {
        assertNull(ModelProfileResolver.custom(model = "", brand = "google", fingerprint = "x"))
        assertNull(ModelProfileResolver.custom(model = "   ", brand = "", fingerprint = ""))
    }

    @Test
    fun `三件齐全 → 原样拼装并去首尾空白`() {
        val profile = ModelProfileResolver.custom(" Pixel 10 Pro ", " google ", " google/x/x:16/A/B:user/release-keys ")
            ?: error("应产出档案")
        assertEquals(ModelProfileResolver.CUSTOM_ID, profile.id)
        assertEquals("Pixel 10 Pro", profile.model)
        assertEquals("Pixel 10 Pro", profile.name)
        assertEquals("google", profile.brand)
        assertEquals("google", profile.manufacturer)
        assertEquals("google/x/x:16/A/B:user/release-keys", profile.fingerprint)
        assertEquals("custom", profile.device)
        assertEquals("custom", profile.product)
    }

    @Test
    fun `品牌与指纹缺省 → 占位值而非空串`() {
        val profile = ModelProfileResolver.custom(model = "My Phone", brand = "", fingerprint = "")
            ?: error("应产出档案")
        assertEquals("custom", profile.brand)
        assertEquals(ModelProfileResolver.DEFAULT_CUSTOM_FINGERPRINT, profile.fingerprint)
    }

    @Test
    fun `自定义档案深度层字段表无空值`() {
        val profile = ModelProfileResolver.custom("My Phone", "", "") ?: error("应产出档案")
        val map = BuildFieldOverride.fieldMap(profile, deep = true)
        assertEquals(14, map.size)
        map.forEach { (key, value) -> assertTrue("$key 不应为空", value.isNotBlank()) }
    }
}
