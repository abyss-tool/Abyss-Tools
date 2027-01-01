package com.abyss.tools.feature.disguise

import android.os.Build
import java.lang.reflect.Field

/**
 * Build 字段覆写引擎（N-SBX-001 · 应用层机型伪装的执行内核）。
 *
 * 本文件会被加载进**目标 App 进程**（经 LSPatch / LSPosed 的模块入口），所以：
 *  - 只引用 android.* 与 java.*，绝不引用 Compose / AndroidX UI；
 *  - 绝不修改 `Build.VERSION.SDK_INT` —— 改它会直接弄坏目标 App；
 *  - 每个字段独立 try/catch，失败只记录、不中断其它字段，更不抛到宿主进程。
 *
 * 同一引擎在本应用进程内也能跑：「注入引擎自检」用 snapshot → apply → 读回比对
 * → restore 在本机真实证明反射写入可行（不依赖 LSPatch）；CI 模拟器仪器化用例
 * （app/androidTest BuildFieldOverrideInstrumentedTest）是它的自动化证据。
 *
 * 为什么反射写 static final 可行：Build.* 是「运行期由系统属性初始化」的普通
 * static final String（没有 ConstantValue，编译器不会内联），ART 对已 setAccessible
 * 的字段不禁止反射写入 —— 这正是 Xposed 生态各类机型伪装模块的通行做法。
 */
object BuildFieldOverride {

    /** 标准层（deep=false）：6 个核心 Build 字段。 */
    val STANDARD_FIELDS: List<String> = listOf(
        "BRAND", "MANUFACTURER", "MODEL", "DEVICE", "PRODUCT", "FINGERPRINT",
    )

    /** 深度层（deep=true）在标准层之上追加的 8 个字段。 */
    val DEEP_EXTRA_FIELDS: List<String> = listOf(
        "HARDWARE", "BOARD", "BOOTLOADER", "ID", "TAGS", "DISPLAY",
        "VERSION.INCREMENTAL", "VERSION.RELEASE",
    )

    /** 全部可写白名单（[apply] 只接受这张表里的键，其余一律拒绝）。 */
    val ALL_FIELDS: List<String> = STANDARD_FIELDS + DEEP_EXTRA_FIELDS

    /** 禁止改写的字段（int 类型；改它会让目标 App 的系统版本判定与真实运行环境脱节）。 */
    const val FORBIDDEN_SDK_INT = "VERSION.SDK_INT"

    private const val VERSION_PREFIX = "VERSION."

    /**
     * 档案 → Build 字段表；key 形如 "MODEL" 或 "VERSION.INCREMENTAL"（纯函数，
     * JVM 可单测）。深度层按键顺序稳定（LinkedHashMap），便于审计与读回比对。
     */
    fun fieldMap(profile: ModelProfile, deep: Boolean): Map<String, String> {
        val map = linkedMapOf(
            "BRAND" to profile.brand,
            "MANUFACTURER" to profile.manufacturer,
            "MODEL" to profile.model,
            "DEVICE" to profile.device,
            "PRODUCT" to profile.product,
            "FINGERPRINT" to profile.fingerprint,
        )
        if (deep) {
            map["HARDWARE"] = profile.hardware
            map["BOARD"] = profile.board
            map["BOOTLOADER"] = profile.bootloader
            map["ID"] = profile.buildId
            map["TAGS"] = profile.tags
            // Build.DISPLAY 在 AOSP 上默认等于 Build.ID；档案未单独给出时沿用同一
            // 推导，避免写入空串造成「系统版本号为空」的明显破绽。
            map["DISPLAY"] = profile.display.ifBlank { profile.buildId }
            // 指纹第 5 段形态是「incremental:构建类型」（如 12838999:user），
            // ModelProfile 的默认派生带着 :user 后缀；真正的 Build.VERSION.INCREMENTAL
            // 只有冒号前的部分，这里剥掉以免注入出带后缀的假增量版本。
            map["VERSION.INCREMENTAL"] = profile.versionIncremental.substringBefore(':')
            map["VERSION.RELEASE"] = profile.androidRelease
        }
        return map
    }

    /**
     * 一次写入的回执：成功键列表 + 失败键 →「异常类名: 消息」。两者互斥且合起来
     * 恰为输入键集（含被白名单 / 禁改名单拒绝的键）。
     */
    data class OverrideReport(val applied: List<String>, val failed: Map<String, String>) {
        val total: Int get() = applied.size + failed.size
    }

    /**
     * 反射写入（每个字段独立 try/catch，失败记入 [OverrideReport.failed]，不中断）。
     * 拒绝三类输入并如实记为失败：禁改字段 / 白名单外字段 / 空值。
     */
    fun apply(map: Map<String, String>): OverrideReport = write(map, rejectBlank = true)

    /**
     * 按 [snapshot] 恢复原值。恢复永远合法 —— 哪怕原值就是空串（部分构建的
     * VERSION.INCREMENTAL 本为空），因此恢复路径不做空值拒绝。
     */
    fun restore(snapshot: Map<String, String>): OverrideReport = write(snapshot, rejectBlank = false)

    private fun write(map: Map<String, String>, rejectBlank: Boolean): OverrideReport {
        val applied = mutableListOf<String>()
        val failed = linkedMapOf<String, String>()
        map.forEach { (name, value) ->
            val rejection = when {
                name == FORBIDDEN_SDK_INT -> "IllegalArgumentException: 禁止改写 $FORBIDDEN_SDK_INT（会弄坏目标 App）"
                name !in ALL_FIELDS -> "IllegalArgumentException: 非白名单字段 $name"
                rejectBlank && value.isBlank() -> "IllegalArgumentException: 空值拒绝写入 $name"
                else -> null
            }
            if (rejection != null) {
                failed[name] = rejection
                return@forEach
            }
            try {
                val field = resolveField(name)
                field.isAccessible = true
                field.set(null, value)
                applied += name
            } catch (e: Throwable) {
                // 决策注释（fail-closed）：单字段失败只记录，不中断其它字段，更不向
                // 宿主（第三方 App 进程）抛出 —— 注入模块绝不能弄崩目标应用。
                failed[name] = "${e.javaClass.simpleName}: ${e.message ?: ""}"
            }
        }
        return OverrideReport(applied, failed)
    }

    /**
     * 读取当前真值（只收白名单内的 String 字段）。读不到的字段不进快照 ——
     * restore 也就不会碰它：宁可少恢复，也不凭空猜一个原值。
     */
    fun snapshot(keys: Collection<String>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        keys.forEach { name ->
            if (name !in ALL_FIELDS) return@forEach
            try {
                val field = resolveField(name)
                field.isAccessible = true
                val value = field.get(null) as? String ?: return@forEach
                out[name] = value
            } catch (e: Throwable) {
                // 决策注释：读失败 = 该字段不可恢复，跳过即可（上面已说明为何不猜）。
            }
        }
        return out
    }

    /**
     * 读回比对：返回「当前值 ≠ 期望值（或读不到）」的键；空列表 = 全部读回一致。
     * 注入模块与自检共用它做断言 —— 写入成功不等于生效，读回一致才算。
     */
    fun mismatches(expected: Map<String, String>): List<String> {
        val current = snapshot(expected.keys)
        return expected.keys.filter { current[it] != expected[it] }
    }

    private fun resolveField(name: String): Field =
        if (name.startsWith(VERSION_PREFIX)) {
            Build.VERSION::class.java.getDeclaredField(name.removePrefix(VERSION_PREFIX))
        } else {
            Build::class.java.getDeclaredField(name)
        }
}
