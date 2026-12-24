package com.abyss.tools.feature.statusbar

import android.content.Context
import android.content.SharedPreferences
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.statusbar.ContractDecode
import com.abyss.tools.core.statusbar.ContractRejection
import com.abyss.tools.core.statusbar.MethodId
import com.abyss.tools.core.statusbar.OverlapReason
import com.abyss.tools.core.statusbar.OverlayOwnerState
import com.abyss.tools.core.statusbar.StatusBarGeometry
import com.abyss.tools.core.statusbar.TrustLevel
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarContractCodec

/** 契约读取结果：contract 与 rejection 二者其一非空（坏了就是坏了，不回落默认冒充正常）。 */
internal data class PrefsState(
    val contract: StatusBarContract?,
    val rejection: ContractRejection?,
    /** 本次读取把 1.0.x 文档补齐成了 v1.1.0（功能页回显一次，不静默）。 */
    val migrated: Boolean = false,
)
/**
 * 状态栏调整的磁盘真相源：独立 pref 文件 `abyss_statusbar_theme`（类比 `abyss_hud_theme`，
 * N-UI-008「不写共享存储」纪律；与 Launcher 图标 / HUD 主题 pref 物理隔离）。
 *
 * 一份契约文档即一份配置（DC-023）：导入 / 导出 / 备份 / 回滚全是同一 JSON。
 * fail-closed：存量 JSON 坏了 → [read] 返回 rejection + 诊断，功能页给「恢复默认」
 * 入口，覆盖层不启动（绝不静默回落默认值冒充正常）。
 */
internal object StatusBarPrefs {

    const val FILE = "abyss_statusbar_theme"
    const val KEY_CONTRACT = "contract_json"
    const val KEY_SURFACES = "active_surfaces"
    private const val KEY_PREVIOUS = "previous_json"
    private const val KEY_ENABLED = "enabled"
    /** 实验性图标黑名单改动前的系统值（回滚真相源；跨进程重建仍可恢复）。 */
    private const val KEY_BLACKLIST_PREVIOUS = "icon_blacklist_previous"
    private const val KEY_TILE_ADDED = "tile_added"
    private const val SUBJECT = "status-bar-prefs"

    // N-SBAR-002：以下三项都不是契约 —— 不进导入导出、不进「上一份」回滚槽位。
    /** 状态栏覆盖层所有权（单活 CAS 的持久化读回；重启后据此让贤）。 */
    private const val KEY_OVERLAY_OWNER = "overlay_owner"
    /** 所有权值的分隔符：`<登记方>@<落盘时刻>`，时刻用于判定「预留」是否仍新鲜。 */
    private const val OWNER_AT = "@"
    /** 几何缓存：仅最近一次探测结果，重启即重探。 */
    private const val KEY_GEOMETRY_CACHE = "geometry_cache"
    /** 最近一次重叠裁决的人话（功能页 ON_RESUME 回显）。 */
    private const val KEY_OVERLAP_REASONS = "overlap_reasons"
    private const val REASON_FIELDS = "\t"
    private const val REASON_LINES = "\n"
    private const val REASONS_MAX = 24

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** 读契约：从未写过 = 默认契约；写过但坏了 = 拒绝（带诊断）。 */
    fun read(context: Context): PrefsState {
        val raw = prefs(context).getString(KEY_CONTRACT, null)
            ?: return PrefsState(StatusBarContract(), null)
        return when (val result = StatusBarContractCodec.decode(raw)) {
            is ContractDecode.Ok -> {
                if (result.migrated) {
                    // 迁移即落盘：读到的已是 1.1.0 形态，下一次不再算迁移；原 1.0.x 进「上一份」槽位可回滚
                    DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, SUBJECT, "状态栏配置由 1.0.x 补齐避让节（v1.1.0，非静默降级）")
                    write(context, result.contract)
                }
                PrefsState(result.contract, null, migrated = result.migrated)
            }
            is ContractDecode.Rejected -> {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL, SUBJECT,
                    "状态栏配置被拒：${result.message}｜${result.detail}",
                )
                PrefsState(null, ContractRejection(result.message, result.detail), migrated = false)
            }
        }
    }

    /** 写契约（同步提交）：旧 JSON 自动进「上一份」槽位，供一键回滚。 */
    fun write(context: Context, contract: StatusBarContract) {
        val sp = prefs(context)
        val previous = sp.getString(KEY_CONTRACT, null)
        sp.edit()
            .putString(KEY_PREVIOUS, previous)
            .putString(KEY_CONTRACT, StatusBarContractCodec.encode(contract))
            .commit()
    }

    /** 一键回滚到上一份契约；上一份缺失或已坏 → 保持现状不动（不猜）。 */
    fun restorePrevious(context: Context): PrefsState {
        val sp = prefs(context)
        val previous = sp.getString(KEY_PREVIOUS, null) ?: return read(context)
        val decoded = StatusBarContractCodec.decode(previous)
        val rejection = (decoded as? ContractDecode.Rejected)?.message
        if (decoded !is ContractDecode.Ok || rejection != null) {
            DiagnosticsLog.warn(DiagnosticsLog.Kind.GENERAL, SUBJECT, "回滚失败：上一份配置不可用（$rejection）")
            return read(context)
        }
        val current = sp.getString(KEY_CONTRACT, null)
        sp.edit()
            .putString(KEY_CONTRACT, StatusBarContractCodec.encode(decoded.contract))
            .putString(KEY_PREVIOUS, current)
            .commit()
        return PrefsState(decoded.contract, null)
    }

    /** 恢复默认（同样进「上一份」槽位，可再回滚）。 */
    fun reset(context: Context): PrefsState {
        write(context, StatusBarContract())
        return PrefsState(StatusBarContract(), null)
    }

    /** 总开关（默认关，遵循「默认关灰度」惯例）。 */
    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).commit()
    }

    /** 当前应点亮的显示面（启动控制器裁决后写入；服务重建时据此恢复）。 */
    fun activeSurfaces(context: Context): Set<MethodId> {
        val raw = prefs(context).getString(KEY_SURFACES, null) ?: return emptySet()
        return raw.split(',').mapNotNull { name -> MethodId.entries.firstOrNull { it.name == name } }.toSet()
    }

    fun setActiveSurfaces(context: Context, surfaces: Collection<MethodId>) {
        prefs(context).edit().putString(KEY_SURFACES, surfaces.joinToString(",") { it.name }).commit()
    }

    // ── 实验性图标黑名单的回滚真相源（`null` = 当前未改动系统设置）──────────

    /** 改动前的 `icon_blacklist` 原值；`BLACKLIST_UNSET` 表示系统原本没有这项设置。 */
    fun blacklistPrevious(context: Context): String? = prefs(context).getString(KEY_BLACKLIST_PREVIOUS, null)

    fun setBlacklistPrevious(context: Context, value: String?) {
        prefs(context).edit().putString(KEY_BLACKLIST_PREVIOUS, value).apply()
    }

    /** 哨兵：改动前系统无 `icon_blacklist` 项（回滚应 delete 而非写回空串）。 */
    const val BLACKLIST_UNSET = "<unset>"

    // ── 磁贴是否已加入快捷设置（TileService.onTileAdded 回调落盘，跨进程重建仍在）──

    fun tileAdded(context: Context): Boolean = prefs(context).getBoolean(KEY_TILE_ADDED, false)

    fun setTileAdded(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_TILE_ADDED, value).apply()
    }

    // ── N-SBAR-002：覆盖层所有权 / 几何缓存 / 重叠裁决人话 ─────────────────

    /**
     * 覆盖层所有权读回。存了未知名字（版本漂移）时不据此判定「被他人占用」——
     * 所有权以进程内闸门为准，这里只做读回提示，并会在下次登记时被纠正。
     */
    fun overlayOwner(context: Context): OverlayOwnerState =
        OverlayOwnerState.entries.firstOrNull { it.name == prefs(context).getString(KEY_OVERLAY_OWNER, null)?.substringBefore(OWNER_AT) }
            ?: OverlayOwnerState.SBAR_TUNING

    /** 所有权最近一次落盘的墙钟时刻（毫秒；读不到 = 0，按「很久以前」处理）。 */
    fun overlayOwnerWrittenAt(context: Context): Long =
        prefs(context).getString(KEY_OVERLAY_OWNER, null)?.substringAfter(OWNER_AT, "")?.toLongOrNull() ?: 0L

    fun setOverlayOwner(context: Context, owner: OverlayOwnerState) {
        prefs(context).edit().putString(KEY_OVERLAY_OWNER, owner.name + OWNER_AT + System.currentTimeMillis()).apply()
    }

    /** 几何缓存（诊断与重启读回用；裁决永远以当次探测为准）。 */
    data class GeometryCache(
        val fingerprint: String,
        val trust: TrustLevel,
        val probedAtMs: Long,
        val widthPx: Int,
        val heightPx: Int,
    )

    fun geometryCache(context: Context): GeometryCache? {
        val raw = prefs(context).getString(KEY_GEOMETRY_CACHE, null) ?: return null
        val parts = raw.split('|')
        if (parts.size != 5) return null
        val trust = TrustLevel.entries.firstOrNull { it.name == parts[1] } ?: return null
        val probedAt = parts[2].toLongOrNull() ?: return null
        val width = parts[3].toIntOrNull() ?: return null
        val height = parts[4].toIntOrNull() ?: return null
        return GeometryCache(parts[0], trust, probedAt, width, height)
    }

    fun setGeometryCache(context: Context, geometry: StatusBarGeometry?) {
        val editor = prefs(context).edit()
        if (geometry == null || !geometry.valid) {
            editor.remove(KEY_GEOMETRY_CACHE)
        } else {
            editor.putString(
                KEY_GEOMETRY_CACHE,
                "${geometry.fingerprint}|${geometry.trust.name}|${geometry.probedAtMs}|" +
                    "${geometry.widthPx.toInt()}|${geometry.heightPx.toInt()}",
            )
        }
        editor.apply()
    }

    /** 最近一次裁决的人话（解析容错：坏行丢弃，不抛）。 */
    fun readOverlapReasons(context: Context): List<OverlapReason> =
        prefs(context).getString(KEY_OVERLAP_REASONS, null).orEmpty()
            .split(REASON_LINES)
            .filter { it.isNotBlank() }
            .map { line ->
                val message = line.substringBefore(REASON_FIELDS)
                val detail = line.substringAfter(REASON_FIELDS, "")
                OverlapReason(message, detail.takeIf { it.isNotEmpty() })
            }
            .take(REASONS_MAX)

    fun setOverlapReasons(context: Context, reasons: List<OverlapReason>) {
        // 同步提交：功能页 ON_RESUME 回显与读回断言读到的是最新值
        prefs(context).edit()
            .putString(
                KEY_OVERLAP_REASONS,
                reasons.take(REASONS_MAX).joinToString(REASON_LINES) { reason ->
                    reason.message.replace(REASON_FIELDS, " ").replace(REASON_LINES, " ") +
                        (reason.detail?.let { REASON_FIELDS + it.replace(REASON_FIELDS, " ").replace(REASON_LINES, " ") }.orEmpty())
                },
            )
            .commit()
    }

    fun clearOverlapReasons(context: Context) {
        prefs(context).edit().remove(KEY_OVERLAP_REASONS).apply()
    }
}
