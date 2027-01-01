package com.abyss.tools.core.shell.agent

/**
 * 代理工具桥（ADR-026）：把深渊工具的能力以「工具目录」的形式暴露给设备上的代理
 * （Android AppFunctions / Android MCP、经 adb 的电脑代理等）。
 *
 * 纪律：
 *  - 每个工具都映射到 [com.abyss.tools.core.shell] 里**已经存在并经审计**的命令工厂，
 *    这里不新造任何 shell 命令；参数一律先过安全门禁（包名 / 数字 / 枚举 / 受限键名）。
 *  - 风险分级：[AgentRisk.READ_ONLY] 可直接执行；[AgentRisk.PRIVILEGED] 需要特权通道
 *    （内置特权或 Shizuku）；[AgentRisk.CONFIRMATION_REQUIRED] 一律拒绝并在输出里指明
 *    「须在深渊工具内由用户确认」—— 代理不得代替用户做破坏性决定。
 *  - 输出如实：命令退出码、标准输出尾部、失败原因都原样返回（截断有标注），不编造结果。
 */
enum class AgentRisk {
    /** 只读探测：不需要特权通道也能执行的命令，或需要通道但零副作用。 */
    READ_ONLY,

    /** 改变系统状态，需要特权通道；仍只做工具页里已有的动作。 */
    PRIVILEGED,

    /** 破坏性或任意命令面：代理不得执行，须由用户在应用内确认。 */
    CONFIRMATION_REQUIRED,
}

/** 一个工具参数的描述（代理据此填参）。 */
data class AgentParam(
    val name: String,
    val description: String,
    val required: Boolean = true,
)

/** 代理可调用的工具（描述 + 命令编排）。 */
data class AgentTool(
    val id: String,
    val name: String,
    val description: String,
    val params: List<AgentParam>,
    val risk: AgentRisk,
)

/** 工具执行结果（人话 + 原始输出尾部）。 */
data class AgentToolResult(
    val ok: Boolean,
    /** 一句话结论。 */
    val summary: String,
    /** 命令的真实输出尾部（截断有标注）。 */
    val output: String,
) {
    companion object {
        /** 返回给代理的输出上限（字符）。 */
        const val OUTPUT_LIMIT = 8_000

        fun refused(summary: String): AgentToolResult = AgentToolResult(ok = false, summary = summary, output = "")
    }
}
