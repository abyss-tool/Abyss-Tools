package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurInstallResult
import com.abyss.tools.core.anur.AnurModuleStore
import com.abyss.tools.core.anur.AnurPackageReader
import com.abyss.tools.core.anur.AnurPinTable
import com.abyss.tools.core.anur.AnurReadResult
import com.abyss.tools.core.common.SemVer

/**
 * 内置示例模块的固定哈希表（FEAT-048）：随 APK 分发的 `.anur` 走「内置信任」
 * —— 整包 SHA-256 命中即信任，不需要作者签名。哈希与 `samples/anur/` 里的
 * 官方示例一一对应，`tools/validate_anur.py` 门禁保证两者不漂移。
 *
 * 侧载同名包（哈希命中）同样按内置信任处理 —— 固定表认的是字节，不是来源。
 */
object AnurBuiltinPins : AnurPinTable {

    /** 资产目录（app assets）里的示例文件名 → 整包 SHA-256。 */
    val PINS: Map<String, String> = mapOf(
        "perf-mode.anur" to "9d77f90fa15576be5e56a1fc72de0ddeed35b6685d6d78f21b0d048d294933b4",
        "battery-report.anur" to "0cb23aa13fa3297f0b3fbd674472f1424c860395bda69bbf8daa43cf4b8f5c08",
    )

    /** 资产文件名 → 模块 id（首启安装时按 id 判重）。 */
    val IDS: Map<String, String> = mapOf(
        "perf-mode.anur" to "abyss.sample.perfmode",
        "battery-report.anur" to "abyss.sample.battery",
    )

    /** 资产目录名（app/src/main/assets/anur）。 */
    const val ASSET_DIR = "anur"

    override fun isPinned(sha256Hex: String): Boolean = sha256Hex in PINS.values

    /**
     * 仓库条目声明的整包哈希若命中随包资产，返回该资产文件名 —— 内置模块的字节本来就在 APK 里，
     * 从「模块仓库」重装时不必再经网络（github.com 在部分地区不可达）。null = 没有随包副本，走下载。
     */
    fun assetNameFor(sha256Hex: String): String? = PINS.entries.firstOrNull { it.value == sha256Hex }?.key

    /**
     * 随包示例要不要装到这台设备上：没装 → 装；装的是旧版本 → 升级（同意过的 L1 能力与
     * 停用状态由安装流程保留）；已是同版本、用户自己装了更新的版本、或装机记录的版本号
     * 读不懂 → 不动（不替用户降级，也不覆盖看不懂的东西）。
     */
    fun shouldInstall(installedVersion: String?, bundledVersion: String): Boolean {
        if (installedVersion == null) return true
        val installed = SemVer.parse(installedVersion) ?: return false
        val bundled = SemVer.parse(bundledVersion) ?: return false
        return bundled.compareTo(installed) > 0
    }

    /**
     * 随包示例的装机 / 升级编排（不依赖 Context，资产字节由调用方读进来）。返回装上或
     * 升级的模块数。读不到资产、随包损坏、安装失败都只经 [warn] 记诊断，不抛、不阻断启动。
     */
    internal fun installInto(
        store: AnurModuleStore,
        repository: AnurModuleRepository,
        readAsset: (file: String) -> ByteArray,
        warn: (file: String, error: Throwable) -> Unit,
    ): Int {
        var installed = 0
        for ((file, id) in IDS) {
            val bytes = try {
                readAsset(file)
            } catch (e: Exception) {
                warn(file, e)
                null
            }
            if (bytes == null) continue
            val bundledVersion = when (val read = AnurPackageReader.read(bytes)) {
                is AnurReadResult.Read -> read.pkg.manifest.version
                is AnurReadResult.Rejected -> {
                    warn(file, IllegalStateException(read.detail))
                    null
                }
            }
            if (bundledVersion == null) continue
            if (!shouldInstall(store.record(id)?.version, bundledVersion)) continue
            runCatching { repository.install(bytes) }
                .onFailure { warn(file, it) }
                .onSuccess { if (it is AnurInstallResult.Installed) installed++ }
        }
        return installed
    }
}
