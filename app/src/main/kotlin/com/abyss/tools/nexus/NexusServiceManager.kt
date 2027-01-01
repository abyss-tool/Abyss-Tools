package com.abyss.tools.nexus

import android.os.IBinder
import com.abyss.tools.core.privilege.CallerIdentity
import java.security.MessageDigest
import java.util.Locale

/**
 * ServiceManager 发布/发现（归墟唯一反射点，ADR-020 D-5）。
 *
 * 为什么允许反射：`android.os.ServiceManager` 是 hidden API，但它属于
 * greylist（targetSdk 28 下允许），且 daemon 进程由 adb/root 以 shell 身份
 * 运行，不受应用 hidden API 策略限制。本仓其它位置仍禁止用反射替代契约
 * （`dcl_guard` 红线）—— 这里只做「把 Binder 挂到系统服务表」这一件事。
 *
 * ADR-025 起，daemon 侧反查调用方身份也只在本对象内经系统 `package` 服务完成
 * （daemon 进程没有 Context，拿不到 PackageManager；反射点仍只有这一处）。
 *
 * 失败语义：反射异常 / addService 返回 false 一律如实返回 false / null，不猜成功。
 */
object NexusServiceManager {
    const val SERVICE_NAME = "abyss_nexus"

    /** 宿主包名：daemon 进程没有 BuildConfig，与 app/build.gradle.kts 的 applicationId 一致。 */
    const val HOST_PACKAGE = "com.abyss.tools"

    /** `PackageManager.GET_SIGNATURES` 的数值（daemon 侧无 Context 常量可直接引用）。 */
    private const val GET_SIGNATURES = 0x00000040

    /** Android 为每个用户分配的 uid 区间宽度（`Process.PER_USER_RANGE`）。 */
    private const val PER_USER_RANGE = 100000

    fun addService(binder: IBinder): Boolean = runCatching {
        val clazz = Class.forName("android.os.ServiceManager")
        val method = clazz.getMethod("addService", String::class.java, IBinder::class.java)
        (method.invoke(null, SERVICE_NAME, binder) as? Boolean) ?: true
    }.getOrDefault(false)

    fun getService(): IBinder? = rawGetService(SERVICE_NAME)

    /**
     * 摘除服务表里的 abyss_nexus（停用闭环）。`removeService` 在各版本签名不同
     * （`(String)` 或 `(String, IBinder)`），按能找到的调用；失败只返回 false——进程随后
     * 退出，已死亡的 Binder 经死亡通知同样会被服务表清理。
     */
    fun removeService(): Boolean = runCatching {
        val clazz = Class.forName("android.os.ServiceManager")
        val oneArg = runCatching { clazz.getMethod("removeService", String::class.java) }.getOrNull() // 理由：旧 / 新版本签名不同，找不到就换另一种
        if (oneArg != null) {
            oneArg.invoke(null, SERVICE_NAME)
        } else {
            clazz.getMethod("removeService", String::class.java, IBinder::class.java).invoke(null, SERVICE_NAME, null)
        }
        true
    }.getOrDefault(false) // 理由：摘除失败不影响停用结论（进程退出后服务表按死亡通知清理）

    /**
     * 服务是否在位且可用。只拿到 Binder 不算 —— 常驻进程刚退出时服务表可能还留着
     * 已死亡的 Binder，此时重复启动的新进程必须继续发布，而不是误以为「已有人值守」
     * 直接退出（N-NXS-003 FR-004 重复启动幂等）。
     *
     * 必须做一次真实往返（pingBinder）：刚取到的代理只是本地句柄，`isBinderAlive` 读的是
     * 本地标志，对端已死时它仍可能返回 true；往返失败才说明对端确实不在了。
     */
    fun isPresent(): Boolean = runCatching { getService()?.pingBinder() == true }.getOrDefault(false)

    /**
     * daemon 侧反查调用方身份（ADR-025 daemon 鉴权）：uid → 是否持有宿主包 → 宿主包的签名摘要。
     *
     * 身份的每个字段都来自系统 PackageManager（`package` 系统服务），不信任客户端自报的
     * 任何字段：调用方 uid 由 Binder 给出（无法伪造）；该 uid 必须是 [HOST_PACKAGE] 的持有者；
     * 证书摘要取系统登记的宿主包签名（与宿主 `NexusCallerResolver` 同一算法：首张证书的
     * SHA-256 小写十六进制）。任一步失败返回 null（fail-closed）。
     *
     * 为什么以「宿主包的签名」为信任锚而不是钉死的发布指纹：daemon 是随宿主 APK 一起
     * 分发的代码，信任「与在装宿主同签名」既覆盖正式签名也覆盖调试签名；换了签名重新
     * 打包的冒牌应用 uid 不同、持有者也不是宿主包，拿不到 grant。
     */
    fun resolveCaller(uid: Int): CallerIdentity? {
        val packages = callerPackages(uid) ?: return null
        if (HOST_PACKAGE !in packages) return null
        val digest = packageSignatureDigest(HOST_PACKAGE, uid / PER_USER_RANGE) ?: return null
        return CallerIdentity(uid = uid, packageName = HOST_PACKAGE, certDigest = digest)
    }

    /** uid 持有的包名列表（经 `IPackageManager.getPackagesForUid`）；读不到返回 null。 */
    private fun callerPackages(uid: Int): List<String>? =
        // 理由：系统服务不可达或 AIDL 形态不认时按「查不到」处理，调用方据此拒绝，不猜
        runCatching {
            val proxy = packageManagerProxy() ?: return null
            val method = proxy.javaClass.getMethod("getPackagesForUid", Int::class.javaPrimitiveType)
            when (val raw = method.invoke(proxy, uid)) {
                is Array<*> -> raw.filterIsInstance<String>()
                is List<*> -> raw.filterIsInstance<String>()
                else -> null
            }
        }.getOrNull() // 理由：uid 反查失败即查不到持有者，调用方据此拒绝

    /** 包的首张签名证书 → SHA-256 小写十六进制；读不到返回 null。 */
    private fun packageSignatureDigest(packageName: String, userId: Int): String? =
        // 理由：签名读不到（包未装 / AIDL 形态变化 / 反射异常）时返回 null，由调用方拒绝
        runCatching {
            val proxy = packageManagerProxy() ?: return null
            val info = invokeGetPackageInfo(proxy, packageName, userId) ?: return null
            val signatures = info.javaClass.getField("signatures").get(info) as? Array<*> ?: return null
            val signature = signatures.firstOrNull() ?: return null
            val bytes = signature.javaClass.getMethod("toByteArray").invoke(signature) as? ByteArray ?: return null
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { b -> String.format(Locale.ROOT, "%02x", b.toInt() and 0xff) }
        }.getOrNull() // 理由：签名读不到即无法建立信任，调用方据此拒绝

    /**
     * `getPackageInfo(pkg, flags, userId)` 在各 Android 版本第二参形态不同（int / long /
     * `PackageInfoFlags`），按实际找到的方法适配；找不到返回 null。
     */
    private fun invokeGetPackageInfo(proxy: Any, packageName: String, userId: Int): Any? {
        val candidates = proxy.javaClass.methods.filter { m ->
            m.name == "getPackageInfo" && m.parameterTypes.size == 3 && m.parameterTypes[0] == String::class.java
        }
        val flagsArg: (Class<*>) -> Any? = { type ->
            when (type) {
                Int::class.javaPrimitiveType -> GET_SIGNATURES
                Long::class.javaPrimitiveType -> GET_SIGNATURES.toLong()
                else -> runCatching {
                    // 理由：PackageInfoFlags.of 是 API 33+ 才有的形态；构造不了就换下一个候选
                    type.getMethod("of", Long::class.javaPrimitiveType).invoke(null, GET_SIGNATURES.toLong())
                }.getOrNull() // 理由：该重载形态构造不了就换下一个候选，不猜
            }
        }
        for (method in candidates) {
            val flags = flagsArg(method.parameterTypes[1]) ?: continue
            // 理由：单次调用失败（旧重载在新系统上不再服务）时尝试其余重载
            val info = runCatching { method.invoke(proxy, packageName, flags, userId) }
                .getOrNull() // 理由：旧重载在新系统上抛错时尝试其余重载
            if (info != null) return info
        }
        return null
    }

    /** 系统 `package` 服务的 `IPackageManager` 代理；拿不到返回 null。 */
    private fun packageManagerProxy(): Any? =
        // 理由：package 服务不可达或 AIDL 存根类名变化时返回 null，由调用方拒绝
        runCatching {
            val binder = rawGetService("package") ?: return null
            val stub = Class.forName("android.content.pm.IPackageManager\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        }.getOrNull() // 理由：取不到 IPackageManager 代理即无法反查，调用方据此拒绝

    private fun rawGetService(name: String): IBinder? = runCatching {
        val clazz = Class.forName("android.os.ServiceManager")
        val method = clazz.getMethod("getService", String::class.java)
        method.invoke(null, name) as? IBinder
    }.getOrNull() // 理由：系统服务不存在或反射异常时按「没有」处理
}
