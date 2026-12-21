# N-UPD-005 · 更新模式可选 · 国内镜像可选 · 下载进度条末端小点根治

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 + 缺陷修复方案）
> 状态：**已实现（本 PR 落地 · 通道 delivery 声明自下一版发布生效）** ｜ 优先级：**P0** ｜ 里程碑：**M4（发布窗口）** ｜ 承载形态：**新增能力 + 缺陷修复** ｜ 基线：**v0.12.22 / versionCode 191（实施时通道已发布 v0.12.22 且含 v0.12.21→v0.12.22 直达补丁）** ｜ 编制日期：**2026-12-11**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-UPD-005` |
| 所属域 | 新增能力（更新链）/ 界面缺陷 |
| 承载形态 | 新增能力 + 缺陷修复 |
| 当前状态 | 已实现（P0~P5 落地：本 PR 提交全部代码 / 门禁 / 文档；P6 发布窗口演练随合并后 auto-release 自动发生） |
| 优先级 / 里程碑 | P0 / M4 |
| 组织与基线 | 2026-12-11 对 `github.com/abyss-tool` 组织 21 个仓库全量克隆研究；主仓 HEAD `01d6caa`，`AppInfo.VERSION_NAME=0.12.21`、`VERSION_CODE=190` |
| 关联规格 | `N-UPD-001`（vcdiff 合成）、`N-UPD-003`（可观测）、`N-UPD-004`（差分链 / 实验下线裁决）、`UPD-004`（决策表）、`UPD-005`（下载编排）、`UPD-007`（镜像路由）、`CORE-004`（镜像目录）、`ADR-016`（新域准入）、`ARC-006/ARC-008`（M3 与纯 JVM 纪律）、`UI-001`（文案预算） |
| 标签 | 更新模式 · 补丁 / 整包可选 · 国内镜像 · stop indicator · fail-closed |

---

## 0. 摘要（先读这一段）

用户三条诉求，逐条给出结论与落点：

1. **「下周完整包覆盖更新」改为「补丁更新 / 完整包覆盖更新可选」**——根因不只是客户端没有开关。实测发布仓 `version.json`：`patch = null`，`patches.json` 有 90 条真实 vcdiff 补丁但**没有任何一条边指向 `v0.12.21`**（`latestTag=v0.12.21`，最大 `toTag=v0.12.20`），因此 `UpdateChecker.resolvePatchChain` 的 BFS 必然返回空链，设置页 `chainUsable=false` → 一律 `downloadWholePackage()`。也就是说「下周只发完整包」是**发布侧差分步静默降级 + 客户端无模式偏好**共同造成。方案：客户端新增 `UpdateMode{AUTO,PATCH,FULL}` 与 `UpdatePlan` 决策层（纯 JVM、可单测），设置页三档可选；发布侧新增 `delivery` 声明与 `delivery_mode` 发布开关，`patch` 模式差分成败改为硬门禁，`full` 模式显式跳过差分，杜绝「说好的补丁其实没资产」。
2. **增加可选镜像下载国内镜像**——镜像链本身已接通（`MirroredTransport` 已在 `AbyssApplication` 装配，覆盖更新检查 / 清单 / APK / 补丁下载），但可选项只藏在插件中心默认收起的「下载通道」分区，且目录只有 4 个 ghproxy 系 PREFIX + 1 个 raw HOST_SWAP。方案：设置页更新分区新增同偏好的镜像单选 + 测速（复用 `settings.downloadMirror`，零新依赖），`MirrorCatalog` 经实测准入扩充国内候选；新域一律走 `ADR-016` 的 PR 内置目录准入，**不开放远端动态下发域**，白名单由 `MIRROR_HOSTS` 自动派生、`FetchHostPolicy` 递归还原校验不变。
3. **「下载进度条结尾有个小点」找到问题**——不是状态圆点 `StatusChip`，也不是文案省略号。根因是 M3（Compose BOM 2026.12.00 / material3 1.5.0）**确定态进度条的 stop indicator**：`LinearWavyProgressIndicator(progress=…)` 默认 `stopSize = WavyProgressIndicatorDefaults.LinearTrackStopIndicatorSize`，`LinearProgressIndicator(progress=…)` 默认 `drawStopIndicator` lambda 会在轨道末端画一个小圆点 [citation:2][citation:3]。本仓 `core/designsystem/.../AbyssProgress.kt` 的 `AbyssWavyProgress` / `AbyssLoadingIndicator` 全部使用默认参数，故所有下载类进度条（自更新整包 / 插件补丁 / 插件 APK / Agent / 下载器 / 备份 / 媒体 / 护盾）末端都有该小点。修复：组件内显式 `stopSize = 0.dp` 与 `drawStopIndicator = {}`，一处收口全仓生效，并补静态门禁防回潮。

**不变量**：清单 detached 验签（N-SEC-001）、SHA-256 全资产校验、发布者指纹门禁、`InstallExpectation` 装前期望、fail-closed、`core:update`/`core:common` 纯 JVM、`ignoreUnknownKeys` 前向兼容、UI-001 文案预算，全部不动。

---

## 1. 现状基线（克隆实测，可复核）

### 1.1 仓库矩阵

组织下 21 个仓库已全部克隆到工作区 `/data/workspace/<仓库名>`（清单与角色见附录 A）。主仓**无 `.gitmodules`**，所谓「子仓库」即「双仓库 + 插件仓库群」矩阵，不是 git submodule。

| 仓库 | 角色 | 与本方案关系 |
| --- | --- | --- |
| `Abyss-Tools` | 开发仓（主仓，1257 文件） | 全部客户端改动 + 发布脚本 / CI / 门禁 |
| `Abyss-Tools-Release` | 发布仓 | `version.json` / `patches.json` / `changelog.json` + `.minisig`、清单校验门禁 |
| `Abyss-Plugins` | 插件中心 | `plugins.json` 索引；本方案不改动 |
| `abyss-plugin-{app-builder,virus-guard,linux}` | 3 个活跃引擎级插件仓 | 本方案不改动（补丁通道与宿主更新链独立） |
| 其余 13 归档插件仓 + `abyss-plugin-virtual-machine`（归档）+ `Abyss-Tools-Preview` | 归档 / 预览 | 仅作漂移审计基线，不改动 |

### 1.2 客户端更新链

```
设置页 checkUpdate → UpdateManager.checkForUpdate(AppInfo.version)
  → UpdateChecker.check（SignedHttpTransport 先验签 version.json / patches.json）
  → UpdateCheckResult.Available(manifest, patchApplicable, patch, patchChain)
  → UpdateSectionCard / SelfUpdateUi（按钮文案恒为「下载并安装整包」）
  → downloadAndInstall：chainUsable ? downloadAndSynthesizeChain : downloadWholePackage
  → MirroredTransport（OkHttp .part + Range 续传）→ Digests.verify → installApk(expectation)
```

关键实测：

- `UpdateChecker` 决策表自动裁决「直达补丁 → BFS 全链 → 整包」，**没有用户偏好入参**（`core/update/.../UpdateChecker.kt:50-124`）。
- `UpdateManager.downloadAndSynthesizeChain` 已具备多跳一次合成到终态、失败回退整包能力（`UpdateManager.kt:139-200`）；`downloadVerifiedApk` 有缓存命中秒回（`:211-230`）。
- 设置页 `downloadAndInstall` 的 `chainUsable` 判据：链非空 + 每跳都有 `baseSha256`/`targetSha256` + 链尾 `toTag == manifest.resolvedTag`（`SettingsScreen.kt:1942-1982`）。
- **UI 三处不诚实**：按钮恒写「下载并安装整包（xx MB）」（`:3080`）；DOWNLOADING 阶段恒写「下载整包…（中断自动续传）」（`:3097`），补丁链下载时同样显示整包；详情文案注释仍称「客户端二进制合成引擎（vcdiff）尚未接入」（`:2990-2991`），与实现不符。
- 设置存储 `SettingsRepository` 在 `feature/settings/.../SettingsScreen.kt:700-822`，偏好用 `SharedPreferences` + `mutableStateOf`；`downloadMirror` 已是「镜像 id 或 `auto`」并注明「插件中心与更新通道共用；MirrorRouter 实时读取」。

### 1.3 发布仓通道事实（决定性证据）

| 事实 | 值 |
| --- | --- |
| `version.json` | `v0.12.21` / code 190 / `download.sizeBytes=21640415` / `sha256=c4177ca2…` / **`patch: null`** |
| `version.json` 实验残留 | 仍带 `download.chunkSize` + `chunkSha256s`（N-UPD-004 v3 实验下线后客户端 `ignoreUnknownKeys` 忽略） |
| `patches.json` | `latestTag=v0.12.21`，`patches[]` 90 条，全部 `toTag ≤ v0.12.20`，**含 v0.12.21 的条目 0 条**；`v0.12.20` 无出边 |
| 清单签名 | `version.json.minisig` / `patches.json.minisig` / `changelog.json.minisig` 齐全 |

发布侧 `.github/workflows/auto-release.yml` 的 `Generate vcdiff delta patch (N-UPD-004)` 步：`continue-on-error: true`，`make_vcdiff.py` 失败 / 体积门禁（≤0.25）不划算 / 基线不可得 → `exit 3` 被吸收 → 不传 `--patch-file` → **静默整包发布**。`publish_release.py` 在 `patch_meta=None` 时写 `"patch": patch_entry(null)` 且 `patches.json` 只滚动 `latestTag`，正是当前通道形态的成因。

### 1.4 镜像链事实

- `MirrorCatalog`（`core/common/.../MirrorCatalog.kt`）：`DIRECT` + 4 个 PREFIX 反代（`ghfast.top` / `ghproxy.net` / `gh-proxy.com` / `ghproxy.cn`，服务 RELEASE+RAW）+ 1 个 HOST_SWAP（`raw.gitmirror.com`，仅 RAW）；`MIRROR_HOSTS` 由目录派生；`rewrite` / `originalUrlOf` 支持白名单递归还原。
- `MirrorRouter` + `MirroredTransport`（`core/update/.../MirrorRouter.kt`）：手动锁定 = `[锁定镜像, DIRECT]`；自动 = probeCache 延迟升序 + 失败冷却 2 分钟；`get` / `getBytes` / `download` 三条入口均走同一镜像链。
- `AbyssApplication.kt:220-225`：`mirrorRouter.preferenceProvider = { settings.downloadMirror }`，`baseTransport = MirroredTransport(OkHttpTransport(), mirrorRouter)`，`UpdateManager` 与 `PluginRepository`/`PluginInstaller`/`AgentReleaseManager` 共用该 transport。
- `MirrorSection.kt`（`feature/plugins`）：ARC-013 §4.3 降级为**默认收起**的折叠分区，位于插件中心首屏；含「自动（延迟择优）」+ 全量镜像单选 + 测速。用户做自更新时看不到、也不会想到去插件页切镜像。
- `ADR-016` 裁决：方案 A「只排序不下发域」；`AbyssChannels.kt:50-54` 明文「新域准入必须走 PR 修改 MirrorCatalog + FetchHostPolicy 白名单」。

### 1.5 进度条链事实

- `core/designsystem/.../component/AbyssProgress.kt:48` 与 `:64`：reduced motion 降级路径调用 `LinearProgressIndicator(progress = …, modifier = …)`（其余参数全默认）。
- `:66` 与 `:68`：正常路径调用 `LinearWavyProgressIndicator(progress = …, modifier = …)` / `LinearWavyProgressIndicator(modifier = …)`（其余参数全默认）。
- 调用点共 20 处（`feature/downloader`、`feature/settings`、`feature/plugins` ×4、`feature/backup` ×2、`feature/media`、`feature/guard` 等），全部经由该封装，无裸调 M3 进度条。

### 1.6 门禁事实

`tools/local_gate.sh` 17 步 Python 门禁（CI `manifests` 直接调用 `--jvm`，同源）；`tools/spec_lint.py` 要求 spec 头部三字段（`| 规格编号 |` / `| 当前状态 |` / `| 优先级 / 里程碑 |`）且文件名编号在正文以反引号登记；`SPEC-INDEX.md` 现有 324 份、`05-新增能力` 98 份；`ui_text_budget.py` 拒 ≥18 字且含 `。；—` 的装饰性长文案（`// keep-text:` 或白名单豁免）；`validate_patch_channel.py` 校验夹具摘要 64hex / 无环 / 体积比 ≤0.25 / 聚合窗口 ≤8；`validate_manifests.py` 校验通道夹具即契约镜像。

---

## 2. 根因登记表

| 编号 | 根因 | 证据 | 后果 |
| --- | --- | --- | --- |
| R1 | 发布侧最新 tag 无补丁资产，delta 步 `continue-on-error` 静默降级 | 发布仓 `patch:null`；patches 90 条无 v0.12.21 边；`auto-release.yml` delta 步 | 下周（及任何无差分版）只能完整包覆盖更新 |
| R2 | 决策表无用户模式入参，UI 无模式开关 | `UpdateChecker.kt:50-124`；`SettingsScreen.kt:2927-3062` | 用户无法主动选补丁 / 整包 |
| R3 | UI 文案与实际策略脱节 | `:3080` / `:3097` / `:2990-2991` | 补丁更新时显示「下载整包」，误导且掩盖 R1 |
| R4 | 镜像可选入口藏在插件中心折叠分区，目录演进无实测准入流程 | `MirrorSection.kt:65-67,115-187`；`MirrorCatalog.kt:79-115` | 更新场景「可选国内镜像」事实上不可用；死镜像常驻目录 |
| R5 | M3 1.5.0 确定态进度条默认绘制 stop indicator 小圆点，本仓封装未关闭 | `AbyssProgress.kt:48,64,66`；官方 API `stopSize` / `drawStopIndicator` [citation:2][citation:3] | 下载进度条末端常驻小点，用户可见缺陷 |
| R6 | 通道 / 文档漂移 | 发布仓 `HOT_UPDATE.md` §6 称「patches.json 仍为空链」（实为 90 条）；开发仓 `UPDATE_CHANNEL.md` 决策表未含 BFS 全链；`version.json` 残留 chunk 实验字段 | 排障口径混乱，易误判「补丁不可用」 |
| R7 | 补丁链失败回退策略不可控 | `SettingsScreen.kt:1974-1978`、`:1897-1902`（期望违约自动改整包） | 用户选「补丁」时会被静默改成整包，违背「可选」语义 |

---

## 3. 目标、非目标与不变量

### 3.1 目标

- G1：设置页更新分区提供**更新模式三档可选**（自动 / 优先补丁 / 完整包），选择即刻持久化、下一次检查更新即生效，无需重启。
- G2：发布仓下一次发版（下周窗口）可按 `delivery_mode` 产出「补丁 + 整包」或「仅整包」，通道 `delivery` 字段如实声明；`patch` 模式无真实补丁资产即红灯拒发。
- G3：更新分区直接可选国内镜像（含自动择优 / 测速 / 直连兜底），与插件中心共用同一偏好；新增候选经实测准入、白名单联动。
- G4：全仓下载进度条末端小点消失，且不再通过默认参数回潮。
- G5：UI 文案、诊断事件、文档与真实执行策略一致。

### 3.2 非目标

- 不改 `VcdiffDecoder` / `VcdiffPatchApplier` 合成内核（N-UPD-001 已实现）。
- 不做远端动态下发镜像目录（ADR-016 裁决不变）、不恢复 N-UPD-004 v3 下线的五条实验链（批量验签 / 竞速 / 条件分片 / 聚合直达 / 预热）。
- 不改插件仓、插件中心索引、清单签名体系、APK 签名与 `PublisherSignatures`。
- 不做「补丁装到一半热替换」：仍是合成出终态 APK → `PackageInstaller` 单次覆盖安装（FR-012 语义）。

### 3.3 不变量（逐条对应 §6）

1. 清单先验签后解析；镜像 URL 只做通路，SHA-256 与发布者指纹为信任锚。
2. 一切资产强制 SHA-256（补丁本体 / 合成基 / 合成目标 / 整包），失败即弃缓存，不静默成功。
3. `InstallExpectation` 钉通道 `versionCode`；同签名门禁不放宽。
4. `core:common` / `core:update` 保持纯 JVM 可单测；零新第三方运行时库。
5. 新增清单字段全部可选、不换 `schema`；旧客户端解析新清单、新客户端解析旧清单均不失败。
6. `UiState` 三态、`SemVer` 单一比较入口、`AbyssChannels` 单一渠道常量、`MirrorCatalog` 单一目录事实源。
7. UI-001 文案预算：`// keep-text:` 逐行豁免或白名单登记，不塞装饰长段。
8. CI 为唯一合并判决，`tools/local_gate.sh` 为本地/CI 同源入口。

---

## 4. 总体设计

### 4.1 分层视图

```
[发布侧] auto-release.yml / release.yml (delivery_mode: auto|patch|full)
   ├ make_vcdiff.py → publish_release.py → version.json(delivery) + patches.json + .minisig
   └ 红灯语义：patch 模式缺真实差分 → 拒发
                        │ (验签清单)
[core:update 纯 JVM] UpdateChecker（决策表不动）
        → UpdateModeResolver(mode, Available, delivery) → UpdatePlan
        → UpdateManager.downloadAndSynthesizeChain / downloadVerifiedApk
                        │ (MirroredTransport 镜像链)
[:app 装配] settings.updateMode / settings.downloadMirror → provider 闭包
                        │
[feature:settings] UpdateSectionCard（模式三档 + 镜像单选 + 诚实文案）
[feature:plugins]  MirrorSection（保持，偏好同源）
[core:designsystem] AbyssProgress（stopSize=0.dp / drawStopIndicator={}）
```

**关键决策：模式裁决放在 `UpdateChecker` 之后**（`UpdateModeResolver` 独立纯函数），不改决策表本身、不动 BFS、不动签名/解析层 —— 满足「最小侵入 + 纯 JVM 可单测」，也让 `UPD-004` 规格无需重写。

### 4.2 决策矩阵

`UpdatePlan = PATCH_CHAIN | FULL_APK | UNAVAILABLE(原因)`

| 模式 | 链可用（chainUsable） | 链不可用 |
| --- | --- | --- |
| `AUTO`（默认，等价现状） | `PATCH_CHAIN`；下载/合成/期望违约失败自动回退 `FULL_APK` | `FULL_APK` |
| `PATCH`（优先补丁） | `PATCH_CHAIN`；失败**不静默回退**，展示人话原因 + 显式「改用完整包」动作 | `UNAVAILABLE`：禁用主按钮，说明「通道暂无增量补丁资产」并给出切模式入口 |
| `FULL`（完整包覆盖） | `FULL_APK`（不解析 / 不下载补丁） | `FULL_APK`；无整包资产时 `UNAVAILABLE` |

`chainUsable` 判据复用现有三条件（链非空、每跳双摘要、链尾 == `resolvedTag`），并叠加 `baseApk` 可得性检查（`applicationInfo.sourceDir`）；该判据上移到 `UpdateModeResolver` 以避免 UI 层与 core 层两处漂移。

**AUTO 成本守卫（0.3）**：`AUTO` 档在 `chainUsable` 之外再判一笔流量账 —— 链各跳 `sizeBytes` 之和不小于整包 `download.sizeBytes`（且通道发布了整包）时改走 `FULL_APK`，`reason = REASON_CHAIN_COSTLIER_THAN_FULL`，`chainVerdict` 仍为 `USABLE`（链本身可用，诊断靠 `planReason` 区分「无链」与「链更贵」）。动机：差分体积 ≈ 发生变化的 dex 压缩流之和（`N-UPD-004` 0.7），单跳约 9 MB，多跳 BFS 链两跳即超过 24 MB 整包 —— `AUTO` 的「诚实降级」语义要求绝不下载比整包更多的字节。`PATCH` 档尊重用户显式偏好不设守卫；通道未发布整包时链是唯一出路，守卫不生效；整包 `sizeBytes` 未知（0）时不守卫。

### 4.3 发布侧交付模式

| `delivery_mode` | delta 步 | `delivery` 字段 | 失败语义 |
| --- | --- | --- | --- |
| `auto`（push 默认） | 保留现有 `continue-on-error` 诚实降级 | 按实际产物写 | 差分失败 → 整包发布（现状） |
| `patch`（手工/调度） | 必生成直达 + 多基座聚合腿 | `patch:true`，`full:true` | 差分成败 = 红灯拒发，绝不「静默整包」 |
| `full`（手工/调度） | 显式跳过 | `patch:false`，`full:true` | 无 delta，整包发布 |

---

## 5. 详细设计（精确到文件）

### 5.1 `core:common` 新增 `UpdateMode.kt`

- `enum class UpdateMode { AUTO, PATCH, FULL; companion object { fun parse(raw: String?): UpdateMode } }`；未知 / 空 / 损坏值 fail-closed 回落 `AUTO`（同 `AbyssIndicatorStyle.from` 纪律，不写回覆盖原值）。
- 存字符串 `key`（`auto` / `patch` / `full`），不存 `ordinal`。
- 常量 `UPDATE_MODE_AUTO_KEY` 与 `MIRROR_AUTO` 同风格收敛；单测 `UpdateModeTest`（parse 六夹具）。

### 5.2 `core:update` 新增 `UpdateModeResolver.kt`（纯 JVM）

```kotlin
enum class UpdatePlanKind { PATCH_CHAIN, FULL_APK, UNAVAILABLE }

data class UpdatePlan(
    val kind: UpdatePlanKind,
    val mode: UpdateMode,
    val chain: List<PatchInfo> = emptyList(),
    val reason: String? = null,        // 人话原因，供 UI / 诊断直出
    val allowSilentFallback: Boolean = false, // 仅 AUTO 为 true
)

object UpdateModeResolver {
    fun resolve(
        mode: UpdateMode,
        result: UpdateCheckResult.Available,
        delivery: DeliveryInfo? = null,
        baseApkAvailable: Boolean = true,
    ): UpdatePlan { /* §4.2 矩阵 + 三判据，零 IO、零 Android 依赖 */ }
}
```

- `DeliveryInfo`（`@Serializable`，可选字段）落在 `UpdateModels.kt` 的 `VersionManifest`：`val delivery: DeliveryInfo? = null`；字段 `patch: Boolean = false` / `full: Boolean = true` / `patchFromTag: String? = null`。`ignoreUnknownKeys` 前向兼容，不换 `schema`。
- `UpdateManager` 增加 `plan(current, mode, baseApkAvailable)`（内部 `checkForUpdate` + `UpdateModeResolver.resolve`），保留 `checkForUpdate` 原签名零破坏；`baseApkAvailable` 由 UI 侧按 `packageManager.getPackageInfo(...).applicationInfo?.sourceDir` 算出后以布尔传入 —— Android 依赖隔离在调用点，core 层保持纯 JVM（ARC-008 纪律）。`downloadAndSynthesizeChain` / `downloadVerifiedApk` 不动。
- `UpdateEvent.Phase` 不变；`extra` 增记 `updateMode` / `updatePlan` / `deliveryPatch` / `mirrorId` / `planReason` / `chainUsable` / `chainReject` / `chainHops`（N-UPD-003 可观测口径，诊断导出默认脱敏零外传）。`chainReject` 取 `chain-empty` / `missing-digest` / `tail-drift` / `base-unavailable` 四判据归因，`UpdatePlan.chainVerdict` 为裁决单一事实源。

### 5.3 `:app` 装配与设置存储

- `feature/settings/.../SettingsScreen.kt`（`SettingsRepository`）：新增 `KEY_UPDATE_MODE` 与 `var updateMode: UpdateMode`（getter 经 `UpdateMode.parse`，setter 写 `key`），与 `downloadMirror` 同款 `mutableStateOf` + `prefs.edit().apply()`。
- `AbyssApplication.kt`：无需改传输链；在 `updateManager` 装配后不需要注入模式（模式按次由 UI 传入 `plan(...)`），保持手动 DI「新依赖先问能不能接口隔离」的纪律。
- `AbyssRoot.kt:1045` / `PagingTabContent.kt:378`：镜像偏好参数保持；新增把 `settings.updateMode` 传给更新分区的入口参数（默认值 `AUTO`，旧调用零破坏）。
- `app/src/main/kotlin/.../ui` 中 `UpdateSectionCard` 的调用点补 `plan` / `mode` 参数。

### 5.4 `feature:settings` 更新分区 UI

文件：`feature/settings/src/main/kotlin/com/abyss/tools/feature/settings/SettingsScreen.kt`（+ 新增 `MirrorPickerCard.kt` 同包）

1. `UpdateSectionCard` 增「更新方式」`SegmentedButton` 三档（自动 / 优先补丁 / 完整包），`onModeChange` 写 `settings.updateMode`；选中态刷新 `plan`，`UiState` 三态纪律不动。
2. 新增 `MirrorPickerCard`（简版）：复用 `MirrorCatalog.all` + `MirrorRouter`（`feature:settings` 已依赖 `core:update`，**零新模块依赖**）：自动 / 全量镜像 / 直连单选 + 测速（`MirrorLatencyProbe` 双形态 RELEASE+RAW，写 `mirrorRouter.probeCache`），与 `MirrorSection` 共用 `settings.downloadMirror`；默认收起，标题行显示当前镜像 id。不抽共享组件、不让 `settings` 反向依赖 `feature:plugins`（避免模块依赖环）。
3. 文案诚实化（全部短文案或带 `// keep-text:`）：
   - 按钮：`plan.kind` 决定 `下载并安装补丁（xx MB）` / `下载并安装整包（xx MB）` / `通道暂无可用更新资产`；补丁大小取 `chain.sumOf{sizeBytes}`，整包取 `download.sizeBytes`。
   - DOWNLOADING 文案按 `plan.kind` 输出 `下载增量补丁…（N 跳合成）` / `下载整包…（中断自动续传）`；`selfStage` 既有阶段文案在补丁链分支已正确，仅整包分支与 UI 层对齐。
   - 详情文案删除「vcdiff 尚未接入」注释，改由 `plan.reason` 出人话原因。
4. `downloadAndInstall` 按 `plan` 分支替换 `chainUsable` 内联判据；`PATCH` 模式失败不调用 `downloadWholePackage()`，改 `selfPhase=FAILED` + `UpdateFailureClassifier.classify(...).formatUserMessage()`，并在 FAILED 分支提供「改用完整包」显式按钮（等价于把模式切 `FULL` 后重新触发，用户知情）。
5. `SelfUpdateUi` 增 `plan: UpdatePlan` 参数；`CheckUi.Available` 增 `plan: UpdatePlan`（默认 `AUTO` 解析结果，旧测试零破坏）。
6. 新增文案 ≥18 字且含 `。；—` 的，逐行加 `// keep-text: N-UPD-005 人话提示`，或登记 `tools/ui_text_budget_whitelist.txt`（类别限「错误 / 结果反馈 / 按钮动作」）。

### 5.5 `core:designsystem` 进度条小点根治（P0，一处收口）

文件：`core/designsystem/src/main/kotlin/com/abyss/tools/core/designsystem/component/AbyssProgress.kt`

```kotlin
// 新增 import androidx.compose.ui.unit.dp

@Composable
fun AbyssLoadingIndicator(...) {
    if (rememberReducedMotion()) {
        LinearProgressIndicator(
            progress = progress ?: { 0f },
            modifier = modifier,
            drawStopIndicator = {},   // 关闭轨道末端 stop indicator 小圆点
        )
    } else if (progress != null) { LoadingIndicator(progress = progress, modifier = modifier) }
    else { LoadingIndicator(modifier = modifier) }
}

@Composable
fun AbyssWavyProgress(...) {
    if (rememberReducedMotion()) {
        LinearProgressIndicator(
            progress = progress ?: { 0f },
            modifier = modifier,
            drawStopIndicator = {},
        )
    } else if (progress != null) {
        LinearWavyProgressIndicator(
            progress = progress,
            modifier = modifier,
            stopSize = 0.dp,          // 1.5.0 determinate 默认 LinearTrackStopIndicatorSize
        )
    } else { LinearWavyProgressIndicator(modifier = modifier) } // 不定态无 stopSize 参数
}
```

- 依据：官方 `LinearWavyProgressIndicator` determinate 签名 `stopSize: Dp = WavyProgressIndicatorDefaults.LinearTrackStopIndicatorSize` [citation:2]；`LinearProgressIndicator` determinate 签名 `drawStopIndicator: DrawScope.() -> Unit = { drawStopIndicator(...) }`，空 lambda 即禁用 [citation:3]。
- 影响面：20 个 `AbyssWavyProgress` / `AbyssLoadingIndicator` 调用点全部经此封装，业务页零改动；`StatusChip` 8dp 状态圆点、文案 `…` 不动（避免误伤 UI-001 圆点纪律）。
- 防回潮门禁：新增 `tools/progress_indicator_lint.py`（`--self-test` 必备），扫描 `feature/**`、`app/**` 的裸调 `LinearWavyProgressIndicator` / `LinearProgressIndicator` 且未显式带 `stopSize` / `drawStopIndicator`；`core:designsystem/.../AbyssProgress.kt` 为唯一豁免面。纳入 `tools/local_gate.sh`（17 → 18 步）与 `ci.yml manifests` 注释同步（N-ENG-001 同源）。

### 5.6 国内镜像可选（目录扩展 + 准入流程）

**目录扩展**（`core/common/.../MirrorCatalog.kt`）：保留现有 4 PREFIX + 1 HOST_SWAP 与 `DIRECT`；新增候选按下表**经实测准入后**入 `ghProxies` / `rawSwaps`，表中域名仅为候选、不宣称存活：

| id | 域名 | 策略 | appliesTo | 准入条件 |
| --- | --- | --- | --- | --- |
| `ghproxy-cc` | `https://ghproxy.cc/` | PREFIX | RELEASE+RAW | 双形态 HEAD+Range 探测 TTFB ≤1.5s |
| `gh-llkk` | `https://gh.llkk.cc/` | PREFIX | RELEASE+RAW | 同上 |
| `hub-gitmirror` | `https://hub.gitmirror.com/` | PREFIX | RELEASE | 同上（Release 资产路径） |
| `raw-ghmirror` | `https://raw.gitmirror.com/` 既有 | HOST_SWAP | RAW | 保留 |

准入硬流程（对齐 `ADR-016` 方案 A）：

1. PR 修改 `MirrorCatalog`（只加内置条目，id 稳定、prefix 以 `https://…/` 结尾）；`MIRROR_HOSTS` 自动派生 → `FetchHostPolicy.check` 对镜像域调用 `originalUrlOf` 递归还原内嵌 GitHub URL 校验（现存机制，无需改代码）。
2. `core/common/src/test/.../MirrorCatalogTest.kt` 补：改写/还原往返、资产形态过滤、白名单派生、未知 id 回退；`core/update/src/test/.../MirrorPolicyTest.kt` 补新目录的手动锁定 / 自动排序 / 失败冷却。
3. `MirrorSection` 的「测速」与 `MirrorLatencyProbe` 双形态实测（RELEASE 用真实 APK 资产路径、RAW 用 `AbyssChannels.PLUGIN_INDEX_JSON`）作为存活证据；连续 24h 不可达的条目按目录纪律下架（PR 删除，不影响持久化偏好：未知 id 经 `byId` → null → 自动模式，不炸）。
4. 镜像投毒防线不变：镜像 URL 递归还原 + 一切资产 SHA-256 + 清单 `.minisig` 验签；`ChannelPolicy`（插件索引/补丁条目白名单）不受影响。
5. P2（不进首版）：jsDelivr `cdn.jsdelivr.net/gh` 类需 `PATH_TEMPLATE` 新策略（路径模板改写 + 还原），涉及 `originalUrlOf` 扩展与递归白名单语义，另立变更，不与本批混发。

**可选性增强（同批）**：`MirroredTransport` 增可选 `mirrorOverrideProvider: () -> String?`（默认 `null`），供「仅本次更新临时选镜像」用；空值即回落 `router.orderedMirrors`。不落盘、不改变全局偏好，仍走 `FetchHostPolicy` 与 SHA-256。若不做临时覆盖，设置页镜像单选已满足「可选镜像下载国内镜像」，此项可降级为 P2。

### 5.7 发布侧：把「可选」变成通道事实

`tools/publish_release.py`（主仓）：

- 新增 `--delivery-mode` 与 `--require-patch`（`patch` 模式必带 `--patch-file`/`--patch-meta` 且校验通过，否则 `die()` fail-closed）。
- 写 `version.json` 时新增可选 `delivery`：`{"patch": <patch_entry!=null>, "full": true, "patchFromTag": "<meta.fromTag>"}`；`patches.json` 保持 `latestTag` 滚动 + 直达腿 / 聚合腿写入（现行逻辑）。
- 顺手清理 `chunkSize` / `chunkSha256s` 写入（实验残留）：下次发版起不再写；客户端 `ignoreUnknownKeys` 已忽略，旧客户端零影响。
- 清单与 `.minisig` 仍「内存签名 → 原子相邻提交 → 写后回读自验」，新增字段自动落入签名覆盖范围。

`.github/workflows/auto-release.yml` / `release.yml`：

```yaml
on:
  push: { branches: [main] }
  workflow_dispatch:
    inputs:
      delivery_mode:
        description: 本次交付方式
        type: choice
        options: [auto, patch, full]
        default: auto
```

- `DELIVERY_MODE` 收敛为 `${{ github.event.inputs.delivery_mode || 'auto' }}`（push 触发默认 auto）。
- delta 步：`full` → `skip=1` 且 `exit 0`；`patch` → `continue-on-error: false`，任何失败 `exit 1` 红灯；`auto` → 保留现有 `continue-on-error: true` + `exit 3` 诚实降级。
- Publish 步传 `--delivery-mode "$DELIVERY_MODE"`（patch 时追加 `--require-patch`）；`--extra-patch-list` 逻辑不动。
- 发布说明门禁（N-ENG-010）：本版 `docs/release-notes/v<版本>.md` 写明交付方式与补丁/整包资产口径。

发布仓 `Abyss-Tools-Release`：

- `HOT_UPDATE.md` §3 决策表补 BFS 全链与 `delivery` 语义，§6「patches.json 仍为空链」更正为「90 条真实差分，最新 tag 是否有链看 `delivery.patch`」；§5 镜像段补候选准入纪律。
- `tools/validate_manifests.py`（发布仓）增加 `delivery` 可选字段类型校验（布尔、`patchFromTag` 前缀 `v`），自带 `--self-test` 坏夹具；`tests/test_validate_manifests.py` 补用例。
- 主仓 `docs/UPDATE_CHANNEL.md`：决策表补 BFS 全链、模式矩阵、`delivery` 字段、镜像准入流程；`docs/abyss-specs/02-核心模块/UPD-004`/`UPD-005`/`CORE-004`/`UPD-007` 状态与 `SPEC-INDEX.md` 同步登记 `N-UPD-005`（计数 324→325、`05-新增能力` 98→99）。

### 5.8 可观测与诊断

`UpdateTracer` 会话事件 extra 增加：`updateMode`、`updatePlan`、`deliveryPatch`、`mirrorId`、`fallbackReason`、`planReason`、`chainUsable`、`chainReject`、`chainHops`；诊断中心「更新链」页展示模式 / 镜像 / 是否发生回退，便于验证「下周发布究竟走的是补丁还是整包」。零外传、默认脱敏（N-EXP-003 纪律）。

检查/下载/安装链埋点补齐（此前 `SettingsScreen` 只调 `start()` 与 `modeResolved()`，`INDEX_SIGNATURE_VERIFIED` / `indexFetched` / `DOWNLOAD_*` / `FAILED` 全无调用点，日志停在 `CHECK_STARTED` 无法区分「用户没点下载」与「链路静默挂了」）：UpToDate/Available 记 `indexFetched`（含耗时）与 `signatureVerified`；下载起点记 `downloadStarted(bytesTotal)`、完成后记 `downloadCompleted(bytesDownloaded/latencyMs)`；安装记 `installStarted` / `installCompleted`；检查失败、下载/合成失败、安装失败（非回退分支）均记 `failed(分类)`。

---

## 6. 安全与信任链逐条对照

| 不变量 | 本方案动作 | 不改变的点 |
| --- | --- | --- |
| 清单 detached 验签（N-SEC-001） | `delivery` 字段随清单一起签名 / 回读自验 | `SignedHttpTransport.getSigned` 先验签再解析、`.minisig` 缺失 fail-closed |
| 镜像域白名单 | 新域仅由 `MirrorCatalog` 内置派生 `MIRROR_HOSTS` | `FetchHostPolicy.check` 递归 `originalUrlOf` 还原；302 外域 / 未登记域拒绝 |
| 资产摘要 | 模式切换不改变任何下载 / 合成路径的校验点 | 补丁 `sha256` / `baseSha256` / `targetSha256`、整包 `sha256` + `sizeBytes`、失败即弃缓存 |
| 安装门禁 | `PATCH` 模式仍合成终态 APK 后单次提交 | `InstallExpectation` 钉通道 code；`PublisherSignatures.PINNED_SHA256`；同签名门禁 |
| fail-closed | `PATCH` 无资产 → `UNAVAILABLE` 人话提示；`patch` 发布缺差分 → 红灯 | 坏 JSON / 坏版本号 / 路径穿越 / 签名不符一律拒绝 |
| 纯 JVM 边界 | `UpdateMode` / `DeliveryInfo` / `UpdateModeResolver` 全在 core 层，零 Android import | `core:update` / `core:common` 单测可跑，零新运行时依赖 |
| 前向兼容 | 全部新字段可选、不换 `schema` | `UpdateParsers.ignoreUnknownKeys = true` |

---

## 7. 门禁、测试与验收

### 7.1 门禁改动清单

| 文件 | 改动 |
| --- | --- |
| `tools/local_gate.sh` | 新增 `[18/18] progress_indicator_lint.py`；头部步骤数 / 注释 17→18 |
| `.github/workflows/ci.yml` | `manifests` 注释同步 18 步；`build` 任务不变 |
| `tools/progress_indicator_lint.py`（新增） | 裸调 M3 进度条默认参数静态门禁 + `--self-test`（含豁免面） |
| `tools/spec_lint.py` | 无代码改动；`SPEC-INDEX.md` 登记 `N-UPD-005` 即通过孤儿/缺失检测 |
| `tools/ui_text_budget.py` | 无代码改动；新文案走 `// keep-text:` / 白名单 |
| `tools/validate_manifests.py` | 夹具 `version-*.json` 可含 `delivery`；校验可选字段合法（夹具即契约镜像） |
| `tools/validate_patch_channel.py` | `version-*.json` 夹具新增 `delivery` 合法性（布尔类型 / `patchFromTag` 前缀）与「`delivery.patch=true` 必带 patch 资产」对照用例；体积门禁 0.25 不变 |
| `core/update/src/test/resources/channel/version-available-patch.json` | 补 `delivery:{patch:true,full:true}`；`version-available-full.json` 补 `delivery:{patch:false,full:true}`（双向兼容夹具） |
| `docs/abyss-specs/SPEC-INDEX.md` | 登记 `N-UPD-005`；更新计数 |
| 发布仓 `tools/validate_manifests.py` + `tests/` | `delivery` 字段类型校验 + 自测 |

### 7.2 测试矩阵（纯 JVM 为主 + 真机收口）

| 组 | 用例 | 覆盖 |
| --- | --- | --- |
| 模式解析 | `UpdateMode.parse` 合法三值 / 空 / 未知 / 损坏 → AUTO；存储 key 往返 | FR-001、AC-001 |
| 决策矩阵 | 3 模式 × 链可用/不可用/缺摘要/链尾漂移/baseApk 缺失 = 15 夹具；`allowSilentFallback` 仅 AUTO 为真；AUTO 成本守卫 6 夹具（合计 ≥ 整包 / 小于整包 / 恰等于 / 无整包资产 / PATCH 档不受守卫 / 纯函数边界） | FR-002/003、AC-002 |
| 契约兼容 | 旧清单（无 delivery）新客户端走 AUTO；新清单（带 delivery）旧客户端解析成功；坏 delivery 类型被拒 | FR-004、AC-003 |
| 发布门禁 | `publish_release.py --require-patch` 缺 `--patch-file` 拒发；`delivery.patch` 与真实资产一致性；写后回读自验 | FR-005、AC-004 |
| 镜像 | 新目录改写/还原往返、`MIRROR_HOSTS` 派生、未知 id 回退自动、手动锁定 + 直连兜底、测速缓存共享、投毒 URL 拒绝 | FR-006/007、AC-005 |
| 进度条 | `progress_indicator_lint` 对「裸调 + 默认参数」夹具报错、`--self-test` 全绿；20 个调用点零改动；Robolectric/Compose 语义测试确认封装参数透传 | FR-008、AC-006 |
| 端到端仿真 | v0.12.21 → 下一版：PATCH 模式 1 次下载补丁 + 1 次合成 + 1 次安装；FULL 模式只下整包；AUTO 合成失败回退整包且事件记录 `fallbackReason` | FR-009/010、AC-007 |
| 全量门禁 | `bash tools/local_gate.sh --jvm`、`./gradlew test`、`assembleDebug/Release`、发布仓清单门禁全绿 | FR-011、AC-008 |
| 真机 | QA-003 回归：三模式各一次真实更新；进度条截图确认末端无小点；reduced motion 开关两态 | AC-009 |

### 7.3 验收口径（下周发布窗口）

- 下一次发布若为 `patch` 模式：`version.json.delivery.patch=true`、`patch` 非空、`patches.json` 存在到该 tag 的边（直达腿 + 最多 3 条聚合腿）；客户端 `PATCH` 模式可完成一次补丁更新。
- 若为 `full` 模式：`delivery.patch=false`，设置页 `PATCH` 档位给出「通道暂无增量补丁资产」人话提示且不可误触发整包。
- 任何模式：`version.json` / `patches.json` 与 `.minisig` 写后回读自验通过；更新链诊断可查 `updateMode` / `mirrorId` / `fallbackReason`。

---

## 8. 实施计划（WBS）与跨仓顺序

| 阶段 | 内容 | 仓库 | 完成判据 |
| --- | --- | --- | --- |
| P0 | `AbyssProgress` 小点根治 + `progress_indicator_lint` + 门禁 18 步同步 | 主仓 | 本地门禁绿；截图末端无点 |
| P1 | `UpdateMode` / `DeliveryInfo` / `UpdateModeResolver` + 单测夹具 | 主仓 | `./gradlew :core:update:test :core:common:test` 绿 |
| P2 | 设置分区三档 + 镜像单选 + 文案诚实化 + 装配接线 | 主仓 | `assembleDebug/Release` 绿；`ui_text_budget` / `ui_state_matrix` 绿 |
| P3 | `MirrorCatalog` 候选实测准入 + 单测（含 `MirrorPickerCard`） | 主仓 | 测速双形态证据落 PR；`MirrorPolicyTest` 绿 |
| P4 | `publish_release.py` / `auto-release.yml` / `release.yml` + `delivery` 声明 + 发布侧校验 | 主仓 → 发布仓 | `patch` 模式红灯语义实测；清单签名回读自验 |
| P5 | 文档同步（`UPDATE_CHANNEL.md` / `HOT_UPDATE.md` / `SPEC-INDEX.md` / `UPD-004`/`UPD-005`/`CORE-004`/`UPD-007`）+ 发布说明 | 双仓 | `spec_lint` / `validate_release_notes.py` 绿 |
| P6 | 下周发布窗口演练：`patch` 与 `full` 各一次（可用预发 tag）+ 真机回归 | 双仓 | §7.3 三条全部满足 |

跨仓顺序遵循 `AGENTS.md`：主仓先改（含其 CI 校验），再发布仓通道与手册；本次不改插件仓，故无需「先插件仓再同步索引」。

提交纪律：Conventional commits + 中文描述，小步自洽，例如 `feat(core:update): 更新模式三档与决策层`、`fix(core:designsystem): 关闭进度条 stop indicator 小点`、`feat(feature:settings): 更新分区模式与镜像可选`、`feat(tools): delivery 交付模式与 patch 硬门禁`。合并判决唯一事实源是 GitHub Actions。

---

## 9. 功能需求（FR）

| 编号 | 需求描述（原子、可验证） |
| --- | --- |
| FR-001 | `core:common` 提供 `UpdateMode{AUTO,PATCH,FULL}` 与 fail-closed `parse`；持久化只存字符串 key，未知值回退 AUTO 且不写回覆盖。 |
| FR-002 | `core:update` 提供纯 JVM `UpdateModeResolver`，按 §4.2 矩阵产出 `UpdatePlan`；`chainUsable` 三判据与 `baseApk` 可得性在 core 层单点裁决。 |
| FR-003 | `AUTO` 保持现有自动回退语义；链可用但各跳 `sizeBytes` 之和不小于整包 `download.sizeBytes`（且通道发布了整包）时改走整包并给出 `reason`（成本守卫，0.3）；`PATCH` 链不可用 / 失败时不得静默改走整包，须人话原因 + 显式「改用完整包」动作，且不设成本守卫（尊重显式偏好）；`FULL` 不下载任何补丁资产。 |
| FR-004 | `version.json` 新增可选 `delivery` 字段（`patch` / `full` / `patchFromTag`），不换 `schema`；新旧客户端 / 新旧清单双向兼容；坏类型 fail-closed 拒绝。 |
| FR-005 | 发布流水线支持 `delivery_mode=auto|patch|full`；`patch` 模式缺真实差分资产即红灯拒发，`full` 显式跳过 delta，`auto` 保留诚实降级；`delivery` 与实际产物恒一致。 |
| FR-006 | 更新分区提供国内镜像可选（自动 / 内置镜像 / 直连）与测速，与插件中心共用 `settings.downloadMirror`，选择即时生效；新增域必须 PR 改 `MirrorCatalog` 并经双形态实测准入，禁止远端动态下发域（ADR-016）。 |
| FR-007 | 镜像准入后 `MIRROR_HOSTS`、`FetchHostPolicy` 递归还原、SHA-256 / `.minisig` 信任链不变；未登记域与投毒 URL 一律拒绝；死镜像下架不影响持久化偏好。 |
| FR-008 | `AbyssProgress` 两个封装显式关闭 stop indicator（`stopSize = 0.dp` / `drawStopIndicator = {}`）；业务页零改动；静态门禁禁止裸调默认参数回潮（含 `--self-test`）。 |
| FR-009 | 设置页按钮、阶段文案、详情文案、诊断事件必须与 `UpdatePlan` 实际策略一致；删除过时「vcdiff 尚未接入」口径。 |
| FR-010 | 三种模式的下载 / 合成 / 安装仍共用既有 `MirroredTransport`、SHA-256 双重校验、`InstallExpectation` 与发布者指纹门禁；单次安装语义不变。 |
| FR-011 | 新增门禁纳入 `tools/local_gate.sh` 且 CI `manifests` 同源；`spec_lint` 登记 `N-UPD-005`；UI 文案预算与发布说明门禁全绿。 |
| FR-012 | 全部新逻辑保持 `core:common` / `core:update` 纯 JVM 可测边界，零 Android 依赖、零新第三方运行时库。 |
| FR-013 | 文档（`UPDATE_CHANNEL.md` / `HOT_UPDATE.md` / `SPEC-INDEX.md` / 相关 spec 状态）与通道事实同步，消除 §2 R6 漂移。 |

## 10. 验收标准（AC）与 FR↔AC 覆盖

| 编号 | 验收标准 | FR |
| --- | --- | --- |
| AC-001 | 设置页三档可切换、重启后保持；损坏偏好值回落 AUTO。 | FR-001 |
| AC-002 | 15 组决策夹具结果与 §4.2 矩阵逐格一致；`PATCH` 无链时无一次整包下载请求。 | FR-002/003 |
| AC-003 | 旧清单 / 新清单双向解析夹具通过；`delivery` 坏类型被 `validate_manifests` 拒绝。 | FR-004 |
| AC-004 | `patch` 模式故意删掉 `--patch-file` 时发布红灯；`full` 模式 `delivery.patch=false` 且 `patch:null`；`auto` 失败仍诚实整包。 | FR-005 |
| AC-005 | 更新分区切换镜像后，下一次检查更新 / 下载立即命中该镜像（`UpdateTracer.mirrorId` 可证）；测速结果写入共享 `probeCache`。 | FR-006 |
| AC-006 | 302 外域、未登记域、镜像返回内容摘要不符三类夹具全被拒；`MirrorPolicyTest` / `MirrorCatalogTest` 全绿。 | FR-007 |
| AC-007 | 20 个进度条调用点截图 / 语义测试确认末端无小点；reduced motion 两态一致；lint 对坏夹具报错且 `--self-test` 绿。 | FR-008 |
| AC-008 | 三模式各一次端到端仿真：文案、阶段、`selfStage`、诊断 extra 与实际管线一致；失败分类人话可读。 | FR-009/010 |
| AC-009 | `bash tools/local_gate.sh --jvm` 与 `./gradlew test` 全绿；CI `manifests` 与本地同源；`spec_lint` 无孤儿 / 缺失。 | FR-011/012 |
| AC-010 | `HOT_UPDATE.md` §6 与通道事实一致；`SPEC-INDEX` 计数 325 / 新增能力 99；下周发布窗口 §7.3 三条达标或有书面偏差说明。 | FR-013/005 |

---

## 11. 风险、灰度与回滚

| 风险 | 缓解 |
| --- | --- |
| `PATCH` 模式被滥用导致跨版本链合成失败率上升 | 链三判据 + 基摘要双重校验；失败不静默降级并给「改用完整包」；诊断记录 `fallbackReason` |
| 新镜像不可达 / 被劫持 | 双形态实测准入 + 24h 存活观察；SHA-256 / `.minisig` 不依赖镜像诚实；失败冷却 2 分钟 + 直连兜底 |
| 发布侧 `patch` 红灯卡住自动发布节奏 | `delivery_mode` 默认 `auto`；`patch` 仅手工/调度使用；红灯可改 `full` 重跑，发布说明注明 |
| `delivery` 字段与签名体系错配 | 字段随清单内存签名 → 相邻原子提交 → 写后回读自验（现有链路），不新增签名面 |
| 关闭 stop indicator 影响 M3 无障碍语义 | stop indicator 为纯装饰；进度语义由阶段文案 + 百分比承载（`ARC-007` 三态纪律），不删任何可见文字 |
| 回滚 | 三档默认 `AUTO` → 行为与基线一致；镜像偏好 `auto` → 目录序 + probeCache 基线；发布侧 `auto` → 现有降级；组件侧回滚仅需删两个参数，其余链路零改动。`N-UPD-004` v3 下线裁决的五条实验链不得借本方案复活 |

---

## 12. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-11 | 首版：基于组织 21 仓库全量克隆（主仓 `01d6caa` / v0.12.21 / code 190）与发布仓通道实测，产出三诉求完整修复方案；根因 R1–R7；FR 13 条、AC 10 条、WBS P0–P6。状态：方案待实施。 |
| 0.2 | 2026-12-11 | 落地版：基线更新至 v0.12.22（通道已含 v0.12.21→v0.12.22 直达补丁，R1 通道面部分自愈）；P0 进度条根治 + 门禁 18 步、P1 裁决层与单测、P2 设置页三档 + 镜像可选、P4 delivery 三档 + patch 红灯、P5 文档全部落地；P3 镜像候选（ghproxy-cc / gh-llkk / hub-gitmirror）经双 vantage 实测**均未过准入**（DNS 污染 / 不可达），按 fail-closed 纪律**不入目录**，准入工具 mirror-probe.yml 落库待证据；发布侧顺手根治 patches.json 历史段重复（v0.12.10→v0.12.11 双份，下次签名发布自动清账）。状态：已实现。 |
| 0.3 | 2026-12-22 | **AUTO 成本守卫（补丁链合计字节 ≥ 整包时改走整包）**。背景：`N-UPD-004` 0.7 把发布侧体积门禁重标定为 0.5 后，日常发布的差分稳定在约 9 MB（≈ 2 个变化 dex 的压缩流，36%～37%），多跳 BFS 链两跳即超过 24 MB 整包；旧 `AUTO` 裁决只看 `chainUsable`，落后多个版本的用户会被判去下载比整包更贵的补丁链。修复：`UpdateModeResolver.resolve` 的 `AUTO` 分支在链可用时再判 `chain.sumOf { sizeBytes } >= download.sizeBytes`（通道发布整包且 `sizeBytes` 已知），命中即 `FULL_APK` + `reason = REASON_CHAIN_COSTLIER_THAN_FULL`，`chainVerdict` 保持 `USABLE`；`PATCH` 档不设守卫（显式偏好），通道无整包时链仍是唯一出路。单测 +6（`UpdateModeResolverTest` 29 例全绿，`:core:update:test` 123 例全绿）；UI 零改动（`UpdatePlan` 仍是分支单一事实源，诊断 `planReason` 直出新原因）。 |

---

## 附录 A · 克隆清单（21 仓）

| 仓库 | 状态 | 角色 |
| --- | --- | --- |
| `Abyss-Tools` | 活跃 | 开发主仓（本方案主改动仓） |
| `Abyss-Tools-Release` | 活跃 | 发布仓（通道三件套 + `.minisig` + 校验门禁） |
| `Abyss-Plugins` | 活跃 | 插件中心索引 |
| `abyss-plugin-app-builder` | 活跃 | 应用构建器（引擎级插件） |
| `abyss-plugin-virus-guard` | 活跃 | 病毒拦截（引擎级插件） |
| `abyss-plugin-linux` | 活跃 | Linux 运行时插件 |
| `Abyss-Tools-Preview` | 活跃 | 预览仓 |
| `abyss-plugin-virtual-machine` | 归档 | 虚拟机（归档） |
| `abyss-plugin-{terminal,python-lab,sandbox,media-lab,network-guard,backup,app-manager,shizuku-kit,automation,island,wallpaper,qr-craft,disguise}` | 归档（13 个） | 历史轻量插件仓，大内置化后归档（N-ENG-009 漂移审计基线） |

工作区路径：`/data/workspace/<仓库名>`。

## 附录 B · 证据索引（文件:行号）

| 结论 | 位置 |
| --- | --- |
| 决策表 / BFS 全链 | 主仓 `core/update/src/main/kotlin/com/abyss/tools/core/update/UpdateChecker.kt:50-124,150-181` |
| 下载 / 合成 / 安装编排 | `.../UpdateManager.kt:92-118,139-200,211-230,240-250` |
| 清单模型 / 前向兼容 | `.../UpdateModels.kt:16-89`（`ignoreUnknownKeys=true` 在 `:81-83`） |
| 镜像目录与改写 | `core/common/.../MirrorCatalog.kt:24-193` |
| 镜像路由 / 装饰器 | `core/update/.../MirrorRouter.kt:31-149,168-248` |
| 传输白名单 | `core/update/.../HttpTransport.kt:59-92`（`FetchHostPolicy`） |
| 装配 | `app/.../AbyssApplication.kt:217-233,366-378`；渠道常量 `core/common/.../AbyssChannels.kt:26-48,50-54` |
| 镜像 UI（折叠） | `feature/plugins/.../MirrorSection.kt:48-70,115-187,260-262` |
| 设置存储 | `feature/settings/.../SettingsScreen.kt:700-822` |
| 自更新编排 / 文案 | 同上 `:1850-1985,2927-3062,3064-3130` |
| 进度条封装 | `core/designsystem/.../component/AbyssProgress.kt:38-70` |
| 进度条调用点 | `feature/downloader/.../DownloaderScreen.kt:280`；`feature/plugins/.../PluginScreens.kt:1423,1428,1519,1524,2223,2228`；`feature/settings/.../SettingsScreen.kt:3105,3107`；`feature/backup/.../BackupScreen.kt:729,882`；`feature/media/.../MediaLabScreen.kt:690`；`feature/guard/.../GuardScreen.kt:470` |
| 发布流水线 delta 步 | `.github/workflows/auto-release.yml`（`Generate vcdiff delta patch (N-UPD-004)` 段） |
| 发布脚本 | `tools/publish_release.py:287-468,549-711`；`tools/make_vcdiff.py` |
| 门禁 | `tools/local_gate.sh:15-49`；`tools/spec_lint.py`；`tools/ui_text_budget.py`；`tools/validate_patch_channel.py`；`.github/workflows/ci.yml:182-222` |
| 通道事实 | 发布仓 `version.json`、`patches.json`、`HOT_UPDATE.md`；主仓 `docs/UPDATE_CHANNEL.md` |
| 官方 API 依据 | Android Developers `LinearWavyProgressIndicator`（determinate `stopSize` 默认 `WavyProgressIndicatorDefaults.LinearTrackStopIndicatorSize`）[citation:2]；`ProgressIndicatorDefaults.drawStopIndicator` / `LinearTrackStopIndicatorSize` [citation:3] |

## 附录 C · 关键代码骨架（供实施直接对照）

```kotlin
// core:update / UpdateModeResolver.kt（纯 JVM，零 IO）
fun resolve(mode: UpdateMode, r: UpdateCheckResult.Available,
            delivery: DeliveryInfo? = null, baseApkAvailable: Boolean = true): UpdatePlan {
    val chain = r.patchChain
    val chainUsable = chain.isNotEmpty()
        && chain.all { !it.baseSha256.isNullOrBlank() && !it.targetSha256.isNullOrBlank() }
        && chain.last().toTag == r.manifest.resolvedTag
        && baseApkAvailable
    val hasFull = r.manifest.download != null
    return when (mode) {
        UpdateMode.FULL -> if (hasFull) UpdatePlan(FULL_APK, mode)
                          else UpdatePlan(UNAVAILABLE, mode, reason = "通道未发布整包资产")
        UpdateMode.PATCH -> if (chainUsable) UpdatePlan(PATCH_CHAIN, mode, chain)
                           else UpdatePlan(UNAVAILABLE, mode, reason = "通道暂无增量补丁资产")
        // 0.3 成本守卫：链可用但合计字节 ≥ 整包 → 整包更省流量
        val chainCostlier = chainUsable && chain.sumOf { it.sizeBytes } >= fullSizeBytes
        UpdateMode.AUTO -> if (chainUsable && !chainCostlier) UpdatePlan(PATCH_CHAIN, mode, chain,
                                   allowSilentFallback = true)
                          else if (hasFull) UpdatePlan(FULL_APK, mode,
                                   allowSilentFallback = true,
                                   reason = if (chainCostlier) REASON_CHAIN_COSTLIER_THAN_FULL else null)
                          else UpdatePlan(UNAVAILABLE, mode, reason = "通道暂无可用更新资产")
    }
}
```

```yaml
# auto-release.yml delta 步（片段）
- name: Generate vcdiff delta patch (N-UPD-004)
  continue-on-error: ${{ env.DELIVERY_MODE != 'patch' }}
  run: |
    if [ "$DELIVERY_MODE" = "full" ]; then echo "skip=1" >> "$GITHUB_OUTPUT"; exit 0; fi
    # …既有 make_vcdiff / 聚合腿逻辑…
    # patch 模式：任何失败 exit 1（红灯）；auto 模式：exit 3（被吸收，诚实整包）
```

```json
// version.json 新增可选字段（旧客户端 ignoreUnknownKeys 忽略）
"delivery": { "patch": true, "full": true, "patchFromTag": "v0.12.21" }
```

> 本档为「完整修复方案 spec」，未对克隆仓库做任何写入；实施时按 §8 WBS 小步提交、以 GitHub Actions 为唯一合并判决。
