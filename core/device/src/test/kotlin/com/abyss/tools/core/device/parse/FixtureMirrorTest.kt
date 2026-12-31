package com.abyss.tools.core.device.parse

import com.abyss.tools.core.device.compat.CompatibilityStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/** 夹具即通道契约镜像（AGENTS.md 数据契约纪律；DC-027 §7）：合法清单可解析、坏夹具按矩阵拒整档。 */
class FixtureMirrorTest {

    @Test fun validMultiBrandFixtureParses() {
        val text = javaClass.classLoader!!.getResourceAsStream("compat/valid-multi-brand.json")!!
            .readBytes().decodeToString()
        val m = CompatManifestParser.parseAndValidate(text, cachedRevision = 3)
        assertEquals(3, m.profiles.size)
        assertEquals(CompatibilityStatus.THEORETICAL, m.profiles[0].status)
        assertEquals(CompatibilityStatus.VERIFIED, m.profiles[1].status)
        assertEquals(CompatibilityStatus.UNSUPPORTED, m.profiles[2].status)
    }

    @Test fun validV2FixtureParses() {
        val text = javaClass.classLoader!!.getResourceAsStream("compat/valid-v2.json")!!.readBytes().decodeToString()
        val m = CompatManifestParser.parseAndValidate(text, expectedSchema = CompatManifestParser.SCHEMA_V2)
        assertEquals("abyss-compat-v2", m.schema)
        assertEquals("GOOGLE_TENSOR", m.profiles[0].socFamily)
    }

    @Test fun v2FieldsInV1FixtureRejected() {
        val text = javaClass.classLoader!!.getResourceAsStream("compat/v2-fields-in-v1.json")!!.readBytes().decodeToString()
        try {
            CompatManifestParser.parseAndValidate(text)
            throw AssertionError("v1 清单携带 v2 字段应拒整档")
        } catch (e: CompatValidationException) {
            assertEquals(CompatErrorCode.E_COMPAT_SCHEMA, e.code)
        }
    }

    @Test fun badEnumFixtureRejected() {
        val text = javaClass.classLoader!!.getResourceAsStream("compat/bad-enum.json")!!
            .readBytes().decodeToString()
        try {
            CompatManifestParser.parseAndValidate(text)
            throw AssertionError("禁携 PATCHED 应拒整档")
        } catch (e: CompatValidationException) {
            assertEquals(CompatErrorCode.E_COMPAT_ENUM, e.code)
        }
    }
}
