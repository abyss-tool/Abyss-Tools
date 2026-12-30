# P8-E 技术方案与实施记录（三件超长 UI 文件预防性拆分）

> 批次：P8-E｜授权：负责人《Abyss Tools · P8 全阶段自主研发与合并授权书》（2026-12-30）
> 基线：`ef7bd011`（P8-B 合并点）之后的 main｜分支 `feat/p8e-preventive-splits`（自 P8-B 尾 `8e22f24b` 堆叠）

## 1. 问题

三件 1,300+ 行 UI 文件逼近 1,500 行门禁线（N-ENG-012 台账过期线 v0.13.0 虽仅约束 >1500，但
P7 先例已证拆分收益）：任一改动回归面 = 整文件；四类职责（编排 / 卡面 / 步骤页 / IO 辅助）缠绕。

| 原文件 | 行数 | 拆分后 |
|---|---|---|
| `feature/onboarding/…/OnboardingScreen.kt` | 1,421 | Screen 461 + Steps 701 + Atoms 336 |
| `feature/backup/…/BackupScreen.kt` | 1,363 | Screen 450 + Cards 715 + Io 226 |
| `feature/anur/…/AnurScreens.kt` | 1,312 | Screens 292 + Detail 612 + Cards 247 + Audit 271 |

## 2. 拆分边界（按职责自然缝）

- **Onboarding**：门面 = `OnboardingScreen` 主编排 + 导航 chrome（TopBar / StepPills / NavBar）；
  `OnboardingSteps.kt` = 八个步骤页（Welcome→Ready）；`OnboardingAtoms.kt` = M3 通用叶子
  （SectionLabel / HeroBadge / StepHeading / FeatureTile / PermissionCard / StatusRow /
  NumberedStep / NoteLine / TipLine / heroFor）。
- **Backup**：门面 = `BackupScreen` 主编排 + 屏幕私有模型（ApkEntry / ExportedApk / PublishedZip /
  LogEntry + 四常量，internal 化供跨文件消费）；`BackupCards.kt` = 全部卡片 / 行 / 弹窗；
  `BackupIo.kt` = 导出 / 分享 / 打开 / SAF 拷贝 / 计数 / 格式化辅助。
- **Anur**：门面 = `AnurScreen` + ModuleCard + stateTone；`AnurDetailScreen.kt` = 详情页 +
  InfoLine / deviceNote / ModuleIcon；`AnurCards.kt` = 卡片宿主引擎（AnurCardHost / Preview /
  cardState / cardValue / 三行组件）；`AnurAuditScreen.kt` = 审计台 + formatTime + AnurRiskTags。

## 3. 方法（P7/P8-A 同款抽取式）

- 块定位 = 函数声明行回走 `@` 注解行；区域连续切分、逐字迁移（分隔注释 / KDoc 随其函数走）。
- **private→internal 仅限跨文件引用面**（拆分前逐符号 grep 交叉引用核实）：Onboarding 8 步骤页 +
  9 原子；Backup 9 卡片 + 15 IO 辅助 + 4 常量 + 4 数据类；Anur 5（ModuleIcon / stateTone /
  cardState / cardValue / formatTime）+ 测试面 2（rootLabel / sanitizeFileName）。共 52 处，
  与逐行保真审计的「未匹配行」集合**逐条相等**（零未解释丢失）。
- 导入清洗：逐文件按短名词边界机械清洗（star / 别名 / getValue·setValue 保留；次级文件头只留
  package / @file / import）。
- Anur 的 `@file:OptIn(ExperimentalMaterial3Api, ExperimentalLayoutApi)` 复制到全部四个目标文件。

## 4. 门禁事实源同批迁移

- `tools/landmarks.txt` 2 条：`fun PermissionCard(` → OnboardingAtoms.kt；`AnurTriggerPresets.all`
  → AnurAuditScreen.kt。
- `tools/ui_text_budget_whitelist.txt`：门禁按**文本哈希**键控（path:line 仅注释）——零行为拆分下
  哈希不变；同批刷新 15 条注释行号（Onboarding 11 条同文件行号刷新；Backup 4 条中 2 条跨文件
  → BackupCards.kt:310 / BackupIo.k:36、2 条同文件刷新）。
- ui_token_lint / motion_transition / hud_global_coverage / sync_copy_ledger：三文件均不在钉住面
  （拆分前 grep 核实为零）。

## 5. 补测试（授权任务项：缺测试的补测试）

| 测试 | 覆盖 |
|---|---|
| `OnboardingAtomsTest`（3 例） | heroFor 步进→色板映射（0–6）、越界回落完成态、相邻步图标不重复 |
| `BackupHelpersTest`（9 例） | rootLabel 根目录映射 / 未知透传；sanitizeFileName 非法字符替换与保留；
  initialLetter 大写与问号兜底；formatTimestamp 未知值文案与人话形状；formatClock 形状 + 与 SimpleDateFormat 同值 |
| `AnurScreensHelpersTest`（6 例） | stateTone 六态映射；cardValue 标量还原；cardState 合法/坏补丁/空值；
  formatTime 形状；AnurRiskTags 未知能力如实「宿主未实现」 |

## 6. 验证

| 检查 | 结果 |
|---|---|
| 三模块 compileDebugKotlin | ✅ BUILD SUCCESSFUL |
| 三模块 testDebugUnitTest（含新增 18 例） | ✅ |
| 逐行保真审计 | ✅ §3（52 处未匹配 = 提升面集合，逐条相等） |
| 37 步本地门禁（含全量 Gradle） | ✅ 37/37 全绿 |
| 全仓 JVM（CI 同款，60 模块） | ✅ 3,531 例 / 0 失败 / 0 跳过（60/60 模块） |

## 7. 边界

- 零行为拆分：不改动任何逻辑 / 文案 / 布局语义；公开 API（OnboardingScreen / BackupScreen /
  AnurScreen / AnurDetailScreen / AnurAuditScreen / AnurCardHost / AnurCardPreview）签名逐字不变。
- 真机项维持 UNTESTED（纯 JVM 钉子测试不构成真机证据）。
