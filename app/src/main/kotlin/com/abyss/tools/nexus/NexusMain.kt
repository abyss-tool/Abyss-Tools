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
        // 重复启动幂等（N-NXS-003 FR-004 / V-019）：服务已由另一个 abyss_nexusd 进程
        // 发布时，本进程直接退出、复用既有服务，绝不重复 addService —— 否则后启动的
        // 进程会覆盖服务表里的 Binder，而旧进程仍占着 pid 与 grant 表，两边都自以为是。
        // 探测失败（反射异常）按「未发布」处理，交给下面的发布结果裁决，不猜成功。
        if (NexusServiceManager.isPresent()) {
            Log.i(TAG, "abyss_nexus already published; reuse the running daemon and exit")
            exitProcess(0)
        }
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
