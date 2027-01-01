package com.abyss.tools.core.statusbar

/**
 * 歌词来源的取舍（纯函数）。
 *
 * 顺序：明确选了「本地歌词」且有文件 → 本地；否则播放器写进媒体会话的歌词最准（它就是
 * 正在播放的这一首）；没有再看在线歌词（需要用户开启）；最后才是滚动标题。
 * 本地文件只对应某一首歌，所以只有在用户明确选它时才使用 —— 换歌后仍拿旧文件
 * 逐行去对是错的。
 */
object LyricSources {

    enum class Origin(val label: String) {
        LOCAL("本地歌词"),
        SESSION("播放器歌词"),
        ONLINE("在线歌词"),
        NONE("无歌词"),
    }

    data class Chosen(val lrc: LrcFile?, val line: String?, val origin: Origin) {
        val fromLyrics: Boolean get() = origin != Origin.NONE
    }

    fun choose(config: LyricsConfig, local: LrcFile?, session: SessionLyrics.Extracted, online: LrcFile?): Chosen {
        if (config.source == LyricsSource.LOCAL_LRC && local != null) return Chosen(local, null, Origin.LOCAL)
        if (session.lyrics != null) return Chosen(session.lyrics, null, Origin.SESSION)
        if (session.line != null) return Chosen(null, session.line, Origin.SESSION)
        if (online != null) return Chosen(online, null, Origin.ONLINE)
        return Chosen(null, null, Origin.NONE)
    }

    /**
     * 按播放位置取当前歌词行。扣掉用户设置的时间偏移：正值让歌词晚一点出现。
     * 还在第一句之前、或这一行是空白时返回 null（不硬塞第一句）。
     */
    fun lineAt(lrc: LrcFile?, positionMs: Long, offsetMs: Int, maxChars: Int): String? {
        val lines = lrc?.lines ?: return null
        val shifted = positionMs - offsetMs
        if (shifted < 0) return null
        return LyricTimeline.lineAt(lines, shifted)?.text?.takeIf { it.isNotBlank() }?.take(maxChars)
    }
}
