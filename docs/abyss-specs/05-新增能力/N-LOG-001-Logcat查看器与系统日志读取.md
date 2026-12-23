# N-LOG-001 · Logcat 查看器与系统日志读取

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:logcat` 模块 + `:app` 装配，纯 JVM 解析内核可单测）** ｜ 基线：**v0.12.117 / versionCode 286（开发仓 main 快照 `5248b95e`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-LOG-001` |
| 所属域 | 05-新增能力（终端与脚本域 · 系统日志诊断） |
| 当前状态 | 已实现 · 待真机回归（解析内核 / 查询编排 / 功能页 / 双壳接线 / 工具目录登记已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `5248b95e`；`AppInfo.kt` = `0.12.117 / 286`；`SPEC-INDEX.md` 登记 375 份（含本规格） |
| 关联规格 | `ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 边界）、`FEAT-039`（权限矩阵 · 本工具 `SHIZUKU_SHELL` 门槛 + 零权限「说明卡」模式）、`SHL-003`（exec 选项化）、`SHL-009`（VerifiedAction / V2 禁静默吞错 / V3 Composable 禁直调 Shizuku）、`N-UI-001` / `N-UI-002`（文案预算 / 显式取色）、`N-ENG-008`（Spec 登记）、`N-ENG-011`（地标防静默回退）、`ARC-006`（业务页零硬编码色彩） |
| 标签 | logcat · dump 窗口 · 级别过滤 · 缓冲区切换 · 自动跟随 · 导出分享 |

---

## 0. 结论先行

- **一句话**：把「shell uid 读 logcat」做成深渊工具的第 44 个 Gradle 模块 `:feature:logcat`：纯 JVM 行级解析内核（`-v time` 形态结构化 + 未识别行原样保留）+ dump 窗口查询编排（固定枚举拼命令，零用户输入面）+ 功能页（级别 / 关键字过滤、缓冲区切换、3 秒自动跟随、FileProvider 导出分享），注册进工具目录「终端与脚本」域（`SHIZUKU_SHELL` 门槛 + 零权限「说明卡」模式）。
- **为什么是 dump 窗口而不是常驻流**：`ShellGateway` 的执行语义是一次性 `sh -c`（单命令 + 30s 超时 + 单流 1MB 上限，AGENTS.md 模块纪律 5），没有长驻进程通道 —— 常驻 `logcat`（无 `-d`）会在 30s 超时处必然断裂。「自动跟随」用页面侧 3 秒轮询 dump 窗口（`-t 2000`）实现，语义如实标注（「自动跟随」chip + 规格本文），不冒充实时流。
- **诚实边界**：窗口 = 最近 2000 行（约 240KB，稳居 1MB 单流上限内）；超限被通道 StreamGuards 截断时如实横幅「窗口不完整」；识别不了的行（`--------- beginning of` 分隔线 / OEM 漂移形态）**原样保留为原始行**（level = null），只在「全部」级别档可见，导出时逐字节还原（`LogcatLine.raw`）。
- **生态对标（调研结论）**：开源生态的 MatLog（370★）已停滞约 2.5 年、活跃替代品不成气候（Laughing Log 12★ / Logra 132★ 已归档）—— 该赛道存在真实需求与维护空档；深渊的差异化 = Shizuku shell uid 免 Root（普通应用自 Android 4.1 起被 READ_LOGS 挡在门外，shell uid 天然豁免）+ 与终端 / 诊断体系的架构同构。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 免 Root 看系统日志：崩溃排查、流氓行为取证、ROM 调试 | FR-001 / FR-002 |
| U2 | 按级别（V/D/I/W/E/F）与关键字快速过滤，从几千行里找到目标 | FR-005 |
| U3 | 切换缓冲区（main / system / crash / events / radio）分域查看 | FR-004 |
| U4 | 日志窗口持续更新（类似 `logcat` 常驻语义）且不打扰手动翻阅 | FR-007 |
| U5 | 把当前过滤后的日志导出成文件分享出去（贴 issue / 发群里） | FR-008 |
| U6 | 输出被截断、行解析不了、缓冲区为空时**如实告知**，不假装完整 | FR-003 / §4 |

### 1.2 非目标（范围外，明确不做）

1. **不做清空缓冲区**（`logcat -c`）：属系统写入动作，须按 `SHL-009` 走 VerifiedAction（verify 读回 + rollback），而 logcat 清空不可回滚 —— 与 fail-closed 契约冲突，不进本规格（后续如做须独立规格评审）；
2. **不做常驻 PTY / 长驻进程流**：`ShellGateway` 无该通道（§0）；本地 PTY 属 `N-TERM-002`（既有路线图，互不替代）；
3. **不做输出持久化 / 历史回放**：窗口是易失的（刷新即重拉），落盘仅发生在用户显式导出（FR-008）；
4. **不做可调窗口档位**（行数 / 时间范围 / `--pid` 过滤）：`-t 2000` 固定常量（防 1MB 截断 + 命令面最小化），档位化留待后续批次；
5. **不做 rainbow 主题色**：级别取色只走主题 role（`error` / `tertiary` / `primary` / `onSurfaceVariant`），`ARC-006` 零硬编码色彩红线；
6. 不申请任何新权限（`FileProvider` / `cacheDir` / 既有 `ShellGateway` 通道全复用）。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| dump 窗口 | `logcat -d -v time -b <buffer> -t 2000` 的输出：该缓冲区**最近 2000 行**的一次性快照 |
| 识别行 | 匹配 `时间 级别/标签(pid): 消息` 单行形态的行（四要素结构化） |
| 原始行 | 识别不了的行（分隔线 / OEM 漂移 / 折行）：`level = null`，原样保留、只在「全部」档可见 |
| 自动跟随 | 页面侧 3 秒轮询重拉 dump 窗口（不是常驻流），跟随态新窗口到达自动滚底 |
| 导出分享 | 过滤后窗口逐行取 `raw` 拼接写入 `cacheDir/logcat/`，`ACTION_SEND` 走统一 FileProvider |

### 1.4 承载形态裁定

| 候选形态 | 裁定 | 理由 |
| --- | --- | --- |
| 主壳内置（`:feature:logcat`） | **本规格落地** | 能力可被主壳直接实现（无自带引擎），`SRS-004` 分界线判定 `ToolStatus.BUILT_IN` |
| 引擎级插件 | 不采用 | 解析内核是纯 Kotlin 行级正则，无任何「自带完整引擎」要素 |
| 挂进 `:feature:terminal` | 不采用 | 终端是通用 shell 执行页，logcat 是结构化诊断页 —— 交互范式不同（命令行 vs 过滤列表），且 `provider-probe` 先例已证明同类诊断页独立成页 |

## 2. 现状锚点（v0.12.117 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `core/shell/.../ShellGateway.kt` | 一次性 `sh -c` 语义：`exec(command): Result<ShellResult>`，默认 30s 超时 / 单流 1MB（`StreamGuards`），`truncated` 如实上报 —— 本规格 dump 窗口的通道边界即此 |
| `feature/netaudit/.../NetAuditScreen.kt` | dump 型只读工具的同构先例（UiState 三态 + ShizukuInlineWarn + TruncatedBanner + refreshing 闸门）—— 本规格页面全部照抄该纪律 |
| `feature/terminal/.../TerminalScreen.kt` | 「流式」真相 = `scope.launch { gateway.exec(cmd) }` 一次性整段输出；真流式 PTY 只在 Linux 插件通道（`LinuxTerminalBackend`）—— 印证 §0 的 dump 窗口裁定 |
| `core/common/.../ToolCatalog.kt` | 「终端与脚本」域现有 terminal / task-blueprint 两项；`shizukuDual("说明卡", "读取日志")` 即 FEAT-039 双模式标准形态 |
| `core/designsystem/.../AbyssIcons.kt` | `"bug_report" -> Icons.Rounded.BugReport` 键已存在且未被任何工具占用 —— 零新增图标映射 |
| 权限矩阵（`ToolCatalogTest`） | 33 条工具（含本规格新增）全部登记 `access.required`，本工具 = `SHIZUKU_SHELL`，不在零权限封闭集内 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 免 Root 读取系统日志 | Shizuku shell uid 执行 `logcat`（普通应用被 `READ_LOGS` 签名级权限挡住，shell 天然豁免） |
| FR-002 | 行级结构化解析 | 纯 JVM `LogcatParser`：`时间 / 级别 / 标签 / pid / 消息` 五要素；未识别行原样保留（fail-closed 不猜） |
| FR-003 | 截断如实横幅 | `ShellResult.truncated == true` → WARN chip「输出超 1MB 被截断（窗口不完整）」+ 后果说明行 |
| FR-004 | 缓冲区切换 | `LogcatQuery.Buffer` 五枚举（main/system/crash/events/radio），chip 单选，切换即重拉 |
| FR-005 | 级别 + 关键字过滤 | `LogcatFilter`：minLevel 档（全部 / ≥调试 / ≥信息 / ≥警告 / ≥错误，ordinal 序）+ 关键字（标签或消息，大小写不敏感）；原始行只在「全部」档可见 |
| FR-006 | 空态与覆盖率 | 缓冲区无日志 → EmptyState；页尾恒显「已解析 N 行（原始 M 行）· 窗口最近 2000 行」 |
| FR-007 | 自动跟随 | 3 秒轮询重拉窗口（仅已授权时），跟随 chip 显式开关；手动翻阅语义 = 用户自关跟随；新窗口到达自动滚底 |
| FR-008 | 导出分享 | 过滤后窗口逐行 `raw` 拼接 → `cacheDir/logcat/abyss-logcat-<buffer>-<ts>.txt` → `ACTION_SEND`（统一 FileProvider + `FLAG_GRANT_READ_URI_PERMISSION`）；失败横幅不静默（SHL-009 V2） |
| FR-009 | 工具目录登记 | `ToolCatalog.ID_LOGCAT`（`SHIZUKU_SHELL` 门槛 + 「说明卡」零权限模式 + `ToolGuide.SHIZUKU`）；图标复用 `bug_report` 键 |
| FR-010 | 双壳接线 | `AbyssRoot` 与 `PagingTabContent` 的 `when(toolId)` 分支同批接线（防静默占位页） |

## 4. 数据契约与 fail-closed

1. **命令面**：`LogcatQuery.dump(buffer, tailLines)` 只拼固定枚举与 `Int` —— **零用户自由文本输入**，白名单即命令本身（NetAudit 同款纪律）；
2. **解析契约**：识别行五要素结构化；未识别行绝不丢弃、绝不猜测归属 —— `level = null` 原样保留（「识别不了的行还在」比「行不见了」可解释）；
3. **导出契约**：导出内容 = `joinToString("\n") { it.raw }` —— 逐字节还原通道原文，不靠字段重组（重组会丢 pid 空格等格式细节）；
4. **空输入**：`parse("")` 返回空结果（不抛）—— 空缓冲区是合法状态（crash 常见），页面呈现 EmptyState 而非错误；
5. **通道失败**：`gateway.exec` 失败 → `UiState.Error`（可重试），保留旧窗口数据（真实数据非假数据）直到新窗口成功到达；
6. **导出失败**：IO 异常 → `exportError` 状态 + WARN 横幅（SHL-009 V2 禁空 catch / 空 onFailure）。

## 5. 页面结构（与 NetAuditScreen 同构）

```
LogcatHeader（标题 + HUD 返回键右舷镜像）
└─ LazyColumn
   ├─ ShizukuInlineWarn（未授权时 WARN chip + 指路一句话；已授权不渲染）
   └─ UiState 三态
      ├─ Loading → LoadingState
      ├─ Error   → ErrorState（onRetry = refresh）
      └─ Data
         ├─ SummaryCard（缓冲区标签 / 采集时间 / 自动跟随 chip / 刷新 / 导出）
         ├─ TruncatedBanner（仅 truncated 时）
         ├─ ExportErrorBanner（仅导出失败时）
         ├─ BufferChips（五缓冲区，横向滚动）
         ├─ LevelChips（五级别档，横向滚动）
         ├─ OutlinedTextField（关键字，leadingIcon Search）
         ├─ LogLineRow×N（级别字母色阶 + 头行「时间 标签(pid)」+ 消息正文）
         │   └─ 空窗口 → EmptyState
         └─ 覆盖率行（已解析 / 原始 / 窗口径）
```

级别取色（`ARC-006` 零硬编码）：E/F → `colorScheme.error`；W → `tertiary`；I → `primary`；V/D / 原始行 → `onSurfaceVariant`；消息正文 → `onSurface`（`N-UI-002` FR-003 显式取色）。

## 6. 测试计划（纯 JVM 单测，`LogcatParserTest` 13 例）

- 识别行四要素结构化 / chatty 形态（标签尾空格 + pid 双空格）/ pid 无空格形态；
- 未识别行原样保留且不计入识别数；空输入空结果；CRLF 剥除；
- **导出契约**：`joinToString(raw)` 与输入逐字节一致；
- 过滤契约：minLevel 边界（原始行只进全部档）/ 关键字命中标签或消息 / 空白关键字等于不过滤；
- 查询契约：命令拼接字符串精确断言 / 缓冲区枚举与实参一致 / `ofArg` 未知值返回 null；
- 级别档位序（ordinal = 严重度序）冻结。

真机回归清单见 §9；页面组合层（Composable）按仓库惯例不写 UI 测试（`N-ENG-002` 仪器化测试属独立批次）。

## 7. 落地登记清单（本 PR 全量改动面）

| 文件 | 改动 |
| --- | --- |
| `settings.gradle.kts` | `include(":feature:logcat")`（第 44 个模块） |
| `feature/logcat/build.gradle.kts` | 新模块（与 netaudit 同构，无 AndroidManifest / 无组件） |
| `feature/logcat/.../LogcatParser.kt` | 解析内核 + `LogcatFilter`（纯 JVM） |
| `feature/logcat/.../LogcatQuery.kt` | 查询编排（纯 JVM） |
| `feature/logcat/.../LogcatScreen.kt` | 功能页 |
| `feature/logcat/.../LogcatParserTest.kt` | 13 例契约单测 |
| `app/build.gradle.kts` | 依赖登记 |
| `app/src/main/AndroidManifest.xml` | 未动（零新组件） |
| `app/src/main/res/xml/file_paths.xml` | `cache-path` 新增 `logcat/` |
| `app/.../AbyssRoot.kt` / `paging/PagingTabContent.kt` | 双壳 when 分支接线 |
| `core/common/.../ToolCatalog.kt` | `ID_LOGCAT` + `ToolDef`（终端与脚本域） |
| `core/common/src/test/.../ToolCatalogTest.kt` | 33 计数 + 权限矩阵 map 同步 |
| `tools/landmarks.txt` | 3 条地标（页面入口 / 解析内核 / 查询编排） |
| `README.md` | 能力全景 + 模块地图 + 计数同步（31 工具 / 41 模块） |
| `docs/abyss-specs/SPEC-INDEX.md` | 本规格登记（375 份） |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 1MB 单流截断 | `-t 2000` 固定窗口 ≈ 240KB 稳居限内；超长行缓冲区（events 罕见）触发截断时横幅如实提示 |
| OEM 行形态漂移 | 未识别行原样保留（不猜）；解析器只认 `-v time` 单行形态 —— 漂移形态至少可见、可导出 |
| 轮询耗电 | 默认关闭自动跟随；开启时 3 秒一窗（一次性 exec，无长驻进程）；页面离开即停 |
| 多用户日志混杂 | dump 是全局口径（logcat 本身如此），页面不按 uid 过滤（非目标 4） |
| radio 缓冲区隐私 | radio 含通话 / 短信系统日志 —— 工具定位为诊断（UGRL 免责声明覆盖），不做额外脱敏 |

## 9. 真机回归清单（待排期）

1. 五缓冲区逐一 dump（含空 crash 缓冲区的空态呈现）；
2. `truncated` 横幅真机触发（events 大缓冲区 / 超长行场景）；
3. 自动跟随 3 秒轮询 + 滚底 + 手动翻阅不弹跳；
4. 导出分享链路（FileProvider URI 授权 → 微信 / 文件管理器接收）；
5. HUD 主题（右舷返回键镜像 / 夜之城 HUD）与 M3 动态色下的级别色阶对比度；
6. Shizuku 未运行 / 未授权 / 授权后回页刷新三态。
