package com.abyss.tools.core.shell

import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Parcel
import kotlin.system.exitProcess

/**
 * Shizuku 用户服务基类（v13+ 契约）。
 *
 * 契约事实（Shizuku-API `server-shared/.../UserService.java`，2022-10 起）：
 * 用户服务进程由 Shizuku 服务端用 `app_process` 拉起，加载器按「包名 + 类名」
 * 反射实例化本类（优先 `(Context)` 构造，其次无参构造），随后**强转 IBinder**
 * 交给应用进程。因此：
 *  - 用户服务不是 `android.app.Service`（它不是 IBinder，强转必失败），
 *    清单里也不需要 `<service>` 组件，更不涉及前台服务；
 *  - 本类必须实现 [IBinder]，所以继承 [Binder]；
 *  - unbind 时服务端向本 Binder 下发 [ClipboardShellProtocol.TRANSACTION_DESTROY]
 *    事务，用户服务必须自行退出进程，否则进程不会被自动回收。
 *
 * 为什么不直接用 Messenger：`Messenger` 把真实的 `IMessenger.Stub` 藏在内部，
 * 无法被反射按类名实例化。本类用「事务转发」桥接 —— 应用进程照常拿
 * `Messenger(IBinder)` 收发（Handler + Message，Bundle 传字符串，零 AIDL 文件），
 * 本类在 [onTransact] 里把事务原样转交给内部 Messenger 的 Binder 解析。
 * 本进程内的 `transact` 是同步直调（不跨进程），Parcel 位置原样保留。
 */
abstract class ShizukuUserService : Binder() {

    /** 主线程 Handler：Shizuku 加载器在拉起进程时已 prepareMainLooper。 */
    private val handler = Handler(Looper.getMainLooper(), Handler.Callback { message ->
        handleMessage(message)
        true
    })

    /** Messenger 的真实 Binder（IMessenger.Stub）：事务全部转交给它解析。 */
    private val messengerBinder: IBinder = Messenger(handler).binder

    /** 处理应用进程发来的消息（主线程）。 */
    protected abstract fun handleMessage(message: Message)

    /** 销毁事务回调（主线程）：释放资源。返回后进程即退出。 */
    protected open fun onDestroy() {}

    /**
     * 稳定接口描述符：服务端下发销毁事务前会 `writeInterfaceToken(getInterfaceDescriptor())`，
     * 基类默认返回 null，这里给一个确定值。
     */
    override fun getInterfaceDescriptor(): String = ClipboardShellProtocol.INTERFACE_DESCRIPTOR

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == ClipboardShellProtocol.TRANSACTION_DESTROY) {
            // 销毁在 Binder 线程到达：切回主线程清理，再退出进程。
            handler.post {
                onDestroy()
                exitProcess(0)
            }
            return true
        }
        return messengerBinder.transact(code, data, reply, flags)
    }
}
