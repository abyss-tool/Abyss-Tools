package com.abyss.tools.feature.island

import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 媒体 / 通知摘要的纯逻辑单测：标题截断、文本清洗、通知过滤（自身 / 前台服务 /
 * 常驻 / 分组摘要一律不进岛）。
 */
class IslandMediaTest {

    @Test
    fun `球体标题 —— 不超过上限原样，超过截断加上省略号`() {
        val short = MediaNow(title = "晴天", artist = null, isPlaying = true, hasNext = true, hasPrevious = false)
        assertEquals("晴天", short.displayTitle())
        val exact = MediaNow(title = "0123456789AB", artist = null, isPlaying = false, hasNext = false, hasPrevious = false)
        assertEquals("0123456789AB", exact.displayTitle())
        val long = MediaNow(title = "0123456789ABCDEFG", artist = null, isPlaying = false, hasNext = false, hasPrevious = false)
        assertEquals("0123456789AB…", long.displayTitle())
        assertEquals("012…", long.displayTitle(maxChars = 3))
    }

    @Test
    fun `文本清洗 —— null 与空白归 null，去控制字符并限长`() {
        assertNull(cleanText(null, 10))
        assertNull(cleanText("   ", 10))
        assertNull(cleanText("", 10))
        assertEquals("标题", cleanText("  标题\u0000 ", 10))
        assertEquals("01234", cleanText("0123456789", 5))
        assertNull(cleanText("abc", 0))
    }

    @Test
    fun `通知过滤 —— 本应用自己的通知一律忽略`() {
        assertFalse(NotificationFilter.isEligible("com.abyss.tools", "com.abyss.tools", 0))
        assertFalse(NotificationFilter.isEligible("", "com.abyss.tools", 0))
        assertTrue(NotificationFilter.isEligible("com.tencent.mm", "com.abyss.tools", 0))
    }

    @Test
    fun `通知过滤 —— 前台服务、常驻、分组摘要通知一律忽略`() {
        val self = "com.abyss.tools"
        val other = "com.example.app"
        assertFalse(NotificationFilter.isEligible(other, self, Notification.FLAG_FOREGROUND_SERVICE))
        assertFalse(NotificationFilter.isEligible(other, self, Notification.FLAG_ONGOING_EVENT))
        assertFalse(NotificationFilter.isEligible(other, self, Notification.FLAG_GROUP_SUMMARY))
        // 与普通标志混在一起仍然拒绝
        assertFalse(NotificationFilter.isEligible(other, self, Notification.FLAG_AUTO_CANCEL or Notification.FLAG_ONGOING_EVENT))
        assertTrue(NotificationFilter.isEligible(other, self, Notification.FLAG_AUTO_CANCEL or Notification.FLAG_SHOW_LIGHTS))
    }

    @Test
    fun `播放控制权限位 —— hasNext 与 hasPrevious 只是快照字段，不互相推导`() {
        val now = MediaNow(title = "t", artist = "a", isPlaying = false, hasNext = false, hasPrevious = true)
        assertFalse(now.hasNext)
        assertTrue(now.hasPrevious)
        assertEquals("a", now.artist)
    }
}
