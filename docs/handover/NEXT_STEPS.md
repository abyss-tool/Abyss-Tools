# NEXT_STEPS · 下一步任务

> 维护规则：随 CURRENT_STATE 同步更新；每项任务标注前置条件与是否需负责人决策。
> 基线：main `dd206cda48`（v0.12.178 / code 347）｜ 更新：2026-12-31（P8-F 模拟器仪器化基线落地；P8-A/B/D/E 均已合并并发布）

## 1. 当前状态：P8-A / P8-D / P8-B / P8-E 已合并发布（v0.12.175 / .176 / .177 / .178），P8-F 仪器化基线落地——**P8-F 交付中**

| 里程碑 | 证据 |
|---|---|
| **P4+P5 集成发布** | Release v0.12.171（auto-release run `52486385856`；APK 27,085,825 B sha256 `25f864ba…`；8 条 vcdiff；验收 12/12——`docs/releases/2026-12-29_v0.12.171_正式发布报告.md`） |
| **P6 合并 + 正式发布 v0.12.172** | #417 merge commit `3dd4fe68` → auto-release run `52672461112` success → Release v0.12.172（versionCode 341；APK 27,085,825 B sha256 `432f3b5c…`；8 条 vcdiff；签名证书与 v0.12.171 一致；双仓验收 12/12） |
| **P7 合并 + 正式发布 v0.12.173** | #418 merge commit `128333db`（合并前 HEAD `5664da76` CI 4/4；CI 同款全量 60 模块 3,499 例 0 失败）→ auto-release run `52679721519` success → Release v0.12.173（versionCode 342；APK 27,085,829 B sha256 `85fea6d9…`；8 条 vcdiff；dex 同时含 P6 / P7 新类；双仓验收通过） |
| **最终 main 验收** | `971d6dd4`：60 模块 3,499 例 0 失败 0 跳过 + 37 步门禁 EXIT=0；两个 PR 的头与合并提交均在 main 历史中 |
| **P8-A AbyssRoot 拆分** | 分支 feat/p8a-abyssroot-split：2,308 → 6 文件（最大 1,269）；零行为拆分 + 16 例新测试；3,513 例全绿 + 37 步门禁；测试报告 `docs/qa/test-reports/2026-12-30_P8-A_AbyssRoot拆分批测试报告.md` |
| **P8-D R4 门禁收紧** | pr_guard R4 允许范围精确到 glass 包 + FQ 直引补扫；5 仓重放同步（漂移清零）；实施记录 `docs/implementation/P8/P8-D技术方案与实施记录.md` |
| **P8-A / D / B / E 合并发布** | #420 → `c800cd5f` → v0.12.175；#421 → `bf568a4f` → v0.12.176；#422 → `ef7bd011` → v0.12.177；#423 → `d6189fa3` → v0.12.178（均 2026-12-30，API 实查 merged） |
| **P8-F 模拟器仪器化基线** | PR #424（基线 main `dd206cda48` 重新实施）：androidTest 源集 / AndroidX Test 稳定线 / `AppLaunchSmokeTest` 5 例 / CI `Instrumented (emulator)`；run `52817953010` 五作业全绿、模拟器 5 / 5 通过（API 34）；证据口径「模拟器通过 ≠ 真机通过」；测试报告 `docs/qa/test-reports/2026-12-31_P8-F_模拟器仪器化基线测试报告.md` |
| **发布后验收** | 发布提交上 889/889 JVM 回归 + 37 步门禁全绿（含既有 P2~P5 全部能力回归） |
| **P6 最终独立审查** | ✅ **PASS**（第二授权书复审轮全维度闭合；D-R1 文档计数 10→14 修正后 PR #417 终态 head `e21275ca` CI 4/4） |
| **P6 台账清偿** | PR **#417**（**已合并 `3dd4fe68`**，随 v0.12.172 发布）：8 模块 93 例新测试 + OnboardingNav 提取 + BackgroundRepository open 化 + **PackageCallerTrust 动态优先序修复** + 台账销记；全量 **1002/1002** + 37 步门禁 EXIT=0；安全审查 PASS |
| **总体交付** | `docs/qa/test-reports/2026-12-29_权限引擎总体交付与发布验收报告.md`（P2→P6 六批次 + 发布总闭环） |
| **P7 拆分批** | PR **#418**（**已合并 `128333db`**，随 v0.12.173 发布）：N-ENG-012 file_size UI 三件清偿（SettingsScreen/PluginScreens/AbyssGlassBottomBar → 19 文件全部 ≤1,338）+ **R4 玻璃归口全仓收口**（vendored 直引在 glass 包外清零）；零行为拆分；全模块 **2143/2143** + 37 步门禁；实施记录 `docs/implementation/P7/P7技术方案与实施记录.md` |

**授权边界（P8 完整研发授权 + 2026-12-31 P8-F 正式重新实施指令，持续有效）**：P8-F 由新账号 Agent 自最新 main 重新实施（非旧代码恢复），门槛全绿后自主合并并正常触发 Auto Release；不使用 `[skip release]`、不改签名 / Secrets / 发布触发策略；不重做 P8-A/B/D/E，不启动 P8-C / P8-G / P9；真机项如实 UNTESTED。

## 2. 候选下一阶段（供负责人决策）

| 阶段 | 内容 | 前置 | 就绪度 |
|---|---|---|---|
| **P6/P7 合并与双版本发布** | ✅ 已完成（#417 → v0.12.172；#418 → v0.12.173；最终 main `971d6dd4` 验收通过——详见第六授权书正式验收报告） | 已授权 | 完成 |
| 真机批次 | P4-TA-01~05（ROOT_SU 执行闭环实机）/ P5 档案链真机拉取 / P6 Android 面六项 UNTESTED（RemoteException 翻译 / mpkg 真机解码 / IslandPrefs 坏值夹取 / BatteryInfo 广播 / ServiceLifecycleOwner / MpkgScan 筛选） | 具备设备的维护者 | 全 UNTESTED 登记（无真机依赖原则） |
| 延后拆分两件 | ✅ 均完成销记：AbyssRoot.kt 于 P8-A、publish_release.py 于 P8-B 拆分（六模块 + 门面，自测 174 绿）；file_size_whitelist 已清空 | 已授权 | 债务清零 |
| Track B 四关准入 | 公开来源 / 许可证 / 安全审查 / 真机验证（A-003 只读登记态维持） | 负责人决策 | 未启动 |
| 非关键 | dependabot #397 / #396；#391 / #390 / #385 功能 PR | 负责人 | 与权限引擎无关 |
| **归档分支 PR**（正式验收报告 + P8 准备材料 + 交接文档终态） | 分支 `docs/p6-p7-release-acceptance`；⚠️ **合并即触发下一次正式发布**（v0.12.174），不想发布可暂不合并 | 负责人决策 | 已提交，未合并 |
| **P8-F 模拟器仪器化基线** | ✅ 落地（分支 `feat/p8f-instrumented-baseline`）：`:app` androidTest 源集 + `AppLaunchSmokeTest` 5 例 + CI 作业 `Instrumented (emulator)` + `INSTRUMENTED_TESTING.md`；指南 `INSTRUMENTED_TESTING.md`，实施记录 `docs/implementation/P8/P8-F技术方案与实施记录.md` | 已授权 | PR #424，合并与发布状态见 CURRENT_STATE §6 |

## 3. 接手须知（发布批 + P6 批交接要点）

- **P6 PR #417 内容**：`feat/p6-test-debt-clearance` 基于发布后 main `80c4f565`——14 个测试文件（93 例）、OnboardingNav.kt 纯函数提取（OnboardingScreen 接线 8 处、行为零改动）、`BackgroundRepository` open 化 + 构造注入 `filesDir`、`PackageCallerTrust` 移除未用 Context + **动态优先序修复（D-P6-1：`dynamic + static` → `static + dynamic`，Map.plus 右覆盖语义与「动态优先」注释相反——测试首跑抓出）**、`suggestionFor` private→internal、五模块 testImplementation、台账销记 + 销记记录。
- **本地复跑**：`bash tools/local_gate.sh --jvm`（Python 门禁面 37 步，无需 JDK）；JVM / androidTest 编译需 JDK 17 + Gradle 9.3.1 + SDK platform-37（沙箱 8GB / 2 核实测 2026-12-31：Gradle 守护进程 + 独立 Kotlin 守护进程叠加会被 OOM-kill，须 `-Pkotlin.compiler.execution.strategy=in-process --max-workers=1`；旧账号路径 `GRADLE_USER_HOME=/home/z/my-project/...` 已失效，默认 `~/.gradle`）。全仓 `gradle test` 以 CI `Build & Test` 为准。
- **仪器化测试（P8-F）**：`app/src/androidTest` + CI 作业 `Instrumented (emulator)`（每次 PR / push main / 手动触发）；本地无 KVM 只能编译与装配测试 APK，模拟器执行交给 CI；用例纪律与报告位置见 `INSTRUMENTED_TESTING.md`；新用例必须自己把首启状态归零（`ServiceRegistry.settings.onboardingCompleted`），`Application` 随 instrumentation 进程常驻。
- **运行时语义不变项**：P4/P5 全部能力已随 v0.12.171 发布（ROOT_SU 执行闭环 / 档案链四层读取 / G-11 会话=进程生命周期）；P6 零行为变更（除 D-P6-1 信任序修复——实害为零冲突场景的语义纠正）。
- **台账状态**：`tools/test_presence_registry.txt` 仅剩 `:vendor:backdrop` 常驻豁免 + 销记记录（第 35 步门禁对新增无测试模块继续 fail-closed）；`tools/file_size_whitelist.txt` 2 件维持登记（publish_release.py / AbyssRoot.kt，P7 批注延后理由；v0.13.0 红线）。

### （历史）P5 → 发布链（已完成）

#416 stacked → B 方案合并 #416 入 P4 分支（`685f8b99`，组合头 CI 4/4）→ #415 入 main（`3ced70f`）→ auto-release `52486385856` → **v0.12.171** → 发布后验收（889/889 + 37 步）→ P6 自动启动（任务书第 7 项）→ P6 完成（PR #417）。审计：`docs/reviews/release/2026-12-29_P4-P5合并与正式发布风险审计.md`。

## 4. 暂停点

**当前 Agent 状态：P8-F 交付中 / 已交付（以 CURRENT_STATE §6 与正式报告为准）。** P1 规格套件 → P2-A/P3/P2-B → P4 → P5 → v0.12.171 → P6（v0.12.172）→ P7（v0.12.173）→ 归档 #419（v0.12.174）→ P8-A（v0.12.175）→ P8-D（v0.12.176）→ P8-B（v0.12.177）→ P8-E（v0.12.178）→ **P8-F 模拟器仪器化基线**。**未决归负责人：真机批次排期；P8-C（发布触发口径，需决策）；P8-G（等真机证据）；N-ENG-002 其余 4 条关键链路的仪器化扩面。**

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
| 0.9 | 2026-12-29 | 第二授权书批：P6 最终独立审查 PASS（D-R1 修正）；P7 拆分批完成（PR #418 开启未合并；R4 全仓收口；延后两件理由在册）。**联合审查修正（F-J1）：P7 批本文件更新曾因锚点缺失静默失效，本版以 #417 版为基重建。** |
| 0.10 | 2026-12-30 | 第六授权书合并批：基线 v0.12.172 / `99376c72`；#417 已合并 + v0.12.172 发布验收；#418 集成 main（两份交接文档按「#418 版信息超集 + 本轮事实」消解冲突）；候选表首行改为已授权执行中；P8 行改为只读准备；接手须知的 file_size 白名单计数更正 5 → 2。 |
| 0.12 | 2026-12-30 | P8 启动（第七授权书）：P8-A AbyssRoot 拆分完成入里程碑表；延后拆分行更正为一件（publish_release.py，P8-B）；测试基线 3,513 例。 |
| 0.13 | 2026-12-30 | P8-D 完成（R4 收紧 + 跨仓重放同步）；下一阶段 P8-B publish_release.py 拆分。 |
| 0.11 | 2026-12-30 | 第六授权书完成态：基线 v0.12.173 / `971d6dd4`；里程碑表补 P7 合并发布与最终 main 验收；候选表首行改为完成、新增归档分支 PR 行、P8 行指向准备材料；暂停点更新为停在 P8 门槛前。 |
| 0.14 | 2026-12-30 | P8-B 完成（publish_release.py 拆分为 tools/publish/ 六模块 + 314 行门面；自测 +9 例边界共 174 绿；file_size 白名单销记、超长文件债务清零）；下一阶段 P8-E 预防性拆分 / P8-F 模拟器基线。 |
| 0.15 | 2026-12-30 | P8-E 完成（三件超长 UI 文件预防性拆分 + 17 例钉子测试）；下一阶段 P8-F 模拟器基线。 |
| 0.16 | 2026-12-31 | P8-F 批次：基线更正为 main `dd206cda48` / v0.12.178；里程碑表补 P8-A/D/B/E 合并发布链与 P8-F 行；候选表 P8 行改为 P8-F 已落地；暂停点更新。 |
