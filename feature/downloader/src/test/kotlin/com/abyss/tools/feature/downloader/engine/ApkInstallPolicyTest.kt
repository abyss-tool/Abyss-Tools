package com.abyss.tools.feature.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DL-006 —— 「安装」衔接纯策略（完成态 / APK 扩展名 / 校验依据 / 文件 / 网关）。
 */
class ApkInstallPolicyTest {

    private fun snap(
        state: DownloadPhase = DownloadPhase.COMPLETED,
        name: String = "app-release.apk",
        verify: VerifyState = VerifyState.SELF_CONSISTENT,
    ) = TaskSnapshot(
        taskId = "t1",
        seq = 1,
        state = state,
        fileName = name,
        totalBytes = 1024,
        receivedBytes = 1024,
        speedBps = 0,
        chunksDone = 1,
        chunksTotal = 1,
        sources = emptyList(),
        verifyState = verify,
        rangesSupported = true,
        degraded = false,
        error = null,
    )

    @Test
    fun `已完成且校验通过的 APK 可安装`() {
        val s = snap()
        assertNull(ApkInstallPolicy.refusal(s))
        assertTrue(ApkInstallPolicy.canOffer(s))
    }

    @Test
    fun `APK 扩展名大小写不敏感`() {
        assertTrue(ApkInstallPolicy.isApk("Abyss.APK"))
        assertTrue(ApkInstallPolicy.isApk("a.apk"))
        assertFalse(ApkInstallPolicy.isApk("a.apk.zip"))
        assertFalse(ApkInstallPolicy.isApk("apk"))
        assertNull(ApkInstallPolicy.refusal(snap(name = "ABYSS.APK")))
    }

    @Test
    fun `非完成态一律拒绝`() {
        val states = listOf(
            DownloadPhase.QUEUED, DownloadPhase.PROBING, DownloadPhase.DOWNLOADING,
            DownloadPhase.VERIFYING, DownloadPhase.PAUSED, DownloadPhase.FAILED, DownloadPhase.CANCELED,
        )
        states.forEach { st ->
            val s = snap(state = st)
            assertNotNull("$st 不得可装", ApkInstallPolicy.refusal(s))
            assertFalse(ApkInstallPolicy.canOffer(s))
        }
    }

    @Test
    fun `非 APK 文件拒绝安装`() {
        val s = snap(name = "archive.zip")
        val r = ApkInstallPolicy.refusal(s)
        assertNotNull(r)
        assertEquals("不是 APK 文件", r)
    }

    @Test
    fun `无校验依据的完成件拒绝安装`() {
        val s = snap(verify = VerifyState.UNVERIFIED)
        val r = ApkInstallPolicy.refusal(s)
        assertEquals("文件无校验依据，已拒绝安装", r)
        assertFalse(ApkInstallPolicy.canOffer(s))
    }

    @Test
    fun `强校验与本自身校验均可安装`() {
        assertNull(ApkInstallPolicy.refusal(snap(verify = VerifyState.STRONG)))
        assertNull(ApkInstallPolicy.refusal(snap(verify = VerifyState.SELF_CONSISTENT)))
        // 从未写校验态的旧完成件（NONE）不视为「无依据」负标本例 —— 按可装处理
        assertNull(ApkInstallPolicy.refusal(snap(verify = VerifyState.NONE)))
    }

    @Test
    fun `文件缺失或网关未装配时给出人话拒绝`() {
        assertEquals("安装文件不存在", ApkInstallPolicy.refusal(snap(), fileExists = false))
        assertEquals("安装通道未装配", ApkInstallPolicy.refusal(snap(), installerReady = false))
        // 短路优先级：完成态 / 扩展名 / 校验 先于 文件 / 网关
        assertEquals(
            "任务未完成，不能安装",
            ApkInstallPolicy.refusal(snap(state = DownloadPhase.DOWNLOADING), fileExists = false, installerReady = false),
        )
    }
}