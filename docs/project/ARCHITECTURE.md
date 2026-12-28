# ARCHITECTURE · 架构决策索引与规划架构（项目档案视角）

> **定位说明**：已实现架构的权威文档是 [`docs/ARCHITECTURE.md`](../ARCHITECTURE.md)（分层总览 / 依赖方向 / 模块清单）。本文件不重复其内容，只补两件事：
> 1. 架构决策（ADR）索引与关键不变式汇总；
> 2. **规划中、未实施**的权限引擎（P2-A～P6）目标架构——全程明确标注「规划」，不得当作已实现。
>
> 基线：main `bf221fe0` ｜ 编制：2026-12-29

## 1. 已实现架构（指针 + 要点）

- 权威文档：[`docs/ARCHITECTURE.md`](../ARCHITECTURE.md)；模块清单 = `settings.gradle.kts`（60 include，`module_registry_gate` 三方一致守卫）。
- 分层：`:app` 主壳 → `:feature:*`（纯 Compose）→ `:core:*`（designsystem / plugin / update / shell / privilege / common …）→ `:vendor:backdrop`；依赖单向无环。
- 纯 JVM 边界（ADR-006 / AGENTS.md 模块纪律 5）：`core:update / core:plugin / core:common / plugin-sdk / core:privilege` 零 Android 依赖，Android 侧一律隔离在接口后（`ApkInstallGateway` / `ShellGateway` 模式）。

## 2. 架构决策索引（ADR，全部登记于 `docs/abyss-specs/10-架构决策记录/`）

| ADR | 决策 | 状态 | 对当前工作的约束 |
|---|---|---|---|
| ADR-003 | targetSdk 28 | 已接受 | 任何后端不得诱导升 targetSdk |
| ADR-006 | 纯 JVM 边界 | 已接受 | `:core:device` 须 kotlin.jvm、零 Android 依赖（N-DPR-001 FR-009） |
| ADR-007 | fail-closed | 已接受 | 坏档案 / 坏输入一律拒整档 + 人话错误 |
| ADR-012 | Spec 驱动 | 已接受 | 先规格后代码；spec_lint 登记 |
| ADR-020 | 单一特权入口 | 已接受 | `PrivilegeClient` 唯一取权；`nexus_invariant_gate` I-9/I-10/I-11 守卫；禁止第二权限引擎 |
| ADR-023 | 临时 Root 后端准入：双轨道 + 四关 | 已接受（0.3） | Track B 只登记不集成；四关 + 用户明示批准方可集成；P2-A～P6 分批实施 |

## 3. 归墟权限底座关键不变式（已实现，编码必须遵守）

1. 全 App 唯一取权入口 `PrivilegeClient`；feature 页面不得自持授权动作（I-9/I-10）。
2. 放行公式唯一：`PrivilegeSnapshot.allows(required)`；Provider 排序只影响「先问谁」。
3. 授权点唯一：`HostGrantGate`（SessionGrant 签发 / 续签必经）。
4. AIDL 唯一白名单目录：`core/linux-runtime/src/main/aidl`。
5. 净室：不引上游二进制 / 不捆绑可执行文件。
6. 审计：取权 / 签发 / 吊销 / 拒绝落 `DiagnosticsLog` + `SessionLog`；命令明文不入日志。

## 4. 规划架构：权限引擎（P2-A～P6）【未实施】

> 以下全部为规格定义的目标架构。**当前无任何实现代码**（`core/` 无 device 目录）。数据流与接口签名以规格 §4/§5 为准（`N-DPR-001` / `N-DCP-001` / `N-RTB-001` / `DC-027`）。

### 4.1 模块与数据流（目标）

```
通道一(本地 API)──┐
                  ├─► DeviceProbe(:app) ─► DeviceProfile ─┐
通道二(getprop 白名单)┘（特权不可用→null+fieldNotes）        │
                                                            ▼
远程档案(验签,P5) ─► parseAndValidate(DC-027,拒整档) ─► CompatProfile 集
本地兜底(随 APK) ─┘                                        │
                                                            ▼
                        CompatAdjudicator(:core:device, 纯函数)
                        FR-004 匹配三分类 / §3.6 合成序 / FR-010 偏序选择
                                                            ▼
                        CompatVerdict(+DataSource, allowsHighPrivilege)
                                                            ▼
                        组合层(P3)：UNTESTED 产生 / verdict 唯一消费(强制句②)
                                                            ▼
        引擎前置状态机(P2-B,:core:privilege)：INSPECTING→DEVICE_IDENTIFIED
        →COMPATIBILITY_CHECKING→COMPATIBILITY_CONFIRMED→(授权段 AUTHORIZATION_PENDING/AUTHORIZING/VERIFYING→AUTHORIZED)
                                                            ▼
        PrivilegeBackend SPI(P2-B) ◄── BackendRegistry ── Track A ROOT_SU(P4)
```

### 4.2 关键裁决规则（目标语义，详见规格）

- 六状态：VERIFIED / THEORETICAL / UNTESTED / PATCHED / UNSUPPORTED / UNKNOWN；UNKNOWN 默认拒绝高权限。
- 资格门（E1）：`allowsHighPrivilege = VERIFIED ∧ REMOTE_CURRENT`（Track A 不例外）。
- 裁决级不可判定（S2）：作用域内任一不可判定候选 → 整体 UNKNOWN。
- 多档案选择（R-5a）：同一 `adapterId` 作用域偏序包含 + 唯一最大元；无 → UNKNOWN + 冲突证据；遍历顺序无关。
- 双层验证：L1 档案置信（profileVerification）≠ L2 运行时验证（runtimeVerification，`id` 读回 UID 断言）；后端自报成功不采信。

### 4.3 实施批次边界（与 ROADMAP §2 对应）

| 批次 | 新增模块 / 扩展 | 回滚点 |
|---|---|---|
| P2-A | 新纯 JVM 模块 `:core:device`（模型 + 解析 + 契约 + 裁决 + 单测） | 纯新增，revert 即回退（ADR-023 §6 步 2） |
| P2-B | `:core:privilege` SPI / 注册表 / 六级 / 前置状态机 | 扩展点删除即回退 |
| P3 | `:app` 装配 + UI | 装配行删除即回退 |
| P4 | `core:shell` root 探测 / 通道 | 后端特性开关默认关 |
| P5 | 下发链 fetcher | 开关默认关（本地兜底 UNKNOWN 拒绝） |

## 5. 技术约束清单（跨阶段有效）

- targetSdk 28 / minSdk 26 / compileSdk 37（整组联动）；Kotlin 2.3.21 / AGP 9.1.1 / Gradle 9.3.1 / JDK 17。
- `:core:device` build 形态对齐 `:core:privilege`（kotlin.jvm）；`nexus_invariant_gate` 扫描面随实施扩展。
- 网络面：拉取域过 `FetchHostPolicy` 白名单；档案下发走 `SignedHttpTransport`（minisign detached，密钥沿用 `ChannelSignatureVerifier.TRUSTED_KEYS`）。
- 门禁体系：`tools/local_gate.sh --jvm` 37 步 + Actions 四 Job；合并判决唯一事实源 = Actions。

## 6. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版：ADR 索引 + 归墟不变式 + 权限引擎规划架构（明确标注未实施）。 |
| 0.2 | 2026-12-29 | 独立审查修正：授权段状态名误写 AUTHENTICATED → 规格名 AUTHORIZED（N-RTB-001 FR-014）。 |
