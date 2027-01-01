package com.abyss.tools.feature.appupdate

import com.abyss.tools.feature.appupdate.VersionVerdict.Decided
import com.abyss.tools.feature.appupdate.VersionVerdict.ManualReason
import com.abyss.tools.feature.appupdate.VersionVerdict.NeedsManualCheck
import com.abyss.tools.feature.appupdate.VersionVerdict.Relation
import org.junit.Assert.assertEquals
import org.junit.Test

class VersionVerdictTest {

    // ── SemVer 路径 ────────────────────────────────────────────────────

    @Test
    fun `两侧都是 SemVer 时给出确定结论`() {
        assertEquals(Decided(Relation.UPDATE_AVAILABLE), VersionJudge.evaluate("1.2.3", "v1.2.4"))
        assertEquals(Decided(Relation.UP_TO_DATE), VersionJudge.evaluate("1.2.3", "v1.2.3"))
        assertEquals(Decided(Relation.INSTALLED_NEWER), VersionJudge.evaluate("1.2.4", "v1.2.3"))
    }

    @Test
    fun `tag 的 v 前缀被剥除且无前缀也能解析`() {
        assertEquals(Decided(Relation.UPDATE_AVAILABLE), VersionJudge.evaluate("1.0.0", "1.1.0"))
        assertEquals(Decided(Relation.UPDATE_AVAILABLE), VersionJudge.evaluate("1.0.0", "V1.1.0"))
        assertEquals(Decided(Relation.UPDATE_AVAILABLE), VersionJudge.evaluate("1.0.0", "  v1.1.0  "))
    }

    @Test
    fun `数值段按数值比较而不是字符串比较`() {
        // 字符串比较会把 1.9.0 排在 1.10.0 之后，SemVer 不会
        assertEquals(Decided(Relation.UPDATE_AVAILABLE), VersionJudge.evaluate("1.9.0", "v1.10.0"))
        assertEquals(Decided(Relation.INSTALLED_NEWER), VersionJudge.evaluate("2.0.0", "v1.99.99"))
    }

    @Test
    fun `预发布版本低于同号正式版`() {
        // 已装 1.0.0，Release 标的是 1.0.0-rc.1：不是更新
        assertEquals(Decided(Relation.INSTALLED_NEWER), VersionJudge.evaluate("1.0.0", "v1.0.0-rc.1"))
        // 已装 1.0.0-rc.1，Release 是 1.0.0：是更新
        assertEquals(Decided(Relation.UPDATE_AVAILABLE), VersionJudge.evaluate("1.0.0-rc.1", "v1.0.0"))
        assertEquals(Decided(Relation.UP_TO_DATE), VersionJudge.evaluate("1.0.0-beta.11", "v1.0.0-beta.11"))
    }

    @Test
    fun `构建元数据不参与比较`() {
        assertEquals(Decided(Relation.UP_TO_DATE), VersionJudge.evaluate("1.2.3+build.1", "v1.2.3"))
        assertEquals(Decided(Relation.UP_TO_DATE), VersionJudge.evaluate("1.2.3+build.1", "v1.2.3+other"))
    }

    // ── 非 SemVer 路径：不自动判定 ────────────────────────────────────

    @Test
    fun `已装版本不是 SemVer 时需人工判断`() {
        // Android 常见形态：四段版本号、日期版本号、两段版本号
        listOf("1.2.3.4", "2024.01.15", "1.0", "1.2.3-beta+", "", "v1.2.3").forEach { installed ->
            assertEquals(
                "应需人工判断：$installed",
                NeedsManualCheck(ManualReason.INSTALLED_NOT_SEMVER),
                VersionJudge.evaluate(installed, "v1.2.4"),
            )
        }
    }

    @Test
    fun `tag 不是 SemVer 时需人工判断`() {
        // 不做任何「截掉前缀 / 取数字」式猜测
        listOf("release-2024", "nightly", "1.2.3.4", "1.2", "2024-01-15", "").forEach { tag ->
            assertEquals(
                "应需人工判断：$tag",
                NeedsManualCheck(ManualReason.TAG_NOT_SEMVER),
                VersionJudge.evaluate("1.2.3", tag),
            )
        }
    }

    @Test
    fun `两侧都不是 SemVer 时需人工判断`() {
        assertEquals(
            NeedsManualCheck(ManualReason.BOTH_NOT_SEMVER),
            VersionJudge.evaluate("2024.01", "build-7712"),
        )
    }
}
