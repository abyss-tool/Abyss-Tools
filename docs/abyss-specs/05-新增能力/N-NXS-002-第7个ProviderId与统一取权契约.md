# N-NXS-002 · 第 7 个 ProviderId 与统一取权契约

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 归墟引擎）  
> 状态：**已合并（代码 PR #256/#257/#258 已合并；真机待验，见 `QA-009`）** ｜ 优先级：**P0** ｜ 里程碑：**M1** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.12.27 / versionCode 196** ｜ 编制日期：**2026-12-12**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-NXS-002` |
| 所属域 | 新增能力 · 归墟引擎 |
| 承载形态 | `core/shell/.../PrivilegedProvider.kt` + `:core:privilege` + `app/.../privilege` |
| 当前状态 | 已合并（代码 PR #256/#257/#258 已合并；真机待验，见 `QA-009`） |
| 优先级 / 里程碑 | P0 / M1 |
| 标签 | ABYSS_NEXUS · PrivilegeClient · 证书级授权 · 审计分账 |

## 1. 目标与范围

把 `SHL-006` 的六变体 Provider 模型扩为七变体，并把全 App 的取权动作收敛为 `PrivilegeClient` 一条调用链。本规格只定义**契约与授权语义**；Android 侧的启动与服务见 `N-NXS-003`，Hook 作用域见 `N-NXS-004`。

## 2. 现状锚点

- `core/shell/src/main/kotlin/com/abyss/tools/core/shell/PrivilegedProvider.kt`
  - `ProviderId`：`SHIZUKU / STELLAR / SHEVERY / AXMANAGER / SHIZUKU_PLUS / SUI` 六变体；
  - `ProviderCapability`：`REMOTE_BINDER / USER_SERVICE / NEW_PROCESS / FOLLOW_STARTUP / PERSISTENT_CONFIG`；
  - `ProviderStatus`：`AVAILABLE / NEED_AUTH / NOT_INSTALLED / DEGRADED`（探测异常不猜）；
  - `ProviderRegistry.caps`：静态能力面注册表（Stellar 独有 follow-startup + persistent；其余 BASELINE）；
  - `ProviderDetector.probe(variant, ...)` 入参全部显式；`ordering()` 给出推荐优先序。
- `app/.../privilege/PrivilegeRepository.kt`：`StateFlow<PrivilegeSnapshot>` 单一事实源，去重扇出。
- `core/plugin/.../SessionGrantIssuer.kt`、`CapabilityBinder.kt`：60s 内部 grant + 审计分账 + 签名指纹。
- `app/.../linux/` 与 `core/linux-runtime`：uid→包名+签名反查、Binder 死亡回收、grant 续签纪律。

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | `ProviderId` 增至 7 项，新增 `ABYSS_NEXUS`，`displayName = "归墟引擎"`。 |
| FR-002 | `ProviderRegistry.caps[ABYSS_NEXUS] == BASELINE_CAPS`；未经真机验证不得声明 `FOLLOW_STARTUP` / `PERSISTENT_CONFIG`。 |
| FR-003 | 新增 `ProviderDetector.probeById(id, ...)`：允许对非包管理形态（归墟自身）做探测，入参显式、失败保守。 |
| FR-004 | `ordering()` 对 `AVAILABLE` 状态把 `ABYSS_NEXUS` 排首位；其余排序保持既有语义。 |
| FR-005 | 归墟探测不参与「活跃 Provider」硬判定；任何执行前仍调用 `PrivilegeSnapshot.allows(required)`。 |
| FR-006 | `PrivilegeClient.request(required, caller)` 唯一入口：caller 校验 → 快照查询 → grant 签发 → 审计落证；失败返回人话错误。 |
| FR-007 | grant 绑定证书摘要：`caller.certDigest` 与 grant 不符、uid 不符、TTL 过期均拒绝。 |
| FR-008 | 吊销即时失效：`revoke(grantId)` 后同一 grantId 不可再用；已开始的会话在下一次取权时失败。 |
| FR-009 | 审计：取权 / 签发 / 续签 / 吊销 / 拒绝全部落 `DiagnosticsLog.Kind.NEXUS` 与 `SessionLog`，不新建观测通道。 |
| FR-010 | 与外部 Shizuku 变体共存：不抢占共用 stub、不自称替代、不修改用户已装 Provider 的状态。 |
| FR-011 | `:core:privilege` 保持纯 JVM（零 `android.*` 依赖、零 AIDL 生成物）；Android 侧依赖一律隔离在接口后面。 |
| FR-012 | 控制台展示七变体矩阵：状态、能力位、uid 线索、人话备注；措辞允许「疑似 / 未确认」。 |

## 4. 契约与接口

### 4.1 Provider 侧（`core:shell`）

```kotlin
enum class ProviderId(val displayName: String) {
    SHIZUKU("Shizuku"), STELLAR("Stellar"), SHEVERY("Shevery"),
    AXMANAGER("AxManager"), SHIZUKU_PLUS("Shizuku+"), SUI("Sui"),
    ABYSS_NEXUS("归墟引擎"),
}

object ProviderDetector {
    fun probe(variant: ShizukuVariant, installed: Boolean, binderAlive: Boolean,
              authorized: Boolean, uid: Int?): ProviderState
    fun probeById(id: ProviderId, installed: Boolean, binderAlive: Boolean,
                  authorized: Boolean, uid: Int?): ProviderState
    fun ordering(states: List<ProviderState>): List<ProviderState>
}
```

`probeById` 的判定表与 `probe` 一致，只是不依赖包变体；对 `ABYSS_NEXUS`，`installed` 语义为「本 APK 自身存在」，实际探测输入由 `app/.../nexus/NexusRuntimeMonitor` 提供（binder 存活 + 授权态 + uid）。

### 4.2 取权侧（`:core:privilege`）

```kotlin
enum class NexusCapability { REMOTE_BINDER, USER_SERVICE, NEW_PROCESS, HOOK_SANDBOX, PERSISTENT_SESSION }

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
    fun allows(required: Set<NexusCapability>): Boolean = caps.containsAll(required)
}

interface PrivilegeClient {
    suspend fun request(required: Set<NexusCapability>, caller: CallerIdentity): Result<NexusGrant>
    suspend fun revoke(grantId: String): Result<Unit>
    suspend fun snapshot(): NexusSnapshot
}

data class NexusSnapshot(
    val phase: NexusPhase,
    val providers: Map<ProviderId, ProviderStatus>,
    val capabilities: Set<NexusCapability>,
    val note: String? = null,
)
```

`PrivilegeClient` 是**唯一**取权入口；`ShellGateway` 门面（`NexusShellAdapter`）在内部调用它，不对外暴露第二入口。

**功能页注入面（M4，2026-12-26）**：双壳的全部功能页注入点只认 `registry.nexusShellGateway`（`app/.../ui/` 下 `registry.shellGateway` 零容忍，静态门禁 I-10；取权客户端的 `.request(` 调用只许落在归墟实现目录）。`ServiceRegistry.shellGateway` 字段保留不动 —— 它是门面的 delegate 与回滚锚点，回滚 = 任一行注入改回（I-10 随即报红，须同 PR 说明）。

**后台直连登记制（I-11，过渡规则）**：feature 后台组件（`ScheduleAlarmReceiver` / `TriggerReceiver` / `BatteryGuardService` / `DisguiseBootReceiver` ×2 / `GuardOverlayService`）拿不到宿主门面（feature 不可反向依赖 `:app`），以 `BACKGROUND_DIRECT_SITES` 登记锁死「不许再增加」：新增未登记直连即红、登记后消失按僵尸登记报错（迁移一处销一处）。终局走宿主注入（`ShellGatewayHub`），需另立 ADR。

**grant 复用（门面内）**：门面对「同一调用方 + 同一能力集 + 同一份放行事实」复用有效期内的 grant —— 放行事实指纹 `NexusGrantPolicy`（归墟运行态相位 / Binder / 能力 + 统一快照能力集及其新鲜度）任一变化即作废缓存重新取权，TTL 留 6s 余量，Binder 死亡同步作废；取权失败不缓存。每次（重新）取权仍按 §4.4 落审计，高频 `exec` 不再逐条签发。

### 4.3 授权与吊销

```kotlin
class NexusGrantIssuer(
    private val clock: () -> Long,
    private val ttlMs: Long = 60_000L,
) {
    fun issue(caller: CallerIdentity, caps: Set<NexusCapability>): NexusGrant
    fun consume(grant: NexusGrant, caller: CallerIdentity, required: Set<NexusCapability>, nowEpochMs: Long): Result<Unit>
    fun revoke(grantId: String): Boolean
}
```

`consume` 的校验顺序（任一失败即拒绝，不短路到成功）：

1. `grantId` 未被吊销；
2. `grant.certDigest == caller.certDigest`（证书级绑定）；
3. `grant.uid == caller.uid`；
4. `!grant.isExpired(now)`；
5. `grant.allows(required)`。

### 4.4 审计

| 事件 | 落点 | 字段 |
|---|---|---|
| `NEXUS_GRANT_ISSUED` | `DiagnosticsLog` + `SessionLog` | grantId / uid / 包名 / caps / ttl |
| `NEXUS_GRANT_DENIED` | 同上 | 原因（证书不符 / uid 不符 / 过期 / 能力不足） |
| `NEXUS_GRANT_REVOKED` | 同上 | grantId / 操作者 |
| `NEXUS_START_FAILED` | `DiagnosticsLog` | phase / 原因 / 是否 BOOTCLASSPATH 缺失 |
| `NEXUS_HOOK_DENIED` | 同上 | targetPkg / 命中的禁止项 |

终端输入明文**不得**写入日志或埋点（与 `N-EXP-002` 纪律一致）。

## 5. 状态机

```
探测: NOT_INSTALLED → (binder 在? 未授权) NEED_AUTH → (授权) AVAILABLE
                                  └→ (binder 断) DEGRADED
授权: REQUESTED → ISSUED → CONSUMED → EXPIRED/REVOKED
                     └→ DENIED（证书 / uid / TTL / 能力）
```

所有失败分支返回 `Result.failure` + 人话 message，绝不返回「看似成功」的空 grant。

## 6. 验收用例

| 用例 | 断言 |
|---|---|
| V-001 | `ProviderId.entries.size == 7`；`ABYSS_NEXUS` 能力位恰为 `BASELINE_CAPS` |
| V-002 | `ordering()` 在四个 `AVAILABLE` 变体中把 `ABYSS_NEXUS` 排第一；`STELLAR` 仍第二 |
| V-003 | 全仓无「活跃 Provider」硬判定；`allows()` 是唯一放行分支 |
| V-004 | 授权动作数 = 1，且位于宿主 `NexusGrantIssuer` |
| V-005 | 同包名不同证书、同 uid 不同包名、过期、能力不足四类均被拒 |
| V-006 | 旧插件读不到 grant 时 fail-closed，并给出「请升级插件」人话提示 |
| V-007 | 功能页注入面零直连（I-10）+ 取权调用只在归墟实现目录；后台直连登记制无新增（I-11） |
| V-009 | `PrivilegeRepository` 是唯一权限 Flow；归墟状态并入同一快照 |
| V-018 | 审计事件齐全，且日志中无终端输入明文 |

## 7. 回滚点

| 编号 | 触发 | 动作 |
|---|---|---|
| RP-N1 | 探测误判 / 能力位虚标 | 关闭 `nexus_provider_enabled` 特性开关，退回六变体 |
| RP-N2 | 授权次数 ≠ 1 / 旧插件静默失败 | 双读回切到 `abyss-plugin-linux` 授权点 |
| RP-N3 | feature 取权失败率超基线 | 任一行注入 `gateway = registry.nexusShellGateway` 改回 `registry.shellGateway`（单行级；I-10 随即报红，须同 PR 临时降级并写明）；`ServiceRegistry.shellGateway` 字段恒为回滚锚点 |

## 8. 与既有规格的边界

- 不改 `SHL-006` 的 `allows()` 纪律；只扩枚举、注册表与探测入口。
- 不另造 grant 生命周期：`SessionGrantData` / `SessionGrantIssuer` 的语义复用，只在其上增加证书摘要与吊销。
- 不新增权限 Flow：`PrivilegeRepository` 继续是唯一事实源；`NexusSnapshot` 是它的输入之一，不是第二份对外状态。
