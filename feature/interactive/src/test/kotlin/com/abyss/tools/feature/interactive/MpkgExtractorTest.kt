package com.abyss.tools.feature.interactive

import com.abyss.tools.core.common.background.BackgroundErrorCode
import com.abyss.tools.core.common.background.BackgroundSpec
import com.abyss.tools.core.common.background.PlaybackGateDto
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.feature.background.SourceResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * U10 · `.mpkg` 本地解包器测试（N-ENG-012 补测试批次 —— 登记台账指引
 * 「交互模式状态机单测」的解包与清单落账面）。
 *
 * 覆盖口径：
 *  - `extract` 的 fail-closed 阶梯（包体超限 / 缺 scene / 非白名单条目 /
 *    坏 zip）与**半份产物清理**（失败不留目录）；
 *  - 合法包走到 JVM 边界（真机解码 BitmapFactory 在 stub 下不可用）→
 *    如实 E_BG_DECODE_FAILED 且目录已清理 —— 顺带验证魔数判定先于解码发生；
 *  - `register` 的清单语义（资产去重替换 / 激活 / 闸门模式 / 采样降级 /
 *    package 元数据 / 互动配置透传 / 原子写口径）。
 *
 * 替身：[FakeRepo] 继承 BackgroundRepository（open 化于本批次），update
 * 在内存中执行 transform（不落盘），dirForAssets 指向临时目录。
 */
class MpkgExtractorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sha256Hex(file: File): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

    private fun zip(vararg entries: Pair<String, ByteArray>): File {
        val f = tmp.newFile("pkg.mpkg")
        ZipOutputStream(f.outputStream().buffered()).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return f
    }

    private fun sceneJson(mediaFile: String = "media.png"): ByteArray =
        """{"schema":"abyss-scene-v1","mediaFile":"$mediaFile","loop":true,"parallaxFactor":0.08,"interaction":{"enabled":true,"kinds":["TOUCH","TIME_OF_DAY","POWER_STATE"],"gyroUserOptIn":false}}""".toByteArray()

    private fun pngBytes(): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, // PNG 魔数
        0, 0, 0, 13, 0, 0, 0, 1, // IHDR 片段头（伪 PNG，魔数判定用）
    )

    private fun snapshot(file: File, sizeBytes: Long = file.length()): SourceResolver.SourceSnapshot =
        SourceResolver.SourceSnapshot(
            file = file,
            head = file.readBytes().copyOf(32),
            displayName = file.name,
            declaredMime = null,
            sizeBytes = sizeBytes,
            sha256 = sha256Hex(file),
        )

    private class FakeRepo(private val dir: File) : BackgroundRepository(dir) {
        // 替身内存态（父类 spec 非 open，不可覆写——本字段即测试读数面）
        var current: BackgroundSpec = BackgroundSpec()
        val transforms = mutableListOf<(BackgroundSpec) -> BackgroundSpec>()
        override fun update(transform: (BackgroundSpec) -> BackgroundSpec): Result<BackgroundSpec> {
            transforms += transform
            current = transform(current)
            return Result.success(current)
        }
        override fun dirForAssets(): File = dir
    }

    private fun repo(): FakeRepo = FakeRepo(tmp.newFolder())

    private fun packagesDir(r: FakeRepo): File = File(r.dirForAssets(), "packages")

    // ── extract：fail-closed 阶梯 ──────────────────────────────────

    @Test
    fun `包体超限 —— 直接 E_BG_MPKG_BOMB（结构异常）`() {
        val extractor = MpkgExtractor(repo())
        val file = zip("scene.json" to sceneJson())
        val result = extractor.extract(snapshot(file, sizeBytes = MpkgExtractor.MAX_PACKAGE_BYTES + 1))
        assertTrue(result.isFailure)
        assertEquals("壁纸包结构异常", result.exceptionOrNull()?.message)
    }

    @Test
    fun `缺 scene —— E_BG_MPKG_INVALID（契约异常携带码与细节）`() {
        val extractor = MpkgExtractor(repo())
        val file = zip("media.png" to pngBytes())
        val result = extractor.extract(snapshot(file))
        assertTrue(result.isFailure)
        assertEquals("E_BG_MPKG_INVALID: 缺 scene.json", result.exceptionOrNull()?.message)
    }

    @Test
    fun `非白名单条目 —— 解压前拒绝且不留半份产物`() {
        val r = repo()
        val extractor = MpkgExtractor(r)
        val file = zip("scene.json" to sceneJson(), "evil.dex" to byteArrayOf(1, 2, 3))
        val result = extractor.extract(snapshot(file))
        assertTrue(result.isFailure)
        assertEquals("E_BG_MPKG_INVALID: 非白名单条目 evil.dex", result.exceptionOrNull()?.message)
        // fail-closed：校验失败发生在解压前，packages 目录不残留
        assertTrue("解压前拒绝不应残留目录", !packagesDir(r).exists() || packagesDir(r).list().isNullOrEmpty())
    }

    @Test
    fun `坏 zip —— 解析失败如实失败（不猜内容）`() {
        val extractor = MpkgExtractor(repo())
        val file = tmp.newFile("broken.mpkg")
        file.writeBytes(byteArrayOf(0, 1, 2, 3, 4, 5))
        val result = extractor.extract(snapshot(file))
        assertTrue(result.isFailure)
    }

    @Test
    fun `合法包至 JVM 边界 —— 魔数判定通过、真机解码缺失如实 DECODE_FAILED 且清理目录`() {
        val r = repo()
        val extractor = MpkgExtractor(r)
        val file = zip("scene.json" to sceneJson(), "media.png" to pngBytes())
        val result = extractor.extract(snapshot(file))
        // 纯 JVM 无 BitmapFactory：走到探测即边界，必须以解码失败收场
        //（若报 UNSUPPORTED_MIME 说明魔数判定退化成了扩展名猜测——更早的红）
        assertTrue(result.isFailure)
        assertEquals("壁纸读不出来", result.exceptionOrNull()?.message)
        // 半份产物清理：fail-closed 不留 packages/<sha> 残目录
        val sha = sha256Hex(file)
        assertTrue("失败后不应残留解包目录", !File(packagesDir(r), sha).exists())
    }

    // ── register：清单落账语义（纯内存替身，IO 边界由 BackgroundContract 测试覆盖）──

    private fun assetOf(r: FakeRepo) = MpkgExtractor.MpkgAsset(
        sourceSha256 = "aa".repeat(32),
        packageDir = File(packagesDir(r), "aa".repeat(32)),
        sceneEntryName = "scene.json",
        scene = com.abyss.tools.core.common.background.SceneDescriptor(
            schema = "abyss-scene-v1",
            mediaFile = "media.png",
            loop = true,
            interaction = com.abyss.tools.core.common.background.SceneInteraction(
                enabled = true, kinds = listOf("TOUCH", "GYRO"), gyroUserOptIn = true,
            ),
        ),
        media = com.abyss.tools.core.common.background.BackgroundAsset(
            id = "media-1", kind = "ANIMATED_IMAGE", source = "LOCAL_MPKG",
            file = "backgrounds/packages/${"aa".repeat(32)}/media.png",
            posterFile = null, mime = "image/gif", sha256 = "bb".repeat(32),
            width = 8, height = 8, sizeBytes = 16, durationMs = null,
            importedAt = "2026-12-29T00:00:00+08:00", uriRef = null,
        ),
        entryCount = 2,
        unpackedBytes = 48,
        maxRatio = 3,
    )

    @Test
    fun `register 首次导入 —— 追加资产并设为激活、开启动态背景`() {
        val r = repo()
        val extractor = MpkgExtractor(r)
        val asset = assetOf(r)
        val media = extractor.register(asset, PlaybackGateDto()).getOrThrow()
        assertEquals(asset.media, media)
        val spec = r.current
        assertTrue(spec.enabled)
        assertEquals("media-1", spec.activeId)
        assertEquals(listOf(asset.media), spec.assets)
    }

    @Test
    fun `register 重复导入 —— 同 id 资产替换不追加（清单一致性）`() {
        val r = repo()
        val extractor = MpkgExtractor(r)
        val first = extractor.register(assetOf(r), PlaybackGateDto()).getOrThrow()
        val second = extractor.register(assetOf(r), PlaybackGateDto()).getOrThrow()
        assertEquals(first.id, second.id)
        assertEquals(1, r.current.assets.size)
    }

    @Test
    fun `register 闸门快照 —— 全 true 写 LIVE 且保留采样档、不全 true 写 POSTER 且降 1FPS`() {
        // 预置用户采样档（区分「保留」与「降级」两个分支）
        val r = repo()
        r.update { it.copy(samplePolicy = "SAMPLE_4FPS") }
        val extractor = MpkgExtractor(r)
        extractor.register(assetOf(r), PlaybackGateDto())
        assertEquals("LIVE", r.current.playback.mode)
        assertEquals("闸门全 true 应保留用户采样档", "SAMPLE_4FPS", r.current.samplePolicy)

        val r2 = repo()
        r2.update { it.copy(samplePolicy = "SAMPLE_4FPS") }
        val extractor2 = MpkgExtractor(r2)
        extractor2.register(assetOf(r2), PlaybackGateDto(powerOk = false))
        assertEquals("POSTER", r2.current.playback.mode)
        assertEquals("闸门不全应降 1FPS", "SAMPLE_1FPS", r2.current.samplePolicy)
    }

    @Test
    fun `register 元数据 —— package 块与互动配置按解包产物登记`() {
        val r = repo()
        val extractor = MpkgExtractor(r)
        val asset = assetOf(r)
        extractor.register(asset, PlaybackGateDto())
        val pkg = r.current.pkg
        assertEquals("MPKG", pkg.format)
        assertEquals("aa".repeat(32), pkg.sourceSha256)
        assertEquals("backgrounds/packages/${"aa".repeat(32)}", pkg.dir)
        assertEquals(2, pkg.entryCount)
        assertEquals(48L, pkg.unpackedBytes)
        assertEquals(3, pkg.maxRatio)
        assertEquals("backgrounds/packages/${"aa".repeat(32)}/scene.json", pkg.sceneFile)
        val interaction = r.current.interaction
        assertTrue(interaction.enabled)
        assertEquals(listOf("TOUCH", "GYRO"), interaction.kinds)
        assertTrue(interaction.gyroUserOptIn)
    }
}
