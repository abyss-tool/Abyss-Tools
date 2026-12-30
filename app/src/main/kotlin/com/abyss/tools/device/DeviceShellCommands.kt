package com.abyss.tools.device

/**
 * U8 / P9 · 设备探测命令面（N-DPR-001 FR-002/003/004/006；0.5 扩展）。
 *
 * **静态白名单纪律（SEC-003 / FR-006）**：六条**固定命令**、零参数拼接——命令面
 * 注入面为空（无 `requireSafeToken` 待防护对象）；本对象只暴露常量，不提供任何
 * 接受外部输入的命令构造函数。getprop 消费键为白名单枚举（解析后仅取白名单键，
 * 其余键即弃——零上传与最小驻留，FR-010）。
 *
 * 0.5 新增三条只读命令：`cat /proc/cpuinfo`（本地读取受限时兜底）、`which su`
 * （PATH 枚举未命中时兜底）、`id`（Shell 通道身份展示）。禁读清单（FR-006 0.5）：
 * 序列号、IMEI、ANDROID_ID、账户、位置、应用列表（root 管理器四包存在性除外）。
 */
object DeviceShellCommands {

    /** 全量属性 dump（解析后只消费 [PROP_KEYS] 白名单键）。 */
    const val GETPROP: String = "getprop"

    /** SELinux 状态（只读，FR-003：本规格只读不改，`setenforce` 出现即违规）。 */
    const val GETENFORCE: String = "getenforce"

    /** 内核版本（FR-004；`uname -r` / `/proc/version` 尾段同源）。 */
    const val UNAME_RELEASE: String = "uname -r"

    /** CPU 信息（FR-013；本地 `/proc/cpuinfo` 受限时经特权通道兜底）。 */
    const val CAT_CPUINFO: String = "cat /proc/cpuinfo"

    /** su 二进制存在性兜底（FR-015；本地 PATH 枚举未命中时——只是存在性线索）。 */
    const val WHICH_SU: String = "which su"

    /** Shell 通道进程身份（FR-015；只读，用于展示 uid / SELinux 上下文）。 */
    const val ID: String = "id"

    /**
     * getprop 消费键白名单（FR-006 静态枚举）：特权字段 + 通道一交叉核验键
     * （`ro.product.*` 与 `Build.*` 同源，交叉差异只入 `fieldNotes` 不改读数值）
     * + P9 的 SoC / 启动环境 / 调试属性 / 构建属性 / Treble 维度。
     */
    val PROP_KEYS: Set<String> = setOf(
        // —— 既有 7 键（P2-A / P3）——
        "ro.build.version.security_patch",
        "ro.boot.verifiedbootstate",
        "ro.boot.flash.locked",
        "ro.product.manufacturer",
        "ro.product.model",
        "ro.product.device",
        "ro.product.brand",
        // —— SoC 维度 ——
        "ro.soc.manufacturer",
        "ro.soc.model",
        "ro.hardware",
        "ro.board.platform",
        "ro.product.board",
        "ro.chipname",
        // —— 启动环境 / 调试属性 ——
        "ro.boot.vbmeta.device_state",
        "ro.boot.veritymode",
        "ro.debuggable",
        "ro.secure",
        "ro.adb.secure",
        "ro.kernel.qemu",
        // —— 构建属性 ——
        "ro.build.type",
        "ro.build.tags",
        "ro.build.version.incremental",
        "ro.build.display.id",
        "ro.build.version.codename",
        "ro.build.version.base_os",
        // —— 系统特征 ——
        "ro.treble.enabled",
        "ro.product.cpu.abilist",
    )

    /** 单命令超时（读命令毫秒级完成，给足冷启动余量；fail-closed 不重试）。 */
    const val TIMEOUT_MS: Long = 10_000
}
