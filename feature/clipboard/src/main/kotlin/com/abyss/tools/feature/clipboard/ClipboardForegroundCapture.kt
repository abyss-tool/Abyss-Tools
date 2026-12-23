package com.abyss.tools.feature.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/**
 * 剪贴板条目里的纯文本（两档捕获共用）：按条目顺序取第一段文本。
 *
 * 诚实边界：图片 / 文件 URI 条目不在本功能范围，也不借 `coerceToText` 转换 ——
 * 那需要 ContentResolver，而 Shizuku 用户服务进程不是合法的应用进程，
 * ContentResolver 不可用。没有文本时返回 null，调用方不记录。
 */
internal fun ClipData?.plainTextOrNull(): String? {
    val clip = this ?: return null
    for (index in 0 until clip.itemCount) {
        val text = clip.getItemAt(index).text?.toString()
        if (!text.isNullOrEmpty()) return text
    }
    return null
}

/**
 * 前台捕获（零权限档）：页面可见期间，在应用进程内注册
 * `ClipboardManager.addPrimaryClipChangedListener`，页面不可见即注销。
 *
 * 诚实边界：Android 10 起普通应用只有拥有窗口焦点时才能读剪贴板，本档只在
 * 页面处于前台时有效；页面退到后台即停止，不冒充后台记录。只记录「监听
 * 注册之后」发生的变化，开启前已在剪贴板里的内容不回填。
 */
class ClipboardForegroundCapture(
    context: Context,
    private val onClip: (text: String) -> Unit,
    private val onError: (message: String) -> Unit,
) {

    private val clipboard =
        context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { readClip() }

    private var registered = false

    /** 开始监听（幂等）。系统服务不可用或注册被拒时如实上报。 */
    fun start() {
        if (registered) return
        val manager = clipboard ?: run {
            onError("剪贴板系统服务不可用")
            return
        }
        try {
            manager.addPrimaryClipChangedListener(listener)
            registered = true
        } catch (e: RuntimeException) {
            onError("前台监听启动失败：${describe(e)}")
        }
    }

    /** 停止监听（幂等）。 */
    fun stop() {
        if (!registered) return
        val manager = clipboard ?: return
        try {
            manager.removePrimaryClipChangedListener(listener)
        } catch (e: RuntimeException) {
            onError("前台监听注销失败：${describe(e)}")
        }
        registered = false
    }

    private fun readClip() {
        val manager = clipboard ?: return
        val clip = try {
            manager.primaryClip
        } catch (e: RuntimeException) {
            onError("读取剪贴板被拒绝：${describe(e)}")
            return
        }
        val text = clip.plainTextOrNull() ?: return
        onClip(text)
    }

    private fun describe(e: Throwable): String =
        "${e.javaClass.simpleName}: ${e.message ?: "无异常消息"}"
}
