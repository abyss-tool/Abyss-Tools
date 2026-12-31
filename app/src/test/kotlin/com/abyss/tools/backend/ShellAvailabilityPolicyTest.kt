package com.abyss.tools.backend

import com.abyss.tools.core.shell.ShizukuStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B 死锁② · Shell 可用性策略单测（FR-024 / D2-2 的 JVM 部分）：
 * 设备探测 shell 侧采集入口与归墟 daemon 解耦——「任一 shell 通道 S2∧S3」
 * 即可采集；授权成功 ≠ 通道就绪（不得因 S3 就宣称一切可用）。
 * CI 模拟器 UiAutomation shell 基线属 P11-F（真实通道验证——本处为策略语义）。
 */
class ShellAvailabilityPolicyTest {

    // ---- shellChannelReady：S2 ∧ S3 合取（binder 在线 ∧ 本 App 已授权）----

    @Test fun shellChannelReadyRequiresBothS2AndS3() {
        // S2 ✓ ∧ S3 ✓
        assertTrue(
            ShellAvailabilityPolicy.shellChannelReady(
                ShizukuStatus.Running(version = 11, authorized = true),
            ),
        )
        // S3 ✗（运行中未授权——授权成功前不得宣称通道可用）
        assertFalse(
            ShellAvailabilityPolicy.shellChannelReady(
                ShizukuStatus.Running(version = 11, authorized = false),
            ),
        )
        // S2 ✗（未运行——NotRunning 覆盖未装 / 未启动）
        assertFalse(ShellAvailabilityPolicy.shellChannelReady(ShizukuStatus.NotRunning))
    }

    // ---- collectionReady：daemon 就绪 或 任一 shell 通道（解耦语义）----

    @Test fun daemonAloneIsSufficient() {
        // 归墟 daemon 就绪（现役语义保留——daemon 是通道之一而非唯一代理）
        assertTrue(ShellAvailabilityPolicy.collectionReady(daemonReady = true, anyShellChannelReady = false))
    }

    @Test fun shellChannelAloneIsSufficient() {
        // D2-2 核心断言：Shizuku 已授权设备（无归墟 daemon）shell 侧读数可采集
        assertTrue(ShellAvailabilityPolicy.collectionReady(daemonReady = false, anyShellChannelReady = true))
    }

    @Test fun neitherChannelIsNotCollectable() {
        // 两路都没有 → 如实不可采集（fail-closed——不猜测）
        assertFalse(ShellAvailabilityPolicy.collectionReady(daemonReady = false, anyShellChannelReady = false))
    }

    @Test fun bothChannelsIsCollectable() {
        assertTrue(ShellAvailabilityPolicy.collectionReady(daemonReady = true, anyShellChannelReady = true))
    }

    // ---- 状态对象映射（Running 携带 uid 线索——展示 hint 不参与判定）----

    @Test fun serverUidHintDoesNotAffectReadiness() {
        // root 服务端（serverUid=0）：S2∧S3 判定不变——身份以 S4 断言为准（红线 3）
        assertTrue(
            ShellAvailabilityPolicy.shellChannelReady(
                ShizukuStatus.Running(version = 11, authorized = true, serverUid = 0),
            ),
        )
    }
}
