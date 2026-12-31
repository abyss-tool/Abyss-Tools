# N-VIR-004 · VirusTotal 云查询限额调度

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）  
> 状态：**规划中 · 待实现** ｜ 优先级：**P1** ｜ 里程碑：**M2** ｜ 承载形态：**新增能力** ｜ 基线：**v0.9.5 / versionCode 28** ｜ 编制日期：**2026-11-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-VIR-004` |
| 所属域 | 新增能力 |
| 承载形态 | 新增能力 |
| 当前状态 | 已实现（abyss-plugin-virus-guard v0.2.0：pipeline.VirusTotalCloudChecker 只传哈希 · 令牌桶 4/min + 熔断 + TTL 缓存 · 默认关闭） |
| 优先级 / 里程碑 | P1 / M2 |
| 组织与基线 | abyss-tool 组织 19 仓库克隆研究；v0.9.5 / versionCode 28 |
| 标签 | VirusTotal · 隐私 |

## 1. 目标与范围

免费额度 4 req/min、500 req/day：令牌桶限额 + 本地结果缓存优先 + 隐私告知（默认关闭）。

## 2. 现状锚点（克隆研究实测）

- `abyss-plugin-virus-guard/ROADMAP.md`

> 研究口径：2026-11-21 对 `github.com/abyss-tool` 组织下 19 个公开仓库（主仓 / 发布仓 / 插件中心 / 13 归档插件仓 / 3 引擎级插件仓）全量拉取，共 511 个文件；主仓 296 个文件、约 22 个 feature 模块。

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | 按 API key 维度做 4 req/min 与 500 req/day 双令牌桶，超限排队或拒绝并说明。 |
| FR-002 | 以 SHA-256 为键缓存结果，TTL 可配置，命中缓存不消耗额度。 |
| FR-003 | 外传前必须显式隐私告知且默认关闭，用户可随时撤回同意并清空缓存。 |
| FR-004 | 只上传哈希，不上传 APK 本体或用户数据。 |
| FR-005 | 云查询失败/超时不得导致判定管线崩溃，降级 UNKNOWN。 |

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
| AC-001 | 1 分钟内注入 10 次查询，仅 4 次发出请求且其余排队。 |

> 验收方法：纯 JVM 单测（`./gradlew test`）/ CI 门禁脚本 / 真机回归清单（Android 15 与 16 各一台）/ 通道清单校验，按单元性质择一或组合。

## 7. 依赖与风险

**依赖**

- N-VIR-002

**风险**

- API 额度与隐私合规；密钥不得入仓。

## 9. 实施修正

**实施修正（v0.12.154，2026-12-28）**：本规格的实现面已整体迁入 `abyss-tool/abyss-plugin-virus-guard`（统一病毒拦截插件 v0.2.0，包 `com.abyss.plugin.virusguard.pipeline`），宿主 `core:common/virus` 与内置「深渊护盾」（`feature:guard` / FEAT-043）同步退役，宿主只保留工具目录入口（`ToolCatalog.ID_VIRUS_GUARD` → 拉起插件应用）。判定逻辑零改动随迁，单测随迁；后续演进以插件仓为准。

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-11-21 | 基于 abyss-tool 组织 19 仓库克隆研究创建；对齐 v0.9.5 基线。 |
| 0.2 | 2026-12-28 | 统一病毒拦截插件落地 VirusTotal 云查（默认关闭、只传哈希）。 |
