package com.abyss.tools.feature.disguise

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * 当前注入档案 Provider（N-SBX-001 · B4，宿主侧）—— 目标进程内的 [ModelSpoofModule]
 * 经它拿到「给谁注入、注入哪些字段」，并把注入结果回报回来。
 *
 * 为什么 exported 且无权限（KDoc 明示）：query 只暴露「公开的机型档案字段 + 目标包名
 * 列表」—— 前者本就是公开 Build 参数形态，后者不含任何敏感信息；而被 Hook 的目标进程
 * 以第三方 App 的 uid 运行，签名级权限对它不可授予。写路径全部 fail-closed：
 * insert / update / delete 与未知 call 方法一律抛异常，外部无法改写档案。
 *
 * 心跳的诚实边界：heartbeat 是目标进程自报的读回结果。为防任意第三方 App 伪造
 * 「某包已注入」的假状态，宿主校验回报包名必须属于调用方 uid（[assertCallerOwnsPackage]）。
 */
class ModelSpoofProfileProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val columns = arrayOf(ModelInjectContract.COLUMN_PROFILE_JSON)
        val empty = MatrixCursor(columns)
        if (uri.path != "/${ModelInjectContract.PATH_ACTIVE}") return empty
        val ctx = context ?: return empty
        val json = activeProfileJson(DisguiseSettings(ctx)) ?: return empty
        return MatrixCursor(columns).apply { addRow(arrayOf(json)) }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != ModelInjectContract.METHOD_HEARTBEAT) {
            throw UnsupportedOperationException("ModelSpoofProfileProvider 不支持 call 方法：$method")
        }
        val ctx = context ?: return null
        val packageName = arg?.trim().orEmpty()
        if (packageName.isEmpty()) throw IllegalArgumentException("heartbeat 缺少目标包名")
        if (extras == null) throw IllegalArgumentException("heartbeat 缺少 extras")
        assertCallerOwnsPackage(ctx, packageName)
        val applied = extras.getInt(ModelInjectContract.EXTRA_APPLIED, -1)
        val failed = extras.getInt(ModelInjectContract.EXTRA_FAILED, -1)
        val verified = extras.getInt(ModelInjectContract.EXTRA_VERIFIED, -1)
        val at = extras.getLong(ModelInjectContract.EXTRA_AT, System.currentTimeMillis())
        InjectHeartbeatStore(ctx).record(packageName, applied, failed, verified, at)
        DiagnosticsLog.info(
            DiagnosticsLog.Kind.EFFECT_VERIFY,
            subject = "model-spoof-heartbeat",
            message = "$packageName applied=$applied failed=$failed verified=$verified at=$at",
        )
        return Bundle().apply { putBoolean(ModelInjectContract.EXTRA_OK, true) }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.${ModelInjectContract.AUTHORITY}"

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException(READ_ONLY)

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException(READ_ONLY)

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException(READ_ONLY)

    /**
     * 组装下发给模块的契约 JSON：
     * `{"schema":"abyss-model-inject-v1","targets":[...],"fields":{...},"deep":true}`。
     * 未下发档案 / 无目标 / 档案不可解析 → null（模块侧拿到空 cursor 即不注入）。
     */
    private fun activeProfileJson(settings: DisguiseSettings): String? {
        val profileId = settings.activeInjectProfileId
        if (profileId.isEmpty()) return null
        val targets = settings.injectTargets.filter { it.isNotBlank() }.sorted()
        if (targets.isEmpty()) return null
        val profile = ModelProfileResolver.resolve(profileId, settings) ?: return null
        val deep = settings.modelSpoofLevel == SpoofLevel.DEEP
        val fields = BuildFieldOverride.fieldMap(profile, deep)
        val fieldsJson = JSONObject()
        fields.forEach { (name, value) -> fieldsJson.put(name, value) }
        return JSONObject()
            .put("schema", ModelInjectPlan.SCHEMA)
            .put("targets", JSONArray(targets))
            .put("fields", fieldsJson)
            .put("deep", deep)
            .toString()
    }

    /** 回报包名必须属于调用方 uid（同进程自检 / 单测放行）—— 防伪造心跳。 */
    private fun assertCallerOwnsPackage(ctx: Context, packageName: String) {
        val callingUid = Binder.getCallingUid()
        if (callingUid == Process.myUid()) return
        val packages = ctx.packageManager.getPackagesForUid(callingUid)?.toSet().orEmpty()
        if (packageName !in packages) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.EFFECT_VERIFY,
                subject = "model-spoof-heartbeat",
                message = "拒绝伪造心跳：包名 $packageName 不属于调用方 uid=$callingUid（$packages）",
            )
            throw SecurityException("heartbeat 包名与调用方 uid 不符")
        }
    }

    private companion object {
        const val READ_ONLY = "ModelSpoofProfileProvider 只读（档案经机型伪装页面下发）"
    }
}
