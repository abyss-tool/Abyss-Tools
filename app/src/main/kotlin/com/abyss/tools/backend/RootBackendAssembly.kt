package com.abyss.tools.backend

import android.content.Context
import com.abyss.tools.core.device.compose.DeviceDigest
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe
import com.abyss.tools.core.privilege.backend.rootsu.RootExecChannel
import com.abyss.tools.core.privilege.backend.rootsu.RootShellOutcome
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.shell.RootShellGateway
import com.abyss.tools.core.shell.SuLocator

/**
 * U10 · Android 侧 Root 后端装配（N-RTB-001 FR-009/010，P4 批次）。
 *
 * 一处完成：su 定位（PATH 枚举 + 管理器包可见性）→ 探测输入 → [RootSuBackend]
 * 构造。探测异常一律保守（fail-closed，仿 ProviderDetector 纪律）。
 */
object RootBackendAssembly {

    /**
     * su 存在性（PATH 枚举——只读探测；找不到返回 null）。
     * F-5（P11-C）：唯一实现收敛至 `:core:shell` `SuLocator`——本装配（探测面）
     * 与 `RootShellGateway`（执行面）同源，消除双实现行为漂移。
     */
    fun locateSuPath(): String? = SuLocator.locate()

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

/**
 * ROOT_SU 后端构造（:app 装配入口——探测事实注入）。
 * P11-C（F-4）：[gateway] 由宿主装配处创建并传入（同一实例既作后端内部通道、
 * 又作引擎载荷执行器底层——不存在第二套 su 路径）。
 */
fun createRootSuBackend(context: Context, gateway: RootShellGateway): RootSuBackend =
    RootSuBackend(
        channel = GatewayRootExecChannel(gateway),
        availability = {
            RootAvailabilityProbe.evaluate(RootBackendAssembly.probeInputs(context))
        },
    )

/** 设备摘要便捷（AdaptationRecord / 执行会话引用——前 8 位展示口径）。 */
fun deviceDigestOf(profile: DeviceProfile): String = DeviceDigest.of(profile)
