package com.abyss.tools.core.device.identification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-DPR-001 0.5 FR-012 / AC-005：证据来源模型不变量与可信度规则。 */
class EvidenceTest {

    @Test fun unknownImpliesNullValueAndViceVersa() {
        val u: FieldReading<String> = FieldReading.unknown()
        assertNull(u.value)
        assertEquals(EvidenceSource.UNKNOWN, u.source)
        assertEquals(Confidence.NONE, u.confidence)
        assertFalse(u.isKnown)
        val m = FieldReading.measured("x", ReadingChannel.SHELL)
        assertEquals("x", m.value)
        assertTrue(m.isKnown)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invariantViolationIsRejected() {
        FieldReading(null, EvidenceSource.MEASURED, ReadingChannel.SHELL, Confidence.HIGH)
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownWithValueIsRejected() {
        FieldReading("x", EvidenceSource.UNKNOWN, ReadingChannel.NONE, Confidence.NONE)
    }

    @Test fun declaredAndInferredNeverReachHigh() {
        val d = FieldReading.declared("user", confidence = Confidence.HIGH)
        assertEquals(Confidence.MEDIUM, d.confidence)
        val i = FieldReading.inferred(true, confidence = Confidence.HIGH)
        assertEquals(Confidence.MEDIUM, i.confidence)
        val m = FieldReading.measured(1, ReadingChannel.RUNTIME, confidence = Confidence.HIGH)
        assertEquals(Confidence.HIGH, m.confidence)
    }

    @Test fun measuredOrUnknownCollapsesNull() {
        val k = FieldReading.measuredOrUnknown("v", ReadingChannel.SHELL, "失败")
        assertEquals(EvidenceSource.MEASURED, k.source)
        val u = FieldReading.measuredOrUnknown(null, ReadingChannel.SHELL, "失败")
        assertEquals(EvidenceSource.UNKNOWN, u.source)
        assertEquals("失败", u.note)
        assertEquals(ReadingChannel.SHELL, u.channel)
    }

    @Test fun declaredOrUnknownTreatsBlankAsMissing() {
        assertEquals(EvidenceSource.UNKNOWN, FieldReading.declaredOrUnknown("  ").source)
        assertEquals("abc", FieldReading.declaredOrUnknown(" abc ", note = "n").value)
    }

    @Test fun confidenceRulesTable() {
        assertEquals(Confidence.HIGH, ConfidenceRules.of(EvidenceSource.MEASURED))
        assertEquals(Confidence.MEDIUM, ConfidenceRules.of(EvidenceSource.MEASURED, CrossCheck.CONFLICT))
        assertEquals(Confidence.MEDIUM, ConfidenceRules.of(EvidenceSource.DECLARED))
        assertEquals(Confidence.LOW, ConfidenceRules.of(EvidenceSource.DECLARED, CrossCheck.CONFLICT))
        assertEquals(Confidence.LOW, ConfidenceRules.of(EvidenceSource.INFERRED, clues = 1))
        assertEquals(Confidence.MEDIUM, ConfidenceRules.of(EvidenceSource.INFERRED, clues = 2))
        assertEquals(Confidence.NONE, ConfidenceRules.of(EvidenceSource.UNKNOWN))
    }

    @Test fun degradeLowersOneStepAndKeepsNote() {
        val m = FieldReading.measured("v", ReadingChannel.SHELL, note = "a")
        val d = m.degraded("冲突")
        assertEquals(Confidence.MEDIUM, d.confidence)
        assertEquals("v", d.value)
        assertEquals("a；冲突", d.note)
        assertEquals(Confidence.LOW, ConfidenceRules.degrade(Confidence.MEDIUM))
        assertEquals(Confidence.NONE, ConfidenceRules.degrade(Confidence.NONE))
    }
}
