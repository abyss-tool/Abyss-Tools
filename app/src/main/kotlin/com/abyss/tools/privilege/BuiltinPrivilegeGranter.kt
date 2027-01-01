package com.abyss.tools.privilege

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.shell.BuiltinPrivilegeCommands
import com.abyss.tools.core.shell.BuiltinPrivilegeRunner
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.feature.statusbar.StatusBarListenerService

/**
 * 「去授权」的快捷路径：有 shell 通道（Shizuku / 归墟 / ADB）时，能经 shell 授予的权限就地
 * 授予并读回确认，用户不必再去系统设置里找开关；不成就返回 false，由调用方照旧把用户送到
 * 系统设置页。授予过程的真实输出都在执行输出小窗里。
 */
object BuiltinPrivilegeGranter {

    /** 内置特权对应的服务组件（无障碍服务 / 通知监听服务）；其余权限不需要组件，返回 null。 */
    fun serviceClass(privilege: BuiltinPrivilegeCommands.Privilege): String? = when (privilege) {
        BuiltinPrivilegeCommands.Privilege.ACCESSIBILITY -> AbyssAccessibilityService::class.java.name
        BuiltinPrivilegeCommands.Privilege.NOTIFICATION_ACCESS -> StatusBarListenerService::class.java.name
        else -> null
    }

    /** 这项能力对应的内置特权；不能经 shell 授予的能力返回 null。 */
    fun privilegeOf(capability: Capability): BuiltinPrivilegeCommands.Privilege? = when (capability) {
        Capability.OVERLAY -> BuiltinPrivilegeCommands.Privilege.OVERLAY
        Capability.INSTALL_UNKNOWN -> BuiltinPrivilegeCommands.Privilege.INSTALL_UNKNOWN
        Capability.ACCESSIBILITY -> BuiltinPrivilegeCommands.Privilege.ACCESSIBILITY
        else -> null
    }

    fun isGrantable(capability: Capability): Boolean = privilegeOf(capability) != null

    /** 授予并读回；通道不可用、系统拒绝或读回不一致都返回 false。 */
    suspend fun grant(gateway: ShellGateway, capability: Capability, pkg: String): Boolean {
        val privilege = privilegeOf(capability) ?: return false
        return when (BuiltinPrivilegeRunner(gateway).grant(privilege, pkg, serviceClass(privilege))) {
            is BuiltinPrivilegeRunner.Outcome.Granted, is BuiltinPrivilegeRunner.Outcome.AlreadyGranted -> true
            is BuiltinPrivilegeRunner.Outcome.Failed -> false
        }
    }

    /** 归墟控制台「内置特权」用的入口：授予并给一句人话结论。 */
    suspend fun grantNote(gateway: ShellGateway, privilege: BuiltinPrivilegeCommands.Privilege, pkg: String): String =
        when (val outcome = BuiltinPrivilegeRunner(gateway).grant(privilege, pkg, serviceClass(privilege))) {
            is BuiltinPrivilegeRunner.Outcome.Granted -> "${privilege.label}已授予（${outcome.how}）"
            is BuiltinPrivilegeRunner.Outcome.AlreadyGranted -> "${privilege.label}此前已经授予"
            is BuiltinPrivilegeRunner.Outcome.Failed -> "${privilege.label}没有授予成功：${outcome.reason}"
        }
}
