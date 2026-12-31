package com.abyss.tools.core.privilege.backend.ops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · 参数 schema 敌意矩阵（FR-019 参数结构及参数约束；红线 12：
 * 无约束参数透传）。**全部敌意样本必须被拒**——不裁剪、不猜测、不静默降级。
 */
class OperationParamsTest {

    // ---- Token 级：敌意样本全拒 ----

    @Test fun hostileTokensAllRejected() {
        val schema = OperationParamsSchema(listOf(ParamSpec.Token("pkg")))
        for (hostile in ParamSpec.HOSTILE_SAMPLES) {
            val result = schema.validate(mapOf("pkg" to hostile))
            assertTrue("敌意样本未被拒：$hostile", result.isFailure)
        }
    }

    @Test fun legitimateTokensAccepted() {
        val schema = OperationParamsSchema(listOf(ParamSpec.Token("pkg")))
        for (ok in listOf("com.abyss.tools", "android", "GLOBAL_X9", "a-b_c.d:e", "0123")) {
            val result = schema.validate(mapOf("pkg" to ok))
            assertTrue("合法 token 被误拒：$ok", result.isSuccess)
            assertEquals(ok, result.getOrThrow().token("pkg"))
        }
    }

    @Test fun overlyLongTokenRejected() {
        val schema = OperationParamsSchema(listOf(ParamSpec.Token("pkg")))
        assertTrue(schema.validate(mapOf("pkg" to "a".repeat(129))).isFailure)
        assertTrue(schema.validate(mapOf("pkg" to "a".repeat(128))).isSuccess)
    }

    // ---- 自定义 pattern：收窄允许、放宽拒绝 ----

    @Test fun customNarrowPatternAccepted() {
        val schema = OperationParamsSchema(
            listOf(ParamSpec.Token("pkg", pattern = Regex("^[a-z][a-z0-9.]{2,64}$"))),
        )
        assertTrue(schema.validate(mapOf("pkg" to "com.example")).isSuccess)
        assertTrue(schema.validate(mapOf("pkg" to "Com.Example")).isFailure) // 收窄：大写被拒
    }

    @Test fun loosenedPatternRejectedAtConstruction() {
        assertThrows(IllegalArgumentException::class.java) {
            ParamSpec.Token("pkg", pattern = Regex(".*")) // 通配放宽
        }
        assertThrows(IllegalArgumentException::class.java) {
            ParamSpec.Token("pkg", pattern = Regex("^[^]*$")) // [^ 结构
        }
        assertThrows(IllegalArgumentException::class.java) {
            ParamSpec.Token("pkg", pattern = Regex("[a-z]+")) // 未锚定
        }
    }

    // ---- 枚举域 ----

    @Test fun enumAcceptsOnlyRegisteredValues() {
        val schema = OperationParamsSchema(
            listOf(ParamSpec.EnumValue("ns", allowed = setOf("system", "secure", "global"))),
        )
        assertTrue(schema.validate(mapOf("ns" to "secure")).isSuccess)
        for (bad in listOf("System", "system;rm", "", "x y", "systemx")) {
            assertTrue(schema.validate(mapOf("ns" to bad)).isFailure)
        }
    }

    @Test fun emptyEnumDomainRejectedAtConstruction() {
        assertThrows(IllegalArgumentException::class.java) {
            ParamSpec.EnumValue("ns", allowed = emptySet())
        }
    }

    // ---- 有界整数 ----

    @Test fun boundedIntDomainEnforced() {
        val schema = OperationParamsSchema(listOf(ParamSpec.BoundedInt("userId", min = 0, max = 20)))
        assertTrue(schema.validate(mapOf("userId" to "0")).isSuccess)
        assertTrue(schema.validate(mapOf("userId" to "20")).isSuccess)
        assertTrue(schema.validate(mapOf("userId" to "-1")).isFailure)
        assertTrue(schema.validate(mapOf("userId" to "21")).isFailure)
        assertTrue(schema.validate(mapOf("userId" to "abc")).isFailure)
        assertTrue(schema.validate(mapOf("userId" to "1.5")).isFailure)
        assertEquals(10, schema.validate(mapOf("userId" to "10")).getOrThrow().int("userId"))
    }

    // ---- 未知 / 缺失参数（无约束透传 = 红线 12）----

    @Test fun unknownKeyRejected() {
        val schema = OperationParamsSchema(listOf(ParamSpec.Token("pkg")))
        val result = schema.validate(mapOf("pkg" to "com.ok", "extra" to "injected"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("未知参数"))
    }

    @Test fun missingKeyRejected() {
        val schema = OperationParamsSchema(listOf(ParamSpec.Token("pkg"), ParamSpec.Token("key")))
        val result = schema.validate(mapOf("pkg" to "com.ok"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("缺失参数"))
    }

    @Test fun emptySchemaAcceptsOnlyEmptyInput() {
        val empty = OperationParamsSchema.EMPTY
        assertTrue(empty.validate(emptyMap()).isSuccess)
        assertTrue(empty.validate(mapOf("x" to "y")).isFailure)
        assertTrue(empty.validate(emptyMap()).getOrThrow().values.isEmpty())
    }

    // ---- schema 自身构造纪律 ----

    @Test fun duplicateParamNamesRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            OperationParamsSchema(listOf(ParamSpec.Token("pkg"), ParamSpec.Token("pkg")))
        }
    }

    @Test fun validatedParamsNotConstructibleExternally() {
        // internal constructor：外部只能经 validate 获得——编译期封闭（本测试
        // 钉死读取面：成功产物可读、原始入参不变）
        val schema = OperationParamsSchema(listOf(ParamSpec.Token("pkg")))
        val validated = schema.validate(mapOf("pkg" to "com.ok")).getOrThrow()
        assertEquals("com.ok", validated.token("pkg"))
        assertFalse(validated.values.isEmpty())
        assertNotNull(validated)
    }

    // ---- P11-D（F-4 NOTE-4）：AbsolutePath 参数种类 ----

    @Test fun absolutePathAcceptsAndroidPackageCodePath() {
        val schema = OperationParamsSchema(listOf(ParamSpec.AbsolutePath("apkPath")))
        assertTrue(schema.validate(mapOf("apkPath" to "/data/app/~~Xk3abc==/com.abyss.tools-xyz==/base.apk")).isSuccess)
        assertTrue(schema.validate(mapOf("apkPath" to "/data/app/com.abyss.tools-abc/base.apk")).isSuccess)
    }

    @Test fun absolutePathRejectsTraversalRelativeAndMeta() {
        val schema = OperationParamsSchema(listOf(ParamSpec.AbsolutePath("apkPath")))
        for (bad in listOf("data/app/base.apk", "/data/app/../x.apk", "/data/app/a;rm -rf.apk", "/data/app/$(id).apk", "/data/app/'q'.apk", "")) {
            assertTrue("应拒绝：$bad", schema.validate(mapOf("apkPath" to bad)).isFailure)
        }
    }
}
