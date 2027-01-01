# DC-026 · 外观快照契约（abyss-appearance-v1）

> 深渊工具 Abyss Tools · 软件规格说明书（数据契约）  
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P0** ｜ 里程碑：**M0（N-APR-001 批次）** ｜ 承载形态：**跨进程只读快照（宿主 Provider → 三引擎插件）** ｜ 基线：**v0.12.156 / versionCode 325** ｜ 编制日期：**2026-12-28**

| 项 | 值 |
| --- | --- |
| 规格编号 | `DC-026` |
| 所属域 | 数据契约 |
| 承载形态 | ContentProvider 只读快照 JSON（`content://com.abyss.tools.appearance/snapshot`）+ 拉起 Intent 16 hex 修订号提示 |
| 当前状态 | 已实现（`AppearanceContract.kt` 唯一事实源 + 三插件仓逐字镜像；`AppearanceContractTest` / `AbyssAppearanceResolverTest` / `appearance_scope_gate.py` 三侧钉死） |
| 优先级 / 里程碑 | P0 / M0 |
| 标签 | fail-closed · revision 哈希 · TTL · BASE 冻结色板 · 36 色彩角色 · 镜像纪律 |
| 关联规格 | `N-APR-001`（能力规格）、`ADR-022`（决策）、`QA-014`（验收）、`DC-013`/`DC-019`（外观偏好域）、`DC-024`（plugin.json v3 只增不减先例） |
| 建议落盘路径 | `docs/abyss-specs/07-数据契约/DC-026-abyss-appearance-v1.md` |

---

## 1. 载体与常量

唯一事实源 `core/common/.../appearance/AppearanceContract.kt`（纯 JVM，kotlinx.serialization）；三插件仓镜像仅 package 行不同（`tools/fixtures/appearance_contract.sha256` 规范化哈希四处同值钉死）。

| 常量 | 值 |
| --- | --- |
| `SCHEMA` | `abyss-appearance-v1` |
| `AUTHORITY` / `URI` | `com.abyss.tools.appearance` / `content://com.abyss.tools.appearance/snapshot` |
| `HOST_PACKAGE` | `com.abyss.tools` |
| `ALLOWED_PLUGIN_PACKAGES` | 恰三包：`com.abyss.plugin.appbuilder` / `com.abyss.plugin.virusguard` / `com.abyss.plugin.linux` |
| `MAX_JSON_BYTES` | 8192（全量实测 ≈4.5KB） |
| `TTL_MS` / `FUTURE_SKEW_MS` | 6h / 5min |
| `EXTRA_APPEARANCE_REVISION` | `com.abyss.tools.plugin.APPEARANCE_REVISION`（仅 16 hex 提示，零主题 JSON） |
| `COLOR_ROLES` / `TYPE_ROLES` / `SHAPE_ROLES` | 36 / 15 / 8（material3 1.4.0 与 1.5.0 实测同集） |
| `BASE_DARK_ARGB` / `BASE_LIGHT_ARGB` | 32 / 29 显式角色（原始主题冻结表，宿主 Theme.kt 同源构造） |

## 2. 顶层字段

| 字段 | 类型 | 规则 |
| --- | --- | --- |
| `schema` | string | 精确 `abyss-appearance-v1`，不符即拒 |
| `revision` | string | 16 hex = SHA-256（canonical JSON，revision 置空）前 16 位；重算不一致即拒 |
| `issuedAtEpochMs` | long | TTL 6h；未来超 5min 即拒 |
| `hostVersionCode` / `hostPackage` | int / string | `com.abyss.tools` + versionCode ≥ 插件侧要求 |
| `themeId` | enum | 恰 10 态（BASE + 九档，`themeIdOf` 确定性投影与装配 when 分支顺序同构） |
| `darkTheme` | boolean | 宿主已裁决明暗（非三态） |
| `dynamicColorEffective` | boolean | 九档全关 + Android 12+ 才可为 true；与 themeId≠BASE 矛盾即拒 |
| `colors` | map | 36 角色 `AARRGGBB`；缺键 / 多键 / 非 8 hex / A≠FF 即拒 |
| `typography` | map | 15 角色 `{fontSizeSp, lineHeightSp?, fontWeight?, letterSpacingSp?, fontFamilyId}`；字族闭集 8 id |
| `shapes` / `shapeCut` | map + bool | 8 阶梯 dp 值 + 切角旗（HUD 赛博档 true） |
| `glass` | object | 19 项调校（intensity 0.4~1.6 / tintOpacity 0.1~1 / pressDeform 0~0.25 / reboundDamping 0.3~1 / snapshotScale 1~3 / paletteId 闭集 11 值 …） |
| `indicatorStyle` / `cyberpunkAccent` / `candyWheelBody` | enum | 与设置页 storageValue 同词表（`frosted`/`clear`、`eye_red`/`neon_cyan`/`flux_yellow`、五机身档） |
| `hud` | object | `{enabled, motion}`；`enabled=true` 且 themeId≠CYBERPUNK 即拒 |
| `background` | object | 仅语义结论 `{enabled, grayscale, scrim, sourceChoice, bridgeEnabled}`（scrim 0~0.75）；**零 URI / 路径 / 位图 / 像素** |
| `identity` | object | `{launcherIcon, hostLabel}`（插件 About / 状态条展示宿主身份徽章） |
| `applicability` | object | `{follow, mapped, hostOnly}` 三个 settingId 清单；空 / 重复即拒（覆盖矩阵 = `SettingsRepository` 外观域 `KEY_*` 全集，门禁 A4 断言零遗漏） |

## 3. fail-closed 校验（`parseAndValidate`）

十二类坏输入逐条被拒且错误码正确（`AppearanceContractTest` 全矩阵）：结构 / 超载 / 身份不符 → `E_APPEARANCE_SCHEMA`；revision 形态或重算不一致 → `E_APPEARANCE_REVISION`；过期或未来偏移 → `E_APPEARANCE_STALE`；宿主版本过旧 → `E_APPEARANCE_HOST_VERSION`；枚举与组合矛盾（hud×themeId、dynamic×themeId、paletteId 未登记）→ `E_APPEARANCE_ENUM`；色彩角色集 / 色值 / 透明度 → `E_APPEARANCE_COLORS`；数值域（NaN/Inf/越界）→ `E_APPEARANCE_RANGE`；调用方鉴权 → `E_APPEARANCE_CALLER_DENIED`；宿主签名反查 → `E_APPEARANCE_HOST_SIGNER`；宿主缺失 / 未发布 → `E_APPEARANCE_UNAVAILABLE`。

## 4. 鉴权与数据流

- 宿主侧：`Binder.getCallingUid()` → `getPackagesForUid` **恰一包** ∈ 白名单 → 签名证书 SHA-256 命中 `PublisherSignatures.PLUGIN_SIGNERS_SHA256`；任一不符 → 审计留痕 + `SecurityException`。不声明自定义 permission（防 squatting）。
- 插件侧：反查 authority 归属包 == `com.abyss.tools` 且签名命中宿主发布者指纹（与 `HostCallerTrust` 同款纪律）。
- 数据流：设置写入（Compose 态）→ `appearancePulse` 失效 → `AppearancePublishObserver` SideEffect → `AppearancePublisher.refresh()`（先验签后发布）→ revision 变化 → `notifyChange` → 插件 `ContentObserver` 重查重组；Provider 每次查询都重算（永远当下生效）。首帧无闪烁：插件私有缓存 + `EXTRA_APPEARANCE_REVISION` 命中即用缓存首帧，Provider 结果随后覆盖。

## 5. 版本演进

契约只增不减：破坏性变更必须新开 `abyss-appearance-v2` + 新能力 id，旧插件保留 v1 解析（`CAPABILITY_PATTERN` 同款纪律）。未知顶层字段两侧解析器均 `ignoreUnknownKeys`（前向兼容）。

## 6. 门禁（local_gate 第 37 步 `appearance_scope_gate.py`）

A1 Apex Agent 冻结（整文件哈希 + 接线锚）/ A2 白名单恰三包与鉴权锚 / A3 同源解析与四装配点自检锚 / A4 冻结表 + 11 字体夹具 + 外观键全覆盖 / A6 契约镜像规范化哈希 / A8 载荷边界（拉起 Intent 零主题 JSON、Provider 无 permission）/ A9 诚实边界 / A10 登记。`--self-test` 坏夹具自入第 7 步基线。

## 7. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| 0.1 | 2026-12-28 | 落库版（N-APR-001 §5 实施修正 7 的数值勘误已吸收：36 角色 / 8 阶梯 / 32+29 冻结 / flux_yellow / shapeCut） |
