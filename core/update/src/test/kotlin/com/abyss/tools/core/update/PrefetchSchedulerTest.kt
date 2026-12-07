package com.abyss.tools.core.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

/**
 * N-UPD-004 · PrefetchScheduler 四条件门 + 只下载不安装单测（AC-014）：
 * 关闭 / 非 WiFi / 低电量 / 电量不足 → 零动作；四条件满足 → 只下载并校验。
 */
class PrefetchSchedulerTest {

    @Test
    fun `四条件门矩阵（AC-014）`() {
        val base = PrefetchScheduler.Conditions(enabled = true, wifi = true, batteryPct = 80, lowPower = false)
        assertTrue(PrefetchScheduler.shouldPrefetch(base, hasUpdate = true))
        // 任一不满足 → 不产生任何后台下载
        assertFalse(PrefetchScheduler.shouldPrefetch(base.copy(enabled = false), hasUpdate = true))
        assertFalse(PrefetchScheduler.shouldPrefetch(base.copy(wifi = false), hasUpdate = true))
        assertFalse(PrefetchScheduler.shouldPrefetch(base.copy(lowPower = true), hasUpdate = true))
        assertFalse(PrefetchScheduler.shouldPrefetch(base.copy(batteryPct = 30), hasUpdate = true))
        assertFalse(PrefetchScheduler.shouldPrefetch(base.copy(batteryPct = 31), hasUpdate = false))
    }

    @Test
    fun `预热只下载不安装（downloadVerifiedApk 命中，无 installApk 调用）`() = runTest {
        val payload = ByteArray(4096) { (it % 197).toByte() }
        val sha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val tmp: File = Files.createTempDirectory("prefetch").toFile()
        try {
            val transport = object : HttpTransport {
                var downloaded = 0
                override fun get(url: String): String = throw IOException("unused")
                override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
                    downloaded++
                    dest.writeBytes(payload)
                }
            }
            // 注入满足条件的快照 → prefetch 走下载
            PrefetchScheduler.currentConditions = {
                PrefetchScheduler.Conditions(enabled = true, wifi = true, batteryPct = 90, lowPower = false)
            }
            val manager = UpdateManager(
                transport = transport,
                versionJsonUrl = "https://example.com/version.json",
                cacheDir = File(tmp, "updates"),
            )
            val info = DownloadInfo(url = "https://example.com/app.apk", sizeBytes = payload.size.toLong(), sha256 = sha)
            PrefetchScheduler.prefetch(manager, info)
            assertTrue("预热应触发下载（实测 ${transport.downloaded} 次）", transport.downloaded >= 1)
            // 产物已缓存且校验通过（后续点击安装秒回）；无任何安装动作发生
            val dest = File(File(tmp, "updates"), "app.apk")
            assertTrue(dest.exists())
            assertArrayEquals(payload, dest.readBytes())
        } finally {
            tmp.deleteRecursively()
            PrefetchScheduler.currentConditions = {
                PrefetchScheduler.Conditions(enabled = false, wifi = false, batteryPct = 0, lowPower = true)
            }
        }
    }

    @Test
    fun `条件不满足时零动作（AC-014 后半）`() = runTest {
        var downloaded = false
        val transport = object : HttpTransport {
            override fun get(url: String): String = throw IOException("unused")
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
                downloaded = true
                dest.writeBytes(ByteArray(1))
            }
        }
        PrefetchScheduler.currentConditions = {
            PrefetchScheduler.Conditions(enabled = true, wifi = false, batteryPct = 90, lowPower = false)
        }
        val tmp: File = Files.createTempDirectory("prefetch-off").toFile()
        try {
            val manager = UpdateManager(
                transport = transport,
                versionJsonUrl = "https://example.com/version.json",
                cacheDir = File(tmp, "updates"),
            )
            PrefetchScheduler.prefetch(manager, DownloadInfo(url = "https://example.com/app.apk"))
            assertFalse("非 WiFi 不得产生任何后台下载", downloaded)
        } finally {
            tmp.deleteRecursively()
            PrefetchScheduler.currentConditions = {
                PrefetchScheduler.Conditions(enabled = false, wifi = false, batteryPct = 0, lowPower = true)
            }
        }
    }
}
