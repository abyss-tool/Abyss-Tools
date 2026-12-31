# N-DPR-001 · 设备识别与 DeviceProfile 统一模型

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 权限引擎）  
> 状态：**已实施 · P2-A / P3 / P9 全部落地（0.6；真机验收项 UNTESTED）** ｜ 优先级：**P1** ｜ 里程碑：**M6** ｜ 承载形态：**纯 JVM 模块 `:core:device` + `:app` 探测实现** ｜ 基线：**v0.12.184（main a5ba8e852598）** ｜ 编制日期：**2026-12-28**（P9 修订 2026-12-31）

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-DPR-001` |
| 所属域 | 新增能力 · 权限引擎（Abyss Privilege Engine） |
| 承载形态 | `:core:device`（纯 JVM 契约 + 解析内核 + 识别内核）+ `app/.../device`（Android / 本地 / shell 多通道探测实现）+ `feature:shizukukit` 权限中心展示 |
| 当前状态 | 已实施 · P2-A / P3 / P9 全部合并（P9：PR #427 / #428 / #429，2026-12-31，DL-018）；证据：`docs/qa/test-reports/2026-12-31_P9_设备识别体系测试报告.md`；真机项 AC-003 与 P9 真机矩阵 UNTESTED |
| 优先级 / 里程碑 | P1 / M6 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main `1e181ce7`；v0.12.157 / versionCode 326；60 个 include 模块 |
| 关联规格 | `ADR-023`（双轨道决策）、`N-DCP-001`（裁决消费方）、`N-RTB-001`（状态机衔接）、`DC-027`（远程档案）、`QA-015`（验收）；对齐 `ARC-008`（纯 JVM 边界）、`ARC-011`（快照并入方式）、`SHL-002`（命令编排纪律）、`SEC-003`（指令注入防护，FR-006） |
| 标签 | DeviceProfile · 双通道探测 · fail-closed · 零上传 · getprop 白名单 |

## 1. 背景与现状锚点（2026-12-28 对 main `1e181ce7` 的一手读取）

设备底层信息读取面现状（Phase 0 审计结论）：

- `Build.*` 真实读取仅三处零散用途：`feature/disguise/ModelSpoofScreen.kt`（伪装基线展示，BRAND/MANUFACTURER/MODEL/DEVICE/PRODUCT/FINGERPRINT/RELEASE）、`feature/mcplab/McpTools.kt`（device.info 只读工具）、`feature/lantransfer`（LocalSend 宣告 deviceModel）；
- `Build.VERSION.SDK_INT` 门控约 60+ 处（版本分支，非设备画像）；
- **以下全部为零读取**：内核版本（`/proc/version` / `uname`）、`Build.VERSION.SECURITY_PATCH`、SELinux 状态（`getenforce`）、Bootloader / verified boot（`ro.boot.verifiedbootstate` 等）、`Build.SOC_*`（SoC 识别）；
- `app/.../telemetry/DeviceTelemetrySampler.kt` 只采电池/内存/存储/流量，不涉底层信任态；
- `tools/nexus_device_acceptance.py` 已有 `getprop ro.build.version.sdk / release / fingerprint` 的工具侧先例（L6 真机验收，非 App 代码）。

结论：**不存在统一设备识别组件**。本规格为其建立单一事实源。

## 2. 目标与非目标

### 2.1 目标

1. 一次探测读齐设备环境读数：品牌 / 型号 / SoC / ABI / Android 版本（API + release）/ Build 指纹 / 内核版本 / 安全补丁级 / SELinux 状态 / Bootloader 状态（仅可用受支持项）；
2. 统一 `DeviceProfile` 数据模型，作为 `N-DCP-001` 裁决与 `N-RTB-001` 状态机前置段的唯一输入；
3. 双通道探测：本地 Android API（零权限）+ 特权 shell 通道（`getprop` 白名单命令，经 `registry.nexusShellGateway` 取权）；
4. 全链路 fail-closed 与零上传。

### 2.2 非目标

- 不做机型伪装（`feature:disguise` 的既有职责，`DeviceProfiles.kt` 是**伪造档案**，与本规格的真机读数是两个数据源，不得混用）；
- 不做设备指纹上报 / 云端查询（零网络，结构性保证同 `N-VIZ-001` AC-002）；
- 不做兼容性裁决（`N-DCP-001` 职责）与提权决策（`N-RTB-001` 职责）。

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | `DeviceProfile` 数据模型落 `:core:device`（纯 JVM）：`manufacturer / model / device / product / brand`、`socManufacturer / socModel`（SoC）、`abis: List<String>`、`apiLevel / releaseVersion`、`fingerprint`、`kernelVersion`（结构化：版本串 + 解析出的 major.minor.patch）、`securityPatch`（YYYY-MM-DD 或 null）、`selinux: SelinuxState`（ENFORCING / PERMISSIVE / DISABLED / UNKNOWN）、`bootloaderLocked: Boolean?`（null = 不可判）、`probedAtEpochMs`、`fieldNotes: Map<String, String>`（每字段人话来源与降级原因）。 |
| FR-002 | 双通道探测实现落 `:app/.../device`：通道一 = 本地 Android API（`Build.*` / `Build.VERSION.*`，零权限）；通道二 = 特权 shell `getprop` 白名单键（`ro.build.version.security_patch`、`ro.boot.verifiedbootstate`、`ro.boot.flash.locked`、`ro.product.*` 交叉核验等）。特权通道不可用时（未授权 / Shizuku 未运行）只用通道一，特权字段标 null + `fieldNotes` 人话降级原因——**绝不本地猜测默认值**。 |
| FR-003 | SELinux 读取走特权通道 `getenforce`（输出 Enforcing/Permissive/Disabled 解析；无特权通道或输出不可识别 → UNKNOWN）；本规格**只读不改**（`setenforce` 出现在任何实现即违规）。 |
| FR-004 | 内核版本读取：优先特权通道 `uname -r`，解析为 `KernelVersion(major, minor, patch, raw)`。**0.5（P9）**：特权通道不可用时允许零权限本地兜底——`System.getProperty("os.version")` 或 `/proc/version`（来源标 MEASURED，通道 RUNTIME / LOCAL_FILE）；全部不可读时 null（不猜）。多源在场且不一致 → 取优先级最高者（SHELL > RUNTIME > LOCAL_FILE）+ `fieldNotes` 提示。 |
| FR-005 | Bootloader 状态仅使用公开可读属性（`ro.boot.verifiedbootstate` == `green` → locked 线索等），多属性交叉。**判定规则（P1，D-6 = (b)）**：`verifiedbootstate == green` **单独成立** → `bootloaderLocked = true`（`ro.boot.flash.locked` 仅在场时参与交叉）；`green ∧ flash.locked == 0`（矛盾）→ `null`；非 `green`、属性全缺或其他矛盾组合 → `null`（不可判）。**取值域 `{true, null}`（D-9）**：P2-A 不产出 `false`——`false` 路径规格未定义，双信号组合表（如 orange ∧ flash.locked）待真实展示需求再裁；orange / red 等非 green 状态在 P2-A 如实映射为 `null`。**澄清句（P1）**：`bootloaderLocked` 是**系统属性读数推断（线索）**，非硬件证明或 attestation，**不参与任何权限判定**（纯展示字段）。不写、不引导解锁（`ADR-023` D-2 与用户 Spec PART 8 红线）。 |
| FR-006 | `getprop` 命令面为静态白名单枚举（键常量表 + `ShizukuCommands.requireSafeToken` 同款注入防护）；禁止自由文本拼接键名（对齐 `SEC-003`）。**0.5（P9）**：命令面由三条固定命令扩展为六条（新增 `cat /proc/cpuinfo` / `which su` / `id`，全部只读、零参数拼接）；`PROP_KEYS` 白名单扩展到 SoC / 启动环境 / 调试属性 / 构建属性 / Treble 维度（完整清单见 `docs/implementation/P9/P9技术方案与实施规格.md` §4.2）；**禁读清单**：序列号、IMEI、ANDROID_ID、账户、位置、应用列表（root 管理器四包存在性除外）。 |
| FR-012 | **P9 识别模型（0.5）**：`:core:device` 新增 `DeviceIdentity`，每个字段为 `FieldReading<T>(value, source, channel, confidence, evidence, note)`；`source ∈ {MEASURED 实测, DECLARED 系统声明, INFERRED 推断, UNKNOWN 未知}`，不变量 `source == UNKNOWN ⇔ value == null`；可信度保守推导——DECLARED 与 INFERRED 永不 HIGH。`DeviceProfile` 追加 `identity: DeviceIdentity = DeviceIdentity.EMPTY`，既有字段与语义零变更。 |
| FR-013 | **P9 识别能力（0.5）**：SoC（声明值 + 家族推断）、CPU（核心数 / 簇组成 / 架构 / 部件号映射）、GPU（GL 厂商 / 渲染器 / 版本 + 家族推断）、Android 构建信息（类型 / 标签 / 构建 ID / 增量版本 / 代号）、启动环境（verified boot 状态 / vbmeta / verity / 可调试 / 安全 / 模拟器线索）、权限环境（ADB / 开发者选项 / su 存在性 / root 管理器家族 / Shell 通道身份）。系统声明值不得标注为实测；家族 / 模拟器判定必须标注 INFERRED 并附证据。 |
| FR-014 | **P9 稳定识别键（0.5）**：`identityKey = sha256(norm(manufacturer)|norm(model)|norm(device)|socFamily)` 前 16 位，不含 API 级别 / 指纹 / 构建 ID / 内核版本（跨 OTA 可变项）；任一维度未知 → null。 |
| FR-015 | **P9 权限环境边界（0.5）**：权限环境字段只作展示与诊断，**不参与任何放行判定**（放行唯一走 `PrivilegeSnapshot.allows`）；五面分离（发现 su ≠ 可调用 ≠ 授权获批 ≠ 取得身份 ≠ 操作成功）在文案与注释中重申；root 管理器家族复用既有 `RootAvailabilityProbe`（不新建第二套探测）。 |
| FR-016 | **P9 测试矩阵（0.5）**：纯 JVM 合成夹具矩阵（≥ 6 种 SoC / 厂商布局 + 坏输入）+ 探测合成矩阵（shell 可用 × 本地读取成败）+ CI 模拟器真实探测（仪器化用例，结果登记「模拟器通过」，真机 UNTESTED）。 |
| FR-007 | 解析内核（PropParsers / KernelVersionParser / SelinuxParser）为纯 JVM 可单测：多品牌 `getprop` 输出样本夹具 + 坏输入逐条拒绝（空行跳过计数如实上报，对齐 `N-PMON-001` 坏行纪律）。**重复 getprop 键（P2）**：同一输出中同键多次出现——值相同 → 保留首见值并计入 `duplicateKeys`；值不同 → 该键**不可判**（不取值：对应字段 null + `fieldNotes`「重复键值冲突」）并计入 `duplicateKeys`——**绝不静默后者覆盖**；全部计数如实上报。 |
| FR-008 | `DeviceRepository`（`:app`）持 `StateFlow<DeviceProfile>` 单一事实源，去重扇出；刷新时机 = 页面进入（onResume）/ 归墟状态变化（特权通道可用性改变）/ 用户手动刷新；**不跨会话缓存旧读数**（重启后必须重探）。 |
| FR-009 | `:core:device` 零 Android 依赖（`kotlin.jvm` 插件，对齐 `:core:privilege` 同款 build 形态；`nexus_invariant_gate` 扫描面扩展覆盖）。 |
| FR-010 | 隐私红线：全部采集本地完成，零网络请求、零日志外发；`DeviceProfile` 不入 `DiagnosticsLog` 的字段只限非敏感聚合项（探测时间 / 通道可用性），完整指纹值不落会话日志。 |
| FR-011 | 模块登记三方一致（`settings.gradle.kts` include ↔ 磁盘目录 ↔ README 模块地图 61→62），`module_registry_gate` 通过；`src/test` 随模块首建（`test_presence_gate`）。 |

## 4. 契约与接口（聚合视图）

```kotlin
// :core:device —— 纯 JVM，零 Android 依赖
data class KernelVersion(val major: Int, val minor: Int, val patch: Int, val raw: String)
enum class SelinuxState { ENFORCING, PERMISSIVE, DISABLED, UNKNOWN }

data class DeviceProfile(
    val manufacturer: String?, val model: String?, val device: String?, val product: String?,
    val brand: String?, val socManufacturer: String?, val socModel: String?,
    val abis: List<String>, val apiLevel: Int, val releaseVersion: String?,
    val fingerprint: String?, val kernelVersion: KernelVersion?,
    val securityPatch: String?, val selinux: SelinuxState,
    val bootloaderLocked: Boolean?,          // null = 读数缺失·不可判（fail-closed）；与档案侧通配 null 的区分见 N-DCP-001 FR-004
    val probedAtEpochMs: Long,
    val fieldNotes: Map<String, String>,     // 人话：每字段来源通道 / 降级原因
)

interface DeviceProbe {                      // :app 实现，入参显式、失败保守
    suspend fun probe(shellAvailable: Boolean): DeviceProfile   // P3：通道二经 ShellGateway 挂起执行（0.4）
}

data class PropReadings(                       // getprop 输出解析结果（P2）
    val values: Map<String, String>,           // 键 → 值（重复键同值取首见；异值不取值）
    val skippedBadLines: Int,                  // 坏行 / 空行跳过计数（如实上报）
    val duplicateKeys: Int,                    // 重复键出现次数（如实上报，含同值与异值）
)

object PropParsers {                         // 纯 JVM 解析内核 + 夹具单测
    fun parseKernelVersion(raw: String): KernelVersion?
    fun parseSecurityPatch(raw: String): String?
    fun parseSelinux(raw: String): SelinuxState
    fun parseVerifiedBootState(vararg raw: String?): Boolean?   // P1：取值域 {true, null}；green 单独成立→true；green∧flash.locked=0→null；其余→null（不产 false）
    fun parseGetpropOutput(raw: String): PropReadings           // P2：重复键同值首见、异值不可判，绝不静默覆盖
}
```

## 5. 与既有体系的接线

- **快照并入方式**：设备读数作为 `PrivilegeSnapshot` 的展示 facet 并入（仿 `NexusFacet` 的并入方式，`ARC-011` FR-004 同款纪律），**不另起权限 Flow**、不参与放行判定（放行仍只看 `allows()`）；
- **shell 通道**：探测命令经 `registry.nexusShellGateway` 执行（I-10 注入纪律；后台组件若需直连走 I-11 登记制）；
- **状态机衔接**：`N-RTB-001` 引擎前置段消费 `DeviceProfile`（Inspecting → DeviceIdentified）；
- **裁决消费**：`N-DCP-001` 裁决器以 `DeviceProfile` × 远程/本地档案为输入。

## 6. 验收标准（摘录，全量见 `QA-015` B 组）

| 编号 | 验收条件 |
|---|---|
| AC-001 | `:core:device:test` 全绿（解析夹具 ≥ 4 品牌 getprop 样本 + `uname` 样本 + 坏输入矩阵），零 Android 依赖回流。 |
| AC-002 | 特权通道不可用时：特权字段全部 null + 人话降级原因，UI 明示「需授权后可读」，无默认值伪装。 |
| AC-003 | 真机（P6）：读数与 `adb shell getprop` 人工核对一致（机型 / 指纹 / 补丁级 / 内核 / SELinux 五项）。 |
| AC-004 | `module_registry_gate` / `test_presence_gate` / `nexus_invariant_gate`（扩展扫描面）全绿。 |
| AC-005 | **（0.5 · P9）** 识别模型不变量：每个 `FieldReading` 满足 `source == UNKNOWN ⇔ value == null`；DECLARED / INFERRED 字段可信度不为 HIGH；家族 / 模拟器判定带证据字符串。**✅ 已验证**：`EvidenceTest` 8 例 + `DeviceIdentifierTest.invariantsHoldAcrossCombinations`（`:core:device:test` 165 / 0）。 |
| AC-006 | **（0.5 · P9）** shell 不可用时：SoC / CPU / GPU / 构建 / 权限环境仍产出结构化结果（本地通道）或 UNKNOWN；启动环境的特权专属字段 UNKNOWN + 人话原因。**✅ 已验证**：`DeviceIdentifierTest.withoutShellLocalFieldsRemainAndPrivilegedFieldsAreUnknown` + `AndroidDeviceProbeTest` 无 shell 矩阵（CI `Build & Test`）。 |
| AC-007 | **（0.5 · P9）** CI 模拟器仪器化用例通过（API 34），识别摘要随 artifact 留档；真机项维持 UNTESTED。**✅ 已验证**：`DeviceIdentificationEmulatorTest`，run `52856081607`（6 / 6），摘要随 `abyss-tools-instrumented-report` 留档；真机 UNTESTED（测试报告 §7）。 |

## 7. 风险与诚实边界

- OEM 对 `getprop` 键的定制差异：白名单键缺失 → null + notes，不做 OEM 特判兜底；
- `ro.boot.verifiedbootstate` 在部分 ROM 不可读：如实 null，Bootloader 状态展示「不可判」；
- 无特权通道时设备读数不完整是**预期行为**，UI 不得把不完整读数展示为「设备不支持」。

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-28 | 落库版（P1 文档批次）：DeviceProfile 模型 / 双通道探测 / getprop 白名单 / fail-closed 与零上传红线；实施 P2 起。 |
| 0.2 | 2026-12-28 | P1.1 审计修订：(a) 关联规格表补 `SEC-003`（FR-006 已引用未列）；(b) §4 代码注释补设备侧 null 语义（读数缺失 ≠ 档案侧通配，指向 `N-DCP-001` FR-004）。 |
| 0.3 | 2026-12-29 | P2-A 规格修订批次（签批表裁决落地，基线 main `bf221fe0`）：(P1) FR-005 判定规则定稿——`green` 单独成立 → true、`green ∧ flash.locked=0` → null（D-6 = (b)）；取值域 `{true, null}`、不产 `false`（D-9）；澄清句「系统属性读数推断（线索），非硬件证明或 attestation，不参与任何权限判定」；§4 `parseVerifiedBootState` 注释同步。(P2) FR-007 重复 getprop 键规则——同值首见 + 计数、异值不可判 + 计数、绝不静默覆盖；§4 新增 `parseGetpropOutput` 与 `PropReadings`（值表 + 坏行计数 + 重复键计数）。 |
| 0.4 | 2026-12-29 | P3 装配批次（基线 main `64e0a029`，负责人 P3 授权任务书）：§4 `DeviceProbe.probe` 签名补 `suspend`——通道二（`getprop` / `getenforce` / `uname -r`）经 `ShellGateway.exec` 挂起执行（FR-002 既有语义，接口形态随 P3 实施同步；P2-A 期间无实现无调用方，零破坏）。其余语义零变更。 |
| 0.5 | 2026-12-31 | P9 识别体系扩展（基线 main `49c0fb39`，负责人《P8收尾、完整路线制定、P9设计与研发一次性自主执行总授权》DL-018）：FR-004 内核本地兜底；FR-006 命令面扩至六条 + 白名单扩展 + 禁读清单；新增 FR-012 识别模型 / FR-013 识别能力 / FR-014 稳定识别键 / FR-015 权限环境边界 / FR-016 测试矩阵；AC-005～007。实施规格 `docs/implementation/P9/P9技术方案与实施规格.md`。 |
| 0.6 | 2026-12-31 | P9 实施完成（PR #427 / #428 / #429 合并，v0.12.184）：状态 → 已实施；AC-005～007 登记验证证据；复审裁决回写——`ro.boot.*`（含 `vbmeta.device_state` / `veritymode`）为系统声明 DECLARED（FR-013「系统声明值不得标注为实测」的具体化）；`<queries>` 增补 root 管理器包可见性（仅可见性，零权限变更）。真机项 AC-003 维持 UNTESTED。需求条目零增删。 |
| 0.7 | 2026-12-31 | P10 消费落地（DL-019，PR #432 / #433）：识别结果成为设备档案的输入（`DC-028`：型号档案 + 运行时观测两层，权限环境只进观测层）与兼容档案 v2 维度的裁决输入（`DC-027` §8.1：读数可信度 < MEDIUM 即不可判定）；`FieldReading` 等模型补 `@Serializable`。FR-015 不变：权限环境与识别结果仍不参与任何放行判定。 |
