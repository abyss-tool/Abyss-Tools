package com.abyss.tools.core.plugin

import com.abyss.tools.plugin.api.ExtensionDeclaration
import com.abyss.tools.plugin.api.ExtensionPointType

/**
 * 扩展点注册表（Abyss Substratum M0 · N-SUB-001 FR-002 / FR-003 / FR-015 —— 纯 JVM，零 Android 依赖）。
 *
 * 输入：各插件在签名索引里声明的 `extensions[]` + 插件自身的安装 / 可信状态 + 当前能力环境；
 * 输出：按槽位仲裁后的扩展点清单。宿主 UI **只消费这份清单**，不硬编码任何工具页。
 *
 * 仲裁纪律（全部 fail-closed，禁止隐藏失败）：
 *  1. 来源不可信（签名不符 / 未通过发布者指纹）→ **不注册**（[Arbitration.rejected]，`E_SIGNATURE_MISMATCH`）；
 *  2. 类型不在白名单 / 槽位不合法 / id 重复 → 不注册（`X_EXT_TYPE_UNKNOWN` / `X_EXT_SLOT_DENIED` / `X_EXT_DUPLICATE_ID`）；
 *  3. 宿主 API 不足 → 注册但不可用（`X_EXT_HOST_API_TOO_LOW`）；
 *  4. 所需能力 / 特性不满足 → **显示但标不可用并给出原因**（`X_EXT_UNAVAILABLE`，N-PLG-003 FR-002）；
 *  5. 槽位超出上限 → 按 rank 截断（`X_EXT_SLOT_FULL`），防刷屏。
 *
 * 结果只依赖输入（纯函数式），同一份输入永远得到同一份输出，便于单测与诊断导出。
 */
class ExtensionRegistry(
    private val slots: List<SlotRule> = SlotRule.DEFAULT,
) {

    enum class Status {
        /** 可用：宿主渲染入口，点击后经 `ACTION_EXTENSION_OPEN` 拉起。 */
        AVAILABLE,

        /** 已注册但当前不可用：显示并给出人话原因（禁止隐藏失败）。 */
        UNAVAILABLE,
    }

    /** 扩展点提供方的事实状态（由宿主在发现时填充，不采信插件自报）。 */
    data class Provider(
        val pluginId: String,
        val packageName: String? = null,
        val installed: Boolean = false,
        /** 来源可信：APK 签名命中组织发布者指纹（不可信的声明一律不注册）。 */
        val trusted: Boolean = false,
    )

    /** 槽位规则：接受哪些类型、最多容纳多少个扩展点。 */
    data class SlotRule(
        val id: String,
        val accepts: Set<ExtensionPointType>,
        val maxEntries: Int,
    ) {
        init {
            require(id.isNotBlank()) { "slot.id 不得为空" }
            require(accepts.isNotEmpty()) { "slot[$id].accepts 不得为空" }
            require(maxEntries >= 1) { "slot[$id].maxEntries 应 ≥1 → $maxEntries" }
        }

        companion object {
            /** 宿主默认槽位表（新增槽位须走 ADR；每类扩展点至少有一个可落座槽位）。 */
            val DEFAULT: List<SlotRule> = listOf(
                SlotRule(SLOT_NAV, setOf(ExtensionPointType.NAV_ENTRY), maxEntries = 8),
                SlotRule(
                    SLOT_WORKSPACE,
                    setOf(ExtensionPointType.WORKSPACE_PANEL, ExtensionPointType.DISPLAY_BRIDGE),
                    maxEntries = 12,
                ),
                SlotRule(
                    SLOT_PANEL,
                    setOf(ExtensionPointType.WORKSPACE_PANEL, ExtensionPointType.FILE_SYSTEM, ExtensionPointType.SNAPSHOT_STORE),
                    maxEntries = 12,
                ),
                SlotRule(SLOT_TERMINAL, setOf(ExtensionPointType.TERMINAL_BACKEND), maxEntries = 4),
                SlotRule(
                    SLOT_SETTINGS,
                    setOf(ExtensionPointType.SETTINGS_SECTION, ExtensionPointType.THEME_CONTRIB),
                    maxEntries = 16,
                ),
                SlotRule(
                    SLOT_SERVICE,
                    setOf(ExtensionPointType.PORT_FORWARDER, ExtensionPointType.TASK_STEP),
                    maxEntries = 32,
                ),
            )

            const val SLOT_NAV: String = "nav"
            const val SLOT_WORKSPACE: String = "workspace"
            const val SLOT_PANEL: String = "panel"
            const val SLOT_TERMINAL: String = "terminal"
            const val SLOT_SETTINGS: String = "settings"

            /** 非界面扩展点（端口转发 / 蓝图步骤）专用槽位：它们没有界面，不该伪装成界面槽位。 */
            const val SLOT_SERVICE: String = "service"
        }
    }

    /** 仲裁时宿主侧的能力环境。 */
    data class Environment(
        val hostApi: Int,
        /** 当前可用的执行域特性（如 PRoot 域的 EXEC / PTY / FILE_IO / PKG_INSTALL）。 */
        val availableFeatures: Set<String> = emptySet(),
        /** 已安装插件提供的能力 id（如 `linux-runtime-v1`）。 */
        val availableCapabilities: Set<String> = emptySet(),
    )

    data class Bound(
        val provider: Provider,
        val declaration: ExtensionDeclaration,
        val slot: String,
        val status: Status,
        /** 不可用原因码（DC-102 / X_* 表内值）；可用时为 null。 */
        val code: String? = null,
        /** 人话原因（UI 直出，不含错误码原文）。 */
        val reason: String = "",
    )

    data class Arbitration(
        /** 可用的扩展点（按槽位表顺序 → rank → id 稳定排序）。 */
        val available: List<Bound>,
        /** 已注册但不可用的扩展点（显示并给出原因）。 */
        val unavailable: List<Bound>,
        /** 不予注册的声明（来源不可信 / 类型 / 槽位 / 重复 id），只进诊断导出。 */
        val rejected: List<Bound>,
    ) {
        val all: List<Bound> get() = available + unavailable + rejected

        fun inSlot(slot: String): List<Bound> = all.filter { it.slot == slot }

        fun availableIn(slot: String): List<Bound> = available.filter { it.slot == slot }
    }

    fun arbitrate(declarations: List<Pair<Provider, ExtensionDeclaration>>, environment: Environment): Arbitration {
        val slotById = slots.associateBy { it.id }
        val registered = mutableListOf<Bound>()
        val rejected = mutableListOf<Bound>()
        val seenIds = HashSet<String>()

        // 先按 (rank, id) 排序：重复 id 保留权重最高的一条，槽位超限截断也用同一顺序。
        val ordered = declarations.sortedWith(compareBy({ it.second.rank }, { it.second.id }))
        for ((provider, declaration) in ordered) {
            val type = declaration.resolvedType
            val slot = slotById[declaration.slot]
            when {
                !provider.trusted -> rejected += bound(provider, declaration, Status.UNAVAILABLE, "E_SIGNATURE_MISMATCH",
                    "插件来源不可信（签名与发布者指纹不符），其扩展声明不予注册")
                declaration.id.isBlank() || declaration.provides.isBlank() -> rejected += bound(provider, declaration, Status.UNAVAILABLE, "X_EXT_TYPE_UNKNOWN",
                    "扩展声明缺少 id 或 provides，不予注册")
                !seenIds.add(declaration.id) -> rejected += bound(provider, declaration, Status.UNAVAILABLE, "X_EXT_DUPLICATE_ID",
                    "扩展点标识 ${declaration.id} 重复，已保留排序更靠前的一条")
                type == null -> rejected += bound(provider, declaration, Status.UNAVAILABLE, "X_EXT_TYPE_UNKNOWN",
                    "扩展点类型 ${declaration.type} 未登记（新增类型须经 ADR 评审），不予注册")
                slot == null || !slot.accepts.contains(type) -> rejected += bound(provider, declaration, Status.UNAVAILABLE, "X_EXT_SLOT_DENIED",
                    "扩展点 ${declaration.id} 的目标槽位 ${declaration.slot} 不在白名单内，不予注册")
                else -> registered += bound(provider, declaration, Status.AVAILABLE, null, "")
            }
        }

        val available = mutableListOf<Bound>()
        val unavailable = mutableListOf<Bound>()
        val perSlot = HashMap<String, Int>()
        for (entry in registered) {
            val declaration = entry.declaration
            val gate = gateReason(declaration, entry.provider, environment)
            when {
                gate != null -> unavailable += entry.copy(status = Status.UNAVAILABLE, code = gate.first, reason = gate.second)
                else -> {
                    val count = perSlot.getOrDefault(declaration.slot, 0)
                    val max = slotById.getValue(declaration.slot).maxEntries
                    if (count >= max) {
                        unavailable += entry.copy(
                            status = Status.UNAVAILABLE,
                            code = "X_EXT_SLOT_FULL",
                            reason = "槽位 ${declaration.slot} 已满（上限 $max），该入口已按排序截断",
                        )
                    } else {
                        perSlot[declaration.slot] = count + 1
                        available += entry
                    }
                }
            }
        }
        val slotIndex = slots.withIndex().associate { (index, rule) -> rule.id to index }
        val ordering = compareBy<Bound>(
            { slotIndex[it.slot] ?: Int.MAX_VALUE },
            { it.declaration.rank },
            { it.declaration.id },
        )
        return Arbitration(
            available = available.sortedWith(ordering),
            unavailable = unavailable.sortedWith(ordering),
            rejected = rejected.sortedWith(ordering),
        )
    }

    /** 不可用门禁：宿主 API → 能力 → 特性（顺序即诊断优先级）。 */
    private fun gateReason(
        declaration: ExtensionDeclaration,
        provider: Provider,
        environment: Environment,
    ): Pair<String, String>? = when {
        declaration.minHostApi > environment.hostApi ->
            "X_EXT_HOST_API_TOO_LOW" to "需要更新的深渊工具主壳（HOST_API ≥ ${declaration.minHostApi}），当前主壳暂不支持此入口"
        !provider.installed ->
            "E_DEP_MISSING" to "请先安装插件 ${provider.pluginId}"
        else -> {
            val missingCapabilities = declaration.requiresCapabilities.filterNot { it in environment.availableCapabilities }
            val missingFeatures = declaration.requiresFeatures.filterNot { it in environment.availableFeatures }
            when {
                missingCapabilities.isNotEmpty() ->
                    "X_EXT_UNAVAILABLE" to "所需能力暂不可用：${missingCapabilities.joinToString("、")}"
                missingFeatures.isNotEmpty() ->
                    "X_EXT_UNAVAILABLE" to "当前运行环境不支持特性：${missingFeatures.joinToString("、")}"
                else -> null
            }
        }
    }

    private fun bound(provider: Provider, declaration: ExtensionDeclaration, status: Status, code: String?, reason: String) =
        Bound(provider, declaration, declaration.slot, status, code, reason)

}
