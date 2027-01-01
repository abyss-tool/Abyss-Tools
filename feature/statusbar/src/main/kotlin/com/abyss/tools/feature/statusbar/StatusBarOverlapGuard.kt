package com.abyss.tools.feature.statusbar

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.statusbar.AbyssIconSlot
import com.abyss.tools.core.statusbar.BarItemKey
import com.abyss.tools.core.statusbar.BarLayoutPlan
import com.abyss.tools.core.statusbar.IconBlacklistReadback
import com.abyss.tools.core.statusbar.IconHidingMode
import com.abyss.tools.core.statusbar.MethodId
import com.abyss.tools.core.statusbar.OverlapAction
import com.abyss.tools.core.statusbar.OverlapDecision
import com.abyss.tools.core.statusbar.OverlapMode
import com.abyss.tools.core.statusbar.OverlapItems
import com.abyss.tools.core.statusbar.OverlapReason
import com.abyss.tools.core.statusbar.OverlapResolver
import com.abyss.tools.core.statusbar.OverlayGateProbe
import com.abyss.tools.core.statusbar.OverlayOwnerGate
import com.abyss.tools.core.statusbar.OverlayOwnerState
import com.abyss.tools.core.statusbar.ProbeReasons
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarGeometry
import com.abyss.tools.core.statusbar.TrustLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * N-SBAR-002 · 覆盖层重叠守卫（Android 侧；裁决本身在纯 JVM 的 [OverlapResolver]）。
 *
 * 职责（§5.5 / §7.2 / §8）：
 *  1. **单活所有权**：挂窗前 CAS 登记（[OverlayOwnerGate]，进程内唯一真值，持久化只做
 *     读回提示）；被信号显示伪装抢占时同步让贤 —— 两个覆盖层窗口永不叠加；
 *  2. **几何**：挂窗前探测，TTL 到期 / 窗口尺寸 / 配置变化即重探并重裁决；
 *  3. **读回断言**：[verifyOverlap] 是 `OVERLAY_BAR` 的 `VerifiedAction.verify`，
 *     ① 挂载 ② 所有权 ③ 指纹 ④ 落位不压禁区且被裁项没被画 ⑤ 遮罩只落在
 *     占用区 ⑥ 黑名单点名图标在读回值里 —— 任一不满足返回 null（绝不猜）；
 *  4. **回滚**：摘窗 → 清 owner → 落原因，兜底显示面由引擎点亮。
 *
 * 纪律：只读平台事实与系统设置读回值；不读屏、不读通知内容、不申请新权限；
 * 人话落 `overlap_reasons` 供功能页回显，技术细节只进诊断（不含设备标识）。
 */
internal object StatusBarOverlapGuard {

    /** 引擎服务向守卫登记的回调（全部在主线程调用）。 */
    interface Host {
        /** 裁决内容变了（几何 / 契约变化）：`DROP` 立即摘窗兜底，否则重新走一次读回断言。 */
        fun onDecisionChanged(decision: OverlapDecision)
        /** 被信号显示伪装抢占所有权（同步回调，此时 owner 已释放）：摘窗并点亮兜底显示面。 */
        fun onOverlayRevoked(reasons: List<OverlapReason>)
        /** 所有权「预留」到期且仍无人持有：引擎可再试一次挂窗。 */
        fun onReservedExpired()
    }

    /** 几何读回通过的证据（非空即通过；供 `VerifiedAction.expect` 二次判定）。 */
    data class OverlapReadback(
        val fingerprint: String,
        val trust: TrustLevel,
        val action: OverlapAction,
        val checkedAtMs: Long,
    )

    private data class FrameCheck(
        val fingerprint: String,
        val intersects: Boolean,
        val blockedDrawn: List<BarItemKey>,
        /**
         * 这一帧画了东西：有落位、有跑马灯位或画了遮罩。
         * 只用于结果提示，不参与读回判定 —— 默认只开网速且「空闲时隐藏」时，设备空闲期间
         * 本来就没有东西可画，按它判失败会把一次正常启动当成失败。
         */
        val drewContent: Boolean,
    )

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * 最近一次读回失败的人话原因（读回通过、或刚开始新一次挂窗时为 null）。
     * 启动控制器的回滚路径把它写进台账 —— 读回失败不再只有一句「读回不一致」。
     */
    @Volatile var lastVerifyFailure: String? = null
        private set

    @Volatile private var host: Host? = null
    @Volatile private var appContext: Context? = null
    @Volatile var geometry: StatusBarGeometry? = null
        private set
    @Volatile var decision: OverlapDecision? = null
        private set
    @Volatile private var contractStamp = 0
    @Volatile private var appliedFingerprint: String? = null
    @Volatile var attached: Boolean = false
        private set
    @Volatile private var frame: FrameCheck? = null

    // ── 生命周期 ──────────────────────────────────────────────────────────

    /** 引擎服务启动时登记：持久化出口（所有权变化落 pref 供重启读回）。 */
    fun attachService(context: Context, host: Host) {
        appContext = context.applicationContext
        this.host = host
        // 持久化值与进程内闸门对齐：闸门有人持有照实记；无人持有且无新鲜预留 → 清掉陈旧值
        val current = OverlayOwnerGate.current()
        if (current != OverlayOwnerState.NONE || !isReserved(context)) StatusBarPrefs.setOverlayOwner(context, current)
        OverlayOwnerGate.observe { owner ->
            // 回调可能在任意线程（启动控制器的回滚在 Default 线程池）：落盘线程安全，
            // 挂窗必须回主线程
            appContext?.let { StatusBarPrefs.setOverlayOwner(it, owner) }
            if (owner == OverlayOwnerState.NONE) mainHandler.post { retryAfterOwnerFreed() }
        }
    }

    /**
     * 信号伪装让出所有权（预留到期 / 它自行退出）：本功能的覆盖层面仍在显示面清单里
     * 而窗口并未挂上 → 让引擎再试一次。被抢占的情形显示面已被兜底改写，不会走到这里。
     */
    private fun retryAfterOwnerFreed() {
        val context = appContext
        val engine = host
        if (context == null || engine == null || attached) return
        if (OverlayOwnerGate.current() != OverlayOwnerState.NONE || OverlayOwnerGate.signalDisguiseActive()) return
        if (MethodId.OVERLAY_BAR !in StatusBarPrefs.activeSurfaces(context)) return
        engine.onReservedExpired()
    }

    /** 引擎服务停止：本功能不再是所有者（无人监听后不再写 pref）。 */
    fun detachService() {
        OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING)
        synchronized(lock) {
            host = null
            attached = false
            appliedFingerprint = null
            frame = null
            decision = null
        }
        OverlayOwnerGate.observe(null)
        mainHandler.removeCallbacksAndMessages(null)
        appContext = null
    }

    // ── 挂窗前闸门（apply）────────────────────────────────────────────────

    /** 预留有效期：写后超过此时长的信号伪装记录视为陈旧（见 [isReserved]）。 */
    private const val RESERVE_WINDOW_MS = 10_000L

    /**
     * 持久化所有权仍写着信号显示伪装、记录仍新鲜、而进程内尚无人持有 = 「预留」：
     * 其重建进程可能马上回来，本功能先不抢占（避免重启瞬间双窗口叠加），到期后再复核。
     *
     * 记录带落盘时刻且只在 [RESERVE_WINDOW_MS] 内有效：引擎不在屏时信号伪装的
     * 摘窗无人落盘，旧值若不过期就会永久拦住覆盖层。即便预判失误也不会双窗口 ——
     * 信号伪装回来时先请本功能让贤（R0 同步回调）。
     */
    fun isReserved(context: Context): Boolean {
        if (OverlayOwnerGate.current() != OverlayOwnerState.NONE) return false
        if (StatusBarPrefs.overlayOwner(context) != OverlayOwnerState.SIGNAL_DISGUISE) return false
        val writtenAt = StatusBarPrefs.overlayOwnerWrittenAt(context)
        return writtenAt > 0L && System.currentTimeMillis() - writtenAt <= RESERVE_WINDOW_MS
    }

    /** 功能页回显：覆盖层是否被信号显示伪装占用（在屏 / 持有所有权 / 新鲜预留）。 */
    fun disguiseHoldsOverlay(context: Context): Boolean =
        OverlayOwnerGate.signalDisguiseActive() ||
            OverlayOwnerGate.current() == OverlayOwnerState.SIGNAL_DISGUISE ||
            isReserved(context)

    /**
     * 挂窗前闸门（主线程）：所有权 CAS → 探测 → 功能级裁决 → 最小占用量测 → 落位级裁决。
     * 返回 `DROP_OVERLAY` 即不挂窗（R0 / R8），原因已落盘。
     */
    fun beginAttach(context: Context, contract: StatusBarContract, metrics: BarMetrics): OverlapDecision = synchronized(lock) {
        if (isReserved(context)) {
            val reason = OverlapReason(RESERVED_MESSAGE, RESERVED_DETAIL)
            persistReasons(context, listOf(reason))
            mainHandler.postDelayed({ expireReservation(context) }, RESERVED_WAIT_MS)
            return OverlapDecision.dropped("", reason)
        }
        if (!OverlayOwnerGate.tryClaim(OverlayOwnerState.SBAR_TUNING) { revokeFromHolder(context) }) {
            val reason = OverlapReason(ProbeReasons.OVERLAY_OWNER_BUSY, "R0 owner=${OverlayOwnerGate.current().name}")
            persistReasons(context, listOf(reason))
            return OverlapDecision.dropped("", reason)
        }
        val base = redecideLocked(context, contract, items = null)
        val geo = geometry
        val items = if (geo != null && geo.valid) {
            BarRenderer.minimalItems(geo.widthPx, geo.heightPx, metrics, contract, base.effectiveFeatures)
        } else {
            null
        }
        val result = if (items == null) base else redecideLocked(context, contract, items)
        if (result.action == OverlapAction.DROP_OVERLAY) {
            endAttach(context, OverlapReason(result.reasons.last().message, "DROP ${result.reasons.last().detail}"))
        } else {
            appliedFingerprint = result.geometryFingerprint
            attached = true
        }
        result
    }

    /**
     * 摘窗 / 回滚：释放所有权、清读回基准；带 [reason] 时把「裁决全貌 + 回滚原因」
     * 一并落盘并进诊断（不拿一行回滚原因盖掉逐条裁决人话）。
     */
    fun endAttach(context: Context, reason: OverlapReason?) {
        OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING)
        val held = synchronized(lock) {
            val snapshot = decision
            attached = false
            appliedFingerprint = null
            frame = null
            decision = null
            contractStamp = 0
            snapshot
        }
        if (reason != null) {
            val heldReasons = held?.let { it.reasons + it.blocked.map { blocked -> blocked.second } }.orEmpty()
            persistReasons(context, heldReasons + reason)
            BarDiagnostics.info("覆盖层回滚：${reason.message}｜${reason.detail}")
        }
    }

    /** 契约变更 / 一键关闭：作废缓存裁决（下一次绘制重新裁决或不再绘制）。 */
    fun invalidate() {
        synchronized(lock) {
            decision = null
            contractStamp = 0
        }
    }

    // ── 几何与裁决 ────────────────────────────────────────────────────────

    /**
     * 取当前应生效的裁决（每帧绘制前调用，主线程）。缓存与契约一致才复用；否则就地重探
     * 重裁决 —— 绝不沿用旧帧的裁决。未持有所有权 / 未裁决 = 不产出任何可画内容。
     */
    fun decisionForDraw(context: Context, contract: StatusBarContract): OverlapDecision {
        if (!attached) return OverlapDecision.dropped("", OverlapReason("覆盖层已让贤或已回滚"))
        val cached = decision ?: return OverlapDecision.dropped("", OverlapReason("覆盖层尚未完成裁决"))
        if (cached.action != OverlapAction.DROP_OVERLAY && contractStamp == contract.hashCode()) return cached
        return revalidate(context, contract) ?: cached
    }

    /**
     * 几何 TTL 到期时重探重裁决（由引擎采样节拍驱动，不额外轮询）。
     * 返回裁决是否发生变化。
     */
    fun refreshIfExpired(context: Context, contract: StatusBarContract): Boolean {
        val geo = geometry ?: return false
        if (decision == null || !attached) return false
        val expired = geo.isExpired(System.currentTimeMillis(), contract.overlap.geometryTtlMs)
        return if (expired) revalidate(context, contract) != null else false
    }

    /**
     * 强制重探重裁决（配置变化 / 契约变更 / 窗口尺寸变化）。返回最新裁决；
     * 变为摘窗时返回 null（窗口已在本调用里摘除并落原因）。
     *
     * 几何按**显示级事实**探测（宽 = 显示宽度，高 = 平台状态栏高度），与功能页校准对话框
     * 同一口径 —— 这样校准指纹与挂窗后的指纹天然一致，不会因 View 实测尺寸的细微差异
     * 让用户刚做完的校准失效；View 的画布尺寸只参与条内排布，不进指纹。
     */
    fun revalidate(context: Context, contract: StatusBarContract): OverlapDecision? = synchronized(lock) {
        val previous = decision
        val next = redecideLocked(context, contract, items = null)
        val wasAttached = attached
        if (next.action == OverlapAction.DROP_OVERLAY && attached) {
            // R7 / R8：读回不一致或已无安全空档 → 摘窗 + 回滚（不硬画旧帧）
            endAttach(context, OverlapReason(next.reasons.last().message, "DROP ${next.reasons.last().detail}"))
        }
        if (previous != next && (wasAttached || next.action == OverlapAction.DROP_OVERLAY)) {
            host?.onDecisionChanged(next)
        }
        if (next.action == OverlapAction.DROP_OVERLAY) null else next
    }

    /** 渲染器每帧回报（读回断言 ④ 的证据来源）：落位是否压禁区、被裁项是否被画。 */
    fun noteFrame(current: OverlapDecision, plan: BarLayoutPlan) {
        val forbidden = current.forbidden
        val intersects = plan.occupied.any { placement -> forbidden.any { it.intersects(placement.rect()) } }
        val blockedDrawn = plan.occupied.filter { it.key in current.blockedKeys }.map { it.key }
        val drewContent = plan.occupied.isNotEmpty() || plan.marquee != null || current.maskRects.isNotEmpty()
        synchronized(lock) { frame = FrameCheck(current.geometryFingerprint, intersects, blockedDrawn, drewContent) }
        if (intersects || blockedDrawn.isNotEmpty()) {
            BarDiagnostics.warn("覆盖层落位压禁区或画出被裁项：intersects=$intersects blockedDrawn=$blockedDrawn")
        }
    }

    // ── 读回断言（verify）─────────────────────────────────────────────────

    /**
     * `OVERLAY_BAR` 的几何读回断言（SHL-009：挂上 ≠ 不重叠）。任一项不满足返回 null。
     * 可在任意线程调用（启动控制器的协程在 Default 线程池）。
     */
    fun verifyOverlap(context: Context, contract: StatusBarContract): OverlapReadback? {
        // ① 窗口确实挂载（addView 不抛 ≠ 已显示）
        if (!StatusBarOverlayService.attached || !attached) {
            return failVerify("覆盖层窗口没有挂上：请确认已授予悬浮窗权限")
        }
        // ② 所有权仍是本功能，且信号伪装不在屏
        if (OverlayOwnerGate.current() != OverlayOwnerState.SBAR_TUNING || OverlayOwnerGate.signalDisguiseActive()) {
            return failVerify("状态栏覆盖层的所有权不在本功能（可能被信号显示伪装占用）")
        }
        val applied = appliedFingerprint ?: return failVerify("覆盖层还没有完成挂窗裁决")
        val current = decision ?: return failVerify("覆盖层还没有完成挂窗裁决")
        if (current.action == OverlapAction.DROP_OVERLAY) return failVerify(current.reasons.lastOrNull()?.message ?: "裁决为不挂窗")
        val geo = geometry ?: return failVerify("状态栏几何还不可用")

        // ③ 指纹未变：TTL 内沿用快照；过期就地重探后比对（漂移即失败）
        val fresh = if (geo.isExpired(System.currentTimeMillis(), contract.overlap.geometryTtlMs)) {
            val probed = StatusBarGeometryProbe.probe(context, contract)
            synchronized(lock) { if (probed.valid) geometry = probed }
            probed
        } else {
            geo
        }
        if (fresh.fingerprint != applied) return failVerify("挂窗后显示尺寸或方向发生了变化，读回指纹对不上")

        // ④ 裁决的落位全部不压禁区；已记录的每一帧里被裁项都没被画
        val forbidden = current.forbidden
        if (current.allowedPlacements.any { placement -> forbidden.any { it.intersects(placement.rect()) } }) {
            return failVerify("覆盖层的内容压到了系统状态栏已有的图标区域")
        }
        val check = synchronized(lock) { frame }
        if (check != null && check.fingerprint == applied) {
            if (check.intersects) return failVerify("覆盖层画出的内容压到了系统状态栏已有的图标区域")
            if (check.blockedDrawn.isNotEmpty()) return failVerify("覆盖层画出了本应避让的自绘项")
        }

        // ⑤ 遮罩只落在占用区内，且染色可信
        if (current.maskRects.isNotEmpty()) {
            if (contract.tokens.color.tintHex == null) return failVerify("遮罩底色不可信，无法确认遮罩盖在了哪里")
            if (current.maskRects.any { mask -> geo.zones.none { it.rect.contains(mask) } }) {
                return failVerify("遮罩没有完全落在校准出的占用区内")
            }
        }

        // ⑥ 黑名单模式：契约点名的系统图标都在系统读回值里
        if (contract.overlap.mode == OverlapMode.BLACKLIST && contract.features.iconHiding &&
            !blacklistReadback(context, contract).matches
        ) {
            return failVerify("系统图标黑名单的读回值与期望不一致")
        }
        lastVerifyFailure = null
        return OverlapReadback(applied, current.trust, current.action, System.currentTimeMillis())
    }

    /** 最近一帧是否什么都没画（还没有帧时为 false）。启动控制器据此在成功提示里如实说明。 */
    fun lastFrameDrewNothing(): Boolean = synchronized(lock) { frame?.drewContent == false }

    /** 开始新一次挂窗：清掉上一次的读回失败原因，避免把旧原因当成这次的。 */
    fun resetVerifyFailure() {
        lastVerifyFailure = null
    }

    private fun failVerify(message: String): OverlapReadback? {
        lastVerifyFailure = message
        return null
    }

    // ── 所有权交接 ────────────────────────────────────────────────────────

    /**
     * 显式交接（规格 §5.5，「切换到状态栏调整覆盖层」）：先请信号显示伪装让贤，
     * 读回所有权为空且其覆盖层确实不在屏后返回 true；任何一步不成立即 false（不叠加）。
     */
    suspend fun handoffFromSignalDisguise(): Boolean = withContext(Dispatchers.Main) {
        if (!OverlayOwnerGate.revoke(OverlayOwnerState.SBAR_TUNING)) return@withContext false
        val deadline = System.currentTimeMillis() + HANDOFF_WAIT_MS
        while ((OverlayOwnerGate.current() != OverlayOwnerState.NONE || OverlayOwnerGate.signalDisguiseActive()) &&
            System.currentTimeMillis() < deadline
        ) {
            delay(HANDOFF_POLL_MS)
        }
        OverlayOwnerGate.current() == OverlayOwnerState.NONE && !OverlayOwnerGate.signalDisguiseActive()
    }

    // ── 规划期探测（planLaunch ⓪）与 R6 输入 ─────────────────────────────

    /** 覆盖层闸门探测：所有权空闲或归本功能、且几何可探测（尺寸可得）。 */
    fun gateProbe(context: Context, contract: StatusBarContract): OverlayGateProbe {
        val reserved = isReserved(context)
        val ownerFree = !reserved && !OverlayOwnerGate.signalDisguiseActive() &&
            OverlayOwnerGate.current() in setOf(OverlayOwnerState.NONE, OverlayOwnerState.SBAR_TUNING)
        val geometryReady = runCatching { StatusBarGeometryProbe.probe(context, contract).valid }.getOrDefault(false)
        return OverlayGateProbe(ownerFree = ownerFree, geometryReady = geometryReady)
    }

    /** R6：通知小图标位是否正在显示深渊图标（通知行点亮或小图标面点亮时引擎通知用它作小图标）。 */
    fun notificationSmallIconActive(context: Context, contract: StatusBarContract): Boolean {
        if (!contract.features.abyssIcon || contract.icon.slot == AbyssIconSlot.OVERLAY_SELF_DRAW) return false
        val surfaces = StatusBarPrefs.activeSurfaces(context)
        return MethodId.NOTIFICATION_SMALL_ICON in surfaces || MethodId.NOTIFICATION_ROW in surfaces
    }

    fun readReasons(context: Context): List<OverlapReason> = StatusBarPrefs.readOverlapReasons(context)

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 探测 + 裁决（须持 [lock]）。与上一次裁决不同才落盘人话并通知引擎；
     * 引擎未持有覆盖层时不通知（挂窗流程自己消费返回值）。
     */
    private fun redecideLocked(
        context: Context,
        contract: StatusBarContract,
        items: OverlapItems?,
    ): OverlapDecision {
        val previous = decision
        val fresh = StatusBarGeometryProbe.probe(context, contract)
        geometry = fresh
        StatusBarPrefs.setGeometryCache(context, fresh)
        contractStamp = contract.hashCode()
        val next = OverlapResolver.resolve(
            contract = contract,
            geometry = fresh,
            owner = OverlayOwnerGate.current(),
            blacklistReadback = blacklistReadback(context, contract),
            signalDisguiseActive = OverlayOwnerGate.signalDisguiseActive() || isReserved(context),
            items = items,
            notificationSmallIconActive = notificationSmallIconActive(context, contract),
        )
        decision = next
        if (previous != next) persistReasons(context, next.reasons + next.blocked.map { it.second })
        return next
    }

    private fun revokeFromHolder(context: Context) {
        // 主线程、同步：先释放所有权，再让引擎摘窗 —— 信号伪装随后登记，窗口永不叠加
        OverlayOwnerGate.release(OverlayOwnerState.SBAR_TUNING)
        val reasons = decision?.reasons.orEmpty() + OverlapReason(ProbeReasons.OVERLAY_OWNER_BUSY, "R0 preempted")
        synchronized(lock) {
            attached = false
            appliedFingerprint = null
            frame = null
            decision = null
            contractStamp = 0
        }
        persistReasons(context, reasons)
        host?.onOverlayRevoked(reasons)
    }

    private fun expireReservation(context: Context) {
        val engine = host ?: return
        // 预留到期仍无人持有（或信号伪装来了又走）：按无人占用处理，让引擎再试一次；
        // 信号伪装确实持有则什么都不做（它退出时由 observe 出口再通知引擎）
        if (OverlayOwnerGate.current() == OverlayOwnerState.NONE && !OverlayOwnerGate.signalDisguiseActive()) {
            if (StatusBarPrefs.overlayOwner(context) == OverlayOwnerState.SIGNAL_DISGUISE) {
                StatusBarPrefs.setOverlayOwner(context, OverlayOwnerState.NONE)
            }
            engine.onReservedExpired()
        }
    }

    private fun blacklistReadback(context: Context, contract: StatusBarContract): IconBlacklistReadback {
        if (!contract.features.iconHiding || contract.iconHiding.mode != IconHidingMode.SHIZUKU_BLACKLIST) {
            return IconBlacklistReadback(matches = false, hidden = emptySet())
        }
        // 读 Secure 设置无需权限（写才需要 Shizuku）；读不到按「不可信」处理
        val raw = runCatching { Settings.Secure.getString(context.contentResolver, ICON_BLACKLIST) }.getOrNull()
        return IconBlacklistReadback.coversOf(raw, contract.iconHiding.systemIcons)
    }

    private fun persistReasons(context: Context, reasons: List<OverlapReason>) {
        if (reasons.isEmpty()) return
        StatusBarPrefs.setOverlapReasons(context, reasons.distinct())
        reasons.forEach { DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, "status-bar-overlap", "${it.message}｜${it.detail ?: "-"}") }
    }

    private const val RESERVED_MESSAGE = "信号显示伪装正在占用状态栏覆盖层，已改用其它显示面"

    /** 预留导致的摘窗标记（引擎据此区分「等一等再试」与「真被抢占、走兜底」）。 */
    const val RESERVED_DETAIL = "R0 reserved owner=SIGNAL_DISGUISE"
    private const val ICON_BLACKLIST = "icon_blacklist"
    private const val RESERVED_WAIT_MS = 2_000L
    private const val HANDOFF_WAIT_MS = 2_000L
    private const val HANDOFF_POLL_MS = 50L
}
