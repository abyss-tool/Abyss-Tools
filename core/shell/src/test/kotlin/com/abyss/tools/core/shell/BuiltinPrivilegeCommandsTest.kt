package com.abyss.tools.core.shell

import com.abyss.tools.core.shell.BuiltinPrivilegeCommands.Privilege
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置特权：命令拼装、读回判定与「读取 → 写入 → 读回」的授予流程（假网关，零设备）。 */
class BuiltinPrivilegeCommandsTest {

    private class ScriptedGateway : ShellGateway {
        val executed = mutableListOf<String>()
        private val scripts = HashMap<String, MutableList<ShellResult>>()
        private val failing = mutableSetOf<String>()

        fun on(command: String, vararg results: ShellResult) {
            scripts.getOrPut(command) { mutableListOf() }.addAll(results)
        }

        fun fail(command: String) {
            failing += command
        }

        override suspend fun exec(command: String): Result<ShellResult> {
            executed += command
            if (command in failing) return Result.failure(ShizukuUnavailableException("Shizuku 未运行"))
            val queue = scripts[command]
            val result = when {
                queue == null -> ShellResult(0, "", "")
                queue.size > 1 -> queue.removeAt(0)
                else -> queue.first()
            }
            return Result.success(result)
        }
    }

    private val pkg = "com.abyss.tools"
    private val listener = "com.abyss.tools.feature.statusbar.StatusBarListenerService"
    private val accessibility = "com.abyss.tools.privilege.AbyssAccessibilityService"

    private fun rejected(block: () -> Unit): Boolean = try {
        block()
        false
    } catch (expected: IllegalArgumentException) {
        true
    }

    @Test
    fun `命令拼装 - 三类权限的读取与写入`() {
        assertEquals("appops get com.abyss.tools SYSTEM_ALERT_WINDOW", BuiltinPrivilegeCommands.read(Privilege.OVERLAY, pkg))
        assertEquals(
            listOf("appops set com.abyss.tools REQUEST_INSTALL_PACKAGES allow"),
            BuiltinPrivilegeCommands.writes(Privilege.INSTALL_UNKNOWN, pkg),
        )
        assertEquals("appops get com.abyss.tools GET_USAGE_STATS", BuiltinPrivilegeCommands.read(Privilege.USAGE_STATS, pkg))
        assertEquals(
            listOf("cmd notification allow_listener $pkg/$listener"),
            BuiltinPrivilegeCommands.writes(Privilege.NOTIFICATION_ACCESS, pkg, listener),
        )
        assertNull("appops 权限不需要备用写法", BuiltinPrivilegeCommands.fallback(Privilege.OVERLAY, pkg))
    }

    @Test
    fun `命令拼装 - 包名与服务类名过不了安全边界就拒绝`() {
        assertTrue(rejected { BuiltinPrivilegeCommands.read(Privilege.OVERLAY, "--help") })
        assertTrue(rejected { BuiltinPrivilegeCommands.read(Privilege.OVERLAY, "com.abyss.tools;id") })
        assertTrue(rejected { BuiltinPrivilegeCommands.writes(Privilege.NOTIFICATION_ACCESS, pkg, "Listener;id") })
        assertTrue(rejected { BuiltinPrivilegeCommands.writes(Privilege.NOTIFICATION_ACCESS, "-x", listener) })
        assertTrue("没有服务类名时拒绝", rejected { BuiltinPrivilegeCommands.writes(Privilege.NOTIFICATION_ACCESS, pkg, null) })
    }

    @Test
    fun `读回 - appops 模式`() {
        fun granted(raw: String) = BuiltinPrivilegeCommands.parse(Privilege.OVERLAY, pkg, raw = raw).granted
        assertTrue(granted("SYSTEM_ALERT_WINDOW: allow"))
        assertTrue("大小写与缩进不敏感", granted("  system_alert_window: ALLOW\n"))
        assertFalse("从未设置不算已授予", granted("No operations."))
        assertFalse(granted("SYSTEM_ALERT_WINDOW: default"))
        assertFalse(granted("SYSTEM_ALERT_WINDOW: deny"))
        assertFalse("别的操作不算", granted("REQUEST_INSTALL_PACKAGES: allow"))
        assertFalse(granted(""))
    }

    @Test
    fun `读回 - 授权列表的三种写法都认`() {
        fun granted(raw: String) = BuiltinPrivilegeCommands.parse(Privilege.NOTIFICATION_ACCESS, pkg, listener, raw).granted
        assertTrue(granted(listener))
        assertTrue(granted("$pkg/$listener"))
        assertTrue(granted("com.other/.Other:$pkg.$listener"))
        assertFalse("系统里一个都没有", granted("null"))
        assertFalse(granted("com.other/.Other"))
        assertFalse(granted(""))
    }

    @Test
    fun `无障碍 - 保留系统里已有的服务并打开总开关`() {
        val writes = BuiltinPrivilegeCommands.writes(Privilege.ACCESSIBILITY, pkg, accessibility, "com.other/.Svc:null")
        assertEquals(
            listOf(
                "settings put secure enabled_accessibility_services 'com.other/.Svc:$pkg/$accessibility'",
                "settings put secure accessibility_enabled 1",
            ),
            writes,
        )
        assertEquals(
            "已经启用的服务不重复追加",
            "settings put secure enabled_accessibility_services '$pkg/$accessibility'",
            BuiltinPrivilegeCommands.writes(Privilege.ACCESSIBILITY, pkg, accessibility, accessibility).first()
                .removePrefix("settings put secure enabled_accessibility_services "),
        )
    }

    @Test
    fun `通知访问备用写法 - 追加而不是覆盖已有的监听器`() {
        assertEquals(
            "settings put secure enabled_notification_listeners 'com.other/.L:$pkg/$listener'",
            BuiltinPrivilegeCommands.fallback(Privilege.NOTIFICATION_ACCESS, pkg, listener, "com.other/.L"),
        )
    }

    @Test
    fun `授予流程 - 已经授予就不再写入`() {
        val gateway = ScriptedGateway()
        gateway.on("appops get $pkg SYSTEM_ALERT_WINDOW", ShellResult(0, "SYSTEM_ALERT_WINDOW: allow", ""))
        val outcome = runBlocking { BuiltinPrivilegeRunner(gateway).grant(Privilege.OVERLAY, pkg) }
        assertTrue(outcome is BuiltinPrivilegeRunner.Outcome.AlreadyGranted)
        assertEquals(1, gateway.executed.size)
    }

    @Test
    fun `授予流程 - 写入后读回一致才算授予`() {
        val gateway = ScriptedGateway()
        val read = "appops get $pkg REQUEST_INSTALL_PACKAGES"
        gateway.on(read, ShellResult(0, "No operations.", ""), ShellResult(0, "REQUEST_INSTALL_PACKAGES: allow", ""))
        val outcome = runBlocking { BuiltinPrivilegeRunner(gateway).grant(Privilege.INSTALL_UNKNOWN, pkg) }
        assertEquals(BuiltinPrivilegeRunner.Outcome.Granted(Privilege.INSTALL_UNKNOWN, "写入后读回一致"), outcome)
        assertEquals(listOf(read, "appops set $pkg REQUEST_INSTALL_PACKAGES allow", read), gateway.executed)
    }

    @Test
    fun `授予流程 - 通知访问的主写法无效时改用备用写法`() {
        val gateway = ScriptedGateway()
        val read = "settings get secure enabled_notification_listeners"
        gateway.on(read, ShellResult(0, "null", ""), ShellResult(0, "null", ""), ShellResult(0, listener, ""))
        val outcome = runBlocking { BuiltinPrivilegeRunner(gateway).grant(Privilege.NOTIFICATION_ACCESS, pkg, listener) }
        assertEquals(BuiltinPrivilegeRunner.Outcome.Granted(Privilege.NOTIFICATION_ACCESS, "备用写法写入后读回一致"), outcome)
        assertEquals(listOf(read, "cmd notification allow_listener $pkg/$listener", read, read, read).size, gateway.executed.size)
        assertTrue(gateway.executed[3].startsWith("settings put secure enabled_notification_listeners "))
    }

    @Test
    fun `授予流程 - 读回仍不一致、写入被拒、通道不可用都不算授予`() {
        val read = "appops get $pkg GET_USAGE_STATS"
        val set = "appops set $pkg GET_USAGE_STATS allow"

        val stale = ScriptedGateway()
        stale.on(read, ShellResult(0, "No operations.", ""))
        val unchanged = runBlocking { BuiltinPrivilegeRunner(stale).grant(Privilege.USAGE_STATS, pkg) }
        assertTrue((unchanged as BuiltinPrivilegeRunner.Outcome.Failed).reason.contains("仍不一致"))

        val denied = ScriptedGateway()
        denied.on(read, ShellResult(0, "No operations.", ""))
        denied.on(set, ShellResult(1, "", "Error: Bad call\n"))
        val rejected = runBlocking { BuiltinPrivilegeRunner(denied).grant(Privilege.USAGE_STATS, pkg) } as BuiltinPrivilegeRunner.Outcome.Failed
        assertTrue(rejected.reason, rejected.reason.contains("Bad call"))

        val offline = ScriptedGateway()
        offline.fail(read)
        val unreachable = runBlocking { BuiltinPrivilegeRunner(offline).grant(Privilege.USAGE_STATS, pkg) } as BuiltinPrivilegeRunner.Outcome.Failed
        assertTrue(unreachable.reason, unreachable.reason.contains("特权通道不可用"))
        assertEquals("通道不可用时只试了第一条命令", 1, offline.executed.size)
    }
}
