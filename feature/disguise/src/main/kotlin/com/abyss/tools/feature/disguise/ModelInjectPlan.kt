package com.abyss.tools.feature.disguise

import org.json.JSONException
import org.json.JSONObject

/**
 * 注入决策（N-SBX-001 · B3）：「宿主 Provider 下发的 JSON → 对这个进程注不注入、注入哪些字段」。
 *
 * 本文件会被加载进**目标 App 进程**：只引用 org.json，不引用 Compose / AndroidX。
 *
 * fail-closed 纪律 —— 以下任一情况都返回 null（不注入），绝不猜测：
 *  - schema 不是 [SCHEMA]（契约不符，可能是不兼容的新旧版本）；
 *  - 当前包名不在 targets 白名单内；
 *  - fields 缺失 / 为空，或全部字段被拒绝。
 * 白名单外 / 禁改 / 空值的字段不静默丢弃，而是进 [rejected] 并计入心跳的失败数，
 * 让宿主 UI 能如实显示「N/M 读回一致」而不是假装全部成功。
 */
data class ModelInjectPlan(
    val packageName: String,
    /** 可写字段（已过滤），key 形如 "MODEL" / "VERSION.INCREMENTAL"。 */
    val fields: Map<String, String>,
    /** 是否深度层（仅作回报用途，字段集合已由 fields 本身决定）。 */
    val deep: Boolean,
    /** 被拒绝的键 → 原因（白名单外 / 禁改 / 空值）。 */
    val rejected: Map<String, String> = emptyMap(),
) {
    companion object {

        /** 注入契约版本（与 ModelSpoofProfileProvider 下发的 schema 一致）。 */
        const val SCHEMA = "abyss-model-inject-v1"

        /**
         * 解析宿主下发的 JSON 并做出决策；坏 JSON / 契约不符一律 null。
         * org.json 在 JVM 单测环境不可用，所以解析只做「取值」，裁决全部交给
         * 纯函数 [decide]。
         */
        fun parse(json: String, packageName: String): ModelInjectPlan? = try {
            val root = JSONObject(json)
            val targets = root.optJSONArray("targets")?.let { arr ->
                List(arr.length()) { arr.optString(it) }
            }
            val fields = linkedMapOf<String, String>()
            root.optJSONObject("fields")?.let { obj ->
                obj.keys().forEach { key -> fields[key] = obj.optString(key) }
            }
            decide(
                schema = root.optString("schema"),
                targets = targets,
                fields = fields,
                packageName = packageName,
                deep = root.optBoolean("deep", false),
            )
        } catch (e: JSONException) {
            null
        }

        /** 纯函数裁决（JVM 可单测）。 */
        fun decide(
            schema: String?,
            targets: List<String>?,
            fields: Map<String, String>?,
            packageName: String,
            deep: Boolean = false,
        ): ModelInjectPlan? {
            if (schema != SCHEMA) return null
            if (packageName.isBlank() || targets.isNullOrEmpty() || packageName !in targets) return null
            if (fields.isNullOrEmpty()) return null
            val usable = linkedMapOf<String, String>()
            val rejected = linkedMapOf<String, String>()
            fields.forEach { (name, value) ->
                when {
                    name == BuildFieldOverride.FORBIDDEN_SDK_INT -> rejected[name] = "禁止改写 SDK_INT"
                    name !in BuildFieldOverride.ALL_FIELDS -> rejected[name] = "白名单外字段"
                    value.isBlank() -> rejected[name] = "空值"
                    else -> usable[name] = value
                }
            }
            if (usable.isEmpty()) return null
            return ModelInjectPlan(packageName = packageName, fields = usable, deep = deep, rejected = rejected)
        }
    }
}
