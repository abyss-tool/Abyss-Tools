package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** DC-021 / V-016：grant-v1 JSON 契约解析与 fail-closed 校验。 */
class GrantContractTest {

    private fun fixture(): String =
        javaClass.getResourceAsStream("/nexus/grant-v1.json")!!.readBytes().decodeToString()

    private val issuedAt = 1_734_489_600_000L

    @Test
    fun `合法夹具解析成功 - 能力集按序号还原`() {
        val grant = GrantContract.parse(fixture(), nowEpochMs = issuedAt + 1_000L).getOrThrow()
        assertEquals("nx-0123456789abcdef", grant.grantId)
        assertEquals(10234, grant.uid)
        assertEquals(setOf(NexusCapability.REMOTE_BINDER, NexusCapability.NEW_PROCESS), grant.capabilities)
    }

    @Test
    fun `toJson 与 parse 往返一致`() {
        val grant = NexusGrant(
            grantId = "nx-0123456789abcdef",
            certDigest = "9f".repeat(32),
            uid = 10234,
            packageName = "com.abyss.tools",
            capabilities = setOf(NexusCapability.NEW_PROCESS, NexusCapability.REMOTE_BINDER),
            issuedAtEpochMs = issuedAt,
            ttlMs = 60_000L,
        )
        val text = GrantContract.toJson(grant)
        val parsed = GrantContract.parse(text, nowEpochMs = issuedAt + 1_000L).getOrThrow()
        assertEquals(grant, parsed)
    }

    @Test
    fun `坏 schema - BAD_SCHEMA`() {
        val bad = fixture().replace("abyss-nexus-grant-v1", "abyss-nexus-grant-v2")
        val e = GrantContract.parse(bad, issuedAt + 1_000L).exceptionOrNull() as NexusGrantException
        assertEquals(GrantErrorCode.BAD_SCHEMA, e.code)
    }

    @Test
    fun `未知字段 - BAD_SCHEMA（不忽略未知键）`() {
        val bad = fixture().replace("\"scope\": \"host\"", "\"scope\": \"host\", \"extra\": 1")
        val e = GrantContract.parse(bad, issuedAt + 1_000L).exceptionOrNull() as NexusGrantException
        assertEquals(GrantErrorCode.BAD_SCHEMA, e.code)
    }

    @Test
    fun `坏 grantId / 坏证书 / 空 caps / 坏 scope / 超限 ttl - 逐类拒绝`() {
        val cases = listOf(
            fixture().replace("nx-0123456789abcdef", "nx-ZZZ") to GrantErrorCode.BAD_GRANT_ID,
            fixture().replace("9f9f", "zzzz") to GrantErrorCode.BAD_CERT,
            fixture().replace("[0, 2]", "[]") to GrantErrorCode.BAD_CAP,
            fixture().replace("\"host\"", "\"root\"") to GrantErrorCode.BAD_CAP,
            fixture().replace("\"ttlMs\": 60000", "\"ttlMs\": 999999999") to GrantErrorCode.BAD_CAP,
        )
        cases.forEach { (text, expected) ->
            val e = GrantContract.parse(text, issuedAt + 1_000L).exceptionOrNull() as NexusGrantException
            assertEquals("期望 $expected，实际 ${e.code}：${e.message}", expected, e.code)
        }
    }

    @Test
    fun `已过期 - EXPIRED；now=0 跳过过期检查`() {
        val expired = GrantContract.parse(fixture(), nowEpochMs = issuedAt + 60_001L)
        assertEquals(GrantErrorCode.EXPIRED, (expired.exceptionOrNull() as NexusGrantException).code)
        assertTrue(GrantContract.parse(fixture(), nowEpochMs = 0L).isSuccess)
    }

    @Test
    fun `坏 JSON 语法 - BAD_SCHEMA 而非崩溃`() {
        try {
            GrantContract.parse("{not-json", issuedAt)
            fail("坏 JSON 必须被拒绝")
        } catch (e: NexusGrantException) {
            assertEquals(GrantErrorCode.BAD_SCHEMA, e.code)
        }
    }
}
