package com.abyss.tools.feature.disguise

import com.abyss.tools.core.common.disguise.EffectVerdict
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-DSG-002 AC-003：判定内核五类 → 六态徽章语气不串味、诚实标注不为空。 */
class EffectVerdictBadgeTest {

    @Test
    fun onlyAppliedMapsToAppliedTone() {
        val applied = EffectVerdict.entries.filter { it.badgeTone() == EffectBadgeTone.APPLIED }
        assertEquals(listOf(EffectVerdict.APPLIED), applied)
    }

    @Test
    fun neutralVerdictsKeepNeutralTones() {
        assertEquals(EffectBadgeTone.UNVERIFIED, EffectVerdict.UNVERIFIED.badgeTone())
        assertEquals(EffectBadgeTone.CONFIG_WRITTEN_ONLY, EffectVerdict.CONFIG_WRITTEN_ONLY.badgeTone())
        assertFalse(EffectVerdict.CONFIG_WRITTEN_ONLY.honestLabel().isBlank())
        assertFalse(EffectVerdict.UNVERIFIED.honestLabel().isBlank())
    }

    @Test
    fun allVerdictsAreMapped() {
        val tones = EffectVerdict.entries.map { it.badgeTone() }.toSet()
        assertEquals(EffectVerdict.entries.size, tones.size)
        assertTrue(EffectBadgeTone.PROFILE_ONLY !in tones)
    }
}
