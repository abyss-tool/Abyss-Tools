package com.abyss.tools.core.update

import com.abyss.tools.core.common.MirrorCatalog
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 极简 HTTP 传输抽象：检查更新 / 拉索引 / 下载补丁共用一条通道。
 *
 * 用接口隔离 OkHttp 的原因：单元测试注入 FakeTransport（零网络、零 mock
 * 框架），CI 上不依赖任何外部服务的可用性。
 *
 * N-UPD-004 v3（v0.12.20）· 实验全量下线裁决：分片下载原语
 * （downloadRange）与流式摘要（downloadWithDigest）两接口随实验链
 * 一并移除 —— 传输层恢复 v0.11.49 基线三方法面（get / getBytes /
 * download），下载行为 = 单连接 + `.part` 断点续传 + 原子收尾。
 *
 * N-UPD-006：新增条件 GET 原语 [getBytesConditional]（清单协商缓存，
 * 默认实现忽略 etag —— 行为等同 [getBytes]，只有生产实现
 * [OkHttpTransport] 真正发送 `If-None-Match`）。它是「怎么拿」的原语，
 * 不改变「拿到后必须验签」的纪律。
 */
interface HttpTransport {

    /** 同步 GET 文本（调用方负责切 IO 线程）。 */
    @Throws(IOException::class)
    fun get(url: String): String

    /**
     * 同步 GET 原始字节（N-SEC-001 签名校验使用，避免字符串往返带来的
     * 换行/编码归一化）。默认实现走 [get] 再转 UTF-8 字节；生产实现
     * [OkHttpTransport.getBytes] 直接返回网络字节流。
     */
    @Throws(IOException::class)
    fun getBytes(url: String): ByteArray = get(url).toByteArray(Charsets.UTF_8)

    /**
     * 条件 GET（N-UPD-006）：带 `If-None-Match: <etag>` 请求原始字节。
     * [etag] 为空 = 普通请求。返回码 200 + 字节 + 响应 ETag，或 304（字节为空）。
     *
     * 默认实现不支持协商（恒 200、无 ETag）—— [SignedHttpTransport] 据此
     * 自动退回全量拉取，缓存路径在任何 [HttpTransport] 实现上都不会误用。
     */
    @Throws(IOException::class)
    fun getBytesConditional(url: String, etag: String?): ConditionalGet =
        ConditionalGet(ConditionalGet.HTTP_OK, null, getBytes(url))
    /** 流式下载到文件，onProgress(readBytes, totalBytes)（total 为 -1 时未知）。 */
    @Throws(IOException::class)
    fun download(
        url: String,
        dest: File,
        onProgress: (readBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    )
}

/**
 * 条件 GET 结果（N-UPD-006）。
 * @property code    HTTP 状态码（200 / 304；其它非 2xx 由实现抛 IOException）
 * @property etag    响应 ETag（无则 null —— 无法写入协商缓存）
 * @property body    原始字节（304 时为空数组）
 */
data class ConditionalGet(val code: Int, val etag: String?, val body: ByteArray) {
    val notModified: Boolean get() = code == HTTP_NOT_MODIFIED

    companion object {
        const val HTTP_OK = 200
        const val HTTP_NOT_MODIFIED = 304
    }
}

/**
 * 拉取域白名单（fail-closed，评审 #2）：深渊工具的全部远端资产只来自
 * GitHub 官方域 —— 清单（raw）、Release 页（github.com）与 Release 资产
 * 302 落点（objects / release-assets）。白名单外（含重定向后的最终落点）
 * 一律拒绝：即便索引 / 清单被篡改，也拉不走任意域的载荷。
 *
 * v0.7.0 镜像扩展（不放松信任锚，只扩展通路）：
 *  - [MirrorCatalog.MIRROR_HOSTS] 内的注册镜像域放行，但 PREFIX 形态
 *    必须内嵌合法的 GitHub 白名单 URL（递归校验内层）；
 *  - 镜像只承担「通路」角色：一切资产仍强制 SHA-256 校验（下载管线
 *    fail-closed），镜像被劫持最多表现为下载失败 / 校验不过，不可能
 *    植入被篡改的载荷。
 *
 * N-AUPD-001（侧载应用更新跟踪器）新增登记 `api.github.com`：只用于拉取
 * GitHub Releases 的**元数据**（`/repos/<owner>/<repo>/releases/latest`），
 * 不是资产域 —— Release 资产仍只从 github.com 及其 CDN 落点下载。登记在
 * 此处而非另造白名单，是为了让「运行时 URL 一律过白名单」只有一处事实源
 * （AGENTS.md 模块纪律 4 / ADR-016 §2.1 新域准入）。插件通道的资产域集合
 * （ChannelPolicy.ASSET_HOSTS）不含该主机：插件索引条目没有理由指向 API 主机。
 */
object FetchHostPolicy {

    private val ALLOWED_HOSTS = setOf(
        "raw.githubusercontent.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        // N-AUPD-001：GitHub REST API（Release 元数据拉取，仅元数据）。
        "api.github.com",
    )

    /** 校验 URL（https 强制 + host 白名单），非法即抛人话异常。 */
    @Throws(IOException::class)
    fun check(url: String): String {
        val parsed = runCatching { URI(url) }.getOrNull()
            ?: throw IOException("非法 URL（无法解析）：$url")
        val scheme = parsed.scheme?.lowercase()
        val host = parsed.host?.lowercase()
        if (scheme != "https") {
            throw IOException("只允许 https 通道（当前 $scheme）：$url")
        }
        if (host == null) {
            throw IOException("URL 缺少 host：$url")
        }
        if (host in ALLOWED_HOSTS) {
            return url
        }
        if (host in MirrorCatalog.MIRROR_HOSTS) {
            // 镜像域：必须能还原出合法的 GitHub 白名单 URL（PREFIX 内层递归校验）
            val original = MirrorCatalog.originalUrlOf(url)
                ?: throw IOException("镜像 URL 结构非法（无法还原原始 GitHub URL）：$url")
            return check(original)
        }
        throw IOException("拉取域不在白名单（$host）：$url —— 疑似通道被篡改，已拒绝")
    }
}

/** 生产实现：OkHttp 单客户端，超时对齐移动网络现实 + 域白名单 + 体量上限。 */
class OkHttpTransport : HttpTransport {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .connectionPool(SHARED_POOL)
        .build()

    /**
     * 下载专用客户端：零保活连接 —— 每次下载都重新建连，绝不复用「开节点前」
     * 的旧 TCP 连接（HTTP/2 同样生效，无需发 HTTP/1.1 专用的 Connection 头）。
     */
    private val downloadClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .connectionPool(DOWNLOAD_POOL)
        .build()

    companion object {
        /** 全进程共享连接池：网络 / 代理切换时 [resetConnections] 一次清空所有保活连接。 */
        private val SHARED_POOL = ConnectionPool(16, 5, TimeUnit.MINUTES)

        /** 零保活：每次资产下载强制走当前链路建连。 */
        private val DOWNLOAD_POOL = ConnectionPool(0, 1, TimeUnit.SECONDS)

        /**
         * 清空保活连接，使下一次请求重新建连、经过当前网络（VPN / 代理节点）。
         * Android 侧在 ConnectivityManager 回调与手动「测速」时调用 —— 修复
         * 「用户开节点后 GitHub 直连下载仍走原国内链路」的陈旧连接问题。
         */
        @JvmStatic
        fun resetConnections() {
            SHARED_POOL.evictAll()
            DOWNLOAD_POOL.evictAll()
        }
    }

    override fun get(url: String): String {
        return getBytes(url).decodeToString()
    }

    /** 原始字节读取（供签名校验用，避免字符串往返导致换行/编码归一化）。 */
    override fun getBytes(url: String): ByteArray {
        FetchHostPolicy.check(url)
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} <- $url")
            return readTextBody(response, url)
        }
    }

    /**
     * 条件 GET（N-UPD-006 清单协商缓存）：etag 非空时发送 `If-None-Match`；
     * 服务端回 304 → [ConditionalGet.notModified]；否则与 [getBytes] 同一
     * 响应体上限与重定向落点复检。
     */
    override fun getBytesConditional(url: String, etag: String?): ConditionalGet {
        FetchHostPolicy.check(url)
        val request = Request.Builder().url(url).apply {
            if (!etag.isNullOrBlank()) header("If-None-Match", etag)
        }.build()
        client.newCall(request).execute().use { response ->
            if (response.code == ConditionalGet.HTTP_NOT_MODIFIED) {
                // 304 无响应体：只复检重定向落点，字节由调用方从缓存取
                FetchHostPolicy.check(response.request.url.toString())
                return ConditionalGet(response.code, response.header("ETag"), ByteArray(0))
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} <- $url")
            return ConditionalGet(response.code, response.header("ETag"), readTextBody(response, url))
        }
    }

    private fun readTextBody(response: okhttp3.Response, url: String): ByteArray {
        FetchHostPolicy.check(response.request.url.toString())
        val body = response.body ?: throw IOException("空响应体 <- $url")
        return ByteArrayOutputStream().use { buffer ->
            body.byteStream().use { input ->
                val chunk = ByteArray(8 * 1024)
                var read: Int
                while (input.read(chunk).also { read = it } != -1) {
                    buffer.write(chunk, 0, read)
                    if (buffer.size() > MAX_TEXT_BYTES) {
                        throw IOException("响应体超过 ${MAX_TEXT_BYTES / 1024} KB 上限 <- $url")
                    }
                }
                buffer.toByteArray()
            }
        }
    }

    /**
     * 流式下载（v0.7.8 重写）：`.part` 暂存 + HTTP Range 断点续传 +
     * 成功后原子改名收尾。
     *
     *  - 落盘永远写 [ResumePlanner.partFileOf]，成功才 renameTo(dest) ——
     *    中断的下载绝不会以「完整文件」的假象留在缓存里被误用；
     *  - 有残留时带 Range 头重试，服务端命中（206）则续传，回全量（200）
     *    则截断重下 —— 决策见 [ResumePlanner]（只认 206，歧义一律重下）；
     *  - 中途异常：part 原样保留 —— 下一次调用自动从断点续传。
     */
    override fun download(
        url: String,
        dest: File,
        onProgress: (readBytes: Long, totalBytes: Long) -> Unit,
    ) {
        FetchHostPolicy.check(url)
        dest.parentFile?.mkdirs()
        val part = ResumePlanner.partFileOf(dest)
        val existing = if (part.exists()) part.length() else 0L

        val request = Request.Builder().url(url).apply {
            if (existing > 0) header("Range", "bytes=$existing-")
        }.build()
        downloadClient.newCall(request).execute().use { response ->
            // 416 = Range 越界（残留 part 长于远端资产 —— 资产被重发 / 回滚）。
            // 就地截断后无 Range 递归重发一次：若走通用失败抛错，越界 part 会
            // 永久保留 → 每次重试携带同一 Range → 下载死循环（NB-4：此前
            // ResumePlanner 的 416→RESTART 自愈分支因 isSuccessful 先抛不可达，
            // 递归后 existing=0 → 不再带 Range，深度恒 ≤ 1 无环路）。
            if (response.code == 416 && existing > 0) {
                part.writeBytes(ByteArray(0))
                return download(url, dest, onProgress)
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} <- $url")
            // 重定向落点复检（同 get：302 去往任意第三方域在此拦截）
            FetchHostPolicy.check(response.request.url.toString())
            val body = response.body ?: throw IOException("空响应体 <- $url")
            val plan = ResumePlanner.plan(existing, response.code)
            // RESTART 模式（服务端回全量 / 无残留）：截断已有 part 文件，防旧数据污染新下载
            if (plan.mode == ResumePlan.Mode.RESTART && part.exists()) {
                part.writeBytes(ByteArray(0))
            }
            val contentLength = body.contentLength()
            val total = if (contentLength >= 0) contentLength + plan.resumeFrom else -1L
            if (contentLength >= 0 && total > MAX_DOWNLOAD_BYTES) {
                throw IOException("资产声明体量 ${total} B 超过 ${MAX_DOWNLOAD_BYTES / 1024 / 1024} MB 上限 <- $url")
            }
            val append = plan.mode == ResumePlan.Mode.APPEND
            body.byteStream().use { input ->
                java.io.FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var read: Int
                    var accumulated = plan.resumeFrom
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        accumulated += read
                        if (accumulated > MAX_DOWNLOAD_BYTES) {
                            throw IOException("下载体量超过 ${MAX_DOWNLOAD_BYTES / 1024 / 1024} MB 上限 <- $url")
                        }
                        onProgress(accumulated, total)
                    }
                    output.flush()
                }
            }
            // 原子收尾：同目录同分区 rename 保证不出现半份 APK 冒充完整文件
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
        }
    }

    private companion object {
        /** 清单 / 索引类文本上限（现有通道 JSON 均 < 64 KB，2 MB 冗余 30×）。 */
        const val MAX_TEXT_BYTES = 2 * 1024 * 1024

        /** APK / 补丁资产上限（release APK 实测 ~10-30 MB，512 MB 冗余防线）。 */
        const val MAX_DOWNLOAD_BYTES = 512L * 1024 * 1024
    }
}
