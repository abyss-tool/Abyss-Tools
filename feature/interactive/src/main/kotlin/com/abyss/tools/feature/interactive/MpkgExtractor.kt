package com.abyss.tools.feature.interactive

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.abyss.tools.core.common.background.BackgroundAsset
import com.abyss.tools.core.common.background.BackgroundErrorCode
import com.abyss.tools.core.common.background.InteractionConfig
import com.abyss.tools.core.common.background.MpkgContract
import com.abyss.tools.core.common.background.SceneDescriptor
import com.abyss.tools.core.common.background.PackageConfig
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.feature.background.SafBackgroundAssetGateway
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile

/**
 * N-BG-005 §4 · `.mpkg` 本地解包器（平台 `ZipFile`，零第三方解包库）。
 *
 * 解包顺序即规格（fail-closed，任何一步失败不产生半份资产）：
 *  SAF URI → 复制到 `.incoming/<uuid>.tmp`（不直接解到目标目录）
 *  → [MpkgContract.inspect] 全量校验（条目数 ≤64 / 总字节 ≤64MiB /
 *    单条压缩比 ≤64:1 / 路径穿越 / 扩展名白名单 —— 脚本条目直接拒收）
 *  → 逐条解压到 `backgrounds/packages/<sha>/`
 *  → 只保留白名单媒体 + `scene.json`；`scene.json` 经 [MpkgContract.parseScene]
 *  → 媒体尺寸探测（BitmapFactory bounds / MediaMetadataRetriever）
 *  → 媒体 + package 元数据 + 互动配置**一次原子写**回填 DC-014 清单。
 *
 * 能力边界（UI 须声明）：不执行 `.mpkg` 内脚本 / so / dex / html 条目，
 * 手机端不运行桌面互动脚本 —— 四类轻量互动见 [InteractionSource]。
 */
class MpkgExtractor(private val repo: BackgroundRepository) {

    /** 解包产物（媒体按 scene 描述登记；清单原子写由 [register] 承担）。 */
    data class MpkgAsset(
        val sourceSha256: String,
        val packageDir: File,
        val scene: SceneDescriptor,
        val media: BackgroundAsset,
        val entryCount: Int,
        val unpackedBytes: Long,
        val maxRatio: Int,
    )

    /**
     * 解包主入口（IO 阻塞 —— 调用方走 Dispatchers.IO）。
     * 返回的 [MpkgAsset.media] 已是 DC-014 资产形态（未写清单）。
     */
    fun extract(context: Context, uri: Uri): Result<MpkgAsset> {
        val incoming = File(repo.dirForAssets(), ".incoming")
        return runCatching {
            if (!incoming.exists()) incoming.mkdirs()
            val tmp = File(incoming, "${UUID.randomUUID()}.tmp")
            try {
                // ① 复制到私有临时区（源 URI 授权过期不影响后续步骤）。
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IOException(
                    SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_URI_REVOKED),
                )
                if (tmp.length() > MAX_PACKAGE_BYTES) {
                    throw IllegalStateException(
                        SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_MPKG_BOMB),
                    )
                }
                val sourceSha = sha256(tmp.readBytes())

                // ② 解压前全量校验（ZipFile 只读元数据，不落盘）。
                ZipFile(tmp).use { zip ->
                    val entries = zip.entries().asSequence().toList()
                        .map { e ->
                            MpkgContract.ZipEntryInfo(
                                name = e.name,
                                size = e.size,
                                compressedSize = e.compressedSize,
                                isDirectory = e.isDirectory,
                            )
                        }
                    val manifest = MpkgContract.inspect(entries).getOrElse { throw it }

                    // ③ 逐条解压到 packages/<sha>/（白名单媒体 + scene.json）。
                    val pkgDir = File(File(repo.dirForAssets(), "packages"), sourceSha)
                    if (pkgDir.exists()) pkgDir.deleteRecursively()
                    if (!pkgDir.mkdirs()) {
                        throw IOException(
                            SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_MPKG_INVALID),
                        )
                    }
                    try {
                        manifest.sceneEntry?.name?.let { name ->
                            val sceneEntry = zip.getEntry(name)
                            if (sceneEntry != null) {
                                File(pkgDir, name).parentFile?.mkdirs()
                                zip.getInputStream(sceneEntry).use { input ->
                                    File(pkgDir, name).outputStream().use { output ->
                                        input.copyTo(output)
                                    }
                                }
                            }
                        }
                        manifest.mediaEntries.forEach { entry ->
                            val target = File(pkgDir, entry.name)
                            target.parentFile?.mkdirs()
                            zip.getInputStream(zip.getEntry(entry.name) ?: return@forEach).use { input ->
                                target.outputStream().use { output -> input.copyTo(output) }
                            }
                        }
                        // ④ scene.json fail-closed 解析。
                        val sceneRaw = File(pkgDir, MpkgContract.SCENE_FILE).readText()
                        val scene = MpkgContract.parseScene(sceneRaw).getOrElse { throw it }
                        // ⑤ 主媒体尺寸探测（DC-014 要求正数尺寸，探测不出即拒）。
                        val mediaFile = File(pkgDir, scene.mediaFile)
                        if (!mediaFile.isFile) {
                            throw IllegalStateException(
                                SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_MPKG_INVALID),
                            )
                        }
                        val dims = probeDimensions(mediaFile, mimeOf(scene.mediaFile))
                            ?: throw IllegalStateException(
                                SafBackgroundAssetGateway.errorText(BackgroundErrorCode.E_BG_DECODE_FAILED),
                            )
                        val mediaBytes = mediaFile.length()
                        val mediaSha = sha256(mediaFile.readBytes())
                        val media = BackgroundAsset(
                            id = mediaSha,
                            kind = "MPKG_MEDIA",
                            source = "LOCAL_MPKG",
                            file = "backgrounds/packages/$sourceSha/${scene.mediaFile}",
                            posterFile = null,
                            mime = mimeOf(scene.mediaFile),
                            sha256 = mediaSha,
                            width = dims.first,
                            height = dims.second,
                            sizeBytes = mediaBytes,
                            durationMs = null,
                            importedAt = java.time.OffsetDateTime.now().toString(),
                            uriRef = null,
                        )
                        MpkgAsset(
                            sourceSha256 = sourceSha,
                            packageDir = pkgDir,
                            scene = scene,
                            media = media,
                            entryCount = entries.count { !it.isDirectory },
                            unpackedBytes = manifest.totalUnpackedBytes,
                            maxRatio = manifest.maxRatio,
                        )
                    } catch (t: Throwable) {
                        // fail-closed：半份产物一律清理，不静默留目录。
                        pkgDir.deleteRecursively()
                        throw t
                    }
                }
            } finally {
                runCatching { tmp.delete() }
            }
        }
    }

    /**
     * 解包产物落清单：媒体资产 + package 元数据 + 互动配置 **一次原子写**
     * （DC-014 FR-013：解包媒体进同一份清单，不另立第二份）。
     */
    fun register(asset: MpkgAsset, gate: Boolean): Result<BackgroundAsset> {
        val gateOk = gate
        return repo.update { current ->
            val assets = if (current.assets.any { it.id == asset.media.id }) {
                current.assets.map { if (it.id == asset.media.id) asset.media else it }
            } else {
                current.assets + asset.media
            }
            current.copy(
                assets = assets,
                enabled = true,
                activeId = asset.media.id,
                playback = current.playback.copy(mode = if (gateOk) "LIVE" else "POSTER"),
                playbackGate = if (gateOk) {
                    current.playbackGate
                } else {
                    current.playbackGate.copy(powerOk = false)
                },
                pkg = PackageConfig(
                    format = "MPKG",
                    sourceSha256 = asset.sourceSha256,
                    dir = "backgrounds/packages/${asset.sourceSha256}",
                    entryCount = asset.entryCount,
                    unpackedBytes = asset.unpackedBytes,
                    maxRatio = asset.maxRatio,
                    sceneFile = "backgrounds/packages/${asset.sourceSha256}/${MpkgContract.SCENE_FILE}",
                ),
                interaction = InteractionConfig(
                    enabled = asset.scene.interaction.enabled,
                    kinds = asset.scene.interaction.kinds,
                    gyroUserOptIn = asset.scene.interaction.gyroUserOptIn,
                ),
            )
        }.map { asset.media }
    }

    // ── 内部工具 ────────────────────────────────────────────────────

    /** 尺寸探测（图片走 bounds 零解码；视频走 MediaMetadataRetriever）。 */
    private fun probeDimensions(file: File, mime: String): Pair<Int, Int>? {
        return runCatching {
            if (mime.startsWith("video/")) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    val w = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                    val h = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                    if (w != null && h != null && w > 0 && h > 0) w to h else null
                } finally {
                    runCatching { retriever.release() }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    bounds.outWidth to bounds.outHeight
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun mimeOf(fileName: String): String =
        when (fileName.substringAfterLast('.').lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heif" -> "image/heif"
            "gif" -> "image/gif"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    companion object {
        /** 压缩包本体上限（解压后总字节另有 ≤64MiB 校验）。 */
        const val MAX_PACKAGE_BYTES = 32L * 1024 * 1024
    }
}
