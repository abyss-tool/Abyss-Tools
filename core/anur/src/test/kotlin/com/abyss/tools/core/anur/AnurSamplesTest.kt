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
