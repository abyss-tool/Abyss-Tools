# ADR-027 · 归墟 Binder 经宿主 Provider 交接，启动脚本不得让子壳等待常驻服务

> 深渊工具 Abyss Tools · 软件规格说明书（架构决策记录）  
> 状态：**已接受（代码已落库；模拟器矩阵 Android 11–16 已验证，真机验收未执行）** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**架构决策**

| 项 | 值 |
| --- | --- |
| 规格编号 | `ADR-027` |
| 所属域 | 10-架构决策记录 |
| 当前状态 | 已接受（代码已落库；Android 11–16 模拟器矩阵已验证交接与执行；真机验收待完成） |
| 优先级 / 里程碑 | P1 / M3 |
| 影响规格 | `N-NXS-003`、`ADR-025`、`QA-009` |
| 依赖 | `ADR-020`（单一特权入口）、`ADR-007`（fail-closed） |
| 替代/修订 | 修订 `N-NXS-003` FR-004「经 ServiceManager 发布 Binder 服务」的交接方式 |
| 标签 | 归墟 · Binder 交接 · ContentProvider · 无线调试 · 启动脚本 · 模拟器矩阵 |

## 1. 上下文

`N-NXS-003` 原设计让归墟常驻服务（`abyss_nexusd`，shell 身份）经 `ServiceManager.addService`
发布 Binder，宿主用 `getService` 取回。应用内无线调试（配对 → 连接）打通之后，
Android 13 模拟器上的 SELinux 审计给出了否决证据：

```
avc: denied { add } for service="abyss_nexus" pid=… scontext=u:r:shell:s0 tclass=service_manager
avc: denied { find } for service="abyss_nexus" scontext=u:r:untrusted_app… tclass=service_manager
```

shell 域不能向 ServiceManager 添加服务，应用域也查不到它；这个设计与 Android 版本无关，
在正式版系统上不成立。

同时，经无线连接启动常驻服务的 adb shell 会话迟迟不结束：常驻服务已经启动并就绪，
客户端却要等到自己的超时才能继续，启动被误判为失败。

## 2. 决策

### 2.1 Binder 交接改走宿主的 ContentProvider

- 宿主登记 `NexusBinderProvider`（`android:exported="true"`，authority
  `com.abyss.tools.nexus.binder`）。常驻服务启动后经
  `IActivityManager.getContentProviderExternal(authority, userId, token = null, tag)` 取得宿主的
  Provider 代理，把 Binder 放进 `Bundle`（`BinderContainer`）经 `call("sendBinder")` 交过去。
  这正是 Shizuku 把服务交给应用的做法，不依赖 ServiceManager 的写权限。
- 宿主接收时校验 `Binder.getCallingUid() ∈ {0, 2000, 自身 uid}`，解包前给 `Bundle` 设置应用
  的类加载器（经 Binder 收到的 `Bundle` 默认用引导类加载器解包），再按 `INexusRuntime`
  做一次往返：自报 uid 必须是 0 或 2000、进程名必须是 `abyss_nexusd`，才登记为当前 Binder
  并触发重探。校验不过一律按「未接收」返回，不登记。
- `call()` 的形参按 Android 版本选择：SDK ≥ 31 带 `AttributionSource`，SDK 30 多一个
  `callingPkg` 位，SDK 29 带包名与 authority，更早版本只有 `(method, arg, extras)`。
- `NexusServiceManager` 只保留调用方反查（`resolveCaller`），不再发布或查找服务。

### 2.2 常驻服务单实例与重发

- `/data/local/tmp/abyss-nexus.lock` 文件锁保证只有一个常驻服务；重复启动不报错，
  只写一个重发请求后退出。在位的常驻服务轮询到请求就重新交接一次 Binder
  （宿主进程重启后需要）。
- 宿主死亡或 Provider 一时不可达时交接失败：常驻服务释放锁并退出，不留下「在跑但宿主
  找不到」的进程。

### 2.3 启动脚本形态

adb shell 会话要等**所有持有会话输出管道的进程**退出才结束。mksh 做重定向时会把原描述符
另存一份（close-on-exec，但只要 shell 还在等子进程就一直持有）。因此：

- 设备端启动脚本由**顶层 shell 直接派生后台作业**（`setsid`，缺失时回落 `nohup`），
  重定向只落在后台作业上，顶层 shell 不等待、立即退出；
- 禁止 `( … ) >/dev/null 2>&1 &` 这类「带重定向的子壳」包裹常驻服务——子壳会等到常驻服务退出；
- 电脑路线的 `adb shell` 命令包住同一份脚本，终端执行后立即返回。

### 2.4 启动成功的判据

启动等待（`NexusWirelessStart`）以**常驻服务就绪**为成功判据：启动会话与就绪探测并行，
就绪即成功并收回会话；会话明确失败或非零退出码才立即判失败；等到上限仍未就绪才报
「没有检测到归墟常驻服务」。「shell 会话没有结束」不构成失败证据。

## 3. 证据

- Android 13 / 16 模拟器（API 33 / 36）日志：`NEXUS: binder handed to host: accepted=true` →
  `ready pid=… uid=2000 nice=abyss_nexusd` → 宿主经常驻服务执行 `exec finished: exit=0`。
- 修复启动脚本前，同一日志显示常驻服务 1.5 秒内就绪，启动会话却挂到客户端 15 秒超时；
  adbd 只在客户端断开时记录 `read failed`。
- 对照源码：AOSP `daemon/shell_service.cpp`（会话在 `PassDataStreams` 读到输出管道 EOF 后才
  `waitpid` 并写退出包）、MirBSD mksh `exec.c`（`iosetup` → `savefd` 另存原描述符）。

## 4. 未决与边界

- google_apis 模拟器镜像的 adbd 不强制认证（`auth not required`），「未配对必须被拒」只能按
  设备行为判定并记录；强制拒绝仍待真机验证。
- 宿主不校验常驻服务自身的签名：有 shell 权限的攻击者可以抢先交接 Binder（此时攻击者已
  拥有 shell，提权面没有扩大）；常驻服务的自报身份应视为未经证实（与 `ADR-025` §4 同口径）。
- 真机验收（`QA-009`）尚未执行；模拟器通过不等于真机通过。
