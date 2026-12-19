package com.abyss.tools.core.anur

/**
 * 模块在宿主里的生命周期状态。
 *
 * installing → verified → idle → running(session | action | daemon) → crashed → auto-disabled
 *
 * 每个模块各走各的状态机：一个模块 crashed / 被自动停用，不影响其他模块，
 * 也不影响宿主自己 —— 这是「模块的 bug 就是宿主的 bug」这条风险的正面回答。
 */
enum class AnurModuleState(val label: String) {
    INSTALLING("安装中"),
    VERIFIED("已校验"),
    IDLE("待命"),
    RUNNING("运行中"),
    CRASHED("已崩溃"),
    DISABLED("已停用"),
}

enum class AnurLifecycleEvent {
    INSTALL,
    VERIFIED,
    START,
    FINISH_OK,
    /** 运行出错（脚本异常 / 超时 / 预算耗尽）：计入崩溃窗口。 */
    FINISH_ERROR,
    /** 10 分钟内第 3 次出错：自动停用。 */
    CRASH_LIMIT,
    DISABLE,
    ENABLE,
}

/** 状态机是纯函数表：非法迁移返回 null，调用方必须把 null 当成程序错误而不是忽略。 */
object AnurLifecycle {

    fun next(state: AnurModuleState?, event: AnurLifecycleEvent): AnurModuleState? = when (event) {
        AnurLifecycleEvent.INSTALL -> if (state == null) AnurModuleState.INSTALLING else null
        AnurLifecycleEvent.VERIFIED -> if (state == AnurModuleState.INSTALLING) AnurModuleState.VERIFIED else null
        AnurLifecycleEvent.START -> when (state) {
            AnurModuleState.VERIFIED, AnurModuleState.IDLE, AnurModuleState.CRASHED -> AnurModuleState.RUNNING
            else -> null
        }
        AnurLifecycleEvent.FINISH_OK -> if (state == AnurModuleState.RUNNING) AnurModuleState.IDLE else null
        AnurLifecycleEvent.FINISH_ERROR -> when (state) {
            AnurModuleState.RUNNING, AnurModuleState.VERIFIED, AnurModuleState.INSTALLING -> AnurModuleState.CRASHED
            else -> null
        }
        AnurLifecycleEvent.CRASH_LIMIT -> if (state == AnurModuleState.CRASHED || state == AnurModuleState.RUNNING) AnurModuleState.DISABLED else null
        AnurLifecycleEvent.DISABLE -> if (state != null && state != AnurModuleState.DISABLED) AnurModuleState.DISABLED else null
        AnurLifecycleEvent.ENABLE -> if (state == AnurModuleState.DISABLED) AnurModuleState.IDLE else null
    }

    /** 首次安装并校验成功后的状态。 */
    fun installed(): AnurModuleState = AnurModuleState.IDLE
}

/**
 * 崩溃隔离：滑动窗口内出错次数达到上限就给出「自动停用」的裁决。
 *
 * 窗口从第一次出错算起（而不是从最近一次算起）：一个每 4 分钟崩一次的模块，
 * 按「最近一次」算永远凑不满 3 次，会让用户每 4 分钟被打断一回。
 */
class AnurCrashGuard(
    private val windowMs: Long = AnurSpec.CRASH_WINDOW_MS,
    private val limit: Int = AnurSpec.CRASH_LIMIT,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val crashes = HashMap<String, ArrayList<Long>>()

    sealed interface Verdict {
        data class Tolerated(val countInWindow: Int, val limit: Int) : Verdict
        data object Disable : Verdict
    }

    /** 记录一次出错并裁决。 */
    fun record(moduleId: String): Verdict = synchronized(lock) {
        val now = clock()
        val times = crashes.getOrPut(moduleId) { ArrayList() }
        times.removeAll { it <= now - windowMs }
        times.add(now)
        if (times.size >= limit) {
            crashes.remove(moduleId)
            Verdict.Disable
        } else {
            Verdict.Tolerated(times.size, limit)
        }
    }

    /** 一次成功运行清零历史：久经考验的模块不该因为三天前的一次崩溃被停用。 */
    fun reset(moduleId: String) {
        synchronized(lock) { crashes.remove(moduleId) }
    }

    fun forgetAll() {
        synchronized(lock) { crashes.clear() }
    }

    fun countInWindow(moduleId: String): Int = synchronized(lock) {
        val now = clock()
        crashes[moduleId].orEmpty().count { it > now - windowMs }
    }
}

/** 模块在设备上的持久状态（装机记录的核心字段）。 */
@kotlinx.serialization.Serializable
data class AnurModuleStatus(
    val state: String = AnurModuleState.IDLE.name,
    val enabled: Boolean = true,
    val lastRunAtMs: Long? = null,
    val lastRunMode: String? = null,
    val lastError: String? = null,
    val lastErrorAtMs: Long? = null,
) {
    val moduleState: AnurModuleState get() = AnurModuleState.entries.firstOrNull { it.name == state } ?: AnurModuleState.IDLE

    fun withState(next: AnurModuleState): AnurModuleStatus = copy(state = next.name)
}
