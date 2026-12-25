package com.abyss.tools.feature.netaudit

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import com.abyss.tools.core.shell.NetHealthVerdict

/**
 * 零权限本机链路读数（N-NET-002）：应用自身经 ConnectivityManager /
 * TrafficStats 即可读到的网络事实，不依赖 Shizuku —— 未授权时诊断页
 * 仍有真实读数可看。读不到的字段保持 null，页面按「未读到」如实展示。
 */
internal data class LocalNetSnapshot(
    val linkType: NetHealthVerdict.LinkType,
    val interfaceName: String?,
    val mtu: Int?,
    val metered: Boolean?,
    val vpnActive: Boolean,
    /** 开机以来整机流量（TrafficStats 系统口径）。 */
    val totalRxBytes: Long?,
    val totalTxBytes: Long?,
    /** 本应用自身 uid 的流量。 */
    val appRxBytes: Long?,
    val appTxBytes: Long?,
) {
    fun toLink(): NetHealthVerdict.LocalLink = NetHealthVerdict.LocalLink(
        type = linkType,
        metered = metered,
        vpnActive = vpnActive,
    )
}

/**
 * 本机链路读取器：全部是普通权限即可读的平台 API（清单已声明
 * ACCESS_NETWORK_STATE），零新增权限、零网络请求。
 */
internal object LocalNetReader {

    /** TrafficStats 的「不支持」哨兵值。 */
    private const val UNSUPPORTED = -1L

    @Suppress("DEPRECATION") // LinkProperties.mtu：API 35 起弃用但全版本可用（minSdk 26 不做分支）
    fun read(context: Context): LocalNetSnapshot {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val network = cm?.activeNetwork
        val capabilities = if (cm != null && network != null) {
            runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
        } else {
            null
        }
        val link = if (cm != null && network != null) {
            runCatching { cm.getLinkProperties(network) }.getOrNull()
        } else {
            null
        }

        val vpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val linkType = when {
            capabilities == null -> if (network == null) NetHealthVerdict.LinkType.NONE else NetHealthVerdict.LinkType.UNKNOWN

            vpn -> NetHealthVerdict.LinkType.VPN

            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetHealthVerdict.LinkType.WIFI

            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetHealthVerdict.LinkType.ETHERNET

            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetHealthVerdict.LinkType.CELLULAR

            else -> NetHealthVerdict.LinkType.UNKNOWN
        }

        val uid = context.applicationInfo.uid
        return LocalNetSnapshot(
            linkType = linkType,
            interfaceName = link?.interfaceName,
            mtu = link?.mtu?.takeIf { it > 0 },
            metered = capabilities?.let { !it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) },
            vpnActive = vpn,
            totalRxBytes = TrafficStats.getTotalRxBytes().takeIf { it > UNSUPPORTED },
            totalTxBytes = TrafficStats.getTotalTxBytes().takeIf { it > UNSUPPORTED },
            appRxBytes = TrafficStats.getUidRxBytes(uid).takeIf { it > UNSUPPORTED },
            appTxBytes = TrafficStats.getUidTxBytes(uid).takeIf { it > UNSUPPORTED },
        )
    }
}
