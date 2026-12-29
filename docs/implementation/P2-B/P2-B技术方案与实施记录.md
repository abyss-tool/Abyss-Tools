# P2-B 技术方案与实施记录（PrivilegeBackend SPI + BackendRegistry + 六级模型 + 状态机前置段）

> 批次：P2-B 纯 JVM（N-RTB-001 §6 P2 行）｜ 授权：DL-013（负责人任务书《Abyss Tools · P2-B 全自主研发执行授权》，2026-12-29；授权 Agent 代行 P2-B 范围内技术裁决与流程签批——如实记录授权来源，无亲笔签名）
> 基线：main `349c7419`（v0.12.168）｜ 分支：`feat/p2b-backend-spi`
> 依据规格：N-RTB-001 0.3 → 本批 0.4（定稿三处 + §5 聚合视图落地）；N-DCP-001 0.5（组合层 SCOPE_ADAPTER 集成协议）；QA-015 A-001/A-003/A-009/A-010 前置段 + D-001/D-002

## 1. 技术方案（任务书 §4 五点对照）

### 1.1 PrivilegeBackend SPI（FR-001/002）

- **八方法零缺项**（§5 聚合视图签名）：metadata / checkCompatibility / requiredCapabilities / status / requestAuthorization / verifyGrantedCapabilities / revokeAuthorization / closeSession。
- **能力声明与实际可用分离**：metadata（注册期静态）× status（每次实查）× verifyGrantedCapabilities（身份断言——唯一可信源，后端自报不采信）。
- **生命周期**：register（构造期全字段校验快照）→ 注册表发现 →（P4）授权流 → closeSession 回收链。
- **错误 / 超时 / 不可用 / 不支持**：全 suspend 可执行方法 `Result` 返回 + 人话；Track B 占位与未实现面统一 `BackendNotExecutable`（fail-closed，绝不静默成功）；`BackendStatus` 四态定稿（REGISTERED / AVAILABLE / UNAVAILABLE / ERROR）。
- **不绕过安全限制**：SPI 零放行面——取权仍唯一经 `PrivilegeClient`，放行仍唯一走 `PrivilegeSnapshot.allows()`（I-9 不变）；实现类目录限制（I-12 门禁）。
- **模块边界**：`:core:privilege` → `:core:device` 单向依赖（DeviceProfile / CompatVerdict / CompatProfile；`:core:device` 零回依赖，两侧纯 JVM 边界均保持）。

### 1.2 BackendRegistry（FR-003）

- 注册 / 注销（幂等）/ 按 id 查询 / 按轨道枚举；`ConcurrentHashMap` + `CopyOnWriteArrayList` 并发安全。
- **空注册表 fail-closed**：未注册恒 miss（isRegistered=false），消费方（组合层路径② / 前置段）据此如实 UNTESTED / UNKNOWN_DEVICE——无可用后端 ≠ 全部允许。
- **无默认选择**：不提供「取活跃后端」类 API——任何执行面唯一经授权流（防绕过）。
- **防重复注册**：同 id 二次注册拒绝（putIfAbsent），首个不被覆盖；**防状态污染**：注册表零状态缓存，status 一律转发后端实查。
- **扩展能力**：Track A（ROOT_SU，P4）与 Shizuku 类后端按同 SPI 注册即可；RM-007 四条 Track B 占位启动即登记（research-ghostlock / -dirtyfrag / -ghostkey / -stellar-private——Stellar 命名消歧）。

### 1.3 六级权限模型（FR-005/007 + §4.2.1）

- `PrivilegeElevation` 六值枚举（rank 单调，展示与判定两用；rank 不得作提权依据——提升只能来自新一轮断言）。
- `ElevationJudge` 判定内核：**纯函数**消费断言读回结构化结果（`IdentityReadback(uid, selinuxDomain, capEff)`——每维 null = 未断言），**就低就实**判定 + 证据链逐条（人话 + 可追溯）。
- **四红线全落地**：uid=2000 恒 ADB_SHELL（带 root 域读数也不上调）；uid=0 无域读回止步 ROOT_UID；未知域不假定受限（受限域清单保守三家：magisk / kernelsu / apatch——真机核验 UNTESTED 登记）；CapEff 单独（无 uid=0）不判 FULL；无声明核对清单不判 FULL（逐项声明 ∧ 逐项读回）。
- **不混淆四件事**：后端存在（注册）≠ 后端可用（status）≠ 权限已授予（授权流）≠ 实际执行成功（断言 + 会话）——SPI 三方法分离 + 状态机相位分离双面守卫。
- **权限结论可追溯**：每级判定附证据链（A-007 审计口径）；拒绝原因七类枚举（CompatibilityRejectionReason）人话可读。

### 1.4 状态机前置段（FR-014/015）

- `PrivilegeEnginePhase` 16 相位统一枚举（前置段 4 + 前置异常 2 + 授权段 4 + 失败态 6）——**新增枚举 + 映射**路线（不侵入归墟 `NexusPhase`；映射闭合：授权段→归墟激活流 / 失败态→`GrantErrorCode`）。
- **前置异常态名定稿**（0.4）：UNSUPPORTED = 声明式排除；UNKNOWN_DEVICE = 其余不具资格（七类原因枚举可追溯，绝不吞掉）。
- **转换合法性全集表**（TRANSITIONS）：非法转换必拒；终局态无出边，重开唯一经显式 `restart()`（不缓存旧结论——A-006/FR-012）。
- **异常 / 中断 / 超时 / 后端失效**：全部失败路径可达性测试（PERMISSION_DENIED / AUTHORIZATION_FAILED / VERIFICATION_FAILED / SESSION_EXPIRED / SESSION_REVOKED / ERROR 各自前驱可达）。
- **并发一致性**：`EngineStateMachine` CAS 原子推进——竞争者恰一成功、落败者按新当前态如实被拒；乱序锤击永不落入表外非法态。
- **状态不伪造**：advance 必附人话 reason；无绕过转换表的 setter；UI / 设备档案数据无任何状态写入面。
- **P4 接口预留**：授权段四相位 + 失败态语义已定稿，Track A 执行流（requestAuthorization → verify → session）直接对接；L1 资格门（PreFlight）即授权段入口闸。

### 1.5 与 P3 的集成（任务书 §4.5）

- **组合层桥接**：`:app` 装配把 `BackendRegistry.isRegistered` 桥接到 `DeviceRepository` 的 `AdapterRegistryQuery`（P3 预留接口接通真注册表）；Track B 占位计入注册事实。
- **SCOPE_ADAPTER 集成协议**（N-DCP-001 0.5）：发现真实缺口——UNKNOWN verdict 不携带作用域归属，多作用域下前置段无法解析。组合层透传分支补 `MatchEvidence(rule=SCOPE_ADAPTER, field=adapterId, detail=作用域id)` 归属标注（语义零变更；无档案全局态无标注 → NO_PROFILE）。
- **不破坏 P3**：`:core:device` 与 `:app` 全量测试零回归（240 + :app 全绿实测）；`PrivilegeSnapshot.allows()` 唯一放行不变（DeviceFacet 不参与判定既有测试持续守卫）；不引入提权入口（注册表零放行面 + feature 禁直连门禁）；不提前实现 ROOT 执行（Track A 全部留 P4）。

## 2. 用例 ↔ FR ↔ 实现 映射表

| QA 用例 | 规格 | 实现 / 测试 | 状态 |
|---|---|---|---|
| A-001 六级判定矩阵（uid=2000 永不 ROOT；uid=0 无域不判 RESTRICTED+；CapEff 逐项→FULL） | FR-005 / §4.2.1 | `ElevationJudgeTest` 13 例 | ✅ 单测绿 |
| A-009 四红线矩阵（未断言不假定 / UID≠完整能力 / Shizuku 通道分离 / CapEff 单独不证明） | §4.2.1 红线 1/2/4 | 同上（红线 3 通道侧在装配层——本批以断言读数输入结构化体现） | ✅ |
| A-003 Track B 零可执行（占位全可执行方法失败 + status 恒 REGISTERED） | FR-003 / AC-002 | `BackendRegistryTest.researchBackends*` 3 例 + I-12 门禁自测 5 例 | ✅ |
| A-010 前置段（资格门 false 不进授权段——E1 四来源 × VERIFIED；UNSUPPORTED/THEORETICAL/PATCHED/UNTESTED 拒入） | FR-011 / N-DCP-001 FR-005 | `PreFlightTest` 10 例（输入全经组合层真实产出） | ✅ |
| D-001 前置段→授权段→失败态全转换条件 | FR-014 | `PhaseTransitionTest` 合法 11 对 + 非法 13 对 + 失败可达 10 对 | ✅ |
| D-002 既有归墟链路零回归 | I-9/I-10 | 门禁全绿 + `:core:privilege` 既有 82 测试零回归 | ✅ |
| A-002 断言动作（uid 非 0 / 输出不可解析 / 通道死亡 → VERIFICATION_FAILED） | FR-006 | 判定面已覆盖（uid 缺失/非 0/非 2000 → 基线态）；断言动作执行面属 P4 Track A | ➡️ P4（真机 TA 系列 UNTESTED） |
| A-004/A-005/A-006 su 拒绝 / TTL / 重启残留 | FR-009~012 | 转换表已定义（PERMISSION_DENIED / SESSION_EXPIRED / restart 清零）；执行面属 P4 | ➡️ P4 |
| A-007 审计零命令明文 | FR-013 | 证据链人话可追溯（ElevationJudge/PreFlight）；审计通道扩展随 P4 | 部分 ✅（P4 补通道） |
| A-008 双撤销语义 | FR-012 | SESSION_REVOKED 相位 + 注释钉死「仅内部会话」；UI 文案与审计分账随 P4 | 部分 ✅ |

## 3. 实施清单

| 文件 | 内容 |
|---|---|
| `backend/PrivilegeBackend.kt` | SPI 八方法 + BackendStatus + AuthorizationHandle + BackendNotExecutable |
| `backend/BackendMetadata.kt` | 元数据全字段构造校验（缺项即拒）+ Track B 禁 VERIFIED + verificationStatus 值域四态 |
| `backend/BackendRegistry.kt` | 并发安全注册表（注册/注销/查询/轨道枚举/重复拒绝/零状态缓存） |
| `backend/PrivilegeElevation.kt` | 六级枚举（rank + label 展示红线 + isRootTier） |
| `backend/ElevationJudge.kt` | 判定内核（IdentityReadback → 就低就实 + 证据链 + 受限域清单） |
| `backend/research/ResearchBackends.kt` | Track B 四占位（RM-007 映射；零可执行） |
| `backend/PrivilegeEnginePhase.kt` | 16 相位 + TRANSITIONS 全集 + 归墟/GrantErrorCode 映射 + 拒绝原因七类 |
| `backend/PreFlight.kt` | 前置评估器（L1 资格门 + SCOPE_ADAPTER 解析） |
| `backend/EngineStateMachine.kt` | CAS 状态机（原子推进 / 非法拒绝 / restart） |
| `:core:device` CompatComposer.kt | SCOPE_ADAPTER 归属标注（集成协议，透传分支 +5 行） |
| `:app` AbyssApplication.kt | backendRegistry 装配 + Track B 注册 + DeviceRepository 桥接 |
| `tools/nexus_invariant_gate.py` | **I-12 门禁**（实现类目录限制 / feature 禁直连双形态 / research 零可执行 + self-test 5 例） |
| 测试 ×5 | ElevationJudgeTest 13 + PrivilegeElevationTest 4 + BackendRegistryTest 12 + PreFlightTest 10 + PhaseTransitionTest 10 = **49 新测试** |

## 4. 修复记录（本地迭代留痕）

| 轮 | 问题 | 修复 |
|---|---|---|
| 1 | self-test 夹具 research/ 目录未建（FileNotFoundError） | mkdir parents+exist_ok |
| 2 | **门禁漏洞**：`\bBackendRegistry\b` 不匹配成员访问 `backendRegistry`（小写 b）——feature 直连真实形态漏拦 | 正则扩双形态 `PrivilegeBackend|BackendRegistry|backendRegistry` |
| 3 | Kotlin 无 `throws` 语法（×2 测试方法） | 删除 |
| 4 | 测试桩给 Track B 用 VERIFIED（被自身校验正确拒绝） | 测试改 THEORETICAL |
| 5 | **真实集成缺口**：UNKNOWN verdict 无作用域归属，多作用域下 PreFlight 无法解析（matchedProfileId=null 的 verdict 无法定位作用域）→ 测试暴露 | 组合层 SCOPE_ADAPTER 归属标注协议（N-DCP-001 0.5；语义零变更） |
| 6 | 并发测试场景错选（CONFIRMED 可降级 UNKNOWN_DEVICE——资格门复审设计内合法） | 换互斥目标对（UNSUPPORTED 仅从 CHECKING 达） |

## 5. 未实现 / 留后续批次（如实登记）

| 项 | 去向 |
|---|---|
| Track A ROOT_SU（RootAvailabilityProbe / RootShellGateway / 授权流执行面 / 会话回收链） | P4（FR-009~013） |
| 权限中心后端分区 UI（Track A 状态 + Track B 研究展示 + 六级展示） | P4（FR-016 后端部分） |
| AdaptationRecord 写入点 | P4（会话执行落地时） |
| 审计通道 Kind 扩展 | P4 |
| 受限域清单真机核验 / 断言动作真机（TA 系列） | 具备设备的维护者（UNTESTED 登记——不阻断本批，任务书 §2 允许） |
| 模拟器级验证（Android Emulator） | 本批全纯 JVM（无需模拟器）；P4 执行面引入时评估 |

## 6. 回归与门禁（本地实测；合并判决以 Actions 为准）

- `:core:privilege:test` + `:core:device:test`：**240 测试 0 失败**（新增 49；既有 P2-A 82 + P3 16+2 + 归墟 82 零回归）；`:app:compileDebugKotlin` 通过；
- `nexus_invariant_gate`（含新 I-12）+ self-test 41+5 例全绿；`landmark_check` 439（+6）；`spec_lint` 422/422（两规格修订后实测）。

## 7. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版（技术方案 + 实施记录合一，随编码 PR 归档）。 |
