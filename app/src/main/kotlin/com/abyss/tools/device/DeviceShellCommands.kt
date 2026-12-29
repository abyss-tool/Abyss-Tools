package com.abyss.tools.device

/**
 * U8 · 设备探测命令面（N-DPR-001 FR-002/003/004/006）。
 *
 * **静态白名单纪律（SEC-003 / FR-006）**：三条**固定命令**、零参数拼接——命令面
 * 注入面为空（无 `requireSafeToken` 待防护对象）；本对象只暴露常量，不提供任何
 * 接受外部输入的命令构造函数。getprop 消费键为白名单枚举（解析后仅取白名单键，
 * 其余键即弃——零上传与最小驻留，FR-010）。
 */
object DeviceShellCommands {

    /** 全量属性 dump（解析后只消费 [PROP_KEYS] 白名单键）。 */
    const val GETPROP: String = "getprop"

    /** SELinux 状态（只读，FR-003：本规格只读不改，`setenforce` 出现即违规）。 */
    const val GETENFORCE: String = "getenforce"

    /** 内核版本（FR-004；`uname -r` / `/proc/version` 尾段同源）。 */
    const val UNAME_RELEASE: String = "uname -r"

    /**
     * getprop 消费键白名单（FR-006 静态枚举）：特权字段 + 通道一交叉核验键
     * （`ro.product.*` 与 `Build.*` 同源，交叉差异只入 `fieldNotes` 不改读数值）。
     */
    val PROP_KEYS: Set<String> = setOf(
        "ro.build.version.security_patch",
        "ro.boot.verifiedbootstate",
        "ro.boot.flash.locked",
        "ro.product.manufacturer",
        "ro.product.model",
        "ro.product.device",
        "ro.product.brand",
    )

    /** 单命令超时（读命令毫秒级完成，给足冷启动余量；fail-closed 不重试）。 */
    const val TIMEOUT_MS: Long = 10_000
}
