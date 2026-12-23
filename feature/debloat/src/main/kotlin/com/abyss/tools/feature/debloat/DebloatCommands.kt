package com.abyss.tools.feature.debloat

/**
 * 预装应用清理的系统级指令编排（纯 Kotlin，零 Android 依赖 —— 可单测，
 * 对齐 appmgr 的 AppManagerCommands 纪律）。
 *
 * 口径（诚实边界，与规格 `N-DBL-001` §4 同源）：
 *  - 「卸载」= `pm uninstall -k --user 0 <pkg>`：只对当前用户移除，**保留
 *    数据目录（-k）**，APK 仍在 system 分区，可用 `install-existing` 原样
 *    恢复 —— 不调用无 `-k` 的真卸载（那会清数据，不可回滚）；
 *  - 包名是结构化标识符，走白名单正则 [PACKAGE_NAME]（字符集不含任何
 *    shell 元字符，防护严于引用）；校验失败直接抛人话异常，绝不带着注入
 *    面下发命令；
 *  - 「已移除可恢复」列表**以系统真值为唯一事实源**（system 全集 − 当前
 *    用户已安装集），不维护本地历史库 —— ROM OTA 重装后列表自动如实收敛。
 */
object DebloatCommands {

    /** 合法包名白名单：段 = 字母/数字/下划线，至少两个段（≥1 个点）。 */
    private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")

    /** `pm list packages` 输出的行前缀。 */
    private const val PACKAGE_LINE_PREFIX = "package:"

    /**
     * 核心保护名单（静态，原始整理）：卸掉会直接破坏系统基本可用性
     * （桌面 / 系统界面 / 设置 / 电话 / 基础内容提供者 / 输入法 / 锁屏）。
     * 运行期另叠加 [ProtectedRoles]（默认桌面 / 输入法 / 拨号 / 设备管理器）
     * 与本应用自身包名。名单外不代表「一定安全」—— 页面确认框如实声明。
     */
    val PROTECTED: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.providers.settings",
        "com.android.providers.contacts",
        "com.android.providers.media",
        "com.android.providers.telephony",
        "com.android.server.telecom",
        "com.android.inputmethod.latin",
        "com.android.launcher",
        "com.android.launcher3",
        "com.android.launcher4",
        "com.android.keychain",
        "com.android.shell",
    )

    /** 当前用户已安装的系统应用（`-s` = 系统应用；`--user 0` = 当前用户）。 */
    fun listSystemInstalled(): String = "pm list packages -s --user 0"

    /** 系统分区全部包（含对当前用户已移除的：`-u` = 含未安装但保留数据的包）。 */
    fun listSystemAll(): String = "pm list packages -s -u --user 0"

    /** 卸载但保留数据（仅当前用户）：可用 [restore] 原样恢复。 */
    fun uninstallKeepData(pkg: String): String = "pm uninstall -k --user 0 " + requireValidPackage(pkg)

    /** 恢复：对当前用户重新安装已存在的系统包（数据随 -k 保留）。 */
    fun restore(pkg: String): String = "cmd package install-existing --user 0 " + requireValidPackage(pkg)

    /** 读回验证：该包对当前用户是否已安装（空输出 = 未安装）。 */
    fun isInstalledQuery(pkg: String): String = "pm list packages --user 0 " + requireValidPackage(pkg)

    /** 包名白名单校验。 */
    fun isValidPackageName(pkg: String): Boolean = pkg.matches(PACKAGE_NAME)

    /**
     * 是否允许移除：合法包名 + 不在静态保护名单 + 不是本应用 / 运行期角色。
     * [extraProtected] = 本应用包名 ∪ 运行期角色（桌面 / 输入法 / 拨号 / 设备管理器）。
     */
    fun canRemove(pkg: String, extraProtected: Set<String> = emptySet()): Boolean =
        isValidPackageName(pkg) && pkg !in PROTECTED && pkg !in extraProtected

    /** 「已移除可恢复」= 系统全集 − 当前用户已安装集（系统真值，不靠本地历史）。 */
    fun removedSystem(allSystem: Set<String>, installed: Set<String>): Set<String> = allSystem - installed

    /** 解析 `pm list packages` 系列输出 → 包名集合（坏行 / 非法包名一律跳过，不猜）。 */
    fun parsePackageList(output: String): Set<String> = buildSet {
        output.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (!line.startsWith(PACKAGE_LINE_PREFIX)) return@forEach
            val pkg = line.removePrefix(PACKAGE_LINE_PREFIX).trim()
            if (isValidPackageName(pkg)) add(pkg)
        }
    }

    /** fail-closed 门卫：非法包名就地抛人话异常，合法包名原样放行。 */
    private fun requireValidPackage(pkg: String): String {
        require(isValidPackageName(pkg)) {
            "非法包名，已拒绝执行：$pkg（包名只允许字母/数字/下划线与点）"
        }
        return pkg
    }
}
