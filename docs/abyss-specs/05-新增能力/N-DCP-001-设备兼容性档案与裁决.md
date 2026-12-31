# N-DCP-001 · 设备兼容性档案与裁决

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 权限引擎）  
> 状态：**已登记 · 待实施（P2 起分批落地）** ｜ 优先级：**P1** ｜ 里程碑：**M6** ｜ 承载形态：**`:core:device` 纯 JVM 裁决内核 + 远程签名档案（`DC-027`）** ｜ 基线：**v0.12.157 / versionCode 326（main 1e181ce7）** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-DCP-001` |
| 所属域 | 新增能力 · 权限引擎（Abyss Privilege Engine） |
| 承载形态 | `:core:device` 内 compat 子包（模型 + 裁决器，纯 JVM）+ compose 子包（P3 组合层：UNTESTED 产生与穿透 + 执行记录查询面，纯 JVM）+ 远程档案客户端（P5，复用 `core:update` 验签通道） |
| 当前状态 | 已登记 · 待实施（P1 文档批次；P2 落裁决内核，P5 落远程档案链） |
| 优先级 / 里程碑 | P1 / M6 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main `1e181ce7`；v0.12.157 / versionCode 326 |
| 关联规格 | `ADR-023`（UNKNOWN 拒绝裁决）、`N-DPR-001`（DeviceProfile 输入）、`N-RTB-001`（后端能力面消费）、`DC-027`（abyss-compat-v1 档案契约）、`QA-015`；对齐 `ARC-011`（单一事实源）、`ADR-007`（fail-closed） |
| 标签 | 六状态置信 · 逐级匹配 · UNKNOWN 拒绝 · 补丁级 PATCHED · 签名档案 |

> **编号说明**：本规格在权限引擎 P1 计划中曾拟用 `N-CMP-001`，但该编号已被「targetSdk 升级前置：执行域迁移」占用（且 `N-CMP` 域语义为平台兼容性治理，与本规格的设备兼容性裁决不同域），故改用 `N-DCP`（Device Compat Profile）——沿用 `N-NXS-001` §1.2 的编号冲突处理先例。

## 1. 背景与现状锚点

- 仓库无任何设备兼容性数据模型（Phase 0 审计确认）；最接近的两处均不可复用为真机兼容数据：`ShizukuVariants.kt`（Shizuku 家族变体注册表，品牌无关）、`feature/disguise/DeviceProfiles.kt`（26 款**伪装伪造档案**，`abyss-model-profile-v2`，是虚构数据不是真机验证记录）；
- 研究路线的适用条件需要结构化承载（如 GhostLock 面向 6 系内核、DirtyFrag 面向 5/6 系、安全补丁 ≥ 2026-11-05 后两路线在已修补设备上失效——PATCHED 判定依据，见 `RM-007`）；
- 远程签名下发通道现成（`SignedHttpTransport` minisign 验签 + `FetchHostPolicy` 白名单 + 四层防降级），缺的是 compat 专属契约（`DC-027`）与裁决内核（本规格）。

## 2. 目标与非目标

### 2.1 目标

1. 兼容性六状态模型与逐级匹配裁决器（纯 JVM 可单测）；
2. **UNKNOWN 默认拒绝高权限操作**在裁决器层面强制（不依赖 UI 自觉）；
3. 本地兜底档案（内置最小集或空集）+ 远程签名档案双源，远程不可用时 fail-closed 降级；
4. 适配记录（哪台设备、哪个后端、何时、什么结论）本地留存可审计。

### 2.2 非目标

- 不做兼容性数据的云端**查询上报**（设备指纹零上传，只拉不推）；
- 不把裁决结果用于放行公式（放行仍只看 `allows()`；裁决决定「提供哪些后端选项与置信标注」）；
- 不在客户端硬编码品牌判断表（品牌规则只存在于档案数据，`ADR-023` D-7 用户约束：「不要将品牌判断写死在 UI 中」）。

## 3. 兼容性六状态（定义与授予规则）

| 状态 | 定义 | 授予条件 |
|---|---|---|
| `VERIFIED` | **档案层**：维护者在他机实测通过的记录（profileVerification，见 §3.5） | 仅 `QA-015` 真机证据回填后由服务端档案携带；客户端展示须注明验证主体与实测日期。**不证明当前设备已通过运行时验证** |
| `THEORETICAL` | 技术路线公开可查、漏洞机理确认，但本型号未实测 | 漏洞披露 + 路线适用条件匹配（如内核版本区间命中） |
| `UNTESTED` | 有适配档案但从未执行过（新档案 / 新设备组合）；**仅由组合层产出（N1）**——纯裁决器不产出、任何档案不携带（`DC-027` 禁携） | 组合层（运行时，P3）产出，现行定义两条产生路径：**① 本地无执行记录（0.2 既有合法路径，0.3 复审恢复）**——档案存在且匹配、后端已注册、该「设备 × 后端」组合本地无执行记录（新档案 / 新设备组合）→ `UNTESTED`，基准状态照常入 `evidence`；**适用基准仅 THEORETICAL**——VERIFIED 不因缺本地执行记录降级（§3.6 强制句①），PATCHED / UNSUPPORTED 穿透（补丁级事实与声明式排除不被执行记录状态覆盖，穿透逻辑同 D-8）；**② `adapterId` 未注册（`DC-027` §3 / D-8）**——仅 VERIFIED / THEORETICAL 基准作 UNTESTED + notes 强制标注，PATCHED 穿透，UNSUPPORTED 穿透（不受注册表影响，§3.6 步骤 5）。**本地执行记录的产生与消费（0.4 修订，P3 组合层定稿）**：产生 = 后端会话执行（Track A 后端会话生命周期内写入 `AdaptationRecord`，写入点随 P4 后端实施落地；P3 落模型 + 存储与查询面，空库起步）；消费 = 组合层路径①唯一消费点，查询键 =（设备指纹摘要 `SHA-256(manufacturer|model|fingerprint)` 前 16 位，`adapterId`）。裁决器 `adjudicate` 的输出域不含 UNTESTED |
| `PATCHED` | 按公告口径**推断**设备已修补对应漏洞（高置信推断，非实证断言，回移植例外见下） | `securityPatch` ≥ 档案 `patchedAfter` 判定（**≥ 含当日**：补丁级达到该月即含该月修复，对齐 Google 安全公告口径）；**覆盖 VERIFIED / THEORETICAL 基准（N7，D-1 α-1）**：命中即 headline 取 PATCHED，`evidence` 双记录保留档案基准状态；仅改变展示，不改变授权（FR-005 本就禁 PATCHED 入授权流程） |
| `UNSUPPORTED` | **声明式排除**：档案作者显式声明该档案不支持（官方公告 / 维护者判定），命中即不支持 | 命中 `compatibilityStatus=UNSUPPORTED` 的档案（声明式排除；**D-3 修订**：删除「架构不符」——现行契约无 ABI / 架构维度字段，属不可判定的死文本，ABI 维度延期登记见 §7；「版本区间外」不再属 UNSUPPORTED——按 FR-004 该档案**不适用**，无适用档案即 UNKNOWN） |
| `UNKNOWN` | 无档案 / 匹配不出 / 数据不完整 / 作用域内任一不可判定候选（FR-004 裁决级）/ 无唯一最大元（FR-010） | **默认态；高权限操作一律拒绝** |

**PATCHED 的推断边界（OEM 回移植例外，两条都登记不改判定本身）**：(a) OEM 回移植——设备补丁级未达 `patchedAfter` 但漏洞实际已修复（回移植不抬补丁级）→ 日期判不出 PATCHED，状态停在 UNKNOWN/THEORETICAL，UI 可附注「补丁级未达，可能已被厂商回移植修复」；(b) 反向——补丁级已达但 OEM 延迟未合入修复 → 日期判 PATCHED 但运行时断言会失败，此时以 `runtimeVerification` 结果为准——**该语句为预留语义（N8）**：PATCHED 不进入授权流程（FR-005），本回退路径当前**不可达**，仅当日后契约（v2）为 PATCHED 开放入口时启用；在此之前此类设备按 PATCHED 诚实拒绝（错失机会属可用性代价，非安全代价），UI 附注补偿。**核心原则：补丁日期只影响档案置信展示，任何执行仍须运行时验证（§3.5），日期永远不构成执行依据。**

### 3.5 双层验证模型（profileVerification / runtimeVerification）

兼容性验证与权限放行是**两层独立判定**，前者永远不能替代后者：

| 层 | 名称 | 验证什么 | 谁产出 | 结论形态 |
|---|---|---|---|---|
| L1 | **profileVerification（档案验证）** | 档案条目的置信：维护者在他机实测过（VERIFIED）/ 路线机理公开（THEORETICAL）/ 声明式排除（UNSUPPORTED）/ 从未执行（UNTESTED，**仅组合层运行时产出**，§3.6） | 服务端档案（声明三态）+ `RM-007` 研究登记；UNTESTED 由组合层产出 | `CompatibilityStatus` 六状态（档案置信） |
| L2 | **runtimeVerification（运行时验证）** | **本机当前会话**的真实身份与能力：`id` 读回 UID 断言、SELinux 域断言、能力位断言（`N-RTB-001` §4.2） | 本机身份断言动作（VerifiedAction） | `PrivilegeElevation` 六级（验证事实） |

裁决规则：

1. 任何 `CompatibilityStatus`（**含 VERIFIED**）都只是 L1 档案置信，**不构成任何执行许可**——远程设备档案不能直接证明当前设备已经通过运行时验证；
2. 执行许可 = L1 允许进入授权流程（FR-005）∧ 用户明示授权 ∧ L2 runtimeVerification 通过 ∧ 归墟 grant 签发（`PrivilegeClient`/`HostGrantGate` 链路）——四者缺一不可；
3. L2 失败时无论 L1 状态多高，一律收敛到 `VERIFICATION_FAILED`，绝不进入 AUTHORIZED。

### 3.6 状态来源与合成（N5）

**状态来源**：

| 状态 | 来源 | 产出者 |
|---|---|---|
| `VERIFIED` / `THEORETICAL` / `UNSUPPORTED` | 服务端档案声明（`DC-027` §3，L1 基准状态） | 档案（过 `parseAndValidate` 后） |
| `PATCHED` | 客户端按本机补丁级实时判定（`securityPatch` ≥ `patchedAfter`，含当日） | 裁决器 |
| `UNKNOWN` | 默认态：无档案 / 无适用档案 / 裁决级不可判定（FR-004）/ 无唯一最大元（FR-010） | 裁决器 |
| `UNTESTED` | 运行时组合层（见 §3 UNTESTED 行；现行定义路径 = ① 本地无执行记录（THEORETICAL 基准）＋ ② 未注册 `adapterId`（D-8）） | 组合层（P3）——纯裁决器不产出，任何档案不携带 |

**逐档案合成序**（作用域内每条匹配档案独立求值，再按 FR-010 选择；不可判定候选不进入求值，按 S2 参与作用域终判——见合成序后终判句）：

1. 结构匹配（FR-004 三分类：匹配 / 不匹配 / 不可判定）——**不匹配**的档案出局（不进入后续步骤、不参与作用域终判）；**不可判定候选**留存于其 `adapterId` 作用域（FR-010：作用域含匹配档案与不可判定候选），不进入步骤 2～4（无可判定的声明基准）；
2. 声明 `UNSUPPORTED` → 直接 `UNSUPPORTED`（先判；`patchedAfter` 对其无裁决作用，契约禁携，`DC-027` §3 / D-5）；
3. 声明 `VERIFIED` / `THEORETICAL` ∧ `patchedAfter` 在场 ∧ `securityPatch` ≥ `patchedAfter` → `PATCHED`（覆盖基准，N7；`evidence` 双记录：基准状态 + 补丁级事实）；
4. 否则取声明基准（`VERIFIED` / `THEORETICAL`）；
5. 组合层（P3）：步骤 4 产出的 `VERIFIED` / `THEORETICAL` 若其 `adapterId` 未注册 → `UNTESTED` + notes 强制标注「后端未注册（adapterId=X）」（§3 路径②，D-8）；已注册的 `THEORETICAL` 基准若本地无执行记录 → `UNTESTED`（基准状态入 `evidence`，§3 路径①）；**`PATCHED` 与 `UNSUPPORTED` 穿透不被覆盖**（D-8：PATCHED 保持 PATCHED 并同样强制标注；UNSUPPORTED 不受注册表影响）。

**作用域终判（S2，R-5b）**：作用域内存在任一不可判定候选 → 该作用域整体 `UNKNOWN`（FR-004：证据列出全部不可判定档案及其缺失字段；终判优先于偏序选择——无论匹配档案间的选择结果如何）；否则按 FR-010 偏序选择唯一最大元产出 verdict（无唯一最大元 → `UNKNOWN` + 冲突证据）。

**跨状态重叠**（如 THEORETICAL 档案 ⊂ UNSUPPORTED 档案）：维持**窄者胜**（G-8）——窄者承载更特异知识，与 FR-010 偏序一致；两状态均拒高权限，`evidence` 同时列出两档案以保可追溯。

**两条强制句**：

- ① **VERIFIED 不因缺本地执行记录降级**——服务端 VERIFIED 即 L1 档案置信，组合层不得以「本机未执行过」为由改写为 UNTESTED；
- ② **组合后 verdict 是唯一消费形态**——任何消费方（UI / 状态机 / 后端执行入口）不得绕过组合层直接读取裁决器原始输出或档案声明状态。

## 4. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | `CompatibilityStatus` 六状态枚举落 `:core:device` compat 包，状态语义与 §3 表逐条一致。 |
| FR-002 | `CompatProfile` 模型对齐 `DC-027`（profileId / manufacturer / model / 指纹模式 / apiLevel 区间 / kernelBuild 匹配 / securityPatch / adapterId / adapterVersion / status / patchedAfter / verificationDate）；远程档案解析严格 JSON + 前向兼容（`ignoreUnknownKeys`，坏档案 fail-closed 拒整档，对齐 `UPD-001` 纪律）。 |
| FR-003 | 裁决器 `CompatVerdict` 纯函数：`adjudicate(profile: DeviceProfile, records: List<CompatProfile>): Verdict`，输出状态 + 命中规则链（人话证据：哪条规则、哪个字段、什么区间）+ 置信说明；可参数化单测。 |
| FR-004 | 匹配维度逐级收紧（**N3 修订**）：`manufacturer` → `model` **∧** `fingerprintPattern`（两者同设时 **AND**——均须命中，非二选一）→ `apiLevel` 区间（设备 `apiLevel` 在区间外 → **该档案不适用**，不产生 UNSUPPORTED；无适用档案即 UNKNOWN）→ `kernelBuild`（文法见下）→ `securityPatch`（`patchedAfter` 边界，仅影响 PATCHED 判定）。**kernelBuild 匹配文法（R-5c）**：(a) 数值形态 `M.m` / `M.m.p`——与设备 `KernelVersion` **数值段逐段前缀**比较（`6.6` 匹配 `6.6.87`；`6.6.8` **不**匹配 `6.6.87`，按数值段而非字符串前缀）；(b) 完整 release 串——与 `KernelVersion.raw` **精确相等**；(c) 跨形态（数值形态 vs 完整串）v1 **不可比**（登记 v2）；(d) 坏形态 → `E_COMPAT_VALUE` 拒整档（`DC-027` §4）。`fingerprintPattern` 为单字段正则、与指纹后缀完整匹配（语法 `DC-027` §3 / C1）。**null 双语义裁决（档案侧 ≠ 设备侧，禁止混用）**：档案字段 null = 档案作者的**显式通配**（有意不限该维度，`DC-027` §3）；`DeviceProfile` 字段 null = 设备**读数缺失**（不可判，`N-DPR-001`）。匹配规则（**N4″ 修订——写死裁决级读法，R-5b = S2**）：待匹配维度若设备侧读数缺失 → 该档案此维度不命中 → 该档案为**不可判定候选**；**同一 `adapterId` 作用域内（定义见 FR-010）只要存在任一不可判定候选，该作用域整体裁决为 UNKNOWN**（证据列出全部不可判定档案及其缺失字段）——不可判定候选**计入其 `adapterId` 的作用域**（作用域成员资格不以命中为前提，FR-010；§3.6 作用域终判句）——档案级读法（仅该档案作废、其余照常）**不采用**。绝不把设备侧 null 当通配放行，绝不跳过维度继续匹配；仅当档案侧显式通配（档案 null）时该维度免匹配。**可用性代价（明知）**：设备 `kernelVersion` = null（无特权通道）∧ 作用域内存在带 `kernelBuild` 的档案 → 该后端恒 UNKNOWN（常态场景）；混合档案（同作用域带 / 不带 `kernelBuild`）时整个后端受阻断（`QA-015` C-009）。 |
| FR-005 | **UNKNOWN 拒绝高权限**：裁决器提供 `allowsHighPrivilege(verdict)` 判定，**仅 VERIFIED 可为 true**；THEORETICAL / UNTESTED / PATCHED / UNSUPPORTED / UNKNOWN 一律 false——THEORETICAL 只出现在研究展示层（`RM-007` 登记态），**不得获得实际执行许可**。`allowsHighPrivilege` 的语义是「允许该后端进入用户授权流程」，**不是任何形式的执行许可**（执行许可四条件见 §3.5）；`N-RTB-001` 后端执行入口必须调用此判定（静态门禁扩展守卫，实施批次落）。**资格来源门（N9，G-1 = E1）**：`allowsHighPrivilege(verdict) = (status == VERIFIED) && dataSource.isEligible`，**仅 `REMOTE_CURRENT`（本会话验签接收）具资格**；**status 不改**（不降级为 UNTESTED——§3.6 强制句①），只限资格；无资格的 VERIFIED 照常展示 + UI 标注来源层 / revision / 原因；**Track A（`ROOT_SU`）不设例外**（G-7，统一规则无特判）。**E1 残余风险（明知）**：单会话竞态窗口——获取（或本会话最后成功拉取）至授权流程开始之间服务端撤销 / 纠正不可见；会话时长无规格上限、「会话」待 P5 定义（G-11，§4.1）；`generatedAt` 不作信任依据；无 TTL / 签名时间 / 撤销纪元；裁决实时计算 ≠ 档案数据实时刷新——**E1 收窄暴露面，不消除竞态**。**可用性代价**：离线 / 受限网络无法进入高权限流程（含 `ROOT_SU`）。 |
| FR-006 | 本地兜底：内置最小档案集（随 APK 分发的只读 JSON，同 `DC-027` schema）+ 本地适配记录；远程档案拉取失败 / 验签失败 → 用本地兜底档案裁决 + UI 明示数据源与时间，**绝不把拉取失败当成空档案放行**。**读取层级与高水位（N9，D-10 结构）**：读取顺序 `REMOTE_CURRENT → REMOTE_CACHED → LOCAL_BUILTIN → NONE` 逐层降级、**每层过 `parseAndValidate`**；高水位 = max(历史接收远程 `revision`, 内置 `revision`)，持久化只增不减，**只作用于「接收」**（读取层级不构成降级、不改变高水位）；内置 `revision` > 缓存 → 缓存被取代；**revision 域边界（G-5）**：默认按 schema 域隔离——`abyss-compat-v1` 与 v2 各自维护高水位，跨域不比较（`DC-027` §5）。**内置档案事故（G-4）**：内置档案损坏 / `minApp` 超标（= 打包事故）→ **拒绝该份档案**（该来源全 UNKNOWN、`dataSource = NONE`、诊断落账）、**App 正常启动**——拒档案不拒 App。 |
| FR-007 | 远程档案链（P5）：`SignedHttpTransport` 验签拉取（minisign detached，密钥沿用 `ChannelSignatureVerifier.TRUSTED_KEYS` 体系）+ 本地缓存 + 配置版本防降级（档案 `revision` 单调，低于本地即拒）。**minApp 高于宿主版本（D-7）**：**拒收该远程档案** → 按 FR-006 读取层级降级 + 升级提示（`E_COMPAT_HOST_TOO_OLD`）+ 拒绝事件落 `DiagnosticsLog`（宿主版本 / revision / 来源 / 原因）；不崩溃；解析层只验形态（纯 JVM 无宿主版本事实，比较与事件发射点在装配层，`DC-027` §2）。 |
| FR-008 | 适配记录 `AdaptationRecord`（本地追加式）：设备指纹摘要 + adapterId + 时间 + 结果状态 + 会话引用；**不含用户身份信息**，仅本地留存供审计与 UNTESTED→VERIFIED 状态推进。**释义（N6）**：「UNTESTED→VERIFIED 状态推进」指本地执行记录作为 `QA-015` 真机证据的**候选来源**——经维护者复核、证据回填后，由服务端档案携带 VERIFIED 下发（`QA-015` §3 VERIFIED 授予规则不变）；**客户端不得凭本地记录自行升级任何档案状态**，本地记录不进入 `allowsHighPrivilege`。**查询接口与摘要函数（0.4，P3）**：`AdaptationRecordQuery.hasRecord(deviceDigest: String, adapterId: String): Boolean` 为组合层路径①唯一消费面（§3.6 步骤 5）；`deviceDigest = SHA-256(manufacturer|model|fingerprint) 十六进制前 16 位`（本地留存的最小充分区分，无用户身份信息、不上传）；记录写入点随后端会话执行落地（P4，`N-RTB-001` FR-012 会话生命周期内）。 |
| FR-009 | 裁决结果展示：状态徽章 + 证据链展开（命中规则逐条）+ 数据源标注（远程档案版本 / 本地兜底 / 检测时间）；THEORETICAL 必须显式标「理论适配，未实测」。 |
| FR-010 | **多档案选择（N2，R-5a）**：裁决以**同一 `adapterId` 作用域**为单位（作用域 = 档案集内 `adapterId` 相同的**候选档案，含匹配档案与不可判定候选（FR-004）**——不可判定候选参与作用域判定（S2 阻断，§3.6 作用域终判句）但**不参与偏序选择**（无匹配结果、无可比性）；不匹配档案不属于任何作用域；跨作用域不比较，各自产出 verdict）。作用域内多条**匹配**档案命中时按**偏序包含**选最大元：P ⊐ Q（维度覆盖 ∧ 共同维度区域不宽 ∧ 至少一处严格）；**唯一最大元胜出**；无唯一最大元 → **UNKNOWN + 冲突证据**（profileId 全列）。**遍历顺序无关**（集合谓词；禁 `first` / `maxBy`；证据按 profileId 字典序仅为呈现序）。维度可比性：`apiLevel` 区间整数包含（null 端点 = 无界）、`kernelBuild` 数值段精度前缀、`patchedAfter` 值不可比（不收窄匹配集）、`model` 值不可比（仅在场性）、`fingerprintPattern` 值 v1 不可比（前缀包含登记 v2）、`manufacturer` 恒在场不参与。 |

### 4.1 来源模型、会话边界与门禁（N9）

**三层来源模型及 NONE 状态**（`DataSource`，§5 既有字段的细化，无新契约字段；三层 = 同一 schema 的来源区分）：

| 来源层 | 含义 | 资格（E1） |
|---|---|---|
| `REMOTE_CURRENT` | 本会话验签接收 | **具资格** |
| `REMOTE_CACHED` | 曾合法接收，跨会话后 CURRENT 降为此层 | 不具资格（UI 标注来源层 / revision / 原因） |
| `LOCAL_BUILTIN` | 随 APK 内置 | 不具资格 |
| `NONE` | 三层皆不可用（含内置事故 G-4） | 不具资格 |

- **会话边界（G-11，留 P5）**：CURRENT / CACHED 的「会话」定义以 **P5 会话定义为唯一基准**（最小候选 = 进程生命周期，**不定案**）；**定义生效前，装配层不得把跨进程（上次进程遗留）的档案标为 `REMOTE_CURRENT`**——防 E1 静默滑向 E2。
- **门禁（G-6）**：资格门当前**无既有静态门禁**；强制力依赖 P2-B / P4 静态门禁扩展守卫（随实施批次落，本批仅定义语义）。

## 5. 契约与接口（聚合视图）

```kotlin
// :core:device compat —— 纯 JVM
enum class CompatibilityStatus { VERIFIED, THEORETICAL, UNTESTED, PATCHED, UNSUPPORTED, UNKNOWN }

data class CompatVerdict(
    val status: CompatibilityStatus,      // L1 档案置信（§3.5），永远不是执行许可
    val matchedProfileId: String?,        // null = 无档案匹配 / 冲突 UNKNOWN
    val evidence: List<MatchEvidence>,    // 命中规则链（人话）；PATCHED 覆盖时双记录基准 + 补丁事实
    val dataSource: DataSource,           // RemoteCurrent(revision) / RemoteCached(revision) / LocalBuiltin(revision) / None（§4.1）
    val adjudicatedAtEpochMs: Long,
) {
    // 仅「VERIFIED ∧ 来源具资格（REMOTE_CURRENT）」允许进入授权流程（≠ 执行许可，执行须 runtimeVerification + 用户授权 + grant）
    fun allowsHighPrivilege(): Boolean = status == VERIFIED && dataSource.isEligible
}

sealed interface DataSource {                   // §4.1 三层来源模型及 NONE；无新契约字段（DC-027 不变）
    val revision: Int?
    val isEligible: Boolean get() = this is RemoteCurrent   // E1：仅本会话验签接收具资格
    data class RemoteCurrent(override val revision: Int) : DataSource
    data class RemoteCached(override val revision: Int) : DataSource
    data class LocalBuiltin(override val revision: Int) : DataSource
    data object None : DataSource { override val revision: Int? get() = null }
}

object CompatAdjudicator {
    fun adjudicate(profile: DeviceProfile, records: List<CompatProfile>): CompatVerdict   // 输出域不含 UNTESTED（§3.6）；多档案按 FR-010 偏序选择
}
```

## 6. 验收标准（摘录，全量见 `QA-015` C 组）

| 编号 | 验收条件 |
|---|---|
| AC-001 | 裁决器单测全绿：六状态全矩阵（`QA-015` C-001a：含 PATCHED 覆盖与补丁级判定、裁决级不可判定 UNKNOWN、偏序选择与冲突、指纹语法）+ 坏档案拒整档（C-001b）≥ 20 例。 |
| AC-002 | 无档案设备（未知机型）→ UNKNOWN → 高权限入口拒绝 + 人话原因；UI 无「强制尝试」入口。 |
| AC-003 | 远程档案验签失败 → 本地兜底裁决 + 数据源明示；不崩溃、不放行。 |
| AC-004 | THEORETICAL 展示必含「理论适配，未实测」标注（`QA-015` 截图证据）。 |
| AC-005 | `allowsHighPrivilege` = VERIFIED ∧ `REMOTE_CURRENT`：六状态 × 四来源参数化仅该组合为 true；status 不因来源降级（`QA-015` A-010）。 |

## 7. 风险与诚实边界

- 档案数据时效：安全补丁升级会使 THEORETICAL 变 PATCHED，裁决每次实时计算不缓存结论（只缓存档案数据）；
- 「全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功」三口径在 UI 文案与发布说明中强制区分（`ADR-023` D-7）；
- 服务端 VERIFIED 与客户端 VERIFIED 的主体差异必须展示层可见（谁的实测）；
- **ABI 维度延期（D-3）**：现行契约无 ABI / 架构维度字段，同型号不同 ABI 构建的裁决分歧窗口由 `minApp` + `revision` 强升收窄；后补 ABI 维度需契约 v2（`DC-027` §8）；
- **来源与资格残余风险汇总**：E1 单会话竞态窗口与离线代价（含 Track A `ROOT_SU`，FR-005）、S2 常态 UNKNOWN 与混合档案阻断（FR-004）、资格门当前无静态门禁（§4.1 G-6）——均已明知登记，新鲜度 / 撤销机制与「会话」定义留 P5（G-10 / G-11）。

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-28 | 落库版（P1 文档批次）：六状态 + 逐级匹配 + UNKNOWN 拒绝 + 本地兜底与签名档案双源；编号自拟用的 N-CMP-001 改为 N-DCP-001（撞号，见文首说明）。 |
| 0.2 | 2026-12-28 | P1.1 审计修订：(a) FR-005 与 §5 代码的 THEORETICAL 矛盾修正——`allowsHighPrivilege` 仅 VERIFIED，THEORETICAL 不获执行许可；(b) 新增 §3.5 双层验证模型（profileVerification / runtimeVerification），明确档案置信（含 VERIFIED）不构成执行许可、兼容性验证不替代会话授权与身份验证；(c) FR-004 null 双语义裁决（档案侧=显式通配 / 设备侧=读数缺失不命中）；(d) PATCHED 定义补「≥ 含当日」边界 + OEM 回移植两条例外 + 日期不构成执行依据原则。 |
| 0.3 | 2026-12-29 | P2-A 规格修订批次（签批表 16 项裁决落地，基线 main `bf221fe0`）：(N1) UNTESTED 仅由组合层产出、裁决器输出域不含 UNTESTED；(N2) 新增 FR-010 多档案选择——同一 adapterId 作用域内偏序包含 + 唯一最大元、无则 UNKNOWN + 冲突证据、遍历顺序无关（R-5a）；(N3) FR-004 `model` ∧ `fingerprintPattern` AND 措辞 + apiLevel 区间外「不适用→UNKNOWN」+ kernelBuild 匹配文法（R-5c：数值段逐段前缀 / 完整串精确相等 / 跨形态 v1 不可比 / 坏形态 `E_COMPAT_VALUE`）；(N4″) FR-004 不可判定规则写死裁决级读法（R-5b = S2），档案级读法不采用；(N5) 新增 §3.6 状态来源与合成 + 两条强制句；(N6) FR-008 释义——本地记录仅为真机证据候选来源，客户端不得自升状态；(N7) PATCHED 覆盖 VERIFIED / THEORETICAL 基准 + evidence 双记录（D-1 α-1）；(N8) 注(b) runtimeVerification 语句限为预留语义；(N9) 新增 §4.1 三层来源模型及 NONE 状态、读取层级、高水位、会话边界（G-11）、门禁（G-6）；FR-005 资格来源门 E1（`allowsHighPrivilege = VERIFIED && isEligible`，仅 REMOTE_CURRENT，Track A 不设例外 G-7）；FR-006 高水位只作用于「接收」+ 内置事故拒档案不拒 App（G-4）+ revision 域隔离（G-5）；FR-007 minApp 超标拒收 + 降级 + DiagnosticsLog（D-7）；§3 UNSUPPORTED 行重写为声明式排除、删除「架构不符」（D-3）；D-5 / D-8 合成序与穿透规则入 §3.6；§5 `DataSource` 细化与 `isEligible`；新增 AC-005。**同批独立复审修正（PR #403 五项缺陷，本文件落其中两项：缺陷 1 FR-010 作用域 / 缺陷 2 UNTESTED 路径）**：(a) FR-010 作用域定义补不可判定候选成员资格——作用域含匹配档案与不可判定候选（S2 阻断可生效，§3.6 补作用域终判句；FR-004 补成员资格句）；(b) §3 UNTESTED 恢复「本地无执行记录」合法产生路径（0.2 既有路径，0.3 误删后复审恢复）——路径① 仅适用 THEORETICAL 基准（VERIFIED 强制句①豁免、PATCHED / UNSUPPORTED 穿透），路径② = 未注册 `adapterId`（D-8），§3.6 状态来源表与合成序步骤 5 同步；(c) §3 路径② 补 UNSUPPORTED 穿透显式表述（与 §3.6 步骤 5 对称，语义不变——复审低严重性观察顺手修正）。 |
| 0.6 | 2026-12-29 | P5 实施批次（任务书《P4 → P5 总授权》= DL-015；基线 main `49fb2fe7`）：(a) **G-11 会话边界定案**：「会话」= **进程生命周期**（最小候选转正——`REMOTE_CURRENT` 只在本进程内成立，进程重启后缓存按 FR-006 读取层级降级为 `REMOTE_CACHED`；装配层 `CompatArchiveChain` 内存态即会话态，无跨进程标记面）；(b) FR-006/007 客户端链落地（`CompatArchiveChain`：拉取→验签→矩阵+防回滚→minApp→接收；读取层级四层逐降、每层过 `parseAndValidate`、高水位只增不减、G-4 拒档案不拒 App）——DC-027 0.4 同批定稿实现细节；(c) FR-008 集成：组合层 `records` / `dataSource` 提供方桥接档案链快照（同源事实——组合层 verdict 的 dataSource 与链路来源层同拍）；链状态变化即重算组合层 verdict（扇出模式对齐 ADR-020 D-4）；(d) FR-006 UI 明示落地：兼容性分区展示来源层 / revision / 生成时间 / 降级原因（直译链快照零推断）。**P5 后运行时语义**：发布仓当前无档案资产——链如实降级内置空档案集（`LOCAL_BUILTIN`、全 UNKNOWN），组合层与 P4 资格门行为与 P5 落地前一致（诚实态非缺陷）。 |
| 0.4 | 2026-12-29 | P3 准备批次（基线 main `787c6bfe`，负责人 P3 授权任务书）：(a) §3 UNTESTED 行兑现 0.3 承诺——「本地执行记录的产生与消费随 P3 组合层定义并修订本行」定稿：产生 = 后端会话执行（P4 写入点；P3 落模型 + 存储/查询面，空库起步）；消费 = 组合层路径①唯一消费点，查询键 =（设备指纹摘要, adapterId）；(b) FR-008 补查询接口 `AdaptationRecordQuery.hasRecord(deviceDigest, adapterId)` 与摘要函数定义（SHA-256 前 16 位，无身份信息不上传）+ 写入点归属（P4，N-RTB-001 FR-012 会话内）；(c) 承载形态行补 compose 子包（P3 组合层）。语义零变更（0.3 已定路径①/②矩阵不变，本版只把「留待定义」处落为定稿）。 |
| 0.5 | 2026-12-29 | P2-B 集成批次（基线 main `349c7419`，负责人 P2-B 授权任务书）：组合层输出协议补强——UNKNOWN 各路径（无匹配 / S2 / 冲突）透传时携带 `SCOPE_ADAPTER` 归属标注（`MatchEvidence(rule=SCOPE_ADAPTER, field=adapterId, detail=作用域 id)`）：多作用域输出按 adapterId 解析归属（`N-RTB-001` FR-014 前置段消费面）；无档案全局态（`records` 空 → 单条 `NO_PROFILE`）不属任何作用域、无标注。状态语义零变更（六状态与路径①/②矩阵不变；既有断言均按 `any` 语义兼容）。 |
