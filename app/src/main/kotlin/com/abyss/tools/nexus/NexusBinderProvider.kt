package com.abyss.tools.nexus

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.Log

/**
 * 常驻服务把 Binder 交给宿主的入口（与 Shizuku 的 ShizukuProvider 同构）。
 *
 * 流程：`abyss_nexusd` 启动后经系统 `getContentProviderExternal` 取得本 Provider，
 * 以 `sendBinder` 方法把 [INexusRuntime] 的 Binder
 * 放进 Bundle 交过来；这里只做两件事 —— 核对调用方身份、交给 [NexusBinderRegistry] 核对
 * Binder 身份并登记。本 Provider 不提供任何数据，其余方法一律空实现。
 *
 * 为什么不用 ServiceManager：见 [NexusBinderRegistry]。
 */
class NexusBinderProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = null

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    @Deprecated("Deprecated in Java")
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = receive(method, extras)

    override fun call(authority: String, method: String, arg: String?, extras: Bundle?): Bundle? =
        receive(method, extras)

    private fun receive(method: String?, extras: Bundle?): Bundle? {
        val callingUid = android.os.Binder.getCallingUid()
        // 理由：方法名或调用方不符时按「没有这个方法」处理，不透露任何状态
        if (method != METHOD_SEND_BINDER) return null
        if (callingUid != ROOT_UID && callingUid != SHELL_UID && callingUid != Process.myUid()) {
            Log.w(TAG, "sendBinder rejected: callingUid=$callingUid")
            return null
        }
        val container = runCatching {
            // 理由：经 Binder 收到的 Bundle 默认用引导类加载器解包，找不到应用类；必须先指到应用的类加载器
            extras?.setClassLoader(NexusBinderProvider::class.java.classLoader)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras?.getParcelable(EXTRA_BINDER, NexusBinderContainer::class.java)
            } else {
                // 理由：带类型参数的 getParcelable 是 API 33 才有的；低版本只能用已弃用的无类型形态，取出后由调用方按类型校验
                @Suppress("DEPRECATION")
                extras?.getParcelable<NexusBinderContainer>(EXTRA_BINDER)
            }
        }.getOrNull() // 理由：解包失败（类型不符 / Bundle 损坏）等同「没有交来 Binder」，按未接收返回 false，不让宿主进程崩溃
        val binder = container?.binder
        val accepted = binder != null && NexusBinderRegistry.accept(binder)
        return Bundle().apply { putBoolean(EXTRA_ACCEPTED, accepted) }
    }

    companion object {
        const val AUTHORITY: String = "com.abyss.tools.nexus.binder"
        const val METHOD_SEND_BINDER: String = "sendBinder"
        const val EXTRA_BINDER: String = "com.abyss.tools.nexus.extra.BINDER"
        const val EXTRA_ACCEPTED: String = "accepted"
        private const val TAG = "NEXUS"
        private const val ROOT_UID = 0
        private const val SHELL_UID = 2000
    }
}
