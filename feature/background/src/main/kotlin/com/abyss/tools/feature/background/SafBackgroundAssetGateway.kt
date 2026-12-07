package com.abyss.tools.feature.background

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.abyss.tools.core.common.background.BackgroundAsset
import com.abyss.tools.core.common.background.BackgroundContract
import com.abyss.tools.core.common.background.BackgroundErrorCode
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * N-BG-001 FR-001/FR-002 · SAF 导入网关（Android 侧唯一搬运工）。
 *
 * - `ACTION_OPEN_DOCUMENT` 的 URI → 字节复制到 `filesDir/backgrounds/`
 *   `<sha256>.<ext>`（渲染不依赖 URI 授权存活）；
 * - mime / 尺寸 / 时长以**解码探测**为准，不按扩展名猜测（FR-002 白名单：
 *   JPEG / PNG / WEBP / HEIF / GIF / MP4 / WEBM）；
 * - 单文件 ≤20 MiB、视频 ≤1080×2400 / ≤30fps（N-BG-003 FR-004）；
 * - SHA-256 与契约互校（DC-014 FR-003）；
 * - `.mpkg` 不在本网关受理（走 N-BG-005 的 MpkgExtractor 解包链路）。
 */
object SafBackgroundAssetGateway {

    /** 视频分辨率 / 帧率上限（OEM 合成安全线，N-BG-003 FR-004）。 */
    const val MAX_VIDEO_WIDTH = 1080
    const val MAX_VIDEO_HEIGHT = 2400
    const val MAX_VIDEO_FPS = 30

    private val EXT_BY_MIME = mapOf(
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp",
        "image/heif" to "heif",
        "image/gif" to "gif",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
    )

    /** 探测结果（解码探测，无任何 I/O 副作用）。 */
    data class Probe(
        val mime: String,
        val kind: String,
        val width: Int,
        val height: Int,
        val durationMs: Long?,
        val fps: Int?,
    )

    /**
     * SAF URI → 私有目录资产。任何一步失败 fail-closed（人话错误码），
     * 不产生半份文件（临时文件失败即删）。
     */
    fun import(context: Context, uri: Uri, repo: BackgroundRepository): Result<BackgroundAsset> {
        val resolved = resolve(context, uri)
            ?: return Result.failure(IllegalStateException(errorText(BackgroundErrorCode.E_BG_UNSUPPORTED_MIME)))
        val (bytes, sha256) = readAndDigest(context, uri)
            ?: return Result.failure(IllegalStateException(errorText(BackgroundErrorCode.E_BG_URI_REVOKED)))
        if (bytes.size.toLong() > BackgroundContract.MAX_SIZE_BYTES) {
            return Result.failure(IllegalStateException(errorText(BackgroundErrorCode.E_BG_RANGE)))
        }
        // 解码探测（尺寸 / 时长 / 帧率；kind 由 mime + 探测综合判定）。
        val probe = probe(context, uri, resolved)
            ?: return Result.failure(IllegalStateException(errorText(BackgroundErrorCode.E_BG_DECODE_FAILED)))
        if (probe.kind == "VIDEO") {
            if (probe.width > MAX_VIDEO_WIDTH || probe.height > MAX_VIDEO_HEIGHT || (probe.fps ?: 0) > MAX_VIDEO_FPS) {
                return Result.failure(IllegalStateException(errorText(BackgroundErrorCode.E_BG_RANGE)))
            }
        }
        val ext = EXT_BY_MIME[probe.mime]
            ?: return Result.failure(IllegalStateException(errorText(BackgroundErrorCode.E_BG_UNSUPPORTED_MIME)))

        // 复制到私有目录：`backgrounds/<sha256>.<ext>`（id = sha256 单一事实源）。
        val target = File(repo.dirForAssets(), "$sha256.$ext")
        return runCatching {
            if (!target.exists()) {
                val tmp = File(target.parentFile, "${sha256}.incoming")
                try {
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(target)) {
                        tmp.delete()
                        throw IOException(errorText(BackgroundErrorCode.E_BG_DECODE_FAILED))
                    }
                } catch (t: Throwable) {
                    tmp.delete()
                    throw t
                }
            }
            BackgroundAsset(
                id = sha256,
                kind = probe.kind,
                source = "LOCAL_SAF",
                file = "backgrounds/$sha256.$ext",
                posterFile = null,
                mime = probe.mime,
                sha256 = sha256,
                width = probe.width,
                height = probe.height,
                sizeBytes = bytes.size.toLong(),
                durationMs = probe.durationMs,
                importedAt = nowIso8601(),
                uriRef = "saf:${uri.lastPathSegment?.take(24) ?: "doc"}",
            )
        }
    }

    /** 登记进清单（导入 + 去重 + 激活，一次原子写）。 */
    fun register(repo: BackgroundRepository, asset: BackgroundAsset, gate: Boolean): Result<BackgroundAsset> {
        val result = repo.update { current ->
            // 同 sha256 幂等（重复导入不占新位）。
            val assets = if (current.assets.any { it.id == asset.id }) {
                current.assets.map { if (it.id == asset.id) asset else it }
            } else {
                current.assets + asset
            }
            val next = current.copy(assets = assets)
            if (assets.size > BackgroundContract.MAX_ASSETS) {
                throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_RANGE))
            }
            val gateDto = if (gate) {
                next.playbackGate
            } else {
                next.playbackGate.copy(powerOk = false)
            }
            next.copy(
                enabled = true,
                activeId = asset.id,
                playback = next.playback.copy(mode = if (gate) "LIVE" else "POSTER"),
                playbackGate = gateDto,
            )
        }
        return result.map { asset }
    }

    // ── 探测与读取 ──────────────────────────────────────────────────

    private fun resolve(context: Context, uri: Uri): String? {
        val mime = context.contentResolver.getType(uri) ?: return null
        // 视频白名单收紧到 mp4 / webm（OEM 解码面可控）。
        return if (mime in EXT_BY_MIME.keys) mime else null
    }

    private fun readAndDigest(context: Context, uri: Uri): Pair<ByteArray, String>? {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return null
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            bytes to digest.joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun probe(context: Context, uri: Uri, mime: String): Probe? {
        return runCatching {
            when {
                mime.startsWith("video/") -> probeVideo(context, uri, mime)
                mime == "image/gif" -> probeGif(context, uri, mime)
                else -> probeStill(context, uri, mime)
            }
        }.getOrNull()
    }

    private fun probeStill(context: Context, uri: Uri, mime: String): Probe? {
        // 只探边界（inJustDecodeBounds：零像素分配，HEIF 平台解码器同样支持）。
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        return Probe(mime = mime, kind = "IMAGE", width = w, height = h, durationMs = null, fps = null)
    }

    private fun probeGif(context: Context, uri: Uri, mime: String): Probe? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        return Probe(mime = mime, kind = "ANIMATED_IMAGE", width = w, height = h, durationMs = null, fps = null)
    }

    private fun probeVideo(context: Context, uri: Uri, mime: String): Probe? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                ?: return null
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                ?: return null
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toDoubleOrNull()?.toInt()
            return Probe(
                mime = mime,
                kind = "VIDEO",
                width = w,
                height = h,
                durationMs = durationMs,
                fps = fps,
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun nowIso8601(): String =
        java.time.OffsetDateTime.now().toString()

    /** 错误码 → 人话（UI 层直接展示；与 DC-014 §5 表一致）。 */
    fun errorText(code: BackgroundErrorCode): String = code.userMessage
}
