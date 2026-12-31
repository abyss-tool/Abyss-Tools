package com.abyss.tools.core.device.compat

/**
 * U2 · 设备兼容档案条目模型（DC-027 §3 逐字段对齐，v0.3 · C1/C2/C3′/C5 裁决落地）。
 *
 * 档案侧 null = 档案作者的显式通配（有意不限该维度）；与设备侧「读数缺失 null」
 * 语义严格区分（N-DCP-001 FR-004）。
 */
data class CompatProfile(
    val profileId: String, // ^[a-z0-9-]+$ 唯一（重复拒整档）
    val manufacturer: String, // 非空；精确匹配（大小写归一）
    val model: String?, // null = 品牌级通配
    val fingerprintPattern: String?, // C1：单字段正则，须与 Build.FINGERPRINT 后缀完整匹配
    val apiLevelMin: Int?, // null = 不限
    val apiLevelMax: Int?, // null = 不限
    val kernelBuild: String?, // C3′：M.m / M.m.p 数值段前缀 或 完整 release 串精确相等
    val patchedAfter: String?, // YYYY-MM-DD；UNSUPPORTED 条目禁携（C5）
    val adapterId: String, // 对应 BackendMetadata.id（N-RTB-001）；未注册规则 = D-8（组合层消费）
    val adapterVersion: String, // SemVer；展示与审计用
    val status: CompatibilityStatus, // 服务端声明基准：VERIFIED / THEORETICAL / UNSUPPORTED
    val verificationDate: String?, // VERIFIED 条目实测日期
    val notes: String?, // ≤ 200 字符；纯展示
    // ── abyss-compat-v2 维度（DC-027 0.5；全部可选，null = 显式通配；v1 清单禁携）──
    val socFamily: String? = null, // SocFamily 枚举名（UNKNOWN 禁携）
    val gpuFamily: String? = null, // GpuFamily 枚举名（UNKNOWN 禁携）
    val androidRelease: String? = null, // Android 版本：\d+(\.\d+)?，与 Build.VERSION.RELEASE 前缀段相等
)
