package com.abyss.tools.ui.paging

/**
 * N-UI-004 P2 · 过渡壳会话注册表：单 Activity 进程内，安装器
 * [PagingShellInstaller.maybeInstall] 装配 / [PagingShellInstaller.detach]
 * 释放；ComposeTabFragment 的各 tab composition 经 [session] 取会话
 * （fail-closed：无会话不渲染）。
 *
 * 单实例假设与 [com.abyss.tools.ServiceRegistry] 同口径（手动 DI 单例
 * 纪律）；`release` 按**实例相等**清引用 —— 旋转 / 进程重建时新会话先装、
 * 旧 Activity 后释放的顺序不会误清新会话。
 */
object PagingShellRegistry {
    @Volatile
    private var sessionRef: PagingShellSession? = null

    val session: PagingShellSession? get() = sessionRef

    fun install(session: PagingShellSession) {
        sessionRef = session
    }

    fun release(session: PagingShellSession?) {
        if (sessionRef === session) sessionRef = null
    }
}
