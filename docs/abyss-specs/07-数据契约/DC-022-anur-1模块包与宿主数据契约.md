# DC-022 · ANUR-1 模块包与宿主数据契约

> 状态：**已实现（v1 · 2026-12-13）** ｜ 优先级：**P0** ｜ 里程碑：**M-anur** ｜ 编制日期：**2026-12-13** ｜ FEAT-048 关联 ｜ 关联：`FEAT-048` / `SEC-012` / `QA-010`

| 规格编号 | `DC-022` |
| --- | --- |
| 当前状态 | 已实现（v1 · 2026-12-13） |
| 优先级 / 里程碑 | P0 / M-anur |


## 1. `.anur` 二进制契约

- 纯 ZIP；ZIP 注释必须等于 `ANUR/1`；拒 ZIP64 / 分卷 / 末尾多余数据 / 目录条目 / 符号链接（unix type 0o12）。
- 条目白名单：根目录仅 `manifest.json` + `icon.png`；`libs/` `actions/` `webui/` `META-INF/` 白名单目录；
  扩展名白名单（js/json/html/css/图片/字体…）；路径相对、正斜杠、无 `..`/盘符/控制字符/空白。
- `manifest.json` 首条目且 STORED（`unzip -p` 直读）；其余条目 DEFLATED（数据描述符兼容）。
- `hashes.sha256`：`<64hex>␣␣<path>\n` 按路径排序，LF 换行，覆盖全部非 META-INF 文件
  （含 manifest.json），不得列 META-INF 自身；缺文件 / 多列 / 重复 / 换行符错一律拒。
- `sig.ed25519`：64 字节，对 `manifest_bytes || 0x00 || hashes_bytes` 的原始字节签名（无 JSON 规范化）。

## 2. 信任裁决

固定哈希表（内置包，整包 SHA-256 命中）→ Builtin；否则作者 Ed25519 签名必须成立 → AuthorSigned；
没有免签例外。哈希不符先于签名报错（先验内容再验身份）。

## 3. 模块仓库磁盘布局（filesDir/anur/）

- `index.json`：装机记录（损坏时改名 `index.json.broken` 并重建）。
- `modules/<sha256>.anur`：包本体。
- `kv/<sha256(moduleId)>.json`：模块键值存储（`{id, values}`，id 不匹配按空处理；≤64 键 / 值 ≤4KiB）。
  运行时只写这一处，卸载模块时连同删除（2026-12-18 修正：此前运行时与卸载各认一处目录）。
- `reverts.json`：回滚票持久化（进程重启恢复，超期票下一次心跳补执行）。

早期构建曾把仓库目录多接一层（`anur/modules/index.json`）。2026-12-18 起启动时自动上提到上面的布局
（`AnurStoreLayout`），已装模块、同意与回滚票原样保留。配置备份包（FEAT-018）的 `anur/modules/`、
`anur/kv/` 两个分区与这里的目录同名对应；`index.json` 与 `reverts.json` 不入备份。

## 4. 装机记录（AnurModuleRecord）

`id / version / name / kind / sha256Hex / builtin / authorName / authorKey / sizeBytes / installedAtMs /
l1Consented[] / faceParams{faceId→params} / triggers[] / selftest{ok,summary,atMs,checks[]} /
status{state,enabled,lastRunAtMs,lastRunMode,lastError,lastErrorAtMs}`。
升级保留：faceParams、仍声明且已同意的 L1、停用状态；旧包文件删除。
生命周期状态机：INSTALLING→VERIFIED→IDLE↔RUNNING→CRASHED→（3 次/10 分钟）DISABLED→IDLE。

## 5. 回滚票（AnurRevertTicket）

`id / identity(moduleId|tag|目标参数) / moduleId / tag / kindLabel / restoreCommands[] / previous /
wasUnset / createdAtMs / dueAtMs`。同一 identity 重复写只留一张票：旧值保留最早读到的，时限顺延。
旧值不可安全写回（控制字符 / 多行）时拒绝修改（fail-closed）；未设置过的键用删除式恢复。

## 6. 总线消息与审计

- 总线事件全名 `<moduleId>:<short>`（short 无冒号）；payload 纯 JSON 文本 ≤4KiB；
  30 条/10s/模块，订阅 ≤16/模块；消息不重放、慢订阅者丢旧。
- 审计条目（环形 512 条）：`atMs / moduleId / runId / tag / argSummary（文本只记长度摘要）/
  decision / detail / provider`；导出 TSV 表头「时间\t模块\t标签\t参数\t裁决\t权限源\t结果」。

## 7. 分享链接与卡带（OPEN 形态）

- `anur://s?m=<id>&p=key:val,…[&f=<face>]`：参数 ≤12 组，值 ≤64 字符，host 恒 `s`；
  链接里只有 id 与参数，没有下载地址与代码。
- `.anurcard`（`application/vnd.anur.card+json`，≤16KiB）：
  `{spec:1, module, version?, name?≤40, face?, params?≤12, note?≤200}`；参数以清单 schema 过滤后才可用。

## 8. 兼容纪律

`spec` 只接受 1；未知顶层键拒装（`x-` 前缀扩展键除外）；工具侧（anur_tool.py）与宿主读取器
（Kotlin）双实现互为校验（跨实现契约测试：Python 打包 → Kotlin 装载 → Rhino 运行）。

## 9. 注册表索引（anur-registry-v1，2027-01-01）

官方模块仓库 `abyss-tool/Abyss-Modules` 的 `registry.json`，经同名 `.minisig`（minisign 兼容 Ed25519，
与 `ChannelSignatureVerifier.TRUSTED_KEYS` 同一把钥）detached 签名；客户端先验签再解析（`SignedHttpTransport`）。

- 顶层：`schema`（恒 `anur-registry-v1`）/ `registryVersion` / `generatedAt` / `modules[]`；未知顶层键整份拒绝。
- 条目：`id` / `name` / `version` / `kind` / `category` / `summary` / `description?` / `author{name,key}` /
  `capabilities[]` / `risk`（仓库按能力表推导）/ `minApp` / `official` / `builtin` / `source` / `homepage?` /
  `download{url,sha256,sizeBytes}` / `publishedAt`；条目级问题（未知键 / 类型不符 / 重复 id）只拒收该条目。
- `download.url` 只认 `https://github.com/<owner>/<repo>/releases/download/<tag>/<file>.anur`；`sha256` 为整包
  64 位小写十六进制；`sizeBytes` 在 1 ~ 8 MiB 之间。
- 宿主运行时策略（`AnurRegistryPolicy`）与仓库侧 `tools/registry_common.py` 同构：能力标签必须是宿主认识的
  标签、`risk` 必须等于宿主按能力表重算的最高风险、`minApp` 不高于当前 App 版本、`abyss.*` 只允许官方条目、
  `builtin` 只允许官方条目。不合规条目不展示、不可装。
- 下载的包先核对 `sizeBytes` 与 `sha256`，再读包内清单与条目逐项比对（2027-01-02 起宿主侧也做）：
  `id` / `version` / `author.key` 逐字相等（密钥连续性）、清单 `capabilities` 必须全部出现在条目里
  （条目可多登记、不可少报）—— 与仓库侧 CI 的 P3 / P4 同构（`AnurRegistryPolicy.packageMismatch`）；
  错配或读不出清单的包不进入 §1 / §2 的安装链。
- 条目 `builtin: true` 且 `sha256` 命中宿主固定哈希表时，宿主可直接用 APK 内的同哈希资产完成安装（免网络）；
  资产字节数与 SHA-256 必须与条目一致，否则仍走下载。
