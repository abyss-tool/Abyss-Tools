package com.abyss.tools.core.common.background

/**
 * N-BG-007 §5.2 / D-1 · 内容魔数决策表（纯 JVM，零 Android 依赖）。
 *
 * SAF Provider 声明的 MIME 不可信（R-01/R-02：OEM 把 GIF 报成泛型 image
 * 类型、MP4 报 `octet-stream`，旧实现按 MIME 字符串精确匹配整族误杀）；本对象
 * 以**内容魔数为唯一权威**，扩展名只做二次候选、声明 MIME 只做交叉线索：
 *
 * 仲裁顺序（D-1，fail-closed）：
 *  1. `head` 命中媒体魔数 → `MEDIA(mime, kind, ext)`；
 *  2. `head` 是 ZIP 家族 → `zipHasScene == true` → `MPKG`，否则
 *     `REJECTED("这是压缩包，不是壁纸包")`（普通 zip / APK / docx 一律
 *     不进解包链，R-03）；
 *  3. 空文件 / 魔数不命中 → `displayName` 扩展名二次候选（`extCandidate`
 *     标记，须由后续解码探测确认，确认失败按「文件类型不匹配」拒收）；
 *  4. `declaredMime` 永不单独放行（R-02：判定不得依赖 MIME 字符串）；
 *  5. 任何一步不合法 → `REJECTED` + 人话分类（不落英文码）。
 *
 * `zipHasSceneJson` 只看条目名（不解压不读内容）：包内**唯一**、路径安全
 * 的 `scene.json`（basename 精确相等，允许 `scenes/scene.json` 子目录，
 * R-04）；全量校验仍由 [MpkgContract.inspect] 承担（纵深防御）。
 */
object BackgroundFileSignature {

    /** 判定结果三类（D-2：`.mpkg` 判定 = ZIP 结构 + 唯一安全 scene.json）。 */
    enum class SourceKind { MEDIA, MPKG, REJECTED }

    /**
     * 判定结果：MEDIA 携带归一 (mime, kind, ext)；`extCandidate = true`
     * 表示结论来自扩展名二次候选（魔数未命中），消费方必须以解码探测确认。
     */
    data class SignatureResult(
        val kind: SourceKind,
        val mime: String?,
        val assetKind: String?,
        val ext: String?,
        val reason: String?,
        val extCandidate: Boolean = false,
    )

    /** 拒绝理由（人话分类，UI 直出；UI-001 ≤18 字，无英文码）。 */
    const val REASON_PLAIN_ZIP = "这是压缩包，不是壁纸包"
    const val REASON_UNKNOWN = "认不出这个文件"
    const val REASON_MISMATCH = "文件类型不匹配"

    // ── 魔数决策表（数值即规格，§5.2 表）──────────────────────────

    /** HEIF 主要 brand 白名单（ftyp 之后 4 字节）。 */
    private val HEIF_BRANDS = setOf("heic", "heix", "hevc", "mif1", "msf1")

    /** MP4 主要 brand 白名单（isom 家族；MOV `qt  ` 不在视频白名单内）。 */
    private val MP4_BRANDS = setOf(
        "isom", "iso2", "mp41", "mp42", "avc1", "avc3", "3gp4", "3gp5", "dash", "msnv",
    )

    /** displayName 扩展名 → 二次候选 (mime, kind, ext)。 */
    private val EXT_CANDIDATES = mapOf(
        "jpg" to Triple("image/jpeg", "IMAGE", "jpg"),
        "jpeg" to Triple("image/jpeg", "IMAGE", "jpg"),
        "png" to Triple("image/png", "IMAGE", "png"),
        "webp" to Triple("image/webp", "IMAGE", "webp"),
        "heif" to Triple("image/heif", "IMAGE", "heif"),
        "heic" to Triple("image/heif", "IMAGE", "heif"),
        "gif" to Triple("image/gif", "ANIMATED_IMAGE", "gif"),
        "mp4" to Triple("video/mp4", "VIDEO", "mp4"),
        "m4v" to Triple("video/mp4", "VIDEO", "mp4"),
        "webm" to Triple("video/webm", "VIDEO", "webm"),
    )

    /** 判定主入口（纯函数；`zipHasScene` 由 Android 侧只枚举条目名得出）。 */
    fun sniff(
        head: ByteArray,
        displayName: String?,
        declaredMime: String?,
        zipHasScene: Boolean,
    ): SignatureResult {
        // ① 空文件：决策表无空行，直接拒绝（不落入扩展名猜测）。
        if (head.isEmpty()) {
            return rejected(REASON_UNKNOWN)
        }
        // ② 内容魔数为唯一权威（D-1）。
        matchMedia(head)?.let { (mime, kind, ext) ->
            return SignatureResult(SourceKind.MEDIA, mime, kind, ext, reason = null)
        }
        // ③ ZIP 家族：结构 + 唯一安全 scene.json → MPKG；否则按压缩包拒（R-03）。
        if (isZipLocalHeader(head) || isZipEndMarker(head)) {
            return if (zipHasScene && isZipLocalHeader(head)) {
                SignatureResult(SourceKind.MPKG, null, null, null, reason = null)
            } else {
                rejected(REASON_PLAIN_ZIP)
            }
        }
        // ④ 魔数未命中：displayName 扩展名二次候选（须解码探测确认，FR-003）。
        extCandidateOf(displayName)?.let { (mime, kind, ext) ->
            return SignatureResult(SourceKind.MEDIA, mime, kind, ext, reason = null, extCandidate = true)
        }
        // ⑤ declaredMime 永不单独放行；未知 fail-closed（人话分类）。
        return rejected(REASON_UNKNOWN)
    }

    /**
     * D-2：zip 内是否恰有**一个**路径安全的 `scene.json`（只看条目名）。
     * 双 scene / 穿越 scene / 无 scene 一律 false（fail-closed）。
     */
    fun zipHasSceneJson(entryNames: List<String>): Boolean =
        entryNames.count { MpkgContract.isSceneEntryName(it) } == 1

    // ── 魔数匹配 ──────────────────────────────────────────────────

    /** 命中媒体魔数 → 归一 (mime, kind, ext)；未命中 → null。 */
    internal fun matchMedia(head: ByteArray): Triple<String, String, String>? {
        // JPEG：FF D8 FF
        if (head.size >= 3 && head[0] == 0xFF.toByte() &&
            head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte()
        ) {
            return Triple("image/jpeg", "IMAGE", "jpg")
        }
        // PNG：89 50 4E 47 0D 0A 1A 0A
        if (head.size >= 8 && head[0] == 0x89.toByte() && asciiEq(head, 1, "PNG") &&
            head[4] == 0x0D.toByte() && head[5] == 0x0A.toByte() &&
            head[6] == 0x1A.toByte() && head[7] == 0x0A.toByte()
        ) {
            return Triple("image/png", "IMAGE", "png")
        }
        // GIF：GIF87a / GIF89a
        if (head.size >= 6 && (asciiEq(head, 0, "GIF87a") || asciiEq(head, 0, "GIF89a"))) {
            return Triple("image/gif", "ANIMATED_IMAGE", "gif")
        }
        // WEBP：RIFF????WEBP（VP8X 的 ANIM 位区分动图，§5.2 表）
        if (head.size >= 12 && asciiEq(head, 0, "RIFF") && asciiEq(head, 8, "WEBP")) {
            val animated = head.size >= 21 && asciiEq(head, 12, "VP8X") &&
                (head[20].toInt() and 0x02) != 0
            return if (animated) {
                Triple("image/webp", "ANIMATED_IMAGE", "webp")
            } else {
                Triple("image/webp", "IMAGE", "webp")
            }
        }
        // ISO-BMFF：????ftyp + brand（HEIF 族 / MP4 族）
        if (head.size >= 12 && asciiEq(head, 4, "ftyp")) {
            val brand = String(head, 8, 4, Charsets.US_ASCII).lowercase()
            return when (brand) {
                in HEIF_BRANDS -> Triple("image/heif", "IMAGE", "heif")
                in MP4_BRANDS -> Triple("video/mp4", "VIDEO", "mp4")
                else -> null
            }
        }
        // WEBM / Matroska：EBML 魔数 1A 45 DF A3
        if (head.size >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() &&
            head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()
        ) {
            return Triple("video/webm", "VIDEO", "webm")
        }
        return null
    }

    /** ZIP 本地文件头（PK\x03\x04）。 */
    internal fun isZipLocalHeader(head: ByteArray): Boolean =
        head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            head[2] == 0x03.toByte() && head[3] == 0x04.toByte()

    /** ZIP 结尾 / 分卷标记（PK\x05\x06 / PK\x07\x08）：空包 / 分卷一律拒。 */
    internal fun isZipEndMarker(head: ByteArray): Boolean =
        head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            ((head[2] == 0x05.toByte() && head[3] == 0x06.toByte()) ||
                (head[2] == 0x07.toByte() && head[3] == 0x08.toByte()))

    /** displayName 扩展名二次候选（小写；非媒体扩展名 → null）。 */
    internal fun extCandidateOf(displayName: String?): Triple<String, String, String>? {
        val name = displayName ?: return null
        val ext = name.substringAfterLast('.', "").lowercase()
        return EXT_CANDIDATES[ext]
    }

    private fun rejected(reason: String) =
        SignatureResult(SourceKind.REJECTED, null, null, null, reason)

    /** ASCII 前缀比较（expect 起始、长度即 expect）。 */
    private fun asciiEq(head: ByteArray, from: Int, expect: String): Boolean {
        if (from + expect.length > head.size) return false
        for (i in expect.indices) {
            if (head[from + i] != expect[i].code.toByte()) return false
        }
        return true
    }
}
