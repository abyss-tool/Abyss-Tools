package com.abyss.tools.feature.appupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleasePolicyTest {

    private val source = SourceRef.parse("ImranR98/Obtainium").getOrThrow()

    // ── API 地址 ──────────────────────────────────────────────────────

    @Test
    fun `拼接 releases latest 的 API 地址`() {
        assertEquals(
            "https://api.github.com/repos/ImranR98/Obtainium/releases/latest",
            GitHubReleasePolicy.latestReleaseApiUrl(source),
        )
    }

    @Test
    fun `从 API 地址解析出仓库且主机大小写无关`() {
        assertEquals(
            source,
            GitHubReleasePolicy.repoOfApiUrl("https://api.github.com/repos/ImranR98/Obtainium/releases/latest"),
        )
        assertEquals(
            source.key,
            GitHubReleasePolicy.repoOfApiUrl("https://API.GitHub.com/repos/imranr98/obtainium/releases/latest")!!.key,
        )
    }

    @Test
    fun `非 API 主机或不合规路径解析不出仓库`() {
        listOf(
            "https://github.com/repos/ImranR98/Obtainium/releases/latest",
            "https://api.github.com.evil.com/repos/ImranR98/Obtainium/releases/latest",
            "http://api.github.com/repos/ImranR98/Obtainium/releases/latest",
            "https://api.github.com/repos/ImranR98/Obtainium/releases", // 少了 latest
            "https://api.github.com/repos/ImranR98/Obtainium/releases/latest/extra", // 多了后缀
            "https://api.github.com/repos/ImranR98/Obtainium/releases/latest?x=1", // 带查询串
            "https://api.github.com/repos/ImranR98/releases/latest", // 少了 repo
            "https://api.github.com/repos/bad owner/repo/releases/latest", // owner 非法
            "https://user@api.github.com/repos/a/b/releases/latest", // 带用户信息
            "https://api.github.com:8443/repos/a/b/releases/latest", // 带端口
            "not a url",
            "",
        ).forEach { url ->
            assertNull("应解析不出仓库：$url", GitHubReleasePolicy.repoOfApiUrl(url))
        }
    }

    // ── 资产地址：仓库归属硬校验 ──────────────────────────────────────

    @Test
    fun `本仓库 releases download 路径下的资产地址合规`() {
        assertNull(
            GitHubReleasePolicy.assetUrlProblem(
                "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/app-arm64-v8a.apk",
                source.owner,
                source.repo,
            ),
        )
        // 仓库段大小写无关（GitHub 的仓库路径不区分大小写）
        assertNull(
            GitHubReleasePolicy.assetUrlProblem(
                "https://github.com/imranr98/obtainium/releases/download/v1.0.0/app%20universal.apk",
                source.owner,
                source.repo,
            ),
        )
    }

    @Test
    fun `不属于本仓库的资产地址被拒绝`() {
        listOf(
            // 另一个仓库的同名资产（域级白名单会放过，归属校验必须拦）
            "https://github.com/evil/Obtainium/releases/download/v1.0.0/app.apk",
            "https://github.com/ImranR98/Obtainium-evil/releases/download/v1.0.0/app.apk",
            "https://github.com/ImranR98/Obtainium/archive/refs/tags/v1.0.0.zip",
            "https://github.com/ImranR98/Obtainium/releases/tag/v1.0.0",
            // 非 https / 非 github.com 初始域（CDN 域只能作为重定向落点）
            "http://github.com/ImranR98/Obtainium/releases/download/v1.0.0/app.apk",
            "https://objects.githubusercontent.com/github-production-release-asset/1",
            "https://release-assets.githubusercontent.com/github-production-release-asset/1",
            "https://evil.example.com/ImranR98/Obtainium/releases/download/v1.0.0/app.apk",
            // 仿冒主机
            "https://github.com.evil.com/ImranR98/Obtainium/releases/download/v1.0.0/app.apk",
            "https://evil@github.com/ImranR98/Obtainium/releases/download/v1.0.0/app.apk",
            // 前缀拼接陷阱：`Obtainium` 之后紧跟字符，不是路径段边界
            "https://github.com/ImranR98/ObtainiumX/releases/download/v1.0.0/app.apk",
            "not a url",
            "",
        ).forEach { url ->
            assertTrue("应被拒绝：$url", GitHubReleasePolicy.assetUrlProblem(url, source.owner, source.repo) != null)
        }
    }

    @Test
    fun `资产地址前缀之后的路径段不得用于穿越`() {
        listOf(
            // 明文 .. 段：服务端归一化后会落到别的仓库路径
            "https://github.com/ImranR98/Obtainium/releases/download/../../evil/x.apk",
            "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/../../evil/x.apk",
            "https://github.com/ImranR98/Obtainium/releases/download/./v1.0.0/app.apk",
            // 百分号编码的斜杠与点：解码后同样构成穿越
            "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/..%2F..%2Fevil%2Fx.apk",
            "https://github.com/ImranR98/Obtainium/releases/download/%2e%2e/%2e%2e/evil/x.apk",
            // 空段、反斜杠、只有前缀没有文件名
            "https://github.com/ImranR98/Obtainium/releases/download//app.apk",
            "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/..\\evil.apk",
            "https://github.com/ImranR98/Obtainium/releases/download/",
            "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0",
        ).forEach { url ->
            assertTrue("应被拒绝：$url", GitHubReleasePolicy.assetUrlProblem(url, source.owner, source.repo) != null)
        }
        // tag 本身含斜杠是合法形态
        assertNull(
            GitHubReleasePolicy.assetUrlProblem(
                "https://github.com/ImranR98/Obtainium/releases/download/release/v1.0.0/app.apk",
                source.owner,
                source.repo,
            ),
        )
    }

    @Test
    fun `资产地址拒绝原因是人话`() {
        val problem = GitHubReleasePolicy.assetUrlProblem(
            "https://github.com/evil/Obtainium/releases/download/v1.0.0/app.apk",
            source.owner,
            source.repo,
        )
        assertTrue(problem!!, problem.contains("不属于本仓库"))
    }

    // ── 重定向落点 ────────────────────────────────────────────────────

    @Test
    fun `重定向落点只认 Release 资产三域`() {
        listOf(
            "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/app.apk",
            "https://objects.githubusercontent.com/github-production-release-asset-1/uuid?X-Amz-Signature=abc",
            "https://release-assets.githubusercontent.com/github-production-release-asset-1/uuid",
            "https://RELEASE-ASSETS.GITHUBUSERCONTENT.COM/x",
        ).forEach { url ->
            assertNull("应放行：$url", GitHubReleasePolicy.redirectProblem(url))
        }
        listOf(
            // 拉取域白名单里的其它域也不是资产落点（安装器口径比全局白名单更窄）
            "https://raw.githubusercontent.com/a/b/main/x.apk",
            "https://api.github.com/repos/a/b/releases/assets/1",
            "http://github.com/x",
            "https://evil.example.com/x",
            "https://github.com.evil.com/x",
            "https://user@github.com/x",
            "not a url",
            "",
        ).forEach { url ->
            assertTrue("应被拒绝：$url", GitHubReleasePolicy.redirectProblem(url) != null)
        }
    }

    @Test
    fun `发布页地址只认 GitHub 网页主机`() {
        assertTrue(GitHubReleasePolicy.isReleasePageUrl("https://github.com/ImranR98/Obtainium/releases/tag/v1.0.0"))
        assertFalse(GitHubReleasePolicy.isReleasePageUrl("https://api.github.com/repos/a/b/releases/1"))
        assertFalse(GitHubReleasePolicy.isReleasePageUrl("market://details?id=com.example"))
        assertFalse(GitHubReleasePolicy.isReleasePageUrl("intent://evil/#Intent;end"))
        assertFalse(GitHubReleasePolicy.isReleasePageUrl("http://github.com/a/b"))
        assertFalse(GitHubReleasePolicy.isReleasePageUrl("https://github.com.evil.com/a/b"))
        assertFalse(GitHubReleasePolicy.isReleasePageUrl(""))
    }
}
