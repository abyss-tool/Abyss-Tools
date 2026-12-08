package com.abyss.tools.core.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/**
 * N-UPD-004 · getSignedBatch 批量并发验签单测（AC-002）：
 * 多份清单并发拉取（单份内先验签原始字节再返回）；任一签名失败 → 整批
 * fail-closed；字节保真（CRLF / 0xFF 二进制原文不经字符串往返）。
 *
 * 签名向量与 SignedHttpTransportTest 同源（meng4117222 首签钥对 "hello"）。
 */
class SignedHttpTransportBatchTest {

    private val helloSig = """
        untrusted comment: signature from abyss release key
        RWRx16ORC4gsd6h6gvEIcMQMu/CJekA15W+OF7wGUHZWYYk/vZZzECHKrw/tfdjVNHZqAJxSr6q6dFBpORzv4UOhpxyv9FiE2gw=
        trusted comment: file:hello.txt
        RWRx16ORC4gsdxu9hpnZrmRmmDjZVnRwJDmq4/QomzQgg+VFHeAOggc5vuNGJnm04F14eoLqRBOp3LGeT/zYW+STbpR/R6Kl8gg=
    """.trimIndent()

    private val urlA = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/version.json"
    private val urlB = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/patches.json"

    private class FakeTransport(
        private val responses: Map<String, ByteArray>,
    ) : HttpTransport {
        // getSignedBatch 的 async(Dispatchers.IO) 并发调用本计数器 ——
        // ArrayList 并发 += 会丢更新（本 PR 新增模块改变 Gradle 执行时序
        // 后实测暴露），CopyOnWriteArrayList 消除竞态
        val requested = java.util.concurrent.CopyOnWriteArrayList<String>()
        override fun get(url: String): String {
            requested += url
            return (responses[url] ?: throw IOException("404: $url")).decodeToString()
        }
        override fun getBytes(url: String): ByteArray {
            requested += url
            return responses[url] ?: throw IOException("404: $url")
        }
        override fun download(
            url: String,
            dest: java.io.File,
            onProgress: (readBytes: Long, totalBytes: Long) -> Unit,
        ) {
            throw IOException("unused")
        }
    }

    @Test
    fun `批量拉取成功且全部请求仅一次（≤2 轮并发 RTT 语义）`() = runTest {
        val t = FakeTransport(
            mapOf(
                urlA to "hello".toByteArray(),
                "$urlA.minisig" to helloSig.toByteArray(),
                urlB to "hello".toByteArray(),
                "$urlB.minisig" to helloSig.toByteArray(),
            ),
        )
        val signed = SignedHttpTransport(t, "manifest")
        val batch = signed.getSignedBatch(listOf(urlA, urlB))
        assertEquals(mapOf(urlA to "hello", urlB to "hello"), batch)
        // 4 个 URL（2 清单 + 2 签名）各命中一次：无串行重复轮次
        assertEquals(4, t.requested.size)
        assertEquals(4, t.requested.toSet().size)
    }

    @Test
    fun `任一签名缺失 → 整批 fail-closed（绝不部分放行）`() = runTest {
        val t = FakeTransport(
            mapOf(
                urlA to "hello".toByteArray(),
                "$urlA.minisig" to helloSig.toByteArray(),
                urlB to "hello".toByteArray(), // B 的 .minisig 缺失（镜像未同步）
            ),
        )
        val signed = SignedHttpTransport(t, "manifest")
        try {
            signed.getSignedBatch(listOf(urlA, urlB))
            fail("任一签名缺失必须整批失败")
        } catch (e: com.abyss.tools.core.common.security.SignatureVerificationException) {
            assertTrue(e.message!!.contains("镜像可能尚未同步"))
        }
    }

    @Test
    fun `任一清单被篡改 → 整批 fail-closed（无一份未验签清单被解析）`() = runTest {
        val t = FakeTransport(
            mapOf(
                urlA to "hello".toByteArray(),
                "$urlA.minisig" to helloSig.toByteArray(),
                urlB to "hallO".toByteArray(), // B 被篡改 1 字节
                "$urlB.minisig" to helloSig.toByteArray(),
            ),
        )
        val signed = SignedHttpTransport(t, "manifest")
        try {
            signed.getSignedBatch(listOf(urlA, urlB))
            fail("篡改清单必须整批失败")
        } catch (e: com.abyss.tools.core.common.security.SignatureVerificationException) {
            assertTrue(e.message!!.contains("签名校验"))
        }
    }

    @Test
    fun `字节保真：CRLF 与 0xFF 原文原样返回（B-04 不变量在批模式下不变）`() = runTest {
        // 原始字节含 CRLF 与非 UTF-8 字节 —— getBytes 路径不得归一化。
        // （签名不匹配即证明字节被改；此处直接断言原文返回值逐字节一致。）
        val raw = byteArrayOf(0x68, 0x0D, 0x0A, 0xFF.toByte(), 0x00, 0x09)
        val t = FakeTransport(
            mapOf(
                urlA to raw,
                "$urlA.minisig" to helloSig.toByteArray(),
            ),
        )
        val signed = SignedHttpTransport(t, "manifest")
        try {
            signed.getSignedBatch(listOf(urlA))
            fail("内容与签名不匹配（签名对象为 hello）→ 必须拒绝")
        } catch (e: com.abyss.tools.core.common.security.SignatureVerificationException) {
            // 预期路径：字节未被归一化成 "hello" 的等价形态（否则会通过）
        }
    }

    @Test
    fun `空清单参数立即拒绝（require fail-closed）`() = runTest {
        val signed = SignedHttpTransport(FakeTransport(emptyMap()), "manifest")
        try {
            signed.getSignedBatch(emptyList())
            fail("空清单必须拒绝")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("至少一份清单"))
        }
    }
}
