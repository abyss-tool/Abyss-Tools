package com.abyss.tools.core.shell

import java.io.File

/**
 * F-5（P11-C）· su 路径定位——全仓**唯一**实现（PATH 枚举，只读探测）。
 *
 * 修复前存在两份独立实现各自演化（`:app` `RootBackendAssembly.locateSuPath`
 * 与 `RootShellGateway.locateSu`），同一设备两处可能给出不同结论（探测面
 * vs 执行面漂移）。本对象收敛为单实现：`:app` 探测装配与 `RootShellGateway`
 * 执行通道均消费此处（行为等价——两份原实现逐行同构）。
 *
 * 纪律：找不到返回 null——不猜测默认路径之外的位置；探测异常按「未找到」
 * 收敛（fail-closed）。
 */
object SuLocator {

    /**
     * PATH 枚举定位 su 二进制。
     *
     * @param pathEnv PATH 环境变量值（默认取 `System.getenv("PATH")`；
     *   注入口供测试与装配变体传入，语义不变：`:`/`;` 分隔的目录列表）。
     */
    fun locate(pathEnv: String? = System.getenv("PATH")): String? = runCatching { // 理由：文件系统探测异常按未找到处理（fail-closed 不猜可用）
        if (pathEnv == null) return null
        for (dir in pathEnv.split(File.pathSeparator)) {
            if (dir.isBlank()) continue
            val candidate = File(dir, "su")
            if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
        }
        null
    }.getOrNull() // 理由：探测异常的落点就是「未找到 su」这一事实
}
