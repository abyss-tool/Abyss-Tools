package com.abyss.tools.core.linuxruntime

import com.abyss.tools.core.common.SemVer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 调用方信任源测试（N-ENG-012 补测试批次）。
 *
 * 守卫对象：消费方插件信任判定的三级纪律 —— 未登记包名 fail-closed、
 * 已登记但未安装不放行、动态登记（manifest packageName）优先于静态兜底表；
 * 发布者指纹集合的归一口径（trim / 去冒号 / 大写）。
 */
class PackageCallerTrustTest {

    private fun trust(
        fingerprints: Collection<String> = listOf("AA:BB:CC"),
        installed: Map<String, SemVer> = emptyMap(),
        dynamic: Map<String, String> = emptyMap(),
    ) = PackageCallerTrust(
        pluginSignersSha256 = fingerprints,
        installed = { installed },
        installedPackageNames = { dynamic },
    )

    @Test
    fun `未登记包名 —— 一律拒绝（fail-closed，无指纹无插件 id）`() {
        val t = trust(
            installed = mapOf("abyss-plugin-app-builder" to SemVer(1, 0, 0)),
        )
        assertFalse(t.isConsumerPlugin("com.unknown.app"))
        assertNull(t.pluginIdOf("com.unknown.app"))
        assertNull(t.publisherFingerprint("com.unknown.app"))
        assertTrue(t.publisherFingerprints("com.unknown.app").isEmpty())
    }

    @Test
    fun `静态兜底表登记但未安装 —— 不放行（登记≠可用）`() {
        val t = trust(installed = emptyMap())
        assertFalse(t.isConsumerPlugin("com.abyss.plugin.appbuilder"))
        // 但身份可识别：包名 → 插件 id 与指纹照常给出（供引导 / 提示）
        assertEquals("abyss-plugin-app-builder", t.pluginIdOf("com.abyss.plugin.appbuilder"))
    }

    @Test
    fun `静态登记且已安装 —— 放行`() {
        val t = trust(
            installed = mapOf("abyss-plugin-app-builder" to SemVer(1, 2, 0)),
        )
        assertTrue(t.isConsumerPlugin("com.abyss.plugin.appbuilder"))
    }

    @Test
    fun `动态登记优先于静态兜底 —— 同包名动态映射胜出`() {
        val t = trust(
            installed = mapOf("abyss-plugin-linux" to SemVer(1, 0, 0)),
            dynamic = mapOf("com.abyss.plugin.appbuilder" to "abyss-plugin-linux"),
        )
        assertEquals("abyss-plugin-linux", t.pluginIdOf("com.abyss.plugin.appbuilder"))
        assertTrue(t.isConsumerPlugin("com.abyss.plugin.appbuilder"))
    }

    @Test
    fun `动态登记的新消费方 —— 无需主壳发版即可入册`() {
        val t = trust(
            installed = mapOf("abyss-plugin-virusguard" to SemVer(1, 0, 0)),
            dynamic = mapOf("com.abyss.plugin.virusguard" to "abyss-plugin-virusguard"),
        )
        assertTrue(t.isConsumerPlugin("com.abyss.plugin.virusguard"))
    }

    @Test
    fun `发布者指纹归一 —— trim 与去冒号大写后入集合`() {
        val t = trust(fingerprints = listOf(" aa:bb:cc ", "DD:EE:FF"))
        val fp = t.publisherFingerprints("com.abyss.plugin.appbuilder")
        assertEquals(setOf("AABBCC", "DDEEFF"), fp)
        assertEquals("AABBCC", t.publisherFingerprint("com.abyss.plugin.appbuilder"))
    }
}
