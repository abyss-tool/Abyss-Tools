package com.abyss.tools.feature.downloader.engine

import java.io.InputStream

/**
 * N-DL-001 §3 —— HTTP Range 传输接口（引擎与 Android 之间唯一 I/O 边界）。
 *
 * 纯 JVM 接口（引擎 / 单测注入伪传输，Android 实现见
 * `AndroidRangeTransport`：HttpURLConnection + 系统默认证书校验，
 * FR-015 —— 不提供任何「信任所有证书」开关）。
 *
 * 语义（阻塞式，引擎在 IO 调度器上调用）：
 *  - [get] 发 GET；[rangeStart] 非 null 时带 `Range: bytes=start-end`；
 *  - [ifRange] 非 null 时带 `If-Range`（FR-006：服务端内容变更 → 200，
 *    引擎判 [HttpRangeResponse.isRangedHit] == false 触发全量重下）；
 *  - 响应体 [body] 由调用方 close（取消在途请求 = close → 底层断连）。
 */
interface HttpRangeTransport {
    fun get(
        url: String,
        rangeStart: Long?,
        rangeEndInclusive: Long?,
        ifRange: String?,
    ): HttpRangeResponse
}

/**
 * N-DL-002 U12：可选的任务级通道守卫扩展（[HttpRangeTransport] 零改动）。
 *
 * 开源下载中心只对「来自签名索引」的任务启用严格 URL 白名单（宿主注入
 * core:update/FetchHostPolicy 等价校验，含重定向每一跳）；通用直链任务
 * 不传 guard，保持「任意 http(s) 链接」的既有能力。守卫按任务隔离，
 * 避免单例传输上的全局开关串扰。
 */
interface GuardedHttpRangeTransport : HttpRangeTransport {
    fun get(
        url: String,
        rangeStart: Long?,
        rangeEndInclusive: Long?,
        ifRange: String?,
        guard: ((String) -> Unit)?,
    ): HttpRangeResponse
}

/** 一次 Range GET 的响应（headers 键已统一小写）。 */
class HttpRangeResponse(
    val statusCode: Int,
    val headers: Map<String, List<String>>,
    val body: InputStream?,
    /**
     * N-DL-002 U11：传输层可观测元数据（可选，旧实现不传即 null / -1，
     * HttpRangeTransport 接口零改动）。供后续把 TTFB / 协议喂进源健康度。
     */
    val protocol: String? = null,
    val ttfbMs: Long = -1L,
    /** close() 时额外触发（OkHttp 传 call.cancel()，保证在途读立即断连）。 */
    private val onClose: (() -> Unit)? = null,
) : AutoCloseable {
    override fun close() {
        try {
            body?.close()
        } finally {
            onClose?.invoke()
        }
    }

    fun header(name: String): String? = headers[name.lowercase()]?.firstOrNull { it.isNotBlank() }

    /** `Content-Length`（无则 -1）。 */
    fun contentLength(): Long = header("content-length")?.toLongOrNull() ?: -1L

    /**
     * `Content-Range: bytes start-end/total` 的 total 段（无则 -1）。
     * 坏格式返回 -1（fail-closed：调用方按总长不一致处理，不猜）。
     */
    fun contentRangeTotal(): Long {
        val raw = header("content-range") ?: return -1L
        val total = raw.substringAfterLast('/', missingDelimiterValue = "")
        return total.toLongOrNull() ?: -1L
    }

    fun etag(): String? = header("etag")

    fun lastModified(): String? = header("last-modified")

    fun acceptRanges(): Boolean = header("accept-ranges")?.contains("bytes", ignoreCase = true) == true

    fun contentDisposition(): String? = header("content-disposition")

    /** 206 = Range 命中（探测 / 分块请求的期望响应）。 */
    fun isRangedHit(): Boolean = statusCode == 206
}
