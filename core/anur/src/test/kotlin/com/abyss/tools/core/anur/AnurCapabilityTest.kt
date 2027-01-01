package com.abyss.tools.core.anur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 能力注册表与参数强校验：这是「模块永远拿不到 shell 字符串」的全部依据。
 * 注册表的每一条命令模板都在这里逐条过一遍不变量 —— 新增标签时写错模板，测试先红。
 */
class AnurCapabilityTest {

    private val shellChars = setOf(';', '|', '&', '$', '`', '<', '>', '\\', '\'', '"', '(', ')', '\n', '\r')
    private val placeholder = Regex("\\{([A-Za-z0-9]+)}")
    private val binaries = setOf("settings", "dumpsys", "cmd", "pm", "wm")
    private val argName = Regex("^[a-z][A-Za-z0-9]{0,23}$")

    private fun body(template: String): String = template.replace(Regex("\\{[A-Za-z0-9]+}"), "")

    private fun ok(cap: AnurCapabilitySpec, raw: Map<String, Any?>): AnurArgsResult.Ok {
        val r = AnurArgs.validate(cap, raw)
        assertTrue("应当通过，实际：$r", r is AnurArgsResult.Ok)
        return r as AnurArgsResult.Ok
    }

    private fun bad(cap: AnurCapabilitySpec, raw: Map<String, Any?>, contains: String? = null): String {
        val r = AnurArgs.validate(cap, raw)
        assertTrue("应当被拒，实际：$r", r is AnurArgsResult.Bad)
        val reason = (r as AnurArgsResult.Bad).reason
        contains?.let { assertTrue("「$reason」应包含「$it」", reason.contains(it)) }
        return reason
    }

    private fun spec(tag: String): AnurCapabilitySpec = requireNotNull(AnurCapabilities.find(tag)) { "注册表里没有 $tag" }

    // ── 注册表不变量 ──────────────────────────────────────────────────────

    @Test
    fun `注册表里没有通配与任意 shell，每个标签都合规`() {
        val specs = AnurCapabilities.tags
        val tags = specs.map { it.tag }
        assertTrue("注册表至少要有十个以上的标签", tags.size >= 20)
        assertEquals("标签不能重复", tags.size, tags.toSet().size)
        specs.forEach { s ->
            assertTrue("标签语法：${s.tag}", AnurSpec.TAG_PATTERN.matches(s.tag))
            assertTrue("标签不超过 32 字符：${s.tag}", s.tag.length <= 32)
            assertFalse("v1 不实现任何 L3 标签：${s.tag}", s.risk == AnurRisk.L3)
            assertEquals("风险与「是否写状态」对应：${s.tag}", s.risk != AnurRisk.L0, s.writesState)
            s.args.keys.forEach { name -> assertTrue("参数名「$name」不合法", argName.matches(name)) }
            s.args.values.filter { it.type == AnurArgType.ENUM }.forEach { arg ->
                assertTrue("ENUM 参数必须有候选项：${arg.name}", !arg.options.isNullOrEmpty())
                assertTrue(
                    "commandValues 只能映射已声明的候选项：${arg.name}",
                    arg.commandValues.orEmpty().keys.all { it in arg.options.orEmpty() },
                )
            }
            when (s.exec) {
                AnurExec.HOST -> {
                    assertTrue("宿主能力必须有通道名：${s.tag}", s.hostHandler != null)
                    assertTrue("宿主能力没有 shell 路由：${s.tag}", s.routes.isEmpty())
                }
                AnurExec.SHELL -> {
                    assertTrue("shell 能力必须有权限源：${s.tag}", s.providers.isNotEmpty())
                    assertTrue("shell 能力必须有路由：${s.tag}", s.routes.isNotEmpty())
                }
            }
        }
        listOf("*", "shell", "shell.exec", "ui.*", "*.*", "android.intent.SEND").forEach {
            assertFalse("注册表不该认识「$it」", AnurCapabilities.knows(it))
        }
        assertTrue(AnurCapabilities.writesState("settings.global.write"))
        assertFalse(AnurCapabilities.writesState("ui.toast"))
        assertFalse(AnurCapabilities.writesState("no.such.tag"))
        assertEquals("不认识的标签按最保守处理", AnurRisk.L3, AnurCapabilities.risk("no.such.tag"))
        assertEquals(listOf("L0", "L1", "L2"), AnurCapabilities.tags.map { it.riskBadge }.distinct())
        assertNull(AnurCapabilities.find("no.such.tag"))
    }

    @Test
    fun `命令模板里没有 shell 元字符，占位符都是已声明的参数`() {
        val shells = AnurCapabilities.tags.filter { it.exec == AnurExec.SHELL }
        assertTrue(shells.size >= 10)
        shells.forEach { s ->
            val templates = s.routes.flatMap { it.commands } +
                s.revert?.let { r -> listOfNotNull(r.restore, r.read, r.restoreIfUnset) }.orEmpty()
            assertTrue("${s.tag} 至少有一条命令", templates.isNotEmpty())
            templates.forEach { t ->
                assertTrue("「$t」含 shell 元字符", body(t).none { it in shellChars })
                assertTrue("「$t」不是白名单里的程序", t.trim().substringBefore(' ') in binaries)
                val names = placeholder.findAll(t).map { it.groupValues[1] }.toSet()
                assertTrue(
                    "「$t」的占位符必须是已声明的参数（或回滚用的 value）",
                    names.all { it in s.args || it == AnurArgs.VALUE_PLACEHOLDER },
                )
            }
            s.routes.forEach { route ->
                assertTrue("命中条件的键必须是已声明参数：${s.tag}", route.whenArgs.keys.all { it in s.args })
            }
            assertTrue("回滚身份只取已声明的参数：${s.tag}", s.revert?.targetArgs.orEmpty().all { it in s.args })
        }
        // 命令就是「程序 + 固定参数 + 占位符」，不靠空白拼接：没有首尾空白，也没有连续空白
        AnurCapabilities.tags.flatMap { it.routes }.flatMap { it.commands }.forEach { c ->
            assertTrue("命令不能有首尾空白：$c", c == c.trim())
            assertTrue("命令不能含连续空白：$c", "  " !in c)
        }
    }

    @Test
    fun `风险分级与执行方式符合设计`() {
        val byTag = AnurCapabilities.ALL
        assertEquals(AnurRisk.L0, byTag.getValue("ui.toast").risk)
        assertEquals(AnurExec.HOST, byTag.getValue("ui.toast").exec)
        assertEquals(AnurRisk.L0, byTag.getValue("settings.global.read").risk)
        assertEquals(AnurExec.SHELL, byTag.getValue("settings.global.read").exec)
        assertEquals(AnurRisk.L1, byTag.getValue("settings.global.write").risk)
        assertEquals(AnurRevertKind.SETTINGS, byTag.getValue("settings.global.write").revert!!.kind)
        assertEquals(AnurRisk.L1, byTag.getValue("pkg.freeze").risk)
        assertEquals(AnurRevertKind.SUSPEND, byTag.getValue("pkg.freeze").revert!!.kind)
        assertEquals(AnurRisk.L2, byTag.getValue("pkg.hide").risk)
        assertEquals(AnurRisk.L2, byTag.getValue("display.size").risk)
        assertTrue(byTag.getValue("pkg.hide").writesState)
        assertFalse(byTag.getValue("ui.notify").writesState)
        assertEquals(listOf(AnurProvider.ROOT, AnurProvider.SHIZUKU), byTag.getValue("pkg.list").providers)
        assertEquals(28, byTag.getValue("media.volume").minSdk)
        assertTrue(byTag.getValue("media.volume").deviceNote!!.contains("Android 9"))
        assertTrue(AnurCapabilities.byRisk(AnurRisk.L3).isEmpty())
        assertEquals(8, AnurCapabilities.tags.count { it.exec == AnurExec.HOST })
        assertEquals("L2", byTag.getValue("pkg.hide").riskBadge)
        assertEquals(15, AnurCapabilities.byRisk(AnurRisk.L0).size)
    }

    // ── 参数强校验 ─────────────────────────────────────────────────────────

    @Test
    fun `未知参数、缺参数、类型不符都被拒`() {
        bad(spec("ui.toast"), mapOf("title" to "x"), "未知参数")
        bad(spec("ui.toast"), emptyMap(), "缺少必填参数")
        bad(spec("ui.toast"), mapOf("text" to 42), "不合法")
        bad(spec("ui.notify"), mapOf("title" to "t"), "缺少必填参数 text")
        bad(spec("ui.notify"), mapOf("title" to "t", "text" to 1), "不合法")
        bad(spec("ui.open"), mapOf("package" to "com"), "不合法")
        bad(spec("settings.global.write"), mapOf("key" to "k", "value" to "1", "extra" to "x"), "未知参数")
    }

    @Test
    fun `可选参数的默认值会补上，没给的可选参数不出现`() {
        val tone = ok(spec("media.tone"), emptyMap())
        assertEquals(mapOf("tone" to "beep", "durationMs" to "300"), tone.args)
        assertEquals("tone=beep durationMs=300", tone.summary)
        val url = "https://example.com"
        val open = ok(spec("ui.open"), mapOf("url" to url))
        assertEquals(mapOf("url" to url), open.args)
        assertEquals("url=（${url.length} 字）", open.summary)
        val fetch = spec("net.fetch")
        assertEquals("65536", ok(fetch, mapOf("url" to url)).args["maxBytes"])
        assertEquals("2048", ok(fetch, mapOf("url" to url, "maxBytes" to 2048)).args["maxBytes"])
    }

    @Test
    fun `整数参数只接受范围内的整数`() {
        val fetch = spec("net.fetch")
        val base = mapOf("url" to "https://example.com")
        assertEquals("65536", ok(fetch, base).args["maxBytes"])
        bad(fetch, base + ("maxBytes" to 255), "256~262144")
        bad(fetch, base + ("maxBytes" to 262_145), "256~262144")
        bad(fetch, base + ("maxBytes" to 1.5), "不合法")
        assertEquals("2048", ok(fetch, base + ("maxBytes" to "2048")).args["maxBytes"])
        assertEquals("2048", ok(fetch, base + ("maxBytes" to 2048.0)).args["maxBytes"])
        assertEquals("2048", ok(fetch, base + ("maxBytes" to " 2048 ")).args["maxBytes"])
        bad(fetch, base + ("maxBytes" to "20.5"), "不合法")
        bad(fetch, base + ("maxBytes" to Double.NaN), "不合法")
        bad(fetch, base + ("maxBytes" to true), "不合法")
        bad(fetch, base + ("maxBytes" to "99999999999999999999"), "不合法")
    }

    @Test
    fun `布尔与枚举参数只认声明的取值`() {
        val list = spec("pkg.list")
        assertEquals("true", ok(list, emptyMap()).args["thirdParty"])
        assertEquals("false", ok(list, mapOf("thirdParty" to false)).args["thirdParty"])
        assertEquals("false", ok(list, mapOf("thirdParty" to "false")).args["thirdParty"])
        bad(list, mapOf("thirdParty" to "yes"), "true/false")
        val volume = spec("media.volume")
        val level = mapOf("level" to 5)
        assertEquals("ring", ok(volume, level + ("stream" to "ring")).args["stream"])
        bad(volume, level + ("stream" to "notification"), "ring/media/alarm")
        bad(volume, level + ("stream" to 3), "不合法")
        bad(volume, mapOf("stream" to "ring"), "缺少必填参数 level")
        bad(volume, mapOf("stream" to "ring", "level" to 26), "0~25")
        bad(volume, mapOf("stream" to "ring", "level" to -1), "0~25")
    }

    @Test
    fun `文本参数限长且不许控制字符`() {
        val toast = spec("ui.toast")
        assertEquals("两行\n文字", ok(toast, mapOf("text" to "两行\n文字")).args["text"])
        assertEquals("制表\t符", ok(toast, mapOf("text" to "制表\t符")).args["text"])
        bad(toast, mapOf("text" to ""), "不合法")
        bad(toast, mapOf("text" to "长".repeat(121)), "不合法")
        assertEquals(120, ok(toast, mapOf("text" to "长".repeat(120))).args["text"]!!.length)
        bad(toast, mapOf("text" to "中\u0000"), "不合法")
        bad(toast, mapOf("text" to "中\u001b[31m"), "不合法")
        bad(toast, mapOf("text" to "中\r"), "不合法")
    }

    @Test
    fun `包名、键名、值都按白名单词法`() {
        val freeze = spec("pkg.freeze")
        assertEquals("com.example.app_1", ok(freeze, mapOf("package" to "com.example.app_1")).args["package"])
        listOf("com", "com.example.", "-com.example", "com.exa mple", "com." + "a".repeat(260), "com.example;id", "com.example\$x").forEach {
            bad(freeze, mapOf("package" to it), "不合法")
        }

        val read = spec("settings.global.read")
        assertEquals("screen_brightness_timeout", ok(read, mapOf("key" to "screen_brightness_timeout")).args["key"])
        listOf("ADB_ENABLED", "1abc", "a-b", "a b", "", "a".repeat(97), "a;id").forEach { bad(read, mapOf("key" to it), "不合法") }

        val write = spec("settings.global.write")
        val key = mapOf("key" to "screen_brightness")
        assertEquals("120", ok(write, key + ("value" to "120")).args["value"])
        assertEquals("120", ok(write, key + ("value" to 120)).args["value"])
        assertEquals("user:pass@host/x=1", ok(write, key + ("value" to "user:pass@host/x=1")).args["value"])
        listOf("a b", "1;id", "\$(id)", "`id`", "a'b", "a\"b", "", "a\nb", "a|b", "a".repeat(257), "1.2;3").forEach {
            bad(write, key + ("value" to it), "不合法")
        }
    }

    @Test
    fun `只放行干净的 https 地址`() {
        val open = spec("ui.open")
        listOf(
            "https://example.com",
            "https://example.com/a/b?c=1&d=2",
            "https://example.com:8443/x",
        ).forEach { assertEquals(it, ok(open, mapOf("url" to it)).args["url"]) }
        listOf(
            "http://example.com",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "content://contacts/1",
            "https://user:pw@example.com/",
            "https://example.com/#frag",
            "https://example.com/a b",
            "https://example.com/a\n",
            "https://example.com/\"x",
            "https://example.com/?q='",
            "https://example.com/\\x",
            "https://",
            "https://" + "a".repeat(2100) + ".com",
            "https://a.example/?q=a\\b",
        ).forEach { bad(open, mapOf("url" to it), "不合法") }
        assertFalse(AnurArgs.isHttpsUrl("HTTPS://example.com"))
    }

    @Test
    fun `事件名只收短名或别人的全名`() {
        val emit = spec("bus.emit")
        listOf("focus.done", "focus_done", "tick-2s", "com.example.other:focus.done", "a:b:c").forEach {
            assertEquals(it, ok(emit, mapOf("event" to it)).args["event"])
        }
        listOf("Focus.Done", "a b", "focus done", ":focus", "-lead", "focus.done;", "a".repeat(320) + ":x").forEach {
            bad(emit, mapOf("event" to it), "不合法")
        }
        assertEquals("{}", ok(emit, mapOf("event" to "tick")).args["payload"])
        bad(emit, mapOf("event" to "tick", "payload" to "长".repeat(4097)), "不合法")
    }

    // ── 设防：受保护的键与应用 ─────────────────────────────────────────────

    @Test
    fun `会削弱设备防护的设置键，模块没有资格写`() {
        val write = spec("settings.global.write")
        val value = mapOf("value" to "1")
        listOf(
            "adb_enabled", "adb_wifi_enabled", "development_settings_enabled", "verifier_verify_adb_installs",
            "package_verifier_enable", "install_non_market_apps", "accessibility_enabled",
            "enabled_accessibility_services", "always_on_vpn_lockdown", "device_provisioned",
        ).forEach { bad(write, value + ("key" to it), "受保护") }
        assertEquals("screen_brightness_mode", ok(write, value + ("key" to "screen_brightness_mode")).args["key"])
        // 只读不设防：看一眼开关不改变设备状态
        assertEquals("adb_enabled", ok(spec("settings.global.read"), mapOf("key" to "adb_enabled")).args["key"])
    }

    @Test
    fun `系统核心应用、桌面与宿主自身受保护`() {
        val freeze = spec("pkg.freeze")
        listOf("com.android.systemui", "com.android.settings", "com.google.android.gms", "com.google.android.apps.maps").forEach {
            bad(freeze, mapOf("package" to it), "受保护")
        }
        assertEquals("com.example.app", ok(freeze, mapOf("package" to "com.example.app")).args["package"])
        val selfResult = AnurArgs.validate(freeze, mapOf("package" to "com.abyss.tools"), selfPackageName = "com.abyss.tools")
        assertTrue(selfResult is AnurArgsResult.Bad)
        val launcher = AnurArgs.validate(freeze, mapOf("package" to "com.abyss.launcher"), extraProtected = setOf("com.abyss.launcher"))
        assertTrue(launcher is AnurArgsResult.Bad)
        assertTrue(AnurArgs.isProtectedPackage("com.android.shell", emptySet(), null))
        assertTrue(AnurArgs.isProtectedPackage("com.abyss.tools", emptySet(), "com.abyss.tools"))
        assertFalse(AnurArgs.isProtectedPackage("com.example.app", emptySet(), "com.abyss.tools"))
        // 查询类不设防：问一句「系统设置装了没、什么版本」是无害的
        assertEquals("com.android.settings", ok(spec("pkg.info"), mapOf("package" to "com.android.settings")).args["package"])
    }

    // ── 模板渲染 ───────────────────────────────────────────────────────────

    @Test
    fun `渲染只替换声明的占位符，值类参数单引号包裹`() {
        val write = spec("settings.global.write")
        assertEquals(
            "settings put global mode 'night'",
            AnurArgs.render("settings put global {key} {value}", write, mapOf("key" to "mode", "value" to "night")),
        )
        // 设备读回的旧值里带单引号也不能逃出引号
        assertEquals(
            "settings put global mode 'a'\\''b'",
            AnurArgs.render("settings put global {key} {value}", write, mapOf("key" to "mode", "value" to "a'b")),
        )
        assertEquals("wm density 420", AnurArgs.render("wm density {dpi}", spec("display.density"), mapOf("dpi" to "420")))
        assertEquals(
            "cmd media_session volume --stream 2 --set 5",
            AnurArgs.render("cmd media_session volume --stream {stream} --set {level}", spec("media.volume"), mapOf("stream" to "ring", "level" to "5")),
        )
        assertNull(
            "缺参数的模板渲染不出来，占位符绝不会原样交给 shell",
            AnurArgs.render("settings put global {key} {value}", write, mapOf("key" to "k")),
        )
        assertNull(AnurArgs.render("echo {value} }", write, mapOf("value" to "x")))
        assertEquals("'it'\\''s'", AnurArgs.shellQuote("it's"))
        assertEquals("'a b'", AnurArgs.shellQuote("a b"))
        assertEquals("''", AnurArgs.shellQuote(""))
        assertTrue(AnurArgs.isRestorable("120"))
        assertFalse(AnurArgs.isRestorable(""))
        assertFalse(AnurArgs.isRestorable("a\nb"))
        assertFalse(AnurArgs.isRestorable("a".repeat(257)))
    }

    @Test
    fun `枚举参数在命令里用映射值，帮助文本照着 schema 生成`() {
        assertEquals("3", spec("media.volume").arg("stream")!!.commandValue("media"))
        assertEquals("unplug", spec("device.battery").arg("mode")!!.commandValue("unplug"))
        val dpi = spec("display.density").arg("dpi")!!
        assertEquals("120~640", dpi.rangeText())
        assertEquals("dpi（整数 120~640）", dpi.helpText())
        assertEquals("pattern（light/medium/heavy/tick/double，默认 medium）", spec("ui.haptic").arg("pattern")!!.helpText())
        assertEquals("≥ 256", AnurArg("floor", AnurArgType.INT, required = false, min = 256).rangeText())
        assertEquals("≤ 25", AnurArg("cap", AnurArgType.INT, required = false, max = 25).rangeText())
        assertEquals("", AnurArg("free", AnurArgType.INT, required = false).rangeText())
        assertEquals("text（文本，≤ 120 字）", spec("ui.toast").arg("text")!!.helpText())
    }

    // ── 路由 ───────────────────────────────────────────────────────────────

    @Test
    fun `路由按参数取命令`() {
        val battery = spec("device.battery")
        assertEquals(
            listOf("dumpsys battery unplug", "dumpsys battery set level 5", "dumpsys battery set status 3"),
            battery.routeFor(mapOf("mode" to "empty"))!!.commands,
        )
        assertEquals(
            listOf("dumpsys battery set ac 1", "dumpsys battery set level 100", "dumpsys battery set status 5"),
            battery.routeFor(mapOf("mode" to "full"))!!.commands,
        )
        assertNull("不在路由里的取值没有命令", battery.routeFor(mapOf("mode" to "teleport")))
        val list = spec("pkg.list")
        assertEquals(listOf("cmd package list packages -3"), list.routeFor(mapOf("thirdParty" to "true"))!!.commands)
        assertEquals(listOf("cmd package list packages"), list.routeFor(mapOf("thirdParty" to "false"))!!.commands)
    }

    // ── 输出解析 ───────────────────────────────────────────────────────────

    @Test
    fun `settings 读取结果解析`() {
        val parser = spec("settings.global.read").parse!!
        assertEquals("120", parser.parse("120\n"))
        assertEquals("尾部", parser.parse("设备提示行\n尾部"))
        assertNull(parser.parse("null"))
        assertNull(parser.parse(""))
    }

    @Test
    fun `电量状态解析成结构`() {
        fun parse(text: String) = spec("device.status").parse!!.parse(text) as Map<*, *>
        val parsed = parse(
            """
            Current Battery Service state:
              AC powered: false
              USB powered: true
              Wireless powered: false
              status: 3
              health: 2
              present: true
              level: 80
              scale: 100
              voltage: 4123
              temperature: 310
              technology: Li-poly
            """.trimIndent(),
        )
        assertEquals(80, parsed["level"])
        assertEquals(80, parsed["levelPercent"])
        assertEquals(false, parsed["acPowered"])
        assertEquals(true, parsed["usbPowered"])
        assertEquals(3, parsed["status"])
        assertEquals(310, parsed["temperature"])
        assertEquals(31.0, parsed["temperatureC"])
        assertEquals("Li-poly", parsed["technology"])
        assertFalse(parsed.containsKey("present"))
        assertEquals(25, parse("level: 50\nscale: 200\n")["levelPercent"])
    }

    @Test
    fun `应用信息与应用列表解析`() {
        val info = spec("pkg.info").parse!!
        assertEquals(mapOf("installed" to false), info.parse("Unable to find package: com.nope"))
        val installed = info.parse(
            "Packages:\n  Package [com.example] (abc):\n    versionName=1.2.3\n    versionCode=456 minSdk=21\n    targetSdk=34\n",
        ) as Map<*, *>
        assertEquals(true, installed["installed"])
        assertEquals("1.2.3", installed["versionName"])
        assertEquals(456L, installed["versionCode"])
        assertEquals(34L, installed["targetSdk"])
        assertEquals(listOf("com.a", "com.b"), spec("pkg.list").parse!!.parse("package:com.a\npackage:com.b\n"))
    }

    // ── 权限源与可用性 ─────────────────────────────────────────────────────

    @Test
    fun `权限源可用性`() {
        val shizuku = AnurAvailability(shizuku = true, root = false, sdkInt = 34)
        assertTrue(shizuku.supports(AnurProvider.SHIZUKU))
        assertFalse(shizuku.supports(AnurProvider.ROOT))
        assertEquals(AnurProvider.SHIZUKU, shizuku.firstAvailable(listOf(AnurProvider.ROOT, AnurProvider.SHIZUKU)))
        assertNull(AnurAvailability().firstAvailable(listOf(AnurProvider.ROOT, AnurProvider.SHIZUKU)))
        assertTrue(AnurAvailability(sdkInt = 0).supportsSdk(28))
        assertFalse(AnurAvailability(sdkInt = 27).supportsSdk(28))
        assertTrue(AnurAvailability(sdkInt = 28).supportsSdk(28))
        assertEquals("需要 Root 或 Shizuku", AnurAvailability().missingFor(listOf(AnurProvider.ROOT, AnurProvider.SHIZUKU)))
        assertEquals("", AnurAvailability().missingFor(emptyList()))
    }

    @Test
    fun `能力在设备上的可用性`() {
        val none = AnurAvailability(shizuku = false, root = false, sdkInt = 34)
        val shizuku = AnurAvailability(shizuku = true, root = false, sdkInt = 34)
        fun of(tag: String, a: AnurAvailability) = AnurCapAvailability.of(tag, AnurCapabilities, a)

        assertEquals(AnurCapState.AVAILABLE, of("ui.toast", none).state)
        assertTrue(of("ui.toast", none).usable)
        assertEquals(AnurCapState.CONSENTED, of("settings.global.write", shizuku).state)
        assertTrue(of("settings.global.write", shizuku).usable)
        assertEquals(AnurCapState.NEED_PROVIDER, of("settings.global.read", none).state)
        assertFalse(of("settings.global.read", none).usable)
        assertEquals("需要 Shizuku 或 Root", of("settings.global.read", none).note)
        assertEquals(AnurCapState.NEED_SDK, of("media.volume", AnurAvailability(shizuku = true, sdkInt = 27)).state)
        assertEquals(AnurCapState.UNKNOWN, of("teleport.warp", shizuku).state)
        assertEquals("宿主不认识的能力标签", of("teleport.warp", shizuku).summary)

        val parsed = AnurManifestParser.parse(AnurTestPackages.manifest(AnurTestPackages.o("""{"capabilities":["ui.toast","ui.notify"]}""")))
        val m = (parsed as AnurManifestParseResult.Ok).manifest
        val statuses = AnurCapAvailability.forManifest(m, AnurCapabilities, none)
        assertEquals(listOf("ui.toast", "ui.notify"), statuses.map { it.tag })
        assertTrue(statuses.all { it.usable })
    }
}
