package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability

/**
 * U9 · 权限后端 SPI（N-RTB-001 FR-001 / §5 聚合视图，P2-B 批次）。
 *
 * 八方法集合不得缺项（FR-001）。**能力声明与实际可用严格分离**：
 * [metadata] 是声明式元数据（注册期静态），[status] 是运行时可用性（每次实查），
 * [verifyGrantedCapabilities] 是身份断言（**唯一可信源**——后端自报成功不采信，
 * 等级只由断言读回支撑，§4.2 四红线）。
 *
 * 生命周期约定：
 *  1. 后端对象经 [BackendRegistry.register] 登记（元数据全字段校验，缺项即拒）；
 *  2. Track B 研究占位后端（[status] 恒 [BackendStatus.REGISTERED]）**零可执行逻辑**——
 *     一切可执行方法返回 [Result.failure] 携 [BackendNotExecutable]（FR-003 / A-003）；
 *  3. 会话类方法（requestAuthorization / closeSession）不得在 [BackendStatus.UNAVAILABLE]
 *     态下假装成功——fail-closed：失败 / 超时 / 不可用一律 `Result.failure` + 人话，
 *     绝不静默降级成成功（数据契约纪律）；
 *  4. 实现类只允许出现在 `core/privilege/.../backend/`（含 `backend/research/`）登记目录
 *     ——静态门禁 I-12 守卫；feature 层禁止直连后端（对齐 I-10 模式，FR-004）；
 *  5. 本 SPI 不绕过任何既有安全限制：取权仍唯一经 `PrivilegeClient`，
 *     放行仍唯一走 `PrivilegeSnapshot.allows()`（归墟不变式 I-9 不变）。
 */
interface PrivilegeBackend {

    /** 声明式元数据（注册期校验过的不可变快照，FR-002）。 */
    fun metadata(): BackendMetadata

    /**
     * 结构性兼容预判（FR-001）：按设备读数 × 组合层 verdict 判断本后端是否适用。
     * 输入 [verdict] 必须是**组合层**输出（N-DCP-001 §3.6 强制句②——不得传裁决器
     * 原始输出或档案声明状态）。返回 false = 结构不适用（不产生任何权限结论）。
     */
    fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean

    /** 本后端要求的归墟能力位（参与取权；`PERSISTENT_SESSION` 未真机实测不得声明，Q-25）。 */
    fun requiredCapabilities(): Set<NexusCapability>

    /** 运行时可用性（每次实查；区别于 [metadata] 的声明态；Track B 恒 REGISTERED）。 */
    fun status(): BackendStatus

    /**
     * 请求用户授权（Track A：经用户明示动作；不自动循环重试——QA-015 A-004）。
     * P2-B 纯 JVM 批不实现真实授权流（Track A 属 P4）；占位实现返回
     * [BackendNotExecutable]。
     */
    suspend fun requestAuthorization(): Result<AuthorizationHandle>

    /**
     * 身份断言（FR-006 VerifiedAction 范式）：读回 uid / SELinux 域 / 能力位并
     * 交 [ElevationJudge] 判级——**等级唯一可信源**。断言失败 → 会话必落
     * VERIFICATION_FAILED，绝不进入 AUTHORIZED（QA-015 A-002 / FR-015）。
     * 真实断言动作属 P4；P2-B 占位实现返回 [BackendNotExecutable]。
     */
    suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation>

    /** 撤销授权（内部会话侧；双撤销语义见 FR-012——不改变管理器侧 su 授权）。 */
    suspend fun revokeAuthorization(): Result<Unit>

    /** 关闭会话并执行回收链（终止子进程 / 清理引用 / 审计落账，P4 落地）。 */
    suspend fun closeSession(): Result<Unit>
}

/** 后端运行时状态（与元数据声明分离；空注册表 fail-closed：无可用后端 ≠ 全部允许）。 */
enum class BackendStatus {
    /** 占位登记（Track B 研究路线：只携带元数据，零可执行逻辑）。 */
    REGISTERED,
    /** 探测可用（可进入授权流）。 */
    AVAILABLE,
    /** 探测不可用（未安装 / 未授权 / 通道死亡——fail-closed，不猜测恢复）。 */
    UNAVAILABLE,
    /** 后端错误（异常态，须人工或重探恢复）。 */
    ERROR,
}

/** 授权结果句柄（P4 Track A 实现扩展会话引用与证据链；P2-B 最小定义）。 */
data class AuthorizationHandle(
    val grantedAtEpochMs: Long,
)

/** Track B 占位（及 P2-B 未实现的可执行面）统一拒绝理由（人话 + fail-closed）。 */
class BackendNotExecutable(what: String) :
    IllegalStateException("$what 不可执行——Track B 研究占位 / 本批次未实现（fail-closed）")
