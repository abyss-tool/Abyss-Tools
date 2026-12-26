# N-NXS-001 · 归墟引擎总体规格（能力融合模型与唯一取权入口）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 归墟引擎）  
> 状态：**已合并（代码 PR #256/#257/#258 已合并；真机待验，见 `QA-009`）** ｜ 优先级：**P0** ｜ 里程碑：**M1** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.12.27 / versionCode 196（main b72c4ce）** ｜ 编制日期：**2026-12-12**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-NXS-001` |
| 所属域 | 新增能力 · 归墟引擎（Abyss Nexus / NEXUS） |
| 承载形态 | 主壳内置（`:core:privilege` 纯 JVM 契约 + `:app/.../nexus` Android 实现 + `feature:shizukukit` 控制台） |
| 当前状态 | 已合并（代码 PR #256/#257/#258 已合并；真机待验，见 `QA-009`） |
| 优先级 / 里程碑 | P0 / M1 |
| 组织与基线 | abyss-tool 主仓 main `b72c4ce`；v0.12.27 / code 196；37 个 Gradle 模块 |
| 标签 | 统一特权入口 · 第 7 Provider · 净室重写 · fail-closed |

## 1. 背景与事实基线

### 1.1 为什么是「收敛」而不是「新建」

主仓已经存在四套可直接升格的半成品（2026-12-12 对 main `b72c4ce` 的一手读取）：

| 既有资产 | 落点 | 已具备的能力 | 归墟里的去向 |
|---|---|---|---|
| `PrivilegedProvider` / `ProviderRegistry` / `ProviderDetector` | `core/shell/.../PrivilegedProvider.kt` | 六变体 Provider、五维能力面、四态探测、推荐排序、fail-closed 不猜 | 注册第 7 变体 `ABYSS_NEXUS`，`ordering()` 置首；放行公式不变 |
| `PrivilegeRepository` + `AndroidPrivilegeProbe` | `app/.../privilege/` | 权限快照单一事实源（`StateFlow<PrivilegeSnapshot>`）、八维能力、五档派生 | 归墟运行态并入同一份快照，不另起 Flow |
| `SessionGrantIssuer` / `CapabilityBinder` / `PackageCallerTrust` | `core/plugin`、`core/linux-runtime` | 60s 内部 grant、能力收敛、uid→包名+签名反查、审计分账 | 复用 grant 语义与反查纪律，升级为证书级绑定 |
| `LinuxRuntimeBrokerService` + 13 份 AIDL | `app/.../linux/`、`core/linux-runtime` | Binder 中介范式、死亡回收、grant 续签 | 新增归墟 AIDL 前先修双副本同步（`N-NXS-003`） |

### 1.2 工程基线（与上游方案的纠偏）

- **基线漂移**：上游方案基于 `189a74c / v0.12.22 / code 191`；本仓 main 实测为 `b72c4ce / v0.12.27 / code 196`，落后 5 个 patch 与若干提交。本规格一律以 `b72c4ce` 为工程基线。
- **编号冲突**：上游方案使用 `N-PRV-001～018`，但 `N-PRV-001` 已被「隐私守卫」占用（v0.10.10）。归墟改用 **`N-NXS-001～004`**（四份聚合规格），ADR 使用 **`ADR-020`**（`ADR-012～019` 已被占用），验收使用 **`QA-009`**，数据契约使用 **`DC-021`**。
- **能力位不虚标**：上游表把 `FOLLOW_STARTUP` / `PERSISTENT_CONFIG` 写进 `ABYSS_NEXUS` 初始能力面；本规格按 Q-25 默认值只标 `BASELINE_CAPS`，两项能力须经真机实测后才允许声明（`QA-009` T-07/T-08）。
- **模块数**：`settings.gradle.kts` 实测 37 个模块（app + vendor + 9 个 core/plugin-sdk + 26 个 feature）。新增 `:core:privilege` 后为 38 个，须同步 `ARC-002` 与 README 模块表（`N-NXS-002` FR-011）。

### 1.3 targetSdk 红线

`targetSdk` 钉死 28（`ADR-003` / `SEC-007`）：升到 29+ 会落入 `untrusted_app_29+` SELinux 域，`app_data_file` 的 W^X 强制会击杀内置终端与脚本执行内核。归墟的 starter、Hook 调度与任何 native 方案都不得诱导升 targetSdk；Android 15/16 适配靠 compileSdk 37 + 逐版本行为适配。

## 2. 目标与非目标

### 2.1 目标

1. **一个入口**：全 App 取权收敛为 `PrivilegeClient.request(required, caller)` 一条调用链；feature 页面不得自行持有授权动作。
2. **一份状态**：归墟运行态并入 `PrivilegeRepository` 的同一份 `StateFlow`，仪表盘 / 引导页 / 控制台 / 功能页读同一份事实。
3. **一个常驻服务**：自研 `app_process` 常驻 Binder 服务 `abyss_nexusd`，继承 `BOOTCLASSPATH`、仅 unset `CLASSPATH`，死亡可回收、重连幂等。
4. **净室零字节**：只参考上游**行为规格**，不引 AAR / jar / so / 子模块，不捆绑可执行文件，不移植 XStealth 类隐身能力。
5. **不新增第五个 tab**：`feature:shizukukit` 升格为「归墟引擎」控制台，权限中心与 Provider 探测页收编为二级页。（M4：控制台升为独立路由 `Screen.Nexus`，主入口在仪表盘首屏「归墟引擎」卡，见 §11。）

### 2.2 非目标

- 不做独立仓库、不自带版本号、不进插件补丁通道（`ADR-001` 大内置化）。
- 不承诺「替代官方 Shizuku」：与外部变体共存，握手拒绝 Takeover，不抢占共用 stub。
- 不做全局 Hook：Hook 只在隔离空间内的目标进程生效，绝不触碰 `system_server` / `zygote` / 已运行进程（`N-NXS-004`）。
- 不做 root 提权、不绕过 SELinux、不伪造 attestation（与 ShizuPosed 的公开声明一致）。

## 3. 能力融合模型（L0–L3）

| 层 | 上游能力语义 | 归墟里的形态 | 净室边界 |
|---|---|---|---|
| L0 特权进程 | Binder 特权中间人；自启 server；无线调试 / OTG / 开机自启激活矩阵 | 自研 `app_process` starter + 单一常驻 Binder `abyss_nexusd` | 不引 `dev.rikka.shizuku:api` AAR；必须继承 `BOOTCLASSPATH`，只 unset `CLASSPATH` |
| L1 授权与能力面 | 按签名证书绑定 per-app 授权；Provider 探测；`SessionGrantIssuer` / `CapabilityBinder` | 第 7 个 Provider + 统一 grant + 一份能力快照 `StateFlow` | 授权点从 `abyss-plugin-linux` 收回宿主（破坏性变更，双读窗口） |
| L2 进程内 Hook | spawn-only 注入；classic 93–101 与 libxposed 102 双 API 面 | 沙箱限定：只在隔离空间内目标进程生效 | 净室 shim 先做 classic 子集；XStealth 不移植；libxposed 列为后续阶段 |
| L3 消费面 | `:feature:*` 直连 `ShizukuShellGateway` | 全部改走 `PrivilegeClient`（M4：双壳 53 处功能页注入已切到 `NexusShellAdapter` 门面，I-10 守卫；`ServiceRegistry.shellGateway` 仅留作门面 delegate 与回滚锚点） | `verified_action_guard.py` 已静态禁止 Composable 直调 Shizuku；`nexus_invariant_gate.py` I-10 守注入面 |

**放行公式不变**：任何执行前仍只调用 `PrivilegeSnapshot.allows(required)`；Provider 排序只影响「先问谁」，不影响「能不能做」。这是 `SHL-006` 文件头的既定裁决，归墟不得引入「活跃 Provider」硬判定短路。

## 4. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | 注册 `ProviderId.ABYSS_NEXUS` 为第 7 个变体，`ordering()` 置首；`ProviderRegistry` 只标 `BASELINE_CAPS`。 |
| FR-002 | `PrivilegeClient.request(required, caller)` 是全 App 唯一取权入口；每个 feature 的取权调用点数必须为 1（静态门禁 `V-007`）。 |
| FR-003 | 归墟运行态并入 `PrivilegeRepository` 的同一份 `StateFlow`，不得另起第二份权限 Flow。 |
| FR-004 | 授权点收回宿主：插件侧只消费 `SessionGrant`，旧插件读不到 grant 时 fail-closed 并提示升版。 |
| FR-005 | 签名证书级绑定：同包名换密钥、或 uid 被复用，必须重新询问；吊销即时失效。 |
| FR-006 | starter 必须保留 `BOOTCLASSPATH`、仅 unset `CLASSPATH`；差异集合必须 ⊆ `{CLASSPATH}`。 |
| FR-007 | 常驻 Binder 服务死亡可回收：`Start → Bind → Alive → Dead → Reconnecting → Alive/Failed`，重入幂等。 |
| FR-008 | Hook 作用域硬约束：仅隔离空间内目标进程，禁 `system_server` / `zygote` / `:remote` / 已运行进程。 |
| FR-009 | spawn-only 成功语义：必须有 marker 或进程存活证据才报成功，无证据一律报失败。 |
| FR-010 | 全链路审计：取权、签发、续签、吊销、作用域拒绝、starter 失败均落 `DiagnosticsLog` + `SessionLog`；终端输入明文不得入日志。 |
| FR-011 | 新增 `:core:privilege` 后同步 `ARC-002` 模块地图、README 模块表与 `settings.gradle.kts` 注释；模块总数 37→38。 |
| FR-012 | 净室台账：每个 N-NXS 实现 PR 附 `CleanRoomManifest{origin, method, reviewer, byteScanHash}`；S0 法务闸门未清不得发布。 |
| FR-013 | 仪表盘接入（M4）：首屏「归墟引擎」卡（`NexusEngineCard`）替换原「权限管理」卡 —— 引擎相位 / Provider 读数 / 进入控制台 / 重新探测在上，五项系统授权与系统信息折叠区原样保留；控制台为独立路由 `Screen.Nexus`（双壳同构、可序列化恢复、不新增 tab），工具箱页头与设置权限分区为同构入口。 |

## 5. 契约与接口（聚合视图）

```kotlin
// :core:privilege —— 纯 JVM，零 Android 依赖
data class CallerIdentity(val uid: Int, val packageName: String, val certDigest: String)

data class NexusGrant(
    val grantId: String,
    val certDigest: String,
    val uid: Int,
    val caps: Set<NexusCapability>,
    val issuedAtEpochMs: Long,
    val ttlMs: Long,
) {
    fun isExpired(nowEpochMs: Long): Boolean = nowEpochMs - issuedAtEpochMs >= ttlMs
}

interface PrivilegeClient {
    suspend fun request(required: Set<NexusCapability>, caller: CallerIdentity): Result<NexusGrant>
    suspend fun revoke(grantId: String): Result<Unit>
}

enum class NexusPhase { Idle, EnvMissing, Preserved, Spawning, Bound, Ready, Dead, Reconnecting, Failed }
```

详细契约见 `N-NXS-002`（Provider / 授权 / 审计）、`N-NXS-003`（starter / Binder / AIDL）、`N-NXS-004`（Hook 作用域）。数据契约见 `DC-021`。

## 6. 状态机（引擎级）

```
Idle ──readEnv──> EnvMissing? ──是──> Failed（拒绝启动，如实提示）
  │否
  ▼
Preserved（BOOTCLASSPATH 保留 / CLASSPATH unset）
  │spawn app_process
  ▼
Spawning ──失败──> Failed（SpawnFailed 落审计）
  │成功
  ▼
Bound ──Binder 死亡──> Dead ──reconnect──> Reconnecting ──成功──> Bound
  │                                                     └──失败──> Failed
  ▼
Ready（快照可读，allows(REMOTE_BINDER) == true）
```

准出判据、失败去向与证据要求逐态展开见 `N-NXS-003` §5。

## 7. 验收用例

| 用例 | 断言 | 证据 |
|---|---|---|
| V-001 | `ProviderId.entries.size == 7`，`ABYSS_NEXUS` 在列；能力位只含 `BASELINE_CAPS` | `PrivilegedProviderTest` |
| V-002 | `ordering()` 把 `AVAILABLE` 的 `ABYSS_NEXUS` 排在首位；外部变体不被抢占 | `PrivilegedProviderTest` |
| V-003 | 全仓无「活跃 Provider」硬判定分支；放行只走 `allows()` | `nexus_invariant_gate.py` |
| V-004 | 授权动作数 = 1 且点在宿主；插件侧只消费 grant | `NexusGrantIssuerTest` + 代码扫描 |
| V-005 | 同包名不同证书、同 uid 不同包名均被拒绝 | `NexusGrantIssuerTest` |
| V-006 | 旧插件读不到 grant → fail-closed 提示升版 | 单测 + 静态断言 |
| V-007 | 每个 feature 的取权调用点数 == 1（M4 起按调用图口径：功能页注入面零直连 I-10 + 后台直连登记制 I-11） | `nexus_invariant_gate.py` |
| V-008 | `PrivilegeRepository` 是唯一权限 Flow 消费源 | 静态扫描 + 代码评审 |

完整 24 条验收与证据矩阵见 `QA-009`。

## 8. 回滚点

| 编号 | 覆盖 | 触发条件 | 动作 |
|---|---|---|---|
| RP-N1 | 第 7 变体与排序 | 探测误判 / 能力位虚标 | 特性开关关闭，退回六变体 |
| RP-N2 | 授权点迁移 | 授权次数 ≠ 1 / 旧插件静默失败 | 双读回切到 `abyss-plugin-linux` |
| RP-N3 | 取权面与门面 | 任一 feature 取权失败率超基线 | `shellGateway` 回切直连 |
| RP-N4 | starter / Binder / AIDL | 启动失败 / 双副本哈希不等 | 退回外部 Provider |
| RP-N5 | Hook 子集 | 作用域越界 / hook 未触发 | 关 Hook 开关，如实提示未生效 |

## 9. 与既有规格的边界

| 既有规格 | 关系 |
|---|---|
| `SHL-006` PrivilegedProvider 抽象与探测 | 只加第 7 变体与排序，不改 `allows()` 纪律 |
| `SHL-009` 生效态断言层 | 继续作为执行后读回断言的兜底，不因归墟放宽 |
| `ARC-011` 权限能力与档位模型 | 归墟快照并入同一份 `PrivilegeSnapshot`，不另造档位 |
| `N-APP-003` Shizuku 独立授权与执行上下文 | 授权点收回宿主是对它的破坏性变更，须双读窗口（`ADR-020`） |
| `N-SBX-001` 沙箱 Hook 层 | Hook 作用域沿用其 FR-001/FR-005，不重复定义 |
| `SEC-003` Shizuku 指令注入防护 | 归墟门面继续受其约束，命令白名单不放宽 |
| `SEC-007` targetSdk 钉 28 | starter / Hook / native 不得诱导升 targetSdk |

## 10. 术语

| 术语 | 含义 |
|---|---|
| 归墟 / Abyss Nexus / NEXUS | 本统一特权引擎的产品名 / 英文代号 / 代码标识 |
| L0–L3 | 特权进程 / 授权与能力面 / 进程内 Hook / 消费面四层 |
| `abyss_nexusd` | 常驻特权服务进程名，诊断日志前缀 `NEXUS-` |
| Provider | 为本 App 提供 binder 通道的服务端形态（Shizuku 兼容家族 + 归墟自身） |
| grant | 一次取权签发的短期凭证，绑定证书摘要、uid、能力集与 TTL |
| HookScope | Hook 作用域硬约束：目标包、是否仅沙箱、禁止进程集合 |

## 11. 变更记录

| 日期 | 变更 | 落点 |
|---|---|---|
| 2026-12-26 | **M4 · 归墟功能前置到仪表盘**：仪表盘首屏「权限管理」卡升格为「归墟引擎」卡（FR-013）；控制台从工具箱页内二级页升为独立路由 `Screen.Nexus`（token `nexus`，详情页语义：底栏隐藏、无 tab 高亮、进程重建原位恢复）；工具箱页头 / 设置权限分区入口改推独立路由 | `PrivilegeCards.kt`（`NexusEngineCard`）、`DashboardScreen.kt`、`AbyssRoot.kt` / `PagingTabContent.kt`、`landmarks.txt` |
| 2026-12-26 | **功能页取权面切换（迁移序列第 8 步的落地形态）**：双壳 53 处 `gateway = registry.shellGateway` → `registry.nexusShellGateway`（`AbyssRoot.kt` 27 + `PagingTabContent.kt` 26），全部功能页经 `NexusShellAdapter` → `PrivilegeClient.request` 取权；`ServiceRegistry.shellGateway` 字段保留为门面 delegate 与回滚锚点（单行级回滚） | `NexusShellAdapter.kt`、`NexusGrantPolicy.kt`、`nexus_invariant_gate.py` I-10 / I-11 |
| 2026-12-26 | **grant 复用**：门面按「放行事实指纹（`NexusGrantPolicy`：归墟运行态 + 统一快照能力集）+ TTL 余量」复用 grant，高频 `exec` 不再逐条签发 / 逐条写审计；指纹变化、Binder 死亡、到期余量即重新取权，取权失败不缓存，fail-closed 不变 | `NexusShellAdapter.kt`、`NexusShellAdapterTest.kt` |
| 净室 | 只参考行为规格、不引上游字节与二进制的实现方式 |
