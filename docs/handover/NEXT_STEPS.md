# NEXT_STEPS · 下一步任务

> 维护规则：随 CURRENT_STATE 同步更新；每项任务标注前置条件与是否需负责人决策。

> **2027-01-02 更新（anurjs 生态产品化，DL-032）**：PR #534（`a4b74a4a` → **v0.12.260 / code 429**）与 PR #535（`33d25ae4`）合并；注册表 17 个条目（`Abyss-Modules` PR #20）。待办：① 第三批模块与开发者入口真机验收（QA-010 §3 场景 17–22）；② **负责人吊销**对话中粘贴过的 PAT；③ 社区真实作者投稿（通道已就绪：模板 → 标签发布 → Issue 表单 → 机器人直开 PR）；④ 应用构建器 0.6.0 / 病毒拦截 0.2.0 的 Release APK。

> **2027-01-02 更新（M7-PROD-GATE 生产准入剩余条件关闭，DL-032）**：负责人《M7-PROD-GATE 生产准入剩余条件关闭阶段》可自主部分执行完毕并合并（PR #526 → `52f4bbc2`（v0.12.255 / 424）；PR #530 `Cleanroom bytescan (FG-2)` 作业 → `4aa2d892`（v0.12.258 / 427）；文档批 PR #532）。合并触发的 Auto Release 版本递增不代表生产准入批准。待办（按序）：① **真机执行**：按《QA-009_真机验证状态核查报告.md》§3 执行包与《DL-029_真机实验室执行包_M7-T1-T8.md》在登记设备上执行 QA-009 T-01～T-08 与 M7-T1～T-9（当前全部 UNTESTED；执行器 `tools/nexus_device_acceptance.py` 已对齐 ADR-027）；② **FG-1**：作者就《FG-1_UGRL条款书面解释_正式草稿.md》两项问题出具书面解释 + 负责人签收（PENDING）；③ **FG-2**：安全 + 发布在签署材料 v1.3 签字，裁决 Rhino（MPL 2.0）是否接受内置（PENDING；技术判定 PASS 见《FG-2_全量字节扫描报告.md》v1.3）；④ **FG-4**：法务 + 架构签字，裁决 5 项法务待决（含是否新增 App 内开源许可页）（PENDING）；⑤ **生产信任根**：按《生产信任根与签名档案审批清单.md》A-1～A-6 审批（`CompatTrustRoot.Unconfigured` 原样）；⑥ PAT 撤销确认（本次授权消息再次明文附入）；⑦ **main CI 健康项**：`Instrumented (API 30)` 腿在 main push 上反复失败于 `WirelessSelfConnectMatrixTest`「[UI] 无线调试应可关闭」（`56ff4769` / `a97045ce` / `f3bca2c9`），同样内容的 PR 合并引用通过——建议负责人排查抖动（等待 / 时序）；⑧ **M7 最终裁决**（整体 CONDITIONAL，终裁归负责人）。档案总入口：`docs/implementation/M7/M7-PROD-GATE/M7-PROD-GATE_剩余条件总台账.md`。其他事项只登记不阻塞：剪贴板后台捕获迁移归墟（未立项）；ShizuPosed（归墟版）接入待负责人提供仓库地址。

> **2027-01-02 更新（anurjs 生态落地 + 第二批官方模块，DL-031）**：PR #528 合并（`d6147057` → v0.12.252，合并时单测为红——流程失误）→ 修正 PR #531（`a97045ce`，bump `487e5017` → **v0.12.253 / code 422**）；`Abyss-Modules` PR #9 / #10 登记 4 个新模块（重签 `b8b1c8a8`，11 个条目）。待办：① 第二批 4 个模块与投稿链路真机验收（QA-010 §3 场景 13–16）；② **负责人决定**模块仓库是否勾选「Allow GitHub Actions to create and approve pull requests」（勾选后投稿机器人自动开 PR，否则维护者点对比链接）；③ **负责人吊销**对话中粘贴过的两个 PAT；④ 应用构建器 0.6.0 / 病毒拦截 0.2.0 的 Release APK 由各自仓库流水线产出后，插件目录页自动转为「APK 已发布」；⑤ 非内置官方模块的作者签名钥（未立项）。

> **2027-01-02 更新（内置特权：无线自连矩阵 + Binder 交接 + 协议安全收尾，ADR-027 / DL-029）**：PR #518（`feat/wireless-self-connect-matrix`）**已合并**（merge `3ca944b3`，最终 head `8743f88d`，Run 1613 = `53191760239` 六腿全绿 → v0.12.248 / 417）；旧的 #498 已关闭、**未合并**，不得恢复其叠栈拓扑。合并后协议安全收尾 **PR #522 已合并**（`fix/dl029-inbound-frame-validation` → merge `72638241` → bump `ad81dac1` → **v0.12.249 / 418**；Run 1616 = `53256168072` 六腿全绿；独立复审 PASS WITH CONDITIONS，P3 全部收口）。当前无待合并的无线相关 PR。待办：① 真机验收 `QA-009` T-01～T-08 + M7-T1～T-8（**UNTESTED**；重点：未配对强制拒绝——模拟器镜像 adbd 不强制认证、Provider 交接在各厂商 ROM 的形态、启动会话立即返回、停用收敛 Idle；执行包见 `docs/qa/test-plans/DL-029_真机实验室执行包_*.md`）；② FG-1 / FG-2 / FG-4 签署（**PENDING**，负责人专属；材料在 `docs/implementation/M7/DL-029_FG签署材料/`）；③ M7 生产准入终裁归负责人（现 **CONDITIONAL**：模拟器矩阵与 AndroidKeyStore 模拟器验证已完成，残留 = 真机 + 签署 + 生产信任根审批）；④ 剪贴板后台捕获（Shizuku 用户服务）迁移到归墟（未立项）；⑤ ShizuPosed（归墟版）接入待用户提供仓库地址。

> **2027-01-02 更新（模块仓库页签完善 + 随包自选模块，DL-030）**：PR #519 合并（`cd5719dc`（bump `55d04103`） → **v0.12.246 / code 415**）；`Abyss-Modules` 登记
> 四个新模块（`abyss-tool/Abyss-Modules` PR #1（合并 `baf6dea9`，重签 `c76c291d`；Registry CI / Publish Official / Pages 全绿，6 个 Release 已发布））。待办：① 「模块仓库」页签与新模块真机验收（QA-010 §3 场景 9–12）；② 非内置官方模块的作者签名钥
> 与社区审核流程（未立项，负责人决策——现有 `demo.seed` 为公开演示钥）；③ 模块仓库 `RELEASE_SIGNING_KEY`（未配置时改索引经宿主仓
> `Sign Anur Registry` 重签）；④ #395 单选 FilterChip 收敛（剩余约 12 处 / 8 个功能模块，建议单批处理）；⑤ 卡片 DSL 若支持动态列表，
> 可立项「应用冻结」类需要选应用名的模块。
> **2027-01-01 更新（anurjs 模块仓库在线接入）**：新建 `abyss-tool/Abyss-Modules` 并接入宿主（#509）；main 编译失败已修（#500）。
> 待办：① 「模块仓库」页签真机验收（QA-010 §3 补场景）；② 负责人决定是否在 Abyss-Modules 配置 `RELEASE_SIGNING_KEY`
> （未配置时改索引后经宿主仓 `Sign Anur Registry` 重签）；③ 官方非内置模块的签名钥与社区审核流程（未立项）；④ #395 / #345 另行排期。
> 基线：main（本轮 DL-028：**PR #491**（M7 核查修复链，合并 `a5b42a11`）→ **v0.12.231 / 400**；文档批随后——终值以 API 实查为准）｜ 更新：2027-01-01（**「M7 后端合并后安全核查与生产准入验收」执行完毕【DL-028】→ 停在 M7 生产准入终裁与下一阶段授权门槛前**）
> **2027-01-01 更新（DL-028 执行完毕）**：M7 合并后核查完毕——C1 PASS（P0 SPAKE2 密码标量 + P3×2 已修，PR #491）/
> C2 PASS（配对协议 11→main 字节级稳定 + 服务端 20 次防爆破源码证实）/ C3 PARTIAL（模拟器矩阵未建）/ C4 PASS（含 P1 无线启动命令修复）/
> C5 PASS 含残留（撤销配对闭环本轮补齐；AndroidKeyStore 迁移未立项）——**准入结论 CONDITIONAL，终裁归负责人**。
> 真机 M7-T1～T-8 恒 UNTESTED；FG-1～FG-5 中待签项（FG-1 书面解释 / FG-2 字节扫描产物 / FG-4 notice 过审）如实 PENDING。
> **M7 准入的剩余条件（负责人终裁输入）**：① Android 11–16 模拟器矩阵与「模拟器本机自连往返」CI 自动化（M7-D §验证设计既有设计，须授权立项）；
> ② AndroidKeyStore 存储迁移（须授权 + 独立 TLS KeyManager 工程）；③ FG-1/2/4 签字；④ 真机 T-01～T-08 + M7-T1～T-8 回填（C6 非阻断）。
> 基线：main（本轮：#479 `0e12c96a` → v0.12.223 / 392 → #480 `f0b388a1` → v0.12.224 / 393（bump `153ac6f4`）→ #481 `d81240f3` → v0.12.225 / 394（bump `550e8269`）→ #483 `8c0857a5` → v0.12.226 / 395（bump `4ec698ab`）；文档批随后——终值以 API 实查为准）｜ 更新：2027-01-01（**「P11-F 后续遗留收尾 + M7 准备」执行完毕【DL-027】→ 停在 M7 实施条件与下一阶段授权门槛前**）
> **前基线（P11-F，DL-025）**：main（P11-F：#474 `3bdb8fca` → v0.12.218 / 387 → #475 `f9a5d702` → v0.12.219 / 388 → #476 `959c8a22` → v0.12.220 / 389 → #477 `afc86b6c` → v0.12.221 / code 390，bump `50524a43`；P11-F 文档批随后一 bump——终值以 API 实查为准）｜ 更新：2027-01-01（**P11-F 执行完毕【DL-025：权限调度可靠性与自动化验证】→ 停在 P11-G 门槛前**）
> **⚠ 合并后状态注记（2027-01-01，随 DL-027 文档批补充）**：本文件与 DL-027 批全部文档描述 **PR #391 合并前**状态。执行收尾期间负责人另行指令并合并 **PR #391**（merge `0094bdeb` → v0.12.227 / 396；负责人侧 **DL-026「内置特权替代 Shizuku」**）——`adb-wireless-local` 已按负责人决策转为**真实后端**（OPEN-2 据此实施；真机验收 / 密码学独立审查 / 法务闸门未签字，见其 DL-026）。合并后对账与验证须另行授权（见 §2 新行）；M7 准入四件套的 C1~C5 条件转为对已落地后端的验证清单。
> **2027-01-01 更新（DL-027 执行完毕）**：「P11-F 后续遗留收尾 + M7 准备」四工作包全部交付——① F-POST-01~04（OPEN-6/7/8 授权口径：审计轮转失败可见化 / 早退审计行补结构化 failureKind / 钉选 Mutex 串行化 / 多后端 UI 断言 12→16；PR #479 / #480 → v0.12.223～.224）；② 顺延项（`ShellIdentityBaselineTest` 7 例 + `DeviceOwnerPathTest` 1 例（PR #481）+ 矩阵文档终版三段同源链（PR #483）+ `P11_整体验收报告.md`）；③ M7 准入研究四件套（**结论 CONDITIONAL**——C1 密码学审查 / C2 协议要素 / C3 版本矩阵 / C4 能力位 / C5 授权 UX 五项前置；仅研究未实施，`adb-wireless-local` 恒零可执行）；④ 《完整型研发路线图》v1.0（后续批次唯一授权载体，取代 P12–P15 编号规划）。测试终态：`:core:privilege` 536 / 控制器 JVM 切片 19 / androidTest 37（CI 模拟器全绿）。每个代码 PR 独立审查 + CI 5/5 绿后合并。**M7 生产实施与任何新批次未授权、未启动；真机 UNTESTED。** 报告：`docs/reviews/PR/2027-01-01_P11后续收尾与M7准入正式报告.md`。
> **前更新（DL-025 执行完毕）**：P11-F 已交付——门禁日期定时炸弹修复 PR #474 → v0.12.218；批 1 PR #475（`restoreDefault` + 审计日志残行封口）→ v0.12.219；批 2 PR #476（控制器 `suProbe` 注入口 + 恢复默认连全局损坏键 + `PrivilegeCenterControllerPinTest` 16 例）→ v0.12.220；批 3 PR #477（回退结构化 + 权限中心 UI 12 例 + 端到端模拟器 5 例）→ v0.12.221；文档批（本批：四份报告 + 真机验证台账 + INSTRUMENTED_TESTING 1.3 + 交接 / 决策 / 路线图）。P11-E 遗留 F-01～F-05 全部关闭；真机验证台账 14 项建立、真机行全部 UNTESTED。**P11-F 按负责人授权界定为「权限调度可靠性与自动化验证阶段」**（原路线图 §6 的「兼容矩阵·模拟器验证资产·真机台账」中未纳入本次授权的条目顺延——见下表「P11 原路线图顺延项」）。每个代码 PR 独立审查 + CI 5/5 绿后合并；红线 13 条未触碰。**P11-G / P12 / P13 未授权、未启动。** 报告：`docs/implementation/P11/P11-F_*`。
> **前基线（P11-E，DL-024）**：main（#471 `40d9d7d5` → v0.12.215 / 384；#472 `4ae80ad8` → v0.12.216 / code 385，bump `2723fb6a`；文档批 → v0.12.217 / 386，bump `8982fd3f`）｜ 更新：2027-01-01（**P11-E 执行完毕【DL-024：钉选管理 / 回退可见性 / 审计不可丢 / Partial·UnknownState 全部交付】；停在 P11-F 门槛前——P11-F 未授权**）
> **前更新（DL-024 执行完毕）**：P11-E 已交付——批 1 PR #471（`:core:privilege`：钉选偏好存取 + 审计耐久门 + JSONL 调度审计日志，v0.12.215 / 384）→ 批 2 PR #472（`:app` 接线 + 权限中心「通道钉选 / 调度结果 / 近期调度记录」，v0.12.216 / 385）→ 文档批（实施 / 测试 / 独立审查报告 + 本文件与 CURRENT_STATE 终态）。每个 PR 独立只读审查 + CI 5/5 绿 + main CI / Auto Release success；`:core:privilege` 508 / 508、`:feature:shizukukit` 50 / 50。**P11-F / P11-G / P12 / P13 未授权、未启动；真机 UNTESTED。** 验收总表见 `docs/implementation/P11/P11-E_实施报告.md`。下方 DL-024 执行中的描述保留为历史。
> **2027-01-01 更新（DL-024 执行）**：P11-D 收尾核查完成——#458 合并后 main CI 红灯根因 = `:core:update` 测试替身线程安全缺陷（非生产代码 / 非基础设施；同一缺陷此前已出现 4 次），PR #469 修复并合并（v0.12.213 / 382，独立审查 PASS，main CI 全绿）；文档事实错误已修正；P11-D 最终核查**通过** → **P11-E 已自动启动**（范围与红线见 §2 P11 行与 §4）。报告：`docs/implementation/P11/P11-D_收尾核查报告.md`。
> **2027-01-01 更新（DL-023 执行完毕）**：P11-D 已交付——OPEN-3 **已裁决并实施**（方案丙，EXEMPT 否决，Root 轨恒 REQUIRED）；F-4 四项 NOTE CLOSED；最小签名兼容档案机制入库但**生产信任根未配置（验证器未激活）**；统一调度器 / 选择器 / 回退表 / 统一结果与审计入库，现役 identity-probe / nexus-daemon-start 经调度器（钉选 root-su）派发，引擎仍是唯一执行入口。验收总表见 `docs/implementation/P11/P11-D_统一权限调度实施报告.md`。下方 P11-C 终态描述保留为历史。

## 1. 当前状态（P11-C 终态——历史）：**P11-C 安全收口已完成（DL-022：F-1～F-6 全部实际修复并 CLOSED——生产代码 + manifest + 测试 + 独立安全审查四要件齐备；两轮独立安全审查（F-4：方案轮 BLOCKED→改道 + 代码轮 PASS with conditions 全清偿）；I-13 门禁在位；本地 737/737 + 每 PR head CI 5/5；真机 UNTESTED 台账六项）；停在 P11-D 门槛前——P11-D 编码授权另候负责人明示**

> P11-C 交付：实施报告 `docs/implementation/P11/P11-C_安全修复实施报告.md`；逐项关闭证据 `docs/implementation/P11/P11-C_F-1至F-6逐项关闭证据.md`；独立安全审查（三轮全文）`docs/reviews/security/2026-12-31_P11-C_独立安全审查报告.md`；测试与回归报告 `docs/qa/test-reports/2026-12-31_P11-C_安全收口测试与回归报告.md`；登记表销记 `docs/implementation/P11/P11_安全问题跟踪登记表.md`（原始登记保留，各节末尾追加 P11-C 处置行）。

**P11-D 准入条件（四项）**：① **P11-D 编码授权明示**（P11-C 授权书明确不含 P11-D~G）；② I-13 门禁已在位（✅ 门禁 PR #449）；③ **OPEN-3 裁决**——root 引擎操作生产可达性：空档案设备上 `nexus-daemon-start` 与 `identity-probe` 同受 G-7 全额资格门约束（恒 NO_PROFILE）；负责人若批准豁免须同步修订 G-7 / 死锁方案 §1.2/§1.3 / OPEN-3 三处规格文本（两轮独立审查权衡意见在册：豁免则净效果仍是收紧；不豁免则 su 一键通道保持 fail-closed、激活走无线调试 / 电脑 ADB 等四条既有通道）；④ 建议消费 F-4 复审 NOTE：apkPath 装配层等值断言、validatePayload 结构化穷尽 when、suCommand() 清理、S5 目录化合流（`rootSuDeclaredOperations`——`nexus-daemon-start` 现为 RootOperation 引擎白名单 + 矩阵双源行，目录化属 P11-D 范围）。

**P11-C 已销账**（登记表 §9 矩阵）：F-3/F-4/F-5 = P11-D 硬前置 ✅ 全部满足；F-1~F-6 关闭条件 = P11 整体交付前置 ✅（F-7 流程类另行，维持 OPEN 归 OPEN-1）。

> P8 收尾报告：`docs/reviews/PR/2026-12-31_P8阶段正式收尾报告.md`；P8–P15 路线：`docs/project/P8-P15研发路线图.md`；P9 实施记录：`docs/implementation/P9/P9实施记录.md`；P9 测试报告：`docs/qa/test-reports/2026-12-31_P9_设备识别体系测试报告.md`。

| 里程碑 | 证据 |
|---|---|
| **P4+P5 集成发布** | Release v0.12.171（auto-release run `52486385856`；APK 27,085,825 B sha256 `25f864ba…`；8 条 vcdiff；验收 12/12——`docs/releases/2026-12-29_v0.12.171_正式发布报告.md`） |
| **P6 合并 + 正式发布 v0.12.172** | #417 merge commit `3dd4fe68` → auto-release run `52672461112` success → Release v0.12.172（versionCode 341；APK 27,085,825 B sha256 `432f3b5c…`；8 条 vcdiff；签名证书与 v0.12.171 一致；双仓验收 12/12） |
| **P7 合并 + 正式发布 v0.12.173** | #418 merge commit `128333db`（合并前 HEAD `5664da76` CI 4/4；CI 同款全量 60 模块 3,499 例 0 失败）→ auto-release run `52679721519` success → Release v0.12.173（versionCode 342；APK 27,085,829 B sha256 `85fea6d9…`；8 条 vcdiff；dex 同时含 P6 / P7 新类；双仓验收通过） |
| **最终 main 验收** | `971d6dd4`：60 模块 3,499 例 0 失败 0 跳过 + 37 步门禁 EXIT=0；两个 PR 的头与合并提交均在 main 历史中 |
| **P8-A AbyssRoot 拆分** | 分支 feat/p8a-abyssroot-split：2,308 → 6 文件（最大 1,269）；零行为拆分 + 16 例新测试；3,513 例全绿 + 37 步门禁；测试报告 `docs/qa/test-reports/2026-12-30_P8-A_AbyssRoot拆分批测试报告.md` |
| **P8-D R4 门禁收紧** | pr_guard R4 允许范围精确到 glass 包 + FQ 直引补扫；5 仓重放同步（漂移清零）；实施记录 `docs/implementation/P8/P8-D技术方案与实施记录.md` |
| **P8-A / D / B / E 合并发布** | #420 → `c800cd5f` → v0.12.175；#421 → `bf568a4f` → v0.12.176；#422 → `ef7bd011` → v0.12.177；#423 → `d6189fa3` → v0.12.178（均 2026-12-30，API 实查 merged） |
| **P8-F 模拟器仪器化基线** | ✅ **已合并（PR #424 → `588c49e4` → v0.12.179）**：androidTest 源集 / AndroidX Test 稳定线 / `AppLaunchSmokeTest` 5 例 / CI `Instrumented (emulator)`（PR head 与 main 四轮均 5 / 5，API 34）；正式报告 `docs/reviews/PR/2026-12-31_P8-F完整研发与验收报告.md`；测试报告 `docs/qa/test-reports/2026-12-31_P8-F_模拟器仪器化基线测试报告.md` |
| **发布后验收** | 发布提交上 889/889 JVM 回归 + 37 步门禁全绿（含既有 P2~P5 全部能力回归） |
| **P6 最终独立审查** | ✅ **PASS**（第二授权书复审轮全维度闭合；D-R1 文档计数 10→14 修正后 PR #417 终态 head `e21275ca` CI 4/4） |
| **P6 台账清偿** | PR **#417**（**已合并 `3dd4fe68`**，随 v0.12.172 发布）：8 模块 93 例新测试 + OnboardingNav 提取 + BackgroundRepository open 化 + **PackageCallerTrust 动态优先序修复** + 台账销记；全量 **1002/1002** + 37 步门禁 EXIT=0；安全审查 PASS |
| **总体交付** | `docs/qa/test-reports/2026-12-29_权限引擎总体交付与发布验收报告.md`（P2→P6 六批次 + 发布总闭环） |
| **P7 拆分批** | PR **#418**（**已合并 `128333db`**，随 v0.12.173 发布）：N-ENG-012 file_size UI 三件清偿（SettingsScreen/PluginScreens/AbyssGlassBottomBar → 19 文件全部 ≤1,338）+ **R4 玻璃归口全仓收口**（vendored 直引在 glass 包外清零）；零行为拆分；全模块 **2143/2143** + 37 步门禁；实施记录 `docs/implementation/P7/P7技术方案与实施记录.md` |

**P9 执行批（2026-12-31，DL-018）**

| PR | 合并提交 | CI（最终 head） | 发布 |
|---|---|---|---|
| #426 P9-0 收尾 / 路线 / 审计 / 设计 | `713b591c` | run `52837250545` 5 / 5 | v0.12.181 |
| #427 P9-1 识别内核 | `9e0be025` | run `52840106795` 5 / 5 | v0.12.182 |
| #428 P9-2 采集扩展 | `c03f6799` | run `52849708813` 5 / 5 | v0.12.183 |
| #429 P9-3 展示 + 模拟器矩阵 | `7192c136` | run `52856081607`：5 / 5（最终 head `b8f6566e`；此前三轮失败已修） | v0.12.184 |

**授权边界说明**：DL-018 已执行完毕；P10–P15 只有路线与规格，**未授权编码**。真机项如实 UNTESTED（P9 真机清单 7 项见测试报告 §7）。

## 2. 候选下一阶段（供负责人决策）

| 阶段 | 内容 | 前置 | 就绪度 |
|---|---|---|---|
| **P6/P7 合并与双版本发布** | ✅ 已完成（#417 → v0.12.172；#418 → v0.12.173；最终 main `971d6dd4` 验收通过——详见第六授权书正式验收报告） | 已授权 | 完成 |
| 真机批次 | P4-TA-01~05（ROOT_SU 执行闭环实机）/ P5 档案链真机拉取 / P6 Android 面六项 UNTESTED（RemoteException 翻译 / mpkg 真机解码 / IslandPrefs 坏值夹取 / BatteryInfo 广播 / ServiceLifecycleOwner / MpkgScan 筛选） | 具备设备的维护者 | 全 UNTESTED 登记（无真机依赖原则） |
| 延后拆分两件 | ✅ 均完成销记：AbyssRoot.kt 于 P8-A、publish_release.py 于 P8-B 拆分（六模块 + 门面，自测 174 绿）；file_size_whitelist 已清空 | 已授权 | 债务清零 |
| Track B 四关准入 | 公开来源 / 许可证 / 安全审查 / 真机验证（A-003 只读登记态维持） | 负责人决策 | 未启动 |
| 非关键 | dependabot #397 / #396；#391 / #390 / #385 功能 PR | 负责人 | 与权限引擎无关 |
| **归档分支 PR**（正式验收报告 + P8 准备材料 + 交接文档终态） | 分支 `docs/p6-p7-release-acceptance`；⚠️ **合并即触发下一次正式发布**（v0.12.174），不想发布可暂不合并 | 负责人决策 | 已提交，未合并 |
| **P8-F 模拟器仪器化基线** | ✅ 已交付（PR #424 合并，v0.12.179；见正式报告） | 已授权 | 完成 |
| **P8 阶段正式收尾** | ✅ 完成（2026-12-31，收尾报告入库；文档 / 状态 / 数据不一致已修正） | 已授权（DL-018） | 完成 |
| **P9 设备识别体系** | ✅ **已交付**（PR #427 / #428 / #429 合并；61 例新增用例；CI 模拟器矩阵行通过；两轮独立审查；测试报告 + 安全审查归档） | 已授权（DL-018） | 完成（真机 UNTESTED） |
| **P10 设备档案体系** | ✅ **已交付**（DL-019；PR #431～#435 合并，v0.12.186 起；两轮独立审查；测试报告 + 安全审查 + 验收报告归档；真机 UNTESTED） | 已授权 | 完成（真机 UNTESTED） |
| **P11-F 权限调度可靠性与自动化验证** | ✅ **已交付**（DL-025；#474 门禁修复 + 批 1～3 #475 / #476 / #477 + 文档批；四个代码 PR 独立审查合计 13 轮（4 + 2 + 3 + 4）全部收口；文档批另经独立事实核对；测试终态 `:core:privilege` 530 / `:feature:shizukukit` 51 / `:app` JVM 115 / androidTest 25（CI 模拟器 25 / 25）；四份报告 + 真机验证台账归档） | 已授权 | 完成（真机 UNTESTED） |
| **PR #391 合并后对账与验证批** | ✅ **已执行完毕（DL-028，2027-01-01）**：`AdbWirelessBackend` 与授权闭环安全独立审查（C1 密码学 PASS——P0/P1/P3 三处缺陷修复于 PR #491 → v0.12.231）；协议逐文件核查 C2 PASS；能力位 C4 PASS；配对 UX C5 PASS 含残留；版本矩阵 C3 PARTIAL（模拟器矩阵未建）；矩阵与文档「占位」口径已刷新（六轴行 + §7 分层行 + BackendPanelUiTest 夹具口径随测试批）；净室台账登记 M7 协议栈条目；真机验收 T-01~T-08 与 M7-T1~T-8 恒 UNTESTED（C6 非阻断）；FG-1~FG-5 核验结果见正式报告（待签项如实 PENDING）。**M7 准入终裁与剩余条件见 §头部** | 负责人授权（DL-028） | ✅ 已执行（PR #491 + 文档批） |
| **下一阶段（未授权；入口 = 按《完整型研发路线图》批次授权）** | 建议顺序（《完整型研发路线图》§3）：**B-4 操作目录扩表 + E-1/E-3 自动化验证基建先行**（无裁决依赖、直接增能力）→ **B-1 root-su 生产档案签发**（裁决：解锁 root 轨生产可达性）→ **B-2 Shizuku 执行面**（存量用户最大、无密码学硬门槛）→ **B-3 M7 条件清偿后实施**；**C-1 真机调度闭环**（台账 T-01～T-14，真机行全部 UNTESTED）可穿插；M7（P11-G）立项须先验收 C1 密码学独立审查 / C2 协议要素清单 / C3 Android 11–16 版本矩阵 / C4 能力位裁决 / C5 授权与配对 UX 规格 | 负责人决策 | 未授权，未启动 |
| **P11-F 待裁决项（OPEN-6～8）** | ✅ **已裁决并实施**（DL-027 授权书：OPEN-6 = C+B 轮转可见化不阻断 / OPEN-7 = A 早退审计行补结构化 failureKind / OPEN-8 = A 钉选 Mutex 串行化；PR #479 / #480，登记表 §6~§8 裁决记录在案）。**残留两项**：① 审计有界性失败是否升格拒绝执行（A 方案）仍归负责人；② M7 能力位表达（C4）待裁 | 负责人裁决（残留两项） | 已落地 |
| **P11 原路线图顺延项（P11-F 按 DL-025 重新界定后未纳入）** | ✅ **已全部交付**（DL-027）：`ShellIdentityBaselineTest` 7 例 + DO 路径 `DeviceOwnerPathTest` 1 例（PR #481）；「多后端渲染」UI 断言 = F-POST-04（PR #480：`BackendPanelUiTest` 12→16——总览行 / Track B 研究分区 / 无执行能力不得宣称可用 / 审计存储提示）；矩阵文档终版（PR #483：三段同源生成链 + §0.5 生成区 + §7 A/B/U/E 分层）；P11 整体验收报告归档；旧文档同步（准入规格 §5 / 矩阵正式版 / 分阶段路线图已加 DL-027 修订注记） | 已授权（DL-027） | 完成（真机 UNTESTED） |
| **P11 多模式权限后端** | **P11-B ✅（DL-021：SPI 对齐·四后端视图·六轴矩阵·五层状态·第 38 步门禁）→ P11-C ✅（DL-022：F-1~F-6 安全收口）→ P11-D ✅（DL-023：OPEN-3 裁决落库·签名档案机制·选择器·回退表·统一调度器·统一结果与审计；PR #451/#455/#456/#457/#458 + 文档批）→ P11-D 收尾 ✅（DL-024：#458 红灯根因修复 PR #469 + 文档事实修正）→ P11-E ✅（DL-024：钉选管理 UI / 回退可见性 UI / 审计不可丢 / Partial·UnknownState 会话扩展；PR #471 / #472 + 文档批 → v0.12.215～.217）→ P11-F ✅（DL-025：权限调度可靠性与自动化验证——P11-E 遗留 F-01～F-05 关闭 + 控制器 / UI / 审计自动化测试 + 真机验证台账；PR #474～#477 + 文档批 → v0.12.218～.221 + 文档批随后一 bump（终值以 API 实查为准））→ P11-F 后续收尾 ✅（DL-027：F-POST-01~04 + 顺延项 + M7 准入 CONDITIONAL + 完整型路线图 v1.0；PR #479～#483 + 文档批）→ 下一阶段按《完整型研发路线图》批次授权（未授权）**。正式蓝图 = `docs/implementation/P11/P11_统一权限后端正式架构规格.md` + `P11_后端能力矩阵正式版.md` + `P11_分阶段编码准入规格.md` | P11-B～F 已全部合并；下一阶段授权另候负责人明示；**生产信任根 / 正式签名档案仍待负责人批准** | 调度 / 选择 / 回退 / 钉选 / 审计耐久 / 回退可见性 / 损坏恢复 **已实现 · JVM 测试 + CI**；真机 UNTESTED；顺延项已全部交付（DL-027，见上行）；M7 准入材料就绪（CONDITIONAL，实施未授权） |
| **P11 OPEN 裁定项** | **登记表已入库**（`docs/implementation/P11/P11_未决决策登记表.md`）：OPEN-1 PR #391 取舍（四选项，推荐 C 拆分抢救；F-7 照旧维护——**P11-C 审查未发现直接风险，不升级为阻断**）；OPEN-2 M7 立项（**准入研究完成：CONDITIONAL**——C1~C5 前置条件，材料见 `M7_准入_*` 四件套；实施未授权）；OPEN-3 L1 资格门政策（✅ **已裁决并实施**：DL-023 方案丙 = 机制分层 + 最小签名兼容档案，EXEMPT 否决，Root 轨恒 REQUIRED；生产信任根待批；方案乙未实施须另行授权）；OPEN-4 SUI 口径（✅ 已随 F-6 修复落地：模块形态标注 + 检测唯一走 `Sui.init()`）；OPEN-5 高危 DPM 排除（四层分级+重准入条件）；OPEN-6/7/8（P11-F 登记）✅ 已随 DL-027 授权书落地（残留：审计有界性升格 + M7 能力位 C4） | 负责人决策（OPEN-1/2/5 保留决策权；OPEN-3 的生产信任根 / 正式签名档案批准） | OPEN-3 / OPEN-4 / OPEN-6~8 已落地；OPEN-1/2/5 待裁决（OPEN-2 = 实施待授权） |
| **P12～P15** | P12（原「统一调度」已随 P11-D 交付——P12 范围待重新界定；原描述：消费 P11 冻结契约：BackendSelector / BackendFailure / DispatchPolicy / 六轴判定））；P13 广泛适配（P13-D 多 API 模拟器矩阵可提前，不依赖 P11/P12）；P14 高级执行 → P15 产品集成——**2027-01-01（DL-027）：后续规划由《完整型研发路线图》v1.0 承载（五能力域 A~E × 批次；本行 P12～P15 编号保留为历史规划）** | P11 编码交付 | 由完整型路线图承载；未授权 |
| **P10 真机回填** | 真实厂商 / SoC / GPU 读数档案、真实 OTA 演进、root 设备权限环境观测、真实存储损坏（测试报告 §8） | 具备设备的维护者 | UNTESTED |
| **GPU 家族可信度** | P9 把 GPU 家族恒标 LOW，致 `gpuFamily` 约束的兼容档案恒不可判定（`DC-027` §8.1 已登记）；是否在 P9 / P13 提升可信度规则 | 负责人决策 | 未启动 |
| **P9 真机回填** | 按 `docs/implementation/P9/P9设备识别矩阵.md` 第 13–14 行在真实厂商设备 / root 设备上回填识别结果；Sui 包名口径（`rikka.sui` vs `io.github.vvb2060.sui`）留待 P11 | 具备设备的维护者 | UNTESTED |
| **N-ENG-002 扩面** | 其余 4 条关键链路仪器化用例（返回栈旋转恢复 / 插件安装确认页转发 / 玻璃底栏采样 / 桌面组件固定）+ FR-004 真机清单；基线设施已就绪，只需加用例 | 负责人决策 | 未启动 |
| **液态玻璃导航栏实验版后续（PR #501 · LG-NAV-001）** | ① 真机验收清单九项（`docs/implementation/UI/2027-01-01_液态玻璃导航栏实验版_实施记录.md` §7；CI 五作业证据已回填同文件 §6.1）：浅 / 深色、繁忙壁纸、透传态、Android 12 对 13+ 的折射差异、滚动 / 拖动中的采样开销、按压、系统移除动画、玻璃总闸关闭、开关关闭零影响；③ `glass_liquid_nav_bar_enabled` 是否迁入 `AppearanceContract` HOST_ONLY 清单（须夹具 + 三插件镜像同值的跨仓协同批）；④ 实验版毕业后旧栏是否退役；⑤ 换页转场另批评估（N-ANIM-003 根因结构性：`AnimatedContent` 下同键 `SaveableStateProvider` 共存崩溃；本批已决定不回补）；⑥ 低优先：裸 Material 图标直引替换（本批基线内 app / core / feature 主源集约 85 个文件，本批未触碰）；另三项待裁决：门禁登记随业务 PR 同批是否接受、`resetGlassSettings()` 是否纳入实验开关、设置卡说明行对运动调校的表述是否改口 | 负责人决策（合并 = auto-release，须明示授权并登记 DECISION_LOG） | PR 已于 2027-01-01 由负责人账号合并（merge `7548eea3`）；上方后续项 ①③④⑤ 与三项待裁决仍有效，⑥ 的功能页部分已由 PR #520 落地 242 处；真机 UNVERIFIED |
| **透传态显示与功能页一致性后续（PR #520 · LG-WP-001 / LG-UI-002）** | ① CI 证据回填（`docs/implementation/UI/2027-01-02_透传态显示与功能页一致性_实施记录.md` §6.1；撰写时 head `31d4bd1d94` 的 CI 尚未跑完，红灯照实记）；② 真机验收十一项（同文件 §7：纱罩在明暗 / 繁忙壁纸上的观感、系统栏图标随壁纸明暗、6 页底部留白、图标 RTL 镜像、蓝图重试等）；③ P3：休眠壳 `PagingShellRoot` 在 T0 恒以黑 scrim role 盖纱，与「亮壁纸 → 白纱」相悖——启用分页壳前必须修；④ LG-UI-002 未做项（待裁决）：46 份页头合并为 `AbyssPageHeader`、标题字重、卡片底色 alpha 令牌、`TabRow` → `HudSegmentedButton`（blueprint / qrcraft）、`CircularProgressIndicator` → `AbyssLoadingIndicator`（46 处）、其余 9 处可重试 `ErrorState`、`anur` 模块对齐、导航栏 inset、拆分 20 个 > 800 行文件；⑤ 两把新键（`wallpaper_passthrough_veil_strength` / `wallpaper_passthrough_veil_white`）是否迁入 `AppearanceContract` HOST_ONLY 清单（夹具 + 三插件镜像同值的跨仓协同批）、门禁登记随业务 PR 是否接受；⑥ 合并前补独立只读审查 | 负责人决策（合并 = auto-release，须明示授权并登记 DECISION_LOG） | PR 开启未合并（2 提交 / 86 文件 / +716 / −579）；CI 5/5 绿；真机 UNVERIFIED |

## 3. 接手须知（发布批 + P6 批交接要点）

- **P6 PR #417 内容**：`feat/p6-test-debt-clearance` 基于发布后 main `80c4f565`——14 个测试文件（93 例）、OnboardingNav.kt 纯函数提取（OnboardingScreen 接线 8 处、行为零改动）、`BackgroundRepository` open 化 + 构造注入 `filesDir`、`PackageCallerTrust` 移除未用 Context + **动态优先序修复（D-P6-1：`dynamic + static` → `static + dynamic`，Map.plus 右覆盖语义与「动态优先」注释相反——测试首跑抓出）**、`suggestionFor` private→internal、五模块 testImplementation、台账销记 + 销记记录。
- **本地复跑**：`bash tools/local_gate.sh --jvm`（Python 门禁面 37 步，无需 JDK）；JVM / androidTest 编译需 JDK 17 + Gradle 9.3.1 + SDK platform-37（沙箱 8GB / 2 核实测 2026-12-31：Gradle 守护进程 + 独立 Kotlin 守护进程叠加会被 OOM-kill，须 `-Pkotlin.compiler.execution.strategy=in-process --max-workers=1`；旧账号路径 `GRADLE_USER_HOME=/home/z/my-project/...` 已失效，默认 `~/.gradle`）。全仓 `gradle test` 以 CI `Build & Test` 为准。
- **仪器化测试（P8-F）**：`app/src/androidTest` + CI 作业 `Instrumented (emulator)`（每次 PR / push main / 手动触发）；本地无 KVM 只能编译与装配测试 APK，模拟器执行交给 CI；用例纪律与报告位置见 `INSTRUMENTED_TESTING.md`；新用例必须自己把首启状态归零（`ServiceRegistry.settings.onboardingCompleted`），`Application` 随 instrumentation 进程常驻。
- **P9 接手要点**：识别结果挂在 `DeviceProfile.identity`（`DeviceIdentity`，每字段 `FieldReading<T>`，不变量 `source == UNKNOWN ⇔ value == null`）；采集唯一入口仍是 `AndroidDeviceProbe.probe(shellAvailable)`，六条固定只读命令见 `app/.../device/DeviceShellCommands.kt`；`:core:device` 不得依赖 `:core:privilege`、不得引 Android；识别结果只作展示与诊断，放行唯一走 `PrivilegeSnapshot.allows()`。本地可跑 `:core:device:test`（165 例）与 `:feature:shizukukit:testDebugUnitTest`（33 例）；`:app` 编译以 CI 为准。
- **P10 接手要点**：设备档案 = 型号档案（`DeviceArchiveEntry`，稳定）+ 运行时观测（`DeviceObservation`，易变）两层，内核 `DeviceArchiveRegistry`（`:core:device` 纯 JVM），存储接口 `DeviceArchiveStore`，`:app` 文件实现 `DeviceArchiveAssembly`（`filesDir/device-archive/archive-v1.json`，原子写）；接线点 `DeviceRepository.deviceArchive`（探测成功后登记观测）；契约 `DC-028`；兼容档案 v2 契约 `DC-027` §8.1（档案链 `schemaDomain`，高水位按域隔离；v2 维度设备读数 < MEDIUM 即不可判定）。档案 / 识别结果**不参与放行**。
- **P11-F 接手要点**：恢复默认 = `DispatchPreferenceStore.restoreDefault(operationId)`（清按操作键 + **仅当全局键解码失败时**清全局键），控制器 `clearDispatchChoice` 写入后用 `resolveStrict` 重新核实才提示成功；`resolveDispatchMode` 返回「模式 + 损坏提示」（回调不回读状态）。审计日志每次 `append` 先 `sealTornTail()`（补上次崩溃留下的无换行残行）再 `rotateIfOversized()`；轮转失败不再静默（OPEN-6 已裁决 C+B 口径：`rotationState()` 状态 + 权限中心总览呈现 + 自动安全重试；「失败即拒绝执行」升格仍归负责人）。调度轨迹进界面的唯一入口 = `PrivilegeCenterController.DispatchTraceUi` 的顶层换算 `DispatchResult.toDispatchTraceUi()`（剥离 `AUDIT_NOT_DURABLE_NOTE`，`auditDurable` 单独承载）；回退为结构化字段（`FallbackUi` / `FallbackInfo`），文案由 `DispatchTraceTexts` 直译。UI 测试定位用 `BackendPanelTags` 稳定资源 ID；注入测试状态用 `scenario.onActivity { it.setContent { … } }`（不要 `composeTestRule.setContent`，也不要引 `ui-test-manifest`）。选择阶段早退的审计行**携带结构化 `failureKind`**（OPEN-7 已裁决 A 口径：`failureClassOf` 单源；`PrivilegeCenterEmulatorTest` 结构钉随语义反转）。本地可跑 `:core:privilege:test`（536）与 `:feature:shizukukit:testDebugUnitTest`（51）；控制器 JVM 测试（`PrivilegeCenterControllerPinTest` 19 例）需先用 kotlinc 对已编译 core 产物切片编译——执行沙箱里的切片脚本**未入库**，须自行重建；`:app` 全量与 androidTest 以 CI 为准。
- **「P11-F 后续 + M7 准备」接手要点（DL-027）**：钉选动作互斥 = `PrivilegeCenterController.pinMutex`（`persistChoice` / `clearDispatchChoice` / `refreshPins` 同锁；并发测试闸门 `gatedStore()` 包装必须放在存储 synchronized **之外**——变异核验用 `withLock` → `run` 才有区分度，禁用执行体会得到假红）；审计轮转健康 = `JsonlDispatchAuditJournal.rotationState()` → 控制器 `auditRotationState` 注入口 → `Model.auditStorageNote`（权限中心总览呈现，恢复即清空；轮转 = POSIX rename 原子替换，失败零删除）；矩阵三段同源链再生成：`ABYSS_WRITE_MATRIX_FIXTURE=1` 跑 `:core:privilege` 的 `*BackendMatrixSourceOfTruthTest*` 重写夹具 `src/test/resources/backend-matrix-source.json`，再 `python3 tools/gen_backend_matrix.py` 刷新文档生成区（`--check` 校验漂移；生成表 operationId 不加反引号——否则抢 `StaticMatrixConsistencyTest` 行匹配）；M7 准入材料 = `docs/implementation/P11/M7_准入_*.md` 四件套（结论 CONDITIONAL；`adb-wireless-local` 恒零可执行，实施未授权）；完整型路线图 = `docs/project/完整型研发路线图.md`（后续批次唯一授权载体）。
- **P11-E 接手要点**：钉选偏好 = `DispatchPreferenceStore`（`:core:privilege`，键 `global` / `op:<operationId>`，严格解码）——**生产唯一调用方 `PrivilegeCenterController.dispatchModeFor` 走 `resolveStrict`**，记录损坏（`Corrupted`）即不执行并提示重新设置；`resolve()` 仅是宽松兼容入口。偏好只决定 `DispatchMode`，不参与放行。持久化 = SharedPreferences `privilege_dispatch_prefs`（应用私有，`commit()` 失败回滚，不进档案不上传）。调度审计 = `JsonlDispatchAuditJournal`（`filesDir/diag/privilege-dispatch.jsonl`，追加写 + fsync，1 MiB 轮转 `.1`）；`AbyssApplication` 把它同时接成 `auditGate`（进入引擎前 STARTED 落盘，失败 → `DispatchResult.AuditUnavailable`）、`dispatchAudit`（终态；失败保留结论并置 `trace.auditDurable=false`）与 `fallbackAudit`（自动回退 / 重试前落盘，失败则该回退不执行）。UI：`feature:shizukukit` 不依赖 `:core:privilege`（I-12）——`NexusConsoleMapper.kt` 顶层函数 `mapPinsUi` / `mapDispatchTraceUi` 逐字段直译，用户动作 `PinAction` 经 `applyPinAction` 回控制器；双壳（`AbyssRoot` / `PagingTabContent`）成对接线 `onPinAction`。文案全在 `DispatchTraceTexts`（纯函数，有单测）；新增结果类别时同步 `outcomeLabel`，新增 `FailureClass` 时 `everyCoreFailureClassHasAHumanLabel` 会红。本地可跑 `:core:privilege:test`（508）与 `:feature:shizukukit:testDebugUnitTest`（50）；`:app` 改动用 kotlinc 基线对比（不截断输出）自查，最终以 CI `Build & Test` 为准。
- **P11-C 接手要点**：su 执行全仓唯一落点 = `RootShellGateway`（spawn = fire-and-forget + 600ms 早退探测，daemon 保活不 waitFor；**I-13 门禁钉死**——新调用点 / 新 PATH 枚举即红）；daemon 启动唯一入口 = 权限中心「启动归墟 daemon」→ `PrivilegeCenterController.runNexusDaemonStart` → 引擎 16 相位（G-7 全额资格门 → 用户确认 → su 授权 → 身份断言 ≥ ROOT_UID → 封闭 `OperationPayload.NexusDaemonStart` 载荷提交 → 会话审计）；`NexusStarter` 只剩 `adbCommand` / `buildStartSpec`（无 Runtime.exec）；`RootShellGateway.spawn` 由 `AbyssApplication` 装配的 `payloadExecutor` 供引擎第 9.5 相位调用（私有注入，不进 Registry）；su 定位唯一实现 = `:core:shell` `SuLocator`；Sui 探测 = 模块形态（`packageName=null`，三消费面跳过，检测唯一走 `Sui.init()`）；statusbar icon_blacklist 回滚/写入均过段级白名单（坏值 → `settings delete` + 人话，不猜原值）。**P11-D 首批工作清单（待授权后）**：目录化合流 `nexus-daemon-start`（现 RootOperation 白名单 + 矩阵双源）→ F-4 复审 NOTE 四项 → OPEN-3 裁决落地。
- **P11-0 接手要点**：三套权限体系并存（归墟取权链 `PrivilegeClient`→`NexusSnapshot.allows()` / Shell 通道 `ShellGateway`（Shizuku uid 2000 + su 内部通道）/ 权限后端 `BackendRegistry`（现役 ROOT_SU + 4 研究占位，**Shizuku/Dhizuku/DeviceAdmin/归墟 daemon 均未接入后端体系**）；设计蓝图 = P11-0 交付九份文档（四轨道扩展 / `BackendOperationSpec` 操作目录 / 六轴能力矩阵 / `BackendFailure` / `BackendSelector` + `DispatchPolicy` 回退决策表 / 十七红线）；两项产品级死锁（生产兼容档案空 → root 引擎操作恒 NO_PROFILE；`shellAvailable` 绑定未激活的归墟 daemon → 探测 shell 侧读数恒降级）；真实通道（ShizukuShellGateway / RootShellGateway / UserService）**零自动化验证**（P11-F UiAutomation 基线补齐）；本地复跑权限三模块 646/646（`:core:shell` 落 `testDebugUnitTest` 变体）。
- **运行时语义不变项**：P4/P5 全部能力已随 v0.12.171 发布（ROOT_SU 执行闭环 / 档案链四层读取 / G-11 会话=进程生命周期）；P6 零行为变更（除 D-P6-1 信任序修复——实害为零冲突场景的语义纠正）。
- **台账状态**：`tools/test_presence_registry.txt` 仅剩 `:vendor:backdrop` 常驻豁免 + 销记记录（第 35 步门禁对新增无测试模块继续 fail-closed）；`tools/file_size_whitelist.txt` 2 件维持登记（publish_release.py / AbyssRoot.kt，P7 批注延后理由；v0.13.0 红线）。
- **液态玻璃导航栏实验版接手要点（LG-NAV-001，PR #501）**：外观只认 `LiquidGlassTokens`（`core/designsystem/.../glass/LiquidGlassNav.kt`，`internal`——改外观改令牌并过 `LiquidGlassNavTokensTest`，不在栏本体写字面量）；栏本体 `LiquidGlassBar.kt` 三层结构（外壳 / 液滴 / 字形行），液滴位置复用 `AbyssLiquidMotion` + `AbyssNavPagerSync`，分流点在 `AbyssGlassBottomBar` 主题变体早退与 HUD 外观变体之后；渲染档由 `resolveLiquidNavRenderMode(glassEnabled)` 裁决（玻璃总闸关闭 = 整栏实底）；采样链接 = `rememberLiquidGlassNavLink(enabled = settings.liquidNavBarEnabled, glassEnabled)`，开关关闭返回 `null`（零节点）；设置键 `glass_liquid_nav_bar_enabled` 登记在 `tools/appearance_scope_gate.py` 的 `NON_APPEARANCE_KEYS`——日后新增 `KEY_*` 若不进 `AppearanceContract.APPLICABILITY` 就必须同样登记，否则 A4 红；折射 / 高光观感与采样开销均未在真机验证。

### （历史）P5 → 发布链（已完成）

#416 stacked → B 方案合并 #416 入 P4 分支（`685f8b99`，组合头 CI 4/4）→ #415 入 main（`3ced70f`）→ auto-release `52486385856` → **v0.12.171** → 发布后验收（889/889 + 37 步）→ P6 自动启动（任务书第 7 项）→ P6 完成（PR #417）。审计：`docs/reviews/release/2026-12-29_P4-P5合并与正式发布风险审计.md`。

## 4. 暂停点

**当前 Agent 状态（2027-01-01，DL-027 执行完毕）：「P11-F 后续遗留收尾 + M7 准备」四工作包全部交付（F-POST-01~04 / 顺延四项 / M7 准入四件套 / 完整型路线图 v1.0；#479 / #480 已合并 → v0.12.223 / v0.12.224，#481 / #483 / 文档批随后），停在 M7 实施条件清单与下一阶段授权门槛前。** 入口条件：① **负责人按《完整型研发路线图》（`docs/project/完整型研发路线图.md`）批次明示授权**——建议顺序：B-4 目录扩表 + E 基建先行 → B-1 root-su 生产档案签发（裁决）→ B-2 Shizuku 执行面 → B-3 M7 条件清偿后实施；C-1 真机调度闭环（台账 T-01～T-14，真机行全部 UNTESTED）可穿插；② M7（P11-G）立项须先验收 C1 密码学独立审查 / C2 协议要素清单 / C3 Android 11–16 版本矩阵 / C4 能力位裁决 / C5 授权与配对 UX 规格；③ 生产信任根 / 生产私钥 / 正式签名档案 / 新真实执行后端仍需单独授权；④ PAT 撤销轮换（**本轮授权书第八次明文附入——立即撤销**）。

**前状态（DL-025 执行完毕）：P11-F 通过验收（17 项验收全部满足；#474 / #475 / #476 / #477 + 文档批），停在下一阶段门槛前（授权书称 P11-G；路线图 §7 既定 P11-G = OPEN-2 M7 独立批——编号与范围以负责人界定为准）。** 入口条件：① **负责人对下一阶段的明示授权与范围界定**（DL-025 明确不含 P11-G / P12 / P13）；② 建议优先级：真机验证批（台账 T-01～T-14）→ 待裁决项（审计轮转失败 / 早退审计行失败类型 / 钉选串行化）→ 第二真实后端准入材料；生产信任根 / 生产私钥 / 正式签名档案 / 新真实执行后端仍需单独授权。

**前状态（DL-024 执行完毕）：P11-D 收尾核查通过；P11-E 路线图既定四项全部交付并合并（#471 / #472 + 文档批），停在 P11-F 门槛前。** P11-F 入口条件：① **负责人对 P11-F 的明示编码授权**（DL-024 明确不含 P11-F / G / P12 / P13）；② 负责人对 P11-E 交付的确认；③ 建议纳入 P11-F 的既有登记项：控制器层行为的 Robolectric / 仪器化用例（P11-E 遗留）、全局键损坏时「恢复默认」不清全局键（NIT）、UiAutomation 身份后端全链基线与 `BackendPanelSmokeTest`（准入规格 §5）、仓库其它重复失败测试的根因化（《P11-D_收尾核查报告.md》§7）。仍归负责人裁决：生产信任根 / 正式签名档案批准；OPEN-1 / OPEN-2 / OPEN-5；方案乙；真实多后端候选事实接线与 `OperationCapableBackend` 生产实现（各自须单独授权）；PAT 撤销轮换（**DL-024 授权消息第六次明文附入——立即撤销**）。

**前状态（DL-024 执行中）：P11-D 收尾核查通过；P11-E 已按授权自动启动，执行中。** P11-E 范围（路线图既定）：权限中心钉选管理 UI（本地持久化，不进档案、不上传；钉选不可用 → 如实失败 + 恢复指引，不静默切换）+ 回退可见性 UI（结果卡「本次由 X 通道执行（自动回退自 Y，原因 Z）」、各通道淘汰原因、不可重试提示）+ 审计不可丢（JSONL 写失败即拒绝执行）+ Partial / UnknownState 会话扩展。**不含**：真实多后端候选事实接线、`OperationCapableBackend` 生产实现、Root 操作扩表、方案乙、生产信任根 / 正式档案、P11-F / P11-G / P12 / P13。红线：`PrivilegeClient` 唯一取权入口 / `HostGrantGate` 统一授权入口 / `allows()` 最终权限判定；不以 Shizuku / ADB 冒充 Root；不改 SELinux；不新增未经批准的真实 Root 执行通道；真机不可验证项如实 UNTESTED。

**前状态（DL-023 终态）：P11-D（统一权限调度与后端选择系统完整研发授权）执行完毕，停在 P11-E 门槛前。** P11-D = #451 OPEN-3 裁决落库 → #455 F-4 NOTE → #456 签名档案 → #457 选择器 / 回退表 → #458 调度器 + 接线 → 文档批。** 历史链：P1 → … → P9（v0.12.181～.184）→ P10（v0.12.186～.191，PR #431～#436）→ P11-0（本地审计设计批）→ P11-A（DL-020 docs PR）→ P11-B（DL-021：#438/#439 + 文档批 → v0.12.193～.195）→ **P11-C（2026-12-31，DL-022：#445 F-1 → #446 F-2/F-6 → #447 F-3/F-5 → #448 F-4 → #449 I-13 门禁 + 文档批 → v0.12.200～.202+；F-1～F-6 全 CLOSED；两轮独立安全审查；真机 UNTESTED）**。**未决归负责人：P11-E～G 逐批编码授权（P11-E 入口条件 = ① 负责人对 P11-E 的明示授权 ② 负责人对 P11-D 验收结论的确认；候选范围仅供裁决、均未授权：钉选管理 UI、回退可见性 UI、真实多后端（Shizuku 等）候选事实接线、`OperationCapableBackend` 生产实现、Root 操作扩表、方案乙（shell / policy 轨档案轴分层——属 L1 语义变更，须单独授权并同步修订 G-7 / 死锁方案 / OPEN 表三处规格））；生产签名信任根 / 私钥 / 正式兼容档案的批准（未获批前验证器保持未激活）；OPEN-1 PR #391（F-7 照旧维护）；OPEN-2 M7（P11-G）；OPEN-5 维持排除确认；P8-C / P8-G；N-ENG-002 扩面；`Instrumented (emulator)` 必需与否；PAT 撤销轮换（**P11-C 授权书第五次明文附入——立即撤销**）；P9 / P10 / P11 真机回填；GPU 家族可信度规则。**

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
| 0.17 | 2026-12-31 | P8-F 完成态：基线 v0.12.179 / `9fca1a877e`；里程碑表与候选表改为已合并；新增 N-ENG-002 扩面行；暂停点更新为停在下一阶段门槛前。 |
| 0.18 | 2026-12-31 | P8 收尾批（DL-018）：基线 v0.12.180 / `49c0fb39`；候选表新增 P8 收尾（完成）/ P9（执行中，已授权编码）/ P10～P15（规划，未授权）；暂停点更新为 P9 执行中。 |
| 0.19 | 2026-12-31 | P9 完成态：基线 v0.12.184 / `a5ba8e852598`；§1 新增 P9 执行批表并更新授权边界说明；候选表 P9 改为已交付、P10～P15 前置已满足（仍待授权）、新增 P9 真机回填行；§3 新增 P9 接手要点；暂停点更新为停在 P10 门槛前。 |
| 0.20 | 2026-12-31 | P10 启动（DL-019）：候选表拆出 P10 执行中行与 P11–P15 规划行；暂停点更新为 P10 执行中。 |
| 0.21 | 2026-12-31 | P10 完成态（DL-019 执行完毕）：候选表 P10 改已交付、新增真机回填 / GPU 可信度两行；暂停点更新为停在 P11 门槛前。 |
| 0.22 | 2026-12-31 | P11-0 完成态（审计与设计授权执行完毕，本地交付批）：基线刷新 v0.12.191 / `83b02f649ebc`；§1 改 P11-0 完成；§2 候选表新增 P11 行（蓝图指针 + 编码准入链状态）与 OPEN 裁定项行，P12～P15 行更新；§3 接手须知补 P11-0 要点见 CURRENT_STATE §3；暂停点更新；本版本随 P11-0 交付文档本地提交，待 P11-A docs PR 授权后入库。 |
| 0.23 | 2026-12-31 | P11-A 完成态（DL-020 docs PR 批）：基线行注记 Auto Release 顺延；§1 改 P11-A 完成 + 准入链状态；候选表 P11 行改正式蓝图指针（批次重排 B→C→D→E→F + G）；OPEN 行改「已入库待裁决」（OPEN-4 取证完成标注）；暂停点改停在 P11-B 门槛前。 |
| 0.24 | 2026-12-31 | **P11-C 完成态（DL-022 安全收口批）**：基线刷新 v0.12.202 / 371；§1 改 P11-C 完成 + P11-D 准入四条件（授权明示 / I-13 ✅ / OPEN-3 裁决 / F-4 复审 NOTE 消费）；候选表 P11 行改 B✅→C✅→D 待授权、OPEN 行改 OPEN-4 已落地；§3 新增 P11-C 接手要点（su 唯一落点 / 引擎授权点链 / P11-D 首批工作清单）；暂停点改停在 P11-D 门槛前 + PAT 第五次提醒；本文件随 P11-C 文档批入库。 |
| 0.25 | 2027-01-01 | **P11-D 启动（DL-023）**：§1 头部增 P11-D 已授权与 OPEN-3 已裁决说明；P11-C 终态描述标历史。 |
| 0.26 | 2027-01-01 | **P11-D 完成态（DL-023）**：基线刷新；候选表 P11 行改 D✅→E 待授权并写明入口条件与候选范围；暂停点改停在 P11-E 门槛前。 |
| 0.27 | 2027-01-01 | **P11-D 收尾核查完成 + P11-E 启动（DL-024）**：基线刷新 v0.12.213 / 382；头部增收尾核查更新说明；候选表 P11 行改 P11-E 已授权执行中并写明范围 / 不含项；暂停点改 P11-E 执行中（含红线）。 |
| 0.28 | 2027-01-01 | **P11-E 完成态（DL-024 执行完毕）**：基线刷新 v0.12.216 / 385；头部增 P11-E 交付说明；候选表 P11 行改 P11-E ✅ → P11-F 未授权；§3 新增 P11-E 接手要点；暂停点改停在 P11-F 门槛前（入口条件 + 建议纳入项 + PAT 第六次提醒）。 |
| 0.29 | 2027-01-01 | **P11-F 完成态（DL-025 执行完毕）**：基线刷新 v0.12.221 / 390；头部增 P11-F 交付说明；候选表增 P11-F 已交付 / P11-G（未授权）/ P11-F 待裁决项 / 原路线图顺延项四行；§4 暂停点改停在 P11-G 门槛前。 |
| 0.30 | 2027-01-01 | **P11-F 文档批独立事实核对修正**：§2 旧「P11 多模式权限后端」行残留的「P11-F 未授权 / 未启动」更正为已交付；审查轮次措辞更正（四个代码 PR 合计 13 轮）；下一阶段编号口径注记（暂称 P11-G，与路线图 §7 既定含义区分）；顺延项补 `BackendPanelSmokeTest` 去向（面板冒烟已覆盖、「多后端渲染」无 UI 断言）与旧文档同步；§3 新增 P11-F 接手要点；§4 暂停点同步。 |
| 0.32 | 2027-01-01 | **「M7 合并后核查与生产准入验收」完成态（DL-028）**：基线刷新 PR #491 `a5b42a11` → v0.12.231/400；头部增 DL-028 交付说明与 M7 准入残留条件清单；§2「PR #391 合并后对账与验证批」行改已执行完毕；PAT 第九次提醒。 |
| 0.31 | 2027-01-01 | **「P11-F 后续 + M7 准备」完成态（DL-027 执行完毕）**：基线刷新 v0.12.223～.224（#479/#480，#481/#483/文档批随后）；头部增 DL-027 交付说明；§2 下一阶段行改按完整型路线图批次授权、待裁决项行改已裁决落地（残留两项）、顺延项行改已全部交付、OPEN 行更新（OPEN-2 CONDITIONAL / OPEN-6~8 落地）、P12~P15 行改由路线图承载；§3 新增本轮接手要点 + P11-F 要点四处陈旧语义修正（轮转 / failureKind / 测试计数）；§4 暂停点改停在 M7 实施条件与新路线图授权门槛前（含 PAT 第八次提醒）。 |
| 0.33 | 2027-01-01 | UI 线补登（液态玻璃导航栏实验版，PR #501，LG-NAV-001）：§2 候选表新增「液态玻璃导航栏实验版后续」行（CI 回填 / 真机验收 / 契约迁移 / 旧栏退役 / 换页转场评估 / 图标替换 + 三项待裁决）；§3 新增本线接手要点（令牌事实源 / 分流点 / 渲染档 / 门禁登记）。其余段落未改。 |
| 0.37 | 2027-01-02 | **M7-PROD-GATE 收口（DL-032）**：首版登记（头部终态段 + 真机 / FG / 信任根状态口径）→ 头部新增待办清单（修 main → 合并三 PR → 真机 → FG-1/2/4 → 信任根 → PAT → 终裁）；其余段落未改；收口更新：PR #526 / #530 合并事实、CI 首跑红灯与修正、main API 30 抖动健康项；待办重排（真机 → FG-1 → FG-2 → FG-4 → 信任根 → PAT → 终裁） |
| 0.35 | 2027-01-02 | DL-029 合并后协议安全收尾：#518 终态（已合并 `3ca944b3` / Run 1613）、#498 closed 未合并、PR #522 合并（`72638241` → v0.12.249 / 418，Run 1616 六腿全绿，独立复审 PASS WITH CONDITIONS）；待办重排为真机 UNTESTED / FG PENDING / M7 CONDITIONAL / 准入终裁归负责人 |
| 0.34 | 2027-01-01 | PR #501 CI 证据回填：后续项①改为真机验收（五作业全绿，run 53162811247）。 |
| 0.35 | 2027-01-02 | UI 线补登（透传态显示与功能页一致性，PR #520，LG-WP-001 / LG-UI-002）：§2 候选表新增后续行（CI 回填 / 真机验收 / P3 / LG-UI-002 未做项 / 契约迁移 / 独立审查）；「液态玻璃导航栏实验版后续」行就绪度改为 PR #501 已于 2027-01-01 合并（merge `7548eea3`），其余后续项保留。其余段落未改。 |
| 0.36 | 2027-01-02 | PR #520 CI 证据回填：后续项改为真机验收与未做项（五作业全绿，run 53180800422）。 |
