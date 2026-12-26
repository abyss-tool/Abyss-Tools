package com.abyss.tools.core.statusbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 歌词来源（纯 JVM）：播放器写进媒体会话的歌词、在线歌词的请求与挑选、来源取舍与时间偏移。
 */
class LyricSourcesTest {

    private val lrc = "[00:01.00]第一句\n[00:05.00]第二句\n"

    private fun session(vararg entries: Pair<String, String>, status: Long? = null): SessionLyrics.Extracted {
        val map = entries.toMap()
        return SessionLyrics.extract({ map[it] }, status)
    }

    @Test
    fun `播放器歌词 - JSON 里的 lyric 字段解析成时间轴`() {
        val json = """{"songName":"示例","lyricType":0,"noLyric":false,"lyric":"[00:10.000]第一句\n[00:14.500]第二句\n"}"""
        val extracted = session("lyricInfo" to json)
        assertTrue(extracted.present)
        val lines = extracted.lyrics!!.lines
        assertEquals(2, lines.size)
        assertEquals(10_000L, lines[0].timeMs)
        assertEquals("第一句", lines[0].text)
        assertEquals(14_500L, lines[1].timeMs)
        assertNull("整首歌词优先，不再读当前行键", extracted.line)
    }

    @Test
    fun `播放器歌词 - 纯文本 LRC 与其它已知键`() {
        val fromRaw = session("ucar.media.metadata.LYRICS_WHOLE" to lrc)
        assertEquals(2, fromRaw.lyrics!!.lines.size)
        val fromVendor = session("android.honor.media.metadata.LYRICS_WHOLE" to lrc)
        assertNotNull(fromVendor.lyrics)
    }

    @Test
    fun `播放器歌词 - 没有歌词的标记与坏数据都当没有`() {
        assertFalse(session("lyricInfo" to """{"noLyric":true,"lyric":"[00:01.00]x"}""").present)
        assertFalse("纯文本没有时间标签不算歌词", session("lyricInfo" to "刚刚好听见这首歌").present)
        assertFalse("JSON 坏了不崩", session("lyricInfo" to "{not json").present)
        assertFalse("JSON 里没有歌词字段", session("lyricInfo" to """{"songName":"x"}""").present)
        assertFalse(session("unknown.key" to lrc).present)
    }

    @Test
    fun `播放器歌词 - 只有当前行时给出这一行`() {
        val extracted = session("ucar.media.metadata.LYRICS_LINE" to "  正在唱的这句 ")
        assertNull(extracted.lyrics)
        assertEquals("正在唱的这句", extracted.line)
    }

    @Test
    fun `播放器歌词 - 状态为暂无歌词时忽略其它键`() {
        val extracted = session("ucar.media.metadata.LYRICS_LINE" to "这一行不该出现", status = 1L)
        assertFalse(extracted.present)
        assertTrue(session("ucar.media.metadata.LYRICS_LINE" to "正常", status = 0L).present)
    }

    @Test
    fun `播放器歌词 - 控制字符被清掉，超长的不取`() {
        val dirty = "[00:01.00]带\u0000控制符\n[00:02.00]第二句\n"
        assertEquals("带控制符", session("lyricInfo" to dirty).lyrics!!.lines[0].text)
        assertFalse(session("lyricInfo" to "x".repeat(256 * 1024 + 1)).present)
    }

    @Test
    fun `在线歌词 - 请求地址与参数编码`() {
        val query = OnlineLyrics.Query("晴天", "周杰伦", "叶惠美", 269)
        assertEquals(
            "https://lrclib.net/api/get?artist_name=%E5%91%A8%E6%9D%B0%E4%BC%A6&track_name=%E6%99%B4%E5%A4%A9" +
                "&album_name=%E5%8F%B6%E6%83%A0%E7%BE%8E&duration=269",
            OnlineLyrics.exactUrl(query),
        )
        assertEquals(
            "https://lrclib.net/api/search?artist_name=A%20B&track_name=Song%20%26%20Dance",
            OnlineLyrics.searchUrl(OnlineLyrics.Query("Song & Dance", "A B", null, null)),
        )
        assertEquals("歌名为空时不查询", null, OnlineLyrics.Query("  ", "x", null, null).key)
        assertEquals(
            "同一首歌的缓存键一致，换时长就不同",
            OnlineLyrics.Query("晴天", "周杰伦", null, 269).key,
            OnlineLyrics.Query(" 晴天 ", "周杰伦 ", null, 269).key,
        )
    }

    @Test
    fun `在线歌词 - 单曲与搜索响应`() {
        val track = OnlineLyrics.parseTrack(
            """{"id":1,"trackName":"晴天","artistName":"周杰伦","albumName":"叶惠美","duration":269,""" +
                """"instrumental":false,"plainLyrics":"纯歌词","syncedLyrics":"[00:01.00]第一句\n"}""",
        )!!
        assertEquals("晴天", track.title)
        assertEquals(269, track.durationSec)
        assertEquals(1, track.lrc!!.lines.size)
        assertNull("只有纯歌词时不算带时间轴", OnlineLyrics.parseTrack("""{"trackName":"x","plainLyrics":"abc"}""")!!.lrc)
        assertNull("形态不对返回 null", OnlineLyrics.parseTrack("[]"))
        assertNull(OnlineLyrics.parseTrack("not json"))

        val list = OnlineLyrics.parseSearch("""[{"trackName":"a","duration":10,"syncedLyrics":"[00:01.00]x"},{"bad":1}]""")
        assertEquals(1, list.size)
        assertTrue(OnlineLyrics.parseSearch("{}").isEmpty())
    }

    @Test
    fun `在线歌词 - 挑时长对得上的，对不上宁可不选`() {
        fun track(duration: Int?, synced: Boolean = true) =
            OnlineLyrics.Track("t", "a", duration, if (synced) lrc else null)
        assertEquals(
            "两条都在容差内取更接近的",
            101,
            OnlineLyrics.pick(listOf(track(104), track(101), track(90)), 100)!!.durationSec,
        )
        assertNull("都在容差外不猜", OnlineLyrics.pick(listOf(track(90), track(130)), 100))
        assertNull("没有带时间轴的不选", OnlineLyrics.pick(listOf(track(100, synced = false)), 100))
        assertEquals("不知道时长取第一条", 90, OnlineLyrics.pick(listOf(track(90), track(100)), null)!!.durationSec)
    }

    @Test
    fun `来源取舍 - 本地只在明确选择时使用，播放器歌词优先于在线`() {
        val local = (LrcParser.parse("[00:00.50]本地的一句\n") as LrcParse.Ok).file
        val online = (LrcParser.parse("[00:00.50]在线的一句\n") as LrcParse.Ok).file
        val player = session("lyricInfo" to lrc)
        val none = SessionLyrics.Extracted(null, null)

        assertEquals(
            LyricSources.Origin.LOCAL,
            LyricSources.choose(LyricsConfig(source = LyricsSource.LOCAL_LRC), local, player, online).origin,
        )
        assertEquals(
            "媒体会话模式下本地文件不顶替当前这首歌",
            LyricSources.Origin.SESSION,
            LyricSources.choose(LyricsConfig(), local, player, online).origin,
        )
        assertEquals(
            LyricSources.Origin.ONLINE,
            LyricSources.choose(LyricsConfig(online = true), local, none, online).origin,
        )
        assertEquals(
            LyricSources.Origin.NONE,
            LyricSources.choose(LyricsConfig(), local, none, null).origin,
        )
        val lineOnly = session("ucar.media.metadata.LYRICS_LINE" to "当前这句")
        assertEquals("当前这句", LyricSources.choose(LyricsConfig(), null, lineOnly, online).line)
    }

    @Test
    fun `时间偏移 - 正值晚出现，负值早出现，首句之前不硬塞`() {
        val timeline = (LrcParser.parse(lrc) as LrcParse.Ok).file
        assertEquals("第一句", LyricSources.lineAt(timeline, 2_000, 0, 32))
        assertEquals("偏移 2 秒：2.5 秒时还在第一句之前", null, LyricSources.lineAt(timeline, 2_500, 2_000, 32))
        assertEquals("偏移 2 秒：3 秒时才轮到第一句", "第一句", LyricSources.lineAt(timeline, 3_000, 2_000, 32))
        assertEquals("第二句", LyricSources.lineAt(timeline, 7_000, 2_000, 32))
        assertEquals("负偏移让第二句提前到 3 秒出现", "第二句", LyricSources.lineAt(timeline, 3_000, -2_000, 32))
        assertEquals("按最长字数截断", "第一", LyricSources.lineAt(timeline, 2_000, 0, 2))
        assertNull(LyricSources.lineAt(null, 2_000, 0, 32))
    }

    @Test
    fun `契约 - 歌词时间偏移超出范围被拒，范围内往返一致`() {
        fun encoded(offset: Int) =
            StatusBarContractCodec.encode(StatusBarContract(lyrics = LyricsConfig(offsetMs = offset, online = true)))
        assertTrue(StatusBarContractCodec.decode(encoded(3_000)) is ContractDecode.Ok)
        assertTrue(StatusBarContractCodec.decode(encoded(-3_000)) is ContractDecode.Ok)
        val rejected = StatusBarContractCodec.decode(encoded(3_001)) as ContractDecode.Rejected
        assertTrue(rejected.message, rejected.message.contains("歌词时间偏移"))
        val ok = StatusBarContractCodec.decode(encoded(500)) as ContractDecode.Ok
        assertEquals(500, ok.contract.lyrics.offsetMs)
        assertTrue(ok.contract.lyrics.online)
    }
}
