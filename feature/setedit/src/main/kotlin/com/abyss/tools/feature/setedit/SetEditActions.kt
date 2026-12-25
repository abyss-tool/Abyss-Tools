package com.abyss.tools.feature.setedit

import com.abyss.tools.core.shell.EffectScope
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.VerifiedAction

/**
 * SetEdit 写入动作工厂（N-SETE-001 FR-002，纯 Kotlin —— 伪造网关可单测，
 * 纪律对齐 NetTuneActions）。每条动作走 ActionRunner：
 * apply `settings put` → verify `settings get` 读回断言 → 不符自动回滚
 * （回滚含 null → `settings delete` 语义），UI 只消费 EffectState。
 */
object SetEditActions {

    /** 生效范围声明（UI 状态行直接渲染，诚实边界不藏在代码里）。 */
    val SETEDIT_SCOPE = EffectScope(
        target = "系统设置命名空间（settings put system/global/secure）",
        visibleTo = "全系统消费该键的组件",
        invalidatedBy = setOf("系统设置页改写", "恢复出厂设置", "系统更新重置"),
        needsGuard = false,
        honestLabel = "键值写入 · 读回断言 · 失败自动回滚",
    )

    /** 写入：读回值等于新值才算生效；回滚还原旧值（null → delete）。 */
    fun put(
        gateway: ShellGateway,
        namespace: SetEditCommands.Namespace,
        key: String,
        oldValue: String?,
        newValue: String,
    ): VerifiedAction<String?> = VerifiedAction(
        id = "setedit.put.${namespace.arg}",
        scope = SETEDIT_SCOPE,
        apply = { requireExec(gateway, SetEditCommands.put(namespace, key, newValue)) },
        verify = { readValue(gateway, namespace, key) },
        expect = { it == newValue },
        rollback = {
            if (oldValue == null) {
                gateway.exec(SetEditCommands.delete(namespace, key))
            } else {
                gateway.exec(SetEditCommands.put(namespace, key, oldValue))
            }
        },
    )

    /** 删除：读回为 null 才算生效；回滚写回旧值。 */
    fun delete(
        gateway: ShellGateway,
        namespace: SetEditCommands.Namespace,
        key: String,
        oldValue: String,
    ): VerifiedAction<String?> = VerifiedAction(
        id = "setedit.delete.${namespace.arg}",
        scope = SETEDIT_SCOPE,
        apply = { requireExec(gateway, SetEditCommands.delete(namespace, key)) },
        verify = { readValue(gateway, namespace, key) },
        expect = { it == null },
        rollback = { gateway.exec(SetEditCommands.put(namespace, key, oldValue)) },
    )

    private suspend fun requireExec(gateway: ShellGateway, command: String) {
        val result = gateway.exec(command).getOrNull()
            ?: throw IllegalStateException("shell 通道不可用，命令未下发")
        if (!result.isSuccess) {
            throw IllegalStateException(
                result.stderr.takeIf { it.isNotBlank() }?.trim() ?: "系统拒绝了命令（exit ${result.exitCode}）",
            )
        }
    }

    private suspend fun readValue(gateway: ShellGateway, namespace: SetEditCommands.Namespace, key: String): String? {
        val result = gateway.exec(SetEditCommands.get(namespace, key)).getOrNull() ?: return null
        if (!result.isSuccess) return null
        return SetEditCommands.parseGet(result.stdout)
    }
}
