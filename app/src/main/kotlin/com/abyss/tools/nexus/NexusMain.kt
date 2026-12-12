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

    @JvmStatic
    fun main(args: Array<String>) {
        val issuer = NexusGrantIssuer(
            clock = System::currentTimeMillis,
            randomHex16 = { NexusGrantIssuer.defaultRandomHex16() },
        )
        val service = NexusRuntimeService(issuer)
        val published = NexusServiceManager.addService(service)
        if (!published) {
            Log.e(TAG, "publish failed: ServiceManager.addService rejected")
            exitProcess(1)
        }
        Log.i(TAG, "ready pid=${Process.myPid()} uid=${Process.myUid()} nice=abyss_nexusd")
        // Binder 线程池由 ART 管理；主线程只需保活。
        CountDownLatch(1).await()
    }
}
