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

    /**
     * 供电脑路线展示的 ADB 激活命令：`adb shell` 包住同一份设备端启动脚本（[wirelessStartShell]），
     * 在电脑终端执行后立即返回，常驻服务留在设备上继续运行。引号按 shell 规则内嵌。
     */
    fun adbCommand(apkPath: String): String {
        val script = wirelessStartShell(commandSpec(apkPath))
        return "adb shell '" + script.replace("'", "'\\''") + "'"
    }

    /**
     * 设备端启动脚本（无线与电脑两条 ADB 路线共用）：把常驻服务放进独立会话后**立即返回**。
     *
     * 与 [com.abyss.tools.core.privilege.NexusStartSpec.adbCommand]（`adb shell` + 前台 app_process）不同：
     * 无线路线已在设备 shell 会话内，直接跑 app_process（历史版本误带 `adb shell` 前缀，设备端找不到
     * 本机 adb 客户端——M7 审查修复项）；电脑路线此前展示的是前台形态，终端会被常驻服务一直占住。
     *
     * adb shell 会话要等「所有持有会话输出管道的进程」退出才结束。mksh 做重定向时会把原描述符
     * 另存一份（close-on-exec，但只要 shell 还在等子进程就一直持有），所以任何「等常驻服务退出」的
     * shell 都不能是带重定向的子壳——`( … ) >/dev/null &` 形态在模拟器矩阵上让会话挂到客户端超时。
     * 这里由顶层 shell 直接派生后台作业：重定向只落在后台作业上（setsid / nohup 随即 exec，
     * 另存的副本随之关闭），顶层 shell 不等待、立即退出。
     */
    fun wirelessStartShell(spec: NexusStartSpec): String {
        val start = spec.shellCommand().replace("'", "'\\''")
        val job = "sh -c '$start' </dev/null >/dev/null 2>&1 &"
        // 分支体内以换行分隔（`&` 后面直接跟 `;` 是语法错误）
        return "if command -v setsid >/dev/null 2>&1; then\n  setsid $job\nelse\n  nohup $job\nfi"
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
