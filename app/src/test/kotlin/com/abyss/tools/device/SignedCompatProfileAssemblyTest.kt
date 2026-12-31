package com.abyss.tools.device

import com.abyss.tools.core.device.compat.signed.CompatTrustRoot
import com.abyss.tools.core.device.compat.signed.InMemorySignedProfileHighWaterStore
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
        assertTrue(SignedCompatProfileAssembly.currentProfiles(store).isEmpty())
    }

    @Test fun fileHighWaterStoreRoundTripsAndSurvivesBadFiles() {
        val dir = tmp.newFolder("compat")
        val store = SignedCompatProfileAssembly.fileHighWaterStore(dir)
        store.save(mapOf("root-su-google-redfin" to 2, "root-su-samsung-x1" to 1))
        assertEquals(mapOf("root-su-google-redfin" to 2, "root-su-samsung-x1" to 1), store.load())
        // 损坏文件 → 空（fail-closed：无高水位只会更难接收）
        File(dir, "signed.highwater.properties").writeText("root-su-google-redfin=not-a-number\n")
        assertTrue(SignedCompatProfileAssembly.fileHighWaterStore(dir).load().isEmpty())
    }
}
