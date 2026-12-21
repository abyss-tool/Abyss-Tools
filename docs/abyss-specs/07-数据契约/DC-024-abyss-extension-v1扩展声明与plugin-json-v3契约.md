# DC-024 · `abyss-extension-v1` 扩展声明与 plugin.json v3 契约

> 深渊工具 Abyss Tools · 软件规格说明书（数据契约）  
> 状态：**已实现（v1.0.0 · 宿主 `core:plugin` 扩展点注册表 + `abyss-plugin-linux` v0.5.0 契约夹具）** ｜ 优先级：**P0** ｜ 里程碑：**M3** ｜ 承载形态：**数据契约** ｜ 编制日期：**2026-12-21**

| 项 | 值 |
| --- | --- |
| 规格编号 | `DC-024` |
| 所属域 | 07-数据契约 |
| 当前状态 | 已实现（宿主侧单测 `ExtensionRegistryTest` / `ExtensionEnvironmentTest`；底座侧单测与 `tools/extension_point_lint.py`） |
| 优先级 / 里程碑 | P0 / M3 |
| 影响规格 | `N-SUB-001`、`QA-012`、`DC-100`（plugin.json v2）、`DC-102`（错误码表） |
| 依赖 | `ADR-007`（fail-closed）、`SEC-001`（三层信任链）、`N-SEC-001`（索引 detached 签名） |
| 替代/修订 | 在 `DC-100` 的 plugin.json v2 之上做**只增不减**增量；不改名、不删字段 |
| 标签 | 扩展点 · 槽位 · plugin.json · 索引 · 夹具即契约镜像 |

## 1. 定位

一份声明即一份契约：插件在 `plugin.json.extensions[]` 里声明自己贡献的扩展点，插件中心聚合成
`plugins.json`，宿主 `ExtensionRegistry` 仲裁后按槽位渲染。两侧夹具逐字节一致
（主仓 `core/plugin/src/test/resources/abyss-extension-v1.json` 与
`abyss-plugin-linux/tools/tests/fixtures/abyss-extension-v1.json`）。

## 2. plugin.json v3 增量（三个顶层可选键）

| 键 | 类型 | 缺省 | 说明 |
| --- | --- | --- | --- |
| `manifestVersion` | int | 无 | `3` = 带 `extensions` / `negotiation` |
| `negotiation` | string | `STRICT` | `STRICT` / `DEGRADE` / `PROVISIONAL`（大小写敏感，两侧与底座枚举一致）；非法值按 `STRICT` |
| `extensions` | array | `[]` | 扩展声明列表（§3） |

旧宿主 `ignoreUnknownKeys` 天然忽略这三个键；**`minHost` 不随 v3 提到 3**（保持 2）。

## 3. 扩展声明（`abyss-extension-v1`）

| 字段 | 必填 | 形态 / 约束 |
| --- | --- | --- |
| `id` | 是 | `^[a-z0-9]+(-[a-z0-9]+)*(\.[a-z0-9]+(-[a-z0-9]+)*)*$`，全局唯一；推荐以插件 id 为前缀 |
| `type` | 是 | 十类白名单之一（§4） |
| `provides` | 是 | 非空字符串：能力或实现标识（`pty` / `apk` / `vnc://127.0.0.1:5900`） |
| `slot` | 是 | 六槽位之一，且槽位必须接受该类型（§4） |
| `version` | 是 | SemVer（扩展点独立版本，热更新粒度） |
| `requiresFeatures` | 否 | 已登记特性名数组（超集判定；不满足时显示但标不可用） |
| `requiresCapabilities` | 否 | 能力 id 数组（`^[a-z0-9-]+-v[0-9]+$`） |
| `minHostApi` | 否 | 正整数，缺省 `3`；旧宿主忽略声明，不报错 |
| `rank` | 否 | `0..1000`，越小越靠前；槽位超限按它截断 |
| `title` | 否 | ≤ 40 字符，人话标题 |
| `iconKey` | 否 | ≤ 64 字符，宿主图标表内的键名（禁止任意资源引用） |
| `activity` | 否 | ≤ 255 字符，承载界面的 Activity 类名 |

签名摘要**不在**声明里：由宿主在发现时填充，不采信插件自报。

## 4. 类型与槽位白名单

| 槽位 | 接受的类型 | 上限 |
| --- | --- | --- |
| `nav` | `NAV_ENTRY` | 8 |
| `workspace` | `WORKSPACE_PANEL`、`DISPLAY_BRIDGE` | 12 |
| `panel` | `WORKSPACE_PANEL`、`FILE_SYSTEM`、`SNAPSHOT_STORE` | 12 |
| `terminal` | `TERMINAL_BACKEND` | 4 |
| `settings` | `SETTINGS_SECTION`、`THEME_CONTRIB` | 16 |
| `service` | `PORT_FORWARDER`、`TASK_STEP` | 32 |

十类扩展点每一类至少有一个槽位可落座（单测断言）。新增类型 / 槽位须走 ADR 评审。

## 5. 仲裁结论与错误码

| 结论 | 码 | UI |
| --- | --- | --- |
| 可用 | — | 渲染入口，点击经 `ACTION_EXTENSION_OPEN` 拉起 |
| 宿主 API 不足 | `X_EXT_HOST_API_TOO_LOW` | 显示并说明需升级主壳 |
| 插件未安装 | `E_DEP_MISSING` | 显示并引导安装 |
| 能力 / 特性不满足 | `X_EXT_UNAVAILABLE` | 显示并点名缺失的能力 / 特性 |
| 槽位已满 | `X_EXT_SLOT_FULL` | 不渲染入口，进诊断导出 |
| 来源不可信 | `E_SIGNATURE_MISMATCH` | 不注册，进诊断导出 |
| 类型未登记 | `X_EXT_TYPE_UNKNOWN` | 不注册，进诊断导出 |
| 槽位越界 | `X_EXT_SLOT_DENIED` | 不注册，进诊断导出 |
| id 重复 | `X_EXT_DUPLICATE_ID` | 保留 rank 更小的一条 |

协商诊断码：`X_NEG_HOST_API_DEGRADED`（兼容模式）、`X_NEG_PROVISIONAL`（预览档）。

## 6. 能力描述符增量（`capabilities["linux-runtime-v2"]`）

- 域为注册表式 `DomainDescriptor`：`id` / `kernel` / `coldStartMs` / `features` /
  `plannedFeatures` / `assets` / `residentCapable` / `implemented`；
- `implemented = false` 表示「规格已声明、引擎尚未随版本提供」（QEMU / UML 在 v0.5.0 即如此）；
- `capabilities["linux-runtime-v1"]` **冻结不变**（底座 `tools/capability_compat.py` 对照冻结基线守护）。

## 7. 夹具与门禁

- 主仓：`ExtensionRegistryTest`（仲裁矩阵）、`ExtensionEnvironmentTest`（能力环境装配）、
  `PluginManifestV2Test`（v3 增量解析与旧字段不变）；
- 底座：`tools/extension_point_lint.py`（schema / 类型 / 槽位）、`tools/capability_compat.py`、
  `tools/migrate_v3.py`（v2 ⇄ v3 幂等迁移）。
