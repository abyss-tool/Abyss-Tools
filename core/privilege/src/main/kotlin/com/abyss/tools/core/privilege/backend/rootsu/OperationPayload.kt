package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.NexusStartSpec

/**
 * P11-C · F-4 · 引擎执行载荷（封闭 sealed——载荷无法夹带任意命令串）。
 *
 * [PrivilegeExecutionEngine] 的操作白名单（[RootOperation]）承载**固定命令
 * 常量**（SEC-003 注入面 = 空）；`nexus-daemon-start` 的启动命令含运行时
 * 参数（本 APK 路径、环境差异），以**结构化数据类**（[NexusStartSpec]，P8
 * 既有纯 JVM 已单测）承载——执行串由 `NexusStartSpec.shellCommand()` 经
 * POSIX 单引号包裹派生，任何调用方都无法在载荷里夹带自由命令文本。
 *
 * 载荷唯一构造入口 = 宿主装配层（`:app` `NexusStarter.buildStartSpec` →
 * `NexusStartSpec.fromEnv`，APK 路径单源 = `packageCodePath`）；引擎对
 * 载荷做操作匹配 + 环境合规**前置校验**（fail-closed，坏 spec 进不了闭环）。
 */
sealed interface OperationPayload {

    /** `nexus-daemon-start` 的启动载荷（[NexusStartSpec]——含 bootEnv 合规事实）。 */
    data class NexusDaemonStart(val spec: NexusStartSpec) : OperationPayload

    companion object {

        /**
         * F-4 前置校验（ADR-020 D-5 starter 红线的正确展开——「审查轮 M1」
         * 修正谓词）：`isCompliant` 本身已内含 `preserved ⊇ {BOOTCLASSPATH} ∧
         * removed ⊆ {CLASSPATH}`；显式复检只多钉两条合法边界：
         * `preserved ⊆ {BOOTCLASSPATH, DEX2OATBOOTCLASSPATH}`（进程环境含
         * DEX2OATBOOTCLASSPATH 时保留它是**合法**变体）与
         * `removed ⊆ {CLASSPATH}`（CLASSPATH 未设置时 removed=∅ 合法）。
         */
        fun validateNexusDaemonSpec(spec: NexusStartSpec): Boolean =
            spec.bootEnv.isCompliant &&
                spec.bootEnv.preserved.all { it == BootEnv.BOOTCLASSPATH || it == BootEnv.DEX2OAT_BOOTCLASSPATH } &&
                spec.bootEnv.removed.all { it == BootEnv.CLASSPATH }
    }
}

/**
 * P11-C · F-4 · 载荷执行器（引擎私有装配注入——引擎是唯一调用方）。
 *
 * 职责：在授权闭环内（身份断言 ≥ 操作 minElevation 之后、终态会话落账之前）
 * 提交载荷命令（归墟 daemon 启动 = `RootShellGateway.spawn`，su 单落点）。
 * 纪律：**不进 ServiceRegistry、无 getter、不经 UI 可达**；未接线（null）
 * 而请求带载荷 → 引擎 fail-closed 拒绝（绝不静默跳过）。
 */
fun interface OperationPayloadExecutor {
    /** 提交载荷（Result.failure = 提交失败——引擎如实落 OPERATION_EXECUTION_FAILED）。 */
    suspend fun execute(payload: OperationPayload): Result<Unit>
}

/**
 * P11-D（F-4 NOTE-1）· apkPath 等值断言的宿主事实源——装配层注入「本包代码路径」
 * （Android 侧 = `Context.getPackageCodePath()`，系统提供、单源）。引擎对
 * `NexusDaemonStart` 载荷的 `apkPath` 做等值断言：**类路径必须恰好是本 APK**
 * （安全不变量：root 身份启动的 app_process 不得加载任何非本包代码——否则
 * 构成以 root 执行任意代码的通道）。未接线（null）而请求带载荷 → fail-closed 拒绝。
 */
fun interface ApkPathPolicy {
    /** 本包代码路径（null = 宿主不可得——引擎按不合规拒绝，不猜）。 */
    fun expectedApkPath(): String?
}

/**
 * P11-D（F-4 NOTE-1）· 路径一致性纯函数（零 I/O）。
 *
 * 规范化规则（只做字符串层规范化，**不触碰文件系统**）：
 *  - 必须是绝对路径（以 `/` 开头）、非空；
 *  - 折叠连续 `/`、丢弃空段与 `.` 段、忽略末尾 `/`（`/a//b/` ≡ `/a/b`）——
 *    避免合法路径因表达差异被误拒；
 *  - **任一 `..` 段直接判非法**（不做解析折叠——路径穿越不是「等价表达」）；
 *  - 不解析符号链接：不变量是「与系统报告的本包路径逐段相同」——若系统报告的
 *    路径本身经符号链接，两边同源同串，等值仍成立；攻击者无法在不控制
 *    `packageCodePath` 的前提下让两边同串（而控制它即等于已控制本 App）。
 */
object ApkPathInvariant {

    /** 等值检查结论（sealed——调用方穷尽处理，无布尔兜底）。 */
    sealed interface Check {
        /** 规范化后逐段相同。 */
        data object Match : Check

        /** 两路径均合法但不相等（可能发生路径混淆——拒绝）。 */
        data class Mismatch(val expected: String, val actual: String) : Check

        /** 载荷路径非法（相对 / 空 / 含 `..` / 非法字符）。 */
        data class IllegalActual(val reason: String) : Check

        /** 宿主期望路径非法（装配事实不可信——拒绝，不猜）。 */
        data class IllegalExpected(val reason: String) : Check
    }

    /** 规范化：返回以 `/` 分隔的段列表；非法返回 null。 */
    fun normalize(path: String): List<String>? {
        if (path.isBlank() || !path.startsWith("/")) return null
        val segments = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty()) return null
        if (segments.any { it == ".." } ) return null
        return segments
    }

    private fun redact(path: String): String =
        path.filter { !it.isISOControl() }.take(64)

    fun check(expected: String, actual: String): Check {
        val e = normalize(expected) ?: return Check.IllegalExpected("宿主包代码路径非法（须为绝对路径且不含 ..）：<redacted>")
        val a = normalize(actual) ?: return Check.IllegalActual("载荷 apkPath 非法（须为绝对路径、不含 ..、非空）")
        // 拒绝详情进会话 / 诊断日志：剥离控制字符并截断（载荷路径为进程内输入，仍不冒险）
        return if (e == a) Check.Match else Check.Mismatch(
            expected = redact(e.joinToString("/", prefix = "/")),
            actual = redact(a.joinToString("/", prefix = "/")),
        )
    }
}
