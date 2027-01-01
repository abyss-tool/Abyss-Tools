# N-DL-007 · 下载目录容量配额与 LRU 清理

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）
> 状态：**已实现 · 待 CI 首编与真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M2**
> 承载形态：`:feature:downloader`（纯 JVM 策略 + 引擎完成 / 冷启 / 手动入口） ｜ 基线：**v0.12.147 / versionCode 316**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-DL-007` |
| 所属域 | 新增能力 |
| 承载形态 | 下载内核（配额策略 + 完成 / 冷启 / 手动清理） |
| 当前状态 | 已实现 · 待 CI 首编与真机回归 |
| 优先级 / 里程碑 | P1 / M2 |
| 标签 | 下载内核 · 容量配额 · LRU |

> **同批携带**：`N-DL-006`（完成通知「安装」动作与安装衔接）—— 其 PR #332 误以已合并并删除的
> `feat/ndl005-scene-rate` 为 base 合入，**内容未进入 main**（main 无 `ApkInstallPolicy` / 无
> `ACTION_INSTALL`）。本批按同一份内容恢复落 main（`ApkInstallPolicy` + 完成通知动作 + 任务卡
> 「安装」按钮 + 宿主注入 + 7 例单测），与 `N-DL-007` 同 PR 提交，避免再次叠加分支。

## 一、问题

下载器没有容量上限：`downloads/` 下完成件只增不减，反复下载大包（尤其自更新包、几百 MB 的 APK /
压缩包）会把用户存储吃满；用户只能逐条手删任务，且删任务才连带删文件。也没有「旧件自动让位」策略。

## 二、方案

### 2.1 纯 JVM 策略（`QuotaPolicy`）

| 口径 | 定义 |
| --- | --- |
| 配额 | `EngineConfig.storageQuotaBytes`（默认 **2 GiB**）；`0` = 不限（直接不清理，零开销） |
| 占用 | 全部已完成成品文件 + `fixedBytes`（在途 / 暂停 / 失败的 `.part` 等**不可清理**占用） |
| 候选 | 仅 `COMPLETED` 且成品文件存在的任务 |
| LRU 判据 | `lastUsedAt = max(控制文件 updatedAt（完成 / 最后一次持久化）, 进程内访问时刻)`；同刻按 `taskId` 升序（结果确定性） |
| 受保护 | 活跃任务 + **刚完成的这一条**（计入总量，永不被清） |
| 清理顺序 | 按 `lastUsedAt` 升序逐条清，直到总占用 `<= quotaBytes`；受保护占用单独超配额时返回全部可清项，剩余超额如实保留（不删在途 `.part`） |

- **不新增 `abyssdl-v1` 字段**（控制文件格式零改动，旧版仍可读）：最近使用 = 控制文件 `updatedAt`
  与进程内访问时刻（`completedFile()` 被调用 —— 打开 / 分享 / 安装都会触发）的较大者；冷启后访问
  记忆丢失，退回按完成时间排序（诚实口径，写进规格）。
- 被清任务：删成品 + `.part`（如有）+ 控制文件，任务行从 `tasks` 移除并 `publish()`（UI 同步消失）；
  `deleted=true` 防终态持久化复活。

### 2.2 引擎接线（`DownloaderEngine`）

- `EngineConfig.storageQuotaBytes`（默认 2 GiB）+ `setStorageQuota(bytes)`（只改阈值）+
  `storageQuotaBytes` 读回 + `enforceQuotaNow(): Int`（立即清理，阻塞 IO，返回清理条数）；
- **完成即入账**：`verifyCompletion` 在 `setPhase(COMPLETED)` 后于 IO 调度器执行
  `enforceQuotaInternal(protectTaskId = handle.taskId)`（不立刻删刚完成的那一个）；
- **冷启即入账**：`restoreFromDisk()` 末尾执行 `enforceQuotaInternal(null)`（保护暂停 / 在途任务），
  返回的快照已不含被清任务；
- `completedFile()` 返回成品时刷新 `handle.lastAccessAt`（LRU「最近使用」真值）。
- 仓储转发：`DownloaderRepository.setStorageQuota(bytes)` / `enforceQuota()`。

## 三、非目标

- 不做配额 UI（设置入口 / 用量展示）—— 常量集中在 `EngineConfig` 与 `QuotaPolicy`；
- 不清理 `PAUSED` / `FAILED` 任务的 `.part`（用户可能要继续 / 排查；它们计入占用）；
- 不做单任务最大体积限制 / 下载前剩余空间预检；
- 不改 `abyssdl-v1` 控制文件格式。

## 四、验收

| 用例 | 断言 |
| --- | --- |
| `QuotaPolicyTest.配额为 0 表示不限不清理` | 0 / 负配额 → 空 |
| `…未超配额不清理` | 500+500 ≤ 1000 → 空 |
| `…超配额按最久未用升序清到配额内` | 1200 对 700 → [a,b]；对 800 → [a] |
| `…受保护条目计入总量但永不被清` | 受保护 c 保留，a/b 依次被清 |
| `…不可清理的固定占用计入总量` | 固定 500 参与总量；固定单独超额 → 可清全清 |
| `…同刻按 taskId 升序确定性` | 同 `lastUsedAt` → t1,t2 |
| `…全部受保护时无可清理` | 空 |
| `DownloaderEngineQuotaTest.超配额时完成即按 LRU 清理最久未用的旧完成件` | 配额 1000 / 600B×2 → 第 2 个完成后只剩 b；a 成品与控制文件均删；b 可读 |
| `…最近访问过的完成件不被优先清理` | 访问 a 后再完成 c → 清 b、留 a 与 c |
| `…活跃任务计入占用但永不清理，完成时清理更旧的完成件` | 在途 `.part` 计入；受保护的刚完成件不删；活跃任务完成后清更旧的 a |
| `…配额为 0 时不做任何清理` | 两个都留 |
| `…手动收紧配额后 enforceQuotaNow 立即收敛` | 700 → 清 1 条，留较新 b |
| `…冷启恢复时按配额清理最旧的完成件` | 新引擎同目录 + 配额 700 → 只剩 b，a 的成品与控制文件都清 |

本地预检：`kotlinc 2.3.21` 零 error；`:feature:downloader` **117 例全绿**（存量 104 + 新增 13），
连跑 3 轮稳定。Android 侧改动（恢复 N-DL-006 的通知动作 / 任务卡按钮 / 宿主注入）由 PR 的
GitHub Actions 首编兜底。

## 五、风险与回退

- **LRU 冷启退化**：重启后访问记忆丢失，按完成时间排序；如需严格 LRU 需给控制文件加字段
  （违反「格式零改动」纪律，暂不做）；
- **静默删旧件**：超配额时用户旧下载会被清（任务行同步消失）。默认配额 2 GiB 且仅完成件可清，
  首次触发的用户感知需真机回归确认文案（任务行消失无提示 —— 可在下一批补「配额清理」提示）；
- **多任务并发完成**：两个任务同时 `enforceQuotaInternal` 可能都选中同一受害者，`tasks.remove`
  只成功一次（幂等），不会重复删；
- 回退：`storageQuotaBytes = 0` 即旧行为；彻底回退删 `QuotaPolicy.kt` 与引擎三处调用即可，
  仓储两个转发函数可留。
