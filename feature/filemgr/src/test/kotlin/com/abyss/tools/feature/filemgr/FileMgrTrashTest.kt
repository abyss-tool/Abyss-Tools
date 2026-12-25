package com.abyss.tools.feature.filemgr

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回收站内核契约测试（N-RECV-001，纯 JVM；fail-closed JSON 契约对齐剪贴板先例）。
 */
class FileMgrTrashTest {

    private fun tempRoot(): File = Files.createTempDirectory("fm-trash-test").toFile()

    private fun metaAt(nowMs: Long, ageMs: Long) = FileMgrTrash.TrashMeta(
        id = "test-id",
        originKind = ChannelKind.SHELL.name,
        originParent = "/data/local/tmp",
        displayName = "a.bin",
        sizeBytes = 128L,
        deletedAtMs = nowMs - ageMs,
    )

    @Test
    fun `meta 读写往返`() {
        val root = tempRoot()
        val entry = FileMgrTrash.newEntryDir(root, 1735000000000)
        val meta = metaAt(1735000000000, 0)
        FileMgrTrash.writeMeta(entry, meta)
        val readBack = FileMgrTrash.readMeta(entry)
        assertEquals(meta, readBack)
    }

    @Test
    fun `损坏条目照列不吞`() {
        val root = tempRoot()
        val entry = FileMgrTrash.newEntryDir(root, 1735000000000)
        File(entry, FileMgrTrash.PAYLOAD_NAME).writeBytes(byteArrayOf(1, 2, 3))
        File(entry, FileMgrTrash.META_NAME).writeText("{ not-json")
        val entries = FileMgrTrash.scan(root)
        assertEquals(1, entries.size)
        assertTrue(entries.first().isBroken)
        assertNull(entries.first().meta)
        assertNotNull(entries.first().payload)
    }

    @Test
    fun `七日清扫只动超期且有有效 meta 的条目`() {
        val root = tempRoot()
        val now = 1735000000000
        // 超期（8 天）→ 清
        val old = FileMgrTrash.newEntryDir(root, now)
        FileMgrTrash.writeMeta(old, metaAt(now, 8L * 24 * 60 * 60 * 1000))
        File(old, FileMgrTrash.PAYLOAD_NAME).writeBytes(byteArrayOf(1))
        // 未超期（6 天）→ 留
        val fresh = FileMgrTrash.newEntryDir(root, now)
        FileMgrTrash.writeMeta(fresh, metaAt(now, 6L * 24 * 60 * 60 * 1000))
        File(fresh, FileMgrTrash.PAYLOAD_NAME).writeBytes(byteArrayOf(1))
        // 无 meta（损坏）→ 不清（读不出删除时间的不猜）
        val broken = FileMgrTrash.newEntryDir(root, now)
        File(broken, FileMgrTrash.PAYLOAD_NAME).writeBytes(byteArrayOf(1))

        val purged = FileMgrTrash.sweep(root, now)
        assertEquals(listOf(old), purged)
        assertTrue(fresh.isDirectory)
        assertTrue(broken.isDirectory)
    }

    @Test
    fun `恢复计划矩阵·占用与不可写都保留条目`() {
        val meta = metaAt(0, 0)
        assertEquals(
            FileMgrTrash.RestorePlan.Ready,
            FileMgrTrash.planRestore(meta, targetExists = false, targetWritable = true),
        )
        assertEquals(
            FileMgrTrash.RestorePlan.Occupied,
            FileMgrTrash.planRestore(meta, targetExists = true, targetWritable = true),
        )
        val denied = FileMgrTrash.planRestore(meta, targetExists = false, targetWritable = false)
        assertTrue(denied is FileMgrTrash.RestorePlan.NotWritable)
        assertTrue((denied as FileMgrTrash.RestorePlan.NotWritable).reason.contains("不可写"))
        assertEquals(FileMgrTrash.RestorePlan.Broken, FileMgrTrash.planRestore(null, false, true))
    }

    @Test
    fun `目录载荷递归大小`() {
        val root = tempRoot()
        val dir = File(root, "tree").apply { mkdirs() }
        File(dir, "a.bin").writeBytes(ByteArray(100))
        File(dir, "sub").apply { mkdirs() }
        File(dir, "sub/b.bin").writeBytes(ByteArray(28))
        assertEquals(128L, FileMgrTrash.dirSize(dir))
    }
}
