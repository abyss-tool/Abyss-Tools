package com.abyss.tools.feature.shizukukit

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** 发现到的一条无线调试服务（配对端口或连接端口）。 */
data class AdbWirelessService(
    val kind: Kind,
    val name: String,
    val host: String?,
    val port: Int,
) {
    enum class Kind { PAIRING, CONNECT }

    /** 「IP:端口」；主机未知时为 null。 */
    val address: String? get() = host?.let { if (it.contains(':')) "[$it]:$port" else "$it:$port" }
}

/**
 * 用系统 NSD（mDNS）发现本机无线调试的配对端口与连接端口（尽力而为）。
 *
 * 无线调试开启后，adbd 会在局域网登记 `_adb-tls-pairing._tcp` 与
 * `_adb-tls-connect._tcp` 两类服务，端口每次开启都会变。这里把它们找出来，
 * 向导就能自动填好地址，用户只需要看一眼配对码。发现不到时向导退回手动输入，
 * 绝不猜端口。
 *
 * 纪律：发现失败（系统不支持 / 权限 / 网络抖动）只影响「自动填地址」这一步，
 * 不抛到界面，也不写成「无线调试不可用」。回调用系统内部的 NSD 线程，
 * 结果只写进 [androidx.compose.runtime.MutableState]（写线程安全，Compose 按值收敛）。
 */
class AdbWirelessDiscovery(context: Context) {

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val listeners = mutableListOf<Pair<NsdManager.DiscoveryListener, AdbWirelessService.Kind>>()

    private val resolving = mutableSetOf<String>()

    /** 开始发现两类服务；每次集合变化回调一次（主线程安全由调用方保证）。 */
    fun start(onChange: (List<AdbWirelessService>) -> Unit) {
        val manager = nsd ?: return
        val found = linkedMapOf<String, AdbWirelessService>()
        for (kind in AdbWirelessService.Kind.entries) {
            val type = when (kind) {
                AdbWirelessService.Kind.PAIRING -> WirelessDebugGuide.PAIRING_SERVICE_TYPE
                AdbWirelessService.Kind.CONNECT -> WirelessDebugGuide.CONNECT_SERVICE_TYPE
            }
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    val key = "${kind.name}:${serviceInfo.serviceName}"
                    synchronized(found) {
                        found[key] = AdbWirelessService(kind, serviceInfo.serviceName, null, serviceInfo.port)
                    }
                    resolve(manager, kind, serviceInfo) { resolved ->
                        synchronized(found) {
                            found[key] = resolved
                            onChange(found.values.toList())
                        }
                    }
                    synchronized(found) { onChange(found.values.toList()) }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    val key = "${kind.name}:${serviceInfo.serviceName}"
                    synchronized(found) {
                        found.remove(key)
                        onChange(found.values.toList())
                    }
                }
            }
            listeners += listener to kind
            runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
    }

    private fun resolve(
        manager: NsdManager,
        kind: AdbWirelessService.Kind,
        info: NsdServiceInfo,
        onResolved: (AdbWirelessService) -> Unit,
    ) {
        val key = "${kind.name}:${info.serviceName}"
        synchronized(resolving) {
            if (!resolving.add(key)) return
        }
        runCatching {
            manager.resolveService(
                info,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        synchronized(resolving) { resolving.remove(key) }
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        synchronized(resolving) { resolving.remove(key) }
                        onResolved(
                            AdbWirelessService(
                                kind = kind,
                                name = serviceInfo.serviceName,
                                host = serviceInfo.host?.hostAddress,
                                port = serviceInfo.port,
                            ),
                        )
                    }
                },
            )
        }.onFailure { synchronized(resolving) { resolving.remove(key) } }
    }

    /** 停止发现并释放监听器（页面离开时调用）。 */
    fun stop() {
        val manager = nsd ?: return
        listeners.forEach { (listener, _) -> runCatching { manager.stopServiceDiscovery(listener) } }
        listeners.clear()
    }
}

/** 在组合里持续发现无线调试服务；离开页面即停止。 */
@Composable
fun rememberAdbWirelessServices(active: Boolean): State<List<AdbWirelessService>> {
    val context = LocalContext.current
    val services = remember { mutableStateOf(emptyList<AdbWirelessService>()) }
    DisposableEffect(active) {
        if (!active) return@DisposableEffect onDispose { }
        val discovery = AdbWirelessDiscovery(context.applicationContext)
        discovery.start { services.value = it }
        onDispose {
            discovery.stop()
            services.value = emptyList()
        }
    }
    return services
}
