package com.abyss.tools.nexus

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import com.abyss.tools.core.privilege.CallerIdentity
import java.security.MessageDigest
import java.util.Locale

/**
 * uid → 包名 + 签名证书摘要反查（N-NXS-002 §4.3 / ADR-020 D-3）。
 *
 * 复用 `LinuxRuntimeBrokerService` 的 uid→包名+签名纪律：
 *  - 只读 `getPackagesForUid` / `GET_SIGNATURES`，不改任何系统状态；
 *  - 多包共享 uid 时优先宿主自身包名，仍无法区分则按列表首位并在调用方
 *    做证书比对（证书不符即拒绝，绝不静默放行）；
 *  - 任一步失败返回 null（fail-closed），由调用方提示重新授权。
 */
class NexusCallerResolver(private val context: Context) {

    fun resolve(uid: Int): CallerIdentity? {
        val packages = runCatching { context.packageManager.getPackagesForUid(uid) }.getOrNull()
            ?: return null
        val pkg = packages.firstOrNull { it == context.packageName }
            ?: packages.firstOrNull { it.isNotBlank() }
            ?: return null
        val cert = signatureDigest(pkg) ?: return null
        return CallerIdentity(uid = uid, packageName = pkg, certDigest = cert)
    }

    /** 宿主自身身份（`Process.myUid()` + 自身包名 + 自身签名）。 */
    fun resolveSelf(): CallerIdentity? = resolve(Process.myUid())

    @Suppress("DEPRECATION") // GET_SIGNATURES 全版本可用；SigningInfo 形态 API 28+ 才有
    private fun signatureDigest(packageName: String): String? = runCatching {
        val info = context.packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        val signature = info.signatures?.firstOrNull() ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
        digest.joinToString("") { b -> String.format(Locale.ROOT, "%02x", b.toInt() and 0xff) }
    }.getOrNull()
}
