package com.abyss.tools.core.privilege.backend.ops

/**
 * P11-B · 操作参数 schema（N-RTB-001 FR-019：类型 / 域 / token 级约束——
 * 通道层零自由字符串）。
 *
 * 纪律：[OperationParamsSchema.validate] 是参数进入执行面的**唯一入口**——
 * 未过校验的原始参数不存在 `ValidatedParams` 形态（编译期不可构造）；
 * 敌意输入一律拒绝并给人话（不裁剪、不猜测、不静默降级）。
 */

/** 单参数约束（封闭三形态：token / 枚举 / 有界整数）。 */
sealed class ParamSpec {
    /** 参数名（schema 内唯一——构造期校验）。 */
    abstract val name: String

    /**
     * token 级参数（包名 / 键名 / 路径段等）：默认按 `requireSafeToken` 口径
     * （白名单字符集 `[A-Za-z0-9._:-]+`，无空白 / 无元字符 / 无插值），可按
     * 操作评审收窄（自定义 pattern 不得放宽超出 SAFE_TOKEN_RE）。
     */
    data class Token(
        override val name: String,
        val pattern: Regex = SAFE_TOKEN_RE,
    ) : ParamSpec() {
        init {
            // 收窄允许（更严的自定义 pattern），放宽拒绝：pattern 必须锚定、
            // 且不得含通配放宽结构（.*/[^ 只会放大域——出现即构造期拒绝）
            val p = pattern.pattern
            require(p.startsWith("^") && p.endsWith("$")) {
                "token 参数 $name 的 pattern 必须锚定（^…$）"
            }
            require(!p.contains(".*") && !p.contains(".+") && !p.contains("[^")) {
                "token 参数 $name 的 pattern 不得含通配放宽（.*/[^ 禁止——只能白名单收窄）"
            }
        }
    }

    /**
     * P11-D（F-4 NOTE-4）：绝对路径参数（如 `apkPath`）——白名单字符集 + 必须以 `/`
     * 开头 + **禁携 `..` 段**（路径穿越即拒）。只描述形态；路径的**来源等值**
     * （类路径 = 本 APK）由引擎阶段 0 的 [com.abyss.tools.core.privilege.backend.rootsu.ApkPathInvariant]
     * 对照宿主注入事实断言，不在参数层。
     */
    data class AbsolutePath(
        override val name: String,
        val pattern: Regex = ABSOLUTE_PATH_RE,
    ) : ParamSpec() {
        init {
            val p = pattern.pattern
            require(p.startsWith("^") && p.endsWith("$")) { "路径参数 $name 的 pattern 必须锚定（^…$）" }
            require(!p.contains(".*") && !p.contains(".+") && !p.contains("[^")) {
                "路径参数 $name 的 pattern 不得含通配放宽（.*/[^ 禁止——只能白名单）"
            }
        }
    }

    /** 枚举域参数（只允许登记过的字面值）。 */
    data class EnumValue(
        override val name: String,
        val allowed: Set<String>,
    ) : ParamSpec() {
        init {
            require(allowed.isNotEmpty()) { "枚举参数 $name 的取值域不得为空" }
            require(allowed.all { it.matches(SAFE_TOKEN_RE) }) { "枚举参数 $name 含非安全字面值" }
        }
    }

    /** 有界整数参数（数值夹取由调用方语义决定——schema 只认域内值，越界拒绝）。 */
    data class BoundedInt(
        override val name: String,
        val min: Int,
        val max: Int,
    ) : ParamSpec() {
        init {
            require(min <= max) { "整数参数 $name 区间非法（min=$min > max=$max）" }
        }
    }

    companion object {
        /**
         * token 安全上限口径（SEC-003 `requireSafeToken` 同源）：白名单字符集，
         * 排除空白 / 引号 / 反引号 / `$()` 插值 / 管道与重定向元字符 / 换行。
         */
        val SAFE_TOKEN_RE: Regex = Regex("^[A-Za-z0-9._:-]{1,128}$")

        /** 绝对路径白名单（Android 包代码路径形态：`/data/app/~~…/pkg-…/base.apk`——含 `~ = +`）。 */
        val ABSOLUTE_PATH_RE: Regex = Regex("^/[A-Za-z0-9._+~=/-]{1,512}$")

        /** token 敌意样本（单测与审计对照矩阵——出现即拒绝）。 */
        val HOSTILE_SAMPLES: List<String> = listOf(
            "a;rm -rf x", "a && b", "a | b", "a;b", "`x`", "\$(id)", "\${X}",
            "a>b", "a<b", "a\"b", "a'b", "a\nb", " a", "a ", "é包名", "a#b",
        )
    }
}

/** 已过 schema 校验的参数值对象（**唯一构造入口** = [OperationParamsSchema.validate]）。 */
data class ValidatedParams internal constructor(
    /** 原始字符串入参（按 spec 语义解释由执行面消费）。 */
    val values: Map<String, String>,
) {
    /** 已校验 token 参数读取（schema 保证存在性与安全性）。 */
    fun token(name: String): String = values.getValue(name)

    /** 已校验整数参数读取（schema 保证可解析与域内）。 */
    fun int(name: String): Int = values.getValue(name).toInt()
}

/** 参数 schema（参数名唯一 + 校验入口唯一）。 */
data class OperationParamsSchema(val specs: List<ParamSpec>) {
    private val byName: Map<String, ParamSpec> = specs.associateBy { it.name }

    init {
        require(specs.size == byName.size) {
            "参数名重复：${specs.groupBy { it.name }.filterValues { it.size > 1 }.keys}"
        }
    }

    /** 无参操作的空 schema（只读固定命令类操作的常态）。 */
    companion object {
        val EMPTY = OperationParamsSchema(emptyList())
    }

    /**
     * 校验原始入参（fail-closed）：
     *  - 多余键拒绝（未知参数不静默丢弃——无约束透传是红线 12）；
     *  - 缺失键拒绝；
     *  - 逐键过域约束（token 白名单 / 绝对路径白名单 / 枚举域 / 整数域）。
     *
     * @return 合法 → [ValidatedParams]；非法 → 人话错误（左值）。
     */
    fun validate(raw: Map<String, String>): Result<ValidatedParams> {
        val unknown = raw.keys - byName.keys
        if (unknown.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("未知参数：${unknown.sorted()}（目录未登记——拒绝）"))
        }
        val values = LinkedHashMap<String, String>()
        for (spec in specs) {
            val v = raw[spec.name]
                ?: return Result.failure(IllegalArgumentException("缺失参数：${spec.name}"))
            when (spec) {
                is ParamSpec.Token ->
                    if (!spec.pattern.matches(v)) {
                        return Result.failure(
                            IllegalArgumentException("参数 ${spec.name} 含非法字符（白名单 ${spec.pattern}）：拒绝"),
                        )
                    }
                is ParamSpec.AbsolutePath ->
                    if (!spec.pattern.matches(v) || v.split('/').any { it == ".." }) {
                        return Result.failure(
                            IllegalArgumentException("参数 ${spec.name} 不是合法绝对路径（白名单 ${spec.pattern}，禁携 ..）：拒绝"),
                        )
                    }
                is ParamSpec.EnumValue ->
                    if (v !in spec.allowed) {
                        return Result.failure(
                            IllegalArgumentException("参数 ${spec.name} 超出取值域（允许 ${spec.allowed.sorted()}）"),
                        )
                    }
                is ParamSpec.BoundedInt -> {
                    val n = v.toIntOrNull()
                        ?: return Result.failure(IllegalArgumentException("参数 ${spec.name} 非整数：$v"))
                    if (n < spec.min || n > spec.max) {
                        return Result.failure(
                            IllegalArgumentException("参数 ${spec.name} 超出域 [$spec.min, ${spec.max}]：$n"),
                        )
                    }
                }
            }
            values[spec.name] = v
        }
        return Result.success(ValidatedParams(values))
    }
}
