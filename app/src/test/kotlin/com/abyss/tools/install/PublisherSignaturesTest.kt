package com.abyss.tools.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 发布者指纹常量的形态守卫（SEC-001 · 插件发布指纹集合）。
 *
 * 常量是信任锚的根：一枚坏值（长度 / 字符集不对）会让所有插件被拒，一枚多余的值会把
 * 信任面悄悄放大。这里只钉形态与「宿主自更新密钥 ≠ 插件发布密钥」这条边界。
 */
class PublisherSignaturesTest {

    private val colonHex64 = Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){31}$")

    @Test
    fun `宿主自更新指纹与插件发布指纹均为 64 字节冒号分隔大写十六进制`() {
        assertTrue(PublisherSignatures.PINNED_SHA256, colonHex64.matches(PublisherSignatures.PINNED_SHA256))
        assertTrue(PublisherSignatures.PLUGIN_SIGNERS_SHA256.isNotEmpty())
        PublisherSignatures.PLUGIN_SIGNERS_SHA256.forEach {
            assertTrue("插件发布指纹形态非法 → $it", colonHex64.matches(it))
        }
        // 同一枚指纹登记两次没有意义，只会让人误以为有两把密钥
        assertEquals(PublisherSignatures.PLUGIN_SIGNERS_SHA256.size, PublisherSignatures.PLUGIN_SIGNERS_SHA256.toSet().size)
    }

    @Test
    fun `插件发布指纹不能通过宿主自更新校验`() {
        PublisherSignatures.PLUGIN_SIGNERS_SHA256.forEach {
            assertFalse("插件发布密钥不得被当成宿主自更新密钥 → $it", PublisherSignatures.matches(it))
        }
    }

    @Test
    fun `matchesPluginSigner 与冒号写法和大小写无关`() {
        PublisherSignatures.PLUGIN_SIGNERS_SHA256.forEach {
            assertTrue(PublisherSignatures.matchesPluginSigner(it))
            assertTrue(PublisherSignatures.matchesPluginSigner(it.replace(":", "").lowercase()))
        }
        assertFalse(PublisherSignatures.matchesPluginSigner("00".repeat(32)))
    }
}
