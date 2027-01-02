package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurInstallResult
import com.abyss.tools.core.anur.AnurModuleStore
import com.abyss.tools.core.anur.AnurPackageReader
import com.abyss.tools.core.anur.AnurPinTable
import com.abyss.tools.core.anur.AnurReadResult
import com.abyss.tools.core.common.SemVer

/**
 * 随包官方模块的固定哈希表（FEAT-048）：随 APK 分发的 `.anur` 走「内置信任」
 * —— 整包 SHA-256 命中即信任，不需要作者签名。哈希与 `samples/anur/` 里的
 * 官方模块一一对应，`tools/validate_anur.py` 门禁保证两者不漂移。
 *
 * 随包模块分两类：[IDS] 里的两个示例首启自动装机（开箱即玩）；[OPT_IN_IDS] 里的
 * 只随包分发、不自动装 —— 要用户在「模块仓库」页签里点「安装」才装（多数带 L1 写能力，
 * 不替用户决定）。两类都进 [PINS]，从仓库重装时都走 APK 内的字节、不经网络。
 *
 * 侧载同名包（哈希命中）同样按内置信任处理 —— 固定表认的是字节，不是来源。
 */
object AnurBuiltinPins : AnurPinTable {

    /** 资产目录（app assets）里的模块文件名 → 整包 SHA-256。 */
    val PINS: Map<String, String> = mapOf(
        "perf-mode.anur" to "9d77f90fa15576be5e56a1fc72de0ddeed35b6685d6d78f21b0d048d294933b4",
        "battery-report.anur" to "0cb23aa13fa3297f0b3fbd674472f1424c860395bda69bbf8daa43cf4b8f5c08",
        "volume.anur" to "0fe764c8f28a298b0b6fd934dbe64341f21eb49c8ae3e296b594954e307444ec",
        "keepawake.anur" to "6dd80d4e9786b4fb795a8da3f7f8bffc833ef3dd66004a69b555859108604951",
        "netcheck.anur" to "e0285b44c4c37987ac45f2eed317b058a1b551a2bc2e8e2ad53d5de88ea69fe9",
        "battery-spoof.anur" to "d6d6c4f961adcbf809498d6fabe981b916a5232c5b5c198d2a77120b5ca161c5",
        "hint-tone.anur" to "92003a7781bf61bbd4db2f056c7600a406ac482e5a287509d336a45ee8a78bcf",
        "guess-number.anur" to "4ab473a57e90258f877c53851dea04db66062858217f5668d62bf238d19091c5",
        "dev-state.anur" to "eb47c1b7b1b84315acbc3fc215ff7ef21cec3c03f8a89ffc68ca185ca7037946",
        "app-info.anur" to "ec0862c4a1e64fdb532348d84807eedd2f1b50b01916fa6fd270e5f290cdd86f",
        "stay-on.anur" to "cc343082539cf41be8dfeb5ae473839cab719fd307404e2f1c2648b5db87dd88",
        "density.anur" to "33a3155fa6593b2acc5cb5a833bfb326af50c453d347359e2fa486b73d521416",
        "app-count.anur" to "1528dddb999a8d02dd2fd2b289303b67e73b18a4b7af8eb136fc592dc80cff2e",
        "notify-test.anur" to "3e5fe609486eb2db679f7930fd1da8e21a5247a11cd791c15985134e4b6a107e",
        "sedentary.anur" to "52b0e93ce5273c89c717cd8ab764386d4868df293746b21bf6eda0f64a718703",
        "net-ip.anur" to "1fda87a8ef214238e31a5ea0d87f46c59ff2c45a72128b4c18a1afaf42ab4d5a",
    )

    /** 首启自动装机的示例：资产文件名 → 模块 id（按 id 判重）。 */
    val IDS: Map<String, String> = mapOf(
        "perf-mode.anur" to "abyss.sample.perfmode",
        "battery-report.anur" to "abyss.sample.battery",
    )

    /** 随包但不自动装机的官方模块：资产文件名 → 模块 id（装机编排 [installInto] 只走 [IDS]）。 */
    val OPT_IN_IDS: Map<String, String> = mapOf(
        "volume.anur" to "abyss.sample.volume",
        "keepawake.anur" to "abyss.sample.keepawake",
        "netcheck.anur" to "abyss.sample.netcheck",
        "battery-spoof.anur" to "abyss.sample.batteryspoof",
        "hint-tone.anur" to "abyss.sample.hinttone",
        "guess-number.anur" to "abyss.sample.guess",
        "dev-state.anur" to "abyss.sample.devstate",
        "app-info.anur" to "abyss.sample.appinfo",
        "stay-on.anur" to "abyss.sample.stayon",
        "density.anur" to "abyss.sample.density",
        "app-count.anur" to "abyss.sample.appcount",
        "notify-test.anur" to "abyss.sample.notifytest",
        "sedentary.anur" to "abyss.sample.sedentary",
        "net-ip.anur" to "abyss.sample.netip",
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
     * 随包模块的装机 / 升级编排（不依赖 Context，资产字节由调用方读进来）。返回装上或
     * 升级的模块数。读不到资产、随包损坏、安装失败都只经 [warn] 记诊断，不抛、不阻断启动。
     *
     * [IDS] 里的没装就装；[OPT_IN_IDS] 里的只在用户已经装过时才按升级规则升级 —— 没装不替他装。
     */
    internal fun installInto(
        store: AnurModuleStore,
        repository: AnurModuleRepository,
        readAsset: (file: String) -> ByteArray,
        warn: (file: String, error: Throwable) -> Unit,
    ): Int {
        var installed = 0
        for ((file, id) in IDS + OPT_IN_IDS) {
            val optIn = file !in IDS
            val installedVersion = store.record(id)?.version
            if (optIn && installedVersion == null) continue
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
            if (!shouldInstall(installedVersion, bundledVersion)) continue
            runCatching { repository.install(bytes) }
                .onFailure { warn(file, it) }
                .onSuccess { if (it is AnurInstallResult.Installed) installed++ }
        }
        return installed
    }
}
