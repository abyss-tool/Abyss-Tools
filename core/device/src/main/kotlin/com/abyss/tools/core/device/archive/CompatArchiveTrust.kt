package com.abyss.tools.core.device.archive

import com.abyss.tools.core.common.crypto.MinisignVerifier
import com.abyss.tools.core.common.security.ChannelSignatureVerifier
import com.abyss.tools.core.common.security.SignatureVerificationException

/**
 * U11 · 档案信任核（DC-027 §5，P5 批次）——minisign detached 验签的档案域入口。
 *
 * 与既有通道验签（[ChannelSignatureVerifier]）的关系：
 *  - **事实源不动**：`ChannelSignatureVerifier.TRUSTED_KEYS`（7 仓同构同步台账
 *    纪律）保持原样服务更新域；本类**只消费**同一 `MinisignVerifier` 原语
 *    （core:common crypto——非台账对象）；
 *  - **信任键集可注入**：档案域默认沿用同一信任根（密钥体系沿用 N-SEC-003
 *    轮换路径——`ChannelSignatureVerifier.TRUSTED_KEYS`）；测试注入**测试
 *    密钥**（生成于测试内、明标测试用途，绝不与生产键混同）覆盖错误公钥 /
 *    未知签名者 / 内容篡改 / 公钥轮换过渡期矩阵；
 *  - fail-closed：任一解析 / 算法异常一律拒收（[SignatureVerificationException]
 *    人话），绝不降级成「当作验过」。
 */
object CompatArchiveTrust {

    /**
     * 对档案字节对执行 detached 验签。
     *
     * @param content 档案 JSON 原始字节（必须与签名原文逐字节一致——禁止
     *        JSON 归一化，DC-027 §5 同源成对纪律）
     * @param minisig `.minisig` 文本（minisign 0.11 格式）
     * @param trustedKeys 信任公钥块文本集（默认生产信任根；测试注入测试键）
     * @throws SignatureVerificationException 全部信任键验签失败（人话）
     */
    fun verifyOrThrow(
        content: ByteArray,
        minisig: String,
        trustedKeys: List<String> = ChannelSignatureVerifier.TRUSTED_KEYS,
    ) {
        if (content.isEmpty()) {
            throw SignatureVerificationException("档案为空，拒绝解析")
        }
        if (minisig.isBlank()) {
            throw SignatureVerificationException("档案缺少 detached 签名（.minisig），通道可能被劫持或镜像未同步")
        }
        val errors = mutableListOf<String>()
        for ((idx, keyText) in trustedKeys.withIndex()) {
            // 理由：单键解析/验签异常按该键失败处理（fail-closed——逐键尝试后仍无一键通过即拒收）
            val ok = runCatching { MinisignVerifier.verify(keyText, minisig, content) }
                .getOrDefault(false)
            if (ok) return
            errors.add("key#$idx 验签失败")
        }
        throw SignatureVerificationException(
            "档案签名校验全部失败（fail-closed）：${errors.joinToString("; ")}。" +
                "档案来源不可信，已拒收并保持既有数据源",
        )
    }
}
