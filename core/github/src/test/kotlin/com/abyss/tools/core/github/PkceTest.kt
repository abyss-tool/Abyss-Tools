package com.abyss.tools.core.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** RFC 7636 PKCE(S256) 向量与 state 唯一性单测。 */
class PkceTest {

    @Test
    fun `RFC 7636 官方 S256 向量一致`() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.codeChallengeS256(verifier))
    }

    @Test
    fun `创建上下文生成合法 verifier challenge 与 state`() {
        val a = Pkce.create()
        val b = Pkce.create()
        assertEquals(a.codeChallenge, Pkce.codeChallengeS256(a.codeVerifier))
        assertEquals(43, a.codeVerifier.length)
        assertTrue(a.state.length >= 32)
        assertNotEquals(a.state, b.state)
        assertNotEquals(a.codeVerifier, b.codeVerifier)
    }
}
