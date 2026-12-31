package com.abyss.tools.core.shell

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 后台组件的门面入口：已装配取宿主门面，未装配或装配失效时回落 Shizuku 共享实例。 */
class ShellGatewayHubTest {

    @After
    fun tearDown() {
        ShellGatewayHub.reset()
    }

    @Test
    fun readinessFollowsHostDecisionAndResets() {
        val installed: ShellGateway = ShellGateway { Result.failure(UnsupportedOperationException("测试网关")) }
        var nexusReady = false
        ShellGatewayHub.install({ installed }, { nexusReady })
        // 纯 JVM 下 Shizuku 不可达：就绪与否只由宿主判定决定
        assertFalse(ShellGatewayHub.isReady())
        nexusReady = true
        assertTrue(ShellGatewayHub.isReady())
        assertSame(installed, ShellGatewayHub.gateway())
        ShellGatewayHub.reset()
        nexusReady = false
        assertFalse(ShellGatewayHub.isReady())
    }

    @Test
    fun installedFactoryIsReturned() {
        val installed: ShellGateway = ShellGateway { Result.failure(UnsupportedOperationException("测试网关")) }
        ShellGatewayHub.install { installed }
        assertSame(installed, ShellGatewayHub.gateway())
    }

    @Test
    fun latestInstallWins() {
        val first: ShellGateway = ShellGateway { Result.failure(UnsupportedOperationException("第一个")) }
        val second: ShellGateway = ShellGateway { Result.failure(UnsupportedOperationException("第二个")) }
        ShellGatewayHub.install { first }
        ShellGatewayHub.install { second }
        assertSame(second, ShellGatewayHub.gateway())
    }

    @Test
    fun fallsBackToSharedWhenNotInstalled() {
        assertSame(ShizukuShellGateway.shared, ShellGatewayHub.gateway())
    }

    @Test
    fun failingFactoryFallsBackInsteadOfThrowing() {
        ShellGatewayHub.install { throw IllegalStateException("宿主门面尚未就绪") }
        assertSame(ShizukuShellGateway.shared, ShellGatewayHub.gateway())
    }

    @Test
    fun resetRestoresUninstalledState() {
        ShellGatewayHub.install { ShellGateway { Result.failure(UnsupportedOperationException("测试网关")) } }
        ShellGatewayHub.reset()
        assertSame(ShizukuShellGateway.shared, ShellGatewayHub.gateway())
    }
}
