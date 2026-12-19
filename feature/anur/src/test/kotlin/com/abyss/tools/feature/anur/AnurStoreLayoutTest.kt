package com.abyss.tools.feature.anur

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 仓库磁盘布局迁移（DC-022 §3）：早期构建多出的一层在打开仓库前上提，
 * 已装的模块、回滚票与存储文件一个不丢；没有旧布局时什么都不做。
 */
class AnurStoreLayoutTest {

    private fun touch(vararg path: String): File =
        File(path[0], path.drop(1).joinToString("/")).apply {
            parentFile?.mkdirs()
            writeText("{}")
        }

    @Test
    fun `早期布局上提一层：索引、安装包、回滚票、存储各就各位`() {
        val root = Files.createTempDirectory("anur-layout").toFile()
        try {
            touch(root.path, "modules", "index.json")
            touch(root.path, "modules", "modules", "aaa.anur")
            touch(root.path, "modules", "reverts.json")
            touch(root.path, "modules", "kv", "2a.json")
            // 旧运行时把存储写在 anur/kv —— 这一处本来就是契约位置
            touch(root.path, "kv", "1f.json")

            assertTrue(AnurStoreLayout.migrate(root))
            assertTrue(File(root, "index.json").isFile)
            assertTrue(File(root, "modules/aaa.anur").isFile)
            assertTrue(File(root, "reverts.json").isFile)
            assertTrue(File(root, "kv/1f.json").isFile)
            assertTrue("旧仓库那层的存储文件一并带上来", File(root, "kv/2a.json").isFile)
            assertFalse(File(root, "modules/index.json").exists())
            assertFalse(File(root, "modules/modules").exists())
            assertFalse("临时目录用完即清", File(root, "modules.migrating").exists())

            assertFalse("已是契约布局，再跑一次不做任何事", AnurStoreLayout.migrate(root))
            assertTrue(File(root, "modules/aaa.anur").isFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `全新安装没有旧布局，不建任何东西`() {
        val root = Files.createTempDirectory("anur-layout-fresh").toFile()
        try {
            assertFalse(AnurStoreLayout.migrate(root))
            assertTrue("不能凭空造出目录", root.listFiles()!!.isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `迁移中途被打断，下一次启动接着做完`() {
        val root = Files.createTempDirectory("anur-layout-resume").toFile()
        try {
            // 安装包目录已挪到一边，索引还没上提
            touch(root.path, "modules", "index.json")
            touch(root.path, "modules.migrating", "bbb.anur")

            assertTrue(AnurStoreLayout.migrate(root))
            assertTrue(File(root, "index.json").isFile)
            assertTrue(File(root, "modules/bbb.anur").isFile)
            assertFalse(File(root, "modules.migrating").exists())
            assertFalse(File(root, "modules/index.json").exists())
            assertEquals(listOf("bbb.anur"), File(root, "modules").list()!!.toList())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `旧仓库目录里不认识的文件不动，也不因此丢下已认识的`() {
        val root = Files.createTempDirectory("anur-layout-unknown").toFile()
        try {
            touch(root.path, "modules", "index.json")
            touch(root.path, "modules", "notes.txt")

            assertTrue(AnurStoreLayout.migrate(root))
            assertTrue(File(root, "index.json").isFile)
            assertTrue("不认识的文件留在原地", File(root, "modules/notes.txt").isFile)
        } finally {
            root.deleteRecursively()
        }
    }
}
