package com.abyss.tools.appearance

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.common.appearance.AppearanceRevisionHub
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.install.PublisherSignatures

/**
 * N-APR-001 / ADR-022 D-3 · 外观快照 ContentProvider（签名双向鉴权，宿主侧）。
 *
 * 鉴权纪律（进程内签名反查，不声明自定义 permission —— 防 permission
 * squatting）：`Binder.getCallingUid()` → 包集合**恰一包**且 ∈ 白名单三包 →
 * 签名证书 SHA-256 命中 [PublisherSignatures.PLUGIN_SIGNERS_SHA256]；任一
 * 环节不符 → 审计留痕 + SecurityException（fail-closed，绝不发数据）。
 *
 * 只读：query / call("ping")；insert / update / delete 一律拒绝。
 * 不授予 URI 权限（grantUriPermissions=false），不携带任何位图 / URI 出进程。
 */
class AppearanceProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        authenticateCaller()
        val publisher = publisherOrNull()
        val payload: String
        val revision: String
        if (publisher != null) {
            // 每次查询都重算一次（Binder 线程安全）：插件拉到的永远是当下
            // 生效外观 —— 与 ContentObserver 实时刷新互补的双保险。
            publisher.refresh()
            payload = publisher.payload
            revision = publisher.revision
        } else {
            // Application 装配竞态期（Provider 先于 Application.onCreate 就绪）
            // 的兜底：Hub 可能已有装配早段写入；否则空载荷（调用方按
            // E_APPEARANCE_UNAVAILABLE 处理，回落 BASE）。
            payload = AppearanceRevisionHub.payloadJson
            revision = AppearanceRevisionHub.revision
        }
        if (payload.isEmpty()) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.GENERAL,
                subject = "appearance-provider",
                message = "快照尚未发布（宿主装配竞态或发布失败），返回空载荷",
            )
        }
        return MatrixCursor(AppearanceContract.PROJECTION.toTypedArray()).apply {
            addRow(arrayOf(AppearanceContract.SCHEMA, revision, payload, System.currentTimeMillis().toString()))
        }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "ping") {
            authenticateCaller()
            return Bundle().apply { putString("revision", publisherOrNull()?.revision ?: "") }
        }
        return super.call(method, arg, extras)
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.abyss.appearance"

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("外观快照只读（E_APPEARANCE_UNAVAILABLE）")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("外观快照只读（E_APPEARANCE_UNAVAILABLE）")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("外观快照只读（E_APPEARANCE_UNAVAILABLE）")

    // ── 鉴权（D-3：包集合恰一 + 白名单 + 发布者签名钉死）─────────────────

    private fun authenticateCaller() {
        val appContext = context?.applicationContext
            ?: throw SecurityException("E_APPEARANCE_CALLER_DENIED：宿主上下文不可用")
        val callingUid = Binder.getCallingUid()
        if (callingUid == android.os.Process.myUid()) {
            // 同进程自读（诊断 / 单测）不豁免——走同一签名链路无意义，直接放行
            // 会破坏「跨进程必鉴权」的结构性保证；同进程改读 Hub。
            throw SecurityException("E_APPEARANCE_CALLER_DENIED：同进程请读 AppearanceRevisionHub")
        }
        val packages = appContext.packageManager.getPackagesForUid(callingUid)?.toList() ?: emptyList()
        val whitelisted = packages.filter { it in AppearanceContract.ALLOWED_PLUGIN_PACKAGES }
        if (packages.size != 1 || whitelisted.isEmpty()) {
            auditDeny(callingUid, packages, "包集合不在白名单")
        }
        val packageName = whitelisted.first()
        val signatures = try {
            val info = appContext.packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            info.signatures
        } catch (t: Throwable) {
            // 理由注释（sensitive_api）：查不到签名 = 无法建立信任锚，
            // fail-closed 拒绝（NameNotFoundException / 死进程等）。
            auditDeny(callingUid, packages, "签名不可读：${t.message ?: t.javaClass.simpleName}")
        }
        if (signatures == null || signatures.isEmpty()) {
            auditDeny(callingUid, packages, "签名为空")
        }
        val fingerprint = PublisherSignatures.sha256Fingerprint(signatures.first())
        if (!PublisherSignatures.matchesPluginSigner(fingerprint)) {
            auditDeny(callingUid, packages, "签名指纹不命中插件发布者集合")
        }
    }

    private fun auditDeny(uid: Int, packages: List<String>, reason: String): Nothing {
        DiagnosticsLog.warn(
            DiagnosticsLog.Kind.GENERAL,
            subject = "appearance-provider",
            message = "拒绝外观快照访问：uid=$uid packages=$packages（$reason）",
        )
        throw SecurityException("E_APPEARANCE_CALLER_DENIED：$reason")
    }

    private fun publisherOrNull(): AppearancePublisher? =
        if (ServiceRegistry.ready) ServiceRegistry.appearancePublisher else null
}
