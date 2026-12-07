package com.abyss.tools.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UPD-004 · abyss-mirror-index-v1 契约单测（ADR-016 方案 A）：
 * 正向解析 / 未登记 id 整份拒绝 / 坏 strategy 拒绝 / TTL 新鲜度 /
 * RemoteMirrorIndex holder 行为。夹具 = channel/mirrors-index.json（DC-010 镜像）。
 */
class MirrorIndexModelsTest {

    private fun fixture(): String =
        javaClass.classLoader!!.getResourceAsStream("channel/mirrors-index.json")!!
            .readBytes().decodeToString()

    @Test
    fun `夹具正向解析（id 全部在 MirrorCatalog 登记）`() {
        val manifest = MirrorIndexParser.parse(fixture())
        assertTrue(manifest != null)
        assertEquals("abyss-mirror-index-v1", manifest!!.schema)
        assertEquals(3, manifest.mirrors.size)
        assertEquals("direct", manifest.mirrors.first().id)
        assertEquals(86_400L, manifest.ttlSeconds)
    }

    @Test
    fun `引用未登记镜像 id → 整份拒绝（不下发新域）`() {
        val raw = fixture().replace("\"id\": \"direct\"", "\"id\": \"evil-mirror\"")
        assertNull(MirrorIndexParser.parse(raw))
    }

    @Test
    fun `strategy 与内置目录不符 → 整份拒绝`() {
        // direct 的合法 strategy 是 DIRECT；改成 PREFIX = 信任面漂移
        val raw = fixture().replace("\"strategy\": \"DIRECT\"", "\"strategy\": \"PREFIX\"")
        assertNull(MirrorIndexParser.parse(raw))
    }

    @Test
    fun `坏 JSON 与错 schema → null（fail-closed 回退内置目录）`() {
        assertNull(MirrorIndexParser.parse("{ broken"))
        assertNull(MirrorIndexParser.parse("""{"schema": "other-v1", "mirrors": []}"""))
    }

    @Test
    fun `RemoteMirrorIndex holder：update、TTL 与 region 查询`() {
        RemoteMirrorIndex.update(null)
        assertNull(RemoteMirrorIndex.current())
        assertFalse(RemoteMirrorIndex.isFresh())

        val manifest = MirrorIndexParser.parse(fixture())!!
        RemoteMirrorIndex.update(manifest)
        assertTrue(RemoteMirrorIndex.isFresh())
        assertEquals("cn", RemoteMirrorIndex.regionOf("ghfast"))
        assertEquals("global", RemoteMirrorIndex.regionOf("direct"))
        assertNull(RemoteMirrorIndex.regionOf("not-registered"))
        // TTL 过期（appliedAt 手工往前拨 2×TTL：update 传旧时间戳）
        RemoteMirrorIndex.update(
            manifest,
            now = System.currentTimeMillis() - MirrorIndexManifest.DEFAULT_TTL_SECONDS * 1000 * 2,
        )
        assertFalse(RemoteMirrorIndex.isFresh())

        RemoteMirrorIndex.update(null)
    }
}
