# P2-A 编码启动准备（只读调查结论）

> 性质：**编码授权前的准备材料**。全部内容来自只读调查，未创建或修改任何产品代码。授权状态：**P2-A 编码授权未给出**。
> 基线：main `6dd1f099` ｜ 调查：2026-12-29 ｜ 配套：`U1-U7/`（蓝图）、`docs/decisions/approved/P2-A签批包/`（签批包）

## 1. 模块形态模板（`:core:privilege` 同款，`N-DPR-001` FR-009）

```kotlin
// core/device/build.gradle.kts（授权后创建；对齐 core/privilege/build.gradle.kts）
plugins { alias(libs.plugins.kotlin.jvm); alias(libs.plugins.kotlin.serialization) }
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
dependencies {
    implementation(libs.kotlinx.serialization.json)   // DC-027 解析（ignoreUnknownKeys）
    testImplementation(libs.junit)                     // JUnit 4.13.2（本仓纯 JVM 模块既有基座）
}
```

- 零 `android.*` / `androidx.*` import（ADR-006 / ARC-008）；
- `kotlinx-coroutines` 非必需（裁决为纯函数，无异步）；
- 工具链事实源 = `gradle/libs.versions.toml`：kotlin 2.5.0、serialization 1.13.0、junit 4.13.2。
  **观察项**：根 `AGENTS.md` 工具链行写「Kotlin 2.3.21」，与 toml（2.5.0）不一致——属既有文档漂移，编码前请负责人确认以 toml 为准（本准备材料按 toml）。

## 2. 测试基座

- 本仓纯 JVM 模块测试用 **JUnit 4**（`org.junit.Assert.*`，`:core:privilege` 10 个测试文件一致）；不引入 kotlin.test / 新框架。
- 夹具位置：`core/device/src/test/resources/compat/`（`DC-027` §7：合法清单 + 逐类坏输入 + 降级 + 前向兼容 + 裁决器夹具）；参照 `core/privilege/src/test/resources/nexus/grant-v1.json` 的「夹具即契约镜像」纪律。
- CI：`./gradlew test`（Build & Test Job）；本地门禁 `--jvm` 不跑 Gradle，**单测以 Actions 为唯一事实源**（沙箱无 Gradle）。

## 3. 门禁登记面（授权后逐项接线，`U7`）

| 门禁 | 现状 | `:core:device` 接线动作 |
|---|---|---|
| `settings.gradle.kts` | 60 include | 追加 `include(":core:device")` |
| `module_registry_gate` | settings ↔ 磁盘 ↔ README 三方一致 | README 模块地图「61 个」→「62 个」（README 第 165 行） |
| `test_presence_gate` | 登记制 | 模块首建即带 `src/test` → **无需登记** |
| `nexus_invariant_gate` I-4 | 纯 JVM 检查硬编码 `core/privilege/src/main` | 扫描面扩展覆盖 `core/device/src/main`（FR-009；需改 `tools/`，属门禁代码非产品代码，仍随编码 PR） |
| `landmark_check` | 地标登记 | 新模块入口登记 1 条（函数签名级） |
| `local_gate.sh` / `ci.yml` | 37 步 | 步号登记（是否与 P2-B 合并落步由负责人裁决，见确认版） |
| `SPEC-INDEX.md` | 维护者脚本再生 | 不手改 |

## 4. 既有设备读取点（`N-DPR-001` §1 锚点，实测）

| 位置 | 用途 | 与 `:core:device` 的关系 |
|---|---|---|
| `feature/disguise/.../ModelSpoofScreen.kt`、`DeviceProfiles.kt` | 机型伪装的**伪造档案** | **两个数据源，不得混用**（规格 §2.2） |
| `feature/mcplab/.../McpTools.kt` | `device.info` 只读工具 | P3 装配后可改为消费 `DeviceProfile`（非 P2-A 范围） |
| `feature/lantransfer/.../LanTransferRepository.kt` | LocalSend 机型宣告 | 同上 |
| `core/shell/.../VerifiedShellActions.kt` | shell 动作 | P3 探测通道经 `registry.nexusShellGateway`（I-10） |

`core/common` 已有 `SemVer` / `SemVerRange`（含测试）——P5 装配层 `minApp` 比较直接复用，禁止手写 `split(".")`（AGENTS.md 模块纪律 3）。

## 5. 模块依赖图（目标）

```
:core:device (纯 JVM)
 ├── model/     DeviceProfile, KernelVersion, SelinuxState            (U1)
 ├── compat/    CompatProfile, CompatibilityStatus, DataSource,
 │              CompatVerdict, MatchEvidence                        (U2, U4)
 ├── parse/     PropParsers, PropReadings, parseAndValidate, E_COMPAT_*(U5)
 └── adjudicate/CompatAdjudicator (object, 纯函数)                    (U3)
依赖：仅 kotlinx-serialization-json + kotlin stdlib；不依赖 :core:common（避免反向依赖；如需 SemVer 由装配层注入）
```

## 6. 实施顺序与编码 PR 计划（授权后执行）

| 步 | 内容 | 测试 | 提交 |
|---|---|---|---|
| 1 | U7-a：模块骨架（build / settings / README 地图 / 空测试） | `./gradlew :core:device:test` 空跑通过 | `feat(core:device): 模块骨架` |
| 2 | U1 + U5-a：模型 + PropParsers（含 B-001/B-005 夹具） | B-001、B-005 | `feat(core:device): DeviceProfile 与解析内核` |
| 3 | U2 + U5-b：CompatProfile + parseAndValidate + 错误码矩阵 | C-001b、C-004 | `feat(core:device): abyss-compat-v1 契约与校验` |
| 4 | U3 + U4：CompatAdjudicator + verdict / evidence / allowsHighPrivilege | C-001a、C-002、C-006～C-010、A-010、CE-1～CE-4、排列不变性 | `feat(core:device): 裁决内核` |
| 5 | U7-b：门禁接线（nexus_invariant_gate 扫描面 / landmark / 步号）+ 档案更新 | 门禁全绿 | `build(tools): :core:device 门禁接线` |
| 6 | 完整回归 + 映射表（用例 ↔ FR ↔ 规格）→ 创建编码 PR | Actions 全绿 | PR：`feat(core:device): P2-A 纯 JVM 内核（N-DPR-001 / N-DCP-001 / DC-027 0.3）` |

建议**单个编码 PR、按单元分提交**（模块须一次性登记，拆 PR 会使 module_registry_gate 中间态红）。

## 7. 验收标准（编码 PR 合并条件）

- `./gradlew test` 全绿；`local_gate.sh --jvm`（含新步号）全绿；Actions 四 Job 绿；
- 用例 ↔ FR ↔ 规格章节映射表随 PR 提交，覆盖 U6 矩阵全部「P2-A 范围」行；
- 裁决器输出域断言：任何分支不产出 UNTESTED；排列不变性属性测试通过；
- diff 范围 = `core/device/**` + `settings.gradle.kts` + `tools/**`（门禁）+ README 模块地图 + `docs/` 档案更新；无越界文件；
- 代码注释引用裁决编号一律带 `P2A-` 限定前缀（命名空间方案）。

## 8. 代码审查清单（编码 PR 用）

1. 零 `android.*` import；2. fail-closed：坏档案拒整档、无静默默认值；3. 设备侧 null 绝不当通配；4. 裁决纯函数、无 I/O、无全局状态；5. 禁 `first()` / `maxBy()` 决定裁决结果；6. 证据按 profileId 字典序仅作呈现；7. PATCHED 当日含（≥）；8. UNSUPPORTED 先判且禁携 patchedAfter；9. 正则非法即拒整档（`PatternSyntaxException` → `E_COMPAT_VALUE`）；10. 重复键：同值首见、异值不取值、计数上报；11. 编码注释编号限定前缀；12. 无新增依赖；13. 测试名含 QA 用例编号（如 `C009_permutationInvariance`）。

## 9. 风险与回归点

| 风险 | 说明 | 缓解 |
|---|---|---|
| 正则语义（C1 方案未裁决） | 后缀匹配 vs 全串 vs 子串，实现与测试不同 | 开工前须裁决（专项审查 §5） |
| 偏序比较复杂度 | 每作用域 O(n²)，档案量小（十级） | 可接受；证据列出冲突对 |
| 日期比较 | `securityPatch` / `patchedAfter` 字符串 `YYYY-MM-DD` | 规格已定形态；严格解析，坏形态 `E_COMPAT_DATE` |
| 反序列化前向兼容 | `ignoreUnknownKeys=true`；未知字段不拒、已知字段值域拒 | 夹具覆盖「新增未知字段不拒」 |
| 工具链漂移 | AGENTS.md 与 toml 的 Kotlin 版本不一致 | 开工前确认 |
| 与 P2-B 的边界 | 资格门静态门禁（G-6）不在 P2-A | 不提前落门禁，仅记录 |

## 10. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 只读调查首版（模块模板 / 测试基座 / 门禁登记面 / 依赖图 / 实施顺序 / PR 计划 / 审查清单 / 风险）。 |
