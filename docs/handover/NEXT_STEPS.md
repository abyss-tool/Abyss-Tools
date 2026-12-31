# NEXT_STEPS · 下一步任务

> 维护规则：随 CURRENT_STATE 同步更新；每项任务标注前置条件与是否需负责人决策。
> 基线：main `d006e199`（v0.12.194 / code 363；#438 `51ef7df9` → v0.12.193 + #439 `f81e951d` → v0.12.194；本批合并后顺延 v0.12.195）｜ 更新：2026-12-31（P11-B 多模式权限后端基础设施完成【DL-021：PR #438 代码批 + #439 门禁批 + 文档批】；停在 P11-C 门槛前）

## 1. 当前状态：**P11-B 多模式权限后端基础设施已完成（DL-021：操作目录 / 六轴矩阵 / 五层状态 / 四后端视图 / 权限中心只读总览 / 门禁第 38 步全量落地；零真实执行扩张；真机 UNTESTED）；停在 P11-C 门槛前——安全收口批编码授权另候负责人明示**

> P11-B 交付：实施记录 `docs/implementation/P11/P11-B_实施记录.md`；测试报告 `docs/qa/test-reports/2026-12-31_P11-B_多模式权限后端基础设施测试报告.md`（:core:privilege 336/336 + :app 77/77）；独立审查 `docs/reviews/PR/2026-12-31_P11-B独立审查报告.md`（PASS）；门禁 `tools/operation_catalog_gate.py`（local_gate 第 38 步）。

**P11-C 准入条件（准入规格 §2——待负责人编码授权明示）**：① P11-B 已合并（✅）；② **P11-C 编码授权明示**（含生产代码 + manifest 变更授权）；③ F-4 修复方案独立安全审查预约。范围 = F-1~F-6 安全收口（F-1 IconBlacklist 回滚校验 / F-2 PACKAGE_USAGE_STATS 声明 / F-3 遥测与场景直连迁移 nexusShellGateway / F-4 NexusStarter su 调用改经引擎授权点 / F-5 su 定位收敛 / F-6 SUI 探测语义修正 + queries 清理）——**红线：修复不扩权**。硬阻塞关系：F-3/F-4/F-5 关闭是 P11-D 的硬前置（登记表 §9 矩阵）。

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
| **P11 多模式权限后端** | **P11-A 已完成（DL-020 docs PR 入库）**：正式蓝图 = `docs/implementation/P11/P11_统一权限后端正式架构规格.md` + `P11_后端能力矩阵正式版.md` + `P11_分阶段编码准入规格.md`（批次重排：**P11-B** SPI 对齐·四后端视图·矩阵 → **P11-C 安全收口前置**（F-1~F-6，阻塞 D）→ **P11-D** 操作目录与引擎泛化 → **P11-E** 调度选择·回退 → **P11-F** 兼容矩阵·模拟器·收尾 → **P11-G** M7 独立审批）。**编码准入链 ① 规格合并 ✅；② 签批 / ③ P11-B 编码授权明示 / ④ 蓝图确认 —— 归负责人** | P11-A 入库（已满足）；**需负责人：P11-B 编码授权 + OPEN-1~5 裁定** | 规格就绪；**未授权编码** |
| **P11 OPEN 裁定项** | **登记表已入库**（`docs/implementation/P11/P11_未决决策登记表.md`）：OPEN-1 PR #391 取舍（四选项，推荐 C 拆分抢救；阻塞 P11-B UI 形态）；OPEN-2 M7 立项（机制/限制/验证方案齐备，推荐 P11-G 独立批）；OPEN-3 L1 资格门政策（三方案对比，推荐丙=机制分层+数据补齐；阻塞 P11-D 可达性）；OPEN-4 SUI 口径（**官方取证完成**：Sui 无管理器 App、`rikka.sui`=API 包名、检测唯一走 `Sui.init()`——推荐放弃包名探测，排 P11-C）；OPEN-5 高危 DPM 排除（四层分级+重准入条件） | 负责人决策（五项全保留决策权） | 已入库待裁决 |
| **P12～P15** | P12 统一调度（消费 P11 冻结契约：BackendSelector / BackendFailure / DispatchPolicy / 六轴判定）；P13 广泛适配（P13-D 多 API 模拟器矩阵可提前，不依赖 P11/P12）；P14 高级执行 → P15 产品集成 | P11 编码交付 | 规划就绪；未授权 |
| **P10 真机回填** | 真实厂商 / SoC / GPU 读数档案、真实 OTA 演进、root 设备权限环境观测、真实存储损坏（测试报告 §8） | 具备设备的维护者 | UNTESTED |
| **GPU 家族可信度** | P9 把 GPU 家族恒标 LOW，致 `gpuFamily` 约束的兼容档案恒不可判定（`DC-027` §8.1 已登记）；是否在 P9 / P13 提升可信度规则 | 负责人决策 | 未启动 |
| **P9 真机回填** | 按 `docs/implementation/P9/P9设备识别矩阵.md` 第 13–14 行在真实厂商设备 / root 设备上回填识别结果；Sui 包名口径（`rikka.sui` vs `io.github.vvb2060.sui`）留待 P11 | 具备设备的维护者 | UNTESTED |
| **N-ENG-002 扩面** | 其余 4 条关键链路仪器化用例（返回栈旋转恢复 / 插件安装确认页转发 / 玻璃底栏采样 / 桌面组件固定）+ FR-004 真机清单；基线设施已就绪，只需加用例 | 负责人决策 | 未启动 |

## 3. 接手须知（发布批 + P6 批交接要点）

- **P6 PR #417 内容**：`feat/p6-test-debt-clearance` 基于发布后 main `80c4f565`——14 个测试文件（93 例）、OnboardingNav.kt 纯函数提取（OnboardingScreen 接线 8 处、行为零改动）、`BackgroundRepository` open 化 + 构造注入 `filesDir`、`PackageCallerTrust` 移除未用 Context + **动态优先序修复（D-P6-1：`dynamic + static` → `static + dynamic`，Map.plus 右覆盖语义与「动态优先」注释相反——测试首跑抓出）**、`suggestionFor` private→internal、五模块 testImplementation、台账销记 + 销记记录。
- **本地复跑**：`bash tools/local_gate.sh --jvm`（Python 门禁面 37 步，无需 JDK）；JVM / androidTest 编译需 JDK 17 + Gradle 9.3.1 + SDK platform-37（沙箱 8GB / 2 核实测 2026-12-31：Gradle 守护进程 + 独立 Kotlin 守护进程叠加会被 OOM-kill，须 `-Pkotlin.compiler.execution.strategy=in-process --max-workers=1`；旧账号路径 `GRADLE_USER_HOME=/home/z/my-project/...` 已失效，默认 `~/.gradle`）。全仓 `gradle test` 以 CI `Build & Test` 为准。
- **仪器化测试（P8-F）**：`app/src/androidTest` + CI 作业 `Instrumented (emulator)`（每次 PR / push main / 手动触发）；本地无 KVM 只能编译与装配测试 APK，模拟器执行交给 CI；用例纪律与报告位置见 `INSTRUMENTED_TESTING.md`；新用例必须自己把首启状态归零（`ServiceRegistry.settings.onboardingCompleted`），`Application` 随 instrumentation 进程常驻。
- **P9 接手要点**：识别结果挂在 `DeviceProfile.identity`（`DeviceIdentity`，每字段 `FieldReading<T>`，不变量 `source == UNKNOWN ⇔ value == null`）；采集唯一入口仍是 `AndroidDeviceProbe.probe(shellAvailable)`，六条固定只读命令见 `app/.../device/DeviceShellCommands.kt`；`:core:device` 不得依赖 `:core:privilege`、不得引 Android；识别结果只作展示与诊断，放行唯一走 `PrivilegeSnapshot.allows()`。本地可跑 `:core:device:test`（165 例）与 `:feature:shizukukit:testDebugUnitTest`（33 例）；`:app` 编译以 CI 为准。
- **P10 接手要点**：设备档案 = 型号档案（`DeviceArchiveEntry`，稳定）+ 运行时观测（`DeviceObservation`，易变）两层，内核 `DeviceArchiveRegistry`（`:core:device` 纯 JVM），存储接口 `DeviceArchiveStore`，`:app` 文件实现 `DeviceArchiveAssembly`（`filesDir/device-archive/archive-v1.json`，原子写）；接线点 `DeviceRepository.deviceArchive`（探测成功后登记观测）；契约 `DC-028`；兼容档案 v2 契约 `DC-027` §8.1（档案链 `schemaDomain`，高水位按域隔离；v2 维度设备读数 < MEDIUM 即不可判定）。档案 / 识别结果**不参与放行**。
- **P11-0 接手要点**：三套权限体系并存（归墟取权链 `PrivilegeClient`→`NexusSnapshot.allows()` / Shell 通道 `ShellGateway`（Shizuku uid 2000 + su 内部通道）/ 权限后端 `BackendRegistry`（现役 ROOT_SU + 4 研究占位，**Shizuku/Dhizuku/DeviceAdmin/归墟 daemon 均未接入后端体系**）；设计蓝图 = P11-0 交付九份文档（四轨道扩展 / `BackendOperationSpec` 操作目录 / 六轴能力矩阵 / `BackendFailure` / `BackendSelector` + `DispatchPolicy` 回退决策表 / 十七红线）；两项产品级死锁（生产兼容档案空 → root 引擎操作恒 NO_PROFILE；`shellAvailable` 绑定未激活的归墟 daemon → 探测 shell 侧读数恒降级）；真实通道（ShizukuShellGateway / RootShellGateway / UserService）**零自动化验证**（P11-F UiAutomation 基线补齐）；本地复跑权限三模块 646/646（`:core:shell` 落 `testDebugUnitTest` 变体）。
- **运行时语义不变项**：P4/P5 全部能力已随 v0.12.171 发布（ROOT_SU 执行闭环 / 档案链四层读取 / G-11 会话=进程生命周期）；P6 零行为变更（除 D-P6-1 信任序修复——实害为零冲突场景的语义纠正）。
- **台账状态**：`tools/test_presence_registry.txt` 仅剩 `:vendor:backdrop` 常驻豁免 + 销记记录（第 35 步门禁对新增无测试模块继续 fail-closed）；`tools/file_size_whitelist.txt` 2 件维持登记（publish_release.py / AbyssRoot.kt，P7 批注延后理由；v0.13.0 红线）。

### （历史）P5 → 发布链（已完成）

#416 stacked → B 方案合并 #416 入 P4 分支（`685f8b99`，组合头 CI 4/4）→ #415 入 main（`3ced70f`）→ auto-release `52486385856` → **v0.12.171** → 发布后验收（889/889 + 37 步）→ P6 自动启动（任务书第 7 项）→ P6 完成（PR #417）。审计：`docs/reviews/release/2026-12-29_P4-P5合并与正式发布风险审计.md`。

## 4. 暂停点

**当前 Agent 状态：P11-A（规格修订与编码准入准备授权，DL-020）执行完毕，停在 P11-B 门槛前。** P1 → … → P9（v0.12.181～.184）→ P10（v0.12.186～.191，PR #431～#436）→ P11-0（本地审计设计批）→ **P11-A（2026-12-31，docs PR：P11-0 原始九份 + 正式七份 + N-RTB-001 0.6 / DC-027 0.6 / 索引 / 路线图 0.4 / DL-020 入库；零生产代码）**。**未决归负责人：P11-B~G 逐批编码授权（蓝图=`docs/implementation/P11/` 正式规格三件套；准入链 ① 完成②③④ 待走）；OPEN-1 PR #391（阻塞 P11-B UI 形态）；OPEN-2 M7（P11-G）；OPEN-3 L1 政策+最小签名档案（阻塞 P11-D）；OPEN-4 SUI 确认（P11-C 执行）；OPEN-5 维持排除确认；P8-C / P8-G；N-ENG-002 扩面；`Instrumented (emulator)` 必需与否；PAT 撤销轮换（**P11-0/P11-A 授权书均明文附入——立即撤销**）；P9 / P10 / P11 真机回填；GPU 家族可信度规则。**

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
