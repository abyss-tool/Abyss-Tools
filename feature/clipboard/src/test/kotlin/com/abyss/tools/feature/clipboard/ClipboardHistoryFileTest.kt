package com.abyss.tools.feature.clipboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** ClipboardHistoryFile 落盘契约（N-CLP-001）：原子写 / fail-closed 读档。 */
class ClipboardHistoryFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun newFile(name: String = "clipboard/history.json"): ClipboardHistoryFile =
        ClipboardHistoryFile(File(folder.root, name))

    private fun items(vararg texts: String): List<ClipboardItem> {
        var items = emptyList<ClipboardItem>()
        texts.forEachIndexed { index, text ->
            items = ClipboardHistoryStore.record(items, text, truncated = false, nowEpochMs = 1_000L + index).items
        }
        return items
    }

    @Test
    fun `文件不存在时读档得到空历史`() {
        val file = newFile()
        assertTrue(file.load().getOrThrow().isEmpty())
        // 读档不得顺手创建文件
        assertFalse(File(folder.root, "clipboard/history.json").exists())
    }

    @Test
    fun `保存后可原样读回且按展示序落盘`() {
        val file = newFile()
        val items = items("a", "b", "c")
        file.save(items).getOrThrow()
        assertEquals(ClipboardHistoryStore.sorted(items), file.load().getOrThrow())
    }

    @Test
    fun `保存采用临时文件加原子改名且不留临时文件`() {
        val file = newFile()
        file.save(items("a")).getOrThrow()
        file.save(items("a", "b")).getOrThrow()
        val dir = File(folder.root, "clipboard")
        assertEquals(listOf("history.json"), dir.list()!!.toList())
    }

    @Test
    fun `坏 JSON 读档失败且原文件原样保留`() {
        val file = newFile()
        val bad = "{broken"
        file.file().apply { parentFile!!.mkdirs() }.writeText(bad)
        assertTrue(file.load().isFailure)
        // 失败后保存不得发生（调用方 fail-closed）；此处直接验证坏档未被改写
        assertEquals(bad, file.file().readText())
    }

    @Test
    fun `非法 UTF-8 字节读档失败并给人话`() {
        val file = newFile()
        file.file().apply { parentFile!!.mkdirs() }.writeBytes(byteArrayOf(0x7B, 0xFF.toByte(), 0xFE.toByte(), 0x7D))
        val failure = file.load().exceptionOrNull()
        assertTrue(failure is ClipboardHistoryException)
        assertTrue(failure!!.message!!.contains("UTF-8"))
    }

    @Test
    fun `空文件读档失败`() {
        val file = newFile()
        file.file().apply { parentFile!!.mkdirs() }.writeText("")
        assertTrue(file.load().isFailure)
    }

    @Test
    fun `不合法的列表拒绝落盘`() {
        val file = newFile()
        val outcome = file.save(
            listOf(ClipboardItem(1L, "x".repeat(ClipboardText.MAX_CHARS + 1), 1L, null, true)),
        )
        assertTrue(outcome.isFailure)
        assertFalse(file.file().exists())
    }

    @Test
    fun `清空删除历史文件与遗留临时文件`() {
        val file = newFile()
        file.save(items("a")).getOrThrow()
        File(folder.root, "clipboard/history.json.tmp").writeText("leftover")
        file.delete().getOrThrow()
        assertNull(File(folder.root, "clipboard").list()?.firstOrNull { it.startsWith("history.json") })
        assertTrue(file.load().getOrThrow().isEmpty())
    }

    @Test
    fun `目录无法创建时保存失败并给出人话`() {
        // 用一个同名普通文件挡住目录：mkdirs 失败 → 保存失败，不抛未捕获异常。
        folder.newFile("blocked")
        val file = ClipboardHistoryFile(File(folder.root, "blocked/history.json"))
        val outcome = file.save(items("a"))
        assertTrue(outcome.isFailure)
        assertTrue(outcome.exceptionOrNull()!!.message!!.contains("无法创建历史目录"))
    }

    private fun ClipboardHistoryFile.file(): File = File(folder.root, "clipboard/history.json")
}
