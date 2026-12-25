package com.abyss.tools.feature.weblab

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * HTTP 文件服务器内核（N-HFS-001，纯 Kotlin —— 可单测；lantransfer LsHttp
 * 同源纪律自研，不引第三方 HTTP 库）。
 *
 * 口径（诚实边界，与规格 `N-HFS-001` §4 同源）：
 *  - 方法白名单只有 GET / HEAD / PUT，其余 405；畸形请求头（超长 / 坏请求行）
 *    直接断连（对齐超长头断连纪律）；
 *  - 一切请求必须带 `?t=<token>`（128bit 随机），缺失 / 不符 → 403 且不回
 *    目录结构；
 *  - 路径穿越（`..` 段 / 空段 / 反斜杠）→ 400 拒绝；符号链接在 SAF 提供方侧
 *    不存在，FileRoot 测试实现里按真实路径展开；
 *  - 目录列表是极简 HTML：零脚本零外链零样式，文件名 HTML 转义（防注入）；
 *  - GET 支持 Range（单段 206 + Content-Range；多段与坏区间按 416 拒）；
 *  - PUT 上传 ≤512MiB，落 `uploads/`；`uploadEnabled=false` → 405；
 *  - 服务端点由 [ShareRoot] 抽象（纯 JVM FileRoot 供单测 / SAF 根由 IO 层适配）。
 */
object HttpShareKernel {

    /** 上传体积上限（FR-005）。 */
    const val UPLOAD_LIMIT_BYTES: Long = 512L * 1024 * 1024

    /** 请求行 / 单个头 / 头部总量的安全上限（超长头断连纪律）。 */
    private const val REQUEST_LINE_LIMIT = 8 * 1024
    private const val HEADER_LIMIT = 8 * 1024
    private const val HEADERS_TOTAL_LIMIT = 64 * 1024

    private const val SERVER_NAME = "abyss-webshare/1"

    /** 一次会话的服务句柄（页面可见即运行，离开即 [stop]）。 */
    class Server(
        val port: Int,
        val token: String,
        private val root: ShareRoot,
        private val uploadEnabled: Boolean,
        private val log: (line: String) -> Unit,
    ) : AutoCloseable {
        private val running = AtomicBoolean(true)
        private val serverSocket = ServerSocket(port)
        private val acceptThread = Thread({ acceptLoop() }, "abyss-webshare").apply {
            isDaemon = true
            start()
        }

        val boundPort: Int get() = serverSocket.localPort

        override fun close() {
            stop()
        }

        fun stop() {
            if (!running.compareAndSet(true, false)) return
            runCatching { serverSocket.close() }
            runCatching { acceptThread.interrupt() }
        }

        private fun acceptLoop() {
            while (running.get()) {
                val client = try {
                    serverSocket.accept()
                } catch (error: IOException) {
                    break // 服务已关（socket closed）
                }
                Thread({ handle(client) }, "abyss-webshare-conn").apply {
                    isDaemon = true
                    start()
                }
            }
        }

        private fun handle(client: Socket) {
            client.use { socket ->
                socket.soTimeout = 15_000
                try {
                    val input = socket.getInputStream()
                    val output = socket.getOutputStream()
                    val request = parseRequest(input) ?: run {
                        writeStatus(output, 400, "Bad Request")
                        return
                    }
                    log("${socket.inetAddress.hostAddress} ${request.method} ${request.path} → ${dispatch(request, output)}")
                } catch (error: IOException) {
                    // 对端断开 / 超时：静默（连接级故障不是服务故障）
                } catch (error: Throwable) {
                    runCatching { writeStatus(socket.getOutputStream(), 500, "Internal Error") }
                }
            }
        }

        private fun dispatch(request: ParsedRequest, output: OutputStream): Int {
            if (request.query["t"] != token) {
                return writeStatus(output, 403, "Forbidden")
            }
            val rel = decodeSafePath(request.path) ?: return writeStatus(output, 400, "Bad Path")
            return when (request.method) {
                "GET" -> serveGet(rel, request, output)
                "HEAD" -> serveGet(rel, request, output, headOnly = true)
                "PUT" -> servePut(rel, request, output)
                else -> writeStatus(output, 405, "Method Not Allowed")
            }
        }

        private fun serveGet(rel: String, request: ParsedRequest, output: OutputStream, headOnly: Boolean = false): Int {
            val stat = root.stat(rel)
                ?: return writeStatus(output, 404, "Not Found")
            if (stat.isDirectory) {
                val listing = directoryHtml(rel, root.list(rel), token)
                val body = listing.toByteArray(StandardCharsets.UTF_8)
                writeHead(output, 200, mapOf("Content-Type" to "text/html; charset=utf-8", "Content-Length" to body.size.toString()))
                if (!headOnly) output.write(body)
                output.flush()
                return 200
            }
            // Range（单段）
            val rangeHeader = request.headers["range"]
            var offset = 0L
            var length = stat.size
            var status = 200
            var extra = mapOf(
                "Content-Type" to (stat.mimeType ?: "application/octet-stream"),
                "Content-Length" to stat.size.toString(),
                "Accept-Ranges" to "bytes",
            )
            if (rangeHeader != null) {
                val parsed = parseRange(rangeHeader, stat.size)
                    ?: return writeStatus(output, 416, "Range Not Satisfiable", mapOf("Content-Range" to "bytes */${stat.size}"))
                if (parsed.second - parsed.first + 1L != stat.size) {
                    offset = parsed.first
                    length = parsed.second - parsed.first + 1L
                    status = 206
                    extra = extra + ("Content-Range" to "bytes ${parsed.first}-${parsed.second}/${stat.size}")
                }
            }
            writeHead(output, status, extra + ("Content-Length" to length.toString()))
            if (!headOnly) {
                root.open(rel).use { stream ->
                    var skipped = 0L
                    while (skipped < offset) {
                        val n = stream.skip(offset - skipped)
                        if (n <= 0) break
                        skipped += n
                    }
                    val buffer = ByteArray(64 * 1024)
                    var remaining = length
                    while (remaining > 0) {
                        val n = stream.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        remaining -= n
                    }
                }
            }
            output.flush()
            return status
        }

        private fun servePut(rel: String, request: ParsedRequest, output: OutputStream): Int {
            if (!uploadEnabled) return writeStatus(output, 405, "Upload Disabled")
            val declared = request.headers["content-length"]?.toLongOrNull() ?: -1L
            if (declared > UPLOAD_LIMIT_BYTES) return writeStatus(output, 413, "Payload Too Large")
            val target = if (rel.isEmpty()) "uploads" else rel
            if (target != "uploads" && !target.startsWith("uploads/")) {
                return writeStatus(output, 400, "Uploads Only Under uploads/")
            }
            val sink = root.openWrite(target, request.headers["x-file-name"]) ?: return writeStatus(output, 500, "Write Failed")
            var written = 0L
            sink.use { out ->
                val buffer = ByteArray(64 * 1024)
                val body = request.body
                while (true) {
                    val n = body.read(buffer)
                    if (n < 0) break
                    written += n
                    if (written > UPLOAD_LIMIT_BYTES) {
                        return writeStatus(output, 413, "Payload Too Large")
                    }
                    out.write(buffer, 0, n)
                }
            }
            writeStatus(output, 201, "Created")
            return 201
        }

        private fun writeStatus(output: OutputStream, status: Int, reason: String, extra: Map<String, String> = emptyMap()): Int {
            val headers = buildMap {
                put("Content-Length", "0")
                put("Connection", "close")
                putAll(extra)
            }
            writeHead(output, status, headers, reason)
            output.flush()
            return status
        }

        private fun writeHead(output: OutputStream, status: Int, headers: Map<String, String>, reason: String = reasonText(status)) {
            val head = buildString {
                append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
                append("Server: ").append(SERVER_NAME).append("\r\n")
                headers.forEach { (k, v) -> append(k).append(": ").append(v).append("\r\n") }
                append("\r\n")
            }
            output.write(head.toByteArray(StandardCharsets.ISO_8859_1))
        }
    }

    // ── 模型 ────────────────────────────────────────────────────────

    /** 共享根抽象：SAF 适配层与纯 JVM 文件根共用。 */
    interface ShareRoot {
        /** 相对路径 stat；不存在返回 null。 */
        fun stat(rel: String): Entry?

        /** 列目录；越界 / 非目录返回 null。 */
        fun list(rel: String): List<Entry>?

        /** 打开只读流。 */
        fun open(rel: String): InputStream

        /** 打开写入流（[rel] 为目录前缀，[fileName] 为建议名）。 */
        fun openWrite(rel: String, fileName: String?): OutputStream?
    }

    data class Entry(
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val mimeType: String?,
    )

    private class ParsedRequest(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: InputStream,
    )

    // ── 解析与工具 ──────────────────────────────────────────────────

    private fun parseRequest(input: InputStream): ParsedRequest? {
        val requestLine = readLine(input, REQUEST_LINE_LIMIT) ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 3 || parts[2] != "HTTP/1.1" && parts[2] != "HTTP/1.0") return null
        val method = parts[0].uppercase(java.util.Locale.US)
        if (method.isEmpty() || method.length > 16 || !METHOD_TOKEN.matches(method)) return null
        val (rawPath, rawQuery) = splitQuery(parts[1])
        val headers = HashMap<String, String>()
        var total = 0
        while (true) {
            val line = readLine(input, HEADER_LIMIT) ?: return null
            total += line.length
            if (total > HEADERS_TOTAL_LIMIT) return null
            if (line.isEmpty()) break
            val sep = line.indexOf(':')
            if (sep <= 0) return null
            headers[line.substring(0, sep).trim().lowercase()] = line.substring(sep + 1).trim()
        }
        val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
        val body = if (contentLength > 0) BoundedInput(input, contentLength) else EmptyInput
        return ParsedRequest(method, rawPath, rawQuery, headers, body)
    }

    private fun splitQuery(target: String): Pair<String, Map<String, String>> {
        val qIndex = target.indexOf('?')
        val path = if (qIndex >= 0) target.substring(0, qIndex) else target
        val query = HashMap<String, String>()
        if (qIndex >= 0) {
            target.substring(qIndex + 1).split('&').forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    query[urlDecode(pair.substring(0, eq))] = urlDecode(pair.substring(eq + 1))
                }
            }
        }
        return path to query
    }

    internal fun decodeSafePath(rawPath: String): String? {
        val decoded = urlDecode(rawPath)
        if (decoded.contains('\\')) return null
        val segments = decoded.split('/')
        if (segments.any { it == ".." }) return null
        return segments.filter { it.isNotEmpty() }.joinToString("/")
    }

    internal fun parseRange(header: String, size: Long): Pair<Long, Long>? {
        if (!header.startsWith("bytes=")) return null
        val spec = header.removePrefix("bytes=").trim()
        if (spec.contains(',')) return null // 多段不支持：416 拒
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val startText = spec.substring(0, dash).trim()
        val endText = spec.substring(dash + 1).trim()
        val start = when {
            startText.isEmpty() -> {
                val suffix = endText.toLongOrNull() ?: return null
                if (suffix <= 0) return null
                maxOf(0L, size - suffix)
            }
            else -> startText.toLongOrNull()?.takeIf { it >= 0 } ?: return null
        }
        // 后缀形态（start 为空）的 end 固定为 size-1；开区间形态 end 也为 size-1
        val end = if (startText.isEmpty() || endText.isEmpty()) {
            size - 1
        } else {
            endText.toLongOrNull()?.takeIf { it >= start } ?: return null
        }
        if (size == 0L) return null
        if (start >= size) return null
        return start to minOf(end, size - 1)
    }

    /** 目录列表 HTML：零脚本零外链，全部 HTML 转义（防注入；链接带会话 token）。 */
    internal fun directoryHtml(rel: String, entries: List<Entry>?, token: String): String {
        val base = if (rel.isEmpty()) "" else "/$rel"
        return buildString {
            append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>abyss webshare</title></head><body>")
            append("<h3>abyss webshare</h3><p>")
            append(escapeHtml(if (rel.isEmpty()) "/" else base))
            append("</p><ul>")
            if (base.isNotEmpty()) {
                append("<li><a href=\"")
                append(escapeHtml(base.substringBeforeLast('/').ifEmpty { "" }))
                append("?t=").append(token).append("\">../</a></li>")
            }
            entries.orEmpty().forEach { entry ->
                append("<li><a href=\"")
                append(escapeHtml("$base/${entry.name}"))
                append("?t=").append(token).append("\">")
                append(escapeHtml(entry.name))
                append("</a>")
                if (!entry.isDirectory) {
                    append(" <small>")
                    append(entry.size.toString())
                    append(" B</small>")
                }
                append("</li>")
            }
            append("</ul></body></html>")
        }
    }

    internal fun escapeHtml(text: String): String = buildString {
        for (c in text) {
            when (c) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> if (c.code in 0x20..0x7e || c.code >= 0xa0) append(c) // 控制字符剔除
            }
        }
    }

    fun newToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private val METHOD_TOKEN = Regex("[A-Z]+")

    private fun urlDecode(text: String): String =
        java.net.URLDecoder.decode(text, StandardCharsets.UTF_8)

    private fun readLine(input: InputStream, limit: Int): String? {
        val buffer = ByteArrayOutputStream()
        while (buffer.size() < limit) {
            val b = input.read()
            if (b < 0) return if (buffer.size() == 0) null else buffer.toString(StandardCharsets.ISO_8859_1)
            if (b == '\n'.code) {
                var line = buffer.toString(StandardCharsets.ISO_8859_1)
                if (line.endsWith("\r")) line = line.dropLast(1)
                return line
            }
            buffer.write(b)
        }
        return null // 超长行断连
    }

    private fun reasonText(status: Int): String = when (status) {
        200 -> "OK"
        206 -> "Partial Content"
        201 -> "Created"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        413 -> "Payload Too Large"
        416 -> "Range Not Satisfiable"
        else -> "Status $status"
    }

    private class BoundedInput(private val source: InputStream, private val limit: Long) : InputStream() {
        private var remaining = limit

        override fun read(): Int {
            if (remaining <= 0) return -1
            val n = source.read()
            if (n >= 0) remaining--
            return n
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val want = minOf(len.toLong(), remaining).toInt()
            val n = source.read(b, off, want)
            if (n > 0) remaining -= n
            return n
        }
    }

    private object EmptyInput : InputStream() {
        override fun read(): Int = -1
    }

    /** 纯 JVM 文件根（单测与本地预检用）。 */
    class FileRoot(private val dir: File) : ShareRoot {
        override fun stat(rel: String): Entry? {
            val target = resolve(rel) ?: return null
            if (!target.exists()) return null
            return Entry(
                name = target.name,
                isDirectory = target.isDirectory,
                size = if (target.isFile) target.length() else 0L,
                mimeType = java.net.URLConnection.guessContentTypeFromName(target.name),
            )
        }

        override fun list(rel: String): List<Entry>? {
            val target = resolve(rel) ?: return null
            if (!target.isDirectory) return null
            return target.listFiles()
                ?.map { child ->
                    Entry(
                        name = child.name,
                        isDirectory = child.isDirectory,
                        size = if (child.isFile) child.length() else 0L,
                        mimeType = java.net.URLConnection.guessContentTypeFromName(child.name),
                    )
                }
                ?.sortedWith(compareByDescending<Entry> { it.isDirectory }.thenBy { it.name })
                ?: emptyList()
        }

        override fun open(rel: String): InputStream = resolve(rel)?.takeIf { it.isFile }
            ?.let { FileInputStream(it) }
            ?: throw IOException("文件不存在：$rel")

        override fun openWrite(rel: String, fileName: String?): OutputStream? {
            val target = resolve(rel) ?: return null
            if (!target.isDirectory) return null
            val name = fileName?.takeIf { it.isNotBlank() } ?: "upload-${System.currentTimeMillis()}"
            val safe = name.replace('/', '_')
            return java.io.FileOutputStream(File(target, safe), false)
        }

        private fun resolve(rel: String): File? {
            val decoded = decodeSafePath(rel) ?: return null
            val target = if (decoded.isEmpty()) dir else File(dir, decoded)
            if (!target.canonicalPath.startsWith(dir.canonicalPath + File.separator) &&
                target.canonicalPath != dir.canonicalPath
            ) {
                return null
            }
            return target
        }
    }
}
