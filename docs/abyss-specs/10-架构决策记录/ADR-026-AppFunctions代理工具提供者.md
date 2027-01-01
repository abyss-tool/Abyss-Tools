# ADR-026 · AppFunctions（Android MCP）：把深渊工具登记为设备上的代理工具提供者

> 深渊工具 Abyss Tools · 软件规格说明书（架构决策记录）  
> 状态：**已接受（代码已落库；真机验证未完成）** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**架构决策**

| 项 | 值 |
| --- | --- |
| 规格编号 | `ADR-026` |
| 所属域 | 10-架构决策记录 |
| 当前状态 | 已接受（代码已落库；Android 16+ 真机上的登记与调用待验证） |
| 优先级 / 里程碑 | P1 / M3 |
| 影响规格 | `N-MCP-001`、`ADR-020`、`ADR-025`、`AGENTS.md` 模块纪律 5（KSP 例外） |
| 依赖 | `androidx.appfunctions:appfunctions:1.0.0`、KSP 2.3.x、compileSdk 37、AGP 9.1.x |
| 标签 | AppFunctions · Android MCP · 代理工具 · KSP 例外 |

## 1. 上下文

负责人询问能否让「其他 agent 直接调用深渊工具的任何功能」，并指向 Android 的 AppFunctions
（Google 把它定位为 Android 上的 MCP：应用充当设备内的 MCP 服务器，代理发现并调用应用声明的工具）。

事实核对（以官方文档与 AOSP / AndroidX 源码为准）：

- AppFunctions 是 **Android 16（API 36）起**的平台 API + Jetpack 库（`androidx.appfunctions`），1.0.0 已是稳定版。
- 调用方须持有 `android.permission.EXECUTE_APP_FUNCTIONS`——这是只授予受信系统助手的特权权限；
  `adb shell cmd app_function …` 以 shell 身份同样可以调用。**任意第三方代理应用不能直接调用**其他包的 AppFunctions。
- 元数据（工具清单、参数、说明）由 KSP 处理器在编译期从 `@AppFunctionDeclaration` 生成，运行时不靠反射。
- 应用须有启动器图标，代理才会使用它的 AppFunctions。

## 2. 决策

1. **接入 AppFunctions**：在 `:app` 声明 `AbyssAppFunctionService`（`androidx.appfunctions.AppFunctionService` 子类，
   KSP 入口 `BaseAbyssAppFunctionService`），暴露四个函数：`listTools`、`describeTool`、`executeTool`、`getPrivilegeStatus`。
2. **不把每个功能页都做成一个 AppFunction**，而是提供「工具目录 + 通用执行」：代理先 `listTools` 发现工具，再按说明填参执行。
   工具目录（`core:shell` 的 `AgentToolCatalog`）只映射**已经审计过**的命令（`docs/qa/命令真实性审计.md`），不新造命令。
3. **风险闸门在执行器落地**（`AgentToolExecutor`）：
   - 只读工具（设备信息、电池状态、设置读取、进程、存储、应用列表、日志尾部等）直接执行；
   - 需要特权通道的工具（电量伪装、待机桶、内置特权授予、演示模式）在没有内置特权 / Shizuku 时如实拒绝并指路；
   - 任意 shell 命令、任意设置写入、卸载应用**一律拒绝**——代理不得代替用户做破坏性决定，输出里指明须在应用内确认。
4. **KSP 例外**：AGENTS.md 模块纪律 5 禁止 Hilt / KSP / kapt。AppFunctions 的元数据只能在编译期由它的 KSP 处理器生成，
   无法用接口隔离替代。本决策为它开唯一例外：KSP 只用于 `:app` 的 AppFunctions 元数据生成，不引入 Hilt / kapt，
   其他模块仍禁止。
5. 与既有 `N-MCP-001`（MCP 能力服务）的关系：AppFunctions 面向持有系统权限的设备内代理与经 adb 的电脑代理；
   `N-MCP-001` 面向局域网内不持有该权限的代理。两者共享同一份工具目录是后续工作。

## 3. 后果

- 在 Android 16+ 的设备上，系统助手（如 Gemini，经 Connected Apps Platform 开发者预览）与经 adb 的代理可以：
  `adb shell cmd app_function list-app-functions --package com.abyss.tools`，
  `adb shell "cmd app_function execute-app-function --package com.abyss.tools --function 'com.abyss.tools.agent.BaseAbyssAppFunctionService#listTools'"`。
- Android 15 及以下的设备不受影响：服务不会被系统绑定，库在不受支持的设备上返回空的 `AppFunctionManager`。
- `targetSdk` 仍钉 28（ADR-003），AppFunctions 的接入不改变终端引擎的 SELinux 域要求。

## 4. 未完成与风险（如实）

- 没有真机验证：KSP 2.3.x 与 Kotlin 2.5.0 的搭配只在 CI 编译层面验证；`cmd app_function` 的登记、发现与调用需在 Android 16+ 设备上确认。
- 只有持有 `EXECUTE_APP_FUNCTIONS` 的系统助手能直接调用；其他代理须经 adb。要让任意第三方代理直接调用，需要扩展 `N-MCP-001`。
- 未提供应用级的 `app_metadata`（官方文档里的可选「代理编排指引」），因其 XML 格式没有在源码中核对。
