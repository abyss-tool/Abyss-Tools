package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.PrivilegeClient
import com.abyss.tools.core.shell.ShellExecOptions
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.core.shell.ShizukuUnavailableException

/**
 * 归墟兼容门面（N-NXS-002 §4 / ADR-020 D-1）。
 *
 * 实现 `ShellGateway` 接口不变，内部先经 [PrivilegeClient] 取权，再把命令
 * 交给既有通道（Shizuku / 未来 Nexus daemon）。灰度期保留 [delegate] 直连，
 * 取权失败一律 fail-closed，绝不绕过门面。
 */
class NexusShellAdapter(
    private val delegate: ShellGateway,
    private val client: PrivilegeClient,
    private val caller: CallerIdentity,
    private val capabilities: Set<NexusCapability> = setOf(NexusCapability.REMOTE_BINDER),
) : ShellGateway {

    override suspend fun exec(command: String): Result<ShellResult> =
        exec(command, ShellExecOptions.DEFAULT)

    override suspend fun exec(command: String, options: ShellExecOptions): Result<ShellResult> {
        val grant = client.request(capabilities, caller)
        val error = grant.exceptionOrNull()
        if (error != null) {
            return Result.failure(
                ShizukuUnavailableException(
                    "归墟取权失败：${error.message ?: error.javaClass.simpleName}",
                ),
            )
        }
        return delegate.exec(command, options)
    }
}
