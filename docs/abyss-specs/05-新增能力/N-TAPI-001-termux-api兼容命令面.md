# N-TAPI-001 · termux-api 兼容命令面

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P2** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（`:feature:terminal` 内增强，不新增工具目录条目；纯 Kotlin 命令解析与格式化可单测）** ｜ 基线：**v0.12.118 / versionCode 287（开发仓 main 快照 `07cbc6f0`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-TAPI-001` |
| 所属域 | 05-新增能力（终端与脚本域 · Termux 生态兼容） |
| 当前状态 | 已实现 · 待真机回归（命令解析 / 格式化 / 终端接线已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P2 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `07cbc6f0`；`AppInfo.kt` = `0.12.118 / 287`；`SPEC-INDEX.md` 登记 378 份（含本规格） |
| 关联规格 | `N-TERM-001`（VT/ANSI 渲染内核 · 本规格接入其结果渲染链）、`N-TERM-002`（本地 PTY · Linux 后端不走兼容面）、`SHL-009`（V2 禁静默吞错 / V3 Composable 禁直调 Shizuku）、`N-LOG-001`（同域 · Logcat 查看器）、`N-ENG-008`、`N-ENG-011` |
| 标签 | termux-api · 命令兼容面 · 脚本迁移 · 零新权限 |

---

## 0. 结论先行

- **一句话**：内置终端识别 8 个 `termux-*` 动词（电量 / Wi-Fi 连接信息 / 剪贴板读写 / 手电筒 / 振动 / Toast / TTS），改由本机 Android API 执行并产出与 Termux:API **同形态输出** —— 存量 Termux 脚本无需改动即可在深渊终端运行，且**不需要安装 Termux:API、不经过 Shizuku**。
- **为什么值得做**：Termux 生态的 `termux-api` 暴露 37 个设备能力命令，是脚本取设备能力的事实标准（调研报告 §4.3）。兼容面是「成本最低的生态移植杠杆」：命令解析与输出格式化是纯 Kotlin，Android 调用只用既有权限即可实现的能力。
- **诚实边界**：只覆盖免权限或既有权限即可实现的动词；需要系统签名权限的（Wi-Fi 开关 / 定位 / 短信 / 通话记录 / 通知列表）不实现，未实现动词给人话原因与已支持清单。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 存量 Termux 脚本在深渊终端里跑 `termux-*` 命令不再「命令找不到」 | FR-001 |
| U2 | 输出字段与 Termux:API 同名同义，脚本里的 `jq` / 解析逻辑不用改 | FR-002 |
| U3 | 不装 Termux、不依赖 Shizuku 也能用这些取设备能力的命令 | FR-003 |
| U4 | 没实现的命令明确说没实现，不假装成功 | FR-004 |

### 1.2 非目标（范围外，明确不做）

1. **不实现全部 37 个 termux-api 命令**：短信 / 通话记录 / 联系人 / 通知列表 / 定位 / 传感器 / 相机 / 红外 / USB / KeyStore 等涉及敏感权限或系统签名权限，留后续批次按需评估；
2. **不解析 shell 引号语法**：文本类动词的正文 = 去掉 `-` 开头参数后以空格拼接（如实说明）；
3. **不接管前置 `sudo` / 环境变量赋值 / 管道**：这些形态原样交给 Shizuku 网关（不猜）；
4. **不在 Linux 后端拦截**：Linux 后端是真 PTY，命令在发行版内执行，兼容面只接入 Shizuku 网关路径；
5. 不申请任何新权限。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 兼容面 | 终端命令入口处对 `termux-*` 动词的识别与本机执行 |
| 同形态输出 | JSON 字段名与取值语义与 Termux:API 一致（手写序列化） |

## 2. 现状锚点（v0.12.118 源码静态实测）

| 锚点 | 实测结论 |
| --- | --- |
| `feature/terminal/.../TerminalScreen.kt` | `execute()`：非 Linux 后端时命令经 `ShellGateway.exec` 一次性执行，`renderResult(ShellResult)` 分色渲染 —— 兼容面在授权判定前合成一个 `ShellResult` 走同一渲染链 |
| `core/shell/.../ShellGateway.kt` | `ShellResult(exitCode, stdout, stderr)` 可直接构造（默认字段齐全） |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 动词识别 | 首个 token 以 `termux-` 开头即进入兼容面；已知 8 动词见下表 |
| FR-002 | 同形态输出 | `TermuxCli.batteryJson` / `wifiJson` 手写 JSON（转义引号 / 反斜杠 / 控制字符），字段顺序固定 |
| FR-003 | 本机执行不依赖 Shizuku | `TermuxApiShim.dispatch` 在 `execute()` 的授权判定前合成结果 |
| FR-004 | 诚实失败 | 未知动词 → stderr「未实现 + 已支持清单」退出码 1；每个动词的系统服务缺失 / 调用异常均写 stderr 并给非 0 退出码 |
| FR-005 | 历史记录一致 | 兼容面命令同样回显输入并写入命令历史 |

已实现动词：

| 动词 | 输出 / 效果 | 诚实边界 |
| --- | --- | --- |
| `termux-battery-status` | JSON：health / percentage / plugged / status / temperature / current | 电流读不到时 `current` 为 null |
| `termux-wifi-connectioninfo` | JSON：ssid / bssid / rssi / linksspeed / frequency | 无定位权限或未连接时 SSID 为 `<unknown ssid>` |
| `termux-clipboard-get` | 剪贴板文本 | Android 10+ 仅前台可读；为空或无焦点时 stderr 说明 |
| `termux-clipboard-set <文本>` | 写入剪贴板 | 原版读 stdin，本终端无管道输入面，改接参数（偏差） |
| `termux-torch on\|off` | 开关手电筒 | 相机服务异常时 stderr |
| `termux-vibrate [-d ms] [-f]` | 振动（时长钳位 1~10000ms） | — |
| `termux-toast [-s] <文本>` | 主线程 Toast | — |
| `termux-tts-speak <文本>` | 系统 TTS 朗读 | 引擎初始化中时排队并 stderr 说明 |

## 4. 数据契约与 fail-closed

1. **只认首个 token**：不做 shell 语法解析，不猜 `sudo` / 变量赋值 / 管道形态；
2. **未知动词不冒充**：`Parsed.Unknown` → 退出码 1 + 已支持清单；
3. **失败必上屏**：系统服务缺失、调用异常、剪贴板不可读均写 stderr（SHL-009 V2）；
4. **输出可断言**：JSON 字段顺序与转义规则冻结在 `TermuxCliTest`。

## 5. 页面结构

无新页面：接入内置终端命令渲染链（输入回显 → 输出 / 错误分色 → `exit N` 系统行）。

## 6. 测试计划（纯 JVM 单测，`TermuxCliTest` 11 例）

动词识别与参数拆分 / 非 termux 不接管（含 `echo termux-torch` 与前置 `sudo`）/ 未知动词如实标注 / 文本拼接 / 振动参数钳位 / Toast 开关 / JSON 转义 / 电量字段形态 / 常量映射 / Wi-Fi SSID 不可得标注 / 动词名唯一。

## 7. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `feature/terminal/.../TermuxCli.kt` | 命令解析 + JSON 格式化（纯 JVM） |
| `feature/terminal/.../TermuxApiShim.kt` | Android 系统服务调用 |
| `feature/terminal/.../TerminalScreen.kt` | `execute()` 接线 |
| `feature/terminal/.../TermuxCliTest.kt` | 11 例契约单测 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 终端行说明 / 登记同步 |

## 8. 风险与诚实边界

| 风险 | 口径 |
| --- | --- |
| 厂商 ROM 剪贴板 / Wi-Fi 信息字段差异 | 读不到时如实输出占位或 stderr，不编造 |
| TTS 引擎缺失（无语音数据的设备） | 朗读失败保留排队，stderr 说明 |
| 文本参数含 `-` 开头内容被当作开关丢弃 | 规格如实说明「无引号语法」 |

## 9. 真机回归清单（待排期）

1. 8 个动词逐一在 Shizuku 授权与未授权两种状态下的输出；
2. 剪贴板读写在 Android 10~15 的前台限制表现；
3. TTS 初始化排队与补读；
4. Linux 后端下 `termux-*` 不被拦截。
