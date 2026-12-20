package com.abyss.tools.feature.statusbar

import android.content.Context
import android.content.SharedPreferences
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.statusbar.ContractDecode
import com.abyss.tools.core.statusbar.ContractRejection
import com.abyss.tools.core.statusbar.MethodId
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarContractCodec

/** 契约读取结果：contract 与 rejection 二者其一非空（坏了就是坏了，不回落默认冒充正常）。 */
internal data class PrefsState(
    val contract: StatusBarContract?,
    val rejection: ContractRejection?,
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

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** 读契约：从未写过 = 默认契约；写过但坏了 = 拒绝（带诊断）。 */
    fun read(context: Context): PrefsState {
        val raw = prefs(context).getString(KEY_CONTRACT, null)
            ?: return PrefsState(StatusBarContract(), null)
        return when (val result = StatusBarContractCodec.decode(raw)) {
            is ContractDecode.Ok -> PrefsState(result.contract, null)
            is ContractDecode.Rejected -> {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL, SUBJECT,
                    "状态栏配置被拒：${result.message}｜${result.detail}",
                )
                PrefsState(null, ContractRejection(result.message, result.detail))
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
}
