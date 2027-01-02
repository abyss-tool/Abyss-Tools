# CURRENT_STATE · 当前状态快照

> 维护规则：每个实质工作批次结束必须更新本文件（AGENT_RULES §3.1）；状态只写 GitHub 可核验事实。

> **液态玻璃导航栏光学重设计已合并 + 更多设置与新特性（2027-01-02，DL-033 / DL-034）**：① PR #527（LG-NAV-002 / LG-ACC-001）经独立只读审查修正（2 MAJOR + 4 MINOR）与 CI 全绿后按负责人「修复 PR 后合并」授权 squash 合并 `2dcfa855` → Auto Release **v0.12.264 / code 433**；真机未验收（实施记录 §7 十二项）。② 续指令落地 = PR #542（LG-NAV-003：实时预览卡 + 四项调优 + 标签模式 / 换页触感；设置组拆出 `LiquidNavSettings`）——**开启未合并，合并未授权**；同批 PR #540（输入框与单选切换）与「深度 UI 审查」各见记录。合并 #540 / #542 及后续 PR 须负责人另行明示（合并 = auto-release）。

> **anurjs 生态产品化（2027-01-02 晚，DL-032）**：投稿机器人已能直接开 PR（Issue #11 → PR #12 已验证）；第三批六个官方随包模块（充电常亮 / 显示密度 / 应用统计 / 通知测试 / 久坐提醒 / 公网 IP 查询；**PR #534 → `a4b74a4a` → v0.12.260 / code 429**；固定表 16 项，`AnurSamplesTest` +6）；语言预算 JavaScript 上限 2% → 5%（N-LANG-001 D-4）；「模块仓库」页签开发者入口（PR #535）；注册表 17 个条目（`Abyss-Modules` PR #20，重签 `a1e777b9`）。**真机 UNTESTED**（QA-010 §3 场景 17–22）。记录：`docs/implementation/FEAT-048/2027-01-02_anurjs生态产品化_第三批模块与开发者入口_实施记录.md`。

> **M7-PROD-GATE 生产准入剩余条件关闭（2027-01-02，DL-032）**：以 GitHub main `1fa720d5`（v0.12.250 / 419）为开工基线重新核实（#518 / #497 / #522 / #523 均 merged，DL-029 未重复立项）。① **FG-2 升级为实际构建产物级字节扫描**：`tools/cleanroom_bytescan.py`（+ `tools/cleanroom/runtime_classpath_dump.init.gradle` 导出 releaseRuntimeClasspath：221 模块构件 / 152 文件逐个 SHA-256 / 1,900 条边 / 61 项目模块）对 v0.12.250 release APK 逐类 / 逐条目归属——55,515 个 dex 类、1,232 个 zip 条目 **100% 归属**，GPL 家族 **0**、未分类 **0**、弱著佐权 **1**（Rhino MPL 2.0，待负责人裁决）、许可基线 0 漂移；变异验证（注入 GPL / 抽走 OkHttp / 抽走纯类 jar / 禁入前缀 / 基线负例）全部被杀——**技术判定 PASS，FG-2 闸门仍 PENDING**（签字归安全 + 发布）。② **FG-1 正式草稿**（两项待解释问题：内置净室实现、FEAT-037 运行时下载姊妹项目 APK 的通道；10 条产物级技术事实；供作者采纳的解释草案）——**PENDING**。③ **FG-4**：`THIRD_PARTY_NOTICES.md` 补齐 7 → 14 节（Archivo Black / Baloo 2 / vendored backdrop / Rhino / publicsuffix / Shizuku / Dhizuku / 运行时依赖总表），命名面产物级复核 0 上游品牌类，5 项法务待决登记——**PENDING**。④ **生产信任根与签名档案审批清单**：v0.12.250 证书指纹实测 = `PublisherSignatures.PINNED_SHA256`；`CompatTrustRoot.Unconfigured` 原样；**零信任根 / 私钥 / 发布链改动**。⑤ **真机**：QA-009 T-01～T-08 与 M7-T1～T-9 **全部 UNTESTED**；执行器 `tools/nexus_device_acceptance.py` 的 ADR-027 陈旧缺陷（`service check` 就绪探测、拉起形态）已修复（自测 33/33），QA-009 四处失实测试类名更正，QA-009 执行包补齐。⑥ **独立复审**：首轮 PASS WITH CONDITIONS（P1 ×3）→ 增量 **PASS**。⑦ **交付形态**：PR **#526**（工具 + 技术材料）→ 合并 `52f4bbc2`（v0.12.255 / 424）；PR **#530**（独立门禁 PR：`Cleanroom bytescan (FG-2)` 作业）→ 合并 `4aa2d892`（v0.12.258 / 427）；文档批 PR **#532**（本批）。**CI 首跑红灯与修正**：PR #530 首跑（run 53273804749）`Cleanroom bytescan (FG-2)` 红——字节归属 0 未归属，但 runner 上 152/152 模块查不到 Gradle 缓存里的 POM，许可证据退到内嵌 LICENSE，误报 152 条「许可漂移」+ 59 个未分类；根因是**许可证据定位依赖本机缓存布局**（不是许可变化）。修正：init script 向仓库逐模块取 POM（223 份，SHA-256 与路径校验，被拒不回退缓存并 FAIL）→ 复跑 PASS（run 53278179152、PR #530 @ `{m530['head']}` 11/11 success）。许可分类结果与全部数字未变。**独立复审**：共四轮（首轮 PASS WITH CONDITIONS → 增量 PASS → 许可证据修正 PASS WITH CONDITIONS → 增量 PASS WITH CONDITIONS 无阻断项，其 P3 建议已全部处置）。执行期间 main 一度因负责人并行线红灯（#528 测试名含 `.`；API 30 仪器化腿抖动），负责人 #531 修复后本阶段才合并；`Instrumented (API 30)` 腿在 main push 上反复失败于 `WirelessSelfConnectMatrixTest`「[UI] 无线调试应可关闭」而同样内容的 PR 合并引用通过——倾向抖动，待负责人侧处理（本阶段未改该测试）。**M7 生产准入整体仍 CONDITIONAL**；已暴露 PAT 的撤销再次登记为负责人确认事项（本次授权消息末尾再次明文附入）。档案：`docs/implementation/M7/M7-PROD-GATE/`；复审原文 `docs/reviews/M7-PROD-GATE/`。

> **anurjs 生态落地（全程在 GitHub 上）+ 第二批官方随包模块（2027-01-02，DL-031）**：① 插件中心目录页已部署 Pages（`Abyss-Plugins` PR #14，https://abyss-tool.github.io/Abyss-Plugins/）；② 模块仓库作者侧基础设施——目录页升级 / 教程 / 宿主 API 速查 / 投稿 Issue 表单 + 机器人 / 可复用作者发布工作流 / 模板仓库 `abyss-tool/anur-module-template`（`Abyss-Modules` PR #2 / #3 / #5 / #6 / #7）；机器人以「推送分支 + 对比链接」模式运行（仓库未开放 Actions 开 PR，开关无 API，待负责人决定），端到端已验证（Issue #4 → PR #8 → 自动关闭）；③ 第二批四个全 L0 随包自选模块（提示音与震动试听 / 猜数字 / 开发者状态速查 1.0.1、应用版本速查 1.0.0；PR #528 → `d6147057` → v0.12.252 **合并时单测为红（流程失误，只看了 check-runs）**，修正 PR #531 → `a97045ce` → **v0.12.253 / code 422**，CI 十作业全绿；固定表 10 项，`AnurSamplesTest` +4）；④ 注册表 11 个条目（`Abyss-Modules` PR #9 / #10，重签 `b8b1c8a8`，主分支门禁绿，作废的三个 v1.0.0 Release 已删）；⑤ 组织主页 https://abyss-tool.github.io/ + profile README + 模块仓库 Discussions。**第二批模块与投稿链路真机 UNTESTED**（QA-010 §3 场景 13–16）。插件侧如实：活跃插件仓库即索引里的 4 个（其余 13 个已归档），应用构建器 0.6.0 / 病毒拦截 0.2.0 尚无对应 APK。记录：`docs/implementation/FEAT-048/2027-01-02_anurjs生态落地与第二批官方模块_实施记录.md`。

> **内置特权 · 应用内无线调试自连全链 + Binder 交接（2027-01-02，ADR-027 / DL-029，PR #518 已合并）**：① 应用内「配对 → 连接 → 启动归墟 → Binder 就绪（uid=2000）→ 经常驻服务执行 → 停用」已在 Android 11 / 12 / 13 / 14 / 15 / 16 模拟器矩阵（CI 六腿）全链通过——PR #518（负责人分支 `feat/wireless-self-connect-matrix`，最终 head `8743f88d`，Run 1613 = `53191760239` 十作业全绿，六腿 XML：五腿 8/8、API 34 全套件 52）**已合并**：merge commit `3ca944b3`（2027-01-01T20:18:40Z，merged_by `abysssnare`）→ v0.12.248 / 417；连接通道对真实 adbd 的三处修正——包头 magic（`command ^ 0xffffffff`）、客户端回 STLS、shell v2 长度字段。旧的 PR #498 已关闭**未合并**。② 常驻服务**不再挂 ServiceManager**（SELinux 实证拒绝 shell 域 `addService`）：经 `getContentProviderExternal` 取宿主 `NexusBinderProvider`，`call("sendBinder")` + `Bundle` 交接，宿主校验调用方 uid 与自报身份；单实例文件锁 + 重发请求。③ 设备端启动脚本由顶层 shell 直接派生后台作业（禁止 `( … ) >/dev/null &` 子壳等待形态——mksh 另存的描述符会让 adb shell 会话挂到超时）；电脑路线 `adb shell` 命令包住同一份脚本。④ 停用：daemon 先回复 Binder 事务再退出；宿主侧 Binder 随之死亡即按已停用处理。⑤ **合并后协议安全收尾（DL-029 收尾，PR #522 已合并 `72638241` → v0.12.249 / 418）**：#518 入库代码的 `AdbConnection.readPacket()` 此前不读 `amessage.magic`、负载上限为 2 MiB、服务端 STLS 只查 command、假设备只查 command——已按 AOSP（Android 11 ↔ mainline 逐字同构）最小修复：magic 校验、上限 = adb.h `MAX_PAYLOAD`（1 MiB，分配前拦截）、STLS 全字段核对（command / arg0 下限 / arg1 = 0 / 空负载 / data_check = 0）、前奏精确读、假设备逐字段判据；JVM 负例 `WirelessAdbTest` 24 例（含 8 例新增）+ androidTest 9 例（含 2 例新增）；变异验证逐项必红；独立复审 PASS WITH CONDITIONS（P0/P1/P2 零项，P3 七项全部收口）；六版本矩阵以新代码重跑全绿（Run 1616 = `53256168072`）。⑥ 已知局限：CI 模拟器镜像的 adbd 不强制认证，「未配对必须被拒」待真机验证；模拟器通过 ≠ 真机通过（`QA-009` 真机项恒 UNTESTED）；M7 生产准入仍 CONDITIONAL（FG-1/2/4 PENDING）。详见 `docs/内置特权_实施进度.md` §2.13、`ADR-027`、`docs/reviews/PR/2027-01-02_DL-029合并后协议安全收尾报告.md`。

> **anurjs 模块仓库页签完善 + 随包自选官方模块（2027-01-02，DL-030）**：① 「模块仓库」页签补齐商店能力——条目详情弹层
> （说明全文 / 每项能力人话解释与风险 / 作者 / 来源 / 包体 / 日期 / 所需宿主版本）、搜索（名称 / 简介 / id / 作者 / 分类中文名 /
> 能力标签与人话说明）与分类下拉、两个及以上可更新项时「全部更新」（逐个安装并汇报未完成原因）、L1 同意按队列逐个弹；
> ② 宿主侧新增**包内清单 ↔ 条目比对**（`AnurRegistryPolicy.packageMismatch`：id / 版本 / 作者公钥逐字相等、能力不少报，
> 下载与随包两条路径同一道关）；③ 内置模块从仓库重装直接读 APK 资产（字节数 + SHA-256 须与登记一致，免网络）；
> ④ 四个随包自选官方模块 v1.0.0（音量预设 `media.volume` / 临时不息屏 `settings.system.write` / 连通性检测 `net.fetch` /
> 电量伪装 `device.battery`）——固定表 6 项、`OPT_IN_IDS` 首启不自动装、装过才按升级规则升级；⑤ 模块仓库
> `Abyss-Modules` 登记四个新模块（`abyss-tool/Abyss-Modules` PR #1（合并 `baf6dea9`，重签 `c76c291d`；Registry CI / Publish Official / Pages 全绿，6 个 Release 已发布））并修正门禁自测的签名语义（PR 阶段告警）。**PR #519**（五项检查全绿 →
> 合并 `cd5719dc`（bump `55d04103`） → **v0.12.246 / code 415**）；合并前独立只读审查抓出两项确认问题（下载失败卡住安装按钮 / 既有断言错位）已修。
> 红线自检：包格式与安装链零改动、未新增信任根 / 私钥、未触碰并行线开放 PR。**「模块仓库」页签与四个新模块真机 UNTESTED**
> （QA-010 §3 场景 9–12）。记录：`docs/implementation/FEAT-048/2027-01-02_模块仓库页签完善与随包自选模块_实施记录.md`。
> **anurjs 模块仓库在线接入 + main 编译修复（2027-01-01）**：① main 自 `6a9fa69a` 起编译失败（`ThemeBarGlyphs.kt` / `ThemeBottomBars.kt`
> 各有一份同签名 `NavGlyph`）——**PR #500**（五项检查全绿 → 合并 `0ea881e3`）后 main CI 与 Auto Release 转绿；② 新建官方模块仓库
> **`abyss-tool/Abyss-Modules`**（anur-registry-v1 签名索引，对标 MCP 官方 registry + servers；Registry CI / Publish Official 全绿，
> 两个官方内置模块 Release 已发布）；③ 跨仓签名工作流 `Sign Anur Registry`（**PR #507** → `09c99b15`，首次签名 run `53155556298`）；
> ④ 宿主接入（索引解析 + 运行时白名单 + 「模块仓库」页签 + 下载校验；**PR #509** → `63f1d1a3`，五项检查全绿，新增单测 13 条）；
> ⑤ 死代码清理残留（**PR #510** → `a4c743d7`，#394 关闭；#493 复核已修关闭）。红线自检：`.anur` 包格式与安装链零改动；
> 索引验签沿用 N-SEC-001 同一把官方钥，未新增信任根、未写入任何私钥；`AbyssChannels.kt` 的 A1 冻结夹具随新增常量更新
> （Apex Agent 相关行零改动）。**「模块仓库」页签真机 UNTESTED**；Abyss-Modules 未配置自有 `RELEASE_SIGNING_KEY`（重签经跨仓入口）。
> 记录：`docs/implementation/FEAT-048/2027-01-01_anurjs模块仓库_实施记录.md`。
> **「M7 后端合并后安全核查与生产准入验收」终态（2027-01-01，DL-028）**：对负责人 DL-026 / PR #391 合入 main 的
> `adb-wireless-local` 真实后端完成 C1～C5 验证与生产准入判定。**准入结论 CONDITIONAL（终裁归负责人）**：
> **C1 密码学独立审查 PASS**（双独立审查上下文 + AOSP/BoringSSL 钉版本比对 + RFC 向量算术锚定 + 跨实现向量互证；
> 发现并修复 **P0：SPAKE2 密码标量误取 SHA-512 摘要前 32 字节**——修复前应用内配对对任何真机 adbd 必然失败，
> 既有测试向量由同一误读的参考实现生成；向量按 BoringSSL 语义重钉）+ **P3 两项**（TLS CertificateVerify 三态静默放行
> 收 fail-closed；密钥落盘权限窗口消除）——PR #491（五作业 CI 全绿 → 合并 `a5b42a11` → **v0.12.231 / 400**）；
> **C2 协议逐文件核查 PASS**（AOSP 参照源钉 `mirror/platform_packages_modules_adb@1cf2f017` + BoringSSL `698c3e89`；
> 配对协议 11→main **字节级稳定性源码级证实**（pairing_connection.cpp 全史仅 2 提交、2020-03 后零改动）；
> 服务端防爆破 = `kMaxPairingAttempts=20` + 并发 10 ——M7-D 的 UNKNOWN 就此清零）；
> **C3 版本与厂商矩阵 PARTIAL**（协议稳定性源码级证实 + Android 11/16 官方口径 + 厂商社区证据分级；
> **Android 11–16 模拟器矩阵未建**（CI 证据仅 API 34）、真机恒 UNTESTED——登记为残留条件）；
> **C4 能力位裁决 PASS**（adb-wireless 恒 ADB_SHELL ≠ Root；无线通道命令面 = `id` + app_process 两条固定命令；
> 无线路线原误带 `adb shell` 前缀致设备端无法拉起归墟——P1 已修，`NexusStarterWirelessCommandTest` 钉死；
> 能力位维持「置空」既成方案）；**C5 配对与授权 UX 规格 PASS 含残留**（四段流程 + 状态机 + 三级撤销；
> 本轮补齐**撤销配对闭环**（断开删钥重配对）与配对事件 DiagnosticsLog；AndroidKeyStore 存储迁移未立项——登记残留）。
> 真机台账新增 M7-T1～T-8（**恒 UNTESTED**，C6 非阻断）；FG-1～FG-5 逐项核验（FG-5 净室台账已登记 M7 协议栈条目；
> FG-1 书面解释 / FG-2 全量字节扫描产物 / FG-4 notice 过审归负责人+法务——**不冒充法律审查，如实 PENDING**）。
> 红线自检：白名单零扩大（两处修复均为**收窄/纠错**）；`allows()` / `PrivilegeClient` / `HostGrantGate` / SPI 零改动；
> 无生产信任根 / 私钥 / 签名档案；未触碰负责人并行线开放 PR（#486～#490 及其后续）。核查报告全部入库
> `docs/implementation/M7/M7_合并后核查_*`；正式报告 `docs/reviews/PR/2027-01-01_M7合并后核查与生产准入正式报告.md`。
> **「P11-F 后续遗留收尾 + M7 准备」终态（2027-01-01，DL-027 执行完毕）**：负责人《Abyss Tools · 下一阶段执行授权》四工作包全部交付——① **工作包一（P11-F 遗留可靠性）**：F-POST-01 审计轮转失败可见化（OPEN-6 裁决 C+B 口径：POSIX rename 原子替换去「先删后改名」丢档窗口 + `AuditRotationState` 状态与回调 + DiagnosticsLog / 权限中心总览呈现 + 自动安全重试；失败不伪装、零删除、不阻断执行——A 方案升格保留负责人）+ F-POST-02 早退审计行补结构化 failureKind（OPEN-7 裁决 A 口径：`failureClassOf` 单源，与执行前复核同轴同类；解析段 / Busy / 无候选全覆盖；`AuditUnavailable` 如实豁免）+ F-POST-03 钉选动作 Mutex 串行化（OPEN-8 裁决 A 口径：写入 / 核实 / 提示 / 刷新整段；对「只去互斥」变异确定性红）+ F-POST-04 多后端总览与 Track B 研究分区 UI 断言（`BackendPanelUiTest` 12→16：无执行能力不得宣称可用钉死）。② **工作包二（顺延项）**：`ShellIdentityBaselineTest` 7 例（shell 身份 uid=2000 + Shizuku 工具箱命令面 READ 基线 + 生产解析器 + 注入拒绝；身份语义如实：shell 身份 ≠ Shizuku 通道）+ `DeviceOwnerPathTest` 1 例（AOSP `dpm set-device-owner` 可行性 + DO 检测链；真机守卫）+ 矩阵文档终版（三段同源生成链：运行时 ↔ `backend-matrix-source.json` 夹具 ↔ 文档生成区；§0.5 生成区 + §7 A/B/U/E 四层分层）+ `P11_整体验收报告.md`（验收口径重建声明 + 架构规格九项 / 死锁 D1·D2 全表 / 准入红线 / P11-0 对账全 PASS）。③ **工作包三（M7 准入研究，四件套）**：`M7_准入_技术研究报告.md`（M7-A：官方机制 + AOSP 配对协议实证 TLS+SPAKE2+AES-128-GCM；UNKNOWN 如实标注）/ `M7_准入_能力与适配矩阵.md`（M7-B/D：四通道 × 十二维度不编造；厂商八行矩阵——华为 4.2 无按钮与 NEXT=hdc 为确认级事实；验证设计 = CI 矩阵 + 真机台账 T1~T6 + 学术补检）/ `M7_准入_架构适配评估.md`（M7-C：12 问逐答——零核心架构变更，唯一接口开放点 = 能力位表达，推荐置空方案）/ `M7_准入_安全结论.md`（M7-E：**CONDITIONAL**——C1 密码学审查 / C2 协议要素 / C3 版本矩阵 / C4 能力位 / C5 授权 UX 五项前置；七条红线核查通过）。④ **工作包四**：《完整型研发路线图》v1.0（`docs/project/完整型研发路线图.md`：五能力域 × 批次 + 裁决登记 + 执行顺序；取代 P8-P15 路线图的 P12–P15 规划；P11-G 编号裁定 = M7 实施批含义不变）。合并链：#479（core，`0e12c96a` → v0.12.223/392）→ #480（app/feature，`f0b388a1` → v0.12.224/393）→ #481（androidTest 基线，审查 Clear to merge）→ #483（矩阵终版）→ 文档批（四件套 + 路线图 + 验收 + 登记表 OPEN-6/7/8 裁决落库 + DL-027 + 本文件与 NEXT_STEPS）。测试终态：`:core:privilege` **536**（+6）、控制器 JVM 切片 **19**（+3）、androidTest **37**（25→37，CI 模拟器全绿）。每个代码 PR 独立审查（Clear to merge；审查抓出并修正：无效变异手法 / 并发用例区分度缺陷 / fixture 口径失实）；CI 5/5 绿后合并；本地 38 步门禁 EXIT=0。红线自检：`allows()` 消费点零新增；SPI / 引擎 / 目录 / 矩阵零改动；M7 零编码（占位恒零可执行）；无生产信任根 / 私钥 / 新执行通道；发布策略 / Secrets / 门禁标准零改动；7 个既有开放 PR 未触碰。**真机 UNTESTED；M7 实施未授权（P11-G 立项须按 C1–C5 条件验收后另行授权）；按新路线图无批次自动启动。** 报告：`docs/reviews/PR/2027-01-01_P11后续收尾与M7准入正式报告.md`。
> **P11-F 终态（2027-01-01，DL-025 执行完毕）**：授权书《Abyss Tools · P11-F 权限调度可靠性与自动化验证阶段》全部交付——① 开工即发现并修复**门禁日期定时炸弹**（`tools/publish/self_test.py` 归档键写死 `2026Q4`，2027-01-01 起任何 PR 的 Validate Manifests 必红；独立 PR **#474 `3bdb8fca`** → v0.12.218 / 387，强度不降反增）；② **P11-E 遗留五项全部关闭**：F-01 控制器层测试（`suProbe` 注入口 + `PrivilegeCenterControllerPinTest` 16 例 JVM）/ F-02 全局键损坏恢复（`restoreDefault`：清按操作键 + **仅当全局键损坏时**清全局键；控制器核实后才提示成功；根因 = 旧「恢复默认」只清按操作键且假成功）/ F-03 权限中心 UI 测试（`BackendPanelUiTest` 12 + `PrivilegeCenterEmulatorTest` 5，CI 模拟器）/ F-04 审计持久化（集成 7 + 日志 14；顺带修复**残行吞噬下一条 STARTED** 的崩溃一致性缺陷，先封口后轮转）/ F-05 文案测试整改（回退结构化端到端、`AUDIT_NOT_DURABLE_NOTE` 单源、覆盖测试以核心 sealed 层级为事实源）；③ **真机验证台账**建立（`docs/qa/test-plans/权限调度真机验证台账.md`：14 项，设备登记表为空，真机行**全部 UNTESTED**）。合并链：批 1 **#475 `f9a5d702`**（`:core:privilege`，v0.12.219 / 388）→ 批 2 **#476 `959c8a22`**（`:app` 控制器，v0.12.220 / 389）→ 批 3 **#477 `afc86b6c`**（核心 → 宿主 → feature + UI 测试，v0.12.221 / 390）→ 文档批（本批）。每个 PR 独立只读审查（#474 四轮 / #475 两轮 / #476 三轮 / #477 四轮；批 2 / 批 3 首轮均 Needs fixes——审查者找出本地无法编译 `:app` / androidTest 时静态自检漏掉的真实问题，全部修复 + 补回归 + 再审查后合并）+ CI 5/5 绿 + main CI / Auto Release success。测试终态：`:core:privilege` **530**（+22）、`:feature:shizukukit` **51**（+1）、`:app` JVM **115**（+26）、androidTest **25**（+17，CI 模拟器 25 / 25，0 失败 0 跳过）。本地测试能力：执行沙箱内用**临时 kotlinc 切片脚本**真跑了控制器层 JVM 测试（脚本**未入库**，后续批次须自行重建；`:app` 整体编译仍 OOM，以 CI 为准）。红线自检：授权书第五阶段 13 条全部未触碰；未实现生产信任根 / 私钥 / 签名档案 / 新真实后端；发布策略 / Secrets / 门禁标准零改动；7 个开放 PR 未触碰。**真机 UNTESTED；P11-G / P12 / P13 未启动。** 报告：`docs/implementation/P11/P11-F_实施报告.md` / `P11-F_测试报告.md` / `P11-F_独立审查报告.md` / `P11-F_最终验收报告.md`。
> **⚠ 合并后状态注记（2027-01-01，随 DL-027 文档批补充）**：本快照与本批全部文档描述的是 **PR #391 合并前**的仓库状态。在本轮执行收尾期间（07:57 UTC），负责人另行指令并合并了 **PR #391**（merge `0094bdeb` → **v0.12.227 / 396**，bump `e27290ab`；负责人侧登记为 **DL-026「内置特权替代 Shizuku 与归墟授权闭环实施」**）——含 `adb-wireless-local` 由占位转为**真实后端**（OPEN-2 据此实施）、归墟 daemon 授权闭环、统一特权通道，共 140 文件。**该合并属负责人决策与另一执行线（非本 Agent 批次；本批未触碰）**；其对后端格局、矩阵生成区与 `:core:privilege` 测试计数（536 为合并前口径）的影响**不在本批核对范围内**——合并后对账与验证（矩阵再生成、`AdbWirelessBackend` / 授权闭环安全审查、M7 准入 C1~C5 条件对已落地后端的核对、真机验收 T-01~T-08 与法务闸门 FG-1~FG-5——后三项与负责人 DL-026 自述的未完成清单一致）须另行授权，候选登记见 NEXT_STEPS §2 与《完整型研发路线图》。
> 快照时间：2027-01-01（**「P11-F 后续遗留收尾 + M7 准备」执行完毕（DL-027）→ 停在 M7 实施条件与下一阶段授权门槛前；本文件随本轮文档批入库**）｜ 快照人：执行 Agent ｜ 授权：负责人《Abyss Tools · 下一阶段执行授权》（2027-01-01，DL-027）——P11-F 遗留可靠性修复（F-POST-01~04 授权口径已定）+ 顺延项执行 + M7 准入研究（仅研究不实施）+ 完整型研发路线图；范围内自主编码 / 测试 / 审查 / PR / 合并；**不含 M7 生产实施、未授权批次、生产信任根 / 私钥 / 签名档案、发布策略 / Secrets / 门禁标准**
> **前快照（P11-F 完成态）**：2027-01-01（**P11-F 执行完毕（DL-025）→ 停在 P11-G 门槛前；本文件随 P11-F 文档批入库**）｜ 授权：负责人《Abyss Tools · P11-F 权限调度可靠性与自动化验证阶段》（2027-01-01，DL-025）——授权修复 P11-E 遗留（F-01～F-05）、补控制器 / UI / 审计自动化测试、建立真机验证台账、编写与更新测试 / 验收 / 交接文档；范围内自主编码 / 修复 / 测试 / 独立审查 / PR / 合并 / 正常 Auto Release；**不含 P11-G / P12 / P13、生产信任根 / 私钥 / 签名档案 / 新真实执行后端 / 权限判定架构 / 发布策略 / Secrets / 门禁标准**
> **前快照（P11-E 完成态）**：2027-01-01（P11-E 执行完毕（DL-024）→ 停在 P11-F 门槛前；本文件随 P11-E 文档批入库）｜ 授权：负责人《Abyss Tools · P11-D 收尾核查 → P11-E 自动启动授权》（2027-01-01，DL-024）——P11-D 遗留问题全部解决且独立审查 / 测试门禁 / CI 均通过后自动启动 P11-E；P11-E 范围内自主编码 / 修复 / 测试 / 独立审查 / PR / 合并 / 正常 Auto Release；**不含 P11-F / P11-G / P12 / P13；生产签名信任根 / 私钥 / 正式档案仍待负责人批准**
> **P11-E 终态（2027-01-01，DL-024 第二阶段执行完毕）**：路线图既定四项全部交付——**钉选管理**（`DispatchChoice` / `DispatchPreferenceStore` + `resolveStrict`：本地持久化、不进档案不上传；记录损坏即**不执行**并提示重新设置，不静默改用次选；权限中心「通道钉选（按操作）」）、**回退可见性**（「调度结果」卡：本次由 X 通道执行 / 自动回退自 Y 及人话原因 / 是否发出 / 副作用 / 可否重试 / 淘汰原因；「近期调度记录」）、**审计不可丢**（`JsonlDispatchAuditJournal` 追加写 + fsync；进入引擎前耐久门，写失败 → `AuditUnavailable` 拒绝执行；自动回退 / 重试先落审计；终态审计失败保留结论并标注）、**Partial / UnknownState 如实可见**。合并链：批 1 **#471 `40d9d7d5`**（`:core:privilege` 纯 JVM，v0.12.215 / 384）→ 批 2 **#472 `4ae80ad8`**（`:app` 接线 + `feature:shizukukit` UI，v0.12.216 / 385）→ 文档批（本批）。每个 PR 独立只读审查（#471 两轮 / #472 三轮，BLOCKER 3 均为本地无法编译 `:app` 导致、合并前全部消除）+ CI 5/5 绿 + main CI / Auto Release success。测试：`:core:privilege` **508 / 508**（+35）、`:feature:shizukukit` **50 / 50**（+10）、`:app` JVM 89（+5，仅 CI）。红线自检：`allows()` 消费点 13 处零新增；SPI 八方法 / 引擎 16 相位 / 目录 / 矩阵零改动；I-12 feature 零核心引用；偏好只决定 `DispatchMode`；未新增任何真实执行能力；Auto Release 策略 / Secrets / 门禁脚本零改动。**真机 UNTESTED；控制器层行为无自动化测试（登记）；P11-F / G / P12 / P13 未启动。** 报告：`docs/implementation/P11/P11-E_实施报告.md` / `P11-E_测试报告.md` / `P11-E_独立审查报告.md`。
> **P11-D 收尾核查（2027-01-01，DL-024 执行第一步完毕）**：GitHub 基线核实零漂移（main `1cfd1b9a` / v0.12.212 / 381）→ #458 合并后 main CI 红灯根因查明 = **测试替身线程安全缺陷**（`SignedHttpTransportFastTest` 的请求记录器为普通 `ArrayList`，被 `getSignedBatch` 的两个 IO 线程并发写入丢更新 → `expected:<4> but was:<3>`；非生产代码、非基础设施；历史扫描全部 CI run 证实同一缺陷此前已出现 4 次）→ PR #469 修复 + 回归钉（merge `2b85362c` → **v0.12.213 / 382**；独立审查 PASS；合并后 main CI run 53040703091 全绿）→ 文档事实错误修正（测试计数 3 处 / 更名用例引用 1 处 / 红灯根因描述 1 处；文档批 #470 merge `7b563583` → v0.12.214 / 383）→ **P11-D 最终核查通过，P11-E 自动启动**。报告：`docs/implementation/P11/P11-D_收尾核查报告.md`。
> **P11-D 终态（2027-01-01，DL-023 执行完毕）**：负责人《P11-D 统一权限调度与后端选择系统完整研发授权书》全部交付——OPEN-3 **正式裁决 = 方案丙（机制分层 + 最小签名兼容档案），EXEMPT 豁免被否决**（`ArchiveGate` 仅 `REQUIRED` / `N_A`，Root 轨恒全额资格门）；F-4 四项 NOTE **CLOSED**；最小签名兼容档案机制（**生产信任根 `Unconfigured`——验证器未激活，正式信任根 / 密钥 / 档案待负责人批准**）；后端选择器 + 回退决策表（纯函数、零放行面）；统一权限调度器 + 15 态统一结果 + 审计 + `:app` 接线（identity-probe / nexus-daemon-start 钉选 root-su；引擎 16 相位仍是唯一执行入口）。合并链 #451 `88fd54e2` → #455 `3a9913bd` → #456 `475e613c` → #457 `be11532b` → #458 `274534c3` → 文档批（分支 docs/p11d-06-reports）；代码批终态 v0.12.211 / code 380。红线自检：`allows()` 消费点零新增；L1 / G-7 / SPI 八方法零改动；OCB 生产实现仍 0；未新增任何真实执行能力与 Root 写入；Auto Release 策略 / Secrets / 门禁零改动。测试：`:core:privilege` 473 / `:core:device` 278 / `:core:common` 568（本地 JVM）；每个 PR CI 5/5 绿 + 独立代码 / 安全审查。**真机 UNTESTED；P11-E / F / G / P12 / P13 未启动。**
> **P11-C 终态（2026-12-31，DL-022 执行完毕）**：基线核实（授权书历史基线 v0.12.195/364 已过时——实查开工时 main `757f2610` / v0.12.196 / 365，其间维护者合并 #441/#442/#443；执行中 main 续进至 `f1cdb810` / v0.12.199 / 368，全部 PR rebase 后提交）。**F-1～F-6 全部实际修复并 CLOSED**：#445（F-1 statusbar 二阶注入，含写入路径同类入口，merged `2b797e14` → **v0.12.200/369**）→ #446（F-2 声明 + F-6 Sui 语义三消费面 + facet 路径测试，merged `743332d8` → **v0.12.201/370**，内容含 #447）→ #447（F-5 SuLocator 收敛 + F-3 门面迁移，merged `67916826`；其 Auto Release run 因与 #446 发布流竞态 AppInfo bump 冲突失败——结构性竞态非内容缺陷，内容已随 v0.12.201 完整发布，重跑一次同因失败后如实登记不再重试）→ #448（**F-4 NexusStarter 旁路 su 销除 + nexus-daemon-start 引擎授权点接入**，merged `3cd40c72` → **v0.12.202/371**；两轮独立安全审查：方案轮 BLOCKED（EXEMPT 属 L1 政策变更——改走 REQUIRED 全额资格门）→ 代码轮 PASS with conditions 全清偿）→ #449（门禁批：nexus_invariant_gate **I-13** su 执行面单落点 + PATH 枚举唯一实现静态断言）。L1/PreFlight/allows() 13 处/SPI 八方法/16 相位/OCB 空表零改动（门禁 P1-P6 绿）；本地三核心模块 737/737 + 38 步门禁 + 每 PR head CI 5/5；真机 UNTESTED（台账六项）。**停在 P11-D 门槛前（F-3/F-4/F-5 硬前置已满足；P11-D 编码授权另候明示 + OPEN-3 裁决）。**
> 前终态（2026-12-31，P11-B 多模式权限后端基础设施完成，DL-021——快照头段保留于本节下方原文）
> **P11-B 终态（2026-12-31，DL-021 执行完毕）**：代码批 PR #438 合并 `51ef7df9` → **v0.12.193 / code 362**（CI 5/5 绿，head `77cc8e44`）；门禁批 PR #439（`tools/operation_catalog_gate.py` 第 38 步：SPI 八方法冻结 / allows 消费点冻结（13 处代码调用点基线）/ 目录零拼串 / 执行面冻结（P11-B 空表）/ daemon 解耦锚点 / 双源一致 + local_gate 37→38 重编号 + appearance A10 锚点随动）；文档批（本批）= 实施记录 / 测试报告（:core:privilege **336/336** + :app **77/77**）/ 独立审查报告（PASS：2 MAJOR 修复合并前钉死——探测在途诚实性 + 断言缓存复活窗口）/ DL-021 登记。**零真实执行扩张**：OperationCapableBackend 生产实现=0；无新命令；无授权动作发起；daemon 零激活；allows() 与资格门零变化。真机 UNTESTED。**停在 P11-C 门槛前。**
> 前终态（2026-12-31，P11-A 规格修订与编码准入准备完成，DL-020）
> **P11-A 终态（2026-12-31，DL-020 执行完毕）**：P11-0 九份原始审计 + P11-A 七份正式材料入库 `docs/implementation/P11/`；N-RTB-001 0.6（四轨道 + FR-019~024）+ DC-027 0.6（adapterId 命名空间六值）+ SPEC-INDEX + 路线图 0.4（16 相位更正 + 批次重排：安全收口前置）+ DL-020 登记；F-1~F-8 安全登记表（处理阶段强制矩阵：F-4/F-5/F-3 前置 P11-D）与 OPEN-1~5 决策登记表（五项全保留负责人决策权，OPEN-4 已完成官方取证：Sui 无管理器 App、`rikka.sui` 为 API 包名、检测唯一走 `Sui.init()`）入库；两项产品死锁解决方案与验收条件（D1-1~5 / D2-1~5）入库；P11 分阶段编码准入规格（P11-A~G 七要素/批）入库。**P11-B 起每批编码须负责人授权明示——停在 P11-B 门槛前。**
> **前终态（2026-12-31，P11-0 本地批）**：GitHub 基线核实零漂移（main `83b02f64` / v0.12.191 / 360）；三套体系 × 六类状态审计 + 646/646 本地 JVM 复跑；F-1~F-8 / OPEN-1~5 首次登记（本地交付，本批入库）。
> **前终态（2026-12-31，DL-019 执行完毕）**：P10 设备档案体系全部合并发布——PR #431 `2b2c1ea2`（v0.12.186）→ #432 `ea65ef7a`（v0.12.187）→ #433 `9fb56384`（v0.12.188）→ #434 `a7b5e396` → #435 → 收尾批 #436 `33318920` → v0.12.191；验收报告 `docs/reviews/PR/2026-12-31_P10完整研发与验收报告.md`；真机档案 UNTESTED。

## 1. 仓库与版本基线

| 项 | 值 |
|---|---|
| 主仓 main SHA | **M7-PROD-GATE 收口实查（2027-01-02）：`12b14878`（v0.12.258 / 427；本阶段 PR #526 合并 `52f4bbc2` → v0.12.255 / 424、PR #530 合并 `4aa2d892` → v0.12.258 / 427，其间负责人并行线 #531 / #529 / #533 各自合并递增）**；开工基线 `1fa720d5`（v0.12.250 / 419）；红灯期间快照 `dca91d7c`（v0.12.252 / 421）｜前一基线 **`ad81dac1469efc38090753f69a2409f70a864834`**（PR #522 合并 `72638241` → bump `ad81dac1`；DL-029 收尾，2027-01-02 API 实查）｜前一基线 `83f52fc6`（#518 合并 `3ca944b3` → bump，v0.12.248 / 417）｜更早：**见发布批 bump**（P11-F：#474 `3bdb8fca` → bump `9e65f18d`（v0.12.218）→ #475 `f9a5d702` → bump `282fd8d0`（v0.12.219）→ #476 `959c8a22` → bump `494e1be0`（v0.12.220）→ #477 `afc86b6c` → bump `50524a43`（v0.12.221）→ P11-F 文档批随后一 bump——终值以 API 实查为准；P11-E 文档批 → bump `8982fd3f`（v0.12.217 / 386）；P11-E：#471 `40d9d7d5` → bump `aa9a0b06` → #472 `4ae80ad8` → bump `2723fb6a` → P11-E 文档批随后一 bump；P11-D 收尾：#469 `2b85362c` → bump `69f8d73c` → 收尾文档批 #470 `7b563583` → bump `40acc329`；P11-D 后：#451→#458 各一 bump + 维护者交错；P11-D 合并链 #451 `88fd54e2` → #455 `3a9913bd` → #456 `475e613c` → #457 `be11532b` → #458 `274534c3` → 文档批）；P11-C 后：#445→#449 各一 bump——以 API 实查为准；P11-C 合并链：#445 `2b797e14` → #446 `743332d8` → #447 `67916826` → #448 `3cd40c72` → #449（门禁批，I-13）→ 文档批（本批）；P11-B 合并链：#438 `51ef7df9` + #439 `f81e951d`；P10 合并链：#431 `2b2c1ea2` → #432 `ea65ef7a` → #433 `9fb56384` → #434 `a7b5e396` → #435 `e9d27dbe` → #436 `33318920`（DL-019 执行批，API 逐个实查 merged=true）；P9 合并链：#426 `713b591c` → #427 `9e0be025` → #428 `c03f6799` → #429 `7192c136`；P8 合并链：#420～#425 见 `docs/reviews/PR/2026-12-31_P8阶段正式收尾报告.md` |
| 当前版本 | **v0.12.249 / versionCode 418**（PR #522 合并触发 Auto Release bump `ad81dac1`）｜历史：#518 → v0.12.248 / 417；#519 → v0.12.246 / 415｜更早：**v0.12.221 / versionCode 390**（#477 合并触发，bump `50524a43`；P11-F 文档批随后一 bump——终值以 API 实查为准）｜历史：P11-F 批 3 #477 → v0.12.221 / 390；批 2 #476 → v0.12.220 / 389；批 1 #475 → v0.12.219 / 388；门禁修复 #474 → v0.12.218 / 387；P11-E 文档批 → v0.12.217 / 386；P11-E 批 2 → v0.12.216 / 385；P11-E 批 1 → v0.12.215 / 384；P11-D 收尾文档批 → v0.12.214 / 383；#469 → v0.12.213 / 382；P11-D 文档批 → v0.12.212 / 381；P11-D 代码批终态 v0.12.211 / 380；P11-C 终态 v0.12.202 / 371（#448 F-4 合并触发；#449 门禁批与本批随后各一 bump——终值以 API 实查为准。执行期基线漂移如实登记：授权书历史基线 v0.12.195/364 已过时，开工实查 main `757f2610` / v0.12.196 / 365，收口 #448 时 v0.12.202 / 371） |
| 规格体系 | 425 份（spec_lint）；N-DPR-001 **0.7** / N-DCP-001 **0.6** / N-RTB-001 **0.7**（P11-D OPEN-3 裁决落库）/ DC-027 **0.5**（含 §8.1 v2）/ DC-028 **0.2**（P10 终态）；local_gate --jvm **38 步**（I-13 并入 nexus_invariant_gate 既有步，步数不变）；P11-C 本地复跑 `:core:privilege 358 + :core:shell 212 + :core:statusbar 167 = 737/737` 零失败零跳过 |
| 模块数 | 61 include（含 `:core:device`） |
| 子仓 main | Release `f846823b` / Plugins `1d360e04` / linux `bf532fdc` / app-builder `5429aee4` / virus-guard `225d28e3` / phone-server `ca9c6cdd`（后四者含 P8-D 2026-12-30 跨仓重放；各含 `docs/handover/REPO_HANDOVER.md`） |
| CI 检查集 | PR 事件 **10 作业**（Build & Test · PR Title · PR Guard · Validate Manifests · Instrumented 六腿 API 30/31/33/34/35/36，API 34 腿 = 全量 androidTest 套件）；main 无分支保护 |

## 2. 开放 PR（7 + 本文档批：无一触碰权限引擎内核；#391 与权限 UI 消费面相关）

| PR | 分支 | 性质 |
|---|---|---|
| #460 | feat/terminal-real-grid | 维护者：Linux 会话真·终端网格渲染（P11-D 期间新开，零触碰） |
| #496 | feat/ui-icons-motion | Agent（2027-01-01）：深渊图标集（112 枚自绘矢量，50 个工具专属图标）+ 组件层动效（状态色交叉淡入 / 错误态呼吸 / 三态占位入场 / 主题底栏选中过渡）；只动 `core:designsystem` 与 `ToolCatalog` 图标键，零触碰权限引擎；待负责人真机验收，记录见 `docs/implementation/UI/`；**PR 已于 2027-01-01 合并**（本行保留作归档，不再开放） |
| #501 | feat/liquid-glass-nav-experiment | Agent（2027-01-01）：液态玻璃导航栏实验版（LG-NAV-001）——Haze 2.3.0 `haze-glass` 材质的第二套底栏（磨砂外壳 + 清透折射液滴），设置 → 外观 → 玻璃与液滴 整栏切换、默认关；新增 `core:designsystem` `glass/` 两文件 + 旧栏入口一处分流 + `AbyssRoot` 挂采样源 + `feature:settings` 开关卡 + 一条门禁登记项（`appearance_scope_gate` 非外观域键），零触碰权限引擎；**PR 已于 2027-01-01 16:47 UTC 由负责人账号合并**（merge `7548eea3`；功能提交 head `41f19dc5e6` 的 CI 五作业全绿 run 53162811247；**真机未验收**）——本行保留作归档，不再开放；记录见 `docs/implementation/UI/`（该批文档正文仍写「未合并」，以本行为准） |
| #520 | feat/passthrough-display-and-feature-pages | Agent（2027-01-02）：透传态显示设置项与系统栏修复 + 功能页 UI 一致性（LG-WP-001 / LG-UI-002）——壁纸映射（N-WP-008）T0 透传态新增纱罩强度 / 亮壁纸白纱两项设置 + 「透传态显示」卡，状态栏 / 导航栏图标改按壁纸明暗裁决（`core:wallpaper-bridge` 纯 JVM 契约 + `AbyssRoot` 纱罩层 + `AbyssTheme` 可空覆盖）；功能页 242 处原生图标换深渊图标（图标集 112 → 122）、页面级留白归一 `AbyssSpacing`、蓝图重试 / 插件权限确认行按压反馈两处缺陷；两条门禁登记项（`appearance_scope_gate` 非外观域键），零触碰权限引擎、`AppearanceContract` 零改动；**PR CI 5/5 绿（run 53180800422，head `31d4bd1d94`）、真机未验收、未获合并授权**；记录见 `docs/implementation/UI/2027-01-02_透传态显示与功能页一致性_实施记录.md`——**已于 2027-01-02T07:17Z 由负责人合并（merge `56ff4769`），归档行保留** |
| #527 | feat/liquid-nav-optics-lens | Agent（2027-01-02）：液态玻璃导航栏实验版重设计 + 初始主题强调色（LG-NAV-002 / LG-ACC-001）——删白色描边与磨砂厚壳，容器改主流清玻璃（边缘 = 折射环带 + 1dp 细亮边 + 极淡色散，取值全部由 `LiquidOptics` 算法计算：Cauchy / Snell / 菲涅尔 / Beer–Lambert / 圆帽几何）；液滴动效从零设计（`LiquidDropMotion` 前缘 / 尾缘双质点弹簧 + 触碰冲量，不再沿用 `AbyssLiquidMotion`）；图标透镜（`HazeInput.Content` 折射字形副本，液滴经过四个图标时放大 / 折弯 / 打亮）；容器 ×3 / 液滴 ×3 外观档；独立设置页「液态玻璃导航栏」+ 透镜强度 / 边缘亮边 / 清晰度 / 液感（与原版玻璃调校分离）；初始主题「强调色」经典 + 8 种子（OKLCH 派生 primary 色族，on 色对比度 ≥ 4.5，默认 = BASE 零回归）；8 个宿主专属键登记门禁，`AppearanceContract` 零改动；**已合并（2027-01-02T12:42:47Z squash `2dcfa855fe57` → v0.12.264 / 433；DL-033）；独立只读审查 2 MAJOR + 4 MINOR 已修正；真机未验收**；记录见 `docs/implementation/UI/2027-01-02_液态玻璃导航栏光学重设计与初始主题强调色_实施记录.md` |
| #542 | feat/liquid-nav-more-settings | Agent（2027-01-02，DL-034 ①）：实验栏更多调优与新特性（LG-NAV-003）——设置页实时预览卡（同一链接规格渲染）+ 染色强度 / 液滴大小 / 图标放大 / 触碰弹性四项调优（滑杆居中 = 档位基准，映射全部入 `LiquidOptics` / `LiquidDropMotion`）+ 标签模式（图标 + 文字 / 仅图标）与换页触感反馈两项新特性；实验栏设置组从 `SettingsRepository` 拆出为 `LiquidNavSettings`（1494 → 1430 行；键名不变零迁移）；6 个宿主专属键登记 `appearance_scope_gate`，`AppearanceContract` 零改动；**PR 开启未合并（合并未授权）、真机未验收**；第二轮 CI 全绿（run `53305150967`，基线 `4d28a363b8`）；记录见 `docs/implementation/UI/2027-01-02_液态玻璃导航栏更多设置与新特性_实施记录.md` |
| #459 | feat/theme-isolation-hub-redesign | 维护者：主题隔离架构 + 主题中心（P11-D 期间新开，零触碰） |
| #397 / #396 | dependabot | zxing 3.6.0 / zip4j 2.12.0 |
| #391 | feat/shizuku-toolbox-real-output | 工具箱输出小窗 + 功能页直达（**+9,840/−1,113，移除 12 处授权置灰与门禁卡片，改 `:core:shell`——P11-0 登记 OPEN-1 合并冲突面**；base 落后 main 8 版本） |
| #390 | feat/feature-pages-redesign | 功能页重做 |
| #385 | feat/ndl007-quota-lru | 下载器配额 |

## 3. 已合并批次（最新在前：P11-F 为 DL-025；P11-E 为 DL-024 第二阶段；P11-D 收尾核查为 DL-024 第一阶段；P11-D 为 DL-023；P11-C 为 DL-022；P11-0 为本地交付批；P10 执行批为 DL-019；P9 执行批为 DL-018；#417 为第六授权书合并批；#415/#416 为最终授权发布批；更早批次见变更记录）

### DL-029 合并后协议安全收尾批（2027-01-02，DL-029 收尾——生产协议帧校验严格化）

| 项 | 内容 |
|---|---|
| 授权 | 负责人《DL-029 合并后协议安全收尾授权》（2027-01-02）：只处理合并后审查发现的协议帧校验缺口 / 假设备严格性 / 负例 / 独立复审 / 文档同步；不启动新阶段、不新增无线功能模式 |
| 缺口 | main `83f52fc6` 的 `readPacket()` 不读 magic、上限 `MAX_PAYLOAD*2`、`stlsPrelude()` 只查 command 与版本下限、假设备只查 command |
| AOSP 对照 | Android 11 `android-11.0.0_r32` ↔ mainline `packages/modules/adb@1cf2f017` 逐字同构：`check_header`（magic）、`FdConnection::Read`（`data_length > MAX_PAYLOAD` 在 `resize` 前拒绝）、无 `check_data`（入站不校验 data_check）、`send_tls_request`（A_STLS / arg0=A_STLS_VERSION / arg1=0 / len=0） |
| 修复 | PR #522（分支 `fix/dl029-inbound-frame-validation`，4 提交 `61998728` / `ac913d98` / `ea04a7a9`）：合并 `72638241` → bump `ad81dac1` → **v0.12.249 / 418** |
| 测试 | JVM `:core:shell:testDebugUnitTest` 335/335（`WirelessAdbTest` 24 例）；androidTest `SecureAdbKeyStoreEmulatorTest` 9 例；变异验证：还原到 main 版本三例红（坏 magic CNXN 被报 Shell 成功），逐项去校验必红，前奏改回缓冲读必红 |
| 六版本回归 | Run 1616 = `53256168072`（最终 head）：十作业全绿；五腿 10/10（keystore 9 + 矩阵 1），API 34 全套件 54/54；前一 head `ac913d98` Run 1615 = `53252649820` 同形 |
| 独立复审 | 独立上下文（仅源码 + AOSP 原文）：`ac913d98` → **PASS WITH CONDITIONS**（P0/P1/P2 零项，P3 七项）；条件 ① 六腿 CI 绿已满足；P3 由 `ea04a7a9` 全部收口并经增量复审。报告 `docs/reviews/DL-029/2027-01-02_入站帧校验独立协议与安全复审报告.md` |
| 红线 | 未改 TLS 验证策略 / 配对算法 / AndroidKeyStore 私钥使用 / Binder Provider 交接 / daemon 启动 / `allows()` / 命令白名单；真机恒 UNTESTED，FG 恒 PENDING |
| 同批文档 | #518 终态登记（已合并 / Run 1613）、#498 closed 未合并；DL-029 矩阵报告终稿（r1–r19 + 负责人 #518 系列 13 轮）、AndroidKeyStore 设计 / 实施报告、密码学独立复审报告、FG 签署材料、真机执行包入库 |

### 内置特权无线自连矩阵 + Binder 交接批（2027-01-01，ADR-027 / DL-029 主体——负责人 PR #518）

PR #518（`feat/wireless-self-connect-matrix`，18 提交 / 32 文件）合并 `3ca944b3`（2027-01-01T20:18:40Z，merged_by `abysssnare`）→ v0.12.248 / 417；Run 1613 = `53191760239` 十作业全绿（六腿 XML：五腿 8/8、API 34 全套件 52）。内容：无线连接通道对真实 adbd 可用（magic / STLS 回送 / shell v2 长度字段）、Android 11–16 模拟器矩阵 CI、Binder 经宿主 Provider 交接（ADR-027）、启动脚本后台派生 + 就绪探测、停用事务回复与 Binder 死亡收敛、AndroidKeyStore 密钥（`SecureAdbKeyStore`）与配对通道 PSS 签名路由修复。历史：PR #497 关闭（内容回退）、PR #498 关闭未合并。

### 「P11-F 后续 + M7 准入」执行批（2027-01-01，DL-027）

| PR | 内容 | 独立审查 | CI | 状态 |
|---|---|---|---|---|
| #479 | core：审计轮转失败可见化（原子替换 + 状态 + 回调）+ 早退审计行 failureKind（failureClassOf 单源）；:core:privilege 530→535 | Clear to merge | 5/5（head `968c210e`） | ✅ merged `0e12c96a` → v0.12.223/392 |
| #480 | app/feature：钉选 pinMutex 串行化 + 审计健康呈现接线 + BackendPanelTags 扩展与 UI 断言 12→16；控制器切片 16→19 | Clear to merge（变异手法缺陷被审查抓出并重做——首轮 7 红结论作废，修正后恰 1 例确定性红） | 5/5（head `9761fb20`） | ✅ merged `f0b388a1` → v0.12.224/393 |
| #481 | androidTest：ShellIdentityBaselineTest 7 + DeviceOwnerPathTest 1（顺延 ①③）+ 审查建议落地（DO 幂等前提 / 断言补强 / 指南 1.4 回填） | Clear to merge（建议项随批落实） | 5/5（head `849c348d`；此前红灯均为导入缺失已修复） | ✅ merged `d81240f3` → v0.12.225/394 |
| #483 | 矩阵文档终版：三段同源生成链 + §0.5 生成区 + §7 A/B/U/E 分层（顺延 ④）；:core:privilege 535→536 | Clear to merge（夹具逐字段核验 + 漂移变异三连红 + 全量 536 实跑；5 NOTE 均非阻塞） | 5/5（head `8ebc32b4`） | ✅ merged `8c0857a5` → v0.12.226/395 |
| 文档批 | M7 准入四件套（CONDITIONAL）+ 完整型研发路线图 v1.0 + P11 整体验收报告 + OPEN-6/7/8 裁决落库 + DL-027 + 交接终态 + 正式报告 | 独立事实核对 | —— | 本批 |

### P11-F 执行批（2027-01-01，DL-025——权限调度可靠性与自动化验证）

| PR | 内容 | 独立审查 | CI（最终 head） | 合并提交 | 发布 |
|---|---|---|---|---|---|
| #474 | 门禁自测夹具：归档键写死 `2026Q4` 的日期定时炸弹（2027-01-01 起任何 PR 的 Validate Manifests 必红，在未改动的 main 上复现）——按仿真实际写入的键取归档路径 + 同源断言 + 季度边界样例 + 冻结时钟；仅 `tools/publish/self_test.py`，门禁标准零改动 | 四轮 → Clear to merge（审查记录评论于文档批补记） | run `53066814451` 5 / 5（head `d09979b6`） | `3bdb8fca` | v0.12.218 / 387 |
| #475 | 批 1 `:core:privilege`：`DispatchPreferenceStore.restoreDefault`（F-02 核心层）+ `JsonlDispatchAuditJournal` 残行封口（崩溃一致性；先封口后轮转）；测试 +22 | 两轮 → Clear to merge | run `53075527089` 5 / 5（head `a5299ebd`） | `f9a5d702` | v0.12.219 / 388 |
| #476 | 批 2 `:app` 控制器：`suProbe` 注入口（零 Android 依赖）；`clearDispatchChoice` 改走 `restoreDefault`（F-02 应用层闭环，核实后才提示成功）；原子状态更新；`resolveDispatchMode`；`PrivilegeCenterControllerPinTest` 16 例 | 三轮 → Clear to merge | run `53081397514` 5 / 5（head `c29c1612`） | `959c8a22` | v0.12.220 / 389 |
| #477 | 批 3：回退结构化（`FallbackUi` / `FallbackInfo`）+ `AUDIT_NOT_DURABLE_NOTE` 单源 + `DispatchResult.toDispatchTraceUi()` 单一入口 + `BackendPanelTags`；`DispatchTraceUiMappingTest` 5 / `DispatchTextsCoverageTest` 4 / `DispatchTraceMappingTest` +1；`BackendPanelUiTest` 12 + `PrivilegeCenterEmulatorTest` 5（CI 模拟器） | 四轮 → Clear to merge | run `53084131928` 5 / 5（head `b9b44158`；模拟器 25 / 25，0 失败 0 跳过） | `afc86b6c` | v0.12.221 / 390 |

**P11-F 红线自检**：授权书第五阶段 13 条全部未触碰（diff 只落调度偏好 / 审计日志 / 结果常量 / 调度器一行引用 / 控制器 / 装配 / `NexusConsoleMapper`（回退字段直译）/ feature 文案 / 测试；`nexus_invariant_gate` 等 38 步门禁通过）；未实现生产信任根 / 私钥 / 签名档案 / 新真实执行后端；发布策略 / Secrets / 门禁标准零改动。
**P11-F 遗留（如实，均非阻断）**：① 审计日志轮转失败静默（`renameTo` 返回值未检查——不丢审计行但「审计有界」不成立；既有缺口，处置方式待裁决）；② 选择阶段早退的审计行不带 `failureKind`（既有调度器行为；审计语义变更待裁决；测试已作结构钉）；③ 钉选动作未串行化（既有；提示与钉选行可能短暂矛盾；偏好不参与放行）；④ 真机验证台账 14 项全部 UNTESTED；⑤ Root 执行闭环在无 su 的 CI 模拟器上不可验证。

### P11-E 执行批（2027-01-01，DL-024 第二阶段——钉选管理 / 回退可见性 / 审计耐久 / 诚实结果）

| PR | 合并提交 | 内容 | 发布 |
|---|---|---|---|
| #471（→ main，批 1） | `40d9d7d5` | `:core:privilege` 纯 JVM：`DispatchChoice` / `DispatchPreferenceStore`（`resolveStrict` 损坏即 `Corrupted`）/ `KeyValueDispatchPreferenceStore`；`AuditDurabilityGate` + `AuditWriteException` + `DispatchResult.AuditUnavailable` + `DispatchTrace.auditDurable`；`JsonlDispatchAuditJournal`（追加写 + fsync、1 MiB 轮转）；调度器：进入引擎前过门、回退先落审计、终态审计失败标注。独立审查两轮（MINOR 4 全部落实）；508 / 508 | v0.12.215 / 384（main CI run 53050026309 success） |
| #472（→ main，批 2） | `4ae80ad8` | `:app`：控制器 `preferences` / `auditGate` 接线、`dispatchModeFor`（损坏 → 不执行 + 提示）、`setDispatchChoice` / `clearDispatchChoice`（IO 线程持久化、失败反馈）、调度轨迹镜像；`AbyssApplication` 接日志（`filesDir/diag/privilege-dispatch.jsonl`）与 SharedPreferences（`privilege_dispatch_prefs`）；`NexusConsoleMapper` 钉选 / 轨迹映射 + `applyPinAction`；双壳接线。`feature:shizukukit`：「通道钉选（按操作）」「调度结果」「近期调度记录」分区、`DispatchTraceTexts` 纯函数文案、`PinAction`。独立审查三轮（BLOCKER 3 → 0）；`feature:shizukukit` 50 / 50、`:app` 89（CI） | v0.12.216 / 385（bump `2723fb6a`） |
| #473（docs/p11e-01-reports-and-handover） | `35386638` | P11-E 实施报告 / 测试报告 / 独立审查报告 + 收尾核查报告 §6 闭环 + DL-024 执行完毕 + 本文件与 NEXT_STEPS 终态（合并提交与版本由 P11-F 文档批回填） | v0.12.217 / 386（bump `8982fd3f`） |

**P11-E 红线自检摘要**（明细见 `docs/implementation/P11/P11-E_实施报告.md` §6）：`allows()` 消费点零新增（13 处冻结）；SPI 八方法 / 引擎 16 相位 / 操作目录 / 能力矩阵零改动；I-12 feature 层零核心引用；偏好只决定 `DispatchMode`、不参与放行；无新增真实执行通道、无 SELinux 变更、无 Shizuku / ADB 冒充 Root；生产信任根仍 `Unconfigured`；门禁脚本零改动。

**P11-E 遗留（如实）**：控制器层行为无自动化测试（依赖 Android Context）；全局键损坏时「恢复默认」不清全局键（仅偏好文件被外部改动时可达）；结果类别人话覆盖测试为手写列表；新增 UI 渲染与真机 UNTESTED。详见实施报告 §8。——**P11-F（DL-025）处置：F-01～F-05 五项已全部关闭**（控制器 JVM 16 例 / `restoreDefault` + 控制器核实 / UI 12 + 5 例 / 审计集成 7 + 日志 14 例 / 文案结构化），**真机仍 UNTESTED**（见上方 P11-F 批与真机验证台账）。

### P11-D 收尾核查批（2027-01-01，DL-024 第一阶段——#458 合并后 CI 红灯根因修复 + 文档事实修正；P11-E 自动启动）

| PR | 合并提交 | 内容 | 发布 |
|---|---|---|---|
| #469（→ main） | `2b85362c` | `:core:update` 两处测试替身记录器改并发容器（`SignedHttpTransportFastTest` / `UpdateCheckerWindowTest`）+ 回归钉 `request log never loses a record under concurrent conditional gets`；仅测试代码，生产代码零改动；独立审查 PASS（1 MINOR + 2 NIT 已落实，修订复核 PASS） | v0.12.213 / 382（main CI run 53040703091 全绿） |
| #470（→ main） | `7b563583` | 收尾核查报告 + 测试报告 / 实施报告 / F-4 证据 / 独立审查报告事实修正 + DL-024 + 交接文档（独立文档核对 PASS with conditions 已落实） | v0.12.214 / 383（main CI run 53045654691 success） |

**收尾核查结论**：P11-D 遗留问题全部解决；无未解决阻断 / 重大安全问题；门禁与 CI 全绿 → P11-E 按 DL-024 自动启动。根因与证据：`docs/implementation/P11/P11-D_收尾核查报告.md`。

### P11-D 统一权限调度批（2027-01-01，DL-023——OPEN-3 裁决落库 + 调度 / 选择 / 回退 / 签名档案，生产代码授权）

| PR | 合并提交 | 内容 | 发布 |
|---|---|---|---|
| #451（→ main） | `88fd54e2` | OPEN-3 裁决落库：`ArchiveGate` 废止 `EXEMPT`、identity-probe 回归 REQUIRED、Root 轨构造期恒 REQUIRED；规格七处同步（N-RTB-001 0.7 / 架构规格 0.2 / 死锁方案 / OPEN 表 §3.0 / 准入规格 / 矩阵正式版）+ DL-022 补录 | v0.12.205 / 374 |
| #455（→ main） | `3a9913bd` | F-4 四项 NOTE 收口：`ApkPathPolicy` 阶段 0 等值断言 / sealed `PayloadCheck` 穷尽 when / 删 `suCommand()` / `nexus-daemon-start` 入目录 | v0.12.208 / 377（其间维护者 #454 / #453 / #452；#452 发布流 bump 竞态失败、内容已含于 v0.12.208） |
| #456（→ main） | `475e613c` | 最小签名兼容档案（schema / 验签 / 信任根接口 / 撤销 / 防回滚 / 冲突 / 高水位持久化）；生产信任根 `Unconfigured` | v0.12.209 / 378 |
| #457（→ main） | `be11532b` | 后端选择器 + 回退决策表（纯函数、零放行面） | v0.12.210 / 379 |
| #458（→ main） | `274534c3` | 统一权限调度器（十二步）+ 15 态统一结果 + 审计 + `:app` 接线（两轮独立审查：BLOCKER 1 + MAJOR 2 全部落实） | v0.12.211 / 380 |
| 文档批 #461（docs/p11d-06-reports） | `e2ffc845` | 文档七件套 + 登记表 / DL-023 / 本文件与 NEXT_STEPS 终态 | v0.12.212 / 381 |

**P11-D 红线自检摘要**（明细见 `docs/implementation/P11/P11-D_统一权限调度实施报告.md` §8）：`allows()` 消费点零新增（P2）；`PreFlight` 零改动、G-7 无例外路径；SPI 八方法零改动（P1）；OCB 生产实现仍 0（P4）；su 执行仅 `RootShellGateway`（I-13）；未新增 Shizuku / Dhizuku / DeviceAdmin / ADB / daemon 真实执行；OPEN-1 / OPEN-2 / OPEN-4 / OPEN-5 维持；门禁脚本零改动。

### P11-C 安全收口批（2026-12-31，DL-022——F-1～F-6 实际修复，生产代码授权）

| PR | 合并提交 | 内容 |
|---|---|---|
| #445（→ main） | `2b797e14` | **F-1** statusbar icon_blacklist 二阶注入收口：段级白名单 `SAFE_SEGMENT_RE` + 封闭 `RestoreDecision`（坏原值→delete+人话）+ **写入路径同类入口** `safeMergeTarget` fail-closed；敌意矩阵 16 样本单测 → **v0.12.200 / code 369**（head `ae4f68ab` CI 5/5；Auto Release success） |
| #446（→ main） | `743332d8` | **F-2** PACKAGE_USAGE_STATS 一行声明（声明≠授权）+ **F-6** Sui 模块形态三消费面（RootAvailabilityProbe / RootBackendAssembly / LocalReaders——第三处为复审发现的登记外消费方）+ queries 双包名清理 + facet 路径测试；head `0d6fc3ef` CI 5/5 → **v0.12.201 / code 370**（内容含 #447——#446/#447 发布流竞态详见测试报告 §4） |
| #447（→ main） | `67916826` | **F-5** SuLocator 全仓唯一实现 + 双委托（行为等价）+ 8 例单测 + **F-3** 遥测/场景两处注入迁移 `nexusShellGateway`（纳入 grant 链=收紧；行为零变化）；head `f2231422` CI 5/5；内容随 v0.12.201 发布（本合并 Auto Release run 因 #446 发布流竞态 bump 冲突失败——结构性竞态非内容缺陷，重跑一次同因失败，如实登记） |
| #448（→ main） | `3cd40c72` | **F-4** NexusStarter 旁路 su 销除（Runtime.exec 删除）+ `nexus-daemon-start` 引擎授权点（16 相位闭环 / G-7 全额资格门 / 用户确认 / 身份断言 ≥ ROOT_UID / 封闭 OperationPayload 前置校验 fail-closed / 会话审计）+ RootShellGateway.spawn 早退探测 + PrivilegeCenterController 入口；head `0317e80b` CI 5/5；**两轮独立安全审查**（方案轮 BLOCKED→改道 REQUIRED；代码轮 PASS with conditions 全清偿）→ **v0.12.202 / code 371** |
| #449（→ main） | `5e248987` | 门禁批（独立 PR——仓库铁律）：`nexus_invariant_gate.py` **I-13**（su 执行面调用点全局白名单唯一落点 RootShellGateway + `File(x, "su")` PATH 枚举唯一实现 SuLocator + 僵尸白名单 + 空扫描 fail-closed；自测 +6 例）+ SuLocatorTest 注释修正；head `b95a1e11` CI 5/5 → **v0.12.203 / code 372**（Auto Release success） |
| 本批（docs/p11c-closure） | （随本批合并生成） | P11-C 实施报告 / F-1～F-6 逐项关闭证据 / 独立安全审查报告（三轮全文）/ 测试与回归报告 + 登记表销记 + 本文件与 NEXT_STEPS 终态 |

**P11-C 红线自检摘要**（全项明细见实施报告 §4/§5）：allows() 13 处消费点零改动（P2 冻结绿）；PreFlight.evaluate 零 diff；SPI 八方法零 diff（P1 绿）；OCB 生产实现仍 0（P4 绿）；L1 资格门政策零变更（G-7 全额资格门）；双壳构建绿；未删断言 / 未跳过测试 / 未降门禁；F-7 照旧 OPEN（无直接风险）、F-8 维持 P11-A 已修。

### P11-B 多模式权限后端基础设施批（2026-12-31，DL-021）

| PR | 合并提交 | 内容 |
|---|---|---|
| #438（→ main） | `51ef7df9` | 代码批：`:core:privilege` ops 目录（BackendOperationSpec/OperationCatalog/OperationCapableBackend/参数 schema/ExecutionBudget/ChannelOutcome）+ BackendCapabilityMatrix 六轴 + BackendFailure 13 态 + 五层模型（LayeredStatus/BackendOverviewFactory）+ 四后端视图（ShellProviderBackend/DhizukuBackend/DeviceAdminBackend/NexusDaemonBackend）+ adb 占位 + BackendTrack 四轨 + isInFlight 查询；`:app` MultiBackendAssembly 通道桥 ×4 + shellAvailability 死锁② 解耦 + PrivilegeCenterController 五层总览；`feature:shizukukit` 后端总览只读分区 → **v0.12.193 / code 362**（CI 5/5；head `77cc8e44` 上 PR Guard/Build & Test/Instrumented/PR Title/Validate Manifests 全绿） |
| #439（→ main） | `f81e951d` | 门禁批（独立 PR——仓库铁律）：operation_catalog_gate.py 第 38 步 + local_gate.sh 37→38 全量重编号（机械校验：81 删行归一后全部为标签顺延，零既有步骤删改）+ appearance A10 锚点随动 + ci.yml 注释。CI 5/5（head `ad6547b9`；PR Guard 经 tools-rewrite 行首标记过 R6 大额删行规则）→ **v0.12.194 / code 363** |
| 本批（docs/p11b-closure） | （随本批合并生成） | P11-B_实施记录 / 测试报告 / 独立审查报告 + DL-021 + 本文件与 NEXT_STEPS 终态 → v0.12.195 |

### P11-A 规格修订批（2026-12-31，DL-020——docs PR，零生产代码）

| 交付件 | 内容 |
|---|---|
| P11-0 原始入库（9 份） | `docs/implementation/P11/P11-0_*.md` 八份 + `P11_分阶段研发路线图.md`——逐字节保留原始审计证据（差异全部显式列于正式版差异清单） |
| 正式材料（7 份） | `P11-A_规格修订与准入记录.md`（一致性核查 11 项）/ `P11_统一权限后端正式架构规格.md`（六层 + 术语表 + SPI 逐字一致核对）/ `P11_后端能力矩阵正式版.md`（operationId 化 + archiveGate 分层）/ `P11_安全问题跟踪登记表.md`（F-1~F-8 十字段 + 处理阶段强制矩阵）/ `P11_未决决策登记表.md`（OPEN-1~5 证据/选项/推荐，零项写成已批准）/ `P11_产品级死锁解决方案.md`（操作分层 + S1~S5 五层状态 + D1/D2 验收）/ `P11_分阶段编码准入规格.md`（P11-A~G 每批七要素 + 授权书十项对应表） |
| 规格修订 | N-RTB-001 **0.6**（§3.1 四轨道 + FR-019~024 + §5 签名 + §6 P11 批次行）；DC-027 **0.6**（adapterId 注册命名空间六值 + 轨道-档案轴关系：UNSUPPORTED 排除全轨生效）；SPEC-INDEX 两条目更新（spec_lint 423 绿）；路线图 **0.4**（16 相位更正 + 批次重排：安全收口前置 C 阻塞 D + P11-G 节）；DECISION_LOG **DL-020** |
| 安全强制跟踪 | F-1~F-8 全登记（两项第一手核实 + OPEN-4 官方取证升级）；F-4/F-5/F-3 = P11-D 硬前置（F-4=NexusStarter 旁路 su，高危——root 执行链扩张前必须收口）；F-1~F-6 全部排 P11-C 具体批次，无「以后处理」 |
| 批次重排 | P11-0 原路线 A→A / B→B / **E→C（安全收口前置）** / C→D / D→E / F→F / G→G——授权书「安全修复先于受影响的执行能力扩张」落实 |

### P11-0 审计与设计批（2026-12-31，本地交付——零仓库写入、零 PR、零生产代码改动；**本批已随 P11-A 入库**）

| 交付件 | 内容 |
|---|---|
| 基线核实 | main `83b02f64` / v0.12.191 / 360（API 实查，与 DL-019 交接零差异）；P10 #431–#436 全 merged；CI/Auto Release 全绿；5 开放 PR |
| 权限能力盘点 | 三套体系（归墟取权链 / Shell 通道 / 权限后端体系）× 六类状态（A/B/C/D/E/U）逐项核证；646/646 本地 JVM 复跑；真实通道零自动化验证（最大测试债）与两项产品级死锁登记 |
| P11 技术设计 | 多模式后端方案（四轨道 × 四核心后端 + M7 ADB OPEN-2）/ 统一架构（六层 + 七组件）/ 能力矩阵（操作 × 后端 × 六轴）/ 调度回退规则（8 原则 + 6×8 决策表）/ 安全威胁模型（STRIDE + 十七红线）/ 测试计划（15 类 × 四层 + 真机台账 7 项）/ 分批路线图（P11-A~F + G） |
| 发现登记 | F-1 statusbar 回滚二阶注入（低危）/ F-2 PACKAGE_USAGE_STATS 未声明 / F-3 遥测直连口径差 / F-4 NexusStarter 旁路 su / F-5 su 定位重复 / F-6 SUI 包名口径 / F-7 PR #391 冲突面 / F-8 交接基线行滞后（本批已修）——**全部只登记证据与修复建议，未改任何生产代码** |
| OPEN 项 | OPEN-1 PR #391 取舍；OPEN-2 M7 ADB 后端立项；OPEN-3 L1 资格门多轨道政策（生产档案空 → root 引擎操作恒 NO_PROFILE 的产品死锁）；OPEN-4 SUI 包名口径；OPEN-5 高危 DPM 操作排除 |

### P10 执行批（2026-12-31，DL-019）

| PR | 合并提交 | 内容 |
|---|---|---|
| #431（→ main） | `2b2c1ea2` | P10-0：基线审计 + 技术方案 + DC-028 契约 + DL-019 授权登记 → **v0.12.186 / code 355** |
| #432（→ main） | `ea65ef7a` | P10-A：`:core:device` 设备档案内核（型号档案 + 运行时观测两层 / 识别键 FULL·WEAK / 可信序更新 / 信封摘要）→ **v0.12.187** |
| #433（→ main） | `9fb56384` | P10-B：兼容档案 abyss-compat-v2（SoC / GPU 家族 / Android 版本维度 + 域校验 + 高水位按域隔离）→ **v0.12.188** |
| #434（→ main） | `a7b5e396` | P10-C：设备档案磁盘存储 + 探测接线 + 模拟器持久化证据行 → **v0.12.189** |
| #435（→ main） | `e9d27dbe` | P10-D：权限中心「设备档案（本机）」分区 → **v0.12.190** |
| #436（→ main） | `33318920` | P10-E 收尾（实施记录 / 测试报告 / 安全审查 / 验收报告 / 交接终态）→ bump `83b02f64` → **v0.12.191 / code 360**（Auto Release run 52878579089 success） |

### P9 执行批（2026-12-31，DL-018）

| PR | 合并提交 | 内容 |
|---|---|---|
| #426（→ main） | `713b591c` | P9-0：P8 阶段正式收尾报告 + P8–P15 研发路线图 + P9 代码基线审计 + P9 技术方案 + N-DPR-001 0.5 + DL-016～018（head `c9000056` CI 5/5）→ auto-release → **v0.12.181 / code 350** |
| #427（→ main） | `9e0be025` | P9-1：`:core:device` 识别内核（证据来源 / 可信度模型、SoC / CPU / GPU / 构建 / 启动 / 权限环境识别、稳定识别键；纯 JVM；43 例新测试）（head `4b2ca67e` CI 5/5）→ **v0.12.182 / code 351** |
| #428（→ main） | `c03f6799` | P9-2：`:app` 采集扩展（本地读取缝 + GL 字符串 + 六条固定只读命令 + 27 键白名单 + `<queries>` 包可见性；独立审查 15 项处置）（head `47bb64e9` CI 5/5）→ **v0.12.183 / code 352** |
| #429（→ main） | `7192c136` | P9-3：权限中心「设备识别（证据来源）」分区 + CI 模拟器识别矩阵行（仪器化 6 / 6）+ 识别矩阵文档；CI 往返 4 轮（含 1 处生产展示缺陷修复）（head `b8f6566e` CI 5/5）→ **v0.12.184 / code 353** |

### 第六授权书合并批（2026-12-30，方案 A）

| PR | 合并提交 | 内容 |
|---|---|---|
| #417（→ main） | `3dd4fe68` | P6 台账清偿（8 模块 93 例 + D-P6-1 动态优先序修复 + 台账销记）；merge commit（parents `0e832e56` + `e21275ca`，03:37:32Z）→ auto-release run `52672461112` success → **Release v0.12.172 / code 341**（bump `99376c72`；APK sha256 `432f3b5c…`；双仓验收 12/12） |
| #418（→ main） | `128333db` | P7 拆分批（UI 三件 9,640 行 → 19 文件 + R4 玻璃归口收口，含合并批补收口的 `HudGlass.kt`）；merge commit（parents `99376c72` + `5664da76`，04:32:36Z）→ auto-release run `52679721519` success → **Release v0.12.173 / code 342**（bump `971d6dd4`；APK sha256 `85fea6d9…`；双仓验收通过） |

### 最终授权批次（2026-12-29，发布 + P6）

| PR | 合并提交 | 内容 |
|---|---|---|
| #416（→ P4 分支） | `685f8b99` | P5 远程签名档案链（stacked 合并入 feat/p4-rootsu-backend，组合头 CI 4/4） |
| #415（→ main） | `3ced70fa` | P4+P5 单次集成（B 方案）→ auto-release run `52486385856` → **Release v0.12.171 / code 340**（bump `80c4f565`） |
| （发布报告） | — | `docs/releases/2026-12-29_v0.12.171_正式发布报告.md`（验收 12/12）+ 发布后回归 889/889 + 37 步门禁全绿 |
| （P6 分支 → PR #417，2026-12-30 合并 `3dd4fe68`，见上节） | feat/p6-test-debt-clearance | 8 模块 93 测试 + OnboardingNav 提取 + BackgroundRepository open 化 + PackageCallerTrust 动态优先序修复 + 台账销记；全量 1002/1002 + 37 步门禁；PR #417 待负责人 |

### 历史批次（负责人授权合并，DECISION_LOG DL-008~DL-015）

| PR | 合并提交 | 内容 |
|---|---|---|
| #404 | `f59d2355` | 工程档案体系（40 文件）+ AGENTS.md 指针节 + 独立审查修正 |
| #403 | `6dd1f099` | P2-A 规格修订 0.2→0.3（6 文件）+ 独立审查补充（DC-027 §4 适用范围句） |
| 子仓 #5 / #13 / #18 / #15 / #12 | 见 §1 | 各仓 REPO_HANDOVER.md |

## 4. 权限引擎进度（P2-A 验收 + P3 完成）

| 项 | 状态 |
|---|---|
| P1 规格套件（7 份） | ✅ 已合并（PR #402） |
| P1.5 规格修订（0.3） | ✅ 已合并（PR #403，`6dd1f099`） |
| **P2-A 编码** | ✅ 已完成并通过独立验收（PR #407 + 验收 PR #409 → 报告 `2026-12-29_P2-A独立验收报告.md`） |
| **P2-A 独立验收** | ✅ 通过（七项证据矩阵全 PASS；6 处收尾漂移已修） |
| **P3 准备** | ✅ 15 项全覆盖 + N-DCP-001 0.4 / N-DPR-001 0.4 + DL-012（PR #410 `f4af94ad`） |
| **P3 编码准入** | ✅ 11/11 PASS → 编码自动启动（任务书第五节） |
| **P3 编码** | ✅ 已合并（PR #411 `611b21cd`：组合层 / DeviceFacet / 双通道探测 / 双 StateFlow / 权限中心分区；26 文件 +1621 行） |
| **P3 验收** | ✅ **通过**（报告 `2026-12-29_P3最终验收报告.md`；测试报告 `2026-12-29_P3设备装配与组合层测试报告.md`；安全审查 `docs/reviews/security/2026-12-29_P3安全审查报告.md`） |
| **P2-B 编码** | ✅ **已合并**（PR #413 `24f984df`：PrivilegeBackend SPI 八方法 + BackendRegistry + 六级判定内核 ElevationJudge + PrivilegeEnginePhase 16 相位状态机 + PreFlight 资格门 + Track B 四占位 + I-12 门禁 + 49 新测试；全纯 JVM） |
| **P2-B 验收** | ✅ **通过**（报告 `2026-12-29_P2-B最终验收报告.md`——任务书 §4 五点 / §7 12 项验证全 PASS；测试报告 `2026-12-29_P2-B后端SPI与状态机测试报告.md`；安全审查 `docs/reviews/security/2026-12-29_P2-B安全审查报告.md`——红线 11 条全过） |
| **P4 Track A 编码** | ✅ **完成（PR #415，后于最终授权批合并，见下行）**：PR #415（分支 `feat/p4-rootsu-backend`，基线 main `49fb2fe7` / v0.12.170，5 commits，25 文件 +2836/-6）——ROOT_SU 后端接入 SPI / 16 阶段闭环引擎（互斥先于状态机 + 显式重开）/ RootOperation 白名单（零任意命令面）/ JSONL 会话存储（INCOMPLETE 不误记成功）/ 权限中心后端分区 + 授权确认对话框 + 双壳接线 / 全 Mock 58 测试 + 37 步门禁全绿 / N-RTB-001 0.5 + DL-014 + 四报告归档 |
| **P4 验收** | ✅ **通过**（报告 `2026-12-29_P4最终验收报告.md`：DoD 20 项全过；测试报告 `2026-12-29_P4_ROOT_SU后端与执行闭环测试报告.md`——58 例 + §10.2 矩阵闭合 + UNTESTED 5 项登记；安全审查 `docs/reviews/security/2026-12-29_P4安全审查报告.md`——十二红线全 PASS） |
| **P4 合并状态** | ✅ **已合并（最终授权 B 方案）**：#416 → P4 分支 `685f8b99`（组合头 CI 4/4）→ #415 → main `3ced70fa` → **Release v0.12.171** |
| **P4 独立最终审查** | ✅ **完成**（DL-015：F1 会话恢复语义 A 类 + F2 授权事实口径 B 类——修复 + 6 回归测试，套件 58→64；PR #415 终态 head `ae587eaf` CI 4/4 绿；P4 验收 PASS） |
| **P5 编码** | ✅ **已合并（stacked 经 B 方案）**：分支 `feat/p5-compat-archive` 基于 P4 分支——CompatArchiveTrust（detached 验签，信任键集可注入，生产信任根事实源零改动）+ CompatArchiveChain（拉取→验签→矩阵+防回滚高水位→minApp→接收；四层读取层级；G-11 会话=进程生命周期）+ Android 装配（缓存/高水位/OkHttp/内置空档案集）+ 组合层同源桥接 + UI 数据源展示；**22 场景全 Mock 矩阵（真实 Ed25519）18+ 既有全绿**；A1 冻结冲突发现并修复（AbyssChannels 还原冻结态 + 常量迁 CompatArchiveChannels） |
| **P5 验收** | ✅ **PASS（软件工程；生产分发 UNTESTED）**（报告 `2026-12-29_P5最终验收报告.md`；安全审查十二项 PASS；N-DCP-001 0.6 + DC-027 0.4 + DL-015） |
| **整体集成验收** | ✅ **PASS**（`2026-12-29_P4-P5整体交付与集成验收报告.md`：阶段间接口逐项核对；全仓 JVM 889/889 零失败零跳过） |
| **正式发布 v0.12.171** | ✅ **完成**（auto-release run `52486385856` success；APK 27,085,825 B sha256 `25f864ba…`；8 条 vcdiff；双仓资产验收 12/12——`docs/releases/2026-12-29_v0.12.171_正式发布报告.md`；发布后回归 889/889 + 37 步门禁） |
| **P6 最终独立审查** | ✅ **PASS**（第二授权书复审轮：远端重取证 / 93 例清点 / 断言密度审计 / 安全十二维重审；D-R1 文档计数 10→14 已修；PR #417 终态 head `e21275ca` CI 4/4） |
| **P6 台账清偿** | ✅ **完成（PR #417 已合并 `3dd4fe68`，随 v0.12.172 正式发布）**：8 模块 93 例新测试 + OnboardingNav 提取 + BackgroundRepository open 化 + **PackageCallerTrust 动态优先序修复（D-P6-1）** + 台账销记；全量 **1002/1002** + 37 步门禁 EXIT=0；安全审查 PASS（`docs/reviews/security/2026-12-29_P6安全审查报告.md`）；总体交付报告 `docs/qa/test-reports/2026-12-29_权限引擎总体交付与发布验收报告.md` |
| **P7 拆分批** | ✅ **完成（PR #418 已合并 `128333db`，随 v0.12.173 正式发布）**：N-ENG-012 file_size UI 三件清偿——SettingsScreen 5,323→11 文件（max 1,338）/ PluginScreens 2,522→5（max 1,061）/ AbyssGlassBottomBar 1,795→3（max 1,009）；零行为拆分；**R4 玻璃归口全仓收口**（GlassBackdrop/GlassLayerBackdrop 门面，vendored 直引在 glass 包外清零）；全模块回归 **2143/2143** + 37 步门禁 EXIT=0；publish_release.py 与 AbyssRoot.kt 登记延后（理由在册） |
| **正式发布 v0.12.172** | ✅ **完成**（auto-release run `52672461112` success；APK 27,085,825 B sha256 `432f3b5c…`；8 条 vcdiff（164→172 … 171→172）；签名证书指纹与 v0.12.171 一致；双仓资产验收 12/12） |
| **正式发布 v0.12.173** | ✅ **完成**（auto-release run `52679721519` success；APK 27,085,829 B sha256 `85fea6d9…`；8 条 vcdiff（165→173 … 172→173）；签名证书指纹与前两版一致；补丁链基座 = v0.12.172 APK；dex 同时含 P6 / P7 新类；双仓资产验收通过） |
| **最终 main 验收** | ✅ **通过**（`971d6dd4`：CI 同款 `gradle test` 60 模块 3,499 例 0 失败 0 跳过；37 步门禁 EXIT=0；与已验证 #418 头仅差 bump 三文件） |
| **P8-A AbyssRoot 拆分** | ✅ **完成并合并（PR #420 → `c800cd5f` → 发布 v0.12.175）**：2,308 行 → 6 文件（AbyssRoot 1,269 / ToolRoutes 518 / Nav 358 / ChromeLayout 256 / ScreenHost 122 / Support 44）；零行为拆分（先钉 AbyssBackStack 16 例行为基线，逐行保真度核对零未解释丢失）；全量 60 模块 3,513 例 0 失败 + 37 步门禁 EXIT=0 + 双壳双变体编译；22 处地标同批迁移（450 全在位）；file_size 台账销记（仅剩 publish_release.py）；三个门禁事实源同批迁移；实施记录 `docs/implementation/P8/P8-A技术方案与实施记录.md` |
| **P8-D R4 门禁精度收紧** | ✅ **完成并合并（PR #421 → `bf568a4f` → 发布 v0.12.176）**：pr_guard R4 允许范围精确到 glass 包（main+test）与 vendor 本体，import 行首锚定 + FQ 直引/typealias 转发补扫（自测 +8 例共 45 绿）；按 2026-12-28 审计裁决跨仓重放同步——新文件推至 5 目标仓 main（四插件仓旧版漂移清零），源与 5 目标哈希逐仓复核一致；实施记录 `docs/implementation/P8/P8-D技术方案与实施记录.md` |
| **P8-B publish_release 拆分** | ✅ **完成并合并（PR #422 → `ef7bd011` → 发布 v0.12.177）**：1,712 行 → `tools/publish/` 六模块 + 314 行门面（CLI / 工作流调用 / 消费面零变化）；层序无环（die → notes_model、ensure_release_with_apk → sequence 两处环依赖裁决）；自测 +9 例边界（重复运行幂等 / 同 tag 异摘要 / versionCode 回退 / 清单首写中断零写入 / 中断后重试）共 174 绿；逐行保真审计 1,159 行全匹配 + 21 处有意改写逐条登记；2 地标迁移 + file_size 台账销记（超长文件债务清零）；37 步门禁 + 60 模块 3,513 例全绿；实施记录 `docs/implementation/P8/P8-B技术方案与实施记录.md` |
| **P8-E 预防性拆分** | ✅ **完成并合并（PR #423 → `d6189fa3` → 发布 v0.12.178；分支 feat/p8e-preventive-splits，堆叠 P8-B）**：OnboardingScreen 1,421→3 件 / BackupScreen 1,363→3 件 / AnurScreens 1,312→4 件（零行为抽取式，private→internal 52 处 = 逐行保真审计未匹配集合逐条相等）；新增 17 例纯函数钉子测试；landmarks 2 条 + ui_text 白名单注释行号 17 条同批刷新；实施记录 `docs/implementation/P8/P8-E技术方案与实施记录.md` |
| **P8-F 模拟器仪器化基线** | ✅ **完成并合并（PR #424 → `588c49e4` → 发布 v0.12.179）**：`:app` androidTest 源集 + AndroidX Test 稳定线（ext junit 1.3.0 / runner 1.7.0，Compose ui-test 1.13.1 由 BOM 管）；`AppLaunchSmokeTest` 5 例在 CI 模拟器（Android 14 / API 34 AOSP default x86_64，KVM）5 / 5 通过（PR 最终 head run `52823866489` + main run `52826794072`）；CI 检查集 5 作业全绿；本地 37 步门禁 EXIT=0；两轮独立审查（首轮 1 阻断已修，复审无阻断）；指南 `INSTRUMENTED_TESTING.md`；实施记录 `docs/implementation/P8/P8-F技术方案与实施记录.md`；测试报告 `docs/qa/test-reports/2026-12-31_P8-F_模拟器仪器化基线测试报告.md`；正式报告 `docs/reviews/PR/2026-12-31_P8-F完整研发与验收报告.md`。证据口径：模拟器通过 ≠ 真机通过 |
| 签批体系 | ✅ **已代行裁决并归档**（DL-010；`docs/decisions/approved/P2-A签批包/` + 代行裁决记录）：主裁决 12 有据 + 4 待补录；G-1～G-11 为 8 有据 + 2 线索推导 + 1 待补录；保护规则 2 有据 + 10 待补录 |
| **P8 阶段正式收尾** | ✅ **完成（2026-12-31，DL-018 第一项）**：报告 `docs/reviews/PR/2026-12-31_P8阶段正式收尾报告.md`——A/B/D/E/F 合并并发布（v0.12.175～.180）；N-ENG-002 覆盖 1/5 链路；P8-C / P8-G 未启动；真机 UNTESTED。收尾修正：基线 v0.12.179→.180、子仓 SHA、DL-016/017 补录、P8-D 测试报告补登、报告索引补齐、CONTRIBUTING / README 工具链行 Kotlin 2.3.21→2.5.0 |
| **P8–P15 完整研发路线** | ✅ **完成（DL-018 第二项）**：`docs/project/P8-P15研发路线图.md`（七阶段 × 目标 / 代码基础 / 依赖 / 模块 / 数据模型 / 批次 / 测试 / 安全 / 验收 / 风险 + 跨阶段检查 16 项）；P10–P15 仅路线，未授权编码 |
| **P9 基线审计与技术设计** | ✅ **完成（DL-018 第三项）**：审计 `docs/reviews/quality/2026-12-31_P9代码基线审计报告.md`（八问逐项 + 文件行号）；设计 `docs/implementation/P9/P9技术方案与实施规格.md`；N-DPR-001 0.5 |
| **P9 设备识别体系编码** | ✅ **完成并合并（DL-018 第四项）**：P9-1 PR #427 `9e0be025`（`:core:device` 识别内核：`EvidenceSource` 实测 / 声明 / 推断 / 未知 + 可信度规则 + `FieldReading` 不变量 + SoC / CPU / GPU / 构建 / 启动 / 权限环境识别 + 稳定识别键）→ P9-2 PR #428 `c03f6799`（`:app` 本地读取缝 + GL 字符串 + 六条固定只读命令 + 27 键 getprop 白名单 + 禁读清单 + `<queries>` 包可见性）→ P9-3 PR #429 `7192c136`（权限中心识别分区 13 行 + 来源胶囊 + CI 模拟器识别矩阵行）；两轮独立只读审查（15 项 + 17 项，阻断 1 项已修）；61 例新增用例；每次合并前 CI 5 / 5。实施记录 `docs/implementation/P9/P9实施记录.md` |
| **P9 测试报告 / 安全审查** | ✅ **归档**：测试报告 `docs/qa/test-reports/2026-12-31_P9_设备识别体系测试报告.md`（分层计数 + CI 证据表 + 模拟器矩阵行 + 真机 UNTESTED 7 项）；安全审查 `docs/reviews/security/2026-12-31_P9安全审查报告.md`（十六项红线全 PASS）；矩阵 `docs/implementation/P9/P9设备识别矩阵.md` |
| **P9 真机验证** | ⛔ **UNTESTED**（负责人无法提供真机；厂商 ROM 属性 / 真实 GPU / 真实 root 管理器可见性 / Shizuku 通道差异等 7 项登记于测试报告 §7） |
| **P10 设备档案体系** | ✅ 已交付（DL-019；#431～#436 → v0.12.186～.191；详见 §3 P10 执行批） |
| **P11-0 审计与设计** | ✅ **完成（2026-12-31，本地交付批）**：基线核实 / 权限能力盘点（六类状态）/ 多模式后端技术方案（四轨道 + M1~M8 评估）/ 统一架构（六层七组件）/ 能力矩阵（六轴）/ 调度回退规则（8 原则 + 决策表）/ 安全威胁模型（十七红线 + F-1~F-8 发现登记）/ 测试计划（15 类 + 真机台账）/ P11-A~F+G 分批路线图。**零生产代码改动、零仓库写入**；OPEN-1~5 待负责人裁定 |
| 六处历史重构项 | ✅ 已裁定：①②③④⑥ 确认现行文本；⑤ C1 = (i) 后缀完整匹配 |
| 编号命名空间冲突 | ✅ 已裁定：方案 A + B（限定前缀 + 消歧表） |
| U1～U7 蓝图 | ✅ 已确认（B-1～B-7 全部勾选） |
| 编码准入核验 | ✅ **15/15 PASS**（0.2 版；PENDING 已由 DL-010 代行闭合） |
| 编码启动准备 | ✅ 只读调查完成（模块模板 / 测试基座 / 门禁登记面 / 实施顺序 / PR 计划 / 审查清单 / 风险） |
| 编码授权 | ✅ **已生效**（负责人预先授权 · DL-007/011；范围 `:core:device` 纯 JVM） |
| `:core:device` 代码 | ✅ **P2-A 纯 JVM 内核已合并**（PR #407 `dc5b0120`：四包结构 + 4 测试类 + 门禁接线；CI 四绿） |
| **P2-A 独立验收** | ✅ **通过**（2026-12-29 复验批次：PR #406/#407/#408 状态与 CI 实测全绿；82 单测本地复跑 0 失败（40 裁决 + 24 契约 + 16 解析 + 2 夹具）；local_gate --jvm 37 步 + spec_lint 422/422；源码逐文件独立复审无阻断；收尾档案 6 处漂移已修——见验收报告 `docs/qa/test-reports/2026-12-29_P2-A独立验收报告.md`） |

## 5. 未解决问题

| # | 问题 | 责任方 |
|---|---|---|
| 1 | （已解决）AGENTS.md 工具链行已修正为 Kotlin 2.5.0（B-7 = toml 为准） | —— |
| 2 | 负责人复核通道：任一代行裁决可推翻（SUPERSEDED 流程）→ 触发规格修订 PR | 负责人（可选） |
| 6 | （已解决）`local_gate.sh` / `ci.yml` 步骤标签 36↔37 漂移已统一为 `[x/37]`（P2-A 验收批次，历史叙述行保留原样） | —— |
| 7 | 曾暴露的 GitHub PAT：请负责人在 GitHub 确认已撤销；**2026-12-31 历次补充：P8-F 指令、DL-018 总授权指令、P11-0/P11-A 授权书、P11-C 授权书（**第五次明文附入**）、P11-D 收尾核查 → P11-E 自动启动授权消息（DL-024；**第六次明文附入**）、P11-F 授权书（DL-025；**第七次明文附入**——同样只存于仓库外 `~/.abyss_token`，未写入任何仓库文件 / 提交 / PR / 文档；建议吊销并轮换）——各枚仅存放于仓库外（`~/.abyss_token` 等，未写入任何仓库文件 / 提交 / PR / 报告），请撤销全部曾明文出现的 PAT 并轮换；**2027-01-01 本轮授权书（DL-027）第八次明文附入——同样只存于仓库外 `~/.abyss_token`，未写入任何仓库文件 / 提交 / PR / 报告，建议立即撤销轮换**；**2027-01-02 M7-PROD-GATE 授权消息第十次明文附入（同样只存于仓库外 600 权限文件，未写入任何仓库文件 / 提交 / PR / 日志；令牌权限范围偏宽，建议改用细粒度 PAT）——请负责人核实并撤销轮换** | 负责人 |
| 8 | 归墟 P6 / L6 真机验收待执行（沙箱无设备） | 具备设备的维护者 |
| 9 | （已裁决并实施——DL-027 授权书：OPEN-6/7/8 分别按 C+B / A / A 口径落地，PR #479/#480；登记表 §6~§8 裁决记录在案）残留：① 审计有界性失败是否升格拒绝执行（A 方案）仍归负责人；② M7 能力位表达（C4）待裁 | 负责人裁决（残留两项） |
| 10 | **P11-F 真机验证台账 14 项全部 UNTESTED**（`docs/qa/test-plans/权限调度真机验证台账.md`；设备登记表为空）；Root 身份断言闭环 / daemon 启动 / Partial·UnknownState 真实触发在模拟器上亦不可验证 | 具备设备的维护者 |

## 6. 当前授权状态

- **第六授权书（2026-12-30《P6/P7 正式合并、双版本 Release 与发布后完整验收 · 最终执行授权书》）已全部执行完毕**：方案 A——#417 合并（`3dd4fe68`）→ 正式发布 **v0.12.172**；#418 集成 main、完整测试 / 37 步门禁 / 安全复审 + CI 4/4 后合并（`128333db`）→ 正式发布 **v0.12.173**；最终 main `971d6dd4` 验收通过。正式报告 `docs/reviews/PR/2026-12-30_P6-P7正式合并与双版本发布验收报告.md` 与 P8 准备材料随归档分支 `docs/p6-p7-release-acceptance` 提交（直接推送 main 会触发下一次正式发布，合并时机归负责人）。
- **最终授权（2026-12-29《P4/P5 最终自检修复、正式发布及 P6 全自主研发授权书》）已全部执行完毕**：B 方案合并（#416 → P4 分支 → #415 → main）+ 正式发布 v0.12.171 + 发布后验收 + 自动启动并完成 P6。
- 历史授权链（DL-006~DL-015）均已执行并归档。
- **P8-F 授权（2026-12-31《Abyss Tools · P8-F 正式重新实施与自主交付指令》）——✅ 已执行完毕（PR #424 合并 → v0.12.179）**：P8-F 由新账号 Agent 自 GitHub 最新 main 重新实施（非旧代码恢复）；沿用 P8 完整研发授权——自主编码 / 修复 / 测试 / 独立审查 / 创建 PR / 门槛全绿后自主合并；继续使用 Auto Release（不使用 `[skip release]`、不改签名 / Secrets / 发布触发策略）。明确禁止：重做 P8-A/B/D/E、启动 P8-C / P8-G / P9、扩大权限引擎生产操作范围、修改安全策略与发布体系。真机验证负责人无法提供：模拟器项由 Agent 与 CI 自主完成，真机项统一 UNTESTED。
- **当前 Agent 状态（2027-01-01，DL-027 执行完毕）：「P11-F 后续遗留收尾 + M7 准备」四工作包全部交付（F-POST-01~04 + 顺延四项 + M7 准入四件套 + 完整型路线图 v1.0），停在 M7 实施条件清单与下一阶段授权门槛前——M7 结论 CONDITIONAL（P11-G 立项须按 C1~C5 条件验收后另行授权；`adb-wireless-local` 恒零可执行）；P12/P13 由《完整型研发路线图》批次承载，无批次自动启动；未生成生产私钥、未配置生产信任根、未接入任何新真实执行后端。** 下一阶段入口 = 负责人按《完整型研发路线图》批次授权（B-4 目录扩表 / E 基建 / B-1 档案签发 / B-2 Shizuku / B-3 M7 条件清偿）。报告：`docs/reviews/PR/2027-01-01_P11后续收尾与M7准入正式报告.md`。
- **当前 Agent 状态（2027-01-01，DL-025 执行完毕）：P11-F 通过验收（授权书第八阶段 17 项全部满足；四个代码 PR 独立审查 + CI 全绿后合并；真机 UNTESTED 如实登记），停在下一阶段门槛前（授权书称 P11-G；路线图 §7 既定的 P11-G = OPEN-2 M7 ADB 无线调试后端独立批——编号与范围以负责人界定为准）——P11-G / P12 / P13 未授权，未启动；未生成生产私钥、未配置生产信任根、未接入未经批准的真实执行后端。** 下一阶段建议见《P11-F_最终验收报告.md》§3（真机验证批 / 待裁决项落地 / 第二真实后端准入材料）。报告：`docs/implementation/P11/P11-F_*`。
- **前状态（2027-01-01，DL-024 执行完毕）：P11-D 收尾核查通过；P11-E 路线图既定四项全部交付（#471 / #472 + 文档批）；停在 P11-F 门槛前——P11-F / P11-G / P12 / P13 未授权，未启动。**P11-E 范围内红线全程遵守（见 §3 P11-E 红线自检摘要）；遗留登记见 §3 P11-E 遗留行与《P11-E_实施报告.md》§8。下一阶段入口条件见 NEXT_STEPS §4。
- **前状态（2027-01-01，DL-024 执行中）：P11-D 收尾核查执行完毕（通过）；P11-E 已按授权自动启动，执行中。** 授权书《P11-D 收尾核查 → P11-E 自动启动授权》：P11-D 遗留全部解决 + 独立审查 / 测试门禁 / CI 通过即自动启动 P11-E；范围 = 路线图既定内容（钉选管理 UI / 回退可见性 UI / 审计不可丢 / Partial·UnknownState 会话扩展），不扩大；红线 = `PrivilegeClient` 唯一取权入口、`HostGrantGate` 统一授权入口、`allows()` 最终权限判定、不以 Shizuku / ADB 冒充 Root、不改 SELinux、不新增未经批准的真实 Root 执行通道、不生成 / 部署生产信任私钥与正式档案、真机不可验证项如实 UNTESTED；不含 P11-F / P11-G / P12 / P13。
- **前状态（2027-01-01，DL-023 终态）：P11-D 统一权限调度与后端选择系统完整研发授权执行完毕，停在 P11-E 门槛前。**（OPEN-3 裁决落库 + F-4 NOTE 关闭 + 签名档案机制 + 选择器 / 回退表 / 调度器 + 文档七件套全部合并；每个 PR 独立代码 / 安全审查、CI 5/5 绿；未触碰 P11-E～G / P12 / P13，未新增真实执行能力与 Root 写入；真机 UNTESTED。P11-E 入口条件 = 负责人明示授权 + P11-D 验收确认，见 NEXT_STEPS）
- **P11-D 授权（2027-01-01《Abyss Tools · P11-D 统一权限调度与后端选择系统完整研发授权书》）——✅ 已执行完毕（DL-023）**：OPEN-3 正式裁决（方案丙，EXEMPT 否决）落库 → F-4 四项 NOTE 逐项关闭 → 最小签名兼容档案机制（生产信任根未配置 = 未激活）→ 统一调度器 / 后端选择 / 安全回退 / 统一结果与审计 → 测试 + 两轮独立审查 → 自主 PR / 合并 / 正常 Auto Release → 文档七件套。
- **P11-C 授权（2026-12-31《Abyss Tools · P11-C 安全收口与 F-1～F-6 修复授权书》）——✅ 已执行完毕（DL-022）**：F-1～F-6 重新核实 → 根因 → 实际修复（生产代码 + manifest + 测试）；统一验证矩阵（注入 / 授权 / su 路径 / manifest / 六面回归）；每项 10 条关闭标准；独立安全审查（F-4 两轮）；自主修复/提交/PR/合并；正常 Auto Release；登记表与交接文档更新。全程红线遵守：GitHub 最新 main 唯一事实源（授权书历史基线已过时如实核实）、未重做 P8~P11-B、原始审计历史未删、真机项 UNTESTED 台账化。前态授权链：P11-B（DL-021）/ P11-A（DL-020）/ P11-0（本地批）/ DL-019 P10 / DL-018 P9 / P8 系列——均已执行完毕归档。未决归负责人：OPEN-1 PR #391 取舍；OPEN-2 M7 立项（P11-G）；OPEN-5 高危 DPM 排除；既有未决（P8-C / P8-G / N-ENG-002 扩面 / `Instrumented (emulator)` 必需与否 / PAT 撤销轮换【**P11-C 授权书第五次明文附入 PAT——建议立即撤销轮换**】/ P9+P10+P11 真机回填）。
- **P8 收尾 + P8–P15 路线 + P9 总授权（2026-12-31，DECISION_LOG DL-018）——✅ 四项全部执行完毕**：① P8 正式收尾（PR #426）→ ② P8–P15 完整路线（同 PR）→ ③ P9 基线审查与技术设计（同 PR）→ ④ P9 全阶段编码（PR #427 / #428 / #429 + 收尾文档批）；每批自主测试 / 修复 / 独立审查 / PR / 门槛全绿后合并 / 正常 Auto Release。红线全程遵守：未启动 P8-C / P8-G / P10–P15 编码，未扩大权限引擎生产操作范围，无证据字段保持 UNKNOWN，未降门禁，真机项 UNTESTED。

## 7. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-29 | 首版（工程档案批次快照）。 |
| 0.2 | 2026-12-29 | 独立审查修正（开放 PR 计数等）。 |
| 0.3 | 2026-12-29 | 全量更新：#403/#404/子仓合并后基线；签批包交付；准入 PASS 8 / PENDING 7。 |
| 0.4 | 2026-12-29 | 签批执行批次：代行裁决归档；准入 15/15 PASS；编码授权生效。 |
| 0.5 | 2026-12-29 | 编码完成批次：#406/#407 合并；P2-A 验收报告归档。 |
| 0.6 | 2026-12-29 | P2-A 独立验收批次：基线更正 v0.12.164 / main `787c6bfe`；6 处漂移修正。 |
| 0.7 | 2026-12-29 | P3 完成收尾批次：基线 v0.12.167 / main `9b76a3f3`；§4 更新为 P3 终态（准备/准入/编码/验收全 PASS）；下一步待负责人授权 P2-B/P4/P5。 |
| 0.8 | 2026-12-29 | P2-B 完成收尾批次：基线 v0.12.169 / main `98425bb7`（PR #413 合并 `24f984df`）；§4 更新 P2-B 终态（SPI/注册表/六级/状态机/验收全 PASS）；P4 依赖就绪 + 可执行清单见 P2-B 最终验收报告 §6。 |
| 0.9 | 2026-12-29 | P4/P5 发布批 + P6 批：基线 v0.12.171 / main `80c4f565`（#415 含 #416 合并 `3ced70fa` + bump）；正式发布完成（Release 验收 12/12）；§2 增 PR #417（开启未合并）；§4 终态全表（发布 ✅ / P6 ✅ / P7 ⛔ 未授权）；总体交付报告归档。 |
| 0.10 | 2026-12-29 | 第二授权书批：P6 最终独立审查 PASS（D-R1 修正）；P7 拆分批完成（UI 三件 9,640 行 → 19 文件 + R4 全仓收口，PR #418 开启未合并；PROJECT_ROADMAP 0.4 同批刷新）。**联合审查修正（F-J1）：P7 批交接文档更新曾因锚点缺失静默失效，本版以 #417 版为基重建。** |
| 0.11 | 2026-12-30 | 第六授权书合并批（执行中）：基线 v0.12.172 / main `99376c72`；#417 合并 `3dd4fe68` + 正式发布 v0.12.172 验收 12/12；#418 集成 main 并消解两份交接文档冲突（#418 版经逐行语义核对为 #417 版的信息超集，叠加本轮事实；仅省略两处「任务书第 9 项」出处字样）。**测试口径更正：历史「全量 N/N」为 22 / 13 模块子集计数；CI 的 `./gradlew test` 覆盖全部含测试模块，本轮本地回归改用 CI 同款命令。** |
| 0.12 | 2026-12-30 | 第六授权书完成态：基线 v0.12.173 / main `971d6dd4`；#418 合并 `128333db` + 正式发布 v0.12.173 验收通过；最终 main 验收（60 模块 3,499 例 + 37 步门禁）；§2 移除 #418；§6 更新为执行完毕、停在 P8 门槛前。 |
| 0.13 | 2026-12-30 | P8 启动（第七授权书）：归档 PR #419 合并 → v0.12.174；P8-A AbyssRoot 拆分完成（详见 §4 行）；测试基线 3,499 → 3,513 例。 |
| 0.14 | 2026-12-30 | P8-D 完成：R4 收紧 + 5 仓重放同步（台账漂移清零 + 3 处事实重记）；v0.12.175 发布（P8-A 合并触发）。 |
| 0.15 | 2026-12-30 | P8-B 完成：publish_release.py 拆分（六模块 + 门面）+ 自测边界 9 例（174 绿）；file_size 白名单销记（超长文件债务清零）；v0.12.176 发布（P8-D 合并触发）。 |
| 0.16 | 2026-12-30 | P8-B 合并 #422（`ef7bd011`）→ 发布 v0.12.177；P8-E 三件预防性拆分完成。 |
| 0.17 | 2026-12-31 | P8-F 批次：基线更正为 main `dd206cda48` / v0.12.178（API 实查）；P8-E 合并与发布链补记；§4 新增 P8-F 行；§5 第 7 项补记 PAT 明文再现；§6 更新 P8-F 授权与未决项。 |
| 0.18 | 2026-12-31 | P8-F 完成态：PR #424 合并 `588c49e4` → Auto Release run `52826794155` → v0.12.179 / code 348（main `9fca1a877e`）；§4 P8-F 行终态；§6 授权执行完毕与未决项；正式报告入库。 |
| 0.19 | 2026-12-31 | P8 收尾批（DL-018）：基线更正 v0.12.180 / `49c0fb39`（#425 归档批触发）；子仓 SHA 刷新；§4 新增 P8 收尾 / P8–P15 路线 / P9 审计与设计 / P9 编码（执行中）四行；§6 登记 DL-018 与执行中状态；§1 补 CI 检查集 5 作业。 |
| 0.20 | 2026-12-31 | P9 完成态（DL-018 执行完毕）：基线 v0.12.184 / `a5ba8e852598`；§3 新增 P9 执行批（#426～#429）；§4 P9 编码行终态 + 测试报告 / 安全审查 / 真机 UNTESTED 三行；§5 第 7 项补记 PAT 第三次明文出现；§6 更新为四项执行完毕、停在 P10 门槛前。 |
| 0.21 | 2026-12-31 | P10 启动（DL-019）：快照头追加 P10 执行中说明与基线核实（main `7fcb568f` / v0.12.185）；§6 当前状态改 P10 执行中。 |
| 0.22 | 2026-12-31 | P10 完成态（DL-019 执行完毕）：快照头改终态（合并链 + 验收报告）；§6 当前状态改停在 P11 门槛前。 |
| 0.23 | 2026-12-31 | P11-0 完成态（审计与设计授权执行完毕，本地交付批）：§1 基线刷新 v0.12.191 / `83b02f649ebc` / 360（API 实查）；§2 补 #391 冲突面标注；§3 新增 P10 执行批与 P11-0 批；§4 新增 P10 / P11-0 行；§6 改停在 P11 编码门槛前 + OPEN 项与 PAT 第四次明文提醒；本版本随 P11-0 交付文档本地提交，**待 P11-A docs PR 授权后入库**。 |
| 0.24 | 2026-12-31 | P11-A 完成态（DL-020 docs PR 批）：快照头改 P11-A 终态（三段历史叠加）；§3 新增 P11-A 批表（交付件/规格修订/安全跟踪/批次重排）+ P11-0 批标注「已随批入库」；§6 改停在 P11-B 门槛前（准入链 ① 完成②③④ 归负责人）；0.23 行「待入库」状态闭环。 |
| 0.25 | 2026-12-31 | **P11-C 完成态（DL-022 安全收口批）**：快照头改 P11-C 终态（F-1～F-6 全 CLOSED + 合并/发布链 + 竞态如实登记）；§1 基线刷新 v0.12.202 / 371 与 38 步门禁口径、737/737 三模块计数；§3 新增 P11-C 批表（#445～#449 + 本批）与红线自检摘要；§5 第 7 项补记 PAT 第五次明文；§6 改停在 P11-D 门槛前（准入条件四项列明）；本文件随 P11-C 文档批入库。 |
| 0.26 | 2027-01-01 | **P11-D 启动（DL-023）**：快照头增 P11-D 启动行（基线核实零漂移 + OPEN-3 裁决落库批 1 摘要）。 |
| 0.27 | 2027-01-01 | **P11-D 完成态（DL-023）**：快照头改 P11-D 终态；§3 新增 P11-D 批表（#451～#458 + 本批，发布链与竞态如实登记）；§6 改停在 P11-E 门槛前；OPEN-3 已裁决并实施、生产信任根待批。 |
| 0.28 | 2027-01-01 | **P11-D 收尾核查完成 + P11-E 启动（DL-024）**：快照头改收尾核查摘要（#458 红灯根因 = 测试替身线程安全缺陷，PR #469 修复 → v0.12.213 / 382）；§1 基线 v0.12.213 / 382、main 链补 #469；§3 新增收尾核查批表并回填文档批 #461 合并提交与版本；§6 当前状态改 P11-E 执行中。 |
| 0.29 | 2027-01-01 | **P11-E 完成态（DL-024 执行完毕）**：快照头改 P11-E 终态（四项交付 + 合并链 #471 `40d9d7d5` → #472 `4ae80ad8` + 测试计数 + 红线自检 + 遗留）；§1 基线刷新 v0.12.216 / 385、main 链补 P11-E 与收尾文档批 #470；§3 新增 P11-E 执行批表并回填收尾文档批合并提交与版本；§5 第 7 项补记 PAT 第六次明文；§6 改停在 P11-F 门槛前。 |
| 0.30 | 2027-01-01 | **P11-F 完成态（DL-025 执行完毕）**：快照头改 P11-F 终态（门禁修复 + 批 1～3 + 文档批的合并链与版本、测试计数、红线自检、遗留与待裁决项）；§1 基线行回填（v0.12.221 / 390；P11-E 文档批终值 v0.12.217 / 386）；§3 新增 P11-F 批表；§5 增 2 行（待裁决项、真机台账）；§6 改停在 P11-G 门槛前。 |
| 0.33 | 2027-01-01 | **「M7 合并后核查与生产准入验收」完成态（DL-028）**：快照头新增 M7 核查终态段（C1 PASS 含 P0 修复 / C2 PASS / C3 PARTIAL / C4 PASS / C5 PASS 含残留；准入 CONDITIONAL 终裁归负责人）；修复链 PR #491 合并 `a5b42a11` → v0.12.231/400；真机台账新增 M7-T1～T-8；PAT 第九次提醒（授权书末尾明文附入）。 |
| 0.32 | 2027-01-01 | **「P11-F 后续 + M7 准备」完成态（DL-027）**：快照头新增终态段；§3 新增本批表（#479/#480/#481/#483 全部合并 → v0.12.223～.226 / 392～395；文档批终值以 API 实查为准）；§5 第 9 项改已裁决落地（残留两项登记）+ PAT 第八次提醒；§6 改停在 M7 实施条件与新路线图授权门槛前；androidTest 计数勘误 33→37（PR #484 独立事实核对发现，CI 日志 + @Test 计数双证）。 |
| 0.31 | 2027-01-01 | **P11-F 文档批独立事实核对修正**（只读代理逐条对照 GitHub / 源码 / 提交后）：§3 P11-E 文档批行回填（#473 `35386638` → v0.12.217 / 386）并标注 P11-E 遗留已随 P11-F 关闭；P11-F 红线证据枚举补 `NexusConsoleMapper`；#474 审查记录说明；快照头「本地测试能力」改为如实（切片脚本未入库）；「季节」更正为「季度」；§6 下一阶段编号口径注记。 |
| 0.34 | 2027-01-01 | UI 线补登（液态玻璃导航栏实验版，PR #501，LG-NAV-001）：§2 开放 PR 表新增 #501 行（CI 5/5 绿 / 真机未验收 / 未获合并授权），#496 行标注已于 2027-01-01 合并（归档行保留）；其余段落未改——§1 基线行未随并行线刷新，终值以 API 实查为准。记录见 `docs/implementation/UI/`、`docs/handover/sessions/2027-01-01_液态玻璃导航栏实验版.md`。 |
| 0.38 | 2027-01-02 | **M7-PROD-GATE 收口（DL-032）**：首版登记（头部终态段 + 真机 / FG / 信任根状态口径）→ 头部新增终态段（FG-2 实产物字节扫描 PASS 技术判定 / FG-1 草稿 / FG-4 补齐 / 签名审批清单 / 真机全 UNTESTED / 独立复审 PASS / PR #526·#530·文档批开启待合并——main 红灯阻塞登记）；§1 基线刷新 main `dca91d7c`（红灯）；§5 第 7 项 PAT 第十次提醒；收口更新：PR #526 → `52f4bbc2`（v0.12.255 / 424）、PR #530 → `4aa2d892`（v0.12.258 / 427）合并；CI 首跑红灯根因（许可证据依赖缓存布局）与修正；DL-031→DL-032 避让；main API 30 抖动登记 |
| 0.36 | 2027-01-02 | **DL-029 合并后协议安全收尾**（PR #522 合并 `72638241` → bump `ad81dac1` → v0.12.249 / 418）：头部段改为 #518 已合并（merge `3ca944b3` / Run 1613）+ 收尾摘要；§1 基线刷新（main `ad81dac1` / v0.12.249 / 418 / CI 10 作业）；§3 新增收尾批与 #518 批；六版本回归 Run 1616；真机 UNTESTED / FG PENDING / M7 CONDITIONAL 不变 |
| 0.35 | 2027-01-01 | PR #501 CI 证据回填：五作业全绿（run 53162811247，已变基到 main `3b5b123f`）。 |
| 0.36 | 2027-01-02 | UI 线补登（透传态显示与功能页一致性，PR #520，LG-WP-001 / LG-UI-002）：§2 开放 PR 表新增 #520 行（CI 5/5 绿 / 真机未验收 / 未获合并授权）；#501 行标注已于 2027-01-01 由负责人账号合并（merge `7548eea3`，归档行保留）；其余段落未改——§1 基线行未随并行线刷新（撰写时 API 实查 main `c71e0923` / v0.12.245），终值以 API 实查为准。 |
| 0.37 | 2027-01-02 | PR #520 CI 证据回填：五作业全绿（run 53180800422）。 |
| 0.38 | 2027-01-02 | UI 线补登（液态玻璃导航栏光学重设计与初始主题强调色，PR #527，LG-NAV-002 / LG-ACC-001）：§2 开放 PR 表新增 #527 行（CI 见实施记录 / 真机未验收 / 未获合并授权）；#520 行标注已于 2027-01-02 由负责人合并（merge `56ff4769`，归档行保留）。其余段落未改——§1 基线行未随并行线刷新（撰写时 API 实查 main `8daf1195` / v0.12.251 / 420），终值以 API 实查为准。 |
| 0.39 | 2027-01-02 | PR #527 续：基线变更为 `12b148786f`；第九轮 CI 全绿（run 53291538205 attempt 2）；独立只读审查处置；合并授权 DL-033（执行中，合并记录待回填）。 |
| 0.40 | 2027-01-02 | PR #527 已合并（`2dcfa855` → v0.12.264 / 433，DL-033 已执行完毕）；§2 新增 #542 行（更多设置与新特性，DL-034 ①，未合并）；头部补续条。 |
| 0.41 | 2027-01-02 | #542 CI 证据回填：第二轮全绿（run `53305150967`）。 |
