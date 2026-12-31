package com.abyss.tools.core.device.compat.signed

import java.util.Properties

/** 高水位快照：profileId → 最高 revision（+ 同版本内容指纹——重启后幂等再接收的依据）。 */
data class SignedProfileHighWater(
    val revisions: Map<String, Int>,
    val hashes: Map<String, String>,
)

/**
 * P11-D · 签名档案防回滚高水位的持久化接口（装配层落盘实现；测试注入内存实现）。
 *
 * **诚实边界**：高水位丢失（文件损坏 / 未落盘）会让防回滚检查**失去依据**——这是
 * 放宽方向而非收紧方向，因此实现必须：原子写 + fsync、损坏文件显式上报（而非静默
 * 当作空）、落盘失败抛出。进程重启后 [load] 回填 [SignedProfileStore]。
 */
interface SignedProfileHighWaterStore {
    /** 读取快照；[SignedProfileHighWaterWithHealth.corruptEntries] > 0 表示文件存在但含不可解析条目。 */
    fun load(): SignedProfileHighWaterWithHealth
    fun save(highWater: SignedProfileHighWater)
}

/** 读取结果：快照 + 健康度（损坏条目数——装配层应上报诊断）。 */
data class SignedProfileHighWaterWithHealth(val snapshot: SignedProfileHighWater, val corruptEntries: Int)

/** 内存实现（测试 / 无持久化场景）。 */
class InMemorySignedProfileHighWaterStore : SignedProfileHighWaterStore {
    private var map: SignedProfileHighWater = SignedProfileHighWater(emptyMap(), emptyMap())
    override fun load(): SignedProfileHighWaterWithHealth = SignedProfileHighWaterWithHealth(map, 0)
    override fun save(highWater: SignedProfileHighWater) {
        map = highWater
    }

    companion object {
        private const val HASH_SUFFIX = ".hash"

        /** Properties 文本编解码（文件实现复用——零 JSON 依赖；`id`=revision，`id.hash`=指纹）。 */
        fun encode(highWater: SignedProfileHighWater): String {
            val props = Properties()
            highWater.revisions.forEach { (id, rev) -> props.setProperty(id, rev.toString()) }
            highWater.hashes.forEach { (id, h) -> props.setProperty(id + HASH_SUFFIX, h) }
            val out = java.io.StringWriter()
            props.store(out, "abyss signed-profile high-water")
            return out.toString()
        }

        /** 解码；返回快照与损坏条目数（非整数 / 非法键名计为损坏——不静默吞掉）。 */
        fun decode(text: String): SignedProfileHighWaterWithHealth {
            val props = Properties()
            props.load(java.io.StringReader(text))
            val revisions = LinkedHashMap<String, Int>()
            val hashes = LinkedHashMap<String, String>()
            var corrupt = 0
            for (name in props.stringPropertyNames()) {
                val value = props.getProperty(name)
                if (name.endsWith(HASH_SUFFIX)) {
                    val id = name.removeSuffix(HASH_SUFFIX)
                    if (id.isNotBlank() && value.matches(Regex("^[0-9a-f]{32}$"))) hashes[id] = value else corrupt++
                } else {
                    val rev = value.toIntOrNull()
                    if (rev != null && rev > 0) revisions[name] = rev else corrupt++
                }
            }
            return SignedProfileHighWaterWithHealth(SignedProfileHighWater(revisions, hashes), corrupt)
        }
    }
}
