package com.abyss.tools.feature.anur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 开发者入口只指向本组织的公开 GitHub 页面，且必须是 https。 */
class AnurDeveloperLinksTest {
    @Test
    fun `全部入口都是本组织仓库的 https 地址`() {
        val all = AnurDeveloperLinks.entries.map { it.second } + listOf(AnurDeveloperLinks.HOST_API, AnurDeveloperLinks.TEMPLATE)
        all.forEach { url ->
            assertTrue("$url 必须是 https", url.startsWith("https://"))
            assertTrue("$url 必须指向 abyss-tool 组织", url.startsWith("https://github.com/abyss-tool/"))
        }
    }

    @Test
    fun `页签入口只有两项且文案不重复`() {
        val labels = AnurDeveloperLinks.entries.map { it.first }
        assertEquals(listOf("写一个模块", "投稿我的模块"), labels)
        assertEquals(labels.size, labels.toSet().size)
    }
}
