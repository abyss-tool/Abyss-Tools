package com.abyss.tools.feature.appupdate

import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.update.Digests
import com.abyss.tools.core.update.FetchHostPolicy
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** GitHub 请求失败的人话异常：message 直接上屏（限流 / 白名单拒绝 / 校验失败 / 网络）。 */
class GitHubApiException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** 连接工厂：生产走 `URL.openConnection`，单测注入假连接（零网络、零 mock 框架）。 */
fun interface ConnectionFactory {
    @Throws(IOException::class)
    fun open(url: URL): HttpURLConnection
}

@Serializable
private data class GitHubErrorDto(val message: String? = null)

/**
 * GitHub Releases 传输层（纯 JVM，`HttpURLConnection`）。
 *
 * 纪律：
 *  - **每一跳请求前过白名单**：先过仓库既有的 `FetchHostPolicy.check`（拉取域白名单），
 *    再过 [GitHubReleasePolicy] 的收紧口径；重定向手动跟随，绝不把请求发往未登记域；
 *  - 不带令牌（匿名额度每小时 60 次），403 / 429 限流翻译成人话与恢复时间；
 *  - 下载：`.part` 暂存 → 体量核对（Content-Length 与 GitHub 声明的 size）→ SHA-256
 *    强校验（资产带 digest 时，经 `core:update` 的 `Digests` 单一实现）→ 成功才改名；
 *    任何一步失败都删除残留文件，绝不把半份 APK 留成「完整文件」的样子。
 *
 * 阻塞 IO：调用方负责切 IO 线程。
 */
class GitHubReleaseApi(
    private val connections: ConnectionFactory = ConnectionFactory { url ->
        url.openConnection() as HttpURLConnection
    },
    private val userAgent: String = DEFAULT_USER_AGENT,
) {

    /** 一次成功的 `releases/latest` 拉取：`source` 是资产归属锚（见 [GitHubReleasePolicy.repoOfApiUrl]）。 */
    data class FetchedRelease(
        val source: SourceRef,
        val release: GitHubRelease,
    )

    /** 拉取最新 Release（阻塞）。 */
    @Throws(IOException::class)
    fun fetchLatestRelease(source: SourceRef): FetchedRelease =
        withReply(GitHubReleasePolicy.latestReleaseApiUrl(source), ACCEPT_JSON, ::apiHopProblem) { reply ->
            val release = GitHubReleaseParser.parse(reply.bodyText(MAX_METADATA_BYTES)).getOrElse { e ->
                throw GitHubApiException(e.message ?: "Release 数据解析失败", e)
            }
            FetchedRelease(
                source = GitHubReleasePolicy.repoOfApiUrl(reply.url)
                    ?: throw GitHubApiException("GitHub 接口地址在跳转后不符合预期形态，已拒绝"),
                release = release,
            )
        }

    /**
     * 下载资产到 [dest]（阻塞）。返回前已完成体量核对与 SHA-256 强校验（资产带摘要时）。
     *
     * @param onProgress (已接收字节, 总字节)；总字节未知时为 -1
     * @param isCancelled 轮询式取消钩子：返回 true 即中断下载并删除残留文件
     */
    @Throws(IOException::class)
    fun downloadAsset(
        source: SourceRef,
        asset: ReleaseAsset,
        dest: File,
        onProgress: (readBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) {
        GitHubReleasePolicy.assetUrlProblem(asset.downloadUrl, source.owner, source.repo)
            ?.let { throw GitHubApiException(it) }
        if (asset.sizeBytes > MAX_ASSET_BYTES) {
            throw GitHubApiException("资产体量超过 ${MAX_ASSET_BYTES / 1024 / 1024} MB 上限，已拒绝下载")
        }
        dest.parentFile?.mkdirs()
        val part = File(dest.parentFile, dest.name + PART_SUFFIX)
        part.delete()
        try {
            withReply(asset.downloadUrl, ACCEPT_OCTET_STREAM, ::assetHopProblem) { reply ->
                val declared = reply.connection.contentLengthLong
                if (declared > 0 && asset.sizeBytes > 0 && declared != asset.sizeBytes) {
                    throw GitHubApiException(
                        "下载体量（$declared 字节）与 GitHub 声明（${asset.sizeBytes} 字节）不符，已拒绝",
                    )
                }
                val total = if (asset.sizeBytes > 0) asset.sizeBytes else if (declared > 0) declared else -1L
                var received = 0L
                reply.connection.inputStream.use { input ->
                    FileOutputStream(part).use { output ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                        while (true) {
                            if (isCancelled()) throw InterruptedIOException("下载已取消")
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            received += read
                            if (received > MAX_ASSET_BYTES) {
                                throw GitHubApiException("下载体量超过 ${MAX_ASSET_BYTES / 1024 / 1024} MB 上限，已中断")
                            }
                            onProgress(received, total)
                        }
                        output.flush()
                    }
                }
            }
            verifyDownloaded(part, asset)
            moveIntoPlace(part, dest)
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }

    // ── 请求与重定向 ────────────────────────────────────────────────────

    /** 已拿到 2xx 响应的连接；[url] 是跟随重定向后的最终地址。 */
    private class HttpReply(val connection: HttpURLConnection, val url: String)

    private fun <T> withReply(
        initialUrl: String,
        accept: String,
        hopProblem: (String) -> String?,
        block: (HttpReply) -> T,
    ): T {
        val reply = openReply(initialUrl, accept, hopProblem)
        try {
            return block(reply)
        } finally {
            reply.connection.disconnect()
        }
    }

    /** 手动跟随重定向：每一跳请求前先过 [hopProblem]，不合规的地址一个字节都不会发出。 */
    private fun openReply(
        initialUrl: String,
        accept: String,
        hopProblem: (String) -> String?,
    ): HttpReply {
        var current = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            hopProblem(current)?.let { throw GitHubApiException(it) }
            val connection = connections.open(URL(current))
            val reply = try {
                prepare(connection, accept)
                val code = connection.responseCode
                when {
                    code in REDIRECT_CODES -> {
                        val location = connection.getHeaderField("Location")
                        if (location.isNullOrBlank()) {
                            throw GitHubApiException("重定向响应缺少 Location（HTTP $code）")
                        }
                        // 跟随目标交给下一轮循环开头的白名单校验（含跨域 302）
                        current = connection.url.toURI().resolve(location).toString()
                        null
                    }
                    code !in 200..299 -> throw failureOf(connection, code)
                    else -> HttpReply(connection, current)
                }
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
            if (reply != null) return reply
            connection.disconnect()
        }
        throw GitHubApiException("重定向超过 $MAX_REDIRECTS 跳，已拒绝请求")
    }

    private fun prepare(connection: HttpURLConnection, accept: String) {
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        // 重定向自己走一遍白名单，故关闭自动跟随
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", userAgent)
        connection.setRequestProperty("Accept", accept)
        connection.setRequestProperty("X-GitHub-Api-Version", API_VERSION)
    }

    private fun apiHopProblem(url: String): String? {
        fetchHostProblem(url)?.let { return it }
        return if (GitHubReleasePolicy.repoOfApiUrl(url) == null) {
            "GitHub 接口地址不符合预期形态，已拒绝：$url"
        } else {
            null
        }
    }

    private fun assetHopProblem(url: String): String? {
        fetchHostProblem(url)?.let { return it }
        return GitHubReleasePolicy.redirectProblem(url)
    }

    /** 仓库既有拉取域白名单（FetchHostPolicy）：拒绝时返回它的人话原因。 */
    private fun fetchHostProblem(url: String): String? =
        try {
            FetchHostPolicy.check(url)
            null
        } catch (e: IOException) {
            e.message ?: "拉取域不在白名单：$url"
        }

    // ── 错误翻译 ────────────────────────────────────────────────────────

    private fun failureOf(connection: HttpURLConnection, code: Int): GitHubApiException {
        if (code == HTTP_FORBIDDEN || code == HTTP_TOO_MANY_REQUESTS) {
            val exhausted = code == HTTP_TOO_MANY_REQUESTS ||
                connection.getHeaderField("X-RateLimit-Remaining")?.trim() == "0"
            if (exhausted) return GitHubApiException(rateLimitMessage(connection))
        }
        val base = when (code) {
            HTTP_NOT_FOUND -> "仓库不存在、已设为私有，或该仓库还没有发布过 Release"
            in 500..599 -> "GitHub 服务暂时不可用"
            else -> "GitHub 拒绝了请求"
        }
        val remote = remoteMessage(connection)
        return GitHubApiException(
            if (remote == null) "$base（HTTP $code）" else "$base（HTTP $code）：$remote",
        )
    }

    private fun rateLimitMessage(connection: HttpURLConnection): String {
        val reset = connection.getHeaderField("X-RateLimit-Reset")?.trim()?.toLongOrNull()
        val resetAt = reset?.let { TIME_FORMAT.format(Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault())) }
        return if (resetAt == null) {
            "GitHub 接口调用次数已用完（未登录时每小时 60 次），请稍后重试"
        } else {
            "GitHub 接口调用次数已用完（未登录时每小时 60 次），请在 $resetAt 之后重试"
        }
    }

    /** GitHub 错误响应体里的 `message`（截断展示）；读不到或不是 JSON 时返回 null，不影响主错误。 */
    private fun remoteMessage(connection: HttpURLConnection): String? {
        val text = try {
            connection.errorStream?.use { readLimited(it, MAX_ERROR_BYTES).decodeToString() }
        } catch (_e: IOException) {
            null
        } ?: return null
        val message = runCatching { errorJson.decodeFromString<GitHubErrorDto>(text) }
            .getOrNull()
            ?.message
            ?.trim()
            ?.take(MAX_REMOTE_MESSAGE_CHARS)
        return message?.takeIf { it.isNotEmpty() }
    }

    private fun HttpReply.bodyText(maxBytes: Int): String =
        connection.inputStream.use { readLimited(it, maxBytes).decodeToString() }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(DOWNLOAD_BUFFER_BYTES)
        while (true) {
            val read = input.read(chunk)
            if (read == -1) break
            if (buffer.size() + read > maxBytes) {
                throw GitHubApiException("响应体超过 ${maxBytes / 1024} KB 上限，已拒绝")
            }
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    // ── 下载收尾 ────────────────────────────────────────────────────────

    private fun verifyDownloaded(file: File, asset: ReleaseAsset) {
        val actual = file.length()
        if (actual == 0L) throw GitHubApiException("下载内容为空，已拒绝")
        if (asset.sizeBytes > 0 && actual != asset.sizeBytes) {
            throw GitHubApiException(
                "下载不完整（实际 $actual 字节，GitHub 声明 ${asset.sizeBytes} 字节），已删除",
            )
        }
        val expected = asset.sha256 ?: return
        val digest = Digests.sha256(file)
        if (!digest.equals(expected, ignoreCase = true)) {
            throw GitHubApiException(
                "SHA-256 校验失败：下载内容与 GitHub 记录的摘要不一致，已删除" +
                    "（期望 ${expected.take(DIGEST_PREVIEW)}…，实际 ${digest.take(DIGEST_PREVIEW)}…）",
            )
        }
    }

    private fun moveIntoPlace(part: File, dest: File) {
        if (!part.renameTo(dest)) {
            part.copyTo(dest, overwrite = true)
            part.delete()
        }
    }

    companion object {
        /** Release 元数据上限（GitHub 单个 Release 的响应通常在几十 KB 内）。 */
        const val MAX_METADATA_BYTES = 2 * 1024 * 1024

        /** APK 资产上限（与 core:update 的下载上限同量级）。 */
        const val MAX_ASSET_BYTES = 512L * 1024 * 1024

        const val MAX_REDIRECTS = 5
        const val PART_SUFFIX = ".part"

        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
        private const val MAX_ERROR_BYTES = 16 * 1024
        private const val MAX_REMOTE_MESSAGE_CHARS = 120
        private const val DIGEST_PREVIEW = 12
        private const val API_VERSION = "2022-11-28"
        private const val ACCEPT_JSON = "application/vnd.github+json"
        private const val ACCEPT_OCTET_STREAM = "application/octet-stream"
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private val errorJson = Json { ignoreUnknownKeys = true }

        /** 默认 User-Agent：GitHub API 对缺少 UA 的请求直接返回 403。 */
        val DEFAULT_USER_AGENT: String = "Abyss-Tools/${AppInfo.VERSION_NAME}"
    }
}
