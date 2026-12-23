package com.abyss.tools.feature.appupdate

import com.abyss.tools.core.update.Digests
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 传输层契约（假连接注入，零网络）：白名单逐跳生效、限流人话、下载校验与残留清理。
 */
class GitHubReleaseApiTest {

    @get:Rule
    val temp = TemporaryFolder()

    private class FakeResponse(
        val code: Int,
        val headers: Map<String, String> = emptyMap(),
        val body: ByteArray = ByteArray(0),
    )

    /** 按 URL 精确路由的假服务端，并记录每一个被请求过的地址。 */
    private class FakeServer {
        val requested = mutableListOf<String>()
        val routes = mutableMapOf<String, FakeResponse>()

        fun route(url: String, response: FakeResponse) {
            routes[url] = response
        }

        val factory = ConnectionFactory { url ->
            requested += url.toString()
            val response = routes[url.toString()]
                ?: throw IOException("测试未登记的地址被请求：$url")
            FakeConnection(url, response)
        }
    }

    private class FakeConnection(
        url: URL,
        private val response: FakeResponse,
    ) : HttpURLConnection(url) {
        val requestHeaders = mutableMapOf<String, String>()
        var disconnected = false

        override fun connect() = Unit

        override fun disconnect() {
            disconnected = true
        }

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int = response.code

        override fun getHeaderField(name: String): String? =
            response.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

        override fun getInputStream(): InputStream = ByteArrayInputStream(response.body)

        override fun getErrorStream(): InputStream = ByteArrayInputStream(response.body)

        override fun setRequestProperty(key: String, value: String) {
            requestHeaders[key] = value
        }
    }

    private val source = SourceRef.parse("ImranR98/Obtainium").getOrThrow()
    private val api = "https://api.github.com/repos/ImranR98/Obtainium/releases/latest"

    private fun releaseJson(tag: String = "v1.0.0") =
        """{"tag_name":"$tag","name":"Release $tag","html_url":"https://github.com/ImranR98/Obtainium/releases/tag/$tag",
            "body":"notes","assets":[{"name":"app-arm64-v8a.apk","size":3,
            "digest":"sha256:${Digests.sha256("apk".toByteArray())}",
            "browser_download_url":"https://github.com/ImranR98/Obtainium/releases/download/$tag/app-arm64-v8a.apk"}]}"""

    // ── 拉取 Release ──────────────────────────────────────────────────

    @Test
    fun `拉取最新 Release 并携带规定的请求头`() {
        val server = FakeServer()
        server.route(api, FakeResponse(200, body = releaseJson().toByteArray()))

        val fetched = GitHubReleaseApi(server.factory).fetchLatestRelease(source)

        assertEquals(source, fetched.source)
        assertEquals("v1.0.0", fetched.release.tagName)
        assertEquals(1, fetched.release.assets.size)
        assertEquals(listOf(api), server.requested)
    }

    @Test
    fun `请求头不带令牌且使用 GitHub 规定的 Accept 与版本`() {
        val server = FakeServer()
        lateinit var connection: FakeConnection
        val factory = ConnectionFactory { url ->
            FakeConnection(url, FakeResponse(200, body = releaseJson().toByteArray())).also { connection = it }
        }
        val customUserAgent = "Abyss-Tools-Test/9.9.9"

        GitHubReleaseApi(factory, userAgent = customUserAgent).fetchLatestRelease(source)

        assertEquals(customUserAgent, connection.requestHeaders["User-Agent"])
        assertEquals("application/vnd.github+json", connection.requestHeaders["Accept"])
        assertEquals("2022-11-28", connection.requestHeaders["X-GitHub-Api-Version"])
        assertFalse("匿名请求不得携带令牌", connection.requestHeaders.keys.any { it.equals("Authorization", true) })
        assertFalse("重定向必须手动跟随", connection.instanceFollowRedirects)
        assertTrue(connection.disconnected)
    }

    @Test
    fun `仓库改名时跟随 301 并以最终地址锚定仓库`() {
        val server = FakeServer()
        val moved = "https://api.github.com/repos/ImranR98/ObtainiumRenamed/releases/latest"
        server.route(api, FakeResponse(301, headers = mapOf("Location" to moved)))
        server.route(moved, FakeResponse(200, body = releaseJson().toByteArray()))

        val fetched = GitHubReleaseApi(server.factory).fetchLatestRelease(source)

        assertEquals("imranr98/obtainiumrenamed", fetched.source.key)
        assertEquals(listOf(api, moved), server.requested)
    }

    @Test
    fun `API 重定向到白名单外主机时拒绝且不发起请求`() {
        val server = FakeServer()
        server.route(
            api,
            FakeResponse(302, headers = mapOf("Location" to "https://evil.example.com/repos/ImranR98/Obtainium/releases/latest")),
        )

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        assertTrue(error, error.contains("白名单") || error.contains("拒绝"))
        assertEquals("跳转目标一个字节都不能发出", listOf(api), server.requested)
    }

    @Test
    fun `API 重定向到其它已登记域时同样拒绝（收紧口径）`() {
        val server = FakeServer()
        val landing = "https://github.com/ImranR98/Obtainium/releases/latest"
        server.route(api, FakeResponse(302, headers = mapOf("Location" to landing)))

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        assertTrue(error, error.contains("不符合预期形态"))
        assertEquals(listOf(api), server.requested)
    }

    @Test
    fun `重定向次数超过上限时拒绝`() {
        val server = FakeServer()
        val hopA = "https://api.github.com/repos/ImranR98/ObtainiumA/releases/latest"
        val hopB = "https://api.github.com/repos/ImranR98/ObtainiumB/releases/latest"
        server.route(api, FakeResponse(301, headers = mapOf("Location" to hopA)))
        server.route(hopA, FakeResponse(301, headers = mapOf("Location" to hopB)))
        server.route(hopB, FakeResponse(301, headers = mapOf("Location" to hopA)))

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        assertTrue(error, error.contains("重定向超过"))
        // 1 次初始请求 + 最多 5 次跟随
        assertEquals(1 + GitHubReleaseApi.MAX_REDIRECTS, server.requested.size)
    }

    @Test
    fun `限流 403 翻译为人话与恢复时间`() {
        val server = FakeServer()
        val resetAt = Instant.parse("2026-12-20T12:34:56Z").epochSecond
        server.route(
            api,
            FakeResponse(
                403,
                headers = mapOf("X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to resetAt.toString()),
                body = """{"message":"API rate limit exceeded for 1.2.3.4."}""".toByteArray(),
            ),
        )

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        val localTime = DateTimeFormatter.ofPattern("HH:mm")
            .format(Instant.ofEpochSecond(resetAt).atZone(ZoneId.systemDefault()))
        assertTrue(error, error.contains("60 次"))
        assertTrue(error, error.contains(localTime))
    }

    @Test
    fun `429 无恢复时间头时仍提示限流`() {
        val server = FakeServer()
        server.route(api, FakeResponse(429, body = """{"message":"secondary rate limit"}""".toByteArray()))

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        assertTrue(error, error.contains("调用次数已用完"))
        assertTrue(error, error.contains("稍后重试"))
    }

    @Test
    fun `非限流的 403 带上状态码与远端说明`() {
        val server = FakeServer()
        server.route(
            api,
            FakeResponse(403, headers = mapOf("X-RateLimit-Remaining" to "57"), body = """{"message":"Resource not accessible"}""".toByteArray()),
        )

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        assertTrue(error, error.contains("HTTP 403"))
        assertTrue(error, error.contains("Resource not accessible"))
    }

    @Test
    fun `404 与 5xx 给出人话原因`() {
        val server = FakeServer()
        server.route(api, FakeResponse(404, body = """{"message":"Not Found"}""".toByteArray()))
        val notFound = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }
        assertTrue(notFound, notFound.contains("仓库不存在") || notFound.contains("还没有发布过 Release"))

        server.route(api, FakeResponse(503))
        val unavailable = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }
        assertTrue(unavailable, unavailable.contains("暂时不可用"))
    }

    @Test
    fun `响应不是 Release 数据时拒绝`() {
        val server = FakeServer()
        server.route(api, FakeResponse(200, body = """{"message":"boom"}""".toByteArray()))

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        assertTrue(error, error.contains("tag_name"))
    }

    @Test
    fun `响应体超过上限时拒绝`() {
        val server = FakeServer()
        server.route(api, FakeResponse(200, body = ByteArray(GitHubReleaseApi.MAX_METADATA_BYTES + 1)))

        val error = expectApiError { GitHubReleaseApi(server.factory).fetchLatestRelease(source) }

        assertTrue(error, error.contains("上限"))
    }

    // ── 下载资产 ──────────────────────────────────────────────────────

    private val assetUrl = "https://github.com/ImranR98/Obtainium/releases/download/v1.0.0/app-arm64-v8a.apk"
    private val apkBytes = "apk-bytes-for-tests".toByteArray()

    private fun asset(
        size: Long = apkBytes.size.toLong(),
        sha256: String? = Digests.sha256(apkBytes),
        url: String = assetUrl,
    ) = ReleaseAsset(name = "app-arm64-v8a.apk", sizeBytes = size, downloadUrl = url, sha256 = sha256)

    private fun dest(): File = temp.root.resolve("appupdate").resolve("app.apk")

    private fun partOf(dest: File) = File(dest.parentFile!!, dest.name + GitHubReleaseApi.PART_SUFFIX)

    @Test
    fun `下载校验 SHA-256 后落盘并报告进度`() {
        val server = FakeServer()
        server.route(assetUrl, FakeResponse(200, headers = mapOf("Content-Length" to apkBytes.size.toString()), body = apkBytes))
        val dest = dest()
        val progress = mutableListOf<Pair<Long, Long>>()

        GitHubReleaseApi(server.factory).downloadAsset(
            source,
            asset(),
            dest,
            onProgress = { read, total -> progress += read to total },
        )

        assertArrayEquals(apkBytes, dest.readBytes())
        assertFalse(partOf(dest).exists())
        assertEquals(apkBytes.size.toLong() to apkBytes.size.toLong(), progress.last())
    }

    @Test
    fun `跟随到 CDN 落点的重定向可下载`() {
        val server = FakeServer()
        val cdn = "https://release-assets.githubusercontent.com/github-production-release-asset/1/uuid?X-Amz-Signature=abc"
        server.route(assetUrl, FakeResponse(302, headers = mapOf("Location" to cdn)))
        server.route(cdn, FakeResponse(200, body = apkBytes))
        val dest = dest()

        GitHubReleaseApi(server.factory).downloadAsset(source, asset(), dest)

        assertArrayEquals(apkBytes, dest.readBytes())
        assertEquals(listOf(assetUrl, cdn), server.requested)
    }

    @Test
    fun `SHA-256 不符时删除文件并报错`() {
        val server = FakeServer()
        server.route(assetUrl, FakeResponse(200, body = apkBytes))
        val dest = dest()

        val error = expectApiError {
            GitHubReleaseApi(server.factory).downloadAsset(source, asset(sha256 = "0".repeat(64)), dest)
        }

        assertTrue(error, error.contains("SHA-256 校验失败"))
        assertFalse("校验失败不得留下文件", dest.exists())
        assertFalse(partOf(dest).exists())
    }

    @Test
    fun `体量与 GitHub 声明不符时删除文件并报错`() {
        val server = FakeServer()
        server.route(assetUrl, FakeResponse(200, headers = mapOf("Content-Length" to apkBytes.size.toString()), body = apkBytes))
        val dest = dest()

        // 响应头已能判定不符
        expectApiError {
            GitHubReleaseApi(server.factory).downloadAsset(source, asset(size = apkBytes.size + 1L), dest)
        }
        assertFalse(dest.exists())
        assertFalse(partOf(dest).exists())

        // 响应头没有体量：下载完成后按实际字节数判定
        server.route(assetUrl, FakeResponse(200, body = apkBytes))
        val error = expectApiError {
            GitHubReleaseApi(server.factory).downloadAsset(source, asset(size = apkBytes.size + 1L), dest)
        }
        assertTrue(error, error.contains("下载不完整"))
        assertFalse(dest.exists())
        assertFalse(partOf(dest).exists())
    }

    @Test
    fun `资产未提供摘要时不做摘要校验`() {
        val server = FakeServer()
        server.route(assetUrl, FakeResponse(200, body = apkBytes))
        val dest = dest()

        GitHubReleaseApi(server.factory).downloadAsset(source, asset(sha256 = null), dest)

        assertArrayEquals(apkBytes, dest.readBytes())
    }

    @Test
    fun `资产地址不属于本仓库时拒绝且不发起请求`() {
        val server = FakeServer()
        val foreign = "https://github.com/evil/Obtainium/releases/download/v1.0.0/app-arm64-v8a.apk"
        server.route(foreign, FakeResponse(200, body = apkBytes))
        val dest = dest()

        val error = expectApiError {
            GitHubReleaseApi(server.factory).downloadAsset(source, asset(url = foreign), dest)
        }

        assertTrue(error, error.contains("不属于本仓库"))
        assertTrue("不合规地址不得发出请求", server.requested.isEmpty())
        assertFalse(dest.exists())
    }

    @Test
    fun `重定向到白名单外主机时中断下载且不残留文件`() {
        val server = FakeServer()
        server.route(
            assetUrl,
            FakeResponse(302, headers = mapOf("Location" to "https://evil.example.com/payload.apk")),
        )
        val dest = dest()

        val error = expectApiError {
            GitHubReleaseApi(server.factory).downloadAsset(source, asset(), dest)
        }

        assertTrue(error, error.contains("资产域") || error.contains("白名单"))
        assertEquals(listOf(assetUrl), server.requested)
        assertFalse(dest.exists())
        assertFalse(partOf(dest).exists())
    }

    @Test
    fun `取消钩子中断下载且不残留文件`() {
        val server = FakeServer()
        server.route(assetUrl, FakeResponse(200, body = apkBytes))
        val dest = dest()

        try {
            GitHubReleaseApi(server.factory).downloadAsset(source, asset(), dest, isCancelled = { true })
            fail("应抛出中断异常")
        } catch (expected: InterruptedIOException) {
            // 取消语义成立
        }

        assertFalse(dest.exists())
        assertFalse(partOf(dest).exists())
    }

    @Test
    fun `重新下载会覆盖上次的残留文件`() {
        val server = FakeServer()
        server.route(assetUrl, FakeResponse(200, body = apkBytes))
        val dest = dest()
        dest.parentFile?.mkdirs()
        partOf(dest).writeBytes("stale".toByteArray())

        GitHubReleaseApi(server.factory).downloadAsset(source, asset(), dest)

        assertArrayEquals(apkBytes, dest.readBytes())
    }

    @Test
    fun `下载响应带错误状态时翻译为人话`() {
        val server = FakeServer()
        server.route(assetUrl, FakeResponse(404, body = """{"message":"Not Found"}""".toByteArray()))
        val dest = dest()

        val error = expectApiError {
            GitHubReleaseApi(server.factory).downloadAsset(source, asset(), dest)
        }

        assertTrue(error, error.contains("HTTP 404"))
        assertFalse(dest.exists())
    }

    private fun expectApiError(block: () -> Unit): String {
        try {
            block()
            fail("应抛出 GitHubApiException")
        } catch (e: GitHubApiException) {
            return e.message.orEmpty()
        }
        throw AssertionError("unreachable")
    }
}
