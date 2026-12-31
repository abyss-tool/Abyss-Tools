# DC-027 · 设备兼容性档案契约（abyss-compat-v1）

> 深渊工具 Abyss Tools · 软件规格说明书（数据契约）  
> 状态：**已登记 · 实施中（P5 客户端链已落地，服务端档案资产待发布）** ｜ 优先级：**P1** ｜ 里程碑：**M6** ｜ 承载形态：**远程签名 JSON 清单 + 本地兜底档案（同 schema）** ｜ 基线：**v0.12.170 / versionCode 339（main 49fb2fe7；P5 批次分支）** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `DC-027` |
| 所属域 | 数据契约 |
| 承载形态 | `abyss-compat-v1` JSON 清单（服务端发布 + `.minisig` detached 签名；客户端经 `SignedHttpTransport` 验签拉取；本地兜底档案随 APK 分发同 schema） |
| 当前状态 | 已登记 · 待实施（P1 文档批次；P5 客户端模型 + 夹具 + 服务端仓） |
| 优先级 / 里程碑 | P1 / M6 |
| 标签 | 纯数据 · 零命令 · minisign · 防降级 · fail-closed · 前向兼容 |
| 关联规格 | `N-DCP-001`（裁决消费方）、`ADR-023`（D-3/G 关与纯数据红线）、`QA-015`；对齐 `UPD-001`（清单纪律）、`N-SEC-001`（detached 签名）、`ADR-007`（fail-closed）、`DC-026`（前向兼容先例） |

## 1. 红线（本契约的存在理由）

**下发物 = 纯声明式数据，永远不是可执行指令。**

- 契约字段白名单封闭：字段集合只描述「设备是什么 / 哪个后端 / 什么置信状态」，**没有任何字段能承载命令、脚本、URL 指令、二进制引用或可执行内容**；
- 客户端执行面全部在本地代码的静态白名单动作内（`N-RTB-001` FR-004）；远程档案即使被篡改（理论上验签已拒），其数据形态也**无法**驱动任意执行；
- 与月虹「服务器下发提权文件与提权命令」模式划清界限（用户 Spec PART 6 明文 + `ADR-023` §3 否决项）。

## 2. 顶层字段

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `schema` | string | 精确 `abyss-compat-v1`，不符即拒（`E_COMPAT_SCHEMA`） |
| `revision` | int | 档案版本号，严格单调；低于本地缓存即拒（`E_COMPAT_DOWNGRADE`，防降级） |
| `generatedAt` | string | ISO-8601；服务端生成时间（展示用，不作信任依据） |
| `minApp` | string | 最低宿主版本（SemVer，形态坏 → `E_COMPAT_VERSION`）；高于当前宿主版本 → **拒收该远程档案**：按读取层级降级（`N-DCP-001` FR-006）+ 升级提示（`E_COMPAT_HOST_TOO_OLD`）+ 拒绝事件落 `DiagnosticsLog`（宿主版本 / revision / 来源 / 原因），不崩溃（**C6**，D-7）；解析层只验形态，比较在装配层（纯 JVM 无宿主版本事实） |
| `profiles` | array | 档案数组；空数组合法（= 无已知档案，全部设备 UNKNOWN），但 `profiles` 键缺失即拒 |

## 3. 档案条目字段（`profiles[]`）

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `profileId` | string | `^[a-z0-9-]+$` 唯一；重复即拒整档清单 |
| `manufacturer` | string | 精确匹配 `DeviceProfile.manufacturer`（大小写归一）；非空（空 → `E_COMPAT_VALUE`） |
| `model` | string? | 精确型号（如 `V2284A`）；null = 品牌级通配 |
| `fingerprintPattern` | string? | **单字段语法（C1）**：正则表达式，仅作用于单一设备字段 `Build.FINGERPRINT`（v1 不支持多字段 / 复合语法，登记 v2）；匹配 = 须与指纹的**后缀**完整匹配（匹配区间以指纹末尾结束）；非法正则 → `E_COMPAT_VALUE` 拒整档；null = 不按指纹匹配；与 `model` 同设时 AND（`N-DCP-001` FR-004） |
| `apiLevelMin` / `apiLevelMax` | int? | API 区间；null = 不限；`min > max` 或非正 → `E_COMPAT_VALUE` |
| `kernelBuild` | string? | 内核匹配文法（**C3′**，R-5c）：(a) 数值形态 `M.m` / `M.m.p`——与设备 `KernelVersion` **数值段逐段前缀**比较（`6.6` 匹配 `6.6.87`；**`6.6.8` 不匹配 `6.6.87`**，按数值段而非字符串前缀）；(b) 完整 release 串——与 `KernelVersion.raw` **精确相等**；(c) 跨形态（数值形态 vs 完整串）v1 **不可比**（登记 v2）；(d) 坏形态 → `E_COMPAT_VALUE` 拒整档（`N-DCP-001` FR-004） |
| `patchedAfter` | string? | 该路线漏洞的修复起始补丁级（`YYYY-MM-DD`，对齐 Google 安全公告口径）；设备补丁级 **≥（含当日）** 此值 → PATCHED 判定输入（`N-DCP-001` §3，含 OEM 回移植例外的推断边界）；null = 无补丁级边界信息（该维度免判定）；**`UNSUPPORTED` 条目禁止携带本字段**（携带 → `E_COMPAT_VALUE`，**C5** / D-5：UNSUPPORTED 在合成序先判，该字段对其无裁决作用） |
| `adapterId` | string | 对应 `BackendMetadata.id`（`N-RTB-001`）；未注册 id → **仅 VERIFIED / THEORETICAL 基准**的档案作 UNTESTED 处理并 notes 标注；**PATCHED 穿透**（保持 PATCHED）+ **强制**标注「后端未注册（adapterId=X）」（**C2**，D-8：契约行为修订，收窄原「该档案 UNTESTED 处理」字面——PATCHED 与 UNTESTED 的 `allowsHighPrivilege` 同为 false，无授权差异，穿透保留设备相关补丁级事实）。**注册命名空间（P11-A 0.6 增补，`N-RTB-001` 0.6 §3.1 四轨道对应）**：`root-su`（现役，EXISTING_ROOT）/ `shizuku-shell`（SHELL_CHANNEL）/ `dhizuku`、`device-admin`（POLICY_DELEGATION）/ `nexus-daemon`（登记视图）/ `adb-wireless-local`（SHELL_CHANNEL 占位，OPEN-2 未授权零可执行）。轨道与档案轴关系（`P11_产品级死锁解决方案.md` §1.2 分层裁定）：root 写操作 `archiveGate=REQUIRED`（本契约档案轴全语义）；shell / policy 轨操作默认 N_A（不经资格门），**但档案 UNSUPPORTED 声明式排除对全部轨道仍生效**——档案对任何轨道声明 UNSUPPORTED → 该后端该作用域拒绝（分层只针对「资格来源要求」，不针对「排除」）。 |
| `adapterVersion` | string | SemVer；展示与审计用 |
| `compatibilityStatus` | enum | 服务端声明的基准状态（**L1 档案置信，见 `N-DCP-001` §3.5 双层验证模型**）：`VERIFIED`（维护者在他机实测的 profileVerification 记录；展示须注明验证主体与实测日期；**不证明当前设备已通过运行时验证，不构成执行许可**）/ `THEORETICAL` / `UNSUPPORTED`；**禁止**携带 `UNTESTED`（客户端运行时自有状态）/ `PATCHED`（客户端按补丁级实时判定）/ `UNKNOWN`（默认态不可下发） |
| `verificationDate` | string? | VERIFIED 条目的实测日期 |
| `notes` | string? | 人话说明（≤ 200 字符，超长 → `E_COMPAT_VALUE`）；纯展示，不参与判定 |

**null 语义对照（档案侧 ≠ 设备侧，实现与评审均须区分）**：本契约档案字段的 null（`model` / `fingerprintPattern` / `apiLevelMin`/`apiLevelMax` / `kernelBuild` / `patchedAfter`）= 档案作者的**显式通配**（有意不限该维度）；而 `DeviceProfile`（`N-DPR-001`）设备字段的 null = **读数缺失**（不可判）。匹配器规则见 `N-DCP-001` FR-004：设备侧缺失 → 该档案不可判定 → **作用域整体 UNKNOWN（裁决级，R-5b = S2）**，绝不把设备侧 null 当通配。

未知字段（contract 前向兼容语境）：客户端 `ignoreUnknownKeys`（`DC-026` §5 同款）；已知字段值域违规 → `E_COMPAT_VALUE` 拒整档清单（fail-closed，绝不跳过坏条目继续）。

## 4. fail-closed 校验矩阵（客户端 `parseAndValidate`）

| 坏输入 | 错误码 |
| --- | --- |
| schema 不符 / 结构坏 JSON / `profiles` 缺失 | `E_COMPAT_SCHEMA` |
| `revision` 非正数 / 低于本地缓存 | `E_COMPAT_DOWNGRADE` |
| `profileId` 重复 / 形态违规 | `E_COMPAT_PROFILE_ID` |
| 枚举越界（`compatibilityStatus` 含禁止值） | `E_COMPAT_ENUM` |
| 日期形态违规（`patchedAfter` / `verificationDate`） | `E_COMPAT_DATE` |
| 版本形态违规（`minApp` / `adapterVersion`） | `E_COMPAT_VERSION` |
| 已知字段值域违规（**C4 补全**）：`manufacturer` 空 / `notes` > 200 字符 / `apiLevelMin` > `apiLevelMax` 或非正 / `kernelBuild` 坏形态 / `fingerprintPattern` 非法正则 / `UNSUPPORTED` 条目携带 `patchedAfter` / 其他已知字段不满足本契约值域 | `E_COMPAT_VALUE` |
| 验签失败（minisign） | `SignatureVerificationException`（既有通道语义，拒收） |

**矩阵闭合原则（C4）**：§2 / §3 每条字段规则的「即拒」出口必须在矩阵中有且仅有一个错误码；任何已知字段的值域违规一律拒整档，不得部分采纳。**适用范围**：本矩阵约束 `parseAndValidate` 层；装配层拒收事件码（`minApp` 高于宿主版本的 `E_COMPAT_HOST_TOO_OLD`，§2 / `N-DCP-001` FR-007）不在本矩阵内，其触发与落账由装配层定义（P5）。

## 5. 传输、签名与防降级

- **拉取**：`SignedHttpTransport` 自动拉同名 `.minisig` 先验签再返回（同源成对 + 换源重试防 CDN 错配，既有机制零改动复用）；URL 走 `AbyssChannels` 渠道常量 + `FetchHostPolicy` 白名单（pr_guard R2 禁硬编码）；
- **签名**：minisign / Ed25519 detached（密钥体系沿用 `ChannelSignatureVerifier.TRUSTED_KEYS` 与 `N-SEC-003` 轮换路径）；**不改 minisign 事实源**（`tools/minisign_py.py` 为 7 仓同构事实源，`sync_copy_gate` 台账纪律）；
- **防降级**：`revision` 单调（服务端发布纪律）+ 客户端缓存比对（双重）；**revision 域边界（C7，G-5）**：高水位比较的跨域前提（v1 与 v2、换发布链、密钥轮换）未经契约保证——**默认按 schema 域隔离**：`abyss-compat-v1` 与 v2 各自维护高水位，跨域不比较；采单域假设须负责人另行批准，不得引入未批准的跨域比较；
- **服务端落点**（P5 裁决，`ADR-023` Q-30）：新仓 `abyss-compat-profiles`（推荐，历史版本走 GitHub Releases 模式）或挂发布仓 `Abyss-Tools-Release`；服务端工具复用 `sign_manifests.py`（回读自验）。

## 6. 本地兜底档案

随 APK 分发的只读 JSON（同 schema，`revision` 固定为发布时值）；远程不可用 / 验签失败时裁决降级到本地兜底 + UI 明示数据源与时间（`N-DCP-001` FR-006）；本地兜底**同样过 `parseAndValidate`**（坏内置档案 = 打包事故，启动即拒并报诊断）。**内置档案事故（G-4）**：内置档案损坏 / `minApp` 超标 → **拒绝该份档案**（该来源全 UNKNOWN、`dataSource = NONE`、诊断落账）、**App 正常启动**——拒档案不拒 App（打包事故不放大为启动事故）；读取层级与高水位规则见 `N-DCP-001` §4.1 / FR-006。

## 7. 测试夹具（通道契约镜像）

`core/device/src/test/resources/compat/`：合法清单（多品牌多状态）+ 逐类坏输入（§4 矩阵全覆盖，含 C4 补全的 `E_COMPAT_VALUE` 各类）+ 降级场景 + 前向兼容（新增未知字段不拒）+ 裁决器用例夹具（`QA-015` C-001a / C-006 / C-008 / C-009）；`validate_manifests.py` 校验面扩展（P5 实施批随 local_gate 步号登记）。

## 8. 版本演进

契约只增不减：破坏性变更新开 `abyss-compat-v2`（新 schema 字符串 + 新拉取点），旧客户端继续读 v1（`DC-026` §5 同款纪律）。

### 8.1 abyss-compat-v2（0.5 落地，P10-B）

- `schema` 合法值新增 `abyss-compat-v2`；v2 条目在 v1 字段之上新增三个**可选**维度（null = 显式通配）：

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `socFamily` | string? | `SocFamily` 枚举名（`UNKNOWN` 禁携）——同型号不同 SoC 变体区分 |
| `gpuFamily` | string? | `GpuFamily` 枚举名（`UNKNOWN` 禁携） |
| `androidRelease` | string? | `\d+(\.\d+)?`；与设备 `Build.VERSION.RELEASE` 按档案给定的段数做前缀相等（`14` 命中 `14.1.2`，`14.1` 命中 `14.1.2`） |

- **v1 清单禁携 v2 字段**（`E_COMPAT_SCHEMA`）——schema 字符串即契约版本，不得混用；未知字段仍前向兼容忽略。
- **域校验**：档案链按自身 schema 域校验拉取到的清单（`expectedSchema`），跨域清单拒收——v1 链绝不以 v2 清单抬高 v1 高水位。
- **裁决（fail-closed）**：v2 维度受约束而设备侧对应读数缺失或可信度 < MEDIUM → 该档案不可判定（作用域 UNKNOWN，证据 `S2_INDETERMINATE`）；读数可信且不等 → 出局。偏序选择中 v2 维度按在场性可比（单方在场 = 更窄；双方在场且同值 = 该维度不提供严格性）。
- **可信度前提（已知限制，如实登记）**：P9 识别内核当前把 GPU 家族一律标为 `LOW`（单线索推断）、SoC 家族单线索时亦为 `LOW`——因此约束 `gpuFamily` 的档案对现有客户端恒为不可判定，约束 `socFamily` 的档案只在多线索一致（`MEDIUM`）时参与匹配。提升 GPU 家族可信度属 P9 / P13 识别规则范围，不在本契约内放宽（不降低 MEDIUM 门槛）。`androidRelease` 偏序按段数前缀可比（`14.1` 严于 `14`）。
- **高水位 / 缓存按域隔离**（§5 C7 落地）：`CompatArchiveStore` 新增带 schema 参数的读写面；v1 沿用 `compat-v1.*` 既有文件名（兼容已安装版本），v2 落 `compat-abyss-compat-v2.*`。
- 生产资产：当前仍无 v1 / v2 生产档案资产（诚实边界不变）；夹具 `valid-v2.json` / `v2-fields-in-v1.json` / `bad-v2-enum.json` 为契约镜像。

## 9. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-28 | 落库版（P1 文档批次）：纯数据红线 + 档案字段 + fail-closed 矩阵 + 验签防降级复用既有通道。 |
| 0.2 | 2026-12-28 | P1.1 审计修订：(a) 补丁级字段名统一为 `patchedAfter`（原 `securityPatchMax` 与 `N-DCP-001` 用名分裂），比较方向定稿「≥ 含当日」；(b) `compatibilityStatus` VERIFIED 语义补注（L1 档案置信，不证明当前设备运行时验证、不构成执行许可，对齐 `N-DCP-001` §3.5）；(c) 新增 null 语义对照（档案侧=显式通配 / 设备侧=读数缺失）；(d) 「未知字段」措辞与前向兼容语境绑定，与六状态 UNKNOWN 隔离。 |
| 0.4 | 2026-12-29 | P5 实施批次（任务书《P4 → P5 总授权》= DL-015；基线 main `49fb2fe7`）：(a) 客户端信任链落地——`CompatArchiveTrust`（档案域 detached 验签：信任键集可注入、默认生产信任根；**`ChannelSignatureVerifier` 事实源不动**，只消费 `MinisignVerifier` 原语）；(b) 链状态机 `CompatArchiveChain`：拉取字节对 → 验签 → `parseAndValidate` 矩阵 + 防回滚（高水位只增不减、拒收不抬水位）→ `minApp` 比较（E_COMPAT_HOST_TOO_OLD 拒收 + 升级提示人话 + 诊断落账）→ 接收（缓存落盘 + 本会话 `REMOTE_CURRENT`）；读取层级四层逐降、每层过校验；刷新互斥串行化；(c) **G-11 会话边界定案 = 进程生命周期**（`REMOTE_CURRENT` 只在本进程成立；重启降级 `REMOTE_CACHED` 不具资格——N-DCP-001 0.6 同批定稿）；(d) 拉取点裁决落库：发布仓 `Abyss-Tools-Release` main 分支 `compat/compat-v1.json`（`AbyssChannels.COMPAT_ARCHIVE_JSON` 契约常量；`.minisig` 同名后缀）；**诚实边界**：当前无生产档案资产——拉取失败如实降级（内置兜底），绝不伪造「已接收」；(e) 内置兜底 = 随 APK 空档案集（`profiles: []` 合法 = 全 UNKNOWN——不虚构设备兼容事实）；(f) TTL / 撤销列表维持 v1 无（G-10 登记 `abyss-compat-v2`——契约只增不减）；撤销的 v1 等价面 = revision 单调防回滚（旧档案不能重新接纳）；(g) 夹具校验面落地口径：JVM 测试矩阵（`CompatArchiveChainTest` 18 例 + 既有 `CompatManifestParserTest` 矩阵）消费同 schema 夹具——签名面无法静态校验（.minisig 非结构化），`validate_manifests.py` 扩展不引入新步（测试矩阵即校验面）。生产边界：测试密钥仅测试用途（运行时生成）；生产签名密钥与生产档案资产不在 P5 授权内。 |
| 0.3 | 2026-12-29 | P2-A 规格修订批次（签批表裁决落地，基线 main `bf221fe0`；契约类修订须在 P5 契约发布前落库——本版即落库）：(C1) `fingerprintPattern` 单字段正则、须与指纹后缀完整匹配、非法正则拒整档、与 `model` 同设时 AND；(C2) `adapterId` 未注册规则收窄——仅 VERIFIED / THEORETICAL 基准作 UNTESTED，PATCHED 穿透 + 强制标注「后端未注册」（D-8）；(C3′) `kernelBuild` 匹配文法定稿（R-5c：数值段逐段前缀 / 完整串精确相等 / 跨形态 v1 不可比 / 坏形态 `E_COMPAT_VALUE`）；(C4) §4 矩阵补全——新增 `E_COMPAT_VALUE` 行与矩阵闭合原则（manufacturer 空 / notes 超长 / apiLevel 区间倒挂 / kernelBuild 坏形态 / 非法正则 / UNSUPPORTED 携 patchedAfter）；(C5) `UNSUPPORTED` 条目禁携 `patchedAfter`（D-5）；(C6) `minApp` 高于宿主版本 → 拒收该远程档案 + 读取层级降级 + 升级提示 + `DiagnosticsLog`（D-7）；(C7) §5 revision 域边界——默认按 schema 域隔离（G-5）；(G-4) §6 内置档案事故拒档案不拒 App；§3 null 语义对照同步裁决级读法（R-5b = S2）；§7 夹具补裁决器用例。**独立审查补充（2026-12-29）**：§4 矩阵闭合原则补「适用范围」句（装配层事件码 `E_COMPAT_HOST_TOO_OLD` 不在本矩阵内），语义零变更。 |
| 0.5 | 2026-12-31 | P10-B（DL-019）：新增 §8.1 abyss-compat-v2——SoC / GPU 家族 / Android 版本三维度、v1 禁携 v2 字段、档案链域校验、裁决 fail-closed（设备读数 < MEDIUM 即不可判定）、高水位 / 缓存按域隔离落地；夹具三份。 |
| 0.6 | 2026-12-31 | P11-A 规格修订批次（DL-020；基线 main `83b02f64` / v0.12.191）：§3 `adapterId` 字段增补注册命名空间六值（root-su / shizuku-shell / dhizuku / device-admin / nexus-daemon / adb-wireless-local——对应 `N-RTB-001` 0.6 §3.1 四轨道）与轨道-档案轴关系（shell/policy 轨默认 N_A 不经资格门；**UNSUPPORTED 声明式排除全轨仍生效**；root 写操作 REQUIRED 不变）。零字段结构变更、零纯数据红线变更；生产档案资产仍空（诚实边界不变）。 |
