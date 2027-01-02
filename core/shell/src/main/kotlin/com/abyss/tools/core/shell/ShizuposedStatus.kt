package com.abyss.tools.core.shell

/**
 * ShizuPosed 相关事实常量。
 *
 * 来源（2026-12-06 实际打开的页面，详见 docs/LINUX_RUNTIME_HOST.md §6）：
 *  - 项目仓库 README：https://github.com/Sharif-bot-cmd/ShizuPosed
 *  - 发布帖：https://xdaforums.com/t/xposed-no-root-shizuposed-xposed-via-shizuku.4795160
 *
 * 注意：管理器支持「Hide ShizuPosed app」（把包名改成随机同名长度并重签名），启用后
 * 下列包名 / authority 都可能探测不到 —— 这是设计如此，主壳不尝试绕过。
 */
object ShizuposedFacts {
    /** 管理器包名（未启用隐藏时的默认值）。 */
    const val MANAGER_PACKAGE: String = "com.shizuposed.manager"

    /** 状态 ContentProvider authority（README 给出的唯一公开状态查询面）。 */
    const val STATUS_PROVIDER_AUTHORITY: String = "com.shizuposed.manager.status"

    /** README 声明的最低 Shizuku 版本。 */
    const val MIN_SHIZUKU_VERSION: String = "13.1.1"

    /** README 声明的最低系统版本（Android 10）。 */
    const val MIN_SDK: Int = 29

    /** 进程内启发式：README 把 `ShizuPosed-*` 线程名列为可探测面之一。 */
    const val THREAD_PREFIX: String = "ShizuPosed-"

    const val PROJECT_URL: String = "https://github.com/Sharif-bot-cmd/ShizuPosed"
    const val THREAD_URL: String = "https://xdaforums.com/t/xposed-no-root-shizuposed-xposed-via-shizuku.4795160"

    /**
     * AbyssPosed（abyss-tool/Abyss-Posed）：ShizuPosed 的重构版，归墟驱动的 Xposed 兼容模块运行框架。
     * 状态面契约来自该仓库的 `ARCHITECTURE.md` / `docs/agent-bridge.md`（2027-01-02）：
     * `content://<管理器包名>.status` 的 `query` 方法返回 `processes`（已装载模块的进程）与 `modules`（已装载的模块）。
     */
    const val ABYSS_POSED_PACKAGE: String = "com.abyss.posed.manager"
    const val ABYSS_POSED_STATUS_AUTHORITY: String = "com.abyss.posed.manager.status"
    const val ABYSS_POSED_QUERY_METHOD: String = "query"
    const val ABYSS_POSED_KEY_PROCESSES: String = "processes"
    const val ABYSS_POSED_KEY_MODULES: String = "modules"
    const val ABYSS_POSED_PROJECT_URL: String = "https://github.com/abyss-tool/Abyss-Posed"
}

/** ShizuPosed 的可得阶段。 */
enum class ShizuposedPhase {
    /** 未检测到管理器（未安装，或已启用隐藏）。 */
    NOT_INSTALLED,
    /** 已安装，但本机系统版本低于框架要求。 */
    UNSUPPORTED,
    /** 已安装，但 Shizuku 未运行 —— 框架依赖 Shizuku 的 shell uid 起进程。 */
    SHIZUKU_DOWN,
    /** 重构版 AbyssPosed 在线：状态提供者应答，已装载模块的进程与模块清单如实列出。 */
    ABYSS_POSED_ONLINE,
    /** 已安装重构版 AbyssPosed，但其状态提供者没有应答（管理器进程可能未运行）。 */
    ABYSS_POSED_OFFLINE,
    /** 管理器在线；是否对本应用生效以其模块作用域与「Activated」显示为准。 */
    MANAGER_READY,
    /** 当前进程由 ShizuPosed 启动（进程内启发式命中）。 */
    HOOKED,
}

/** 状态卡上的一键动作。 */
enum class ShizuposedAction { OPEN_PROJECT, OPEN_SHIZUKU, OPEN_MANAGER, NONE }

/** ShizuPosed 状态快照（纯数据，UI 直出 [summary]）。 */
data class ShizuposedStatus(
    val phase: ShizuposedPhase,
    val managerVersion: String? = null,
    val summary: String = "",
    val action: ShizuposedAction = ShizuposedAction.NONE,
    /** 「打开管理器」要启动的包（上游 ShizuPosed 或重构版 AbyssPosed）。 */
    val managerPackage: String = ShizuposedFacts.MANAGER_PACKAGE,
    /** 「查看项目说明」要打开的地址。 */
    val projectUrl: String = ShizuposedFacts.PROJECT_URL,
    /** 已装载模块的进程（仅重构版在线时有内容）。 */
    val processes: List<String> = emptyList(),
    /** 已装载的模块包名（仅重构版在线时有内容）。 */
    val modules: List<String> = emptyList(),
)

/**
 * ShizuPosed 状态归约（纯 JVM 可单测）。
 *
 * 诚实边界：主壳自己不是 Xposed 模块，拿不到模块视角的 `isModuleActive` 结果；
 * 状态 Provider 的列契约在公开资料里没有文档，主壳只用「能否解析到该 Provider」
 * 判断管理器是否在线，**不**猜测其返回列的含义。因此这里不会输出「已激活」这种
 * 无法证实的结论。
 */
object ShizuposedStatusReducer {

    /** 重构版优先：装了 AbyssPosed 就按它自己的状态契约如实报告，不再猜上游管理器的状态。 */
    private fun reduceAbyssPosed(version: String?, processes: List<String>?, modules: List<String>?): ShizuposedStatus {
        val base = ShizuposedStatus(
            phase = ShizuposedPhase.ABYSS_POSED_OFFLINE,
            managerVersion = version?.takeIf { it.isNotBlank() },
            action = ShizuposedAction.OPEN_MANAGER,
            managerPackage = ShizuposedFacts.ABYSS_POSED_PACKAGE,
            projectUrl = ShizuposedFacts.ABYSS_POSED_PROJECT_URL,
        )
        if (processes == null) {
            return base.copy(
                phase = ShizuposedPhase.ABYSS_POSED_OFFLINE,
                summary = "已安装重构版 AbyssPosed，但它的状态提供者没有应答（管理器进程可能未运行）",
            )
        }
        val loaded = processes.filter { it.isNotBlank() }
        val names = modules.orEmpty().filter { it.isNotBlank() }.distinct()
        return base.copy(
            phase = ShizuposedPhase.ABYSS_POSED_ONLINE,
            processes = loaded,
            modules = names,
            summary = if (loaded.isEmpty()) {
                "重构版 AbyssPosed 在线：当前没有进程装载模块（在它的管理器里启用模块、勾选作用域后点运行）"
            } else {
                "重构版 AbyssPosed 在线：${loaded.size} 个进程已装载模块" + if (names.isEmpty()) "" else "（${names.joinToString("、")}）"
            },
        )
    }

    fun reduce(
        installed: Boolean,
        managerVersion: String?,
        statusProviderReachable: Boolean,
        hostProcessHooked: Boolean,
        shizukuRunning: Boolean,
        sdkInt: Int,
        abyssPosedInstalled: Boolean = false,
        abyssPosedVersion: String? = null,
        abyssPosedProcesses: List<String>? = null,
        abyssPosedModules: List<String>? = null,
    ): ShizuposedStatus {
        if (abyssPosedInstalled) {
            return reduceAbyssPosed(abyssPosedVersion, abyssPosedProcesses, abyssPosedModules)
        }
        if (hostProcessHooked) {
            return ShizuposedStatus(
                phase = ShizuposedPhase.HOOKED,
                managerVersion = managerVersion,
                summary = "当前进程由 ShizuPosed 启动，模块已注入本应用",
                action = ShizuposedAction.NONE,
            )
        }
        if (!installed) {
            return ShizuposedStatus(
                phase = ShizuposedPhase.NOT_INSTALLED,
                summary = "未检测到 ShizuPosed（未安装，或已在管理器中启用隐藏）",
                action = ShizuposedAction.OPEN_PROJECT,
            )
        }
        val version = managerVersion?.takeIf { it.isNotBlank() }
        if (sdkInt < ShizuposedFacts.MIN_SDK) {
            return ShizuposedStatus(
                phase = ShizuposedPhase.UNSUPPORTED,
                managerVersion = version,
                summary = "ShizuPosed 需要 Android ${ShizuposedFacts.MIN_SDK} 及以上，当前系统不受支持",
                action = ShizuposedAction.NONE,
            )
        }
        if (!shizukuRunning) {
            return ShizuposedStatus(
                phase = ShizuposedPhase.SHIZUKU_DOWN,
                managerVersion = version,
                summary = "已安装 ShizuPosed，但 Shizuku 未运行，框架无法启动",
                action = ShizuposedAction.OPEN_SHIZUKU,
            )
        }
        return ShizuposedStatus(
            phase = ShizuposedPhase.MANAGER_READY,
            managerVersion = version,
            summary = if (statusProviderReachable) {
                "ShizuPosed 管理器在线；是否对本应用生效请以管理器内的作用域与激活状态为准"
            } else {
                "已安装 ShizuPosed 且 Shizuku 已运行；管理器状态不可读，请打开管理器确认"
            },
            action = ShizuposedAction.OPEN_MANAGER,
        )
    }
}
