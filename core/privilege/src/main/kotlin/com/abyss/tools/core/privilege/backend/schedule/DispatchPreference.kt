package com.abyss.tools.core.privilege.backend.schedule

/**
 * P11-E · 钉选偏好（架构规格 §3.7 / P11-0 调度与回退规则：钉选管理——全局默认通道 +
 * 按操作类别钉选；**钉选状态本地持久化，不进档案、不上传**）。
 *
 * 偏好只决定调度请求的 [DispatchMode]（用户意图），**不参与任何放行判定**：选中的后端仍须
 * 六轴全过；钉选不可用时调度器如实失败（`PinnedUnavailable`），绝不静默改用其它权限模式。
 * 默认值由装配层给定（现役 = `Pin(root-su)`，与 P11-D 行为一致）。
 */
sealed interface DispatchChoice {
    /** 钉选某个后端。 */
    data class Pin(val backendId: String) : DispatchChoice

    /** 自动选择（仍须六轴全过；自动回退只发生在只读、未发出且用户允许的操作上）。 */
    data object Auto : DispatchChoice
}

/** 偏好快照（只读镜像；供 UI 展示与诊断）。 */
data class DispatchPreferenceSnapshot(
    val globalDefault: DispatchChoice,
    val perOperation: Map<String, DispatchChoice>,
    /** 持久化值无法解码的条目键——如实上报（这些条目读取时回落默认值，不猜测原意）。 */
    val corruptedKeys: List<String> = emptyList(),
)

/** 某操作的偏好解析结论（sealed——损坏的持久化值必须能被调用方看见，不静默回落）。 */
sealed interface DispatchChoiceResolution {
    /** 生效选择；[overridden] = true 表示来自该操作的单独钉选（false = 全局默认或装配默认）。 */
    data class Resolved(val choice: DispatchChoice, val overridden: Boolean) : DispatchChoiceResolution

    /** 该操作的持久化值无法解码——调用方应如实提示用户重新设置，而不是改用其它模式执行。 */
    data class Corrupted(val key: String) : DispatchChoiceResolution
}

/** 钉选偏好存取（线程安全；实现方负责持久化，本模块不接触 Android 类型）。 */
interface DispatchPreferenceStore {
    /** 某操作的生效选择：按操作钉选 → 全局默认 → 装配默认（损坏值视作缺失；需要感知损坏时用 [resolveStrict]）。此入口不区分来源。 */
    fun resolve(operationId: String): DispatchChoice

    /** 严格解析：按操作钉选值损坏时返回 [DispatchChoiceResolution.Corrupted]（不猜测、不静默切换）。 */
    fun resolveStrict(operationId: String): DispatchChoiceResolution

    fun snapshot(): DispatchPreferenceSnapshot

    fun setGlobalDefault(choice: DispatchChoice)

    /** 设置某操作的钉选；[choice] = null 表示清除该操作的钉选（回落全局默认）。 */
    fun setOperationChoice(operationId: String, choice: DispatchChoice?)

    /**
     * P11-F · 恢复默认：清除该操作的单独钉选；**全局默认记录损坏时一并清除**（回落装配默认）。
     *
     * 只动 `op:<operationId>` 与 `global` 两个键——其它操作的钉选、有效的全局默认不受影响。
     * 这是「恢复默认」唯一可靠的恢复通道：按操作键损坏或全局键损坏时，[setOperationChoice] 传 null
     * 只能清按操作键，清不掉损坏的全局键。任一写入失败即抛出（实现方不得假装恢复成功）。
     */
    fun restoreDefault(operationId: String)
}

/**
 * 编解码与校验（纯函数）。编码格式：`auto` 或 `pin:<backendId>`；后端 / 操作标识只接受
 * `[a-z0-9][a-z0-9._-]{0,63}`——解码对任何不合规输入返回 null（fail-closed，不猜测）。
 */
object DispatchChoiceCodec {
    const val AUTO = "auto"
    const val PIN_PREFIX = "pin:"
    private val TOKEN = Regex("[a-z0-9][a-z0-9._-]{0,63}")

    fun isValidToken(token: String): Boolean = TOKEN.matches(token)

    fun encode(choice: DispatchChoice): String = when (choice) {
        is DispatchChoice.Pin -> {
            require(isValidToken(choice.backendId)) { "后端标识不合法：${choice.backendId}" }
            PIN_PREFIX + choice.backendId
        }
        DispatchChoice.Auto -> AUTO
    }

    fun decode(raw: String?): DispatchChoice? {
        val s = raw ?: return null // 严格：不做空白归一（持久化值由本编码器写入，形态唯一）
        return when {
            s == AUTO -> DispatchChoice.Auto
            s.startsWith(PIN_PREFIX) -> s.removePrefix(PIN_PREFIX).takeIf(::isValidToken)?.let(DispatchChoice::Pin)
            else -> null
        }
    }

}

/** 偏好 → 调度模式（纯映射；不涉及任何资格判定）。 */
fun DispatchChoice.toDispatchMode(): DispatchMode = when (this) {
    is DispatchChoice.Pin -> DispatchMode.Pinned(backendId)
    DispatchChoice.Auto -> DispatchMode.Auto
}

/**
 * 键值后备的偏好存取：以 `global` / `op:<operationId>` 两个键空间读写编码串。
 * [read] / [write] 由装配层提供（内存 Map / SharedPreferences 等）；[write] 传 null 表示删除键。
 * [keys] 用于快照枚举（不能枚举的后备返回空列表）。
 */
class KeyValueDispatchPreferenceStore(
    private val default: DispatchChoice,
    private val read: (key: String) -> String?,
    private val write: (key: String, value: String?) -> Unit,
    private val keys: () -> List<String> = { emptyList() },
) : DispatchPreferenceStore {

    private val lock = Any()

    override fun resolve(operationId: String): DispatchChoice = synchronized(lock) {
        // 兼容入口：损坏的按操作钉选视作缺失 → 回落到（可解码的）全局默认 → 装配默认（不猜测原意）
        read(operationKey(operationId))?.let(DispatchChoiceCodec::decode)
            ?: read(KEY_GLOBAL)?.let(DispatchChoiceCodec::decode)
            ?: default
    }

    override fun resolveStrict(operationId: String): DispatchChoiceResolution = synchronized(lock) {
        val key = operationKey(operationId)
        val raw = read(key)
        if (raw != null) {
            // 按操作钉选是用户的显式选择：损坏即如实上报，不改用其它模式执行
            val choice = DispatchChoiceCodec.decode(raw) ?: return@synchronized DispatchChoiceResolution.Corrupted(key)
            return@synchronized DispatchChoiceResolution.Resolved(choice, overridden = true)
        }
        val globalRaw = read(KEY_GLOBAL)
        if (globalRaw == null) return@synchronized DispatchChoiceResolution.Resolved(default, overridden = false)
        // 全局默认同样是用户的显式钉选（架构规格：模式钉选可按操作类别或全局）——损坏同样如实上报
        DispatchChoiceCodec.decode(globalRaw)?.let { DispatchChoiceResolution.Resolved(it, overridden = false) }
            ?: DispatchChoiceResolution.Corrupted(KEY_GLOBAL)
    }

    override fun snapshot(): DispatchPreferenceSnapshot = synchronized(lock) {
        val globalRaw = read(KEY_GLOBAL)
        val corrupted = mutableListOf<String>()
        val global = when {
            globalRaw == null -> default
            else -> DispatchChoiceCodec.decode(globalRaw) ?: run { corrupted += KEY_GLOBAL; default }
        }
        val perOp = linkedMapOf<String, DispatchChoice>()
        keys().filter { it.startsWith(KEY_OP_PREFIX) }.sorted().forEach { key ->
            val raw = read(key) ?: return@forEach
            val op = key.removePrefix(KEY_OP_PREFIX)
            val choice = DispatchChoiceCodec.decode(raw)
            if (choice == null) corrupted += key else perOp[op] = choice
        }
        DispatchPreferenceSnapshot(globalDefault = global, perOperation = perOp, corruptedKeys = corrupted)
    }

    override fun setGlobalDefault(choice: DispatchChoice) = synchronized(lock) {
        write(KEY_GLOBAL, DispatchChoiceCodec.encode(choice))
    }

    override fun setOperationChoice(operationId: String, choice: DispatchChoice?) = synchronized(lock) {
        write(operationKey(operationId), choice?.let(DispatchChoiceCodec::encode))
    }

    override fun restoreDefault(operationId: String) = synchronized(lock) {
        val key = operationKey(operationId)
        // 按操作键存在（单独钉选或损坏值）才写删除——本来就缺键不做无谓的持久化写
        if (read(key) != null) write(key, null)
        // 全局默认记录损坏才清除；有效的全局默认是用户的显式选择，不因恢复某个操作而被删
        val globalRaw = read(KEY_GLOBAL)
        if (globalRaw != null && DispatchChoiceCodec.decode(globalRaw) == null) write(KEY_GLOBAL, null)
    }

    private fun operationKey(operationId: String): String {
        require(DispatchChoiceCodec.isValidToken(operationId)) { "操作标识不合法：$operationId" }
        return KEY_OP_PREFIX + operationId
    }

    companion object {
        const val KEY_GLOBAL = "global"
        const val KEY_OP_PREFIX = "op:"
    }
}

/** 内存实现（测试 / 无持久化装配）；[initial] 为按操作的初始钉选。 */
fun inMemoryDispatchPreferenceStore(
    default: DispatchChoice,
    initial: Map<String, DispatchChoice> = emptyMap(),
): DispatchPreferenceStore {
    val backing = HashMap<String, String>()
    val store = KeyValueDispatchPreferenceStore(
        default = default,
        read = { backing[it] },
        write = { k, v -> if (v == null) backing.remove(k) else backing[k] = v },
        keys = { backing.keys.toList() },
    )
    // 经写入路径填充初始值——同样过 token 校验（不绕过）
    initial.forEach { (op, choice) -> store.setOperationChoice(op, choice) }
    return store
}
