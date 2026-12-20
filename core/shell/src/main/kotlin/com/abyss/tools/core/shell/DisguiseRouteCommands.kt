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
 * 真 CarrierConfig 覆盖命令编排（报告第六章 `CarrierConfigShell` / `CarrierConfigDelegate`）。
 *
 * 两条 shell 通道（E 层能力探测后择一，三星等机型对 shell 侧拒绝 → 降级到委托）：
 *  - `cmd phone cc set-value -s <subId> <key> <value>`（shell 直写）；
 *  - `cmd carrier_config set-override --sub <subId> <key> <value>`（更贴近 loader）。
 * 回读统一走 `dumpsys carrier_config --sub <subId>`；写前快照用于逆序恢复
 * （只撤本次写入的 key，不调批量 `clear-values`）。
 *
 * key 白名单钉死报告涉及的两项（fail-closed：不接受任意系统 key），值类型由 key
 * 后缀决定（`_int_array` / `_bool`）；R 层判定所需 App 读数证据由实现侧取
 * `getLevel()`（变化）—— 不用 `getDbm()`（阈值映射下不变是预期行为）。
 */
object CarrierConfigCommands {

    /** 5G NR SSRSRP 门限（AOSP SignalThresholdInfo 口径；int array）。 */
    const val KEY_SSRSRP = "5g_nr_ssrsrp_thresholds_int_array"

    /** 信号强度放大开关（bool）。 */
    const val KEY_INFLATE = "inflate_signal_strength_bool"

    /** 允许写入的 key 白名单（报告范围；新增需同步单测与规格）。 */
    val ALLOWED_KEYS = setOf(KEY_SSRSRP, KEY_INFLATE)

    /** 写前快照：回读到的值 / null（未设）；恢复时据此写回或删除。 */
    data class Snapshot(val key: String, val original: String?)

    /** 能力探测：列出平台服务，确认 `phone` / `carrier_config` 命令是否存在。 */
    fun probeCommands(): String = "cmd -l"

    /** shell 通道帮助探测（输出含 set-value 才认为该通道可用）。 */
    fun probePhoneHelp(): String = "cmd phone cc help"

    /** 回读指定订阅的 CarrierConfig。 */
    fun read(subId: Int): String = "dumpsys carrier_config --sub ${safeSubId(subId)}"

    /** shell 直写（key 白名单 + 值安全门禁）。 */
    fun setValue(subId: Int, key: String, value: String): String =
        "cmd phone cc set-value -s ${safeSubId(subId)} ${safeKey(key)} ${safeValue(value)}"

    /** shell 直写回退 wrapper（key 白名单 + 值安全门禁）。 */
    fun setOverride(subId: Int, key: String, value: String): String =
        "cmd carrier_config set-override --sub ${safeSubId(subId)} ${safeKey(key)} ${safeValue(value)}"

    /** 恢复单 key：原值存在则写回，未设则 clear（只撤本次写入，不批量清空）。 */
    fun restore(subId: Int, snapshot: Snapshot): String {
        val key = safeKey(snapshot.key)
        val original = snapshot.original
        return if (original.isNullOrBlank() || original == "null") {
            "cmd phone cc clear-value -s ${safeSubId(subId)} $key"
        } else {
            "cmd phone cc set-value -s ${safeSubId(subId)} $key ${safeValue(original)}"
        }
    }

    /** 探测解析：`cmd -l` 输出含 phone/carrier_config 才判通道存在。 */
    fun parseCommandsAvailable(listOutput: String): Boolean {
        val text = listOutput.lineSequence().map { it.trim() }.toSet()
        return "phone" in text || "carrier_config" in text
    }

    /** 帮助探测解析：含 set-value 才认为 shell 直写通道可用。 */
    fun parseShellWritable(helpOutput: String): Boolean =
        helpOutput.contains("set-value", ignoreCase = true)

    /**
     * 回读解析：在 `dumpsys carrier_config` 输出里找 `<key>=<value>`（或带空格），
     * 找不到返回 null（读不到 ≠ 未设，绝不猜）。
     */
    fun parseValue(dump: String, key: String): String? {
        val wanted = safeKey(key)
        dump.lineSequence().forEach { raw ->
            val line = raw.trim()
            val idx = line.indexOf('=')
            if (idx > 0 && line.substring(0, idx).trim() == wanted) {
                return line.substring(idx + 1).trim().ifEmpty { null }
            }
        }
        return null
    }

    /** 写后回读裁决：原值 / 回读值逐字相等（fail-closed，不猜 OEM 是否消费）。 */
    fun verifyWritten(expected: String, readBack: String?): Boolean = readBack == expected

    private fun safeSubId(subId: Int): Int = subId.coerceAtLeast(0)

    private fun safeKey(key: String): String {
        require(key in ALLOWED_KEYS) { "非法 CarrierConfig key（不在白名单）：$key" }
        return key
    }

    /** 值安全门禁：只放行 [A-Za-z0-9_,\\[\\]-]（整数 / bool / int array，拒绝 shell 元字符）。 */
    private fun safeValue(value: String): String {
        require(SAFE_VALUE.matches(value.trim())) { "非法 CarrierConfig 值（含禁用字符）：$value" }
        return value.trim()
    }

    private val SAFE_VALUE = Regex("^[A-Za-z0-9_\\[\\],-]+$")
}
