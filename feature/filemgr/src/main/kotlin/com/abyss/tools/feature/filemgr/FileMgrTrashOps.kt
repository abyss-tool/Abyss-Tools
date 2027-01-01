package com.abyss.tools.feature.filemgr

import android.net.Uri
import com.abyss.tools.core.common.UiState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 快速环境页与回收站页的编排（N-QENV-001 / N-RECV-001；自 FileMgrState.kt 迁出，
 * 以控制器扩展函数形式存在，语义零改动）。
 *
 * 删除纪律（N-RECV-001）：先拷载荷入回收站 → 写 meta → 再删原件；任一步失败
 * 整条回收站条目作废并保留原件 —— 绝不出现「两边都没有」。
 */

// ── 快速环境（N-QENV-001）──────────────────────────────────────

internal fun FileMgrController.refreshQuickEnv() {
    launch {
        state.quickEnv = withContext(Dispatchers.IO) {
            runCatching { FileMgrIo.scanQuickEnv(FileMgrIo.quickEnvRoot(context)) }.toUiState()
        }
    }
}

internal fun FileMgrController.cleanQuickEnv() {
    if (state.quickEnvBusy) return
    launch {
        state.quickEnvBusy = true
        try {
            val failure = withContext(Dispatchers.IO) {
                FileMgrIo.cleanQuickEnv(FileMgrIo.quickEnvRoot(context))
            }
            if (failure != null) {
                state.pushNotice(false, "清理未完成：${failure.message}")
            } else {
                state.pushNotice(true, "快速环境已清空")
            }
        } finally {
            state.quickEnvBusy = false
        }
        refreshQuickEnv()
    }
}

// ── 回收站（N-RECV-001）────────────────────────────────────────

internal fun FileMgrController.refreshTrash() {
    launch {
        // 打开回收站先跑 7 天清扫（无后台常驻，与 dump 语义同款）。
        withContext(Dispatchers.IO) { FileMgrTrash.sweep(trashRoot, System.currentTimeMillis()) }
        state.trash = withContext(Dispatchers.IO) {
            runCatching { FileMgrTrash.scan(trashRoot).map { TrashRow(it.dir, it.meta, it.payload) } }.toUiState()
        }
    }
}

internal fun FileMgrController.restoreTrash(row: TrashRow) {
    if (state.trashBusy) return
    launch {
        state.trashBusy = true
        try {
            val meta = row.meta ?: throw IOException("条目元数据损坏，无法自动恢复")
            val payload = row.payload ?: throw IOException("条目载荷缺失，无法自动恢复")
            when (meta.originKind) {
                ChannelKind.LOCAL.name -> withContext(Dispatchers.IO) {
                    val parent = File(meta.originParent)
                    if (!parent.isDirectory && !parent.mkdirs()) throw IOException("原父目录无法重建，条目保留")
                    val target = File(parent, meta.displayName)
                    if (target.exists()) throw IOException("目标已被占用，条目保留在回收站")
                    if (payload.isDirectory) copyDir(payload, target) else payload.copyTo(target)
                }
                ChannelKind.SAF.name -> withContext(Dispatchers.IO) {
                    val occupied = FileMgrIo.findSafChild(context, meta.originParent, meta.displayName).getOrNull() != null
                    val plan = FileMgrTrash.planRestore(meta, occupied, targetWritable = true)
                    check(plan is FileMgrTrash.RestorePlan.Ready) { restoreDenyReason(plan) }
                    if (payload.isDirectory) {
                        restoreSafTree(payload, Uri.parse(meta.originParent), meta.displayName)
                    } else {
                        val created = android.provider.DocumentsContract.createDocument(
                            context.contentResolver,
                            Uri.parse(meta.originParent),
                            FileMgrIo.guessMime(meta.displayName),
                            meta.displayName,
                        )?.toString() ?: throw IOException("目标位置创建失败，条目保留")
                        val output = context.contentResolver.openOutputStream(Uri.parse(created))
                            ?: throw IOException("目标位置不可写，条目保留")
                        output.use { sink -> java.io.FileInputStream(payload).use { it.copyTo(sink) } }
                    }
                }
                ChannelKind.SHELL.name -> {
                    if (!state.shellAvailable) throw IOException("shell 未授权，无法恢复该条目（已保留）")
                    val parent = meta.originParent.trimEnd('/')
                    val targetPath = FileMgrIo.joinShellPath(parent, meta.displayName)
                    val writable = WriteGuard.decide(parent) is WriteGuard.Decision.Allowed
                    val occupied = FileMgrIo.shellExists(gateway, targetPath)
                    val plan = FileMgrTrash.planRestore(meta, occupied, writable)
                    check(plan is FileMgrTrash.RestorePlan.Ready) { restoreDenyReason(plan) }
                    requireApplied(runner.run(FileMgrVerifiedActions.writeFile(gateway, payload, targetPath)), "恢复")
                }
                else -> throw IOException("未知来源通道：${meta.originKind}（条目保留）")
            }
            if (!row.entryDir.deleteRecursively() && row.entryDir.exists()) {
                throw IOException("恢复成功但回收站条目清除失败，请手动彻底删除")
            }
            state.pushNotice(true, "已恢复：${meta.displayName}")
        } finally {
            state.trashBusy = false
        }
        refreshTrash()
    }
}

private fun FileMgrController.copyDir(source: File, target: File) {
    if (source.isFile) {
        source.copyTo(target)
        return
    }
    if (!target.mkdirs()) throw IOException("无法重建目录：${target.name}")
    source.listFiles()?.forEach { child -> copyDir(child, File(target, child.name)) }
}

/** SAF 目录载荷整树恢复：逐层 createDocument 重建目录并流式写回文件。 */
private suspend fun FileMgrController.restoreSafTree(payloadDir: File, parentUri: Uri, name: String) {
    val dirUri = withContext(Dispatchers.IO) {
        android.provider.DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            android.provider.DocumentsContract.Document.MIME_TYPE_DIR,
            name,
        ) ?: throw IOException("目标位置创建目录失败，条目保留")
    }
    payloadDir.listFiles()?.forEach { child ->
        if (child.isDirectory) {
            restoreSafTree(child, dirUri, child.name)
        } else {
            withContext(Dispatchers.IO) {
                val created = android.provider.DocumentsContract.createDocument(
                    context.contentResolver,
                    dirUri,
                    FileMgrIo.guessMime(child.name),
                    child.name,
                )?.toString() ?: throw IOException("目标位置创建文件失败，条目保留")
                val output = context.contentResolver.openOutputStream(Uri.parse(created))
                    ?: throw IOException("目标位置不可写，条目保留")
                output.use { sink -> java.io.FileInputStream(child).use { it.copyTo(sink) } }
            }
        }
    }
}

private fun FileMgrController.restoreDenyReason(plan: FileMgrTrash.RestorePlan): String = when (plan) {
    FileMgrTrash.RestorePlan.Occupied -> "目标已被同名条目占用"
    is FileMgrTrash.RestorePlan.NotWritable -> plan.reason
    FileMgrTrash.RestorePlan.Broken -> "条目损坏"
    FileMgrTrash.RestorePlan.Ready -> ""
}

internal fun FileMgrController.purgeTrash(row: TrashRow) {
    if (state.trashBusy) return
    launch {
        state.trashBusy = true
        try {
            withContext(Dispatchers.IO) {
                if (!row.entryDir.deleteRecursively() && row.entryDir.exists()) throw IOException("无法清除该条目")
            }
            state.pushNotice(true, "已彻底删除：${row.displayName}")
        } finally {
            state.trashBusy = false
        }
        refreshTrash()
    }
}

internal fun FileMgrController.emptyTrash() {
    if (state.trashBusy) return
    launch {
        state.trashBusy = true
        try {
            val entries = withContext(Dispatchers.IO) { FileMgrTrash.scan(trashRoot) }
            var failed = 0
            withContext(Dispatchers.IO) {
                entries.forEach { entry ->
                    if (!entry.dir.deleteRecursively() && entry.dir.exists()) failed++
                }
            }
            if (failed > 0) {
                state.pushNotice(false, "有 $failed 个条目未能清除")
            } else {
                state.pushNotice(true, "回收站已清空")
            }
        } finally {
            state.trashBusy = false
        }
        refreshTrash()
    }
}
