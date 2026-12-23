package com.abyss.tools.feature.lantransfer.core

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 协议线格式契约（LocalSend v2.2）：字段名、缺省值、fail-closed 解码。 */
class LsProtocolTest {

    @Test
    fun `通告报文编码带 announce 且可原样回读`() {
        val device = LsRegisterRequest(
            alias = "Nice Orange",
            version = "2.2",
            deviceModel = "Samsung",
            deviceType = "mobile",
            fingerprint = "ABC",
            port = 53317,
            protocol = "https",
            download = true,
        )
        val bytes = LsDiscovery.encodeAnnouncement(device)
        val text = bytes.toString(Charsets.UTF_8)
        assertTrue(text.contains("\"announce\":true"))
        assertTrue(text.contains("\"protocol\":\"https\""))
        assertTrue(text.contains("\"download\":true"))
        val decoded = LsDiscovery.decodeAnnouncement(bytes)
        assertEquals("Nice Orange", decoded.alias)
        assertEquals("mobile", decoded.deviceType)
        assertEquals(53317, decoded.port)
        assertEquals(true, decoded.announce)
    }

    @Test
    fun `register 报文解码忽略未知字段并保留必填项`() {
        val text = """
            {"alias":"Secret Banana","version":"2.0","deviceModel":"Windows","deviceType":"desktop",
             "fingerprint":"random string","port":53317,"protocol":"https","download":true,
             "futureField":"v3 draft"}
        """.trimIndent()
        val dto = LsProtocol.decode<LsRegisterRequest>(text)
        assertEquals("Secret Banana", dto.alias)
        assertEquals("Windows", dto.deviceModel)
        assertEquals(53317, dto.port)
        assertEquals("https", dto.protocol)
        assertTrue(dto.download)
        val peer = dto.toPeer("192.168.1.20", LsPeerSource.REGISTER)
        requireNotNull(peer)
        assertTrue(peer.tls)
        assertEquals(LsPeerSource.REGISTER, peer.source)
        assertEquals("192.168.1.20", peer.host)
    }

    @Test
    fun `register 报文缺端口或协议即拒绝`() {
        val missingPort = """{"alias":"x","version":"2.0","fingerprint":"abc","protocol":"https"}"""
        try {
            LsProtocol.decode<LsRegisterRequest>(missingPort)
            fail("缺端口必须被拒绝")
        } catch (e: LsProtocolException) {
            assertTrue(e.cause is SerializationException)
        }
        val badProtocol = """{"alias":"x","version":"2.0","fingerprint":"abc","port":1,"protocol":"ftp"}"""
        val dto = LsProtocol.decode<LsRegisterRequest>(badProtocol)
        assertNull("未知协议不是 LocalSend 成员", dto.toPeer("10.0.0.1", LsPeerSource.SCAN))
    }

    @Test
    fun `可空字段为空时不写 null 且 download 缺省为 false`() {
        val info = LsInfoResponse(alias = "Phone", fingerprint = "FP")
        val text = LsProtocol.encode(info)
        assertFalse(text.contains("deviceModel"))
        assertFalse(text.contains("deviceType"))
        assertTrue(text.contains("\"download\":false"))
        val decoded = LsProtocol.decode<LsInfoResponse>(text)
        assertNull(decoded.deviceModel)
        assertFalse(decoded.download)
        assertEquals("FP", decoded.fingerprint)
    }

    @Test
    fun `prepare-upload 报文往返且文件表键即文件 id`() {
        val payload = LsPrepareUploadRequest(
            info = LsRegisterRequest(alias = "A", fingerprint = "F", port = 1, protocol = "https"),
            files = mapOf(
                "f1" to LsFileDto(id = "f1", fileName = "my image.png", size = 324242L, fileType = "image/png", sha256 = null),
                "f2" to LsFileDto(id = "f2", fileName = "note.txt", size = 12L, fileType = "text/plain", sha256 = "AB".repeat(32)),
            ),
        )
        val decoded = LsProtocol.decode<LsPrepareUploadRequest>(LsProtocol.encode(payload))
        assertEquals(setOf("f1", "f2"), decoded.files.keys)
        assertEquals(324242L, decoded.files.getValue("f1").size)
        assertNull(decoded.files.getValue("f1").sha256)
        assertEquals("AB".repeat(32), decoded.files.getValue("f2").sha256)

        val response = LsPrepareUploadResponse(sessionId = "s1", files = mapOf("f1" to "t1"))
        val decodedResponse = LsProtocol.decode<LsPrepareUploadResponse>(LsProtocol.encode(response))
        assertEquals("t1", decodedResponse.files.getValue("f1"))
    }

    @Test
    fun `设备类型未知值回退 desktop 且地址非法的成员被拒绝`() {
        assertEquals(LsDeviceType.MOBILE, LsDeviceType.of("mobile"))
        assertEquals(LsDeviceType.DESKTOP, LsDeviceType.of("fridge"))
        assertEquals(LsDeviceType.DESKTOP, LsDeviceType.of(null))
        val info = LsInfoResponse(alias = "PC", fingerprint = "FP")
        assertNull("非 IPv4 地址不入成员表", LsPeer.of("evil.example", info, 53317, true, LsPeerSource.MANUAL))
        assertNull("端口越界不入成员表", LsPeer.of("10.0.0.1", info, 70000, true, LsPeerSource.MANUAL))
        assertNull("空别名不入成员表", LsPeer.of("10.0.0.1", info.copy(alias = " "), 53317, true, LsPeerSource.MANUAL))
    }

    @Test
    fun `坏 JSON 与超长字段一律给人话拒绝`() {
        try {
            LsProtocol.decode<LsInfoResponse>("not json at all")
            fail("坏 JSON 必须被拒绝")
        } catch (e: LsProtocolException) {
            assertTrue(e.message!!.startsWith("报文不是合法的"))
        }
        val longAlias = LsRegisterRequest(alias = "x".repeat(65), fingerprint = "f", port = 1, protocol = "https")
        assertNull("别名超长不入成员表", longAlias.toPeer("10.0.0.1", LsPeerSource.SCAN))
        assertFalse(isValidSha256("abc"))
        assertFalse(isValidSha256(null))
        assertTrue(isValidSha256("0123456789ABCDEF".repeat(4)))
        assertEquals(64, "0123456789ABCDEF".repeat(4).length)
    }

    @Test
    fun `关闭加密或地址非法的对端不可作为发送目标`() {
        val encrypted = LsRegisterRequest(alias = "PC", fingerprint = "F", port = 53317, protocol = "https")
            .toPeer("192.168.1.8", LsPeerSource.SCAN)
        requireNotNull(encrypted)
        assertTrue(encrypted.isUsable)
        assertTrue("https://192.168.1.8:53317" == encrypted.url)

        val plain = LsRegisterRequest(alias = "PC", fingerprint = "random", port = 53317, protocol = "http")
            .toPeer("192.168.1.8", LsPeerSource.SCAN)
        requireNotNull(plain)
        assertFalse("未加密对端可以被发现，但不能作为发送目标", plain.isUsable)

        assertFalse("地址非法不可作为目标", encrypted.copy(host = "999.1.1.1").isUsable)
        assertFalse("端口越界不可作为目标", encrypted.copy(port = 70000).isUsable)
        assertEquals("https://192.168.1.8:53317", encrypted.key)
    }

    @Test
    fun `非 LocalSend 的数据报被忽略`() {
        try {
            LsDiscovery.decodeAnnouncement("hello".toByteArray())
            fail("非 JSON 数据报必须被拒绝")
        } catch (e: LsProtocolException) {
            // expected
        }
        try {
            LsDiscovery.decodeAnnouncement("""{"alias":"x","fingerprint":"","port":53317}""".toByteArray())
            fail("无指纹通告必须被拒绝")
        } catch (e: LsProtocolException) {
            // expected
        }
    }
}
