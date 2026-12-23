package com.abyss.tools.core.shell

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/**
 * 剪贴板后台捕获的真实实现：Shizuku 用户服务（N-CLP-001）。
 *
 * 这是本功能**唯一**出现 Shizuku API 调用的文件（bindUserService /
 * unbindUserService / 版本与授权探测），对外只暴露 [ClipboardShellGateway]。
 *
 * 通道：`Shizuku.bindUserService` → 服务端用 app_process 拉起用户服务进程
 * （继承 shell / root uid）→ 服务端把用户服务 Binder 回传到本进程的
 * [ServiceConnection] → 应用侧用 `Messenger(IBinder)` 收发消息。
 *
 * 诚实边界：
 *  - 用户服务加载器（v13 起按类名反射实例化并强转 IBinder）与 v12 及以下
 *    服务端不兼容，[precheck] 对旧版本直接给 [ClipboardChannelState.Unavailable]，
 *    不发起绑定；
 *  - Shizuku 兼容变体（Shevery / Shizuku+ / Sui…）是否实现用户服务无法从
 *    客户端判定 —— 启动失败、超时、远端报错一律落到 Failed 并带人话原因，
 *    由页面如实横幅并退回前台捕获；
 *  - `daemon(false)`：用户服务随应用进程存活，不做常驻守护。应用进程被系统
 *    回收即停止，这是「不新增前台服务」约束下的真实边界。
 */
class ShizukuClipboardGateway(
    private val component: ComponentName,
) : ClipboardShellGateway {

    /** 专用工作线程：状态迁移与远端消息都在这一条线程上串行，零锁。 */
    private val thread: HandlerThread by lazy {
        HandlerThread(THREAD_NAME).apply { start() }
    }
    private val handler: Handler by lazy { Handler(thread.looper) }

    private val _state = MutableStateFlow<ClipboardChannelState>(ClipboardChannelState.Idle)
    override val state: StateFlow<ClipboardChannelState> = _state.asStateFlow()

    private var listener: ClipboardChannelListener? = null
    private var remote: Messenger? = null
    private var deathRecipient: IBinder.DeathRecipient? = null

    /** 绑定代次：只让「本次绑定」的回调生效，过期的连接 / 断开通知直接丢弃。 */
    private var generation = 0

    private val startTimeout = Runnable {
        fail("用户服务启动超时（${START_TIMEOUT_MS / 1000} 秒内未就绪）")
    }

    /** 应用侧 Messenger：接收用户服务推回的 READY / CLIP / ERROR。 */
    private val clientMessenger: Messenger by lazy {
        Messenger(
            Handler(
                thread.looper,
                Handler.Callback { message ->
                    handle(message)
                    true
                },
            ),
        )
    }

    override fun start(listener: ClipboardChannelListener) {
        handler.post {
            this.listener = listener
            val current = _state.value
            if (current is ClipboardChannelState.Starting || current is ClipboardChannelState.Running) {
                return@post
            }
            val blocked = precheck()
            if (blocked != null) {
                _state.value = ClipboardChannelState.Unavailable(blocked)
                listener.onError(blocked)
                return@post
            }
            val generationAtBind = ++generation
            val connection = connectionFor(generationAtBind)
            _state.value = ClipboardChannelState.Starting
            try {
                Shizuku.bindUserService(args(), connection)
                handler.postDelayed(startTimeout, START_TIMEOUT_MS)
            } catch (e: RuntimeException) {
                fail("后台服务绑定失败：${describe(e)}")
            }
        }
    }

    override fun stop() {
        handler.post {
            handler.removeCallbacks(startTimeout)
            // 先礼貌通知远端自行退出（注销监听 + exit），再让服务端回收记录。
            requestRemoteExit()
            val cleanupFailure = unbindRemote()
            detach()
            listener = null
            _state.value = if (cleanupFailure == null) {
                ClipboardChannelState.Idle
            } else {
                ClipboardChannelState.Failed("停止后台服务失败：$cleanupFailure")
            }
        }
    }

    // ── 工作线程上的状态迁移 ────────────────────────────────────────────

    /**
     * 绑定前置探测，返回 null 表示可以发起绑定，否则为人话原因（fail-closed：
     * 任何探测异常都按「不可用」处理，绝不带着未知状态去绑定）。
     */
    private fun precheck(): String? = try {
        when {
            !Shizuku.pingBinder() -> "Shizuku 未运行"
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                "Shizuku 未授权深渊工具"
            Shizuku.getVersion() < MIN_SERVER_VERSION ->
                "Shizuku 版本过旧（后台记录需 v13 及以上）"
            else -> null
        }
    } catch (e: RuntimeException) {
        "Shizuku 状态不可用（${describe(e)}）"
    }

    private fun args(): Shizuku.UserServiceArgs =
        Shizuku.UserServiceArgs(component)
            .daemon(false)
            .tag(ClipboardShellProtocol.SERVICE_TAG)
            .version(ClipboardShellProtocol.SERVICE_VERSION)
            .processNameSuffix(ClipboardShellProtocol.PROCESS_NAME_SUFFIX)
            .debuggable(false)

    /** 每次绑定一个独立连接对象，回调携带代次，过期回调不改动当前状态。 */
    private fun connectionFor(bindGeneration: Int): ServiceConnection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                handler.post {
                    if (bindGeneration == generation) onConnected(service)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                handler.post {
                    if (bindGeneration == generation) fail("后台服务连接已断开")
                }
            }

            override fun onBindingDied(name: ComponentName?) {
                handler.post {
                    if (bindGeneration == generation) fail("后台服务绑定已失效")
                }
            }

            override fun onNullBinding(name: ComponentName?) {
                handler.post {
                    if (bindGeneration == generation) fail("用户服务未返回通道")
                }
            }
        }

    private fun onConnected(service: IBinder?) {
        if (service == null) {
            fail("用户服务未返回通道")
            return
        }
        try {
            val death = IBinder.DeathRecipient {
                handler.post { fail("后台服务进程已退出") }
            }
            service.linkToDeath(death, 0)
            deathRecipient = death
            val messenger = Messenger(service)
            remote = messenger
            val start = Message.obtain(null, ClipboardShellProtocol.MSG_START).apply {
                replyTo = clientMessenger
            }
            messenger.send(start)
        } catch (e: RemoteException) {
            fail("后台服务握手失败：${describe(e)}")
        }
    }

    private fun handle(message: Message) {
        val data = message.data
        when (message.what) {
            ClipboardShellProtocol.MSG_READY -> {
                handler.removeCallbacks(startTimeout)
                _state.value = ClipboardChannelState.Running(uid = data.getInt(ClipboardShellProtocol.KEY_UID, -1))
            }

            ClipboardShellProtocol.MSG_CLIP -> {
                val text = data.getString(ClipboardShellProtocol.KEY_TEXT) ?: return
                listener?.onClip(
                    ClipboardClipEvent(
                        text = text,
                        truncated = data.getBoolean(ClipboardShellProtocol.KEY_TRUNCATED, false),
                        atEpochMs = data.getLong(ClipboardShellProtocol.KEY_AT, System.currentTimeMillis()),
                    ),
                )
            }

            ClipboardShellProtocol.MSG_ERROR -> {
                fail(data.getString(ClipboardShellProtocol.KEY_MESSAGE) ?: "后台服务报错")
            }

            else -> Unit
        }
    }

    /**
     * 失败收口：撤销超时、摘除远端引用、回收远端记录，并把人话原因同时落到
     * 状态与监听器（SHL-009 V2：失败必须上屏，不静默吞错）。
     */
    private fun fail(reason: String) {
        handler.removeCallbacks(startTimeout)
        detach()
        val cleanupFailure = unbindRemote()
        val finalReason = if (cleanupFailure == null) {
            reason
        } else {
            "$reason，且回收远端服务失败：$cleanupFailure"
        }
        _state.value = ClipboardChannelState.Failed(finalReason)
        listener?.onError(finalReason)
    }

    private fun requestRemoteExit() {
        val target = remote ?: return
        try {
            target.send(Message.obtain(null, ClipboardShellProtocol.MSG_STOP))
        } catch (e: RemoteException) {
            // 远端进程已不在：随后的 unbind(remove=true) 负责让服务端回收记录。
        }
    }

    /** 让服务端回收用户服务记录；返回 null 表示成功，否则为异常描述。 */
    private fun unbindRemote(): String? = try {
        Shizuku.unbindUserService(args(), null, true)
        null
    } catch (e: RuntimeException) {
        describe(e)
    }

    private fun detach() {
        deathRecipient?.let { recipient ->
            remote?.binder?.unlinkToDeath(recipient, 0)
        }
        deathRecipient = null
        remote = null
    }

    private fun describe(e: Throwable): String =
        "${e.javaClass.simpleName}: ${e.message ?: "无异常消息"}"

    companion object {
        /** 用户服务加载器（按类名反射实例化）自服务端 v13 起提供，更低版本不支持。 */
        const val MIN_SERVER_VERSION = 13

        /** 启动超时：app_process 冷启动 + 类加载通常在 1~2 秒内，15 秒仍未就绪按失败处理。 */
        const val START_TIMEOUT_MS = 15_000L

        private const val THREAD_NAME = "abyss-clipboard-channel"
    }
}
