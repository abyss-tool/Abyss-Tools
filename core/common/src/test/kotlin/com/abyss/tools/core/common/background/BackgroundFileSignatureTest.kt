package com.abyss.tools.core.common.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-BG-007 FR-003/FR-004 · 魔数决策表单测（§10.1 魔数族 + 拒绝族）。
 *
 * 判定优先级 = 魔数 > 扩展名 > 声明 MIME（D-1）；冲突与未知 fail-closed
 * 并给人话分类；zip 场景探测（zipHasSceneJson）只看条目名。
 */
class BackgroundFileSignatureTest {

    // ── 夹具构造 ──────────────────────────────────────────────

    /** 十六进制字节串 → ByteArray（决策表用例的可读形态）。 */
    private fun head(hex: String): ByteArray =
        hex.split("-").map { it.toInt(16).toByte() }.toByteArray()

    private fun jpeg() = head("FF-D8-FF-E0")
    private fun png() = head("89-50-4E-47-0D-0A-1A-0A")
    private fun gif89a() = "GIF89a".toByteArray(Charsets.US_ASCII) + head("2C")
    private fun gif87a() = "GIF87a".toByteArray(Charsets.US_ASCII)

    /** RIFF 容器（WEBP；chunk 由调用方给）。 */
    private fun riff(chunk: String, flagsByte: Int? = null): ByteArray {
        val bytes = mutableListOf<Byte>()
        "RIFF".forEach { bytes.add(it.code.toByte()) }
        bytes.add(0x24) // size 占位
        bytes.add(0x00); bytes.add(0x00); bytes.add(0x00)
        "WEBP".forEach { bytes.add(it.code.toByte()) }
        chunk.forEach { bytes.add(it.code.toByte()) }
        // 填到 32 字节（VP8X flags 在 offset 20 = 12 + 8）。
        while (bytes.size < 32) {
            val fill = if (flagsByte != null && bytes.size == 20) {
                flagsByte.toByte()
            } else {
                0x00.toByte()
            }
            bytes.add(fill)
        }
        return bytes.toByteArray()
    }

    /** ISO-BMFF（ftyp + major brand）。 */
    private fun ftyp(brand: String): ByteArray {
        val out = ByteArray(32)
        "ftyp".toByteArray(Charsets.US_ASCII).copyInto(out, 4)
        brand.toByteArray(Charsets.US_ASCII).copyInto(out, 8)
        return out
    }

    private fun webm() = head("1A-45-DF-A3")
    private fun zipLocal() = head("50-4B-03-04")
    private fun zipEocd() = head("50-4B-05-06")
    private fun zipSpanned() = head("50-4B-07-08")

    private fun sniff(
        head: ByteArray,
        name: String? = null,
        declared: String? = null,
        zipHasScene: Boolean = false,
    ) = BackgroundFileSignature.sniff(head, name, declared, zipHasScene)

    // ── 魔数决策表（≥20 组：9 类 × 名称 / MIME 交叉）────────────

    @Test
    fun `九类魔数全部命中且归一正确`() {
        val cases = listOf(
            Triple(jpeg(), "image/jpeg", "IMAGE"),
            Triple(png(), "image/png", "IMAGE"),
            Triple(riff("VP8 "), "image/webp", "IMAGE"),
            Triple(riff("VP8X", flagsByte = 0x02), "image/webp", "ANIMATED_IMAGE"),
            Triple(gif89a(), "image/gif", "ANIMATED_IMAGE"),
            Triple(gif87a(), "image/gif", "ANIMATED_IMAGE"),
            Triple(ftyp("heic"), "image/heif", "IMAGE"),
            Triple(ftyp("mif1"), "image/heif", "IMAGE"),
            Triple(ftyp("isom"), "video/mp4", "VIDEO"),
            Triple(ftyp("mp42"), "video/mp4", "VIDEO"),
            Triple(webm(), "video/webm", "VIDEO"),
        )
        cases.forEach { (head, mime, kind) ->
            val r = sniff(head)
            assertEquals("mime 应命中：$mime", BackgroundFileSignature.SourceKind.MEDIA, r.kind)
            assertEquals(mime, r.mime)
            assertEquals(kind, r.assetKind)
            assertNull(r.reason)
            assertFalse(r.extCandidate)
        }
    }

    @Test
    fun `魔数权威_扩展名与声明 MIME 错配不改变结论`() {
        // 内容 PNG + 扩展名 .mp4 + 声明 video/mp4 → 仍 PNG（D-1）。
        val r = sniff(png(), name = "wallpaper.mp4", declared = "video/mp4")
        assertEquals(BackgroundFileSignature.SourceKind.MEDIA, r.kind)
        assertEquals("image/png", r.mime)
        assertEquals("png", r.ext)

        // 内容 MP4 + 声明 image/png → 仍 MP4。
        val r2 = sniff(ftyp("isom"), name = "poster.png", declared = "image/png")
        assertEquals("video/mp4", r2.mime)
        assertEquals("mp4", r2.ext)
    }

    @Test
    fun `OEM 声明泛型 MIME 不再拦掉合法文件（R-01_R-02）`() {
        // GIF 声明成 image/* / octet-stream：魔数放行。
        listOf("image/*", "application/octet-stream", null).forEach { declared ->
            val r = sniff(gif89a(), name = null, declared = declared)
            assertEquals(BackgroundFileSignature.SourceKind.MEDIA, r.kind)
            assertEquals("image/gif", r.mime)
        }
        // MP4 声明成 x-matroska：魔数放行。
        val r = sniff(ftyp("isom"), declared = "video/x-matroska")
        assertEquals("video/mp4", r.mime)
    }

    @Test
    fun `扩展名二次候选须解码探测确认（extCandidate 标记）`() {
        // 魔数不命中 + 媒体扩展名 → MEDIA 候选（extCandidate = true）。
        val mp4 = sniff(head("00-11-22-33"), name = "clip.mp4")
        assertEquals(BackgroundFileSignature.SourceKind.MEDIA, mp4.kind)
        assertEquals("video/mp4", mp4.mime)
        assertTrue(mp4.extCandidate)

        val jpg = sniff(head("DE-AD-BE-EF"), name = "photo.jpeg")
        assertEquals("image/jpeg", jpg.mime)
        assertTrue(jpg.extCandidate)
    }

    // ── 拒绝族（fail-closed + 人话分类）─────────────────────────

    @Test
    fun `空文件直接拒绝不落入扩展名猜测`() {
        val r = sniff(ByteArray(0), name = "a.jpg", declared = "image/jpeg")
        assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
        assertEquals(BackgroundFileSignature.REASON_UNKNOWN, r.reason)
    }

    @Test
    fun `未知魔数且无媒体扩展名拒绝`() {
        val r = sniff(head("00-11-22-33"), name = "notes.txt")
        assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
        assertEquals(BackgroundFileSignature.REASON_UNKNOWN, r.reason)
    }

    @Test
    fun `声明 MIME 永不单独放行（R-02 核心断言）`() {
        val r = sniff(head("00-11-22-33"), name = null, declared = "image/gif")
        assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
    }

    @Test
    fun `无扩展名 MPKG 后缀非 zip 拒绝`() {
        // 名为 .mpkg 但内容不是 zip → 认不出（内容权威，不进解包链）。
        val r = sniff(head("00-11-22-33"), name = "scene.mpkg")
        assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
    }

    @Test
    fun `普通 zip 无 scene 拒绝为压缩包（不进解包链）`() {
        val r = sniff(zipLocal(), name = "pack.zip", declared = "application/zip")
        assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
        assertEquals(BackgroundFileSignature.REASON_PLAIN_ZIP, r.reason)
    }

    @Test
    fun `APK 是 zip 但无 scene 同样拒绝`() {
        // APK = zip 容器 + classes.dex 等条目 → zipHasSceneJson 为 false。
        val r = sniff(zipLocal(), zipHasScene = false)
        assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
        assertEquals(BackgroundFileSignature.REASON_PLAIN_ZIP, r.reason)
    }

    @Test
    fun `空 zip 与分卷 zip 拒绝（PK0506_PK0708）`() {
        listOf(zipEocd(), zipSpanned()).forEach { head ->
            val r = sniff(head, zipHasScene = true)
            assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
            assertEquals(BackgroundFileSignature.REASON_PLAIN_ZIP, r.reason)
        }
    }

    @Test
    fun `ZIP 加唯一 scene 判定为 MPKG（D-2）`() {
        val r = sniff(zipLocal(), zipHasScene = true)
        assertEquals(BackgroundFileSignature.SourceKind.MPKG, r.kind)
        assertNull(r.mime)
        assertNull(r.reason)
    }

    @Test
    fun `截断头不误判（短于魔数即未知）`() {
        val r = sniff("GI".toByteArray(Charsets.US_ASCII), name = "x.txt")
        assertEquals(BackgroundFileSignature.SourceKind.REJECTED, r.kind)
    }

    // ── zip 场景探测（zipHasSceneJson，只看条目名）───────────────

    @Test
    fun `唯一安全 scene_json 通过场景探测（含子目录）`() {
        assertTrue(
            BackgroundFileSignature.zipHasSceneJson(listOf("scene.json", "a.png")),
        )
        assertTrue(
            BackgroundFileSignature.zipHasSceneJson(listOf("scenes/scene.json", "media/bg.mp4")),
        )
    }

    @Test
    fun `双 scene 拒绝场景探测（fail-closed）`() {
        assertFalse(
            BackgroundFileSignature.zipHasSceneJson(
                listOf("scene.json", "meta/scene.json", "a.png"),
            ),
        )
    }

    @Test
    fun `穿越或不安全 scene 路径拒绝场景探测`() {
        listOf(
            "../scene.json",
            "/scene.json",
            "..\\scene.json",
            ".hidden/scene.json",
        ).forEach { name ->
            assertFalse("应拒绝：$name", BackgroundFileSignature.zipHasSceneJson(listOf(name)))
        }
    }

    @Test
    fun `无 scene 或同名变体不算场景`() {
        assertFalse(BackgroundFileSignature.zipHasSceneJson(emptyList()))
        assertFalse(BackgroundFileSignature.zipHasSceneJson(listOf("media/bg.mp4")))
        // basename 不是精确 scene.json → 不是场景条目。
        assertFalse(BackgroundFileSignature.zipHasSceneJson(listOf("scene.json.bak")))
        assertFalse(BackgroundFileSignature.zipHasSceneJson(listOf("my-scene.json")))
    }
}
