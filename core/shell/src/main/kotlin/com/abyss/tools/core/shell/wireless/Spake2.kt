package com.abyss.tools.core.shell.wireless

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * BoringSSL 变体的 SPAKE2（`crypto/curve25519/spake25519.cc`），与 AOSP adb 配对一致。
 *
 * 与 RFC 9383 的差别（照 BoringSSL 实现，不照 RFC）：
 *  - 长度前缀是小端 8 字节；
 *  - 密码先取 SHA-512，再对**完整 64 字节摘要**做约减得到掩码标量（`x25519_sc_reduce(s[64])`
 *    的语义——历史版本误读成「只取前 32 字节」，与 adbd 的 BoringSSL 不一致，配对必然失败）；
 *  - 掩码标量有「低三位补零」的兼容补丁（`disable_password_scalar_hack` 关闭时的行为）；
 *  - 共享密钥是整个 SHA-512 摘要（64 字节）。
 *
 * 角色：客户端是 alice（掩码用 M），服务端是 bob（掩码用 N）。
 */
class Spake2(private val role: Role, myName: ByteArray, theirName: ByteArray) {

    enum class Role { ALICE, BOB }

    private val myName: ByteArray = myName.copyOf()
    private val theirName: ByteArray = theirName.copyOf()

    private var privateKey: BigInteger? = null
    private var passwordScalar: BigInteger? = null
    private var passwordHash: ByteArray? = null
    private var myMessage: ByteArray? = null

    /**
     * 生成本方要发出的消息（32 字节）。
     *
     * @param seed 64 字节随机数（调用方注入以便单测复现），约减后乘以 8 作为私钥
     */
    fun generateMessage(password: ByteArray, seed: ByteArray): ByteArray {
        require(seed.size == 64) { "种子必须是 64 字节" }
        require(password.isNotEmpty()) { "密码不能为空" }
        val scalar = Ed25519.fromLittleEndian(seed).mod(Ed25519.L).multiply(BigInteger.valueOf(8))
        val base = Ed25519.multiply(scalar, Ed25519.BASE)

        val digest = MessageDigest.getInstance("SHA-512").digest(password)
        passwordHash = digest
        // BoringSSL：SHA-512(password) 的完整 64 字节小端值经 x25519_sc_reduce 约减（mod L）；
        // 只取前 32 字节是历史误读，会导致与 adbd 配对必然失败（M7 审查修复项）
        var mask = Ed25519.fromLittleEndian(digest).mod(Ed25519.L)
        // 兼容补丁：逐位把低三位置零（每步加 L 的倍数）
        val order = Ed25519.L
        if (mask.testBit(0)) mask = mask.add(order)
        if (mask.testBit(1)) mask = mask.add(order.shiftLeft(1))
        if (mask.testBit(2)) mask = mask.add(order.shiftLeft(2))
        check(!mask.testBit(0) && !mask.testBit(1) && !mask.testBit(2)) { "掩码标量低三位没有清零" }

        privateKey = scalar
        passwordScalar = mask
        val maskPoint = Ed25519.multiply(mask, if (role == Role.ALICE) Ed25519.M else Ed25519.N)
        val message = Ed25519.add(base, maskPoint).encode()
        myMessage = message
        return message
    }

    /** 处理对方的消息，得到 64 字节共享密钥。只能调用一次。 */
    fun processMessage(theirMessage: ByteArray): ByteArray {
        val scalar = privateKey ?: throw IllegalStateException("还没有生成自己的消息")
        val mask = passwordScalar ?: throw IllegalStateException("还没有生成自己的消息")
        val hash = passwordHash ?: throw IllegalStateException("还没有生成自己的消息")
        val mine = myMessage ?: throw IllegalStateException("还没有生成自己的消息")
        require(theirMessage.size == 32) { "对方消息必须是 32 字节" }

        val theirs = Ed25519.decode(theirMessage) ?: throw IllegalArgumentException("对方消息不是曲线上的点")
        val peersMask = Ed25519.multiply(mask, if (role == Role.ALICE) Ed25519.N else Ed25519.M)
        val unmasked = Ed25519.add(theirs, Ed25519.negate(peersMask))
        val shared = Ed25519.multiply(scalar, unmasked).encode()

        val sha = MessageDigest.getInstance("SHA-512")
        fun update(data: ByteArray) {
            sha.update(Ed25519.littleEndian(BigInteger.valueOf(data.size.toLong()), 8))
            sha.update(data)
        }
        if (role == Role.ALICE) {
            update(myName)
            update(theirName)
            update(mine)
            update(theirMessage)
        } else {
            update(theirName)
            update(myName)
            update(theirMessage)
            update(mine)
        }
        update(shared)
        update(hash)
        return sha.digest()
    }

    /** 生成 64 字节随机种子。 */
    companion object {
        fun newSeed(random: SecureRandom): ByteArray {
            val seed = ByteArray(64)
            random.nextBytes(seed)
            return seed
        }
    }
}
