package com.abyss.tools.core.privilege.backend.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * P11-E · 钉选偏好存取测试（架构规格 §3.7 / P11-0 调度与回退规则「钉选管理」）。
 *
 * 不变量：
 *  - 偏好只决定 [DispatchMode]，默认值由装配层给定（现役 = Pin(root-su)）；
 *  - 解码严格 fail-closed：任何不合规持久化值都不被猜测（读取回落默认，快照如实上报损坏键）；
 *  - 按操作钉选优先于全局默认；清除按操作钉选即回落全局默认；
 *  - 后端 / 操作标识只接受安全 token（杜绝键注入）。
 */
class DispatchPreferenceTest {

    private val default = DispatchChoice.Pin("root-su")

    @Test fun `unpinned operation resolves to assembly default`() {
        val store = inMemoryDispatchPreferenceStore(default)
        assertEquals(DispatchChoice.Pin("root-su"), store.resolve("identity-probe"))
        assertEquals(default, store.snapshot().globalDefault)
    }

    @Test fun `operation pin overrides global default and clear falls back`() {
        val store = inMemoryDispatchPreferenceStore(default)
        store.setGlobalDefault(DispatchChoice.Auto)
        assertEquals(DispatchChoice.Auto, store.resolve("identity-probe"))
        store.setOperationChoice("identity-probe", DispatchChoice.Pin("root-su"))
        assertEquals(DispatchChoice.Pin("root-su"), store.resolve("identity-probe"))
        assertEquals(DispatchChoice.Auto, store.resolve("nexus-daemon-start"))
        store.setOperationChoice("identity-probe", null)
        assertEquals("清除按操作钉选 → 回落全局默认", DispatchChoice.Auto, store.resolve("identity-probe"))
        assertTrue(store.snapshot().perOperation.isEmpty())
    }

    @Test fun `choice maps to dispatch mode without touching eligibility`() {
        assertEquals(DispatchMode.Pinned("root-su"), DispatchChoice.Pin("root-su").toDispatchMode())
        assertEquals(DispatchMode.Auto, DispatchChoice.Auto.toDispatchMode())
    }

    @Test fun `codec round-trips valid values`() {
        assertEquals("auto", DispatchChoiceCodec.encode(DispatchChoice.Auto))
        assertEquals("pin:root-su", DispatchChoiceCodec.encode(DispatchChoice.Pin("root-su")))
        assertEquals(DispatchChoice.Auto, DispatchChoiceCodec.decode("auto"))
        assertEquals(DispatchChoice.Pin("shizuku-shell"), DispatchChoiceCodec.decode("pin:shizuku-shell"))
    }

    @Test fun `codec rejects malformed or hostile values without guessing`() {
        val hostile = listOf(
            "", " ", "AUTO", "pin:", "pin:Root-Su", "pin:../x", "pin:a/b", "pin:a b", "pin:a;rm", "pin:a\"b",
            "pin:" + "a".repeat(65), "pinned:root-su", "null", "auto ", " auto", " pin:root-su", "pin:root-su\u0000",
        )
        hostile.forEach { assertNull("应拒绝：'$it'", DispatchChoiceCodec.decode(it)) }
        assertNull(DispatchChoiceCodec.decode(null))
    }

    @Test fun `encode rejects invalid backend id`() {
        try {
            DispatchChoiceCodec.encode(DispatchChoice.Pin("bad id/with slash"))
            fail("非法后端标识必须拒绝编码")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("后端标识不合法"))
        }
    }

    @Test fun `corrupted persisted value falls back to default and is reported`() {
        val backing = HashMap<String, String>()
        backing[KeyValueDispatchPreferenceStore.KEY_OP_PREFIX + "identity-probe"] = "pin:; drop table"
        backing[KeyValueDispatchPreferenceStore.KEY_GLOBAL] = "garbage"
        val store = KeyValueDispatchPreferenceStore(default, { backing[it] }, { k, v -> if (v == null) backing.remove(k) else backing[k] = v }, { backing.keys.toList() })
        assertEquals("损坏的按操作值 → 默认（不猜测原意）", default, store.resolve("identity-probe"))
        val snap = store.snapshot()
        assertEquals(default, snap.globalDefault)
        assertEquals(listOf("global", "op:identity-probe"), snap.corruptedKeys)
        assertTrue(snap.perOperation.isEmpty())
    }

    @Test fun `snapshot lists per-operation pins sorted`() {
        val store = inMemoryDispatchPreferenceStore(default, initial = mapOf("nexus-daemon-start" to DispatchChoice.Auto, "identity-probe" to DispatchChoice.Pin("root-su")))
        val snap = store.snapshot()
        assertEquals(listOf("identity-probe", "nexus-daemon-start"), snap.perOperation.keys.toList())
        assertEquals(DispatchChoice.Auto, snap.perOperation["nexus-daemon-start"])
        assertFalse(snap.corruptedKeys.isNotEmpty())
    }

    @Test fun `operation id must be a safe token`() {
        val store = inMemoryDispatchPreferenceStore(default)
        listOf("../global", "a b", "", "op:x", "Identity-Probe", "x;y").forEach { bad ->
            try {
                store.setOperationChoice(bad, DispatchChoice.Auto)
                fail("非法操作标识必须拒绝：'$bad'")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("操作标识不合法"))
            }
        }
        try {
            store.resolve("../global")
            fail("非法操作标识必须拒绝")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test fun `token rule accepts the repository backend and operation ids`() {
        listOf("root-su", "shizuku-shell", "dhizuku", "device-admin", "nexus-daemon", "adb-wireless-local", "identity-probe", "nexus-daemon-start", "a", "a.b_c-d").forEach {
            assertTrue("应接受：$it", DispatchChoiceCodec.isValidToken(it))
        }
        listOf("-x", "_x", ".x", "1x y", "x/y", "x.y/z").forEach {
            assertFalse("应拒绝：$it", DispatchChoiceCodec.isValidToken(it))
        }
    }

    @Test fun `resolveStrict exposes a corrupted per-operation pin instead of silently falling back`() {
        val backing = HashMap<String, String>()
        backing[KeyValueDispatchPreferenceStore.KEY_OP_PREFIX + "identity-probe"] = "pin:\u0000"
        val store = KeyValueDispatchPreferenceStore(default, { backing[it] }, { k, v -> if (v == null) backing.remove(k) else backing[k] = v }, { backing.keys.toList() })
        val r = store.resolveStrict("identity-probe")
        assertTrue("$r", r is DispatchChoiceResolution.Corrupted)
        assertEquals("op:identity-probe", (r as DispatchChoiceResolution.Corrupted).key)
        assertEquals("兼容入口仍回落默认（不猜测原意）", default, store.resolve("identity-probe"))
    }

    @Test fun `corrupted global default is reported by resolveStrict and resolves to assembly default in compat path`() {
        val backing = HashMap<String, String>()
        backing[KeyValueDispatchPreferenceStore.KEY_GLOBAL] = "garbage"
        val store = KeyValueDispatchPreferenceStore(default, { backing[it] }, { k, v -> if (v == null) backing.remove(k) else backing[k] = v }, { backing.keys.toList() })
        assertEquals(DispatchChoiceResolution.Corrupted("global"), store.resolveStrict("identity-probe"))
        assertEquals(default, store.resolve("identity-probe"))
    }

    @Test fun `compat resolve falls back to a valid global default when the operation pin is corrupted`() {
        // 独立后备：按操作值损坏 + 全局默认有效
        val map = HashMap<String, String>()
        map[KeyValueDispatchPreferenceStore.KEY_OP_PREFIX + "identity-probe"] = "pin:\u0000"
        map[KeyValueDispatchPreferenceStore.KEY_GLOBAL] = "auto"
        val corrupted = KeyValueDispatchPreferenceStore(default, { map[it] }, { k, v -> if (v == null) map.remove(k) else map[k] = v }, { map.keys.toList() })
        assertEquals("按操作钉选损坏 → 全局默认（不跳到装配默认）", DispatchChoice.Auto, corrupted.resolve("identity-probe"))
    }

    @Test fun `resolveStrict reports override flag and global default`() {
        val store = inMemoryDispatchPreferenceStore(default, initial = mapOf("identity-probe" to DispatchChoice.Auto))
        assertEquals(DispatchChoiceResolution.Resolved(DispatchChoice.Auto, overridden = true), store.resolveStrict("identity-probe"))
        assertEquals(DispatchChoiceResolution.Resolved(default, overridden = false), store.resolveStrict("nexus-daemon-start"))
        store.setGlobalDefault(DispatchChoice.Pin("shizuku-shell"))
        assertEquals(DispatchChoiceResolution.Resolved(DispatchChoice.Pin("shizuku-shell"), overridden = false), store.resolveStrict("nexus-daemon-start"))
    }

    @Test fun `in-memory initial map goes through token validation`() {
        try {
            inMemoryDispatchPreferenceStore(default, initial = mapOf("bad op" to DispatchChoice.Auto))
            fail("非法操作标识必须拒绝")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("操作标识不合法"))
        }
    }
}
