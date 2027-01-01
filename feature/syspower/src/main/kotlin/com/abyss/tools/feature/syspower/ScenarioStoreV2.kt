package com.abyss.tools.feature.syspower

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.serialization.builtins.ListSerializer

/**
 * 场景档位存储 v2（N-SCN-002 FR-019）：`filesDir/scenario-v2/profiles.json`，
 * 原子写（tmp → rename），半截 JSON 永不落盘；坏档 fail-closed 保留旧档。
 *
 * v1 迁移只执行一次：读取旧目录 `filesDir/scenario/profiles.json`（只读，永不
 * 改写），经 [ScenarioMigration] 升级后连同迁移票一并落盘；任一 v1 档位不合规
 * 即整体拒收且旧档原样保留。构造只依赖 java.io.File，TemporaryFolder 可单测。
 */
class ScenarioStoreV2(
    private val dir: File,
    /** v1 旧目录（只读迁移源）。 */
    private val legacyDir: File? = null,
) {

    private val file: File get() = File(dir, PROFILES_FILE)
    private val ticketFile: File get() = File(dir, TICKET_FILE)

    fun load(): Result<List<ScenarioProfileV2>> = runCatching {
        if (!file.exists()) return@runCatching emptyList()
        ScenarioParsersV2.parseProfileList(file.readText(Charsets.UTF_8)).getOrThrow()
    }

    fun save(profiles: List<ScenarioProfileV2>): Result<Unit> = runCatching {
        dir.mkdirs()
        writeAtomically(file, ScenarioParsersV2.encodeProfiles(profiles))
    }

    /** upsert（同 id 覆盖）+ 校验拒收非法档位。 */
    fun upsert(profile: ScenarioProfileV2): Result<List<ScenarioProfileV2>> {
        ScenarioValidationV2.validate(profile)?.let { return Result.failure(IllegalArgumentException(it)) }
        return load().mapCatching { current ->
            val next = current.filterNot { it.id == profile.id } + profile
            save(next).getOrThrow()
            next
        }
    }

    fun delete(profileId: String): Result<List<ScenarioProfileV2>> =
        load().mapCatching { current ->
            val next = current.filterNot { it.id == profileId }
            save(next).getOrThrow()
            next
        }

    fun migrationTicket(): Result<ScenarioMigrationTicket?> = runCatching {
        if (!ticketFile.exists()) return@runCatching null
        ScenarioParsersV2.json.decodeFromString(ScenarioMigrationTicket.serializer(), ticketFile.readText(Charsets.UTF_8))
    }

    /**
     * v1 → v2 一次性迁移（幂等：v2 档位文件已存在即直接返回既有迁移票）。
     * v1 源文件只读，任何失败都不触碰它。
     */
    fun migrateFromV1(
        v1File: File,
        clock: () -> Long = System::currentTimeMillis,
    ): Result<ScenarioMigrationTicket?> = runCatching {
        if (file.exists()) return@runCatching migrationTicket().getOrNull()
        val raw = if (v1File.exists()) v1File.readText(Charsets.UTF_8) else null
        val migrated = if (raw == null) {
            emptyList()
        } else {
            ScenarioMigration.fromV1List(raw).getOrThrow()
        }
        val content = ScenarioParsersV2.encodeProfiles(migrated)
        val ticket = ScenarioMigrationTicket(
            fromSha256 = ScenarioCodecV2.sha256Hex(raw ?: ""),
            toSha256 = ScenarioCodecV2.sha256Hex(content),
            migratedAtMs = clock(),
        )
        // 先落档位再落迁移票：票在而档位不在 = 静默丢档，顺序不可颠倒
        writeAtomically(file, content)
        writeAtomically(ticketFile, ScenarioParsersV2.json.encodeToString(ScenarioMigrationTicket.serializer(), ticket))
        ticket
    }

    /** 按 id 找档位：自定义档优先，其次内置档。 */
    fun find(profileId: String?, builtIns: List<ScenarioProfileV2>): ScenarioProfileV2? {
        val id = profileId ?: return builtIns.firstOrNull()
        return load().getOrDefault(emptyList()).firstOrNull { it.id == id }
            ?: builtIns.firstOrNull { it.id == id }
    }

    private fun writeAtomically(target: File, content: String) {
        val tmp = File(dir, "${target.name}.tmp")
        try {
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                throw IOException("原子改名失败：${target.name}")
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    companion object {
        const val DIRECTORY = "scenario-v2"
        const val PROFILES_FILE = "profiles.json"
        const val TICKET_FILE = "migration-ticket.json"

        fun create(context: Context): ScenarioStoreV2 = ScenarioStoreV2(
            dir = File(context.filesDir, DIRECTORY),
            legacyDir = File(context.filesDir, ScenarioStore.DIRECTORY),
        )

        fun legacyFile(context: Context): File =
            File(File(context.filesDir, ScenarioStore.DIRECTORY), "profiles.json")

        /** v1 内置三档的 v2 形态（与迁移产物逐字段一致，单测锁死）。 */
        val BUILT_INS: List<ScenarioProfileV2> get() = ScenarioTemplatesV2.BUILT_INS
    }
}

/** v2 内置档位（v1 三档的迁移形态：迁移不引入 v1 从未做过的写入）。 */
object ScenarioTemplatesV2 {

    val BUILT_INS: List<ScenarioProfileV2> = listOf(daily(), balanced(), powerSaver())

    fun daily(): ScenarioProfileV2 = ScenarioProfileV2(
        id = "daily",
        version = "2.0.0",
        title = "日常",
        display = ScenarioDisplayV2(refreshRate = ScenarioRefreshRateV2.auto()),
        memory = ScenarioMemoryV2(cacheProcesses = "default"),
    )

    fun balanced(): ScenarioProfileV2 = ScenarioProfileV2(
        id = "balanced",
        version = "2.0.0",
        title = "平衡",
        display = ScenarioDisplayV2(refreshRate = ScenarioRefreshRateV2.fixed(120)),
        memory = ScenarioMemoryV2(cacheProcesses = "default"),
    )

    fun powerSaver(): ScenarioProfileV2 = ScenarioProfileV2(
        id = "power-saver",
        version = "2.0.0",
        title = "省电",
        display = ScenarioDisplayV2(refreshRate = ScenarioRefreshRateV2.fixed(60)),
        memory = ScenarioMemoryV2(cacheProcesses = "16"),
    )
}
