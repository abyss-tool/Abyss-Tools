package com.abyss.tools.feature.mcplab

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking

/**
 * MCP HTTP 承载（N-MCP-001 FR-001，纯 Kotlin —— 可单测）。
 *
 * 极简 POST 端点（`/mcp`）：`Authorization: Bearer <token>` 解析 → 内核 →
 * JSON 响应。GET / 简短说明页（不含任何机密）。畸形请求断连；只绑传入的
 * [address]（页面层取 wlan 接口地址 —— 无 wlan 不开服务）；页面离开即 [stop]。
 */
class McpServer(
    address: InetAddress,
    private val session: McpKernel.Session,
    private val pairCode: String,
    private val tools: McpTools,
    private val log: (line: String) -> Unit,
) : AutoCloseable {

    private val running = AtomicBoolean(true)
    private val serverSocket = ServerSocket(0, 8, address)

    val port: Int get() = serverSocket.localPort

    override fun close() = stop()

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket.close() }
    }

    init {
        Thread({ acceptLoop() }, "abyss-mcp").apply {
            isDaemon = true
            start()
        }
    }

    private fun acceptLoop() {
        while (running.get()) {
            val client = try {
                serverSocket.accept()
            } catch (error: IOException) {
                break
            }
            Thread({ handle(client) }, "abyss-mcp-conn").apply {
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
                val requestLine = readLine(input) ?: return
                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLine(input) ?: return
                    if (line.isEmpty()) break
                    val sep = line.indexOf(':')
                    if (sep > 0) {
                        headers[line.substring(0, sep).trim().lowercase()] = line.substring(sep + 1).trim()
                    }
                }
                val parts = requestLine.split(' ')
                if (parts.size < 3) {
                    respondJson(output, 400, """{"error":"bad request"}""")
                    return
                }
                val method = parts[0].uppercase()
                val path = parts[1]
                if (path != "/mcp") {
                    respond(output, 404, "text/plain; charset=utf-8", "not found")
                    return
                }
                when (method) {
                    "GET" -> respond(
                        output, 200, "text/plain; charset=utf-8",
                        "abyss-mcp/1 · POST /mcp · 配对经 initialize（页面上查看配对码）\n",
                    )
                    "POST" -> {
                        val length = headers["content-length"]?.toIntOrNull() ?: 0
                        if (length <= 0 || length > 1_000_000) {
                            respondJson(output, 413, """{"error":"payload too large or empty"}""")
                            return
                        }
                        val bodyBytes = ByteArray(length)
                        var read = 0
                        while (read < length) {
                            val n = input.read(bodyBytes, read, length - read)
                            if (n < 0) break
                            read += n
                        }
                        val body = bodyBytes.copyOf(read).toString(StandardCharsets.UTF_8)
                        val bearer = headers["authorization"]
                            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                            ?.substring(7)?.trim()
                        val response = runBlocking {
                            McpKernel.handle(
                                frame = McpKernel.Frame(body = body, pairCode = pairCode, bearerToken = bearer),
                                session = session,
                                tools = tools,
                            )
                        }
                        log("${socket.inetAddress.hostAddress} $method → ${response.take(80)}")
                        if (response.isEmpty()) {
                            // notifications（无 id）不回帧：204
                            respond(output, 204, "application/json", "")
                        } else {
                            respond(output, 200, "application/json", response)
                        }
                    }
                    else -> respondJson(output, 405, """{"error":"method not allowed"}""")
                }
            } catch (error: IOException) {
                // 对端断开：静默
            }
        }
    }

    private fun respond(output: java.io.OutputStream, status: Int, contentType: String, payload: String) {
        val bytes = payload.toByteArray(StandardCharsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reasonOf(status)).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Server: abyss-mcp/1\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(head.toByteArray(StandardCharsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    private fun respondJson(output: java.io.OutputStream, status: Int, payload: String) =
        respond(output, status, "application/json", payload)

    private fun reasonOf(status: Int): String = when (status) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        413 -> "Payload Too Large"
        else -> "Status $status"
    }

    private fun readLine(input: java.io.InputStream): String? {
        val buffer = StringBuilder()
        while (buffer.length < 8 * 1024) {
            val b = input.read()
            if (b < 0) return if (buffer.isEmpty()) null else buffer.toString()
            if (b == '\n'.code) {
                var line = buffer.toString()
                if (line.endsWith("\r")) line = line.dropLast(1)
                return line
            }
            buffer.append(b.toChar())
        }
        return null // 超长断连
    }
}
