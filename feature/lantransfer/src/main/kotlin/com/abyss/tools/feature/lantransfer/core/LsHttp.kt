package com.abyss.tools.feature.lantransfer.core

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.util.Locale

/** HTTP 解析失败：[status] 是回给对端的状态码，message 是人话原因。 */
class LsHttpException(val status: Int, message: String) : IOException(message)

/** 一个已解析的 HTTP/1.1 请求（方法 / 路径 / 查询参数 / 头 / 请求体流）。 */
class LsHttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    private val headerMap: Map<String, String>,
    val body: LsRequestBody,
    /** 请求体背后的原始输入流（用于在等待确认期间探测对端是否已断开）。 */
    val rawInput: InputStream,
) {
    fun header(name: String): String? = headerMap[name.lowercase(Locale.US)]
    fun query(name: String): String? = query[name]
}

/**
 * 请求体流：定长（Content-Length）或分块（Transfer-Encoding: chunked）。
 * `declaredLength` 是 Content-Length 声明的长度，分块时为 -1。
 * 本流不负责关闭连接（由调用方关 socket）。
 */
class LsRequestBody(val declaredLength: Long, private val source: InputStream) : InputStream() {

    override fun read(): Int = source.read()

    override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, len)

    /**
     * 读到上限为止的全部字节；超过 [limit] 抛 413。
     */
    fun readBounded(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val n = read(buffer, 0, minOf(buffer.size, limit + 1 - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > limit) throw LsHttpException(413, "请求体过大")
        }
        return out.toByteArray()
    }

    companion object {
        val EMPTY = LsRequestBody(0, object : InputStream() {
            override fun read(): Int = -1
        })
    }
}

/** 分块传输解码（RFC 7230 §4.1）。 */
internal class LsChunkedInputStream(private val input: InputStream) : InputStream() {
    private var remaining = 0L
    private var eof = false
    private var firstChunk = true

    private fun startChunk() {
        val line = LsHttpReader.readLine(input) ?: throw EOFException("分块流提前结束")
        val sizeText = line.substringBefore(';').trim()
        if (sizeText.isEmpty() || sizeText.length > 16 || sizeText.any { it.lowercase() !in "0123456789abcdef" }) {
            throw IOException("分块长度非法")
        }
        remaining = java.lang.Long.parseLong(sizeText, 16)
    }

    private fun finishChunk() {
        // 每个分块数据之后是一个 CRLF。
        val line = LsHttpReader.readLine(input) ?: throw EOFException("分块流提前结束")
        if (line.isNotEmpty()) throw IOException("分块结束符非法")
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (eof) return -1
        if (remaining == 0L) {
            if (firstChunk) {
                firstChunk = false
            } else {
                finishChunk()
            }
            startChunk()
            if (remaining == 0L) {
                // 末块：跳过 trailer 直到空行。
                while (true) {
                    val trailer = LsHttpReader.readLine(input) ?: throw EOFException("分块流提前结束")
                    if (trailer.isEmpty()) break
                }
                eof = true
                return -1
            }
        }
        val n = input.read(b, off, minOf(len.toLong(), remaining).toInt())
        if (n < 0) throw EOFException("分块流提前结束")
        remaining -= n
        return n
    }

    override fun read(): Int {
        val one = ByteArray(1)
        val n = read(one, 0, 1)
        return if (n < 0) -1 else one[0].toInt() and 0xFF
    }
}

/** 请求解析：请求行 + 头 + 请求体流（Content-Length / chunked）。 */
object LsHttpReader {
    private const val MAX_LINE_BYTES = 8 * 1024
    private const val MAX_HEADERS = 100

    fun read(input: InputStream, bodyLimit: Long): LsHttpRequest {
        // RFC 7230 §3.5：请求行前若有多余空行，直接跳过（最多 4 行）。
        var requestLine: String? = null
        for (attempt in 0 until 4) {
            val line = readLine(input) ?: break
            if (line.isNotEmpty()) {
                requestLine = line
                break
            }
        }
        if (requestLine == null) throw LsHttpException(400, "请求行缺失")
        val parts = requestLine.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) throw LsHttpException(400, "请求行非法")
        val method = parts[0].uppercase(Locale.US)
        val target = parts[1]
        val queryIndex = target.indexOf('?')
        val path = if (queryIndex >= 0) target.substring(0, queryIndex) else target
        val query = if (queryIndex >= 0) parseQuery(target.substring(queryIndex + 1)) else emptyMap()

        val headers = HashMap<String, String>()
        var headerCount = 0
        while (true) {
            val line = readLine(input) ?: throw LsHttpException(400, "请求头未结束")
            if (line.isEmpty()) break
            if (++headerCount > MAX_HEADERS) throw LsHttpException(431, "请求头过多")
            val colon = line.indexOf(':')
            if (colon <= 0) throw LsHttpException(400, "请求头非法")
            val name = line.substring(0, colon).trim().lowercase(Locale.US)
            val value = line.substring(colon + 1).trim()
            if (name.isEmpty()) throw LsHttpException(400, "请求头非法")
            // 同名头合并（逗号拼接），与 HTTP 语义一致。
            headers[name] = headers[name]?.let { "$it, $value" } ?: value
        }

        val transferEncoding = headers["transfer-encoding"]
        val contentLength = headers["content-length"]
        val body: LsRequestBody = when {
            transferEncoding != null -> {
                if (!transferEncoding.equals("chunked", ignoreCase = true)) {
                    throw LsHttpException(501, "不支持的传输编码")
                }
                LsRequestBody(-1, LsChunkedInputStream(input))
            }
            contentLength != null -> {
                val length = contentLength.toLongOrNull()
                    ?: throw LsHttpException(400, "Content-Length 非法")
                if (length < 0) throw LsHttpException(400, "Content-Length 非法")
                if (length > bodyLimit) throw LsHttpException(413, "请求体过大")
                LsRequestBody(length, LsFixedLengthInputStream(input, length))
            }
            else -> LsRequestBody.EMPTY
        }
        return LsHttpRequest(method, path, query, headers, body, input)
    }

    fun parseQuery(raw: String): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in raw.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = urlDecode(if (eq >= 0) pair.substring(0, eq) else pair)
            val value = urlDecode(if (eq >= 0) pair.substring(eq + 1) else "")
            if (key !in result) result[key] = value
        }
        return result
    }

    private fun urlDecode(text: String): String =
        try {
            URLDecoder.decode(text, Charsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            // 非法百分号转义按原文处理（不因编码问题丢参数）。
            text
        }

    /** 读一行（以 LF 结尾，去掉 CR）；连接已关闭且无数据返回 null。 */
    fun readLine(input: InputStream): String? {
        val buffer = java.io.ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) {
                if (buffer.size() == 0) return null
                break
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) buffer.write(b)
            if (buffer.size() > MAX_LINE_BYTES) throw LsHttpException(431, "请求行或请求头过长")
        }
        return buffer.toString("UTF-8")
    }
}

/** 定长流：读满 [length] 字节后返回 -1。 */
internal class LsFixedLengthInputStream(private val input: InputStream, private var remaining: Long) : InputStream() {
    override fun read(): Int {
        if (remaining <= 0) return -1
        val b = input.read()
        if (b >= 0) remaining--
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (remaining <= 0) return -1
        val n = input.read(b, off, minOf(len.toLong(), remaining).toInt())
        if (n > 0) remaining -= n
        return n
    }
}

/** HTTP/1.1 响应写出（每次响应后关闭连接：`Connection: close`）。 */
object LsHttpWriter {
    fun reason(code: Int): String = when (code) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        422 -> "Unprocessable Entity"
        431 -> "Request Header Fields Too Large"
        500 -> "Internal Server Error"
        501 -> "Not Implemented"
        503 -> "Service Unavailable"
        else -> "Status"
    }

    fun statusLine(code: Int): String = "HTTP/1.1 $code ${reason(code)}\r\n"

    private fun writeHead(
        out: OutputStream,
        code: Int,
        contentType: String?,
        contentLength: Long?,
        extra: List<Pair<String, String>> = emptyList(),
    ) {
        val sb = StringBuilder(statusLine(code))
        sb.append("Connection: close\r\n")
        if (contentType != null) sb.append("Content-Type: $contentType\r\n")
        if (contentLength != null) sb.append("Content-Length: $contentLength\r\n")
        for ((name, value) in extra) sb.append("$name: $value\r\n")
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    fun empty(out: OutputStream, code: Int) {
        writeHead(out, code, null, if (code == 204) null else 0L)
        out.flush()
    }

    fun json(out: OutputStream, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        writeHead(out, code, "application/json", bytes.size.toLong())
        out.write(bytes)
        out.flush()
    }

    fun error(out: OutputStream, code: Int, message: String) {
        json(out, code, LsProtocol.encode(LsErrorBody(message)))
    }

    fun html(out: OutputStream, code: Int, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        writeHead(out, code, "text/html; charset=utf-8", bytes.size.toLong())
        out.write(bytes)
        out.flush()
    }

    fun continue100(out: OutputStream) {
        out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    /** 文件下载响应头；调用方随后写入 [length] 字节正文。 */
    fun fileHead(out: OutputStream, length: Long, contentType: String, fileName: String) {
        writeHead(
            out,
            200,
            contentType,
            length,
            extra = listOf("Content-Disposition" to contentDisposition(fileName)),
        )
    }

    /** RFC 6266：ASCII 回退名 + UTF-8 `filename*`。 */
    fun contentDisposition(fileName: String): String {
        val safeAscii = fileName.filter { it.code in 0x20..0x7E && it != '"' && it != '\\' }
        val encoded = buildString {
            for (b in fileName.toByteArray(Charsets.UTF_8)) {
                val c = (b.toInt() and 0xFF).toChar()
                if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' || c == '.' || c == '~') {
                    append(c)
                } else {
                    append('%').append(LsIdentity.hexUpper(byteArrayOf(b)))
                }
            }
        }
        return "attachment; filename=\"$safeAscii\"; filename*=UTF-8''$encoded"
    }
}
