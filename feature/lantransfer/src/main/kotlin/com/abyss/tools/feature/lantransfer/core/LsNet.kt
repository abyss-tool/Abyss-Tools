package com.abyss.tools.feature.lantransfer.core

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import java.util.Locale

/**
 * IPv4 工具（无符号 32 位整数表示；纯 JVM）。
 */
object LsIpv4 {
    /** 严格解析点分十进制（四段、0..255、不允许前导零与多余字符）。 */
    fun parse(text: String): Int? {
        val parts = text.trim().split('.')
        if (parts.size != 4) return null
        var result = 0
        for (part in parts) {
            if (part.isEmpty() || part.length > 3 || part.any { it !in '0'..'9' }) return null
            if (part.length > 1 && part[0] == '0') return null
            val value = part.toInt()
            if (value > 255) return null
            result = (result shl 8) or value
        }
        return result
    }

    fun format(value: Int): String =
        "${value ushr 24 and 0xFF}.${value ushr 16 and 0xFF}.${value ushr 8 and 0xFF}.${value and 0xFF}"

    /** RFC 1918 私有地址（10/8、172.16/12、192.168/16）—— 局域网的判定口径。 */
    fun isSiteLocal(value: Int): Boolean {
        val first = value ushr 24 and 0xFF
        val second = value ushr 16 and 0xFF
        return first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168)
    }

    /** 无符号距离（|a - b|）。 */
    fun distance(a: Int, b: Int): Long =
        Math.abs((a.toLong() and 0xFFFFFFFFL) - (b.toLong() and 0xFFFFFFFFL))

    /** 前缀长度对应的子网掩码（prefix=0 → 0，prefix=32 → 全 1）。 */
    fun mask(prefix: Int): Int = when {
        prefix <= 0 -> 0
        prefix >= 32 -> -1
        else -> -1 shl (32 - prefix)
    }
}

/**
 * 一个 IPv4 子网内的可探测主机枚举（逐 IP 探测兜底的数据源）。
 */
data class LsSubnet(val address: Int, val prefix: Int) {

    /**
     * 子网内除本机以外的可探测主机（排除网络地址与广播地址），升序。
     *
     * 主机数不超过 [limit] 时全量返回；超过时只取离本机最近的 [limit] 个
     * （/16 以上的大子网逐 IP 探测不现实，窗口之外留空，页面如实告知「仅探测了邻近主机」）。
     */
    fun candidates(limit: Int, exclude: Set<Int> = emptySet()): List<Int> {
        if (prefix !in 0..32 || limit <= 0) return emptyList()
        if (prefix == 32) return emptyList()
        if (prefix == 31) {
            val network = address and LsIpv4.mask(31)
            return listOf(network, network or 1).filter { it != address && it !in exclude }
        }
        val mask = LsIpv4.mask(prefix)
        val networkLong = (address and mask).toLong() and 0xFFFFFFFFL
        val broadcastLong = networkLong + (1L shl (32 - prefix)) - 1L
        val selfLong = address.toLong() and 0xFFFFFFFFL
        val hostCount = broadcastLong - networkLong - 1L

        val pool: List<Long> = if (hostCount <= limit) {
            (networkLong + 1 until broadcastLong).toList()
        } else {
            // 以本机为中心向两侧扩展取窗口，再裁到子网主机范围内。
            val half = limit / 2 + 1
            val window = ArrayList<Long>(limit * 2 + 2)
            for (delta in 0..half) {
                window.add(selfLong + delta)
                if (delta > 0) window.add(selfLong - delta)
            }
            window
        }
        return pool.asSequence()
            .filter { it != selfLong && it > networkLong && it < broadcastLong }
            .map { it.toInt() }
            .filter { it !in exclude }
            .distinct()
            .sortedBy { Math.abs(it.toLong() - selfLong) }
            .take(limit)
            .sorted()
            .toList()
    }
}

/** 本机的一个局域网 IPv4 地址（网卡名 + 地址 + 前缀长度）。 */
data class LsLocalAddress(
    val interfaceName: String,
    val address: Int,
    val prefix: Int,
) {
    val host: String get() = LsIpv4.format(address)
    val subnet: LsSubnet get() = LsSubnet(address, prefix)
}

/**
 * 本机局域网地址枚举（NetworkInterface，无需 ACCESS_WIFI_STATE）。
 */
object LsLocalNetwork {

    /** 蜂窝网卡档位：不监听、不探测（不属于局域网）。 */
    const val RANK_CELLULAR = 3

    /** 网卡优先级：越小越优先（Wi-Fi > 以太网 / USB > 其它 > 蜂窝）。 */
    fun rank(interfaceName: String): Int {
        val name = interfaceName.lowercase(Locale.US)
        return when {
            name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap") ||
                name.startsWith("softap") || name.startsWith("wifi") -> 0
            name.startsWith("eth") || name.startsWith("en") || name.startsWith("usb") ||
                name.startsWith("rndis") || name.startsWith("ncm") -> 1
            name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("seth") ||
                name.startsWith("pdp") || name.startsWith("cc2mni") -> RANK_CELLULAR
            else -> 2
        }
    }

    /**
     * 全部「已启用 + 非回环 + 非蜂窝 + RFC 1918 IPv4」的地址，按网卡优先级排序。
     * 枚举失败（协议栈异常）返回空表 —— 调用方据此如实提示「未连接局域网」。
     */
    fun localIpv4(): List<LsLocalAddress> {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces() ?: return emptyList()
        } catch (_: SocketException) {
            // 枚举入口即失败视同「没有局域网地址」：调用方按空表如实提示。
            return emptyList()
        }
        val result = ArrayList<LsLocalAddress>()
        for (iface in interfaces) {
            // 单块网卡的状态读取失败只跳过该网卡，不拖垮其余网卡的枚举。
            val usable = try {
                iface.isUp && !iface.isLoopback
            } catch (_: SocketException) {
                false
            }
            if (!usable) continue
            if (rank(iface.name) >= RANK_CELLULAR) continue
            for (addr in iface.interfaceAddresses) {
                val inet = addr.address
                if (inet !is Inet4Address) continue
                val packed = pack(inet.address)
                if (packed == null || !LsIpv4.isSiteLocal(packed)) continue
                val prefix = addr.networkPrefixLength.toInt().coerceIn(0, 32)
                result.add(LsLocalAddress(iface.name, packed, prefix))
            }
        }
        return result.sortedWith(compareBy({ rank(it.interfaceName) }, { it.interfaceName }))
    }

    /** 首选地址（Wi-Fi 优先）。 */
    fun preferred(): LsLocalAddress? = localIpv4().firstOrNull()

    private fun pack(bytes: ByteArray): Int? {
        if (bytes.size != 4) return null
        var value = 0
        for (b in bytes) value = (value shl 8) or (b.toInt() and 0xFF)
        return value
    }
}
