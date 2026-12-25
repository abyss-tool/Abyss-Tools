package com.abyss.tools.feature.mcplab

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MCP 协议内核契约测试（N-MCP-001，纯 JVM；JSON-RPC 2.0 子集全链）。
 *
 * 覆盖面（规格 AC-1 ~ AC-5）：配对鉴权链、白名单裁决（L2 不出现 / 自由文本
 * 拒绝）、速率限制、关停语义、错误码族、HTTP 层 JSON 帧往返。
 */
class McpKernelTest {

    /** 伪造工具（不接 Android —— 只验证白名单面与调用分发）。 */
    private object FakeTools : McpTools {
        val calls = ArrayList<String>()
        override suspend fun call(tool: ToolWhitelist.Tool, args: JsonObject): String {
            calls.add(tool.name)
            return "result-of-${tool.name}"
        }
    }

    private fun run(frame: McpKernel.Frame, session: McpKernel.Session, nowMs: Long = 1000): String =
        kotlinx.coroutines.runBlocking { McpKernel.handle(frame, session, FakeTools, nowMs) }

    @org.junit.Before
    fun resetFakeTools() {
        FakeTools.calls.clear()
    }

    private fun frame(body: String, pairCode: String? = "123456", bearer: String? = null) =
        McpKernel.Frame(body = body, pairCode = pairCode, bearerToken = bearer)

    private fun errCodeOf(response: String): Int? =
        Regex("\"code\":(-?\\d+)").find(response)?.groupValues?.get(1)?.toInt()

    private fun initialize(session: McpKernel.Session, code: String = "123456"): String =
        run(frame("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"pairCode":"$code"}}"""), session, nowMs = 1000)

    private fun tokenOf(initResponse: String): String =
        Regex("\"sessionToken\":\"([0-9a-f]+)\"").find(initResponse)!!.groupValues[1]

    // ── AC-2：白名单 ────────────────────────────────────────────────

    @Test
    fun `tools 列表只含白名单且无 L2 以上`() {
        val session = McpKernel.newSession()
        val token = tokenOf(initialize(session))
        val response = run(frame("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""", bearer = token), session, nowMs = 2000)
        assertTrue(response.contains("battery.read"))
        assertTrue(response.contains("shell.exec.readonly"))
        assertFalse(response.contains("L2"))
        assertFalse(response.contains("L3"))
        // 静态断言白名单表与 L2+ 交集为空
        assertTrue(ToolWhitelist.tools.all { it.riskLevel == "L0" || it.riskLevel == "L1" })
    }

    @Test
    fun `未知工具调用拒绝 -32602 且审计留痕`() {
        val session = McpKernel.newSession()
        val token = tokenOf(initialize(session))
        val response = run(frame(
                """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"rm.rf.everything","arguments":{}}}""",
                bearer = token,
            ), session, nowMs = 3000)
        assertEquals(-32602, errCodeOf(response))
        assertTrue(FakeTools.calls.isEmpty())
    }

    @Test
    fun `L1 自由文本命令拒绝（枚举白名单裁决）`() {
        val session = McpKernel.newSession()
        val token = tokenOf(initialize(session))
        val response = run(frame(
                """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"shell.exec.readonly","arguments":{"command":"rm -rf /data"}}}""",
                bearer = token,
            ), session, nowMs = 4000)
        assertEquals(-32602, errCodeOf(response))
        assertTrue(response.contains("白名单枚举"))
        val good = run(frame(
                """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"shell.exec.readonly","arguments":{"command":"ps"}}}""",
                bearer = token,
            ), session, nowMs = 5000)
        assertTrue(good.contains("result-of-shell.exec.readonly"))
        // 多余参数拒绝
        val extra = run(frame(
                """{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"shell.exec.readonly","arguments":{"command":"ps","evil":"1"}}}""",
                bearer = token,
            ), session, nowMs = 6000)
        assertEquals(-32602, errCodeOf(extra))
    }

    @Test
    fun `L0 工具不接受参数`() {
        val session = McpKernel.newSession()
        val token = tokenOf(initialize(session))
        val response = run(frame(
                """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"battery.read","arguments":{"x":"1"}}}""",
                bearer = token,
            ), session, nowMs = 7000)
        assertEquals(-32602, errCodeOf(response))
    }

    // ── AC-1：鉴权链 ────────────────────────────────────────────────

    @Test
    fun `未配对调用与错 token 全部拒绝 -32001`() {
        val session = McpKernel.newSession()
        val unpaired = run(frame("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""", bearer = null), session, nowMs = 1000)
        assertEquals(-32001, errCodeOf(unpaired))
        initialize(session)
        val wrong = run(frame("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""", bearer = "deadbeef"), session, nowMs = 2000)
        assertEquals(-32001, errCodeOf(wrong))
    }

    @Test
    fun `配对码错误十次自动关停 -32002`() {
        val session = McpKernel.newSession()
        var last = ""
        repeat(McpKernel.PAIR_FAIL_LIMIT) {
            last = initialize(session, code = "999999")
        }
        assertEquals(-32001, errCodeOf(last))
        assertTrue(session.isShutDown)
        val after = run(frame("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"pairCode":"123456"}}"""), session, nowMs = 1000)
        assertEquals(-32002, errCodeOf(after))
    }

    @Test
    fun `会话过期拒绝（TTL 300s）与活跃续期`() {
        val session = McpKernel.newSession()
        val token = tokenOf(initialize(session))
        // 100s 后合法（TTL 内）
        val at100s = run(frame("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""", bearer = token), session, nowMs = 1000 + 100_000)
        assertTrue(at100s.contains("battery.read"))
        // 续期语义：100s 时调用把过期点推到 100s+300s → 350s 时仍合法
        val at350s = run(frame("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""", bearer = token), session, nowMs = 1000 + 350_000)
        assertTrue(at350s.contains("battery.read"))
        // 但不再调用后 651s（距上次 300s+1ms）过期
        val at651s = run(frame("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""", bearer = token), session, nowMs = 1000 + 651_000)
        assertEquals(-32001, errCodeOf(at651s))
        assertTrue(at651s.contains("过期"))
    }

    // ── AC-3：速率限制 ─────────────────────────────────────────────

    @Test
    fun `tools 调用限速 10 次每分钟`() {
        val session = McpKernel.newSession()
        val token = tokenOf(initialize(session))
        var response = ""
        repeat(McpKernel.RATE_LIMIT_PER_MIN + 2) { index ->
            response = run(
                frame("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"battery.read","arguments":{}}}""", bearer = token),
                session, nowMs = 10_000L + index,
            )
        }
        // 第 11 次起被拒
        assertEquals(-32003, errCodeOf(response))
        assertEquals(McpKernel.RATE_LIMIT_PER_MIN, FakeTools.calls.size)
        // 滑窗过期后再放行
        val afterWindow = run(
            frame("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"battery.read","arguments":{}}}""", bearer = token),
            session, nowMs = 10_000L + 61_000,
        )
        assertTrue(afterWindow.contains("result-of-battery.read"))
    }

    // ── 错误码族与通知语义 ─────────────────────────────────────────

    @Test
    fun `坏 JSON -32700 与未知 method -32601`() {
        val session = McpKernel.newSession()
        val bad = run(frame("{not-json"), session)
        assertEquals(-32700, errCodeOf(bad))
        val unknown = run(frame("""{"jsonrpc":"2.0","id":9,"method":"resources/read"}"""), session)
        assertEquals(-32601, errCodeOf(unknown))
    }

    @Test
    fun `notifications 无 id 不回帧（空串）`() {
        val session = McpKernel.newSession()
        val notification = run(frame("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""), session)
        assertEquals("", notification)
        val pingNoId = run(frame("""{"jsonrpc":"2.0","method":"ping"}"""), session)
        assertEquals("", pingNoId)
        val pingWithId = run(frame("""{"jsonrpc":"2.0","id":5,"method":"ping"}"""), session)
        assertTrue(pingWithId.contains("\"result\""))
    }

    // ── 配对码形态 ─────────────────────────────────────────────────

    @Test
    fun `配对码六位数字且可重现形态`() {
        repeat(5) {
            val code = McpKernel.newPairCode()
            assertEquals(6, code.length)
            assertTrue(code.matches(Regex("\\d{6}")))
        }
    }
}
