package com.abyss.tools.core.shell

/**
 * 后台组件取 shell 门面的唯一入口（ADR-024）。
 *
 * feature 模块不能反向依赖 :app，广播接收器 / 前台服务拿不到 ServiceRegistry。
 * 过渡期这些组件直接取 [ShizukuShellGateway]，绕开了「内置优先」的归墟门面：
 * 归墟常驻服务就绪时，后台命令仍然只能走 Shizuku。
 *
 * 宿主在 Application 启动时把归墟门面装进来（[install]），后台组件一律经
 * [gateway] 取用 —— 与功能页拿到的是同一份「内置优先」门面：归墟就绪时命令在
 * 常驻服务内执行，与 Shizuku 无关；未就绪才回落 Shizuku 兼容通道。
 *
 * 未装配（宿主尚未走到装配点、纯 JVM 单测）时回落到 Shizuku 共享实例，语义与
 * 收编前一致 —— 回落只是兼容通道，不是放行捷径：取权仍由门面内部的
 * PrivilegeClient 判定。
 */
object ShellGatewayHub {

    @Volatile
    private var factory: (() -> ShellGateway)? = null

    /** 宿主装配门面工厂；重复调用以最后一次为准。 */
    fun install(factory: () -> ShellGateway) {
        this.factory = factory
    }

    /** 当前后台门面：已装配取宿主门面，否则回落 Shizuku 共享实例。 */
    fun gateway(): ShellGateway =
        runCatching { factory?.invoke() }.getOrNull() // 理由：宿主门面工厂抛出（宿主尚未走到装配点）时回落 Shizuku 共享实例，这是兼容通道而非放行捷径
            ?: ShizukuShellGateway.shared

    /** 测试用：恢复未装配状态。 */
    fun reset() {
        factory = null
    }
}
