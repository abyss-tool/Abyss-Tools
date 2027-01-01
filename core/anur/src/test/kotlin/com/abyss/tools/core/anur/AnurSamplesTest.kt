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

        val down = RecordingHost(manifest.id, manifest.version, emptyMap()) { _, _ -> throw IllegalStateException("HTTP 403") }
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
}
