package com.abyss.tools.core.privilege.backend.adbwireless

import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.ElevationJudge
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.rootsu.IdentityReadbackParser
import com.abyss.tools.core.privilege.backend.rootsu.RootOperationPolicy
import com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend
import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome

/**
 * ADB 无线调试本地后端（N-RTB-001 / 架构规格 §4；ADR-025 起由占位转为真实实现）。
 *
 * 它描述的是「无线调试通道」本身：配对（六位配对码，SPAKE2 净室实现见 `core:shell`
 * 的 `wireless` 包）→ 连接 → 经该通道 `id` 读回断言（uid=2000 → ADB_SHELL）。
 * 通道断言通过后，用户可以经同一条通道拉起归墟常驻服务（归墟 daemon 后端的无线路线），
 * 之后的工具命令都在常驻服务里执行——本后端**不是**工具命令的执行面（不实现
 * `OperationCapableBackend`，零放行面）。
 *
 * 纯 JVM：TLS / 配对协议 / ADB 帧由注入的 [WirelessChannelAccess] 承担，`:app` 装配桥
 * 适配 `WirelessAdb`；本类可全 Mock 单测。
 */
class AdbWirelessBackend(
    private val access: WirelessChannelAccess,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : PrivilegeBackend {

    /** 无线调试通道事实与动作的注入式接口。 */
    interface WirelessChannelAccess {
        fun snapshot(): WirelessChannelSnapshot

        /** 配对：[port] 为「使用配对码配对设备」弹窗里的端口；成功后密钥留在装配层。 */
        suspend fun pair(host: String, port: Int, code: String): Result<Unit>

        /** 连接：[port] 为无线调试主界面里的连接端口；成功即记住该地址供断言与启动复用。 */
        suspend fun connect(host: String, port: Int): Result<Unit>

        /** 只读断言执行（固定命令常量 `id`，经已连接的无线通道；纯传输层）。 */
        suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome>

        /** 断开：忘记连接地址（密钥保留——下次无需重新配对）。 */
        fun disconnect(): Result<Unit>

        /** 撤销配对：断开并删除配对密钥（重新连接必须重新走用户配对流程）。 */
        fun forgetPairing(): Result<Unit>
    }

    /** 通道事实快照。 */
    data class WirelessChannelSnapshot(
        /** 本机已有配对密钥（配对过一次即有）。 */
        val pairedKeyPresent: Boolean,
        /** 已记住连接地址（连接成功后）。 */
        val connected: Boolean,
        /** 连接地址（`host:port`；null = 未连接）。 */
        val endpoint: String?,
    )

    @Volatile
    private var assertedElevation: PrivilegeElevation? = null

    override fun metadata(): BackendMetadata = METADATA

    override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean =
        verdict.status != CompatibilityStatus.UNSUPPORTED

    /** 无线通道不声明归墟能力位（Q-25）。 */
    override fun requiredCapabilities(): Set<NexusCapability> = emptySet()

    /** 粗粒度实查面：已连接 → AVAILABLE；否则 UNAVAILABLE（未配对 / 未连接）。 */
    override fun status(): BackendStatus =
        if (access.snapshot().connected) BackendStatus.AVAILABLE else BackendStatus.UNAVAILABLE

    /** SPI 无参入口：只有已连接的通道才直接返回句柄；配对 / 连接需要地址与配对码，走 [authorize]。 */
    override suspend fun requestAuthorization(): Result<AuthorizationHandle> {
        val s = access.snapshot()
        return when {
            s.connected -> Result.success(AuthorizationHandle(grantedAtEpochMs = clockMs()))
            s.pairedKeyPresent -> Result.failure(IllegalStateException("无线调试通道已配对但未连接——请填写无线调试的连接地址"))
            else -> Result.failure(IllegalStateException("无线调试通道未配对——请到开发者选项打开无线调试并配对"))
        }
    }

    /**
     * 授权闭环：配对（给了配对码才配对）→ 连接 → `id` 读回断言。
     * 任一步失败即返回人话原因，不进入后续步骤。
     */
    suspend fun authorize(
        host: String,
        connectPort: Int,
        pairingPort: Int? = null,
        pairingCode: String? = null,
    ): Result<AuthorizationHandle> {
        if (pairingPort != null && pairingCode != null) {
            access.pair(host, pairingPort, pairingCode).getOrElse { return Result.failure(it) }
        }
        access.connect(host, connectPort).getOrElse { return Result.failure(it) }
        return verifyGrantedCapabilities().map { AuthorizationHandle(grantedAtEpochMs = clockMs()) }
    }

    /** 身份断言（唯一可信源）：经无线通道执行固定只读常量 `id`，读回 uid 交判定内核。 */
    override suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation> {
        if (!access.snapshot().connected) {
            invalidateAssertion()
            return Result.failure(IllegalStateException("无线调试通道未连接——无身份可断言"))
        }
        val outcome = access.execAssertion(ASSERTION_COMMAND, RootOperationPolicy.READBACK_TIMEOUT_MS).fold(
            onSuccess = { it },
            onFailure = {
                invalidateAssertion()
                return Result.failure(IllegalStateException("无线调试身份断言失败：通道异常（${it.message ?: it.javaClass.simpleName}）"))
            },
        )
        if (outcome.timedOut || !outcome.exitZero) {
            invalidateAssertion()
            return Result.failure(IllegalStateException("无线调试身份断言失败：id 读回超时或退出码 ${outcome.exitCode}"))
        }
        val uid = IdentityReadbackParser.parseUid(outcome.stdout) ?: run {
            invalidateAssertion()
            return Result.failure(IllegalStateException("无线调试身份断言失败：uid 读回缺失 / 不可解析"))
        }
        val verdict = ElevationJudge.evaluate(ElevationJudge.IdentityReadback(uid = uid, selinuxDomain = null, capEff = null))
        assertedElevation = verdict.elevation
        return Result.success(verdict.elevation)
    }

    /** 撤销内部会话侧：忘记连接地址并清除断言（配对密钥保留）。 */
    override suspend fun revokeAuthorization(): Result<Unit> {
        invalidateAssertion()
        return access.disconnect()
    }

    /**
     * 撤销配对（彻底，M7 C5-D）：清除断言 + 断开 + 删除配对密钥。
     * 旧会话与旧密钥一并失效——重新连接必须重新走用户配对（新密钥 = 新身份）。
     */
    suspend fun revokePairing(): Result<Unit> {
        invalidateAssertion()
        return access.forgetPairing()
    }

    override suspend fun closeSession(): Result<Unit> {
        invalidateAssertion()
        return Result.success(Unit)
    }

    /** 通道事实（视图读取面——零推断转发）。 */
    fun channelSnapshot(): WirelessChannelSnapshot = access.snapshot()

    /** S4 断言缓存（进程生命周期；断开即失效——不复活旧断言）。 */
    val asserted: PrivilegeElevation?
        get() {
            if (access.snapshot().connected) return assertedElevation
            assertedElevation = null // 理由：读取面即失效面——不留下「死后复活」窗口
            return null
        }

    private fun invalidateAssertion() {
        assertedElevation = null
    }

    companion object {
        const val BACKEND_ID = "adb-wireless-local"

        /** 断言命令（固定只读常量 `id`，零参数拼接）。 */
        const val ASSERTION_COMMAND: String = RootSuBackend.ID_PROBE

        val METADATA: BackendMetadata = BackendMetadata(
            id = BACKEND_ID,
            version = "0.1.0",
            track = BackendTrack.SHELL_CHANNEL,
            displayName = "ADB 无线调试（本地）",
            authMethods = listOf("六位配对码配对（无线调试 → 使用配对码配对设备）", "连接地址（无线调试主界面的 IP:端口）"),
            deviceScope = "Android 11+ 且开启无线调试的设备（无需 Root、无需电脑）",
            systemScope = "仅限 shell 域命令面（uid 2000）；本后端只做配对 / 连接 / 身份断言，工具命令经归墟常驻服务执行",
            requiredPermissions = listOf("无 Android 权限（配对密钥由系统安全密钥库 AndroidKeyStore 保管——DL-029）"),
            riskLevel = "中（shell 级通道；断言命令为固定只读常量 id）",
            verificationStatus = CompatibilityStatus.THEORETICAL,
            sourceUrl = null,
            licenseState = "自主研发净室（协议以 AOSP adb 源码为唯一规范源）",
        )
    }
}
