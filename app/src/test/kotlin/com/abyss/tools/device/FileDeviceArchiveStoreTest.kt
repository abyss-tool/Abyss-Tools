package com.abyss.tools.device

import com.abyss.tools.core.device.archive.StoreRead
import com.abyss.tools.core.device.archive.StoreWrite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** P10-C · 设备档案磁盘存储：原子写 / 回读 / 损坏隔离 / 读写失败不抛出 / 替换失败不破坏旧档案（DC-028 §8）。 */
class FileDeviceArchiveStoreTest {

    private fun newStore(): Pair<FileDeviceArchiveStore, File> {
        val dir = Files.createTempDirectory("device-archive-test").toFile()
        return FileDeviceArchiveStore(dir) { 1_700_000_000_000L } to dir
    }

    private val first = "{\"revision\":1}"
    private val second = "{\"revision\":2}"

    @Test fun missingFileReadsAsMissing() {
        val (store, _) = newStore()
        assertEquals(StoreRead.Missing, store.read())
    }

    @Test fun writeThenReadRoundTripsAndLeavesNoTempFile() {
        val (store, dir) = newStore()
        assertEquals(StoreWrite.Written, store.write(first))
        assertEquals(StoreRead.Data(first), store.read())
        assertTrue(File(dir, "archive-v1.json").isFile)
        assertFalse(File(dir, "archive-v1.json.tmp").exists())
        assertEquals(StoreWrite.Written, store.write(second))
        assertEquals(StoreRead.Data(second), store.read())
        // 目标始终是最后一次完整写入；无残留临时文件
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun quarantineRenamesCorruptFileAndKeepsEvidence() {
        val (store, dir) = newStore()
        store.write("broken")
        assertTrue(store.quarantine("摘要不符"))
        assertEquals(StoreRead.Missing, store.read())
        val quarantined = dir.listFiles()!!.single()
        assertTrue(quarantined.name, quarantined.name == "archive-v1.corrupt-1700000000000.json")
        assertEquals("broken", quarantined.readText())
        assertFalse(store.quarantine("再次隔离应失败"))
    }

    @Test fun readFailureIsReportedNotThrown() {
        val dir = Files.createTempDirectory("device-archive-test").toFile()
        // 用目录冒充档案文件 → readText 抛 IOException → Failed
        File(dir, "archive-v1.json").mkdirs()
        val r = FileDeviceArchiveStore(dir).read()
        assertTrue(r.toString(), r is StoreRead.Failed)
    }

    @Test fun writeFailureIsReportedNotThrown() {
        val dir = Files.createTempDirectory("device-archive-test").toFile()
        val store = FileDeviceArchiveStore(dir)
        // 临时文件位置被目录占住 → 写失败 → Failed，不抛出
        File(dir, "archive-v1.json.tmp").mkdirs()
        val w = store.write("x")
        assertTrue(w.toString(), w is StoreWrite.Failed)
    }

    @Test fun failedReplaceKeepsPreviousArchiveIntact() {
        val (store, dir) = newStore()
        store.write(first)
        val target = File(dir, "archive-v1.json")
        // 目标被非空目录占住 → 原子移动无法替换 → Failed；临时文件清理，不留下半写状态
        val old = target.readText()
        target.delete()
        File(target, "blocker").mkdirs()
        val w = store.write(second)
        assertTrue(w.toString(), w is StoreWrite.Failed)
        assertFalse(File(dir, "archive-v1.json.tmp").exists())
        // 障碍移除后：原写入内容（未被覆盖）仍可读
        File(target, "blocker").delete()
        target.delete()
        target.writeText(old)
        assertEquals(StoreRead.Data(first), store.read())
    }
}
