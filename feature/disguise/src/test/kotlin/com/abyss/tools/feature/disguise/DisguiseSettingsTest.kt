package com.abyss.tools.feature.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-SBX-001（B5）· [DisguiseSettings] 新字段的往返契约。
 *
 * [DisguiseSettings] 自身需要 Context + SharedPreferences（JVM 单测环境里 android.jar
 * 是不可调用的桩），所以把可往返的部分抽成纯编解码 [InjectTargetsCodec] 在这里钉死：
 * 页面写入的集合经 encode → 落盘 → decode 必须逐项相等；空白项必须被剥掉；
 * 坏行必须丢弃而不是变成一个空包名目标。
 */
class DisguiseSettingsTest {

    @Test
    fun `目标白名单 encode 后 decode 逐项往返`() {
        val targets = setOf("com.tencent.mm", "com.eg.android.AlipayGphone", "org.example.app")
        assertEquals(targets, InjectTargetsCodec.decode(InjectTargetsCodec.encode(targets)))
    }

    @Test
    fun `往返保持插入顺序且无重复`() {
        val targets = linkedSetOf("b.app", "a.app", "b.app")
        assertEquals(listOf("b.app", "a.app"), InjectTargetsCodec.decode(InjectTargetsCodec.encode(targets)).toList())
    }

    @Test
    fun `normalize 去首尾空白并丢弃空项`() {
        assertEquals(setOf("a.app", "b.app"), InjectTargetsCodec.normalize(setOf(" a.app ", "", "  ", "b.app")))
    }

    @Test
    fun `decode 对 null 与坏行 fail-closed 丢弃`() {
        assertTrue(InjectTargetsCodec.decode(null).isEmpty())
        assertTrue(InjectTargetsCodec.decode("").isEmpty())
        assertEquals(setOf("a.app"), InjectTargetsCodec.decode("\n a.app \n\n   \n"))
    }
}
