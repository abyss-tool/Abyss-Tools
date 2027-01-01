package com.abyss.tools.nexus

import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.util.Log

/**
 * 常驻服务侧：把 [INexusRuntime] 的 Binder 交给宿主（与 Shizuku 的 BinderSender 同构）。
 *
 * 做法：经系统 `IActivityManager.getContentProviderExternal` 取得宿主的 [NexusBinderProvider]
 * （shell / root 身份有权这样做），再调用其 `call("sendBinder")`，把 Binder 放进 Bundle。
 * 不依赖 ServiceManager —— 正式版系统的 SELinux 不允许 shell 域向系统服务表添加服务。
 *
 * 兼容：`IContentProvider.call` 的形参在 Android 各版本不同，按版本选择（与 Shizuku
 * `IContentProviderUtils.callCompat` 同一张对照表）。本进程不受应用 hidden API 策略限制。
 * 任何一步失败都如实返回 false，不猜成功。
 */
object NexusBinderPusher {

    fun send(service: IBinder): Boolean = runCatching {
        val provider = acquireProvider() ?: run {
            Log.e(TAG, "host provider unavailable: ${NexusBinderProvider.AUTHORITY}")
            return false
        }
        val extras = Bundle().apply {
            putParcelable(NexusBinderProvider.EXTRA_BINDER, NexusBinderContainer(service))
        }
        val reply = callProvider(provider, extras) ?: run {
            Log.e(TAG, "host provider returned no reply")
            return false
        }
        val accepted = reply.getBoolean(NexusBinderProvider.EXTRA_ACCEPTED, false)
        Log.i(TAG, "binder handed to host: accepted=$accepted")
        accepted
    }.getOrElse {
        Log.e(TAG, "hand binder to host failed: ${it.message ?: it.javaClass.simpleName}")
        false
    }

    /** 取得宿主 Provider 的代理（`ContentProviderHolder.provider`）；取不到返回 null。 */
    private fun acquireProvider(): Any? {
        val manager = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null) ?: return null
        // 理由：各版本形参个数不同（Android 14 起多一个 int），按类型逐个填值而不是写死签名
        val method = manager.javaClass.methods.firstOrNull { it.name == "getContentProviderExternal" } ?: return null
        var strings = 0
        val args: Array<Any?> = method.parameterTypes.map<Any?> { type ->
            when (type) {
                String::class.java -> if (strings++ == 0) NexusBinderProvider.AUTHORITY else TAG
                Int::class.javaPrimitiveType -> 0
                IBinder::class.java -> null
                else -> null
            }
        }.toTypedArray()
        val holder = method.invoke(manager, *args) ?: return null
        val providerField = holder.javaClass.fields.firstOrNull { it.name == "provider" } ?: return null
        return providerField.get(holder)
    }

    private fun callProvider(provider: Any, extras: Bundle): Bundle? {
        val packageName = NexusServiceManager.HOST_PACKAGE
        val authority = NexusBinderProvider.AUTHORITY
        val method = NexusBinderProvider.METHOD_SEND_BINDER
        val candidates = provider.javaClass.methods.filter { it.name == "call" }
        val (chosen, args) = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val target = candidates.firstOrNull {
                    it.parameterCount == 5 && it.parameterTypes[0].name.endsWith("AttributionSource")
                } ?: return null
                target to arrayOf<Any?>(attributionSource(packageName), authority, method, null, extras)
            }
            Build.VERSION.SDK_INT == Build.VERSION_CODES.R -> {
                val target = candidates.firstOrNull { it.parameterCount == 6 } ?: return null
                target to arrayOf<Any?>(packageName, null, authority, method, null, extras)
            }
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
                val target = candidates.firstOrNull {
                    it.parameterCount == 5 && it.parameterTypes[0] == String::class.java
                } ?: return null
                target to arrayOf<Any?>(packageName, authority, method, null, extras)
            }
            else -> {
                val target = candidates.firstOrNull { it.parameterCount == 4 } ?: return null
                target to arrayOf<Any?>(packageName, method, null, extras)
            }
        }
        return chosen.invoke(provider, *args) as? Bundle
    }

    /** Android 12+ 的调用来源对象：以本进程 uid 与宿主包名构造。 */
    private fun attributionSource(packageName: String): Any {
        val builder = Class.forName("android.content.AttributionSource\$Builder")
            .getConstructor(Int::class.javaPrimitiveType)
            .newInstance(Process.myUid())
        builder.javaClass.getMethod("setPackageName", String::class.java).invoke(builder, packageName)
        return builder.javaClass.getMethod("build").invoke(builder)
    }

    private const val TAG = "NEXUS"
}
