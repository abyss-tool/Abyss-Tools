package com.abyss.tools.nexus

import android.os.IBinder

/**
 * ServiceManager 发布/发现（归墟唯一反射点，ADR-020 D-5）。
 *
 * 为什么允许反射：`android.os.ServiceManager` 是 hidden API，但它属于
 * greylist（targetSdk 28 下允许），且 daemon 进程由 adb/root 以 shell 身份
 * 运行，不受应用 hidden API 策略限制。本仓其它位置仍禁止用反射替代契约
 * （`dcl_guard` 红线）—— 这里只做「把 Binder 挂到系统服务表」这一件事。
 *
 * 失败语义：反射异常 / addService 返回 false 一律如实返回 false，不猜成功。
 */
object NexusServiceManager {
    const val SERVICE_NAME = "abyss_nexus"

    fun addService(binder: IBinder): Boolean = runCatching {
        val clazz = Class.forName("android.os.ServiceManager")
        val method = clazz.getMethod("addService", String::class.java, IBinder::class.java)
        (method.invoke(null, SERVICE_NAME, binder) as? Boolean) ?: true
    }.getOrDefault(false)

    fun getService(): IBinder? = runCatching {
        val clazz = Class.forName("android.os.ServiceManager")
        val method = clazz.getMethod("getService", String::class.java)
        method.invoke(null, SERVICE_NAME) as? IBinder
    }.getOrNull()

    /**
     * 服务是否在位且可用。只拿到 Binder 不算 —— 常驻进程刚退出时服务表可能还留着
     * 已死亡的 Binder，此时重复启动的新进程必须继续发布，而不是误以为「已有人值守」
     * 直接退出（N-NXS-003 FR-004 重复启动幂等）。
     *
     * 必须做一次真实往返（pingBinder）：刚取到的代理只是本地句柄，`isBinderAlive` 读的是
     * 本地标志，对端已死时它仍可能返回 true；往返失败才说明对端确实不在了。
     */
    fun isPresent(): Boolean = runCatching { getService()?.pingBinder() == true }.getOrDefault(false)
}
