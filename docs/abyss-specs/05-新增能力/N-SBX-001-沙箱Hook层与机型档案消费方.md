# N-SBX-001 · 沙箱 Hook 层与机型档案消费方

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）  
> 状态：**已实现（LSPatch/LSPosed 路径）** ｜ 优先级：**P2** ｜ 里程碑：**M4** ｜ 承载形态：**新增能力** ｜ 基线：**v0.9.5 / versionCode 28** ｜ 编制日期：**2026-11-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-SBX-001` |
| 所属域 | 新增能力 |
| 承载形态 | 新增能力 |
| 当前状态 | 已实现（LSPatch/LSPosed 路径） |
| 优先级 / 里程碑 | P2 / M4 |
| 组织与基线 | abyss-tool 组织 19 仓库克隆研究；v0.9.5 / versionCode 28 |
| 标签 | Phase 3 · Hook · 档案消费 |

## 1. 目标与范围

Phase 3：让 26 款 Build 字段档案真正被消费——在隔离空间内对目标进程返回伪造的机型/指纹数据。

## 2. 现状锚点（克隆研究实测）

- `Abyss-Tools/feature/disguise/.../DeviceProfiles.kt`
- `Abyss-Tools/feature/sandbox/.../SandboxScreen.kt`

> 研究口径：2026-11-21 对 `github.com/abyss-tool` 组织下 19 个公开仓库（主仓 / 发布仓 / 插件中心 / 13 归档插件仓 / 3 引擎级插件仓）全量拉取，共 511 个文件；主仓 296 个文件、约 22 个 feature 模块。

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | Hook 面限定在隔离空间内的目标进程，绝不全局注入系统进程。 |
| FR-002 | 消费 DeviceProfiles v2 全量 Build 字段，字段映射可审计。 |
| FR-003 | 与机型伪装的系统设备名改写区分：Hook 只影响被隔离应用自身的读取结果。 |
| FR-004 | 明确声明需 LSPatch / 沙箱级能力，免 Root 下对普通系统属性只读无解。 |
| FR-005 | 任何 Hook 失败需回退到「未生效」并如实提示，不伪装成功。 |

> 纪律：每条 FR 必须至少被一条 AC 或一个自动化用例覆盖；下表 AC 为关键验收条件，完整覆盖关系由 `QA-008 需求追溯矩阵` 与 spec-lint 登记校验。需求变更需同步更新本文件与对应的测试夹具（`src/test/resources` 为通道契约镜像）。

## 4. 契约与接口

本单元为规划新增，具体接口在实现评审时定稿；与既有系统的边界必须沿用：

- `PluginContract.HOST_API_VERSION = 1`（只增不减）与 `PluginManifest` schema。
- `AbyssChannels` 渠道常量 + `ChannelPolicy` / `FetchHostPolicy` 运行时白名单。
- `SemVer` 版本比较、`UiState` 三态、`Result.toUiState()` 统一出口。
- 资产一律 SHA-256 校验 + 备份 → 应用 → 失败回滚（`abyss-patch-v1` 纪律）。
- 纯 JVM 可测边界：指令编排 / 解析 / 排程数学 / 防护逻辑零 Android 依赖。

## 5. 失败语义与边界

- 坏数据 / 非法版本 / 路径穿越 / 签名不符一律 fail-closed 拒绝并给人话错误，不猜测、不静默降级。
- 远端数据统一走 `UiState`（Loading / Error / Data），加载中禁止展示假数据。

## 6. 验收标准

| 编号 | 验收条件 |
|---|---|
| AC-001 | 隔离空间内测试 App 读到的 Build.MODEL 与所选档案一致，宿主外仍为真值。 |

> 验收方法：纯 JVM 单测（`./gradlew test`）/ CI 门禁脚本 / 真机回归清单（Android 15 与 16 各一台）/ 通道清单校验，按单元性质择一或组合。

## 7. 依赖与风险

**依赖**

- FEAT-031
- FEAT-015

**风险**

- Hook 方案与厂商 SELinux 策略强相关，兼容性风险高。

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-11-21 | 基于 abyss-tool 组织 19 仓库克隆研究创建；对齐 v0.9.5 基线。 |
| 0.2 | 2027-01-01 | 状态「规划中 · 待实现」→「已实现（LSPatch/LSPosed 路径）」；落地映射见 §9（真机注入路径 UNTESTED，见 INSTRUMENTED_TESTING.md §10）。 |

## 9. 实现落地映射（2027-01-01，分支 feat/model-spoof-injection）

| 需求 | 落地 |
|---|---|
| FR-001 | 本应用成为 Xposed 模块（`:vendor:xposed-api` 源码桩 + `assets/xposed_init` + 清单元数据），入口 `ModelSpoofModule` 只在 `lpparam.packageName ∈ targets` 时写入，且只 Hook `ContextWrapper.attachBaseContext` 处的 `Application` 实例 —— 作用面由用户在 LSPatch / LSPosed 侧选定，本应用不向任何系统进程主动注入。 |
| FR-002 | `BuildFieldOverride.fieldMap` 把 `ModelProfile` 映射为固定键序的字段表（标准 6 / 深度 14，`VERSION.SDK_INT` 永不在表内），`apply / snapshot / restore / mismatches` 逐字段独立 try/catch 并产出回执；映射有 JVM 单测钉死。 |
| FR-003 | 页面重排为「① 系统层（设备名 / 蓝牙名，Shizuku 读回断言）」与「② 应用层（Build 字段注入）」两层，各自声明生效范围；原 L1/L2/L3 档位选择器删除。 |
| FR-004 | ② 区以 `InfoCard` 明示「Shizuku 无法修改 ro.product.*；应用层伪装需要 LSPatch（免 Root）或 LSPosed（Root）。本应用不会代为修补或安装任何应用。」 |
| FR-005 | 注入结果只有一种证据：目标进程内读回一致后回报的心跳（`applied / failed / verified / at`）；写入失败 / 读回不一致计入 failed，页面在无心跳时显示「等待首次注入」，部分不一致用 `UNVERIFIED` 语气，绝不显示「已生效」。本机「注入引擎自检」在 try/finally 中恢复真值，恢复失败如实提示。 |

> 契约：宿主 `ModelSpoofProfileProvider`（authority `com.abyss.tools.modelspoof`）下发 `abyss-model-inject-v1` JSON；字段白名单与禁改名单在模块侧再次校验（fail-closed）。

