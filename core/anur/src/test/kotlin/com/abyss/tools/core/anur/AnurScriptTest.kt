package com.abyss.tools.core.anur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rhino 运行时：沙箱（拿不到 Java）、指令预算与截止时间（JS 的 catch/finally 拦不住）、
 * 宿主 API 往返、动作注册与事件分发、自检。宿主用假实现，只录不拦。
 */
class AnurScriptTest {

    private class Host(
        override val moduleId: String = "com.example.toy.demo",
        override val moduleVersion: String = "1.0.0",
        override val faceId: String? = "main",
        override val params: Map<String, String> = mapOf("speed" to "5"),
        override val degrade: AnurDegradeInfo? = null,
    ) : AnurScriptHost {
        val caps = ArrayList<Pair<String, Map<String, Any?>>>()
        var capResult: Any? = null
        var capError: String? = null
        val logs = ArrayList<String>()
        val emits = ArrayList<Pair<String, Any?>>()
        val subs = ArrayList<String>()
        val store = LinkedHashMap<String, String?>()
        val httpCalls = ArrayList<Triple<String, String, String?>>()
        var httpBody = "HTTP-OK"
        val toasts = ArrayList<String>()
        val renders = ArrayList<String>()
        val states = ArrayList<String>()
        val notifies = ArrayList<Pair<String, String>>()

        override fun cap(tag: String, args: Map<String, Any?>): Any? {
            caps += tag to args
            capError?.let { throw AnurHostException(it) }
            return capResult
        }

        override fun log(text: String) {
            logs += text
        }

        override fun emit(event: String, payload: Any?) {
            emits += event to payload
        }

        override fun subscribe(event: String): String? {
            subs += event
            return if (':' in event) event else "$moduleId:$event"
        }

        override fun storeGet(key: String): String? = store[key]

        override fun storeSet(key: String, value: String?): String? {
            store[key] = value
            return null
        }

        override fun httpFetch(method: String, url: String, headers: Map<String, String>, body: String?): String? {
            httpCalls += Triple(method, url, body)
            return httpBody
        }

        override fun toast(text: String) {
            toasts += text
        }

        override fun render(cardJson: String) {
            renders += cardJson
        }

        override fun uiState(patchJson: String) {
            states += patchJson
        }

        override fun notify(title: String, text: String) {
            notifies += title to text
        }
    }

    private fun runtime(
        host: Host,
        budget: Long = AnurSpec.INSTRUCTION_BUDGET,
        timeout: Long = AnurSpec.ACTION_TIMEOUT_MS,
    ) = AnurScriptRuntime(host, clock = { 0L }, instructionBudget = budget, actionTimeoutMs = timeout)

    @Test
    fun `载入注册动作并往返`() {
        val host = Host()
        val rt = runtime(host)
        val load = rt.load(
            """
            var got = 0;
            anur.action("quick", function (a) { got = a.speed; return "ran:" + a.speed; });
            anur.log("loaded", 42);
            """.trimIndent(),
            "main.js",
        )
        assertTrue(load.error, load.ok)
        assertEquals(setOf("quick"), rt.actions)
        val r = rt.runAction("quick", mapOf("speed" to "9"))
        assertTrue(r.error, r.ok)
        assertEquals("ran:9", r.value)
        assertEquals(listOf("loaded 42"), host.logs)
    }

    @Test
    fun `ES6 子集（let、箭头函数、模板串、map）`() {
        val rt = runtime(Host())
        rt.load(
            "let xs = [1, 2, 3].map(v => v * 2); var t = `a${'$'}{1 + 1}b`; anur.action(\"m\", () => t + xs[1]);",
            "main.js",
        )
        val r = rt.runAction("m")
        assertTrue(r.error, r.ok)
        assertEquals("a2b4", r.value)
    }

    @Test
    fun `沙箱挡住 Java 访问`() {
        val rt = runtime(Host())
        val r = rt.load("""var x = java.lang.System.getProperty("user.name");""", "main.js")
        assertFalse(r.ok)
        assertTrue("实际错误：${r.error}", r.error!!.contains("not defined"))
        val r2 = rt.load("""var y = new Packages.java.lang.Thread();""", "main.js")
        assertFalse(r2.ok)
    }

    @Test
    fun `指令预算耗尽即终止`() {
        val rt = runtime(Host(), budget = 300_000)
        rt.load("""anur.action("loop", function () { while (true) { } });""", "main.js")
        val r = rt.runAction("loop")
        assertFalse(r.ok)
        assertEquals(AnurScriptAbort.Reason.BUDGET, r.abortReason)
        assertTrue(r.error!!.contains("预算"))
    }

    @Test
    fun `预算终止拦不住脚本的 catch 与 finally`() {
        val rt = runtime(Host(), budget = 300_000)
        rt.load(
            """anur.action("sneaky", function () { try { while (true) { } } catch (e) { } finally { } return "escaped"; });""",
            "main.js",
        )
        val r = rt.runAction("sneaky")
        assertFalse(r.ok)
        assertEquals(AnurScriptAbort.Reason.BUDGET, r.abortReason)
    }

    @Test
    fun `截止时间先到就掐断`() {
        val rt = AnurScriptRuntime(Host(), instructionBudget = 1_000_000_000, actionTimeoutMs = 250)
        rt.load("""anur.action("slow", function () { for (var i = 0; i < 1e9; i++) { } });""", "main.js")
        val r = rt.runAction("slow")
        assertFalse(r.ok)
        assertEquals(AnurScriptAbort.Reason.DEADLINE, r.abortReason)
        assertTrue("应当在约 250ms 内被掐断，实际 ${r.elapsedMs}ms", r.elapsedMs in 150..2500)
    }

    @Test
    fun `能力调用往返与拒绝`() {
        val host = Host()
        host.capResult = mapOf("installed" to true, "versionName" to "1.2.3")
        val rt = runtime(host)
        rt.load(
            """
            anur.action("q", function () {
                var v = anur.cap("pkg.info", { package: "com.x" });
                return v.installed ? v.versionName : "no";
            });
            anur.action("d", function () {
                try { anur.cap("pkg.info", {}); return "no"; }
                catch (e) { return "caught:" + e; }
            });
            """.trimIndent(),
            "main.js",
        )
        assertEquals("1.2.3", rt.runAction("q").value)
        assertEquals("pkg.info" to mapOf("package" to "com.x"), host.caps.single())
        host.capError = "「pkg.info」没有在 capabilities 里声明"
        assertEquals("caught:「pkg.info」没有在 capabilities 里声明", rt.runAction("d").value)
        assertEquals(2, host.caps.size)
    }

    @Test
    fun `总线订阅与事件分发`() {
        val host = Host()
        val rt = runtime(host)
        rt.load(
            """
            var seen = null;
            anur.on("tick", function (p) { seen = p; return "ok"; });
            anur.action("fire", function () { anur.emit("tock", { n: 1 }); });
            anur.action("peek", function () { return JSON.stringify(seen); });
            """.trimIndent(),
            "main.js",
        )
        assertEquals(setOf("com.example.toy.demo:tick"), rt.subscriptions)
        val d = rt.dispatchEvent("com.example.toy.demo:tick", mapOf("hello" to "world"))
        assertTrue(d.error, d.ok)
        assertEquals("ok", d.value)
        assertEquals("""{"hello":"world"}""", rt.runAction("peek").value)
        rt.runAction("fire")
        assertEquals(listOf("tock" to mapOf("n" to 1.0)), host.emits)
        assertEquals(listOf("tick"), host.subs)
    }

    @Test
    fun `存储与 HTTP`() {
        val host = Host()
        val rt = runtime(host)
        rt.load(
            """
            anur.action("s", function () {
                anur.store.set("count", 3);
                anur.store.set("obj", { a: 1 });
                anur.store.del("gone");
                return anur.store.get("count") + "|" + anur.store.get("obj") + "|" + anur.http.get("https://example.com/x");
            });
            anur.action("p", function () { return anur.http.post("https://example.com/p", { x: 1 }); });
            """.trimIndent(),
            "main.js",
        )
        val r = rt.runAction("s")
        assertTrue(r.error, r.ok)
        assertEquals("3|{\"a\":1}|HTTP-OK", r.value)
        assertEquals("""{"a":1}""", host.store["obj"])
        assertEquals("HTTP-OK", rt.runAction("p").value)
        assertEquals(
            listOf(Triple("GET", "https://example.com/x", null), Triple("POST", "https://example.com/p", """{"x":1}""")),
            host.httpCalls,
        )
    }

    @Test
    fun `提示渲染与通知`() {
        val host = Host()
        val rt = runtime(host)
        rt.load(
            """
            anur.action("go", function () {
                anur.ui.toast("hi");
                anur.ui.render([{ type: "status", bind: "{s}" }]);
                anur.ui.state({ speed: 1 });
                anur.notify("标题", "正文");
            });
            """.trimIndent(),
            "main.js",
        )
        val r = rt.runAction("go")
        assertTrue(r.error, r.ok)
        assertEquals(listOf("hi"), host.toasts)
        assertEquals(listOf("""[{"type":"status","bind":"{s}"}]"""), host.renders)
        assertEquals(listOf("""{"speed":1}"""), host.states)
        assertEquals(listOf("标题" to "正文"), host.notifies)
    }

    @Test
    fun `anur_self 暴露模块身份与参数`() {
        val rt = runtime(Host())
        rt.load("""anur.action("me", () => anur.self.id + "@" + anur.self.version + ":" + anur.self.params.speed);""", "main.js")
        assertEquals("com.example.toy.demo@1.0.0:5", rt.runAction("me").value)
    }

    @Test
    fun `anur_self 暴露降级标记：正常运行全空，降级运行带缺的能力与人话原因`() {
        val plain = runtime(Host())
        plain.load(
            """anur.action("me", () => [anur.self.degraded, anur.self.missing, anur.self.degradeReason].join("/"));""",
            "main.js",
        )
        assertEquals("false//", plain.runAction("me").value)

        val degraded = runtime(Host(degrade = AnurDegradeInfo("settings.global.write", "核心能力在当前设备不可用（需要 Shizuku 或 Root），以降级模式运行")))
        degraded.load(
            """anur.action("me", () => anur.self.degraded ? anur.self.missing + "：" + anur.self.degradeReason : "完整运行");""",
            "main.js",
        )
        assertEquals(
            "settings.global.write：核心能力在当前设备不可用（需要 Shizuku 或 Root），以降级模式运行",
            degraded.runAction("me").value,
        )
    }

    @Test
    fun `anur 不能被脚本替换或删除`() {
        val rt = runtime(Host())
        rt.load(
            """
            var before = typeof anur.cap;
            try { anur = 42; } catch (e) { }
            try { delete anur; } catch (e) { }
            anur.action("still", () => before + "/" + typeof anur.cap);
            """.trimIndent(),
            "main.js",
        )
        assertEquals("function/function", rt.runAction("still").value)
    }

    @Test
    fun `未知动作与未载入`() {
        val rt = runtime(Host())
        rt.load("""anur.action("a", () => 1);""", "main.js")
        assertTrue(rt.runAction("nope").error!!.contains("没有注册动作"))
        val fresh = runtime(Host())
        assertTrue(fresh.runAction("x").error!!.contains("尚未载入"))
        assertTrue(fresh.load("""anur.action("a", () => 1); anur.action("a", () => 2);""", "main.js").ok)
    }

    @Test
    fun `自检报告与超时`() {
        val rt = runtime(Host())
        val good = rt.runSelftest("""anur.log("checking"); ({ ok: true, checks: [{ name: "a", state: "ok" }] });""", "selftest.js")
        assertTrue("报告=$good", good.ok)
        assertEquals(AnurCheckState.OK, good.worst)
        assertEquals("全部通过（1 项）", good.summary)
        val bad = rt.runSelftest("""42;""", "selftest.js")
        assertFalse(bad.ok)
        assertEquals("自检脚本没有返回 { ok, checks } 结构", bad.summary)
        val slow = AnurScriptRuntime(Host(), instructionBudget = 1_000_000_000, selftestTimeoutMs = 200)
        val timeout = slow.runSelftest("""while (true) { }""", "selftest.js")
        assertTrue("报告=$timeout", timeout.timedOut)
        assertTrue(timeout.summary.contains("自检超时"))
    }
}
