package com.abyss.tools.feature.lantransfer.core

/**
 * 设备类型（协议 §7.1）：只用于界面图标，不影响协议行为。
 * 未知值回退 DESKTOP（上游同款）。
 */
enum class LsDeviceType(val wire: String) {
    MOBILE("mobile"),
    DESKTOP("desktop"),
    WEB("web"),
    HEADLESS("headless"),
    SERVER("server"),
    ;

    companion object {
        fun of(wire: String?): LsDeviceType =
            entries.firstOrNull { it.wire.equals(wire?.trim(), ignoreCase = true) } ?: DESKTOP
    }
}

/** 对端条目的来源（决定可信度口径：多播 / 扫描 / 注册 / 手输）。 */
enum class LsPeerSource { MULTICAST, SCAN, REGISTER, MANUAL }

/**
 * 局域网内的一个 LocalSend 成员。
 *
 * [fingerprint] 是对端**自述**的指纹（多播报文 / register 响应里的字段），
 * 未经 cryptographic 验证；只有经 [LsClient] 完成一次指纹固定的 TLS 握手后
 * 才可当作已验证身份（见 `LsClient.RegisterResult.verifiedFingerprint`）。
 */
data class LsPeer(
    val host: String,
    val port: Int,
    val tls: Boolean,
    val alias: String,
    val deviceModel: String? = null,
    val deviceType: LsDeviceType = LsDeviceType.DESKTOP,
    val fingerprint: String? = null,
    val version: String = LsProtocol.VERSION,
    val download: Boolean = false,
    val source: LsPeerSource = LsPeerSource.SCAN,
    val lastSeen: Long = 0L,
) {
    /** 去重键：同一地址 + 端口 + 协议视为同一成员。 */
    val key: String get() = "${if (tls) "https" else "http"}://$host:$port"

    /** 人话地址（页面展示 / 二维码内容）。 */
    val url: String get() = "$key"

    /**
     * 能否作为发送目标：地址与端口合法，且对端启用了加密（HTTPS）。
     * 关闭加密的 HTTP 对端只用于展示（宿主应用未开明文流量许可，连不上）。
     */
    val isUsable: Boolean
        get() = tls && LsIpv4.parse(host) != null && port in 1..65535

    companion object {
        fun of(
            host: String,
            info: LsInfoResponse,
            port: Int,
            tls: Boolean,
            source: LsPeerSource,
            now: Long = 0L,
        ): LsPeer? {
            if (LsIpv4.parse(host) == null || port !in 1..65535) return null
            if (info.alias.isBlank() || info.alias.length > LsProtocol.MAX_ALIAS_LENGTH) return null
            return LsPeer(
                host = host,
                port = port,
                tls = tls,
                alias = info.alias,
                deviceModel = info.deviceModel?.take(64),
                deviceType = LsDeviceType.of(info.deviceType),
                fingerprint = info.fingerprint.takeIf { it.isNotBlank() },
                version = info.version.take(LsProtocol.MAX_VERSION_LENGTH),
                download = info.download,
                source = source,
                lastSeen = now,
            )
        }
    }
}

/** 把 register / 多播报文里的对端自述信息校验并转成 [LsPeer]（fail-closed：任一必填项不合规即拒绝）。 */
fun LsRegisterRequest.toPeer(host: String, source: LsPeerSource, now: Long = 0L): LsPeer? {
    if (LsIpv4.parse(host) == null) return null
    if (alias.isBlank() || alias.length > LsProtocol.MAX_ALIAS_LENGTH) return null
    if (port !in 1..65535) return null
    val tls = when (protocol) {
        LsProtocol.PROTOCOL_HTTPS -> true
        LsProtocol.PROTOCOL_HTTP -> false
        else -> return null
    }
    if (fingerprint.isBlank() || fingerprint.length > LsProtocol.MAX_FINGERPRINT_LENGTH) return null
    return LsPeer(
        host = host,
        port = port,
        tls = tls,
        alias = alias,
        deviceModel = deviceModel?.take(64),
        deviceType = LsDeviceType.of(deviceType),
        fingerprint = fingerprint,
        version = version.take(LsProtocol.MAX_VERSION_LENGTH),
        download = download,
        source = source,
        lastSeen = now,
    )
}

/** 多播通告 → [LsPeer]（来源地址即对端地址，端口取报文里的 `port`）。 */
fun LsMulticastMessage.toPeer(host: String, source: LsPeerSource, now: Long = 0L): LsPeer? =
    LsRegisterRequest(
        alias = alias,
        version = version,
        deviceModel = deviceModel,
        deviceType = deviceType,
        fingerprint = fingerprint,
        port = port,
        protocol = protocol,
        download = download,
    ).toPeer(host, source, now)
