# FEAT-018 · 备份迁移 Backup

> 深渊工具 Abyss Tools · 软件规格说明书（功能）  
> 状态：**基线已实现** ｜ 优先级：**P1** ｜ 里程碑：**M0** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.9.5 / versionCode 28** ｜ 编制日期：**2026-11-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `FEAT-018` |
| 所属域 | 功能 |
| 承载形态 | 主壳内置 |
| 当前状态 | 基线已实现 |
| 优先级 / 里程碑 | P1 / M0 |
| 组织与基线 | abyss-tool 组织 19 仓库克隆研究；v0.9.5 / versionCode 28 |
| 标签 | ZipGuard · 备份 |

## 1. 目标与范围

APK 资料库导出 + 配置与插件清单 zip 包 + 带防护恢复（ZipGuard：路径穿越 / zip 炸弹 64MB / 根白名单三重门）。

## 2. 现状锚点（克隆研究实测）

- `Abyss-Tools/feature/backup/src/main/kotlin/com/abyss/tools/feature/backup/BackupEngine.kt`
- `Abyss-Tools/feature/backup/src/main/kotlin/com/abyss/tools/feature/backup/BackupArchive.kt`

> 研究口径：2026-11-21 对 `github.com/abyss-tool` 组织下 19 个公开仓库（主仓 / 发布仓 / 插件中心 / 13 归档插件仓 / 3 引擎级插件仓）全量拉取，共 511 个文件；主仓 296 个文件、约 22 个 feature 模块。

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | 恢复走 staging + 合并（只覆盖不删除），逐项报告。 |
| FR-002 | zip 累计解压上限 64MB，超限时整包拒绝且目标零触碰。 |
| FR-003 | 根白名单之外的路径一律拒绝。 |
| FR-004 | 备份包 manifest 必须声明 schema / 版本 / 生成时间 / 条目清单。 |
| FR-005 | 导出到 Downloads 需处理 API 26-28 与 29+ 双路径。 |
| FR-006 | 接入 anurjs 时（`BackupEngine.anurBridge`），备份包带 `anur/` 分区：已装模块的安装包原文与模块存储；恢复时安装包逐个重装并重新校验信任，授权与停用状态不随备份迁移，装机索引与回滚票不入包。 |

> 纪律：每条 FR 必须至少被一条 AC 或一个自动化用例覆盖；下表 AC 为关键验收条件，完整覆盖关系由 `QA-008 需求追溯矩阵` 与 spec-lint 登记校验。需求变更需同步更新本文件与对应的测试夹具（`src/test/resources` 为通道契约镜像）。

## 4. 契约与接口

沿用宿主既有契约（`PluginContract.HOST_API_VERSION = 1`、`SemVer`、`UiState` 三态），本单元不新增跨模块接口。

## 5. 失败语义与边界

- 坏数据 / 非法版本 / 路径穿越 / 签名不符一律 fail-closed 拒绝并给人话错误，不猜测、不静默降级。
- 远端数据统一走 `UiState`（Loading / Error / Data），加载中禁止展示假数据。

## 6. 验收标准

| 编号 | 验收条件 |
|---|---|
| AC-001 | BackupEngineTest / BackupArchiveTest 覆盖穿越、zip 炸弹与恢复报告。 |
| AC-002 | `anur` 根在白名单内；`anur/` 分区的恢复逐个重装、拒绝点名、存储合并，没接入 anurjs 时只报告不落地（`BackupEngineTest`）。 |

> 验收方法：纯 JVM 单测（`./gradlew test`）/ CI 门禁脚本 / 真机回归清单（Android 15 与 16 各一台）/ 通道清单校验，按单元性质择一或组合。

## 7. 依赖与风险

**依赖**

- `core:common`（SemVer / UiState / 渠道常量）

**风险**

- 无新增外部依赖；行为变更需回归既有单测。

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-11-21 | 基于 abyss-tool 组织 19 仓库克隆研究创建；对齐 v0.9.5 基线。 |
| 0.2 | 2026-12-18 | 备份包新增 `anur/` 分区（FEAT-048 anurjs 模块与模块存储）；恢复预览显示 anurjs 模块个数，确认框说明重装与授权不迁移；根白名单加入 `anur`。manifest 五字段契约不变，旧备份包照常可恢复。 |

