# N-SETE-001 · SetEdit 系统设置编辑器

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置（新增 `:feature:setedit` 模块 + `:app` 双壳接线；纯 JVM 指令面可单测）** ｜ 基线：**v0.12.141 / versionCode 310（开发仓 main 快照 `2cf69d0e`）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-SETE-001` |
| 所属域 | 05-新增能力（系统工具域 · 数据透视） |
| 当前状态 | 已实现 · 待真机回归（三命名空间结构化编辑 / 类型推断与输入校验 / 差异预览 / VerifiedAction 断言回滚 / 危险键红名单 / 哨兵键路由 / 收藏 / 会话历史恢复已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M2 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `2cf69d0e`；`AppInfo.kt` = `0.12.141 / 310`；`SPEC-INDEX.md` 登记 396 份（含本规格） |
| 关联规格 | `SHL-009`（VerifiedAction 读回断言 / V1 构造完整性门禁）、`ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 内核）、`FEAT-039`（权限矩阵）、`N-POL-001`（同款断言回滚语义援引）、`N-ENG-011`（地标）、`FEAT-004`（位置伪装 —— mock_location 哨兵归口） |
| 标签 | settings 三命名空间 · 类型推断 · 断言回滚 · 危险键红名单 · 哨兵键路由 |

---

## 0. 结论先行

- **一句话**：`system` / `global` / `secure` 三命名空间的**结构化**键值编辑器 —— 把 Shizuku 工具箱散点 `settings` 指令升级为表格化编辑流：列表 → 编辑（类型校验 + 差异预览）→ `settings put` 读回断言 + 失败自动回滚（null → `settings delete` 回滚语义）。
- **诚实边界**：危险键（`adb_enabled` / `usb_debugging` 等）**追加确认不拦截**（用户对自己设备的最终决定权）；哨兵键（`mock_location`）**路由到对应功能页**而非就地编辑（功能页自带生效态断言与回滚，就地编辑会绕过该纪律）；类型推断只服务输入校验，不猜测键语义。
- **写入纪律**：每条写入经 `VerifiedAction`（apply `settings put` → verify `settings get` 读回断言 → 不符自动回滚还原旧值）；「系统未接受，已回滚」如实上屏。
- **承载形态**：`BUILT_IN`，id `settings-editor`，SYSTEM 分类，`required = SH` + `shizukuDual("说明卡", "列表 / 编辑")`。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 像桌面 SetEdit 一样浏览与编辑三命名空间键值 | FR-001 / FR-002 |
| U2 | 改错了能一键恢复原值 | FR-003 |
| U3 | 高频键有说明速查，危险键有警示 | FR-004 / FR-005 |
| U4 | 改动有据可查 | FR-006 |

### 1.2 非目标（范围外，明确不做）

1. **键语义托管**：不做任何键的自动调优（速度类宣称红线，`N-UI-002` 纪律）；`netpolicy` / 无障碍相关键不收进速查表的推荐位。
2. **持久历史**：历史为会话内（最近 50 条），不落盘（改键记录涉及隐私面，最小化保存）。
3. **root-only 键**：读不到就显示 null（secure 命名空间部分键对 shell uid 不可见是系统如实返回）。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 差异预览 | 提交前展示 `旧值 → 新值` 的确认卡 |
| 危险键红名单 | 追加确认的键表（关闭可能断开 Shizuku 链路 / 触发开箱向导） |
| 哨兵键 | 由既有功能页管辖的键（`mock_location` → 位置伪装）：路由跳转，不就地编辑 |

## 2. 现状锚点（`2cf69d0e` 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `feature/shizukukit` | `settings` 指令面板存在（散点命令形态），无结构化表格 —— 本规格是「升级」而非替代（工具箱保留原始指令面） |
| `core/shell` | `ShizukuCommands.shellQuote` / `requireSafeToken` 白名单齐备；`VerifiedAction` + `ActionRunner` + `EffectState` 设施齐备 |
| `feature/syspower` | 同款「读取列表 → 差异写入 → 断言回滚」页面范式先例 |

## 3. 能力边界

| 层 | 可达性 | 本规格的处置 |
| --- | --- | --- |
| `settings list/get/put/delete` | shell uid 可执行 | 全结构化编辑流 |
| secure 命名空间部分键 | 返回 null | 如实显示 null（不猜测语义不盲写） |
| `mock_location` | 归位置伪装管辖 | 哨兵路由（FEAT-004 的生效态断言不被绕过） |

## 4. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | 三命名空间页签；`settings list` 解析为键值表（首个 `=` 后全归值，`null` 字面量归 null，坏行跳过计数上报）；键名即时过滤；收藏档（SharedPreferences） | `SetEditCommands.parseList` / `SetEditState` |
| FR-002 | 编辑流：当前值与类型 → 新值输入（类型校验：int 键只收整数、float 键收数字，不符拒绝提交）→ 差异预览卡 → `settings put`（VerifiedAction：读回断言 → 不符自动回滚） | `validateNewValue` / `SetEditActions.put` / `EditDialog` |
| FR-003 | 会话历史最近 50 条（旧值 → 新值），一键「恢复原值」同走 VerifiedAction | `SetEditState.pushHistory` / `restoreHistory` |
| FR-004 | 常用键速查表（~38 条静态说明文案）；未收录键显示通用说明（「改前自行确认语义」，不猜） | `SetEditCommands.keyHints` |
| FR-005 | 危险键红名单（`adb_enabled` / `usb_debugging` / `install_non_market_apps` / `device_provisioned` / `user_setup_complete`）：追加确认 + 危险理由；**哨兵键**（`mock_location`）路由跳转位置伪装页，不就地编辑 | `dangerousKeys` / `sentinelKeys` / `EditDialog` |
| FR-006 | 删除动作：`settings delete` 读回 null 断言 + 回滚写回旧值；全部动作经 `ActionSink` → DiagnosticsLog（EFFECT_VERIFY） | `SetEditActions.delete` / `setEditActionSink` |

## 5. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `Namespace` | SYSTEM / GLOBAL / SECURE | 参数名与显示名同构 |
| `SettingsKey` | namespace / key / value? | value 为 null 表示系统返回 null（如实） |
| `ValueType` | NULL / INT / FLOAT / STRING | 推断仅服务输入校验 |
| `VerifiedAction<String?>` | verify 返回读回值 | `expect = { it == newValue }`；回滚 null → `settings delete` |

## 6. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | VerifiedAction V1 构造完整性 | apply/verify/rollback/expect 四件套显式（`verified_action_guard.py` CI 第 9 步） |
| 2 | 纯 JVM 内核（ARC-008） | `SetEditCommands` / `SetEditActions` 零 Android import，伪造网关可单测 |
| 3 | 注入面收敛 | 键名 `requireSafeToken`（空格 / 元字符拒绝，单测钉死）；值一律 `shellQuote` |
| 4 | 哨兵键不绕过功能页纪律 | `sentinelKeys` 静态表 + 路由按钮（编辑入口缺位） |
| 5 | 地标 | `tools/landmarks.txt` +3（id / 路由 / 页面 / 内核 / 动作工厂） |
| 6 | 权限矩阵 | `required = SH` + 说明卡模式；`ToolCatalogTest` 45 计数同步 |

## 7. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 类型推断四态夹具（int / -int / float / 科学计数 / 字符串 / null 字面量归一）全绿 |
| AC-2 | 输入校验矩阵：int 键拒 1.5 与 abc、float 键收数字拒字符串、null / 字符串键自由输入、空值拒绝（`SetEditCommandsTest`） |
| AC-3 | 列表解析：值内等号不截断（`Pixel=8 Pro`）、null 字面量归 null、坏行跳过计数、CRLF 兼容 |
| AC-4 | VerifiedAction 指令序列（伪造网关）：put 的 apply/verify 命令序与 `expect` 判定；回滚双形态（旧值 null → `settings delete`；非空 → `settings put` 旧值）；delete 读回 null 才算生效 |
| AC-5 | 红名单 / 哨兵键静态表：`adb_enabled` / `usb_debugging` 在册；`mock_location` 路由位置伪装；两表零重叠 |
| AC-6 | `bash tools/local_gate.sh --jvm` 31 步全绿（N-DSG-002 起含 route_ui_lint）；`./gradlew test` 全绿；CI `Build & Test` 为合并判决唯一事实源 |

## 8. 实现清单

| 文件 | 角色 |
| --- | --- |
| `feature/setedit/build.gradle.kts` | 新模块 |
| `feature/setedit/.../SetEditCommands.kt` | 指令面 + 解析 + 类型推断 + 红名单 / 哨兵 / 速查表（纯 JVM） |
| `feature/setedit/.../SetEditActions.kt` | VerifiedAction 工厂（put / delete 双动作 + null→delete 回滚语义，纯 JVM） |
| `feature/setedit/.../SetEditScreen.kt` | 功能页 + 状态容器（三页签 / 编辑对话框 / 危险键确认 / 历史面板 / 收藏） |
| `feature/setedit/src/test/.../SetEditCommandsTest.kt` | 15 例契约单测（含伪造网关指令序列） |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 45 计数与权限矩阵 |
| `AbyssRoot.kt` / `PagingTabContent.kt` | 双壳接线（哨兵键经 onOpenTool 路由回功能页栈） |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` / `docs/深渊工具_全仓自检方案.md` | 地标 / 计数 / 登记 |

## 9. 未做事项与待真机验证

1. **键速查表覆盖度**：首版 ~38 条高频键；未收录键显示通用说明，待用户反馈扩充（不猜语义）。
2. **OEM 私有键**：厂商自定义键（如 `*#*#` 工程模式位）不进速查表（语义不明，避免误导）。
3. **真机矩阵**：secure 命名空间 shell uid 不可见键清单采样；写入后系统行为延迟（读回断言已按 ActionRunner 双延迟序列执行）；危险键二段确认在真机的操作路径。
4. **历史持久化**：会话内历史不落盘（隐私最小化裁决）；若用户要求持久可后续批次加 DataStore。

## 10. 依据

- 《深渊工具_逆向工具箱对标方案》M2 批次；「SetEdit 系统设置结构化编辑」缺口的内置裁决（§3 迁移矩阵）。
- 仓内先例：`N-POL-001`（策略面板断言回滚语义）、`N-NET-002`（VerifiedAction 动作工厂 + 伪造网关单测范式）、`feature/syspower`（列表 → 差异 → 断言页面范式）。
