package com.abyss.tools.core.device.parse

import com.abyss.tools.core.device.compat.CompatibilityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA-015 C-001b / C-004 / C-008（DC-027 §4 fail-closed 矩阵逐类错误码；矩阵闭合原则 C4）。 */
class CompatManifestParserTest {

    private fun manifest(vararg mutations: Pair<String, String>): String {
        val base = mapOf(
            "schema" to "\"abyss-compat-v1\"",
            "revision" to "3",
            "generatedAt" to "\"2026-12-29T00:00:00Z\"",
            "minApp" to "\"0.12.158\"",
            "profiles" to "[{\"profileId\":\"p-1\",\"manufacturer\":\"Xiaomi\",\"model\":\"2210132C\",\"adapterId\":\"root-su\",\"adapterVersion\":\"1.0.0\",\"compatibilityStatus\":\"VERIFIED\",\"verificationDate\":\"2026-12-01\"}]",
        ).toMutableMap()
        for ((k, v) in mutations) base[k] = v
        return base.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
    }

    private fun profile(vararg mutations: Pair<String, String>): String {
        val base = linkedMapOf(
            "profileId" to "\"p-1\"",
            "manufacturer" to "\"Xiaomi\"",
            "adapterId" to "\"root-su\"",
            "adapterVersion" to "\"1.0.0\"",
            "compatibilityStatus" to "\"THEORETICAL\"",
        )
        for ((k, v) in mutations) base[k] = v
        return base.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
    }

    private fun profiles(vararg ps: String): Pair<String, String> =
        "profiles" to "[" + ps.joinToString(",") { it } + "]"

    private fun expect(code: CompatErrorCode, json: String, cached: Int? = null) {
        try {
            CompatManifestParser.parseAndValidate(json, cached)
            throw AssertionError("应拒整档 [$code]，实际放行：$json")
        } catch (e: CompatValidationException) {
            assertEquals(code, e.code) // 矩阵闭合：每条坏输入有且仅有一个错误码
        }
    }

    @Test fun c001b_schemaMismatch() = expect(
        CompatErrorCode.E_COMPAT_SCHEMA,
        manifest("schema" to "\"abyss-compat-v2\""),
    )

    @Test fun c001b_badJson() = expect(CompatErrorCode.E_COMPAT_SCHEMA, "{not json")

    @Test fun c001b_profilesKeyMissing() {
        // §2：profiles 键缺失即拒（与空数组合法相对）
        val noProfiles = """{"schema":"abyss-compat-v1","revision":3,"generatedAt":"2026-12-29T00:00:00Z","minApp":"0.12.158"}"""
        expect(CompatErrorCode.E_COMPAT_SCHEMA, noProfiles)
    }

    @Test fun c001b_revisionNotPositive() = expect(
        CompatErrorCode.E_COMPAT_DOWNGRADE,
        manifest("revision" to "0"),
    )

    @Test fun c004_revisionDowngradeRejected() = expect(
        CompatErrorCode.E_COMPAT_DOWNGRADE,
        manifest("revision" to "2"),
        cached = 3,
    )

    @Test fun c004_revisionEqualOrHigherAccepted() {
        CompatManifestParser.parseAndValidate(manifest("revision" to "3"), cachedRevision = 3)
        CompatManifestParser.parseAndValidate(manifest("revision" to "4"), cachedRevision = 3)
    }

    @Test fun c001b_profileIdBadForm() = expect(
        CompatErrorCode.E_COMPAT_PROFILE_ID,
        manifest(profiles(profile("profileId" to "\"P_1\""))),
    )

    @Test fun c001b_profileIdDuplicate() = expect(
        CompatErrorCode.E_COMPAT_PROFILE_ID,
        manifest(profiles(profile(), profile("adapterVersion" to "\"1.0.1\""))),
    )

    @Test fun c001b_enumForbiddenValues() {
        for (v in listOf("UNTESTED", "PATCHED", "UNKNOWN")) {
            expect(CompatErrorCode.E_COMPAT_ENUM, manifest(profiles(profile("compatibilityStatus" to "\"$v\""))))
        }
    }

    @Test fun c001b_enumOutOfBounds() = expect(
        CompatErrorCode.E_COMPAT_ENUM,
        manifest(profiles(profile("compatibilityStatus" to "\"MAYBE\""))),
    )

    @Test fun c001b_dateBadForm() {
        expect(CompatErrorCode.E_COMPAT_DATE, manifest(profiles(profile("patchedAfter" to "\"2026/11/05\""))))
        expect(CompatErrorCode.E_COMPAT_DATE, manifest(profiles(profile("compatibilityStatus" to "\"VERIFIED\"", "verificationDate" to "\"2026-1-1\""))))
    }

    @Test fun c001b_versionBadForm() {
        expect(CompatErrorCode.E_COMPAT_VERSION, manifest("minApp" to "\"0.12\""))
        expect(CompatErrorCode.E_COMPAT_VERSION, manifest(profiles(profile("adapterVersion" to "\"v1\""))))
    }

    @Test fun c001b_valueManufacturerBlank() = expect(
        CompatErrorCode.E_COMPAT_VALUE,
        manifest(profiles(profile("manufacturer" to "\"\""))),
    )

    @Test fun c001b_valueNotesTooLong() = expect(
        CompatErrorCode.E_COMPAT_VALUE,
        manifest(profiles(profile("notes" to "\"" + "x".repeat(201) + "\""))),
    )

    @Test fun c001b_valueApiLevelInverted() = expect(
        CompatErrorCode.E_COMPAT_VALUE,
        manifest(profiles(profile("apiLevelMin" to "34", "apiLevelMax" to "31"))),
    )

    @Test fun c001b_valueApiLevelNonPositive() = expect(
        CompatErrorCode.E_COMPAT_VALUE,
        manifest(profiles(profile("apiLevelMin" to "0"))),
    )

    @Test fun c001b_valueKernelBuildBadForms() {
        for (kb in listOf("\"6\"", "\"6.6.\"", "\"6..6\"", "\"6.6.8.9\"", "\" 6.6\"", "\"\"")) {
            expect(CompatErrorCode.E_COMPAT_VALUE, manifest(profiles(profile("kernelBuild" to kb))))
        }
    }

    @Test fun c001b_valueKernelBuildGoodFormsAccepted() {
        CompatManifestParser.parseAndValidate(manifest(profiles(profile("kernelBuild" to "\"6.6\""))))
        CompatManifestParser.parseAndValidate(manifest(profiles(profile("kernelBuild" to "\"6.6.87\""))))
        CompatManifestParser.parseAndValidate(manifest(profiles(profile("kernelBuild" to "\"6.6.87-g1234\""))))
    }

    @Test fun c008_fingerprintIllegalRegexRejectedWholeManifest() = expect(
        CompatErrorCode.E_COMPAT_VALUE,
        manifest(profiles(profile("fingerprintPattern" to "\"[\""))),
    )

    @Test fun c008_fingerprintLegalRegexAccepted() {
        CompatManifestParser.parseAndValidate(manifest(profiles(profile("fingerprintPattern" to "\"redfin:13/.*\""))))
    }

    @Test fun c001b_valueUnsupportedCarryingPatchedAfter() = expect(
        CompatErrorCode.E_COMPAT_VALUE, // C5 / P2A-D-5
        manifest(profiles(profile("compatibilityStatus" to "\"UNSUPPORTED\"", "patchedAfter" to "\"2026-11-05\""))),
    )

    @Test fun c001b_emptyProfilesLegal() {
        val m = CompatManifestParser.parseAndValidate(manifest("profiles" to "[]"))
        assertTrue(m.profiles.isEmpty())
    }

    @Test fun c001b_unknownFieldsNotRejected() {
        // 前向兼容（DC-026 §5 同款）：新增未知字段不拒（已知字段值域违规才拒整档）
        CompatManifestParser.parseAndValidate(manifest() + ",\"futureTopLevel\":1")
        CompatManifestParser.parseAndValidate(manifest(profiles(profile("futureField" to "\"whatever\""))))
    }

    @Test fun c001b_goodManifestParsesAllFields() {
        val m = CompatManifestParser.parseAndValidate(manifest())
        assertEquals(1, m.profiles.size)
        val p = m.profiles[0]
        assertEquals("p-1", p.profileId)
        assertEquals(CompatibilityStatus.VERIFIED, p.status)
        assertEquals("2210132C", p.model)
        assertEquals("2026-12-01", p.verificationDate)
    }
}
