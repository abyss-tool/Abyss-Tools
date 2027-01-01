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
     * 无线路线的启动命令：设备端经 adbd shell **直接执行** app_process。
     *
     * 与 [adbCommand]（电脑路线——`adb shell` 前缀是给电脑上的 adb 客户端用的）不同：
     * 无线路线已在设备 shell 会话内，直接跑 [NexusStartSpec.shellCommand]；
     * 历史版本误用 [adbCommand] 导致设备端去找并不存在的本机 adb 客户端（M7 审查修复项）。
     * 外层 setsid / nohup 保证无线连接断开后常驻服务继续运行；引号按 shell 规则内嵌。
     */
    fun wirelessStartShell(spec: NexusStartSpec): String {
        val start = spec.shellCommand().replace("'", "'\\''")
        // 外层子括号也必须重定向：否则它仍持有 adb shell 会话的输出管道，会话要等常驻服务退出
        // 才结束，客户端只能等到超时（模拟器矩阵实证）。整组都指向 /dev/null 后，shell 立即返回。
        return "(setsid sh -c '$start' </dev/null >/dev/null 2>&1 || nohup sh -c '$start' </dev/null >/dev/null 2>&1) </dev/null >/dev/null 2>&1 &"
    }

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
