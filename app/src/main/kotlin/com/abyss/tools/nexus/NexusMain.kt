package com.abyss.tools.nexus

import android.os.Binder
import android.os.Process
import android.util.Log
import com.abyss.tools.core.privilege.NexusGrantIssuer
import com.abyss.tools.core.privilege.NexusPhase
import java.util.concurrent.CountDownLatch
import kotlin.system.exitProcess

/**
 * `abyss_nexusd` 进程入口（由 `app_process` 加载本 APK 后调用）。
 *
 * 启动流程：构造签发器 → 发布 Binder 到 ServiceManager → 阻塞保活。
 * 失败即 `exitProcess(1)`：绝不「看起来启动了但取不到 binder」。
 */
object NexusMain {

    private const val TAG = "NEXUS"

    /** 当前常驻服务的 Binder（收到宿主的重发信号时用）。 */
    @Volatile
    private var service: android.os.IBinder? = null

    @JvmStatic
    fun main(args: Array<String>) {
        // 单实例（N-NXS-003 FR-004 重复启动幂等）：已有常驻服务在运行时，本进程通知它
        // 向宿主重发 Binder 后退出，绝不起第二个常驻服务 —— 否则两个进程各自持有 grant 表，
        // 宿主拿到哪一个都只是半个真相。
        if (!NexusDaemonLock.acquire()) {
            NexusDaemonLock.requestResend()
            Log.i(TAG, "abyss_nexus already running; requested a binder resend and exit")
            exitProcess(0)
        }
        val issuer = NexusGrantIssuer(
            clock = System::currentTimeMillis,
            randomHex16 = { NexusGrantIssuer.defaultRandomHex16() },
        )
        val runtime = NexusRuntimeService(issuer)
        service = runtime
        // 宿主可能在本进程启动后才打开：用户再次点「启动」时，新进程留下重发请求后退出，
        // 本进程看到请求就重发一次 Binder
        installResendWatcher()
        if (!NexusBinderPusher.send(runtime)) {
            Log.e(TAG, "binder handoff to host rejected; exiting")
            NexusDaemonLock.release()
            exitProcess(1)
        }
        Log.i(TAG, "ready pid=${Process.myPid()} uid=${Process.myUid()} nice=abyss_nexusd")
        // Binder 线程池由 ART 管理；主线程只需保活。
        CountDownLatch(1).await()
    }

    private fun installResendWatcher() {
        Thread({
            while (true) {
                runCatching { Thread.sleep(RESEND_POLL_MS) }.onFailure { return@Thread }
                if (!NexusDaemonLock.resendRequested()) continue
                if (NexusDaemonLock.consumeResendRequest()) {
                    service?.let { NexusBinderPusher.send(it) }
                }
            }
        }, "abyss-nexus-resend").apply { isDaemon = true }.start()
    }

    private const val RESEND_POLL_MS = 1_500L
}
