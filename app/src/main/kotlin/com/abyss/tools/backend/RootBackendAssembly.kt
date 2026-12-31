package com.abyss.tools.backend

import android.content.Context
import com.abyss.tools.core.device.compose.DeviceDigest
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe
import com.abyss.tools.core.privilege.backend.rootsu.RootExecChannel
import com.abyss.tools.core.privilege.backend.rootsu.RootShellOutcome
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.shell.RootShellGateway
import java.io.File

/**
 * U10 · Android 侧 Root 后端装配（N-RTB-001 FR-009/010，P4 批次）。
 *
 * 一处完成：su 定位（PATH 枚举 + 管理器包可见性）→ 探测输入 → [RootSuBackend]
 * 构造。探测异常一律保守（fail-closed，仿 ProviderDetector 纪律）。
 */
object RootBackendAssembly {

    /** su 存在性（PATH 枚举——只读探测；找不到返回 null）。 */
    fun locateSuPath(): String? = runCatching { // 理由：文件系统探测异常按未找到处理（fail-closed 不猜可用）
        val pathEnv = System.getenv("PATH") ?: return null
        for (dir in pathEnv.split(File.pathSeparator)) {
            if (dir.isBlank()) continue
            val f = File(dir, "su")
            if (f.isFile && f.canExecute()) return f.absolutePath
        }
        null
    }.getOrNull() // 理由：同上——探测异常的落点就是「未找到 su」这一事实

    /**
     * 已安装 root 管理器家族（`<queries>` 声明后的包可见性探测；
     * 探测异常返回空集——管理器未识别 ≠ 不可用，展示层如实标注）。
     * F-6（P11-C）：模块形态家族（packageName=null，如 Sui）不参与包可见性
     * 探测——不存在可探测的管理器 App，其通道检测唯一走 `Sui.init()`。
     */
    fun installedManagerPackages(context: Context): Set<String> = runCatching { // 理由：包可见性探测失败按空集（未识别≠不可用）
        val pm = context.packageManager
        RootAvailabilityProbe.RootManagerFamily.entries.mapNotNull { family ->
            val pkg = family.packageName ?: return@mapNotNull null // F-6：模块形态（无管理器 App）——不可经 PackageManager 探测
            pm.getPackageInfo(pkg, 0)
            pkg
        }.toSet()
    }.getOrDefault(emptySet())

    /** 探测输入快照（供 RootSuBackend.availability 读取）。 */
    fun probeInputs(context: Context): RootAvailabilityProbe.RootProbeInputs =
        RootAvailabilityProbe.RootProbeInputs(
            suPath = locateSuPath(),
            installedPackages = installedManagerPackages(context),
        )
}

/**
 * RootExecChannel 的 Android 装配（RootShellGateway → 纯 JVM 结果类型映射；
 * 纯传输委托——`:core:privilege` 不依赖 Android 库 `:core:shell` 的边界胶水）。
 */
class GatewayRootExecChannel(private val gateway: RootShellGateway) : RootExecChannel {
    override suspend fun exec(command: String, timeoutMs: Long): Result<RootShellOutcome> =
        gateway.exec(command, timeoutMs).mapCatching { r ->
            RootShellOutcome(
                exitCode = r.exitCode,
                stdout = r.stdout,
                stderr = r.stderr,
                timedOut = r.timedOut,
            )
        }
}

/** ROOT_SU 后端构造（:app 装配入口——探测事实注入）。 */
fun createRootSuBackend(context: Context): RootSuBackend {
    val gateway = RootShellGateway()
    return RootSuBackend(
        channel = GatewayRootExecChannel(gateway),
        availability = {
            RootAvailabilityProbe.evaluate(RootBackendAssembly.probeInputs(context))
        },
    )
}

/** 设备摘要便捷（AdaptationRecord / 执行会话引用——前 8 位展示口径）。 */
fun deviceDigestOf(profile: DeviceProfile): String = DeviceDigest.of(profile)
