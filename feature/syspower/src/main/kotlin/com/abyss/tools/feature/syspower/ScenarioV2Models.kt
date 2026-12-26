package com.abyss.tools.feature.syspower

import com.abyss.tools.core.common.SemVer
import java.security.MessageDigest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * 场景配置档契约 v2（N-SCN-002 / FEAT-050 · DC-025 `abyss-scenario-v2`）。
 *
 * 把 DC-017 的 3 组 4 字段升级为「六轴字段 + 单应用覆写 + 作用域矩阵 +
 * v1 迁移桥 + 导出信封 v2」。纪律：
 *  - **null = 不触碰**：任一可空字段缺省即「本档不下发该字段」，绝不把
 *    缺省当作清零或重置（DC-025 P-3 的全局化表达）；
 *  - **零可执行位**：字段全部是枚举 / 数值 / 限长标题 / 精确包名，未知键、
 *    坏 SemVer、元字符标题、通配包名一律拒收（严格 JSON，绝不静默降级）；
 *  - **作用域矩阵**：[ScenarioFieldV2.scope] 是字段与作用域的单一事实源，
 *    全局块只收全局字段（单应用字段只允许空操作值），单应用条目只收
 *    `PER_APP_NATIVE` 与 `GLOBAL_OVERRIDABLE` 字段，越界即拒收；
 *  - 纯 JVM：本文件只依赖 java.* / kotlinx-serialization / `SemVer`。
 */

// ── 契约常量（取值域单一事实源；tools/scenario_v2_gate.py 逐值镜像）──────

object ScenarioContractV2 {
    const val SCHEMA = "abyss-scenario-v2"
    const val EXPORT_SCHEMA = "abyss-scenario-export-v2"
    const val TITLE_MAX_LEN = 24
    /** 单应用条目上限（防档案膨胀与命令风暴）。 */
    const val PER_APP_LIMIT = 64
    /** 触发器冷却默认值与上限（秒）。 */
    const val COOLDOWN_DEFAULT_SEC = 60
    const val COOLDOWN_MAX_SEC = 3600

    const val REFRESH_MIN_HZ = PerformanceCommands.REFRESH_MIN_HZ
    const val REFRESH_MAX_HZ = PerformanceCommands.REFRESH_MAX_HZ
    const val DENSITY_MIN = 120
    const val DENSITY_MAX = 640
    /** 分辨率短边 / 长边封顶（防布局破坏）。 */
    const val RESOLUTION_MIN_EDGE = 320
    const val RESOLUTION_MAX_EDGE = 4320
    /** 面积上限 = 物理面积 × 该系数。 */
    const val RESOLUTION_AREA_RATIO = 1.5f
    /** 长宽比相对物理比的容差（25%）。 */
    const val RESOLUTION_ASPECT_TOLERANCE = 0.25f
    const val BRIGHTNESS_MIN = 1
    const val BRIGHTNESS_MAX = 255
    const val CACHE_MIN = DeviceConfigCommands.CACHED_MIN
    const val CACHE_MAX = DeviceConfigCommands.CACHED_MAX

    val ANIMATION_SCALES: Set<Float> = setOf(0f, 0.5f, 1f, 1.5f, 2f)
    val REFRESH_MODES: Set<String> = setOf("auto", "fixed", "range")
    val PRESETS: Set<String> = setOf("standard", "sharp", "smooth", "saver", "custom")
    val GAME_MODES: Set<String> = setOf("standard", "performance", "battery", "custom", "unchanged")
    /** appops 三态（allow / ignore / default）。 */
    val APP_OPS_MODES: Set<String> = setOf("allow", "ignore", "default")
    /** 主动写入只允许 default / reject；explicitAllow(4) 仅供旧态逐值还原。 */
    val NET_POLICIES: Set<String> = setOf("default", "reject")
    val DOZE_MODES: Set<String> = setOf("add", "remove", "default")
    /** AOSP 待机桶（10 / 20 / 30 / 40 / 45 / 50）。 */
    val RESIDENCIES: Set<String> = setOf("active", "working_set", "frequent", "rare", "restricted", "never")
    val TRIGGER_TYPES: Set<String> = setOf("FOREGROUND_PACKAGE", "TIME", "BATTERY_LEVEL", "CHARGING")
    val INVALIDATORS: Set<String> =
        setOf("REBOOT", "ROM_REWRITE", "REAUTHORIZE", "FOREGROUND_CHANGE", "GUARD_LOST")

    const val RESOLUTION_RESET = "reset"
    const val PRESET_CUSTOM = "custom"
    const val GAME_MODE_UNCHANGED = "unchanged"

    private val RESOLUTION_TOKEN = Regex("^(\\d{1,5})x(\\d{1,5})$")

    /** `"reset"` 或 `"WxH"`；其余形态 → null。 */
    fun parseResolutionToken(token: String): Pair<Int, Int>? {
        if (token == RESOLUTION_RESET) return null
        val match = RESOLUTION_TOKEN.matchEntire(token) ?: return null
        val w = match.groupValues[1].toIntOrNull() ?: return null
        val h = match.groupValues[2].toIntOrNull() ?: return null
        return w to h
    }

    fun isResolutionToken(token: String): Boolean =
        token == RESOLUTION_RESET || RESOLUTION_TOKEN.matches(token)

    /** 整数字符串形态（禁前导零歧义：`016` 不认）。 */
    fun parseIntToken(token: String): Int? = token.toIntOrNull()?.takeIf { it.toString() == token }

    /**
     * 分辨率安全校验（面积 ≤ 物理面积 × 1.5 且长宽比偏差 ≤ 25%）；
     * [physical] 为空 = 物理分辨率未知 → 保守拒收。返回 null = 合规。
     */
    fun resolutionViolation(target: Pair<Int, Int>, physical: Pair<Int, Int>?): String? {
        val phys = physical ?: return "读不到物理分辨率，无法校验安全性，拒收"
        val area = target.first.toLong() * target.second
        if (area > (phys.first.toLong() * phys.second * RESOLUTION_AREA_RATIO).toLong()) {
            return "resolution 面积超过物理分辨率 ${RESOLUTION_AREA_RATIO} 倍，拒收（防布局破坏）"
        }
        val ratio = target.first.toDouble() / target.second
        val physicalRatio = phys.first.toDouble() / phys.second
        val deviation = kotlin.math.abs(ratio - physicalRatio) / physicalRatio
        if (deviation > RESOLUTION_ASPECT_TOLERANCE) {
            return "resolution 长宽比偏离物理比例超过 25%，拒收（防布局破坏）"
        }
        return null
    }
}

// ── 数据模型（null = 不触碰）──────────────────────────────────────────────

/** 刷新率目标：`auto` 删除两键回系统默认；`fixed` 峰值下限同值；`range` 区间。 */
@Serializable
data class ScenarioRefreshRateV2(
    val mode: String = MODE_AUTO,
    val minHz: Int? = null,
    val peakHz: Int? = null,
) {
    companion object {
        const val MODE_AUTO = "auto"
        const val MODE_FIXED = "fixed"
        const val MODE_RANGE = "range"

        fun auto(): ScenarioRefreshRateV2 = ScenarioRefreshRateV2(mode = MODE_AUTO)

        fun fixed(hz: Int): ScenarioRefreshRateV2 =
            ScenarioRefreshRateV2(mode = MODE_FIXED, minHz = hz, peakHz = hz)

        fun range(minHz: Int, peakHz: Int): ScenarioRefreshRateV2 =
            ScenarioRefreshRateV2(mode = MODE_RANGE, minHz = minHz, peakHz = peakHz)
    }
}

/** 亮度目标：`"auto"` = 系统接管；整数 = 手动档（同时关闭自动亮度）。 */
@Serializable(with = ScenarioBrightnessSerializer::class)
sealed interface ScenarioBrightness {
    data object Auto : ScenarioBrightness
    data class Manual(val value: Int) : ScenarioBrightness
}

/** JSON 形态 `"auto"` 或 `1..255` 整数（null 由字段可空性表达）。 */
object ScenarioBrightnessSerializer : KSerializer<ScenarioBrightness> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("ScenarioBrightness", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): ScenarioBrightness {
        val input = decoder as? JsonDecoder ?: throw SerializationException("brightness 仅支持 JSON 解码")
        val element = input.decodeJsonElement()
        if (element !is JsonPrimitive) throw SerializationException("brightness 须为 auto 或整数")
        val value = element.intOrNull
        return when {
            value != null -> ScenarioBrightness.Manual(value)
            element.isString && element.content == "auto" -> ScenarioBrightness.Auto
            else -> throw SerializationException("brightness 非法（auto 或 1-255 整数）：${element.content}")
        }
    }

    override fun serialize(encoder: Encoder, value: ScenarioBrightness) {
        val output = encoder as? JsonEncoder ?: throw SerializationException("brightness 仅支持 JSON 编码")
        val element = when (value) {
            ScenarioBrightness.Auto -> JsonPrimitive("auto")
            is ScenarioBrightness.Manual -> JsonPrimitive(value.value)
        }
        output.encodeJsonElement(element)
    }
}

@Serializable
data class ScenarioDisplayV2(
    val refreshRate: ScenarioRefreshRateV2? = null,
    /** `"reset"` 或 `"WxH"`；null = 不触碰。 */
    val resolution: String? = null,
    /** 120-640；null = 不触碰。 */
    val density: Int? = null,
    /** 0 / 0.5 / 1.0 / 1.5 / 2.0；null = 不触碰。 */
    val animationScale: Float? = null,
    /** null = 不触碰；`"auto"` 或 1-255。 */
    val brightness: ScenarioBrightness? = null,
)

@Serializable
data class ScenarioQualityV2(
    /** 组合档（standard / sharp / smooth / saver / custom）；null = 不展开。 */
    val preset: String? = null,
    /** 单应用字段：全局块只允许 `unchanged`；null = 不触碰。 */
    val gameMode: String? = null,
)

@Serializable
data class ScenarioBackgroundV2(
    /** allow / ignore / default（op = RUN_IN_BACKGROUND）。 */
    val appOps: String? = null,
    /** default / reject；`explicitAllow` 禁止主动新写。 */
    val netPolicy: String? = null,
    /** add / remove；`default` 为空操作。 */
    val dozeWhitelist: String? = null,
)

@Serializable
data class ScenarioSchedulerV2(
    val background: ScenarioBackgroundV2 = ScenarioBackgroundV2(),
)

@Serializable
data class ScenarioMemoryV2(
    /** `"default"` 或 16-128 整数字符串；null = 不触碰。 */
    val cacheProcesses: String? = null,
    /** 待机桶档位；null = 不触碰（全局块必须为空）。 */
    val residency: String? = null,
    /** true = 一次性收编（先过系统应用守卫）；null / false 不产生命令。 */
    val reclaim: Boolean? = null,
)

@Serializable
data class ScenarioOverlayV2(
    val enabled: Boolean = false,
)

@Serializable
data class ScenarioTriggerV2(
    val type: String,
    val value: String,
    val cooldownSec: Int = ScenarioContractV2.COOLDOWN_DEFAULT_SEC,
)

@Serializable
data class ScenarioEffectV2(
    val invalidatedBy: List<String> = listOf("REBOOT", "ROM_REWRITE", "REAUTHORIZE"),
    val needsGuard: Boolean = false,
)

/**
 * 单应用覆写条目（DC-025 §5）。`inherit=false` 时未给出的字段 = 不触碰；
 * `inherit=true` 时只能携带 `triggers`（该应用随全局档自动套用）。
 */
@Serializable
data class ScenarioPerAppV2(
    val pkg: String,
    val inherit: Boolean = false,
    val display: ScenarioDisplayV2 = ScenarioDisplayV2(),
    val quality: ScenarioQualityV2 = ScenarioQualityV2(),
    val scheduler: ScenarioSchedulerV2 = ScenarioSchedulerV2(),
    val memory: ScenarioMemoryV2 = ScenarioMemoryV2(),
    val triggers: List<ScenarioTriggerV2> = emptyList(),
)

@Serializable
data class ScenarioProfileV2(
    val schema: String = ScenarioContractV2.SCHEMA,
    val id: String,
    val version: String,
    val title: String = "",
    val display: ScenarioDisplayV2 = ScenarioDisplayV2(),
    val quality: ScenarioQualityV2 = ScenarioQualityV2(),
    val scheduler: ScenarioSchedulerV2 = ScenarioSchedulerV2(),
    val memory: ScenarioMemoryV2 = ScenarioMemoryV2(),
    val overlay: ScenarioOverlayV2 = ScenarioOverlayV2(),
    val perApp: List<ScenarioPerAppV2> = emptyList(),
    val triggers: List<ScenarioTriggerV2> = emptyList(),
    val effectScope: ScenarioEffectV2 = ScenarioEffectV2(),
)

// ── 字段 ↔ 作用域矩阵（校验与解析的单一事实源）──────────────────────────

/** 作用域枚举（DC-025 §3）。 */
enum class ScenarioScope {
    /** 只能全局下发。 */
    GLOBAL_ONLY,

    /** 全局键，允许会话式单应用覆写（前台切换改写、退出还原）。 */
    GLOBAL_OVERRIDABLE,

    /** 系统天然按包名 / UID 生效。 */
    PER_APP_NATIVE,

    /** 仅档案，无消费方。 */
    ARCHIVE_ONLY,
}

enum class ScenarioFieldV2(val group: String, val key: String, val label: String, val scope: ScenarioScope) {
    REFRESH_RATE("display", "refreshRate", "刷新率", ScenarioScope.GLOBAL_OVERRIDABLE),
    RESOLUTION("display", "resolution", "分辨率", ScenarioScope.GLOBAL_OVERRIDABLE),
    DENSITY("display", "density", "屏幕密度", ScenarioScope.GLOBAL_OVERRIDABLE),
    ANIMATION_SCALE("display", "animationScale", "动画速度", ScenarioScope.GLOBAL_ONLY),
    BRIGHTNESS("display", "brightness", "亮度", ScenarioScope.GLOBAL_ONLY),
    PRESET("quality", "preset", "画质组合档", ScenarioScope.GLOBAL_ONLY),
    GAME_MODE("quality", "gameMode", "游戏模式", ScenarioScope.PER_APP_NATIVE),
    BACKGROUND_APP_OPS("scheduler", "background.appOps", "后台运行", ScenarioScope.PER_APP_NATIVE),
    BACKGROUND_NET_POLICY("scheduler", "background.netPolicy", "后台流量", ScenarioScope.PER_APP_NATIVE),
    BACKGROUND_DOZE("scheduler", "background.dozeWhitelist", "Doze 白名单", ScenarioScope.PER_APP_NATIVE),
    CACHE_PROCESSES("memory", "cacheProcesses", "后台缓存进程上限", ScenarioScope.GLOBAL_ONLY),
    RESIDENCY("memory", "residency", "后台驻留档", ScenarioScope.PER_APP_NATIVE),
    RECLAIM("memory", "reclaim", "一次性收编", ScenarioScope.PER_APP_NATIVE),
    OVERLAY("overlay", "enabled", "浮层效果", ScenarioScope.ARCHIVE_ONLY),
}

// ── 严格解析（坏档拒收，绝不猜测）────────────────────────────────────────

object ScenarioParsersV2 {

    /** 严格 JSON：未知键 / 类型不符 / 缺必填字段一律抛出，由调用方 fail-closed。 */
    internal val json = Json {
        ignoreUnknownKeys = false
        prettyPrint = false
    }

    fun parseProfile(raw: String): Result<ScenarioProfileV2> = runCatching {
        val profile = try {
            json.decodeFromString(ScenarioProfileV2.serializer(), raw)
        } catch (e: SerializationException) {
            throw IllegalArgumentException(humanizeParseError(e), e)
        }
        ScenarioValidationV2.validate(profile)?.let { throw IllegalArgumentException(it) }
        profile
    }

    fun parseProfileList(raw: String): Result<List<ScenarioProfileV2>> = runCatching {
        val profiles = try {
            json.decodeFromString(ListSerializer(ScenarioProfileV2.serializer()), raw)
        } catch (e: SerializationException) {
            throw IllegalArgumentException(humanizeParseError(e), e)
        }
        profiles.forEach { profile ->
            ScenarioValidationV2.validate(profile)?.let { throw IllegalArgumentException("档位 ${profile.id}：$it") }
        }
        profiles
    }

    fun encodeProfile(profile: ScenarioProfileV2): String =
        json.encodeToString(ScenarioProfileV2.serializer(), profile)

    fun encodeProfiles(profiles: List<ScenarioProfileV2>): String =
        json.encodeToString(ListSerializer(ScenarioProfileV2.serializer()), profiles)

    /** 把序列化异常翻译成人话（弃用别名给出改名提示）。 */
    private fun humanizeParseError(e: SerializationException): String {
        val message = e.message ?: "JSON 解析失败"
        return when {
            message.contains("deviceConfigCache") ->
                "deviceConfigCache 已弃用，请改写为 memory.cacheProcesses（DC-025 §8 迁移桥）"
            message.contains("Encountered an unknown key") ->
                "档位含 v2 契约未登记的字段（未知键一律拒收）：$message"
            else -> "档位 JSON 解析失败：$message"
        }
    }
}

// ── 校验矩阵（null = 合规，否则人话拒收理由）──────────────────────────────

object ScenarioValidationV2 {

    private val ID_PATTERN = Regex("^[a-z0-9][a-z0-9-]{0,63}$")
    private val PKG_PATTERN = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private val SHELL_METACHARS = Regex("""[;&|`$"'\\<>]""")

    fun validate(profile: ScenarioProfileV2): String? {
        val c = ScenarioContractV2
        if (profile.schema != c.SCHEMA) return "schema 非法：${profile.schema}（期望 ${c.SCHEMA}）"
        if (!ID_PATTERN.matches(profile.id)) return "id 形态非法（仅小写字母/数字/中划线）：${profile.id}"
        if (SemVer.parse(profile.version) == null) return "version 非法 SemVer：${profile.version}"
        if (profile.title.length > c.TITLE_MAX_LEN) return "title 超长（≤${c.TITLE_MAX_LEN} 字符）：${profile.title.length}"
        if (SHELL_METACHARS.containsMatchIn(profile.title)) return "title 含命令元字符（档位禁携带可执行内容）：${profile.title}"

        validateRefreshRate(profile.display.refreshRate)?.let { return it }
        profile.display.resolution?.let { resolution ->
            if (!c.isResolutionToken(resolution)) return "resolution 非法（reset 或 WxH）：$resolution"
            c.parseResolutionToken(resolution)?.let { (w, h) ->
                if (w < c.RESOLUTION_MIN_EDGE || w > c.RESOLUTION_MAX_EDGE ||
                    h < c.RESOLUTION_MIN_EDGE || h > c.RESOLUTION_MAX_EDGE
                ) {
                    return "resolution 超出取值域 ${c.RESOLUTION_MIN_EDGE}-${c.RESOLUTION_MAX_EDGE}：$resolution"
                }
            }
        }
        profile.display.density?.let { density ->
            if (density !in c.DENSITY_MIN..c.DENSITY_MAX) return "density 超出取值域 ${c.DENSITY_MIN}-${c.DENSITY_MAX}：$density"
        }
        profile.display.animationScale?.let { scale ->
            if (scale !in c.ANIMATION_SCALES) return "animationScale 非法（0 / 0.5 / 1.0 / 1.5 / 2.0）：$scale"
        }
        profile.display.brightness?.let { brightness ->
            if (brightness is ScenarioBrightness.Manual && brightness.value !in c.BRIGHTNESS_MIN..c.BRIGHTNESS_MAX) {
                return "brightness 超出取值域 ${c.BRIGHTNESS_MIN}-${c.BRIGHTNESS_MAX}：${brightness.value}"
            }
        }

        profile.quality.preset?.let { preset ->
            if (preset !in c.PRESETS) return "quality.preset 非法（standard / sharp / smooth / saver / custom）：$preset"
            // 组合档展开为刷新率 / 分辨率 / 动画速度目标，与显式字段同时给出即冲突
            if (preset != c.PRESET_CUSTOM) {
                if (profile.display.refreshRate != null) return "quality.preset=$preset 已展开刷新率目标，display.refreshRate 不能同时指定（逐项自定义请用 preset=custom）"
                if (profile.display.resolution != null) return "quality.preset=$preset 已展开分辨率目标，display.resolution 不能同时指定（逐项自定义请用 preset=custom）"
                if (profile.display.animationScale != null) return "quality.preset=$preset 已展开动画速度目标，display.animationScale 不能同时指定（逐项自定义请用 preset=custom）"
            }
        }
        profile.quality.gameMode?.let { mode ->
            if (mode !in c.GAME_MODES) return "quality.gameMode 非法（standard / performance / battery / custom / unchanged）：$mode"
            if (mode != c.GAME_MODE_UNCHANGED) return "gameMode 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目"
        }
        validateBackground(profile.scheduler.background, global = true)?.let { return it }

        profile.memory.cacheProcesses?.let { cache ->
            if (cache != "default" && (c.parseIntToken(cache)?.let { it in c.CACHE_MIN..c.CACHE_MAX } != true)) {
                return "memory.cacheProcesses 非法（default 或 ${c.CACHE_MIN}-${c.CACHE_MAX}）：$cache"
            }
        }
        profile.memory.residency?.let { return "residency 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目" }
        if (profile.memory.reclaim == true) return "reclaim 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目"

        if (profile.perApp.size > c.PER_APP_LIMIT) return "perApp 超过 ${c.PER_APP_LIMIT} 条上限：${profile.perApp.size}"
        val seenPkg = HashSet<String>()
        profile.perApp.forEachIndexed { index, entry ->
            validateEntry(entry, index, seenPkg)?.let { return it }
        }
        validateTriggers(profile.triggers, entryPkg = null)?.let { return it }

        val scope = profile.effectScope
        if (scope.invalidatedBy.isEmpty()) return "effectScope.invalidatedBy 不能为空（声称永不失效 = 撒谎）"
        scope.invalidatedBy.firstOrNull { it !in c.INVALIDATORS }?.let {
            return "effectScope.invalidatedBy 含未登记失效条件：$it"
        }
        if (profile.perApp.any { hasSessionOverride(it) }) {
            if (!scope.needsGuard) return "存在会话式单应用覆写（刷新率 / 分辨率 / 屏幕密度），effectScope.needsGuard 必须为 true（DC-025 P-5）"
            if ("FOREGROUND_CHANGE" !in scope.invalidatedBy) {
                return "存在会话式单应用覆写，effectScope.invalidatedBy 必须含 FOREGROUND_CHANGE（DC-025 P-5）"
            }
        }
        return null
    }

    private fun validateRefreshRate(rate: ScenarioRefreshRateV2?): String? {
        val c = ScenarioContractV2
        if (rate == null) return null
        val domain = "${c.REFRESH_MIN_HZ}-${c.REFRESH_MAX_HZ}"
        fun Int.inDomain() = this in c.REFRESH_MIN_HZ..c.REFRESH_MAX_HZ
        val peak = rate.peakHz
        val min = rate.minHz
        return when (rate.mode) {
            ScenarioRefreshRateV2.MODE_AUTO ->
                if (peak != null || min != null) "refreshRate mode=auto 不得携带 minHz / peakHz" else null
            ScenarioRefreshRateV2.MODE_FIXED -> when {
                peak == null -> "refreshRate mode=fixed 要求 peakHz"
                min != null && min != peak -> "refreshRate fixed 要求 minHz == peakHz：min=$min peak=$peak"
                !peak.inDomain() -> "refreshRate 超出取值域 $domain：$peak"
                else -> null
            }
            ScenarioRefreshRateV2.MODE_RANGE -> when {
                min == null || peak == null -> "refreshRate mode=range 要求 minHz 与 peakHz"
                min > peak -> "refreshRate.range 要求 minHz <= peakHz：min=$min peak=$peak"
                !min.inDomain() || !peak.inDomain() -> "refreshRate 超出取值域 $domain：$min-$peak"
                else -> null
            }
            else -> "refreshRate mode 非法：${rate.mode}（auto / fixed / range）"
        }
    }

    private fun validateBackground(background: ScenarioBackgroundV2, global: Boolean): String? {
        val c = ScenarioContractV2
        background.appOps?.let { mode ->
            if (mode !in c.APP_OPS_MODES) return "background.appOps 非法（allow / ignore / default）：$mode"
            if (global && mode != "default") return "appOps 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目"
        }
        background.netPolicy?.let { policy ->
            if (policy == "explicitAllow") return "netPolicy=explicitAllow 仅用于旧态逐值还原，禁止主动新写"
            if (policy !in c.NET_POLICIES) return "background.netPolicy 非法（default / reject）：$policy"
            if (global && policy != "default") return "netPolicy 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目"
        }
        background.dozeWhitelist?.let { mode ->
            if (mode !in c.DOZE_MODES) return "background.dozeWhitelist 非法（add / remove / default）：$mode"
            if (global && mode != "default") return "dozeWhitelist 是单应用字段（PER_APP_NATIVE），不能写在全局块，请放进 perApp 条目"
        }
        return null
    }

    private fun validateEntry(entry: ScenarioPerAppV2, index: Int, seenPkg: MutableSet<String>): String? {
        val c = ScenarioContractV2
        val where = "perApp[$index]"
        if (!PKG_PATTERN.matches(entry.pkg)) return "$where 包名形态非法（精确包名，禁通配）：${entry.pkg}"
        if (!seenPkg.add(entry.pkg)) return "$where 包名重复登记：${entry.pkg}"
        if (entry.inherit && hasOverrideFields(entry)) {
            return "$where inherit=true 的条目只能携带 triggers：${entry.pkg}"
        }
        // P-4：条目内只允许 PER_APP_NATIVE 与 GLOBAL_OVERRIDABLE 字段
        entry.display.animationScale?.let { return "$where animationScale 是全局字段（GLOBAL_ONLY），不能写进单应用条目" }
        entry.display.brightness?.let { return "$where brightness 是全局字段（GLOBAL_ONLY），不能写进单应用条目" }
        entry.memory.cacheProcesses?.let { return "$where cacheProcesses 是全局字段（GLOBAL_ONLY），不能写进单应用条目" }
        entry.quality.preset?.takeIf { it != c.PRESET_CUSTOM }?.let {
            return "$where preset 是全局组合档（GLOBAL_ONLY），单应用条目内只允许 custom"
        }
        entry.quality.gameMode?.let { mode ->
            if (mode !in c.GAME_MODES) return "$where quality.gameMode 非法：$mode"
        }
        validateRefreshRate(entry.display.refreshRate)?.let { return "$where $it" }
        entry.display.resolution?.let { resolution ->
            if (!c.isResolutionToken(resolution)) return "$where resolution 非法（reset 或 WxH）：$resolution"
        }
        entry.display.density?.let { density ->
            if (density !in c.DENSITY_MIN..c.DENSITY_MAX) return "$where density 超出取值域：$density"
        }
        validateBackground(entry.scheduler.background, global = false)?.let { return "$where $it" }
        entry.memory.residency?.let { residency ->
            if (residency !in c.RESIDENCIES) return "$where residency 非法：$residency"
        }
        validateTriggers(entry.triggers, entryPkg = entry.pkg)?.let { return "$where $it" }
        return null
    }

    private fun validateTriggers(triggers: List<ScenarioTriggerV2>, entryPkg: String?): String? {
        val c = ScenarioContractV2
        triggers.forEach { trigger ->
            if (trigger.type !in c.TRIGGER_TYPES) return "触发器类型非法：${trigger.type}"
            if (trigger.value.isBlank()) return "触发器 value 为空：${trigger.type}"
            if (trigger.cooldownSec < 0 || trigger.cooldownSec > c.COOLDOWN_MAX_SEC) {
                return "触发器 cooldownSec 超出 0-${c.COOLDOWN_MAX_SEC}：${trigger.cooldownSec}"
            }
            if (trigger.type == "FOREGROUND_PACKAGE") {
                if (!PKG_PATTERN.matches(trigger.value)) return "FOREGROUND_PACKAGE 触发器 value 须为精确包名（禁通配）：${trigger.value}"
                if (entryPkg != null && trigger.value != entryPkg) {
                    return "条目触发器 FOREGROUND_PACKAGE.value 必须等于该条 pkg：${trigger.value} ≠ $entryPkg"
                }
            }
        }
        return null
    }

    /** 条目是否携带会话式覆写（GLOBAL_OVERRIDABLE 字段，需前台守护与还原）。 */
    fun hasSessionOverride(entry: ScenarioPerAppV2): Boolean =
        entry.display.refreshRate != null || entry.display.resolution != null || entry.display.density != null

    /** 条目是否携带任一覆写字段（inherit=true 时不允许）。 */
    fun hasOverrideFields(entry: ScenarioPerAppV2): Boolean =
        hasSessionOverride(entry) ||
            entry.display.animationScale != null || entry.display.brightness != null ||
            entry.quality.preset != null || entry.quality.gameMode != null ||
            entry.scheduler.background.appOps != null || entry.scheduler.background.netPolicy != null ||
            entry.scheduler.background.dozeWhitelist != null ||
            entry.memory.cacheProcesses != null || entry.memory.residency != null || entry.memory.reclaim != null

    /**
     * 守护位自动提升（P-5「校验层自动提升并给出提示」的编辑侧入口）：存在会话
     * 覆写时把 needsGuard 置 true 并补齐 FOREGROUND_CHANGE。[validate] 本身
     * 仍 fail-closed 拒收不一致的档位 —— 导入 / 加载走校验，编辑保存走提升。
     */
    fun normalizeGuard(profile: ScenarioProfileV2): ScenarioProfileV2 {
        if (profile.perApp.none { hasSessionOverride(it) } || profile.effectScope.needsGuard) return profile
        val invalidated = (profile.effectScope.invalidatedBy + "FOREGROUND_CHANGE").distinct()
        return profile.copy(effectScope = profile.effectScope.copy(invalidatedBy = invalidated, needsGuard = true))
    }
}

// ── 组合档展开（编译期常量表，单测锁死）──────────────────────────────────

object ScenarioPresetsV2 {

    data class Expansion(
        val refreshRate: ScenarioRefreshRateV2,
        val resolution: String,
        val animationScale: Float,
    )

    /** `custom` 与未知档位不展开（逐项取自定义值）。 */
    fun expand(preset: String?): Expansion? = when (preset) {
        "standard" -> Expansion(ScenarioRefreshRateV2.auto(), ScenarioContractV2.RESOLUTION_RESET, 1.0f)
        "sharp" -> Expansion(ScenarioRefreshRateV2.fixed(120), ScenarioContractV2.RESOLUTION_RESET, 1.0f)
        "smooth" -> Expansion(ScenarioRefreshRateV2.range(60, 120), ScenarioContractV2.RESOLUTION_RESET, 0.5f)
        "saver" -> Expansion(ScenarioRefreshRateV2.fixed(60), ScenarioContractV2.RESOLUTION_RESET, 0.5f)
        else -> null
    }
}

// ── 迁移桥（v1 → v2，fail-closed）────────────────────────────────────────

/** 迁移票：迁移前后摘要 + 时刻 + 来源 schema，与 v2 档位一同落盘。 */
@Serializable
data class ScenarioMigrationTicket(
    val fromSha256: String,
    val toSha256: String,
    val migratedAtMs: Long,
    val sourceSchema: String = "abyss-scenario-v1",
)

object ScenarioMigration {

    /**
     * 纯映射：v1 档位 → v2 档位（不读文件、不写文件）。
     *  - `refreshRate`：auto → `{mode:auto}`；整数字符串 → fixed 同值；
     *  - `dpi` → `density`；`deviceConfigCache` → `memory.cacheProcesses`；
     *  - v1 没有的轴一律保持「不触碰」（迁移不引入 v1 从未做过的写入）；
     *  - `version` 主版本 +1（写入迁移票，不假装原版）。
     */
    fun fromV1(v1: ScenarioProfile): ScenarioProfileV2 {
        val refresh = v1.display.refreshRate
        val refreshRate = when {
            refresh == "auto" -> ScenarioRefreshRateV2.auto()
            else -> ScenarioRefreshRateV2.fixed(refresh.toInt())
        }
        val version = SemVer.parse(v1.version)
            ?: throw IllegalArgumentException("v1 档位 version 非法 SemVer：${v1.version}")
        return ScenarioProfileV2(
            id = v1.id,
            version = "${version.major + 1}.0.0",
            title = v1.title,
            display = ScenarioDisplayV2(
                refreshRate = refreshRate,
                density = v1.display.dpi,
            ),
            memory = ScenarioMemoryV2(cacheProcesses = v1.scheduler.deviceConfigCache),
            overlay = ScenarioOverlayV2(enabled = v1.overlay.enabled),
            perApp = emptyList(),
            triggers = v1.triggers.map { ScenarioTriggerV2(it.type, it.value, it.cooldownSec) },
            effectScope = ScenarioEffectV2(
                invalidatedBy = v1.effectScope.invalidatedBy,
                needsGuard = v1.effectScope.needsGuard,
            ),
        )
    }

    /** v1 存储文件（裸 JSON 数组）→ v2 列表；任一档位坏 → 整体拒收（旧档不变）。 */
    fun fromV1List(raw: String): Result<List<ScenarioProfileV2>> = runCatching {
        val v1List = try {
            Json { ignoreUnknownKeys = false }.decodeFromString(ListSerializer(ScenarioProfile.serializer()), raw)
        } catch (e: SerializationException) {
            throw IllegalArgumentException("v1 档位文件 JSON 解析失败：${e.message}", e)
        }
        v1List.map { v1 ->
            ScenarioValidation.validate(v1)?.let { throw IllegalArgumentException("v1 档位 ${v1.id} 不合规：$it") }
            val v2 = fromV1(v1)
            ScenarioValidationV2.validate(v2)?.let { throw IllegalArgumentException("迁移产物不合规（${v1.id}）：$it") }
            v2
        }
    }

    /** 严格迁移入口：v1 严格解析 → v1 校验 → 映射 → v2 校验，任一步失败即拒收。 */
    fun fromV1Raw(raw: String): Result<ScenarioProfileV2> = runCatching {
        val v1 = try {
            ScenarioParsers.parseProfile(raw)
        } catch (e: kotlinx.serialization.SerializationException) {
            throw IllegalArgumentException("v1 档位 JSON 解析失败：${e.message}", e)
        }
        ScenarioValidation.validate(v1)?.let { throw IllegalArgumentException("v1 档位 ${v1.id} 不合规：$it") }
        val v2 = fromV1(v1)
        ScenarioValidationV2.validate(v2)?.let { throw IllegalArgumentException("迁移产物不合规（${v1.id}）：$it") }
        v2
    }
}

// ── 导出 / 导入信封 v2（摘要自校验）──────────────────────────────────────

object ScenarioCodecV2 {

    const val EXPORT_SCHEMA = ScenarioContractV2.EXPORT_SCHEMA

    @Serializable
    data class ExportEnvelope(
        val schema: String = EXPORT_SCHEMA,
        val generatedAtMs: Long,
        val contentSha256: String,
        val profile: ScenarioProfileV2,
    )

    private val json = Json {
        ignoreUnknownKeys = false
        prettyPrint = false
    }

    fun export(profile: ScenarioProfileV2, clock: () -> Long = System::currentTimeMillis): String {
        ScenarioValidationV2.validate(profile)?.let { throw IllegalArgumentException(it) }
        val envelope = ExportEnvelope(
            generatedAtMs = clock(),
            contentSha256 = contentDigest(profile),
            profile = profile,
        )
        return json.encodeToString(ExportEnvelope.serializer(), envelope)
    }

    /** 导入：schema / 摘要 / 校验矩阵三重把关，任一不符即拒收。 */
    fun import(raw: String): Result<ScenarioProfileV2> = runCatching {
        val envelope = try {
            json.decodeFromString(ExportEnvelope.serializer(), raw)
        } catch (e: SerializationException) {
            throw IllegalArgumentException("导出信封解析失败（schema 或字段形态不符 v2 契约）：${e.message}", e)
        }
        if (envelope.schema != EXPORT_SCHEMA) {
            throw IllegalArgumentException("导出信封 schema 非法：${envelope.schema}（期望 $EXPORT_SCHEMA）")
        }
        if (contentDigest(envelope.profile) != envelope.contentSha256) {
            throw IllegalArgumentException("摘要不符（内容被改动或截断），拒收")
        }
        ScenarioValidationV2.validate(envelope.profile)?.let { throw IllegalArgumentException(it) }
        envelope.profile
    }

    /** profile 段稳定字段序 JSON 的 SHA-256（小写 64hex）。 */
    fun contentDigest(profile: ScenarioProfileV2): String = sha256Hex(ScenarioParsersV2.encodeProfile(profile))

    fun sha256Hex(content: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(content.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
