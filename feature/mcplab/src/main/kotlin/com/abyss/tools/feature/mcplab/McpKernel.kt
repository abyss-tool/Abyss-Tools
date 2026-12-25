package com.abyss.tools.feature.mcplab

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import java.security.SecureRandom

/**
 * MCP 协议内核（N-MCP-001，纯 Kotlin —— 可单测；JSON-RPC 2.0 子集）。
 *
 * 方法子集：initialize（配对码换会话 token）/ tools/list / tools/call /
 * notifications（ping）。
 *
 * 三重闸门（诚实边界，与规格 §4 同源，页面文案同步声明）：
 *  1. **工具白名单**（[ToolWhitelist] 硬编码表）：只有 L0/L1 只读能力；
 *     未知工具 / args 越权 → `-32602` 且审计留痕 —— **AI 输入不构成自由执行
 *     通道**（tools/call 没有任何自由 shell 文本形态；L1 的命令是白名单
 *     枚举值，不是字符串拼接）；
 *  2. **鉴权**：6 位配对码（页面生成，经 [handle] 参数注入——无全局态）→
 *     initialize 换会话 token（TTL [SESSION_TTL_MS]，调用即续期）；后续帧的
 *     Bearer token 缺失 / 不符 / 过期 → `-32001`；配对码连错
 *     [PAIR_FAIL_LIMIT] 次 → 会话关停（页面停服）；
 *  3. **速率限制**：[RATE_LIMIT_PER_MIN] 次每分钟（滑窗），超限 → `-32003`。
 *
 * 错误码：`-32700` 坏 JSON / `-32601` 未知 method / `-32602` 未知工具或
 * 越权 / `-32001` 鉴权失败 / `-32002` 已关停 / `-32003` 限速 / `-32603` 内部。
 */
object McpKernel {

    const val SESSION_TTL_MS: Long = 300_000
    const val RATE_LIMIT_PER_MIN: Int = 10
    const val PAIR_FAIL_LIMIT: Int = 10
    const val JSONRPC_VERSION = "2.0"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val secureRandom = SecureRandom()

    // ── 协议帧 ──────────────────────────────────────────────────────

    @Serializable
    data class RpcRequest(
        val jsonrpc: String? = null,
        val id: JsonElement? = null,
        val method: String? = null,
        val params: JsonObject? = null,
    )

    @Serializable
    data class RpcError(val code: Int, val message: String)

    @Serializable
    data class RpcResponse(
        val jsonrpc: String = JSONRPC_VERSION,
        val id: JsonElement? = null,
        val result: JsonElement? = null,
        val error: RpcError? = null,
    )

    /** 会话状态（页面 / 测试持有 —— 内核无全局态，全部经 [handle] 参数）。 */
    class Session {
        internal var token: String? = null
        internal var expiresAtMs: Long = 0
        internal var pairFails: Int = 0
        internal var shutDown: Boolean = false
        internal val callTimesMs = ArrayDeque<Long>()

        val paired: Boolean get() = token != null
        val isShutDown: Boolean get() = shutDown
        val failCount: Int get() = pairFails
    }

    fun newSession(): Session = Session()

    fun newPairCode(): String = "%06d".format(secureRandom.nextInt(1_000_000))

    // ── 处理入口 ────────────────────────────────────────────────────

    data class Frame(
        val body: String,
        /** 当期配对码（页面注入）；null = 服务未开启。 */
        val pairCode: String?,
        /** 本帧携带的 Bearer token（HTTP Authorization 头解析后）。 */
        val bearerToken: String?,
    )

    /** 处理一帧 → 响应 JSON（notifications 无 id 的帧返回空串 —— 不回帧）。 */
    suspend fun handle(
        frame: Frame,
        session: Session,
        tools: McpTools,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val request = try {
            json.decodeFromString(RpcRequest.serializer(), frame.body)
        } catch (error: Exception) {
            return errorResponse(id = null, code = -32700, message = "请求体不是合法的 JSON-RPC 帧")
        }
        val id = request.id
        if (session.shutDown) {
            return errorResponse(id, -32002, "服务已因配对码连续错误关停，请重新开启")
        }
        val method = request.method ?: return errorResponse(id, -32601, "缺少 method")
        return when (method) {
            "initialize" -> initialize(request, frame, session, nowMs)
            "tools/list", "tools/call" -> {
                // 鉴权：Bearer 与会话 token 匹配 + 未过期（调用即续期）
                val expected = session.token
                if (expected == null) {
                    errorResponse(id, -32001, "尚未配对（先 initialize 换取会话 token）")
                } else if (frame.bearerToken != expected) {
                    DiagnosticsLog.warn(
                        DiagnosticsLog.Kind.MCP,
                        subject = "mcp",
                        message = "鉴权失败：Bearer token 不符",
                    )
                    errorResponse(id, -32001, "会话 token 不正确")
                } else if (nowMs > session.expiresAtMs) {
                    errorResponse(id, -32001, "会话已过期，请重新配对")
                } else {
                    session.expiresAtMs = nowMs + SESSION_TTL_MS // 活跃续期
                    if (method == "tools/list") toolList(request)
                    else rateLimited(session, nowMs) { toolCall(request, tools) }
                }
            }
            "notifications/initialized" -> "" // 通知不回帧
            "ping" -> if (id == null) "" else okResponse(id, buildJsonObject { })
            else -> errorResponse(id, -32601, "未知 method：$method")
        }
    }

    private suspend fun initialize(request: RpcRequest, frame: Frame, session: Session, nowMs: Long): String {
        val presented = (frame.body.let {
            request.params?.get("pairCode") as? JsonPrimitive
        })?.content
        if (presented == null) {
            return errorResponse(request.id, -32001, "initialize 需要 pairCode 参数")
        }
        val expected = frame.pairCode ?: return errorResponse(request.id, -32001, "服务未开启")
        if (presented != expected) {
            session.pairFails++
            if (session.pairFails >= PAIR_FAIL_LIMIT) {
                session.shutDown = true
                DiagnosticsLog.error(
                    DiagnosticsLog.Kind.MCP,
                    subject = "mcp",
                    message = "配对码连续错误 ${session.pairFails} 次，服务自动关停",
                )
            }
            return errorResponse(request.id, -32001, "配对码不正确（剩余尝试 ${PAIR_FAIL_LIMIT - session.pairFails}）")
        }
        session.pairFails = 0
        session.token = newToken()
        session.expiresAtMs = nowMs + SESSION_TTL_MS
        DiagnosticsLog.info(
            DiagnosticsLog.Kind.MCP,
            subject = "mcp",
            message = "配对成功，会话 token 已签发（TTL ${SESSION_TTL_MS / 1000}s）",
        )
        return okResponse(
            request.id,
            buildJsonObject {
                put("sessionToken", JsonPrimitive(session.token!!))
                put("expiresInMs", JsonPrimitive(SESSION_TTL_MS))
                put("server", JsonPrimitive("abyss-mcp/1"))
            },
        )
    }

    private suspend fun rateLimited(session: Session, nowMs: Long, block: suspend () -> String): String {
        while (session.callTimesMs.isNotEmpty() && nowMs - session.callTimesMs.first() > 60_000) {
            session.callTimesMs.removeFirst()
        }
        if (session.callTimesMs.size >= RATE_LIMIT_PER_MIN) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.MCP,
                subject = "mcp",
                message = "速率超限（${RATE_LIMIT_PER_MIN}/分钟），本次调用被拒绝",
            )
            return errorResponse(null, -32003, "调用过于频繁（上限 ${RATE_LIMIT_PER_MIN} 次/分钟）")
        }
        session.callTimesMs.addLast(nowMs)
        return block()
    }

    private fun toolList(request: RpcRequest): String = okResponse(
        request.id,
        buildJsonArray {
            ToolWhitelist.tools.forEach { tool ->
                add(
                    buildJsonObject {
                        put("name", JsonPrimitive(tool.name))
                        put("description", JsonPrimitive(tool.description))
                        put("riskLevel", JsonPrimitive(tool.riskLevel))
                    },
                )
            }
        },
    )

    private suspend fun toolCall(request: RpcRequest, tools: McpTools): String {
        val name = (request.params?.get("name") as? JsonPrimitive)?.content
            ?: return errorResponse(request.id, -32602, "tools/call 需要 name 参数")
        val args = request.params?.get("arguments") as? JsonObject ?: JsonObject(emptyMap())
        val tool = ToolWhitelist.tools.firstOrNull { it.name == name }
        if (tool == null) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.MCP,
                subject = "mcp",
                message = "拒绝未知工具调用：$name",
            )
            return errorResponse(request.id, -32602, "未知工具：$name（不在只读白名单内）")
        }
        val verdict = ToolWhitelist.verdict(tool, args)
        if (verdict != null) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.MCP,
                subject = "mcp",
                message = "拒绝越权调用 $name：$verdict",
            )
            return errorResponse(request.id, -32602, verdict)
        }
        val outcome = try {
            tools.call(tool, args)
        } catch (error: Exception) {
            DiagnosticsLog.error(
                DiagnosticsLog.Kind.MCP,
                subject = "mcp",
                message = "工具 $name 执行失败：${error.message}",
            )
            return errorResponse(request.id, -32603, "工具执行失败：${error.message ?: "内部错误"}")
        }
        DiagnosticsLog.info(
            DiagnosticsLog.Kind.MCP,
            subject = "mcp",
            message = "工具调用 $name 完成（${outcome.length} 字节结果）",
        )
        return okResponse(
            request.id,
            buildJsonObject {
                put(
                    "content",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("type", JsonPrimitive("text"))
                                put("text", JsonPrimitive(outcome))
                            },
                        )
                    },
                )
            },
        )
    }

    // ── 帧构造 ──────────────────────────────────────────────────────

    internal fun okResponse(id: JsonElement?, result: JsonElement): String =
        json.encodeToString(RpcResponse.serializer(), RpcResponse(id = id, result = result))

    internal fun errorResponse(id: JsonElement?, code: Int, message: String): String =
        json.encodeToString(RpcResponse.serializer(), RpcResponse(id = id, error = RpcError(code, message)))

    private fun newToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
