package com.abyss.tools.nexus

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 归墟执行通道的单次执行结果（契约实现位于 :core:linux-runtime）。
 *
 * Binder 单次事务有 1MB 共享缓冲上限，[stdout] / [stderr] 只带回开头一段；
 * 完整长度见 [stdoutLength] / [stderrLength]，其余部分由宿主经
 * `INexusRuntime.readExecOutput` 分片读取。长度以字符计（与 String 长度同口径）。
 */
@Parcelize
data class NexusExecResultData(
    /** 本次执行的记录号（分片读取输出时作为句柄；只对签发它的调用方 uid 有效）。 */
    val execId: String,
    val exitCode: Int,
    /** stdout 开头一段。 */
    val stdout: String,
    /** stderr 开头一段。 */
    val stderr: String,
    /** stdout 的完整长度（字符数；超过 [stdout] 长度的部分需分片读取）。 */
    val stdoutLength: Int,
    /** stderr 的完整长度（字符数）。 */
    val stderrLength: Int,
    /** 输出超过单流上限被截断。 */
    val truncated: Boolean,
    /** 硬超时触发：进程树已被强杀，exitCode 不可信。 */
    val timedOut: Boolean,
    /** 流放弃：进程结束后输出流未在有界时间内收尾，输出不完整。 */
    val streamAbandoned: Boolean,
) : Parcelable
