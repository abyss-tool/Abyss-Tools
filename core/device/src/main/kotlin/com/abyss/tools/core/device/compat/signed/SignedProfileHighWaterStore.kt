package com.abyss.tools.core.device.compat.signed

import java.util.Properties

/**
 * P11-D · 签名档案防回滚高水位的持久化接口（装配层落盘实现；测试注入内存实现）。
 *
 * 语义：键 = profileId，值 = 已接收最高 revision；进程重启后 [load] 回填
 * [SignedProfileStore]，否则重启即可回放旧版本档案。
 */
interface SignedProfileHighWaterStore {
    fun load(): Map<String, Int>
    fun save(highWater: Map<String, Int>)
}

/** 内存实现（测试 / 无持久化场景）。 */
class InMemorySignedProfileHighWaterStore : SignedProfileHighWaterStore {
    private var map: Map<String, Int> = emptyMap()
    override fun load(): Map<String, Int> = map
    override fun save(highWater: Map<String, Int>) {
        map = highWater
    }

    companion object {
        /** Properties 文本编解码（文件实现复用——零 JSON 依赖，键值均为受限字符集）。 */
        fun encode(highWater: Map<String, Int>): String {
            val props = Properties()
            highWater.forEach { (id, rev) -> props.setProperty(id, rev.toString()) }
            val out = java.io.StringWriter()
            props.store(out, "abyss signed-profile high-water")
            return out.toString()
        }

        fun decode(text: String): Map<String, Int> {
            val props = Properties()
            props.load(java.io.StringReader(text))
            val result = LinkedHashMap<String, Int>()
            for (name in props.stringPropertyNames()) {
                // 理由：坏条目（非整数）按不可信跳过——高水位回填只增不减，缺失只会让
                // 该档案更难被接收（fail-closed 方向），绝不会放宽
                val rev = props.getProperty(name).toIntOrNull() ?: continue
                if (rev > 0) result[name] = rev
            }
            return result
        }
    }
}
