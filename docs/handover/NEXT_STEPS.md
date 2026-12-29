# NEXT_STEPS · 下一步任务

> 维护规则：随 CURRENT_STATE 同步更新；每项任务标注前置条件与是否需负责人决策。
> 基线：main `80c4f565`（v0.12.171 / code 340）｜ 更新：2026-12-29（发布批 + P6 批）

## 1. 当前状态：v0.12.171 正式发布完成 + P6 完成（PR #417 开启未合并）——**全部授权执行完毕，等待负责人决策**

| 里程碑 | 证据 |
|---|---|
| **P4+P5 集成发布** | Release v0.12.171（auto-release run `52486385856`；APK 27,085,825 B sha256 `25f864ba…`；8 条 vcdiff；验收 12/12——`docs/releases/2026-12-29_v0.12.171_正式发布报告.md`） |
| **发布后验收** | 发布提交上 889/889 JVM 回归 + 37 步门禁全绿（含既有 P2~P5 全部能力回归） |
| **P6 台账清偿** | PR **#417**（分支 `feat/p6-test-debt-clearance`，**开启未合并**）：8 模块 93 例新测试 + OnboardingNav 提取 + BackgroundRepository open 化 + **PackageCallerTrust 动态优先序修复** + 台账销记；全量 **1002/1002** + 37 步门禁 EXIT=0；安全审查 PASS |
| **总体交付** | `docs/qa/test-reports/2026-12-29_权限引擎总体交付与发布验收报告.md`（P2→P6 六批次 + 发布总闭环） |

**授权边界（任务书第 9/10 项，持续有效）**：P6 PR 不擅自合并、不擅自触发下一次正式发布；P6 之后停止（无 P7）——下一动作全部归负责人。

## 2. 候选下一阶段（供负责人决策）

| 阶段 | 内容 | 前置 | 就绪度 |
|---|---|---|---|
| **P6 PR #417 合并** | 负责人审阅后合并。⚠️ **合并即触发 auto-release v0.12.172**（main push 自动发布——知情决策）；若只想合并不发布，请在合并前指示 `[skip release]` 标记路径（历史 7 例有效性已审计验证） | 负责人决策 | CI 就绪（全量 1002/1002 + 37 步门禁） |
| 真机批次 | P4-TA-01~05（ROOT_SU 执行闭环实机）/ P5 档案链真机拉取 / P6 Android 面六项 UNTESTED（RemoteException 翻译 / mpkg 真机解码 / IslandPrefs 坏值夹取 / BatteryInfo 广播 / ServiceLifecycleOwner / MpkgScan 筛选） | 具备设备的维护者 | 全 UNTESTED 登记（无真机依赖原则） |
| 超长文件拆分批 | 5 件登记（SettingsScreen 5296 行 / PluginScreens / AbyssRoot / AbyssGlassBottomBar / publish_release.py），v0.13.0 到期红灯兜底；settings/plugins 已有测试防线，建议 v0.13.0 前独立批次 | 负责人授权 | 拆分计划已登记（D-P6-6 裁决：与测试批分离） |
| Track B 四关准入 | 公开来源 / 许可证 / 安全审查 / 真机验证（A-003 只读登记态维持） | 负责人决策 | 未启动 |
| 非关键 | dependabot #397 / #396；#391 / #390 / #385 功能 PR | 负责人 | 与权限引擎无关 |
| **P7** | 未定义——任务书明令 P6 后停止 | **负责人另行授权** | 无（等待指示） |

## 3. 接手须知（发布批 + P6 批交接要点）

- **P6 PR #417 内容**：`feat/p6-test-debt-clearance` 基于发布后 main `80c4f565`——14 个测试文件（93 例）、OnboardingNav.kt 纯函数提取（OnboardingScreen 接线 8 处、行为零改动）、`BackgroundRepository` open 化 + 构造注入 `filesDir`、`PackageCallerTrust` 移除未用 Context + **动态优先序修复（D-P6-1：`dynamic + static` → `static + dynamic`，Map.plus 右覆盖语义与「动态优先」注释相反——测试首跑抓出）**、`suggestionFor` private→internal、五模块 testImplementation、台账销记 + 销记记录。
- **本地复跑**：`bash tools/local_gate.sh --jvm`（Python 门禁面 37 步）+ JVM 测试需 gradle（JDK 17 / Gradle 9.3.1，`GRADLE_USER_HOME=/home/z/my-project/scratch/netopt/gradle-home`）；:feature:interactive / :feature:background 的单测 runtime classpath 需 `navigationevent-android:1.1.0` AAR（首次解析需联网，之后可离线）。
- **运行时语义不变项**：P4/P5 全部能力已随 v0.12.171 发布（ROOT_SU 执行闭环 / 档案链四层读取 / G-11 会话=进程生命周期）；P6 零行为变更（除 D-P6-1 信任序修复——实害为零冲突场景的语义纠正）。
- **台账状态**：`tools/test_presence_registry.txt` 仅剩 `:vendor:backdrop` 常驻豁免 + 销记记录（第 35 步门禁对新增无测试模块继续 fail-closed）；`tools/file_size_whitelist.txt` 5 件维持登记（v0.13.0 红线，拆分批处理）。

### （历史）P5 → 发布链（已完成）

#416 stacked → B 方案合并 #416 入 P4 分支（`685f8b99`，组合头 CI 4/4）→ #415 入 main（`3ced70f`）→ auto-release `52486385856` → **v0.12.171** → 发布后验收（889/889 + 37 步）→ P6 自动启动（任务书第 7 项）→ P6 完成（PR #417）。审计：`docs/reviews/release/2026-12-29_P4-P5合并与正式发布风险审计.md`。

## 4. 暂停点

**当前 Agent 状态：全部授权执行完毕。** P1 规格套件 → P2-A/P3/P2-B → P4 → P5 → 正式发布 v0.12.171 → P6（PR #417 开启不合并）——六批次 + 发布全链完成并归档。**等待负责人对 PR #417、真机批次、拆分批与 P7 方向的决策。**

## 5. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版：决策点 A～D。 |
| 0.2 | 2026-12-29 | 重写：签批包五步填写路径 + 授权后动作 + 暂停点状态 A。 |
| 0.3 | 2026-12-29 | 关键路径改为编码实施（已授权）；原填写路径标历史。 |
| 0.4 | 2026-12-29 | P2-A 完成收尾：里程碑表 + 下一阶段等待新授权。 |
| 0.5 | 2026-12-29 | P2-A 独立验收批次：基线更正 + P3 授权登记。 |
| 0.6 | 2026-12-29 | P3 完成收尾：基线 v0.12.167 / `9b76a3f3`；里程碑表更新 P3 终态；候选下一阶段表；P2-A 历史节收拢；暂停点更新。 |
| 0.7 | 2026-12-29 | P2-B 完成收尾：基线 v0.12.169 / `98425bb7`；里程碑表更新 P2-B 终态；P4 依赖就绪 + 七步可执行清单指针；历史六步表标题消歧（P3 / P2-A）；暂停点更新。 |
| 0.8 | 2026-12-29 | 发布批 + P6 批总收尾：基线 v0.12.171 / `80c4f565`；§1 里程碑表（发布 12/12 + P6 完成）；§2 候选表（#417 合并知情决策 / 真机 / 拆分 / P7 未授权）；§3 交接要点重写；暂停点更新为全链完成。 |
