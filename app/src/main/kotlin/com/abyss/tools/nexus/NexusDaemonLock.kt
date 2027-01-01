package com.abyss.tools.nexus

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

/**
 * 常驻服务的单实例锁（替代「服务表里有没有同名服务」的判断）。
 *
 * 锁文件放在 `/data/local/tmp`（root 与 shell 都能写）。已有实例在运行时，新起的进程
 * 读出旧实例的 pid、发 `SIGUSR1` 让它向宿主重发 Binder（宿主可能刚重新启动），然后退出；
 * 读不到 pid 时只退出，绝不起第二个常驻服务。
 */
object NexusDaemonLock {

    private const val LOCK_PATH = "/data/local/tmp/abyss-nexus.lock"
    private const val PID_PATH = "/data/local/tmp/abyss-nexus.pid"

    private var handle: RandomAccessFile? = null
    private var lock: FileLock? = null

    /** 拿到锁返回 true；已有实例（或无法判断）返回 false。 */
    @Synchronized
    fun acquire(): Boolean {
        if (lock != null) return true
        val acquired = runCatching {
            val file = RandomAccessFile(LOCK_PATH, "rw")
            val taken = file.channel.tryLock()
            if (taken == null) {
                file.close()
                null
            } else {
                handle = file
                lock = taken
                true
            }
        }.getOrNull()
        if (acquired != true) return false
        runCatching { File(PID_PATH).writeText(android.os.Process.myPid().toString()) }
        return true
    }

    /** 通知已在运行的实例重发 Binder；没有 pid 记录时什么都不做。 */
    fun signalRunning() {
        runCatching {
            val pid = File(PID_PATH).readText().trim().toIntOrNull() ?: return
            if (pid != android.os.Process.myPid()) Os.kill(pid, OsConstants.SIGUSR1)
        }
    }

    /** 停用时清理锁与 pid 记录（失败不影响停用结论：进程退出后文件锁自动释放）。 */
    @Synchronized
    fun release() {
        runCatching { lock?.release() }
        runCatching { handle?.close() }
        lock = null
        handle = null
        runCatching { File(PID_PATH).delete() }
    }
}
