package com.abyss.tools.feature.clipboard

import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import com.abyss.tools.core.shell.ClipboardShellProtocol
import com.abyss.tools.core.shell.ShizukuUserService
import kotlin.system.exitProcess

/**
 * 剪贴板用户服务（N-CLP-001 后台捕获档）。
 *
 * 运行形态：Shizuku 服务端用 app_process 拉起独立进程（继承 shell / root uid），
 * 按类名反射实例化本类（优先 `(Context)` 构造），再把本对象作为 Binder 交给
 * 应用进程。本类不是 `android.app.Service`，清单里没有对应组件，也不涉及
 * 前台服务与任何新权限。
 *
 * 协议：见 [ClipboardShellProtocol]（Messenger，Bundle 传字符串）。全部状态只在
 * 本进程主线程上读写（Shizuku 加载器已 prepareMainLooper，剪贴板监听回调也走
 * 主线程）。
 *
 * 豁免口径（源码实证，AOSP `ClipboardService.clipboardAccessAllowed`）：首项豁免是
 * `READ_CLIPBOARD_IN_BACKGROUND`，该权限由 **shell 包**（`com.android.shell`，
 * uid 2000）声明并持有，判定用的是调用方上报的**包名**。Shizuku 传入的 Context
 * 报的是应用自身包名，拿它去读会按普通应用的焦点规则被拒（Android 13 起还会因
 * 「包名不属于该 uid」直接抛 SecurityException）。所以剪贴板服务一律从 shell 包
 * 上下文获取（与 scrcpy 的 FakeContext 同构）—— 本进程确实就是 uid 2000，
 * 以 shell 包身份调用是如实上报，不是冒领。
 */
class ClipboardUserService(private val context: Context) : ShizukuUserService() {

    private var client: Messenger? = null
    private var clipboard: ClipboardManager? = null
    private var listening = false

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { pushClip() }

    override fun handleMessage(message: Message) {
        when (message.what) {
            ClipboardShellProtocol.MSG_START -> {
                client = message.replyTo
                try {
                    ensureListening()
                    send(ClipboardShellProtocol.MSG_READY) {
                        putInt(ClipboardShellProtocol.KEY_UID, Process.myUid())
                    }
                } catch (e: Exception) {
                    sendError("剪贴板监听启动失败：${describe(e)}")
                }
            }

            ClipboardShellProtocol.MSG_STOP -> exit()

            else -> Unit
        }
    }

    override fun onDestroy() {
        stopListening()
    }

    private fun ensureListening() {
        if (listening) return
        val shellContext = try {
            context.createPackageContext(SHELL_PACKAGE, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            throw IllegalStateException("系统缺少 shell 包（$SHELL_PACKAGE）")
        }
        val manager = shellContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: throw IllegalStateException("剪贴板系统服务不可用")
        manager.addPrimaryClipChangedListener(clipListener)
        clipboard = manager
        listening = true
    }

    /** 剪贴板变化回调（主线程）：只推送纯文本，超长内容截断并如实标注。 */
    private fun pushClip() {
        val manager = clipboard ?: return
        val clip = try {
            manager.primaryClip
        } catch (e: Exception) {
            sendError("读取剪贴板被拒绝：${describe(e)}")
            return
        }
        val text = clip.plainTextOrNull() ?: return
        val packed = ClipboardText.truncate(text)
        send(ClipboardShellProtocol.MSG_CLIP) {
            putString(ClipboardShellProtocol.KEY_TEXT, packed.text)
            putBoolean(ClipboardShellProtocol.KEY_TRUNCATED, packed.truncated)
            putLong(ClipboardShellProtocol.KEY_AT, System.currentTimeMillis())
        }
    }

    private fun sendError(message: String) {
        send(ClipboardShellProtocol.MSG_ERROR) {
            putString(ClipboardShellProtocol.KEY_MESSAGE, message)
        }
    }

    private fun send(what: Int, fill: Bundle.() -> Unit) {
        val target = client ?: return
        val message = Message.obtain(null, what).apply {
            data = Bundle().apply(fill)
        }
        try {
            target.send(message)
        } catch (e: RemoteException) {
            // 应用进程已不在：停止监听并退出，进程回收不等服务端下发销毁事务。
            exit()
        }
    }

    private fun stopListening() {
        if (listening) {
            val manager = clipboard
            if (manager != null) {
                try {
                    manager.removePrimaryClipChangedListener(clipListener)
                } catch (e: RuntimeException) {
                    // 进程即将退出，注销失败没有可观测后果。
                }
            }
            clipboard = null
            listening = false
        }
        client = null
    }

    private fun exit() {
        stopListening()
        exitProcess(0)
    }

    private fun describe(e: Throwable): String =
        "${e.javaClass.simpleName}: ${e.message ?: "无异常消息"}"

    private companion object {
        /** shell 包：持有 READ_CLIPBOARD_IN_BACKGROUND 的包名（uid 2000）。 */
        const val SHELL_PACKAGE = "com.android.shell"
    }
}
