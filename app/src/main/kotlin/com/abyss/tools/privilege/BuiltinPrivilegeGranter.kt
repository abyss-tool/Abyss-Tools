package com.abyss.tools.privilege

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.shell.BuiltinPrivilegeCommands
import com.abyss.tools.core.shell.BuiltinPrivilegeRunner
import com.abyss.tools.core.shell.ShellGateway

/**
 * 「去授权」的快捷路径：有 shell 通道（Shizuku / 归墟 / ADB）时，能经 shell 授予的权限就地
 * 授予并读回确认，用户不必再去系统设置里找开关；不成就返回 false，由调用方照旧把用户送到
 * 系统设置页。授予过程的真实输出都在执行输出小窗里。
 */
object BuiltinPrivilegeGranter {

    /** 这项能力对应的内置特权与服务组件；不能经 shell 授予的能力返回 null。 */
    fun target(capability: Capability): Pair<BuiltinPrivilegeCommands.Privilege, String?>? = when (capability) {
        Capability.OVERLAY -> BuiltinPrivilegeCommands.Privilege.OVERLAY to null
        Capability.INSTALL_UNKNOWN -> BuiltinPrivilegeCommands.Privilege.INSTALL_UNKNOWN to null
        Capability.ACCESSIBILITY ->
            BuiltinPrivilegeCommands.Privilege.ACCESSIBILITY to AbyssAccessibilityService::class.java.name
        else -> null
    }

    fun isGrantable(capability: Capability): Boolean = target(capability) != null

    /** 授予并读回；通道不可用、系统拒绝或读回不一致都返回 false。 */
    suspend fun grant(gateway: ShellGateway, capability: Capability, pkg: String): Boolean {
        val (privilege, serviceClass) = target(capability) ?: return false
        return when (BuiltinPrivilegeRunner(gateway).grant(privilege, pkg, serviceClass)) {
            is BuiltinPrivilegeRunner.Outcome.Granted, is BuiltinPrivilegeRunner.Outcome.AlreadyGranted -> true
            is BuiltinPrivilegeRunner.Outcome.Failed -> false
        }
    }
}
