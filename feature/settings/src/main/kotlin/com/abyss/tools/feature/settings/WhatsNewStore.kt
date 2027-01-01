// 更新后「作者公告 → 更新日志」序列的已读账本 + 反馈提交历史（独立 prefs）。
package com.abyss.tools.feature.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abyss.tools.core.github.FeedbackThrottle
import com.abyss.tools.core.update.Announcement

/** 每个版本只展示一次；设置 → 更新 可复看、可清除已读。 */
class WhatsNewStore(context: Context) {
    private val prefs = context.getSharedPreferences("abyss_whats_new", Context.MODE_PRIVATE)

    private var _lastSeenVersion by mutableStateOf(prefs.getString(KEY_VERSION, null))
    val lastSeenVersion: String? get() = _lastSeenVersion

    private var _seenIds by mutableStateOf(prefs.getStringSet(KEY_SEEN, emptySet<String>()).orEmpty().toSet())
    val seenAnnouncementIds: Set<String> get() = _seenIds

    /** 未读公告（#504：minAppVersion 高于当前版本的公告不展示）。 */
    fun unseen(all: List<Announcement>, currentVersion: String): List<Announcement> =
        all.filter { it.id !in _seenIds && versionGte(currentVersion, it.minAppVersion) }

    /** 只记公告 id，不触碰版本已读（详情页 / 复看路径）。 */
    fun markSeenIds(ids: Collection<String>) {
        if (ids.isEmpty()) return
        prefs.edit().putStringSet(KEY_SEEN, _seenIds + ids).apply()
        _seenIds = _seenIds + ids
    }

    private fun versionGte(current: String, required: String?): Boolean {
        if (required.isNullOrBlank()) return true
        val a = current.split('.').map { it.toIntOrNull() ?: 0 }
        val b = required.trim().split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return true
    }

    fun needsIntro(currentVersion: String): Boolean = _lastSeenVersion != currentVersion

    fun recordSeen(currentVersion: String, announcementIds: Collection<String>) {
        prefs.edit().putString(KEY_VERSION, currentVersion)
            .putStringSet(KEY_SEEN, _seenIds + announcementIds).apply()
        _lastSeenVersion = currentVersion
        _seenIds = _seenIds + announcementIds
    }

    fun clear() {
        prefs.edit().clear().apply()
        _lastSeenVersion = null
        _seenIds = emptySet()
    }

    private companion object {
        const val KEY_VERSION = "last_seen_version"
        const val KEY_SEEN = "seen_announcement_ids"
    }
}

/** 反馈提交历史（冷却 / 去重依据；"ts:hash" 字符串集合）。 */
class FeedbackHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("abyss_feedback_history", Context.MODE_PRIVATE)

    private var _records by mutableStateOf(load())

    private fun load(): List<FeedbackThrottle.Record> =
        prefs.getStringSet(KEY_RECORDS, emptySet<String>()).orEmpty().mapNotNull { raw ->
            val parts = raw.split(":", limit = 2)
            if (parts.size == 2) parts[0].toLongOrNull()?.let { FeedbackThrottle.Record(it, parts[1]) } else null
        }.sortedBy { it.submittedAtMillis }

    val records: List<FeedbackThrottle.Record> get() = _records

    fun add(nowMillis: Long, hash: String) {
        val next = (_records + FeedbackThrottle.Record(nowMillis, hash))
            .filter { nowMillis - it.submittedAtMillis <= FeedbackThrottle.DUPLICATE_WINDOW_MS }
        prefs.edit().putStringSet(KEY_RECORDS, next.map { "${it.submittedAtMillis}:${it.normalizedHash}" }.toSet()).apply()
        _records = next
    }

    fun clear() {
        prefs.edit().clear().apply()
        _records = emptyList()
    }

    private companion object {
        const val KEY_RECORDS = "records"
    }
}
