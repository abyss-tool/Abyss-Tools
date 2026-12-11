package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * UpdateMode fail-closed 解析测试（N-UPD-005 FR-001 / AC-001，纯 JVM）。
 *
 * 六夹具与 AbyssIndicatorStyleTest 同构：合法三值 + 空 / 未知 / 大小写
 * 不符 → 一律回退 AUTO（不抛、不猜）。
 */
class UpdateModeTest {

    @Test
    fun `parse null 回退 AUTO（键缺失即默认档）`() {
        assertEquals(UpdateMode.AUTO, UpdateMode.parse(null))
    }

    @Test
    fun `parse 空串 回退 AUTO`() {
        assertEquals(UpdateMode.AUTO, UpdateMode.parse(""))
    }

    @Test
    fun `parse 大写 PATCH 回退 AUTO（存储值精确匹配，不猜）`() {
        assertEquals(UpdateMode.AUTO, UpdateMode.parse("PATCH"))
    }

    @Test
    fun `parse 未知值 回退 AUTO（fail-closed 不抛）`() {
        assertEquals(UpdateMode.AUTO, UpdateMode.parse("bogus"))
    }

    @Test
    fun `parse auto 命中 AUTO`() {
        assertEquals(UpdateMode.AUTO, UpdateMode.parse("auto"))
    }

    @Test
    fun `parse patch 命中 PATCH 且 parse full 命中 FULL`() {
        assertEquals(UpdateMode.PATCH, UpdateMode.parse("patch"))
        assertEquals(UpdateMode.FULL, UpdateMode.parse("full"))
    }

    @Test
    fun `存储 key 往返稳定（持久化只认字符串 key）`() {
        UpdateMode.entries.forEach { mode ->
            assertEquals(mode, UpdateMode.parse(mode.storageKey))
        }
    }

    @Test
    fun `AUTO_KEY 常量与 AUTO storageKey 同源（防魔法字符串漂移）`() {
        assertEquals(UpdateMode.AUTO.storageKey, UpdateMode.UPDATE_MODE_AUTO_KEY)
    }
}
