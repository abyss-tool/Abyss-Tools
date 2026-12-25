package com.abyss.tools.core.shell

/**
 * 诊断提示（N-NET-002，规格《网速优化完整方案》§3.5 E2 的可读化）。
 *
 * 这是什么：把 [NetDiagCommands.NetHealthSnapshot] 与本机零权限链路事实
 * 映射成几条**基于读数的工程提示**。这不是测速，也不给速率承诺 ——
 * 吞吐由运营商、路由器与对端服务器决定，本工具只调整解析、后台策略
 * 与观测（规格 §0 结论）。
 *
 * 文案红线（规格 §4.1 / §7 门禁 2）：提示文案只描述「读数是什么 / 可以
 * 调什么 / 调了之后改变的是哪一层」，禁止出现提速 / 加速 / 带宽提升类
 * 表述 —— 由 NetHealthVerdictTest 对全部文案做机器断言。
 *
 * 纯函数、零 Android 依赖，可单测。
 */
object NetHealthVerdict {

    /** 本机当前链路类型（页面用 ConnectivityManager 零权限读得后映射到此枚举）。 */
    enum class LinkType(val label: String) {
        WIFI("Wi‑Fi"),
        CELLULAR("移动数据"),
        ETHERNET("以太网"),
        VPN("VPN 隧道"),
        NONE("未联网"),
        UNKNOWN("未知"),
    }

    /** 提示语气：良好 / 可改善 / 偏弱 / 中性提示（页面按语气取色与图标）。 */
    enum class Tone(val label: String) {
        GOOD("良好"),
        FAIR("可改善"),
        POOR("偏弱"),
        INFO("提示"),
    }

    /** 一条诊断提示：稳定 id（页面列表 key）+ 语气 + 标题 + 一句解释。 */
    data class Suggestion(
        val id: String,
        val tone: Tone,
        val title: String,
        val detail: String,
    )

    /** 本机链路事实（零权限读数；读不到的字段为 null / UNKNOWN）。 */
    data class LocalLink(
        val type: LinkType,
        /** 计量网络（移动数据 / 热点）；读不到 → null。 */
        val metered: Boolean?,
        val vpnActive: Boolean,
    )

    /** 页脚诚实声明（常驻诊断页，不随加载状态消失）。 */
    const val HONEST_NOTE = "本页不做速率承诺：吞吐由运营商、路由器与对端服务器决定，这里只调整解析、后台策略与观测。"

    /** RSSI 分档阈值（dBm）：≥ [RSSI_GOOD] 良好；≤ [RSSI_POOR] 偏弱；中间为一般。 */
    const val RSSI_GOOD = -60
    const val RSSI_POOR = -75

    /**
     * 由诊断快照与本机链路事实生成提示。任一输入为 null（读不到）时，
     * 对应规则跳过或退为「未读到」提示 —— 绝不拿默认值顶替读数。
     */
    fun evaluate(
        health: NetDiagCommands.NetHealthSnapshot?,
        local: LocalLink?,
    ): List<Suggestion> {
        val result = mutableListOf<Suggestion>()

        if (local?.vpnActive == true) {
            result += Suggestion(
                id = "vpn",
                tone = Tone.INFO,
                title = "流量经 VPN 隧道转发",
                detail = "封装与加密计算会拉低吞吐，属协议代价而非故障",
            )
        }

        val wifi = health?.wifi
        if (wifi != null) {
            val rssi = wifi.rssiDbm
            if (rssi != null) {
                val (tone, title, detail) = when {
                    rssi >= RSSI_GOOD -> Triple(
                        Tone.GOOD,
                        "Wi‑Fi 信号良好",
                        "当前信号强度不足以构成瓶颈",
                    )

                    rssi > RSSI_POOR -> Triple(
                        Tone.FAIR,
                        "Wi‑Fi 信号一般",
                        "可靠近路由器或调整摆放位置",
                    )

                    else -> Triple(
                        Tone.POOR,
                        "Wi‑Fi 信号偏弱",
                        "优先调整位置，其次检查路由器频段与信道",
                    )
                }
                result += Suggestion(id = "wifi-rssi", tone = tone, title = title, detail = detail)
            }
            if (wifi.band == "2.4 GHz") {
                result += Suggestion(
                    id = "wifi-band",
                    tone = Tone.FAIR,
                    title = "当前连在 2.4 GHz 频段",
                    detail = "该频段易受干扰，可在路由器侧优先 5 GHz 或 6 GHz",
                )
            }
            val speed = wifi.linkSpeedMbps
            if (speed != null && rssi != null && rssi >= RSSI_GOOD && speed < 100) {
                result += Suggestion(
                    id = "wifi-speed",
                    tone = Tone.INFO,
                    title = "协商速率偏低",
                    detail = "信号不弱但速率低，可检查路由器频宽设置",
                )
            }
        } else if (local?.type == LinkType.WIFI) {
            result += Suggestion(
                id = "wifi-unread",
                tone = Tone.INFO,
                title = "未读到 Wi‑Fi 连接读数",
                detail = "该 ROM 的诊断输出形态未被识别，读数不可用",
            )
        }

        when (health?.privateDns?.mode) {
            null -> Unit // 探针失败或模式未知：页面另有失败提示，这里不猜

            NetDiagCommands.PrivateDnsMode.HOSTNAME -> result += Suggestion(
                id = "private-dns-on",
                tone = Tone.GOOD,
                title = "私有 DNS 已加密解析",
                detail = "仅解析环节受保护，下载与视频速度不受影响",
            )

            else -> result += Suggestion(
                id = "private-dns-off",
                tone = Tone.FAIR,
                title = "私有 DNS 未指定主机",
                detail = "可启用境内 DoT 加密解析，防劫持且不改变带宽",
            )
        }

        when (health?.dataSaver) {
            true -> result += Suggestion(
                id = "data-saver-on",
                tone = Tone.INFO,
                title = "流量节省已开启",
                detail = "未加白名单的应用在移动数据下不再后台联网",
            )

            false -> result += Suggestion(
                id = "data-saver-off",
                tone = Tone.INFO,
                title = "流量节省未开启",
                detail = "后台竞争明显时可开启，仅腾让不提升带宽",
            )

            null -> Unit
        }

        if (health?.wifiScanAlwaysAllowed == true) {
            result += Suggestion(
                id = "wifi-scan",
                tone = Tone.INFO,
                title = "Wi‑Fi 扫描节流已关闭",
                detail = "后台扫描更频繁，发现与漫游更及时，耗电略增",
            )
        }

        return result
    }
}
