package com.abyss.tools.feature.disguise

import android.content.Context
import android.content.SharedPreferences

/**
 * 注入心跳账本（N-SBX-001 · B4）：目标进程内的模块每完成一次注入，就经
 * Provider.call("heartbeat") 回报一笔；宿主把它落在 SharedPreferences
 * "disguise_model_inject" 的 last_heartbeat_* 键，页面据此如实显示
 * 「包名 · 时间 · 字段 N/M 读回一致」或「等待首次注入」。
 *
 * 诚实边界：心跳是**目标进程自己回报**的读回结果（写入成功 ≠ 生效，所以只有
 * 读回一致才计入 [Heartbeat.verified]），并且只是「最近一次」—— 目标应用之后若在
 * 模块未生效的环境里重启，账本不会自动更新，页面必须同时展示时间。
 */
class InjectHeartbeatStore(context: Context) {

    /** 一笔心跳。 */
    data class Heartbeat(
        val packageName: String,
        /** 写入（反射 set）成功的字段数。 */
        val applied: Int,
        /** 写入失败（含白名单外 / 禁改 / 空值被拒绝）的字段数。 */
        val failed: Int,
        /** 目标进程内读回与期望一致的字段数。 */
        val verified: Int,
        /** 回报时刻（目标进程时钟，epoch ms）。 */
        val atMs: Long,
    ) {
        val total: Int get() = applied + failed

        /** 全部字段读回一致且无失败 —— 只有这个状态允许页面用「读回一致」语气。 */
        val fullyVerified: Boolean get() = total > 0 && failed == 0 && verified == total
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun record(packageName: String, applied: Int, failed: Int, verified: Int, atMs: Long) {
        val key = keyPrefix(packageName)
        prefs.edit()
            .putInt(key + SUFFIX_APPLIED, applied)
            .putInt(key + SUFFIX_FAILED, failed)
            .putInt(key + SUFFIX_VERIFIED, verified)
            .putLong(key + SUFFIX_AT, atMs)
            .apply()
    }

    /** 某个包最近一笔心跳；从未回报 → null。 */
    fun latest(packageName: String): Heartbeat? {
        val key = keyPrefix(packageName)
        if (!prefs.contains(key + SUFFIX_AT)) return null
        return Heartbeat(
            packageName = packageName,
            applied = prefs.getInt(key + SUFFIX_APPLIED, 0),
            failed = prefs.getInt(key + SUFFIX_FAILED, 0),
            verified = prefs.getInt(key + SUFFIX_VERIFIED, 0),
            atMs = prefs.getLong(key + SUFFIX_AT, 0L),
        )
    }

    /** 全部有记录的包的心跳（按包名排序）。 */
    fun all(): List<Heartbeat> =
        prefs.all.keys
            .filter { it.startsWith(PREFIX) && it.endsWith(SUFFIX_AT) }
            .map { it.removePrefix(PREFIX).removeSuffix(SUFFIX_AT) }
            .sorted()
            .mapNotNull { latest(it) }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun keyPrefix(packageName: String): String = PREFIX + packageName

    companion object {
        const val PREFS_NAME = "disguise_model_inject"
        private const val PREFIX = "last_heartbeat_"
        private const val SUFFIX_APPLIED = "_applied"
        private const val SUFFIX_FAILED = "_failed"
        private const val SUFFIX_VERIFIED = "_verified"
        private const val SUFFIX_AT = "_at"
    }
}
