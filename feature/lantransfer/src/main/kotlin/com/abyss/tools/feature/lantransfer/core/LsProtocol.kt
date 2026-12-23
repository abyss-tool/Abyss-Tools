package com.abyss.tools.feature.lantransfer.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * LocalSend Protocol v2.2 的常量与线格式 DTO。
 *
 * 纯 Kotlin + kotlinx.serialization（仓内既有 JSON 口径），零 Android 依赖，
 * JVM 可单测。字段名与上游 `packages/core/src/http/dto_v2.rs` 逐一对齐
 * （camelCase；`deviceModel` / `deviceType` / `sha256` / `preview` / `metadata`
 * 可空，空值不出现在报文里；`download` 缺省 false）。
 *
 * fail-closed 口径：解码一律经 [decode]（未知字段忽略 —— 对端新增字段不应
 * 导致拒绝；缺字段 / 类型不符 / 长度越界一律抛 [LsProtocolException]，
 * 绝不猜值）。
 */
object LsProtocol {
    /** 本实现讲的协议版本（major.minor）。 */
    const val VERSION = "2.2"

    /** 默认 TCP 端口（HTTPS 服务）与 UDP 多播端口。 */
    const val DEFAULT_PORT = 53317
    const val MULTICAST_PORT = 53317

    /** LocalSend 默认多播组（224.0.0.0/24 —— 部分 Android 设备只认这一段）。 */
    const val MULTICAST_GROUP = "224.0.0.167"

    /** 单文件大小上限：2GiB。 */
    const val MAX_FILE_BYTES: Long = 2L shl 30

    /** 字段长度上限（防对端塞超大字符串）。 */
    const val MAX_ALIAS_LENGTH = 64
    const val MAX_FINGERPRINT_LENGTH = 128
    const val MAX_FILE_ID_LENGTH = 256
    const val MAX_FILE_TYPE_LENGTH = 255
    const val MAX_VERSION_LENGTH = 16

    /** 请求体上限：register 报文很小；prepare-upload 可带 base64 预览图，放宽。 */
    const val MAX_REGISTER_BODY: Int = 64 * 1024
    const val MAX_PREPARE_BODY: Int = 16 * 1024 * 1024
    const val MAX_RESPONSE_BODY: Int = 1024 * 1024

    /** 单次传输最多接收的文件数（超出整单拒绝）。 */
    const val MAX_FILES_PER_SESSION: Int = 4096

    const val PATH_REGISTER = "/api/localsend/v2/register"
    const val PATH_INFO = "/api/localsend/v2/info"
    const val PATH_PREPARE_UPLOAD = "/api/localsend/v2/prepare-upload"
    const val PATH_UPLOAD = "/api/localsend/v2/upload"
    const val PATH_CANCEL = "/api/localsend/v2/cancel"
    const val PATH_PREPARE_DOWNLOAD = "/api/localsend/v2/prepare-download"
    const val PATH_DOWNLOAD = "/api/localsend/v2/download"

    const val PROTOCOL_HTTPS = "https"
    const val PROTOCOL_HTTP = "http"

    @PublishedApi
    internal val json = Json {
        // 对端可能带本实现不认识的字段（上游 v3 草案 / 客户端扩展），忽略即可。
        ignoreUnknownKeys = true
        // `download: false` 等默认值要显式上线（上游同款，不依赖对端缺省）。
        encodeDefaults = true
        // 可空字段为 null 时不写 `"deviceModel": null`（上游 skip_serializing_if 同款）。
        explicitNulls = false
    }

    /** 线上编码：任何值 → JSON 文本（UTF-8 字节由调用方负责）。 */
    inline fun <reified T> encode(value: T): String = json.encodeToString(value)

    /** 线上解码：坏 JSON / 缺字段 / 类型漂移 → [LsProtocolException]（带人话）。 */
    inline fun <reified T> decode(text: String): T = try {
        json.decodeFromString(text)
    } catch (e: SerializationException) {
        throw LsProtocolException("报文不是合法的 ${T::class.simpleName}：${e.message}", e)
    } catch (e: IllegalArgumentException) {
        throw LsProtocolException("报文不是合法的 ${T::class.simpleName}：${e.message}", e)
    }

    inline fun <reified T> decode(bytes: ByteArray): T = decode(bytes.toString(Charsets.UTF_8))
}

/** 协议层 fail-closed 拒绝（message 是给人看的中文短语，直接上屏）。 */
class LsProtocolException(message: String, cause: Throwable? = null) : Exception(message, cause)

// ── 发现 / 身份报文 ──────────────────────────────────────────────────────

/**
 * `POST /register` 与 `POST /prepare-upload` 的 `info` 字段：对端自述的设备信息。
 * `fingerprint` 在 HTTPS 模式下是对端证书的 SHA-256（大写十六进制），
 * HTTP 模式下是随机串 —— 只是「自述」，未经验证。
 */
@Serializable
data class LsRegisterRequest(
    val alias: String,
    val version: String = LsProtocol.VERSION,
    val deviceModel: String? = null,
    val deviceType: String? = null,
    val fingerprint: String,
    val port: Int,
    val protocol: String,
    val download: Boolean = false,
)

/** `POST /register` 的响应与 `GET /info` 的响应：对方的设备信息（无端口 / 协议字段）。 */
@Serializable
data class LsInfoResponse(
    val alias: String,
    val version: String = LsProtocol.VERSION,
    val deviceModel: String? = null,
    val deviceType: String? = null,
    val fingerprint: String,
    val download: Boolean = false,
)

/**
 * UDP 多播通告（224.0.0.167:53317）。上游发送时附带 `announce: true`；
 * 接收侧按报文来源地址 + `port` 回连 `POST /register`。
 */
@Serializable
data class LsMulticastMessage(
    val alias: String,
    val version: String = LsProtocol.VERSION,
    val deviceModel: String? = null,
    val deviceType: String? = null,
    val fingerprint: String,
    val port: Int = LsProtocol.DEFAULT_PORT,
    val protocol: String = LsProtocol.PROTOCOL_HTTPS,
    val download: Boolean = false,
    val announce: Boolean? = null,
)

// ── 文件与传输报文 ──────────────────────────────────────────────────────

/**
 * 文件元数据。`size` 是字节数；`sha256` 是小写十六进制（可空）；
 * `preview` 是 base64 预览图（本实现不消费，仅透传保留）。
 */
@Serializable
data class LsFileDto(
    val id: String,
    val fileName: String,
    val size: Long,
    val fileType: String = "application/octet-stream",
    val sha256: String? = null,
    val preview: String? = null,
    val metadata: LsFileMetadata? = null,
)

@Serializable
data class LsFileMetadata(
    val modified: String? = null,
    val accessed: String? = null,
)

/** `POST /prepare-upload` 请求：发送方信息 + 文件表（键 == 文件 id）。 */
@Serializable
data class LsPrepareUploadRequest(
    val info: LsRegisterRequest,
    val files: Map<String, LsFileDto>,
)

/** `POST /prepare-upload` 响应：会话 id + 被接收的文件 id → 令牌。 */
@Serializable
data class LsPrepareUploadResponse(
    val sessionId: String,
    val files: Map<String, String>,
)

/** `POST /prepare-download` 响应：发送方信息 + 会话 id + 文件表。 */
@Serializable
data class LsPrepareDownloadResponse(
    val info: LsInfoResponse,
    val sessionId: String,
    val files: Map<String, LsFileDto>,
)

/** 错误响应体：`{"message": "..."}`（上游 AppError 同款）。 */
@Serializable
data class LsErrorBody(val message: String)

/** sha256 字段是否合法（64 位十六进制，大小写不敏感）。 */
fun isValidSha256(value: String?): Boolean =
    value != null && value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
