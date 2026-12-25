# 更新通道规范（docs/UPDATE_CHANNEL.md）

> 对齐 Android-Guru-Agent-Release 的热更新体系设计；本仓是**开发仓侧**
> 的客户端契约与规范。发布仓侧手册见 Abyss-Tools-Release/HOT_UPDATE.md。

## 通道文件（发布仓 main 分支根）

### version.json —— 客户端检查更新的固定读取点

```json
{
  "schema": "abyss-version-v1",
  "versionName": "0.1.0",
  "versionCode": 1,
  "tag": "v0.1.0",
  "publishedAt": "2026-10-30T12:00:00Z",
  "notes": "……",
  "download": { "url": "…", "sizeBytes": 0, "sha256": "…" },
  "patch": { "fromTag": "v0.0.9", "toTag": "v0.1.0", "url": "…", "sizeBytes": 0, "sha256": "…" }
}
```

- `download` / `patch` 可空（框架预览期常态）：客户端视为「有新版本但
  资产未发布」，给出人话提示。
- `tag` 缺省按 `v{versionName}` 推导；`versionName` 必须是合法 SemVer。

### patches.json —— 跨版本链式增量索引

```json
{
  "schema": "abyss-patches-v1",
  "latestTag": "v0.1.0",
  "patches": [
    { "fromTag": "v0.0.9", "toTag": "v0.1.0", "url": "…", "sizeBytes": 0, "sha256": "…" }
  ]
}
```

### changelog.json —— 版本叙事（设置页 / 更新弹层消费）

```json
{
  "schema": "abyss-changelog-v1",
  "generatedAt": "2026-10-31T01:55:29Z",
  "latest": {
    "versionName": "0.1.1",
    "versionCode": 2,
    "tag": "v0.1.1",
    "date": "2026-10-31",
    "title": "v0.1.1 —— ……",
    "notes": ["要点一", "要点二"],
    "markdown": "## v0.1.1\n- 要点一",
    "releaseUrl": "https://github.com/abyss-tool/Abyss-Tools-Release/releases/tag/v0.1.1"
  },
  "history": [ { "…": "旧版本 latest 条目下沉" } ]
}
```

客户端 `UpdateManager.fetchChangelog()` 拉取；设置页「更新日志」弹层渲染
`entries`（latest 置顶 + history）。`markdown` 与 `notes` 内容一致，渲染端
按能力选择。

## 下载镜像系统（v0.7.0 起）

国内裸连 GitHub（Release 资产 / raw 文本）极不稳定。v0.7.0 起所有远端
拉取（更新检查 / 插件索引 / APK 与补丁下载）经 `MirroredTransport` 走
镜像链：

- **镜像目录**（`core:common MirrorCatalog`）：ghfast.top / ghproxy.net /
  gh-proxy.com / ghproxy.cn（PREFIX 反代，双形态）+ raw.gitmirror.com
  （raw 域等价替换）+ GitHub 直连（恒为兜底）。
- **延迟实测**（插件中心「测速」）：对真实资产路径 HEAD + Range 探测
  TTFB，全镜像并发，结果驱动「自动（延迟择优）」排序。
- **回退链**：下载按镜像序逐个尝试，单镜像失败自动换下一个（2 分钟
  失败冷却记忆防全链重复超时）；直连恒在链尾兜底。
- **信任锚不松动**：镜像域收敛在 `FetchHostPolicy` 白名单（PREFIX 形态
  递归校验内嵌的 GitHub 白名单 URL）；一切资产仍强制 SHA-256 校验
  （fail-closed）—— 镜像被劫持最多表现为「下载失败 / 校验不过」，
  不可能植入被篡改的载荷。
- **设置页镜像可选（N-UPD-005，v0.12.23 起）**：更新分区「下载通道」卡
  （MirrorPickerCard）与插件中心共用 `settings.downloadMirror` 偏好与
  `probeCache` 探测缓存 —— 自更新场景不再需要绕道插件页切镜像。
- **新域准入流程（ADR-016 方案 A）**：候选经双形态实测准入才可入
  `MirrorCatalog`（准入工具 `.github/workflows/mirror-probe.yml`，判据 =
  HEAD+Range 双形态可达且 TTFB ≤ 1.5s；连续 24h 不可达按目录纪律下架，
  PR 删除即可、持久化偏好未知 id 经 `byId → null` 回退自动模式不炸）；
  远端动态下发域继续禁止。

## 自动发布（v0.7.0 起，auto-release.yml）

每次 PR 合并（push 到 main）自动发版：版本推进（AppInfo 未发布的新
VERSION_NAME 原样采用；已发布过则 patch 自动递增，versionCode 恒 =
通道现值 + 1）→ 写回 AppInfo.kt 提交（`[skip ci]` 防自触发）→ 签名
构建 → 发布者指纹门禁 → **双仓发布**：

- 发布仓（Abyss-Tools-Release）：Release + APK 资产 + version.json /
  patches.json / changelog.json 通道三件套（客户端检查更新的固定读取点）；
- 主仓（Abyss-Tools）：同 tag Release + 同 APK 资产（APK 双仓留存，
  不单点在发布仓）。

跳过语义：commit message 含 `[skip release]` → 本次不发布。tag 触发的
手工稳定发布（release.yml）继续并存。

## 发布流水线（v0.1.1 起全自动）

```
开发仓升版（build.gradle.kts ↔ AppInfo 三处同步，CI 门禁校验）
  └ git tag v* && git push --tags
      └ release.yml：assembleRelease（keystore/meng411722.jks 恒定签名）
          └ tools/publish_release.py（RELEASE_TOKEN secret）
              ├ 发布仓创建 GitHub Release + APK 资产（幂等：同名先删）
              ├ version.json：download{url,sizeBytes,sha256} + notes + commitSha
              ├ patches.json：latestTag 滚动
              └ changelog.json：旧 latest 下沉 history，新版本置顶
```

发布要点来源：`docs/release-notes/v<版本>.md`（一行一条）或 dispatch
输入（分号分隔）。

客户端闭环：安装 v0.1.0 的设备 → 设置页「检查补丁更新」→ 发现 v0.1.1
→「下载并安装整包」→ 下载 → SHA-256 校验 → PackageInstaller 安装
（入库 keystore 同签名 → 覆盖安装零冲突）。

## 客户端决策表（core:update UpdateChecker + UpdateModeResolver）

**第一层：检查更新（UpdateChecker 决策表，零改动）**

| 条件 | 结果 |
| --- | --- |
| `latest <= current` | UpToDate |
| `latest > current` 且 `patch.fromTag == 当前 tag` | Available（**直达增量**） |
| `latest > current` 且 patches.json 存在 `当前 tag → latestTag` 可达链 | Available（**BFS 全链**，一次合成到终态） |
| `latest > current` 其余情形 | Available（整包 / 资产未发布） |
| 网络 / JSON / 版本号非法 | Failed（fail-closed，绝不猜测） |

**第二层：模式裁决（N-UPD-005 · UpdateModeResolver 纯函数，v0.12.23 起）**

用户偏好三档 `settings.updateMode`（auto / patch / full，默认 auto = 基线行为），
对 Available 结果 + `baseApk` 可得性产出 `UpdatePlan`（UI 文案 / 按钮形态 /
下载分支 / 诊断事件的单一事实源）：

| 模式 | 链可用（非空 + 每跳双摘要 + 链尾 == latestTag + 基线 APK 可得） | 链不可用 |
| --- | --- | --- |
| AUTO（默认） | PATCH_CHAIN（链各跳 sizeBytes 之和 < 整包；合计 ≥ 整包时成本守卫改走 FULL_APK）；失败自动回退 FULL_APK（诚实降级） | FULL_APK |
| PATCH（优先补丁） | PATCH_CHAIN；失败**不静默回退**，人话原因 + 显式「改用完整包」 | UNAVAILABLE（禁用主按钮 + 人话原因） |
| FULL（完整包覆盖） | FULL_APK（不解析 / 不下载补丁资产） | FULL_APK；无整包资产时 UNAVAILABLE |

## 热补丁通道止血（N-UPD-006，v0.12.x 起）

> 事故基线（2026-12-25，v0.12.138）：直达差分被体积门禁拒发（15.9 MB / 26.1 MB
> = 60.8%）后，发布流水线整步短路 —— 聚合腿循环未执行、失败被
> `continue-on-error` 静默吸收、发布后无人校验「最新版有没有补丁」。结果
> `latest` 入边为 0，全部用户下载整包。详见
> `docs/abyss-specs/05-新增能力/N-UPD-006-热补丁更新提速与稳定性方案.md`。

**发布侧闭环（每次发布必答「有没有补丁、为什么没有」）**：

1. **差分腿编排** `tools/delta_legs.py`：对最近 8 个基座（相邻直达 1 条 +
   N-2 … N-8 聚合 7 条）逐腿调用 `make_vcdiff.py`，任一腿失败不阻断其余腿；
   基 APK 拉取的网络 / API 瞬时失败自动重试一次。
2. **体积门禁双判据**：`ratio ≤ 0.5 ∧ savedBytes ≥ 4 MiB`（阈值单点
   `make_vcdiff.DEFAULT_MAX_RATIO / MIN_SAVED_BYTES`）。未过即诚实跳过，产出
   结构化原因；**只有诚实原因**（`ratio-over-gate` / `saved-bytes-below-min` /
   `no-previous-baseline` / `delivery-mode-full`）可登记为
   `version.json.channelHealth.skipReason`（随清单签名）。网络 / 编码失败属于
   未解释失败，不得登记。
3. **热索引滚动窗口**：`patches.json` 只保留最近 8 个目标版本的腿，紧凑序列化，
   兜底 ≤ 32 KiB（实测 217 KB → 约 30 KB）；被淘汰的腿带签名归档到
   `patches/archive/<yyyyQq>.json`（只作考古与长尾按需取，客户端不读）。
   `patches[]` / `aggregates[]` 条目不再携带 `compression`。
4. **通道健康声明** `version.json.channelHealth = {latestTag, ingress,
   aggregates, skipReason, aggregateSkips}`（可选字段，客户端不读）：`ingress`
   与热索引真实入边数在写后自检逐条对账；`aggregateSkips` 是聚合腿诚实跳过
   的汇总（如 `{"ratio-over-gate": 7}`）。
5. **发布后可达性门禁** `tools/channel_reachability_gate.py`：对已发布的真实
   通道裁决 —— **HEALTHY**（入边 ≥ 1 且窗口 8 基座全部可达）/ **DEGRADED**
   （入边 ≥ 1 但窗口内有不可达基座，或入边为 0 但带诚实 `skipReason`；琥珀
   告警不红。不可达基座按 `skipReason` + `aggregateSkips` 对账，对不上的部分
   计为「未解释」并触发自动补发）/ **BROKEN**（结构性失败，或入边为 0 且无
   诚实原因）。体检报告写入发布仓
   `channel-health.json`。BROKEN 且成因是未解释失败时，同一作业内自动补发
   （`tools/delta_repair.sh` → `publish_release.py --repair-delta`：不重发 APK，
   只上传差分资产并重签清单）；仍 BROKEN 则开 Issue 并让作业失败。
   人工补发入口：Actions → **Delta Repair**（`delta_repair.yml`）。

**客户端语义**：

- 当前版本不在热索引窗口内 → 没有任何出边 → 诚实回退整包，并给出归因
  「当前版本不在增量补丁窗口内（版本跨度过大），请使用整包更新」；索引里有
  出边但到不了最新版 → 「补丁链不可达」。BFS 访问集上限与窗口对齐（32）。
- `UpdateTracer.summary()` 新增 `checkMs`（T_check）/ `verifyMs`（整包摘要
  校验耗时）/ `patchSynthMs`（补丁合成耗时）/ `dRatio`；整包校验与补丁合成
  耗时由 `UpdateManager.eventListener` 汇入会话 tracer（未挂接时行为不变）。
- **提速开关（逐项默认关，全关 == 基线行为）**，读自调试偏好
  `abyss_update_fast`，开启前须有同环境 A/B 对比报告：
  - `update.fast.batch`：`version.json` 与 `patches.json` 并发拉取并各自同源
    成对验签（检查链收敛为一轮往返）；
  - `update.fast.index304`：清单协商缓存 —— 带 `If-None-Match` 请求（发布仓
    raw CDN 实测支持 304），清单与签名双 304 即复用已验签字节（复用前重新
    验签），单 304 只重新下发变化的一侧，字节对不连贯时无条件重拉整对。

## 数据补丁格式（abyss-patch-v1，已可用）

> 适用：插件 manifest / 技能目录 / 配置等**数据资产**的增量更新。
> APK 二进制增量（vcdiff 合成 + 覆盖安装）属 v0.2 发布流水线，另册。

补丁包是一个 zip：

```
patch-manifest.json          # 必须在包根
<相对路径>                    # 载荷，与 manifest.files[].path 对应
```

`patch-manifest.json`：

```json
{
  "schema": "abyss-patch-v1",
  "target": "abyss-plugin-terminal",
  "fromVersion": "0.1.0",
  "toVersion": "0.1.1",
  "files": [
    { "path": "plugin.json", "action": "replace" },
    { "path": "skills/new.json", "action": "add" },
    { "path": "legacy/config.json", "action": "delete" }
  ]
}
```

应用纪律（`ZipPatchApplier`，全部有单测覆盖）：

1. 无 manifest / schema 不符 / target 空 → **整包拒绝**；
2. 路径穿越（`../` / 绝对路径）→ **整包拒绝**，目标目录零触碰；
3. 载荷缺失 → **整包拒绝**；
4. 任意写失败 → 从备份**回滚全部已改文件**；
5. manifest 未列 files → 按包内载荷默认 replace（幂等友好）。

## 插件补丁通道（每个插件仓独立）

`patches/index.json`（插件仓 main 分支）：

```json
{
  "schema": "abyss-plugin-patches-v1",
  "plugin": "abyss-plugin-terminal",
  "latest": "0.1.0",
  "patches": [
    { "from": "0.1.0", "to": "0.1.1", "url": "…", "sha256": "…", "notes": "…" }
  ]
}
```

插件详情页实时读取该通道展示补丁时间线，并给出应用闭环（v0.1.1 起）：

- `PluginInstaller.updatablePatch()` —— 选链：`from` 命中本机版本，取
  `to` 最大的补丁；
- 「下载并应用补丁」：下载 → SHA-256 校验 → 备份 → 应用（
  `PluginInstaller.applyDataPatch()`）→ 失败自动回滚 → 版本账本随
  `plugin.json` 升级 → `PatchReport` 摘要（替换 / 新增 / 删除计数）。

### 插件补丁发布（patch-release.yml，已上线）

插件仓库 Actions → Patch Release → 填目标版本与变更要点：

1. `tools/make_patch.py` 打 `abyss-patch-v1` 增量包（载荷 = 升版后
   manifest + changelog/<版本>.md），同步升版仓库 `plugin.json` /
   `CHANGELOG.md`；
2. `tools/publish_patch.py` 创建 `v<版本>` GitHub Release + 上传 zip 资产
   → 滚动 `patches/index.json`（新条目置顶、latest → 新版本）；
3. `tools/validate_plugin.py` 三处一致性门禁 → bot 提交。

发布后 `Abyss-Plugins` 的 `sync-index.yml`（每日 12:00 UTC / 手动）自动把
新版本汇入 `plugins.json`。

## 热补丁差分链（N-UPD-004，v0.12 起；v3 实验下线见下）

**契约演进（只加可选字段，schema 不换，旧客户端零破坏）**：

- `version.json` 的 `patch` 写入真实差分对象（旧链恒 `null`），字段含
  `baseSha256` / `targetSha256`（必填，缺失客户端跳过合成回退整包）与
  `compression`（`xdelta3-lzma`）；
- `patches.json` 可含 `aggregates[]`（聚合直达窗口：`fromTag → latestTag`
  单跳差分，条目 toTag 必须等于 `latestTag`，窗口 ≤ 8）——
  **v0.12.20 起（N-UPD-004 v3）客户端不再读该字段**（BFS 天然按最短路
  消费 patches[] 内的同构聚合腿），字段保留为通道元数据，
  `ignoreUnknownKeys` 前向兼容；
- 同理，`download` 的可选 `chunkSize` / `chunkSha256s` 分片声明字段
  客户端已停读（通道继续发布不影响任何版本客户端）；
- 差分资产命名 `abyss-<fromTag>-to-<toTag>.vcdiff`，由
  `tools/make_vcdiff.py`（xdelta3 `-S lzma`，与 `VcdiffDecoderTest` 夹具同
  工艺）生成：基 APK 摘要门禁 → 回读自验（`xdelta3 -d`）→ 体积门禁
  （≤ 0.5 × 整包，超限诚实跳过只发整包；0.25 → 0.5 于 2026-12-22
  按发布仓实测重标定 —— dex 走 deflate 压缩，差分体积 ≈ 变化 dex 的
  压缩流之和，日常发布稳定在 36%～37%，旧阈值让 v0.12.93～v0.12.110
  连续 18 版差分被拒发，热补丁通道事实停摆；见 N-UPD-004 §12.2 0.7）；
- **N-UPD-004 v3（v0.12.20）· 实验全量下线裁决**（用户指令：「下载速度
  还没之前快，恢复之前的下载方式，实验性内容直接不要了」）：批量并发
  验签（batch）、镜像健康分竞速（race）、条件分片（chunk）、聚合直达
  增量（delta）、WiFi 闲时预热（prefetch）五条实验链与 v2 AUTO 内置化
  **整体移除**，客户端下载回退 v0.11.49 基线行为（逐份验签拉取 + 单连接
  `.part` 断点续传 + 整包 SHA-256 校验 + 整包缓存命中秒回 + 跨版本
  补丁链一次合成到终态）；镜像目录 `mirrors.json`（ADR-016 方案 A）
  客户端已停读（发布仓资产保留，择镜回退内置 `MirrorCatalog` +
  `probeCache`）；
- 门禁：`tools/validate_patch_channel.py`（local_gate [15/15]）校验夹具与
  通道镜像（摘要 64 hex / chunk 成对 / 链无环 / 聚合窗口 ≤ 8 / 体积比
  ≤ 0.5）—— 发布侧契约照常生效。

**客户端决策优先级**（`UpdateChecker` §5.8，v3 基线）：`version.json.patch`
直达 → BFS 多跳链（返回**全链路径**，一次合成到终态后安装）→ 整包；任何缺
`baseSha256` / `targetSha256` 的条目一律跳过并 fail-closed 回退整包。

**交付声明（N-UPD-005，v0.12.23 起可选字段）**：`version.json.delivery` =
`{patch, full, patchFromTag}` —— 发布流水线按 `delivery_mode`
（auto / patch / full）如实写入：`patch` 模式差分缺失红灯拒发（绝不静默
整包）；`full` 模式显式跳过差分；`auto` 按实际产物诚实降级。客户端把
delivery 当通道元数据（UI 提示 + 诊断），模式裁决以补丁链可用性为准，
永不因 `delivery.patch=true` 盲信链可合成（信任锚仍是 SHA-256 摘要）。
同时自 v0.12.23 起 `download.chunkSize` / `chunkSha256s` 实验残留不再写入
（旧客户端 `ignoreUnknownKeys` 忽略，零影响）。

**回滚**：客户端加速实验已整体下线（不存在回退开关 —— 实验链代码已删除，
行为即 v0.11.49 基线）；发布侧停止传 `--patch-file` 即回 `patch=null`
整包发布。

## 清单 detached 签名（v0.10 起，N-SEC-001）

所有通道清单（version.json / patches.json / changelog.json / plugins.json /
各插件仓 patches/index.json）均附带 minisign 兼容 detached 签名（`.minisig`，
Ed25519）。客户端拉取顺序 = **先拉清单字节 → 拉同名 `.minisig` →
`ChannelSignatureVerifier` 验签 → 通过才解析 JSON**：

- **验签对象是字节本身**：发布流水线对写入字节签名（无 JSON 归一化），
  镜像/网络层的任何字节差异都会验签失败 —— fail-closed 拒绝并给人话提示
  （缺签名提示「镜像可能尚未同步」，篡改提示「清单签名校验失败」）；
- **无签名一律拒绝**：不存在「无签名也放行」的兼容后门；v0.9.9 起客户端
  已强制验签，v0.9.8 及更早客户端不请求 `.minisig` 不受影响；
- **公钥固化**：`ChannelSignatureVerifier.TRUSTED_KEYS` 为唯一事实源，
  发布侧自验公钥由 `tools/publisher_pubkey.py` 从该 Kotlin 源提取 ——
  禁止在 workflow / 脚本手工复制公钥；轮换走双公钥过渡（新增不替换）；
- **签名产出**：发布流水线 `publish_release.py`（发布仓三件套）/
  `sync_index.py`（插件中心）`publish_patch.py`（插件仓补丁通道）对
  **构造后的最终字节**签名，清单与 `.minisig` 同 job 原子提交 + 回读自验；
- **格式**：minisign 0.11 兼容（4 行文本，`minisign -V` 可独立复核），
  实现唯一事实源 = 主仓 `tools/minisign_py.py`（各仓同构副本）。

**同源成对拉取与换源重试（v0.12.31 起）**：清单与 `.minisig` **成对走同一
镜像源**（同一 CDN 缓存域），任一文件拉取失败或验签失败 → 成对换下一
镜像源重试（含 GitHub 直连殿底）；全部源失败才 fail-closed，错误聚合
逐源原因。动机：v0.12.28 实证「key#0 验签失败」检查失败 —— 发布仓签名
本身合法，失败源于旧实现清单与签名**各自独立择镜**，发布后镜像 CDN
缓存不同步（清单新字节 × 签名旧缓存）即伪验签失败（N-UPD-004 R2 登记
过的风险面）。语义边界：同源旧缓存（旧清单 + 旧签名）仍验签通过 ——
签名真实性未破，内容滞旧下次检查自然追平；纯网络性失败如实抛
IOException，不冒充签名失败。fail-closed 信任锚一寸不降：全部源验签
均不过仍整页 Error 并提示通道可能被劫持。

## 校验门禁

- 开发仓 CI：`tools/validate_manifests.py` 校验测试夹具（通道契约镜像）、
  版本三处同步（build.gradle.kts ↔ AppInfo）与 tools 脚本语法；
- 发布仓 CI：`validate-manifests.yml` 校验三份清单一致性；
- 插件仓 CI：`tools/validate_plugin.py` 校验 plugin.json 与补丁通道；
- 发布流水线内置：`release.yml` 校验 tag ↔ build.gradle 版本一致；
  `patch-release.yml` 校验插件三处一致性后再提交。
