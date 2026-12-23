package com.abyss.tools.core.shell

import kotlinx.coroutines.flow.StateFlow

/**
 * 剪贴板后台捕获通道（N-CLP-001）—— 页面与协调器只认这一份接口。
 *
 * 纪律（AGENTS.md 模块纪律 5）：本文件**不含任何 Shizuku 类型**，Shizuku API
 * 调用只出现在实现类 [ShizukuClipboardGateway]。真实实现经 Shizuku 用户服务
 * （UserService）在 shell / root uid 的独立进程里注册剪贴板监听，文本经
 * Messenger（Handler + Message，Bundle 传字符串）推回应用进程 —— 不新增
 * AIDL 文件（N-LANG-001 §3.1 唯一白名单目录之外不落契约）。
 *
 * 为什么需要用户服务：Android 10 起普通应用只有在前台有焦点时才能读剪贴板，
 * 而 AOSP `ClipboardService.clipboardAccessAllowed` 的首项豁免是
 * `READ_CLIPBOARD_IN_BACKGROUND`，shell 包（uid 2000）持有该权限。用户服务
 * 进程由 Shizuku 服务端用 app_process 拉起，继承 shell / root uid。
 */
interface ClipboardShellGateway {

    /** 通道运行态（进程内单例，StateFlow 去重扇出）。 */
    val state: StateFlow<ClipboardChannelState>

    /**
     * 启动后台捕获。幂等：已在启动 / 运行中则忽略。Shizuku 未运行 / 未授权 /
     * 版本过旧时不抛异常，状态落到 [ClipboardChannelState.Unavailable]。
     * 回调在网关工作线程执行，实现方不得阻塞。
     */
    fun start(listener: ClipboardChannelListener)

    /** 停止后台捕获并回收远端进程（幂等）。 */
    fun stop()
}

/**
 * 后台捕获通道的运行态（不含 Shizuku 类型，页面只消费这一份）。
 *
 * 降级语义：[Unavailable] 与 [Failed] 都带人话原因，页面据此如实横幅并
 * 退回前台捕获 —— 绝不把「后台记录」显示成可用。
 */
sealed interface ClipboardChannelState {
    /** 尚未启动，或已正常停止。 */
    data object Idle : ClipboardChannelState

    /** 已发起绑定，等待远端服务就绪。 */
    data object Starting : ClipboardChannelState

    /** 远端服务已就绪；[uid] 为远端进程实际 uid（2000 = shell，0 = root）。 */
    data class Running(val uid: Int) : ClipboardChannelState

    /** 前置条件不满足（Shizuku 未运行 / 未授权 / 版本过旧），本次不发起绑定。 */
    data class Unavailable(val reason: String) : ClipboardChannelState

    /** 已发起但失败（绑定异常 / 启动超时 / 远端断开 / 远端报错）。 */
    data class Failed(val reason: String) : ClipboardChannelState
}

/** 远端推回的一条剪贴板事件。[truncated] = 文本超过单条上限被截断（如实标注）。 */
data class ClipboardClipEvent(
    val text: String,
    val truncated: Boolean,
    val atEpochMs: Long,
)

/** 远端事件出口：[onClip] 在工作线程回调；[onError] 为不可恢复的远端错误。 */
interface ClipboardChannelListener {
    fun onClip(event: ClipboardClipEvent)

    fun onError(message: String)
}

/**
 * 应用进程 ↔ 用户服务进程的 Messenger 协议（两端共用同一份常量）。
 *
 * 为什么放 core:shell：用户服务类（:feature:clipboard）与客户端网关
 * （本模块）都必须引用同一组 what 码与 Bundle 键，而 feature 依赖 core、
 * 反向不成立。全部是纯常量，零 Android 依赖，可单测。
 */
object ClipboardShellProtocol {

    /** 用户服务稳定标识（R8 改类名也不影响「同一服务」判定）。 */
    const val SERVICE_TAG = "abyss-clipboard-watch"

    /** 协议版本：Messenger 消息或 Bundle 键变更时递增，服务端据此重建远端进程。 */
    const val SERVICE_VERSION = 1

    /** 远端进程名后缀，最终进程名 = 应用包名 + 该后缀。 */
    const val PROCESS_NAME_SUFFIX = "clipboard_watch"

    /**
     * 用户服务 Binder 的接口描述符。Shizuku 服务端下发销毁事务前会调用
     * `getInterfaceDescriptor()` 写接口令牌，基类默认返回 null，这里给稳定值。
     */
    const val INTERFACE_DESCRIPTOR = "com.abyss.tools.core.shell.clipboard"

    /**
     * Shizuku 用户服务约定的「销毁」事务码：unbind 时服务端向用户服务 Binder
     * 下发该事务，用户服务应清理并退出进程（否则进程不会被自动回收）。
     */
    const val TRANSACTION_DESTROY = 16777115

    /** 应用进程 → 用户服务：开始监听，replyTo 为应用侧 Messenger。 */
    const val MSG_START = 1

    /** 应用进程 → 用户服务：停止监听并退出远端进程。 */
    const val MSG_STOP = 2

    /** 用户服务 → 应用进程：监听已就绪，uid = 远端进程 uid。 */
    const val MSG_READY = 3

    /** 用户服务 → 应用进程：剪贴板出现新文本（text / truncated / at）。 */
    const val MSG_CLIP = 4

    /** 用户服务 → 应用进程：远端出错（message），此后监听不再可用。 */
    const val MSG_ERROR = 5

    const val KEY_TEXT = "text"
    const val KEY_TRUNCATED = "truncated"
    const val KEY_AT = "at"
    const val KEY_UID = "uid"
    const val KEY_MESSAGE = "message"
}
