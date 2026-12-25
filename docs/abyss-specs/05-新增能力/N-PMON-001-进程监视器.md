# N-PMON-001 · 进程监视器

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置（新增 `:feature:sysprobe` 模块 + `:app` 双壳接线；纯 JVM 解析内核可单测）** ｜ 基线：**v0.12.141 / versionCode 310（开发仓 main 快照 `2cf69d0e`）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-PMON-001` |
| 所属域 | 05-新增能力（系统工具域 · 数据透视） |
| 当前状态 | 已实现 · 待真机回归（ps 按表头定位解析 / dumpsys meminfo 分项 / /proc/meminfo 总览 / 强停读回断言 / 跟随档前台节流已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M2 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `2cf69d0e`；`AppInfo.kt` = `0.12.141 / 310`；`SPEC-INDEX.md` 登记 395 份（含本规格） |
| 关联规格 | `SHL-009`（不可逆动作断言范式 —— 强停对齐 `N-CLN-001` 读回验证，无回滚语义）、`ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 内核）、`N-CMP-002`（FGS 配额纪律援引 —— dump 快照语义）、`FEAT-039`（权限矩阵）、`N-ENG-011`（地标） |
| 标签 | 进程列表 · ps 表头解析 · meminfo 分项 · dump 快照 · 强停读回断言 |

---

## 0. 结论先行

- **一句话**：全设备进程列表 + 单进程内存详情（Native/Dalvik PSS 分项 + Views/Activities）+ 强停，全部经 Shizuku shell uid 读取；**dump 快照语义** —— 一次性查看，页面离开即停，不驻留服务不后台轮询。
- **诚实边界**：ps / dumpsys 输出格式没有稳定契约（toybox 与 OEM 漂移）—— 解析器**按表头列名定位**（不猜列序），坏行跳过计数如实上报；强停不可逆（页面如实陈述，不假装可撤销）。
- **写入纪律**：强停走 apply + `pidof` 读回断言（`SHL-009` 不可逆动作断言范式，对齐 `N-CLN-001` —— 无回滚语义，回滚会在页面上谎称能撤销强停）。
- **承载形态**：`BUILT_IN`，id `process-monitor`，SYSTEM 分类，`required = SH` + `shizukuDual("说明卡", "列表 / 强停")`。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 看设备上到底跑了哪些进程、各占多少内存 | FR-001 / FR-002 / FR-004 |
| U2 | 定位吃内存的应用并一键收编 | FR-003 |
| U3 | 查看进程详情时不想装额外工具 | 全规格 |

### 1.2 非目标（范围外，明确不做）

1. **常驻监控**：不做后台采样 / 常驻 FGS / 开机自启（Android 16 配额纪律，`N-CMP-002` 援引）；「跟随」档只在前台可见时 2 秒节流轮询。
2. **任务管理器**：不提供批量清理 / 一键加速（与诚实文案红线冲突，`N-UI-002` 纪律援引）。
3. **root 通道**：只经 shell uid；读不到的进程字段如实空缺。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| dump 快照 | 一次性读取，页面离开即停（与 `N-LOG-001` dump 窗口同款语义） |
| 按表头定位 | 解析以首行列名映射列序（PID/NAME/USER/RSS…），不按列序猜测 |
| PSS | Proportional Set Size，按比例分摊的物理内存口径 |

## 2. 现状锚点（`2cf69d0e` 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `feature/battery` | 已有内存信息页签（设备级总览），无逐进程视角 —— 本规格补进程维度，不重复建设 |
| `core/shell` | `ShellGateway.exec` + `ShizukuCommands.requireSafeToken` 白名单齐备 |
| `feature/cleaner` | 不可逆动作「apply + ls -d 读回断言」范式先例（强停同构照抄） |

## 3. 能力边界

| 层 | 可达性 | 本规格的处置 |
| --- | --- | --- |
| `ps -A` 全进程 | shell uid 可见 | 按表头定位解析；内核线程 / 应用进程分类徽章 |
| `dumpsys meminfo <pid>` | shell uid 可读 | PSS 分项 + Views/Activities 计数 |
| `am force-stop <pkg>` | shell uid 可执行 | 读回断言 + 三态人话回执 |
| 逐进程 CPU / IO 统计 | 未做 | §9 登记待后续批次 |

## 4. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | 进程列表：`ps -A -o PID,PPID,UID,NAME,RSS,WCHAN,STATE`，**按表头列名定位解析**（USER 变体自适应）；行 token 数不足表头列数 → 坏行跳过计数（绝不猜列序）；名称搜索 + 全部/应用/内核三过滤档；「跟随」档前台 2 秒节流轮询（页面离开即停） | `SysProbeCommands.parseProcesses` / `SysProbeScreen` |
| FR-002 | 进程详情：`dumpsys meminfo <pid>` 解析 Native Heap / Dalvik Heap PSS、TOTAL PSS（新老版本合计行形态双兼容）、Views / ViewRootImpl / AppContexts / Activities 计数；读不到的字段如实 null | `parseMemDetail` / `DetailSheet` |
| FR-003 | 强停：`am force-stop <pkg>`（包名过 `requireSafeToken` 白名单，注入面收敛）；apply → `pidof` 读回断言 → 三态人话（拒绝 / 已验证无存活 / 已下发未验证）；不可逆如实陈述 | `SysProbeCommands.forceStop` / `forceStopVerified` |
| FR-004 | 概览：进程计数行（总数 / 应用 / 内核 / 坏行跳过数）+ `/proc/meminfo` 前四行总览卡（总量 / 可用 / 已用估算） | `MeminfoCard` / `parseProcMeminfo` |
| FR-005 | dump 快照语义：无 Service / Receiver / 常驻 FGS（静态断言无任何组件注册——模块零 manifest 组件） | 模块 `AndroidManifest` 零组件 |

## 5. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `PsRow` | pid / ppid / uid? / user? / name / rssKb? / wchan? / state? | 内核线程判定：方括号名或 uid 0 且父 2（kthreadd）；应用判定：包名形态 |
| `PsSnapshot` | rows / skippedLines / userColumn | 坏行计数如实上报 |
| `ProcMeminfo` | totalKb / freeKb / availableKb / buffersKb | 前四行口径，读不到 null |
| `MemDetail` | nativeHeapPss? / dalvikHeapPss? / totalPss? / views? / viewRoots? / appContexts? / activities? | Pss Total 列；标签行按缩进识别 |

## 6. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | 强停读回断言（SHL-009 不可逆范式） | `forceStopVerified` 三态人话；不假装可撤销 |
| 2 | 纯 JVM 内核（ARC-008） | `SysProbeCommands` 零 Android import；夹具内嵌（`NetStatsParserTest` 同款） |
| 3 | dump 快照（N-CMP-002） | 零 manifest 组件；跟随轮询随 `LaunchedEffect` 取消 |
| 4 | 地标 | `tools/landmarks.txt` +3（id / 路由 / 页面 / 内核） |
| 5 | 权限矩阵 | `required = SH` + 零权限说明卡模式；`ToolCatalogTest` 45 计数同步 |

## 7. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 多 ROM ps 夹具全绿：toybox 七列 / USER 变体八列 / CRLF / 坏行跳过计数 / 无表头整体拒绝（`SysProbeCommandsTest`） |
| AC-2 | meminfo 夹具分项逐值断言：新版 `TOTAL PSS:` 形态与老版合计行双兼容；无关输出全 null 不猜 |
| AC-3 | 命令形态钉死：processList / meminfoOf / forceStop / pidOf / procMeminfo 五条形态被单测锁定；注入样包名被 `requireSafeToken` 拒绝 |
| AC-4 | 过滤档与搜索：全部 / 应用 / 内核三档 + 名称 / PID 搜索行为契约（`SysProbeCommandsTest`） |
| AC-5 | 模块零 manifest 组件（不驻留、无广播、无服务）—— dump 快照语义的静态证据 |
| AC-6 | `bash tools/local_gate.sh --jvm` 31 步全绿（N-DSG-002 起含 route_ui_lint）；`./gradlew test` 全绿；CI `Build & Test` 为合并判决唯一事实源 |

## 8. 实现清单

| 文件 | 角色 |
| --- | --- |
| `feature/sysprobe/build.gradle.kts` | 新模块（core:shell 依赖） |
| `feature/sysprobe/.../SysProbe.kt` | 指令编排 + ps/meminfo 解析内核 + 过滤（纯 JVM） |
| `feature/sysprobe/.../SysProbeScreen.kt` | 功能页（列表 / 搜索 / 过滤 / 跟随 / 详情 / 强停三态） |
| `feature/sysprobe/src/test/.../SysProbeCommandsTest.kt` | 13 例多 ROM 夹具契约单测 |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 45 计数与权限矩阵 |
| `AbyssRoot.kt` / `PagingTabContent.kt` | 双壳接线 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` / `docs/深渊工具_全仓自检方案.md` | 地标 / 计数 / 登记 |

## 9. 未做事项与待真机验证

1. **逐进程 CPU / IO 统计**未做（`/proc/<pid>/stat` 解析属后续批次；先交付内存视角）。
2. **强停真机矩阵**：`pidof` 在不同 ROM 的输出形态（部分 toybox `pidof` 需 `-s`）；`am force-stop` 对系统进程的拒绝路径实测。
3. **跟随档功耗**：真机验证 2 秒节流的耗电影响（严格前台生命周期内，页面离开即停已由 LaunchedEffect 结构保证）。
4. **dumpsys meminfo OEM 变体**：小米 / vivo 等 OEM 的附加行（Ads PSS 等）当前按未知标签忽略，真机采样后决定是否补充解析。

## 10. 依据

- 《深渊工具_逆向工具箱对标方案》M2 批次；「进程监视器：查看 Android 导出进程的 PSS、VmRSS」缺口的内置裁决。
- 仓内先例：`feature/cleaner`（不可逆动作读回断言范式）、`N-NET-002`（多 ROM dump 夹具纪律）、`N-LOG-001`（dump 窗口语义）。
