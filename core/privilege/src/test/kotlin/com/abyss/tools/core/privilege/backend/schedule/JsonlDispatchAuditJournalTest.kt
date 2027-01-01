package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * P11-E · 调度审计日志（JSONL）测试：同步落盘、写失败抛出（审计不可丢）、读回可解码、体积有界。
 * P11-F 后续（F-POST-01）：轮转失败可见化——失败上报不伪装、失败路径零删除、障碍解除后安全重试。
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

    // ── P11-F 后续 · F-POST-01（OPEN-6 落地）：轮转失败可见、不删数据、安全重试 ──

    @Test fun `rotation failure on a read-only directory keeps appending and reports unhealthy`() {
        val dir = tmp.newFolder()
        val f = File(dir, "j.jsonl")
        // 当前文件已超限；目录随后变为只读——追加（写既有文件）仍成功，rename 需要目录写权限 → 失败
        f.writeText("x".repeat((JsonlDispatchAuditJournal.MAX_FILE_BYTES + 16).toInt()) + "\n")
        dir.setWritable(false)
        org.junit.Assume.assumeFalse("环境允许写（如以 root 运行）——用例不可构造，按跳过处理", Files.isWritable(dir.toPath()))
        try {
            val states = mutableListOf<JsonlDispatchAuditJournal.AuditRotationState>()
            val journal = JsonlDispatchAuditJournal(f, { 1_767_229_200_000L }) { states += it }
            journal.outcomeSink.record(record("Success"))
            // 审计行不丢：轮转失败不阻断追加，新行可读回
            assertEquals(listOf("Success"), journal.readAll().lines.map { it.outcomeKind })
            // 失败不伪装成成功：状态与回调都如实上报 + 排查线索
            val s = journal.rotationState()
            assertTrue("轮转失败必须上报状态", s != null && !s.succeeded)
            assertTrue("排查线索须含目录不可写：${s!!.diagnosis}", s.diagnosis!!.contains("不可写"))
            assertTrue("回调只收到失败态", states.isNotEmpty() && states.all { !it.succeeded })
            // 未产生归档文件；当前文件未被删（失败路径零删除）
            assertFalse(File(dir, "j.jsonl.1").exists())
            assertTrue(f.isFile)
        } finally {
            dir.setWritable(true)
        }
    }

    @Test fun `rotation recovers on the next append once the directory is writable again`() {
        val dir = tmp.newFolder()
        val f = File(dir, "j.jsonl")
        f.writeText("x".repeat((JsonlDispatchAuditJournal.MAX_FILE_BYTES + 16).toInt()) + "\n")
        dir.setWritable(false)
        org.junit.Assume.assumeFalse("环境允许写（如以 root 运行）——用例不可构造，按跳过处理", Files.isWritable(dir.toPath()))
        val journal = JsonlDispatchAuditJournal(f)
        try {
            // 第一阶段：目录只读 → 轮转失败（行照常追加，不伪装成功）
            journal.outcomeSink.record(record("Success"))
            assertFalse(journal.rotationState()!!.succeeded)
        } finally {
            dir.setWritable(true)
        }
        // 第二阶段：障碍解除 → 下一次追加自动完成轮转（安全重试，无中间态），状态回健康
        journal.outcomeSink.record(record("PartialExecution"))
        assertTrue(journal.rotationState()!!.succeeded)
        assertTrue(File(dir, "j.jsonl.1").isFile)
        assertEquals("轮转后当前文件只含最新行", listOf("PartialExecution"), journal.readAll().lines.map { it.outcomeKind })
    }

    @Test fun `occupied archive slot neither deletes data nor masks rotation failure`() {
        val dir = tmp.newFolder()
        // 归档位被同名目录占用（rename 对目录目标失败——EISDIR）：不删目录内容、如实上报、行照常追加
        val rotated = File(dir, "j.jsonl.1").apply { mkdir() }
        File(rotated, "sentinel").writeText("keep")
        val f = File(dir, "j.jsonl")
        f.writeText("x".repeat((JsonlDispatchAuditJournal.MAX_FILE_BYTES + 16).toInt()) + "\n")
        val journal = JsonlDispatchAuditJournal(f)
        journal.outcomeSink.record(record("Success"))
        assertEquals("轮转失败期间审计行照常追加", listOf("Success"), journal.readAll().lines.map { it.outcomeKind })
        assertFalse(journal.rotationState()!!.succeeded)
        assertTrue("占位目录的内容不被删除（失败路径零删除）", File(rotated, "sentinel").exists())
        // 障碍清除后自动恢复
        File(rotated, "sentinel").delete()
        rotated.delete()
        journal.outcomeSink.record(record("PartialExecution"))
        assertTrue(journal.rotationState()!!.succeeded)
        assertEquals("轮转后当前文件只含最新行", listOf("PartialExecution"), journal.readAll().lines.map { it.outcomeKind })
    }

    @Test fun `a throwing diagnostics callback never breaks the append path`() {
        // 诊断镜像失败不得反噬审计写入（回调异常被隔离在轮转状态上报内）
        val dir = tmp.newFolder()
        val f = File(dir, "j.jsonl")
        f.writeText("x".repeat((JsonlDispatchAuditJournal.MAX_FILE_BYTES + 16).toInt()) + "\n")
        val journal = JsonlDispatchAuditJournal(f) { throw IllegalStateException("diagnostics mirror down") }
        journal.outcomeSink.record(record("Success"))
        assertEquals(listOf("Success"), journal.readAll().lines.map { it.outcomeKind })
        assertTrue(journal.rotationState()!!.succeeded)
    }

    // ── P11-F · 异常退出 / 中断下的数据一致性 + 诚实结果字段 ────────────────────

    @Test fun `torn tail left by a crash is sealed so the next record stays decodable`() {
        val dir = tmp.newFolder()
        val f = File(dir, "j.jsonl")
        // 模拟进程在写入中途被杀：文件尾是一条没有换行结尾的残行
        f.appendText("{\"kind\":\"outcome\",\"atEpochMs\":1,\"dispatchId\":\"d\",\"oper")
        val journal = JsonlDispatchAuditJournal(f)
        val before = journal.readAll()
        assertEquals(0, before.lines.size)
        assertEquals("残行按坏行如实计数", 1, before.badLines)
        assertTrue("读回上报残行（异常退出痕迹）", before.tornTail)
        // 修复前：新行会与残行拼接成一条坏行——刚落盘的 STARTED 记录读回即丢失
        journal.durabilityGate.ensureDurable(record("Started", sent = false))
        val after = journal.readAll()
        assertEquals("新记录独立成行、可解码", listOf("Started"), after.lines.map { it.outcomeKind })
        assertEquals("残行不被修补——仍是 1 条坏行", 1, after.badLines)
        assertFalse("封口后不再有残行", after.tornTail)
        val raw = f.readLines()
        assertEquals(2, raw.size)
        assertTrue(raw[0].startsWith("{\"kind\":\"outcome\"") && !raw[0].endsWith("}"))
        assertTrue(raw[1].endsWith("}"))
    }

    @Test fun `torn tail is sealed before rotation so the archived file ends with a newline`() {
        val dir = tmp.newFolder()
        val f = File(dir, "j.jsonl")
        // 超限文件 + 文件尾残行（进程在超限后的写入中途被杀）：一条合法行 + 一条无换行结尾的超长残行
        f.writeText(validLine("d0") + "\n")
        FileOutputStream(f, true).use { out ->
            out.write("{".toByteArray())
            out.write(ByteArray(JsonlDispatchAuditJournal.MAX_FILE_BYTES.toInt() + 16) { 'x'.code.toByte() })
        }
        assertTrue(f.length() > JsonlDispatchAuditJournal.MAX_FILE_BYTES)
        val journal = JsonlDispatchAuditJournal(f)
        assertTrue(journal.readAll().tornTail)
        journal.durabilityGate.ensureDurable(record("Started", sent = false))
        // 封口先于轮转：归档文件以换行收尾（先轮转后封口会把残行原样带进 .1，永远等不到封口）
        val archived = File(dir, "j.jsonl.1")
        assertTrue(archived.isFile)
        val raw = archived.readBytes()
        assertEquals('\n'.code, raw.last().toInt())
        assertFalse(JsonlDispatchAuditJournal(archived).readAll().tornTail)
        assertEquals("归档：合法行保留、超长残行按坏行计数", 1 to 1, JsonlDispatchAuditJournal(archived).readAll().let { it.lines.size to it.badLines })
        // 当前文件是全新的：只含刚追加的记录，可独立解码
        val back = journal.readAll()
        assertEquals(listOf("Started"), back.lines.map { it.outcomeKind })
        assertEquals(0, back.badLines)
        assertFalse(back.tornTail)
    }

    @Test fun `intact file ending with a newline is never re-sealed`() {
        val dir = tmp.newFolder()
        val f = File(dir, "j.jsonl")
        val journal = JsonlDispatchAuditJournal(f)
        journal.outcomeSink.record(record())
        journal.outcomeSink.record(record())
        // 恰好两行、无多余空行：未出现残行时不写任何封口字节
        assertEquals(2, f.readLines().size)
        assertEquals(2, journal.readAll().lines.size)
        assertFalse(journal.readAll().tornTail)
    }

    @Test fun `blank trailing line is not treated as a torn tail`() {
        val f = File(tmp.newFolder(), "j.jsonl")
        // 一条合法行 + 一个空行（以换行结尾）：不是残行
        f.writeText(validLine("d0") + "\n\n")
        val journal = JsonlDispatchAuditJournal(f)
        assertEquals(1, journal.readAll().lines.size)
        assertFalse(journal.readAll().tornTail)
        journal.outcomeSink.record(record())
        // 封口未触发：文件 = 合法行 + 空行 + 新行，恰好三行（没有多出封口换行）
        assertEquals(3, f.readLines().size)
        assertEquals(2, journal.readAll().lines.size)
    }

    @Test fun `append after a rotation crash recreates the current file and keeps the rotated one`() {
        val dir = tmp.newFolder()
        val journal = JsonlDispatchAuditJournal(File(dir, "j.jsonl"))
        journal.outcomeSink.record(record("Success"))
        // 模拟「轮转已把旧文件改名为 .1、进程在新文件首行落盘前被杀」：当前文件缺失，.1 完好
        assertTrue(File(dir, "j.jsonl").renameTo(File(dir, "j.jsonl.1")))
        assertFalse(File(dir, "j.jsonl").exists())
        journal.durabilityGate.ensureDurable(record("Started", sent = false))
        val back = journal.readAll()
        assertEquals(listOf("Started"), back.lines.map { it.outcomeKind })
        assertEquals(0, back.badLines)
        assertFalse(back.tornTail)
        assertEquals("轮转文件里的旧记录不丢", listOf("Success"), JsonlDispatchAuditJournal(File(dir, "j.jsonl.1")).readAll().lines.map { it.outcomeKind })
    }

    @Test fun `every result kind has a distinct audit kind name and round-trips through the journal`() {
        val trace = DispatchTrace(
            dispatchId = "dp-0123456789abcdef", operationId = "identity-probe", requestedMode = DispatchMode.Auto,
            selectedBackendId = "root-su", selectionReason = "r", rejectedCandidates = emptyList(), phase = DispatchPhase.EXECUTING,
            executionRequestSent = true, sideEffects = SideEffects.UNKNOWN, retryAllowed = false,
            failureKind = FallbackDecisionTable.FailureClass.UNKNOWN_STATE, fallbacks = emptyList(), auditRef = "dp-0123456789abcdef",
            humanDetail = "h", startedAtEpochMs = 1, endedAtEpochMs = 2,
        )
        // 纯 Java 反射枚举 sealed 层级（本模块测试类路径不含 kotlin-reflect）：JVM 17 的 PermittedSubclasses
        val kinds = DispatchResult::class.java.permittedSubclasses?.toList().orEmpty()
        assertEquals("17 种统一结果类别（新增类别时同步本断言与 UI 文案覆盖测试）", 17, kinds.size)
        val journal = JsonlDispatchAuditJournal(File(tmp.newFolder(), "j.jsonl"))
        val names = mutableListOf<String>()
        for (k in kinds) {
            val ctor = k.constructors.maxByOrNull { it.parameterCount }!!
            val args = ctor.parameterTypes.map { t ->
                when (t) {
                    DispatchTrace::class.java -> trace
                    String::class.java -> "px-0123456789abcdef"
                    PrivilegeElevation::class.java -> PrivilegeElevation.ROOT_UID
                    else -> error("未预期的结果构造参数：$t")
                }
            }
            val result = ctor.newInstance(*args.toTypedArray()) as DispatchResult
            val name = result.kindName
            assertTrue("类别名非空：${k.simpleName}", name.isNotBlank())
            assertEquals("类别名 = 类名（审计按类名对账 UI 文案）", k.simpleName, name)
            names += name
            val line = DispatchAuditLine.fromOutcome(record(name))
            assertEquals("审计行原样保留结果类别名", name, line.outcomeKind)
            journal.outcomeSink.record(record(name))
        }
        assertEquals("类别名两两不同（审计按类别名统计不串号）", names.size, names.distinct().size)
        assertEquals(names, journal.readAll().lines.map { it.outcomeKind })
        assertEquals(
            "诚实三类别必须在枚举内（未知 / 部分 / 审计不可写）",
            listOf<String>(),
            listOf("PartialExecution", "ExecutionStateUnknown", "AuditUnavailable") - kinds.map { it.simpleName },
        )
    }

    @Test fun `unknown and partial outcome lines keep side effects, failure kind and request flag`() {
        val journal = JsonlDispatchAuditJournal(File(tmp.newFolder(), "j.jsonl"))
        journal.outcomeSink.record(
            record("ExecutionStateUnknown", sent = true).copy(sideEffects = SideEffects.UNKNOWN, failureKind = FallbackDecisionTable.FailureClass.UNKNOWN_STATE),
        )
        journal.outcomeSink.record(record("PartialExecution", sent = true).copy(sideEffects = SideEffects.POSSIBLE, failureKind = FallbackDecisionTable.FailureClass.PARTIAL))
        val lines = journal.readAll().lines
        val unknown = lines[0]
        assertEquals("ExecutionStateUnknown", unknown.outcomeKind)
        assertEquals("UNKNOWN", unknown.sideEffects)
        assertEquals("UNKNOWN_STATE", unknown.failureKind)
        assertEquals(true, unknown.executionRequestSent)
        val partial = lines[1]
        assertEquals("PartialExecution", partial.outcomeKind)
        assertEquals("POSSIBLE", partial.sideEffects)
        assertEquals("PARTIAL", partial.failureKind)
        assertEquals(true, partial.executionRequestSent)
    }

    /** 最小合法行（用于构造以换行结尾的完好文件）。 */
    private fun validLine(dispatchId: String): String =
        "{\"kind\":\"outcome\",\"atEpochMs\":1,\"dispatchId\":\"$dispatchId\",\"operationId\":\"o\"}"
}
