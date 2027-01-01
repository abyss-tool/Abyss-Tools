package com.abyss.tools.nexus

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

/**
 * 常驻服务的单实例锁（替代「服务表里有没有同名服务」的判断）。
 *
 * 锁文件放在 `/data/local/tmp`（root 与 shell 都能写）。已有实例在运行时，新起的进程
 * 写一个重发请求文件后退出；在运行的实例看到请求就向宿主重发 Binder（宿主可能刚重新启动）。
 * 绝不起第二个常驻服务。
 */
object NexusDaemonLock {

    private const val LOCK_PATH = "/data/local/tmp/abyss-nexus.lock"
    private const val PID_PATH = "/data/local/tmp/abyss-nexus.pid"
    private const val RESEND_PATH = "/data/local/tmp/abyss-nexus.resend"

    /** 重发请求是否在位（在运行的常驻服务周期性查看）。 */
    fun resendRequested(): Boolean = File(RESEND_PATH).exists()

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
        }.getOrNull() // 理由：锁文件不可读写（存储不可用 / 权限）时按「拿不到锁」处理——宁可退出也不并发运行第二个常驻服务
        if (acquired != true) return false
        runCatching { File(PID_PATH).writeText(android.os.Process.myPid().toString()) }
        return true
    }

    /** 请求已在运行的实例重发 Binder（写请求文件；写不进去时什么都不做）。 */
    fun requestResend() {
        runCatching { File(RESEND_PATH).writeText("1") }
    }

    /** 取走重发请求（读到即删）。 */
    fun consumeResendRequest(): Boolean {
        val file = File(RESEND_PATH)
        if (!file.exists()) return false
        return runCatching { file.delete() }.getOrDefault(false)
    }

    /** 停用时清理锁与 pid 记录（失败不影响停用结论：进程退出后文件锁自动释放）。 */
    @Synchronized
    fun release() {
        runCatching { lock?.release() }
        runCatching { handle?.close() }
        lock = null
        handle = null
        runCatching { File(PID_PATH).delete() }
        runCatching { File(RESEND_PATH).delete() }
    }
}
