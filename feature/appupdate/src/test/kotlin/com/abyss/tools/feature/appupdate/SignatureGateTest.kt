package com.abyss.tools.feature.appupdate

import com.abyss.tools.feature.appupdate.SignatureVerdict.Match
import com.abyss.tools.feature.appupdate.SignatureVerdict.Mismatch
import com.abyss.tools.feature.appupdate.SignatureVerdict.Reason
import com.abyss.tools.feature.appupdate.SignatureVerdict.Unreadable
import org.junit.Assert.assertEquals
import org.junit.Test

class SignatureGateTest {

    private val a = "a".repeat(64)
    private val b = "b".repeat(64)

    @Test
    fun `指纹集合一致放行`() {
        assertEquals(Match(setOf(a)), SignatureGate.compare(setOf(a), setOf(a)))
        assertEquals(
            Match(setOf(a, b)),
            SignatureGate.compare(setOf(b, a), setOf(a, b)),
        )
    }

    @Test
    fun `指纹不一致拒绝并带回两侧指纹`() {
        val verdict = SignatureGate.compare(setOf(a), setOf(b)) as Mismatch
        assertEquals(setOf(a), verdict.installed)
        assertEquals(setOf(b), verdict.archive)
    }

    @Test
    fun `多签名者数量不同即拒绝`() {
        // 待装包多出一枚签名者：不是「包含即一致」
        assertEquals(Mismatch(setOf(a), setOf(a, b)), SignatureGate.compare(setOf(a), setOf(a, b)))
        assertEquals(Mismatch(setOf(a, b), setOf(a)), SignatureGate.compare(setOf(a, b), setOf(a)))
        assertEquals(Mismatch(setOf(a, b), setOf(a, "c".repeat(64))), SignatureGate.compare(setOf(a, b), setOf(a, "c".repeat(64))))
    }

    @Test
    fun `待装包无签名信息拒绝`() {
        assertEquals(
            Unreadable(Reason.ARCHIVE_UNSIGNED),
            SignatureGate.compare(setOf(a), emptySet()),
        )
    }

    @Test
    fun `已装应用签名不可读拒绝`() {
        assertEquals(
            Unreadable(Reason.INSTALLED_UNREADABLE),
            SignatureGate.compare(emptySet(), setOf(a)),
        )
    }

    @Test
    fun `两侧都读不到签名时按待装包无签名处理`() {
        assertEquals(
            Unreadable(Reason.ARCHIVE_UNSIGNED),
            SignatureGate.compare(emptySet(), emptySet()),
        )
    }

    @Test
    fun `指纹展示为冒号分组的大写形态`() {
        assertEquals("AA:BB", SignatureGate.display("aabb"))
        assertEquals(
            "AB:CD:EF:01",
            SignatureGate.display("abcdef01"),
        )
        assertEquals("", SignatureGate.display(""))
    }
}
