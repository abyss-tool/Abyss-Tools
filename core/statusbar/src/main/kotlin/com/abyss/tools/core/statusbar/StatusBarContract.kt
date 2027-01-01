package com.abyss.tools.core.statusbar

import com.abyss.tools.core.common.SemVer
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * DC-023 · `abyss-statusbar-v1` 状态栏主题与偏好契约（N-SBAR-001，纯 JVM）。
 *
 * 一份契约文档 = 一份状态栏配置：主题 token、九项功能开关、歌词源、图标位、
 * 自定义文字、图标隐藏、启动策略全部落在同一文档里（导入 / 导出 / 备份同一形态）。
 *
 * fail-closed 纪律（ADR-007）：坏 JSON / 坏版本 / 未知枚举 / 越界数值 / 路径穿越 /
 * 未知启动方式一律拒绝并给人话错误，**绝不**猜测、绝不静默降级成「当作成功」。
 *
 * 修订（相对设计初稿）：
 *  - `effectScope` 不再随契约导入导出 —— 诚实声明是代码常量（[LaunchRegistry]），
 *    防止主题包篡改生效声明、冒称「修改了系统状态栏」；
 *  - 启动方式按「功能 + 方式名」成对登记（列表形态），不依赖枚举作 JSON 键。
 */
const val STATUS_BAR_SCHEMA = "abyss-statusbar-v1"

/** 本应用支持的契约主版本（SemVer 主号；不匹配 = 不兼容，拒绝）。 */
const val STATUS_BAR_CONTRACT_MAJOR = 1

/** 当前契约版本（DC-023 v1.1.0：N-SBAR-002 新增第 11 个顶层键 `overlap`）。 */
const val STATUS_BAR_CONTRACT_VERSION = "1.1.0"

/** 契约被拒：[message] 给用户看，[detail] 进诊断。 */
data class ContractRejection(val message: String, val detail: String? = null)

sealed interface ContractDecode {
    /**
     * 解码成功。[migrated] = 文档是旧版（1.0.x，10 个顶层键），已补齐默认避让节 ——
     * 迁移不是静默降级：事实经此标志上屏（「已从旧版配置补齐避让策略」）。
     */
    data class Ok(val contract: StatusBarContract, val migrated: Boolean = false) : ContractDecode
    data class Rejected(val message: String, val detail: String? = null) : ContractDecode
}

// ── 枚举（JSON 取值 = 枚举名，大小写敏感）───────────────────────────────

@Serializable
enum class BarPreset(val label: String) {
    ABYSS_NATIVE("深渊原生"),
    IOS("仿 iOS"),
    VIVO("仿 vivo"),
    OPPO("仿 OPPO"),
}

@Serializable
enum class HorizAlign { AUTO, LEFT, CENTER, RIGHT }

@Serializable
enum class TextWeight { NORMAL, MEDIUM, SEMI_BOLD }

@Serializable
enum class DateStyle { MD, DM, YMD }

@Serializable
enum class NetUnit { AUTO, KBPS, MBPS }

@Serializable
enum class NetArrow { UP_DOWN, CHEVRON, NONE }

@Serializable
enum class BatteryStyle(val label: String) {
    CAPSULE("胶囊"),
    RING("环形"),
    IOS_PILL("iOS 胶囊"),
    PERCENT_ONLY("仅百分比"),
    HIDDEN("隐藏"),
}

@Serializable
enum class SignalStyle { ANDROID, IOS_DOTS, VIVO_BARS, OPPO_BARS }

@Serializable
enum class WifiStyle { ANDROID, IOS_ARC, ROUNDED }

/** 右侧 / 左侧图标槽位（`icons.order` 的合法取值，唯一且 ≤ 6 项）。 */
@Serializable
enum class IconSlot(val label: String) {
    SIGNAL("信号"),
    WIFI("Wi-Fi"),
    NET_SPEED("网速"),
    BATTERY("电量"),
    ABYSS_ICON("深渊图标"),
    METRICS("监控"),
}

@Serializable
enum class MetricItem(val label: String) {
    MEMORY("可用内存"),
    BOOT_TRAFFIC("本次开机流量"),
    BATTERY_TEMP("电池温度"),
    BATTERY_VOLT("电池电压"),
}

@Serializable
enum class ColorMode { AUTO, LIGHT, DARK, HUD_DERIVED, MONO_DERIVED }

@Serializable
enum class LyricScroll { MARQUEE, FADE, NONE }

@Serializable
enum class ThemeSwitchMotion { NONE, CROSSFADE }

@Serializable
enum class LyricsSource(val label: String) {
    MEDIA_SESSION("媒体会话"),
    LOCAL_LRC("本地歌词"),
}

@Serializable
enum class LyricRender { MARQUEE, PER_CHAR, STATIC }

@Serializable
enum class LyricPause(val label: String) {
    PLAYBACK_PAUSED("暂停时"),
    SCREEN_OFF("熄屏时"),
    APP_FOREGROUND("本应用前台时"),
}

@Serializable
enum class AbyssIconSlot(val label: String) {
    NOTIFICATION_SMALL_ICON("通知小图标"),
    OVERLAY_SELF_DRAW("覆盖层自绘"),
    BOTH("两处"),
}

@Serializable
enum class MarqueeSpeed(val label: String) { SLOW("慢"), NORMAL("中"), FAST("快") }

/** 图标隐藏模式。 */
@Serializable
enum class IconHidingMode(val label: String) {
    NONE("不隐藏"),
    OVERLAY_MASK("覆盖层遮罩"),
    SHIZUKU_BLACKLIST("系统图标黑名单"),
}

/** 可隐藏的系统图标（`icon_blacklist` 的公开取值；各 ROM 支持度不一）。 */
@Serializable
enum class SystemIconId(val label: String, val key: String) {
    WIFI("Wi-Fi", "wifi"),
    WIMAX("WiMAX", "wimax"),
    ETHERNET("以太网", "ethernet"),
    BLUETOOTH("蓝牙", "bluetooth"),
    AIRPLANE("飞行模式", "airplane"),
    ALARM("闹钟", "alarm_clock"),
    HEADSET("耳机", "headset"),
    DND("免打扰", "zen"),
    VOLUME("音量", "volume"),
    MOBILE("移动信号", "mobile"),
    BATTERY("电池", "battery"),
    CLOCK("时钟", "clock"),
    LOCATION("定位", "location"),
    NFC("NFC", "nfc"),
    CAST("投屏", "cast"),
    HOTSPOT("热点", "hotspot"),
    SYNC("同步", "sync"),
}

@Serializable
enum class LaunchStrategy(val label: String) {
    MANUAL("手动指定"),
    AUTO_FALLBACK("自动兜底"),
    ONLY_SPECIFIED("仅指定项"),
}

/** 覆盖层避让策略（N-SBAR-002 `overlap.mode`）。 */
@Serializable
enum class OverlapMode(val label: String) {
    /** 严格避让（默认）：只画不与原状态栏占用区相交的内容，复刻项一律裁掉。 */
    STRICT_AVOID("严格避让"),
    /** 遮罩：在用户校准的占用区画遮罩底色，被盖住的系统图标对应复刻项放行。 */
    MASK("遮罩"),
    /** 黑名单：系统图标黑名单读回一致时放行对应复刻项。 */
    BLACKLIST("黑名单"),
}

// ── 数据模型 ───────────────────────────────────────────────────────────

/**
 * 九项功能开关。默认值口径：系统状态栏**已有**时钟与电量图标，覆盖层再画一份
 * 会与之重叠 —— 时钟 / 电量默认关闭（仅在用「图标隐藏」腾出位置后开启）；
 * 默认开启的是系统没有的加法项：网速（显示在中间空档）。
 */
@Serializable
data class FeatureFlags(
    val netSpeed: Boolean = true,
    val battery: Boolean = false,
    val lyrics: Boolean = false,
    val abyssIcon: Boolean = false,
    val barSkin: Boolean = true,
    val clock: Boolean = false,
    val calendar: Boolean = false,
    val metrics: Boolean = false,
    val customText: Boolean = false,
    val iconHiding: Boolean = false,
) {
    fun isEnabled(feature: FeatureId): Boolean = when (feature) {
        FeatureId.NET_SPEED -> netSpeed
        FeatureId.BATTERY -> battery
        FeatureId.LYRICS -> lyrics
        FeatureId.ABYSS_ICON -> abyssIcon
        FeatureId.BAR_SKIN -> barSkin
        FeatureId.CLOCK -> clock
        FeatureId.CALENDAR -> calendar
        FeatureId.METRICS -> metrics
        FeatureId.CUSTOM_TEXT -> customText
        FeatureId.ICON_HIDING -> iconHiding
    }

    fun enabled(): Set<FeatureId> = FeatureId.entries.filter(::isEnabled).toSet()

    fun with(feature: FeatureId, value: Boolean): FeatureFlags = when (feature) {
        FeatureId.NET_SPEED -> copy(netSpeed = value)
        FeatureId.BATTERY -> copy(battery = value)
        FeatureId.LYRICS -> copy(lyrics = value)
        FeatureId.ABYSS_ICON -> copy(abyssIcon = value)
        FeatureId.BAR_SKIN -> copy(barSkin = value)
        FeatureId.CLOCK -> copy(clock = value)
        FeatureId.CALENDAR -> copy(calendar = value)
        FeatureId.METRICS -> copy(metrics = value)
        FeatureId.CUSTOM_TEXT -> copy(customText = value)
        FeatureId.ICON_HIDING -> copy(iconHiding = value)
    }
}

@Serializable
data class CutoutTokens(
    /** 挖孔避让：时钟骑挖孔时两侧留白。 */
    val avoid: Boolean = true,
    val sidePaddingDp: Int = 12,
)

@Serializable
data class ClockTokens(
    val align: HorizAlign = HorizAlign.AUTO,
    val hour12: Boolean = false,
    val showSeconds: Boolean = false,
    val blinkColon: Boolean = false,
    val weight: TextWeight = TextWeight.MEDIUM,
    val sizeSp: Int = 13,
    /** 第二时区（java.time 时区 id，如 Asia/Shanghai）；null = 不显示。 */
    val secondZone: String? = null,
)

@Serializable
data class CalendarTokens(
    val showDate: Boolean = true,
    val showWeekday: Boolean = false,
    val lunar: Boolean = true,
    val dateStyle: DateStyle = DateStyle.MD,
)

@Serializable
data class NetSpeedTokens(
    val align: HorizAlign = HorizAlign.AUTO,
    val sizeSp: Int = 11,
    val unit: NetUnit = NetUnit.AUTO,
    val decimals: Int = 1,
    val arrow: NetArrow = NetArrow.UP_DOWN,
    /** 空闲（低于阈值）时不显示，避免常驻「0 KB/s」。 */
    val hideWhenIdle: Boolean = true,
    val idleThresholdBytes: Long = 1024,
)

@Serializable
data class BatteryTokens(
    val style: BatteryStyle = BatteryStyle.CAPSULE,
    val percent: Boolean = true,
    val percentInside: Boolean = true,
    val lowThreshold: Int = 20,
    val chargingBolt: Boolean = true,
    val showTemp: Boolean = false,
)

@Serializable
data class SignalTokens(
    val style: SignalStyle = SignalStyle.ANDROID,
    /** 显示的信号格数（3–5）。 */
    val bars: Int = 4,
)

@Serializable
data class WifiTokens(val style: WifiStyle = WifiStyle.ANDROID)

@Serializable
data class IconTokens(
    val gapDp: Int = 4,
    val order: List<IconSlot> = listOf(IconSlot.SIGNAL, IconSlot.WIFI, IconSlot.NET_SPEED, IconSlot.BATTERY),
)

@Serializable
data class MetricsTokens(
    val items: List<MetricItem> = emptyList(),
    /** 采样间隔秒（2–60）。 */
    val intervalSec: Int = 5,
)

@Serializable
data class ColorTokens(
    val mode: ColorMode = ColorMode.AUTO,
    /** 0 < opacity ≤ 1。 */
    val opacity: Double = 1.0,
    /** `#RRGGBB` 大小写十六进制；null = 不染色。 */
    val tintHex: String? = null,
    /** 内容底色：给落在安全空档里的内容垫一层与文字同色系的半透明圆角底（默认关）。 */
    val pill: Boolean = false,
    /** 内容底色的不透明度（0.1–0.8）。 */
    val pillOpacity: Double = 0.3,
)

@Serializable
data class MotionTokens(
    val lyricScroll: LyricScroll = LyricScroll.MARQUEE,
    val themeSwitch: ThemeSwitchMotion = ThemeSwitchMotion.NONE,
    val followReduceMotion: Boolean = true,
)

@Serializable
data class ThemeTokens(
    /** 20–40 dp。 */
    val barHeightDp: Int = 26,
    val cutout: CutoutTokens = CutoutTokens(),
    val clock: ClockTokens = ClockTokens(),
    val calendar: CalendarTokens = CalendarTokens(),
    val netSpeed: NetSpeedTokens = NetSpeedTokens(),
    val battery: BatteryTokens = BatteryTokens(),
    val signal: SignalTokens = SignalTokens(),
    val wifi: WifiTokens = WifiTokens(),
    val icons: IconTokens = IconTokens(),
    val metrics: MetricsTokens = MetricsTokens(),
    val color: ColorTokens = ColorTokens(),
    val motion: MotionTokens = MotionTokens(),
)

@Serializable
data class LyricsConfig(
    val source: LyricsSource = LyricsSource.MEDIA_SESSION,
    val render: LyricRender = LyricRender.MARQUEE,
    /** 单行最长字符数（8–64），超长截断。 */
    val maxChars: Int = 32,
    val pauseWhen: List<LyricPause> = listOf(LyricPause.PLAYBACK_PAUSED, LyricPause.SCREEN_OFF),
    /** 已导入歌词文件的 SHA-256（64 位 hex）；null = 未导入。 */
    val localFileSha256: String? = null,
    /** 已导入歌词文件的显示名（仅 basename，禁止路径分隔符）。 */
    val localFileName: String? = null,
    /**
     * 在线歌词：播放器没有提供歌词、也没有导入本地歌词时，按歌名、歌手、专辑与时长
     * 向 LRCLIB（lrclib.net）查询带时间轴的歌词。默认关闭 —— 开启即把曲目信息发给第三方。
     */
    val online: Boolean = false,
    /** 歌词时间偏移（毫秒，±[TokenBounds.LYRIC_OFFSET_MS_MAX]）：正值让歌词晚一点出现，负值早一点。 */
    val offsetMs: Int = 0,
)

@Serializable
data class IconConfig(val slot: AbyssIconSlot = AbyssIconSlot.OVERLAY_SELF_DRAW)

@Serializable
data class CountdownConfig(
    /** 倒计时名（≤ 8 字）；空 = 不显示标签。 */
    val label: String = "",
    /** ISO 日期 `YYYY-MM-DD`；null = 未设置。 */
    val targetDate: String? = null,
)

@Serializable
data class CustomTextConfig(
    /** 自定义文字（≤ 64 字）。 */
    val text: String = "",
    val speed: MarqueeSpeed = MarqueeSpeed.NORMAL,
    val countdown: CountdownConfig = CountdownConfig(),
)

@Serializable
data class IconHidingConfig(
    val mode: IconHidingMode = IconHidingMode.NONE,
    val systemIcons: List<SystemIconId> = emptyList(),
)

/** 「功能 → 方式」成对登记。 */
@Serializable
data class FeatureMethodChoice(val feature: FeatureId, val method: MethodId)

/** 「功能 → 方式序列」成对登记（顺序即尝试顺序）。 */
@Serializable
data class FeatureMethodOrder(val feature: FeatureId, val methods: List<MethodId>)

@Serializable
data class LaunchConfig(
    val strategy: LaunchStrategy = LaunchStrategy.AUTO_FALLBACK,
    /** MANUAL 策略：每项功能用户手动指定的唯一方式。 */
    val manualChoice: List<FeatureMethodChoice> = emptyList(),
    /** AUTO_FALLBACK 策略：每项功能的尝试顺序。 */
    val order: List<FeatureMethodOrder> = emptyList(),
    /** ONLY_SPECIFIED 策略：每项功能允许使用的方式（全部可用者同开）。 */
    val allowlist: List<FeatureMethodOrder> = emptyList(),
    /** 冷却毫秒（0–60000）。 */
    val cooldownMs: Long = 800,
    /** 单方式重试上限（0–3）。 */
    val maxRetries: Int = 2,
    /** 并发闸门：恒为 1（同一功能单活）。 */
    val gateConcurrency: Int = 1,
)

/**
 * 覆盖层重叠裁决配置（N-SBAR-002，DC-023 v1.1.0 第 11 个顶层键）。
 *
 * fail-closed：遮罩不可用时默认**不**自动改用别的模式（`allowMaskFallback = false`），
 * 只做显式降级并给人话；皮肤底色默认不在非安全区绘制；覆盖层窗口恒单活。
 */
@Serializable
data class OverlapConfig(
    val mode: OverlapMode = OverlapMode.STRICT_AVOID,
    /** 遮罩不可用时是否自动降级为严格避让（默认否：显式裁决 + 人话）。 */
    val allowMaskFallback: Boolean = false,
    /** 是否允许在非安全区画整条皮肤底色（默认否 —— 禁止用底色「盖住」原状态栏图标）。 */
    val skinOnUnsafeZone: Boolean = false,
    /** 几何缓存有效期（0–10000 ms），到期必须重探。 */
    val geometryTtlMs: Long = 1_500,
    /** 状态栏覆盖层窗口单活所有权，恒为 1（与 `LaunchConfig.gateConcurrency` 同纪律）。 */
    val maxOverlayOwners: Int = 1,
    /** 用户校准区（L0 真值；每块绑定校准时的几何指纹，指纹不符即作废）。 */
    val calibratedZones: List<ZoneSpec> = emptyList(),
)

/** DC-023 契约文档。 */
@Serializable
data class StatusBarContract(
    val schema: String = STATUS_BAR_SCHEMA,
    val version: String = STATUS_BAR_CONTRACT_VERSION,
    val preset: BarPreset = BarPreset.ABYSS_NATIVE,
    val features: FeatureFlags = FeatureFlags(),
    val tokens: ThemeTokens = ThemeTokens(),
    val lyrics: LyricsConfig = LyricsConfig(),
    val icon: IconConfig = IconConfig(),
    val customText: CustomTextConfig = CustomTextConfig(),
    val iconHiding: IconHidingConfig = IconHidingConfig(),
    val launch: LaunchConfig = LaunchConfig(),
    val overlap: OverlapConfig = OverlapConfig(),
)

// ── 数值边界 ───────────────────────────────────────────────────────────

/** 契约数值边界（UI 滑杆 / 输入框与校验共用同一出处）。 */
object TokenBounds {
    const val BAR_HEIGHT_DP_MIN = 20
    const val BAR_HEIGHT_DP_MAX = 40
    const val SP_MIN = 8
    const val SP_MAX = 20
    const val GAP_DP_MIN = 0
    const val GAP_DP_MAX = 12
    const val CUTOUT_PADDING_DP_MIN = 0
    const val CUTOUT_PADDING_DP_MAX = 48
    const val LOW_BATTERY_MIN = 5
    const val LOW_BATTERY_MAX = 50
    const val SIGNAL_BARS_MIN = 3
    const val SIGNAL_BARS_MAX = 5
    const val NET_DECIMALS_MIN = 0
    const val NET_DECIMALS_MAX = 2
    const val IDLE_THRESHOLD_MIN_BYTES = 0L
    const val IDLE_THRESHOLD_MAX_BYTES = 1 shl 20
    const val METRICS_INTERVAL_SEC_MIN = 2
    const val METRICS_INTERVAL_SEC_MAX = 60
    const val LYRIC_MAX_CHARS_MIN = 8
    const val LYRIC_MAX_CHARS_MAX = 64
    /** 歌词时间偏移的绝对值上限（毫秒）。 */
    const val LYRIC_OFFSET_MS_MAX = 3000
    const val CUSTOM_TEXT_MAX = 64
    const val COUNTDOWN_LABEL_MAX = 8
    const val COOLDOWN_MS_MIN = 0L
    const val COOLDOWN_MS_MAX = 60_000L
    const val MAX_RETRIES_MIN = 0
    const val MAX_RETRIES_MAX = 3
    const val GEOMETRY_TTL_MS_MIN = 0L
    const val GEOMETRY_TTL_MS_MAX = 10_000L
    const val CALIBRATED_ZONE_MAX_DP = 4096
    const val OVERLAY_OWNERS = 1
    val OPACITY_RANGE = 0.0..1.0
    val ICON_ORDER_MAX = IconSlot.entries.size
    const val TINT_HEX_PATTERN = "^#[0-9A-Fa-f]{6}$"
    const val PILL_OPACITY_MIN = 0.1
    const val PILL_OPACITY_MAX = 0.8
    const val SHA256_PATTERN = "^[0-9a-f]{64}$"
    val SAFE_FILE_NAME = Regex("^[^/\\\\\\p{Cntrl}]{1,80}$")
}

private val TINT_HEX = Regex(TokenBounds.TINT_HEX_PATTERN)
private val SHA256 = Regex(TokenBounds.SHA256_PATTERN)

/** 允许进契约的校准区种类（挖孔区由平台探测产出、`USER_CALIBRATED` 为保留值，均不进契约）。 */
private val CALIBRATABLE_KINDS = setOf(
    ZoneKind.LEADING_NOTIFICATION_ICON, ZoneKind.CENTER_CLOCK, ZoneKind.TRAILING_SYSTEM_ICON,
)

// ── 校验 ───────────────────────────────────────────────────────────────

/**
 * 契约校验（纯函数，返回全部违例；调用方取首条上屏、全部进诊断）。
 * 结构层（schema / 顶层键）在解码前由 [StatusBarContractCodec] 预检，
 * 这里负责解码之后的语义边界。
 *
 * @param geometryFingerprint 当前几何指纹（功能页写契约时传入）：任一校准区与之不符
 *   即拒绝。fail-closed：旋转 / 换机后拿旧校准硬画是重叠的头号来源。导入 / 回滚
 *   拿不到指纹时传 null，只做结构校验，指纹比对由运行时探测兜底（不符的校准区一律不采用）。
 */
fun validateStatusBarContract(contract: StatusBarContract, geometryFingerprint: String? = null): List<ContractRejection> {
    val v = ArrayList<ContractRejection>()
    fun bad(message: String, detail: String? = null) = v.add(ContractRejection(message, detail))

    val tokens = contract.tokens
    fun Int.outOf(min: Int, max: Int) = this < min || this > max
    if (tokens.barHeightDp.outOf(TokenBounds.BAR_HEIGHT_DP_MIN, TokenBounds.BAR_HEIGHT_DP_MAX)) {
        bad(
            "栏高须在 ${TokenBounds.BAR_HEIGHT_DP_MIN}–${TokenBounds.BAR_HEIGHT_DP_MAX} dp",
            "barHeightDp=${tokens.barHeightDp}",
        )
    }
    tokens.clock.sizeSp.let {
        if (it.outOf(TokenBounds.SP_MIN, TokenBounds.SP_MAX)) bad("时钟字号须在 8–20 sp", "clock.sizeSp=$it")
    }
    tokens.netSpeed.sizeSp.let {
        if (it.outOf(TokenBounds.SP_MIN, TokenBounds.SP_MAX)) bad("网速字号须在 8–20 sp", "netSpeed.sizeSp=$it")
    }
    tokens.cutout.sidePaddingDp.let {
        if (it.outOf(TokenBounds.CUTOUT_PADDING_DP_MIN, TokenBounds.CUTOUT_PADDING_DP_MAX)) {
            bad("挖孔留白须在 0–48 dp", "cutout.sidePaddingDp=$it")
        }
    }
    if (tokens.clock.secondZone != null && runCatching { ZoneId.of(tokens.clock.secondZone) }.isFailure) {
        bad("第二时区无法识别", "clock.secondZone=${tokens.clock.secondZone}")
    }
    tokens.netSpeed.decimals.let {
        if (it.outOf(TokenBounds.NET_DECIMALS_MIN, TokenBounds.NET_DECIMALS_MAX)) {
            bad("网速小数位须为 0–2", "netSpeed.decimals=$it")
        }
    }
    tokens.netSpeed.idleThresholdBytes.let {
        if (it < TokenBounds.IDLE_THRESHOLD_MIN_BYTES || it > TokenBounds.IDLE_THRESHOLD_MAX_BYTES) {
            bad("空闲阈值须在 0–1 MB/s", "netSpeed.idleThresholdBytes=$it")
        }
    }
    tokens.battery.lowThreshold.let {
        if (it.outOf(TokenBounds.LOW_BATTERY_MIN, TokenBounds.LOW_BATTERY_MAX)) {
            bad("低电量阈值须在 5–50%", "battery.lowThreshold=$it")
        }
    }
    tokens.signal.bars.let {
        if (it.outOf(TokenBounds.SIGNAL_BARS_MIN, TokenBounds.SIGNAL_BARS_MAX)) {
            bad("信号格数须为 3–5", "signal.bars=$it")
        }
    }
    tokens.icons.gapDp.let {
        if (it.outOf(TokenBounds.GAP_DP_MIN, TokenBounds.GAP_DP_MAX)) bad("图标间距须在 0–12 dp", "icons.gapDp=$it")
    }
    val order = tokens.icons.order
    if (order.size > TokenBounds.ICON_ORDER_MAX) bad("图标槽位最多 ${TokenBounds.ICON_ORDER_MAX} 项", "icons.order=$order")
    if (order.distinct() != order) bad("图标槽位不得重复", "icons.order=$order")
    val metricsItems = tokens.metrics.items
    if (metricsItems.distinct() != metricsItems) bad("监控项不得重复", "metrics.items=$metricsItems")
    tokens.metrics.intervalSec.let {
        if (it.outOf(TokenBounds.METRICS_INTERVAL_SEC_MIN, TokenBounds.METRICS_INTERVAL_SEC_MAX)) {
            bad("监控采样间隔须在 2–60 秒", "metrics.intervalSec=$it")
        }
    }
    tokens.color.opacity.let {
        if (it <= TokenBounds.OPACITY_RANGE.start || it > TokenBounds.OPACITY_RANGE.endInclusive || it.isNaN()) {
            bad("不透明度须大于 0 且不超过 1", "color.opacity=$it")
        }
    }
    tokens.color.tintHex?.let {
        if (!TINT_HEX.matches(it)) bad("染色须为 #RRGGBB 形态", "color.tintHex=$it")
    }
    tokens.color.pillOpacity.let {
        if (it < TokenBounds.PILL_OPACITY_MIN || it > TokenBounds.PILL_OPACITY_MAX || it.isNaN()) {
            bad("内容底色不透明度须在 10%–80%", "color.pillOpacity=$it")
        }
    }

    val lyrics = contract.lyrics
    lyrics.maxChars.let {
        if (it.outOf(TokenBounds.LYRIC_MAX_CHARS_MIN, TokenBounds.LYRIC_MAX_CHARS_MAX)) {
            bad("歌词行长须在 8–64 字", "lyrics.maxChars=$it")
        }
    }
    if (lyrics.pauseWhen.distinct() != lyrics.pauseWhen) bad("歌词暂停条件不得重复", "lyrics.pauseWhen=${lyrics.pauseWhen}")
    lyrics.localFileSha256?.let {
        if (!SHA256.matches(it)) bad("歌词文件指纹须为 64 位十六进制", "lyrics.localFileSha256=$it")
    }
    lyrics.localFileName?.let {
        // 路径穿越红线：文件名不得含分隔符 / 控制字符，不得是 . 或 ..
        if (!TokenBounds.SAFE_FILE_NAME.matches(it) || it == "." || it == ".." || it.startsWith(".")) {
            bad("歌词文件名不合法（禁止路径分隔符与隐藏文件）", "lyrics.localFileName=$it")
        }
    }
    if ((lyrics.localFileSha256 == null) != (lyrics.localFileName == null)) {
        bad("歌词文件指纹与文件名必须成对出现")
    }
    if (lyrics.source == LyricsSource.LOCAL_LRC && lyrics.localFileSha256 == null) {
        bad("歌词源选了本地文件，但尚未导入")
    }
    if (lyrics.offsetMs < -TokenBounds.LYRIC_OFFSET_MS_MAX || lyrics.offsetMs > TokenBounds.LYRIC_OFFSET_MS_MAX) {
        bad("歌词时间偏移须在 ±${TokenBounds.LYRIC_OFFSET_MS_MAX} 毫秒内", "lyrics.offsetMs=${lyrics.offsetMs}")
    }

    val custom = contract.customText
    if (custom.text.length > TokenBounds.CUSTOM_TEXT_MAX) {
        bad("自定义文字不得超过 ${TokenBounds.CUSTOM_TEXT_MAX} 字", "customText 长度=${custom.text.length}")
    }
    if (custom.countdown.label.length > TokenBounds.COUNTDOWN_LABEL_MAX) {
        bad("倒计时名不得超过 ${TokenBounds.COUNTDOWN_LABEL_MAX} 字", "customText.countdown.label=${custom.countdown.label}")
    }
    custom.countdown.targetDate?.let {
        if (runCatching { LocalDate.parse(it) }.isFailure) bad("倒计时日期须为 YYYY-MM-DD", "countdown.targetDate=$it")
    }
    if (contract.features.customText && custom.text.isBlank() && custom.countdown.targetDate == null) {
        bad("已开启自定义文字，但既无文字也未设倒计时")
    }

    val hiding = contract.iconHiding
    if (hiding.systemIcons.distinct() != hiding.systemIcons) {
        bad("隐藏图标不得重复", "iconHiding.systemIcons=${hiding.systemIcons}")
    }
    if (contract.features.iconHiding && hiding.mode != IconHidingMode.NONE && hiding.systemIcons.isEmpty()) {
        bad("已开启图标隐藏，但未选择任何系统图标")
    }
    if (contract.features.iconHiding && hiding.mode == IconHidingMode.NONE) {
        bad("已开启图标隐藏，但模式仍为「不隐藏」")
    }
    if (hiding.mode == IconHidingMode.OVERLAY_MASK && contract.tokens.color.tintHex == null) {
        bad("覆盖层遮罩需设置染色（遮罩底色须与状态栏一致）")
    }

    val launch = contract.launch
    launch.cooldownMs.let {
        if (it < TokenBounds.COOLDOWN_MS_MIN || it > TokenBounds.COOLDOWN_MS_MAX) {
            bad("冷却时间须在 0–60000 毫秒", "launch.cooldownMs=$it")
        }
    }
    launch.maxRetries.let {
        if (it.outOf(TokenBounds.MAX_RETRIES_MIN, TokenBounds.MAX_RETRIES_MAX)) {
            bad("重试上限须为 0–3", "launch.maxRetries=$it")
        }
    }
    if (launch.gateConcurrency != 1) bad("并发闸门恒为 1（同一功能单活）", "launch.gateConcurrency=${launch.gateConcurrency}")

    // ── N-SBAR-002：覆盖层重叠裁决（DC-023 v1.1.0）────────────────────────
    val overlap = contract.overlap
    if (overlap.maxOverlayOwners != TokenBounds.OVERLAY_OWNERS) {
        bad("状态栏覆盖层只能单活", "overlap.maxOverlayOwners=${overlap.maxOverlayOwners}")
    }
    overlap.geometryTtlMs.let {
        if (it < TokenBounds.GEOMETRY_TTL_MS_MIN || it > TokenBounds.GEOMETRY_TTL_MS_MAX) {
            bad("几何缓存有效期须在 0–10000 毫秒", "overlap.geometryTtlMs=$it")
        }
    }
    when (overlap.mode) {
        OverlapMode.MASK -> if (hiding.mode != IconHidingMode.OVERLAY_MASK) {
            bad("避让策略选了遮罩，但图标隐藏模式不是覆盖层遮罩", "overlap.mode=MASK iconHiding.mode=${hiding.mode}")
        }
        OverlapMode.BLACKLIST -> {
            if (hiding.mode != IconHidingMode.SHIZUKU_BLACKLIST) {
                bad("避让策略选了黑名单，但图标隐藏模式不是系统图标黑名单", "overlap.mode=BLACKLIST iconHiding.mode=${hiding.mode}")
            }
            if (hiding.systemIcons.isEmpty()) bad("已选择黑名单避让，但未选择要隐藏的系统图标", "iconHiding.systemIcons=[]")
        }
        OverlapMode.STRICT_AVOID -> Unit
    }
    val zones = overlap.calibratedZones
    zones.forEach { zone ->
        if (zone.kind !in CALIBRATABLE_KINDS) bad("校准区种类须为左侧区 / 居中时钟区 / 右侧区", "calibratedZones.kind=${zone.kind}")
        if (zone.startDp < 0 || zone.endDp <= zone.startDp || zone.endDp > TokenBounds.CALIBRATED_ZONE_MAX_DP) {
            bad("校准区须为 0–${TokenBounds.CALIBRATED_ZONE_MAX_DP} dp 内的起止区间", "calibratedZones=${zone.kind} ${zone.startDp}–${zone.endDp}")
        }
        if (!SHA256.matches(zone.geometryFingerprint)) bad("校准区几何指纹须为 64 位十六进制")
    }
    // 起止重叠判定只对结构合法的区间做（上面已各自记过违例，这里不重复报）
    val wellFormed = zones.filter { it.startDp >= 0 && it.startDp < it.endDp }
    wellFormed.sortedBy { it.startDp }.zipWithNext().forEach { (a, b) ->
        if (a.endDp > b.startDp) bad("校准区不得互相重叠", "calibratedZones ${a.kind} ${a.startDp}–${a.endDp} × ${b.kind} ${b.startDp}–${b.endDp}")
    }
    if (zones.isNotEmpty() &&
        (wellFormed.none { it.kind == ZoneKind.LEADING_NOTIFICATION_ICON } || wellFormed.none { it.kind == ZoneKind.TRAILING_SYSTEM_ICON })
    ) {
        bad("校准须同时框选左侧区与右侧区（只校准一侧无法保证另一侧不重叠）")
    }
    if (geometryFingerprint != null && zones.any { it.geometryFingerprint != geometryFingerprint }) {
        bad("校准区与当前显示几何不匹配，请重新校准", "expected=${geometryFingerprint.take(8)}")
    }

    fun checkMethod(feature: FeatureId, method: MethodId, where: String) {
        val known = LaunchRegistry.displaysOf(feature)
        if (method !in known) {
            bad(
                "${feature.label}不支持启动方式「${LaunchRegistry.method(method).label}」",
                "$where: ${feature.name} ← ${method.name}（可选：$known）",
            )
        }
    }
    launch.manualChoice.forEachIndexed { index, choice ->
        checkMethod(choice.feature, choice.method, "manualChoice[$index]")
    }
    if (launch.manualChoice.map { it.feature }.distinct().size != launch.manualChoice.size) {
        bad("手动指定：同一功能只能指定一种方式")
    }
    fun checkOrders(orders: List<FeatureMethodOrder>, where: String) {
        orders.forEachIndexed { index, entry ->
            if (entry.methods.isEmpty()) bad("启动顺序不得为空", "$where[$index] ${entry.feature.name}")
            if (entry.methods.distinct() != entry.methods) bad("启动顺序不得重复", "$where[$index] ${entry.feature.name}: ${entry.methods}")
            entry.methods.forEach { checkMethod(entry.feature, it, "$where[$index]") }
        }
        if (orders.map { it.feature }.distinct().size != orders.size) bad("同一功能只能登记一条启动顺序", where)
    }
    checkOrders(launch.order, "order")
    checkOrders(launch.allowlist, "allowlist")
    if (launch.strategy == LaunchStrategy.MANUAL) {
        contract.features.enabled().forEach { feature ->
            if (launch.manualChoice.none { it.feature == feature }) {
                bad("手动指定策略下，每项已开启的功能都要指定一种方式", "缺少：${feature.label}")
            }
        }
    }
    return v
}

// ── 编解码 ─────────────────────────────────────────────────────────────

/**
 * DC-023 编解码（fail-closed）。
 *
 * 解码三段：① 预检顶层结构（schema / 版本 / 键集合）给出精确人话；
 * ② 严格反序列化（未知键、类型不符、未知枚举一律抛错 → 人话 + 技术细节）；
 * ③ 语义校验 [validateStatusBarContract]，全部违例一并返回。
 *
 * v1.1.0 迁移桥（N-SBAR-002）：旧版（1.0.x）文档**恰好**只有 10 个旧键且没有 `overlap`
 * 时，补默认 [OverlapConfig] 再走严格反序列化，并以 `migrated = true` 返回 ——
 * 迁移事实进诊断并在功能页提示。**迁移不是静默降级**：未知键、坏 JSON、坏版本、
 * 未知枚举照旧拒绝；`overlap` 节里出现未知子键同样拒绝。
 */
object StatusBarContractCodec {

    /** v1.0.x 的 10 个顶层键（迁移桥的识别依据：与它完全相等才算旧版文档）。 */
    private val LEGACY_TOP_KEYS = listOf(
        "schema", "version", "preset", "features", "tokens",
        "lyrics", "icon", "customText", "iconHiding", "launch",
    )

    /** v1.1.0 的 11 个顶层键，不多不少。 */
    private val TOP_KEYS = LEGACY_TOP_KEYS + "overlap"

    private val json = Json {
        // fail-closed：未知键一律拒绝（不静默吞掉，防「写了没生效」）
        ignoreUnknownKeys = false
        isLenient = false
        // 导出自描述：默认值全部显式写出，导入方读到的是完整文档
        encodeDefaults = true
        explicitNulls = true
    }

    fun encode(contract: StatusBarContract): String = json.encodeToString(contract)

    fun decode(raw: String): ContractDecode {
        if (raw.isBlank()) return ContractDecode.Rejected("配置内容为空")
        if (raw.length > MAX_DOCUMENT_CHARS) {
            return ContractDecode.Rejected("配置文件过大（上限 $MAX_DOCUMENT_CHARS 字符）", "length=${raw.length}")
        }
        val root = runCatching { json.parseToJsonElement(raw) }
            .getOrElse { failure ->
                return ContractDecode.Rejected("配置不是合法 JSON", failure.message?.take(200))
            }
        val obj = runCatching { root.jsonObject }
            .getOrElse { return ContractDecode.Rejected("配置顶层必须是对象") }

        val keys = obj.keys
        val legacy = keys == LEGACY_TOP_KEYS.toSet()
        val missing = TOP_KEYS.filter { it !in keys && !(legacy && it == "overlap") }
        val unknown = keys.filter { it !in TOP_KEYS }
        // 旧键齐全但夹带未知键：只差一个 overlap，此时「未知字段」才是真问题，先报它
        val unknownFirst = unknown.isNotEmpty() && missing.all { it == "overlap" }
        if (missing.isNotEmpty() && !unknownFirst) return ContractDecode.Rejected("配置缺少字段：${missing.joinToString("、")}")
        if (unknown.isNotEmpty()) return ContractDecode.Rejected("配置出现未知字段：${unknown.joinToString("、")}")
        fun stringAt(key: String): String? = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val schema = stringAt("schema") ?: return ContractDecode.Rejected("schema 必须是字符串")
        if (schema != STATUS_BAR_SCHEMA) {
            return ContractDecode.Rejected(
                "不是状态栏配置（schema 应为 $STATUS_BAR_SCHEMA）",
                "schema=$schema",
            )
        }
        val versionRaw = stringAt("version") ?: return ContractDecode.Rejected("version 必须是字符串")
        // 版本比较只用 core:common 的 SemVer（AGENTS.md 模块纪律 3，禁手写 split(".")）
        val version = SemVer.parse(versionRaw)
            ?: return ContractDecode.Rejected("版本号不合法（需形如 1.0.0）", "version=$versionRaw")
        if (version.major != STATUS_BAR_CONTRACT_MAJOR) {
            return ContractDecode.Rejected(
                "配置版本 $versionRaw 与本应用不兼容（本应用支持 $STATUS_BAR_CONTRACT_MAJOR.x）",
                "major=${version.major}",
            )
        }

        // 未知枚举 / 类型不符在这里抛出；预检已覆盖结构，剩余错误带技术细节回传
        // 迁移补的避让策略随原图标隐藏模式走：遮罩 / 黑名单用户升级后口径不变
        val document = if (legacy) {
            JsonObject(obj + ("overlap" to json.encodeToJsonElement(OverlapConfig(mode = migratedOverlapMode(obj)))))
        } else {
            obj
        }
        val contract = runCatching { json.decodeFromJsonElement(StatusBarContract.serializer(), document) }
            .getOrElse { failure ->
                val detail = (failure as? SerializationException)?.message ?: failure.message
                return ContractDecode.Rejected("配置字段无法识别（取值或类型不受支持）", detail?.take(240))
            }
        val violations = validateStatusBarContract(contract)
        if (violations.isNotEmpty()) {
            val first = violations.first()
            return ContractDecode.Rejected(
                first.message,
                violations.joinToString(" | ") { "${it.message}（${it.detail ?: "-"}）" }.take(600),
            )
        }
        // 旧版文档补齐了第 11 个键，即已是 v1.1.0 形态：版本号随之钉到 1.1.0，回写时自洽
        return ContractDecode.Ok(if (legacy) contract.copy(version = STATUS_BAR_CONTRACT_VERSION) else contract, migrated = legacy)
    }

    /**
     * 旧文档没有避让节：图标隐藏开着时，避让策略取与其模式一致的那一档
     * （校验要求两者一致；旧版遮罩 / 黑名单用户升级后不被降成严格避让）。
     * 逐项容错读：读不出一律按严格避让，随后的严格反序列化与校验照常把关。
     */
    private fun migratedOverlapMode(obj: JsonObject): OverlapMode {
        fun hiding() = (obj["iconHiding"] as? JsonObject)?.get("mode")?.jsonPrimitive
        fun hidingOn() = (obj["features"] as? JsonObject)?.get("iconHiding")?.jsonPrimitive?.booleanOrNull == true
        fun icons() = (obj["iconHiding"] as? JsonObject)?.get("systemIcons") as? JsonArray
        val mode = hiding()?.contentOrNull
        return when {
            !hidingOn() -> OverlapMode.STRICT_AVOID
            mode == IconHidingMode.OVERLAY_MASK.name -> OverlapMode.MASK
            mode == IconHidingMode.SHIZUKU_BLACKLIST.name && !icons().isNullOrEmpty() -> OverlapMode.BLACKLIST
            else -> OverlapMode.STRICT_AVOID
        }
    }

    /** 文档体量上限（防畸形输入：一份偏好配置远用不到这么长）。 */
    val MAX_DOCUMENT_CHARS = 64 * 1024
}
