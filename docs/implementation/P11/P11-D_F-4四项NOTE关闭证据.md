# P11-D · F-4 独立审查遗留四项 NOTE 关闭证据

> 批次：P11-D 统一权限调度与后端选择系统（DL-023）批 2——F-4 四项 NOTE 收口。
> 依据：授权书第三步「四项 NOTE 必须逐项读取原始独立安全审查报告、对应代码和测试，不能只依据报告摘要修改」与「四项 NOTE 的关闭标准」（原始 NOTE / 当前代码证据 / 根因和影响分析 / 具体处理方式 / 针对性测试 / 独立复审结果 / 最终结论）。
> 原始 NOTE 来源：`docs/reviews/security/2026-12-31_P11-C_独立安全审查报告.md` §C 发现 #5 / #6 / #9 与 §B m4 处置（→ §D 条件④ → NEXT_STEPS「P11-D 前加固四项」）。
> 基线：main `38f61ba2`（v0.12.204 / code 373）+ P11-D 批 1（PR #451）。

---

## 0. 四项 NOTE 一览

| NOTE | 原始表述（审查报告 §C） | 处理 | 测试 | 结论 |
|---|---|---|---|---|
| NOTE-1 apkPath 等值断言 | #5：阶段 0 只验 bootEnv 不验 apkPath 形态；「类路径=本 APK」仅靠构造纪律，建议装配层注入本包路径等值断言 | 新增 `ApkPathPolicy` 注入 + 引擎阶段 0 规范化等值断言（纯字符串层，`..`/相对路径非法） | `PrivilegeExecutionEnginePayloadInvariantTest` NOTE-1 子集：引擎级 5 例 + 纯函数 4 例（全类 13 例，另含 NOTE-2 的 3 例与复审 R-1 的 1 例） | **CLOSED**（独立复审确认，见 §5） |
| NOTE-2 结构化穷尽 when | #6：`validatePayload` 布尔 when 兜底放行；未来漏加规则会静默放行 | 改为 sealed `PayloadCheck` + 对 `RootOperation` × `OperationPayload` 的双层穷尽 `when`（无 `else`） | 全组合对照表 + 编译期穷尽证明 | **CLOSED**（独立复审确认） |
| NOTE-3 `suCommand()` 清理 | #9：修复后生产零调用，建议清理缩小渲染面 | 删除方法；类级 KDoc 声明零 su 渲染面 | 反射断言无 `suCommand` + 命令不以 `su ` 开头 | **CLOSED**（独立复审确认） |
| NOTE-4 S5 目录化合流 | m4 / #3：`rootSuDeclaredOperations` 硬编码未更新，S5 行由目录驱动而不显示 `nexus-daemon-start`；目录模型无法表达运行时参数 | `nexus-daemon-start` 入目录（新增 `AbsolutePath` 参数种类 + `DAEMON_LIFECYCLE` 类别）；声明面由目录派生 | 目录 ≡ 引擎白名单单源断言 + 静态矩阵行双源断言 | **CLOSED**（独立复审确认） |

---

## 1. NOTE-1 · apkPath 等值断言

### 1.1 原始 NOTE（原文）

> **5 | NOTE（P11-D 加固） | OperationPayload.kt:34-37 | 阶段 0 只验 bootEnv 不验 apkPath 形态；「类路径=本 APK」目前仅靠构造纪律（生产链单源 packageCodePath、构造点 1 处、无外部注入面）；P11-D 扩表前建议装配层注入本包路径等值断言**

### 1.2 核查（授权书第三步 NOTE-1 五项）

| 核查项 | 事实（基线代码） |
|---|---|
| 路径来源 | `AbyssApplication.startNexus()`：`appContextRef?.packageCodePath`（Android 系统提供的本包代码路径，单源）→ `NexusStarter.buildStartSpec(apkPath)` → `NexusStartSpec.fromEnv` → `runNexusDaemonStart(spec)` → `ExecutionRequest.payload = OperationPayload.NexusDaemonStart(spec)` |
| 路径规范化规则 | 基线**无**任何规范化或比对；`NexusStartSpec.init` 只要求非空 |
| 实际使用路径 | `spec.shellCommand()` → `-Djava.class.path=<apkPath>` 经 `RootShellGateway.spawn` 以 root 身份交给 `app_process`——**该路径即 root 进程加载的类路径** |
| 断言发生时机 | 基线：无断言。本批：引擎**阶段 0**（`validatePayload`）——早于 PreFlight、早于用户确认、早于任何 su 调用 |
| 不同路径表达 / 符号链接 / 异常输入边界 | 见 §1.4 规则：等价表达（末尾 `/`、连续 `/`、`.` 段）不得误拒；`..` 段、相对路径、空串直接非法；符号链接不解析（两侧同源同串） |

### 1.3 安全不变量

**以 root 身份启动的 `app_process`，其类路径必须恰好是本 APK 的代码路径。** 否则任何能让载荷 `apkPath` 指向其他 APK 的人，就获得了「以 root 执行任意代码」的通道（`app_process` 会加载该类路径里的类并运行 `NexusMain`）。基线下该不变量仅靠「构造点唯一 + 无外部注入面」的纪律维持，没有可执行的断言；P11-D 把调度器引入后请求构造点增多，纪律不再足够，必须机制化。

### 1.4 处理方式

- `core/privilege/.../backend/rootsu/OperationPayload.kt`：
  - `fun interface ApkPathPolicy { fun expectedApkPath(): String? }`——宿主事实源（装配层注入 `packageCodePath`）。
  - `object ApkPathInvariant`：`normalize()`（必须绝对路径；折叠连续 `/`、丢弃空段与 `.` 段；**任一 `..` 段即非法**——不做解析折叠，路径穿越不是等价表达）；`check()` 返回 sealed `Check`（`Match` / `Mismatch` / `IllegalActual` / `IllegalExpected`），无布尔兜底。**零 I/O**：不解析符号链接——不变量是「与系统报告的本包路径逐段相同」，若系统路径本身经符号链接，两侧同源同串等值仍成立；攻击者若能控制 `packageCodePath` 即已控制本 App。
- `PrivilegeExecutionEngine`：构造参数 `apkPathPolicy: ApkPathPolicy? = null`；`checkApkPath()`——**未接线 / 宿主路径不可得均拒绝**（fail-closed，与 `payloadExecutor` 缺失同款语义，不默认放行）。
- `AbyssApplication`：`apkPathPolicy = ApkPathPolicy { appContext.packageCodePath }`（与 `startNexus()` 的路径来源同一系统属性）。

### 1.5 针对性测试（`PrivilegeExecutionEnginePayloadInvariantTest`）

| 用例 | 证明 |
|---|---|
| `apkPathInvariantAcceptsEquivalentSpellings` | 合法路径不被误拒：同串 / 末尾斜杠 / 连续斜杠 / `.` 段均 `Match` |
| `apkPathInvariantRejectsConfusion` | 路径混淆拒绝：其他包目录 / 大小写差异 → `Mismatch`；`…/base.apk/../base.apk` → `IllegalActual` |
| `apkPathInvariantRejectsTraversalRelativeAndBlank` | 相对路径 / `/` / 空串 / `..` 段 → `IllegalActual` |
| `apkPathInvariantRejectsUntrustedHostFact` | 宿主事实源自身非法（相对 / 空 / 含 `..`）→ `IllegalExpected`（不猜） |
| `matchingApkPathPassesStageZeroAndCompletesLoop` | 宿主报告带末尾斜杠 vs 载荷无斜杠 → 规范化等值 → 闭环成功、执行器 1 次提交 |
| `mismatchedApkPathRejectedBeforeAnyConfirmation` | 混淆路径 → `OPERATION_PAYLOAD_INVALID`；**确认门零调用、执行器零提交**；拒绝落会话 + 审计 |
| `traversalApkPathRejectedBeforeAnyConfirmation` | `..` 穿越 → 阶段 0 拒绝、零确认 |
| `missingApkPathPolicyFailsClosed` | 事实源未接线 → 拒绝（不默认放行） |
| `nullHostPathFailsClosed` | 宿主路径 `null` → 拒绝 |

---

## 2. NOTE-2 · 结构化穷尽 when

### 2.1 原始 NOTE（原文）

> **6 | NOTE（P11-D 加固） | PrivilegeExecutionEngine.kt:401-417 | validatePayload 布尔 when 兜底放行；当前封闭（sealed 单形态四组合全覆盖）；未来漏加规则会静默放行——建议结构化穷尽 when**

### 2.2 根因与影响

基线实现为 `when { cond1 -> "..."; cond2 -> "..."; cond3 -> "..."; else -> null }`——`else -> null` 即「放行」。当前封闭（2 操作 × 2 载荷形态全部被前三条覆盖），但一旦新增 `RootOperation` 或 `OperationPayload` 子类型而忘记补规则，新组合会落入 `else` **静默放行**，进入用户确认与授权闭环。

### 2.3 处理方式（`PrivilegeExecutionEngine.kt`）

- 私有 `sealed interface PayloadCheck { Ok; Reject(reason) }`——无布尔值。
- `validatePayload()`：外层 `when (request.operation)` 对枚举 `RootOperation` 穷尽，内层 `when (payload)` 对 sealed `OperationPayload` 穷尽（`null` 单列）；**无 `else`**——Kotlin 编译器强制新增操作 / 载荷类型时补分支，漏补即编译失败。
- `validateDaemonStartPayload()`：环境合规 → `mainClass` / `niceName` 须为规格默认常量（类路径已钉死为本 APK，主类与进程名同样不得漂移——独立审查加固项）→ `checkApkPath()` 的 sealed `Check` 再做一层穷尽 `when`。
- 阶段 0 消费侧同样是穷尽 `when (check)`（`Reject` → 拒绝落会话；`Ok` → 继续）。

### 2.4 针对性测试（证明「新增状态不会绕过资格门」）

| 用例 | 证明 |
|---|---|
| `payloadTypesArePinnedToReviewedSet` | 测试内含一个**无 `else`** 的 `when (payload)`（编译期穷尽证明：新增载荷子类型即编译失败）；`RootOperation.entries.size == 2` 钉死 |
| `everyOperationPayloadCombinationHasExplicitOutcome` | 2 操作 × 4 载荷形态 = 8 组合**全部登记**显式期望表（表大小断言 = 操作数 × 载荷数——新增操作即红；新增载荷子类型由引擎与测试内两处无 `else` 的 `when` 在**编译期**强制补分支）；非允许组合一律 `OPERATION_PAYLOAD_INVALID` 且**确认门零调用**；允许组合进入闭环成功 |
| `identityProbeRejectsDaemonPayloadEvenWhenValid` | 操作 ↔ 载荷交叉：只读诊断操作夹带合法 daemon 载荷 → 阶段 0 拒绝、执行器零提交 |

---

## 3. NOTE-3 · `suCommand()` 清理

### 3.1 原始 NOTE（原文）

> **9 | NOTE | NexusStartSpec.kt:38 | suCommand() 修复后生产零调用（grep 证实仅定义处）——建议 P11-D 清理缩小渲染面**

（方案轮 Q7：`NexusStartSpec.suCommand()` 无生产消费方。）

### 3.2 核查（授权书第三步 NOTE-3 五项）

| 核查项 | 事实 |
|---|---|
| 旧命令构造入口 | `NexusStartSpec.suCommand()`（返回 `su -c '<shellCommand>'`）——P11-C F-4 后**生产零调用**（全仓 grep 仅定义处 + 一处单测） |
| 重复 / 不安全构造逻辑 | `shellCommand()`（POSIX 单引号包裹，合法——引擎经 `RootShellGateway.spawn` 消费）与 `adbCommand()`（无线调试 / 电脑 ADB 手动激活通道，展示用）保留；`suCommand()` 是唯一把 `su -c` 与命令串拼在一起的入口——删除后本类**零 su 命令渲染面** |
| 参数是否结构化 | `appProcessTokens()` 结构化 token 列表 + 逐 token `shellQuote`——不变 |
| 未经正式授权链的调用路径 | 删除后不可能存在：任何 `su -c <cmd>` 的执行只能经 `RootShellGateway`（I-13 门禁：进程执行调用点全局白名单唯一落点 + su PATH 枚举唯一实现）；引擎是 `payloadExecutor` 唯一调用方 |
| 对合法执行流程的影响 | 零——生产零调用；引擎路径消费的是 `shellCommand()` |

### 3.3 处理方式

删除 `NexusStartSpec.suCommand()`；类 KDoc 增补「Root 激活路径唯一经引擎授权点」说明。

### 3.4 针对性测试

`NexusStartSpecTest` 的 `adb 包装形态与 su 渲染面销除`（由 `su 与 adb 包装形态` 更名）：`adbCommand()` 形态不变；反射断言 `NexusStartSpec` **无** `suCommand` 方法；`shellCommand()` / `adbCommand()` 均不以 `su ` 开头。I-13 门禁（`nexus_invariant_gate.py` 第 23 步）继续钉死 su 执行面单落点——本批 `local_gate.sh --jvm` 38 步 EXIT=0。

---

## 4. NOTE-4 · S5 目录化合流

### 4.1 原始 NOTE（原文）

> **3 | MINOR（偏差） | BackendOverviewFactory.kt:117-127 | m4 处置「rootSuDeclaredOperations 同批补」未按字面落实（KDoc 缓期 P11-D）；S5 行由 catalog.all() 驱动，仅补 declared 集合是无显示效果的死输入；目录模型无法忠实表达运行时参数；偏差本身 fail-closed**

> **4 | MINOR（测试缺口） | NexusDaemonStartSmokeTest | runNexusDaemonStart 无 JVM 级测试（pendingGate UI 接线）；唯一覆盖是模拟器冒烟…**

### 4.2 重新审查：S5 状态模型与 daemon 生命周期

| 问题 | 答案（代码事实） |
|---|---|
| 目录化状态的真实语义 | 目录条目 = **操作定义**（`BackendOperationSpec`：标识 / 风险 / 参数形态 / 权限前置 / 能力 / 资格门 / 副作用）；**不是**「可执行」。`nexus-daemon-start` 在 P11-C 已是现役引擎操作（`RootOperation` 白名单 + 封闭载荷），只是未入目录——S5 行（目录驱动）因此不显示它 |
| 多个状态来源如何合流 | S1~S3 通道事实（装配桥）/ S4 身份事实（断言缓存）/ S5 操作事实（六轴矩阵）三源在 `BackendOverviewAssembler.assemble` 合流；S5 的白名单轴输入 = **目录派生声明面** `rootSuDeclaredOperations(catalog)`（本批起不再硬编码） |
| 状态冲突如何处理 | 白名单轴（声明）与运行时轴（status / 互斥 / 预算）、档案轴（REQUIRED 资格门）各自独立判定——任一轴不过即 `NOT_EXECUTABLE`，任一轴不可判定即 `INDETERMINATE`；不存在「声明了就可用」 |
| 连接断开如何失效 / 重连如何恢复 | 本操作经 root-su 通道（每命令一 su 子进程，无常驻连接）；S4 断言缓存 = 进程生命周期（`lastRootAssertion`），重启清零；daemon 侧就绪由 `NexusRuntimeMonitor` Binder 探测独立裁决（`nexus-daemon` 后端视图 S2/S3），**不并入** root-su 的 S5 |
| 授权状态变化如何反映 | S5 每次总览刷新实时重算（`refreshOverviews` 在每次引擎闭环后触发）；资格门结论来自当次 `deviceRepository.compatibility` 快照，无缓存复活 |
| 缓存是否可能导致已失效状态复活 | root-su 的 S4 缓存 `lastRootAssertion` 仅在 IDENTITY_PROBE 成功时写入、进程内有效；S5 的身份轴对 `nexus-daemon-start` 要求 `ROOT_UID`——缓存为 `NORMAL_APP` 或空时如实不通过；档案轴无缓存（每刷新重读 verdict） |

**状态表达 / 运行时查询 / 具体操作能力一致性**：`rootSuDeclaredOperations(catalog)` 由目录派生 ⇒ 「目录 ROOT_SU 条目集合 ≡ 引擎 `RootOperation` 白名单」（`rootSuCatalogEntriesMirrorEngineWhitelist` 断言）；S5 行集合 = 目录全集（`identity-probe` + `nexus-daemon-start`）；静态矩阵文档行 ↔ 运行时矩阵逐后端一致（`StaticMatrixConsistencyTest`）。

### 4.3 处理方式

- `OperationCatalog.nexusDaemonStartSpec()`：`channelType=ROOT_SU` / `minElevation=ROOT_UID` / `archiveGate=REQUIRED`（G-7）/ `idempotency=NON_IDEMPOTENT_WRITE`（daemon 启动重复不保证收敛）+ 强制确认门；命令面单源引用 `RootOperation.NEXUS_DAEMON_START` 的载体前缀常量；`verify=NONE_YET`（就绪由 Binder 探测独立裁决，不伪造就绪）。
- 运行时参数以**声明形态**入目录：新增 `ParamSpec.AbsolutePath`（`apkPath`——绝对路径白名单 + 禁携 `..`，`OperationParamsSchema.validate` 穷尽 `when` 同步扩分支）+ `ParamSpec.Token`（`mainClass` / `niceName`）。**真实值仍只经封闭载荷由引擎阶段 0 校验**（环境合规 + NOTE-1 等值断言）——目录不拼串、不是第二个参数入口。
- `OperationCategory.DAEMON_LIFECYCLE` 新类别。
- `BackendOverviewFactory.rootSuDeclaredOperations(catalog)`：`channelType == ROOT_SU` 的目录条目派生；`PrivilegeCenterController` 唯一调用点随动。
- `BackendCapabilityMatrix` 白名单轴人话去除「P11-B 执行面未接线」过时措辞。

### 4.4 针对性测试

| 用例 | 证明 |
|---|---|
| `OperationCatalogTest.nexusDaemonStartSpecFieldSemantics` | 目录条目字段语义（ROOT_SU / ROOT_UID / REQUIRED / NON_IDEMPOTENT_WRITE / 强制确认 / 参数形态 / 命令单源） |
| `OperationCatalogTest.rootSuCatalogEntriesMirrorEngineWhitelist` | 目录 ROOT_SU 条目 ≡ `RootOperation` 白名单（单源纪律） |
| `StaticMatrixConsistencyTest.nexusDaemonStartRowAgreesWithRuntimeMatrix` | 文档行 ↔ 运行时：有 VERIFIED∧REMOTE_CURRENT 档案 root-su `EXECUTABLE`；无档案 `NOT_EXECUTABLE`（G-7 无例外）；文档行标注 G-7 |
| `OperationParamsTest.absolutePathAcceptsAndroidPackageCodePath` / `…RejectsTraversalRelativeAndMeta` | `AbsolutePath` 接受 Android 包路径形态；拒绝相对 / `..` / 元字符 / 空 |
| `LayeredStatusTest.s5RowsComeFromMatrix` / `placeholderOverviewIsHonest` | S5 行集合 = 目录全集（两条） |

---

## 5. 独立复审结果

**复审方式**：独立审查代理（未参与实现、只读）对 PR #455 代码轮（`e6dbc19c`）逐项核对 §1～§4 的原始 NOTE / 代码证据 / 测试，并以攻击者视角复核不变量（类路径漂移、入口类 / 进程名漂移、`when` 兜底放行、su 渲染面、目录与引擎白名单双源漂移）。

**结论**：**PASS with conditions**——四项 NOTE 的关闭方向与机制成立；附四项修订条件，已全部在 `4a32d6e1` 落实并回归（`:core:privilege` 全绿；CI 5/5 绿后合并 `3a9913bd`）。

| # | 复审发现 | 风险 | 处置（`4a32d6e1`） | 回归 |
|---|---|---|---|---|
| R-1 | 阶段 0 只钉死了类路径，`mainClass` / `niceName` 仍取自载荷——入口类或进程名可漂移 | 以 root 运行的 `app_process` 可被引导至非预期入口类 | `validateDaemonStartPayload` 要求 `mainClass == NexusStartSpec.DEFAULT_MAIN_CLASS` 且 `niceName == DEFAULT_NICE_NAME` | `customMainClassOrNiceNameRejectedBeforeConfirmation` |
| R-2 | 目录 `nexus-daemon-start` 的 `minElevation` 为手写常量，与引擎白名单双源 | 两源漂移时目录 / 矩阵与引擎判定不一致 | 改为 `RootOperation.NEXUS_DAEMON_START.minElevation` 单源派生 | `nexusDaemonStartRowAgreesWithRuntimeMatrix` / `rootSuCatalogEntriesMirrorEngineWhitelist` |
| R-3 | `ApkPathInvariant.Mismatch` 详情含实际路径，且未处理控制字符 | 进会话 / 诊断日志时被注入或泄露片段 | 详情先剥离控制字符再截断（配合既有 `redact()`） | `PrivilegeExecutionEnginePayloadInvariantTest` 失配用例 |
| R-4 | 证据文档计数与归属不准（NOTE-1 用例数、穷尽证明措辞、`OperationParams` 形态数、单源断言归属） | 文档可信度 | 逐处校正（本文 §1.5 / §2 / §4 以修订后为准） | — |

**最终结论**：

| NOTE | 结论 |
|---|---|
| NOTE-1 apkPath 等值断言 | **CLOSED**（复审确认；R-1 / R-3 加固后关闭） |
| NOTE-2 结构化穷尽 when | **CLOSED**（复审确认——`RootOperation` × `OperationPayload` 双层穷尽由编译器强制，无 `else`） |
| NOTE-3 `suCommand()` 清理 | **CLOSED**（复审确认） |
| NOTE-4 S5 目录化合流 | **CLOSED**（复审确认；R-2 单源化后关闭） |

## 6. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2027-01-01 | 随 P11-D 批 2（PR 提交）首版：四项 NOTE 逐项核查 / 处理 / 测试；§5 待独立复审 |
| 0.2 | 2027-01-01 | §5 填入独立复审结果（PASS with conditions，修订 `4a32d6e1` 已落实）：四项 NOTE **CLOSED** |
| 0.3 | 2027-01-01 | 收尾核查修订：§3.4 用例名按源码更正（含空格：`adb 包装形态与 su 渲染面销除`）；§0 NOTE-1 用例数标注为子集口径（全类 13 例） |
