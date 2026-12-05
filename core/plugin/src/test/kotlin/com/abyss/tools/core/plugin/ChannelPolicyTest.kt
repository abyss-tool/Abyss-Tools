package com.abyss.tools.core.plugin

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PLG-004 FR-001：repo 末段必须**等于**插件 id。
 *
 * 旧实现用 `endsWith`，id 可为他仓末段的子串（例如 id=app-manager 命中
 * `abyss-tool/abyss-plugin-old-app-manager`）—— 同组织内即可把既有 id
 * 挂到别的仓库上。这里固化「逐字相等」，防止退回前缀/后缀匹配。
 */
class ChannelPolicyTest {

    private fun entry(id: String, repo: String): PluginIndexEntry = PluginIndexEntry(
        id = id,
        name = id,
        repo = repo,
        category = "tool",
        version = "1.0.0",
    )

    @Test
    fun `末段与 id 逐字相等时通过`() {
        assertNull(
            ChannelPolicy.validateEntry(entry("abyss-plugin-island", "abyss-tool/abyss-plugin-island")),
        )
    }

    @Test
    fun `id 只是他仓末段子串时拒收`() {
        val reason = ChannelPolicy.validateEntry(
            entry("app-manager", "abyss-tool/abyss-plugin-old-app-manager"),
        )
        assertNotNull("id 为他仓末段子串仍被放行（endsWith 漏洞）", reason)
        assertTrue("拒收理由应指向末段与 id 不符：$reason", reason!!.contains("末段与插件 id 不符"))
    }

    @Test
    fun `末段比 id 多前缀时拒收`() {
        val reason = ChannelPolicy.validateEntry(
            entry("fake-island", "abyss-tool/abyss-plugin-extra-fake-island"),
        )
        assertNotNull(reason)
    }
}