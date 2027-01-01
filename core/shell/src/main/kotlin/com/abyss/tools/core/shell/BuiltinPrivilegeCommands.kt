package com.abyss.tools.core.shell

/**
 * 内置特权：只凭 shell 身份（ADB / Shizuku / 归墟通道，uid 2000）就能授予的系统权限。
 *
 * 每一项都按「读取 → 写入 → 再读取比对」走，任何一步不成立都不算授予；命令里的
 * 包名与组件名一律先过安全边界（选项形态、元字符、空白一律拒绝）。这里只有命令、
 * 解析与执行编排，不碰 Android 类；真实输出经执行流水进输出小窗。
 *
 * 这些权限本来要用户自己去系统设置里找开关打开；有 shell 通道时可以就地授予，
 * 用户随时能在系统设置里再关掉 —— 这里不做任何系统设置里做不到的事。
 */
object BuiltinPrivilegeCommands {

    /** 可以经 shell 授予的权限。 */
    enum class Privilege(val label: String, val detail: String) {
        OVERLAY("悬浮窗", "允许在其它应用上方绘制"),
        INSTALL_UNKNOWN("安装未知应用", "允许安装本应用给出的安装包"),
        USAGE_STATS("使用情况访问", "允许查看应用的使用情况"),
        NOTIFICATION_ACCESS("通知访问", "允许读取正在播放的媒体会话"),
        ACCESSIBILITY("无障碍", "允许启用本应用的无障碍服务"),
    }

    /** 读取结果的判定。 */
    data class Readback(val granted: Boolean, val raw: String)

    private val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    private val CLASS_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private const val LISTENER_SETTING = "enabled_notification_listeners"
    private const val ACCESSIBILITY_SETTING = "enabled_accessibility_services"
    private const val ENABLED_FLAG = "accessibility_enabled"

    /** 授予前的读取（既用来判断是否已授予，也用来保留系统里已有的授权列表）。 */
    fun read(privilege: Privilege, pkg: String): String = when (privilege) {
        Privilege.NOTIFICATION_ACCESS -> "settings get secure $LISTENER_SETTING"
        Privilege.ACCESSIBILITY -> "settings get secure $ACCESSIBILITY_SETTING"
        else -> "appops get ${packageName(pkg)} ${appOp(privilege)}"
    }

    /**
     * 写入命令（按顺序执行）。[existingRaw] 是 [read] 的原始输出（没有内容时是 `null`
     * 或空）—— 改授权列表的权限要把系统里已有的条目保留下来，追加而不是覆盖。
     */
    fun writes(privilege: Privilege, pkg: String, serviceClass: String? = null, existingRaw: String? = null): List<String> =
        when (privilege) {
            Privilege.NOTIFICATION_ACCESS -> listOf("cmd notification allow_listener ${component(pkg, serviceClass)}")
            Privilege.ACCESSIBILITY -> listOf(
                "settings put secure $ACCESSIBILITY_SETTING " +
                    ShizukuCommands.shellQuote(merge(existingRaw, pkg, serviceClass)),
                "settings put secure $ENABLED_FLAG 1",
            )
            else -> listOf("appops set ${packageName(pkg)} ${appOp(privilege)} allow")
        }

    /**
     * 第一条写入没有生效时的备用写法（旧系统没有 `cmd notification allow_listener`）。
     * 不需要备用的权限返回 null。
     */
    fun fallback(privilege: Privilege, pkg: String, serviceClass: String? = null, existingRaw: String? = null): String? =
        when (privilege) {
            Privilege.NOTIFICATION_ACCESS ->
                "settings put secure $LISTENER_SETTING " + ShizukuCommands.shellQuote(merge(existingRaw, pkg, serviceClass))
            else -> null
        }

    /** 读取输出 → 是否已授予。读不懂按未授予处理（不猜）。 */
    fun parse(privilege: Privilege, pkg: String, serviceClass: String? = null, raw: String): Readback {
        val granted = when (privilege) {
            Privilege.NOTIFICATION_ACCESS, Privilege.ACCESSIBILITY -> listContains(raw, pkg, serviceClass)
            else -> appOpMode(raw, appOp(privilege)) == "allow"
        }
        return Readback(granted, raw)
    }

    /** `appops get` 的输出里某个操作的模式；没有记录返回 null。 */
    fun appOpMode(raw: String, op: String): String? =
        Regex("(?im)^\\s*" + Regex.escape(op) + "\\s*:\\s*([a-z]+)").find(raw)?.groupValues?.get(1)?.lowercase()

    /** 授权列表（`:` 分隔的组件名）是否包含目标组件；`null` / 空表示没有。 */
    fun listContains(raw: String, pkg: String, serviceClass: String?): Boolean {
        val target = forms(pkg, serviceClass) ?: return false
        return entries(raw).any { it in target }
    }

    private fun entries(raw: String): List<String> =
        raw.trim().lineSequence()
            .flatMap { it.split(':') }
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "null" }
            .toList()

    private fun merge(existingRaw: String?, pkg: String, serviceClass: String?): String {
        val target = forms(pkg, serviceClass) ?: return entries(existingRaw.orEmpty()).joinToString(":")
        val kept = entries(existingRaw.orEmpty()).filterNot { it in target }
        return (kept + target.first()).joinToString(":")
    }

    /**
     * 目标组件在系统里可能出现的几种写法：`包名/类名`、`包名.类名`，以及类名本身在包名前缀下
     * 的简写。包名与类名在这里一并过安全边界（后面的命令都是免引用拼接）。
     */
    private fun forms(pkg: String, serviceClass: String?): Set<String>? {
        require(PACKAGE_NAME.matches(pkg)) { "非法包名：$pkg" }
        if (serviceClass == null) return null
        require(CLASS_NAME.matches(serviceClass)) { "非法组件类名：$serviceClass" }
        val short = if (serviceClass.startsWith("$pkg.")) serviceClass else null
        return setOfNotNull("$pkg/$serviceClass", "$pkg.$serviceClass", short)
    }

    private fun component(pkg: String, serviceClass: String?): String {
        val cls = requireNotNull(serviceClass) { "这项权限需要服务组件的类名" }
        // 前置不变量：cls 已通过 CLASS_NAME 校验且非空，forms 对合法类名恒返回非空集合
        return forms(pkg, cls)!!.first()
    }

    private fun packageName(pkg: String): String {
        require(PACKAGE_NAME.matches(pkg)) { "非法包名：$pkg" }
        return pkg
    }

    private fun appOp(privilege: Privilege): String = when (privilege) {
        Privilege.OVERLAY -> "SYSTEM_ALERT_WINDOW"
        Privilege.INSTALL_UNKNOWN -> "REQUEST_INSTALL_PACKAGES"
        Privilege.USAGE_STATS -> "GET_USAGE_STATS"
        else -> throw IllegalArgumentException("${privilege.label}不是 appops 权限")
    }
}

/**
 * 内置特权的授予流程（纯 JVM，可用假网关单测）：读取 → 写入 → 读回；第一条写入没有
 * 生效且有备用写法时再试一次，仍不一致就如实报告，不把「命令退出码为 0」当成已授予。
 */
class BuiltinPrivilegeRunner(private val gateway: ShellGateway) {

    sealed interface Outcome {
        data class Granted(val privilege: BuiltinPrivilegeCommands.Privilege, val how: String) : Outcome
        data class AlreadyGranted(val privilege: BuiltinPrivilegeCommands.Privilege) : Outcome
        data class Failed(val privilege: BuiltinPrivilegeCommands.Privilege, val reason: String) : Outcome
    }

    suspend fun grant(privilege: BuiltinPrivilegeCommands.Privilege, pkg: String, serviceClass: String? = null): Outcome {
        val commands = BuiltinPrivilegeCommands
        fun granted(raw: String) = commands.parse(privilege, pkg, serviceClass, raw).granted

        val before = exec(commands.read(privilege, pkg))?.stdout ?: return failed(privilege)
        if (granted(before)) return Outcome.AlreadyGranted(privilege)

        for (command in commands.writes(privilege, pkg, serviceClass, before)) {
            val applied = exec(command) ?: return failed(privilege)
            if (!applied.isSuccess) return Outcome.Failed(privilege, commandFailure(applied))
        }
        var after = exec(commands.read(privilege, pkg))?.stdout ?: return failed(privilege)
        if (granted(after)) return Outcome.Granted(privilege, "写入后读回一致")

        val fallback = commands.fallback(privilege, pkg, serviceClass, after)
        if (fallback != null) {
            val applied = exec(fallback) ?: return failed(privilege)
            if (!applied.isSuccess) return Outcome.Failed(privilege, commandFailure(applied))
            after = exec(commands.read(privilege, pkg))?.stdout ?: return failed(privilege)
            if (granted(after)) return Outcome.Granted(privilege, "备用写法写入后读回一致")
        }
        return Outcome.Failed(privilege, "写入后读回仍不一致：本机系统可能不允许经 shell 授予这项权限，请到系统设置里手动开启")
    }

    /** 通道不可用时返回 null（真实原因已经在执行流水里）。 */
    private suspend fun exec(command: String): ShellResult? = gateway.exec(command).getOrNull()

    private fun failed(privilege: BuiltinPrivilegeCommands.Privilege) =
        Outcome.Failed(privilege, "命令没有执行：特权通道不可用，详见输出小窗")

    private fun commandFailure(result: ShellResult): String =
        execFailureReason(
            error = null,
            timedOut = result.timedOut,
            streamAbandoned = result.streamAbandoned,
            exitCode = result.exitCode,
            stderrTail = lastNonBlankLine(result.stderr),
        ) ?: "执行失败"
}
