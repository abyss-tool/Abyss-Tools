package com.abyss.tools.feature.polyglot

/**
 * FEAT-047 · Polyglot 生成器 —— 分级白名单与格式元数据。
 *
 * 核心承诺（Spec v1.2）：不是「任意格式任意组合」，而是「有严格格式兼容边界的
 * 分层工具」。等级只表达「在本机验证环境下的可打开性」，不是全平台承诺。
 */
enum class PolyglotLevel(val label: String) {
    RELIABLE("可靠"),
    CONDITIONAL("有条件"),
    BLOCKED("不推荐"),
}

/**
 * 宿主格式（产物偏移 0 的格式，决定默认打开方式）。
 *
 * P0 范围：PNG / JPEG / GIF / PDF 为可靠；BMP / WebP / WAV 为有条件。
 * EXE 系仅用于界面拦截演示，不提供生成入口。
 */
enum class HostFormat(
    val id: String,
    val label: String,
    val level: PolyglotLevel,
    val mime: String,
    val extension: String,
    val env: String,
    val reason: String,
) {
    PNG("png", "PNG", PolyglotLevel.RELIABLE, "image/png", ".png",
        "Android 14 图库 · BitmapFactory", "宿主区段 IEND 完整即可稳定打开"),
    JPEG("jpeg", "JPEG", PolyglotLevel.RELIABLE, "image/jpeg", ".jpg",
        "Android 14 图库 · BitmapFactory", "宿主区段 EOI 完整即可稳定打开"),
    GIF("gif", "GIF", PolyglotLevel.RELIABLE, "image/gif", ".gif",
        "Android 14 图库 · ImageDecoder", "宿主区段 trailer 完整即可稳定打开"),
    PDF("pdf", "PDF", PolyglotLevel.RELIABLE, "application/pdf", ".pdf",
        "Android 14 PdfRenderer", "宿主区段 %%EOF 完整即可稳定打开"),
    BMP("bmp", "BMP", PolyglotLevel.CONDITIONAL, "image/bmp", ".bmp",
        "Android 14 图库 · BitmapFactory", "size 字段自洽的 BMP 可打开"),
    WEBP("webp", "WebP", PolyglotLevel.CONDITIONAL, "image/webp", ".webp",
        "Android 14 图库 · BitmapFactory", "RIFF 声明范围外追加，ckSize 不变"),
    WAV("wav", "WAV", PolyglotLevel.CONDITIONAL, "audio/wav", ".wav",
        "Android 14 MediaPlayer", "RIFF 声明范围外追加，ckSize 不变"),
    EXE("exe", "EXE / ELF", PolyglotLevel.BLOCKED, "application/octet-stream", ".exe",
        "不适用", "Android 不可预览不可执行，且易被安全软件标记"),
}

/**
 * 附加格式（ZIP 类载体）。JAR / APK 本质是带特定目录条目的 ZIP 容器，
 * 与 ZIP 走同一条「流式追加 + 偏移修正」管线。
 */
enum class AttachmentFormat(
    val id: String,
    val label: String,
    val mime: String,
    val extension: String,
    val env: String,
) {
    ZIP("zip", "ZIP", "application/zip", ".zip", "java.util.zip.ZipFile · unzip 6.00"),
    JAR("jar", "JAR", "application/java-archive", ".jar", "java.util.zip.ZipFile · unzip 6.00"),
    APK("apk", "APK", "application/vnd.android.package-archive", ".apk", "PackageManager · ZipFile");

    /** 返回 null 表示条目满足该容器类型的最小结构要求。 */
    fun problem(entryNames: Set<String>): String? = when (this) {
        ZIP -> null
        JAR -> if ("META-INF/MANIFEST.MF" in entryNames) null else "JAR 缺少 META-INF/MANIFEST.MF"
        APK -> when {
            "AndroidManifest.xml" !in entryNames -> "APK 缺少 AndroidManifest.xml"
            entryNames.none { it.startsWith("classes") && it.endsWith(".dex") } -> "APK 缺少 classes.dex"
            else -> null
        }
    }
}

/** 宿主 + 附加格式的组合计划（等级 / 原因 / 验证环境单一来源）。 */
data class PolyglotPlan(val host: HostFormat, val attachment: AttachmentFormat) {
    val level: PolyglotLevel
        get() = when (host.level) {
            PolyglotLevel.BLOCKED -> PolyglotLevel.BLOCKED
            PolyglotLevel.CONDITIONAL -> PolyglotLevel.CONDITIONAL
            PolyglotLevel.RELIABLE -> PolyglotLevel.RELIABLE
        }

    val reason: String
        get() = "${host.label} + ${attachment.label}：${host.reason}"

    val env: String
        get() = "${host.env} · ${attachment.env}"
}

/** 带人话原因的生成失败（UI 直接展示 message）。 */
class PolyglotException(message: String, cause: Throwable? = null) : java.io.IOException(message, cause)
