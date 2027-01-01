package com.abyss.tools.core.shell.wireless

import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** SPAKE2（BoringSSL 变体）与配对协议：双方都用本实现，按 adb 的角色与包格式走一遍。 */
class Spake2AndPairingTest {

    private fun seed(step: Int, base: Int): ByteArray = ByteArray(64) { (it * step + base).toByte() }

    /**
     * 由独立的 Python 实现按 BoringSSL `spake25519.cc` 与 `x25519_sc_reduce(s[64])` 语义推导的向量
     * （算术经 RFC 8032 Ed25519 向量与 BoringSSL M/N 常量交叉锚定；修复前误取摘要前 32 字节，
     * 向量随之重钉——密码标量 = SHA-512(password) 完整 64 字节 mod L）。
     */
    @Test
    fun spake2MatchesReferenceVector() {
        val password = "123456".toByteArray(Charsets.US_ASCII) + ByteArray(64) { it.toByte() }
        val aliceSeed = ByteArray(64) { ((it * 7 + 3) % 256).toByte() }
        val bobSeed = ByteArray(64) { ((it * 11 + 5) % 256).toByte() }

        val alice = Spake2(Spake2.Role.ALICE, AdbPairing.CLIENT_NAME, AdbPairing.SERVER_NAME)
        val aliceMessage = alice.generateMessage(password, aliceSeed)
        assertEquals("75918dd890ff3b1b0ecb7b280e73a0aac969be11457ff99cfe5a5fd36d154fba", WirelessAdb.hex(aliceMessage))

        val bob = Spake2(Spake2.Role.BOB, AdbPairing.SERVER_NAME, AdbPairing.CLIENT_NAME)
        val bobMessage = bob.generateMessage(password, bobSeed)
        assertEquals("177068b02f895eb7deea95be498225a7f0f328532a8ab7c7a47cb699e5f2c4ba", WirelessAdb.hex(bobMessage))

        val expectedKey = "b03fa4a87b3f0c46298906548e2b24e44491d88fbff91d219f09d7250e4d8785" +
            "d27e04c72628d7ce9f97fde61f25d8d9b3a8a1cf674b185cc2c73e89e7475207"
        assertEquals(expectedKey, WirelessAdb.hex(alice.processMessage(bobMessage)))
        assertEquals(expectedKey, WirelessAdb.hex(bob.processMessage(aliceMessage)))

        assertEquals("34978819e2e3b579ecc42126f9af27a9", WirelessAdb.hex(Hkdf.expand(Hkdf.extract(ByteArray(0), Tls13Client.hex(expectedKey)), "adb pairing_auth aes-128-gcm key".toByteArray(Charsets.US_ASCII), 16)))
    }

    @Test
    fun differentPasswordsProduceDifferentKeys() {
        val password = "123456".toByteArray()
        val alice = Spake2(Spake2.Role.ALICE, AdbPairing.CLIENT_NAME, AdbPairing.SERVER_NAME)
        val bob = Spake2(Spake2.Role.BOB, AdbPairing.SERVER_NAME, AdbPairing.CLIENT_NAME)
        val aliceMessage = alice.generateMessage(password, seed(7, 3))
        val bobMessage = bob.generateMessage("654321".toByteArray(), seed(11, 5))
        assertNotEquals(
            WirelessAdb.hex(alice.processMessage(bobMessage)),
            WirelessAdb.hex(bob.processMessage(aliceMessage)),
        )
    }

    /** 双向内存通道：两个方向各自一个阻塞队列，没数据时等待（与真实套接字一致），只有对端关闭才返回 null。 */
    private class Closed

    private class FakeChannel(private val toPeer: LinkedBlockingQueue<Any>, private val fromPeer: LinkedBlockingQueue<Any>, private val exported: ByteArray) :
        ExportingChannel {
        override fun write(data: ByteArray) {
            toPeer.offer(data.copyOf())
        }

        override fun read(): ByteArray? {
            val item = fromPeer.poll(10, TimeUnit.SECONDS) ?: throw IOException("测试通道等待对端数据超时")
            return if (item is Closed) null else item as ByteArray
        }

        fun close() {
            toPeer.offer(Closed())
        }

        override fun exportKeyingMaterial(label: ByteArray, context: ByteArray, length: Int): ByteArray {
            assertArrayEquals(AdbPairing.EXPORTER_LABEL, label)
            assertEquals(10, label.size)
            return exported.copyOf()
        }
    }

    private fun simulateServer(serverChannel: FakeChannel, code: String, exported: ByteArray, expectKey: AdbKey) {
        val password = code.toByteArray(Charsets.US_ASCII) + exported
        val (type, aliceMessage) = AdbPairing.readPacket(serverChannel)
        assertEquals(AdbPairing.TYPE_SPAKE2_MSG, type)
        val bob = Spake2(Spake2.Role.BOB, AdbPairing.SERVER_NAME, AdbPairing.CLIENT_NAME)
        val bobMessage = bob.generateMessage(password, seed(11, 5))
        AdbPairing.writePacket(serverChannel, AdbPairing.TYPE_SPAKE2_MSG, bobMessage)
        val sharedKey = bob.processMessage(aliceMessage)
        val aesKey = Hkdf.expand(Hkdf.extract(ByteArray(0), sharedKey), "adb pairing_auth aes-128-gcm key".toByteArray(Charsets.US_ASCII), 16)

        val (infoType, encrypted) = AdbPairing.readPacket(serverChannel)
        assertEquals(AdbPairing.TYPE_PEER_INFO, infoType)
        val info = try {
            AdbPairing.decrypt(aesKey, 0, encrypted)
        } catch (e: Exception) {
            // 与 adbd 一致：解不开对端的 PeerInfo 就关闭通道
            serverChannel.close()
            return
        }
        assertEquals(AdbPairing.PEER_INFO_SIZE, info.size)
        assertEquals(AdbPairing.PEER_INFO_TYPE_RSA_PUBLIC_KEY, info[0].toInt())
        val publicKey = info.sliceArray(1 until info.size).let { bytes ->
            val end = bytes.indexOf(0)
            String(bytes, 0, if (end < 0) bytes.size else end, Charsets.US_ASCII)
        }
        assertEquals(expectKey.publicKeyString, publicKey)

        val deviceInfo = ByteArray(AdbPairing.PEER_INFO_SIZE)
        deviceInfo[0] = AdbPairing.PEER_INFO_TYPE_DEVICE_GUID.toByte()
        for (i in 0 until 16) deviceInfo[1 + i] = (i + 1).toByte()
        AdbPairing.writePacket(serverChannel, AdbPairing.TYPE_PEER_INFO, AdbPairing.encrypt(aesKey, 0, deviceInfo))
    }

    @Test
    fun pairingExchangesPublicKeyAndDeviceGuid() {
        val key = AdbKey.generate()
        val exported = ByteArray(64) { (it * 3).toByte() }
        val toServer = LinkedBlockingQueue<Any>()
        val toClient = LinkedBlockingQueue<Any>()
        val server = FakeChannel(toClient, toServer, exported)
        val client = FakeChannel(toServer, toClient, exported)
        val serverThread = Thread { simulateServer(server, "123456", exported, key) }
        serverThread.start()
        val result = AdbPairing.pair(client, "123456", key)
        serverThread.join(30_000)
        assertEquals("0102030405060708090a0b0c0d0e0f10", WirelessAdb.hex(result.deviceGuid!!))
        assertTrue(toServer.isEmpty())
    }

    @Test
    fun wrongCodeFailsInsteadOfPretendingSuccess() {
        val key = AdbKey.generate()
        val exported = ByteArray(64)
        val toServer = LinkedBlockingQueue<Any>()
        val toClient = LinkedBlockingQueue<Any>()
        val server = FakeChannel(toClient, toServer, exported)
        val client = FakeChannel(toServer, toClient, exported)
        val serverThread = Thread { simulateServer(server, "123456", exported, key) }
        serverThread.start()
        try {
            AdbPairing.pair(client, "000000", key)
            fail("配对码错误时不应配对成功")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("配对码"))
        }
        serverThread.join(30_000)
    }

    @Test
    fun packetHeaderIsBigEndianAndBounded() {
        val header = AdbPairing.header(AdbPairing.TYPE_PEER_INFO, 8208)
        assertEquals(1, header[0].toInt())
        assertEquals(1, header[1].toInt())
        assertEquals(0, header[2].toInt())
        assertEquals(0, header[3].toInt())
        assertEquals(0x20, header[4].toInt())
        assertEquals(0x10, header[5].toInt())
        try {
            AdbPairing.header(AdbPairing.TYPE_PEER_INFO, 0)
            AdbPairing.writePacket(FakeChannel(LinkedBlockingQueue(), LinkedBlockingQueue(), ByteArray(64)), 0, ByteArray(0))
            fail("空负载应被拒绝")
        } catch (e: IOException) {
            assertTrue(e.message != null)
        }
    }

    @Test
    fun channelReaderReassemblesSplitPayloads() {
        val chunks = ArrayDeque<ByteArray>()
        chunks.add(ByteArray(3) { 1 })
        chunks.add(ByteArray(2) { 2 })
        chunks.add(ByteArray(1) { 3 })
        val reader = ChannelReader.ofChannel(object : ExportingChannel {
            override fun write(data: ByteArray) = Unit
            override fun read(): ByteArray? = chunks.pollFirst()
            override fun exportKeyingMaterial(label: ByteArray, context: ByteArray, length: Int): ByteArray = ByteArray(0)
        })
        val assembled = reader.readFully(6)
        assertEquals(listOf(1, 1, 1, 2, 2, 3), assembled.map { it.toInt() })
    }
}
