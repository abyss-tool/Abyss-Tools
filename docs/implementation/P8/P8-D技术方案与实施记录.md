# P8-D 技术方案与实施记录（pr_guard R4 精度收紧 + 跨仓重放同步）

> 批次：P8-D｜ 授权：负责人《Abyss Tools · P8 全阶段自主研发与合并授权书》（2026-12-30）
> 基线：main `9af15ba2`（v0.12.175 / code 344）｜ 分支 `feat/p8d-r4-precision`

## 1. 问题

R4 玻璃归口的规则文字是「vendored 玻璃库（com.kyant.backdrop）只允许 `core:designsystem` 的 **glass 包**与 vendor 本体引用」，但实现中的允许前缀是整个 `core/designsystem/`——designsystem 其余子包（如 `theme/hud`）的直引从未被拦（存量 `HudGlass.kt` 直到 P8 合并批才靠人工审查收口）。文字与实现不一致，门禁存在系统性盲区。

## 2. 收紧内容

| 项 | 旧 | 新 |
|---|---|---|
| 允许前缀 | `("core/designsystem/", "vendor/")` | `(".../designsystem/glass/"（main）, ".../designsystem/glass/"（test）, "vendor/")` |
| import 判定 | `\bimport\s+com\.kyant\.backdrop\b`（任意位置） | `^\s*import\s+com\.kyant\.backdrop\b`（行首锚定：注释 / 字符串中的 import 文本不误判；注释行另有 `is_comment` 整行排除双保险） |
| FQ 直引 | 不检测 | 新增 `(?<![\w.])com\.kyant\.backdrop\.[A-Za-z]` 补扫——`typealias X = com.kyant.backdrop.Backdrop` 转发与不经 import 的全限定类型引用两种绕过形态与 import 同罪 |
| 自测夹具 | 2 例（R4 正反各一） | +8 例：非 glass 子包（theme/hud）必须红；glass 测试源集与 vendor 本体精确放行；注释里的 import 文本不混淆；FQ / typealias 转发红；门面别名（GlassBackdrop）绿 |

收紧后全仓现状复核：glass 包与 vendor 之外的 `com.kyant` 引用 = **0**（P8-A 合入后成立）。

## 3. 跨仓重放同步（sync_copy_ledger pr_guard 家族）

按 2026-12-28 审计裁决（「四插件仓副本为**漏同步而非合理定制**，收敛动作：以主仓为准重放同步」）执行：

| 仓 | main 变更 | 内容哈希复核 |
|---|---|---|
| Abyss-Tools-Preview | `4992adc8` → `7ad132ed` | ✓ 与主仓逐字节一致 |
| abyss-plugin-app-builder | `aa47c3e9` → `5429aee4` | ✓ |
| abyss-plugin-linux | `718d1a48` → `bf532fdd` | ✓ |
| abyss-plugin-phone-server | `45924570` → `ca9c6cdd` | ✓ |
| abyss-plugin-virus-guard | `4c338497` → `225d28e3` | ✓ |

- 推送方式：Git Data API（blob → tree → commit → ref，`api.github.com` 直达；git 协议当时不稳）。五个插件仓的发布类工作流均为 `workflow_dispatch` 手动触发——直推 tools 文件只触发其 plugin-ci（构建 + 测试），**不会触发发布**。
- 台账更新：源与 5 目标哈希全部对齐 `f52f6a16…`，drift=false，挂账的「漏同步」注记清零。
- 顺带事实重记（本批远程审计发现，非本批引入）：`plugin-ci.yml` 家族（kind=external，按仓变体）有 3 处「审计后仓库又推进」的漂移（app-builder 源 + linux / virus-guard 目标），按门禁自身指引重记实际哈希 + 注记，不回写同步、不扩批。

## 4. 验证

| 检查 | 结果 |
|---|---|
| pr_guard `--self-test` | ✅ 45 例全绿（含新增 8 例） |
| 本批差分自扫（BASE=main → HEAD） | ✅ 无违规 |
| sync_copy_gate 本地 | ✅ 14 家族一致 |
| sync_copy_gate `--audit-remote` | 漂移 1 处 = 主仓 pr_guard 未提交项（本 PR 合入即对齐）；其余全部一致 |
| 全仓 JVM（CI 同款，60 模块） | ✅ 3,513 / 0 失败 / 0 跳过（本批零 Kotlin 改动，代码树与已验证 main 逐字节一致） |
| 37 步门禁 | ✅ EXIT=0 |

## 5. 边界

- 未改动 R4 以外的任何规则（R1–R3、R5、R6 逐字保留）。
- 插件仓获得主仓完整规则集（含其旧版没有的 R5 / R6 / 跨行补扫）——这是审计既定裁决；其 PR 将在触碰相应行时才受新规则约束（只扫新增行，存量零影响）。
- R6 提示：本 PR 的 `tools/sync_copy_ledger.json` 改写删行 21（≥ 20）——已在 PR 正文写 `tools-rewrite:` 理由（台账事实随审计重记 + 跨仓同步的伴生变更）。
