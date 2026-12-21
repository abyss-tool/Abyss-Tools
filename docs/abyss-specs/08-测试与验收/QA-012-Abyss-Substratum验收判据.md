# QA-012 · Abyss Substratum 验收判据（AC-001~023 落地状态）

> 深渊工具 Abyss Tools · 软件规格说明书（测试与验收）  
> 状态：**执行中（M0 判据已由 GitHub Actions 覆盖；M1–M4 与真机判据待执行）** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 编制日期：**2026-12-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `QA-012` |
| 所属域 | 08-测试与验收 |
| 当前状态 | 执行中（底座 `Plugin CI` + 主仓 `Build & Test` 覆盖 M0 判据；真机矩阵与引擎实现判据待执行） |
| 优先级 / 里程碑 | P1 / M3 |
| 影响规格 | `N-SUB-001`、`DC-024`、`ARC-102`、`N-PLG-003`、`DC-102` |
| 依赖 | `QA-001`（测试金字塔）、`QA-003`（真机回归）、`QA-008`（需求追溯矩阵） |
| 替代/修订 | 由元宝 AS-1.0 改编：槽位为 6 个（增 `service`）；AC 编号与 AS-1.0 一致（AC-030/040/050 为已废弃别名） |
| 标签 | 验收 · 扩展点 · 协商 · 常驻 · 真机 · 坦白清单 |

## 1. 判定方式与放行规则

编译与单测**只认 GitHub Actions**（不做本地编译验证）；静态门禁（`spec_lint` / `ui_*` / `pr_guard`）
同样由 CI 裁决；真机判据需在 `QA-003` 设备矩阵上逐条签字。P0 判据 100% 通过方可放行；
Blocker 缺陷未闭环即不放行。

## 2. AC 落地状态（2026-12-21）

| AC | 判据 | 判定方式 | 状态 |
| --- | --- | --- | --- |
| AC-001 | 契约双解析与兼容期（v1 冻结 / v2 描述符 / 未知键） | 底座 `CapabilityDescriptorTest` + `capability_compat`；主仓 `PluginManifestV2Test` | 已覆盖 |
| AC-002 | 扩展点类型白名单恰好 10 类 | 底座 `ExtensionContractTest` + `extension_point_lint`；主仓 `ExtensionRegistryTest` | 已覆盖 |
| AC-003 | 扩展点发现与槽位渲染 | 主仓 `ExtensionRegistryTest`（排序 / 槽位）+ 插件详情页扩展点分区；真机 UI 走查待执行 | 部分覆盖 |
| AC-004 | 不可用原因可见（禁止隐藏失败） | 主仓 `ExtensionRegistryTest`（`X_EXT_UNAVAILABLE` 点名特性） | 已覆盖（UI 走查待执行） |
| AC-005 | 常驻为 READY 子态（10 态不增） | 底座 `SessionGateMatrixTest`（10 态 × 13 操作 = 130 格） | 已覆盖 |
| AC-006 | 有界重启与退避 | 底座 `ResidencyEngineTest` | 已覆盖 |
| AC-007 | 协商降级替代硬拒 | 底座 `CapabilityDescriptorTest`；主仓 `NegotiationPolicyTest` | 已覆盖（UI 文案待执行） |
| AC-008 | 错误码分级与 UI 人话 | 底座 `V3ErrorCodesTest` | 已覆盖 |
| AC-009 | 跨插件蓝图编排（`TASK_STEP` + 触发器） | 契约测试 + 审计核查 | 待 M3 |
| AC-010 | 新增扩展点后宿主 APK 二进制不变 | 发版前后宿主 APK sha256 逐字节比对 | 待发版留痕 |
| AC-011 | 图形桥接按域注册 | 真机 + 端口扫描 | 待 M1（QEMU 域引擎） |
| AC-012 | 端口转发与真内核能力门禁 | 真机端口连通性 | 待 M1 |
| AC-013 | Web 控制台安全边界 | 网络测试 | 待 M3 |
| AC-014 | 快照扩展点缺失显式说明 | UI 断言 | 待 M1 |
| AC-015 | 主题贡献不改 M3 语义令牌 | `ui_token_lint` / `ui_state_matrix` + 走查 | 待 M3 |
| AC-016 | 扩展点级签名校验 | 主仓 `ExtensionRegistryTest`（不可信不注册）+ `HostCallerTrustTest` | 已覆盖（真机直连用例待执行） |
| AC-017 | 审计与数据最小化 | 导出内容全文检索 | 待 M1 |
| AC-018 | 迁移脚本幂等与反向回滚 | 底座 `migrate_v3.py --self-test` + CI `--check` | 已覆盖 |
| AC-019 | 扩展点粒度热更新 | 版本快照比对 | 待 M4 |
| AC-020 | 遥测默认关闭且 opt-in | 网络抓包 | 待 M4 |
| AC-021 | 宿主自消费通道 | 契约测试 + 真机 | 部分（`getInternalSession` 已实现；受限会话代理待落地） |
| AC-022 | W^X 引擎加载路径 | 真机 `strace` + `apk_size_gate` | 部分（体积门禁已在 CI） |
| AC-023 | 16KB 页对齐 | `zipalign -P 16`（已在 CI）+ `readelf` | 部分 |

## 3. 主仓新增单测清单

| 用例类 | 覆盖 |
| --- | --- |
| `ExtensionRegistryTest` | 十类落座、可用排序、特性 / 能力不满足原因、未安装、宿主 API 不足、不可信不注册、类型 / 槽位 / 重复 id、槽位超限 |
| `ExtensionEnvironmentTest` | 索引夹具声明、已安装能力环境、未安装空集、v2 描述符只取已实现域 |
| `NegotiationPolicyTest` | 缺省 / 非法值按 STRICT、STRICT 硬拒、DEGRADE / PROVISIONAL 放行并携带诊断码、宿主满足时无需协商 |
| `PluginManifestV2Test`（增补） | HOST_API v3 常量、v3 增量解析、旧 manifest 增量字段缺省 |

## 4. 坦白清单（不阻塞放行，须在发布说明标注）

- UML 域约 384MB 常驻与冷启动在真机的真实表现。
- QEMU TCG 图形帧率与输入延迟量级。
- ColorOS / MagicOS 的 ptrace 策略在 targetSdk 升级后的变化。
- 16KB 页对齐对 `libproot` / QEMU / UML 原生库的重链成本。
