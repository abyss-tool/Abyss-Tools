package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 镜像目录单测（v0.7.0）：改写语义 / 形态判定 / 白名单推导 / 还原闭环。
 */
class MirrorCatalogTest {

    private val releaseUrl =
        "https://github.com/abyss-tool/Abyss-Tools-Release/releases/download/v0.3.0/abyss-tools-v0.3.0.apk"
    private val rawUrl =
        "https://raw.githubusercontent.com/abyss-tool/Abyss-Plugins/main/plugins.json"

    // ── 形态判定 ─────────────────────────────────────────────────────

    @Test
    fun `github release 资产判定为 RELEASE`() {
        assertEquals(MirrorAssetKind.RELEASE, MirrorCatalog.assetKindOf(releaseUrl))
    }

    @Test
    fun `raw 文本判定为 RAW`() {
        assertEquals(MirrorAssetKind.RAW, MirrorCatalog.assetKindOf(rawUrl))
    }

    @Test
    fun `非 GitHub 域判定为 null（不改写直通）`() {
        assertNull(MirrorCatalog.assetKindOf("https://example.com/file.bin"))
        assertNull(MirrorCatalog.assetKindOf("file:///local/path"))
        assertNull(MirrorCatalog.assetKindOf("http://github.com/insecure")) // http 非 https
    }

    // ── 改写语义 ─────────────────────────────────────────────────────

    @Test
    fun `PREFIX 镜像改写 = 前缀拼接原始 URL`() {
        val mirror = MirrorCatalog.byId("gh-proxy-org")!!
        assertEquals("https://gh-proxy.org/$releaseUrl", MirrorCatalog.rewrite(mirror, releaseUrl))
        assertEquals("https://gh-proxy.org/$rawUrl", MirrorCatalog.rewrite(mirror, rawUrl))
    }

    /** 目录里当前没有 HOST_SWAP 镜像（raw.gitmirror.com 域名已不存在，已下架），改写逻辑仍需覆盖。 */
    private val syntheticSwap = DownloadMirror(
        id = "synthetic-swap",
        label = "synthetic",
        strategy = MirrorStrategy.HOST_SWAP,
        swapHost = "raw.example-mirror.test",
        appliesTo = setOf(MirrorAssetKind.RAW),
        region = MirrorRegion.DOMESTIC,
    )

    @Test
    fun `HOST_SWAP 镜像只改写 raw 域且仅替换 host`() {
        assertEquals(
            "https://raw.example-mirror.test/abyss-tool/Abyss-Plugins/main/plugins.json",
            MirrorCatalog.rewrite(syntheticSwap, rawUrl),
        )
        // HOST_SWAP 不服务 RELEASE 形态 → 原样返回
        assertEquals(releaseUrl, MirrorCatalog.rewrite(syntheticSwap, releaseUrl))
    }

    @Test
    fun `已下架的失效镜像不再出现在目录里`() {
        // 2026-12 实测：两个域名公共 DNS 均无解析（NXDOMAIN），排在链首会让每次下载先撞死域
        assertNull(MirrorCatalog.byId("ghfast"))
        assertNull(MirrorCatalog.byId("raw-gitmirror"))
        assertFalse("ghfast.top" in MirrorCatalog.MIRROR_HOSTS)
        assertFalse("raw.gitmirror.com" in MirrorCatalog.MIRROR_HOSTS)
        assertTrue("gh-proxy.org" in MirrorCatalog.MIRROR_HOSTS)
    }

    @Test
    fun `DIRECT 镜像恒原样返回`() {
        assertEquals(releaseUrl, MirrorCatalog.rewrite(MirrorCatalog.DIRECT, releaseUrl))
        assertEquals(rawUrl, MirrorCatalog.rewrite(MirrorCatalog.DIRECT, rawUrl))
    }

    @Test
    fun `非 GitHub 域不经任何镜像改写`() {
        val url = "https://example.com/file.bin"
        MirrorCatalog.all.forEach { mirror ->
            assertEquals(url, MirrorCatalog.rewrite(mirror, url))
        }
    }

    // ── id 解析 / forAsset ──────────────────────────────────────────

    @Test
    fun `byId 未知 id 与 auto 均回退 null（直连语义）`() {
        assertNull(MirrorCatalog.byId(null))
        assertNull(MirrorCatalog.byId(MIRROR_AUTO))
        assertNull(MirrorCatalog.byId("nonexistent-mirror"))
        assertNotNull(MirrorCatalog.byId("gh-proxy-org"))
    }

    @Test
    fun `forAsset 只返回可服务该形态的镜像且 DIRECT 恒在列`() {
        val releaseMirrors = MirrorCatalog.forAsset(MirrorAssetKind.RELEASE)
        assertTrue(releaseMirrors.all { MirrorAssetKind.RELEASE in it.appliesTo })
        assertTrue(releaseMirrors.contains(MirrorCatalog.DIRECT)) // DIRECT 恒在列

        val rawMirrors = MirrorCatalog.forAsset(MirrorAssetKind.RAW)
        assertTrue(rawMirrors.all { MirrorAssetKind.RAW in it.appliesTo })
        assertTrue(rawMirrors.contains(MirrorCatalog.DIRECT))
        // 反代排在前、直连殿底（大陆网络直连几乎必败，只作兜底）
        assertEquals(MirrorCatalog.DIRECT, releaseMirrors.last())
    }

    // ── 还原闭环（FetchHostPolicy 联动的信任基础）────────────────────

    @Test
    fun `PREFIX 改写可无损还原原始 URL`() {
        val mirror = MirrorCatalog.byId("ghproxy-net")!!
        val rewritten = MirrorCatalog.rewrite(mirror, releaseUrl)
        assertEquals(releaseUrl, MirrorCatalog.originalUrlOf(rewritten))
    }

    @Test
    fun `HOST_SWAP 改写可还原原始 raw URL`() {
        // 目录里当前没有 HOST_SWAP 形态的镜像（raw.gitmirror.com 已下架），改写规则用合成镜像验证；
        // 还原只对目录内的镜像成立（FetchHostPolicy 只信任目录内的 host），合成镜像不在目录里。
        val rewritten = MirrorCatalog.rewrite(syntheticSwap, rawUrl)
        assertEquals(rawUrl.replaceFirst("https://raw.githubusercontent.com/", "https://${syntheticSwap.host}/"), rewritten)
        assertNull("目录外的镜像不予还原", MirrorCatalog.originalUrlOf(rewritten))
    }

    @Test
    fun `非镜像 URL 还原为 null`() {
        assertNull(MirrorCatalog.originalUrlOf(releaseUrl))
        assertNull(MirrorCatalog.originalUrlOf("https://evil.example.com/$releaseUrl"))
    }

    // ── 白名单推导 ──────────────────────────────────────────────────

    @Test
    fun `镜像域白名单 = 非 DIRECT 镜像 host 全集`() {
        val expected = MirrorCatalog.all
            .filter { it.strategy != MirrorStrategy.DIRECT }
            .map { it.host }
            .toSet()
        assertEquals(expected, MirrorCatalog.MIRROR_HOSTS)
        assertTrue("gh-proxy.org" in MirrorCatalog.MIRROR_HOSTS)
        assertTrue("ghfast.top" !in MirrorCatalog.MIRROR_HOSTS)
        assertTrue("github.com" !in MirrorCatalog.MIRROR_HOSTS) // 直连域不在镜像白名单
    }

    // ── 国内 / 国外小标签元数据 ──────────────────────────────────────

    @Test
    fun `国内反代与国外直连的地域标签一致`() {
        assertEquals(MirrorRegion.OVERSEAS, MirrorCatalog.DIRECT.region)
        assertEquals("国外", MirrorCatalog.DIRECT.regionLabel)
        assertTrue(MirrorCatalog.all.any { it.regionLabel == "国内" })
        MirrorCatalog.all
            .filter { it.strategy != MirrorStrategy.DIRECT }
            .forEach { assertEquals(MirrorRegion.DOMESTIC, it.region) }
    }
}
