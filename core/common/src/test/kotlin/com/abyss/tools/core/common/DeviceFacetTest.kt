package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** N-DPR-001 §5 facet 并入纪律（P3）：默认值 fail-closed、不参与放行（结构不变式）。 */
class DeviceFacetTest {

    @Test fun unprobedDefaultsAreFailClosed() {
        val f = DeviceFacet.UNPROBED
        assertFalse(f.probed)
        assertEquals("", f.summary)
        assertFalse(f.privilegedChannelAvailable)
        assertNull(f.channelNote)
        assertNull(f.kernelVersion)
        assertNull(f.securityPatch)
        assertEquals("UNKNOWN", f.selinux)
        assertNull(f.bootloaderLocked)
        assertEquals(0L, f.probedAtEpochMs)
    }

    @Test fun snapshotDefaultCarriesUnprobedDeviceFacet() {
        // 回归守卫：既有 PrivilegeSnapshot 构造点零改动（默认值并入，NexusFacet 同构）
        assertEquals(DeviceFacet.UNPROBED, PrivilegeSnapshot().device)
    }

    @Test fun deviceFacetDoesNotAffectAllows() {
        // 放行公式唯一性（N-DPR-001 §5：facet 不参与放行——allows 仍只看能力集）
        val s = PrivilegeSnapshot(device = DeviceFacet(probed = true, privilegedChannelAvailable = true))
        assertFalse(s.allows(setOf(Capability.ACCESSIBILITY)))
        assertEquals(PrivilegeTier.BASIC, s.tier)
    }
}
