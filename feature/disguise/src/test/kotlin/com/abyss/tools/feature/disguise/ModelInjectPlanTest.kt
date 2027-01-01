package com.abyss.tools.feature.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-SBX-001（B3）· 注入决策的 fail-closed 契约。
 *
 * org.json 在 JVM 单测环境不可用，所以这里钉的是纯函数 [ModelInjectPlan.decide]；
 * parse 只负责取值并原样转交。四条必测路径（简报 B3）：schema 不符 / 包名不在
 * targets / 空 fields / 正常 —— 外加字段过滤与「全部被拒绝即不注入」。
 */
class ModelInjectPlanTest {

    private val fields = mapOf(
        "MODEL" to "Pixel 9 Pro",
        "BRAND" to "google",
        "FINGERPRINT" to "google/tokay/tokay:15/AP4A.250105.002/12838999:user/release-keys",
    )

    @Test
    fun `schema 不符 → 不注入`() {
        assertNull(ModelInjectPlan.decide(schema = "abyss-model-profile-v2", targets = listOf("pkg.a"), fields = fields, packageName = "pkg.a"))
        assertNull(ModelInjectPlan.decide(schema = null, targets = listOf("pkg.a"), fields = fields, packageName = "pkg.a"))
        assertNull(ModelInjectPlan.decide(schema = "", targets = listOf("pkg.a"), fields = fields, packageName = "pkg.a"))
    }

    @Test
    fun `包名不在 targets → 不注入（白名单是硬边界）`() {
        assertNull(ModelInjectPlan.decide(ModelInjectPlan.SCHEMA, listOf("pkg.other"), fields, packageName = "pkg.a"))
        assertNull(ModelInjectPlan.decide(ModelInjectPlan.SCHEMA, emptyList(), fields, packageName = "pkg.a"))
        assertNull(ModelInjectPlan.decide(ModelInjectPlan.SCHEMA, null, fields, packageName = "pkg.a"))
        assertNull(ModelInjectPlan.decide(ModelInjectPlan.SCHEMA, listOf("pkg.a"), fields, packageName = ""))
    }

    @Test
    fun `fields 缺失或为空 → 不注入`() {
        assertNull(ModelInjectPlan.decide(ModelInjectPlan.SCHEMA, listOf("pkg.a"), null, packageName = "pkg.a"))
        assertNull(ModelInjectPlan.decide(ModelInjectPlan.SCHEMA, listOf("pkg.a"), emptyMap(), packageName = "pkg.a"))
    }

    @Test
    fun `全部字段被拒绝 → 视为无可注入字段，不注入`() {
        val plan = ModelInjectPlan.decide(
            ModelInjectPlan.SCHEMA,
            listOf("pkg.a"),
            mapOf("VERSION.SDK_INT" to "35", "FOO" to "bar", "MODEL" to "  "),
            packageName = "pkg.a",
        )
        assertNull(plan)
    }

    @Test
    fun `正常契约 → 产出可写字段且 deep 原样透传`() {
        val plan = ModelInjectPlan.decide(ModelInjectPlan.SCHEMA, listOf("pkg.a", "pkg.b"), fields, packageName = "pkg.a", deep = true)
            ?: error("应产出注入计划")
        assertEquals("pkg.a", plan.packageName)
        assertEquals(fields, plan.fields)
        assertTrue(plan.deep)
        assertTrue(plan.rejected.isEmpty())
    }

    @Test
    fun `白名单外 / 禁改 / 空值字段不静默丢弃，进 rejected 并保留原因`() {
        val plan = ModelInjectPlan.decide(
            ModelInjectPlan.SCHEMA,
            listOf("pkg.a"),
            fields + mapOf("VERSION.SDK_INT" to "35", "FOO" to "bar", "BOARD" to ""),
            packageName = "pkg.a",
        ) ?: error("应产出注入计划")
        assertEquals(fields, plan.fields)
        assertEquals(setOf("VERSION.SDK_INT", "FOO", "BOARD"), plan.rejected.keys)
        assertTrue(plan.rejected["VERSION.SDK_INT"]!!.contains("SDK_INT"))
        assertTrue(plan.rejected["FOO"]!!.contains("白名单"))
        assertTrue(plan.rejected["BOARD"]!!.contains("空值"))
    }

    @Test
    fun `深度层 14 键全部在白名单内（契约与引擎同源）`() {
        val profile = DeviceProfiles.byId("pixel-9-pro") ?: error("预置档案缺失")
        val plan = ModelInjectPlan.decide(
            ModelInjectPlan.SCHEMA,
            listOf("pkg.a"),
            BuildFieldOverride.fieldMap(profile, deep = true),
            packageName = "pkg.a",
            deep = true,
        ) ?: error("应产出注入计划")
        assertEquals(14, plan.fields.size)
        assertTrue(plan.rejected.isEmpty())
    }
}
