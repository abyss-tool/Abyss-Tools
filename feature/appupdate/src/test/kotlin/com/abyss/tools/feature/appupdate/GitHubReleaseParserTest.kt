package com.abyss.tools.feature.appupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GitHub Releases API 响应解析契约（夹具内嵌：字段形态取自 GitHub REST API 文档的
 * `GET /repos/{owner}/{repo}/releases/latest` 响应示例，另加本功能关心的 digest 字段）。
 */
class GitHubReleaseParserTest {

    private val fullRelease = """
        {
          "url": "https://api.github.com/repos/ImranR98/Obtainium/releases/201",
          "html_url": "https://github.com/ImranR98/Obtainium/releases/tag/v1.0.0",
          "tag_name": "v1.0.0",
          "target_commitish": "main",
          "name": "Obtainium 1.0.0",
          "draft": false,
          "prerelease": false,
          "created_at": "2026-12-20T09:00:00Z",
          "published_at": "2026-12-20T10:11:12Z",
          "body": "## 更新内容\r\n- 修复若干问题\r\n- 新增特性",
          "author": { "login": "ImranR98", "id": 1, "type": "User" },
          "assets": [
            {
              "url": "https://api.github.com/repos/ImranR98/Obtainium/releases/assets/1",
              "id": 1,
              "name": "app-arm64-v8a-release.apk",
              "label": null,
              "uploader": { "login": "ImranR98", "id": 1 },
              "content_type": "application/vnd.android.package-archive",
              "state": "uploaded",
              "size": 10485760,
              "digest": "sha256:5C3B1F5A0D9E8C7B5C3B1F5A0D9E8C7B5C3B1F5A0D9E8C7B5C3B1F5A0D9E8C7B",
              "download_count": 42,
              "created_at": "2026-12-20T09:30:00Z",
              "updated_at": "2026-12-20T09:30:00Z",
              "browser_download_url": "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/app-arm64-v8a-release.apk"
            },
            {
              "url": "https://api.github.com/repos/ImranR98/Obtainium/releases/assets/2",
              "id": 2,
              "name": "app-universal-release.apk",
              "size": 20971520,
              "digest": null,
              "content_type": "application/vnd.android.package-archive",
              "browser_download_url": "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/app-universal-release.apk"
            },
            {
              "id": 3,
              "name": "sha256sums.txt",
              "size": 128,
              "digest": "sha256:0000000000000000000000000000000000000000000000000000000000000001",
              "browser_download_url": "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/sha256sums.txt"
            }
          ],
          "tarball_url": "https://api.github.com/repos/ImranR98/Obtainium/tarball/v1.0.0",
          "zipball_url": "https://api.github.com/repos/ImranR98/Obtainium/zipball/v1.0.0",
          "reactions": { "total_count": 3 }
        }
    """.trimIndent()

    // ── 正常解析 ──────────────────────────────────────────────────────

    @Test
    fun `解析完整 Release 响应`() {
        val release = GitHubReleaseParser.parse(fullRelease).getOrThrow()

        assertEquals("v1.0.0", release.tagName)
        assertEquals("Obtainium 1.0.0", release.name)
        assertEquals("Obtainium 1.0.0", release.displayName)
        assertEquals("2026-12-20T10:11:12Z", release.publishedAt)
        assertEquals("https://github.com/ImranR98/Obtainium/releases/tag/v1.0.0", release.htmlUrl)
        assertEquals(3, release.assets.size)
        assertEquals("## 更新内容\r\n- 修复若干问题\r\n- 新增特性", release.body)
    }

    @Test
    fun `未知字段一律忽略（前向兼容）`() {
        // GitHub 持续加字段：只要契约字段还在，解析就必须成功
        val release = GitHubReleaseParser.parse(
            """{"tag_name":"v1","html_url":"https://github.com/a/b/releases/tag/v1",
                "assets":[],"brand_new_field":{"nested":[1,2,3]}}""",
        ).getOrThrow()
        assertEquals("v1", release.tagName)
    }

    @Test
    fun `digest 归一为小写十六进制且缺省视为无摘要`() {
        val release = GitHubReleaseParser.parse(fullRelease).getOrThrow()
        assertEquals(
            "5c3b1f5a0d9e8c7b5c3b1f5a0d9e8c7b5c3b1f5a0d9e8c7b5c3b1f5a0d9e8c7b",
            release.assets[0].sha256,
        )
        assertNull(release.assets[1].sha256)
        assertEquals(10485760L, release.assets[0].sizeBytes)
        assertEquals(20971520L, release.assets[1].sizeBytes)
    }

    @Test
    fun `name 与 body 为 null 时保留为空且展示名退回标签`() {
        val release = GitHubReleaseParser.parse(
            """{"tag_name":"v2.0","name":null,"body":null,"html_url":"https://github.com/a/b/releases/tag/v2.0","assets":[]}""",
        ).getOrThrow()
        assertNull(release.name)
        assertNull(release.body)
        assertEquals("v2.0", release.displayName)
    }

    @Test
    fun `展示名遇空白标题退回标签`() {
        val release = GitHubReleaseParser.parse(
            """{"tag_name":"v2.1","name":"   ","html_url":"https://github.com/a/b","assets":[]}""",
        ).getOrThrow()
        assertEquals("v2.1", release.displayName)
    }

    @Test
    fun `空 assets 是合法状态`() {
        val release = GitHubReleaseParser.parse(
            """{"tag_name":"v3.0","html_url":"https://github.com/a/b","assets":[]}""",
        ).getOrThrow()
        assertTrue(release.assets.isEmpty())
    }

    // ── fail-closed：坏输入整份拒绝 ───────────────────────────────────

    @Test
    fun `GitHub 错误响应体因缺少 tag_name 被拒绝`() {
        // 限流时 GitHub 返回的就是这种对象：没有 Release 字段，不能被当成「空 Release」
        val result = GitHubReleaseParser.parse(
            """{"message":"API rate limit exceeded for 1.2.3.4.","documentation_url":"https://docs.github.com"}""",
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("tag_name"))
    }

    @Test
    fun `缺少 assets 或 html_url 字段拒绝`() {
        assertTrue(GitHubReleaseParser.parse("""{"tag_name":"v1"}""").isFailure)
        assertTrue(
            GitHubReleaseParser.parse("""{"tag_name":"v1","assets":[]}""").isFailure,
        )
    }

    @Test
    fun `tag_name 或 html_url 为空白拒绝`() {
        assertTrue(
            GitHubReleaseParser.parse("""{"tag_name":"  ","html_url":"https://github.com/a/b","assets":[]}""").isFailure,
        )
        assertTrue(
            GitHubReleaseParser.parse("""{"tag_name":"v1","html_url":"","assets":[]}""").isFailure,
        )
    }

    @Test
    fun `坏 JSON 与非对象顶层与空输入拒绝`() {
        listOf(
            "",
            "   ",
            "not json",
            """{"tag_name":"v1","html_url":"https://github.com/a/b","assets":[]} trailing""",
            """[{"tag_name":"v1"}]""",
            """"just a string"""",
            """{"tag_name":123,"html_url":"https://github.com/a/b","assets":[]}""",
            """{"tag_name":"v1","html_url":"https://github.com/a/b","assets":{}}""",
            """{"tag_name":"v1","html_url":"https://github.com/a/b","assets":[{"name":"a.apk","size":"big","browser_download_url":"https://x"}]}""",
        ).forEach { raw ->
            val result = GitHubReleaseParser.parse(raw)
            assertTrue("应被拒绝：$raw", result.isFailure)
        }
    }

    @Test
    fun `资产缺少名称或下载地址时整份拒绝`() {
        listOf(
            """{"tag_name":"v1","html_url":"https://github.com/a/b","assets":[{"name":"","size":1,"browser_download_url":"https://x"}]}""",
            """{"tag_name":"v1","html_url":"https://github.com/a/b","assets":[{"name":"a.apk","size":1,"browser_download_url":""}]}""",
            """{"tag_name":"v1","html_url":"https://github.com/a/b","assets":[{"name":"a.apk","size":1}]}""",
            """{"tag_name":"v1","html_url":"https://github.com/a/b","assets":[{"size":1,"browser_download_url":"https://x"}]}""",
        ).forEach { raw ->
            assertTrue("应被拒绝：$raw", GitHubReleaseParser.parse(raw).isFailure)
        }
    }

    @Test
    fun `digest 不是 sha256 形态时拒绝`() {
        listOf(
            "sha512:" + "a".repeat(128),
            "md5:" + "a".repeat(32),
            "sha256:" + "a".repeat(63),
            "sha256:" + "g".repeat(64),
            "a".repeat(64),
            "",
        ).forEach { digest ->
            val raw = """{"tag_name":"v1","html_url":"https://github.com/a/b",
                "assets":[{"name":"a.apk","size":1,"digest":"$digest","browser_download_url":"https://x"}]}"""
            val result = GitHubReleaseParser.parse(raw)
            assertTrue("应被拒绝：$digest", result.isFailure)
        }
    }

    @Test
    fun `拒绝原因是人话而非异常类名`() {
        val error = GitHubReleaseParser.parse("""[1,2]""").exceptionOrNull()!!.message!!
        assertTrue(error, error.contains("Release 数据") || error.contains("合法"))
    }

    // ── 展示辅助 ──────────────────────────────────────────────────────

    @Test
    fun `更新说明换行归一并按上限截断`() {
        assertEquals("a\nb", GitHubReleaseParser.shortenBody("a\r\nb"))
        assertEquals("", GitHubReleaseParser.shortenBody(null))
        assertEquals("", GitHubReleaseParser.shortenBody("   "))
        val long = "x".repeat(500)
        val shortened = GitHubReleaseParser.shortenBody(long, maxChars = 100)
        assertEquals(101, shortened.length)
        assertTrue(shortened.endsWith("…"))
        assertEquals("短文本", GitHubReleaseParser.shortenBody("短文本", maxChars = 100))
    }

    @Test
    fun `发布时间按 ISO 解析，解析不了时原样返回`() {
        assertEquals("2026-12-20", GitHubReleaseParser.formatPublishedAt("2026-12-20T10:11:12Z").take(10))
        assertEquals("", GitHubReleaseParser.formatPublishedAt(null))
        assertEquals("", GitHubReleaseParser.formatPublishedAt("  "))
        assertEquals("昨天", GitHubReleaseParser.formatPublishedAt("昨天"))
    }
}
