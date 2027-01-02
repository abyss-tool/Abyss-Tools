package com.abyss.tools.core.anur

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 官方示例（tools/anur_tool.py 打包）↔ 宿主的跨实现契约测试：
 * Python 打出来的包必须能被 Kotlin 读取器装载、能进 Rhino 运行时跑完动作。
 * 只在完整仓库布局下执行（CI 与本地都满足；单独发布 core 模块时跳过）。
 */
class AnurSamplesTest {

    private fun samplesDir(): File? = File("../../samples/anur").takeIf { it.isDirectory }

    @Test
    fun `anur_tool 打包的官方示例能被宿主装载`() {
        val dir = samplesDir() ?: return
        var loaded = 0
        dir.listFiles { f -> f.extension == "anur" }.orEmpty().forEach { file ->
            val result = AnurPackageLoader.load(file.readBytes(), AnurPinTable { true })
            assertTrue("${file.name} 应当装载成功，实际：$result", result is AnurLoadResult.Ready)
            val ready = result as AnurLoadResult.Ready
            assertTrue("${file.name} 哈希清单应当全部成立", ready.verification.hashesOk)
            assertTrue("${file.name} 作者签名应当成立", ready.verification.signatureValid)
            assertTrue(
                "${file.name} 信任来源应当是内置或作者签名",
                ready.trust is AnurTrust.Builtin || ready.trust is AnurTrust.AuthorSigned,
            )
            loaded++
        }
        assertTrue("至少要装载两个官方示例，实际 $loaded", loaded >= 2)
    }

    @Test
    fun `官方示例 perf-mode 端到端：装载 → 载入 → 跑动作`() {
        val dir = samplesDir() ?: return
        val file = File(dir, "perf-mode.anur")
        if (!file.isFile) return
        val ready = AnurPackageLoader.load(file.readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready
        val manifest = ready.pkg.manifest

        val caps = ArrayList<Pair<String, Map<String, Any?>>>()
        val toasts = ArrayList<String>()
        val renders = ArrayList<String>()
        val host = object : AnurScriptHost {
            override val moduleId get() = manifest.id
            override val moduleVersion get() = manifest.version
            override val faceId: String? get() = "main"
            override val params: Map<String, String> get() = mapOf("scale" to "0.5")
            override fun cap(tag: String, args: Map<String, Any?>): Any? {
                caps += tag to args
                return "0.5"
            }
            override fun log(text: String) = Unit
            override fun emit(event: String, payload: Any?) = Unit
            override fun subscribe(event: String): String? = null
            override fun storeGet(key: String): String? = null
            override fun storeSet(key: String, value: String?): String? = null
            override fun httpFetch(method: String, url: String, headers: Map<String, String>, body: String?): String? = null
            override fun toast(text: String) {
                toasts += text
            }
            override fun render(cardJson: String) {
                renders += cardJson
            }
            override fun uiState(patchJson: String) = Unit
            override fun notify(title: String, text: String) = Unit
        }

        val rt = AnurScriptRuntime(host, clock = { 0L })
        val entry = manifest.sessionFace()!!.entry ?: manifest.entry
        val load = rt.load(ready.pkg.text(entry)!!, entry)
        assertTrue("示例入口应当载入成功，实际：${load.error}", load.ok)
        assertTrue("应当注册 quick / peek 动作，实际：${rt.actions}", setOf("quick", "peek").all { it in rt.actions })

        val result = rt.runAction("quick")
        assertTrue("quick 动作应当跑通，实际：${result.error}", result.ok)
        assertEquals("done:0.5", result.value)
        assertEquals(3, caps.count { it.first == "settings.global.write" })
        assertTrue(toasts.single().contains("0.5"))
        assertTrue(renders.single().contains("窗口动画"))

        val peek = rt.runAction("peek")
        assertTrue(peek.ok)
        assertTrue(peek.value.toString().contains("window_animation_scale=0.5"))
    }

    /** 只记录调用的假宿主：cap 的返回值由 [answer] 决定（可抛异常模拟网络失败）。 */
    private class RecordingHost(
        override val moduleId: String,
        override val moduleVersion: String,
        override val params: Map<String, String>,
        override val degrade: AnurDegradeInfo? = null,
        private val answer: (String, Map<String, Any?>) -> Any? = { _, _ -> "0" },
    ) : AnurScriptHost {
        val caps = ArrayList<Pair<String, Map<String, Any?>>>()
        val toasts = ArrayList<String>()
        val renders = ArrayList<String>()
        val states = ArrayList<String>()
        override val faceId: String? get() = "main"
        override fun cap(tag: String, args: Map<String, Any?>): Any? {
            caps += tag to args
            return answer(tag, args)
        }
        override fun log(text: String) = Unit
        override fun emit(event: String, payload: Any?) = Unit
        override fun subscribe(event: String): String? = null
        override fun storeGet(key: String): String? = null
        override fun storeSet(key: String, value: String?): String? = null
        override fun httpFetch(method: String, url: String, headers: Map<String, String>, body: String?): String? = null
        override fun toast(text: String) { toasts += text }
        override fun render(cardJson: String) { renders += cardJson }
        override fun uiState(patchJson: String) { states += patchJson }
        override fun notify(title: String, text: String) = Unit
    }

    private fun loadSample(file: String): AnurManifest? {
        val dir = samplesDir() ?: return null
        val f = File(dir, file)
        if (!f.isFile) return null
        return (AnurPackageLoader.load(f.readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready).pkg.manifest
    }

    @Test
    fun `官方示例 volume：套用会议预设写三路音量；降级时一条都不写`() {
        val manifest = loadSample("volume.anur") ?: return
        assertEquals("abyss.sample.volume", manifest.id)
        assertEquals("media.volume 不可用时要降级", "degrade", manifest.fallback?.action)
        val dir = samplesDir()!!
        val pkg = (AnurPackageLoader.load(File(dir, "volume.anur").readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready).pkg

        val host = RecordingHost(manifest.id, manifest.version, mapOf("preset" to "meeting"))
        val rt = AnurScriptRuntime(host, clock = { 0L })
        val load = rt.load(pkg.text("main.js")!!, "main.js")
        assertTrue("volume 入口应当载入成功，实际：${load.error}", load.ok)
        assertTrue("应当注册 apply 动作，实际：${rt.actions}", "apply" in rt.actions)
        // 入口顶层只渲染卡片，不写任何音量
        assertTrue("打开会话不应写音量，实际：${host.caps}", host.caps.isEmpty())

        val result = rt.runAction("apply")
        assertTrue("apply 应当跑通，实际：${result.error}", result.ok)
        assertEquals("done:meeting", result.value)
        assertEquals(
            listOf("ring" to 0, "media" to 0, "alarm" to 10),
            host.caps.filter { it.first == "media.volume" }.map {
                it.second["stream"].toString() to (it.second["level"].toString().toDoubleOrNull()?.toInt() ?: -1)
            },
        )
        assertTrue(host.toasts.single().contains("会议"))
        assertTrue(host.renders.last().contains("30 分钟自动恢复"))

        val degraded = RecordingHost(manifest.id, manifest.version, mapOf("preset" to "meeting"), AnurDegradeInfo("media.volume", "需要 Android 9 及以上"))
        val rt2 = AnurScriptRuntime(degraded, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        val demo = rt2.runAction("apply")
        assertEquals("demo:meeting", demo.value)
        assertTrue("降级不写音量，实际：${degraded.caps}", degraded.caps.none { it.first == "media.volume" })
    }

    @Test
    fun `官方示例 keepawake：按分钟数写屏幕超时并显示当前值`() {
        val dir = samplesDir() ?: return
        val f = File(dir, "keepawake.anur")
        if (!f.isFile) return
        val pkg = (AnurPackageLoader.load(f.readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready).pkg
        val manifest = pkg.manifest
        assertEquals("abyss.sample.keepawake", manifest.id)
        val host = RecordingHost(manifest.id, manifest.version, mapOf("minutes" to "30")) { tag, _ ->
            if (tag == "settings.system.read") "60000" else null
        }
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertTrue("入口顶层应读到当前息屏时长，实际：${host.states}", host.states.first().contains("1 分钟"))

        val result = rt.runAction("apply")
        assertEquals("done:30", result.value)
        val write = host.caps.single { it.first == "settings.system.write" }.second
        assertEquals("screen_off_timeout", write["key"].toString())
        assertEquals("1800000", write["value"].toString())
    }

    @Test
    fun `官方示例 netcheck：一次只测一个站点，失败要有人话`() {
        val dir = samplesDir() ?: return
        val f = File(dir, "netcheck.anur")
        if (!f.isFile) return
        val pkg = (AnurPackageLoader.load(f.readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready).pkg
        val manifest = pkg.manifest
        assertEquals("abyss.sample.netcheck", manifest.id)
        val reachable = RecordingHost(manifest.id, manifest.version, emptyMap()) { _, _ -> "" }
        val rt = AnurScriptRuntime(reachable, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertEquals(setOf("github", "baidu", "google"), rt.actions)
        assertTrue("打开会话不发请求，实际：${reachable.caps}", reachable.caps.isEmpty())

        val ok = rt.runAction("github")
        assertTrue(ok.ok)
        assertTrue("实际：${ok.value}", ok.value.toString().startsWith("github=可达 "))
        assertEquals(1, reachable.caps.count { it.first == "net.fetch" })
        assertEquals("https://github.com/", reachable.caps.single { it.first == "net.fetch" }.second["url"].toString())

        val down = RecordingHost(manifest.id, manifest.version, emptyMap()) { _, _ -> throw AnurHostException("HTTP 403") }
        val rt2 = AnurScriptRuntime(down, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        val failed = rt2.runAction("baidu")
        assertTrue("网络失败不是模块崩溃，实际：${failed.error}", failed.ok)
        assertTrue("实际：${failed.value}", failed.value.toString().contains("失败：HTTP 403"))
    }

    @Test
    fun `官方示例 battery-spoof：按选定形态调用伪装并回读真实电量`() {
        val dir = samplesDir() ?: return
        val f = File(dir, "battery-spoof.anur")
        if (!f.isFile) return
        val pkg = (AnurPackageLoader.load(f.readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready).pkg
        val manifest = pkg.manifest
        assertEquals("abyss.sample.batteryspoof", manifest.id)
        val host = RecordingHost(manifest.id, manifest.version, mapOf("mode" to "full")) { tag, _ ->
            if (tag == "device.status") mapOf("levelPercent" to 80, "status" to 3) else null
        }
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertTrue("实际：${host.states}", host.states.first().contains("80%"))

        val result = rt.runAction("spoof")
        assertEquals("done:full", result.value)
        assertEquals("full", host.caps.single { it.first == "device.battery" }.second["mode"].toString())
    }

    @Test
    fun `官方示例 perf-mode 在没有权限源的设备上走演示分支，一条设置都不写`() {
        val dir = samplesDir() ?: return
        val file = File(dir, "perf-mode.anur")
        if (!file.isFile) return
        val ready = AnurPackageLoader.load(file.readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready
        val manifest = ready.pkg.manifest
        assertEquals("清单要声明写设置不可用时降级", "degrade", manifest.fallback?.action)

        val caps = ArrayList<String>()
        val toasts = ArrayList<String>()
        val renders = ArrayList<String>()
        val host = object : AnurScriptHost {
            override val moduleId get() = manifest.id
            override val moduleVersion get() = manifest.version
            override val faceId: String? get() = "main"
            override val params: Map<String, String> get() = mapOf("scale" to "0.5")
            override val degrade = AnurDegradeInfo("settings.global.write", "需要 Shizuku 或 Root")
            override fun cap(tag: String, args: Map<String, Any?>): Any? {
                caps += tag
                return "0.5"
            }
            override fun log(text: String) = Unit
            override fun emit(event: String, payload: Any?) = Unit
            override fun subscribe(event: String): String? = null
            override fun storeGet(key: String): String? = null
            override fun storeSet(key: String, value: String?): String? = null
            override fun httpFetch(method: String, url: String, headers: Map<String, String>, body: String?): String? = null
            override fun toast(text: String) {
                toasts += text
            }
            override fun render(cardJson: String) {
                renders += cardJson
            }
            override fun uiState(patchJson: String) = Unit
            override fun notify(title: String, text: String) = Unit
        }

        val rt = AnurScriptRuntime(host, clock = { 0L })
        val entry = manifest.sessionFace()!!.entry ?: manifest.entry
        val load = rt.load(ready.pkg.text(entry)!!, entry)
        assertTrue("示例入口应当载入成功，实际：${load.error}", load.ok)

        val result = rt.runAction("quick")
        assertTrue("降级模式下 quick 也应当跑通，实际：${result.error}", result.ok)
        assertEquals("demo:0.5", result.value)
        assertTrue("演示分支不能碰写设置，实际调用：$caps", caps.none { it == "settings.global.write" })
        assertTrue(toasts.single().contains("演示模式"))
        assertTrue(renders.single().contains("需要 Shizuku 或 Root"))
    }

    /** 带内存键值存储的假宿主（猜数字把进度存进 store，关掉再打开要能接着猜）。 */
    private class MapStoreHost(
        override val moduleId: String,
        override val moduleVersion: String,
        override val params: Map<String, String>,
        private val answers: Map<String, Any?> = emptyMap(),
        private val http: (String) -> String? = { null },
    ) : AnurScriptHost {
        val caps = ArrayList<Pair<String, Map<String, Any?>>>()
        val toasts = ArrayList<String>()
        val states = ArrayList<String>()
        val notifies = ArrayList<String>()
        val store = HashMap<String, String>()
        override val faceId: String? get() = "main"
        override val degrade: AnurDegradeInfo? get() = null
        override fun cap(tag: String, args: Map<String, Any?>): Any? {
            caps += tag to args
            return answers[(args["key"] ?: args["package"]).toString()]
        }
        override fun log(text: String) = Unit
        override fun emit(event: String, payload: Any?) = Unit
        override fun subscribe(event: String): String? = null
        override fun storeGet(key: String): String? = store[key]
        override fun storeSet(key: String, value: String?): String? {
            if (value == null) store.remove(key) else store[key] = value
            return null
        }
        override fun httpFetch(method: String, url: String, headers: Map<String, String>, body: String?): String? = http(url)
        override fun toast(text: String) { toasts += text }
        override fun render(cardJson: String) = Unit
        override fun uiState(patchJson: String) { states += patchJson }
        override fun notify(title: String, text: String) { notifies += title }
    }

    private fun readyPkg(file: String): AnurPackage? {
        val dir = samplesDir() ?: return null
        val f = File(dir, file)
        if (!f.isFile) return null
        return (AnurPackageLoader.load(f.readBytes(), AnurPinTable { true }) as AnurLoadResult.Ready).pkg
    }

    @Test
    fun `官方示例 hint-tone：按参数播放与震动，连播固定五个按键音`() {
        val manifest = loadSample("hint-tone.anur") ?: return
        assertEquals("abyss.sample.hinttone", manifest.id)
        assertEquals("kind 是 toy", "toy", manifest.kind)
        val pkg = readyPkg("hint-tone.anur")!!

        val host = RecordingHost(manifest.id, manifest.version, mapOf("tone" to "ack", "duration" to "300", "pattern" to "tick"))
        val rt = AnurScriptRuntime(host, clock = { 0L })
        val load = rt.load(pkg.text("main.js")!!, "main.js")
        assertTrue("hint-tone 入口应当载入成功，实际：${load.error}", load.ok)
        assertTrue("应当注册三个动作，实际：${rt.actions}", setOf("play_tone", "haptic", "keypad").all { it in rt.actions })
        assertTrue("打开会话不应调用任何能力，实际：${host.caps}", host.caps.isEmpty())

        val tone = rt.runAction("play_tone")
        assertTrue("playTone 应当跑通，实际：${tone.error}", tone.ok)
        assertEquals("确认音", tone.value)
        val call = host.caps.last()
        assertEquals("media.tone", call.first)
        assertEquals("ack", call.second["tone"].toString())
        assertEquals(300, call.second["durationMs"].toString().toDoubleOrNull()?.toInt() ?: -1)

        val haptic = rt.runAction("haptic")
        assertTrue(haptic.ok)
        assertEquals("震动：轻点", haptic.value)
        assertEquals("tick", host.caps.last().second["pattern"].toString())

        val keypad = rt.runAction("keypad")
        assertTrue(keypad.ok)
        assertEquals("连播 5 个", keypad.value)
        val dtmf = host.caps.filter { it.first == "media.tone" && it.second["tone"].toString().startsWith("dtmf") }
        assertEquals(5, dtmf.size)
        assertEquals("只会用到 media.tone 与 ui.haptic 两项 L0 能力", setOf("media.tone", "ui.haptic"), host.caps.map { it.first }.toSet())
    }

    @Test
    fun `官方示例 guess-number：二分法七次内猜中，重新开始后回到 1 到 100`() {
        val manifest = loadSample("guess-number.anur") ?: return
        assertEquals("abyss.sample.guess", manifest.id)
        assertEquals("kind 是 game", "game", manifest.kind)
        val pkg = readyPkg("guess-number.anur")!!

        val secret = 73
        val host = MapStoreHost(manifest.id, manifest.version, emptyMap())
        val rt = AnurScriptRuntime(host, clock = { 0L })
        val load = rt.load(pkg.text("main.js")!!, "main.js")
        assertTrue("guess-number 入口应当载入成功，实际：${load.error}", load.ok)
        assertTrue("第一次显示的猜测是 50", host.states.last().contains("\"guess\":50"))

        var steps = 0
        while (steps < 10) {
            val lo = host.store["lo"]?.toInt() ?: 1
            val hi = host.store["hi"]?.toInt() ?: 100
            val guess = (lo + hi) / 2
            val result = if (guess == secret) rt.runAction("correct") else if (guess > secret) rt.runAction("too_big") else rt.runAction("too_small")
            assertTrue("动作应当跑通，实际：${result.error}", result.ok)
            steps++
            if (guess == secret) break
        }
        assertTrue("二分法最多 7 次，实际 $steps 次", steps <= 7)
        assertTrue("猜中要弹提示，实际：${host.toasts}", host.toasts.last().contains("猜中了"))
        assertTrue("提示里要写明用了几次，实际：${host.toasts}", host.toasts.last().contains("我用了 $steps 次"))

        val reset = rt.runAction("restart")
        assertTrue(reset.ok)
        assertTrue("重新开始后回到 1 到 100，实际：${host.states.last()}", host.states.last().contains("\"range\":\"1 ~ 100\""))
    }

    @Test
    fun `官方示例 dev-state：分两组只读设置；降级时说明原因`() {
        val manifest = loadSample("dev-state.anur") ?: return
        assertEquals("abyss.sample.devstate", manifest.id)
        assertTrue("只声明只读能力，实际：${manifest.capabilities}", manifest.capabilities.all { it.endsWith(".read") || it == "ui.toast" })
        val pkg = readyPkg("dev-state.anur")!!

        val answers = mapOf(
            "adb_enabled" to "1", "adb_wifi_enabled" to null, "development_settings_enabled" to "1",
            "stay_on_while_plugged_in" to "0", "low_power" to "0", "location_mode" to "3", "boot_count" to "42",
        )
        val host = MapStoreHost(manifest.id, manifest.version, emptyMap(), answers)
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertTrue("打开会话不读任何设置，实际：${host.caps}", host.caps.isEmpty())

        assertTrue(rt.runAction("dev_options").ok)
        assertEquals(listOf("adb_enabled", "adb_wifi_enabled", "development_settings_enabled"), host.caps.map { it.second["key"].toString() })
        val first = host.states.last()
        assertTrue("USB 调试应显示已开启，实际：$first", first.contains("\"adb\":\"已开启\""))
        assertTrue("未设置要如实显示，实际：$first", first.contains("\"adbwifi\":\"未设置\""))

        assertTrue(rt.runAction("power_and_location").ok)
        assertEquals(7, host.caps.size)
        assertTrue("位置模式走 secure 命名空间", host.caps.any { it.first == "settings.secure.read" && it.second["key"] == "location_mode" })
        val second = host.states.last()
        assertTrue("位置应显示高精度，实际：$second", second.contains("\"location\":\"高精度\""))
        assertTrue("开机次数应显示 42 次，实际：$second", second.contains("\"boots\":\"42 次\""))

        val degraded = RecordingHost(
            manifest.id, manifest.version, emptyMap(),
            AnurDegradeInfo("settings.global.read", "需要 Shizuku 或 Root"),
        )
        val rt2 = AnurScriptRuntime(degraded, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        assertTrue("降级时卡片要说明原因，实际：${degraded.states}", degraded.states.first().contains("演示模式"))
    }

    @Test
    fun `官方示例 app-info：按所选应用查版本信息，未安装时如实显示`() {
        val manifest = loadSample("app-info.anur") ?: return
        assertEquals("abyss.sample.appinfo", manifest.id)
        val pkg = readyPkg("app-info.anur")!!

        val installed = RecordingHost(
            manifest.id, manifest.version, mapOf("app" to "微信"),
        ) { tag, _ -> mapOf("installed" to true, "versionName" to "8.0.50", "versionCode" to 2840L, "targetSdk" to 33L) }
        val rt = AnurScriptRuntime(installed, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        val result = rt.runAction("lookup")
        assertTrue("lookup 应当跑通，实际：${result.error}", result.ok)
        assertEquals("已安装", result.value)
        assertEquals("pkg.info", installed.caps.single().first)
        assertEquals("com.tencent.mm", installed.caps.single().second["package"].toString())
        val state = installed.states.last()
        assertTrue("版本名应显示 8.0.50，实际：$state", state.contains("8.0.50"))
        assertTrue("版本号应显示 2840，实际：$state", state.contains("2840"))

        val missing = RecordingHost(manifest.id, manifest.version, mapOf("app" to "微信")) { _, _ -> mapOf("installed" to false) }
        val rt2 = AnurScriptRuntime(missing, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        val absent = rt2.runAction("lookup")
        assertEquals("未安装", absent.value)
        assertTrue("未安装时不显示版本，实际：${missing.states.last()}", missing.states.last().contains("\"version\":\"-\""))
    }

    @Test
    fun `官方示例 stay-on：按范围写充电常亮并回读，降级时一条都不写`() {
        val manifest = loadSample("stay-on.anur") ?: return
        assertEquals("abyss.sample.stayon", manifest.id)
        assertEquals("写系统状态要带自动回滚", 3600, manifest.autoRevert)
        val pkg = readyPkg("stay-on.anur")!!

        val host = RecordingHost(manifest.id, manifest.version, mapOf("scope" to "usb")) { tag, _ -> if (tag.endsWith(".read")) "2" else "0" }
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertTrue("打开会话不应写任何设置，实际：${host.caps}", host.caps.isEmpty())

        val result = rt.runAction("enable")
        assertTrue("enable 应当跑通，实际：${result.error}", result.ok)
        assertEquals("done:usb", result.value)
        val write = host.caps.first { it.first == "settings.global.write" }
        assertEquals("stay_on_while_plugged_in", write.second["key"].toString())
        assertEquals("2", write.second["value"].toString())
        assertTrue("写后要回读一次", host.caps.any { it.first == "settings.global.read" && it.second["key"] == "stay_on_while_plugged_in" })
        assertTrue("回读值要显示出来，实际：${host.states.last()}", host.states.last().contains("\"current\":\"USB\""))

        val degraded = RecordingHost(manifest.id, manifest.version, mapOf("scope" to "usb"), AnurDegradeInfo("settings.global.write", "需要 Shizuku 或 Root"))
        val rt2 = AnurScriptRuntime(degraded, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        assertEquals("demo:usb", rt2.runAction("enable").value)
        assertTrue("降级不写设置，实际：${degraded.caps}", degraded.caps.none { it.first.endsWith(".write") })
    }

    @Test
    fun `官方示例 density：按档位写 DPI，降级时不写`() {
        val manifest = loadSample("density.anur") ?: return
        assertEquals("abyss.sample.density", manifest.id)
        val pkg = readyPkg("density.anur")!!

        val host = RecordingHost(manifest.id, manifest.version, mapOf("size" to "small"))
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertTrue(host.caps.isEmpty())
        val result = rt.runAction("apply")
        assertEquals("done:560", result.value)
        assertEquals("display.density", host.caps.single().first)
        assertEquals(560, host.caps.single().second["dpi"].toString().toDoubleOrNull()?.toInt() ?: -1)

        val degraded = RecordingHost(manifest.id, manifest.version, mapOf("size" to "small"), AnurDegradeInfo("display.density", "需要 Shizuku 或 Root"))
        val rt2 = AnurScriptRuntime(degraded, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        assertEquals("demo:small", rt2.runAction("apply").value)
        assertTrue(degraded.caps.isEmpty())
    }

    @Test
    fun `官方示例 app-count：打开即统计第三方与全部应用，只读`() {
        val manifest = loadSample("app-count.anur") ?: return
        assertEquals("abyss.sample.appcount", manifest.id)
        val pkg = readyPkg("app-count.anur")!!

        val host = RecordingHost(manifest.id, manifest.version, emptyMap()) { _, args ->
            if (args["thirdParty"] == true) listOf("a", "b", "c") else listOf("a", "b", "c", "s1", "s2")
        }
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertEquals(listOf(true, false), host.caps.map { it.second["thirdParty"] })
        val state = host.states.last()
        assertTrue("第三方应有 3 个，实际：$state", state.contains("\"third\":\"3 个\""))
        assertTrue("系统应用应有 2 个，实际：$state", state.contains("\"system\":\"2 个\""))
        assertTrue("全部应有 5 个，实际：$state", state.contains("\"total\":\"5 个\""))

        val again = rt.runAction("count")
        assertEquals("3 个", again.value)
        assertEquals(4, host.caps.size)
        assertTrue("只用 pkg.list 一项只读能力，实际：${host.caps}", host.caps.all { it.first == "pkg.list" })
    }

    @Test
    fun `官方示例 notify-test：按场景发通知，带震动时调用一次双击`() {
        val manifest = loadSample("notify-test.anur") ?: return
        assertEquals("abyss.sample.notifytest", manifest.id)
        val pkg = readyPkg("notify-test.anur")!!

        val host = MapStoreHost(manifest.id, manifest.version, mapOf("scene" to "haptic"))
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertTrue("打开会话不发通知，实际：${host.notifies}", host.notifies.isEmpty())
        assertEquals("sent:haptic", rt.runAction("send").value)
        assertEquals(1, host.notifies.size)
        assertEquals("double", host.caps.single().second["pattern"].toString())

        val plain = MapStoreHost(manifest.id, manifest.version, mapOf("scene" to "plain"))
        val rt2 = AnurScriptRuntime(plain, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        assertEquals("sent:plain", rt2.runAction("send").value)
        assertEquals(1, plain.notifies.size)
        assertTrue("只发通知时不震动，实际：${plain.caps}", plain.caps.isEmpty())
    }

    @Test
    fun `官方示例 sedentary：入口与动作各提醒一次，全部 L0`() {
        val manifest = loadSample("sedentary.anur") ?: return
        assertEquals("abyss.sample.sedentary", manifest.id)
        assertTrue("后台触发只能带 L0 能力，实际：${manifest.capabilities}", manifest.capabilities.none { it.endsWith(".write") })
        assertTrue(manifest.triggers.any { it.startsWith("interval:") })
        val pkg = readyPkg("sedentary.anur")!!

        val host = MapStoreHost(manifest.id, manifest.version, emptyMap())
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertEquals("间隔触发时入口要提醒一次", 1, host.notifies.size)
        assertEquals("reminded", rt.runAction("remind").value)
        assertEquals(2, host.notifies.size)
        assertEquals("light", host.caps.first().second["pattern"].toString())
        assertTrue("提醒间隔要显示出来，实际：${host.states.last()}", host.states.last().contains("60 分钟"))
    }

    @Test
    fun `官方示例 net-ip：解析公网 IP，两个服务都没返回时如实报错`() {
        val manifest = loadSample("net-ip.anur") ?: return
        assertEquals("abyss.sample.netip", manifest.id)
        val pkg = readyPkg("net-ip.anur")!!

        val host = MapStoreHost(manifest.id, manifest.version, emptyMap(), http = { url -> if (url.contains("ipify")) "{\"ip\":\"203.0.113.7\"}" else "" })
        val rt = AnurScriptRuntime(host, clock = { 0L })
        assertTrue(rt.load(pkg.text("main.js")!!, "main.js").ok)
        assertEquals("点按钮前不联网", 0, host.caps.size)
        assertEquals("203.0.113.7", rt.runAction("lookup").value)
        assertTrue("来源要显示，实际：${host.states.last()}", host.states.last().contains("\"source\":\"api.ipify.org\""))

        val offline = MapStoreHost(manifest.id, manifest.version, emptyMap(), http = { "" })
        val rt2 = AnurScriptRuntime(offline, clock = { 0L })
        rt2.load(pkg.text("main.js")!!, "main.js")
        assertEquals("error", rt2.runAction("lookup").value)
        assertTrue("失败要如实显示，实际：${offline.states.last()}", offline.states.last().contains("查询失败"))
    }
}
