package com.abyss.tools.core.privilege.backend

/**
 * U9 · 权限六级模型（N-RTB-001 FR-005 / §4.2.1 判定依据表，ADR-023 D-4）。
 *
 * 展示与判定两用；**级别判定只由身份断言读回支撑，后端自报不采信**。
 * [rank] 仅用于「就低就实」比较与展示排序——**不得**作为任何提权依据
 * （等级提升只能来自新一轮断言，四红线 1）。
 *
 * 展示红线（FR-008）：[NORMAL_APP] / [ADB_SHELL] / [SHIZUKU] 三级的 [label]
 * 禁止出现 Root 字样——单测钉死（QA-015 A-009 展示面）。
 */
enum class PrivilegeElevation(val rank: Int) {
    /** 基线态（无特权通道可用；无需断言）。 */
    NORMAL_APP(0),

    /** shell 域身份（uid==2000 读回）。 */
    ADB_SHELL(1),

    /** Shizuku 家族通道形态（身份以断言为准——服务端 root 运行时按断言升判，红线 3）。 */
    SHIZUKU(2),

    /** root 进程身份（uid==0 读回；≠ 完整系统能力，红线 2）。 */
    ROOT_UID(3),

    /** root ∧ SELinux 受限域读回（域断言通过）。 */
    ROOT_WITH_RESTRICTED_SELINUX(4),

    /** root ∧ 域断言通过 ∧ 声明的能力位全部读回验证（≠ 拥有全部系统能力的承诺，红线 4）。 */
    ROOT_WITH_FULL_VERIFIED_CAPABILITIES(5),
    ;

    /** 人话标签（展示专用；判定不得依赖本字段）。 */
    val label: String
        get() = when (this) {
            NORMAL_APP -> "普通应用"
            ADB_SHELL -> "ADB Shell"
            SHIZUKU -> "Shizuku 通道"
            ROOT_UID -> "root 进程（uid 0）"
            ROOT_WITH_RESTRICTED_SELINUX -> "root · 受限 SELinux 域"
            ROOT_WITH_FULL_VERIFIED_CAPABILITIES -> "root · 能力位已验证"
        }

    /** 是否 root 档位（展示分级消费；NORMAL/ADB/SHIZUKU 恒 false——展示红线）。 */
    val isRootTier: Boolean get() = this >= ROOT_UID
}
