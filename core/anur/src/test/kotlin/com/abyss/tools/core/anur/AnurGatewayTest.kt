package com.abyss.tools.core.anur

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 能力网关：模块能干什么的唯一出口。用假执行器把「最终交给权限源的命令」逐条录下来比对，
 * 重点验证裁决顺序、失败即拒绝（不写没有回滚的状态）与回滚票据。
 */
class AnurGatewayTest {

    /** 假的特权执行器：记下每条命令，按预设回话。 */
    private class FakeExecutor(
        override var availability: AnurAvailability = AnurAvailability(shizuku = true, root = false, sdkInt = 34),
    ) : AnurCapabilityExecutor {
        val commands = ArrayList<String>()
        val hostCalls = ArrayList<Pair<String, Map<String, String>>>()

        /** `settings get` 的回话：null 表示命令失败。 */
        var readValue: String? = "old"

        /** 写命令的成败与错误。 */
        var writeOk = true
        var writeError = "Permission denied"

        /** 以这个前缀开头的命令直接抛异常。 */
        var throwOn: String? = null

        override suspend fun shell(command: String, provider: AnurProvider, ctx: AnurCallContext): AnurExecResult {
            commands += command
            if (throwOn != null && command.startsWith(throwOn!!)) throw IllegalStateException("boom")
            // 读旧值的命令：settings get … 与 cmd media_session volume … --get
            if (command.startsWith("settings get ") || command.endsWith(" --get")) {
                val value = readValue ?: return AnurExecResult.failed("shell rejected")
                return AnurExecResult(ok = true, stdout = value)
            }
            return if (writeOk) AnurExecResult(ok = true, stdout = "") else AnurExecResult.failed(writeError)
        }

        override suspend fun host(spec: AnurCapabilitySpec, args: Map<String, String>, ctx: AnurCallContext): AnurExecResult {
            hostCalls += spec.tag to args
            return AnurExecResult(ok = true, value = spec.hostHandler)
        }
    }

    /** 一套接线：可控时钟 + 假执行器 + 可切换的 L2 确认。 */
    private class Rig {
        var now = 1_000_000L
        val executor = FakeExecutor()
        var consentAnswer = true
        val consentAsks = ArrayList<Triple<String, String, String>>()
        val consent = AnurL2Consent { moduleId, spec, summary ->
            consentAsks += Triple(moduleId, spec.tag, summary)
            consentAnswer
        }
        val reverts = AnurRevertBook { now }
        val audit = AnurAuditLog()
        val gateway = AnurCapabilityGateway(
            executor = executor,
            consent = consent,
            reverts = reverts,
            audit = audit,
            clock = { now },
            selfPackageName = "com.abyss.tools",
        )
    }

    private val id = "com.example.toy.demo"

    private fun ctx(
        declared: Set<String>,
        mode: AnurRunMode = AnurRunMode.ACTION,
        l1: Set<String> = emptySet(),
        autoRevert: Int? = 60,
        ephemeral: Boolean = false,
    ) = AnurCallContext(id, "run-1", declared, l1, mode, autoRevert, ephemeral)

    private suspend fun Rig.call(tag: String, args: Map<String, Any?> = emptyMap(), c: AnurCallContext): AnurCallOutcome =
        gateway.call(c, tag, args)

    private fun denied(outcome: AnurCallOutcome, decision: AnurDecision): String {
        assertTrue("应当被拒绝，实际：$outcome", outcome is AnurCallOutcome.Denied)
        val d = outcome as AnurCallOutcome.Denied
        assertEquals("拒绝原因：${d.reason}", decision, d.decision)
        return d.reason
    }

    private fun granted(outcome: AnurCallOutcome): AnurCallOutcome.Granted {
        assertTrue("应当放行，实际：$outcome", outcome is AnurCallOutcome.Granted)
        return outcome as AnurCallOutcome.Granted
    }

    private val write = "settings.global.write"
    private val writeArgs = mapOf<String, Any?>("key" to "mode", "value" to "night")

    // ── 裁决顺序 ───────────────────────────────────────────────────────────

    @Test
    fun `没有声明的能力被拒，也不会执行`() {
        runBlocking {
            val r = Rig()
            denied(r.call("ui.notify", mapOf("title" to "a", "text" to "b"), ctx(setOf("ui.toast"))), AnurDecision.DENY_NOT_DECLARED)
            assertTrue(r.executor.hostCalls.isEmpty())
            val entry = r.audit.entries().single()
            assertEquals(AnurDecision.DENY_NOT_DECLARED, entry.decision)
            assertEquals("ui.notify", entry.tag)
            assertEquals("run-1", entry.runId)
        }
    }

    @Test
    fun `声明了但宿主不认识的能力标签被拒`() {
        runBlocking {
            val r = Rig()
            val reason = denied(r.call("teleport.warp", c = ctx(setOf("teleport.warp"))), AnurDecision.DENY_UNKNOWN)
            assertTrue(reason.contains("宿主不认识"))
            assertTrue(r.executor.commands.isEmpty())
        }
    }

    @Test
    fun `L0 宿主能力放行并写审计`() {
        runBlocking {
            val r = Rig()
            val g = granted(r.call("ui.toast", mapOf("text" to "hi"), ctx(setOf("ui.toast"))))
            assertTrue(g.result.ok)
            assertEquals("toast", g.result.value)
            assertNull("宿主能力不经权限源", g.provider)
            assertEquals(listOf("ui.toast" to mapOf("text" to "hi")), r.executor.hostCalls)
            assertTrue(r.executor.commands.isEmpty())
            val entry = r.audit.entries().single()
            assertEquals(AnurDecision.ALLOW, entry.decision)
            assertEquals("成功", entry.detail)
            assertEquals("text=（2 字）", entry.argSummary)
            assertEquals(r.now, entry.atMs)
        }
    }

    @Test
    fun `参数不过关就不执行`() {
        runBlocking {
            val r = Rig()
            denied(r.call("ui.toast", mapOf("text" to "x".repeat(121)), ctx(setOf("ui.toast"))), AnurDecision.DENY_ARG)
            denied(r.call("ui.toast", mapOf("text" to "x", "extra" to 1), ctx(setOf("ui.toast"))), AnurDecision.DENY_ARG)
            assertTrue(r.executor.hostCalls.isEmpty())
        }
    }

    @Test
    fun `后台触发只放行 L0`() {
        runBlocking {
            val r = Rig()
            val declared = setOf("settings.global.read", write)
            val daemon = ctx(declared, mode = AnurRunMode.DAEMON, l1 = declared)
            val g = granted(r.call("settings.global.read", mapOf("key" to "screen_brightness"), daemon))
            assertEquals(AnurProvider.SHIZUKU, g.provider)
            assertEquals(listOf("settings get global screen_brightness"), r.executor.commands)
            // 同意过也不行：后台没有用户在场
            denied(r.call(write, writeArgs, daemon), AnurDecision.DENY_BACKGROUND)
            assertEquals("只读了，没写", 1, r.executor.commands.size)
            assertTrue(r.reverts.all().isEmpty())
        }
    }

    @Test
    fun `自检只放行只读能力`() {
        runBlocking {
            val r = Rig()
            val declared = setOf("settings.global.read", write)
            val selftest = ctx(declared, mode = AnurRunMode.SELFTEST, l1 = declared)
            granted(r.call("settings.global.read", mapOf("key" to "k"), selftest))
            denied(r.call(write, writeArgs, selftest), AnurDecision.DENY_SELFTEST)
        }
    }

    @Test
    fun `瞬态模块不写状态也不订阅总线`() {
        runBlocking {
            val r = Rig()
            val declared = setOf(write, "bus.subscribe")
            val ephemeral = ctx(declared, l1 = declared, ephemeral = true)
            denied(r.call(write, writeArgs, ephemeral), AnurDecision.DENY_BACKGROUND)
            denied(r.call("bus.subscribe", mapOf("event" to "tick"), ephemeral), AnurDecision.DENY_BACKGROUND)
            granted(r.call("ui.toast", mapOf("text" to "ok"), ctx(setOf("ui.toast"), ephemeral = true)))
            assertTrue(r.executor.commands.isEmpty())
        }
    }

    // ── 风险策略 ───────────────────────────────────────────────────────────

    @Test
    fun `L1 能力需要用户事先同意，同意后先读旧值再写`() {
        runBlocking {
            val r = Rig()
            val declared = setOf(write)
            val reason = denied(r.call(write, writeArgs, ctx(declared)), AnurDecision.DENY_L1_CONSENT)
            assertTrue(reason.contains("同意"))
            assertTrue("没同意就连读都不该发生", r.executor.commands.isEmpty())
            // 同意了别的 L1 标签（或者根本不是 L1 的标签）也不算
            denied(r.call(write, writeArgs, ctx(declared, l1 = setOf("settings.secure.write"))), AnurDecision.DENY_L1_CONSENT)
            denied(r.call(write, writeArgs, ctx(declared, l1 = setOf("ui.haptic"))), AnurDecision.DENY_L1_CONSENT)
            assertTrue(r.executor.commands.isEmpty())
        }
    }

    @Test
    fun `L1 同意后：先读旧值、再写、登记回滚票`() {
        runBlocking {
            val r = Rig()
            val declared = setOf(write)
            val g = granted(r.call(write, writeArgs, ctx(declared, l1 = declared)))
            assertTrue(g.result.ok)
            assertEquals(AnurProvider.SHIZUKU, g.provider)
            assertEquals(listOf("settings get global mode", "settings put global mode 'night'"), r.executor.commands)
            val t = r.reverts.forModule(id).single()
            assertEquals("old", t.previous)
            assertFalse(t.wasUnset)
            assertEquals(listOf("settings put global mode 'old'"), t.restoreCommands)
            assertEquals("$id|settings.global.write|key=mode", t.identity)
            assertEquals("系统设置", t.kindLabel)
            assertEquals(r.now, t.createdAtMs)
            assertEquals(r.now + 60_000, t.dueAtMs)
            assertEquals(r.now + 60_000, r.reverts.nextDueMs())
            assertEquals("key=mode value=night", r.audit.entries().single().argSummary)
        }
    }

    @Test
    fun `模块声明的 autoRevert 决定多久之后恢复`() {
        runBlocking {
            val r = Rig()
            val declared = setOf(write)
            granted(r.call(write, writeArgs, ctx(declared, l1 = declared, autoRevert = 300)))
            assertEquals(r.now + 300_000, r.reverts.forModule(id).single().dueAtMs)
            granted(r.call(write, writeArgs + ("key" to "other"), ctx(declared, l1 = declared, autoRevert = null)))
            assertEquals("没给时限按 60 秒", r.now + 60_000, r.reverts.forModule(id).last().dueAtMs)
        }
    }

    @Test
    fun `读不到旧值就拒绝修改`() {
        runBlocking {
            val r = Rig()
            r.executor.readValue = null
            val reason = denied(r.call(write, writeArgs, ctx(setOf(write), l1 = setOf(write))), AnurDecision.DENY_PREVIOUS)
            assertTrue(reason.contains("读不到"))
            assertEquals("只发了读命令", listOf("settings get global mode"), r.executor.commands)
            assertTrue(r.reverts.all().isEmpty())
            r.audit.clear()
            r.executor.readValue = ""
            denied(r.call(write, writeArgs, ctx(setOf(write), l1 = setOf(write))), AnurDecision.DENY_PREVIOUS)
            r.executor.readValue = "\n  \n"
            denied(r.call(write, writeArgs, ctx(setOf(write), l1 = setOf(write))), AnurDecision.DENY_PREVIOUS)
            assertEquals(3, r.executor.commands.size)
            assertTrue(r.executor.commands.all { it.startsWith("settings get") })
        }
    }

    @Test
    fun `旧值从未设置时，回滚用删除`() {
        runBlocking {
            val r = Rig()
            r.executor.readValue = "null"
            granted(r.call(write, writeArgs, ctx(setOf(write), l1 = setOf(write))))
            val t = r.reverts.forModule(id).single()
            assertTrue(t.wasUnset)
            assertNull(t.previous)
            assertEquals(listOf("settings delete global mode"), t.restoreCommands)
        }
    }

    @Test
    fun `同一目标反复写只留一张票，旧值保留最早那次读到的`() {
        runBlocking {
            val r = Rig()
            val declared = setOf(write)
            val c = ctx(declared, l1 = declared)
            granted(r.call(write, writeArgs, c))
            r.executor.readValue = "night"
            r.now += 5_000
            granted(r.call(write, mapOf<String, Any?>("key" to "mode", "value" to "dusk"), c))
            val merged = r.reverts.forModule(id).single()
            assertEquals("最早读到的旧值不能被后来的值覆盖", "old", merged.previous)
            assertEquals(listOf("settings put global mode 'old'"), merged.restoreCommands)
            assertEquals("到期时间按最近一次写顺延", r.now + 60_000, merged.dueAtMs)
            assertEquals(r.now - 5_000, merged.createdAtMs)
            // 换一个键就是另一个回滚目标
            granted(r.call(write, writeArgs + ("key" to "other"), c))
            assertEquals(2, r.reverts.forModule(id).size)
            assertEquals(2, r.reverts.all().size)
            assertTrue(r.reverts.forModule("com.example.other").isEmpty())
        }
    }

    @Test
    fun `音量按「哪一路」区分回滚目标，旧值取 volume is 行`() {
        runBlocking {
            val r = Rig()
            val declared = setOf("media.volume")
            val c = ctx(declared, l1 = declared)
            // 形态对照 AOSP VolumeCtrl：`[V] volume is N in range [min..max]`
            r.executor.readValue = "[V] will get volume\n[V] volume is 8 in range [0..15]\n"
            val g = granted(r.call("media.volume", mapOf("stream" to "ring", "level" to "0"), c))
            assertTrue(g.result.ok)
            assertEquals(listOf("cmd media_session volume --stream 2 --get", "cmd media_session volume --stream 2 --set 0"), r.executor.commands)
            val t = r.reverts.forModule(id).single()
            assertEquals("8", t.previous)
            // 旧值来自设备，写回命令里照样单引号包裹
            assertEquals(listOf("cmd media_session volume --stream 2 --set '8'"), t.restoreCommands)
            assertEquals("$id|media.volume|stream=ring", t.identity)
            // 输出里没有 volume is 行：读不出旧值，拒绝
            r.executor.readValue = "[V] will get volume\n"
            r.audit.clear()
            denied(r.call("media.volume", mapOf("stream" to "media", "level" to "3"), c), AnurDecision.DENY_PREVIOUS)
        }
    }

    @Test
    fun `L2 能力逐次确认，拒绝就不执行`() {
        runBlocking {
            val r = Rig()
            val declared = setOf("pkg.hide")
            val c = ctx(declared, l1 = declared)
            r.consentAnswer = false
            val reason = denied(r.call("pkg.hide", mapOf("package" to "com.example.app"), c), AnurDecision.DENY_L2_DECLINED)
            assertTrue(reason.contains("拒绝"))
            assertEquals(Triple(id, "pkg.hide", "package=com.example.app"), r.consentAsks.single())
            assertTrue(r.executor.commands.isEmpty())
            assertTrue(r.reverts.all().isEmpty())
            r.consentAnswer = true
            val g = granted(r.call("pkg.hide", mapOf("package" to "com.example.app"), c))
            assertEquals(AnurProvider.SHIZUKU, g.provider)
            assertEquals(listOf("pm hide --user 0 com.example.app"), r.executor.commands)
            assertEquals(listOf("pm unhide --user 0 com.example.app"), r.reverts.forModule(id).single().restoreCommands)
            assertEquals(2, r.consentAsks.size)
        }
    }

    @Test
    fun `受保护的目标在网关这一层也过不去`() {
        runBlocking {
            val r = Rig()
            val declared = setOf("pkg.freeze", write)
            val c = ctx(declared, l1 = declared)
            assertTrue(denied(r.call("pkg.freeze", mapOf("package" to "com.android.settings"), c), AnurDecision.DENY_ARG).contains("受保护"))
            assertTrue(denied(r.call("pkg.freeze", mapOf("package" to "com.abyss.tools"), c), AnurDecision.DENY_ARG).contains("受保护"))
            assertTrue(denied(r.call(write, mapOf("key" to "adb_enabled", "value" to "1"), c), AnurDecision.DENY_ARG).contains("受保护"))
            assertTrue(r.executor.commands.isEmpty())
        }
    }

    // ── 权限源与执行结果 ───────────────────────────────────────────────────

    @Test
    fun `没有权限源时 shell 能力不可用，宿主能力不受影响`() {
        runBlocking {
            val r = Rig()
            r.executor.availability = AnurAvailability(sdkInt = 34)
            val declared = setOf("settings.global.read", "ui.toast")
            val c = ctx(declared, l1 = declared)
            val reason = denied(r.call("settings.global.read", mapOf("key" to "k"), c), AnurDecision.DENY_UNAVAILABLE)
            assertTrue(reason.contains("Shizuku"))
            assertTrue(r.executor.commands.isEmpty())
            granted(r.call("ui.toast", mapOf("text" to "ok"), c))
            r.executor.availability = AnurAvailability(shizuku = false, root = true, sdkInt = 34)
            assertEquals(AnurProvider.ROOT, granted(r.call("settings.global.read", mapOf("key" to "k"), c)).provider)
        }
    }

    @Test
    fun `系统版本不足的能力不可用`() {
        runBlocking {
            val r = Rig()
            r.executor.availability = AnurAvailability(shizuku = true, root = false, sdkInt = 27)
            val declared = setOf("media.volume")
            val reason = denied(r.call("media.volume", mapOf("stream" to "ring", "level" to "3"), ctx(declared, l1 = declared)), AnurDecision.DENY_UNAVAILABLE)
            assertTrue(reason, reason.contains("Android 9"))
            assertTrue(reason, reason.contains("cmd media_session"))
            assertTrue(r.executor.commands.isEmpty())
        }
    }

    @Test
    fun `命令失败或抛异常都不登记回滚票`() {
        runBlocking {
            val r = Rig()
            val declared = setOf(write)
            val c = ctx(declared, l1 = declared)
            r.executor.writeOk = false
            val failed = granted(r.call(write, writeArgs, c)).result
            assertFalse(failed.ok)
            assertEquals("Permission denied", failed.error)
            assertTrue(r.reverts.all().isEmpty())
            assertEquals("失败：Permission denied", r.audit.entries().single().detail)
            r.executor.writeOk = true
            r.executor.throwOn = "settings put"
            val thrown = granted(r.call(write, writeArgs, c)).result
            assertFalse(thrown.ok)
            assertEquals("「settings.global.write」执行失败：boom", thrown.error)
            assertTrue(r.reverts.all().isEmpty())
            assertEquals("执行失败：boom", r.audit.entries().first().detail)
        }
    }

    @Test
    fun `没有读旧值步骤的能力直接按路由执行`() {
        runBlocking {
            val r = Rig()
            val declared = setOf("device.battery")
            val g = granted(r.call("device.battery", mapOf("mode" to "empty"), ctx(declared, l1 = declared, autoRevert = 120)))
            assertTrue(g.result.ok)
            assertEquals(
                listOf("dumpsys battery unplug", "dumpsys battery set level 5", "dumpsys battery set status 3"),
                r.executor.commands,
            )
            val t = r.reverts.forModule(id).single()
            assertEquals(listOf("dumpsys battery reset"), t.restoreCommands)
            assertEquals(r.now + 120_000, t.dueAtMs)
            assertEquals("电量伪装", t.kindLabel)
            assertTrue(r.audit.entries().single().detail.contains("成功"))
        }
    }

    @Test
    fun `限速：单模块 10 秒内最多 120 次，换一个模块不受影响`() {
        runBlocking {
            val r = Rig()
            val c = ctx(setOf("ui.toast"))
            val args = mapOf<String, Any?>("text" to "x")
            repeat(120) { granted(r.call("ui.toast", args, c)) }
            assertTrue(denied(r.call("ui.toast", args, c), AnurDecision.DENY_RATE).contains("120"))
            val other = AnurCallContext("com.example.other", "run-2", setOf("ui.toast"), emptySet(), AnurRunMode.ACTION, 60)
            granted(r.call("ui.toast", args, other))
            r.now += AnurSpec.BUS_RATE_WINDOW_MS + 1
            granted(r.call("ui.toast", args, c))
        }
    }

    // ── 审计 ───────────────────────────────────────────────────────────────

    @Test
    fun `审计只记参数摘要，不记文本原文`() {
        runBlocking {
            val r = Rig()
            val secret = "zhu-yao-mi-ma-12345678901"
            assertTrue(secret.length > 24)
            granted(r.call("ui.toast", mapOf("text" to secret), ctx(setOf("ui.toast"))))
            denied(r.call("ui.toast", mapOf("text" to secret, "nope" to 1), ctx(setOf("ui.toast"))), AnurDecision.DENY_ARG)
            val text = r.audit.exportText()
            assertTrue(text.startsWith("时间\t模块\t标签\t参数\t裁决\t权限源\t结果\n"))
            assertFalse("文本原文不能进审计", text.contains(secret))
            assertEquals(2, Regex("text=（${secret.length} 字）").findAll(text).count())
            assertTrue(text.contains("放行"))
            assertTrue(text.contains("宿主"))
            assertEquals(0, r.audit.forModule("com.example.other").size)
            assertEquals(2, r.audit.forModule(id).size)
            assertEquals(2, r.audit.size())
        }
    }

    @Test
    fun `审计环形缓冲只留最新的`() {
        val log = AnurAuditLog(capacity = 3)
        var version = 0L
        (1..4).forEach { i ->
            version++
            log.record(AnurAuditEntry(i.toLong(), "m$i", "r", "ui.toast", "", AnurDecision.ALLOW, "", null))
            assertEquals(version, log.version.value)
        }
        assertEquals(3, log.size())
        assertEquals(listOf(4L, 3L, 2L), log.entries().map { it.atMs })
        log.clear()
        assertEquals(0, log.size())
        assertEquals(5L, log.version.value)
        assertEquals("时间\t模块\t标签\t参数\t裁决\t权限源\t结果\n", log.exportText())
    }

    // ── 回滚登记簿与确认桩 ─────────────────────────────────────────────────

    @Test
    fun `回滚登记簿：登记、合并、移除、到期`() {
        var now = 1_000L
        val book = AnurRevertBook { now }
        fun ticket(key: String, previous: String?, due: Long, created: Long = now) = AnurRevertTicket(
            id = "t-$key-$previous", identity = "m|settings.global.write|$key", moduleId = "m", tag = "settings.global.write",
            kindLabel = "系统设置", restoreCommands = listOf("settings put global $key '$previous'"),
            previous = previous, createdAtMs = created, dueAtMs = due,
        )
        assertEquals("t-mode-old", book.register(ticket("mode", "old", 2_000)))
        now = 500
        assertEquals("合并后返回的是原有那张票", "t-mode-old", book.register(ticket("mode", "new", 3_000)))
        val merged = book.all().single()
        assertEquals("old", merged.previous)
        assertEquals(3_000, merged.dueAtMs)
        book.register(ticket("other", "x", 1_500))
        assertEquals(2, book.all().size)
        assertEquals(1_500L, book.nextDueMs())
        assertTrue(book.due(now).isEmpty())
        assertEquals(listOf("t-other-x"), book.due(1_600).map { it.id })
        assertEquals(listOf("t-mode-old", "t-other-x"), book.due(3_000).map { it.id })
        book.remove("t-other-x")
        assertEquals(1, book.all().size)
        assertEquals(1, book.forModule("m").size)
        assertTrue(book.forModule("nobody").isEmpty())
        book.remove(listOf("t-mode-old", "missing"))
        assertTrue(book.all().isEmpty())
        assertNull(book.nextDueMs())
        book.register(ticket("mode", "old", 2_000))
        book.clear()
        assertTrue(book.all().isEmpty())
    }

    @Test
    fun `确认桩`() {
        runBlocking {
            val spec = AnurCapabilities.find("pkg.hide")!!
            assertFalse(AnurL2Consent.DENY_ALL.confirm("m", spec, "s"))
            assertTrue(AnurL2Consent.ALLOW_ALL.confirm("m", spec, "s"))
        }
    }
}
