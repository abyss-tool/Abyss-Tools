# N-ANG-001 · anur 触发器预设库

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（`:core:anur` 新增纯 JVM 预设表 + `:feature:anur` 接线台速查区；不新增工具目录条目）** ｜ 基线：**v0.12.118 / versionCode 287（开发仓 main 快照 `07cbc6f0`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-ANG-001` |
| 所属域 | 05-新增能力（脚本与模块生态域 · anur 触发器） |
| 当前状态 | 已实现 · 待真机回归（预设表 / 文法校验 / 接线台速查区已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P2 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `07cbc6f0`；`AppInfo.kt` = `0.12.118 / 287`；`SPEC-INDEX.md` 登记 379 份（含本规格） |
| 关联规格 | `FEAT-048`（anurjs 模块生态 · 触发器文法 FROZEN 四种）、`DC-022`（anur 数据契约）、`N-TAPI-001`（同域 · termux-api 兼容命令面）、`N-ENG-008`、`N-ENG-011` |
| 标签 | anur · 触发器预设 · broadcast · 零文法变更 |

---

## 0. 结论先行

- **一句话**：把 19 个常见系统事件（Wi-Fi / 蓝牙 / 亮灭屏 / 解锁 / 电量 / 电源 / 飞行模式 / 分钟节拍 / 日期 / 时区 / 语言 / 耳机 / 关机）整理成 anur **触发器预设表** —— 每条都是冻结文法里已有的 `broadcast:ACTION` 字符串，模块作者可直接复制进 `.anur` 清单的 `triggers`；审计与接线台新增「触发器预设」速查区，点击即复制。
- **为什么是预设表而不是扩文法**：`AnurTrigger` 的四种形态（manual / interval / broadcast / boot）是 FROZEN 契约，规范与宿主排期都依赖它；而 `broadcast:` 本就接受任意合法 action，Easer 式的事件触发（Wi-Fi / 蓝牙 / 屏幕 / 电量…） majority 都能直接表达 —— 预设表是**零引擎变更**的扩表方式。
- **fail-closed**：预设表对象初始化即逐条过 `AnurTriggerParser`，任何一条解析不成 `Broadcast` 直接抛（坏条目进不了仓库）。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 模块作者想「Wi-Fi 连上时 / 亮屏时 / 电量低时」触发脚本，不知道对应的触发器字符串怎么写 | FR-001 |
| U2 | 不改 anur 冻结文法与宿主排期内核 | §0（零引擎变更） |
| U3 | 预设里的每一条都是真能用的（不是写了个字符串但宿主解析不了） | FR-002（初始化校验） |
| U4 | 在接线台里看一眼就能复制走 | FR-003 |

### 1.2 非目标（范围外，明确不做）

1. **不扩 `AnurTrigger` 文法**（不新增 NFC / 地理围栏 / 日历 / 传感器阈值等需要新宿主能力的触发形态 —— 这些需要独立的宿主接线规格）；
2. **不收录带 data scheme 的广播**（`PACKAGE_ADDED` / `MEDIA_MOUNTED` 等）：宿主接线只按 action + category 动态注册，不支持 scheme；
3. **不做用户级的触发器编辑器**（触发器来自模块清单，本规格只提供速查与复制）；
4. 不新增权限、不新增依赖。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 预设 | `id + 人话标签 + 触发器字符串 + 限制说明` 四元组 |
| 冻结文法 | `AnurTriggerParser` 接受的四种形态（manual / interval / broadcast:ACTION[:category] / boot） |

## 2. 现状锚点（v0.12.118 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `core/anur/.../AnurTrigger.kt` | `broadcast:` 正则接受多段点分 action（可带 category），`describe()` 输出人话描述 |
| `feature/anur/.../AnurTriggers.kt` | 广播触发器由宿主 `context.registerReceiver` 动态注册（action + category）—— 亮灭屏等「仅动态注册可收」的广播天然可用 |
| `feature/anur/.../AnurScreens.kt` | 审计与接线台已有剪贴板与提示对话框基础设施 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 预设表 | `AnurTriggerPresets.all`：19 条系统广播预设（见 §5） |
| FR-002 | 文法校验 | 对象 `init` 逐条 `AnurTriggerParser.parse(trigger) is Broadcast`，否则抛 |
| FR-003 | 接线台速查区 | 「触发器预设（N）」分区，每条显示标签 / 字符串 / 限制说明，点击复制字符串并弹「已复制」提示 |
| FR-004 | 查询 | `byId(id)` 供后续 Playground / 文档复用 |

## 4. 数据契约与 fail-closed

1. **预设即契约消费者**：预设表不改文法，只消费文法；
2. **初始化校验**：坏条目在类加载时即抛（`check`），测试与运行期同一口径；
3. **唯一性**：id 与触发器字符串均唯一（测试断言）；
4. **诚实说明**：每条 [note] 写明实际限制（后台投递受限 / 需应用主动触发扫描）。

## 5. 预设清单（19 条）

| id | 事件 | 触发器 |
| --- | --- | --- |
| wifi_state | Wi-Fi 状态变化 | `broadcast:android.net.wifi.STATE_CHANGE` |
| wifi_scan | Wi-Fi 扫描结果 | `broadcast:android.net.wifi.SCAN_RESULTS` |
| connectivity | 网络连接变化 | `broadcast:android.net.conn.CONNECTIVITY_CHANGE` |
| screen_on | 亮屏 | `broadcast:android.intent.action.SCREEN_ON` |
| screen_off | 灭屏 | `broadcast:android.intent.action.SCREEN_OFF` |
| user_present | 用户解锁 | `broadcast:android.intent.action.USER_PRESENT` |
| battery_low | 电量不足 | `broadcast:android.intent.action.BATTERY_LOW` |
| battery_okay | 电量恢复 | `broadcast:android.intent.action.BATTERY_OKAY` |
| power_connected | 接通电源 | `broadcast:android.intent.action.ACTION_POWER_CONNECTED` |
| power_disconnected | 断开电源 | `broadcast:android.intent.action.ACTION_POWER_DISCONNECTED` |
| airplane_mode | 飞行模式切换 | `broadcast:android.intent.action.AIRPLANE_MODE` |
| time_tick | 分钟节拍 | `broadcast:android.intent.action.TIME_TICK` |
| date_changed | 日期变化 | `broadcast:android.intent.action.DATE_CHANGED` |
| timezone_changed | 时区变化 | `broadcast:android.intent.action.TIMEZONE_CHANGED` |
| locale_changed | 语言区域变化 | `broadcast:android.intent.action.LOCALE_CHANGED` |
| bluetooth_state | 蓝牙开关变化 | `broadcast:android.bluetooth.adapter.action.STATE_CHANGED` |
| bluetooth_acl | 蓝牙设备连接 | `broadcast:android.bluetooth.device.action.ACL_CONNECTED` |
| headset_plug | 耳机插拔 | `broadcast:android.intent.action.HEADSET_PLUG` |
| shutdown | 系统关机 | `broadcast:android.intent.action.ACTION_SHUTDOWN` |

## 6. 测试计划（纯 JVM 单测，`AnurTriggerPresetsTest` 4 例）

每条预设可解析为 Broadcast 且 raw 回读一致 / id 与字符串唯一 / 关键事件在表且描述可读 / 带 scheme 的广播不收录。

## 7. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `core/anur/.../AnurTriggerPresets.kt` | 预设表（纯 JVM） |
| `core/anur/src/test/.../AnurTriggerPresetsTest.kt` | 4 例契约单测 |
| `feature/anur/.../AnurScreens.kt` | 接线台速查区 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / anur 行说明 / 登记同步 |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 厂商 ROM 砍掉 / 延迟系统广播 | 宿主收不到即不触发（与所有广播消费方一致），限制说明写进 note |
| 后台投递受限 | 宿主进程被杀期间广播不投递；亮灭屏等仅动态注册可收的广播由宿主接线方式天然覆盖 |
| 预设被误当成「全部可用」 | note 逐条写明限制 |

## 9. 真机回归清单（待排期）

1. 亮屏 / 灭屏 / 解锁三条在 Android 12~15 的到达率；
2. 声明了 `broadcast:android.intent.action.SCREEN_ON` 的模块被触发；
3. 接线台复制 → 粘贴进 `.anur` 清单后安装校验通过。
