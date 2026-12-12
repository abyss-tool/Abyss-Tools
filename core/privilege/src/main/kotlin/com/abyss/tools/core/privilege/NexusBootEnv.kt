package com.abyss.tools.core.privilege

/**
 * 启动器环境继承（N-NXS-003 §3.1 / ADR-020 D-5）。
 *
 * 红线：`app_process` 启动 ART 要求 `BOOTCLASSPATH` 非空。ShizuPosed 的公开
 * 实测记录显示清空会触发 `BOOTCLASSPATH must not empty` SIGABRT。因此本模块
 * 只允许 **保留 BOOTCLASSPATH、unset CLASSPATH**；差异集合必须 ⊆ {CLASSPATH}。
 */
data class BootEnv(
    val preserved: Set<String>,
    val removed: Set<String>,
    val source: BootEnvSource,
    val dex2oatSynced: Boolean = false,
) {
    /** 是否符合 starter 红线（V-010 / V-017 的断言对象）。 */
    val isCompliant: Boolean
        get() = preserved.containsAll(REQUIRED_PRESERVED) && removed.all { it in EXPECTED_REMOVED }

    companion object {
        const val BOOTCLASSPATH = "BOOTCLASSPATH"
        const val CLASSPATH = "CLASSPATH"
        const val DEX2OAT_BOOTCLASSPATH = "DEX2OATBOOTCLASSPATH"

        /** 允许被移除的环境变量：只有 CLASSPATH。 */
        val EXPECTED_REMOVED: Set<String> = setOf(CLASSPATH)

        /** 必须被保留的环境变量。 */
        val REQUIRED_PRESERVED: Set<String> = setOf(BOOTCLASSPATH)
    }
}

/** BOOTCLASSPATH 的来源：进程继承，或 .pb 回退解析。 */
enum class BootEnvSource {
    INHERITED,
    PROTOBUF_FALLBACK,
}

/** 环境解析结果：成功，或 EnvMissing（拒绝启动，绝不带空值硬启）。 */
sealed interface BootEnvResult {
    data class Resolved(val env: BootEnv) : BootEnvResult

    data class EnvMissing(val reason: String) : BootEnvResult
}

/**
 * 环境解析器（纯函数，输入显式）。
 *
 * @param bootClasspath 当前进程的 BOOTCLASSPATH（null = 未设置）。
 * @param classpath 当前进程的 CLASSPATH（null = 未设置；空串视为已设置）。
 * @param dex2oatBootClasspath 当前进程的 DEX2OATBOOTCLASSPATH（可空）。
 * @param protobufFallback 仅当 BOOTCLASSPATH 缺失时调用，返回 .pb 解析出的
 *        boot classpath；失败返回 null（→ EnvMissing）。
 */
object BootEnvResolver {

    fun resolve(
        bootClasspath: String?,
        classpath: String?,
        dex2oatBootClasspath: String?,
        protobufFallback: () -> String?,
    ): BootEnvResult {
        val preserved = LinkedHashSet<String>()
        var source = BootEnvSource.INHERITED
        var dex2oatSynced = false

        if (bootClasspath.isNullOrBlank()) {
            // 无 shell classpath 时才解析 /apex/.../bootclasspath.pb 与
            // /system/etc/classpaths/bootclasspath.pb；解析失败即拒绝启动。
            val fallback = runCatching { protobufFallback() }.getOrNull()
            if (fallback.isNullOrBlank()) {
                return BootEnvResult.EnvMissing("BOOTCLASSPATH 缺失且 .pb 回退解析失败")
            }
            source = BootEnvSource.PROTOBUF_FALLBACK
            preserved += BootEnv.BOOTCLASSPATH
            dex2oatSynced = true
        } else {
            preserved += BootEnv.BOOTCLASSPATH
        }

        if (!dex2oatBootClasspath.isNullOrBlank()) {
            preserved += BootEnv.DEX2OAT_BOOTCLASSPATH
        }

        // 只 unset CLASSPATH：已设置（含空串）才计入 removed；未设置则差异为空集。
        val removed = if (classpath != null) setOf(BootEnv.CLASSPATH) else emptySet()

        return BootEnvResult.Resolved(
            BootEnv(
                preserved = preserved,
                removed = removed,
                source = source,
                dex2oatSynced = dex2oatSynced,
            ),
        )
    }
}
