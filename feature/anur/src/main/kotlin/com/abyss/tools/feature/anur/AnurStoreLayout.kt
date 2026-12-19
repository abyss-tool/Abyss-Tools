package com.abyss.tools.feature.anur

import android.content.Context
import java.io.File

/**
 * 模块仓库的磁盘布局（DC-022 §3）：仓库根是 `filesDir/anur`，下面是
 * `index.json` / `modules/<sha256>.anur` / `kv/` / `reverts.json`。
 *
 * 早期构建把仓库目录接在了 `anur/modules` 下，磁盘上多出一层
 * （`anur/modules/index.json`、`anur/modules/modules/`），运行时又把模块存储写到
 * 另一处 `anur/kv`，卸载时清的却是仓库自己那层 —— 数据会残留。这里在仓库打开前
 * 把多出的那一层上提：已装的模块、同意与回滚票原样保留，旧运行时写的存储文件
 * 本来就在 `anur/kv`，不用动。
 *
 * 只搬认得的东西（索引、安装包、回滚票、存储），其余文件不碰；中途被打断（进程被杀）
 * 时下一次启动接着做完。
 */
internal object AnurStoreLayout {

    private const val ROOT_DIR = "anur"
    private const val MODULES_DIR = "modules"
    private const val PENDING_DIR = "modules.migrating"
    private const val KV_DIR = "kv"
    private const val INDEX_FILE = "index.json"
    private const val REVERTS_FILE = "reverts.json"

    /** 仓库根；打开前先做一次布局迁移（任何失败都不阻断启动，最多回到空库）。 */
    fun root(context: Context): File =
        File(context.filesDir, ROOT_DIR).also { runCatching { migrate(it) } }

    /**
     * 把早期布局上提一层。返回是否做了搬迁（没有旧布局、或已经迁移过都返回 false）。
     */
    fun migrate(anurRoot: File): Boolean {
        val legacy = File(anurRoot, MODULES_DIR)
        val pending = File(anurRoot, PENDING_DIR)
        val legacyIndex = File(legacy, INDEX_FILE)
        if (!legacyIndex.isFile && !pending.isDirectory) return false
        // 安装包目录先挪到一边：它的目标位置此刻还被旧仓库目录占着
        File(legacy, MODULES_DIR).takeIf { it.isDirectory }?.renameTo(pending)
        move(legacyIndex, File(anurRoot, INDEX_FILE))
        move(File(legacy, REVERTS_FILE), File(anurRoot, REVERTS_FILE))
        File(legacy, KV_DIR).listFiles()?.forEach { move(it, File(File(anurRoot, KV_DIR), it.name)) }
        // 搬空的存储目录与旧仓库目录一并收走；还留着不认识的文件就原样留着
        File(legacy, KV_DIR).takeIf { it.list()?.isEmpty() == true }?.delete()
        if (legacy.list()?.isEmpty() == true) legacy.delete()
        val modules = File(anurRoot, MODULES_DIR)
        if (pending.isDirectory && !modules.exists()) pending.renameTo(modules)
        return true
    }

    /** 同卷改名；目标已存在时不覆盖（保留已有的那份）。 */
    private fun move(from: File, to: File) {
        if (!from.exists() || to.exists()) return
        to.parentFile?.mkdirs()
        from.renameTo(to)
    }
}
