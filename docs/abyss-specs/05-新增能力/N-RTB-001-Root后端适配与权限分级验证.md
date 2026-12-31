# N-RTB-001 · Root 后端适配与权限分级验证

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 权限引擎）  
> 状态：**已登记 · 实施中（P2-B / P4 Track A 已落地；P11-B / P11-C 已交付；0.7 = OPEN-3 裁决落库（DL-023）——P11-D 统一权限调度已交付：选择器 / 回退表 / 调度器 PR #457 / #458）** ｜ 优先级：**P1** ｜ 里程碑：**M6** ｜ 承载形态：**`:core:privilege` SPI 扩展 + `core:shell` root 探测/通道 + `:app` 装配 + 权限中心 UI** ｜ 基线：**v0.12.191 / main `83b02f64`（P11-A 批次）** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-RTB-001` |
| 所属域 | 新增能力 · 权限引擎（Abyss Privilege Engine） |
| 承载形态 | `:core:privilege`（PrivilegeBackend SPI + BackendRegistry + `backend/rootsu/` Track A 全套，纯 JVM）+ `core:shell`（RootShellGateway su 通道）+ `app/.../backend`（装配 + 探测事实采集 + 控制器）+ `feature:shizukukit`（权限中心后端分区） |
| 当前状态 | 已登记 · 实施中（P2-B / P4 Track A 已落地；P5 档案源未授权） |
| 优先级 / 里程碑 | P1 / M6 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main `1e181ce7`；v0.12.157 / versionCode 326 |
| 关联规格 | `ADR-023`（双轨道与四关准入）、`N-DPR-001`（设备读数）、`N-DCP-001`（兼容裁决）、`DC-027`（档案契约）、`RM-007`（研究路线登记）、`QA-015`；修订 `ARC-011`（0.3，能力模型）；对齐 `N-NXS-001`～`004` / `SHL-009`（VerifiedAction）/ `SHL-006`（Provider 七变体） |
| 标签 | 双轨道 · PrivilegeBackend SPI · 权限六级 · 身份断言 · 临时会话 · 唯一取权入口不变 |

## 1. 背景与现状锚点（Phase 0 审计结论，main `1e181ce7` 复核）

- root 相关现状：全仓无 root 管理器检测（magisk/kernelsu/apatch 仅 4 处注释）、无 root 执行通道（`ShellGateway` 唯一真实实现 = Shizuku newProcess；接口注释已预留 Root 扩展）、无执行级身份断言（uid 事实全部来自 API 自报：`Shizuku.getUid()` / `Process.myUid()`）、唯一 `su` 调用 = `NexusStarter` 激活归墟；
- `ARC-011` FR-001「不设 root 能力」与 `N-NXS-003` §3.3「不自带提权」是既有红线 → 由 `ADR-023` 以双轨道 + 四关准入细化，本规格是其承载；
- 归墟引擎全套授权底座现成（`PrivilegeClient` / `HostGrantGate` / `NexusGrant` TTL / 九态状态机 / 审计）——本规格**只扩展不另起**（`nexus_invariant_gate` I-9/I-10 守卫面不变）。

## 2. 目标与非目标

### 2.1 目标

1. 后端适配器统一 SPI（八方法）+ 注册表，**双轨道在架构与产品展示上明确分离**（`ADR-023` D-1）；
2. Track A 首个后端 `ROOT_SU`：探测既有 Root → 用户授权 → 调用既有 `su` → **验证真实 UID 与权限能力** → 会话生命周期管理（撤销 / 过期 / 重启失效如实反映）；
3. 权限六级模型与身份断言（后端自报成功不采信）；
4. 引擎状态机前置段（设备识别 / 兼容性检查）与归墟九态衔接。

### 2.2 非目标

- **Track B 本阶段零可执行物**：不集成任何提权载荷、不打包二进制、不引入 PoC 仓库代码（`RM-007` 登记态 + `ADR-023` 四关）；
- 不撤销 / 不绕过既有红线：归墟本体不引入提权逻辑（D-2）；`PrivilegeClient` 仍是唯一取权入口，后端不得自建取权面；
- 不做 Shizuku / ADB 权限的 Root 冒充展示（D-4）；
- 不做 Bootloader 解锁、不修改系统分区（用户 Spec PART 8）；
- 不通过远程配置下发任何可执行命令（`DC-027` 红线）。

## 3. 双轨道架构（`ADR-023` D-1 承载）

| 轨道 | 定义 | 首期内容 | 产品展示 |
|---|---|---|---|
| **Track A · Existing Root Backend** | 设备已有 Root（用户自装管理器）时的权限接入 | `ROOT_SU` 后端：su 探测 / 授权 / 执行 / 断言 / 会话 | 权限中心「既有 Root 接入」分区 |
| **Track B · Temporary Root Research Track** | 未 Root 设备的临时提权研究 | `RM-007` 四条路线登记 + `PrivilegeBackend` 占位注册（status=REGISTERED，不可执行） | 权限中心「临时提权研究」独立分区（只读研究记录，无执行按钮） |

两轨道在 `BackendMetadata.track` 字段、注册表分类、UI 分区三面强制区分；`ROOT_SU` **不得**展示为「临时 Root」能力（它不改变设备 Root 状态）。

### 3.1 四轨道扩展（P11-A 0.6 定稿——多模式权限后端）

P11 将轨道枚举从两轨扩展为四轨（`BackendTrack` 值域扩展，三面强制区分纪律不变）：

| 轨道 | 定义 | 首期后端 |
|---|---|---|
| `EXISTING_ROOT`（原 Track A） | 设备已有 Root（用户自装管理器）时的权限接入 | `root-su`（现役扩展：操作目录化） |
| `SHELL_CHANNEL`（新） | shell 层通道（uid 2000 身份域：Shizuku 家族 / 本地无线 ADB / shell 启动的归墟） | `shizuku-shell`；`adb-wireless-local`（OPEN-2 占位——**非 Track B**，零可执行） |
| `POLICY_DELEGATION`（新） | 策略委托层（DevicePolicyManager 委托：无进程身份提升，身份轴与进程轴正交） | `dhizuku` / `device-admin` |
| `TEMPORARY_ROOT_RESEARCH`（原 Track B） | 临时提权研究（零可执行维持，ADR-023 四关准入不变） | 研究占位 ×4（不动） |

轨道语义红线：四轨**互不等价**——按操作建立能力矩阵（`P11_后端能力矩阵正式版.md`），无「后端 A ≈ 后端 B」合并陈述；`nexus-daemon` 视图按断言身份归轨（THEORETICAL 登记态）。实施规格与蓝图 = `docs/implementation/P11/P11_统一权限后端正式架构规格.md`（六层架构 / 组件契约 / 术语表），编码准入 = `docs/implementation/P11/P11_分阶段编码准入规格.md`（P11-A~G，安全收口前置）。

## 4. 功能需求

### 4.1 后端 SPI 与注册表

| 编号 | 需求描述 |
|---|---|
| FR-001 | `PrivilegeBackend` SPI 落 `:core:privilege`（纯 JVM）：`metadata()` / `checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict)` / `requiredCapabilities()` / `status()` / `requestAuthorization()` / `verifyGrantedCapabilities()` / `revokeAuthorization()` / `closeSession()`；具体签名结合既有 Kotlin 架构在 P2 实施批定稿，方法集合不得缺项。 |
| FR-002 | `BackendMetadata` 声明式元数据：`id / version / track(A|B) / displayName / authMethods / deviceScope / systemScope / requiredPermissions / riskLevel / verificationStatus(六状态对齐 N-DCP-001) / sourceUrl / licenseState`；注册表构造期全字段校验，缺项即拒。 |
| FR-003 | `BackendRegistry`：注册 / 注销 / 按轨道枚举 / 按 id 查询；空注册表 fail-closed（无可用后端 ≠ 全部允许）；Track B 后端注册对象**只携带元数据不携带可执行逻辑**（占位注册，status 恒 REGISTERED）。 |
| FR-004 | 静态门禁扩展（实施批次落）：后端实现类只许出现在登记目录；禁止 feature 层直连后端（对齐 I-10 模式）；Track B 目录出现 `Runtime.exec` / 载荷字节即红。 |

### 4.2 权限六级与身份断言（`ADR-023` D-4）

| 编号 | 需求描述 |
|---|---|
| FR-005 | `PrivilegeElevation` 六级模型（纯 JVM 枚举，展示与判定两用）：`NORMAL_APP` / `ADB_SHELL` / `SHIZUKU` / `ROOT_UID` / `ROOT_WITH_RESTRICTED_SELINUX` / `ROOT_WITH_FULL_VERIFIED_CAPABILITIES`；级别判定**只由身份断言结果支撑**，后端自报不采信。每级的**实际验证依据**（必要条件全部为读回断言，缺一即不成立）：见 §4.2.1 判定依据表与四条判定红线。 |
| FR-006 | 身份断言动作（VerifiedAction 范式，`SHL-009` 同款纪律）：apply = 经通道执行 `id`（或等价只读命令）→ verify = 输出解析 UID 与上下文断言（uid==0 才是 ROOT_UID；uid==2000 只能是 ADB_SHELL）→ rollback = 终止会话；断言失败 → 会话标记 VERIFICATION_FAILED，绝不进入 AUTHORIZED。 |
| FR-007 | SELinux 上下文断言：`ROOT_WITH_RESTRICTED_SELINUX` = uid==0 ∧ SELinux 域读回（`id -Z` / `/proc/self/attr/current`）且处于受限域（如管理器 `su` 域，而非全权域）；`ROOT_WITH_FULL_VERIFIED_CAPABILITIES` = uid==0 ∧ SELinux 域断言通过 ∧ 能力位逐项 `CapEff` 读回核对；断言依据必须可追溯（原始输出入审计）。 |
| FR-008 | 展示红线：Shizuku / ADB Shell / 普通应用权限**禁止**以 Root 字样或 Root 档位视觉呈现；`ShizukuFacet.serverUid`（既有「高危动作二次门禁」预留挂点）接入断言消费。 |

#### §4.2.1 六级判定依据表（每级的实际验证依据）

| 级别 | 实际验证依据（读回断言的合取，全部必要） | 不成立的常见误判 |
|---|---|---|
| `NORMAL_APP` | 无任何特权通道可用（基线态，无需断言） | — |
| `ADB_SHELL` | 特权通道执行 `id` 读回 **uid==2000**（shell 域） | Shizuku 授权 ≠ 自动 ADB_SHELL——Shizuku 服务端身份必须经同一断言（见下） |
| `SHIZUKU` | Shizuku 家族通道已授权（binder ∧ checkSelfPermission）∧ 经该通道 `id` 读回 uid==2000；**等级描述的是通道形态，身份以断言为准** | Shizuku 服务端以 root 运行时（`serverUid==0`），经断言应判 **ROOT_UID 及以上**（展示「Shizuku 通道 · root 服务端」）——**Shizuku 不自动等于固定权限等级** |
| `ROOT_UID` | `id` 读回 **uid==0** | **uid==0 ≠ 完整系统能力**：仅证明进程 uid，SELinux 域 / 能力位 / 命名空间须另行断言（下两级） |
| `ROOT_WITH_RESTRICTED_SELINUX` | uid==0 ∧ SELinux 域读回为受限域 | 无 SELinux 域读回时不得判此级及以上 |
| `ROOT_WITH_FULL_VERIFIED_CAPABILITIES` | uid==0 ∧ SELinux 域断言通过 ∧ `CapEff` 逐项读回验证 | **CapEff 单独不构成判定**（无 uid==0 不算，且 CapEff 全集 ≠ 全部系统能力）；本级语义 = 「声明的能力位**全部读回验证通过**」，不是「拥有全部系统能力」的承诺 |

**四条判定红线**（单测与静态门禁双守卫，`QA-015` A 组）：

1. **等级只由断言结果就低就实判定**——任何未断言的维度不得假定为通过（fail-closed）；
2. **UID=0 不等于完整系统能力**——uid==0 只授予 ROOT_UID；更高两级须 SELinux 域与能力位断言；
3. **Shizuku 不自动等于固定权限等级**——通道事实（已授权）与身份等级（断言结果）分离，服务端 root 运行时按断言升级判定；
4. **CapEff 不能单独证明完整 Root 能力**——能力位读回只是 FULL_VERIFIED 的必要条件之一，且其含义限于「已声明能力位的读回验证」。

### 4.3 Track A · ROOT_SU 后端

| 编号 | 需求描述 |
|---|---|
| FR-009 | `RootAvailabilityProbe`（`core:shell`，纯 JVM 探测内核 + `:app` 装配）：su 二进制存在性（PATH 枚举只读探测）+ root 管理器家族识别（Magisk / KernelSU / APatch / Sui 等包可见性，`<queries>` 声明）+ 授权状态预判（`su -c id` 只读探针，失败保守判不可用）；探测异常一律保守（fail-closed，仿 `ProviderDetector` 纪律）。 |
| FR-010 | `RootShellGateway` 实现 `ShellGateway`（接口零改动）：per-command `su -c` 执行；`ShizukuShellGateway` 的管道纪律整体复刻（`StreamGuards` 双流并发 / 1MB 上限 / 看门狗 / 有界 join）；`ConcurrentShellGateway` 闸门复用；与 Shizuku 通道并存（`ShellGateway.kt` 注释预留位）。 |
| FR-011 | 授权流：探测 → **L1 资格门（前置，E2-a）**：进入授权流前须 `allowsHighPrivilege(verdict)` 为 true（VERIFIED ∧ 来源 `REMOTE_CURRENT`，`N-DCP-001` FR-005）；为 false 时不进入用户授权段，收敛到前置异常态（FR-014）；**Track A `ROOT_SU` 不设例外**（G-7，统一规则无特判）；当前无既有静态门禁，强制力随 FR-004 静态门禁扩展落（G-6）→ 用户明示授权（root 管理器 su 弹窗即用户动作，App 侧展示引导与预期）→ 授权结果由身份断言确认；su 拒绝 / 超时 → PERMISSION_DENIED + 人话原因。 |
| FR-012 | 会话生命周期：会话 TTL（复用 `NexusGrant` 语义）+ 空闲回收 + 主动停止（`closeSession`）；设备重启 → 探测降级如实反映（不缓存旧 AUTHORIZED）；会话结束执行回收链（终止子进程、清理引用、审计落账）。**双撤销语义（两类事件严格区分，UI 人话与审计分账）**：(a) `SESSION_REVOKED`（内部撤销）= closeSession / 用户撤销 / TTL 用尽 → 仅 **App 内部会话**失效并执行回收链，**不改变 root 管理器中的 su 授权状态**——UI 必须明示「本应用会话已结束；如需撤销 su 授权，请在 root 管理器（Magisk/KernelSU/APatch）中操作」，**禁止**把关闭内部会话表述为「已撤销 Root 授权」；(b) `SUPERUSER_GRANT_REVOKED`（外部事实）= 用户在管理器侧撤销 su 授权 → App 只能通过被动探测发现（身份断言失败 / su 拒绝），发现后按对应失败态（`PERMISSION_DENIED` / `VERIFICATION_FAILED`）降级 + 人话「su 授权已被撤销，请重新授权或检查管理器」；两类事件分别落审计（Kind 扩展区分），不得混记。**与档案来源「会话」的区分（E2-c）**：本 FR 的后端会话（TTL 会话）与 `N-DCP-001` §4.1 档案来源的「会话」（`REMOTE_CURRENT` / `REMOTE_CACHED` 边界）是两个概念，后者定义留 P5（G-11），不得互相推导。 |
| FR-013 | 审计：探测 / 授权 / 断言 / 执行 / 撤销 / 回收全事件落 `DiagnosticsLog` + `SessionLog`（扩展 `NexusAudit` Kind，不新建通道）；命令明文不入日志（`N-NXS-002` §4.4 同款纪律）。 |

### 4.4 状态机前置段（与归墟九态衔接）

| 编号 | 需求描述 |
|---|---|
| FR-014 | 引擎前置状态（纯 JVM，`:core:privilege`）：`INSPECTING → DEVICE_IDENTIFIED → COMPATIBILITY_CHECKING → COMPATIBILITY_CONFIRMED`，异常态 `UNSUPPORTED / UNKNOWN_DEVICE`；与既有授权段（`AUTHORIZATION_PENDING / AUTHORIZING / VERIFYING / AUTHORIZED`，映射归墟激活与 grant 流）和既有失败语义（`PERMISSION_DENIED / AUTHORIZATION_FAILED / VERIFICATION_FAILED / SESSION_EXPIRED / SESSION_REVOKED / ERROR`，映射 `GrantErrorCode` 与 `NexusPhase.Failed`）**逐态有明确转换条件**，不另起第二状态机（扩展 `NexusModels` 或新增前置枚举 + 映射）。**`SESSION_REVOKED` 仅指 App 内部会话撤销**（FR-012 (a)）；root 管理器侧 su 授权被撤是外部事实（FR-012 (b)），按 `PERMISSION_DENIED` / `VERIFICATION_FAILED` 收敛，不占用 `SESSION_REVOKED`。**前置段消费组合层 verdict（E2-b）**：`COMPATIBILITY_CHECKING` 的输入是组合层产出的 verdict（`N-DCP-001` §3.6 强制句②：不得绕过组合层直接读取裁决器原始输出或档案声明状态）；`allowsHighPrivilege` 为 false（含裁决级 UNKNOWN、无唯一最大元冲突、来源无资格）→ 不进入授权段，收敛到前置异常态。**前置异常态名（P2-B 0.4 定稿）**：`UNSUPPORTED` = 档案声明式排除；`UNKNOWN_DEVICE` = 其余一切不具资格情形——UNKNOWN 各路径（无档案 `NO_PROFILE` / 无匹配 `NO_MATCH` / 不可判定 `S2` / 无唯一最大元冲突 `CONFLICT`）/ 来源无资格（VERIFIED ∧ 非 `REMOTE_CURRENT`，E1）/ 基准非 VERIFIED（THEORETICAL / UNTESTED / PATCHED）/ 后端 adapterId 未注册（组合层路径②）——原因类别枚举 `CompatibilityRejectionReason`（七类，人话）逐一可追溯，绝不吞掉。作用域归属经组合层 `SCOPE_ADAPTER` 证据标注解析（`N-DCP-001` 0.5 集成协议——UNKNOWN 输出携带作用域归属；无档案全局态无标注 → `NO_PROFILE`）。 |
| FR-015 | 任何验证失败不得进入 AUTHORIZED（断言失败 / 快照不可用 / 授权被拒均收敛到对应失败态 + 人话原因）。 |

### 4.5 权限中心 UI（P3）

| 编号 | 需求描述 |
|---|---|
| FR-016 | 权限中心扩展（`feature:shizukukit` 归墟控制台新分区，不另起 UI 体系）：设备环境检测 / 设备详情 / 兼容性结果（六状态 + 证据链）/ Track A 后端状态与授权入口 / Track B 研究记录（只读）/ 权限能力分级展示（六级 + 断言依据）/ 会话管理 / 操作日志（复用审计面板）。 |
| FR-017 | 双壳成对接线（`AbyssRoot` + `PagingTabContent`，I-10）；复用既有主题组件、支持深色模式；未授权时明确显示当前真实权限状态，无虚假成功动画（用户 Spec PART 5）。 |
| FR-018 | 新入口地标登记 `tools/landmarks.txt`；工具目录若登记独立工具页须 `ToolAccess` 权限矩阵同步（`ARC-011` FR-006）。 |

### 4.6 多模式权限后端扩展（P11；0.6 新增——实施批次 P11-B~F 待授权）

| 编号 | 需求描述 |
|---|---|
| FR-019 | `OperationCatalog` 操作目录 + `BackendOperationSpec`（纯 JVM，`:core:privilege/backend/ops/`）：operationId / displayName / riskNote / channelType / minElevation / requiredNexusCaps / **`archiveGate`（REQUIRED / N_A——封闭枚举；**0.7 OPEN-3 裁决 DL-023：EXEMPT 废止，Root 轨恒 REQUIRED、构造期拒绝 N_A**；UNSUPPORTED 声明式排除全轨仍生效、四条件零削减）** / idempotency / userConfirmationRequired（默认 true）/ params schema（类型/域/token 级约束）/ commands（固定命令模板，**必须引用既有命令工厂产物或常量——零运行时拼串**，`operation_catalog_gate.py` 守卫）/ assertion / verify / rollback。`RootOperation.IDENTITY_PROBE` 迁移为首条 spec。操作语义单后端性：同一 operationId 在任何后端 spec 唯一。 |
| FR-020 | `OperationCapableBackend` **独立接口**（`: PrivilegeBackend`）：`supportedOperations()` 白名单 + `executeOperation(op, params, budget): Result<ChannelOutcome>`——**不进 SPI 八方法**（FR-001「方法集合不得缺项」契约保持封闭）；三面分离：status（检测）≠ supportedOperations（能力）≠ verifyGrantedCapabilities（身份断言，唯一可信源）。 |
| FR-021 | `BackendFailure` 密封类 13 态（Unavailable / NotAuthorized / NotSupported / DeviceIncompatible / Denied / IdentityMismatch / Timeout / ChannelError / ExecutionFailed / **Partial(appliedSteps, failedStep)** / **UnknownState** / Busy / Cancelled）；与 `RejectionKind`（引擎闭环拒绝）与 `ExecutionSession.Outcome`（五态+INCOMPLETE）映射闭合；PARTIAL/UNKNOWN_STATE 诚实纪律：绝不整单报成功/失败。 |
| FR-022 | `BackendSelector` 接口 + `DefaultBackendSelector`（纯函数）+ `DispatchPolicy` 值对象：六轴判定（白名单/身份/grant/通道/档案/运行时）+ 就低就实排序 + 用户钉选 + 6×8 回退决策表（幂等性 × 失败类型）；**回退不升级**（候选重新全轴判定；授权动作恒用户显式；`BACKEND_FALLBACK` 审计落账）；调度器零放行面。**0.7（DL-023）：统一调度器 `PrivilegeScheduler` 前置入 P11-D 实施**（执行唯一经 16 相位引擎闭环；L1 / G-7 / `allows()` 既有语义不变；四机制分层：兼容证据 / 资格判定 / 后端能力 / 用户授权与执行许可不得合并或相互替代；最小签名兼容档案只提供兼容证据——生产信任根与正式档案发布归负责人审批）；P12 消费同一冻结契约。 |
| FR-023 | 四新后端视图契约：`shizuku-shell`（ShellProviderBackend——status 桥 ShizukuMonitor，断言=`id` 读回）/ `dhizuku`（DhizukuBackend——三方交叉断言）/ `device-admin`（DeviceAdminBackend——isAdminActive）/ `nexus-daemon`（NexusDaemonBackend——THEORETICAL 登记视图，区分「登记存在」与「实际可用」）；后端经注入式通道接口保持纯 JVM（I-4）。`adb-wireless-local` 占位登记（SHELL_CHANNEL 轨零可执行，OPEN-2 未授权不编码）。 |
| FR-024 | 五层状态模型（S1 通道存在 / S2 通道就绪 / S3 通道已授权 / S4 执行已断言 / S5 操作真实可用）：`shellAvailable` 单布尔解耦（设备探测 shell 侧采集 = 任一 shell 通道 S2∧S3 即可执行，与归墟 daemon 激活解耦）；权限中心后端总览分区按五层展示；断言缓存=进程生命周期（重启清零，A-006）。验收条件 D2-1~D2-5 见 `P11_产品级死锁解决方案.md` §2。 |

## 5. 契约与接口（聚合视图）

```kotlin
// :core:privilege —— 纯 JVM 扩展
enum class PrivilegeElevation { NORMAL_APP, ADB_SHELL, SHIZUKU,
    ROOT_UID, ROOT_WITH_RESTRICTED_SELINUX, ROOT_WITH_FULL_VERIFIED_CAPABILITIES }

enum class BackendTrack { EXISTING_ROOT, TEMPORARY_ROOT_RESEARCH }

// P2-B 0.4 定稿：后端运行时状态（与元数据声明分离；Track B 占位恒 REGISTERED）
enum class BackendStatus { REGISTERED, AVAILABLE, UNAVAILABLE, ERROR }

data class BackendMetadata(
    val id: String, val version: String, val track: BackendTrack, val displayName: String,
    val authMethods: List<String>, val deviceScope: String, val systemScope: String,
    val requiredPermissions: List<String>, val riskLevel: String,
    val verificationStatus: CompatibilityStatus,      // 值域四态（P2-B 0.4）：VERIFIED / THEORETICAL / UNSUPPORTED / UNKNOWN
    val sourceUrl: String?, val licenseState: String, // sourceUrl = 公开来源标识（CVE / 仓库 URL；null = 不可核实）
)

interface PrivilegeBackend {
    fun metadata(): BackendMetadata
    fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict): Boolean
    fun requiredCapabilities(): Set<NexusCapability>
    fun status(): BackendStatus
    suspend fun requestAuthorization(): Result<AuthorizationHandle>
    suspend fun verifyGrantedCapabilities(): Result<PrivilegeElevation>   // 身份断言，唯一可信源
    suspend fun revokeAuthorization(): Result<Unit>
    suspend fun closeSession(): Result<Unit>
}

// P2-B 0.4 定稿：引擎统一相位（FR-014 前置段 + 授权段 + 失败态；新增枚举 + 映射路线）
enum class PrivilegeEnginePhase { INSPECTING, DEVICE_IDENTIFIED, COMPATIBILITY_CHECKING,
    COMPATIBILITY_CONFIRMED, UNSUPPORTED, UNKNOWN_DEVICE, AUTHORIZATION_PENDING,
    AUTHORIZING, VERIFYING, AUTHORIZED, PERMISSION_DENIED, AUTHORIZATION_FAILED,
    VERIFICATION_FAILED, SESSION_EXPIRED, SESSION_REVOKED, ERROR }

// 六级判定内核（FR-005 / §4.2.1：断言读回结构化结果 → 就低就实判级 + 证据链）
object ElevationJudge { fun evaluate(readback: IdentityReadback, requiredCapabilities: Set<String>): Verdict }

// 前置段评估器（FR-011 L1 资格门；组合层 verdict 唯一输入）
object PreFlight { fun evaluate(profile: DeviceProfile?, verdicts: List<CompatVerdict>,
    records: List<CompatProfile>, adapterId: String, registry: AdapterRegistryQuery): Outcome }

// 并发安全状态机（CAS 原子推进；非法转换必拒；终局态仅 restart 显式重开）
class EngineStateMachine { fun advance(to: PrivilegeEnginePhase, reason: String): PrivilegeEnginePhase? }

// ── P11 0.6：多模式扩展（§4.6 FR-019~024；实施 P11-B~F 待授权）─────────────
enum class BackendTrack { EXISTING_ROOT, SHELL_CHANNEL, POLICY_DELEGATION, TEMPORARY_ROOT_RESEARCH }

// 操作目录（FR-019）：固定命令模板 + archiveGate 封闭枚举 + 参数 schema——零运行时拼串
data class BackendOperationSpec(/* operationId / channelType / minElevation / requiredNexusCaps /
    archiveGate: ArchiveGate / idempotency / userConfirmationRequired / params / commands /
    assertion / verify / rollback —— 全字段见 P11_统一权限后端正式架构规格.md §3.3 */)

// 执行能力面（FR-020）：独立接口，不进 SPI 八方法
interface OperationCapableBackend : PrivilegeBackend {
    fun supportedOperations(): Set<String>
    suspend fun executeOperation(op: BackendOperationSpec, params: ValidatedParams,
        budget: ExecutionBudget): Result<ChannelOutcome>
}

// 统一失败语义（FR-021）：13 态密封类（含 Partial / UnknownState 诚实态）
sealed interface BackendFailure

// 调度选择（FR-022）：纯函数 + 零放行面（完整调度器属 P12）
interface BackendSelector { fun select(requirement, snapshot, assertedIdentities, verdicts): SelectionResult }

// 能力矩阵（FR-022）：六轴判定——与静态矩阵双源一致（单测断言）
object BackendCapabilityMatrix { fun evaluate(backend: PrivilegeBackend, op: BackendOperationSpec): CellVerdict }
```

## 6. 实施批次（P2～P4）

| 批 | 内容 | 出口判据 |
|---|---|---|
| P2 | SPI + 注册表 + 六级模型 + 状态机前置段（全纯 JVM） | 单测全绿；`nexus_invariant_gate` 扫描面扩展 |
| P3 | `:app` 装配 + 权限中心 UI 分区 + 双壳接线 | 37 步门禁（以 `local_gate.sh` 实测为准）+ Actions 绿；现有功能零回归 |
| P4 | Track A：`RootAvailabilityProbe` + `RootShellGateway` + 身份断言 + 会话生命周期 | `QA-015` A 组 + 已 Root 真机验收 |
| P4+ | Track B 候选四关审查（逐后端独立 PR） | `ADR-023` G-1～G-4 + 用户明示批准 |
| P11-A | 规格修订（本 0.6：四轨道 + FR-019~024）+ 审计归档 + 准入规格（docs only） | spec_lint 绿；五项 OPEN 保留负责人决策权；零生产代码 |
| P11-B~F | 多模式实施（B：SPI 对齐·四后端视图·矩阵 ✅；**C：安全收口前置（F-1~F-6）✅**；**D（0.7 重定义，DL-023）：OPEN-3 裁决落库 + F-4 四项 NOTE 收口 + 最小签名兼容档案机制 + 统一权限调度器 / 后端选择器 / 安全回退 / 统一结果**；E：调度回退中未随 D 交付的部分（钉选管理 UI / 回退可见性 UI / 真实多后端验证——入口条件另候负责人授权）；F：兼容矩阵·模拟器·收尾）——批次准入条件逐批见 `docs/implementation/P11/P11_分阶段编码准入规格.md` | 每批独立编码授权；CI 5 作业 + 门禁全绿 + 独立审查；19 处 `allows()` 消费点零改动 |
| P11-G | M7 ADB 无线调试后端（OPEN-2 独立审批；未裁决零编码） | 密码学独立审查 + 协议往返证据 |

## 7. 验收标准（摘录，全量见 `QA-015` A 组）

| 编号 | 验收条件 |
|---|---|
| AC-001 | 六级判定逐级单测：`id` 读回 uid=2000 永不判 ROOT；uid=0 且无 SELinux 断言不得判 RESTRICTED 以上；断言失败会话必落 VERIFICATION_FAILED。 |
| AC-002 | Track B 注册对象零可执行逻辑（静态门禁 + 评审）；UI 研究分区无任何执行入口。 |
| AC-003 | su 拒绝 / 授权超时 / 通道死亡三类 → PERMISSION_DENIED / 会话失效如实降级，重启后无残留 AUTHORIZED。 |
| AC-004 | `ROOT_SU` 全事件审计可追溯；日志零命令明文。 |

## 8. 风险与诚实边界

- su 通道引入新注入面：全程复用 `shellQuote` / `requireSafeToken` 白名单（`SEC-003`）；sensitive_api_gate 理由注释纪律提前规划；
- root 管理器家族行为差异（su 包装形态 / 授权弹窗时机）：探测保守、断言兜底，管理器未识别 ≠ 不可用（可手动尝试 + 断言裁决）；
- Track B 在野滥用背景（`RM-007`：GhostLock/DirtyFrag 被 GhostBroker 恶意软件滥用）使任何未来集成都必须评估误伤与滥用风险，G-3 审查含此项；
- 「已有 Root 接入」与「临时 Root」的产品口径在 UI / 文案 / 发布说明三面强制区分（D-1/D-7）。

## 9. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-28 | 落库版（P1 文档批次）：双轨道 SPI + 权限六级与身份断言 + ROOT_SU 行为定义 + 状态机前置段 + 权限中心 UI 边界；Track B 仅登记不集成。 |
| 0.2 | 2026-12-28 | P1.1 审计修订：(a) 新增 §4.2.1 六级判定依据表 + 四条判定红线（UID=0 ≠ 完整系统能力 / Shizuku 不自动等于固定等级 / CapEff 单独不证明 / 未断言维度不得假定通过）；(b) FR-012 重写为双撤销语义（SESSION_REVOKED 内部会话 ≠ SUPERUSER_GRANT_REVOKED 管理器授权，禁止混淆表述）；(c) FR-014 注明 SESSION_REVOKED 仅指内部会话；(d) 门禁步数口径对齐 37 步。 |
| 0.3 | 2026-12-29 | P2-A 规格修订批次（签批表裁决联动，基线 main `bf221fe0`；本规格实施批次 P2～P4 授权另行）：(E2-a) FR-011 授权流前置 L1 资格门——`allowsHighPrivilege` 为 false 不进入授权段，Track A 不设例外（G-1 E1 / G-7 / G-6）；(E2-b) FR-014 前置段消费组合层 verdict（`N-DCP-001` §3.6 强制句②），不可判定 / 冲突 / 来源无资格均收敛到前置异常态（R-5b）；(E2-c) FR-012 后端会话与档案来源「会话」两个概念区分（G-11）。 |
| 0.4 | 2026-12-29 | P2-B 实施批次（负责人任务书《P2-B 全自主研发执行授权》= DL-013；基线 main `349c7419`）：(a) FR-014 前置异常态名定稿——UNSUPPORTED = 声明式排除 / UNKNOWN_DEVICE = 其余不具资格情形（七类原因 `CompatibilityRejectionReason` 可追溯）；(b) `BackendStatus` 枚举定稿（REGISTERED / AVAILABLE / UNAVAILABLE / ERROR）；(c) `BackendMetadata.verificationStatus` 值域定稿四态（UNTESTED / PATCHED 是运行时产物禁携；Track B 占位禁携 VERIFIED——四关未过）；(d) §5 聚合视图补 P2-B 落地内容（统一相位枚举 / 判定内核 / 前置评估器 / 并发安全状态机 / `sourceUrl` = 公开来源标识语义）；(e) 组合层 `SCOPE_ADAPTER` 归属标注消费语义（`N-DCP-001` 0.5 集成协议）。实施范围 = §6 P2 行（SPI + 注册表 + 六级模型 + 状态机前置段，全纯 JVM）；Track A（FR-009/010/011 执行面）与 UI（FR-016 后端分区）仍留 P4。 |
| 0.5 | 2026-12-29 | P4 实施批次（负责人任务书《P4 Track A ROOT_SU 后端自主实施授权》= DL-014；基线 main `49fb2fe7` / v0.12.170）：(a) 纯 JVM 边界修订——`RootAvailabilityProbe` 判定内核落 `:core:privilege` `backend/rootsu/` 包（`:core:privilege` 为纯 JVM 模块，不得依赖 Android 库 `:core:shell`；FR-009 的「core:shell」承载修订为「判定内核在 :core:privilege + Android 事实采集在 :app 装配」），`RootExecChannel` 通道契约与 `RootShellOutcome` 结果类型同理落 rootsu 包（:app `GatewayRootExecChannel` 做映射胶水）；(b) FR-011 落地 = `PrivilegeExecutionEngine` 16 阶段闭环：PreFlight 资格门（纯评估）→ 后端发现 / 可用性实查 → **并发互斥先于状态机推进**（在途请求独占状态机）→ **每次闭环显式 `restart()`**（A-006 全量重评估）→ 用户显式确认（挂起门，引擎不代答）→ su 授权 → 三段身份断言 → 后置条件验证 → 会话 + 审计；拒绝路径八类（`RejectionKind`）结论与会话记录原子对应；(c) FR-012/013 落地 = `ExecutionSession` 五态口径（SUBMITTED/RETURNED/EXIT_ZERO/VERIFIED/FAILED + INCOMPLETE 恢复态）+ `FileExecutionSessionStore` JSONL 存储（与 SessionLog 同构；INCOMPLETE 不误记成功、坏枚举 fail-closed 降级）+ `NexusAuditKind` 四项扩展（BACKEND_EXECUTED / BACKEND_DENIED / SESSION_REVOKED / SUPERUSER_GRANT_REVOKED，双撤销分账）；(d) FR-016/017 落地 = `BackendPanel`（Track A 状态卡 + Track B 只读研究登记 + 授权确认对话框）+ `PrivilegeCenterController`（宿主桥：只读状态扇出 + `runIdentityProbe` 唯一执行入口——用户点击触发、零自动执行）+ AbyssRoot / PagingTabContent 双壳接线 + `RootOperation` 白名单（仅 IDENTITY_PROBE 只读三连，零任意命令面）；(e) 验证口径 = 全 Mock 测试矩阵（探测 / 解析 / 后端 / 引擎 / 存储五套件），真机项 UNTESTED 登记（授权弹窗 / 管理器行为差异 / su 实际身份读回——无真机依赖原则，不伪装 PASS）。**P4 不合并 main**（auto-release 会因合并触发 APK 正式发布——任务书明令：完成 PR 与全部验收准备后保持可合并状态，不擅自触发发布）。 |
| 0.6 | 2026-12-31 | P11-A 规格修订批次（负责人《P11-A 规格修订与编码准入准备授权书》= DL-020；基线 main `83b02f64` / v0.12.191）：(a) §3.1 四轨道扩展（EXISTING_ROOT / SHELL_CHANNEL / POLICY_DELEGATION / TEMPORARY_ROOT_RESEARCH——Track A/B 旧称映射保留，三面强制区分纪律不变）；(b) §4.6 新增 FR-019~024（操作目录含 archiveGate 封闭枚举 / OperationCapableBackend 独立接口不进 SPI / BackendFailure 13 态 / BackendSelector+DispatchPolicy 六轴与回退决策表 / 四新后端视图契约与 adb-wireless-local 占位 / 五层状态模型与 shellAvailable 解耦）；(c) §5 聚合视图补 P11 签名；(d) §6 批次表补 P11-A~G（安全收口前置：F-1~F-6 修复先于执行能力扩张）；(e) 配套材料 = `docs/implementation/P11/` 十六份（P11-0 原始审计九份 + P11-A 正式七份：架构规格 / 矩阵正式版 / 安全问题跟踪登记表 F-1~F-8 / 未决决策登记表 OPEN-1~5 / 死锁解决方案 / 分阶段编码准入规格 / 修订与准入记录）。**本版仅文档与规格——P11-B~F 编码未授权不启动；DC-027 同批 0.6（adapterId 命名空间增补）。** |
| 0.7 | 2027-01-01 | OPEN-3 裁决落库批次（负责人《P11-D 统一权限调度与后端选择系统完整研发授权书》= DL-023；基线 main `38f61ba2` / v0.12.204）：(a) FR-019 `archiveGate` 封闭枚举两值化（EXEMPT 废止——Root 轨恒 REQUIRED，构造期不变式）；(b) FR-022 统一调度器 `PrivilegeScheduler` 前置入 P11-D（L1 / G-7 / `allows()` 既有语义不变；四机制分层；最小签名兼容档案只提供兼容证据）；(c) §6 批次表 P11-D 范围按 DL-023 重定义；(d) 配套 = 《P11_未决决策登记表》OPEN-3 已裁决 / 《P11_产品级死锁解决方案》§1.2′ §1.5′ / 架构规格 0.2 / 矩阵正式版 §1 §3.1 / 准入规格 §3。**生产签名私钥、签发者、正式档案发布与生产信任根仍归负责人单独审批。** |
