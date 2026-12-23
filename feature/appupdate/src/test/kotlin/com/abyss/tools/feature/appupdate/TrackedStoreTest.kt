package com.abyss.tools.feature.appupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackedStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun source(slug: String, packageName: String? = null): TrackedSource {
        val ref = SourceRef.parse(slug).getOrThrow()
        return TrackedSource(source = ref, packageName = packageName)
    }

    // ── 编解码往返 ────────────────────────────────────────────────────

    @Test
    fun `编码后再解码得到同一清单`() {
        val sources = listOf(
            source("ImranR98/Obtainium", "dev.imranr.obtainium"),
            source("abyss-tool/Abyss-Tools"),
        )
        val decoded = TrackedStore.decode(TrackedStore.encode(sources)).getOrThrow()
        assertEquals(sources, decoded)
        assertEquals("dev.imranr.obtainium", decoded[0].packageName)
        assertEquals(null, decoded[1].packageName)
    }

    @Test
    fun `编码结果带版本标记且可读`() {
        val encoded = TrackedStore.encode(listOf(source("a/b")))
        assertTrue(encoded, encoded.contains(TrackedStore.SCHEMA))
        assertTrue(encoded, encoded.contains("\"owner\":\"a\""))
    }

    @Test
    fun `空清单可往返`() {
        val decoded = TrackedStore.decode(TrackedStore.encode(emptyList())).getOrThrow()
        assertTrue(decoded.isEmpty())
    }

    @Test
    fun `未知字段不影响解码（向前兼容）`() {
        val raw = """{"schema":"${TrackedStore.SCHEMA}","future":{"x":1},
            "sources":[{"owner":"a","repo":"b","packageName":"com.example","note":"新字段"}]}"""
        val decoded = TrackedStore.decode(raw).getOrThrow()
        assertEquals(listOf(source("a/b", "com.example")), decoded)
    }

    // ── fail-closed：坏输入整份拒绝 ───────────────────────────────────

    @Test
    fun `坏 JSON 整份拒绝并给人话原因`() {
        listOf(
            "",
            "   ",
            "not json",
            """{"schema":"abyss-appupdate-sources-v1","sources":[{"owner":"a","repo":"b"}],}""",
            """[{"owner":"a","repo":"b"}]""",
        ).forEach { raw ->
            val result = TrackedStore.decode(raw)
            assertTrue("应被拒绝：$raw", result.isFailure)
        }
        val error = TrackedStore.decode("not json").exceptionOrNull()!!.message!!
        assertTrue(error, error.contains("损坏"))
    }

    @Test
    fun `schema 缺失或不符时拒绝`() {
        assertTrue(TrackedStore.decode("""{"sources":[]}""").isFailure)
        assertTrue(TrackedStore.decode("""{"schema":"abyss-appupdate-sources-v2","sources":[]}""").isFailure)
        assertTrue(TrackedStore.decode("""{"schema":"x".repeat(80),"sources":[]}""").isFailure)
    }

    @Test
    fun `缺少 sources 字段时拒绝`() {
        val result = TrackedStore.decode("""{"schema":"${TrackedStore.SCHEMA}"}""")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("sources"))
    }

    @Test
    fun `条目仓库地址非法时整份拒绝并指出序号`() {
        // 第 1 条合法、第 2 条非法：不返回「只有第 1 条」的部分清单
        val raw = """{"schema":"${TrackedStore.SCHEMA}","sources":[
            {"owner":"good","repo":"repo"},
            {"owner":"bad owner","repo":"repo"}]}"""
        val result = TrackedStore.decode(raw)
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()!!.message!!
        assertTrue(error, error.contains("第 2 条"))
        assertTrue(error, error.contains("仓库地址非法"))
    }

    @Test
    fun `条目包名非法时整份拒绝`() {
        val raw = """{"schema":"${TrackedStore.SCHEMA}","sources":[
            {"owner":"a","repo":"b","packageName":"com.example;rm -rf"}]}"""
        val result = TrackedStore.decode(raw)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("包名非法"))
    }

    @Test
    fun `重复仓库（含大小写不同）整份拒绝`() {
        val raw = """{"schema":"${TrackedStore.SCHEMA}","sources":[
            {"owner":"Foo","repo":"Bar"},
            {"owner":"foo","repo":"bar"}]}"""
        val result = TrackedStore.decode(raw)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("重复"))
    }

    // ── 清单运算 ──────────────────────────────────────────────────────

    @Test
    fun `添加重复仓库（大小写不同）被拒绝`() {
        val sources = listOf(source("Foo/Bar"))
        val result = TrackedStore.add(sources, source("foo/bar"))
        assertTrue(result.isFailure)
        assertEquals(1, sources.size)
    }

    @Test
    fun `添加新仓库追加到末尾`() {
        val sources = listOf(source("a/b"))
        val added = TrackedStore.add(sources, source("c/d", "com.example")).getOrThrow()
        assertEquals(listOf("a/b", "c/d"), added.map { it.source.slug })
    }

    @Test
    fun `关联与解除关联只改动目标条目`() {
        val sources = listOf(source("a/b", "com.old"), source("c/d"))
        val linked = TrackedStore.link(sources, "a/b", "com.new")
        assertEquals("com.new", linked[0].packageName)
        assertEquals(listOf(sources[1]), listOf(linked[1]))
        val unlinked = TrackedStore.link(linked, "a/b", null)
        assertEquals(null, unlinked[0].packageName)
        // 未知键：原样返回
        assertEquals(sources, TrackedStore.link(sources, "x/y", "com.z"))
    }

    @Test
    fun `按键移除条目`() {
        val sources = listOf(source("a/b"), source("c/d"))
        assertEquals(listOf(source("c/d")), TrackedStore.remove(sources, "A/B"))
        assertEquals(sources, TrackedStore.remove(sources, "x/y"))
    }

    // ── 文件读写 ──────────────────────────────────────────────────────

    @Test
    fun `文件不存在视为空清单`() {
        val file = temp.root.resolve("appupdate/sources.json")
        assertEquals(emptyList<TrackedSource>(), TrackedStore.load(file).getOrThrow())
    }

    @Test
    fun `保存后可回读且不残留临时文件`() {
        val file = temp.root.resolve("appupdate/sources.json")
        val sources = listOf(source("a/b", "com.example"))
        TrackedStore.save(file, sources).getOrThrow()
        assertEquals(sources, TrackedStore.load(file).getOrThrow())
        assertFalse(temp.root.resolve("appupdate/sources.json.tmp").exists())
    }

    @Test
    fun `覆盖保存替换旧清单`() {
        val file = temp.root.resolve("sources.json")
        TrackedStore.save(file, listOf(source("a/b"), source("c/d"))).getOrThrow()
        TrackedStore.save(file, listOf(source("a/b"))).getOrThrow()
        assertEquals(listOf(source("a/b")), TrackedStore.load(file).getOrThrow())
    }

    @Test
    fun `损坏的清单文件读取失败而不是当成空清单`() {
        val file = temp.root.resolve("sources.json")
        file.writeText("""{"schema":"abyss-appupdate-sources-v1","sources":[{"owner":""")
        val result = TrackedStore.load(file)
        assertTrue(result.isFailure)
        // 原文件不被改动：是否重置由用户显式决定
        assertTrue(file.readText().contains("abyss-appupdate-sources-v1"))
    }
}
