package com.abyss.tools.core.shell

import java.io.File
import java.nio.file.Files
import kotlin.system.measureTimeMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 归墟守护进程侧执行引擎：在 CI 的 JVM 上跑真实的 `sh`，
 * 覆盖退出码、双流分离、截断、超时强杀、并发上限与分片暂存。
 */
class NexusExecEngineTest {

    private val engine = NexusExecEngine()

    private fun run(command: String, timeoutMs: Long = 10_000L, maxBytes: Int = 1 shl 20) =
        engine.run(command, timeoutMs, maxBytes)

    @Test
    fun echoReturnsStdoutAndZeroExit() {
        val outcome = run("echo hello")
        assertEquals(0, outcome.exitCode)
        assertEquals("hello\n", outcome.stdout)
        assertEquals("", outcome.stderr)
        assertFalse(outcome.truncated)
        assertFalse(outcome.timedOut)
        assertFalse(outcome.streamAbandoned)
    }

    @Test
    fun exitCodeIsReportedAsIs() {
        assertEquals(3, run("exit 3").exitCode)
        assertEquals(127, run("definitely-not-a-command-xyz").exitCode)
    }

    @Test
    fun stderrIsSeparateFromStdout() {
        val outcome = run("echo out; echo err 1>&2")
        assertEquals("out\n", outcome.stdout)
        assertEquals("err\n", outcome.stderr)
    }

    @Test
    fun oversizedOutputIsTruncatedAndDrained() {
        val outcome = run(
            "i=0; while [ \$i -lt 5000 ]; do echo 0123456789012345678901234567890123456789012345678901234567890123456789; i=\$((i+1)); done",
            maxBytes = 4096,
        )
        assertEquals(0, outcome.exitCode)
        assertTrue(outcome.truncated)
        assertTrue(outcome.stdout.length <= 4096)
        assertTrue(outcome.stdout.startsWith("0123456789"))
        assertFalse(outcome.streamAbandoned)
    }

    @Test
    fun timeoutKillsTheProcessTreeQuickly() {
        val elapsed = measureTimeMillis {
            val outcome = run("sleep 5; echo done", timeoutMs = 1_000L)
            assertTrue(outcome.timedOut)
            assertFalse(outcome.streamAbandoned)
            assertFalse(outcome.stdout.contains("done"))
        }
        assertTrue("超时后应很快返回，实际 ${elapsed}ms", elapsed < 4_000L)
    }

    @Test
    fun guardRejectsBlankNullAndOutOfRange() {
        assertNotNull(NexusExecGuard.violation("   ", 30_000L, 1024))
        assertNotNull(NexusExecGuard.violation("echo a\u0000b", 30_000L, 1024))
        assertNotNull(NexusExecGuard.violation("a".repeat(NexusExecGuard.MAX_COMMAND_CHARS + 1), 30_000L, 1024))
        assertNotNull(NexusExecGuard.violation("echo a", 999L, 1024))
        assertNotNull(NexusExecGuard.violation("echo a", NexusExecGuard.MAX_TIMEOUT_MS + 1, 1024))
        assertNotNull(NexusExecGuard.violation("echo a", 30_000L, 0))
        assertNotNull(NexusExecGuard.violation("echo a", 30_000L, NexusExecGuard.MAX_STREAM_BYTES + 1))
        assertNull(NexusExecGuard.violation("echo a", NexusExecGuard.MIN_TIMEOUT_MS, 1))
        assertNull(NexusExecGuard.violation("a".repeat(NexusExecGuard.MAX_COMMAND_CHARS), NexusExecGuard.MAX_TIMEOUT_MS, NexusExecGuard.MAX_STREAM_BYTES))
    }

    @Test
    fun invalidArgumentsNeverStartACommand() {
        try {
            engine.run("echo nope", 10L, 1024)
            fail("超时越界应被拒绝")
        } catch (e: IllegalArgumentException) {
            assertFalse(e.message.isNullOrBlank())
        }
    }

    @Test
    fun concurrentLimitRejectsExtraCommands() {
        val single = NexusExecEngine(maxConcurrent = 1)
        val dir = Files.createTempDirectory("nexus-busy").toFile()
        try {
            val marker = File(dir, "started")
            val first = Thread {
                single.run("touch ${marker.absolutePath}; sleep 2", 10_000L, 1024)
            }
            first.start()
            val deadline = System.currentTimeMillis() + 5_000L
            while (!marker.exists() && System.currentTimeMillis() < deadline) Thread.sleep(20)
            assertTrue("先到的命令应已开始", marker.exists())
            try {
                single.run("echo second", 10_000L, 1024)
                fail("并发已满时应拒绝新命令")
            } catch (e: NexusExecBusyException) {
                assertFalse(e.message.isNullOrBlank())
            }
            first.join(10_000L)
            assertEquals(0, single.run("echo third", 10_000L, 1024).exitCode)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun wrapperEmbedsCommandAndRoundedTimeout() {
        val wrapped = NexusExecGuard.wrap("echo a; echo b", 1_500L)
        assertTrue(wrapped.contains("( sleep 2; nexus_kill_tree"))
        assertTrue(wrapped.contains("\necho a; echo b\n) &"))
        assertTrue(wrapped.contains("exit \"\$nexus_rc\""))
        assertTrue(NexusExecGuard.wrap("echo a", 1_000L).contains("( sleep 1;"))
        assertTrue(NexusExecGuard.wrap("echo a", 1_001L).contains("( sleep 2;"))
    }

    @Test
    fun wrapperKeepsExitCodeAndSeparatesStreams() {
        val outcome = run("echo out; echo err 1>&2; exit 7")
        assertEquals(7, outcome.exitCode)
        assertEquals("out\n", outcome.stdout)
        assertEquals("err\n", outcome.stderr)
    }

    @Test
    fun sliceCutsByChunkAndHandlesBounds() {
        val text = "a".repeat(NexusExecGuard.CHUNK_CHARS) + "b"
        assertEquals(NexusExecGuard.CHUNK_CHARS, NexusExecGuard.slice(text, 0).length)
        assertEquals("b", NexusExecGuard.slice(text, NexusExecGuard.CHUNK_CHARS))
        assertEquals("", NexusExecGuard.slice(text, text.length))
        assertEquals("", NexusExecGuard.slice(text, -1))
        assertEquals("cdef", NexusExecGuard.slice("abcdef", 2))
    }

    @Test
    fun storeReturnsSlicesOnlyToItsOwner() {
        var now = 1_000L
        val store = NexusExecStore(maxEntries = 2, ttlMs = 1_000L, clock = { now }, newId = { "id-1" })
        val outcome = NexusExecOutcome(
            exitCode = 0,
            stdout = "x".repeat(NexusExecGuard.CHUNK_CHARS + 10),
            stderr = "err",
            truncated = false,
            timedOut = false,
            streamAbandoned = false,
        )
        assertEquals("id-1", store.put(10100, outcome))
        assertEquals(NexusExecGuard.CHUNK_CHARS, store.read("id-1", 10100, NexusExecGuard.STREAM_STDOUT, 0)!!.length)
        assertEquals("x".repeat(10), store.read("id-1", 10100, NexusExecGuard.STREAM_STDOUT, NexusExecGuard.CHUNK_CHARS))
        assertEquals("err", store.read("id-1", 10100, NexusExecGuard.STREAM_STDERR, 0))
        assertEquals("", store.read("id-1", 10100, NexusExecGuard.STREAM_STDERR, 3))
        try {
            store.read("id-1", 20200, NexusExecGuard.STREAM_STDOUT, 0)
            fail("别的 uid 不应读到输出")
        } catch (e: SecurityException) {
            // expected
        }
        try {
            store.read("id-1", 10100, 9, 0)
            fail("非法流编号应被拒绝")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        assertNull(store.read("missing", 10100, NexusExecGuard.STREAM_STDOUT, 0))
    }

    @Test
    fun storeEvictsOldestAndExpiredEntries() {
        var now = 5_000L
        var counter = 0
        val store = NexusExecStore(maxEntries = 2, ttlMs = 1_000L, clock = { now }, newId = { "id-${++counter}" })
        val outcome = NexusExecOutcome(0, "a", "", truncated = false, timedOut = false, streamAbandoned = false)
        store.put(1, outcome)
        store.put(1, outcome)
        assertEquals("id-3", store.put(1, outcome))
        assertNull(store.read("id-1", 1, NexusExecGuard.STREAM_STDOUT, 0))
        assertEquals("a", store.read("id-3", 1, NexusExecGuard.STREAM_STDOUT, 0))
        now += 1_001L
        assertEquals(0, store.size())
        assertNull(store.read("id-3", 1, NexusExecGuard.STREAM_STDOUT, 0))
    }

    @Test
    fun randomIdsAreUniqueAndHex() {
        val ids = (1..64).map { NexusExecStore.randomId() }.toSet()
        assertEquals(64, ids.size)
        ids.forEach { id ->
            assertEquals(32, id.length)
            assertTrue(id.all { it in "0123456789abcdef" })
        }
    }
}
