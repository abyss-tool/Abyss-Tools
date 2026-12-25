# N-RECV-001 · 回收站

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M1（随 `N-FM-001` 交付）** ｜ 承载形态：**主壳内置（`:feature:filemgr` 子功能页，纯 JVM 回收站内核可单测）** ｜ 基线：**v0.12.140 / versionCode 309（开发仓 main 快照 `54ba2028`）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-RECV-001` |
| 所属域 | 05-新增能力（系统工具域 · 文件中枢） |
| 当前状态 | 已实现 · 待真机回归（删除三段式入站 / 7 天清扫 / 恢复计划 fail-closed / 清空二段确认已落库；真机矩阵待排期） |
| 优先级 / 里程碑 | P2 / M1 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `54ba2028`；`AppInfo.kt` = `0.12.140 / 309`；`SPEC-INDEX.md` 登记 393 份（含本规格） |
| 关联规格 | `N-FM-001`（宿主规格，删除 / 恢复动作的入口面）、`SHL-009`（shell 原件删除走读回断言）、`ARC-008`（纯 JVM 内核）、`N-CLP-001`（JSON 契约纪律先例援引）、`N-ENG-011`（地标防静默回退） |
| 标签 | 软删除 · 7 天保留 · 恢复计划 · 损坏条目照列 · fail-closed |

---

## 0. 结论先行

- **一句话**：文件管理器的删除动作一律先入回收站（载荷拷贝 → meta 落盘 → 再删原件），7 天内可恢复、过期自动清扫；恢复前按「占用 / 不可写 / 损坏」三态 fail-closed 裁决，任何不 Ready 的计划都保留条目并给人话理由。
- **诚实边界**：只收**文件管理器自身**的删除动作 —— 不做系统级回收站、不接管其他应用的删除；损坏条目（meta 读不出）照列交人工处置，**自动清扫绝不动它**（读不出删除时间的不猜、不删）。
- **数据纪律**：三段式入站保证任一步失败时「原件与回收站至少有一份完好」—— 绝不出现「两边都没有」。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 误删能找回来 | FR-001 / FR-004 |
| U2 | 回收站不无限膨胀 | FR-003 |
| U3 | 恢复不要覆盖已有文件 | FR-004 |

### 1.2 非目标（范围外，明确不做）

1. **系统级回收站**：不接管其他应用 / 系统相册的删除，只收本文件管理器浏览面上的删除动作。
2. **快速环境清理的兜底**：`N-QENV-001` 的一键清理是即弃语义，不入回收站（两规格分工，见 `N-QENV-001` §1.2）。
3. **shell 目录载荷**：shell 通道目录删除本批次缺位（`N-FM-001` §9 明示）；目录载荷落地后回收站自动具备该形态。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 载荷 | 条目内被删内容的数据文件（固定名 `payload`，原名在 meta） |
| 损坏条目 | meta.json 缺失 / 坏 JSON / 载荷缺失 —— 照列、不自动处理 |
| 三段式入站 | ① 载荷先行 → ② meta 落盘 → ③ 删除原件；任一步失败整条作废并保留原件 |

## 2. 现状锚点（`54ba2028` 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| 全仓 | 无任何软删除 / 回收站实现（本规格首次交付） |
| `feature/cleaner` / `debloat` | 既有删除（残留目录 / 空目录 / 预装移除）走「读回验证 + 保留数据」形态，与回收站语义不冲突、互不接管 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 三段式入站 | `FileMgrState.deleteRow`：载荷拷贝（SAF 流式 / 本应用递归 / shell 分块）→ `writeMeta` → 删原件（SAF 布尔断言 / 本应用 `deleteRecursively` 断言 / shell `VerifiedAction` 读回断言 + 载荷写回回滚）；catch 分支清理半成品条目 |
| FR-002 | 目录布局 | `filesDir/filemgr/trash/<时间戳-随机>/{payload, meta.json}`；`payload` 固定名避免与 meta 撞名；同名冲突由条目目录随机后缀天然消除 |
| FR-003 | 7 天保留与自动清扫 | `FileMgrTrash.sweep`：回收站页每次打开先清扫（无后台常驻）；只动「meta 可读且超期」的条目，损坏条目不动 |
| FR-004 | 恢复计划 fail-closed | `FileMgrTrash.planRestore(meta, targetExists, targetWritable)`：`Occupied`（目标被占用）/ `NotWritable`（shell 只读或父消失）/ `Broken`（条目损坏）均保留条目并给人话理由；SAF 恢复后占用检查优先于 `createDocument`；目录载荷（SAF / 本应用）恢复支持整树递归重建（逐层 `createDocument` / `mkdirs` + 流式写回） |
| FR-005 | 彻底删除与清空 | 单条 `purgeTrash`（确认对话框）；清空 `emptyTrash` **二段确认**（连续两个对话框：确认 → 再次确认「不可恢复」）；部分失败如实计数上报 |
| FR-006 | 损坏条目照列 | `TrashRow.isBroken` 徽章「损坏条目」+ 恢复按钮缺位（可人工彻底删除），页面不吞不猜 |

## 4. 数据契约与 fail-closed

1. `TrashMeta`（kotlinx-serialization JSON）：id / originKind（`SAF` \| `SHELL` \| `LOCAL`）/ originParent（SAF = 父 document uri，shell / local = 父绝对路径）/ displayName / sizeBytes / deletedAtMs；`ignoreUnknownKeys` 前向兼容，坏 JSON → 损坏条目。
2. 载荷固定名 `payload` + 元数据固定名 `meta.json` —— 目录布局即契约，扫描按此断言。
3. 恢复成功但条目清除失败 → 如实报错（「恢复成功但回收站条目清除失败，请手动彻底删除」），不倒退恢复动作。
4. 清点与清扫只依据 meta.deletedAtMs；读不出删除时间的条目任何自动动作都不做。

## 5. 页面结构

无新工具目录条目（`N-FM-001` 宿主页的子页）。单页：说明卡（「只收文件管理器自身删除的内容；条目保留 7 天」）→ 清空按钮（二段确认）→ 条目列表（显示名 / 来源通道 / 大小 / 删除时间；恢复 / 彻底删除）。

## 6. 测试计划（纯 JVM 单测）

`FileMgrTrashTest` 5 例：meta 往返契约、损坏条目照列、7 日清扫边界（超期清 / 未超期留 / 损坏不动）、恢复计划矩阵（Ready / Occupied / NotWritable / Broken）、目录载荷递归大小。

## 7. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `feature/filemgr/.../FileMgrTrash.kt` | 回收站内核（meta 契约 / 清扫 / 恢复计划 / 递归大小，纯 JVM） |
| `feature/filemgr/.../FileMgrState.kt` | 三段式入站 / 恢复 / 彻底删除 / 清空编排 |
| `feature/filemgr/.../FileMgrPages.kt` | `TrashPage`（条目列表 / 恢复 / 二段确认清空） |
| `feature/filemgr/.../FileMgrDialogs.kt` | 删除确认对话框（文案与 7 天语义同步） |
| `feature/filemgr/src/test/.../FileMgrTrashTest.kt` | 5 例内核契约单测 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标（宿主条目覆盖）/ 模块说明 / 本规格登记 |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 三段式第③步失败 | 条目作废清理 + 原件保留（catch 分支）；shell 走 VerifiedAction 自动回滚（载荷写回原位）—— 两边至少一份完好 |
| 恢复覆盖既有文件 | 占用检查 fail-closed，绝不覆盖；SAF provider 自动改名场景已被占用检查前置拦截 |
| meta 前向兼容 | 未知字段忽略；未知 originKind 恢复时如实拒绝（「未知来源通道」）而非猜测 |
| 大载荷占满内部存储 | shell 载荷 256 MiB 上限（超限拒绝删除）；SAF / 本应用载荷写前 `usableSpace` 兜底 |

## 9. 真机回归清单（待排期）

1. SAF 各 DocumentsProvider 上删除 → 回收站 → 恢复原位的字节一致性（含中文名 / 大文件）。
2. shell 通道删除 / 回滚链路（断开 Shizuku 中途态）在真机的行为。
3. 7 天清扫跨时区 / 时钟回拨场景（清扫以 `System.currentTimeMillis` 差值为唯一依据，回拨表现为「多留几天」，无害但需实测确认）。
