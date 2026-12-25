# N-NET-002 · 网络优化（流量审计合并升级）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（`:feature:netaudit` 合并升级为三页签 + `:core:shell` 纯 JVM 诊断命令面 / 策略动作工厂，可单测）** ｜ 基线：**v0.12.137 / versionCode 306（开发仓 main 快照 `c71ac149`）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-NET-002` |
| 所属域 | 05-新增能力（网络守护域 · 诊断 / 审计 / 策略） |
| 当前状态 | 已实现 · 待真机回归（诊断命令面 / 策略动作工厂 / 三页签页面 / 双壳接线 / 工具目录改名已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `c71ac149`；`AppInfo.kt` = `0.12.137 / 306`；`SPEC-INDEX.md` 登记 389 份（含本规格） |
| 关联规格 | `FEAT-017`（流量审计 NetAudit，本规格的合并对象）、`N-NET-001`（VpnService 深度包审计，规划中，与本规格互补不替代）、`SHL-009`（VerifiedAction 读回断言 / V2 禁静默吞错）、`ARC-007`（UiState 三态）、`N-UI-001` / `N-UI-002`（文案预算 / 显式取色）、`FEAT-039`（权限矩阵）、`N-POL-001`（系统控制中心流量策略面板，netpolicy 命令同源）、`N-ENG-008`（Spec 登记）、`N-ENG-011`（地标防静默回退） |
| 标签 | 网络优化 · 流量审计 · 诊断 · 私有 DNS · 流量节省 · uid-policy · 读回断言 · 零速率承诺 |

---

## 0. 结论先行

- **一句话**：把「流量审计」工具（`network-audit`）合并升级为「网络优化」：一个页面、三个页签 —— **诊断**（本机链路 + Shizuku 只读诊断读数 + 基于读数的提示）/ **流量审计**（原功能逐项保留：总览、截断横幅、搜索、系统 / 应用过滤、榜单、双向流量条、覆盖率行）/ **优化策略**（私有 DNS、流量节省、Wi‑Fi 扫描节流、应用后台策略）。原工具 id 不变，深链与权限矩阵零迁移。
- **诚实边界（继承调研结论）**：没有任何一条 shell 命令能真实抬升物理网速。本规格把 Shizuku 定位为**诊断、观测与网络策略配置载体**：策略写入改变的是「域名解析是否加密」「应用后台能否联网」「后台 Wi‑Fi 扫描频次」，全部如实标注，不做任何速率承诺。
- **写入纪律**：四类策略写入全部经 `ActionRunner`（apply 下发 → verify 读回断言 → 不一致自动 rollback），UI 只消费 `EffectState` 四态；写前必有差异预览与二次确认；旧态读不到就**不盲写**。
- **承载形态**：不新增 Gradle 模块、不新增权限、不新增第三方依赖；命令编排与解析落在 `:core:shell`（纯 JVM，47 例单测），页面落在 `:feature:netaudit`（与 `FEAT-017` 同模块）。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 打开一个工具就能看清当前网络状态（链路、信号、频段、MTU、解析、后台策略） | FR-001 / FR-002 |
| U2 | 原有流量审计（谁在用流量）不因升级而丢失 | FR-003 |
| U3 | 把调研确认可行的几项策略（加密解析、后台腾让、扫描权衡）做成可回滚的开关 | FR-004 ~ FR-007 |
| U4 | 任何写操作都先看清「改什么、谁受影响、何时失效」再确认，改坏了能一键还原 | FR-008 |
| U5 | 不被「提速」话术误导：页面只陈述读数与动作的真实作用层 | FR-009 |

### 1.2 非目标（范围外，明确不做）

1. **不做任何速率承诺或测速**：不显示「提升 xx%」类结论，提示只描述读数与可调项（调研结论：shell 身份碰不到射频 / 基带 / 内核队列）；
2. **不做 chain-3 按包断网**（`cmd connectivity set-chain3-enabled`）：AOSP 注释标「for debugging」，可用版本口径冲突（Android 11+ vs 15+），重启清除规则 —— 留待真机矩阵确认后独立评审；
3. **不做 root 侧能力**（拥塞控制 / qdisc / sysctl / tc / iptables）：shell 域不可达，且默认实现路径不得依赖 root；
4. **不写入整机限速键** `ingress_rate_limit_bytes_per_second`：它限制的是全部网络，会连目标应用一起限；
5. **不接入设备健康时间线**（`N-VIZ-001`）与 `NetHealthDelta` 前后对比：留待后续批次；
6. **不做私有 DNS 的 DoH**：系统「私有 DNS」只认 DoT 主机名，DoH 需应用侧逐请求接入，不属系统设置面；
7. 不申请任何新权限（本机读数走已声明的 `ACCESS_NETWORK_STATE` 与 `INTERNET`；预检只建 TCP 连接）。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 诊断读数 | `dumpsys wifi` / `ip addr show` / `settings get` / `cmd netpolicy get` / `cmd netpolicy help` 七项只读探针的聚合快照 `NetHealthSnapshot` |
| 本机链路 | 应用自身经 `ConnectivityManager` / `TrafficStats` 零权限读到的事实（链路类型 / 出口接口 / MTU / 计量 / VPN / 流量） |
| 提示 | `NetHealthVerdict.evaluate` 由读数推出的工程提示（良好 / 可改善 / 偏弱 / 提示四档），不是测速结果 |
| 策略写入 | 经 `ActionRunner` 执行的 `VerifiedAction`：下发 → 读回断言 → 不一致自动回滚 |
| 差异预览 | 写入前的确认对话框：当前值 → 目标值 + 生效范围（改了什么 / 谁看得见 / 何时失效） |
| 不盲写 | 旧态读不到时取消写入（回滚无从谈起的写入一律不下发） |

### 1.4 承载形态裁定

| 候选形态 | 裁定 | 理由 |
| --- | --- | --- |
| 原模块合并升级（`:feature:netaudit` 三页签） | **本规格落地** | 诊断为策略提供「当前值」，审计榜单为应用策略提供入口，三者共享同一批 uid / 应用名解析；拆成独立工具会重复采集 |
| 新增独立「网络优化」工具 | 不采用 | 工具数从 40 增至 41 且与流量审计大量重叠；保留原 id 可让既有用户零迁移 |
| 挂进系统控制中心（`:feature:syspower`） | 不采用 | 控制中心已有流量策略面板（`N-POL-001`），但其形态是「系统开关集合」，不承载诊断读数与审计榜单 |

## 2. 现状锚点（`c71ac149` 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `feature/netaudit/.../NetAuditScreen.kt` | 独立页面：`dumpsys netstats` 采集 + UiState 三态 + 截断横幅 + 搜索 / 过滤 + 榜单；解析器 `NetStatsParser` 纯 JVM 可单测 —— 本规格把它原样移入「流量审计」页签 |
| `core/shell/.../ShellGateway.kt` | 一次性 `sh -c` 语义，默认 30s 超时 / 单流 1MB，`truncated` 如实上报 —— 诊断探针的通道边界即此 |
| `core/shell/.../ActionRunner.kt` | apply → 两次读回（300ms / 1200ms）→ 不一致回滚，终态登记 `EffectStateStore` —— 策略写入的唯一执行器 |
| `feature/syspower/.../SysControlCommands.kt` | 既有 `NetPolicyCommands`：`cmd netpolicy get/set restrict-background` 与 uid-policy 的 0/1 二值通道；本规格在其上补齐 4（显式允许）的逐值还原 |
| `core/common/.../ToolCatalog.kt` | `network-audit` 条目：`required = NONE` + 零权限 / Shizuku 双模式；`ToolCatalogTest` 钉死 40 条工具与权限矩阵 —— 本规格只改标题与模式名 |
| 主仓关键词 | `private_dns` / `cmd netpolicy help` / `ip addr show` / `wifi_scan_always_enabled` 在本规格前均为零命中，属新增面 |

## 3. 能力边界（继承调研结论）

| 层 | 可达性 | 本规格的处置 |
| --- | --- | --- |
| 射频 / 空口 / 基带 / 运营商容量 | 不可达 | 只观测（RSSI / 协商速率 / 频段），不提供任何「调参」 |
| 内核队列与 TCP 栈（tc / sysctl） | shell 不可达（`CAP_NET_ADMIN` / SELinux） | 不做，不列入页面 |
| 网络策略面（netpolicy） | shell 可写，读回可断言 | 做成可回滚开关：流量节省、应用后台策略 |
| 系统设置面（settings） | shell 可写，读回可断言 | 做成可回滚开关：私有 DNS、Wi‑Fi 扫描节流 |
| 观测面（dumpsys / ip） | shell 只读 | 诊断读数卡 |

## 4. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | **本机链路卡**：零权限展示链路类型、出口接口、MTU、是否计量、开机以来与本应用的双向流量；读不到的字段显示「未读到」 | `LocalNetReader` / `LocalLinkCard` |
| FR-002 | **诊断读数**：七项只读探针聚合为 `NetHealthSnapshot`；部分失败如实横幅列出未读到的探针，全部失败落 Error 可重试 | `NetDiagCommands.collect` / `NetDiagTab` |
| FR-003 | **流量审计页签**：原页面的全部能力与文案逐项保留（总览 + 手动刷新、截断横幅、搜索、过滤 chips、榜单、图标、流量条、覆盖率行） | `NetAuditTab` / `NetAuditState` |
| FR-004 | **私有 DNS**：自动 / 关闭 / 两个境内 DoT 预设 / 自定义主机名；只收合法域名（拒绝 IP 字面量）；指定主机前先做 853 端口可达性预检，不可达则不写设置并说明后果 | `NetTuneActions.privateDns` / `PrivateDnsCard` |
| FR-005 | **流量节省**：全局后台数据开关，旧态先读回再下发，回滚写回真实旧态 | `NetTuneActions.dataSaver` / `DataSaverCard` |
| FR-006 | **Wi‑Fi 扫描节流**：权衡项（发现 / 漫游更及时 vs 更耗电），未设时回滚删除覆写项 | `NetTuneActions.wifiScanAlwaysAllowed` / `WifiScanCard` |
| FR-007 | **应用后台策略**：在审计榜单点选应用，可设 默认 / 拒绝后台流量 / 允许后台流量（流量节省白名单）；仅应用 uid（≥ 10000）开放；旧态为 4 时回滚逐值写回 4 | `NetTuneActions.uidPolicy` / `UidPolicyDialog` |
| FR-008 | **写入四步**：差异预览 → 二次确认 → 读回断言 → 不一致自动回滚；结果以四态徽章（颜色 / 图标 / 形状 / 文案）呈现，Applied 之外不得显示为已生效 | `NetPolicyController` / `NetConfirmDialog` / `PolicyResultRow` |
| FR-009 | **文案红线**：页面、目录与提示文案不得出现提速 / 加速 / 带宽分配 / 优先供应类表述；各卡只陈述自己改变的作用层 | §6 门禁 2 |
| FR-010 | **懒加载**：首次进入某页签才发对应探针；切换页签不丢已采快照与最近一次动作结果 | `NetOptState.ensureAudit / ensureHealth` |
| FR-011 | **诊断落诊断中心**：每条写入的 APPLY / VERIFY / ROLLBACK 阶段事件写入 `DiagnosticsLog`（`Kind.EFFECT_VERIFY`） | `netDiagnosticsSink` |

## 5. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `NetDiagCommands.NetHealthSnapshot` | `wifi` / `privateDns` / `dataSaver` / `wifiScanAlwaysAllowed` / `interfaces` / `netPolicySupport` / `failedProbes` / `truncated` | 读不到的探测项保持 null 并计入 `failedProbes`；绝不把「读不到」折成「没有」 |
| `WifiLinkInfo` | `rssiDbm` / `linkSpeedMbps` / `frequencyMhz` / `standard` / `supplicantState` + 派生 `band` | 行级 token 归因；RSSI 只认落在 [-127, -1] 的首个值（系统占位大数不算读到） |
| `NetInterface` | `name` / `mtu` / `ipv4Global` / `ipv6Global` | 只收 UP 态接口（不含 lo），地址只收 `scope global` |
| `PrivateDnsSetting` | `mode` / `specifier` / `explicit` | 未设（"null"）= 系统默认「自动」，`explicit = false`；未知模式 → null |
| `LocalNetSnapshot` | `linkType` / `interfaceName` / `mtu` / `metered` / `vpnActive` / 四项流量 | 零权限读数；`TrafficStats` 返回 -1 视为不支持 → null |
| `EffectState<*>` | Applied / Reverted / Blocked / ProfileOnly | `SHL-009` 四态，页面按 `badgeTone()` 映射为徽章 |

解析器与动作工厂的行为由单测钉死：`NetDiagCommandsTest` 17 例、`NetTuneActionsTest` 20 例、`NetHealthVerdictTest` 10 例、`NetOptUiModelTest` 7 例。

## 6. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | 每条写命令必带 `verify` 与 `rollback` | 四条 `VerifiedAction` 均显式提供；`tools/verified_action_guard.py` V1 静态门禁覆盖 |
| 2 | 提速宣称红线 | `NetHealthVerdictTest` / `NetOptUiModelTest` / `ToolCatalogTest` 对全部提示、页签、预设、策略人话与目录标题做机器断言；专门的 CI 关键词门禁列为后续批次（§9） |
| 3 | `cmd netpolicy` 写入前探测本机子命令 | `NetDiagCommands.parseNetPolicyHelp`；帮助文本拿不到时不得据此判「不支持」，以读回断言为准 |
| 4 | 写 4（显式允许）专项 | 旧态先读回并记录；回滚逐值还原（含 4）；旧态读不到 → Blocked 且零写入 |
| 5 | 整机限速键禁入 | 页面与命令面均不出现 `ingress_rate_limit_bytes_per_second` |
| 6 | 私有 DNS 只写主机名、失败给人话 | `normalizeHostname` 拒绝 IP 与非法标签；预检不可达落 Blocked 并提示「改回自动即恢复」 |
| 7 | 回滚统一 | settings 类：未设则 `settings delete`，否则写回原值；netpolicy 类：写回真实旧态 |
| 8 | 地标登记 | `tools/landmarks.txt` 登记 `NetDiagCommands` / `NetTuneActions` / `NetOptScreen` 与功能页路由四处 |
| 9 | 禁静默吞错 | 取消异常一律穿透；未预期异常落 Blocked 并保留技术细节（`verified_action_guard` V2） |

## 7. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 未授权 Shizuku 时进入页面：「诊断」页签的本机链路卡仍有真实读数，其余区域显示授权指引，无任何写命令发出 |
| AC-2 | 授权后「诊断」读数与 `adb shell` 手工执行同名命令的输出一致；关闭 Wi‑Fi 时不出现 Wi‑Fi 连接卡 |
| AC-3 | 「流量审计」页签的总下载 / 总上传 / 榜单顺序 / 过滤与搜索结果，与升级前版本在同机上逐项一致 |
| AC-4 | 私有 DNS 指定主机：确认后系统设置的「私有 DNS」页显示同一主机名；在系统设置里改回后，本页刷新读数同步变化 |
| AC-5 | 人为制造读回不一致（如系统立即回写）：页面显示「已回滚」徽章与人话原因，系统设置保持原值 |
| AC-6 | 应用后台策略选「允许后台流量」后再改回「默认」，再切换到「拒绝」并令其回滚，最终值回到「允许后台流量」（逐值还原） |
| AC-7 | 系统 uid 的榜单行不可点选；应用 uid 行可点选并弹出后台策略对话框 |
| AC-8 | 全页面文案搜索「提速 / 加速 / Boost / 带宽分配 / 优先供应」零命中；页脚诚实声明常驻 |
| AC-9 | `bash tools/local_gate.sh --jvm` 28 步全绿；`./gradlew test` 全绿 |

## 8. 实现清单

| 文件 | 角色 |
| --- | --- |
| `core/shell/src/main/kotlin/com/abyss/tools/core/shell/NetDiagCommands.kt` | 只读诊断命令面 + 解析器 + `collect` 聚合 |
| `core/shell/src/main/kotlin/com/abyss/tools/core/shell/NetTuneActions.kt` | 四条策略写入的 `VerifiedAction` 工厂与生效范围声明 |
| `core/shell/src/main/kotlin/com/abyss/tools/core/shell/NetHealthVerdict.kt` | 诊断提示纯函数与页脚诚实声明 |
| `core/shell/src/test/kotlin/com/abyss/tools/core/shell/Net*Test.kt` | 47 例单测（有状态伪造网关回放读回值） |
| `feature/netaudit/src/main/kotlin/com/abyss/tools/feature/netaudit/NetOptScreen.kt` | 页面容器 / 状态持有 / 写入编排 / 共享小件 |
| `feature/netaudit/src/main/kotlin/com/abyss/tools/feature/netaudit/NetAuditTab.kt` | 流量审计页签（由 `NetAuditScreen.kt` 改名，功能逐项保留） |
| `feature/netaudit/src/main/kotlin/com/abyss/tools/feature/netaudit/NetDiagTab.kt` | 诊断页签 |
| `feature/netaudit/src/main/kotlin/com/abyss/tools/feature/netaudit/NetPolicyTab.kt` | 优化策略页签与应用后台策略对话框 |
| `feature/netaudit/src/main/kotlin/com/abyss/tools/feature/netaudit/LocalNetReader.kt` | 零权限本机链路读取 |
| `feature/netaudit/src/test/kotlin/com/abyss/tools/feature/netaudit/NetOptUiModelTest.kt` | 7 例页面纯模型单测 |
| `app/src/main/kotlin/com/abyss/tools/ui/AbyssRoot.kt` / `paging/PagingTabContent.kt` | 双壳路由改为 `NetOptScreen` |
| `core/common/src/main/kotlin/com/abyss/tools/core/common/ToolCatalog.kt` | `network-audit` 标题改为「网络优化」，模式名同步 |

## 9. 未做事项与待真机验证

1. **chain-3 按包断网**：待确认各 OEM / 版本的可用集合后独立评审（见 §1.2）。
2. **专门的提速宣称 CI 关键词门禁**（调研方案 §7 门禁 2）：本规格以单测断言落地同一约束；把规则升格为 `tools/` 下独立门禁并接入 `local_gate.sh` 需同步改动门禁步骤表与多份文档，列为后续独立门禁 PR。
3. **`cmd netpolicy get uid-policy` 的版本口径**：已按「官方形态 `POLICY_XXX (N)` / 裸整数」解析并在未知形态下 fail-closed；各厂商 ROM 的真实回显待真机矩阵确认。
4. **`dumpsys wifi` 形态漂移**：行级 token 归因覆盖 Android 8~13 的已知写法；未识别形态下 Wi‑Fi 连接卡不出现，页面提示「未读到」。
5. **853 端口预检的视角差异**：预检由本应用 socket 发起，系统解析器走的网络策略可能不同；预检通过不等于 DoT 一定可用，最终以系统设置页的状态为准。
6. **诊断接入设备健康时间线**（`N-VIZ-001`）与前后对比 `NetHealthDelta`：后续批次。

## 10. 依据

- 调研底稿：《网速优化完整方案_spec》（`NET-PERF-COMPLETE-001`）、《Shizuku 网速优化方案_spec》及其附录 A（21 仓克隆核验）/ B（DNS 专项）/ C（按应用优先供应）、《仓库克隆清单》。本规格取其中 M1（诊断优先）与 M2（策略配置面，不含 chain-3）落地，M3（下载器自适应并发）与 M4（`N-NET-001`）不在本规格范围。
- 仓内先例：`FEAT-017`（流量审计）、`SHL-009`（生效态断言层）、`N-POL-001`（系统控制中心流量策略面板）、`N-LOG-001`（dump 型只读工具的页面纪律）。
