package com.abyss.tools.nexus

import android.os.IBinder
import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 经 Bundle 跨进程传递的 Binder 容器：常驻服务把 [INexusRuntime] 的 Binder 交给宿主时使用
 * （与 Shizuku 的 BinderContainer 同构）。Binder 只能作为 Parcelable 字段随 Bundle 传递，
 * 不能序列化成字节。
 */
@Parcelize
class NexusBinderContainer(val binder: IBinder) : Parcelable
