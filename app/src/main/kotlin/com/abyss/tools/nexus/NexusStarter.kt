package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.BootEnvSource
import com.abyss.tools.core.privilege.NexusPhase
import com.abyss.tools.core.privilege.NexusStartSpec

/**
 * 归墟启动器（Android 侧，N-NXS-003）。
 *
 *  - `start` 走 Root（`su -c`）路径；失败不猜成功，返回 `Failed` + 人话 + ADB 备选命令；
 *  - 启动是否成功由 `NexusRuntimeMonitor` 的 Binder 探测裁决，本类不做「假成功」；
 *  - `adbCommand` 供无线调试 / 电脑 ADB / OTG 激活路径展示（用户自行执行）。
 */
object NexusStarter {

    data class StartAttempt(
        val phase: NexusPhase,
        val note: String,
        val adbCommand: String,
    )

    /** 供 UI 展示的 ADB 激活命令（仅 unset CLASSPATH，保留 BOOTCLASSPATH）。 */
    fun adbCommand(apkPath: String): String = commandSpec(apkPath).adbCommand()

    /** Root 激活：提交 `su -c env -u CLASSPATH app_process ...`。 */
    fun start(apkPath: String): StartAttempt {
        val fallbackCommand = adbCommand(apkPath)
        val spec = NexusStartSpec.fromEnv(apkPath = apkPath, env = System.getenv())
        return spec.fold(
            onFailure = {
                StartAttempt(
                    phase = NexusPhase.EnvMissing,
                    note = "环境缺失，拒绝启动：${it.message}",
                    adbCommand = fallbackCommand,
                )
            },
            onSuccess = { startSpec ->
                try {
                    @Suppress("DEPRECATION")
                    Runtime.getRuntime().exec(
                        arrayOf("su", "-c", startSpec.shellCommand()),
                    )
                    // 不 waitFor：app_process 会阻塞保活，启动结果由 Binder 探测裁决。
                    StartAttempt(
                        phase = NexusPhase.Spawning,
                        note = "已提交 Root 启动；等待 Binder 发布",
                        adbCommand = fallbackCommand,
                    )
                } catch (e: Exception) {
                    StartAttempt(
                        phase = NexusPhase.Failed,
                        note = "Root 启动失败：${e.message ?: e.javaClass.simpleName}；请改用 ADB 命令",
                        adbCommand = fallbackCommand,
                    )
                }
            },
        )
    }

    private fun commandSpec(apkPath: String): NexusStartSpec = NexusStartSpec(
        apkPath = apkPath,
        bootEnv = BootEnv(
            preserved = setOf(BootEnv.BOOTCLASSPATH),
            removed = setOf(BootEnv.CLASSPATH),
            source = BootEnvSource.INHERITED,
        ),
    )
}
