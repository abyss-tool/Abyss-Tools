package com.abyss.tools

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abyss.tools.feature.disguise.BuildFieldOverride
import com.abyss.tools.feature.disguise.DeviceProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * N-SBX-001（B8）· 在真实 Android 系统进程里证明「反射写入 Build.* 字段可行，且能原样恢复」。
 *
 * 这是应用层机型伪装（LSPatch / LSPosed 注入模块）的引擎级证据：模块在目标进程内做的
 * 事与本用例完全相同 —— snapshot → apply → 经公开字段读回 → restore。断言直接读
 * `Build.MODEL` 等公开字段（模拟第三方 App 的读法），而不是只看引擎自己的回执。
 *
 * 证据口径：本用例通过 = **模拟器通过（API 34 x86_64）**；不代表任何目标应用已被注入
 * （那依赖 LSPatch / LSPosed，属真机验证台账）。用例结束时 Build 字段必须回到真值。
 */
@RunWith(AndroidJUnit4::class)
class BuildFieldOverrideInstrumentedTest {

    private val profile = DeviceProfiles.byId("pixel-9-pro")
        ?: error("预置档案 pixel-9-pro 缺失")

    @Test
    fun reflectionWrite_buildFieldsReadSpoofedValues_andRestorePutsTruthBack() {
        val expected = BuildFieldOverride.fieldMap(profile, deep = true)
        val keys = expected.keys.toList()
        assertEquals("深度层应为 14 个字段", 14, keys.size)

        val snapshot = BuildFieldOverride.snapshot(keys)
        assertEquals("真实运行时上 14 个字段都应可读", 14, snapshot.size)
        val truthModel = snapshot["MODEL"]
        val truthFingerprint = snapshot["FINGERPRINT"]

        try {
            val report = BuildFieldOverride.apply(expected)
            assertTrue("写入失败明细：${report.failed}", report.failed.isEmpty())
            assertEquals(14, report.applied.size)

            // 第三方 App 视角：直接读公开静态字段
            assertEquals(profile.model, Build.MODEL)
            assertEquals("google", Build.BRAND)
            assertEquals("Google", Build.MANUFACTURER)
            assertEquals(profile.fingerprint, Build.FINGERPRINT)
            assertEquals(profile.androidRelease, Build.VERSION.RELEASE)
            assertEquals(profile.versionIncremental.substringBefore(':'), Build.VERSION.INCREMENTAL)
            // 引擎视角：逐字段读回比对零不一致
            assertTrue("读回不一致：${BuildFieldOverride.mismatches(expected)}", BuildFieldOverride.mismatches(expected).isEmpty())
        } finally {
            val restore = BuildFieldOverride.restore(snapshot)
            assertTrue("恢复失败明细：${restore.failed}", restore.failed.isEmpty())
        }

        assertEquals("restore 后 Build.MODEL 应回到快照真值", truthModel, Build.MODEL)
        assertEquals("restore 后 Build.FINGERPRINT 应回到快照真值", truthFingerprint, Build.FINGERPRINT)
        assertTrue(BuildFieldOverride.mismatches(snapshot).isEmpty())
    }

    @Test
    fun sdkInt_isNeverWritten_andBlankOrUnknownFieldsAreRejected() {
        val sdkBefore = Build.VERSION.SDK_INT
        val modelBefore = Build.MODEL
        val report = BuildFieldOverride.apply(
            mapOf(
                BuildFieldOverride.FORBIDDEN_SDK_INT to "1",
                "NOT_A_BUILD_FIELD" to "x",
                "MODEL" to "",
            ),
        )
        assertTrue("三个非法键都应被拒绝：$report", report.applied.isEmpty())
        assertEquals(setOf(BuildFieldOverride.FORBIDDEN_SDK_INT, "NOT_A_BUILD_FIELD", "MODEL"), report.failed.keys)
        assertEquals("SDK_INT 不得被触碰", sdkBefore, Build.VERSION.SDK_INT)
        assertEquals("空值不得写入 MODEL", modelBefore, Build.MODEL)
    }

    @Test
    fun standardLayer_writesExactlySixFields() {
        val expected = BuildFieldOverride.fieldMap(profile, deep = false)
        assertEquals(6, expected.size)
        val snapshot = BuildFieldOverride.snapshot(expected.keys)
        try {
            val report = BuildFieldOverride.apply(expected)
            assertTrue("写入失败明细：${report.failed}", report.failed.isEmpty())
            assertEquals(profile.model, Build.MODEL)
            assertTrue(BuildFieldOverride.mismatches(expected).isEmpty())
        } finally {
            assertTrue(BuildFieldOverride.restore(snapshot).failed.isEmpty())
        }
    }
}
