package com.abyss.tools.core.shell.wireless

import java.math.BigInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** HKDF、TLS 1.3 密钥调度与曲线运算，全部用公开向量核对。 */
class HkdfAndCurveTest {

    private fun hex(text: String): ByteArray = Tls13Client.hex(text)

    @Test
    fun hkdfMatchesRfc5869Case1() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = hex("000102030405060708090a0b0c")
        val info = hex("f0f1f2f3f4f5f6f7f8f9")
        val prk = Hkdf.extract(salt, ikm)
        assertEquals("077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5", WirelessAdb.hex(prk))
        val okm = Hkdf.expand(prk, info, 42)
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            WirelessAdb.hex(okm),
        )
    }

    /** RFC 8448 §3（Simple 1-RTT Handshake）的密钥调度数值。 */
    @Test
    fun tls13KeyScheduleMatchesRfc8448() {
        val sharedSecret = hex("8bd4054fb55b9d63fdfbacf9f04b9f0d35e6d63f537563efd46272900f89492d")
        val earlySecret = Hkdf.extract(ByteArray(0), ByteArray(32))
        assertEquals("33ad0a1c607ec03b09e6cd9893680ce210adf300aa1f2660e1b22e10f170f92a", WirelessAdb.hex(earlySecret))
        val derived = Hkdf.deriveSecret(earlySecret, "derived", Hkdf.sha256Empty())
        assertEquals("6f2615a108c702c5678f54fc9dbab69716c076189c48250cebeac3576c3611ba", WirelessAdb.hex(derived))
        val handshakeSecret = Hkdf.extract(derived, sharedSecret)
        assertEquals("1dc826e93606aa6fdc0aadc12f741b01046aa6b99f691ed221a9f0ca043fbeac", WirelessAdb.hex(handshakeSecret))
        val helloHash = hex("860c06edc07858ee8e78f0e7428c58edd6b43f2ca3e6e95f02ed063cf0e1cad8")
        val clientHs = Hkdf.deriveSecret(handshakeSecret, "c hs traffic", helloHash)
        assertEquals("b3eddb126e067f35a780b3abf45e2d8f3b1a950738f52e9600746a0e27a55a21", WirelessAdb.hex(clientHs))
        val serverHs = Hkdf.deriveSecret(handshakeSecret, "s hs traffic", helloHash)
        assertEquals("b67b7d690cc16c4e75e54213cb2d37b4e9c912bcded9105d42befd59d391ad38", WirelessAdb.hex(serverHs))
        val derivedMaster = Hkdf.deriveSecret(handshakeSecret, "derived", Hkdf.sha256Empty())
        assertEquals("43de77e0c77713859a944db9db2590b53190a65b3ee2e4f12dd7a0bb7ce254b4", WirelessAdb.hex(derivedMaster))
        val masterSecret = Hkdf.extract(derivedMaster, ByteArray(32))
        assertEquals("18df06843d13a08bf2a449844c5f8a478001bc4d4c627984d5a41da8d0402919", WirelessAdb.hex(masterSecret))
        val serverFinishedHash = hex("9608102a0f1ccc6db6250b7b7e417b1a000eaada3daae4777a7686c9ff83df13")
        assertEquals("9e40646ce79a7f9dc05af8889bce6552875afa0b06df0087f792ebb7c17504a5", WirelessAdb.hex(Hkdf.deriveSecret(masterSecret, "c ap traffic", serverFinishedHash)))
        assertEquals("a11af9f05531f856ad47116b45a950328204b4f44bfb6b3a4b4f1f3fcb631643", WirelessAdb.hex(Hkdf.deriveSecret(masterSecret, "s ap traffic", serverFinishedHash)))
        assertEquals("fe22f881176eda18eb8f44529e6792c50c9a3f89452f68d8ae311b4309d3cf50", WirelessAdb.hex(Hkdf.deriveSecret(masterSecret, "exp master", serverFinishedHash)))
        assertEquals("dbfaa693d1762c5b666af5d950258d01", WirelessAdb.hex(Hkdf.expandLabel(clientHs, "key", ByteArray(0), 16)))
        assertEquals("5bd3c71b836e0b76bb73265f", WirelessAdb.hex(Hkdf.expandLabel(clientHs, "iv", ByteArray(0), 12)))
        assertEquals("17422dda596ed5d9acd890e3c63f5051", WirelessAdb.hex(Hkdf.expandLabel(Hkdf.deriveSecret(masterSecret, "c ap traffic", serverFinishedHash), "key", ByteArray(0), 16)))
    }

    @Test
    fun x25519MatchesRfc7748Vectors() {
        // RFC 7748 §6.1：标量须先按 decodeScalar25519 夹取再运算
        val scalar = X25519.clamp(hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"))
        val u = hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")
        assertEquals("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552", WirelessAdb.hex(X25519.scalarMult(scalar, u)))

        // RFC 7748 §5.2 迭代向量第 1 轮：标量与 u 坐标都是基点
        val base = X25519.basePoint()
        assertEquals("422c8e7a6227d7bca1350b3e2bb7279f7897b87bb6854b783c60e80311ae3079", WirelessAdb.hex(X25519.scalarMult(X25519.clamp(base), base)))

        // 两侧各自生成密钥后交换公钥，必须得到同一个共享密钥
        val a = X25519.generatePrivate(java.security.SecureRandom())
        val b = X25519.generatePrivate(java.security.SecureRandom())
        val sharedA = X25519.scalarMult(a, X25519.scalarMult(b, X25519.basePoint()))
        val sharedB = X25519.scalarMult(b, X25519.scalarMult(a, X25519.basePoint()))
        assertArrayEquals(sharedA, sharedB)
    }

    @Test
    fun ed25519BasePointMatchesRfc8032() {
        val seed = hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val scalar = Ed25519.scalarFromSeed(seed)
        val encoded = Ed25519.encode(Ed25519.multiply(scalar, Ed25519.BASE))
        assertEquals("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a", WirelessAdb.hex(encoded))
        assertNotNull(Ed25519.decode(encoded))
    }

    @Test
    fun spakeMaskPointsMatchBoringsslConstants() {
        assertEquals("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e", WirelessAdb.hex(Ed25519.encode(Ed25519.M)))
        assertEquals("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778", WirelessAdb.hex(Ed25519.encode(Ed25519.N)))
        // M、N 由哈希生成，带小阶分量：乘以 8L（协因子 × 群阶）才回到单位元
        val eightL = Ed25519.L.shiftLeft(3)
        assertEquals(WirelessAdb.hex(Ed25519.encode(Ed25519.neutral())), WirelessAdb.hex(Ed25519.encode(Ed25519.multiply(eightL, Ed25519.M))))
        assertEquals(WirelessAdb.hex(Ed25519.encode(Ed25519.neutral())), WirelessAdb.hex(Ed25519.encode(Ed25519.multiply(eightL, Ed25519.N))))
    }

    @Test
    fun decodeRejectsPointsNotOnCurve() {
        // y 任意取值时 x 由方程恢复，所以只有 y >= p 之类的输入才必定被拒
        val tooLarge = ByteArray(32)
        tooLarge[31] = 0x7f
        for (i in 0 until 31) tooLarge[i] = 0xff.toByte()
        assertNull(Ed25519.decode(tooLarge))
        assertNull(Ed25519.decode(ByteArray(31)))
        assertNull(Ed25519.decode(ByteArray(33)))
        assertEquals(BigInteger.ONE, Ed25519.multiply(BigInteger.ZERO, Ed25519.BASE).y)
    }
}
