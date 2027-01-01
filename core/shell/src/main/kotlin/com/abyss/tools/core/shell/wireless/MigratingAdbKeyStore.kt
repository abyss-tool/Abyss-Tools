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
 *  - [load]：只读安全存储；**存储级异常原样上抛**（上层人话化——不吞成「无钥」，防止瞬时
 *    故障误导销毁式重建，独立设计审查 F-4）；干净返回 null（无钥）时顺带触发一次性旧钥
 *    擦除（首次触达即收口，不让明文旧钥在文件系统多留一刻）。
 *  - [createNew]：先擦旧钥；**旧钥仍可读（擦除未收口）时阻断生成**（审查 F-5——与
 *    「配对暂不可用、重试清除」的提示语义一致，不允许新配对完成而旧明文钥仍在盘上）；
 *    收口后由安全库就地生成新钥（新钥 = 新身份，须重新配对）。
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
        // DL-029 A · 审查 F-4：安全存储的「存储级异常」原样上抛（上层人话化——WirelessAdb 已把
        // current() 收进 try，快照侧调用点自带 fail-closed），不再吞成「无钥」——否则瞬时故障会
        // 误导 createNew 销毁健康条目。仅干净返回 null（无钥）才触发旧钥收口。
        val current = secure.load()
        if (current == null) wipeLegacyOnce()
        return current
    }

    override fun createNew(): AdbKey {
        wipeLegacyOnce()
        // DL-029 A · 审查 F-5：旧钥擦除未收口（仍可读）时阻断新钥生成——「配对暂不可用，重试清除」
        // 与提示文案一致（不回退、不静默，也不允许「新配对完成而旧明文钥仍在盘上」违反不变式③）。
        if (legacy != null && legacyPending()) {
            throw IllegalStateException("旧配对密钥文件清除未完成——已阻止生成新钥（不回退旧钥、不静默）；请稍后重试")
        }
        return secure.createNew() // 生成失败（keystore 不可用等）原样上抛 → 上层人话化，绝不回退旧钥
    }

    override fun delete() {
        // 复审 F-D：先收口旧钥（幂等、安全——不因安全库故障而漏清），再执行安全库删除；
        // 安全库删除失败原样上抛（撤销配对经 forgetPairing 的 runCatching → Result.failure →
        // 界面如实失败）——不得静默吞掉让「已撤销」虚标。「条目干净不存在」由实现侧幂等处理。
        wipeLegacyOnce()
        secure.delete()
    }

    /** 旧钥是否仍可读（迁移未收口——供 UI 呈现「须重新配对」提示与诊断）。 */
    fun legacyPending(): Boolean {
        val source = legacy ?: return false
        return runCatching { source.load() != null }.getOrDefault(false)
    }

    private fun wipeLegacyOnce() {
        val source = legacy ?: return
        // 复审 F-F：已收口后旧文件「复活」（手工恢复等异常态）允许重擦——否则 createNew 的
        // 阻断会永久化而「请稍后重试」永不成立；正常路径不受影响（无复活即零额外动作）
        if (wiped.get() && !legacyPending()) return
        synchronized(wipeLock) {
            if (wiped.get() && !legacyPending()) return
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
