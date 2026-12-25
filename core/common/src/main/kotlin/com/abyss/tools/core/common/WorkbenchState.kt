package com.abyss.tools.core.common

/**
 * 提权工作台派生态（N-PRW-001，v0.12.x）—— 纯 JVM、零 Android 依赖。
 *
 * 定位：把「提权感觉」做成可见的爬升引导台（设置 → 权限分区），但**只
 * 是展示层** —— 档位判定 / 放行公式 / 快照语义全部复用 ARC-011 单一
 * 事实源（[PrivilegeSnapshot] / [TierCalculator] / [ToolCatalog]），
 * 本文件不引入第二套判定，也不参与任何放行。
 *
 * 派生输入刻意收窄为四项（快照 / 工具目录 / Shizuku 运行态 / 变体安装态），
 * 后两项是快照里没有的通道事实（ARC-011：SHIZUKU_SHELL = 运行 ∧ 已授权，
 * 单凭能力集合区分不了 T1「已装未运行」与 T2「运行未授权」），由 app 壳
 * 从 ShizukuMonitor / ShizukuVariants 现取注入 —— 本文件保持可参数化单测。
 */
data class WorkbenchState(
    /** 当前档（TierCalculator.compute，展示标签）。 */
    val tier: PrivilegeTier,
    /** 阶梯上的下一档；已是最高档为 null。 */
    val nextTier: PrivilegeTier?,
    /** 到下一档的缺失能力（引导优先级序，去授权按钮取首项）；最高档为空表。 */
    val nextTierMissing: List<Capability>,
    /** 当前快照已解锁的工具数（allows 超集判定逐条计数，运行时计算不写死）。 */
    val unlockedTools: Int,
    /** 工具总数（= tools.size；README 文案数字不采信）。 */
    val totalTools: Int,
    /** 五项可操作能力（与权限中心同序）的三态行。 */
    val rows: List<WorkbenchCapabilityRow>,
    /** 三项系统事实能力（零操作按钮，折叠区只读展示）。 */
    val systemFacts: List<WorkbenchCapabilityRow>,
    /** Shizuku 通道四态（F7 T0–T3）。 */
    val shizukuStep: WorkbenchShizukuStep,
    /** 快照探测时间（新鲜度语义与首屏权限卡一致）。 */
    val probedAtEpochMs: Long,
) {
    companion object {

        /** 五项可操作能力，与权限中心 CENTER_CAPABILITIES 同序（授权频率从高到低）。 */
        val ACTION_CAPABILITIES: List<Capability> = listOf(
            Capability.SHIZUKU_SHELL,
            Capability.ACCESSIBILITY,
            Capability.DEVICE_ADMIN_ACTIVE,
            Capability.INSTALL_UNKNOWN,
            Capability.OVERLAY,
        )

        /** 系统事实 / 交叉验证项（ARC-011）：只读展示，不提供操作按钮。 */
        val FACT_CAPABILITIES: List<Capability> = listOf(
            Capability.SELF_BRANDING,
            Capability.APP_OBSERVE,
            Capability.DHIZUKU_ACTIVE,
        )

        /**
         * 纯函数派生：全部字段来自入参，无任何环境读取 —— 5 档 × 三态 ×
         * 计数单调性可参数化单测。
         */
        fun compute(
            snapshot: PrivilegeSnapshot,
            tools: List<ToolDef>,
            shizukuRunning: Boolean,
            shizukuInstalled: Boolean,
        ): WorkbenchState {
            val next = snapshot.toNextTier
            return WorkbenchState(
                tier = snapshot.tier,
                nextTier = next?.first,
                nextTierMissing = next?.second?.sortedBy { it.priority } ?: emptyList(),
                unlockedTools = tools.count { snapshot.allows(it.access.required) },
                totalTools = tools.size,
                rows = ACTION_CAPABILITIES.map { cap ->
                    WorkbenchCapabilityRow(cap, snapshot.has(cap), snapshot.reasons[cap])
                },
                systemFacts = FACT_CAPABILITIES.map { cap ->
                    WorkbenchCapabilityRow(cap, snapshot.has(cap), snapshot.reasons[cap])
                },
                shizukuStep = when {
                    // 能力位优先：已授权蕴含运行（ARC-011 SHIZUKU_SHELL 语义）。
                    snapshot.has(Capability.SHIZUKU_SHELL) -> WorkbenchShizukuStep.AUTHORIZED
                    shizukuRunning -> WorkbenchShizukuStep.RUNNING_NOT_AUTHORIZED
                    // ShizukuStatus.NotRunning 刻意不区分未装 / 未启动（对用户动作
                    // 一致）；T0/T1 靠变体安装态区分（ShizukuVariants 注册表探测）。
                    shizukuInstalled -> WorkbenchShizukuStep.INSTALLED_NOT_RUNNING
                    else -> WorkbenchShizukuStep.NOT_INSTALLED
                },
                probedAtEpochMs = snapshot.probedAtEpochMs,
            )
        }
    }
}

/** 工作台能力行三态：已获得 / 未获得 + 人话原因（探测层写入，只作展示）。 */
data class WorkbenchCapabilityRow(
    val capability: Capability,
    val granted: Boolean,
    val reason: String?,
)

/**
 * Shizuku 通道四态（F7）：T0 未装 → 去安装；T1 已装未运行 → 去启动（变体
 * 管理器 + 展示激活命令）；T2 binder 在未授权 → 一键授权；T3 已授权。
 */
enum class WorkbenchShizukuStep {
    NOT_INSTALLED,
    INSTALLED_NOT_RUNNING,
    RUNNING_NOT_AUTHORIZED,
    AUTHORIZED,
}

/**
 * T1 展示用的官方 Shizuku ADB 启动命令（N-PRW-001）。**仅展示、用户自行
 * 执行**（与 NexusStarter.adbCommand 同语义）—— 本 App 此刻无 shell 身份，
 * 绝不代执行（N-NXS-003 §4：归墟不自带提权，Shizuku 同源纪律）。兼容
 * 变体共用官方 stub 包名（moe.shizuku.privileged.api，见 ShizukuVariants）。
 */
const val SHIZUKU_ADB_START_COMMAND: String =
    "adb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh"
