package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.GrantErrorCode
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrant
import com.abyss.tools.core.privilege.NexusGrantException
import com.abyss.tools.core.privilege.PrivilegeClient
import com.abyss.tools.core.shell.ExecChannelIssue
import com.abyss.tools.core.shell.ExecJournal
import com.abyss.tools.core.shell.ShellExecOptions
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.core.shell.ShizukuUnavailableException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 归墟兼容门面（N-NXS-002 §4 / ADR-020 D-1）。
 *
 * 实现 `ShellGateway` 接口不变，内部先经 [PrivilegeClient] 取权，再把命令
 * 交给执行通道。通道顺序「内置优先」：归墟常驻服务就绪时走 [nexusChannel]
 * （经归墟执行，与 Shizuku 无关）；未就绪、或命令在送达前就被归墟拒绝时，
 * 回落到 [delegate]（Shizuku 兼容通道）。两条通道都不在才失败。
 * 取权失败一律 fail-closed，绝不绕过门面。
 *
 * grant 复用（I-10 接线迁移配套）：全部功能页改经本门面取权后，终端 / 日志 /
 * 文件页的高频 `exec` 若每条命令都签发一次 grant，会把会话日志刷满
 * `GRANT_ISSUED`，并让每条命令多一次磁盘审计写。这里对「同一调用方 + 同一
 * 能力集 + 同一份放行事实」复用仍在有效期内的 grant：
 *  - 放行事实指纹 [policyVersion]（宿主装配为「归墟运行态 + 统一权限快照能力
 *    集」）：任一变化（Binder 死亡 / 授权丢失 / 新能力并入）立即作废缓存并
 *    重新取权 —— 不会拿旧 grant 放行新事实，仍是 fail-closed；
 *  - 到期前留 [REFRESH_MARGIN_MS] 余量强制重新取权，绝不在过期边缘放行；
 *  - 取权失败不缓存、不降级、不绕过门面；
 *  - 并发 `exec` 经 [Mutex] 串行化取权判定，同一片刻的并发命令只签发一次；
 *  - 不给 [policyVersion]（null）= 每条命令都取权（迁移前的行为，供未装配
 *    指纹的调用方与测试保持原语义）。
 */
class NexusShellAdapter(
    private val delegate: ShellGateway,
    private val client: PrivilegeClient,
    private val caller: CallerIdentity,
    private val capabilities: Set<NexusCapability> = setOf(NexusCapability.REMOTE_BINDER),
    /** 放行事实指纹（参与 grant 缓存键）；null = 不复用 grant。 */
    private val policyVersion: (() -> Any)? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * 当前 Shizuku 通道状态（null = 调用方不提供）。取权失败时据此说清是
     * 「Shizuku 未运行」还是「已运行但未授权」，输出小窗才能给出对应的修复动作。
     */
    private val channelStatus: () -> ShizukuStatus? = { null },
    /**
     * 归墟执行通道（[NexusShellGateway]）；null = 未装配，只走 [delegate]。
     * 只有 [nexusReady] 为 true 时才会被选用。
     */
    private val nexusChannel: ShellGateway? = null,
    /** 归墟常驻服务是否就绪到可以执行命令（Ready + Binder 存活 + 具备 NEW_PROCESS）。 */
    private val nexusReady: () -> Boolean = { false },
) : ShellGateway {

    /** 一条可复用的 grant：凭证 + 签发它时的放行事实指纹。 */
    private data class CachedGrant(val grant: NexusGrant, val policy: Any)

    private val lock = Mutex()
    private val cached = AtomicReference<CachedGrant?>()

    /** 作废缓存的 grant（Binder 死亡 / 全量失效时由宿主回调；任意线程可调）。 */
    fun invalidate() {
        cached.set(null)
    }

    override suspend fun exec(command: String): Result<ShellResult> =
        exec(command, ShellExecOptions.DEFAULT)

    override suspend fun exec(command: String, options: ShellExecOptions): Result<ShellResult> {
        val grant = acquire()
        val error = grant.exceptionOrNull()
        if (error != null) {
            // 命令没有到达执行通道：同样记入执行流水，输出小窗给出原因与修复动作
            val failure = unavailable(error)
            ExecJournal.reportChannelFailure(
                command,
                failure.first.message ?: failure.first.javaClass.simpleName,
                failure.second,
            )
            return Result.failure(failure.first)
        }
        if (nexusChannel != null && runCatching { nexusReady() }.getOrDefault(false)) {
            val outcome = nexusChannel.exec(command, options)
            val error = outcome.exceptionOrNull()
            // 命令已被归墟接收（或无法确认是否开始）时结果如实返回，不自动重跑；
            // 只有「送达前就被拒绝 / 通道不在」才回落到既有通道
            if (error !is NexusChannelException || error.commandStarted) return outcome
        }
        return delegate.exec(command, options)
    }

    /** 取权判定：缓存命中直接复用；未命中（指纹变化 / 到期余量 / 无缓存）才签发。 */
    private suspend fun acquire(): Result<NexusGrant> {
        val policy = policyVersion?.invoke() ?: return client.request(capabilities, caller)
        reusable(policy)?.let { return Result.success(it) }
        return lock.withLock {
            // 双重判定：等锁期间别的命令可能已按同一份事实签发并写入缓存。
            reusable(policy)?.let { return Result.success(it) }
            client.request(capabilities, caller).onSuccess { grant ->
                cached.set(CachedGrant(grant, policy))
            }
        }
    }

    private fun reusable(policy: Any): NexusGrant? {
        val entry = cached.get() ?: return null
        val grant = entry.grant
        if (entry.policy != policy) return null
        if (grant.uid != caller.uid || grant.certDigest != caller.certDigest ||
            grant.packageName != caller.packageName
        ) {
            return null
        }
        if (!grant.allows(capabilities)) return null
        val now = clock()
        if (now - grant.issuedAtEpochMs >= grant.ttlMs - REFRESH_MARGIN_MS) return null
        return grant
    }

    /** 取权失败 →（人话异常，原因归类）。 */
    private fun unavailable(error: Throwable): Pair<ShizukuUnavailableException, ExecChannelIssue> {
        val detail = error.message ?: error.javaClass.simpleName
        val code = (error as? NexusGrantException)?.code
        if (code != GrantErrorCode.PHASE_NOT_READY) {
            return ShizukuUnavailableException("归墟取权失败：$detail") to ExecChannelIssue.OTHER
        }
        // 两条通道都没有：能判定 Shizuku 状态就说清是哪一步没到位，否则说清出路
        when (val status = runCatching { channelStatus() }.getOrNull()) {
            ShizukuStatus.NotRunning -> return ShizukuUnavailableException(
                "Shizuku 未运行：可到归墟引擎页启用内置特权，或启动 Shizuku（无线调试或连接电脑激活）后重试",
            ) to ExecChannelIssue.NOT_RUNNING

            is ShizukuStatus.Running -> if (!status.authorized) {
                return ShizukuUnavailableException(
                    "Shizuku 已运行但未授权本应用：可在 Shizuku 的授权管理中允许，或到归墟引擎页启用内置特权",
                ) to ExecChannelIssue.NOT_AUTHORIZED
            }

            else -> Unit
        }
        return ShizukuUnavailableException(
            "特权通道未就绪：Shizuku 未运行或未授权，归墟引擎也未激活 —— 可到仪表盘「归墟引擎」卡授权或激活",
        ) to ExecChannelIssue.UNAVAILABLE
    }

    companion object {
        /**
         * 复用余量：距到期不足该值即视为不可复用（默认 TTL 60s 的 10%）。
         * grant 在 [NexusGrant.ttlMs] 内有效，留余量保证缓存命中的 grant 在
         * 真正消费时不处在过期边缘。
         */
        const val REFRESH_MARGIN_MS: Long = 6_000L
    }
}
