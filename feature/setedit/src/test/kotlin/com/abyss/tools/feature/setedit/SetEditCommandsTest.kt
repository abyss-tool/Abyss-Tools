package com.abyss.tools.feature.setedit

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SetEdit 内核契约测试（N-SETE-001，纯 JVM）。
 *
 * 伪造网关回放读回值，钉死 VerifiedAction 指令序列与回滚语义（NetTuneActions
 * 同款纪律）；解析 / 类型推断 / 输入校验 / 注入面收敛逐项断言。
 */
class SetEditCommandsTest {

    // ── 命令形态（钉死）─────────────────────────────────────────────

    @Test
    fun `命令形态钉死（含值的单引号引用）`() {
        assertEquals("settings list system", SetEditCommands.list(SetEditCommands.Namespace.SYSTEM))
        assertEquals("settings get global device_name", SetEditCommands.get(SetEditCommands.Namespace.GLOBAL, "device_name"))
        assertEquals(
            "settings put secure my_key 'hello world'",
            SetEditCommands.put(SetEditCommands.Namespace.SECURE, "my_key", "hello world"),
        )
        try {
            SetEditCommands.put(SetEditCommands.Namespace.SECURE, "my key", "hello world")
            org.junit.Assert.fail("带空格的键名必须被白名单拒绝")
        } catch (expected: IllegalArgumentException) {
        }
        assertEquals("settings delete system some_key", SetEditCommands.delete(SetEditCommands.Namespace.SYSTEM, "some_key"))
    }

    @Test
    fun `键名白名单拒绝注入`() {
        try {
            SetEditCommands.put(SetEditCommands.Namespace.GLOBAL, "a; rm -rf /", "1")
            org.junit.Assert.fail("注入样键名必须被拒绝")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("非法"))
        }
    }

    // ── 列表解析 ────────────────────────────────────────────────────

    @Test
    fun `列表解析·值内等号与空格保留`() {
        val dump = """
            window_animation_scale=1.0
            device_name=Pixel=8 Pro
            null_key=null
            empty_note=
            bad line without equals
        """.trimIndent()
        val (rows, skipped) = SetEditCommands.parseList(dump, SetEditCommands.Namespace.GLOBAL)
        assertEquals(4, rows.size)
        assertEquals(1, skipped)
        val byKey = rows.associateBy { it.key }
        assertEquals("1.0", byKey.getValue("window_animation_scale").value)
        // 值内等号不截断（首个 = 分割）
        assertEquals("Pixel=8 Pro", byKey.getValue("device_name").value)
        // null 字面量归 null；空串是合法值
        assertNull(byKey.getValue("null_key").value)
        assertEquals("", byKey.getValue("empty_note").value)
    }

    @Test
    fun `列表解析·CRLF 与空输入`() {
        val (rows, skipped) = SetEditCommands.parseList("a=1\r\nb=2\r\n", SetEditCommands.Namespace.SYSTEM)
        assertEquals(2, rows.size)
        assertEquals(0, skipped)
        val empty = SetEditCommands.parseList("", SetEditCommands.Namespace.SECURE)
        assertTrue(empty.first.isEmpty())
    }

    // ── 类型推断与输入校验 ──────────────────────────────────────────

    @Test
    fun `类型推断四态`() {
        assertEquals(SetEditCommands.ValueType.NULL, SetEditCommands.inferType(null))
        assertEquals(SetEditCommands.ValueType.NULL, SetEditCommands.inferType("null"))
        assertEquals(SetEditCommands.ValueType.INT, SetEditCommands.inferType("42"))
        assertEquals(SetEditCommands.ValueType.INT, SetEditCommands.inferType("-7"))
        assertEquals(SetEditCommands.ValueType.FLOAT, SetEditCommands.inferType("1.5"))
        assertEquals(SetEditCommands.ValueType.FLOAT, SetEditCommands.inferType("-0.75"))
        assertEquals(SetEditCommands.ValueType.STRING, SetEditCommands.inferType("hello"))
        assertEquals(SetEditCommands.ValueType.STRING, SetEditCommands.inferType("1.2.3"))
    }

    @Test
    fun `新值校验·int 键只收整数`() {
        val intKey = SetEditCommands.SettingsKey(SetEditCommands.Namespace.SYSTEM, "k", "42")
        assertNull(SetEditCommands.validateNewValue(intKey, "100"))
        assertNull(SetEditCommands.validateNewValue(intKey, "-3"))
        assertTrue(SetEditCommands.validateNewValue(intKey, "1.5")!!.contains("整数"))
        assertTrue(SetEditCommands.validateNewValue(intKey, "abc")!!.contains("整数"))
        assertTrue(SetEditCommands.validateNewValue(intKey, "")!!.contains("空"))
    }

    @Test
    fun `新值校验·float 键收数字（整数形态放行）`() {
        val floatKey = SetEditCommands.SettingsKey(SetEditCommands.Namespace.SYSTEM, "k", "1.5")
        assertNull(SetEditCommands.validateNewValue(floatKey, "2.25"))
        assertNull(SetEditCommands.validateNewValue(floatKey, "3"))
        assertTrue(SetEditCommands.validateNewValue(floatKey, "fast")!!.contains("数字"))
    }

    @Test
    fun `新值校验·字符串与 null 键自由输入`() {
        val strKey = SetEditCommands.SettingsKey(SetEditCommands.Namespace.SECURE, "k", "hello world")
        assertNull(SetEditCommands.validateNewValue(strKey, "任意 值 都行"))
        val nullKey = SetEditCommands.SettingsKey(SetEditCommands.Namespace.GLOBAL, "k", null)
        assertNull(SetEditCommands.validateNewValue(nullKey, "1"))
        assertNull(SetEditCommands.validateNewValue(nullKey, "abc"))
    }

    // ── 红名单 / 哨兵键 ────────────────────────────────────────────

    @Test
    fun `危险键红名单与哨兵键路由表`() {
        assertTrue(SetEditCommands.dangerousKeys.containsKey("adb_enabled"))
        assertTrue(SetEditCommands.dangerousKeys.containsKey("usb_debugging"))
        assertEquals("location-disguise", SetEditCommands.sentinelKeys["mock_location"])
        // 哨兵与红名单不重叠（语义互斥：路由的不再就地编辑）
        assertTrue(SetEditCommands.sentinelKeys.keys.none { it in SetEditCommands.dangerousKeys })
    }

    // ── VerifiedAction 指令序列（伪造网关回放）─────────────────────

    /** 伪造网关：记录命令序列，按预设映射返回结果。 */
    private class FakeGateway(private val responses: Map<String, Pair<Int, String>>) : com.abyss.tools.core.shell.ShellGateway {
        val commands = ArrayList<String>()

        override suspend fun exec(command: String): Result<com.abyss.tools.core.shell.ShellResult> {
            commands += command
            val (code, out) = responses[command] ?: (0 to "")
            return kotlin.Result.success(
                com.abyss.tools.core.shell.ShellResult(exitCode = code, stdout = out, stderr = ""),
            )
        }
    }

    @Test
    fun `put 动作生成 apply 与 verify 指令序列`() {
        val gateway = FakeGateway(
            mapOf(
                "settings put system scale '0'" to (0 to ""),
                "settings get system scale" to (0 to "0"),
            ),
        )
        val action = SetEditActions.put(gateway, SetEditCommands.Namespace.SYSTEM, "scale", "1", "0")
        val verify = runBlocking {
            action.apply()
            action.verify()
        }
        assertEquals(listOf("settings put system scale '0'", "settings get system scale"), gateway.commands)
        assertEquals("0", verify)
        assertTrue(action.expect("0"))
        assertTrue(!action.expect("1"))
    }

    @Test
    fun `put 回滚·旧值为 null 走 delete`() {
        val gateway = FakeGateway(mapOf("settings delete global k" to (0 to "")))
        val action = SetEditActions.put(gateway, SetEditCommands.Namespace.GLOBAL, "k", null, "1")
        runBlocking { action.rollback() }
        assertEquals(listOf("settings delete global k"), gateway.commands)
    }

    @Test
    fun `put 回滚·旧值非空写回旧值`() {
        val gateway = FakeGateway(mapOf("settings put global k 'old'" to (0 to "")))
        val action = SetEditActions.put(gateway, SetEditCommands.Namespace.GLOBAL, "k", "old", "new")
        runBlocking { action.rollback() }
        assertEquals(listOf("settings put global k 'old'"), gateway.commands)
    }

    @Test
    fun `delete 动作读回 null 才算生效，回滚写回旧值`() {
        val gateway = FakeGateway(
            mapOf(
                "settings delete system k" to (0 to ""),
                "settings get system k" to (0 to "null"),
                "settings put system k 'old'" to (0 to ""),
            ),
        )
        val action = SetEditActions.delete(gateway, SetEditCommands.Namespace.SYSTEM, "k", "old")
        runBlocking {
            action.apply()
            assertNull(action.verify())
            action.rollback()
        }
        assertTrue(action.expect(null))
        assertEquals(
            listOf("settings delete system k", "settings get system k", "settings put system k 'old'"),
            gateway.commands,
        )
    }
}
