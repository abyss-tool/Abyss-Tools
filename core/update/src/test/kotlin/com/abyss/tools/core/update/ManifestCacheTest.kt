package com.abyss.tools.core.update

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** N-UPD-006 · 清单协商缓存（纯 JVM 文件缓存）行为单测。 */
class ManifestCacheTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val url = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/version.json"

    @Test
    fun `put then get returns etag and exact bytes`() {
        val cache = ManifestCache(tmp.newFolder("c"))
        cache.put(url, "\"etag-1\"", "hello".toByteArray())
        val entry = cache.get(url)!!
        assertEquals("\"etag-1\"", entry.etag)
        assertArrayEquals("hello".toByteArray(), entry.bytes)
        assertEquals(1, cache.size())
    }

    @Test
    fun `missing entry is a miss not an error`() {
        assertNull(ManifestCache(tmp.newFolder("c")).get(url))
    }

    @Test
    fun `blank etag or empty body is never stored`() {
        val cache = ManifestCache(tmp.newFolder("c"))
        cache.put(url, null, "hello".toByteArray())
        cache.put(url, "  ", "hello".toByteArray())
        cache.put(url, "\"e\"", ByteArray(0))
        assertNull(cache.get(url))
        assertEquals(0, cache.size())
    }

    @Test
    fun `oversized body is rejected and unreadable entries degrade to miss`() {
        val cache = ManifestCache(tmp.newFolder("c"), maxEntryBytes = 4)
        cache.put(url, "\"e\"", "hello".toByteArray()) // 5 B > 4 B 上限
        assertNull(cache.get(url))

        cache.put(url, "\"e\"", "abc".toByteArray())
        // 丢掉 etag 文件 = 条目不完整 → 视为未命中（绝不返回无 ETag 的字节）
        tmp.root.walkTopDown().first { it.name.endsWith(".etag") }.delete()
        assertNull(cache.get(url))
    }

    @Test
    fun `remove drops the entry`() {
        val cache = ManifestCache(tmp.newFolder("c"))
        cache.put(url, "\"e\"", "hello".toByteArray())
        cache.remove(url)
        assertNull(cache.get(url))
        assertEquals(0, cache.size())
    }

    @Test
    fun `keys never contain remote url characters`() {
        val cache = ManifestCache(tmp.newFolder("c"))
        cache.put(url, "\"e\"", "hello".toByteArray())
        val names = tmp.root.walkTopDown().filter { it.isFile }.map { it.name }.toList()
        assertTrue(names.isNotEmpty())
        assertTrue("缓存文件名只能是摘要与扩展名：$names", names.all { Regex("^[0-9a-f]{64}\\.(bin|etag)$").matches(it) })
        assertNotEquals(url.hashCode().toUInt().toString(), names.first().substringBefore('.'))
    }
}
