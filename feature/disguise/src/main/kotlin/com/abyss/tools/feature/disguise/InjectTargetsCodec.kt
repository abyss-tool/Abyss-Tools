package com.abyss.tools.feature.disguise

/**
 * 注入目标白名单的持久化编解码（N-SBX-001 · B5，纯 Kotlin 可单测）。
 *
 * 包名不含空白与换行，所以与 [DisguiseSettings.savedSpots] 同款用换行拼接即可
 * 无歧义往返；坏行（空白项）解码时直接丢弃，不猜测。
 */
object InjectTargetsCodec {

    /** 规整：去首尾空白、丢弃空项、保持传入顺序。 */
    fun normalize(raw: Set<String>): Set<String> = raw.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun encode(targets: Set<String>): String = normalize(targets).joinToString("\n")

    fun decode(raw: String?): Set<String> =
        raw.orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
