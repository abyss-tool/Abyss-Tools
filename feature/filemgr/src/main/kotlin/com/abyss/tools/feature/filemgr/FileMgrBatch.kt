package com.abyss.tools.feature.filemgr

/**
 * 批量操作里遇到「目标已存在同名条目」时的用户决策（冲突对话框四选一）。
 * CANCEL 一旦出现立即传播：整批剩余项不再执行、也不再弹窗。
 */
internal enum class ConflictChoice { OVERWRITE, SKIP, RENAME, CANCEL }

/**
 * 冲突决策器（N-FM-001 批量操作，纯 Kotlin —— 可单测）。
 *
 * 语义：
 *  - [first] / [applyToAll] 来自冲突对话框的首个答复：勾选「应用到全部」则整批
 *    沿用 [first]，不再回调；未勾选则只有第一次冲突用 [first]，之后的冲突逐个回调
 *    [onPrompt] 让用户决定；
 *  - [first] 为 CANCEL（无论是否应用到全部）直接传播，不回调；
 *  - 回调返回 CANCEL 后同样固定为 CANCEL，后续调用不再回调。
 *
 * 非线程安全：一次批量操作只在一个协程里顺序使用。
 */
internal class ConflictResolver(first: ConflictChoice?, applyToAll: Boolean) {

    /** 整批沿用的决策（应用到全部 / 取消）。 */
    private var pinned: ConflictChoice? = first?.takeIf { applyToAll || it == ConflictChoice.CANCEL }

    /** 仅对第一次冲突生效的决策。 */
    private var firstPending: ConflictChoice? = first?.takeIf { !applyToAll && it != ConflictChoice.CANCEL }

    /** 返回对本文件应采用的决策；需要用户决定时回调 [onPrompt]（挂起）。CANCEL 立即传播。 */
    suspend fun resolve(name: String, onPrompt: suspend (String) -> ConflictChoice): ConflictChoice {
        pinned?.let { return it }
        firstPending?.let { choice ->
            firstPending = null
            return choice
        }
        val choice = onPrompt(name)
        if (choice == ConflictChoice.CANCEL) pinned = ConflictChoice.CANCEL
        return choice
    }
}

/** 批量操作里一项的结果（ok=false 时 [reason] 是人话原因，直接上屏）。 */
internal data class BatchItemResult(val name: String, val ok: Boolean, val reason: String? = null)

/** 批量操作汇总（页面横幅用 [summary]）。 */
internal data class BatchReport(val items: List<BatchItemResult>) {
    val okCount: Int get() = items.count { it.ok }
    val failedCount: Int get() = items.count { !it.ok }

    /** 人话汇总：「成功 3 项，失败 1 项」。 */
    fun summary(): String = "成功 $okCount 项，失败 $failedCount 项"
}
