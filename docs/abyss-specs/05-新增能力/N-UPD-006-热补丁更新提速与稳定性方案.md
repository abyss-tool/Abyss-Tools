# N-UPD-006 · 热补丁更新提速与稳定性方案（通道止血）

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 / 整改方案）
> 状态：**P0 + P1 已实现（发布侧止血闭环 + 热索引滚动窗口 + 客户端归因与基线采集；P2–P4 待 Phase 0 现网基线后实施）** ｜ 优先级：**P0/P1** ｜ 承载形态：**发布侧工具 + 工作流 + `core:update` 纯 JVM + 门禁**
> 基线：**2026-12-25** —— 开发仓 `main`（v0.12.138 / versionCode 307），发布仓通道 v0.12.138；证据 = 发布仓 `version.json` / `patches.json` 实测 + auto-release Actions 日志（run 51516201399 … 51724833255）
> 章节结构沿用 `N-ENG-008` 的 8 章 + FR/AC + WBS 纪律；每条 FR 至少一条 AC 或自动化用例覆盖。

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-UPD-006` |
| 所属域 | 新增能力（更新链 / 分发） |
| 承载形态 | 发布侧工具（make_vcdiff / delta_legs / publish_release / channel_reachability_gate）+ 工作流（auto-release / release / delta_repair）+ `core:update` 纯 JVM + local_gate 第 29 / 30 步 |
| 当前状态 | P0 + P1 已实现（v0.12.x）：发布后可达性门禁 + 未解释失败自动补发 + 诚实 skipReason + 基座窗口 N=8 + 热索引滚动窗口 ≤ 32 KiB + 客户端窗口外归因 / 校验与合成耗时采集；`update.fast.batch` / `update.fast.index304` 以默认关闭的开关落地；P2（镜像健康度与竞速）/ P3（分片、内容身份续传、流式摘要）/ P4（预热、五阶段进度）待 Phase 0 基线 |
| 优先级 / 里程碑 | P0 / P1 止血 · M4；P2–P4 待基线标定 |
| 组织与基线 | abyss-tool/Abyss-Tools main；发布仓 abyss-tool/Abyss-Tools-Release |
| 标签 | 热补丁 · 差分链 · 通道可达性 · 滚动窗口 · 协商缓存 · fail-closed |

## 0. 摘要（先读这一段）

**结论先行：v0.12.138 的「热补丁用不了」不是客户端下载慢，而是这一版的差分被体积门禁拒发后，发布流水线把失败静默吸收了。**

发布仓 `version.json` 当前 `patch = null`、`delivery.patch = false`；`patches.json` 有 416 条真实差分腿、145 个 tag，但没有任何一条 `toTag == v0.12.138` 的入边，全部用户被判 `FULL_APK`，下载 26,102,006 B（24.89 MiB）整包。

与初版方案稿「差分通道长期停摆」的判断不同，**Actions 日志给出了更精确的图景**：

| 版本 | 直达差分 | 聚合腿 | 结论 |
| --- | --- | --- | --- |
| v0.12.131 – v0.12.137 | ✓ 每版就绪（33.7% – 34.8%） | ✓ 每版 3 条 | 通道正常 |
| **v0.12.138** | ✗ 体积门禁未过：15,879,054 B / 26,102,006 B = **60.8%** > 50% | **未执行** | latest 入边 = 0 |

即：差分链只在最后一跳断了一次，但两处结构性缺陷把这一次拒绝放大成了「全量历史基座断链 + 无人知晓」：

1. **直达腿失败即短路**：旧 `auto-release.yml` 内联脚本在直达腿 `exit 3` 时整步退出，聚合腿循环从未执行（即便 N-2 … N-8 基座的差分可能仍在门禁之内）；
2. **失败一律静默**：`continue-on-error` 吸收全部非零退出，「网络 / API 失败」与「体积门禁拒绝」同为 exit 3，发布日志只有一行 warning；发布后没有任何一处校验「最新版到底有没有差分入边」。

叠加一项放大器：`patches.json` 已膨胀到 **217,585 B**（416 腿），每次检查更新全量拉取。

**本批交付（P0 + P1）**：

- **发布侧止血闭环**：`delta_legs.py` 逐腿编排（直达腿失败不再短路聚合腿，基座窗口 N=8）→ `make_vcdiff.py` 退出码分流（3 = 诚实跳过，4 = 未解释失败并自动重试一次）→ `publish_release.py` 写入 `channelHealth`（只接受诚实 `skipReason`）→ **发布后可达性门禁** `channel_reachability_gate.py` 裁决 HEALTHY / DEGRADED / BROKEN → 未解释失败同一作业内自动补发（`delta_repair.sh`）→ 仍 BROKEN 则红灯 + 自动开 Issue；
- **热索引滚动窗口**：只保留最近 8 个目标版本的腿 + 紧凑序列化 + 32 KiB 兜底，被淘汰的腿带签名归档到 `patches/archive/<yyyyQq>.json`。实测同内容索引 175,903 B → 25,503 B（腿 388 → 52）；
- **客户端**：窗口外基座的诚实归因（「版本跨度过大，建议整包」）、BFS 访问集上限与窗口对齐（64 → 32）、整包校验耗时 / 补丁合成耗时 / `T_check` / `D_ratio` 进 `UpdateTracer.summary()`（Phase 0 基线采集）；`update.fast.batch`（清单并发验签）与 `update.fast.index304`（协商缓存，CDN 实测支持 `If-None-Match` → 304）以**默认关闭**的开关落地。

信任锚一寸不降：清单仍同源成对原始字节验签（B-04），资产仍强制 SHA-256，域仍过白名单，发布者指纹 / 同签名门禁不动。

## 1. 现状链路、量化基线与目标

### 1.1 一次「检查 → 下载安装」的时序（v0.12.138 基线）

```
SettingsScreen.checkUpdate
  └─ UpdateManager.plan → UpdateChecker.check
       ├─ SignedHttpTransport.getSigned(version.json)      [同源成对 GET ×2，逐源串行]
       └─ resolvePatchChain → fetchPatches
            └─ getSigned(patches.json)                     [同源成对 GET ×2，217 KB 全量]
  └─ UpdateModeResolver.resolve：链空 → FULL_APK
       └─ downloadWholePackage → downloadVerifiedApk（单连接 .part + Range → 全盘 SHA-256）

发布侧：auto-release.yml（push main 即发版）
  └─ Generate vcdiff delta patch：直达腿 exit 3 → 整步退出（continue-on-error 吸收）
  └─ publish_release.py --delivery-mode auto：patch=null / delivery.patch=false
  └─ 写后自检（不含「latest 是否可达」）
```

### 1.2 实测基线（2026-12-25）

| 指标 | 实测值 | 来源 |
| --- | --- | --- |
| `latest` / `versionCode` | v0.12.138 / 307 | 发布仓 `version.json` |
| 整包 `sizeBytes` | 26,102,006 B（24.89 MiB） | `version.json.download` |
| `patches[]` / `aggregates[]` | 416 / 0 | `patches.json` |
| 差分体积比 min / 中位 / max | 0.048 / 0.171 / 0.412 | `channel_reachability_gate.py --remote` |
| `toTag == latestTag` 的腿 | **0** | 同上（判定 BROKEN） |
| 窗口 8 基座可达率 | **0 / 8** | 同上 |
| 热索引体积 | 217,585 B（上限 32,768 B） | 同上 |
| v0.12.138 直达差分比例 | 0.608（被 0.5 门禁拒发） | auto-release run 51724833255 步骤日志 |
| v0.12.139 首次新流水线运行 | 直达腿 138 → 139 就绪（34.8%）；131–137 → 139 的 7 条聚合腿全部 0.609，被门禁诚实拒发；热索引 13,711 B；门禁 DEGRADED（1/8 基座可达，均可解释） | run 51739695288 + 发布仓 `channel-health.json` |
| v0.12.131–137 差分 | 每版直达 + 3 聚合腿，比例 0.337–0.411 | run 51516201399 … 51691266441 |
| 清单 CDN 协商缓存 | `raw.githubusercontent.com` 响应 `ETag`，`If-None-Match` 命中回 **304**，`cache-control: max-age=300` | curl 实测 |

### 1.3 SLO（Phase 0 采集现网基线后逐项锁定，禁止编造）

| 指标 | 定义 | 目标 |
| --- | --- | --- |
| `R_reach` | `latestTag` 入边 ≥ 1 ∧ 窗口 8 基座可达率 | 未解释断链 = **0**；诚实跳过（体积门禁）登记率 100% |
| `M_index` | `patches.json` 字节数 | ≤ 32 KiB（构造性保证：`apply_index_window` 兜底裁剪） |
| `D_ratio` | 相邻版本实际下载字节 / 整包 | ≤ 0.5（体积门禁），落点贴近实测中位 0.171 |
| `T_check` | 检查开始 → 清单裁决完成 | P95 ≤ 2.5 s（基线采集中） |
| `verify_ms` | 下载结束 → 摘要校验完成 | 基线采集中（流式摘要为 P3） |
| `fallback_rate` | 增量失败回退整包比例 | ≤ 5% |

### 1.4 目标 / 非目标 / 不变量

**目标**：G1 通道止血（发布侧闭环，最高优先）｜G2 清单进入 32 KiB 预算｜G3 Phase 0 基线可采集（校验 / 合成耗时）｜G4 提速开关逐项默认关、可 A/B。

**非目标**：不取消清单 detached 验签（`N-SEC-001`）、资产 SHA-256、域白名单（SEC-002）、发布者指纹、同签名门禁；不改 `abyss-patch-v1` 数据补丁信任层（`ADR-011`）；不引入新第三方运行时库；本批不改镜像缺省序（主受众为大陆网络，见 `MirrorCatalog.forAsset` 注释）。

**不变量**：坏数据 / 非法版本 / 签名不符一律 fail-closed；清单先验签原始字节再解析；镜像只做通路不做信任源（`ADR-008`）；`core:update` 纯 JVM 零 Android 依赖（ARC-008）；CI 与本地同一门禁（`N-ENG-001`）。

## 2. 总体设计

```
L0 发布侧   make_vcdiff.py（改：双判据 + 退出码分流 + 结构化 skipReason）
            delta_legs.py（新：逐腿编排，直达腿失败不短路聚合腿，N=8 基座）
            publish_release.py（改：滚动窗口 + 归档 + channelHealth + --repair-delta）
            channel_reachability_gate.py（新：发布后门禁 / 通道体检）
            delta_repair.sh（新：补发脚本，自动补发与 delta_repair.yml 共用）
            auto-release.yml / release.yml（改）/ delta_repair.yml（新）
L1 通道契约 version.json + channelHealth{latestTag, ingress, aggregates, skipReason}（可选字段，签名覆盖）
            patches.json 滚动窗口 + 紧凑序列化；patches/archive/<yyyyQq>.json（签名归档）
L2 客户端   UpdateChecker：窗口外归因 chainNote；批量并发（update.fast.batch，默认关）
            SignedHttpTransport + ManifestCache：协商缓存（update.fast.index304，默认关）
            UpdateManager → eventListener：VERIFY_COMPLETED / PATCH_SYNTHESIZED
            UpdateTracer.summary()：checkMs / verifyMs / patchSynthMs / dRatio
L3 门禁     local_gate [15/30] 契约门禁（入边 / 索引体积 / 双判据镜像）
            [29/30] 可达性门禁（健康夹具）· [30/30] 通道策略基线
```

**设计原则**：

1. **先让通道可观测，再谈提速**：发布后门禁把「有没有补丁、为什么没有」变成每次发布必答的结构化结论。
2. **红灯只留给「没人能解释为什么没有补丁」**：体积门禁诚实跳过是设计内行为（`ratio-over-gate`），判琥珀并登记 `skipReason`；网络 / 编码失败不得冒充诚实跳过，必须红灯。
3. **通路扩展 ≠ 信任扩展**：协商缓存只在同源成对验签通过后写入，命中前对缓存字节对重新验签；伪造 304 的镜像并不比能回放旧字节对的镜像更强。
4. **逐项开关、默认关闭、行为等于基线**：`N-UPD-004` v3「无证据全量内置、再无证据全量下线」的教训制度化。

## 3. 详细设计

### 3.1 P1 · 发布侧止血闭环

**`tools/delta_legs.py`（新）**：读通道现值 → 基座 = `[通道上一版] + 最近 7 个更早 Release tag`（SemVer 降序，剔除本次 tag / 更新 tag / 非法 tag；上限 8 = `aggregates[]` 窗口上限）→ 并发逐腿调用 `make_vcdiff.py` → 未解释失败（exit 4）退避后重试一次 → 产出 `delta-report.json` 与 step outputs（`patch_file` / `extra_bundle` / `skip_reason` / `transient`）。`delivery_mode=patch` 下直达腿未就绪即 exit 1（红灯拒发语义不变）。

**`tools/make_vcdiff.py`（改）**：

- 体积门禁双判据 `size_gate()`：`ratio ≤ 0.5 ∧ savedBytes ≥ 4 MiB`（阈值单点，`validate_patch_channel.py` 直接引用）；
- 退出码：`0` 就绪 / `3` 诚实跳过（体积门禁、无基线）/ `4` 未解释失败（基 APK 拉取的网络或 API 瞬时错误、编码 / 自验失败、基摘要不符）/ `1` 环境错误；
- `--skip-reason-out` 输出结构化原因；未产出的差分文件一律删除（防被拒补丁被当资产上传）。

**`tools/publish_release.py`（改）**：

- `apply_index_window()`：见 §3.2；
- `channelHealth`：`{latestTag, ingress, aggregates, skipReason, aggregateSkips}` 随 `version.json` 签名（`aggregateSkips` = 聚合腿诚实跳过汇总，由 `delta_legs.py` 产出）；`skipReason` 只接受 `make_vcdiff.HONEST_REASONS ∪ {delivery-mode-full}`，其余一律 `die()`（未解释失败不得登记为已解释降级）；
- 写后自检新增：热索引回读 ≤ 32 KiB、`channelHealth.ingress` 与热索引真实入边数逐条对账；
- `--repair-delta`：对通道现值补发差分腿 —— APK 摘要 / 体积沿用通道登记值（不重传），只上传差分资产并重签 `version.json` / `patches.json`，不动 `changelog.json`。

**`tools/channel_reachability_gate.py`（新）**：判据 S1 tag 一致 / S2 结构（字段、64hex、重复、环）/ S3 交付声明一致 / S4 热索引 ≤ 32 KiB / S5 资产回读（latest 入边的腿，Release 资产 digest == 清单 sha256）+ 入边与窗口可达性（基座以 Release 发布历史为准，防止「全部腿被拒的版本从索引里消失」成为门禁盲区）。

| 裁决 | 条件 | 作业表现 |
| --- | --- | --- |
| HEALTHY | 入边 ≥ 1 ∧ 窗口 8 基座全部可达 ∧ 无结构性失败 | 绿 |
| DEGRADED | 入边 ≥ 1 但窗口内有不可达基座，或入边为 0 且带诚实 `skipReason`。不可达基座按 `channelHealth.skipReason` + `aggregateSkips` 对账，差额为「未解释」 | 琥珀（warning + Summary + 报告），不红；存在未解释不可达基座且差分腿曾出现未解释失败时触发自动补发 |
| BROKEN | 结构性失败，或入边为 0 且无诚实 `skipReason` | 红：自动补发（仅未解释失败）→ 复检 → 仍 BROKEN 则开 Issue + 作业失败 |

体检报告写入发布仓 `channel-health.json`（诊断文件，不签名，客户端不读）。

**工作流**：`auto-release.yml` / `release.yml` 差分步改调 `delta_legs.py`，发布后新增门禁 / 自动补发 / 复检步骤；`auto-release.yml` 另有 Issue 步骤（`issues: write`，同 tag 已有则追评）与「最后一步才让作业变红」的收口（整包已发布可用，红灯只表示差分通道未解释断链）。`delta_repair.yml`（`workflow_dispatch`）供人工 / 事后补发并复检。

### 3.2 P1 · 热索引滚动窗口与归档

`patches.json` 只保留最近 `INDEX_WINDOW_TAGS = 8` 个目标版本的腿；紧凑序列化（`separators=(",", ":")`）；仍超过 `MAX_INDEX_BYTES = 32 KiB` 时继续淘汰最老目标版本，直到达标或只剩 `latestTag`（本版腿永不裁剪，此时如实超限交门禁）。`patches[]` / `aggregates[]` 条目不再写 `compression`（客户端 `PatchInfo` 已忽略；工艺信息保留在 `version.json.patch`）。

| 场景 | 腿数 | 字节数 |
| --- | --- | --- |
| 发布仓 v0.12.130 快照，全量索引（紧凑） | 388 | 175,903 B |
| 同快照，滚动窗口后 | 52 | 25,503 B |
| 稳态（最近 30 版 × 8 腿）窗口后 | 64 | 30,645 B |

被淘汰的腿合并进 `patches/archive/<yyyyQq>.json`（`abyss-patches-archive-v1`，带 `.minisig`，`(fromTag, toTag)` 去重，已有条目优先）—— 只作考古与长尾升级按需取，客户端热路径不读。

**长尾用户语义**：当前版本不在窗口内 → 客户端无出边 → 诚实回退整包，`chainNote` = 「当前版本不在增量补丁窗口内（版本跨度过大），请使用整包更新」；PATCH 档的人话原因优先取该归因。绝不猜链。

### 3.3 P1 · 清单批量并发验签（`update.fast.batch`，默认关）

`SignedHttpTransport.getSignedBatch(urls)`：清单之间并发（`Dispatchers.IO`），单份内部仍是「同源 → 成对 → 原始字节验签」；任一份失败整批 fail-closed。`UpdateChecker.check` 开启时一次取回 `version.json` + `patches.json`，链解析复用同批原文（不再发起第二轮请求）。已知代价：`UpToDate` 分支会多取一份索引（协商缓存开启后为 304 级往返）。

### 3.4 P1 · 清单协商缓存（`update.fast.index304`，默认关）

`HttpTransport.getBytesConditional(url, etag)` 原语（默认实现忽略 etag，恒 200；`OkHttpTransport` 发送 `If-None-Match`）。`SignedHttpTransport` 在镜像路由路径上：304 一侧取缓存字节、200 一侧取响应字节，构成同一时刻的连贯字节对后验签；通过即返回并缓存带 ETag 的一侧。字节对不连贯或验签不过（本地缓存被改、CDN 错配）→ 作废缓存并在本源无条件重拉整对；纯 200/200 验签不过仍按基线直接换源。`ManifestCache`：URL 的 SHA-256 为键，先写临时文件再原子改名，任何读写异常按未命中处理。

### 3.5 P2–P4 · 待 Phase 0 基线后实施（本批不做）

| 项 | 不做的原因 | 前置条件 |
| --- | --- | --- |
| 镜像健康度评分与冷启竞速 | 主受众为大陆网络，缺省序「反代在前」有明确依据；评分权重（TTFB / 吞吐 / 成功率 / 地域）无现网数据可标定 | 三地域（大陆 / 海外 / 弱网）`T_check` / `R_eff` 基线 |
| 条件式分片下载 | 触发阈值（单连接吞吐 < 500 KB/s 等）为初值，未实测；跑满链路上并发反更慢（N-UPD-004 §4.3 实测 0.72×） | 同上 |
| `.part.meta` 内容身份续传 | 需要完整的 ETag / Last-Modified / 416 夹具矩阵与真机中断续传回归 | QA-003 真机回归窗口 |
| 流式摘要 | 收益 = 省一次整包全盘读，量级待 `verify_ms` 基线确认 | 本批已采集 `verify_ms` |
| 闲时预热 / 五阶段单调进度 | 涉及设置页 UI 与文案预算，需单独评审 | P3 传输健壮性落地后 |

## 4. 安全与信任链逐条对照

| 不变量 | 本方案如何保持 | 回归用例 |
| --- | --- | --- |
| 清单原始字节验签（N-SEC-001 / B-04） | 批量化只改并发度；协商缓存命中前对缓存字节对重新验签；纯 200/200 验签不过的换源序列与基线逐请求一致 | `SignedHttpTransportFastTest`（批量 fail-closed / 双 304 / 单 304 / 缓存篡改 / 源异常 304）、`SignedHttpTransportTest` 既有 9 例 |
| 资产 SHA-256 强制 | 发布侧每个差分资产上传后回读 digest（沿用 `verify_uploaded_asset`）；门禁 S5 对 latest 入边资产再对账 | `publish_release --self-test` 资产回读四路；门禁自测「资产缺失 / 摘要不符」 |
| 镜像只做通路（ADR-008） | 协商缓存不新增信任面；域白名单与重定向落点复检不变 | 门禁自测、`MirrorPolicyTest` |
| 诚实降级、不静默吞错 | 未解释失败不得登记 `skipReason`（`normalize_skip_reason` fail-closed）；BROKEN 必红灯 | `publish_release --self-test`「未解释失败被拒」；`delta_legs --self-test` |
| 纯 JVM 可测边界（ARC-008） | 新增逻辑全部在 `core:update` 纯 JVM；Android 侧仅装配（偏好读取、缓存目录、tracer 挂接） | `UpdateCheckerWindowTest` / `ManifestCacheTest` / `UpdateManagerEventsTest` |

## 5. 功能需求（FR）

| 编号 | 需求描述（原子、可验证） |
| --- | --- |
| FR-001 | 每版发布对最近 N=8 个基座（直达 1 + 聚合 7）逐腿生成差分；任一腿失败不得阻断其余腿。 |
| FR-002 | 体积门禁 = `ratio ≤ 0.5 ∧ savedBytes ≥ 4 MiB`，阈值单点定义于 `make_vcdiff.py`，契约门禁直接引用。 |
| FR-003 | 差分未产出必须输出结构化原因；只有诚实原因（体积门禁 / 无基线 / 显式整包）可登记为 `channelHealth.skipReason`。 |
| FR-004 | 每次发布后必须对真实通道执行可达性门禁；入边为 0 且无诚实原因必须红灯并开 Issue。 |
| FR-005 | 未解释失败导致的 BROKEN 必须在同一作业内自动补发一次并复检。 |
| FR-006 | `patches.json` 只含最近 8 个目标版本的腿且 ≤ 32 KiB；被淘汰的腿进带签名的季度归档，不丢失。 |
| FR-007 | `channelHealth.ingress` 必须与热索引真实入边数一致（写后自检对账）。 |
| FR-008 | 客户端对窗口外基座诚实回退整包并给出「版本跨度过大」归因；BFS 访问集上限与窗口对齐（32）。 |
| FR-009 | `update.fast.batch` / `update.fast.index304` 默认关闭；全关时请求序列与基线逐请求一致。 |
| FR-010 | 协商缓存只在同源成对验签通过后写入；命中前重新验签；字节对不连贯时无条件重拉整对。 |
| FR-011 | `UpdateTracer.summary()` 输出 `checkMs` / `verifyMs` / `patchSynthMs` / `dRatio`；事件经 `UpdateManager.eventListener` 汇出，未挂接时行为不变。 |
| FR-012 | 门禁脚本自带 `--self-test` 并纳入 local_gate（第 15 / 29 / 30 步）与 CI 同源入口。 |

## 6. 验收标准（AC）

| 编号 | 验收条件 | 覆盖 FR | 自动化 |
| --- | --- | --- | --- |
| AC-001 | 直达腿被门禁拒发时聚合腿仍生成，报告登记 `skipReason=ratio-over-gate` | 001 / 003 | `delta_legs --self-test`「直达腿被门禁拒：聚合腿仍就绪」 |
| AC-002 | ratio 0.608 被拒；比例 0.486 且省流 3.6 MiB 被拒；比例 0.412 且省流 14.7 MiB 通过 | 002 | `make_vcdiff --self-test`、`validate_patch_channel --self-test` |
| AC-003 | 未解释失败不登记 `skipReason` 并计数为 1 | 003 | `delta_legs --self-test`、`publish_release --self-test` |
| AC-004 | 夹具「入边 0 无原因 / 入边 0 + 诚实原因 / 资产缺失 / 资产摘要不符 / 声明失真 / 重复 / 有环 / 索引超限 / tag 漂移 / 窗口部分不可达」裁决分别为 BROKEN / DEGRADED / BROKEN / BROKEN / BROKEN / BROKEN / BROKEN / BROKEN / BROKEN / DEGRADED | 004 | `channel_reachability_gate --self-test`（15 例） |
| AC-005 | 补发后 `patch` / `delivery` / `channelHealth.ingress` 同步改写，APK 未重传、changelog 未改；非最新版补发被拒 | 005 | `publish_release --self-test` 发布仿真 ④ ⑤ |
| AC-006 | 正常发布后热索引紧凑且 ≤ 32 KiB，本版腿全部保留，被淘汰历史腿全部进归档并带签名 | 006 | 发布仿真 ①；`bench_update --self-test` |
| AC-007 | `channelHealth.ingress` 被篡改时写后自检拒绝 | 007 | 发布仿真 ⑥ |
| AC-008 | 窗口外基座链为空且 `chainNote` 为窗口外文案；有出边但不可达为「补丁链不可达」文案；PATCH 档原因取归因 | 008 | `UpdateCheckerWindowTest`、`UpdateModeResolverTest` |
| AC-009 | 开关关闭时不读不写缓存、请求不带 `If-None-Match`；批量失败整批 fail-closed | 009 | `SignedHttpTransportFastTest` |
| AC-010 | 双 304 复用且不下发响应体；单 304 只重下发变化的一侧；缓存篡改后无条件重拉；源对无条件请求回 304 按源失败 | 010 | `SignedHttpTransportFastTest`、`ManifestCacheTest` |
| AC-011 | summary 四项指标由事件正确导出；监听抛错不影响下载 | 011 | `UpdateTracerTest`、`UpdateManagerEventsTest` |
| AC-012 | `local_gate.sh --jvm` 30 步全绿，CI `manifests` 任务同一入口 | 012 | 本地门禁实跑 |

真机回归（QA-003，Android 15 / 16 各一台，本批待执行）：相邻版本 / 跨 3 版 / 跨 8 版 / 跨 9 版以上升级；`update.fast.batch` 与 `update.fast.index304` 各自开启后的检查更新；发布后观察 `channel-health.json` 裁决。

## 7. 实施计划（WBS）与改动清单

| 阶段 | 交付 | 状态 |
| --- | --- | --- |
| **P0 基线** | `UpdateTracer.summary()` 四项指标 + `UpdateManager.eventListener` + `channel_reachability_gate.py`（体检报告）+ `bench_update.py`（通道策略基线） | ✅ 已实现 |
| **P1 止血** | `delta_legs.py` + `make_vcdiff.py` 双判据与退出码 + `publish_release.py` 滚动窗口 / 归档 / `channelHealth` / `--repair-delta` + 门禁 / 自动补发 / Issue 工作流 + `delta_repair.yml` + 客户端窗口外归因 + 两个默认关闭的提速开关 | ✅ 已实现 |
| **P2 调度与镜像** | `MirrorHealthStore` + 竞速 + 缺省序复核 | ⏸ 待 Phase 0 基线 |
| **P3 传输健壮** | `.part.meta` + 条件式分片 + 流式摘要 + 逐跳可恢复合成 | ⏸ 待 Phase 0 基线 |
| **P4 体验与收口** | 预热 + 五阶段单调进度 + 灰度 | ⏸ 待 P3 |

### 7.1 文件改动清单

**新增**：`tools/delta_legs.py`、`tools/channel_reachability_gate.py`、`tools/bench_update.py`、`tools/delta_repair.sh`、`tools/fixtures/channel-healthy/*`、`.github/workflows/delta_repair.yml`、`core/update/.../UpdateFastFlags.kt`、`core/update/.../ManifestCache.kt`、测试 `SignedHttpTransportFastTest.kt` / `UpdateCheckerWindowTest.kt` / `ManifestCacheTest.kt` / `UpdateManagerEventsTest.kt`。

**修改**：`tools/make_vcdiff.py`、`tools/publish_release.py`、`tools/validate_patch_channel.py`、`tools/local_gate.sh`、`tools/landmarks.txt`、`.github/workflows/{auto-release,release,ci}.yml`、`core/update/.../{HttpTransport,SignedHttpTransport,MirrorRouter,UpdateChecker,UpdateManager,UpdateTracer,UpdateEvent,UpdateModeResolver}.kt`、`app/.../AbyssApplication.kt`、`feature/settings/.../SettingsScreen.kt`（tracer 挂接一行）、`docs/UPDATE_CHANNEL.md`、`docs/abyss-specs/SPEC-INDEX.md`、`README.md`。

### 7.2 风险与未决问题

| 风险 / 未决 | 说明与缓解 |
| --- | --- |
| **体积门禁 0.5 与「入边 ≥ 1」在构造上互斥** | 差分 > 50% 整包时按纪律整包交付。v0.12.138 实测 60.8%：接受它可省 39% 流量，但合成开销（基 APK 全盘摘要 + 解码 + 目标摘要复核）需要 `patchSynthMs` 基线才能裁决「是否真的更快」。本批把该决策所需数据（合成耗时 / 校验耗时 / `D_ratio`）接入 `UpdateTracer`；是否放宽到 0.6–0.7 属产品决策，待基线数据后单独评审（阈值改动只动 `make_vcdiff.DEFAULT_MAX_RATIO` 一处） |
| 每版 8 条腿的发布时长与存储 | 差分腿生成并发 4；发布时长增加约 1–2 分钟；每版差分资产约 65 MB。窗口外腿的 Release 资产不删除（历史归档清单仍引用） |
| 首次启用滚动窗口会一次性归档约 350 条历史腿 | 一次 `patches.json` 写入即完成（217 KB → 约 30 KB）；旧客户端只是可走的腿变少，无解析风险（`ignoreUnknownKeys`，字段不变） |
| 协商缓存依赖镜像正确处理 `If-None-Match` | 默认关闭；字节对不连贯时无条件重拉整对，镜像回错 304 至多多一次往返 |
| 批量模式在 `UpToDate` 分支多取一份索引 | 已知代价；协商缓存开启后降为 304 级往返 |

## 8. 附录：复现

```bash
# 发布后门禁 / 通道体检（对线上真实通道）
RELEASE_TOKEN=<发布仓只读 PAT> python3 tools/channel_reachability_gate.py --remote

# 通道策略基线（发布仓快照）
python3 tools/bench_update.py --release-dir <发布仓快照目录> --window 16

# 全部门禁（含第 15 / 29 / 30 步与各脚本 --self-test）
bash tools/local_gate.sh --jvm
```

关键证据：auto-release run 51724833255（v0.12.138，`[make_vcdiff] ⏭ 体积门禁未过：差分 15879054 B > 50% × 整包 26102006 B`，随后 `Process completed with exit code 3`）；run 51516201399 … 51691266441（v0.12.131–137 差分正常）。
