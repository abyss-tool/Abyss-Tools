package com.abyss.tools.core.privilege

/**
 * 归墟能力位（N-NXS-002 §4.2）。
 *
 * 序号是 DC-021 的 ABI：只增不改、不复用。`PERSISTENT_SESSION` 默认不授予
 * （Q-25：未真机实测的 follow-startup / persistent 不得声明）。
 */
enum class NexusCapability(val code: Int) {
    /** 远端 binder 调用（Shizuku 兼容家族的基线能力）。 */
    REMOTE_BINDER(0),

    /** user service（服务端进程内自定义 Binder 服务）。 */
    USER_SERVICE(1),

    /** 远端新进程执行（通道即 ShellGateway）。 */
    NEW_PROCESS(2),

    /** 沙箱内 Hook（受 N-NXS-004 作用域硬约束）。 */
    HOOK_SANDBOX(3),

    /** 常驻会话（默认不授予，须真机实测后才允许声明）。 */
    PERSISTENT_SESSION(4),
    ;

    companion object {
        /** 序号 → 能力；未知序号返回 null（fail-closed，不猜测）。 */
        fun fromCode(code: Int): NexusCapability? = entries.firstOrNull { it.code == code }

        /**
         * 序号数组 → 能力集合；任一越界或为空即返回 null（DC-021 fail-closed）。
         */
        fun fromCodes(codes: IntArray): Set<NexusCapability>? {
            if (codes.isEmpty()) return null
            val out = linkedSetOf<NexusCapability>()
            for (code in codes) {
                val cap = fromCode(code) ?: return null
                out += cap
            }
            return out
        }

        fun codesOf(caps: Set<NexusCapability>): IntArray =
            caps.sortedBy { it.code }.map { it.code }.toIntArray()
    }
}
