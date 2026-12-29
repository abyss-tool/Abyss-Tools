package com.abyss.tools.core.linuxruntime

import com.abyss.plugin.linux.runtime.PtyHandleData
import com.abyss.plugin.linux.runtime.SessionGrantData
import com.abyss.tools.core.plugin.GrantScope
import com.abyss.tools.core.plugin.SessionGrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * U10 · 宿主纯模型 ↔ 契约 Parcelable 映射边界测试（N-ENG-012 补测试批次，
 * 审查 R-03 建议升 S1 的 P0 契约模块）。
 *
 * 守卫对象：`SessionGrant.toContract()` 的字段一一对应与「宿主内部字段不外泄」。
 * 契约镜像（SessionGrantData）逐字对齐插件仓 ParcelableContracts —— 增删字段
 * 或错位映射都是跨进程数据错位 / 契约漂移，本测试即红（契约类型面只有 8 个
 * 属性；宿主侧 scope / requesterId / nexusGrant 不在镜像内，新增镜像字段需
 * 过插件仓契约同步评审）。
 */
class LinuxRuntimeContractTest {

    private fun grant() = SessionGrant(
        callerPackage = "com.abyss.plugin.appbuilder",
        callerSignerSha256 = "AA".repeat(32),
        capability = "linux-runtime-v1",
        sessionId = "session-1",
        nonce = "nonce-1",
        issuedAtEpochMs = 1_000L,
        expiryEpochMs = 60_000L,
        hostSignature = "sig",
        // 宿主内部字段（v2 / ADR-020 D-4）：只留宿主内存，不进 Parcelable
        scope = GrantScope.INTERNAL,
        requesterId = "internal:terminal",
        nexusGrantId = null,
    )

    @Test
    fun `toContract 八字段一一对应（跨进程镜像逐字对齐）`() {
        val data = grant().toContract()
        assertEquals("com.abyss.plugin.appbuilder", data.callerPackage)
        assertEquals("AA".repeat(32), data.callerSignerSha256)
        assertEquals("linux-runtime-v1", data.capability)
        assertEquals("session-1", data.sessionId)
        assertEquals("nonce-1", data.nonce)
        assertEquals(1_000L, data.issuedAtEpochMs)
        assertEquals(60_000L, data.expiryEpochMs)
        assertEquals("sig", data.hostSignature)
    }

    @Test
    fun `映射确定性 —— 同一 grant 两次映射结果相等（无隐式随机位）`() {
        val a = grant().toContract()
        val b = grant().toContract()
        assertEquals(a, b)
        // 与手写镜像构造也相等：字段顺序 / 默认值无隐藏差异
        assertEquals(
            SessionGrantData(
                callerPackage = "com.abyss.plugin.appbuilder",
                callerSignerSha256 = "AA".repeat(32),
                capability = "linux-runtime-v1",
                sessionId = "session-1",
                nonce = "nonce-1",
                issuedAtEpochMs = 1_000L,
                expiryEpochMs = 60_000L,
                hostSignature = "sig",
            ),
            a,
        )
    }

    @Test
    fun `PtyHandleData v2 形状 —— masterPfd 可空默认 null，fd 恒占位`() {
        val handle = PtyHandleData(ptyId = "pty-1", cols = 80, rows = 24, fd = -1)
        // v2 修订（ILinuxSession.openPtyFd 契约注释）：fd 字段保留但恒 -1，
        // 实际描述符经 masterPfd 传递 —— 默认形态即占位语义。
        assertNull(handle.masterPfd)
        assertEquals(-1, handle.fd)
        val withPfd = handle.copy(fd = -1)
        assertFalse(withPfd.fd != -1)
    }
}
