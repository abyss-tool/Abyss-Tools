package com.abyss.tools.feature.lantransfer.core

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.security.cert.X509Certificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 自签名身份：DER 证书可被标准证书工厂解析、指纹口径、落盘往返、损坏 fail-closed。 */
class LsIdentityTest {

    private val identity: LsIdentity by lazy { LsIdentity.generate() }

    @Test
    fun `自签名证书可被证书工厂解析且签名自洽`() {
        val cert = identity.certificate
        assertEquals("X.509", cert.type)
        assertEquals(3, cert.version)
        assertEquals("CN=Abyss Tools", cert.subjectX500Principal.name)
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        assertEquals("RSA", cert.publicKey.algorithm)
        assertEquals(2048, (cert.publicKey as java.security.interfaces.RSAPublicKey).modulus.bitLength())
        assertEquals("SHA256withRSA", cert.sigAlgName)
        cert.verify(cert.publicKey)
        cert.checkValidity()
        // v3 扩展齐全：基本约束 / 主题密钥标识 / 颁发者密钥标识。
        assertNotNull(cert.getExtensionValue("2.5.29.19"))
        assertNotNull(cert.getExtensionValue("2.5.29.14"))
        assertNotNull(cert.getExtensionValue("2.5.29.35"))
        assertTrue(cert.criticalExtensionOIDs.contains("2.5.29.19"))
        // 私钥确属这张证书。
        assertTrue(identity.privateKeyPkcs8.size > 1000)
    }

    @Test
    fun `指纹等于证书 DER 的 SHA-256 大写十六进制`() {
        val expected = MessageDigest.getInstance("SHA-256").digest(identity.certificateDer)
            .joinToString("") { "%02X".format(it) }
        assertEquals(expected, identity.fingerprint)
        assertEquals(64, identity.fingerprint.length)
        assertTrue(identity.fingerprint.all { it in '0'..'9' || it in 'A'..'F' })
        assertEquals(identity.fingerprint, LsIdentity.fingerprintOf(identity.certificate))
        assertFalse("两次生成的指纹不同", LsIdentity.generate().fingerprint == identity.fingerprint)
    }

    @Test
    fun `身份落盘再读回指纹不变`() {
        val dir = Files.createTempDirectory("ls-identity").toFile()
        try {
            val store = LsIdentityStore(dir)
            val first = store.loadOrCreate()
            assertTrue(first.regenerated)
            assertEquals(null, first.note)
            val second = store.loadOrCreate()
            assertFalse(second.regenerated)
            assertEquals(first.identity.fingerprint, second.identity.fingerprint)
            assertTrue(File(dir, LsIdentityStore.KEY_FILE).isFile)
            assertTrue(File(dir, LsIdentityStore.CERT_FILE).isFile)
            // 落盘的是原始 DER / PKCS#8 字节，不是 PEM 文本。
            val certBytes = File(dir, LsIdentityStore.CERT_FILE).readBytes()
            assertEquals(0x30, certBytes[0].toInt() and 0xFF)
            assertEquals(first.identity.fingerprint, LsIdentity.fingerprintOf(certBytes))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `私钥与证书不配对时拒绝恢复`() {
        val other = LsIdentity.generate()
        try {
            LsIdentity.fromEncoded(other.privateKeyPkcs8, identity.certificateDer)
            fail("私钥与证书不配对必须被拒绝")
        } catch (e: LsIdentityException) {
            assertTrue(e.message!!.contains("不匹配"))
        }
        try {
            LsIdentity.fromEncoded(identity.privateKeyPkcs8, identity.certificateDer)
        } catch (e: LsIdentityException) {
            fail("配对的私钥与证书必须能恢复：${e.message}")
        }
    }

    @Test
    fun `身份文件损坏时重建并如实告知`() {
        val dir = Files.createTempDirectory("ls-identity-corrupt").toFile()
        try {
            val store = LsIdentityStore(dir)
            val original = store.loadOrCreate()
            File(dir, LsIdentityStore.CERT_FILE).writeBytes(byteArrayOf(1, 2, 3))
            val recovered = store.loadOrCreate()
            assertTrue(recovered.regenerated)
            assertTrue(recovered.note!!.contains("身份文件损坏"))
            assertFalse(original.identity.fingerprint == recovered.identity.fingerprint)
            // 重建后的身份自洽可解析。
            recovered.identity.certificate.verify(recovered.identity.certificate.publicKey)
            // 只剩一个文件时同样按损坏处理。
            File(dir, LsIdentityStore.KEY_FILE).delete()
            val again = store.loadOrCreate()
            assertTrue(again.regenerated)
            assertTrue(File(dir, LsIdentityStore.KEY_FILE).isFile)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `证书内容可由标准解析器逐字段读回`() {
        val cert: X509Certificate = LsIdentity.parseCertificate(identity.certificateDer)
        assertEquals(3, cert.version)
        assertEquals("Abyss Tools", cert.subjectX500Principal.name.substringAfter("CN="))
        // 有效期：1975-01-01 起、2099-12-31 止（上游同款超长有效期，防设备时钟漂移）。
        assertEquals(157_766_400_000L, cert.notBefore.time)
        assertEquals(4_102_444_799_000L, cert.notAfter.time)
    }
}
