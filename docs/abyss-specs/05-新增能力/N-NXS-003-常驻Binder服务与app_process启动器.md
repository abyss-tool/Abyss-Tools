# N-NXS-003 · 常驻 Binder 服务与 app_process 启动器

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · 归墟引擎）  
> 状态：**已合并（代码 PR #256/#257/#258 已合并；真机待验，见 `QA-009`）** ｜ 优先级：**P0** ｜ 里程碑：**M1** ｜ 承载形态：**主壳内置** ｜ 基线：**v0.12.27 / versionCode 196** ｜ 编制日期：**2026-12-12**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-NXS-003` |
| 所属域 | 新增能力 · 归墟引擎 |
| 承载形态 | `:app/.../nexus`（Android 实现）+ `core/linux-runtime/src/main/aidl/com/abyss/tools/nexus`（AIDL 唯一落点） |
| 当前状态 | 已合并（代码 PR #256/#257/#258 已合并；真机待验，见 `QA-009`） |
| 优先级 / 里程碑 | P0 / M1 |
| 标签 | abyss_nexusd · BOOTCLASSPATH · Binder · AIDL · 死亡回收 |

## 1. 目标与范围

提供一个由 `app_process` 拉起的常驻 Binder 服务 `abyss_nexusd`，作为归墟的 L0 特权进程；它继承 shell/root 身份、保留 `BOOTCLASSPATH`、只 unset `CLASSPATH`，对 App 侧暴露 `INexusRuntime` 契约。本规格覆盖启动环境、状态机、AIDL、死亡回收、激活矩阵与失败语义。

## 2. 现状锚点

- `core/shell/.../ShizukuShell.kt`：当前依赖外部 Shizuku binder，客户端 `Shizuku.pingBinder()` + `checkSelfPermission()`；`ShizukuMonitor` 挂 binder 生死与授权结果。
- `app/.../linux/LinuxRuntimeBrokerService` + `core/linux-runtime` AIDL：Binder 中介范式、死亡回收、grant 续签、uid→包名+签名反查。
- `docs/LINUX_RUNTIME_HOST.md §6`：已登记「主壳保留逐字 AIDL 副本、两份需人工同步」的缺陷。
- `ShizukuMonitor.ensureInit`：Sui（Root 集成）需在进程早期显式挂载。

## 3. 工程红线

### 3.1 BOOTCLASSPATH 继承

`app_process` 启动 Java 运行时要求 `BOOTCLASSPATH` 非空。ShizuPosed 的公开实测记录显示：清空 `BOOTCLASSPATH` 会触发 ART `Runtime::ParseOptions` 的 `BOOTCLASSPATH must not empty` SIGABRT。因此 starter 的环境处理被钉为三步：

1. `readEnv`：读取当前进程的 `BOOTCLASSPATH` / `CLASSPATH` / `DEX2OATBOOTCLASSPATH`；
2. `preserve`：保留 `BOOTCLASSPATH`（与 `DEX2OATBOOTCLASSPATH`，若存在）；**只** unset `CLASSPATH`；
3. `spawn`：以 `app_process /system/bin --nice-name=abyss_nexusd` 拉起，`-Djava.class.path=<本 APK 路径>` 指向自身 APK。

**差异集合必须 ⊆ `{CLASSPATH}`**。若当前 shell 没有 `BOOTCLASSPATH`，才允许解析 `/apex/com.android.art/etc/classpaths/bootclasspath.pb` 与 `/system/etc/classpaths/bootclasspath.pb`，并同步 `DEX2OATBOOTCLASSPATH`；解析失败即拒绝启动（`EnvMissing`），绝不带空值硬启。

### 3.2 targetSdk 红线

`targetSdk` 钉 28。starter、Hook、native 方案不得诱导升 targetSdk；Android 15/16 适配靠 compileSdk 37 + 逐版本行为适配（`ADR-003` / `SEC-007`）。

### 3.3 不做 root 提权

归墟不自带提权、不绕过 SELinux、不伪造 attestation。它只在上游已提供 shell/root 身份时启动；普通 App 身份下如实提示「需要 ADB 或 Root 激活」。

## 4. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | `BootEnv` 纯逻辑：`preserved` / `removed` 集合可断言；`removed ⊆ {CLASSPATH}` 且 `BOOTCLASSPATH ∈ preserved`。 |
| FR-002 | 缺失 `BOOTCLASSPATH` 时走 `.pb` 回退解析；解析失败返回 `EnvMissing`，不得启动。 |
| FR-003 | starter 以 `app_process` 拉起 `NexusMain`，nice-name 为 `abyss_nexusd`，classpath 指向本 APK。 |
| FR-004 | `NexusMain` 启动后把 Binder 交给宿主；重复启动幂等（已存在即复用，不重复交接）。**修订（ADR-027）**：交接方式由 ServiceManager 发布改为经宿主 `NexusBinderProvider`（`call` + `Bundle`）——正式版系统 SELinux 拒绝 shell 域 `addService`；单实例由文件锁保证。 |
| FR-005 | 客户端通过 `INexusRuntime` 取运行信息、签发/吊销 grant；Binder 死亡触发 `Dead → Reconnecting`。 |
| FR-006 | `INexusRuntime` / `NexusSessionGrantData` / `NexusCapabilityData` / `CallerIdentityData` 契约只保留一份定义，禁止第二副本（`nexus_aidl_gate.py`）。 |
| FR-007 | 激活矩阵（root / 无线调试 / 电脑 adb / 浏览器 / OTG / 开机自启）只作为探测输入与状态展示，不自起独立激活 UI。 |
| FR-008 | 失败语义：`EnvMissing` / `SpawnFailed` / `BindFailed` / `Dead` 均落审计并给出人话提示，不得报「启动成功」。 |
| FR-009 | 服务进程不写终端输入明文、不采集剪贴板、不上传任何数据。 |

## 5. 状态机

| 态 | 入口条件 | 动作 | 准出判据 | 失败去向 |
|---|---|---|---|---|
| Idle | 会话创建 | 读取 `BootEnv` | 必填环境变量齐全 | EnvMissing（拒绝启动） |
| Preserved | Idle 通过 | 保留 `BOOTCLASSPATH`，unset `CLASSPATH` | 差异集合 ⊆ `{CLASSPATH}` | EnvMissing |
| Spawning | Preserved 通过 | `app_process` 起 `abyss_nexusd` | 进程存活 + Binder 可 bind | SpawnFailed（落审计 + 如实提示） |
| Bound | Binder 拿到 | 注册死亡回调、协商能力面 | `NexusSnapshot` 可读 | Dead → Reconnecting |
| Ready | 快照可读 | 放行终端取权 | `allows(REMOTE_BINDER)` | Denied（提示授权） |
| Dead | Binder 死亡 | 挂起会话 → 重连 → 恢复或明确提示 | 重连成功或用户可见失败 | Failed |
| Reconnecting | Dead 后自动重连 | 指数退避（1s/2s/4s，上限 3 次） | 重新 bind 成功 | Failed |
| Failed | 任一不可恢复失败 | 落审计 + UI 明示 | 用户重新发起 | — |

重入幂等：`Dead` 后再次 `start()` 必须先清理旧 grant 与死亡回调，再走完整状态机；不得复用旧 binder。

## 6. AIDL 契约

```aidl
// core/linux-runtime/src/main/aidl/com/abyss/tools/nexus/INexusRuntime.aidl
// 本仓 AIDL 唯一白名单目录（N-LANG-001 §3.1）；:app 侧只保留映射与实现。
package com.abyss.tools.nexus;

interface INexusRuntime {
    NexusRuntimeInfoData getRuntimeInfo();
    NexusSessionGrantData issueGrant(in CallerIdentityData caller, in NexusCapabilityData required);
    void revokeGrant(String grantId);
    boolean isAlive();
}
```

```aidl
// NexusSessionGrantData.aidl
parcelable NexusSessionGrantData {
    String grantId;
    String certDigest;
    int uid;
    String packageName;
    int[] capabilities;
    long issuedAtEpochMs;
    long ttlMs;
}
```

```aidl
// NexusCapabilityData.aidl
parcelable NexusCapabilityData {
    int[] capabilities;
}
```

```aidl
// CallerIdentityData.aidl
parcelable CallerIdentityData {
    int uid;
    String packageName;
    String certDigest;
}
```

纪律：AIDL 是**唯一**契约层；禁止用反射替代契约（`dcl_guard` 红线）；`NexusSessionGrantData` 的 Parcelable 实现必须与 AIDL 字段顺序一致（`nexus_aidl_gate.py` 校验方法签名与字段清单）。

> 落点纠偏：上游方案把 AIDL 放在 `:app/.../nexus`，但本仓 `N-LANG-001 §3.1` 只允许
> `.aidl` 落在 `core/linux-runtime/src/main/aidl/**`。归墟 AIDL 与 `@Parcelize` 数据类
> 统一放在该白名单目录，`:app/.../nexus` 只保留 `NexusParcels.kt` 映射与 Android 实现
> —— 这是本仓纪律的强制约束，不属可选优化。

## 7. 激活矩阵

| 通道 | 身份 | 启动方式 | 可用能力 | 用户可见状态 |
|---|---|---|---|---|
| Root | root | `su -c <starter 命令>` | REMOTE_BINDER / NEW_PROCESS / HOOK_SANDBOX | 「已由 Root 激活」 |
| 无线调试 | shell | 用户在无线调试页面执行 ADB 命令 | REMOTE_BINDER / NEW_PROCESS | 「已由无线调试激活」 |
| 电脑 ADB | shell | `adb shell sh <脚本>` | 同上 | 「已由电脑 ADB 激活」 |
| 浏览器 | shell | ADB over network（同一设备回环） | 同上 | 「已由浏览器调试激活」 |
| OTG | shell | OTG ADB 执行 | 同上 | 「已由 OTG 激活」 |
| 开机自启 | shell/root | 已授权 root / 无线调试持久化 | 同上 | 「开机自启已就绪」 |

矩阵只做**探测与展示**，不承诺每个通道都可用；未实测的通道在 UI 标「未验证」。

## 8. 验收用例

| 用例 | 断言 | 证据 |
|---|---|---|
| V-010 | `BootEnv.preserved` 含 `BOOTCLASSPATH`；`removed == {CLASSPATH}` | `BootEnvTest` |
| V-011 | Binder 死亡后 `Dead → Reconnecting → Failed` 全程状态可观测，重入幂等 | `NexusRuntimeStateTest` |
| V-012 | AIDL 方法与字段清单唯一，无第二副本；方法签名与契约一致 | `nexus_aidl_gate.py` |
| V-017 | 清空 `BOOTCLASSPATH` 的坏输入被 `EnvMissing` 拒绝，绝不报启动成功 | `BootEnvTest` + 真机 T-07 |
| V-019 | 重复 `start()` 不重复交接 Binder（ADR-027：文件锁保证单实例，重复启动只触发重发）；旧 grant 被清理 | `NexusRuntimeStateTest` |
| V-020 | 无终端输入明文落日志 | 静态扫描 + 代码评审 |

## 9. 回滚点

| 编号 | 触发 | 动作 |
|---|---|---|
| RP-N4 | starter 启动失败 / Binder 不可用 / AIDL 漂移 | 关闭 `nexus_runtime_enabled`，退回外部 Provider（Shizuku 兼容通道） |
| RP-N4b | 环境继承异常（SIGABRT） | 回切旧 starter 实现，保留审计证据 |

## 10. 与既有规格的边界

- 不改 `SHL-003` 的 `ShizukuShellGateway` 实现，只在前面加 `NexusShellAdapter` 门面（`N-NXS-002`）。
- 不复制 `core/linux-runtime` 的 13 份 AIDL；归墟 AIDL 独立成包，避免第三份漂移源。
- `LinuxRuntimeBrokerService` 的 uid→包名+签名反查纪律被 `NexusCallerResolver` 复用，不另造信任判定。
