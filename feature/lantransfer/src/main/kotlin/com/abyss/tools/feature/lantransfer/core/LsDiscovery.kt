package com.abyss.tools.feature.lantransfer.core

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.Locale

/**
 * UDP 多播发现（224.0.0.167:53317，纯 JVM）。
 *
 * 语义与上游一致：通告只「发」不「答」—— 收到别人的通告后，由应用层向对方
 * 发 `POST /register`（见 [LsClient.register]），对端地址 = 数据报来源地址，
 * 端口 = 报文里的 `port`。自己的通告按指纹过滤（多播回环）。
 *
 * 多播在很多路由器 / 省电驱动的 Wi-Fi 上不可靠，所以它只是加速通道；
 * 失败时调用方退回逐 IP 探测（[LsSubnet.candidates] + register）。
 */
class LsMulticastDiscovery(
    private val device: LsRegisterRequest,
    private val listener: Listener,
    private val port: Int = LsProtocol.MULTICAST_PORT,
) : Closeable {

    interface Listener {
        /** 收到别的设备的通告（[sourceHost] 是发送方地址）。 */
        fun onAnnouncement(sourceHost: String, message: LsMulticastMessage)

        /** 非致命诊断（人话）。 */
        fun onDiagnostic(message: String) {}
    }

    private var socket: MulticastSocket? = null

    @Volatile
    private var closed = false

    val isRunning: Boolean get() = socket != null && !closed

    /**
     * 绑定多播端口并加入多播组（每块可用的 IPv4 网卡各加入一次）。
     * 失败返回 Result.failure（端口被占 / 无网卡），调用方据此退回逐 IP 探测。
     */
    fun start(): Result<Unit> = runCatching {
        val created = MulticastSocket(null)
        try {
            created.reuseAddress = true
            created.soTimeout = RECEIVE_TIMEOUT_MS
            created.bind(InetSocketAddress(port))
            var joined = 0
            for (iface in ipv4Interfaces()) {
                try {
                    created.joinGroup(InetSocketAddress(groupAddress, 0), iface)
                    joined++
                } catch (e: IOException) {
                    // 单块网卡加入失败（无多播路由 / 驱动不支持）不影响其余网卡。
                    listener.onDiagnostic("网卡 ${iface.name} 无法加入多播组：${e.message}")
                }
            }
            if (joined == 0) throw IOException("没有可用的多播网卡")
            created.networkInterface = ipv4Interfaces().firstOrNull() ?: throw IOException("没有可用的网卡")
            socket = created
            Thread({ receiveLoop(created) }, "ls-multicast-recv").apply { isDaemon = true }.start()
        } catch (e: Exception) {
            created.close()
            throw e
        }
    }

    /** 向多播组发送一次通告（重复发送由调用方按 [ANNOUNCE_DELAYS_MS] 节奏进行）。 */
    fun announce() {
        val current = socket ?: return
        val payload = LsDiscovery.encodeAnnouncement(device)
        try {
            current.send(DatagramPacket(payload, payload.size, groupAddress, port))
        } catch (e: IOException) {
            listener.onDiagnostic("多播通告发送失败：${e.message}")
        }
    }

    override fun close() {
        closed = true
        socket?.close()
        socket = null
    }

    private fun receiveLoop(current: MulticastSocket) {
        val buffer = ByteArray(LsDiscovery.MAX_DATAGRAM)
        while (!closed) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                current.receive(packet)
            } catch (e: SocketTimeoutException) {
                continue
            } catch (e: SocketException) {
                // socket 已关闭（stop 时 close 触发）：退出循环。
                break
            } catch (e: IOException) {
                listener.onDiagnostic("多播接收出错：${e.message}")
                continue
            }
            val source = LsServer.normalizeHost(packet.address?.hostAddress ?: "")
            if (source.isEmpty()) continue
            val message = try {
                LsDiscovery.decodeAnnouncement(buffer.copyOf(packet.length))
            } catch (e: LsProtocolException) {
                // 不是 LocalSend 通告（别的应用也在用这个端口）：忽略，不算错误。
                continue
            }
            if (message.fingerprint == device.fingerprint) continue // 自己的回环
            listener.onAnnouncement(source, message)
        }
    }

    private val groupAddress: InetAddress get() = InetAddress.getByName(LsProtocol.MULTICAST_GROUP)

    companion object {
        /** 通告突发节奏（毫秒）：单包易丢，刚入网的设备也可能还没准备好应答。 */
        val ANNOUNCE_DELAYS_MS: LongArray = longArrayOf(100L, 500L, 2000L)
        private const val RECEIVE_TIMEOUT_MS = 1_000

        /** 可用于多播的网卡：已启用、非回环、非蜂窝、带 RFC 1918 IPv4 地址。 */
        fun ipv4Interfaces(): List<NetworkInterface> {
            val result = ArrayList<NetworkInterface>()
            val interfaces = try {
                NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            } catch (_: SocketException) {
                return emptyList()
            }
            for (iface in interfaces) {
                val usable = try {
                    iface.isUp && !iface.isLoopback && LsLocalNetwork.rank(iface.name) < LsLocalNetwork.RANK_CELLULAR
                } catch (_: SocketException) {
                    false
                }
                if (!usable) continue
                val hasLanIpv4 = iface.inetAddresses.asSequence().any {
                    it is java.net.Inet4Address && LsIpv4.isSiteLocal(LsIpv4.parse(it.hostAddress ?: "") ?: -1)
                }
                if (hasLanIpv4) result.add(iface)
            }
            return result.sortedBy { LsLocalNetwork.rank(it.name.lowercase(Locale.US)) }
        }
    }
}

/** 通告报文编解码（与 [LsProtocol] 的 JSON 口径同源）。 */
object LsDiscovery {
    /** UDP 数据报上限（IPv4 理论最大值）。 */
    const val MAX_DATAGRAM = 65_507

    fun encodeAnnouncement(device: LsRegisterRequest): ByteArray {
        val message = LsMulticastMessage(
            alias = device.alias,
            version = device.version,
            deviceModel = device.deviceModel,
            deviceType = device.deviceType,
            fingerprint = device.fingerprint,
            port = device.port,
            protocol = device.protocol,
            download = device.download,
            announce = true,
        )
        return LsProtocol.encode(message).toByteArray(Charsets.UTF_8)
    }

    fun decodeAnnouncement(bytes: ByteArray): LsMulticastMessage {
        if (bytes.isEmpty()) throw LsProtocolException("通告报文为空")
        if (bytes.size > MAX_DATAGRAM) throw LsProtocolException("通告报文过大")
        val message = LsProtocol.decode<LsMulticastMessage>(bytes)
        // 通告只用来「找到对方再回连 register」，字段合法性由回连结果裁决；
        // 这里只拦明显不可用的（无别名 / 无指纹 / 端口越界）。
        if (message.alias.isBlank() || message.alias.length > LsProtocol.MAX_ALIAS_LENGTH) {
            throw LsProtocolException("通告缺少设备别名")
        }
        if (message.fingerprint.isBlank()) throw LsProtocolException("通告缺少指纹")
        if (message.port !in 1..65535) throw LsProtocolException("通告端口非法")
        return message
    }
}
