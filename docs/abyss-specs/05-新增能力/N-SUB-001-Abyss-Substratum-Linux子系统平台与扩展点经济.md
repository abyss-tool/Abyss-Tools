# N-SUB-001 · Abyss Substratum（深渊基岩）· Linux 子系统平台与扩展点经济

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）  
> 状态：**M0 契约冻结已落地（底座 `abyss-plugin-linux` v0.5.0；宿主侧扩展点注册表与协商随本规格入库）；M1–M4 规划中** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**跨仓（主壳 `core:plugin` + `abyss-plugin-linux` + `Abyss-Plugins` 索引）** ｜ 编制日期：**2026-12-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-SUB-001` |
| 所属域 | 05-新增能力 |
| 当前状态 | M0 已落地（契约单测 + 门禁在 GitHub Actions 全绿）；宿主工作台槽位化、QEMU / UML 域、常驻与端口转发引擎待 M1–M3；真机矩阵待执行 |
| 优先级 / 里程碑 | P1 / M3 |
| 影响规格 | `DC-024`（扩展声明契约）、`QA-012`（验收判据）、`ARC-102`（PluginBroker）、`N-PLG-003`（插件 UI 入口发现）、`DC-102`（错误码表） |
| 依赖 | `ADR-100`（Linux 插件解耦）、`ADR-006`（纯 JVM 边界）、`ADR-007`（fail-closed）、`ARC-011`（能力档位超集判定） |
| 替代/修订 | 取代 2026-12-20 元宝《Abyss 子仓库与扩展点方案》DS-1.0 中的破坏性迁移设计（见 §3）；完整方案文档见 `abyss-plugin-linux/docs/substratum/` |
| 标签 | 扩展点 · 能力协商 · 槽位 · 常驻子态 · Linux 子系统 · 宿主零改动 |

## 0. 结论先行

- **定位**：把 `abyss-plugin-linux` 已落地的会话内核、授权链、资产通道与错误码体系，产品化为一套
  **可被任意插件消费、可被任意扩展点接入**的能力经济。终端、文件、包管理、图形桥接、主题
  不再是宿主硬编码的工具页，而是宿主按**槽位**渲染的扩展点。
- **量化判据**：新增一个扩展点后宿主 APK 二进制不变（`QA-012` AC-010）。
- **落地范围（本规格随 PR 入库）**：
  1. 宿主 `core:plugin`：`ExtensionRegistry`（发现 / 校验 / 槽位仲裁 / 不可用原因）、
     `ExtensionEnvironment`（能力环境装配）、`NegotiationPolicy`（协商替代硬拒）；
  2. 宿主 `plugin-sdk`：`HOST_API_VERSION` 2 → 3、`ExtensionDeclaration` 数据载体、
     `ACTION_EXTENSION_OPEN` / `EXTRA_EXTENSION_ID`；
  3. 宿主 UI：插件详情页「扩展点」分区（可用即打开，不可用给出人话原因）；
  4. 安装期 `minHost` 门槛、中介服务消费方动态登记、「打开插件应用」不再依赖下载缓存。

## 1. 六层栈与依赖方向

| 层 | 职责 | 落点 |
| --- | --- | --- |
| L0 执行域与内核 | PRoot（已实现）/ QEMU / UML（声明未实现） | `abyss-plugin-linux` `:domain-proot` / `:domain-qemu` |
| L1 运行时内核 | 会话编排（10 态 + 常驻子态）/ 配额 / 审计 / 原语路由 | `abyss-plugin-linux` `:session` |
| L2 能力总线与契约 | 能力描述符 / 协商 / grant / 错误码 | `abyss-plugin-linux` `:runtime-api` + 宿主 `PluginBroker` |
| L3 扩展点与 SDK | 类型系统 / 发现 / 生命周期 / 槽位 / 权限 | 宿主 `core:plugin` `ExtensionRegistry` + `DC-024` |
| L4 宿主工作台与 UI | 槽位化渲染（本批次：插件详情页扩展点分区） | 宿主 `feature:plugins` |
| L5 分发运维 | 索引聚合 `extensions`（hubVersion 0.6.0）/ 签名 / 灰度 | `Abyss-Plugins` |

依赖只允许向下；`feature → feature` 依赖禁止（`ARC-100 §3`）。L5 横切但不得成为信任源。

## 2. 扩展点经济（L3）

- **类型白名单封顶 10 种**：`NAV_ENTRY` / `WORKSPACE_PANEL` / `TERMINAL_BACKEND` / `FILE_SYSTEM` /
  `DISPLAY_BRIDGE` / `PORT_FORWARDER` / `SNAPSHOT_STORE` / `TASK_STEP` / `SETTINGS_SECTION` / `THEME_CONTRIB`。
  新增类型须走 ADR 评审（防扩展点膨胀）。
- **槽位**：`nav` / `workspace` / `panel` / `terminal` / `settings` / `service`。`service` 专供无界面的
  扩展点（端口转发、蓝图步骤）—— 不强迫它们声明一个界面槽位。每类扩展点至少有一个槽位可落座。
- **仲裁纪律**（`ExtensionRegistry`，全部 fail-closed）：
  1. 来源不可信 → 不注册（`E_SIGNATURE_MISMATCH`）；
  2. 类型未登记 / 槽位越界 / id 重复 → 不注册（`X_EXT_TYPE_UNKNOWN` / `X_EXT_SLOT_DENIED` / `X_EXT_DUPLICATE_ID`）；
  3. 宿主 API 不足 → 注册但不可用（`X_EXT_HOST_API_TOO_LOW`）；
  4. 所需能力 / 特性不满足 → **显示但标不可用并给出人话原因**（`X_EXT_UNAVAILABLE`）；
  5. 槽位超限 → 按 `rank` 截断（`X_EXT_SLOT_FULL`）。
- **发现事实源**：`plugin.json.extensions[]` → 插件中心 `sync_index.py` 聚合 → **minisign detached 签名**
  的 `plugins.json`。扩展元数据因此天然纳入签名（补 `SEC-006` 缺口），不采信插件自报；
  已安装 APK 的签名在宿主绑定 / 打开面板时按发布者指纹校验。
- **界面承载**：宿主以 `ACTION_EXTENSION_OPEN` + `extensionId` extra 拉起插件声明的 Activity；
  插件未声明该动作串时回退到启动入口（兼容承载，`N-PLG-003`）。

## 3. 与元宝 DS-1.0 的差异（落地改进）

| # | DS-1.0 | 本规格 | 理由 |
| --- | --- | --- | --- |
| 1 | 插件 `minHost` 升到 3，旧宿主 fail-closed | **`minHost` 保持 2**；v3 增量放在扩展声明的 `minHostApi` 与描述符的 `hostApi` | 宿主 API 不足时按协商策略处理，不把「宿主升级」转嫁成用户的安装门槛 |
| 2 | 扩展声明同时放 APK `meta-data` | 只走签名索引 | 索引即签名通道，无需新增签名流水线 |
| 3 | 五个槽位 | 六个（增 `service`） | 非界面扩展点需要归属 |
| 4 | 域 `features` 即「支持」 | 描述符增 `implemented` / `plannedFeatures` | QEMU / UML 引擎未接入，须如实标注 |
| 5 | `mediator` 改名 `CapabilityRegistry` | 保留 `PluginBroker` | 改名无收益，只带来三仓同步修改 |
| 6 | 破坏性变更集中 M0–M1 | 只增不减；v1 描述冻结；`migrate_v3.py` 可反向回滚 | 真正要破坏的只有「宿主硬编码工具页」 |

## 4. 能力协商（FR-005）

宿主 API 低于插件要求时：`STRICT`（缺省）拒绝 `E_HOST_API_TOO_LOW`；`DEGRADE` 放行并标注
「当前为兼容模式」（`X_NEG_HOST_API_DEGRADED`）；`PROVISIONAL` 仅注册描述符（`X_NEG_PROVISIONAL`）。
缺省 / 非法值一律按 `STRICT`。落点：`DependencyResolver.hostGate`（依赖解析）、
`PluginInstaller.hostApiGate`（**安装期**即拒绝，此前装完才在开会话时失败）。

## 5. 常驻子态（FR-004，契约已落地、引擎待 M1）

常驻是 READY 的可逆子态，不新增顶层状态；`SessionGate` 增 `ENTER_RESIDENT` / `EXIT_RESIDENT` /
`RESTORE` 三个操作（仅 READY 放行）；有界重启 15s ×2 封顶 300s、最多 5 次，耗尽报
`X_RES_RESTART_EXHAUSTED` 并停止自动重启。端口规则只允许回环地址与高位端口。

## 6. 走查修复（安装 → 启动 → 运行，2026-12-21）

| 缺陷 | 修复 |
| --- | --- |
| 索引声称 Linux 插件 0.4.0，实际 Release 只有 0.3.0 骨架包 | 发布 v0.5.0 并滚动索引；索引侧补版本一致性门禁 |
| 面板设置只存在内存，进程回收后回到默认值 | 改为持久化（`abyss-plugin-linux`） |
| 未登记错误码 `E_PTY_FAILED` | 改用 `E_RUNTIME_UNAVAILABLE`（`abyss-plugin-linux`） |
| 宿主「打开插件应用」依赖缓存 APK，清缓存后按钮消失 | 包名优先取索引 `packageName` |
| 宿主安装时不校验 `minHost` | 安装期 fail-closed（§4） |
| 宿主中介服务用静态消费方白名单，新消费方被拒 | 动态登记 + 静态兜底；放行后仍走 `CapabilityBinder` 四重校验 |
| 宿主绑定插件、校验消费方时只认主壳自更新密钥，而插件 APK 由插件仓的发布密钥签名 —— 所有已发布插件都被「签名与发布者指纹不符」拒绝 | 钉死插件发布指纹集合 `PublisherSignatures.PLUGIN_SIGNERS_SHA256`（只增不减），两处校验命中任一枚即通过；宿主自更新仍只认 `PINNED_SHA256` |

## 7. 坦白清单

- QEMU / UML 域引擎、常驻会话与端口转发引擎尚未接入（描述符如实标注）。
- 真机矩阵（ptrace 策略 / Shizuku 授权 / PTY / `apk` 联网 / TCG 帧率 / 16KB 对齐）待执行，见 `QA-012`。
- AC-010 的宿主 APK sha256 逐字节比对需在发版留痕中执行。
