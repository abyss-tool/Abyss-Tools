package com.abyss.tools.feature.appupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceRefTest {

    // ── 解析与规范化 ──────────────────────────────────────────────────

    @Test
    fun `解析 owner 与 repo 两段形态`() {
        val ref = SourceRef.parse("abyss-tool/Abyss-Tools").getOrThrow()
        assertEquals("abyss-tool", ref.owner)
        assertEquals("Abyss-Tools", ref.repo)
        assertEquals("abyss-tool/Abyss-Tools", ref.slug)
    }

    @Test
    fun `解析带 https 前缀与 git 后缀的完整地址`() {
        val ref = SourceRef.parse(" https://GitHub.com/ImranR98/Obtainium.git/ ").getOrThrow()
        assertEquals("ImranR98", ref.owner)
        assertEquals("Obtainium", ref.repo)
    }

    @Test
    fun `解析无协议的主机前缀形态`() {
        val ref = SourceRef.parse("www.github.com/owner/repo").getOrThrow()
        assertEquals("owner", ref.owner)
        assertEquals("repo", ref.repo)
    }

    @Test
    fun `忽略更深的路径段与查询串`() {
        val ref = SourceRef.parse("https://github.com/owner/repo/releases/tag/v1.0?tab=readme#top")
            .getOrThrow()
        assertEquals("owner", ref.owner)
        assertEquals("repo", ref.repo)
    }

    @Test
    fun `保留输入大小写且身份键大小写无关`() {
        val upper = SourceRef.parse("Foo/Bar").getOrThrow()
        val lower = SourceRef.parse("foo/bar").getOrThrow()
        assertEquals("Foo/Bar", upper.slug)
        assertEquals(upper.key, lower.key)
    }

    // ── 拒绝面（fail-closed）──────────────────────────────────────────

    @Test
    fun `拒绝非 GitHub 主机与 http 明文与 ssh 形态`() {
        listOf(
            "https://gitlab.com/owner/repo",
            "http://github.com/owner/repo",
            "git@github.com:owner/repo.git",
            "https://github.com.evil.com/owner/repo",
            "ftp://github.com/owner/repo",
        ).forEach { input ->
            assertTrue("应被拒绝：$input", SourceRef.parse(input).isFailure)
        }
    }

    @Test
    fun `拒绝空输入与缺少段的输入`() {
        listOf("", "   ", "owner", "https://github.com/owner").forEach { input ->
            assertTrue("应被拒绝：$input", SourceRef.parse(input).isFailure)
        }
    }

    @Test
    fun `拒绝非法字符与路径穿越片段`() {
        listOf(
            "../etc",
            "owner/../../etc",
            "owner/re po",
            "owner/re|po",
            "owner/re\$po",
            "owner/repo;rm",
            "owner/rep(o",
        ).forEach { input ->
            assertTrue("应被拒绝：$input", SourceRef.parse(input).isFailure)
        }
    }

    @Test
    fun `拒绝违反 GitHub 命名规则的 owner 与 repo`() {
        listOf(
            "-owner/repo", // 连字符开头
            "owner-/repo", // 连字符结尾
            "ow--ner/repo", // 连续连字符
            "a".repeat(40) + "/repo", // owner 超过 39
            "owner/.repo", // repo 以点开头
            "owner/repo.", // repo 以点结尾
            "owner/-repo",
            "owner/" + "r".repeat(101), // repo 超过 100
        ).forEach { input ->
            assertTrue("应被拒绝：$input", SourceRef.parse(input).isFailure)
        }
    }

    @Test
    fun `单个字符的 owner 与 repo 合法`() {
        val ref = SourceRef.parse("a/b").getOrThrow()
        assertEquals("a", ref.owner)
        assertEquals("b", ref.repo)
    }

    @Test
    fun `拒绝原因为人话而非异常类名`() {
        val error = SourceRef.parse("owner/../../etc").exceptionOrNull()!!.message!!
        assertTrue(error, error.contains("形态不合法"))
    }

    // ── 包名白名单 ────────────────────────────────────────────────────

    @Test
    fun `包名白名单只放行标准包名形态`() {
        listOf(
            "com.example.app",
            "com.abyss.tools",
            "org.mozilla.firefox_beta_2",
            "cn.x.y",
        ).forEach { assertTrue("应放行：$it", SourceRef.isValidPackageName(it)) }
        listOf(
            "com.example.app;rm -rf", // shell 元字符
            "https://evil.example", // 冒号与斜杠
            "single", // 没有分段
            ".com.example", // 以点开头
            "com..example", // 空段
            "com.1example", // 段以数字开头
            "com.example.app/../x", // 路径穿越
            "",
        ).forEach { assertFalse("应拒绝：$it", SourceRef.isValidPackageName(it)) }
    }
}
