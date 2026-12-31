package com.abyss.tools.core.privilege.backend.rootsu

/**
 * U10 · Root 执行通道契约（N-RTB-001 FR-010/011，P4 批次）。
 *
 * `:core:privilege` 纯 JVM 侧只见本接口与本结果类型（`:core:shell` 是
 * Android 库模块——纯 JVM 边界不允许依赖；Android 真实通道 = `:app` 装配的
 * `RootShellGateway` 适配映射为 [RootShellOutcome]）。**注入式接口让后端
 * 全场景可 Mock 单测**（任务书 §10.2：授权拒绝 / 身份失败 / 进程崩溃 /
 * 超时 / 部分输出 / 退出码异常——全部不经真机覆盖）。
 *
 * 命令面纪律（任务书 §5.3 / SEC-003）：调用方只允许传 [RootOperation]
 * 注册表内的固定命令常量——本通道不校验命令内容（纯传输层），约束由
 * `RootSuBackend` 的操作面保证（不暴露任意命令入口给 UI / 外部调用者）。
 */
fun interface RootExecChannel {

    /**
     * 执行单条固定命令（`su -c <command>`）。
     * 失败收敛：su 不可用 / 通道异常 → Result.failure（人话）；
     * 授权拒绝 / 非零退出 → Result.success（退出码如实——拒绝是授权事实）。
     */
    suspend fun exec(command: String, timeoutMs: Long): Result<RootShellOutcome>
}

/**
 * 单次执行读回（:core:privilege 自有口径——与 `:core:shell` 的 ShellResult
 * 语义镜像、字段最小化：只保留身份断言所需事实）。
 *
 * [exitZero] 隐含「非超时 ∧ 退出码零」（超时 ≠ 成功——fail-closed 纪律）。
 */
data class RootShellOutcome(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    /** 硬超时触发（看门狗强杀——此时退出码不可信）。 */
    val timedOut: Boolean,
) {
    /** 退出码零且未超时（五态口径里的「退出码零」——仍 ≠ 目标已验证）。 */
    val exitZero: Boolean get() = !timedOut && exitCode == 0
}

/** 断言读回解析（uid / SELinux 域 / CapEff——ElevationJudge 的输入构造器）。 */
object IdentityReadbackParser {

    /**
     * `su -c id` 输出 → uid（如 `uid=0(root) gid=0(root)`）。
     * 不可解析 → null（fail-closed——绝不上猜身份）。
     */
    fun parseUid(stdout: String): Int? {
        val m = Regex("""\buid=(\d+)""").find(stdout.trim()) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    /**
     * `su -c 'id -Z'` / `cat /proc/self/attr/current` 输出 → SELinux 域
     * （如 `u:r:magisk:s0`；mls/categories 形态如 `u:r:kernelsu:s0:c123,c456`）。
     * 空白 / 多行 / 非域形态 → null（不猜）。
     */
    fun parseSelinuxDomain(stdout: String): String? {
        val t = stdout.trim().lineSequence().firstOrNull { it.isNotBlank() } ?: return null
        return t.takeIf { DOMAIN_RE.matches(it) }
    }

    private val DOMAIN_RE = Regex("""^u:r:[a-z_0-9]+:s\d+(?::c\d+(?:,c\d+)*)?$""")

    /**
     * `su -c 'grep CapEff /proc/self/status'` 输出 → 能力位集合
     * （十六进制位掩码 → CAP_* 名单）。不可解析 → null。
     */
    fun parseCapEff(stdout: String, knownCaps: Set<String>): Set<String>? {
        val m = Regex("""CapEff:\s*([0-9a-fA-F]+)""").find(stdout) ?: return null
        val bits = m.groupValues[1].toULongOrNull(16) ?: return null
        // 位掩码 → 已知能力名（未知位如实丢弃——FULL 判定只认「声明 ∧ 读回」交集）
        val present = mutableSetOf<String>()
        for (cap in knownCaps) {
            val bit = CAP_BIT[cap] ?: continue
            if (bits and bit == bit) present += cap
        }
        return present
    }

    /** P4 断言核对的能力位（保守常量表——Android 通用 root 位；真机核验 UNTESTED）。 */
    val KNOWN_CAPS: Map<String, ULong> = mapOf(
        "CAP_CHOWN" to (1uL shl 0),
        "CAP_DAC_OVERRIDE" to (1uL shl 1),
        "CAP_DAC_READ_SEARCH" to (1uL shl 2),
        "CAP_FOWNER" to (1uL shl 3),
        "CAP_FSETID" to (1uL shl 4),
        "CAP_KILL" to (1uL shl 5),
        "CAP_SETGID" to (1uL shl 6),
        "CAP_SETUID" to (1uL shl 7),
        "CAP_SETPCAP" to (1uL shl 8),
        "CAP_NET_BIND_SERVICE" to (1uL shl 10),
        "CAP_NET_RAW" to (1uL shl 13),
        "CAP_SYS_BOOT" to (1uL shl 22),
        "CAP_SYS_MODULE" to (1uL shl 16),
        "CAP_SYS_TIME" to (1uL shl 25),
        "CAP_SYS_ADMIN" to (1uL shl 21),
        "CAP_MKNOD" to (1uL shl 27),
    )

    private val CAP_BIT: Map<String, ULong> = KNOWN_CAPS
}
