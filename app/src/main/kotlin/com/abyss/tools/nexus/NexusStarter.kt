package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.BootEnvSource
import com.abyss.tools.core.privilege.NexusStartSpec

/**
 * 归墟启动器（Android 侧，N-NXS-003；P11-C · F-4 收口后形态）。
 *
 * **本类不再执行任何 su 调用**（修复前直接 `Runtime.exec("su -c …")` 属
 * 授权链旁路——F-4 收口）。现役职责只剩三件纯函数：
 *  - [buildStartSpec]：组装启动规格（`NexusStartSpec.fromEnv`——环境缺失
 *    或 BOOTCLASSPATH 不合规时 failure，绝不带坏值硬启）；
 *  - [adbCommand]：供无线调试 / 电脑 ADB / 浏览器 / OTG 通道展示的激活
 *    命令（用户自行执行——不进 App 权限闭环，by design）；
 *  - 环境事实与 Binder 探测语义的注释锚。
 *
 * 执行路径（唯一）：`PrivilegeExecutionEngine` 16 相位闭环（资格门 → 用户
 * 确认 → su 管理器授权 → 身份断言 ≥ ROOT_UID → `RootShellGateway.spawn`
 * 提交 → 会话 + 审计）；启动是否成功由 `NexusRuntimeMonitor` 的 Binder
 * 探测裁决，无「假成功」。
 */
object NexusStarter {

    /** 供 UI 展示的 ADB 激活命令（仅 unset CLASSPATH，保留 BOOTCLASSPATH）。 */
    fun adbCommand(apkPath: String): String = commandSpec(apkPath).adbCommand()

    /**
     * 组装启动规格（纯函数——不执行）：宿主环境不合规（BOOTCLASSPATH 缺失
     * 且无 .pb 回退 / 差异越界）时 Result.failure，由调用方转人话 EnvMissing。
     */
    fun buildStartSpec(apkPath: String): Result<NexusStartSpec> =
        NexusStartSpec.fromEnv(apkPath = apkPath, env = System.getenv())

    private fun commandSpec(apkPath: String): NexusStartSpec = NexusStartSpec(
        apkPath = apkPath,
        bootEnv = BootEnv(
            preserved = setOf(BootEnv.BOOTCLASSPATH),
            removed = setOf(BootEnv.CLASSPATH),
            source = BootEnvSource.INHERITED,
        ),
    )
}
