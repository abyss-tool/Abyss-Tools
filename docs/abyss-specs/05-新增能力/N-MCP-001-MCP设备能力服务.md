# N-MCP-001 · MCP 设备能力服务

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M4** ｜ 承载形态：**主壳内置（新增 `:feature:mcplab` 模块 + `:app` 双壳接线；协议内核纯 JVM 可单测）** ｜ 基线：**v0.12.146 / versionCode 315（开发仓 main 快照）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-MCP-001` |
| 所属域 | 05-新增能力（网络守护域 · 智能外联） |
| 当前状态 | 已实现 · 待真机回归（JSON-RPC 2.0 子集协议内核 · L0/L1 只读白名单 · 配对码→token 鉴权 · 限速 · 关停 · 全量审计 · 默认关二段确认 · 页面可见才运行已落库） |
| 优先级 / 里程碑 | P2 / M4 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.146 / 315`；`SPEC-INDEX.md` 登记 404 份（含本规格） |
| 关联规格 | `SEC-012`（外部外联纪律援引）、`SEC-009`（能力边界——只读红线）、`N-LSND-001` / `N-HFS-001`（生命周期绑定即停 + wlan 绑定纪律范式）、`FEAT-039`（零权限控制面）、`SHL-009`（无系统写通道——白名单只读）、`N-ENG-011`（地标） |
| 标签 | MCP · JSON-RPC 2.0 · 只读白名单 · 配对码 · 会话 token · 限速 · 审计 · 默认关闭 · AI 外联 |

---

## 0. 结论先行

- **一句话**：把设备**只读**读数以 MCP 协议（JSON-RPC 2.0 over HTTP）受控外联给局域网 AI 客户端（Claude 等支持 MCP 的 host）：`initialize` 配对换会话 token → `tools/list` 看白名单 → `tools/call` 调只读工具。
- **三重闸门**（设计核心 —— **AI 输入绝不构成自由执行通道**）：① L0/L1 **只读白名单**硬编码表（L2+ 一律不进 `tools/list`，`tools/call` 无任何自由 shell 文本形态——L1 的 `command` 是枚举值不是字符串拼接）；② **配对码鉴权**（6 位 → 会话 token TTL 300s 活跃续期；连错 10 次自动关停）；③ **限速 10 次/分钟** + 全量审计（`DiagnosticsLog` Kind 扩展 `MCP`）。
- **诚实边界**：默认关闭（开启需二段确认 + 常驻免责说明卡）；页面可见才运行离开即停（离开即全撤会话）；无 wlan / 热点地址如实不开服务；`clipboard.peek` 等隐私敏感工具**不进第一版白名单**。
- **承载形态**：`BUILT_IN`，id `mcp-service`，NETWORK 分类，零权限控制面（工具执行面只读）。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 用 AI 客户端查询手机状态（电量 / 存储 / 进程） | FR-001 ~ FR-003 |
| U2 | 不给 AI 任何控制权 | 全规格（只读白名单） |
| U3 | 知道谁在调、调了什么 | FR-005 |

### 1.2 非目标（范围外，明确不做）

1. **写能力外联**：白名单内没有（也永不该有）任何写入工具；L2+ 风险级不进表。
2. **自由 shell 通道**：`tools/call` 不接受自由文本命令（`rm` / 任意字符串全部 `-32602` 拒绝并审计）。
3. **公网暴露 / HTTPS**：仅 wlan 接口；局域网语义边界。
4. **clipboard.peek**：剪贴板读取涉隐私面，第一版白名单不收（后续批次经隐私评审再议）。

## 2. 现状锚点（main 快照实测）

| 锚点 | 实测结论 |
| --- | --- |
| `ToolCatalog` | 48 工具无 MCP 条目（本批次 +3 → 51） |
| `N-HFS-001` | wlan 地址探测 / 生命周期即停 / 纯 JVM HTTP 承载范式先例（本规格同构） |
| `DiagnosticsLog` | Kind additive 扩展位（SQL_LAB 先例）—— 本规格 +`MCP` |
| anur 网关 | FEAT-048 的 L0–L3 四级风险标签语义为本白名单 `riskLevel` 的命名依据（复用语义，不复用执行面 —— MCP 工具是平台读数与只读命令，非 anur 模块能力） |

## 3. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | 协议内核：JSON-RPC 2.0 子集（`initialize` / `tools/list` / `tools/call` / `notifications/*` / `ping`）；`POST /mcp` + `Authorization: Bearer <token>`；坏 JSON `-32700` / 未知 method `-32601` / 内部 `-32603`；notifications 无 id 不回帧（HTTP 204） | `McpKernel.handle` / `McpServer` |
| FR-002 | 工具白名单（硬编码表）：L0 `battery.read` / `storage.usage` / `device.info` / `network.linkinfo`（平台读数）；L1 `shell.exec.readonly`（`command` ∈ `ps` / `df` / `meminfo` / `battery` 枚举模板，**无拼接面**）；`verdict` 入参裁决：未知工具 / 越权 args / L0 多余参数 → `-32602` + 审计；L2+ 与表交集为空（单测钉死） | `ToolWhitelist` |
| FR-003 | 鉴权：6 位配对码（每次开启重新生成）→ initialize 换 24 字节随机会话 token（TTL 300s，调用即续期）；Bearer 缺失 / 不符 / 过期 → `-32001`；连错 10 次 → 会话关停 `-32002`（页面停服要求重新开启） | `McpKernel.initialize` / `Session` |
| FR-004 | 限速：`tools/call` 10 次/分钟滑窗 → `-32003`；`tools/list` 不限速 | `rateLimited` |
| FR-005 | 审计：配对成功 / 鉴权失败 / 越权拒绝 / 超限 / 每次调用结果 → `DiagnosticsLog`（Kind `MCP`）；页面会话留痕 ≤200 行（仅会话内存） | 全链 `DiagnosticsLog` |
| FR-006 | 生命周期：默认关闭；开启二段确认；**页面离开即停并全撤**（`DisposableEffect` 结构性保证）；仅绑 wlan 接口；无地址如实不开 | `McpScreen` / `McpServer` |
| FR-007 | 执行面：`McpTools` 抽象（单测注入伪造）；Android 实现接 BatteryManager / StatFs / Build / ConnectivityManager（L0）与 ShellGateway 白名单命令（L1，需 Shizuku；不可用即人话失败） | `McpTools` / `AndroidMcpTools` |

## 4. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `Frame` | body / pairCode? / bearerToken? | 内核无全局态：每帧经参数注入当期配对码与 Bearer |
| `Session` | token? / expiresAtMs / pairFails / shutDown / callTimesMs | 会话快照由页面持有；内核只收参数 |
| `RpcRequest` / `RpcResponse` | kotlinx-serialization | `ignoreUnknownKeys` 前向兼容 |
| `ToolWhitelist.Tool` | name / description / riskLevel | riskLevel 只出现 L0/L1（`highestRiskLevel` 可断言） |
| `DiagnosticsLog.Kind` | +MCP("MCP 能力服务") | additive 扩展 |

## 5. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | 纯 JVM 内核（ARC-008） | `McpKernel` / `ToolWhitelist` 零 Android import；11 例单测（runBlocking 驱动） |
| 2 | AI 输入非执行通道 | `verdict` 枚举裁决 + 自由文本拒绝用例钉死（`rm -rf /data` → `-32602`） |
| 3 | fail-closed | 坏 JSON / 未知 method / 未知工具 / 越权 / 超限 / 过期全拒且各有人话错误码 |
| 4 | 生命周期即停 | 零 manifest 组件；`DisposableEffect` + ServerSocket close |
| 5 | 审计 | 全链 DiagnosticsLog；页面留痕 |
| 6 | 权限矩阵 | 控制面零权限；`ToolCatalogTest` 51 计数同步 |

## 6. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 鉴权链：未配对 / 错 Bearer → `-32001`；配对码连错 10 次关停 `-32002`；TTL 300s 过期拒绝 + 活跃续期语义（`McpKernelTest`） |
| AC-2 | 白名单：`tools/list` 只含 5 表项且零 L2+；未知工具 `-32602`；L1 自由文本（`rm -rf`）与多余参数拒绝；L0 参数拒绝 |
| AC-3 | 限速：第 11 次 `-32003`；滑窗 60s 过期后再放行 |
| AC-4 | 错误码族：坏 JSON `-32700` / 未知 method `-32601` / 工具执行异常 `-32603`；notifications 无 id 不回帧、ping 双态 |
| AC-5 | 承载：`POST /mcp` Bearer 解析；GET 说明页零机密；畸形请求断连；仅绑 wlan |
| AC-6 | `bash tools/local_gate.sh --jvm` 31 步全绿；`./gradlew test` 全绿；CI `Build & Test` 为合并判决唯一事实源 |

## 7. 实现清单

| 文件 | 角色 |
| --- | --- |
| `feature/mcplab/build.gradle.kts` | 新模块（kotlinx.serialization） |
| `feature/mcplab/.../McpKernel.kt` | 协议内核（JSON-RPC 子集 + 鉴权 + 限速 + 关停，纯 JVM） |
| `feature/mcplab/.../ToolWhitelist.kt` | 白名单硬编码表 + verdict 裁决（纯 JVM） |
| `feature/mcplab/.../McpTools.kt` | 执行面抽象 + Android 平台读数 / ShellGateway L1 实现 |
| `feature/mcplab/.../McpServer.kt` | HTTP 承载（POST /mcp + Bearer + wlan 绑定 + 断连纪律） |
| `feature/mcplab/.../McpScreen.kt` | 功能页（默认关二段确认 + 端点/配对码展示 + 会话留痕 + 全撤） |
| `feature/mcplab/src/test/.../McpKernelTest.kt` | 11 例协议全链单测 |
| `core/common/.../DiagnosticsLog.kt` | Kind +MCP（additive） |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 51 计数 |
| `AbyssRoot.kt` / `PagingTabContent.kt` | 双壳接线 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记 |

## 8. 未做事项与待真机验证

1. **SSE 流式响应**未做（v1 单请求单响应 JSON；MCP host 兼容性真机验证后再议流式）。
2. **clipboard.peek** 未进白名单（隐私面评审后再议——规格 §1.2）。
3. **多会话并发**未做（单会话语义：一次开启一个配对码一个 token；多 host 场景真机需求采样后再议）。
4. **真机矩阵**：各 MCP host（Claude / 其他）对本端点的握手兼容性；`ShellCommands` 四模板在 OEM 的输出形态；wlan 探测在双频 / 热点共存场景。
5. **N-OCRC-001（OCR）本批次不落仓**：bundled 端侧 tflite 模型资产无法在当前环境合规获取（净室纪律不允许凭空生成模型文件）；代码与资产分离落地后另行批次（诚实登记，不做半成品）。

## 9. 依据

- 《深渊工具_逆向工具箱对标方案》M4 批次；「MCP 服务：AI 工具；通过 MCP 控制此设备」缺口的**只读化**内置裁决（方案 §9 禁做清单第 3 条：AI 输入不构成自由执行通道）。
- 仓内先例：`N-HFS-001`（wlan 绑定 + 生命周期即停 + 纯 JVM HTTP 承载）、`N-LSND-001`（受控外联纪律）、`DiagnosticsLog.Kind` additive 先例。
