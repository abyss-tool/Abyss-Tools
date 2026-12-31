package com.abyss.tools.device

import com.abyss.tools.core.device.compat.signed.CompatTrustRoot
import com.abyss.tools.core.device.compat.signed.InMemorySignedProfileHighWaterStore
import com.abyss.tools.core.device.compat.signed.SignedProfileHighWater
import com.abyss.tools.core.device.compat.signed.SignedProfileVerification
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * P11-D · 生产装配纪律：信任根未获批前验证器**未激活**——任何档案字节对都不可
 * 产出证据（不得用测试密钥冒充生产信任根）。
 */
class SignedCompatProfileAssemblyTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test fun productionTrustRootIsUnconfigured() {
        assertFalse(SignedCompatProfileAssembly.PRODUCTION_TRUST_ROOT.configured)
        assertEquals(CompatTrustRoot.Unconfigured, SignedCompatProfileAssembly.PRODUCTION_TRUST_ROOT)
    }

    @Test fun productionVerifierIsInactiveForAnyInput() {
        val verifier = SignedCompatProfileAssembly.createVerifier()
        val store = SignedCompatProfileAssembly.createStore(InMemorySignedProfileHighWaterStore())
        val r = verifier.verify("{\"profileId\":\"x\"}".toByteArray(), "sig", LocalDate.of(2027, 1, 1), store.index)
        assertEquals(SignedProfileVerification.TrustRootUnconfigured, r)
        assertFalse(store.record(r))
        assertTrue(SignedCompatProfileAssembly.currentProfiles(store, "identity-probe").isEmpty())
    }

    @Test fun fileHighWaterStoreRoundTripsAndReportsCorruption() {
        val dir = tmp.newFolder("compat")
        val store = SignedCompatProfileAssembly.fileHighWaterStore(dir)
        store.save(SignedProfileHighWater(mapOf("root-su-google-redfin" to 2), mapOf("root-su-google-redfin" to "a".repeat(32))))
        val loaded = store.load()
        assertEquals(0, loaded.corruptEntries)
        assertEquals(mapOf("root-su-google-redfin" to 2), loaded.snapshot.revisions)
        assertEquals(mapOf("root-su-google-redfin" to "a".repeat(32)), loaded.snapshot.hashes)
        // 损坏条目如实上报（不静默当作空）
        File(dir, "signed.highwater.properties").writeText("root-su-google-redfin=not-a-number\n")
        assertEquals(1, SignedCompatProfileAssembly.fileHighWaterStore(dir).load().corruptEntries)
    }
}
