package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * P11-B · 断言 / 后置验证 / 回滚协议描述（N-RTB-001 FR-019 `assertion` /
 * `verify` / `rollback` 字段——描述性值对象）。
 *
 * P11-B 只建立**描述与数据校验机制**：引擎消费这些描述执行泛化属 P11-D
 * （准入规格 §3「阶段 9 后置条件按 spec.verify 泛化」）；本批的现役引擎路径
 * 零改动、`identity-probe` 仍走 RootOperation 现役闭环（零回归）。
 */

/** 身份断言协议（按后端类型——读回唯一可信源，四红线）。 */
enum class AssertionProtocol {
    /** root-su 三段读回（uid / SELinux 域 / CapEff——现役 RootSuBackend）。 */
    SU_THREE_SEGMENT,

    /** shell 通道 `id` 读回（uid=2000 → ADB_SHELL；root 服务端按断言升判）。 */
    SHELL_ID_READBACK,

    /** Dhizuku 三方交叉（DO 在位 ∧ init ∧ isPermissionGranted——无进程身份）。 */
    DPM_THREE_WAY_CROSS,

    /** 本 App 管理员 isActive 系统真值（无进程身份）。 */
    DA_IS_ADMIN_ACTIVE,

    /** 归墟 daemon 自报 uid（激活后；P11-B 仅视图——自报非读回，如实标注）。 */
    NEXUS_SELF_REPORT,
}

/** 断言协议规格：协议 + 通过断言必须达到的最低身份等级。 */
data class AssertionSpec(
    val protocol: AssertionProtocol,
    val requiredElevation: PrivilegeElevation,
)

/** 后置验证规格（VerifiedAction 范式——SHL-009 同源纪律）。 */
data class VerifySpec(
    val kind: VerifyKind,
    /** 人话描述（审计与用户确认对话框展示）。 */
    val description: String,
) {
    enum class VerifyKind {
        /** 身份读回即后置（identity-probe 类：断言本身就是目标达成）。 */
        IDENTITY_READBACK,

        /** P11-B 尚无目标态读回类操作（P11-D 扩表逐操作登记）。 */
        NONE_YET,
    }
}

/** 回滚规格（可选——只读操作无回滚；写操作回滚须逐操作评审登记）。 */
data class RollbackSpec(
    /** 人话回滚策略（P11-B 首例无写操作——描述先行，P11-D 扩表时逐条落地）。 */
    val description: String,
)
