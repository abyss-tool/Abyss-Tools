package com.abyss.tools.core.shell

/**
 * 伪装多路命令编排（N-DSG-003，纯 Kotlin、零 Android 依赖 —— 可单测）。
 *
 * 补齐报告第六章「策略路由」里此前空白的两条路：SystemUI Demo Mode 广播（P 层，
 * 截图级）与真 CarrierConfig override（R 层，配置真值）。与 [ShizukuCommands] 同层，
 * 只做「命令形态 + 输出解析」，不执行、不写持久化、不碰系统 I/O —— 真实执行经
 * [VerifiedShellActions] 的 VerifiedAction(apply→verify→rollback)，判定经 core:common
 * 的 EffectJudgement（R 层必须 appReadOk 才 APPLIED）。
 *
 * 两条硬纪律（来自 AOSP 一手资料与报告纠偏，必须随代码保留）：
 *  1. Demo Mode：`Broadcast completed: result=0` 只证明广播送达，**不证明 SystemUI
 *     处理**（门禁位关闭 / OEM 移除接收器时同样 result=0）；生效证据只能取像素层。
 *     门禁位 `sysui_demo_allowed` 是持久 Settings.Global，`exit` 不复位，恢复必须
 *     读原值写回（未设则删除）。
 *  2. CarrierConfig：datatype 枚举 AOSP 钉死 1x/3g/4g/e/g/h/lte/roam，无 5G；
 *     key 后缀决定值类型，`dumpsys carrier_config` 回读相等才算 configOk，声明 R 层
 *     还需 App 读数（getLevel 变化、getDbm 不变）才 APPLIED —— 绝不「自洽即满分」。
 *
 * 合规边界（报告第十章）：文件内所有命令仅用于自有设备的显示 / 配置自检与截图；
 * 禁止用于绕过任何 App 风控、地区限制或账号判定。
 */

// ── SystemUI Demo Mode（P 层：仅像素 / 截图级）────────────────────────────

/**
 * AOSP Demo Mode 广播协议（`packages/SystemUI/docs/demo_mode.md`）。
 *
 * action 固定为 `com.android.systemui.demo`，命令以 string extra 下发；参数一律走
 * 本对象的枚举白名单（fail-closed：非法 datatype / 时钟就地拒绝，绝不拼任意串）。
 */
object DemoModeCommands {

    /** 广播 action（AOSP 固定值，不接受覆写）。 */
    const val ACTION = "com.android.systemui.demo"

    /** 门禁位（Settings.Global，持久；`exit` 只还状态栏，不复位此位）。 */
    const val GATE_SETTING = "sysui_demo_allowed"

    /**
     * 移动数据图标 datatype 白名单（AOSP 枚举）。**无 5G/5G-A**：官方明确传入其它
     * 值的行为是「隐藏图标」而非「显示 5G」；5G 文案只能靠 Overlay 覆盖层。
     */
    enum class DataType(val value: String) {
        ONE_X("1x"), THREE_G("3g"), FOUR_G("4g"), EDGE("e"), GPRS("g"),
        HSPA("h"), LTE("lte"), ROAMING("roam"),
    }

    /** 状态栏图标槽位（status 子命令；show/hide 二值）。 */
    enum class StatusSlot(val key: String) {
        VOLUME("volume"), BLUETOOTH("bluetooth"), LOCATION("location"),
        ALARM("alarm"), SYNC("sync"), TTY("tty"), ERI("eri"),
        MUTE("mute"), SPEAKERPHONE("speakerphone"),
    }

    /** 音量槽固定图标（AOSP：silent/vibrate，其它值隐藏）。 */
    enum class VolumeIcon(val value: String) { SILENT("silent"), VIBRATE("vibrate") }

    /** 蓝牙槽固定图标（AOSP：connected/disconnected，其它值隐藏）。 */
    enum class BluetoothIcon(val value: String) { CONNECTED("connected"), DISCONNECTED("disconnected") }

    /** 状态栏样式（bars mode；AOSP 三值）。 */
    enum class BarsMode(val value: String) {
        OPAQUE("opaque"), TRANSLUCENT("translucent"), SEMI_TRANSPARENT("semi-transparent"),
    }

    /** 打开门禁位（持久写；恢复时读原值写回）。 */
    fun enableGate(): String = "settings put global $GATE_SETTING 1"

    /** 读门禁位原值（恢复用；"null" 字面量 = 未设）。 */
    fun readGate(): String = "settings get global $GATE_SETTING"

    /**
     * 恢复门禁位：未设（null / "null"）→ 删除覆写项；否则写回原值。
     * 原值经 [ShizukuCommands.requireSafeToken] 门禁（只允许 0/1 形态的安全 token）。
     */
    fun restoreGate(original: String?): String =
        if (original.isNullOrBlank() || original.trim() == "null") {
            "settings delete global $GATE_SETTING"
        } else {
            "settings put global $GATE_SETTING ${ShizukuCommands.requireSafeToken(original.trim(), "门禁位原值")}"
        }

    /** 进入 demo mode（须在其他 demo 指令之前；实测非 exit 指令会自动进入）。 */
    fun enter(): String = "am broadcast -a $ACTION -e command enter"

    /** 退出 demo mode：状态栏交还系统驱动（不复位门禁位）。 */
    fun exit(): String = "am broadcast -a $ACTION -e command exit"

    /** 电量图标：level 0-100 / plugged / powersave。 */
    fun battery(level: Int, plugged: Boolean, powerSave: Boolean): String =
        "am broadcast -a $ACTION -e command battery" +
            " -e level ${level.coerceIn(0, 100)}" +
            " -e plugged $plugged" +
            " -e powersave $powerSave"

    /** Wi-Fi 图标（show + level 0-4）。 */
    fun wifi(level: Int): String =
        "am broadcast -a $ACTION -e command network -e wifi show -e level ${level.coerceIn(0, 4)}"

    /** 移动信号图标（datatype 白名单 + level 0-4）。 */
    fun mobile(dataType: DataType, level: Int): String =
        "am broadcast -a $ACTION -e command network -e mobile show" +
            " -e datatype ${dataType.value} -e level ${level.coerceIn(0, 4)}"

    /** 状态栏槽位 show（仅白名单槽位）。 */
    fun showSlot(slot: StatusSlot): String =
        "am broadcast -a $ACTION -e command status -e ${slot.key} show"

    /** 状态栏槽位 hide（仅白名单槽位）。 */
    fun hideSlot(slot: StatusSlot): String =
        "am broadcast -a $ACTION -e command status -e ${slot.key} hide"

    /** 音量槽固定图标（白名单枚举）。 */
    fun volumeIcon(icon: VolumeIcon): String =
        "am broadcast -a $ACTION -e command status -e volume ${icon.value}"

    /** 蓝牙槽固定图标（白名单枚举）。 */
    fun bluetoothIcon(icon: BluetoothIcon): String =
        "am broadcast -a $ACTION -e command status -e bluetooth ${icon.value}"

    /** 状态栏样式（白名单枚举）。 */
    fun bars(mode: BarsMode): String =
        "am broadcast -a $ACTION -e command bars -e mode ${mode.value}"

    /** 隐藏通知图标（截图场景真正有感的一项）。 */
    fun hideNotifications(): String =
        "am broadcast -a $ACTION -e command notifications -e visible false"

    /** 显示通知图标（恢复）。 */
    fun showNotifications(): String =
        "am broadcast -a $ACTION -e command notifications -e visible true"

    /** 时钟 HHmm（24h，4 位数字，fail-closed 校验）。 */
    fun clock(hhmm: String): String {
        require(HHMM.matches(hhmm)) { "非法时钟（需 24h HHmm）：$hhmm" }
        return "am broadcast -a $ACTION -e command clock -e hhmm $hhmm"
    }

    /** 能力探测：门禁位读回（只读；不能用 result=0 替代像素探测）。 */
    fun probeGate(): String = readGate()

    /** 广播输出裁决（诚实）：送达 ≠ 生效；被拒与无法判定分开。 */
    enum class BroadcastOutcome { DELIVERED, DENIED, UNKNOWN }

    fun parseBroadcast(output: String): BroadcastOutcome {
        val text = output.trim()
        return when {
            text.contains("Permission Denial", ignoreCase = true) -> BroadcastOutcome.DENIED
            text.contains("Broadcast completed: result=0", ignoreCase = true) -> BroadcastOutcome.DELIVERED
            else -> BroadcastOutcome.UNKNOWN
        }
    }

    /** 门禁位解析：1=开 / 0 或 null=关 / 其它=无法判定。 */
    fun parseGateEnabled(output: String): Boolean? = when (output.trim()) {
        "1" -> true
        "0", "null" -> false
        else -> null
    }

    private val HHMM = Regex("^([01]\\d|2[0-3])[0-5]\\d$")
}

// ── CarrierConfig override（R 层：配置真值 / 需 appReadOk 才 Applied）───────

/**
 * 真 CarrierConfig 覆盖命令编排，全部按 AOSP `TelephonyShellCommand`（`cmd phone cc`）的真实语法：
 *
 * ```
 * cc get-value [-s SLOT_ID] [KEY]
 * cc set-value [-s SLOT_ID] [-p] KEY [NEW_VALUE...]
 * cc clear-values [-s SLOT_ID]
 * ```
 *  - `-s` 后面是 **SIM 卡槽号**（slot id），不是订阅 ID；省略即默认语音订阅；
 *  - 数组类型的值按**空格分隔的多个参数**传入（例如 `-110 -90 -80 -65`），不是 `[a,b,c]`；
 *  - `-p` 才落持久位，本仓一律不用（Android 16+ 会打崩 com.android.phone）；
 *  - 没有「按 key 清除」的子命令，`clear-values` 会清空全部覆盖 —— 恢复时把写前读到的原值写回；
 *  - `get-value KEY` 的输出是 `KEY  TYPE  value`（`String.format("%-70s %-15s %s")`）。
 *
 * 此前版本的 `cmd phone cc set-value -s <subId>`（把订阅 ID 当卡槽号）、`cc clear-value`、
 * `cmd carrier_config set-override`、`dumpsys carrier_config --sub` 在 AOSP 里都不存在
 * （真实输出审计修正）。
 *
 * key 白名单钉死两项（fail-closed：不接受任意系统 key）。
 */
object CarrierConfigCommands {

    /** 5G NR SSRSRP 门限（AOSP SignalThresholdInfo 口径；int array）。 */
    const val KEY_SSRSRP = "5g_nr_ssrsrp_thresholds_int_array"

    /** 信号强度放大开关（bool）。 */
    const val KEY_INFLATE = "inflate_signal_strength_bool"

    /** 允许写入的 key 白名单（新增需同步单测与规格）。 */
    val ALLOWED_KEYS = setOf(KEY_SSRSRP, KEY_INFLATE)

    /** 写前快照：回读到的值 / null（读不到）；恢复时据此写回。 */
    data class Snapshot(val key: String, val original: String?)

    /** 能力探测：列出平台服务，确认 `phone` 命令是否存在。 */
    fun probeCommands(): String = "cmd -l"

    /** 帮助探测（输出含 set-value 才认为通道可用）。 */
    fun probePhoneHelp(): String = "cmd phone cc help"

    /** 回读：`cmd phone cc get-value [-s SLOT] KEY`。 */
    fun read(slotId: Int?, key: String): String =
        "cmd phone cc get-value${slotArg(slotId)} ${safeKey(key)}"

    /** 写入：`cmd phone cc set-value [-s SLOT] KEY VALUE...`（值按空格分词，每个词过安全门禁）。 */
    fun setValue(slotId: Int?, key: String, value: String): String {
        val tokens = value.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        require(tokens.isNotEmpty()) { "CarrierConfig 值不能为空" }
        return "cmd phone cc set-value${slotArg(slotId)} ${safeKey(key)} ${tokens.joinToString(" ") { safeToken(it) }}"
    }

    /** 恢复单 key：把写前读到的原值写回；读不到原值时无能为力，返回 null（调用方如实提示）。 */
    fun restore(slotId: Int?, snapshot: Snapshot): String? =
        snapshot.original?.takeIf { it.isNotBlank() }?.let { setValue(slotId, snapshot.key, it) }

    /** 探测解析：`cmd -l` 输出含 phone 才判通道存在。 */
    fun parseCommandsAvailable(listOutput: String): Boolean =
        listOutput.lineSequence().map { it.trim() }.any { it == "phone" }

    /** 帮助探测解析：含 set-value 才认为 shell 直写通道可用。 */
    fun parseShellWritable(helpOutput: String): Boolean =
        helpOutput.contains("set-value", ignoreCase = true)

    /**
     * 回读解析：`cmd phone cc get-value KEY` 的输出形如 `KEY  TYPE  value`；找不到返回 null
     * （读不到 ≠ 未设，绝不猜）。值按空白归一化（数组各元素以单个空格相连）。
     */
    fun parseValue(output: String, key: String): String? {
        val wanted = safeKey(key)
        val pattern = Regex("^\\s*" + Regex.escape(wanted) + "\\s+[A-Z_]+\\s+(.*)$")
        output.lineSequence().forEach { raw ->
            pattern.find(raw)?.let { match ->
                return match.groupValues[1].trim().split(Regex("\\s+")).joinToString(" ").ifEmpty { null }
            }
        }
        return null
    }

    /** 写后回读裁决：写入值 / 回读值按空白归一化后逐字相等（fail-closed，不猜 OEM 是否消费）。 */
    fun verifyWritten(expected: String, readBack: String?): Boolean {
        fun normalize(value: String): String = value.trim().split(Regex("\\s+")).joinToString(" ")
        return readBack != null && normalize(readBack) == normalize(expected)
    }

    private fun slotArg(slotId: Int?): String = slotId?.let { " -s ${it.coerceIn(0, 3)}" } ?: ""

    private fun safeKey(key: String): String {
        require(key in ALLOWED_KEYS) { "非法 CarrierConfig key（不在白名单）：$key" }
        return key
    }

    /** 值安全门禁：只放行整数 / 布尔文本（拒绝 shell 元字符）。 */
    private fun safeToken(token: String): String {
        require(SAFE_TOKEN.matches(token)) { "非法 CarrierConfig 值（含禁用字符）：$token" }
        return token
    }

    private val SAFE_TOKEN = Regex("^[A-Za-z0-9_-]+$")
}
