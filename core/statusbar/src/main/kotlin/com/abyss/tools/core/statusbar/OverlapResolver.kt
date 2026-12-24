package com.abyss.tools.core.statusbar

import kotlin.math.roundToInt

/**
 * N-SBAR-002 · 重叠裁决器（纯 JVM，唯一裁决出口）。
 *
 * 裁决插在 [BarContentBuilder] **之前**、在 `addView` **之前**：渲染器与布局器
 * 不再直接读契约的功能开关决定「画不画」，只消费 [OverlapDecision]。
 *
 * 规则（按优先级，fail-closed；编号见 N-SBAR-002 §5.2）：
 *  - R0 单活所有权：信号显示伪装持有覆盖层 → `DROP_OVERLAY`；
 *  - R1 几何可信度：L2 估算一律按 L3 处理 —— 只保留加法项、只落中间空档；
 *  - R2 严格避让：全部落位只在安全空档 `S` 内，与占用区相交的 placement 一律剔除；
 *  - R3 复刻项许可：时钟 / 电量 / 信号 / Wi-Fi 仅当对应系统图标**被可信隐藏**才画；
 *  - R4 遮罩精确化：遮罩只画校准区（L0）且染色可信；估算位置绝不用于遮罩；
 *  - R5 皮肤底色：几何不足信时不画底色；
 *  - R6 通知小图标位已显示深渊图标时，覆盖层不再重复绘制（`BOTH` 为显式两处）；
 *  - R8 无安全空档 / 全部落位被裁 → `DROP_OVERLAY`（自动兜底由 planLaunch 承担）；
 *  - R9 每条裁剪 / 降级 / 拦截都有 [OverlapReason]（首条上屏、全部进诊断）。
 */
enum class OverlapAction(val label: String) {
    KEEP_OVERLAY("按裁决显示"),
    DEGRADE_TO_SAFE("已降级到安全内容"),
    DROP_OVERLAY("覆盖层未启动"),
}

/** 一条裁决人话：[message] 上屏，[detail] 进诊断（不含设备标识）。 */
data class OverlapReason(val message: String, val detail: String? = null)

/** 状态栏覆盖层窗口的所有权（恒单活；`overlap.maxOverlayOwners = 1`）。 */
enum class OverlayOwnerState {
    NONE,
    /** 状态栏调整（本功能）持有。 */
    SBAR_TUNING,
    /** 信号显示伪装（FEAT-030）持有 —— 优先级更高，本功能让贤。 */
    SIGNAL_DISGUISE,
}

/**
 * 系统图标黑名单读回：[matches] = `icon_blacklist` 读回值与期望**完全相等**；
 * [hidden] = 读回值里确实在列的图标。读回不一致一律不放行复刻项（SHL-009）。
 */
data class IconBlacklistReadback(val matches: Boolean, val hidden: Set<SystemIconId>) {
    companion object {
        private fun hiddenOf(raw: String?): Set<SystemIconId> =
            IconBlacklistPlan.parse(raw).mapNotNull { key -> SystemIconId.entries.firstOrNull { it.key == key } }.toSet()

        /** 黑名单显示面的口径：读回值须与期望**完全相等**（少一个 / 多一个都不算）。 */
        fun of(raw: String?, expected: Collection<SystemIconId>): IconBlacklistReadback =
            IconBlacklistReadback(matches = IconBlacklistPlan.matches(raw, expected), hidden = hiddenOf(raw))

        /**
         * 覆盖层裁决口径：契约点名的图标**都**在读回值里即视为隐藏到位 ——
         * 系统原有的其它黑名单项不是本次写入的，不应让复刻项因此被误裁。
         * 没点名任何图标时恒为 false（无可信隐藏可言）。
         */
        fun coversOf(raw: String?, required: Collection<SystemIconId>): IconBlacklistReadback {
            val parsed = IconBlacklistPlan.parse(raw)
            val wanted = required.map { it.key }.toSet()
            return IconBlacklistReadback(matches = wanted.isNotEmpty() && parsed.containsAll(wanted), hidden = hiddenOf(raw))
        }
    }
}

/** Android 侧量好的待排布条目（px）；供裁决器做落位级判定（R2 / R8）。 */
data class OverlapItems(
    val widthPx: Float,
    val heightPx: Float,
    val paddingPx: Float,
    val gapPx: Float,
    val clockAlign: HorizAlign,
    val leading: List<BarItem>,
    val trailing: List<BarItem>,
    val clock: BarItem?,
    val wantMarquee: Boolean,
    val minMarqueePx: Float,
)

/** 一次重叠裁决（帧内事实，**不回写契约**：契约是用户配置真相源，裁决是运行时事实）。 */
data class OverlapDecision(
    val action: OverlapAction,
    /** 裁剪后的功能开关（只影响本帧绘制）。 */
    val effectiveFeatures: FeatureFlags,
    /** 裁决时刻可通过的落位（全部与占用区 `O` 不相交）。 */
    val allowedPlacements: List<BarPlacement>,
    /** 被裁条目与逐条人话（功能级 + 几何级）。 */
    val blocked: List<Pair<BarItemKey, OverlapReason>>,
    /** 仅 MASK + 校准区 + 染色可信时非空。 */
    val maskRects: List<RectPx>,
    val drawSkin: Boolean,
    val reasons: List<OverlapReason>,
    val geometryFingerprint: String,
    /** 裁决后仍在生效的禁绘区（渲染帧内重排用）。 */
    val forbidden: List<RectPx>,
    val trust: TrustLevel,
) {
    val blockedKeys: Set<BarItemKey> get() = blocked.map { it.first }.toSet()

    companion object {
        /** 全部不画（DROP / 摘窗后的占位裁决）。 */
        val NOTHING = FeatureFlags(netSpeed = false, barSkin = false)

        fun dropped(fingerprint: String, reason: OverlapReason): OverlapDecision = OverlapDecision(
            OverlapAction.DROP_OVERLAY, NOTHING, emptyList(), emptyList(), emptyList(), false,
            listOf(reason), fingerprint, emptyList(), TrustLevel.L3_UNKNOWN,
        )

        /**
         * 「无占用区」裁决：应用内实时条 / 预览不在状态栏区域，全量放行、不画遮罩、
         * 无禁区。渲染器只认裁决这一个入口，所以这里也给一份，而不是让渲染器
         * 另开一条直接读契约开关的路径。
         */
        fun unrestricted(contract: StatusBarContract): OverlapDecision = OverlapDecision(
            OverlapAction.KEEP_OVERLAY, contract.features, emptyList(), emptyList(), emptyList(), drawSkin = false,
            emptyList(), "", emptyList(), TrustLevel.L1_PLATFORM,
        )
    }
}

/**
 * 进程内单活闸门：两个覆盖层服务（状态栏调整 / 信号显示伪装）同进程共用，
 * 先登记先持有；后来者要么被拒（状态栏调整遇信号伪装），要么请持有者让贤后再挂。
 * 持久化由状态栏侧经 [observe] 登记（伪装模块零 SharedPreferences 耦合）。
 */
object OverlayOwnerGate {

    private val lock = Any()
    @Volatile private var owner: OverlayOwnerState = OverlayOwnerState.NONE
    @Volatile private var signalDisguiseAttached: Boolean = false
    private var revokeHook: (() -> Unit)? = null
    private var changeSink: ((OverlayOwnerState) -> Unit)? = null

    fun current(): OverlayOwnerState = owner

    /** 信号显示伪装覆盖层是否在屏（独立于所有权的事实位，供 R0 双重读回）。 */
    fun signalDisguiseActive(): Boolean = signalDisguiseAttached

    /** 状态栏调整自身是否持有（读回断言用）。 */
    fun heldByStatusBarTuning(): Boolean = owner == OverlayOwnerState.SBAR_TUNING

    /**
     * 登记所有权：空闲或本就是自己 → 成功；他人持有 → 失败（**不抢占**）。
     * [onRevoked]：他人请求让贤时被同步调用的让贤回调（持有者必须在其中释放）。
     */
    fun tryClaim(who: OverlayOwnerState, onRevoked: (() -> Unit)? = null): Boolean {
        require(who != OverlayOwnerState.NONE) { "所有权登记方不能是 NONE" }
        val ok = synchronized(lock) {
            if (owner != OverlayOwnerState.NONE && owner != who) return false
            owner = who
            revokeHook = onRevoked
            true
        }
        if (ok) changeSink?.invoke(who)
        return ok
    }

    /** 只有持有者本人能释放；重复释放无害。返回是否确实由本方释放。 */
    fun release(who: OverlayOwnerState): Boolean {
        val released = synchronized(lock) {
            if (owner != who) return false
            owner = OverlayOwnerState.NONE
            revokeHook = null
            true
        }
        if (released) changeSink?.invoke(OverlayOwnerState.NONE)
        return released
    }

    /**
     * 请当前持有者让贤（同步调用其让贤回调，主线程调用）。[requester] 是发起方：
     * 自己就是持有者时不调自己的让贤回调（重新挂窗不该把自己停掉）。
     * 返回所有权对发起方是否可用：无人持有 / 已空出 / 本就归发起方 → true。
     */
    fun revoke(requester: OverlayOwnerState): Boolean {
        require(requester != OverlayOwnerState.NONE) { "发起让贤方不能是 NONE" }
        val hook = synchronized(lock) { revokeHook.takeIf { owner != requester } }
        if (hook != null) hook()
        return owner == OverlayOwnerState.NONE || owner == requester
    }

    /** 状态栏侧登记持久化出口（回调在调用线程同步执行，不得抛出）。 */
    fun observe(sink: ((OverlayOwnerState) -> Unit)?) {
        synchronized(lock) { changeSink = sink }
    }

    fun noteSignalDisguise(attached: Boolean) {
        signalDisguiseAttached = attached
    }

    /** 进程级复位（仅单测使用）。 */
    fun resetForTest() {
        synchronized(lock) {
            owner = OverlayOwnerState.NONE
            signalDisguiseAttached = false
            revokeHook = null
        }
    }
}

object OverlapResolver {

    /**
     * 复刻项：系统状态栏已有的图标，覆盖层再画一份就是重叠（R3 裁剪对象）。
     * [iconLabel] 指系统那枚图标，[label] 指覆盖层自绘的那一件。
     */
    private data class Replica(
        val key: BarItemKey,
        val iconLabel: String,
        val label: String,
        val cut: (FeatureFlags) -> FeatureFlags,
    )

    private val REPLICAS = listOf(
        Replica(BarItemKey.CLOCK, "时钟", "时钟") { it.copy(clock = false) },
        Replica(BarItemKey.BATTERY, "电量图标", "电量") { it.copy(battery = false) },
        Replica(BarItemKey.SIGNAL, "信号图标", "信号格") { it },
        Replica(BarItemKey.WIFI, "Wi-Fi 图标", "Wi-Fi") { it },
    )

    /**
     * 裁决纯函数。
     *
     * @param owner 覆盖层所有权读回
     * @param blacklistReadback 系统图标黑名单读回（非黑名单模式传空读回）
     * @param signalDisguiseActive 信号显示伪装在屏的事实位（与 [owner] 双重读回）
     * @param items 落位输入；null = 仅做功能级裁决（规划期 / 挂窗前预判）
     * @param notificationSmallIconActive 通知小图标位是否正在显示深渊图标（R6）
     */
    fun resolve(
        contract: StatusBarContract,
        geometry: StatusBarGeometry,
        owner: OverlayOwnerState,
        blacklistReadback: IconBlacklistReadback,
        signalDisguiseActive: Boolean,
        items: OverlapItems? = null,
        notificationSmallIconActive: Boolean = false,
    ): OverlapDecision {
        val reasons = ArrayList<OverlapReason>()
        val blocked = ArrayList<Pair<BarItemKey, OverlapReason>>()
        val fingerprint = geometry.fingerprint
        val flags = contract.features
        val overlap = contract.overlap
        val hiding = contract.iconHiding

        fun drop(message: String, detail: String?): OverlapDecision {
            reasons += OverlapReason(message, detail)
            return OverlapDecision(
                OverlapAction.DROP_OVERLAY, OverlapDecision.NOTHING, emptyList(), blocked.toList(), emptyList(), false,
                reasons.toList(), fingerprint, emptyList(), geometry.trust,
            )
        }
        // R0 单活所有权：信号显示伪装优先，本功能让贤
        if (owner == OverlayOwnerState.SIGNAL_DISGUISE || signalDisguiseActive) {
            return drop(
                "信号显示伪装已占用状态栏覆盖层，已改用通知行 / 小组件 / 应用内条",
                "R0 overlay_owner=${owner.name} signal_disguise_active=$signalDisguiseActive",
            )
        }
        if (owner != OverlayOwnerState.NONE && owner != OverlayOwnerState.SBAR_TUNING) {
            return drop("状态栏覆盖层所有权读回异常，覆盖层未启动", "R0 overlay_owner=${owner.name}")
        }
        if (!geometry.valid) {
            return drop("状态栏几何不可用，覆盖层未启动", "R1 ${geometry.note ?: geometry.trust.name}")
        }

        // R1 几何可信度：L2 估算一律按 L3 保守处理
        val policyUnknown = geometry.trust == TrustLevel.L2_ESTIMATED || geometry.trust == TrustLevel.L3_UNKNOWN
        val forbidden = BarGeometry.forbidden(geometry)
        reasons += OverlapReason(
            when (geometry.trust) {
                TrustLevel.L0_CALIBRATED -> "已按校准区精确避让原状态栏"
                TrustLevel.L1_PLATFORM -> "按平台挖孔真值与保守估算避让原状态栏，校准后可精确避让"
                TrustLevel.L2_ESTIMATED -> "占用区只能估算且挖孔信息不可得，已按最保守方式只显示加法项"
                TrustLevel.L3_UNKNOWN -> "状态栏几何不可用，已按最保守方式只显示加法项"
            },
            geometry.note,
        )
        if (overlap.calibratedZones.isNotEmpty() && geometry.trust != TrustLevel.L0_CALIBRATED) {
            reasons += OverlapReason("校准已失效，请重新校准状态栏占用区", geometry.note)
        }

        // R4 遮罩精确化：只画校准区（L0）且染色可信；估算位置绝不用于遮罩
        val maskMode = flags.iconHiding && overlap.mode == OverlapMode.MASK && hiding.mode == IconHidingMode.OVERLAY_MASK
        val calibrated = geometry.calibratedZones
        var maskRects: List<RectPx> = emptyList()
        val maskedIcons: Set<SystemIconId>
        if (maskMode) {
            if (contract.tokens.color.tintHex == null) {
                reasons += OverlapReason(
                    if (overlap.allowMaskFallback) "遮罩底色未知，已改为严格避让" else "遮罩底色未知，本次不画遮罩与复刻项，请先设置遮罩染色",
                    "R4 mask color.tintHex=null allowMaskFallback=${overlap.allowMaskFallback}",
                )
                maskedIcons = emptySet()
            } else if (calibrated.isEmpty()) {
                reasons += OverlapReason(
                    if (overlap.allowMaskFallback) "遮罩没有可信的占用区可盖，已改为严格避让" else "遮罩需要先校准状态栏占用区，估算位置不用于遮罩，本次不画遮罩与复刻项",
                    "R4 mask trust=${geometry.trust} calibrated=${calibrated.size}",
                )
                maskedIcons = emptySet()
            } else {
                // 时钟优先认居中时钟区；没有居中区（左置时钟的 ROM）才认左侧区 ——
                // 不让「隐藏时钟」在校准了居中钟的机器上误盖通知图标区
                val selected = hiding.systemIcons
                val clockZones = calibrated.filter { it.kind == ZoneKind.CENTER_CLOCK }
                    .ifEmpty { calibrated.filter { it.kind == ZoneKind.LEADING_NOTIFICATION_ICON } }
                val trailingZones = calibrated.filter { it.kind == ZoneKind.TRAILING_SYSTEM_ICON }
                val hideClock = SystemIconId.CLOCK in selected
                val hideTrailing = selected.any { it != SystemIconId.CLOCK }
                maskRects = (if (hideClock) clockZones.map { it.rect } else emptyList()) +
                    (if (hideTrailing) trailingZones.map { it.rect } else emptyList())
                maskedIcons = buildSet {
                    if (hideClock && clockZones.isNotEmpty()) add(SystemIconId.CLOCK)
                    if (hideTrailing && trailingZones.isNotEmpty()) addAll(selected.filter { it != SystemIconId.CLOCK })
                }
                if (maskRects.isEmpty()) {
                    reasons += OverlapReason("校准区与所选图标对不上，时钟需校准居中时钟区，其余图标需校准右侧系统图标区，本次不画遮罩", "R4 mask no-matching-zone")
                }
            }
        } else {
            maskedIcons = emptySet()
        }

        // R3 复刻项许可：仅当对应系统图标被可信隐藏（校准遮罩 / 黑名单读回）才画
        val blacklistMode = flags.iconHiding && overlap.mode == OverlapMode.BLACKLIST && hiding.mode == IconHidingMode.SHIZUKU_BLACKLIST
        val blacklistCovers = blacklistMode && blacklistReadback.matches
        if (blacklistMode && !blacklistReadback.matches) {
            reasons += OverlapReason("系统图标黑名单读回与期望不一致，复刻项不放行", "R3 blacklist readback mismatch")
        }
        val order = contract.tokens.icons.order
        var effective = flags
        for (replica in REPLICAS) {
            val icon = IconBlacklistPlan.requiredIconForKey(replica.key) ?: continue
            val wanted = when (replica.key) {
                BarItemKey.CLOCK -> flags.clock
                BarItemKey.BATTERY -> flags.battery && contract.tokens.battery.style != BatteryStyle.HIDDEN
                BarItemKey.SIGNAL -> IconSlot.SIGNAL in order
                BarItemKey.WIFI -> IconSlot.WIFI in order
                else -> false
            }
            if (!wanted) continue
            val viaMask = icon in maskedIcons
            val viaBlacklist = blacklistCovers && icon in blacklistReadback.hidden
            if (viaMask || viaBlacklist) {
                reasons += OverlapReason(
                    "系统「${icon.label}」已确认隐藏，自绘「${replica.label}」只落在安全空档",
                    "R3 ${replica.key} via=${if (viaMask) "MASK" else "BLACKLIST"}",
                )
                continue
            }
            blocked += replica.key to OverlapReason(
                "系统状态栏${if (icon == SystemIconId.CLOCK) "已有时钟" else "右侧已有${replica.iconLabel}"}，已不画自绘「${replica.label}」",
                "R3 ${replica.key} systemIcon=${icon.key} mask=$viaMask blacklist=$viaBlacklist",
            )
            effective = replica.cut(effective)
        }

        // R6 通知小图标位已显示深渊图标 → 覆盖层不再重复（`BOTH` 是显式两处）
        if (flags.abyssIcon && IconSlot.ABYSS_ICON in order && notificationSmallIconActive) {
            if (contract.icon.slot == AbyssIconSlot.BOTH) {
                reasons += OverlapReason("深渊图标在通知小图标位与覆盖层两处显示，是你的显式选择", "R6 icon.slot=BOTH")
            } else {
                blocked += BarItemKey.ABYSS_ICON to OverlapReason("通知小图标位已显示深渊图标，覆盖层不再重复绘制", "R6 icon.slot=${contract.icon.slot}")
                effective = effective.copy(abyssIcon = false)
            }
        }

        val cutKeys = blocked.map { it.first }.toSet()
        val slotReplicaLeft = (IconSlot.SIGNAL in order && BarItemKey.SIGNAL !in cutKeys) ||
            (IconSlot.WIFI in order && BarItemKey.WIFI !in cutKeys)
        val drawable = slotReplicaLeft || listOf(FeatureId.NET_SPEED, FeatureId.LYRICS, FeatureId.CUSTOM_TEXT, FeatureId.METRICS, FeatureId.CALENDAR, FeatureId.CLOCK, FeatureId.BATTERY, FeatureId.ABYSS_ICON)
            .any { effective.isEnabled(it) }
        if (!drawable && maskRects.isEmpty()) {
            return drop("没有可绘制的内容：复刻项全部被裁且未开启加法项", "R8 drawable=false")
        }

        // R2 / R8 落位级裁决：全部落位只在安全空档内；全部放不下 → 摘窗
        var placements: List<BarPlacement> = emptyList()
        if (items != null) {
            val cut = blocked.map { it.first }.toSet()
            val plan = BarLayout.planWithZones(
                widthPx = items.widthPx,
                heightPx = items.heightPx,
                paddingPx = items.paddingPx,
                gapPx = items.gapPx,
                clockAlign = items.clockAlign,
                leading = items.leading.filter { it.key !in cut },
                trailing = items.trailing.filter { it.key !in cut },
                clock = items.clock?.takeIf { it.key !in cut },
                wantMarquee = items.wantMarquee,
                minMarqueePx = items.minMarqueePx,
                forbidden = forbidden,
            )
            placements = plan.occupied
            val safeDp = (BarGeometry.totalSafePx(geometry, items.paddingPx, items.gapPx) / geometry.density).roundToInt()
            for (key in plan.blocked) {
                blocked += key to OverlapReason("安全空档过窄（合计约 ${safeDp} dp），放不下「${key.label}」", "R2 ${key} trust=${geometry.trust} zones=${geometry.zones.size}")
            }
            val marqueeOk = items.wantMarquee && plan.marquee != null
            if (plan.occupied.isEmpty() && !marqueeOk && maskRects.isEmpty()) {
                return drop("全部内容都放不进安全空档（合计约 ${safeDp} dp），覆盖层未启动", "R8 placements=0")
            }
        }

        val maskDegraded = maskMode && maskRects.isEmpty()
        val action = if (policyUnknown || maskDegraded || blocked.isNotEmpty()) OverlapAction.DEGRADE_TO_SAFE else OverlapAction.KEEP_OVERLAY
        // R5 皮肤底色：仅 L0 / L1 且未请求覆盖非安全区时允许（且只画不压占用区的部分）；
        // 「在非安全区画整条底色」= 用底色盖住原状态栏图标，一律拒绝并给人话
        val drawSkin = !policyUnknown && !overlap.skinOnUnsafeZone
        if (overlap.skinOnUnsafeZone) {
            reasons += OverlapReason("已拒绝在非安全区画皮肤底色：底色不得盖住原状态栏图标", "R5 skinOnUnsafeZone=true")
        } else if (policyUnknown) {
            reasons += OverlapReason("几何不足信，本次不画皮肤底色", "R5 trust=${geometry.trust}")
        }
        return OverlapDecision(
            action = action,
            effectiveFeatures = effective,
            allowedPlacements = placements,
            blocked = blocked.toList(),
            maskRects = maskRects,
            drawSkin = drawSkin,
            reasons = reasons.toList(),
            geometryFingerprint = fingerprint,
            forbidden = forbidden,
            trust = geometry.trust,
        )
    }
}
