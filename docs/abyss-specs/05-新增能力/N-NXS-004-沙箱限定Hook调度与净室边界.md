# N-NXS-004 · 沙箱限定 Hook 调度与净室边界

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 归墟引擎）  
> 状态：**已合并（调度骨架 PR #257 已合并；Hook 后端待 FG-1～FG-5 清闸；真机待验）** ｜ 优先级：**P0** ｜ 里程碑：**M2** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.12.27 / versionCode 196** ｜ 编制日期：**2026-12-12**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-NXS-004` |
| 所属域 | 新增能力 · 归墟引擎 |
| 承载形态 | `:app/.../nexus`（调度与策略）+ `:core:privilege`（纯 JVM 作用域判定） |
| 当前状态 | 已合并（调度骨架 PR #257 已合并；Hook 后端待 FG-1～FG-5 清闸；真机 hook 触发待验证） |
| 优先级 / 里程碑 | P0 / M2 |
| 标签 | 沙箱限定 · spawn-only · 净室 · 许可闸门 · XStealth 不移植 |

## 1. 目标与范围

把「进程内 Hook」限定在**隔离空间内的目标进程**：只允许 spawn-only（目标进程由归墟拉起并注入），绝不触碰 `system_server` / `zygote` / 已运行进程；本规格同时定义净室边界与五道 S0 许可闸门（FG-1～FG-5）。Hook 后端本批次只做**策略、调度与证据链**，不移植任何上游二进制或隐身能力。

## 2. 现状锚点

- `core/shell/.../ShizuposedProbe.kt` / `ShizuposedStatus.kt`：三探测面（包可见性 / Provider 可解析 / 线程名前缀），五态归约；诚实边界「主壳非 Xposed 模块，不猜状态 Provider 列含义」。
- `docs/LINUX_RUNTIME_HOST.md §5`：已登记不能 hook `system_server` / `zygote` / 已运行进程。
- `N-SBX-001`（沙箱 Hook 层）：FR-001 隔离空间、FR-005 失败如实回退。
- `AGENTS.md` §5：`core/*` 纯 JVM；Android 依赖一律隔离在接口后面。

## 3. 净室边界（S0 阻断式前置）

### 3.1 五道闸门

| 闸门 | 判据 | 证据产物 | 签字 |
|---|---|---|---|
| FG-1 | 取得作者对 UGRL §3(a) 的书面解释，明确「内置净室实现」是否落入禁止范围 | `legal-ugrl-§3-opinion.md` | 用户＋法务 |
| FG-2 | 主 APK 与构建依赖图中 GPL 字节数 = 0（含运行时下载再 exec 路径静态扫描） | `cleanroom-bytescan.json` | 安全＋发布 |
| FG-3 | Pine / Amiru / CallSite 后端许可逐仓核对完成并登记 | `third-party-license-matrix.md` | 安全 |
| FG-4 | 分文件 `LICENSE` / `NOTICE` 与致谢清单过审，产品命名无上游品牌词 | `notice-review.md` | 法务＋架构 |
| FG-5 | `CleanRoomManifest` 对每个 N-NXS 规格登记 origin / method / reviewer | `cleanroom-manifest.json` | 架构 |

**FG-1～FG-5 全部为真才准进入 Hook 后端实现**；否则只保留规格与调度骨架，不产出可发布 Hook 产物。V-016 为 P0，缺一即红灯，不接受「后续补齐」。

### 3.2 净室实现纪律

| # | 纪律 | 门禁落点 |
|---|---|---|
| 1 | 上游仓库只作「行为规格参考」，不得逐行翻译、不得复制目录结构或命名 | `spec_lint` + 人工评审 |
| 2 | 不引上游 AAR / jar / so / 子模块，不进 Gradle 依赖图 | 依赖图扫描 |
| 3 | 不捆绑任何上游可执行文件，不以「运行时下载再 exec」绕过 | 产物扫描 + `FetchHostPolicy` 白名单 |
| 4 | 对外文案只写「协议行为一致」，不写「内置 X」 | `ui_text_budget` 白名单 |
| 5 | 每个实现 PR 附 `CleanRoomManifest` 条目 | CI artifact 校验 |
| 6 | `targetSdk` 钉 28；Hook / native / hidden API 方案不得诱导升 targetSdk | `pr_guard` R3 |
| 7 | **XStealth 类隐身能力不移植** | 与 UGRL「未授权测试」条款冲突 |

### 3.3 本批次明确不做

- 不移植 XStealth（未授权即不响应、隐藏自身）能力。
- 不做 `system_server` / `zygote` 注入，不做全局 Hook。
- 不实现 libxposed 102 API 面（`HookBuilder.setId` / `replaceHook`），列为后续阶段。
- 不引入 Pine / Amiru / CallSite 二进制；许可未核对前不实现后端。
- 不承诺「100% 可用」；所有 hook 触发必须以证据为准（`N-NXS-004` FR-008）。

## 4. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | `HookScope{targetPkg, sandboxOnly, forbid}` 纯 JVM 判定；命中 `forbid` 即拒绝并落审计。 |
| FR-002 | 默认 `forbid = {system_server, zygote, :remote, com.android.systemui}`；`sandboxOnly = true`。 |
| FR-003 | 只允许 spawn-only：目标进程必须由归墟拉起；已运行进程一律拒绝。 |
| FR-004 | 作用域校验顺序：包名非空 → 不在禁止集合 → sandboxOnly → 目标属于隔离空间 → 未运行。 |
| FR-005 | 拒绝原因必须是人话枚举（`FORBIDDEN_PROCESS` / `NOT_SANDBOX` / `ALREADY_RUNNING` / `EMPTY_PACKAGE`），不得吞错。 |
| FR-006 | spawn 证据：`marker` 文件或 `pidAlive` 二者至少一项成立才报成功；等待窗口默认 1500ms。 |
| FR-007 | hook 状态扇出：`HOOKED` 必须由 hook-fire 证据确认，不得由线程名前缀推断。 |
| FR-008 | 任一环节失败 → 回退未生效并如实提示（`N-SBX-001` FR-005），绝不静默降级成成功。 |
| FR-009 | `NexusHookScheduler` 只做调度与证据，不包含 native 注入实现；native 后端须单独立项并过 ADR。 |
| FR-010 | 所有拒绝与失败落 `DiagnosticsLog.Kind.NEXUS` + `SessionLog`；日志不含目标 App 的私有数据。 |

## 5. 契约与算法

```kotlin
enum class HookDenyReason { EMPTY_PACKAGE, FORBIDDEN_PROCESS, NOT_SANDBOX, ALREADY_RUNNING }

data class HookScope(
    val targetPkg: String,
    val sandboxOnly: Boolean = true,
    val forbid: Set<String> = DEFAULT_FORBID,
) {
    companion object {
        val DEFAULT_FORBID = setOf("system_server", "zygote", ":remote", "com.android.systemui")
    }
}

data class SpawnEvidence(
    val markerPath: String?,
    val pidAlive: Boolean,
    val windowMs: Long = 1_500L,
)

interface HookPolicy {
    fun evaluate(scope: HookScope, isSandboxTarget: Boolean, isRunning: Boolean): HookDecision
}

sealed interface HookDecision {
    data class Allowed(val scope: HookScope) : HookDecision
    data class Denied(val reason: HookDenyReason, val detail: String) : HookDecision
}
```

**算法**：

```
evaluate(scope):
  if scope.targetPkg.isBlank()            -> Denied(EMPTY_PACKAGE)
  if scope.targetPkg in scope.forbid      -> Denied(FORBIDDEN_PROCESS)
  if scope.sandboxOnly && !isSandboxTarget -> Denied(NOT_SANDBOX)
  if isRunning                            -> Denied(ALREADY_RUNNING)
  else                                    -> Allowed(scope)
```

`NexusHookScheduler.spawn(scope, evidenceProvider)`：

```
decision = policy.evaluate(...)
if Denied -> audit + return failure
bootstrap -> wait window -> evidence(marker || pidAlive)
if evidence -> success + audit
else -> failure + audit（绝无「无证据也算成功」）
```

## 6. 验收用例

| 用例 | 断言 |
|---|---|
| V-013 | 空包名 / 禁止进程 / 非沙箱 / 已运行四类均被拒，原因枚举正确 |
| V-014 | `HookScope.forbid` 命中即拒绝并落审计；`system_server` / `zygote` / `:remote` 全覆盖 |
| V-015 | 无 marker 且 pid 不存活时返回失败；有证据才成功 |
| V-016 | 五道 S0 闸门证据齐全才允许发布；缺一即红灯 |
| V-016b | 构建依赖与产物扫描无 GPL 二进制、无上游字节 |
| V-021 | XStealth 相关符号在代码中零出现（静态扫描） |

## 7. 回滚点

| 编号 | 触发 | 动作 |
|---|---|---|
| RP-N5 | 作用域越界 / hook 未触发 / 许可闸门未清 | 关闭 `nexus_hook_enabled`，如实提示未生效；保留审计 |
| RP-N5b | 证据链缺失 | 回退到「仅调度、不注入」的骨架态 |

## 8. 与既有规格的边界

- `N-SBX-001` 继续定义隔离空间本身；本规格只定义 Hook 作用域与调度，不重复实现沙箱。
- `ShizuposedProbe` 继续负责「环境是否像 Hook 环境」的探测；归墟的 `HOOKED` 状态只由 hook-fire 证据驱动，两者不混用。
- `N-APP-003` / `LIN-005` 的授权点迁移见 `N-NXS-002`；本规格不另设授权动作。
