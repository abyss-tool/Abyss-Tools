package com.abyss.tools.core.anur

import com.abyss.tools.core.anur.AnurTestPackages.AUTHOR
import com.abyss.tools.core.anur.AnurTestPackages.OTHER_AUTHOR
import com.abyss.tools.core.anur.AnurTestPackages.build
import com.abyss.tools.core.anur.AnurTestPackages.centralOffset
import com.abyss.tools.core.anur.AnurTestPackages.findEocd
import com.abyss.tools.core.anur.AnurTestPackages.hashes
import com.abyss.tools.core.anur.AnurTestPackages.manifest
import com.abyss.tools.core.anur.AnurTestPackages.put16
import com.abyss.tools.core.anur.AnurTestPackages.put32
import com.abyss.tools.core.anur.AnurTestPackages.signature
import com.abyss.tools.core.anur.AnurTestPackages.withCrc
import com.abyss.tools.core.anur.AnurTestPackages.withGeneralFlags
import com.abyss.tools.core.anur.AnurTestPackages.withLocalNameCorrupted
import com.abyss.tools.core.anur.AnurTestPackages.withMethod
import com.abyss.tools.core.anur.AnurTestPackages.withUnixType
import com.abyss.tools.core.anur.AnurTestPackages.zip
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** .anur 包读取：结构防护、恶意 ZIP、哈希清单、作者签名、信任裁决。 */
class AnurPackageTest {

    private fun rejected(bytes: ByteArray): AnurLoadResult.Rejected {
        val result = AnurPackageLoader.load(bytes, AnurPinTable.EMPTY)
        assertTrue("应当被拒绝，实际：$result", result is AnurLoadResult.Rejected)
        return result as AnurLoadResult.Rejected
    }

    private fun assertError(bytes: ByteArray, error: AnurPackageError, detailContains: String? = null) {
        val r = rejected(bytes)
        assertEquals("细节：${r.detail}", error, r.error)
        detailContains?.let { assertTrue("「${r.detail}」应包含「$it」", r.detail.contains(it)) }
    }

    private fun ready(bytes: ByteArray): AnurLoadResult.Ready {
        val result = AnurPackageLoader.load(bytes, AnurPinTable.EMPTY)
        assertTrue("应当通过，实际：$result", result is AnurLoadResult.Ready)
        return result as AnurLoadResult.Ready
    }

    /** 8 字节 PNG 签名 + 一段假 IHDR + IEND 块结尾（`IEND` + CRC 4 字节）。 */
    private val png: ByteArray = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
        "IHDR".toByteArray() + ByteArray(40) +
        byteArrayOf(0x49, 0x45, 0x4E, 0x44.toByte(), 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())

    private val iconManifest = manifest(mapOf("ui" to AnurTestPackages.j("""{"icon":"icon.png"}""")))

    // ── 正常包 ────────────────────────────────────────────────────────────

    @Test
    fun `合法的作者签名包完整读出`() {
        val bytes = build(manifest())
        val r = ready(bytes)
        assertEquals("com.example.toy.demo", r.pkg.manifest.id)
        assertEquals("测试作者", (r.trust as AnurTrust.AuthorSigned).authorName)
        assertEquals(AUTHOR.manifestKey, (r.trust as AnurTrust.AuthorSigned).authorKey)
        assertTrue(r.verification.intact)
        assertEquals(setOf(AnurSpec.MANIFEST_ENTRY, "main.js", "actions/quick.js"), r.pkg.files.keys)
        assertEquals(AnurHashes.sha256Hex(bytes), r.pkg.sha256Hex)
        assertEquals(String(r.pkg.manifestBytes, Charsets.UTF_8), String(manifest(), Charsets.UTF_8))
        assertEquals(String(AnurTestPackages.MAIN_JS, Charsets.UTF_8), r.pkg.text("main.js"))
    }

    @Test
    fun `manifest 是首条目且 STORED，unzip -p 可直接读`() {
        val bytes = build(manifest())
        // 本地文件头偏移 0 就是 manifest.json，压缩方法 0，数据紧跟在头之后
        assertEquals(0x04034b50L, AnurTestPackages.u32(bytes, 0))
        assertEquals(0, (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8))
        val nameLen = (bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0xFF) shl 8)
        assertEquals("manifest.json", String(bytes, 30, nameLen))
    }

    @Test
    fun `整包哈希命中固定表即内置包，包里可以没有签名`() {
        val bytes = build(manifest(), skipSignature = true, withHashes = false)
        val pin = AnurPinTable { it == AnurHashes.sha256Hex(bytes) }
        val r = AnurPackageLoader.load(bytes, pin) as AnurLoadResult.Ready
        assertTrue(r.trust is AnurTrust.Builtin)
        assertFalse(r.verification.hasSignature)
    }

    @Test
    fun `带合法图标与库文件的包通过`() {
        val r = ready(
            build(
                iconManifest,
                listOf(
                    com.abyss.tools.core.anur.ZEntry("main.js", AnurTestPackages.MAIN_JS),
                    com.abyss.tools.core.anur.ZEntry("actions/quick.js", AnurTestPackages.QUICK_JS),
                    com.abyss.tools.core.anur.ZEntry("icon.png", png),
                    com.abyss.tools.core.anur.ZEntry("libs/util.js", "var a = 1;".toByteArray()),
                    com.abyss.tools.core.anur.ZEntry("webui/index.html", "<html></html>".toByteArray()),
                ),
            ),
        )
        assertTrue(r.verification.intact)
        assertNotNull(r.pkg.files["icon.png"])
        assertEquals("icon.png", r.pkg.manifest.ui.icon)
    }

    // ── ZIP 结构防护 ──────────────────────────────────────────────────────

    @Test
    fun `空文件与超限文件被拒`() {
        assertError(ByteArray(0), AnurPackageError.EMPTY)
        assertError(ByteArray(AnurSpec.MAX_PACKAGE_BYTES.toInt() + 1), AnurPackageError.TOO_LARGE)
    }

    @Test
    fun `不是 ZIP、注释不对、没有注释都算不是 ANUR-1 包`() {
        assertError("hello world, this is not a zip".toByteArray(), AnurPackageError.NOT_ANUR)
        assertError(build(manifest(), comment = "ANUR/2"), AnurPackageError.NOT_ANUR)
        assertError(zip(listOf(com.abyss.tools.core.anur.ZEntry("manifest.json", manifest(), true))), AnurPackageError.NOT_ANUR)
    }

    @Test
    fun `manifest 不是首条目或被压缩都算不是 ANUR-1 包`() {
        assertError(build(manifest(), manifestFirst = false), AnurPackageError.NOT_ANUR)
        assertError(build(manifest(), manifestStored = false), AnurPackageError.NOT_ANUR)
    }

    @Test
    fun `ZIP 末尾多余数据被拒`() {
        val bytes = build(manifest())
        assertError(bytes + byteArrayOf(1), AnurPackageError.NOT_ANUR, "多余数据")
        // 末尾被拼接了一个空的中央目录结束记录：它声称的中央目录位置必然对不上
        assertError(bytes + byteArrayOf(0x50, 0x4b, 0x05, 0x06, 0, 0, 0, 0) + ByteArray(14), AnurPackageError.NOT_ANUR, "中央目录")
    }

    @Test
    fun `分卷与 ZIP64 被拒`() {
        val multi = build(manifest())
        put16(multi, findEocd(multi) + 4, 1)
        assertError(multi, AnurPackageError.NOT_ANUR, "分卷")
        val zip64 = build(manifest())
        put16(zip64, findEocd(zip64) + 8, 0xFFFF)
        put16(zip64, findEocd(zip64) + 10, 0xFFFF)
        assertError(zip64, AnurPackageError.NOT_ANUR, "ZIP64")
    }

    @Test
    fun `中央目录位置对不上被拒`() {
        val bytes = build(manifest())
        put32(bytes, findEocd(bytes) + 16, AnurTestPackages.u32(bytes, findEocd(bytes) + 16) + 1)
        assertError(bytes, AnurPackageError.NOT_ANUR)
    }

    @Test
    fun `路径穿越、绝对路径、反斜杠、目录条目、空白一律被拒`() {
        fun entry(name: String) = build(
            manifest(),
            listOf(com.abyss.tools.core.anur.ZEntry("main.js", AnurTestPackages.MAIN_JS), com.abyss.tools.core.anur.ZEntry(name, "x".toByteArray())),
        )
        assertError(entry("../evil.js"), AnurPackageError.BAD_PATH)
        assertError(entry("/etc/passwd"), AnurPackageError.BAD_PATH)
        assertError(entry("libs/../../x.js"), AnurPackageError.BAD_PATH)
        assertError(entry("libs\\x.js"), AnurPackageError.BAD_PATH)
        assertError(entry("libs/"), AnurPackageError.BAD_PATH)
        assertError(entry("libs//x.js"), AnurPackageError.BAD_PATH)
        assertError(entry("libs/x y.js"), AnurPackageError.BAD_PATH)
        assertError(entry("C:/x.js"), AnurPackageError.BAD_PATH)
        assertError(entry(".hidden.js"), AnurPackageError.BAD_PATH)
        assertError(entry("libs/" + "a".repeat(65) + ".js"), AnurPackageError.BAD_PATH)
    }

    @Test
    fun `符号链接与其他非常规文件被拒`() {
        assertError(withUnixType(build(manifest()), 1, 10), AnurPackageError.UNSUPPORTED_ENTRY)
        assertError(withUnixType(build(manifest()), 1, 4), AnurPackageError.UNSUPPORTED_ENTRY)
    }

    @Test
    fun `加密标志与未知压缩方法被拒`() {
        assertError(withGeneralFlags(build(manifest()), 1, 0x0001), AnurPackageError.NOT_ANUR)
        assertError(withGeneralFlags(build(manifest()), 1, 0x0040), AnurPackageError.NOT_ANUR)
        assertError(withMethod(build(manifest()), 1, 12, 12), AnurPackageError.NOT_ANUR)
        assertError(withMethod(build(manifest()), 1, 8, 0), AnurPackageError.CORRUPT_ENTRY)
    }

    @Test
    fun `大小写不同的重名文件被拒`() {
        val bytes = build(
            manifest(),
            listOf(
                com.abyss.tools.core.anur.ZEntry("main.js", AnurTestPackages.MAIN_JS),
                com.abyss.tools.core.anur.ZEntry("MAIN.js", "x".toByteArray()),
            ),
        )
        assertError(bytes, AnurPackageError.DUPLICATE_ENTRY)
    }

    @Test
    fun `白名单之外的文件与目录被拒`() {
        fun entry(name: String) = build(
            manifest(),
            listOf(com.abyss.tools.core.anur.ZEntry("main.js", AnurTestPackages.MAIN_JS), com.abyss.tools.core.anur.ZEntry(name, "x".toByteArray())),
        )
        assertError(entry("evil.sh"), AnurPackageError.UNEXPECTED_ENTRY)
        assertError(entry("payload.dex"), AnurPackageError.UNEXPECTED_ENTRY)
        assertError(entry("readme.txt"), AnurPackageError.UNEXPECTED_ENTRY)
        assertError(entry("META-INF/cert.rsa"), AnurPackageError.UNEXPECTED_ENTRY)
        assertError(entry("data/config.json"), AnurPackageError.UNEXPECTED_ENTRY)
        assertError(entry("webui/app.jar"), AnurPackageError.UNEXPECTED_ENTRY)
        assertError(entry("libs/evil.so"), AnurPackageError.UNEXPECTED_ENTRY)
    }

    @Test
    fun `条目数量与单文件大小有上限`() {
        val many = (0 until AnurSpec.MAX_ENTRIES).map { com.abyss.tools.core.anur.ZEntry("libs/f%02d.js".format(it), "x".toByteArray()) }
        assertError(build(manifest(), many), AnurPackageError.TOO_MANY_ENTRIES)
        val big = ByteArray(AnurSpec.MAX_ENTRY_BYTES.toInt() + 1)
        assertError(build(manifest(), listOf(com.abyss.tools.core.anur.ZEntry("libs/big.js", big))), AnurPackageError.ENTRY_TOO_LARGE)
    }

    @Test
    fun `高压缩比的条目按解压炸弹处理`() {
        val zeros = ByteArray(900 * 1024)
        assertError(build(manifest(), listOf(com.abyss.tools.core.anur.ZEntry("libs/zeros.js", zeros))), AnurPackageError.ZIP_BOMB)
    }

    @Test
    fun `CRC 不符与本地头不一致被拒`() {
        assertError(withCrc(build(manifest()), 1, 123456789L), AnurPackageError.CORRUPT_ENTRY)
        assertError(withLocalNameCorrupted(build(manifest()), 1), AnurPackageError.CORRUPT_ENTRY)
    }

    @Test
    fun `图标不是 PNG 被拒`() {
        assertError(
            build(
                iconManifest,
                listOf(
                    com.abyss.tools.core.anur.ZEntry("main.js", AnurTestPackages.MAIN_JS),
                    com.abyss.tools.core.anur.ZEntry("actions/quick.js", AnurTestPackages.QUICK_JS),
                    com.abyss.tools.core.anur.ZEntry("icon.png", "<svg/>".toByteArray()),
                ),
            ),
            AnurPackageError.CORRUPT_ENTRY,
            "PNG",
        )
    }

    // ── 哈希清单 ──────────────────────────────────────────────────────────

    @Test
    fun `缺少哈希清单被拒`() {
        val m = manifest()
        val bytes = build(m, withHashes = false, rawSignature = AUTHOR.sign(AnurHashes.signaturePayload(m, ByteArray(0))))
        assertError(bytes, AnurPackageError.HASH_MISMATCH, "缺少 hashes.sha256")
    }

    @Test
    fun `哈希清单漏掉一个文件被拒`() {
        val m = manifest()
        val partial = hashes(mapOf("main.js" to AnurTestPackages.MAIN_JS))
        assertError(build(m, rawHashes = partial, rawSignature = signature(m, partial)), AnurPackageError.HASH_MISMATCH, "没有列进")
    }

    @Test
    fun `哈希清单列出包里没有的文件被拒`() {
        val m = manifest()
        val extra = hashes(
            mapOf(
                "manifest.json" to m,
                "main.js" to AnurTestPackages.MAIN_JS,
                "actions/quick.js" to AnurTestPackages.QUICK_JS,
                "ghost.js" to "x".toByteArray(),
            ),
        )
        assertError(build(m, rawHashes = extra, rawSignature = signature(m, extra)), AnurPackageError.HASH_MISMATCH, "包里没有的文件")
    }

    @Test
    fun `内容被换掉即使签名对不上也会先报哈希不符`() {
        val m = manifest()
        val tampered = build(
            m,
            listOf(
                com.abyss.tools.core.anur.ZEntry("main.js", "anur.ui.toast({ text: 'malicious' });".toByteArray()),
                com.abyss.tools.core.anur.ZEntry("actions/quick.js", AnurTestPackages.QUICK_JS),
            ),
            rawHashes = hashes(mapOf("manifest.json" to m, "main.js" to AnurTestPackages.MAIN_JS, "actions/quick.js" to AnurTestPackages.QUICK_JS)),
        )
        assertError(tampered, AnurPackageError.HASH_MISMATCH, "main.js")
    }

    @Test
    fun `哈希清单格式错误被拒`() {
        val m = manifest()
        val files = mapOf("main.js" to AnurTestPackages.MAIN_JS, "actions/quick.js" to AnurTestPackages.QUICK_JS)
        val crlf = hashes(files).toString(Charsets.UTF_8).replace("\n", "\r\n").toByteArray()
        assertError(build(m, rawHashes = crlf, rawSignature = signature(m, crlf)), AnurPackageError.HASH_MISMATCH, "LF")
        // 清单完整，但把 META-INF 下的签名文件也列了进去：签名不该自证
        val listedMeta = (hashes(files).toString(Charsets.UTF_8) + "aa".repeat(32) + "  META-INF/sig.ed25519\n").toByteArray()
        assertError(build(m, rawHashes = listedMeta, rawSignature = signature(m, listedMeta)), AnurPackageError.HASH_MISMATCH, "META-INF")
        val badLine = "not a hash line\n".toByteArray()
        assertError(build(m, rawHashes = badLine, rawSignature = signature(m, badLine)), AnurPackageError.HASH_MISMATCH, "格式错误")
        val repeated = hashes(files) + hashes(files)
        assertError(build(m, rawHashes = repeated, rawSignature = signature(m, repeated)), AnurPackageError.HASH_MISMATCH, "多次")
    }

    // ── 作者签名与信任裁决 ────────────────────────────────────────────────

    @Test
    fun `没有签名文件的包被拒，不存在免签模块`() {
        assertError(build(manifest(), skipSignature = true), AnurPackageError.BAD_SIGNATURE, "免签")
    }

    @Test
    fun `签名者不是清单里的作者被拒`() {
        assertError(build(manifest(), author = OTHER_AUTHOR), AnurPackageError.BAD_SIGNATURE)
    }

    @Test
    fun `清单被改过则签名失效`() {
        val m = manifest()
        val forged = manifest(mapOf("name" to AnurTestPackages.j("\"被冒名的模块\"")))
        // 包里的文件与哈希清单完全自洽（所以哈希这一关是过的），但清单字节换了，原作者的签名不再成立
        val h = hashes(mapOf("manifest.json" to forged, "main.js" to AnurTestPackages.MAIN_JS, "actions/quick.js" to AnurTestPackages.QUICK_JS))
        assertError(build(forged, rawHashes = h, rawSignature = signature(m, h)), AnurPackageError.BAD_SIGNATURE)
    }

    @Test
    fun `签名对不上哈希清单被拒`() {
        val m = manifest()
        val files = mapOf("manifest.json" to m, "main.js" to AnurTestPackages.MAIN_JS, "actions/quick.js" to AnurTestPackages.QUICK_JS)
        // 清单与包内文件自洽，但签名是对着另一份哈希清单做的：签名不成立，不能靠它背书
        val foreign = signature(m, hashes(mapOf("manifest.json" to m, "main.js" to "other".toByteArray(), "actions/quick.js" to AnurTestPackages.QUICK_JS)))
        assertError(build(m, rawHashes = hashes(files), rawSignature = foreign), AnurPackageError.BAD_SIGNATURE)
    }

    @Test
    fun `签名载荷是 manifest 加 0x00 加 hashes 的原始字节`() {
        val m = manifest()
        val h = hashes(mapOf("manifest.json" to m, "main.js" to AnurTestPackages.MAIN_JS))
        val payload = AnurHashes.signaturePayload(m, h)
        assertEquals(m.size + 1 + h.size, payload.size)
        assertEquals(0, payload[m.size].toInt())
        assertTrue(payload.copyOfRange(m.size + 1, payload.size).contentEquals(h))
        // 同一清单换一个字节（比如空白）签名就不再成立：规范对原始字节签名，不做 JSON 规范化
        val reformatted = (m.toString(Charsets.UTF_8) + "\n").toByteArray()
        assertFalse(
            com.abyss.tools.core.common.crypto.Ed25519Verifier.verifyBase64(
                AUTHOR.keyBase64,
                java.util.Base64.getEncoder().encodeToString(AUTHOR.sign(payload)),
                AnurHashes.signaturePayload(reformatted, h),
            ),
        )
    }

    @Test
    fun `固定表不命中时内置包也不能免签`() {
        val bytes = build(manifest(), skipSignature = true)
        assertError(bytes, AnurPackageError.BAD_SIGNATURE)
    }

    // ── AnurPaths / AnurHashes 细节 ───────────────────────────────────────

    @Test
    fun `AnurPaths 规则`() {
        assertNull(AnurPaths.check("manifest.json"))
        assertNull(AnurPaths.check("libs/a.b-c_1.js"))
        assertNotNull(AnurPaths.check(""))
        assertNotNull(AnurPaths.check("a".repeat(129)))
        assertNotNull(AnurPaths.check("x\u0000y"))
        assertNotNull(AnurPaths.check("x\uFFFDy"))
        assertEquals(".js", AnurPaths.extensionOf("a/main.JS"))
        assertEquals("", AnurPaths.extensionOf("noext"))
    }

    @Test
    fun `zip 带数据描述符的条目也能正确解出`() {
        // java.util.zip 在流式写出时会为 DEFLATED 条目写数据描述符，宿主读取器必须兼容
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.setComment(AnurSpec.ZIP_COMMENT)
            val stored = ZipEntry("manifest.json").apply {
                method = ZipEntry.STORED
                size = manifest().size.toLong()
                compressedSize = manifest().size.toLong()
                crc = CRC32().apply { update(manifest()) }.value
            }
            zos.putNextEntry(stored)
            zos.write(manifest())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("main.js"))
            zos.write(AnurTestPackages.MAIN_JS)
            zos.closeEntry()
        }
        val entries = AnurZip.readCentralDirectory(bos.toByteArray()).first
        assertEquals(1 shl 3, entries[1].flags and (1 shl 3))
        assertTrue(AnurZip.extract(bos.toByteArray(), entries[1], 1 shl 20).contentEquals(AnurTestPackages.MAIN_JS))
    }
}
