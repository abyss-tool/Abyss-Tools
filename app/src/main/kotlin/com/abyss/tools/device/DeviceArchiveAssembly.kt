package com.abyss.tools.device

import android.content.Context
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.device.archive.ArchiveLimits
import com.abyss.tools.core.device.archive.DeviceArchiveRegistry
import com.abyss.tools.core.device.archive.DeviceArchiveStore
import com.abyss.tools.core.device.archive.StoreRead
import com.abyss.tools.core.device.archive.StoreWrite
import java.io.File

/**
 * P10 · 设备档案 Android 装配（DC-028 §3；P10 技术方案 §5）。
 *
 * 一处完成：磁盘存储（`filesDir/device-archive/archive-v1.json`，临时文件 + 原子重命名写入，
 * 损坏文件改名隔离）→ 注册表（宿主版本 / 诊断事件桥由装配层注入）。本地档案不出设备、零上传。
 */
object DeviceArchiveAssembly {

    const val ARCHIVE_FILE = "archive-v1.json"

    /** 磁盘存储（filesDir/device-archive/——应用私有目录）。 */
    fun fileStore(context: Context): DeviceArchiveStore = FileDeviceArchiveStore(File(context.filesDir, "device-archive"))

    /** 注册表：显式注入宿主版本与诊断出口（内核自身无 Android 触点）。 */
    fun registry(
        context: Context,
        onEvent: (com.abyss.tools.core.device.archive.DeviceArchiveEvent) -> Unit = {},
    ): DeviceArchiveRegistry = DeviceArchiveRegistry(
        store = fileStore(context),
        appVersion = { AppInfo.VERSION_NAME },
        limits = ArchiveLimits(),
        onEvent = onEvent,
    )
}

/**
 * 磁盘存储实现：写入 = 同目录临时文件 + `renameTo`（同一文件系统上原子，避免半写损坏）；
 * 读取异常一律 [StoreRead.Failed]（不抛出）；[quarantine] 把损坏文件改名为 `archive-v1.corrupt-<时间>.json`
 * 保留证据（不删除用户数据）。
 */
class FileDeviceArchiveStore(private val dir: File, private val clockMs: () -> Long = System::currentTimeMillis) : DeviceArchiveStore {

    private val archiveFile: File get() = File(dir, DeviceArchiveAssembly.ARCHIVE_FILE)
    private val lock = Any()

    override fun read(): StoreRead = synchronized(lock) {
        val file = archiveFile
        if (!file.exists()) return StoreRead.Missing
        return try {
            StoreRead.Data(file.readText(Charsets.UTF_8))
        } catch (e: java.io.IOException) {
            StoreRead.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    override fun write(text: String): StoreWrite = synchronized(lock) {
        val target = archiveFile
        val tmp = File(dir, DeviceArchiveAssembly.ARCHIVE_FILE + ".tmp")
        return try {
            dir.mkdirs()
            // 先把完整内容落临时文件并 fsync，再以原子移动替换目标：任何时刻目标文件要么是旧完整档案、
            // 要么是新完整档案，不存在「旧文件已删、新文件未就位」的空窗（DC-028 §8：写失败回到上次成功落盘态）
            java.io.FileOutputStream(tmp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            java.nio.file.Files.move(
                tmp.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
            StoreWrite.Written
        } catch (e: java.io.IOException) {
            tmp.delete()
            StoreWrite.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    override fun quarantine(reason: String): Boolean = synchronized(lock) {
        val file = archiveFile
        if (!file.exists()) return false
        val quarantineName = DeviceArchiveAssembly.ARCHIVE_FILE.replace(".json", ".corrupt-${clockMs()}.json")
        return file.renameTo(File(dir, quarantineName))
    }
}
