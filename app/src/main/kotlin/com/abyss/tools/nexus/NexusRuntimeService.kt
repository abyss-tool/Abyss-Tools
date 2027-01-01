package com.abyss.tools.nexus

import android.os.Binder
import android.util.Log
import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrantIssuer
import com.abyss.tools.core.shell.NexusExecBusyException
import com.abyss.tools.core.shell.NexusExecEngine
import com.abyss.tools.core.shell.NexusExecGuard
import com.abyss.tools.core.shell.NexusExecStore

/**
 * 归墟 Binder 服务（`INexusRuntime` 的唯一实现）。
 *
 * 边界纪律：
 *  - `issueGrant` / `exec` 的调用方身份以 `Binder.getCallingUid()` 为准，由 daemon 自己经
 *    系统 PackageManager 反查（[NexusServiceManager.resolveCaller]），客户端自报的
 *    uid / 包名 / 证书摘要必须与反查结果一致（[NexusCallerAuthenticator]，ADR-025）；
 *    签发与消费一律使用反查出的身份，不使用自报值；
 *  - 能力序号未知、grant 签发失败一律抛出/如实返回，绝不签出空凭证；
 *  - `exec` 是归墟的执行通道（脱离 Shizuku 的关键）：只认本服务签发、未吊销、
 *    未过期且含 NEW_PROCESS 能力的 grant，且 Binder 调用方 uid 必须等于 grant.uid；
 *    超时强杀进程树、输出按上限截断并如实标注；超长输出暂存后分片回传；
 *  - 日志只记相位与结果，不记命令明文（DC-021 §6）。
 */
class NexusRuntimeService(
    private val issuer: NexusGrantIssuer,
    private val authenticator: NexusCallerAuthenticator = NexusCallerAuthenticator(
        resolve = { uid -> NexusServiceManager.resolveCaller(uid) },
        deny = { reason -> Log.w(TAG, "caller denied: $reason") },
    ),
) : INexusRuntime.Stub() {

    private val capabilities = setOf(
        NexusCapability.REMOTE_BINDER,
        NexusCapability.USER_SERVICE,
        NexusCapability.NEW_PROCESS,
    )

    /** 执行通道要求的归墟能力：能起新进程才能跑命令。 */
    private val execCapabilities = setOf(NexusCapability.NEW_PROCESS)

    private val execEngine = NexusExecEngine()

    private val execStore = NexusExecStore()

    override fun getRuntimeInfo(): NexusRuntimeInfoData = NexusRuntimeInfoData(
        pid = android.os.Process.myPid(),
        uid = android.os.Process.myUid(),
        niceName = "abyss_nexusd",
        alive = true,
        phase = "Ready",
        capabilities = capabilities.toRuntimeCaps(),
    )

    override fun issueGrant(
        caller: CallerIdentityData?,
        required: NexusCapabilityData?,
    ): NexusSessionGrantData {
        val identity = caller ?: throw SecurityException("caller 为空")
        val requiredCaps = required?.toCaps()
            ?: throw IllegalArgumentException("required 能力序号为空或非法")
        // uid 以 Binder 为准；包名与证书摘要由 daemon 经系统反查，自报值必须一致（ADR-025）
        val verified = authenticator.verify(Binder.getCallingUid(), identity.toModel())
        val grant = issuer.issue(verified, requiredCaps)
        return grant.toParcel()
    }

    override fun revokeGrant(grantId: String?) {
        val id = grantId ?: throw IllegalArgumentException("grantId 为空")
        issuer.revoke(id)
    }

    override fun isAlive(): Boolean = true

    override fun exec(
        grant: NexusSessionGrantData?,
        command: String?,
        timeoutMs: Long,
        maxStreamBytes: Int,
    ): NexusExecResultData {
        val credential = grant?.toGrant() ?: throw IllegalArgumentException("grant 为空或能力序号非法")
        val cmd = command ?: throw IllegalArgumentException("command 为空")
        // uid 以 Binder 为准（客户端无法伪造），grant 的持有者身份再经系统反查复核：
        // 当前调用方必须仍是签发时的那个宿主（包名 / 证书摘要一致），否则拒绝
        val callingUid = Binder.getCallingUid()
        if (callingUid != credential.uid) {
            Log.w(TAG, "exec denied: callingUid=$callingUid does not match grant owner")
            throw SecurityException("调用方 uid 与 grant 不符")
        }
        val owner = authenticator.verify(callingUid, CallerIdentity(credential.uid, credential.packageName, credential.certDigest))
        issuer.consume(credential, owner, execCapabilities, System.currentTimeMillis()).onFailure { error ->
            Log.w(TAG, "exec denied: grant rejected")
            throw SecurityException("归墟执行被拒绝：${error.message ?: error.javaClass.simpleName}")
        }
        NexusExecGuard.violation(cmd, timeoutMs, maxStreamBytes)?.let { throw IllegalArgumentException(it) }

        // 执行期间不再持有 Binder 调用方身份，子进程以常驻服务自身身份运行
        val token = Binder.clearCallingIdentity()
        try {
            val outcome = try {
                execEngine.run(cmd, timeoutMs, maxStreamBytes)
            } catch (e: NexusExecBusyException) {
                throw IllegalStateException(e.message ?: "归墟执行通道繁忙")
            } catch (e: IllegalStateException) {
                throw IllegalStateException(e.message ?: "归墟执行失败")
            }
            Log.i(TAG, "exec finished: exit=${outcome.exitCode} timedOut=${outcome.timedOut} truncated=${outcome.truncated}")
            val execId = execStore.put(credential.uid, outcome)
            return NexusExecResultData(
                execId = execId,
                exitCode = outcome.exitCode,
                stdout = NexusExecGuard.slice(outcome.stdout, 0),
                stderr = NexusExecGuard.slice(outcome.stderr, 0),
                stdoutLength = outcome.stdout.length,
                stderrLength = outcome.stderr.length,
                truncated = outcome.truncated,
                timedOut = outcome.timedOut,
                streamAbandoned = outcome.streamAbandoned,
            )
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    override fun readExecOutput(execId: String?, stream: Int, offset: Int): String? {
        val id = execId ?: throw IllegalArgumentException("execId 为空")
        return execStore.read(id, Binder.getCallingUid(), stream, offset)
    }

    /**
     * 停用（ADR-025 撤销闭环）：只有归墟宿主可以调用；吊销全部 grant、清理单实例锁、
     * 退出常驻进程。在途 exec 不等待——进程退出即终止其子进程树（看门狗语义）。
     */
    override fun shutdown() {
        authenticator.requireHost(Binder.getCallingUid())
        val invalidated = issuer.invalidateAll()
        NexusDaemonLock.release()
        Log.i(TAG, "shutdown by host: grants invalidated=$invalidated; exiting")
        // 先让这次 Binder 事务正常回复，再退出：在事务内直接 exitProcess 会让宿主收到
        // DeadObject / 事务失败，把一次成功的停用误报成失败（模拟器矩阵实证）
        Thread({
            try {
                Thread.sleep(SHUTDOWN_REPLY_GRACE_MS)
            } catch (e: InterruptedException) {
                return@Thread
            }
            kotlin.system.exitProcess(0)
        }, "abyss-nexus-shutdown").start()
    }

    private companion object {
        const val TAG = "NEXUS"

        /** 留给 Binder 回复落地的余量。 */
        const val SHUTDOWN_REPLY_GRACE_MS: Long = 300L
    }
}
