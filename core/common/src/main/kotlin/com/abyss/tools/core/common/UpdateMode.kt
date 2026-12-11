package com.abyss.tools.core.common

/**
 * 自更新模式三档（N-UPD-005 · FR-001）：
 *
 *  - [AUTO]：默认，等价 v0.12.22 基线行为 —— 链可用走补丁合成，失败
 *    （合成 / 期望违约）自动回退整包（诚实降级，不惊扰用户）；
 *  - [PATCH]：优先补丁 —— 链不可用即 UNAVAILABLE（禁用主按钮 + 人话
 *    原因），失败**不静默回退整包**（用户明确选择增量，静默改走整包
 *    违背「可选」语义，R7）；UI 提供显式「改用完整包」动作；
 *  - [FULL]：完整包覆盖 —— 不解析 / 不下载任何补丁资产（通道即便带
 *    增量也只走整包）。
 *
 * 纯 JVM 类型源（零 Android 依赖，可单测）；偏好只存字符串
 * （[storageKey]：`auto` / `patch` / `full`），不存 ordinal / 类名 ——
 * 与 [AbyssIndicatorStyle.storageValue] / [MIRROR_AUTO] 同纪律。
 */
enum class UpdateMode(val storageKey: String) {
    AUTO("auto"),
    PATCH("patch"),
    FULL("full"),
    ;

    companion object {

        /** 默认档 = 键缺失 = 老用户 = v0.12.22 基线行为（自动裁决）。 */
        val DEFAULT = AUTO

        /** 持久化键常量（SettingsRepository 与装配处共用，防魔法字符串漂移）。 */
        const val UPDATE_MODE_AUTO_KEY = "auto"

        /**
         * fail-closed 解析：null / 空串 / 未知值（含大小写不符）一律回退
         * [DEFAULT]，不抛、不写回覆盖用户原值（下次读仍回退，与
         * [AbyssIndicatorStyle.from] 同纪律）。
         */
        fun parse(raw: String?): UpdateMode = when (raw) {
            AUTO.storageKey -> AUTO
            PATCH.storageKey -> PATCH
            FULL.storageKey -> FULL
            else -> DEFAULT
        }
    }
}
