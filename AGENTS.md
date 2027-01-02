# AGENTS.md —— 深渊工具工程纪律（给人类与 AI 协作者）

> 本文件对齐 Android-Guru-Agent 的工程纪律传统：AI 参与开发时同样受
> 约束。改代码前先读完本文件。

## 模块纪律

1. **业务 UI 禁止直接散落玻璃 API** —— 一律经由 `core:designsystem` 的
   `glass` 包（`AbyssGlassSurface` / `AbyssGlassBottomBar`）。底层库
   （vendor:backdrop）替换时只改 glass 包，业务组件零感知。
2. **远端数据一律走 `UiState` 三态**（Loading / Error / Data），禁止
   「加载中显示假数据」。网络层出口统一 `Result → toUiState()`。
3. **版本比较只用 `core:common` 的 `SemVer`** —— 全仓禁止手写
   `split(".")` 式版本比较。
4. **渠道 URL 只认 `AbyssChannels`** —— 禁止在业务代码里硬编码
   raw.githubusercontent 地址。**运行时 URL 一律过白名单**（拉取域走
   `FetchHostPolicy`，插件索引 / 补丁条目走 `ChannelPolicy`）—— 不合规
   URL 就地拒绝，绝不「拉到什么用什么」。
5. `core:update` / `core:plugin` / `core:common` / `plugin-sdk` 保持
   **纯 JVM**（可单测、CI 零 Android 依赖）：Android 侧依赖（Context /
   PackageManager）一律隔离在接口后面（如 `ApkInstallGateway`）。
   `core:shell` 同纪律：Shizuku AAR 只进网关实现，指令编排
   （ShizukuCommands）零 Android 依赖可单测。
6. **手动 DI（ServiceRegistry）**：框架期不引 Hilt/KSP/kapt —— 新依赖
   先问「能不能用接口隔离」。**唯一例外（ADR-026）**：KSP 只用于 `:app` 的
   AppFunctions（Android MCP）元数据生成（`@AppFunctionDeclaration` 只能在编译期
   由官方处理器生成清单，无法用接口隔离替代）；不引入 Hilt / kapt，其他模块仍禁止 KSP。

## 归墟引擎纪律（N-NXS / ADR-020）

1. **全 App 唯一取权入口**：feature 页面不得自行持有授权动作；取权只能经
   `PrivilegeClient`（`:core:privilege`），`ShellGateway` 门面内部经它取权。
   静态门禁：`tools/nexus_invariant_gate.py`。功能页的 `ShellGateway` 注入只认
   `registry.nexusShellGateway`（I-10：`ui/` 下 `registry.shellGateway` 零容忍，
   双壳成对改）；feature 后台组件（Receiver / Service）一律经 `core:shell` 的
   `ShellGatewayHub.gateway()` 取宿主装配的同一份「内置优先」门面，零
   `ShizukuShellGateway` 直连（I-11 / ADR-024：直连即红，宿主未调用
   `ShellGatewayHub.install` 也红）。
2. **放行公式不变**：`PrivilegeSnapshot.allows(required)` 是唯一放行分支；
   Provider 排序只影响「先问谁」，禁止「活跃 Provider」硬判定短路。
3. **Provider 七变体**：`ABYSS_NEXUS` 能力位只标 `BASELINE_CAPS`；
   `FOLLOW_STARTUP` / `PERSISTENT_CONFIG` 未真机实测不得声明（Q-25）。
4. **starter 红线**：`app_process` 必须继承 `BOOTCLASSPATH`、仅 unset
   `CLASSPATH`；差异集合必须 ⊆ `{CLASSPATH}`；缺失时走 `.pb` 回退，失败拒绝启动。
5. **AIDL 唯一**：归墟契约与 `@Parcelize` 数据类只落
   `core/linux-runtime/src/main/aidl`（N-LANG-001 §3.1 唯一白名单目录）；
   `tools/nexus_aidl_gate.py` 守卫，禁止第二副本与反射替代。
6. **净室**：不引上游 AAR / jar / so / 子模块，不捆绑可执行文件，不移植
   XStealth；FG-1～FG-5 未清不得发布。
7. **审计**：取权 / 签发 / 吊销 / 作用域拒绝 / starter 失败落
   `DiagnosticsLog.Kind.NEXUS` + `SessionLog`；终端输入明文不入日志。
8. **授权点唯一**：会话令牌（`SessionGrant`）的签发与续签必须经授权点桥
   `HostGrantGate`。授权模式由能力提供方的 `shizuku.ownAuth` 声明推导；
   双读窗口（`NexusMigration`）之外，仍自行持有授权的提供方一律 fail-closed。
   静态门禁：`nexus_invariant_gate.py` I-9。
9. **内置优先的执行通道**：功能页只认 `registry.nexusShellGateway`。归墟常驻
   服务就绪（Ready + Binder 存活 + 自报 NEW_PROCESS）时命令经
   `NexusShellGateway` 在常驻服务内执行，与 Shizuku 无关；未就绪、或命令在
   送达前被归墟拒绝，才回落到 Shizuku 兼容通道，已送达的命令不自动重跑。
   `INexusRuntime.exec` 只认含 NEW_PROCESS 的有效 grant，且 Binder 调用方 uid
   必须等于 grant.uid。`SHIZUKU_SHELL` 的语义是「有 shell 级执行通道」，
   归墟就绪时同样成立。
10. **统一特权通道与授权闭环**（ADR-025）：界面门禁只认 `rememberShizukuStatus`
   折出的有效状态（`core:shell` 的 `PrivilegeChannel`），功能页不得自行拼
   「Shizuku 未运行」类文案（文案集中在 `PrivilegeChannel`，按实际通道说话）；
   后台组件用 `ShellGatewayHub.isReady()`。归墟授权只经 `NexusDaemonBackend`
   的 SPI 走权限引擎相位（激活 → `id` 读回断言 → AUTHORIZED），身份断言只经
   归墟自己的执行通道、不回落 Shizuku；daemon 侧身份以 `Binder.getCallingUid()`
   经系统反查为准（`NexusServiceManager.resolveCaller`），客户端自报身份只做
   一致性比对。常驻服务的 Binder 经宿主 `NexusBinderProvider` 交接（`call` +
   `Bundle`），不挂 ServiceManager——正式版系统 SELinux 拒绝 shell 域 `addService`
   （ADR-027）。设备端启动脚本必须让 adb shell 会话立即结束：由顶层 shell 直接
   派生后台作业，禁止用带重定向的子壳包裹常驻服务。AIDL 新增方法须同步 `nexus_aidl_gate.py` 与
   `AidlContractSurfaceTest` 冻结集。

## 数据契约纪律（fail-closed）

- 坏 JSON / 坏版本号 / 路径穿越 / 签名不符 → **一律拒绝并给人话错误**，
  绝不猜测、绝不静默降级成「当作成功」。
- 补丁应用必须**备份 → 应用 → 失败回滚**（`ZipPatchApplier` 语义）。
- 测试夹具（`src/test/resources`）即通道契约镜像：`tools/validate_manifests.py`
  在 CI 里校验夹具，防手写漂移。

## 提交纪律

- Conventional commits + 中文描述：`feat(core:update): 补丁引擎 …`。
- **完成一部分就写入仓库**：小步提交，每个提交自洽可读。
- CI 红灯不合并；合并判决唯一事实源是 GitHub Actions。N-ENG-001 起提供
  `tools/local_gate.sh` 本地等价复现（CI `manifests` 任务直接调用该脚本
  `--jvm` 模式，两侧共用同一入口），但本地绿灯不构成合并依据。

## 工具链（勿单独升降）

Kotlin 2.5.0 / AGP 9.1.1 / Gradle 9.3.1 / Compose BOM 2026.12.00 /
JDK 17 / compileSdk 37 / minSdk 26 / targetSdk 28（钉 28：终端引擎的
SELinux 红线，见 app/build.gradle.kts 注释）。升降版本须整组联动并过
全量 CI。版本矩阵源自 Android-Guru-Agent 已验证组合。

## 仓库矩阵

- 开发仓（本仓）→ 发布仓 `Abyss-Tools-Release`（version.json 等）→
  客户端；插件中心 `Abyss-Plugins`（plugins.json）→ 四个引擎级
  `abyss-plugin-*` 插件仓（应用构建器 / 病毒拦截 / Linux 运行环境 /
  手机变服务器 —— v0.8.0 起分界收紧，历史上的十三个轻量插件仓已归档）。
- 插件侧改动：先改插件仓（含其 CI 校验），再同步插件中心索引。
- 模块仓库 `Abyss-Modules`（anurjs 注册表 `registry.json` + `.minisig`）→
  App「脚本 → 模块仓库」；作者侧配套：模板仓 `anur-module-template`、
  示例仓 `anur-module-example`、生态主页 `abyss-tool.github.io`（纯 GitHub，
  无服务器：索引 raw + 签名、包 Releases、目录 Pages、投稿 Issue 表单 + 机器人）。注册表契约（anur-registry-v1）两侧同构：
  仓库侧 `tools/registry_common.py` ↔ 宿主侧 `core:anur` 的 `AnurRegistryPolicy`，
  改字段须两侧同步并以仓库 CI 的 `--cross-check` 为准。

## 工程档案与交接（2026-12-29 起）

- 工程过程文件（决策 / 审查 / 蓝图 / 交接）长期归档于 `docs/`（project /
  decisions / implementation / reviews / qa / releases / handover / archive）。
- 新会话接手先读 `docs/handover/RECOVERY_GUIDE.md` → `CURRENT_STATE.md` →
  `NEXT_STEPS.md`；归档与会话结束规则见 `docs/handover/AGENT_RULES.md`。
- 授权边界：文档 PR 合并 ≠ 编码授权；不得代替负责人批准 / 签署。

## 界面语言

面向中文极客用户：UI 文案中文；代码标识符 / 注释英文为主、关键决策
点中文注释（解释「为什么」而不是「是什么」）。
