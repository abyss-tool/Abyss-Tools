package com.abyss.tools.feature.filemgr

import com.abyss.tools.core.shell.EffectScope
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.VerifiedAction
import java.util.Base64

/**
 * 文件管理器 shell 通道写入的生效态动作工厂（N-FM-001 FR-005，纯 Kotlin ——
 * 伪造网关可单测，纪律对齐 NetTuneActions）。每条动作都走 ActionRunner：
 * apply 下发 → verify 读回断言 → 不一致自动 rollback，UI 只消费 EffectState。
 *
 * 写入面（全部先过 WriteGuard 白名单前缀，见 FileMgrCommands）：
 *  - 新建目录 mkdir（回滚 rmdir —— 只删空目录，天然安全）；
 *  - 移动 / 重命名 mv（回滚 mv 还原）；
 *  - 删除 rm -rf（回滚 = 从回收站载荷按块写回原位）；
 *  - shell 同位复制 cp -r（回滚 rm -rf 清掉刚复制的目标）；
 *  - 分块写入（应用 → shell；verify 按字节数读回断言）。
 */
object FileMgrVerifiedActions {

    /** 生效范围声明（UI 状态行直接渲染，诚实边界不藏在代码里）。 */
    val FM_WRITE_SCOPE = EffectScope(
        target = "文件系统（shell uid 白名单前缀内写入）",
        visibleTo = "所操作的具体路径",
        invalidatedBy = setOf("重启后 Shizuku 会话失效", "其他应用并发修改", "存储重新挂载"),
        needsGuard = false,
        honestLabel = "shell uid 权限内写入 · 读回断言 · 失败自动回滚",
    )

    /** 新建目录：verify = ls -d 读回存在；rollback = rmdir（空目录才删得掉）。 */
    fun mkdir(gateway: ShellGateway, path: String): VerifiedAction<Boolean> = VerifiedAction(
        id = "filemgr.shell.mkdir",
        scope = FM_WRITE_SCOPE,
        apply = { requireExec(gateway, FileMgrCommands.mkdir(path)) },
        verify = { execExists(gateway, FileMgrCommands.exists(path)) },
        rollback = { gateway.exec(FileMgrCommands.rmdir(path)) },
    )

    /** 移动 / 重命名：verify = 目标读回存在；rollback = mv 还原。 */
    fun move(gateway: ShellGateway, from: String, to: String): VerifiedAction<Boolean> = VerifiedAction(
        id = "filemgr.shell.move",
        scope = FM_WRITE_SCOPE,
        apply = { requireExec(gateway, FileMgrCommands.move(from, to)) },
        verify = { execExists(gateway, FileMgrCommands.exists(to)) },
        rollback = { gateway.exec(FileMgrCommands.move(to, from)) },
    )

    /** 删除：verify = 读回「不存在」；rollback = 从回收站载荷分块写回原位。 */
    fun remove(
        gateway: ShellGateway,
        path: String,
        payload: java.io.File,
        expectedBytes: Long,
    ): VerifiedAction<Boolean> = VerifiedAction(
        id = "filemgr.shell.remove",
        scope = FM_WRITE_SCOPE,
        apply = { requireExec(gateway, FileMgrCommands.remove(path)) },
        verify = { !execExists(gateway, FileMgrCommands.exists(path)) },
        rollback = { writeBack(gateway, payload, path, expectedBytes) },
    )

    /** shell 同位复制：verify = 目标读回存在；rollback = 清掉刚复制的目标。 */
    fun copyTree(gateway: ShellGateway, from: String, to: String): VerifiedAction<Boolean> = VerifiedAction(
        id = "filemgr.shell.copy",
        scope = FM_WRITE_SCOPE,
        apply = { requireExec(gateway, FileMgrCommands.copyTree(from, to)) },
        verify = { execExists(gateway, FileMgrCommands.exists(to)) },
        rollback = { gateway.exec(FileMgrCommands.remove(to)) },
    )

    /**
     * 应用 → shell 分块写入（回收站恢复 / 跨通道导出共用）：
     * apply 逐块 base64 写入（首块截断、后续追加）；verify = stat 字节数与
     * 源一致；rollback = rm 清掉半成品。
     */
    fun writeFile(
        gateway: ShellGateway,
        source: java.io.File,
        targetPath: String,
    ): VerifiedAction<Boolean> = VerifiedAction(
        id = "filemgr.shell.write",
        scope = FM_WRITE_SCOPE,
        apply = {
            writeBack(gateway, source, targetPath, source.length())
        },
        verify = { readSize(gateway, targetPath) == source.length() },
        rollback = { gateway.exec(FileMgrCommands.remove(targetPath)) },
    )

    // ── 内部执行器 ──────────────────────────────────────────────────

    /** 执行并要求成功（失败抛给 ActionRunner 记 Blocked，绝不吞）。 */
    private suspend fun requireExec(gateway: ShellGateway, command: String) {
        val result = gateway.exec(command).getOrNull()
            ?: throw IllegalStateException("shell 通道不可用，命令未下发")
        if (!result.isSuccess) {
            throw IllegalStateException(
                result.stderr.takeIf { it.isNotBlank() }?.trim() ?: "系统拒绝了命令（exit ${result.exitCode}）",
            )
        }
    }

    /** 读回断言：ls -d 是否读回存在（网关异常按 null 处理，绝不猜）。 */
    private suspend fun execExists(gateway: ShellGateway, command: String): Boolean =
        gateway.exec(command).getOrNull()?.isSuccess == true

    /** 字节数读回（读不到 = null，verify 会如实判失败）。 */
    private suspend fun readSize(gateway: ShellGateway, path: String): Long? {
        val result = gateway.exec(FileMgrCommands.fileSize(path)).getOrNull() ?: return null
        if (!result.isSuccess) return null
        return result.stdout.trim().toLongOrNull()
    }

    /** 分块写回：dd/base64 反向（首块截断建新，后续追加；MIME 解码容忍换行）。 */
    private suspend fun writeBack(
        gateway: ShellGateway,
        source: java.io.File,
        targetPath: String,
        expectedBytes: Long,
    ) {
        require(source.isFile) { "回收站载荷缺失，无法回滚：${source.absolutePath}" }
        val total = source.length()
        if (expectedBytes >= 0 && total != expectedBytes) {
            throw IllegalStateException("载荷字节数与删除时不一致，已中止写回")
        }
        val chunk = FileMgrCommands.SHELL_WRITE_CHUNK_BYTES
        val fullChunks = (total / chunk).toInt()
        val tail = (total % chunk).toInt()
        val rounds = fullChunks + if (tail > 0) 1 else 0
        java.io.RandomAccessFile(source, "r").use { input ->
            val buffer = ByteArray(chunk)
            for (index in 0 until rounds) {
                val read = input.read(buffer, 0, chunk)
                if (read <= 0) break
                val piece = if (read == chunk) buffer else buffer.copyOf(read)
                val b64 = Base64.getEncoder().encodeToString(piece)
                val command = if (index == 0) {
                    FileMgrCommands.writeChunkFirst(targetPath, b64)
                } else {
                    FileMgrCommands.writeChunkAppend(targetPath, b64)
                }
                requireExec(gateway, command)
            }
        }
        val written = readSize(gateway, targetPath)
        if (written != total) {
            throw IllegalStateException("写回字节数不符（期望 $total，读回 $written），已中止")
        }
    }
}
