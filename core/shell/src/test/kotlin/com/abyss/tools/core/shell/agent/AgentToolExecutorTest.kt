package com.abyss.tools.core.shell.agent

import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 代理工具桥（ADR-026）：目录只映射已审计命令，风险闸门在执行器落地，输出如实。 */
class AgentToolExecutorTest {

    private class FakeGateway(private val answer: (String) -> ShellResult) : ShellGateway {
        val commands = mutableListOf<String>()
        override suspend fun exec(command: String): Result<ShellResult> {
            commands += command
            return Result.success(answer(command))
        }
    }

    private fun ok(out: String = "") = ShellResult(0, out, "")
    private fun fail(code: Int = 1, err: String = "Error") = ShellResult(code, "", err)

    @Test
    fun `目录只含已登记工具且风险分级完整`() {
        val ids = AgentToolCatalog.tools.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(AgentToolCatalog.tools.any { it.risk == AgentRisk.READ_ONLY })
        assertTrue(AgentToolCatalog.tools.any { it.risk == AgentRisk.PRIVILEGED })
        assertTrue(AgentToolCatalog.tools.any { it.risk == AgentRisk.CONFIRMATION_REQUIRED })
        // 每个工具的描述都非空（代理据此选工具）
        assertTrue(AgentToolCatalog.tools.all { it.description.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun `只读工具不需要特权通道`() = runTest {
        val gateway = FakeGateway { ok("Android") }
        val result = AgentToolExecutor(gateway).execute("device.info", null, channelReady = false)
        assertTrue(result.ok)
        assertEquals(5, gateway.commands.size)
        assertTrue(gateway.commands.all { it.startsWith("getprop ") })
        assertEquals("Android\nAndroid\nAndroid\nAndroid\nAndroid", result.output)
    }

    @Test
    fun `特权工具没有通道时拒绝并给出指引`() = runTest {
        val gateway = FakeGateway { ok() }
        val result = AgentToolExecutor(gateway).execute("battery.spoof.reset", null, channelReady = false)
        assertFalse(result.ok)
        assertTrue(result.summary.contains("归墟引擎"))
        assertTrue(gateway.commands.isEmpty())
    }

    @Test
    fun `须用户确认的工具一律拒绝且不执行`() = runTest {
        val gateway = FakeGateway { ok() }
        listOf("shell.exec", "settings.put", "app.uninstall").forEach { id ->
            val result = AgentToolExecutor(gateway).execute(id, "{\"command\":\"rm -rf /\"}", channelReady = true)
            assertFalse(id, result.ok)
            assertTrue(id, result.summary.contains("确认"))
        }
        assertTrue(gateway.commands.isEmpty())
    }

    @Test
    fun `电量伪装按 AOSP 命令顺序执行并读回`() = runTest {
        val gateway = FakeGateway { ok() }
        val result = AgentToolExecutor(gateway).execute(
            "battery.spoof",
            "{\"level\":\"80\",\"status\":\"2\",\"ac\":\"true\"}",
            channelReady = true,
        )
        assertTrue(result.ok)
        assertEquals(
            listOf(
                "dumpsys battery unplug",
                "dumpsys battery set level 80",
                "dumpsys battery set status 2",
                "dumpsys battery set ac 1",
                "dumpsys battery",
            ),
            gateway.commands,
        )
    }

    @Test
    fun `参数不合法就地拒绝不进 shell`() = runTest {
        val gateway = FakeGateway { ok() }
        val executor = AgentToolExecutor(gateway)
        listOf(
            "battery.spoof" to "{\"level\":\"999\"}",
            "settings.get" to "{\"namespace\":\"global\",\"key\":\"a;rm -rf /\"}",
            "settings.get" to "{\"namespace\":\"other\",\"key\":\"x\"}",
            "app.info" to "{\"pkg\":\"x;rm -rf /\"}",
            "app.standbyBucket" to "{\"pkg\":\"com.example\",\"bucket\":\"whatever\"}",
            "logcat.tail" to "{\"lines\":\"9999\"}",
            "demoMode.battery" to "{\"level\":\"50\",\"plugged\":\"maybe\",\"powerSave\":\"false\"}",
            "demoMode.network" to "{}",
        ).forEach { (id, args) ->
            val result = executor.execute(id, args, channelReady = true)
            assertFalse("$id $args", result.ok)
            assertTrue("$id $args", result.summary.startsWith("参数不合法"))
        }
        assertTrue(gateway.commands.isEmpty())
        // 坏 JSON 同样拒绝
        assertFalse(executor.execute("settings.get", "not json", channelReady = true).ok)
    }

    @Test
    fun `命令失败即停止并如实返回退出码与原因`() = runTest {
        val gateway = FakeGateway { command ->
            if (command.startsWith("am set-standby-bucket")) fail(255, "Error: Unknown bucket") else ok("com.example")
        }
        val result = AgentToolExecutor(gateway).execute(
            "app.standbyBucket",
            "{\"pkg\":\"com.example\",\"bucket\":\"rare\"}",
            channelReady = true,
        )
        assertFalse(result.ok)
        assertTrue(result.summary.contains("255"))
        assertTrue(result.output.contains("Error: Unknown bucket"))
        // 失败后不再执行读回命令
        assertEquals(1, gateway.commands.size)
    }

    @Test
    fun `通道不可用时如实说明命令没有执行`() = runTest {
        val gateway = ShellGateway { Result.failure(IllegalStateException("通道断开")) }
        val result = AgentToolExecutor(gateway).execute("battery.status", null, channelReady = true)
        assertFalse(result.ok)
        assertTrue(result.summary.contains("没有执行"))
    }

    @Test
    fun `输出过长按上限截断并标注`() = runTest {
        val gateway = FakeGateway { ok("x".repeat(AgentToolResult.OUTPUT_LIMIT + 500)) }
        val result = AgentToolExecutor(gateway).execute("process.list", null, channelReady = true)
        assertTrue(result.ok)
        assertTrue(result.output.endsWith("…（输出过长，已截断）"))
        assertTrue(result.output.length < AgentToolResult.OUTPUT_LIMIT + 100)
    }

    @Test
    fun `特权状态查询不执行命令`() = runTest {
        val gateway = FakeGateway { ok() }
        assertTrue(AgentToolExecutor(gateway).execute("privilege.status", null, channelReady = true).ok)
        assertFalse(AgentToolExecutor(gateway).execute("privilege.status", null, channelReady = false).ok)
        assertTrue(gateway.commands.isEmpty())
    }

    @Test
    fun `描述文本列出全部工具与参数`() {
        val executor = AgentToolExecutor(ShellGateway { Result.failure(UnsupportedOperationException()) })
        val text = executor.describe()
        assertTrue(text.contains("battery.spoof"))
        // 可选参数带问号、必填参数不带
        assertTrue(text.contains("level, status?, ac?, usb?"))
        assertTrue(executor.describe("demoMode.exit")!!.contains("风险 PRIVILEGED"))
    }

    @Test
    fun `内置特权授予拒绝无障碍并转交既有授予器`() = runTest {
        var setApplied = false
        val gateway = FakeGateway { command ->
            when {
                // 写入前读回「未授予」，写入后读回「已授予」（有状态替身，贴近真实 appops）
                command.startsWith("appops get") -> ok(if (setApplied) "SYSTEM_ALERT_WINDOW: allow" else "No operations.")
                command.startsWith("appops set") -> { setApplied = true; ok() }
                command.startsWith("settings get secure") -> ok("null")
                else -> ok("")
            }
        }
        val executor = AgentToolExecutor(gateway)
        val refused = executor.execute("builtinPrivilege.grant", "{\"privilege\":\"ACCESSIBILITY\"}", channelReady = true)
        assertFalse(refused.ok)
        assertTrue(gateway.commands.isEmpty())
        val unknown = executor.execute("builtinPrivilege.grant", "{\"privilege\":\"ROOT\"}", channelReady = true)
        assertFalse(unknown.ok)
        val granted = executor.execute("builtinPrivilege.grant", "{\"privilege\":\"OVERLAY\"}", channelReady = true)
        assertTrue(granted.summary, granted.ok)
        assertTrue(granted.summary.contains("悬浮窗"))
        assertTrue(gateway.commands.any { it == "appops set com.abyss.tools SYSTEM_ALERT_WINDOW allow" })
    }
}
