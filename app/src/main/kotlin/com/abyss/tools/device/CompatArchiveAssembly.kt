package com.abyss.tools.device

import android.content.Context
import com.abyss.tools.core.device.archive.CompatArchiveChain
import com.abyss.tools.core.device.archive.CompatArchiveStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * U11 · P5 档案链 Android 装配（DC-027 §5/§6，N-DCP-001 FR-006/007）。
 *
 * 一处完成：磁盘缓存 + 高水位持久化（`filesDir/compat/`，单域 v1 键）→
 * OkHttp 直连字节对拉取器（档案 + 同名 `.minisig`——同源成对，无镜像
 * 换源故无 CDN 错配面）→ 内置兜底读取（`assets/compat/builtin.json`，
 * 空档案集合法 = 无已知档案全 UNKNOWN，不虚构设备兼容事实）。
 */
object CompatArchiveAssembly {

    /** 磁盘缓存 + 高水位（filesDir/compat/——高水位只增不减，单域 v1）。 */
    fun fileStore(context: Context): CompatArchiveStore =
        FileCompatArchiveStore(File(context.filesDir, "compat"))

    /** OkHttp 直连传输（进程级单例——档案拉取低频，复用连接池）。 */
    private val transport by lazy { com.abyss.tools.core.update.OkHttpTransport() }

    /** OkHttp 直连字节对拉取（IO 线程；网络异常收敛 Result.failure）。 */
    fun httpFetch(url: String): suspend () -> Result<CompatArchiveChain.ArchiveBytes> = {
        withContext(Dispatchers.IO) {
            runCatching { // 理由：网络异常收敛 Result.failure（链层按层级降级——拒收不崩溃）
                val content = transport.getBytes(url)
                val minisig = transport.getBytes("$url.minisig").toString(Charsets.UTF_8)
                CompatArchiveChain.ArchiveBytes(content, minisig)
            }
        }
    }

    /** 内置兜底档案读取（随 APK 分发；读取失败返回 null——拒档案不拒 App，G-4）。 */
    fun builtin(context: Context): CompatArchiveChain.BuiltinArchive? = runCatching {
        // 理由：内置档案读取失败按无内置处理（G-4 拒档案不拒 App），装配层不崩溃
        val text = context.assets.open("compat/builtin.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val revision = parseBuiltinRevision(text) ?: return null
        CompatArchiveChain.BuiltinArchive(json = text, revision = revision)
    }.getOrNull() // 理由：内置兜底读取失败按无内置（G-4 拒档案不拒 App——链层还有缓存层）

    /** 内置 revision 读取（只取字段不跑全量校验——校验在链层每层过）。 */
    private fun parseBuiltinRevision(text: String): Int? = runCatching {
        // 理由：内置 revision 读取失败按无内置兜底（链层还有缓存层在前）
        val m = Regex("\"revision\"\\s*:\\s*(\\d+)").find(text) ?: return null
        m.groupValues[1].toInt()
    }.getOrNull() // 理由：内置 revision 读取失败按无内置（同上 G-4——校验仍在链层每层过）
}

/**
 * 磁盘缓存 + 高水位存储（单文件缓存 + 独立高水位小状态文件；写失败不
 * 抛出——缓存写失败只意味着下次启动回到内置层，不构成 App 事故）。
 */
internal class FileCompatArchiveStore(private val dir: File) : CompatArchiveStore {

    private val lock = Any()

    /** v1 沿用既有文件名（兼容已安装版本）；其他 schema 域按 `compat-<schema>.*` 隔离（DC-027 §5 C7）。 */
    internal fun cacheFileOf(schema: String): File =
        File(dir, if (schema == com.abyss.tools.core.device.parse.CompatManifestParser.SCHEMA) "compat-v1.json" else "compat-$schema.json")

    internal fun highWaterFileOf(schema: String): File =
        File(dir, if (schema == com.abyss.tools.core.device.parse.CompatManifestParser.SCHEMA) "compat-v1.highwater" else "compat-$schema.highwater")

    override fun readCached(): CompatArchiveStore.CachedArchive? = readCached(com.abyss.tools.core.device.parse.CompatManifestParser.SCHEMA)

    override fun readCached(schema: String): CompatArchiveStore.CachedArchive? = synchronized(lock) {
        val cacheFile = cacheFileOf(schema)
        // 理由：缓存读档失败按无缓存（降级内置层——每层独立 fail-closed）
        if (!cacheFile.isFile) return null
        runCatching {
            val json = cacheFile.readText()
            val revision = Regex("\"revision\"\\s*:\\s*(\\d+)")
                .find(json)?.groupValues?.get(1)?.toInt() ?: return null
            CompatArchiveStore.CachedArchive(json, revision)
        }.getOrNull() // 理由：缓存读档失败按无缓存（降级内置层——各层独立 fail-closed）
    }

    override fun writeCached(json: String, revision: Int) = writeCached(json, revision, com.abyss.tools.core.device.parse.CompatManifestParser.SCHEMA)

    override fun writeCached(json: String, revision: Int, schema: String) {
        synchronized(lock) {
            // 理由：缓存落盘失败不反噬接收结论（内存态已 CURRENT；下次启动降级内置层）
            runCatching {
                dir.mkdirs()
                cacheFileOf(schema).writeText(json)
            }
        }
    }

    override fun readHighWater(): Int? = readHighWater(com.abyss.tools.core.device.parse.CompatManifestParser.SCHEMA)

    override fun readHighWater(schema: String): Int? = synchronized(lock) {
        val highWaterFile = highWaterFileOf(schema)
        // 理由：高水位读失败按从未接收（fail-closed——不会放宽防回滚）
        if (!highWaterFile.isFile) return null
        // 理由：高水位读失败按从未接收（fail-closed——不会放宽防回滚基线）
        runCatching { highWaterFile.readText().trim().toInt() }.getOrNull() // 理由：同左（行尾钉死）
    }

    override fun raiseHighWater(revision: Int) = raiseHighWater(com.abyss.tools.core.device.parse.CompatManifestParser.SCHEMA, revision)

    override fun raiseHighWater(schema: String, revision: Int) {
        synchronized(lock) {
            val highWaterFile = highWaterFileOf(schema)
            // 理由：高水位写失败仅意味着下次启动防回滚基线回退到缓存 revision
            //（缓存本身仍是已验签接收内容——不构成信任放宽）
            runCatching {
                val current = highWaterFile.takeIf { it.isFile }
                    // 理由：读档失败按 0 高水位（缓存本身仍是已验签内容——不构成信任放宽）
                    ?.let { runCatching { it.readText().trim().toInt() }.getOrNull() } ?: 0 // 理由：同左
                if (revision > current) {
                    dir.mkdirs()
                    highWaterFile.writeText(revision.toString())
                }
            }
        }
    }
}
