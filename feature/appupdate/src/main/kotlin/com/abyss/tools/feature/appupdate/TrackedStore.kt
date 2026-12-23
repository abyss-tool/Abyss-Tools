package com.abyss.tools.feature.appupdate

import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 一条跟踪项：GitHub 仓库 + 可选关联的已装应用包名。
 *
 * [packageName] 是签名比对的基线（「待装 APK 的签名证书必须与已装应用一致」里的
 * 「已装应用」）。为 null 表示只跟踪 Release 信息、不提供一键安装 —— 没有基线就
 * 无从比对，fail-closed 的做法是不装而不是跳过校验。
 */
data class TrackedSource(
    val source: SourceRef,
    val packageName: String?,
) {
    val key: String get() = source.key
}

@Serializable
internal data class TrackedEntryDto(
    val owner: String,
    val repo: String,
    val packageName: String? = null,
)

@Serializable
internal data class TrackedStoreDto(
    val schema: String,
    // 无默认值：sources 是契约必需字段，缺失即拒绝（空数组才是「尚未添加」）。
    val sources: List<TrackedEntryDto>,
)

/**
 * 跟踪清单（`filesDir/appupdate/sources.json`）编解码内核（纯 JVM）。
 *
 * fail-closed 契约：坏 JSON / 缺字段 / schema 不符 / 仓库地址或包名不合白名单 /
 * 重复条目，一律**整份拒绝**并给人话原因 —— 不跳过坏条目、不返回「部分成功」的
 * 清单。原因：把坏清单当成空清单展示，下一次添加就会用空清单覆盖掉用户原有的
 * 数据；损坏必须让用户看见，并由用户显式决定是否重置。
 */
@OptIn(ExperimentalSerializationApi::class)
object TrackedStore {

    const val SCHEMA = "abyss-appupdate-sources-v1"

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(sources: List<TrackedSource>): String =
        json.encodeToString(
            TrackedStoreDto(
                schema = SCHEMA,
                sources = sources.map {
                    TrackedEntryDto(owner = it.source.owner, repo = it.source.repo, packageName = it.packageName)
                },
            ),
        )

    fun decode(raw: String): Result<List<TrackedSource>> = runCatching {
        val text = raw.trim().removePrefix("\uFEFF")
        require(text.isNotEmpty()) { "跟踪清单文件为空" }
        val dto = try {
            json.decodeFromString<TrackedStoreDto>(text)
        } catch (e: MissingFieldException) {
            throw IllegalArgumentException(
                if ("schema" in e.missingFields) "跟踪清单缺少版本标记（schema）" else "跟踪清单缺少 sources 字段",
                e,
            )
        } catch (e: SerializationException) {
            throw IllegalArgumentException("跟踪清单不是合法的 JSON，文件可能已损坏", e)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("跟踪清单不是合法的 JSON，文件可能已损坏", e)
        }
        require(dto.schema == SCHEMA) {
            "跟踪清单版本不受支持：${dto.schema.take(40)}（本版本只认 $SCHEMA）"
        }
        val seen = HashSet<String>()
        dto.sources.mapIndexed { index, entry ->
            val source = SourceRef.parse("${entry.owner}/${entry.repo}").getOrElse {
                throw IllegalArgumentException("第 ${index + 1} 条跟踪源的仓库地址非法：${it.message}", it)
            }
            require(entry.packageName == null || SourceRef.isValidPackageName(entry.packageName)) {
                "第 ${index + 1} 条跟踪源关联的包名非法：${entry.packageName}"
            }
            require(seen.add(source.key)) {
                "跟踪清单存在重复的仓库：${source.slug}"
            }
            TrackedSource(source = source, packageName = entry.packageName)
        }
    }

    /** 读取清单文件；文件不存在视为「尚未添加」（首次使用的合法状态）。 */
    fun load(file: File): Result<List<TrackedSource>> = runCatching {
        if (!file.exists()) {
            emptyList()
        } else {
            decode(file.readText(Charsets.UTF_8)).getOrThrow()
        }
    }

    /** 原子落盘：先写同目录临时文件再改名，中断不会留下半份清单冒充完整文件。 */
    fun save(file: File, sources: List<TrackedSource>): Result<Unit> = runCatching {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(encode(sources), Charsets.UTF_8)
        moveIntoPlace(temp, file)
    }

    private fun moveIntoPlace(temp: File, dest: File) {
        if (!temp.renameTo(dest)) {
            temp.copyTo(dest, overwrite = true)
            temp.delete()
        }
    }

    /** 追加一条跟踪源（同仓不同大小写视为重复，拒绝）。 */
    fun add(sources: List<TrackedSource>, source: TrackedSource): Result<List<TrackedSource>> = runCatching {
        require(sources.none { it.key == source.key }) {
            "已经在跟踪 ${source.source.slug}"
        }
        sources + source
    }

    /** 设置或解除与已装应用的关联（[key] 大小写无关）。 */
    fun link(sources: List<TrackedSource>, key: String, packageName: String?): List<TrackedSource> {
        val target = normalizeKey(key)
        return sources.map { if (it.key == target) it.copy(packageName = packageName) else it }
    }

    /** 按键移除条目（[key] 大小写无关）。 */
    fun remove(sources: List<TrackedSource>, key: String): List<TrackedSource> {
        val target = normalizeKey(key)
        return sources.filterNot { it.key == target }
    }

    private fun normalizeKey(key: String): String = key.trim().lowercase(java.util.Locale.ROOT)
}
