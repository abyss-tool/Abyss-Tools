package com.abyss.tools.feature.lantransfer.core

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * LocalSend Protocol v2.2 客户端（发送方；纯 JVM，HttpURLConnection）。
 *
 * 身份固定：HTTPS 对端在发现阶段给出的 `fingerprint` 就是期望的证书指纹，
 * 握手阶段由 [LsPinnedTrustManager] 强制比对（不一致则握手失败，请求字节
 * 与文件内容都不会发出去）。对端没给指纹（手输地址）时是首次信任：
 * 接受任何合法自签名证书，并把实际看到的指纹经 [seenFingerprint] 交给
 * 页面展示。
 */
class LsClient(
    private val self: LsRegisterRequest,
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
) {

    /** 对端返回了非 2xx。[statusCode] 供调用方映射人话。 */
    class HttpError(val statusCode: Int, message: String) : IOException(message)

    /**
     * 对端关闭了加密（协议 `http`）。本客户端只连 HTTPS：宿主应用未声明
     * 明文流量许可，平台会拒绝明文连接，这里直接给出人话而不是撞平台异常。
     */
    class UnencryptedPeerException :
        IOException("对方未启用加密（HTTP 模式），本工具只连接启用了加密的设备")

    class RegisterResult(
        val info: LsInfoResponse,
        val peer: LsPeer,
        /** 握手时实际看到的对端证书指纹。 */
        val seenFingerprint: String?,
    )

    sealed interface PrepareResult {
        data class Accepted(val sessionId: String, val tokens: Map<String, String>) : PrepareResult

        /** 204：对端不需要任何文件（全部被拒收 / 已存在）。 */
        data object NothingToTransfer : PrepareResult
    }

    private class Call(val connection: HttpURLConnection, val trust: LsPinnedTrustManager)

    /** `POST /register`：把本机信息报给对端，换回对端信息。 */
    fun register(peer: LsPeer): RegisterResult {
        val call = open(peer, LsProtocol.PATH_REGISTER, "POST")
        val (status, text) = sendJson(call, LsProtocol.encode(self))
        if (status != 200) throw HttpError(status, describe(status, text))
        val info = LsProtocol.decode<LsInfoResponse>(text)
        val resolved = LsPeer.of(peer.host, info, peer.port, peer.tls, LsPeerSource.REGISTER)
            ?: throw LsProtocolException("对端信息不合规")
        return RegisterResult(info, resolved, call.trust.seenFingerprint)
    }

    /** `GET /info`（调试 / 探活）。 */
    fun info(peer: LsPeer): LsInfoResponse {
        val call = open(peer, LsProtocol.PATH_INFO, "GET")
        val (status, text) = sendJson(call, null)
        if (status != 200) throw HttpError(status, describe(status, text))
        return LsProtocol.decode<LsInfoResponse>(text)
    }

    /** `POST /prepare-upload`：只发元数据，等对端决定。 */
    fun prepareUpload(peer: LsPeer, files: List<LsFileDto>): PrepareResult {
        val payload = LsPrepareUploadRequest(info = self, files = files.associateBy { it.id })
        val call = open(peer, LsProtocol.PATH_PREPARE_UPLOAD, "POST")
        val (status, text) = sendJson(call, LsProtocol.encode(payload))
        if (status == 204) return PrepareResult.NothingToTransfer
        if (status != 200) throw HttpError(status, describe(status, text))
        val response = LsProtocol.decode<LsPrepareUploadResponse>(text)
        if (response.sessionId.isBlank()) throw LsProtocolException("对端返回的会话 id 为空")
        return PrepareResult.Accepted(response.sessionId, response.files)
    }

    /**
     * `POST /upload`：流式发送一个文件（定长流式，不在内存里缓冲整文件）。
     * [onProgress] 回调（已发送字节，总字节）。
     */
    fun upload(
        peer: LsPeer,
        sessionId: String,
        fileId: String,
        token: String,
        size: Long,
        open: () -> InputStream,
        onProgress: (sent: Long, total: Long) -> Unit = { _, _ -> },
    ) {
        val path = "${LsProtocol.PATH_UPLOAD}?sessionId=${encode(sessionId)}&fileId=${encode(fileId)}&token=${encode(token)}"
        val call = open(peer, path, "POST")
        val connection = call.connection
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/octet-stream")
        connection.setFixedLengthStreamingMode(size)
        var writeFailure: IOException? = null
        try {
            connection.outputStream.use { out ->
                open().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var sent = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        sent += n
                        onProgress(sent, size)
                    }
                    if (sent != size) throw IOException("读取到的文件比声明的短")
                }
            }
        } catch (e: IOException) {
            // 对端可能在我们写完之前就回了错误：先尝试读状态码，读不到再抛原始异常。
            writeFailure = e
        }
        val status = try {
            connection.responseCode
        } catch (e: IOException) {
            throw translate(writeFailure ?: e)
        }
        if (status != 200) {
            val text = errorText(connection)
            throw HttpError(status, describe(status, text))
        }
    }

    /** `POST /cancel`：通知对端本会话作废（尽力而为，失败不掩盖主流程）。 */
    fun cancel(peer: LsPeer, sessionId: String) {
        val call = open(peer, "${LsProtocol.PATH_CANCEL}?sessionId=${encode(sessionId)}", "POST")
        val (status, _) = sendJson(call, null)
        if (status >= 400) throw HttpError(status, describe(status, null))
    }

    // ── 内部 ────────────────────────────────────────────────────────────

    private fun open(peer: LsPeer, path: String, method: String): Call {
        if (!peer.tls) throw UnencryptedPeerException()
        val connection = URL("https://${peer.host}:${peer.port}$path").openConnection() as HttpsURLConnection
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.requestMethod = method
        // 局域网直连：不跟随重定向（防被引到别处），不走系统代理。
        connection.instanceFollowRedirects = false
        val tls = LsTls.clientContext(expectedFingerprint(peer))
        connection.sslSocketFactory = tls.sslContext.socketFactory
        connection.hostnameVerifier = LsTls.FINGERPRINT_ONLY_HOSTNAME_VERIFIER
        return Call(connection, tls.trustManager)
    }

    private fun sendJson(call: Call, body: String?): Pair<Int, String> {
        val connection = call.connection
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(body.toByteArray(Charsets.UTF_8).size)
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            } catch (e: IOException) {
                throw translate(e)
            }
        }
        val status = try {
            connection.responseCode
        } catch (e: IOException) {
            throw translate(e)
        }
        val text = try {
            (if (status >= 400) connection.errorStream else connection.inputStream)?.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: IOException) {
            null
        }
        return status to (text ?: "")
    }

    private fun errorText(connection: HttpURLConnection): String? = try {
        connection.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }
    } catch (e: IOException) {
        null
    }

    /** 发现阶段拿到的 64 位十六进制指纹才拿来固定；其余（HTTP 随机串 / 缺失）视为未知。 */
    private fun expectedFingerprint(peer: LsPeer): String? =
        peer.fingerprint?.trim()?.takeIf { it.length == 64 && isValidSha256(it) }

    /** 把 TLS 层拒绝翻译成人话（其余异常原样抛出）。 */
    private fun translate(error: IOException): IOException {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is LsCertificateRejectedException) {
                return HttpError(0, cause.message ?: "对端证书被拒绝")
            }
            cause = cause.cause
        }
        return error
    }

    companion object {
        const val DEFAULT_CONNECT_TIMEOUT_MS = 4_000
        const val DEFAULT_READ_TIMEOUT_MS = 60_000

        private fun encode(text: String): String =
            java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20")

        /** 状态码 → 人话（页面直接展示）。 */
        fun describe(status: Int, body: String?): String {
            val remote = body?.let { text ->
                try {
                    LsProtocol.decode<LsErrorBody>(text).message.takeIf { it.isNotBlank() }
                } catch (e: LsProtocolException) {
                    null
                }
            }
            val own = when (status) {
                0 -> "对方证书校验未通过"
                401 -> "对方要求 PIN 码，本工具暂不支持"
                403 -> "对方拒绝了接收"
                404 -> "对方不支持该接口，协议版本可能不兼容"
                409 -> "对方正忙于另一个传输，请稍后再试"
                413 -> "文件超过对方的大小上限"
                422 -> "校验和不匹配，传输内容已损坏"
                429 -> "对方收到的请求过多，请稍后再试"
                in 500..599 -> "对方内部错误"
                else -> "对方返回 HTTP $status"
            }
            return if (remote != null && remote != own) "$own（$remote）" else own
        }
    }
}
