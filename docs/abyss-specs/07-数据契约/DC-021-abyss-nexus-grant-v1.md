# DC-021 · abyss-nexus-grant-v1 取权凭证契约

> 状态：**已实现（代码 PR #256 已合并；夹具镜像已落库）** ｜ 优先级：**P0** ｜ 里程碑：**M1** ｜ 编制日期：**2026-12-12** ｜ 关联：`N-NXS-002` / `ADR-020`

| 项 | 值 |
| --- | --- |
| 规格编号 | `DC-021` |
| 所属域 | 数据契约 |
| 当前状态 | 已实现（代码 PR #256 已合并；夹具镜像 `core/privilege/src/test/resources/nexus/grant-v1.json` 已落库） |
| 优先级 / 里程碑 | P0 / M1 |
| 标签 | grant-v1 · 证书摘要 · fail-closed · 隐私最小化 |

## 1. 目的

定义归墟取权凭证 `abyss-nexus-grant-v1` 的两种承载形态：

1. **AIDL Parcelable**（进程内/跨进程实时契约，`NexusSessionGrantData`）；
2. **审计 JSON**（`DiagnosticsLog` / `SessionLog` 落盘与诊断导出用）。

两形态字段一一对应；任何解析/校验失败一律 fail-closed，绝不猜测或静默补全。

## 2. 字段表

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| `grantId` | string | 是 | `^nx-[0-9a-f]{16}$` | 16 位十六进制随机 id，前缀 `nx-` |
| `certDigest` | string | 是 | 64 位小写十六进制（SHA-256） | 调用方签名证书摘要 |
| `uid` | int | 是 | `≥ 0` | 调用方 Linux uid |
| `packageName` | string | 是 | 非空、合法包名 | 调用方包名（展示与审计） |
| `capabilities` | int[] | 是 | 非空、元素 ∈ 能力枚举序号 | 授予的能力集合 |
| `issuedAtEpochMs` | long | 是 | `> 0` | 签发时刻（UTC 毫秒） |
| `ttlMs` | long | 是 | `> 0`，默认 `60000` | 有效期 |
| `scope` | string | 否 | `sandbox` / `host` / `plugin` | 作用域，默认 `host` |

能力枚举（序号与 `NexusCapability` 一致）：

| 序号 | 名称 | 语义 |
|---:|---|---|
| 0 | `REMOTE_BINDER` | 远端 binder 调用 |
| 1 | `USER_SERVICE` | user service |
| 2 | `NEW_PROCESS` | 远端新进程执行 |
| 3 | `HOOK_SANDBOX` | 沙箱内 Hook（受 `N-NXS-004` 约束） |
| 4 | `PERSISTENT_SESSION` | 常驻会话（受 Q-25 约束，默认不授予） |

## 3. JSON 形态

```json
{
  "schema": "abyss-nexus-grant-v1",
  "grantId": "nx-0123456789abcdef",
  "certDigest": "9f2c...64hex",
  "uid": 10234,
  "packageName": "com.abyss.tools",
  "capabilities": [0, 2],
  "issuedAtEpochMs": 1734489600000,
  "ttlMs": 60000,
  "scope": "host"
}
```

校验规则（任一失败即拒绝并给人话原因）：

- `schema` 必须恰为 `abyss-nexus-grant-v1`；
- `grantId` / `certDigest` / `packageName` 形态校验；
- `capabilities` 非空且元素在 0..4；
- `issuedAtEpochMs + ttlMs` 不得早于当前时刻（过期即拒绝）；
- `scope` 缺省为 `host`，未知值拒绝。

## 4. AIDL Parcelable 布局

```aidl
parcelable NexusSessionGrantData {
    String grantId;
    String certDigest;
    int uid;
    String packageName;
    int[] capabilities;
    long issuedAtEpochMs;
    long ttlMs;
}
```

`writeToParcel` / `CREATOR` 的字段顺序必须与 AIDL 声明严格一致；`nexus_aidl_gate.py` 校验方法签名与字段清单。`scope` 不进入 AIDL Parcelable（作用域由签发侧策略决定，避免跨进程被篡改）。

## 5. 错误码

| 码 | 含义 | 处理 |
|---|---|---|
| `NX_BAD_SCHEMA` | schema 不是 v1 | 拒绝整份凭证 |
| `NX_BAD_GRANT_ID` | grantId 形态非法 | 拒绝 |
| `NX_BAD_CERT` | certDigest 非 64hex | 拒绝 |
| `NX_BAD_CAP` | capabilities 越界 / 空 | 拒绝 |
| `NX_EXPIRED` | 已过期 | 拒绝并提示重新取权 |
| `NX_CERT_MISMATCH` | 证书摘要不符 | 拒绝并审计 |
| `NX_UID_MISMATCH` | uid 不符 | 拒绝并审计 |
| `NX_REVOKED` | 已吊销 | 拒绝并审计 |

## 6. 隐私与审计

- 凭证只含身份与能力，不含终端输入、剪贴板、文件内容等用户数据。
- 审计日志记录 grantId / uid / 包名 / 能力 / 结果 / 原因，不记录命令明文。
- 日志导出（`N-EXP-003`）保持同一字段集，不新增可识别信息。

## 7. 兼容性

- v1 只增不改：新增能力只能追加枚举序号，不得复用；新增可选字段必须带默认值。
- 解析失败、未知 schema、未知能力序号一律拒绝（fail-closed），不向前兼容猜测。
- 凭证不跨设备迁移；`ttlMs` 上限 10 分钟，超限拒绝。

## 8. 验收

| 用例 | 断言 |
|---|---|
| DC-021-1 | 合法 v1 JSON 全字段解析成功 |
| DC-021-2 | 坏 schema / 坏 id / 坏证书 / 空 caps / 过期 五类均被拒 |
| DC-021-3 | AIDL Parcelable 往返一致，字段顺序与声明一致 |
| DC-021-4 | 审计 JSON 不含命令明文（静态扫描 + 评审） |
