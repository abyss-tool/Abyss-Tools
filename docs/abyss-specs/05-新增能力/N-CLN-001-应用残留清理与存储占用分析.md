# N-CLN-001 · 应用残留清理与存储占用分析

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:cleaner` 模块 + `:app` 装配，纯 JVM 指令编排可单测）** ｜ 基线：**v0.12.118 / versionCode 287（开发仓 main 快照 `2ad4b491`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-CLN-001` |
| 所属域 | 05-新增能力（系统工具域 · 存储治理） |
| 当前状态 | 已实现 · 待真机回归（指令编排 / 解析 / 功能页 / 双壳接线 / 工具目录登记已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `2ad4b491`；`AppInfo.kt` = `0.12.118 / 287`；`SPEC-INDEX.md` 登记 376 份（含本规格） |
| 关联规格 | `N-DBL-001`（预装应用清理 · 保留数据移除的目录不被误判为残留）、`FEAT-039`（权限矩阵 · `SHIZUKU_SHELL` 门槛 + 零权限「说明卡」模式）、`SHL-009`（V2 禁静默吞错）、`N-UI-001` / `N-UI-002`、`N-ENG-008`、`N-ENG-011`、`ARC-006` |
| 标签 | 应用残留 · 空目录 · 占用排行 · rmdir · 读回验证 · 路径白名单 |

---

## 0. 结论先行

- **一句话**：免 Root 清理共享存储里的「应用残留目录」与「空目录」，并给出共享存储一级目录的占用排行 —— 全部走 Shizuku shell uid（可读 `/sdcard/Android/data` 与 `obb`，普通应用自 Android 11 起被挡在门外），每次删除后以 `ls -d` **读回验证**才报成功。
- **对标**：SD Maid SE（8.8k★，GPL）的 CorpseFinder / Deduplicator 思路与 DiskUsage 的占用可视化 —— 只借设计，实现 100% 自研；本规格落地残留清理 + 空目录 + 占用排行三件，重复文件检测与矩形树图留后续批次（§1.2）。
- **删除面收得很窄（最重要的诚实边界）**：只有「残留目录 `rm -rf`」与「空目录 `rmdir`」两种，全部过包名 / 路径白名单，逐项确认；不提供任何按扩展名 / 按大小的批量删除。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 卸载应用后 `Android/data`、`obb` 里留下的残留目录占着空间 | FR-002 |
| U2 | 知道空间被哪个一级目录占掉了 | FR-004 |
| U3 | 清掉一堆空目录 | FR-003 |
| U4 | 不误删：保留数据的卸载（N-DBL-001）不被当成残留 | FR-002（`-u` 全集判定） |
| U5 | 删除是否生效有明确结论 | FR-005（读回验证） |

### 1.2 非目标（范围外，明确不做）

1. **不做重复文件检测**（内容哈希全盘比对成本高，留后续批次）；
2. **不做矩形树图**（treemap 交互与原生扫描器，留后续批次；本规格给相对条形的占用排行）；
3. **不做应用私有数据（`/data/data`）清理**：shell uid 不可读，页面如实标注口径；
4. **不做缓存清理 / 系统 cleaner 规则引擎**（SD Maid 的 AppCleaner / SystemCleaner）；
5. **不做任何按类型 / 大小的批量删除**；
6. 不申请任何新权限。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 残留目录 | `/sdcard/Android/{data,obb}/<pkg>` 且 `<pkg>` 不在 `pm list packages -u --user 0` 全集里 |
| 空目录 | `find /sdcard -maxdepth 5 -type d -empty` 命中的目录（限深 5 层） |
| 读回验证 | 删除后 `ls -d <path>` 退出码非 0（不存在）才算成功 |

## 2. 现状锚点（v0.12.118 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `core/shell/.../ShellGateway.kt` | 一次性 `sh -c`，`ShellResult.isSuccess` fail-closed —— `ls -d` 不存在时退出码非 0，可直接当读回信号 |
| `feature/appmgr/.../AppManagerCommands.kt` | 包名白名单正则 —— 本规格沿用 |
| `core/common/.../ToolCatalog.kt` | 系统工具域无清理类条目 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 扫描 | 四条只读命令（目录清单 / 已知包全集 / 空目录 / 占用），任一失败即 Error，不展示半份 |
| FR-002 | 残留判定与清理 | 目录名 − 已知包全集（`-u` 含已卸载但保留数据的包）；逐项确认后 `rm -rf /sdcard/Android/<section>/<pkg>` |
| FR-003 | 空目录删除 | 逐项确认后 `rmdir '<path>'`（只对空目录生效） |
| FR-004 | 占用排行 | `du -sk /sdcard/*/` 解析降序，前 12 条相对条形 + 人话字节 |
| FR-005 | 读回验证 | 命令成功且 `ls -d` 读回不存在才报「成功（已读回验证）」；拒绝 / 仍存在两种失败态分别人话上屏 |
| FR-006 | 工具目录登记 | `ToolCatalog.ID_STORAGE_CLEAN`（系统工具域，`SHIZUKU_SHELL` 门槛 + 「说明卡」零权限模式）；图标复用既有 `folder` 键 |
| FR-007 | 双壳接线 | `AbyssRoot` 与 `PagingTabContent` 同批接线 |

## 4. 数据契约与 fail-closed

1. **包名白名单**：`[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+`，非法即抛人话异常；
2. **路径白名单**：必须以 `/sdcard` 开头、无 `..` 段、无控制字符 / 引号 / 反斜杠 / shell 元字符，再以单引号引用下发；
3. **半份结果拒绝**：四条命令任一 `isSuccess != true` → `UiState.Error`；
4. **解析不猜**：`ls` 分组头切换、坏行跳过、`du` 坏行跳过、`find` 结果再过路径白名单；
5. **读回验证**：见 FR-005。

## 5. 页面结构

```
CleanerHeader
└─ LazyColumn
   ├─ ShizukuInlineWarn
   └─ UiState 三态
      └─ Data
         ├─ 工具栏（共享存储一级目录合计 + 残留 / 空目录计数 + 刷新）
         ├─ NoticeBanner（最近一次删除结论）
         ├─ 占用排行（口径说明 + 前 12 条相对条形）
         ├─ 应用残留（口径说明 + 逐项「清理」）
         └─ 空目录（口径说明 + 逐项「删除」）
确认框（AlertDialog）：说明后果后确认
```

## 6. 测试计划（纯 JVM 单测，`CleanerCommandsTest` 9 例）

- 只读命令形态固定；`ls` 分组解析按根目录切换；已知包解析跳过坏行；
- **残留判定**：目录名 − 全集，且「已卸载但保留数据」的包不误判；
- `du` 解析降序、空格 / 制表符分隔兼容、坏行跳过；`find` 结果只收安全路径；
- 残留删除包名白名单拒绝注入；空目录路径白名单拒绝穿越 / 引号 / 元字符 / 控制字符 / 相对路径；
- 字节人话化。

## 7. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `settings.gradle.kts` | `include(":feature:cleaner")` |
| `feature/cleaner/build.gradle.kts` | 新模块（与 appmgr 同构，无组件） |
| `feature/cleaner/.../CleanerCommands.kt` | 指令编排 + 解析 + 残留判定 + 字节人话化（纯 JVM） |
| `feature/cleaner/.../CleanerScreen.kt` | 功能页 |
| `feature/cleaner/.../CleanerCommandsTest.kt` | 9 例契约单测 |
| `app/build.gradle.kts` / `AbyssRoot.kt` / `PagingTabContent.kt` | 依赖与双壳接线 |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 计数与权限矩阵 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记同步 |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 误删仍在使用的目录 | 残留以系统已知包全集判定；只删 `Android/data`、`obb` 下包名形态目录；逐项确认 |
| 空目录删除误伤 | `rmdir` 只对空目录生效，天然不删文件 |
| 路径注入 | 路径白名单 + 单引号引用双重防护 |
| 全盘遍历卡顿 | 空目录扫描限深 5 层；占用只扫一级目录 |
| 应用私有数据不可见 | 页面如实标注口径，不展示 `/data/data` |

## 9. 真机回归清单（待排期）

1. 卸载普通应用后残留目录出现并可清理；
2. `pm uninstall -k` 保留数据的目录不被列为残留；
3. 空目录删除与读回验证；
4. Android 11~15 各版本 shell uid 对 `/sdcard/Android/data` 的可读性；
5. HUD 主题与 M3 动态色下的条形对比度。
