package com.abyss.tools.feature.disguise

/**
 * 档案 id → 注入档案的解析（N-SBX-001 宿主侧）。
 *
 * 页面与 Provider 共用同一条解析规则：预置档案优先；id 为 [CUSTOM_ID] 时用
 * 自定义三件（型号 / 品牌 / 指纹）现场拼装 —— 所以「下发自定义档案」后改动
 * 自定义字段，Provider 下次查询即按新值生效，无需重新下发。
 */
object ModelProfileResolver {

    /** 自定义档案的固定 id（[DisguiseSettings.activeInjectProfileId] 的合法取值之一）。 */
    const val CUSTOM_ID = "custom"

    /** 自定义档案未填指纹时的占位指纹（与页面历史默认一致）。 */
    const val DEFAULT_CUSTOM_FINGERPRINT = "custom/build/build:15/AB:1/user/release-keys"

    /**
     * 自定义三件 → 档案（纯函数）。型号为空 = 没有可用的自定义档案，返回 null。
     * 品牌缺省 "custom"；device / product 固定 "custom"（自定义档案不声称更多字段）。
     */
    fun custom(model: String, brand: String, fingerprint: String): ModelProfile? {
        val trimmedModel = model.trim()
        if (trimmedModel.isEmpty()) return null
        val trimmedBrand = brand.trim().ifBlank { "custom" }
        return ModelProfile(
            id = CUSTOM_ID,
            name = trimmedModel,
            brand = trimmedBrand,
            manufacturer = trimmedBrand,
            model = trimmedModel,
            device = "custom",
            product = "custom",
            fingerprint = fingerprint.trim().ifBlank { DEFAULT_CUSTOM_FINGERPRINT },
        )
    }

    /** id → 档案：预置 id 命中即预置；[CUSTOM_ID] 走自定义三件；其余（含空串）→ null。 */
    fun resolve(id: String, settings: DisguiseSettings): ModelProfile? {
        DeviceProfiles.byId(id)?.let { return it }
        if (id != CUSTOM_ID) return null
        return custom(settings.customModel, settings.customBrand, settings.customFingerprint)
    }
}
