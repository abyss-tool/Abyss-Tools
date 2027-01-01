package com.abyss.tools.core.shell.wireless

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 配对所依赖的安全通道：可读写，并能给出 TLS 导出密钥材料。 */
interface ExportingChannel {
    fun write(data: ByteArray)

    /** 读下一段数据；对端关闭返回 null。 */
    fun read(): ByteArray?

    fun exportKeyingMaterial(label: ByteArray, context: ByteArray, length: Int): ByteArray
}

/**
 * adb 无线调试配对协议（AOSP `pairing_connection.cpp` / `pairing_auth.cpp`）。
 *
 * 流程（在 TLS 1.3 通道内）：
 *  1. 配对密码 = 配对码的 ASCII 字节 + 64 字节 TLS 导出材料（标签 `adb-label\0`）；
 *  2. 交换 SPAKE2 消息（BoringSSL 变体，客户端是 alice），得到 64 字节共享密钥；
 *  3. 用共享密钥经 HKDF 派生 AES-128-GCM 密钥，交换加密的 PeerInfo（8192 字节）：
 *     客户端放自己的 adb 公钥串，服务端放设备 GUID。
 *  配对码不对时两边的 SPAKE2 密钥不同，解密 PeerInfo 会失败——配对就此失败，不会写入授权。
 */
object AdbPairing {

    const val HEADER_VERSION: Int = 1
    const val TYPE_SPAKE2_MSG: Int = 0
    const val TYPE_PEER_INFO: Int = 1
    const val PEER_INFO_SIZE: Int = 8192
    const val PEER_INFO_TYPE_RSA_PUBLIC_KEY: Int = 0
    const val PEER_INFO_TYPE_DEVICE_GUID: Int = 1
    const val MAX_PAYLOAD: Int = PEER_INFO_SIZE * 2

    /** 导出材料标签：adb 用的是 `sizeof("adb-label")`，即带结尾 NUL 的 10 字节。 */
    val EXPORTER_LABEL: ByteArray = byteArrayOf(0x61, 0x64, 0x62, 0x2d, 0x6c, 0x61, 0x62, 0x65, 0x6c, 0x00)

    const val EXPORTED_LENGTH: Int = 64

    /** 角色名同样带结尾 NUL（adb 用 `sizeof` 取长度）。 */
    val CLIENT_NAME: ByteArray = "adb pair client\u0000".toByteArray(Charsets.US_ASCII)
    val SERVER_NAME: ByteArray = "adb pair server\u0000".toByteArray(Charsets.US_ASCII)

    private val AES_INFO: ByteArray = "adb pairing_auth aes-128-gcm key".toByteArray(Charsets.US_ASCII)
    private const val AES_KEY_LENGTH: Int = 16
    private const val GCM_TAG_LENGTH: Int = 16
    private const val NONCE_LENGTH: Int = 12

    class Result(
        /** 服务端发来的 PeerInfo（已解密，8192 字节）。 */
        val peerInfo: ByteArray,
    ) {
        /** 设备 GUID（服务端 PeerInfo 的 type 为 DEVICE_GUID 时非空）。 */
        val deviceGuid: ByteArray?
            get() = if (peerInfo.isNotEmpty() && peerInfo[0].toInt() == PEER_INFO_TYPE_DEVICE_GUID) {
                peerInfo.sliceArray(1 until 1 + 16)
            } else {
                null
            }
    }

    /** 在已握手的安全通道上完成配对。 */
    fun pair(channel: ExportingChannel, code: String, key: AdbKey, random: SecureRandom = SecureRandom()): Result {
        require(code.length == 6 && code.all { it in '0'..'9' }) { "配对码须为 6 位数字" }
        val password = code.toByteArray(Charsets.US_ASCII) + channel.exportKeyingMaterial(EXPORTER_LABEL, ByteArray(0), EXPORTED_LENGTH)

        val spake = Spake2(Spake2.Role.ALICE, CLIENT_NAME, SERVER_NAME)
        val myMessage = spake.generateMessage(password, Spake2.newSeed(random))
        writePacket(channel, TYPE_SPAKE2_MSG, myMessage)

        val (theirType, theirMessage) = readPacket(channel)
        if (theirType != TYPE_SPAKE2_MSG || theirMessage.size != 32) {
            throw IOException("配对失败：服务端的 SPAKE2 消息不合法")
        }
        val sharedKey = spake.processMessage(theirMessage)

        val aesKey = Hkdf.expand(Hkdf.extract(ByteArray(0), sharedKey), AES_INFO, AES_KEY_LENGTH)

        val myInfo = ByteArray(PEER_INFO_SIZE)
        myInfo[0] = PEER_INFO_TYPE_RSA_PUBLIC_KEY.toByte()
        val publicKey = key.publicKeyString.toByteArray(Charsets.US_ASCII)
        if (publicKey.size > PEER_INFO_SIZE - 1) throw IOException("公钥过长：${publicKey.size}")
        publicKey.copyInto(myInfo, 1)
        writePacket(channel, TYPE_PEER_INFO, encrypt(aesKey, 0, myInfo))

        // 我方已发出用共享密钥加密的 PeerInfo；对端在此之后关闭通道，最常见的原因是配对码不符
        // 导致它解密失败（adbd 的行为），如实说明而不是只报「通道关闭」
        val (infoType, encrypted) = try {
            readPacket(channel)
        } catch (e: IOException) {
            throw IOException("配对失败：配对码不正确或已过期（对端在交换配对信息后关闭了通道）：${e.message}", e)
        }
        if (infoType != TYPE_PEER_INFO) throw IOException("配对失败：服务端没有返回配对结果")
        val theirs = try {
            decrypt(aesKey, 0, encrypted)
        } catch (e: Exception) {
            throw IOException("配对失败：配对码不正确或已过期", e)
        }
        if (theirs.size != PEER_INFO_SIZE) throw IOException("配对失败：服务端的配对结果长度不符")
        return Result(theirs)
    }

    /** AES-128-GCM：12 字节随机数前 8 字节是本方向序号（小端），无附加认证数据，标签附在密文后。 */
    fun encrypt(key: ByteArray, sequence: Long, plaintext: ByteArray): ByteArray = gcm(Cipher.ENCRYPT_MODE, key, sequence, plaintext)

    fun decrypt(key: ByteArray, sequence: Long, ciphertext: ByteArray): ByteArray = gcm(Cipher.DECRYPT_MODE, key, sequence, ciphertext)

    private fun gcm(mode: Int, key: ByteArray, sequence: Long, input: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_LENGTH * 8, nonce(sequence)))
        return cipher.doFinal(input)
    }

    internal fun nonce(sequence: Long): ByteArray {
        val out = ByteArray(NONCE_LENGTH)
        for (i in 0 until 8) out[i] = ((sequence ushr (8 * i)) and 0xff).toByte()
        return out
    }

    /** 包头 6 字节：版本 1、类型、负载长度（大端）。 */
    fun header(type: Int, payloadLength: Int): ByteArray =
        byteArrayOf(HEADER_VERSION.toByte(), type.toByte(), (payloadLength ushr 24).toByte(), (payloadLength ushr 16).toByte(), (payloadLength ushr 8).toByte(), payloadLength.toByte())

    fun writePacket(out: OutputStream, type: Int, payload: ByteArray) {
        if (payload.isEmpty() || payload.size > MAX_PAYLOAD) throw IOException("配对包负载长度非法：${payload.size}")
        out.write(header(type, payload.size))
        out.write(payload)
        out.flush()
    }

    fun writePacket(channel: ExportingChannel, type: Int, payload: ByteArray) {
        if (payload.isEmpty() || payload.size > MAX_PAYLOAD) throw IOException("配对包负载长度非法：${payload.size}")
        channel.write(header(type, payload.size) + payload)
    }

    fun readPacket(input: InputStream): Pair<Int, ByteArray> = readFromReader(ChannelReader.ofStream(input))

    fun readPacket(channel: ExportingChannel): Pair<Int, ByteArray> = readFromReader(ChannelReader.ofChannel(channel))

    private fun readFromReader(reader: ChannelReader): Pair<Int, ByteArray> {
        val header = reader.readFully(6)
        val version = header[0].toInt() and 0xff
        if (version != HEADER_VERSION) throw IOException("配对失败：包头版本不支持（$version）")
        val type = header[1].toInt() and 0xff
        val length = ((header[2].toInt() and 0xff) shl 24) or ((header[3].toInt() and 0xff) shl 16) or
            ((header[4].toInt() and 0xff) shl 8) or (header[5].toInt() and 0xff)
        if (length == 0 || length > MAX_PAYLOAD) throw IOException("配对失败：包头负载长度非法（$length）")
        return type to reader.readFully(length)
    }
}

/** 把按段到达的数据拼成按字节读取的流。 */
class ChannelReader private constructor(private val source: () -> ByteArray?) {
    private var buffer = ByteArray(0)

    fun readFully(length: Int): ByteArray {
        val out = ByteArrayOutputStream(length)
        var position = 0
        while (position < buffer.size && out.size() < length) {
            out.write(buffer[position].toInt())
            position++
        }
        buffer = buffer.sliceArray(position until buffer.size)
        while (out.size() < length) {
            val chunk = source() ?: throw IOException("配对通道已被对端关闭")
            val take = minOf(chunk.size, length - out.size())
            out.write(chunk, 0, take)
            buffer = chunk.sliceArray(take until chunk.size)
        }
        return out.toByteArray()
    }

    companion object {
        fun ofChannel(channel: ExportingChannel): ChannelReader = ChannelReader { channel.read() }

        fun ofStream(input: InputStream): ChannelReader = ChannelReader {
            val chunk = ByteArray(8192)
            val read = input.read(chunk)
            if (read < 0) null else chunk.sliceArray(0 until read)
        }
    }
}
