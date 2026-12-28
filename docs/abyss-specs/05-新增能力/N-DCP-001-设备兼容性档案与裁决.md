# N-DCP-001 · 设备兼容性档案与裁决

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 权限引擎）  
> 状态：**已登记 · 待实施（P2 起分批落地）** ｜ 优先级：**P1** ｜ 里程碑：**M6** ｜ 承载形态：**`:core:device` 纯 JVM 裁决内核 + 远程签名档案（`DC-027`）** ｜ 基线：**v0.12.157 / versionCode 326（main 1e181ce7）** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-DCP-001` |
| 所属域 | 新增能力 · 权限引擎（Abyss Privilege Engine） |
| 承载形态 | `:core:device` 内 compat 子包（模型 + 裁决器，纯 JVM）+ 远程档案客户端（P5，复用 `core:update` 验签通道） |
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
| `VERIFIED` | 本机环境实测通过且有证据留存 | 仅 `QA-015` 真机证据回填后授予；远程档案不得携带客户端未验证的 VERIFIED 声明（服务端 VERIFIED 表示「该项目维护者实测过」且客户端展示须注明验证主体） |
| `THEORETICAL` | 技术路线公开可查、漏洞机理确认，但本型号未实测 | 漏洞披露 + 路线适用条件匹配（如内核版本区间命中） |
| `UNTESTED` | 有适配档案但从未执行过（新档案 / 新设备组合） | 档案存在且匹配、本地无执行记录 |
| `PATCHED` | 设备已修补对应漏洞（如安全补丁 ≥ 该路线修复补丁级） | `securityPatch` ≥ 档案 `patchedAfter` 判定 |
| `UNSUPPORTED` | 明确不支持（架构不符 / 版本区间外 / 官方声明） | 档案规则命中排除项 |
| `UNKNOWN` | 无档案 / 匹配不出 / 数据不完整 | **默认态；高权限操作一律拒绝** |

## 4. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | `CompatibilityStatus` 六状态枚举落 `:core:device` compat 包，状态语义与 §3 表逐条一致。 |
| FR-002 | `CompatProfile` 模型对齐 `DC-027`（profileId / manufacturer / model / 指纹模式 / apiLevel 区间 / kernelBuild 匹配 / securityPatch / adapterId / adapterVersion / status / patchedAfter / verificationDate）；远程档案解析严格 JSON + 前向兼容（`ignoreUnknownKeys`，坏档案 fail-closed 拒整档，对齐 `UPD-001` 纪律）。 |
| FR-003 | 裁决器 `CompatVerdict` 纯函数：`adjudicate(profile: DeviceProfile, records: List<CompatProfile>): Verdict`，输出状态 + 命中规则链（人话证据：哪条规则、哪个字段、什么区间）+ 置信说明；可参数化单测。 |
| FR-004 | 匹配维度逐级收紧：`manufacturer` → `model`（或指纹模式）→ `apiLevel` 区间 → `kernelVersion`（major.minor 或完整 release 串按档案精度）→ `securityPatch`；任一维度数据缺失（null）该档案按 UNKNOWN 处理，**不得跳过维度继续匹配**。 |
| FR-005 | **UNKNOWN 拒绝高权限**：裁决器提供 `allowsHighPrivilege(verdict)` 判定，仅 VERIFIED / THEORETICAL（研究展示层）可为 true；UNKNOWN / UNTESTED 一律 false。`N-RTB-001` 后端执行入口必须调用此判定（静态门禁扩展守卫，实施批次落）。 |
| FR-006 | 本地兜底：内置最小档案集（随 APK 分发的只读 JSON，同 `DC-027` schema）+ 本地适配记录；远程档案拉取失败 / 验签失败 → 用本地兜底档案裁决 + UI 明示数据源与时间，**绝不把拉取失败当成空档案放行**。 |
| FR-007 | 远程档案链（P5）：`SignedHttpTransport` 验签拉取（minisign detached，密钥沿用 `ChannelSignatureVerifier.TRUSTED_KEYS` 体系）+ 本地缓存 + 配置版本防降级（档案 `revision` 单调，低于本地即拒）。 |
| FR-008 | 适配记录 `AdaptationRecord`（本地追加式）：设备指纹摘要 + adapterId + 时间 + 结果状态 + 会话引用；**不含用户身份信息**，仅本地留存供审计与 UNTESTED→VERIFIED 状态推进。 |
| FR-009 | 裁决结果展示：状态徽章 + 证据链展开（命中规则逐条）+ 数据源标注（远程档案版本 / 本地兜底 / 检测时间）；THEORETICAL 必须显式标「理论适配，未实测」。 |

## 5. 契约与接口（聚合视图）

```kotlin
// :core:device compat —— 纯 JVM
enum class CompatibilityStatus { VERIFIED, THEORETICAL, UNTESTED, PATCHED, UNSUPPORTED, UNKNOWN }

data class CompatVerdict(
    val status: CompatibilityStatus,
    val matchedProfileId: String?,        // null = 无档案匹配
    val evidence: List<MatchEvidence>,    // 命中规则链（人话）
    val dataSource: DataSource,           // REMOTE(revision) / LOCAL_BUILTIN / NONE
    val adjudicatedAtEpochMs: Long,
) {
    fun allowsHighPrivilege(): Boolean = status == VERIFIED
}

object CompatAdjudicator {
    fun adjudicate(profile: DeviceProfile, records: List<CompatProfile>): CompatVerdict
}
```

## 6. 验收标准（摘录，全量见 `QA-015` C 组）

| 编号 | 验收条件 |
|---|---|
| AC-001 | 裁决器单测全绿：六状态全矩阵（含 PATCHED 补丁级判定、维度缺失 UNKNOWN、坏档案拒绝）≥ 20 例。 |
| AC-002 | 无档案设备（未知机型）→ UNKNOWN → 高权限入口拒绝 + 人话原因；UI 无「强制尝试」入口。 |
| AC-003 | 远程档案验签失败 → 本地兜底裁决 + 数据源明示；不崩溃、不放行。 |
| AC-004 | THEORETICAL 展示必含「理论适配，未实测」标注（`QA-015` 截图证据）。 |

## 7. 风险与诚实边界

- 档案数据时效：安全补丁升级会使 THEORETICAL 变 PATCHED，裁决每次实时计算不缓存结论（只缓存档案数据）；
- 「全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功」三口径在 UI 文案与发布说明中强制区分（`ADR-023` D-7）；
- 服务端 VERIFIED 与客户端 VERIFIED 的主体差异必须展示层可见（谁的实测）。

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-28 | 落库版（P1 文档批次）：六状态 + 逐级匹配 + UNKNOWN 拒绝 + 本地兜底与签名档案双源；编号自拟用的 N-CMP-001 改为 N-DCP-001（撞号，见文首说明）。 |
