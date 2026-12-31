package com.abyss.tools.core.privilege.backend.ops

/**
 * P11-B · 操作副作用属性（N-RTB-001 FR-019；回退决策表 6×8 的幂等性输入，
 * P11-E 消费）。READ_ONLY = 只读诊断（零系统状态变更）；IDEMPOTENT_WRITE =
 * 可安全重放的写（重放收敛同一目标态）；NON_IDEMPOTENT_WRITE = 不可盲目
 * 重试的写（副作用操作失败后**不得**自动换后端重复执行——红线 14）。
 */
enum class Idempotency {
    READ_ONLY,
    IDEMPOTENT_WRITE,
    NON_IDEMPOTENT_WRITE,
}

/**
 * P11-B · 操作类别（授权书第三步「操作类别」字段；对齐矩阵正式版 §3.1~§3.4
 * 分组）。类别只作目录归类与审计展示，**不参与放行判定**。
 */
enum class OperationCategory {
    /** 身份与诊断类（矩阵 §3.1：identity-probe / id-readback / getprop / dumpsys 查询）。 */
    IDENTITY_DIAGNOSIS,

    /** 伪装与设备状态类（矩阵 §3.2：battery / airplane / svc / sysui 等——工具面现役，P11-D 逐条评审入目录）。 */
    DEVICE_STATE,

    /** 权限与策略管理类（矩阵 §3.3：appops / pm / settings / dpm——P11-D 扩表候选）。 */
    PERMISSION_POLICY,

    /** 网络调优与文件维护类（矩阵 §3.4：NetTune / 残留清理 / 文件管理——工具面现役）。 */
    NETWORK_AND_FILES,

    /** 归墟运行时生命周期类（P11-D F-4 NOTE-4：`nexus-daemon-start`——daemon 启动；就绪由 Binder 探测独立裁决）。 */
    DAEMON_LIFECYCLE,
}
