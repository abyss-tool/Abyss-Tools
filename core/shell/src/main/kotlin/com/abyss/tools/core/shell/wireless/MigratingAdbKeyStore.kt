package com.abyss.tools.core.shell.wireless

import java.util.concurrent.atomic.AtomicBoolean

/**
 * 密钥存储迁移桥（DL-029 工作包 A）：把「文件明文形态的旧配对密钥」安全收口到
 * 新的安全存储（AndroidKeyStore）。
 *
 * 迁移策略 = **擦除而非导入**（设计报告 §2 第 8 条裁决）：
 *  - AndroidKeyStore 无普通私钥导入通道（官方 setKeyEntry 仅支持替换证书）；
 *  - 旧钥材料历史上以明文存于应用文件，即使强行包装导入也把「曾经可提取」的
 *    暴露历史带进安全库；
 *  - 配对凭据重建成本低（一次六位码配对），收益是把密钥暴露面彻底翻页。
 *
 * 行为（fail-closed 全覆盖）：
 *  - [load]：只读安全存储；读到 null 时顺带触发一次性旧钥擦除（首次触达即收口，
 *    不让明文旧钥在文件系统多留一刻）。
 *  - [createNew]：先擦旧钥，再在安全库内生成新钥（新钥 = 新身份，须重新配对）。
 *  - [delete]：撤销配对时两边都清（安全库条目 + 残留旧文件钥）。
 *  - 擦除失败：不静默——经 [MigrationEvent.LegacyWipeFailed] 上报，且每次触达重试，
 *    在成功前维持「未配对」状态；**任何路径都不回退用旧钥**。
 */
class MigratingAdbKeyStore(
    private val legacy: AdbKeyStore?,
    private val secure: AdbKeyStore,
    private val onEvent: (MigrationEvent) -> Unit = {},
) : AdbKeyStore {

    sealed class MigrationEvent {
        /** 存在可用的旧文件密钥且已安全擦除——须重新配对一次（迁移完成态）。 */
        data object LegacyWiped : MigrationEvent()

        /** 旧文件密钥擦除失败（保持未配对 + 提示，不回退、不静默）。 */
        data class LegacyWipeFailed(val cause: Exception) : MigrationEvent()
    }

    private val wiped = AtomicBoolean(false)

    override fun load(): AdbKey? {
        val current = runCatching { secure.load() }.getOrNull() // 理由：安全存储读取异常按「无钥」fail-closed（重新生成须重新配对），不抛到界面
        if (current == null) wipeLegacyOnce()
        return current
    }

    override fun createNew(): AdbKey {
        wipeLegacyOnce()
        return secure.createNew() // 生成失败（keystore 不可用等）原样上抛 → 上层人话化，绝不回退旧钥
    }

    override fun delete() {
        runCatching { secure.delete() }
        wipeLegacyOnce()
    }

    /** 旧钥是否仍可读（迁移未收口——供 UI 呈现「须重新配对」提示与诊断）。 */
    fun legacyPending(): Boolean {
        val source = legacy ?: return false
        return runCatching { source.load() != null }.getOrDefault(false)
    }

    private fun wipeLegacyOnce() {
        val source = legacy ?: return
        if (wiped.get()) return
        synchronized(wipeLock) {
            if (wiped.get()) return
            val hadUsableLegacyKey = runCatching { source.load() != null }.getOrDefault(false)
            try {
                source.delete() // 幂等：无可读密钥也执行（顺带清掉损坏的残留文件）
            } catch (e: Exception) {
                onEvent(MigrationEvent.LegacyWipeFailed(e))
                return
            }
            if (runCatching { source.load() != null }.getOrDefault(false)) {
                // delete 后仍可读 = 擦除未生效：登记失败并保持未收口态（下轮触达重试）
                onEvent(MigrationEvent.LegacyWipeFailed(IllegalStateException("旧密钥擦除后仍可读取")))
                return
            }
            wiped.set(true)
            if (hadUsableLegacyKey) onEvent(MigrationEvent.LegacyWiped)
        }
    }

    private companion object {
        val wipeLock = Any()
    }
}
