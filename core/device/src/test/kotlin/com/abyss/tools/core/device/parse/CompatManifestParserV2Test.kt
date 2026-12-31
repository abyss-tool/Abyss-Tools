package com.abyss.tools.core.device.parse

import com.abyss.tools.core.device.compat.CompatibilityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P10-B · abyss-compat-v2 解析矩阵（DC-027 0.5）：v2 可读、v1 仍可读、v1 禁携 v2 字段、域校验、值域 fail-closed。 */
class CompatManifestParserV2Test {

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("compat/$name")!!.readBytes().decodeToString()

    private fun base(schema: String, extra: String = "") = """
        {"schema":"$schema","revision":5,"generatedAt":"2026-12-31T00:00:00Z","minApp":"0.12.185",
         "profiles":[{"profileId":"p1","manufacturer":"Google","model":"Pixel 8","adapterId":"rootsu",
                      "adapterVersion":"1.0.0","compatibilityStatus":"THEORETICAL"$extra}]}
    """.trimIndent()

    @Test fun validV2FixtureParsesWithNewDimensions() {
        val m = CompatManifestParser.parseAndValidate(fixture("valid-v2.json"))
        assertEquals("abyss-compat-v2", m.schema)
        assertEquals(2, m.profiles.size)
        val p = m.profiles.first { it.profileId == "pixel8-tensor-v2" }
        assertEquals("GOOGLE_TENSOR", p.socFamily)
        assertEquals("MALI", p.gpuFamily)
        assertEquals("14", p.androidRelease)
        assertEquals(CompatibilityStatus.THEORETICAL, p.status)
        val wildcard = m.profiles.first { it.profileId == "pixel8-wildcard-v2" }
        assertNull(wildcard.socFamily)
        assertNull(wildcard.gpuFamily)
        assertNull(wildcard.androidRelease)
    }

    @Test fun v1FixtureStillParsesWithNullV2Fields() {
        val m = CompatManifestParser.parseAndValidate(fixture("valid-multi-brand.json"))
        assertEquals("abyss-compat-v1", m.schema)
        assertTrue(m.profiles.all { it.socFamily == null && it.gpuFamily == null && it.androidRelease == null })
    }

    @Test fun v1ManifestCarryingV2FieldsIsRejected() {
        try {
            CompatManifestParser.parseAndValidate(fixture("v2-fields-in-v1.json"))
            throw AssertionError("v1 清单携带 v2 字段应拒整档")
        } catch (e: CompatValidationException) {
            assertEquals(CompatErrorCode.E_COMPAT_SCHEMA, e.code)
        }
    }

    @Test fun badV2EnumIsRejectedAsValueError() {
        try {
            CompatManifestParser.parseAndValidate(fixture("bad-v2-enum.json"))
            throw AssertionError("越界枚举应拒整档")
        } catch (e: CompatValidationException) {
            assertEquals(CompatErrorCode.E_COMPAT_VALUE, e.code)
        }
        for (bad in listOf(", \"gpuFamily\":\"UNKNOWN\"", ", \"androidRelease\":\"fourteen\"", ", \"androidRelease\":\"14.\"")) {
            try {
                CompatManifestParser.parseAndValidate(base("abyss-compat-v2", bad))
                throw AssertionError("坏值 $bad 应拒整档")
            } catch (e: CompatValidationException) {
                assertEquals(CompatErrorCode.E_COMPAT_VALUE, e.code)
            }
        }
    }

    @Test fun expectedSchemaGuardsAgainstCrossDomainManifest() {
        // v2 清单进入 v1 域链 → 拒；v1 清单进入 v2 域链 → 拒；不指定域 → 任一可读
        try {
            CompatManifestParser.parseAndValidate(fixture("valid-v2.json"), expectedSchema = CompatManifestParser.SCHEMA)
            throw AssertionError("跨域清单应拒")
        } catch (e: CompatValidationException) {
            assertEquals(CompatErrorCode.E_COMPAT_SCHEMA, e.code)
        }
        try {
            CompatManifestParser.parseAndValidate(fixture("valid-multi-brand.json"), expectedSchema = CompatManifestParser.SCHEMA_V2)
            throw AssertionError("跨域清单应拒")
        } catch (e: CompatValidationException) {
            assertEquals(CompatErrorCode.E_COMPAT_SCHEMA, e.code)
        }
        assertEquals("abyss-compat-v2", CompatManifestParser.parseAndValidate(fixture("valid-v2.json")).schema)
    }

    @Test fun unknownSchemaStillRejected() {
        try {
            CompatManifestParser.parseAndValidate(base("abyss-compat-v3"))
            throw AssertionError("未知 schema 应拒")
        } catch (e: CompatValidationException) {
            assertEquals(CompatErrorCode.E_COMPAT_SCHEMA, e.code)
        }
    }

    @Test fun unknownKeysStillIgnoredForForwardCompatibility() {
        val m = CompatManifestParser.parseAndValidate(base("abyss-compat-v2", """, "futureKey": 1"""))
        assertEquals(1, m.profiles.size)
    }
}

