package com.abyss.tools.nexus

import android.os.IBinder
import com.abyss.tools.core.privilege.NexusStartSpec

/**
 * 宿主侧的常驻服务 Binder 登记处。
 *
 * 为什么不经 ServiceManager：正式版系统的 SELinux 不允许 shell 域向系统服务表添加服务，
 * 也不允许应用查找（模拟器矩阵实证：`avc denied { add }` / `{ find }`）。常驻服务改为经宿主的
 * [NexusBinderProvider] 把 Binder 送进来，宿主登记在这里；监控器、执行通道都从这里取。
 *
 * 纪律：只登记「活的、自报 abyss_nexusd、以 root 或 shell 身份运行」的 Binder；
 * 对端死亡后 [current] 立即返回 null（fail-closed，等待常驻服务重发）。
 */
object NexusBinderRegistry {

    @Volatile
    private var binder: IBinder? = null

    /** 登记成功后的回调（装配时接：重探运行态并作废缓存的执行凭证）。 */
    @Volatile
    var onAccepted: (() -> Unit)? = null

    /** 当前在位的常驻服务 Binder；不在位或对端已死返回 null。 */
    fun current(): IBinder? = binder?.takeIf { it.isBinderAlive }

    /**
     * 接受常驻服务交来的 Binder。先做一次真实往返核对身份，任何一项不符都拒绝：
     * 提交方必须是 root / shell（由 [NexusBinderProvider] 校验），这里再核对 Binder 自报的身份。
     */
    fun accept(candidate: IBinder): Boolean = runCatching {
        val info = INexusRuntime.Stub.asInterface(candidate).runtimeInfo ?: return false
        if (info.uid != ROOT_UID && info.uid != SHELL_UID) {
            android.util.Log.w(TAG, "binder rejected: uid=${info.uid} is neither root nor shell")
            return false
        }
        if (info.niceName != NexusStartSpec.DEFAULT_NICE_NAME) {
            android.util.Log.w(TAG, "binder rejected: niceName=${info.niceName}")
            return false
        }
        binder = candidate
        onAccepted?.invoke()
        true
    }.getOrElse {
        android.util.Log.w(TAG, "binder rejected: ${it.message ?: it.javaClass.simpleName}")
        false
    }

    /**
     * Binder 交来后的统一动作：作废门面与执行通道里缓存的凭证（它们绑定的是旧的 Binder），
     * 再让监控器重探，运行态与放行事实随之更新。
     */
    fun welcome(runtime: NexusRuntimeMonitor, vararg bindings: Any) {
        bindings.filterIsInstance<NexusShellAdapter>().forEach { it.invalidate() }
        bindings.filterIsInstance<NexusShellGateway>().forEach { it.invalidate() }
        runtime.refresh()
    }

    /** 清空登记（常驻服务停用后调用）。 */
    fun clear() {
        binder = null
    }

    private const val TAG = "NEXUS"
    private const val ROOT_UID = 0
    private const val SHELL_UID = 2000
}
