package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * P11-E · 调度审计日志（JSONL）测试：同步落盘、写失败抛出（审计不可丢）、读回可解码、体积有界。
 */
class JsonlDispatchAuditJournalTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun record(outcome: String = "Success", sent: Boolean = true) = DispatchAuditRecord(
        dispatchId = "dp-0123456789abcdef", operationId = "identity-probe", outcomeKind = outcome, phase = DispatchPhase.EXECUTING,
        selectedBackendId = "root-su", requestedMode = "Pinned(backendId=root-su)", selectionReason = "钉选 root-su",
        rejectedCandidateCount = 1, fallbackCount = 0, executionRequestSent = sent, sideEffects = SideEffects.NONE,
        failureKind = null, durationMs = 42, atEpochMs = 1_767_229_200_000L, engineSessionId = "px-0123456789abcdef",
    )

    @Test fun `three sinks append decodable json lines in order`() {
        val dir = tmp.newFolder()
        val journal = JsonlDispatchAuditJournal(File(dir, "privilege-dispatch.jsonl"), { 1_767_229_200_000L })
        journal.durabilityGate.ensureDurable(record("Started", sent = false))
        journal.fallbackSink.record(FallbackRecord("shizuku-shell", "root-su", FallbackDecisionTable.FailureClass.UNAVAILABLE, "SwitchBackend", 1L), "dp-0123456789abcdef", "identity-probe")
        journal.outcomeSink.record(record())
        val raw = File(dir, "privilege-dispatch.jsonl").readLines()
        assertEquals(3, raw.size)
        assertTrue(raw[0].startsWith("{") && raw[0].endsWith("}"))
        val back = journal.readAll()
        assertEquals(0, back.badLines)
        assertEquals(listOf("started", "fallback", "outcome"), back.lines.map { it.kind })
        assertEquals("root-su", back.lines[0].selectedBackendId)
        assertEquals(false, back.lines[0].executionRequestSent)
        assertEquals("SwitchBackend", back.lines[1].decision)
        assertEquals("UNAVAILABLE", back.lines[1].cause)
        assertEquals("px-0123456789abcdef", back.lines[2].engineSessionId)
        assertEquals("Success", back.lines[2].outcomeKind)
    }

    @Test fun `outcome line keeps honest unknown and partial outcomes`() {
        val journal = JsonlDispatchAuditJournal(File(tmp.newFolder(), "j.jsonl"))
        journal.outcomeSink.record(record("ExecutionStateUnknown"))
        journal.outcomeSink.record(record("PartialExecution"))
        assertEquals(listOf("ExecutionStateUnknown", "PartialExecution"), journal.readAll().lines.map { it.outcomeKind })
    }

    @Test fun `write failure surfaces as AuditWriteException instead of being swallowed`() {
        val dir = tmp.newFolder()
        val blocked = File(dir, "blocked.jsonl")
        blocked.mkdir() // 用同名目录占位：appendText 必然失败（IOException / FileNotFoundException）
        val journal = JsonlDispatchAuditJournal(blocked)
        for (sink in listOf<() -> Unit>(
            { journal.durabilityGate.ensureDurable(record("Started")) },
            { journal.outcomeSink.record(record()) },
            { journal.fallbackSink.record(FallbackRecord("a", "b", FallbackDecisionTable.FailureClass.UNAVAILABLE, "SwitchBackend", 1L), "d", "o") },
        )) {
            try {
                sink()
                fail("写失败必须抛 AuditWriteException")
            } catch (e: AuditWriteException) {
                assertTrue(e.message!!.contains("调度审计日志不可写"))
            }
        }
    }

    @Test fun `journal rotates once beyond size cap`() {
        val dir = tmp.newFolder()
        val journal = JsonlDispatchAuditJournal(File(dir, "j.jsonl"))
        // 直接写一个超限文件再追加一行，触发轮转（不依赖大量写入）
        File(dir, "j.jsonl").writeText("x".repeat((JsonlDispatchAuditJournal.MAX_FILE_BYTES + 16).toInt()) + "\n")
        journal.outcomeSink.record(record())
        assertTrue(File(dir, "j.jsonl.1").exists())
        assertEquals(1, journal.readAll().lines.size)
    }

    @Test fun `readback counts bad lines without throwing`() {
        val f = File(tmp.newFolder(), "j.jsonl")
        f.writeText("{not json}\n\n{\"kind\":\"outcome\",\"atEpochMs\":1,\"dispatchId\":\"d\",\"operationId\":\"o\"}\n")
        val back = JsonlDispatchAuditJournal(f).readAll()
        assertEquals(1, back.lines.size)
        assertEquals(1, back.badLines)
        assertEquals("outcome", back.lines.single().kind)
    }

    @Test fun `unwritable directory is reported on the gate path`() {
        val root = tmp.newFolder()
        val dir = File(root, "ro").apply { mkdir() }
        dir.setWritable(false)
        org.junit.Assume.assumeFalse("环境允许写（如以 root 运行）——用例不可构造，按跳过处理", Files.isWritable(dir.toPath()))
        try {
            JsonlDispatchAuditJournal(File(dir, "j.jsonl")).durabilityGate.ensureDurable(record("Started"))
            fail("不可写目录必须抛 AuditWriteException")
        } catch (e: AuditWriteException) {
            // expected
        } finally {
            dir.setWritable(true)
        }
    }

    @Test fun `second rotation replaces the previous rotated file`() {
        val dir = tmp.newFolder()
        val journal = JsonlDispatchAuditJournal(File(dir, "j.jsonl"))
        File(dir, "j.jsonl.1").writeText("old\n")
        File(dir, "j.jsonl").writeText("x".repeat((JsonlDispatchAuditJournal.MAX_FILE_BYTES + 16).toInt()) + "\n")
        journal.outcomeSink.record(record("Success"))
        val rotated = File(dir, "j.jsonl.1").readLines()
        assertEquals("旧 .1 被新轮转内容替换", 1, rotated.size)
        assertTrue(rotated.single().startsWith("xxxx"))
        assertEquals(listOf("Success"), journal.readAll().lines.map { it.outcomeKind })
    }
}
