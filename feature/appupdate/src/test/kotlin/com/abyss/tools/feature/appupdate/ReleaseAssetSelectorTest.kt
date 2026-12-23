package com.abyss.tools.feature.appupdate

import com.abyss.tools.feature.appupdate.ReleaseAssetSelector.Abi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseAssetSelectorTest {

    private fun asset(name: String, size: Long = 1) =
        ReleaseAsset(name = name, sizeBytes = size, downloadUrl = "https://example.invalid/$name", sha256 = null)

    // ── ABI 择优 ──────────────────────────────────────────────────────

    @Test
    fun `优先 arm64-v8a 其次 universal`() {
        val assets = listOf(
            asset("app-universal-release.apk"),
            asset("app-x86_64-release.apk"),
            asset("app-armeabi-v7a-release.apk"),
            asset("app-arm64-v8a-release.apk"),
        )
        assertEquals("app-arm64-v8a-release.apk", ReleaseAssetSelector.pick(assets)!!.name)
        assertEquals(
            listOf(
                "app-arm64-v8a-release.apk",
                "app-universal-release.apk",
                "app-x86_64-release.apk",
                "app-armeabi-v7a-release.apk",
            ),
            ReleaseAssetSelector.rank(assets).map { it.name },
        )
    }

    @Test
    fun `没有 arm64 时取 universal`() {
        val assets = listOf(asset("app-x86_64.apk"), asset("app-universal.apk"))
        assertEquals("app-universal.apk", ReleaseAssetSelector.pick(assets)!!.name)
    }

    @Test
    fun `arm64 与 universal 都没有时按原始顺序取第一个`() {
        val assets = listOf(asset("app-x86_64-release.apk"), asset("app-armeabi-v7a-release.apk"))
        assertEquals("app-x86_64-release.apk", ReleaseAssetSelector.pick(assets)!!.name)
    }

    @Test
    fun `同一 ABI 档内 debug 与 unsigned 构建靠后`() {
        val assets = listOf(
            asset("app-arm64-v8a-debug.apk"),
            asset("app-arm64-v8a-release-unsigned.apk"),
            asset("app-arm64-v8a-release.apk"),
        )
        assertEquals("app-arm64-v8a-release.apk", ReleaseAssetSelector.pick(assets)!!.name)
        // arm64 的 debug 构建仍然排在 universal 的正式构建之前（ABI 档是第一排序键，
        // 规格只规定「优先 arm64-v8a，其次 universal」；构建类型只在同档内做次级排序）
        val mixed = assets + asset("app-universal-release.apk")
        assertEquals("app-arm64-v8a-release.apk", ReleaseAssetSelector.pick(mixed)!!.name)
        assertEquals(
            listOf(
                "app-arm64-v8a-release.apk",
                "app-arm64-v8a-debug.apk",
                "app-arm64-v8a-release-unsigned.apk",
                "app-universal-release.apk",
            ),
            ReleaseAssetSelector.rank(mixed).map { it.name },
        )
    }

    // ── APK 过滤 ──────────────────────────────────────────────────────

    @Test
    fun `只认 apk 后缀且大小写无关`() {
        val assets = listOf(
            asset("sha256sums.txt"),
            asset("app-bundle.xapk"),
            asset("app-bundle.apkm"),
            asset("source.zip"),
            asset("APP-UNIVERSAL.APK"),
        )
        assertEquals("APP-UNIVERSAL.APK", ReleaseAssetSelector.pick(assets)!!.name)
    }

    @Test
    fun `排序时非 APK 资产排在最后并保持原序`() {
        val assets = listOf(
            asset("notes.txt"),
            asset("app-universal.apk"),
            asset("sha256sums.txt"),
            asset("app-arm64-v8a.apk"),
        )
        assertEquals(
            listOf("app-arm64-v8a.apk", "app-universal.apk", "notes.txt", "sha256sums.txt"),
            ReleaseAssetSelector.rank(assets).map { it.name },
        )
    }

    @Test
    fun `没有任何 APK 资产时不推荐`() {
        assertNull(ReleaseAssetSelector.pick(listOf(asset("a.txt"), asset("b.zip"))))
        assertNull(ReleaseAssetSelector.pick(emptyList()))
    }

    @Test
    fun `排序稳定且不修改输入顺序`() {
        val assets = listOf(
            asset("app-arm64-v8a-a.apk"),
            asset("app-arm64-v8a-b.apk"),
            asset("app-universal.apk"),
        )
        assertEquals(
            listOf("app-arm64-v8a-a.apk", "app-arm64-v8a-b.apk", "app-universal.apk"),
            ReleaseAssetSelector.rank(assets).map { it.name },
        )
        assertEquals("app-universal.apk", assets[2].name)
    }

    // ── ABI 识别 ──────────────────────────────────────────────────────

    @Test
    fun `按文件名识别 ABI 档`() {
        assertEquals(Abi.ARM64_V8A, ReleaseAssetSelector.abiOf("app-arm64-v8a-release.apk"))
        assertEquals(Abi.ARM64_V8A, ReleaseAssetSelector.abiOf("app.arm64.apk"))
        assertEquals(Abi.ARM64_V8A, ReleaseAssetSelector.abiOf("App-AArch64.APK"))
        assertEquals(Abi.UNIVERSAL, ReleaseAssetSelector.abiOf("app-universal-release.apk"))
        assertEquals(Abi.X86_64, ReleaseAssetSelector.abiOf("app-x86_64.apk"))
        assertEquals(Abi.X86_64, ReleaseAssetSelector.abiOf("app-amd64.apk"))
        assertEquals(Abi.ARMEABI_V7A, ReleaseAssetSelector.abiOf("app-armeabi-v7a.apk"))
        assertEquals(Abi.X86, ReleaseAssetSelector.abiOf("app-x86.apk"))
        assertEquals(Abi.UNKNOWN, ReleaseAssetSelector.abiOf("app-release.apk"))
        assertEquals(Abi.UNKNOWN, ReleaseAssetSelector.abiOf("arm64bit-tool.apk"))
    }

    @Test
    fun `isApk 只认 apk 后缀`() {
        assertEquals(true, ReleaseAssetSelector.isApk("a.apk"))
        assertEquals(true, ReleaseAssetSelector.isApk("A.ApK"))
        assertEquals(false, ReleaseAssetSelector.isApk("a.apk.1"))
        assertEquals(false, ReleaseAssetSelector.isApk("apk"))
        assertEquals(false, ReleaseAssetSelector.isApk("a.xapk"))
    }
}
