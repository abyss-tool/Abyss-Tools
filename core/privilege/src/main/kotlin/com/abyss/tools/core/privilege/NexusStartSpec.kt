package com.abyss.tools.core.privilege

/**
 * `app_process` 启动规格（纯 Kotlin，可单测）。
 *
 * 命令形态与 ADR-020 D-5 红线一致：
 *  - 保留 `BOOTCLASSPATH`（不传 `-Xbootclasspath`，不 unset）；
 *  - 通过 `env -u CLASSPATH` 只 unset `CLASSPATH`；
 *  - `-Djava.class.path=<本 APK>` 指向自身 APK；
 *  - `--nice-name=abyss_nexusd` 与 Android 侧 `NexusMain` 对齐。
 *
 * P11-D（F-4 NOTE-3）：`su -c` 包装方法已删除——Root 激活路径唯一经引擎授权点
 * （`PrivilegeExecutionEngine` → 封闭载荷 → `RootShellGateway.spawn`，su 单落点
 * 由 I-13 门禁钉死）；本类不再提供任何 su 命令渲染面。
 */
data class NexusStartSpec(
    val apkPath: String,
    val bootEnv: BootEnv,
    val mainClass: String = DEFAULT_MAIN_CLASS,
    val niceName: String = DEFAULT_NICE_NAME,
) {
    init {
        require(apkPath.isNotBlank()) { "apkPath 不能为空" }
        require(mainClass.isNotBlank()) { "mainClass 不能为空" }
        require(niceName.isNotBlank()) { "niceName 不能为空" }
    }

    /** `app_process` 的参数序列（不含 env 前缀）。 */
    fun appProcessTokens(): List<String> = listOf(
        APP_PROCESS,
        "-Djava.class.path=$apkPath",
        "/system/bin",
        "--nice-name=$niceName",
        mainClass,
    )

    /** 完整 shell 命令（仅 unset CLASSPATH，保留 BOOTCLASSPATH）。 */
    fun shellCommand(): String =
        "env -u ${BootEnv.CLASSPATH} ${appProcessTokens().joinToString(" ") { shellQuote(it) }}"

    /** `adb shell` 包装（无线调试 / 电脑 ADB 激活路径）。 */
    fun adbCommand(): String = "adb shell ${shellQuote(shellCommand())}"

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    companion object {
        const val APP_PROCESS = "/system/bin/app_process"
        const val DEFAULT_MAIN_CLASS = "com.abyss.tools.nexus.NexusMain"
        const val DEFAULT_NICE_NAME = "abyss_nexusd"

        /**
         * 从当前环境解析规格；BOOTCLASSPATH 缺失且回退失败时返回 failure
         * （由 Android 侧转成人话 EnvMissing，绝不带空值硬启）。
         */
        fun fromEnv(
            apkPath: String,
            env: Map<String, String>,
            protobufFallback: () -> String? = { null },
        ): Result<NexusStartSpec> {
            val result = BootEnvResolver.resolve(
                bootClasspath = env[BootEnv.BOOTCLASSPATH],
                classpath = env[BootEnv.CLASSPATH],
                dex2oatBootClasspath = env[BootEnv.DEX2OAT_BOOTCLASSPATH],
                protobufFallback = protobufFallback,
            )
            return when (result) {
                is BootEnvResult.Resolved -> {
                    if (!result.env.isCompliant) {
                        Result.failure(IllegalStateException("BOOTCLASSPATH 环境不合规"))
                    } else {
                        Result.success(NexusStartSpec(apkPath = apkPath, bootEnv = result.env))
                    }
                }

                is BootEnvResult.EnvMissing -> {
                    Result.failure(IllegalStateException(result.reason))
                }
            }
        }
    }
}
