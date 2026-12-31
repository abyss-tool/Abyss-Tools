package com.abyss.tools.core.privilege.backend.nexusd

import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * P11-B · 归墟 daemon 登记视图（N-RTB-001 FR-023 / 架构规格 §4 / D2-5）。
 *
 * **登记 ≠ 激活 ≠ 可用**（死锁② §2.1 的根治面——「一个 shellAvailable 布尔
 * 承载五种状态」在这里拆解为显式分立状态）。授权书第四步第 4 节六态区分：
 *  后端已登记（注册表事实）/ 通道存在（S1：daemon 启动通道在——starter 就绪）
 *  / 后端已初始化（装配事实——本视图构造即真）/ daemon 已连接（S2：binder
 *  Alive）/ daemon 已通过必要授权（S3：相位 Ready ∧ 自报能力非空——现役
 *  NexusFacet.ready 同源口径）/ 具体操作能力已确认（S5：六轴逐操作——本批
 *  执行面未接线，恒「未确认」如实）。
 *
 * **本批零激活零扩权**：不激活 daemon、不新增执行能力（授权书第九步红线）；
 * 断言 = **自报 uid**（INexusRuntime 自报——激活后；自报 ≠ 读回断言，如实
 * 标注「自报」；真实读回断言纪律在 P11-D daemon 操作接线时落地）。
 */
class NexusDaemonBackend(
    private val access: NexusDaemonChannelAccess,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : PrivilegeBackend {

    /** 归墟运行态事实的注入式接口（:app 装配桥接 NexusRuntimeMonitor）。 */
    interface NexusDaemonChannelAccess {
        fun snapshot(): NexusDaemonSnapshot
    }

    /** daemon 六态事实快照（逐态分立——权限中心 daemon 分区数据源）。 */
    data class NexusDaemonSnapshot(
        /** S1：启动通道存在（starter 就绪——bootclasspath 环境可拉起；非激活态）。 */
        val startableChannelPresent: Boolean,
        /** S2：daemon 已连接（binder Alive）。 */
        val binderAlive: Boolean,
        /** S3：daemon 已通过必要授权 / 激活就绪（相位 Ready ∧ 自报能力非空——NexusFacet.ready 同源）。 */
        val activatedReady: Boolean,
        /** 自报 uid（激活后；null = 未激活 / 未上报——自报非读回，如实标注）。 */
        val selfReportedUid: Int?,
        /** 运行相位名（审计展示）。 */
        val phaseName: String,
    )

    override fun metadata(): BackendMetadata = METADATA

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        verdict.status != CompatibilityStatus.UNSUPPORTED

    /** daemon 不声明归墟能力位（能力位由运行态自报并经快照消费——Q-25）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    /**
     * 粗粒度实查面：未激活 → UNAVAILABLE（**登记存在 / 未激活两态分立的
     * 「未激活」侧**，D2-5）；激活就绪 → AVAILABLE。
     */
    override fun status(): BackendStatus {
        val s = access.snapshot()
        return if (s.activatedReady) BackendStatus.AVAILABLE else BackendStatus.UNAVAILABLE
    }

    /**
     * 请求授权 = daemon 激活动作（启动通道 = 用户明示动作）。
     * P11-B 诚实口径：已激活 → 当前事实句柄；未激活 → 如实失败——**本批不
     * 激活 daemon**（激活流程属引擎操作接线 P11-D + F-4 安全收口 P11-C 之后），
     * 绝不假装激活成功。
     */
    override suspend fun requestAuthorization(): Result<AuthorizationHandle> {
        val s = access.snapshot()
        return if (s.activatedReady) {
            Result.success(AuthorizationHandle(grantedAtEpochMs = clockMs()))
        } else {
            Result.failure(
                BackendNotExecutable("归墟 daemon 未激活——P11-B 仅登记视图（激活须待 P11-C 安全收口 + P11-D 引擎接线）"),
            )
        }
    }

    /**
     * 断言 = 自报 uid（激活后）：uid=2000 → ADB_SHELL / uid=0 → ROOT_UID
     * （shell 启动的归墟按自报归轨；**自报 ≠ 读回**——唯一可信源纪律对 daemon
     * 操作在 P11-D 落地，此处如实以「自报」口径标注）。未激活 → 如实失败。
     */
    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> {
        val s = access.snapshot()
        if (!s.activatedReady) {
            return Result.failure(
                BackendNotExecutable("归墟 daemon 未激活——无身份可断言（登记视图如实）"),
            )
        }
        val uid = s.selfReportedUid
            ?: return Result.failure(IllegalStateException("daemon 已激活但自报 uid 缺失——不可判定，不猜身份"))
        val asserted = when {
            uid == 2000 -> PrivilegeElevation.ADB_SHELL
            uid == 0 -> PrivilegeElevation.ROOT_UID
            else -> PrivilegeElevation.NORMAL_APP
        }
        return Result.success(asserted)
    }

    override suspend fun revokeAuthorization(): Result<Unit> = Result.success(Unit)

    override suspend fun closeSession(): Result<Unit> = Result.success(Unit)

    /** 六态事实（视图读取面——零推断转发；「登记存在」由注册表承载恒真）。 */
    fun daemonSnapshot(): NexusDaemonSnapshot = access.snapshot()

    companion object {
        const val BACKEND_ID = "nexus-daemon"

        val METADATA: BackendMetadata = BackendMetadata(
            id = BACKEND_ID,
            version = "0.1.0",
            track = BackendTrack.SHELL_CHANNEL,
            displayName = "归墟 daemon（登记视图）",
            authMethods = listOf("启动通道（用户明示激活——本批未接线）"),
            deviceScope = "全部设备（激活须 root 或 shell 启动通道——本批不激活）",
            systemScope = "仅登记视图（六态分立展示）；按断言身份归轨（shell 启动 → SHELL_CHANNEL；root 服务端按断言升判）",
            requiredPermissions = listOf("无 Android 权限（daemon 激活属引擎操作——P11-D 接线）"),
            riskLevel = "低（登记视图零执行；激活能力未授权不实施）",
            verificationStatus = CompatibilityStatus.THEORETICAL,
            sourceUrl = null,
            licenseState = "自主研发（净室）",
        )
    }
}
