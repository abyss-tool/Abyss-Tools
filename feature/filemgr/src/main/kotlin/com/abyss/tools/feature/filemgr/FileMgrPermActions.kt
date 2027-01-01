package com.abyss.tools.feature.filemgr

import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.VerifiedAction

/**
 * 修改权限的生效态动作工厂（C2-5；按简报纪律写在 FileMgrVerifiedActions.kt 之外，
 * 纯 Kotlin —— 伪造网关可单测）。
 *
 *  - apply：先 stat 读回旧权限作为回滚载荷，再下发契约 [FileMgrCommands.chmod]
 *    （命令自身先过 WriteGuard + 八进制校验）；
 *  - verify：stat 读回八进制必须等于目标值（`stat %a` 三位形态，调用方已归一化）；
 *  - rollback：把旧权限写回；旧权限读不到时无法回滚，如实不装（不伪造成功）。
 */
internal object FileMgrPermActions {

    fun chmod(gateway: ShellGateway, path: String, modeOctal: String): VerifiedAction<String> {
        var previousMode: String? = null
        return VerifiedAction(
            id = "filemgr.shell.chmod",
            scope = FileMgrVerifiedActions.FM_WRITE_SCOPE,
            apply = {
                previousMode = readMode(gateway, path)
                val result = gateway.exec(FileMgrCommands.chmod(path, modeOctal)).getOrNull()
                    ?: throw IllegalStateException("shell 通道不可用，命令未下发")
                if (!result.isSuccess) {
                    throw IllegalStateException(
                        result.stderr.takeIf { it.isNotBlank() }?.trim() ?: "系统拒绝了 chmod（exit ${result.exitCode}）",
                    )
                }
            },
            verify = { readMode(gateway, path)?.takeIf { it == modeOctal } },
            rollback = {
                val old = previousMode
                if (old != null && old != modeOctal) {
                    gateway.exec(FileMgrCommands.chmod(path, old))
                }
            },
        )
    }

    /** 单路径 stat 读回八进制权限（读不到 → null，verify 会如实判失败）。 */
    private suspend fun readMode(gateway: ShellGateway, path: String): String? {
        val result = gateway.exec(FileMgrCommands.statBatch(listOf(path))).getOrNull() ?: return null
        if (!result.isSuccess) return null
        return FileMgrCommands.parseStatBatch(result.stdout, 1).getOrNull()?.firstOrNull()?.modeOctal
    }
}
