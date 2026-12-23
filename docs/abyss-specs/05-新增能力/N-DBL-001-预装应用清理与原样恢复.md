# N-DBL-001 · 预装应用清理与原样恢复

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:debloat` 模块 + `:app` 装配，纯 JVM 指令编排可单测）** ｜ 基线：**v0.12.118 / versionCode 287（开发仓 main 快照 `2ad4b491`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-DBL-001` |
| 所属域 | 05-新增能力（系统工具域 · 预装应用治理） |
| 当前状态 | 已实现 · 待真机回归（指令编排 / 保护名单 / 功能页 / 双壳接线 / 工具目录登记已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `2ad4b491`；`AppInfo.kt` = `0.12.118 / 287`；`SPEC-INDEX.md` 登记 376 份（含本规格） |
| 关联规格 | `FEAT-039`（权限矩阵 · `SHIZUKU_SHELL` 门槛 + 零权限「说明卡」模式）、`SHL-009`（生效态断言 / V2 禁静默吞错）、`N-UI-001` / `N-UI-002`（文案预算 / 显式取色）、`N-ENG-008`（Spec 登记）、`N-ENG-011`（地标防静默回退）、`ARC-006`（业务页零硬编码色彩） |
| 标签 | pm uninstall -k · install-existing · 保护名单 · 读回验证 · 零内置清单 |

---

## 0. 结论先行

- **一句话**：免 Root 对当前用户移除系统应用并原样恢复 —— `pm uninstall -k --user 0 <pkg>`（只对当前用户移除，**保留数据目录**，APK 仍在 system 分区）+ `cmd package install-existing --user 0 <pkg>`（恢复），每次操作后以系统真值**读回验证**才报成功。
- **与开源生态的差异**：UAD-ng（10.9k★）需要电脑连 ADB，Canta（8.8k★）已验证 Shizuku 在机执行路线；深渊的增量 = 归墟取权 + 读回验证 + 运行期角色保护。
- **不内置「可卸载清单」**（最重要的诚实边界）：众包清单（UAD / Canta 集成清单 / android-debloat-list）均为 GPL / LGPL / AGPL 系，不可再分发进 UGRL-1.0 项目；本工具只提供**保护名单**与安全执行，哪些能卸由用户自行判断。
- **「可恢复」以系统真值为唯一事实源**：可恢复列表 = 系统分区全集（`pm list packages -s -u --user 0`）− 当前用户已安装集（`pm list packages -s --user 0`），不维护本地历史库 —— ROM OTA 重装后列表自动如实收敛。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 免 Root 卸掉厂商预装的推广 / 广告应用 | FR-002 |
| U2 | 卸错了能一键恢复，数据不丢 | FR-003（`-k` 保留数据） |
| U3 | 不会误卸系统核心（桌面 / 系统界面 / 设置 / 电话 / 输入法） | FR-004 |
| U4 | OTA 重装后被卸的应用能被识别出来再处理 | FR-005（系统真值差集） |
| U5 | 操作是否生效有明确结论，不是「点了就算」 | FR-006（读回验证） |

### 1.2 非目标（范围外，明确不做）

1. **不内置任何「推荐卸载清单」**：许可证不可再分发（§0）；
2. **不做真卸载**（无 `-k` 的 `pm uninstall`）：会清数据、不可回滚，与 fail-closed 契约冲突；
3. **不做批量一键卸载**：逐个确认，降低误操作面；
4. **不做卸载源码级分析 / 追踪器标注**（属 App Manager 域，GPL 仅可参考设计）；
5. **不做 Root Provider 专属能力**（系统分区只读挂载下的真删除）；
6. 不申请任何新权限。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 保留数据移除 | `pm uninstall -k --user 0`：对当前用户标记未安装，保留 `/data/user/0/<pkg>` 与缓存目录 |
| 原样恢复 | `cmd package install-existing --user 0`：系统分区 APK 仍在，重新对当前用户安装 |
| 保护名单 | 静态核心包（[DebloatCommands.PROTECTED]）∪ 运行期角色（默认桌面 / 输入法 / 拨号 / 活跃设备管理器）∪ 本应用包名 |
| 读回验证 | 操作后执行 `pm list packages --user 0 <pkg>`，按输出集合判定是否生效 |

## 2. 现状锚点（v0.12.118 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `feature/appmgr/.../AppManagerCommands.kt` | 包名白名单正则 `[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+` + 人话拒绝 —— 本规格沿用同一防护口径 |
| `feature/appmgr/.../AppDetailScreen.kt` | `runPm` 模式：`gateway.exec(command)` → `isSuccess` → 人话提示 —— 本规格在其上加读回验证（FR-006） |
| `core/shell/.../ShellGateway.kt` | 一次性 `sh -c`，`ShellResult.isSuccess` fail-closed（退出码 / 超时 / 弃流） |
| `core/common/.../ToolCatalog.kt` | 系统工具域无预装清理条目；`shizukuDual("说明卡", "移除 / 恢复")` 即标准双模式 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 扫描系统分区 | 两条只读命令（全集 / 已安装）→ `DebloatSnapshot`；任一失败即 Error，不展示半份结果 |
| FR-002 | 对当前用户移除 | 确认框 → `pm uninstall -k --user 0 <pkg>` |
| FR-003 | 原样恢复 | `cmd package install-existing --user 0 <pkg>` |
| FR-004 | 保护名单 | 静态核心包 + 运行期角色（尽力而为，查询失败计数如实上屏）+ 本应用；受保护条目显示「受保护」chip，无移除入口 |
| FR-005 | 可恢复列表 | 系统全集 − 当前用户已安装集（系统真值，无本地历史） |
| FR-006 | 读回验证 | 命令成功 + 读回符合预期才报「成功（已读回验证）」；拒绝 / 读回失败 / 读回未生效三种失败态分别人话上屏 |
| FR-007 | 过滤与页签 | 「已安装 N / 可恢复 N」两页签 + 应用名 / 包名关键字过滤；应用名经 PackageManager 解析，已移除包查不到时如实回退包名 |
| FR-008 | 工具目录登记 | `ToolCatalog.ID_DEBLOAT`（系统工具域，`SHIZUKU_SHELL` 门槛 + 「说明卡」零权限模式）；图标复用既有 `storage` 键 |
| FR-009 | 双壳接线 | `AbyssRoot` 与 `PagingTabContent` 同批接线 |

## 4. 数据契约与 fail-closed

1. **包名白名单**：所有命令参数先过 `[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+`，非法即抛人话异常（字符集不含任何 shell 元字符，防护严于引用）；
2. **列表解析**：只吃 `package:` 前缀行且包名过白名单，坏行 / 杂质行一律跳过不猜；
3. **半份结果拒绝**：两条列表命令任一 `isSuccess != true` → `UiState.Error`（绝不拿半份集合做差集）；
4. **读回验证**：见 FR-006；`verifiedWhen` 由调用方按语义给出（移除 → 读回集合不含该包；恢复 → 含该包）；
5. **保护名单查询失败**：计入 `RuntimeProtection.failures` 并横幅提示「有 N 项角色保护检查不可用」，不冒充已保护。

## 5. 页面结构

```
DebloatHeader
└─ LazyColumn
   ├─ ShizukuInlineWarn（未授权指引）
   └─ UiState 三态
      └─ Data
         ├─ 工具栏（系统分区包数 / 已移除数 + 刷新 + 口径说明行）
         ├─ NoticeBanner（最近一次操作结论，或角色保护检查不可用提示）
         ├─ 页签 chips（已安装 N / 可恢复 N）
         ├─ OutlinedTextField（应用名 / 包名过滤）
         └─ DebloatRow×N（应用名 + 包名 + 移除 / 恢复 / 受保护 chip）
确认框（AlertDialog）：说明「保留数据可恢复 + 桌面与依赖功能即刻不可用」后确认
```

## 6. 测试计划（纯 JVM 单测，`DebloatCommandsTest` 11 例）

- 命令拼接精确断言（卸载保留数据 / 恢复 / 列表 / 读回）；
- 非法包名六形态就地拒绝（含 `;` `$` 反引号 / 空串 / 单段 / 路径穿越形态）；
- 列表解析跳过坏行与非法包名；空输入空集合；
- 「已移除可恢复」差集语义；
- 静态保护名单全员不可移除；运行期角色 / 本应用额外保护生效；
- 包名白名单形态；读回验证口径。

## 7. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `settings.gradle.kts` | `include(":feature:debloat")`（第 45 个模块） |
| `feature/debloat/build.gradle.kts` | 新模块（与 appmgr 同构，无 AndroidManifest / 无组件） |
| `feature/debloat/.../DebloatCommands.kt` | 指令编排 + 保护名单 + 差集（纯 JVM） |
| `feature/debloat/.../DebloatScreen.kt` | 功能页（扫描 / 确认 / 读回验证 / 横幅） |
| `feature/debloat/.../DebloatCommandsTest.kt` | 11 例契约单测 |
| `app/build.gradle.kts` | 依赖登记 |
| `app/.../AbyssRoot.kt` / `paging/PagingTabContent.kt` | 双壳分支接线 |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | `ID_DEBLOAT` 登记 + 34 计数与权限矩阵 |
| `tools/landmarks.txt` | 2 条地标（页面入口 / 指令编排） |
| `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 计数与登记同步 |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 卸掉当前桌面 / 输入法 / 拨号导致不可用 | 运行期角色保护（尽力而为）+ 静态核心名单；查询失败如实提示 |
| 依赖该预装应用的账户 / 推送断供 | 确认框如实声明；保留数据，可随时恢复 |
| 厂商 `pm` 行为差异（部分 oplus 包拒绝卸载） | 命令被拒 → 「被系统拒绝」人话，不假装成功 |
| 应用名解析失败（已移除包） | 回退显示包名，不编造名字 |
| 误把「受保护」当成「全部安全」 | 保护名单外不代表安全，页面口径说明与规格均如实声明 |

## 9. 真机回归清单（待排期）

1. 移除 / 恢复往返（含恢复后数据保留验证）；
2. 受保护条目（桌面 / 输入法 / 设备管理器）无移除入口；
3. OTA 重装后「可恢复」列表收敛；
4. 厂商拒绝卸载的包的人话提示；
5. HUD 主题与 M3 动态色下的页面呈现。
