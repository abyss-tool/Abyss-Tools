package com.abyss.tools.nexus

import android.os.Binder
import android.util.Log
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrantIssuer

/**
 * 归墟 Binder 服务（`INexusRuntime` 的唯一实现）。
 *
 * 边界纪律：
 *  - `issueGrant` 用 `Binder.getCallingUid()` 校验调用方 uid，不信任客户端
 *    自报的 uid（防伪造）；包名与证书由宿主侧 `NexusCallerResolver` 反查后
 *    传入，服务端只做一致性校验；
 *  - 能力序号未知、grant 签发失败一律抛出/如实返回，绝不签出空凭证；
 *  - 日志只记相位与结果，不记命令明文（DC-021 §6）。
 */
class NexusRuntimeService(
    private val issuer: NexusGrantIssuer,
) : INexusRuntime.Stub() {

    private val capabilities = setOf(
        NexusCapability.REMOTE_BINDER,
        NexusCapability.USER_SERVICE,
        NexusCapability.NEW_PROCESS,
    )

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
        val callingUid = Binder.getCallingUid()
        if (callingUid != identity.uid) {
            Log.w(TAG, "issueGrant denied: callingUid=$callingUid != caller.uid=${identity.uid}")
            throw SecurityException("调用方 uid 与自报身份不符")
        }
        val grant = issuer.issue(identity.toModel(), requiredCaps)
        return grant.toParcel()
    }

    override fun revokeGrant(grantId: String?) {
        val id = grantId ?: throw IllegalArgumentException("grantId 为空")
        issuer.revoke(id)
    }

    override fun isAlive(): Boolean = true

    private companion object {
        const val TAG = "NEXUS"
    }
}
