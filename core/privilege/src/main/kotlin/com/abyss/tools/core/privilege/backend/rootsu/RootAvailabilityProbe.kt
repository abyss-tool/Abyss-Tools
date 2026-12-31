package com.abyss.tools.core.privilege.backend.rootsu

/**
 * U10 · Root 后端探测内核（N-RTB-001 FR-009，P4 批次）——纯 JVM 判定逻辑。
 *
 * Android 侧事实采集（文件系统 / 包可见性）由宿主注入的 [RootProbeInputs] 承载
 * （`:app` 装配一处采集），本内核只做**保守判定**——对齐 `ProviderDetector` 纪律：
 * 探测异常一律 fail-closed 判不可用。
 *
 * **五面严格分离**（任务书 §5.2 / 六级模型红线）：找到 su ≠ 后端可被调用 ≠
 * 授权获批 ≠ 子进程取得 Root 身份 ≠ 操作执行成功——本类只裁决前两面：
 * [RootAvailability]（存在性）与预判可用性；授权与身份断言在
 * `RootSuBackend.requestAuthorization` / `verifyGrantedCapabilities`。
 */
object RootAvailabilityProbe {

    /**
     * root 管理器家族（探测到即展示；未识别 ≠ 不可用——FR-008 风险节）。
     *
     * F-6（P11-C，P11-A 官方取证修正）：[SUI] 是 **Magisk 模块形态**——官方
     * README 明示「不安装管理器应用」，不存在可被 PackageManager 探测的
     * applicationId（`rikka.sui` 是 API Java 包名、`io.github.vvb2060.sui`
     * 是历史误记——两者均非 App 包名）。故 [packageName] 为 null（不参与
     * installedPackages 判定）；Sui 通道在位与否的唯一检测机制是 Shizuku
     * binder 的 `Sui.init()` / `Sui.isSui()`（`ShizukuMonitor.ensureInit` 已
     * 正确接线），与包名探测无关。
     */
    enum class RootManagerFamily(
        val displayName: String,
        /** 管理器 applicationId（PackageManager 可见性探测用）；null = 模块形态，不可经 PackageManager 探测。 */
        val packageName: String?,
    ) {
        MAGISK("Magisk", "com.topjohnwu.magisk"),
        KERNELSU("KernelSU", "me.weishu.kernelsu"),
        APATCH("APatch", "me.bmax.apatch"),

        /** 模块形态（无管理器 App）：包探测恒 miss 是**语义正确**，非探测失败。 */
        SUI("Sui", null),
        ;
    }

    /**
     * 探测输入（宿主采集；各维 null = 采集失败——fail-closed 判不可用）。
     *
     * @param suPath `which su` / PATH 枚举得到的 su 二进制路径（null = 未找到）。
     * @param installedPackages 已安装 root 管理器包名（`<queries>` 声明后包可见性探测）。
     */
    data class RootProbeInputs(
        val suPath: String?,
        val installedPackages: Set<String>,
    )

    /** 探测结论：存在性 + 家族（展示用）+ 可用性预判。 */
    data class RootAvailability(
        /** su 二进制存在（仅存在性——绝不等于已取得 Root）。 */
        val suPresent: Boolean,
        val suPath: String?,
        /** 识别到的管理器家族（空 = 未识别——管理器未识别 ≠ 不可用，可手动尝试）。 */
        val detectedFamilies: List<RootManagerFamily>,
        /**
         * 预判可进入授权流（su 存在 ∧ 家族已知 / 或保守允许尝试）。
         * **预判 ≠ 授权成功 ≠ Root 身份**——授权由 su 弹窗裁决，身份由断言裁决。
         */
        val probeUsable: Boolean,
    )

    /** 判定：su 存在性 + 家族识别 + 授权流预判（全部保守）。 */
    fun evaluate(inputs: RootProbeInputs): RootAvailability {
        // F-6：模块形态家族（packageName=null）不参与 installedPackages 判定——
        // Sui 的检测唯一走 Shizuku binder 的 Sui.init()/isSui()，包名探测语义错误。
        val families = RootManagerFamily.entries.filter { family ->
            family.packageName != null && family.packageName in inputs.installedPackages
        }
        val suPresent = !inputs.suPath.isNullOrBlank()
        // 家族未识别但 su 在：仍允许尝试（授权结果由管理器弹窗裁决——探测保守但不阻断）
        return RootAvailability(
            suPresent = suPresent,
            suPath = inputs.suPath?.takeIf { it.isNotBlank() },
            detectedFamilies = families,
            probeUsable = suPresent,
        )
    }
}
