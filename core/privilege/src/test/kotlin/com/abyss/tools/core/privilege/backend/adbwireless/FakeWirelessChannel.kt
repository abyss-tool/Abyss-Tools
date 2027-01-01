package com.abyss.tools.core.privilege.backend.adbwireless

import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome

/** 无线调试通道的测试替身：按脚本返回配对 / shell 结果，并记录连接地址。 */
class FakeWirelessChannel(
    var keyPresent: Boolean = false,
    var pairFailure: String? = null,
    var shellFailure: String? = null,
    var shellExitCode: Int = 0,
    var shellStdout: String = "uid=2000(shell) gid=2000(shell) groups=2000(shell)",
) : AdbWirelessBackend.WirelessChannelAccess {

    var endpoint: Pair<String, Int>? = null
    val pairCalls = mutableListOf<Triple<String, Int, String>>()
    val shellCommands = mutableListOf<String>()

    override fun snapshot() = AdbWirelessBackend.WirelessChannelSnapshot(
        pairedKeyPresent = keyPresent,
        connected = endpoint != null,
        endpoint = endpoint?.let { "${it.first}:${it.second}" },
    )

    override suspend fun pair(host: String, port: Int, code: String): Result<Unit> {
        pairCalls += Triple(host, port, code)
        pairFailure?.let { return Result.failure(IllegalStateException(it)) }
        keyPresent = true
        return Result.success(Unit)
    }

    override suspend fun connect(host: String, port: Int): Result<Unit> {
        if (!keyPresent) return Result.failure(IllegalStateException("尚未配对"))
        val probe = execAssertion(AdbWirelessBackend.ASSERTION_COMMAND, 1_000)
        probe.getOrElse { return Result.failure(it) }
        if (!probe.getOrThrow().exitZero) return Result.failure(IllegalStateException("id 读回退出码非零"))
        endpoint = host to port
        return Result.success(Unit)
    }

    override suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome> {
        shellCommands += command
        shellFailure?.let { return Result.failure(IllegalStateException(it)) }
        return Result.success(ChannelOutcome(shellExitCode, shellStdout, "", timedOut = false, truncated = false))
    }

    override fun disconnect(): Result<Unit> {
        endpoint = null
        return Result.success(Unit)
    }

    override fun forgetPairing(): Result<Unit> {
        endpoint = null
        keyPresent = false
        return Result.success(Unit)
    }
}
