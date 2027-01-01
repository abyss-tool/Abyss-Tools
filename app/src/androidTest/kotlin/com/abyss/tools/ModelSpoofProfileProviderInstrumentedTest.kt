package com.abyss.tools

import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abyss.tools.feature.disguise.BuildFieldOverride
import com.abyss.tools.feature.disguise.DeviceProfiles
import com.abyss.tools.feature.disguise.DisguiseSettings
import com.abyss.tools.feature.disguise.InjectHeartbeatStore
import com.abyss.tools.feature.disguise.ModelInjectContract
import com.abyss.tools.feature.disguise.ModelInjectPlan
import com.abyss.tools.feature.disguise.SpoofLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * N-SBX-001（B4）· 宿主 Provider 的跨进程契约在真实系统进程里的证据。
 *
 * 验证三件事：① 清单合并后 `com.abyss.tools.modelspoof` 确实已注册为 exported Provider
 * （目标进程才可能查到它）；② 下发档案后 query 返回的 JSON 能被 [ModelInjectPlan.parse]
 * 按目标白名单正确裁决（非目标包 → 不注入）；③ call("heartbeat") 落账后页面数据源
 * [InjectHeartbeatStore] 能读到，且写路径全部拒绝。
 *
 * 同进程经 ContentResolver 走的是与跨进程相同的 Provider 入口（只是不经 binder）；
 * 真正「另一个 App 的进程来查询」属 LSPatch / LSPosed 真机验证范围，这里不声称覆盖。
 * 证据口径：模拟器通过（API 34 x86_64）。
 */
@RunWith(AndroidJUnit4::class)
class ModelSpoofProfileProviderInstrumentedTest {

    private val target get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver get() = target.contentResolver
    private val uri: Uri = ModelInjectContract.ACTIVE_URI

    @Test
    fun providerIsRegisteredAndServesDispatchedProfile_thenRecordsHeartbeat() {
        // ① 清单合并证据：authority 可解析到 Provider
        val client = resolver.acquireContentProviderClient(ModelInjectContract.AUTHORITY)
        assertNotNull("Provider ${ModelInjectContract.AUTHORITY} 未注册（清单合并失败？）", client)
        client?.close()

        val settings = DisguiseSettings(target)
        val store = InjectHeartbeatStore(target)
        val previousProfile = settings.activeInjectProfileId
        val previousTargets = settings.injectTargets
        val previousLevel = settings.modelSpoofLevel
        try {
            // 未下发 → 空 cursor
            settings.activeInjectProfileId = ""
            assertNull(fetchProfileJson())

            // 下发：Pixel 9 Pro 标准层，目标 = 本应用包名
            settings.modelSpoofLevel = SpoofLevel.STANDARD
            settings.injectTargets = setOf(target.packageName)
            settings.activeInjectProfileId = "pixel-9-pro"
            val json = fetchProfileJson()
            assertNotNull("下发后应返回契约 JSON", json)

            // ② 目标包 → 6 字段计划；非目标包 → 不注入
            val plan = ModelInjectPlan.parse(json ?: "", target.packageName)
            assertNotNull("目标包应得到注入计划", plan)
            assertEquals(6, plan?.fields?.size)
            assertEquals("Pixel 9 Pro", plan?.fields?.get("MODEL"))
            assertNull("非目标包不得注入", ModelInjectPlan.parse(json ?: "", "com.example.not.a.target"))
            assertNull("坏 JSON 必须 fail-closed", ModelInjectPlan.parse("{not json", target.packageName))

            // 深度层 → 14 字段
            settings.modelSpoofLevel = SpoofLevel.DEEP
            assertEquals(14, ModelInjectPlan.parse(fetchProfileJson() ?: "", target.packageName)?.fields?.size)

            // ③ 心跳落账（同进程调用：调用方 uid 即本应用）
            val extras = Bundle().apply {
                putInt(ModelInjectContract.EXTRA_APPLIED, 6)
                putInt(ModelInjectContract.EXTRA_FAILED, 0)
                putInt(ModelInjectContract.EXTRA_VERIFIED, 6)
                putLong(ModelInjectContract.EXTRA_AT, 1_700_000_000_000L)
            }
            val reply = resolver.call(uri, ModelInjectContract.METHOD_HEARTBEAT, target.packageName, extras)
            assertTrue("心跳应答回 ok=true", reply?.getBoolean(ModelInjectContract.EXTRA_OK, false) == true)
            val heartbeat = store.latest(target.packageName)
            assertNotNull(heartbeat)
            assertEquals(6, heartbeat?.verified)
            assertEquals(6, heartbeat?.total)
            assertTrue(heartbeat?.fullyVerified == true)
        } finally {
            settings.activeInjectProfileId = previousProfile
            settings.injectTargets = previousTargets
            settings.modelSpoofLevel = previousLevel
            store.clear()
        }
    }

    @Test
    fun writePathsAreRejected() {
        assertThrows<UnsupportedOperationException> { resolver.insert(uri, ContentValues()) }
        assertThrows<UnsupportedOperationException> { resolver.delete(uri, null, null) }
        assertThrows<UnsupportedOperationException> { resolver.update(uri, ContentValues(), null, null) }
        assertThrows<UnsupportedOperationException> {
            resolver.call(uri, "not-a-known-method", target.packageName, Bundle())
        }
        // 未知 path 返回空 cursor 而不是档案
        val other = resolver.query(
            Uri.parse("content://${ModelInjectContract.AUTHORITY}/other"),
            arrayOf("profile_json"),
            null,
            null,
            null,
        )
        // query 的平台签名返回可空 Cursor：这里要求「空 cursor 而不是 null」，所以显式拒绝 null
        checkNotNull(other) { "未知 path 应回归空 cursor，实际返回 null" }.use { c ->
            assertFalse(c.moveToFirst())
        }
    }

    @Test
    fun fieldsServedByProviderMatchEngineFieldMap() {
        val settings = DisguiseSettings(target)
        val previousProfile = settings.activeInjectProfileId
        val previousTargets = settings.injectTargets
        val previousLevel = settings.modelSpoofLevel
        try {
            settings.modelSpoofLevel = SpoofLevel.DEEP
            settings.injectTargets = setOf(target.packageName)
            settings.activeInjectProfileId = "pixel-9-pro"
            val plan = ModelInjectPlan.parse(fetchProfileJson() ?: "", target.packageName)
            val profile = DeviceProfiles.byId("pixel-9-pro") ?: error("预置档案缺失")
            assertEquals(BuildFieldOverride.fieldMap(profile, deep = true), plan?.fields)
        } finally {
            settings.activeInjectProfileId = previousProfile
            settings.injectTargets = previousTargets
            settings.modelSpoofLevel = previousLevel
        }
    }

    private fun fetchProfileJson(): String? =
        resolver.query(uri, arrayOf(ModelInjectContract.COLUMN_PROFILE_JSON), null, null, null)?.use { c ->
            val index = c.getColumnIndex(ModelInjectContract.COLUMN_PROFILE_JSON)
            if (c.moveToFirst() && index >= 0) c.getString(index) else null
        }

    private inline fun <reified T : Throwable> assertThrows(block: () -> Any?) {
        try {
            block()
            org.junit.Assert.fail("应抛出 ${T::class.java.simpleName}")
        } catch (e: Throwable) {
            assertTrue("异常类型不符：$e", e is T)
        }
    }
}
