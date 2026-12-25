package com.abyss.tools.core.update

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * N-UPD-006（Phase 0 基线采集）：UpdateManager 把整包摘要校验耗时经
 * [UpdateManager.eventListener] 汇出（verify_ms 口径），未挂接监听时行为不变。
 */
class UpdateManagerEventsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val payload = "APK-BYTES".repeat(64)
    private val sha = Digests.sha256(payload.toByteArray())
    private val info = DownloadInfo(url = "https://github.com/x/y/releases/download/a.apk", sizeBytes = payload.length.toLong(), sha256 = sha)

    private val transport = object : HttpTransport {
        override fun get(url: String): String = throw IllegalStateException("not used")
        override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
            dest.writeBytes(payload.toByteArray())
        }
    }

    @Test
    fun `downloadVerifiedApk emits verify timing and marks cache hits`() = runBlocking {
        val manager = UpdateManager(transport, "https://x/version.json", tmp.newFolder("updates"))
        val events = mutableListOf<UpdateEvent>()
        manager.eventListener = { events += it }

        manager.downloadVerifiedApk(info).getOrThrow()
        val first = events.single { it.phase == UpdateEvent.Phase.VERIFY_COMPLETED }
        assertEquals(payload.length.toLong(), first.bytesDownloaded)
        assertTrue(first.latencyMs >= 0)
        assertEquals("false", first.extra["cacheHit"])

        events.clear()
        manager.downloadVerifiedApk(info).getOrThrow() // 同名 + 摘要通过 → 秒回
        assertEquals("true", events.single { it.phase == UpdateEvent.Phase.VERIFY_COMPLETED }.extra["cacheHit"])
    }

    @Test
    fun `listener failures never break the download pipeline`() = runBlocking {
        val manager = UpdateManager(transport, "https://x/version.json", tmp.newFolder("updates"))
        manager.eventListener = { throw IllegalStateException("listener exploded") }
        assertTrue(manager.downloadVerifiedApk(info).isSuccess)
    }
}
