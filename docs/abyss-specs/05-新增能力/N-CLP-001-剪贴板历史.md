# N-CLP-001 · 剪贴板历史与前后台两档捕获

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归（后台捕获档未经验证）** ｜ 优先级：**P2** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:clipboard` 模块 + `:app` 装配，纯 JVM 历史内核可单测）** ｜ 基线：**v0.12.121 / versionCode 290（开发仓 main 快照 `5dfbb8b9`）** ｜ 编制日期：**2026-12-24**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-CLP-001` |
| 所属域 | 05-新增能力（系统工具域 · 剪贴板历史） |
| 当前状态 | 已实现 · 待真机回归（历史内核 / 协调器 / 功能页 / 双壳接线 / 工具目录登记已落库；**后台捕获档的跨进程链路只做了源码级核对，没有真机验证**，按 §9 回归） |
| 优先级 / 里程碑 | P2 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main 快照 `bf7f7ecc`；`AppInfo.kt` = `0.12.126 / 295`；`SPEC-INDEX.md` 登记 384 份（含本规格） |
| 关联规格 | `ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 边界）、`FEAT-039`（权限矩阵 · 本工具零权限门槛 + Shizuku 增强模式）、`SHL-009`（V2 禁静默吞错 / V3 Composable 禁直调 Shizuku）、`N-UI-001` / `N-UI-002`（文案预算 / 显式取色）、`N-LANG-001`（AIDL 唯一白名单目录）、`N-ENG-008`（Spec 登记）、`N-ENG-011`（地标防静默回退）、`ARC-006`（业务页零硬编码色彩） |
| 标签 | clipboard · 剪贴板历史 · 前台记录 · 后台记录 · Shizuku 用户服务 · Messenger · fail-closed |

---

## 0. 结论先行

- **一句话**：把「剪贴板历史」做成深渊工具的系统工具页：纯 JVM 历史内核（环形上限 200 条 / 连续去重 / 置顶排序 / fail-closed JSON 契约）+ **两档捕获如实标注**（零权限的前台记录 + Shizuku 用户服务的后台记录）+ 列表页（点击复制回去 / 单条删除 / 置顶 / 关键字过滤 / 清空确认框）。
- **后台捕获最终落在哪一档**：代码实现了完整的后台档（Shizuku 用户服务 → shell uid 进程监听剪贴板 → Messenger 推回应用进程），页面按 `ClipboardCapturePolicy` 如实显示当前档位。但**没有真机，跨进程链路未经验证**，当前只能承诺「前台记录可用，后台记录已实现待验证」，验证不通过时页面会如实横幅并退回前台档（§8）。
- **调研修正了三处任务书里的假设**（全部以源码为准，见 §2）：
  1. Shizuku API 13.1.5 **没有** `Shizuku.addUserService` / `removeUserService`，对应 API 是 `bindUserService` / `unbindUserService`；
  2. Shizuku v13 起的用户服务**不是 `android.app.Service`**：服务端加载器按类名反射实例化并强转 `IBinder`，所以用户服务类继承 `Binder`，没有 `onBind`，不调用 `attachUserService`，清单里也**不需要 `<service>` 组件**；
  3. 「shell uid 豁免」按**包名**判定：`ClipboardService` 查的是调用方上报的包名是否持有 `READ_CLIPBOARD_IN_BACKGROUND`。用户服务进程必须从 shell 包（`com.android.shell`）的上下文取剪贴板服务，用应用自身包名去读会被拒。
- **诚实边界**：Android 不提供「来源应用」信息，条目不显示来源；不做敏感内容自动识别，敏感条目靠用户手动删除；只记录文本，图片与文件不记录；后台记录随应用进程存活，进程被系统回收即停止（不新增前台服务）。
- **生态对标（只借行为）**：Klipino（GPL）验证了「前台监听 + 可选的提权后台监听」这一产品形态，本规格只借鉴行为，不引用其代码。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 复制过的内容能找回来（链接 / 验证码 / 命令 / 代码片段） | FR-001 / FR-003 |
| U2 | 退到别的应用里复制的内容也能记录 | FR-002 |
| U3 | 不 root、不装额外权限就能用 | FR-001 |
| U4 | 常用内容固定在顶部，不被新记录挤掉 | FR-005 |
| U5 | 条目多了以后能按关键字找到 | FR-006 |
| U6 | 隐私可控：能删单条、能一键清空，坏数据时不乱猜 | FR-007 / §4 |

### 1.2 非目标（范围外，明确不做）

1. **不新增前台服务、不申请任何新权限**：后台记录依附于应用进程与 Shizuku 用户服务，`daemon(false)`，不做常驻守护；
2. **不新增 AIDL 文件**：跨进程通信用 `Messenger`（Handler + Message，Bundle 传字符串），`N-LANG-001` §3.1 的 AIDL 唯一白名单目录保持不动；
3. **不识别敏感内容**：密码管理器等内容不自动跳过，敏感条目由用户手动删除（§8）；
4. **不记录图片与文件**：只取条目里的纯文本；
5. **不显示来源应用**：系统不提供该信息，不猜测、不伪造；
6. **不支持 Shizuku v12 及以下服务端**：旧版用户服务加载契约不同（§2），客户端直接判不可用；
7. **不做云端同步 / 导出分享**：历史只落应用私有目录，`allowBackup=false`，不进云备份域。

### 1.3 术语

| 术语 | 定义 |
| --- | --- |
| 前台记录 | 页面可见期间，应用进程内注册 `ClipboardManager.addPrimaryClipChangedListener`，页面不可见即注销，零权限 |
| 后台记录 | Shizuku 用户服务在 shell / root uid 的独立进程里注册同一监听，把文本推回应用进程，应用退到后台时仍生效 |
| 用户服务 | Shizuku UserService：由服务端用 `app_process` 拉起、继承服务端 uid 的进程，按类名反射实例化的 `IBinder` 对象 |
| 档位 | 当前实际生效的捕获方式（后台 / 前台 / 未记录），由 `ClipboardCapturePolicy` 裁决并显示在页面顶部 |
| 连续去重 | 只与「最近一条」比较，内容相同只更新时间；非连续的重复各自保留 |
| 环形上限 | 历史总数（含置顶）不超过 200 条，超出时淘汰最旧的未置顶条目 |

### 1.4 承载形态裁定

| 候选形态 | 裁定 | 理由 |
| --- | --- | --- |
| 主壳内置（`:feature:clipboard`） | **本规格落地** | 能力可被主壳直接实现（无自带引擎），`SRS-004` 分界线判定 `ToolStatus.BUILT_IN` |
| 引擎级插件 | 不采用 | 历史内核是纯 Kotlin 集合运算，没有任何「自带完整引擎」要素 |
| 挂进 Shizuku 工具箱 | 不采用 | 前台记录零权限即可用，挂进 Shizuku 工具会让零权限档被 Shizuku 门槛误伤 |

## 2. 现状锚点（静态实测，2026-12-24）

| 锚点 | 实测结论 |
| --- | --- |
| `dev.rikka.shizuku:api:13.1.5`（`javap` 反编译） | 用户服务入口是 `bindUserService(UserServiceArgs, ServiceConnection)` / `unbindUserService(args, conn, remove)` / `peekUserService`；**不存在** `addUserService` / `removeUserService`。`UserServiceArgs.daemon` 默认 `true`，另有 `tag` / `version` / `processNameSuffix` / `debuggable` |
| Shizuku-API `server-shared/.../UserService.java`（v13 起的加载器） | `ActivityThread.systemMain().getSystemContext().createPackageContextAsUser(pkg, …)` → `classLoader.loadClass(cls)` → 优先 `getConstructor(Context.class)`，否则无参构造 → **强转 `IBinder`**。`android.app.Service` 不是 `IBinder`，强转必失败 |
| Shizuku `starter/.../ServiceStarter.java` 与 `server/.../ShizukuUserServiceManager.java` | 用户服务进程命令形如 `(CLASSPATH='<管理器 apk>' app_process /system/bin --nice-name='<包名>:<后缀>' moe.shizuku.starter.ServiceStarter --token=… --package=… --class=… --uid=…)&`，由服务端拉起，**子进程继承服务端 uid**（adb 激活为 2000，root 激活为 0） |
| Shizuku-API `server-shared/.../UserServiceRecord.java` | unbind（`remove=true`）时服务端向用户服务 Binder 下发事务码 `16777115`（destroy），**不会自动杀进程**，用户服务须自行退出 |
| AOSP `ClipboardService.clipboardAccessAllowed`（android-10.0.0_r1 / 13.0.0_r1 / 14.0.0_r1） | 应用操作校验之后的首项豁免是 `mPm.checkPermission(READ_CLIPBOARD_IN_BACKGROUND, callingPackage)`，源码注释为 `Shell can access the clipboard for testing purposes`；其后才轮到默认输入法、窗口焦点、内容捕获服务。Android 13 起在此之前还有 `mAppOps.checkPackage(uid, callingPackage)`，包名必须属于调用 uid |
| AOSP `packages/Shell/AndroidManifest.xml`（android-13.0.0_r1） | shell 包声明 `android.permission.READ_CLIPBOARD_IN_BACKGROUND` |
| `core/shell/.../ShizukuShell.kt` | 既有 Shizuku API 调用点（`ShizukuMonitor` / `ShizukuShellGateway`）；本规格的 Shizuku 调用另起 `ShizukuClipboardGateway`，对外只暴露不含 Shizuku 类型的 `ClipboardShellGateway` |
| `feature/qrcraft/.../QrHistory.kt`、`feature/blueprint/.../BlueprintStore.kt` | 历史持久化惯例：`kotlinx.serialization` + 「临时文件 → 原子改名」+ 读档 fail-closed；读-改-写须互斥（NB-17） |
| `core/common/.../ToolCatalog.kt` | 「系统工具」域现有 12 项；零权限 + Shizuku 增强的标准形态是 `required = NONE` + `shizukuDual(…)` |
| `core/designsystem/.../AbyssIcons.kt` | `"history" -> Icons.Rounded.History` 键已存在，零新增图标映射 |

## 3. 功能需求

| # | 需求 | 实现口径 |
| --- | --- | --- |
| FR-001 | 前台记录（零权限） | 页面 `ON_START` 注册监听、`ON_STOP` 注销；只记录监听注册之后发生的变化，开启前已在剪贴板里的内容不回填 |
| FR-002 | 后台记录（Shizuku 用户服务） | 页面开关持久化（默认关）。开启后 `ShizukuClipboardGateway` 绑定用户服务，服务在 shell / root uid 进程里监听剪贴板并把文本经 Messenger 推回；应用进程存活期间持续记录 |
| FR-003 | 历史列表 | 最新在前，每条显示时间（人话化）与文本预览；点击条目把原文复制回剪贴板并把该条提到最前 |
| FR-004 | 连续去重 | 与最近一条内容相同只更新时间，不新增条目；前后台两路各推一次同一段内容时只保留一条 |
| FR-005 | 置顶 | 置顶条目排在最前（最近置顶在前），不被环形上限自动淘汰 |
| FR-006 | 关键字过滤 | 按原文匹配，大小写不敏感；空白关键字等于不过滤 |
| FR-007 | 删除与清空 | 单条删除即时生效；清空弹确认框（含置顶条目，不可恢复） |
| FR-008 | 环形上限 | 总数不超过 200 条，超出时淘汰最旧的未置顶条目；没有可淘汰项时拒收新内容并横幅说明 |
| FR-009 | 持久化 | `filesDir/clipboard/history.json`，原子落盘；坏数据整体拒绝并给人话（§4） |
| FR-010 | 档位如实标注 | 页面顶部常驻当前档位；后台记录已打开但未生效时横幅给出人话原因并退回前台档 |
| FR-011 | 工具目录登记 | `ToolCatalog.ID_CLIPBOARD_HISTORY`（`required = NONE` + `shizukuDual("前台记录", "后台记录")`）；图标复用 `history` 键 |
| FR-012 | 双壳接线 | `AbyssRoot` 与 `PagingTabContent` 的 `when(toolId)` 分支同批接线 |

## 4. 数据契约与 fail-closed

1. **文件形态**：`{"schema":1,"items":[{id,text,updatedAt,pinnedAt,truncated}]}`，紧凑 JSON，按展示序写入；
2. **整体拒绝**：空文件、坏 JSON、非法 UTF-8 字节、`schema` 不等于 1、未知字段、条目缺字段、重复 id、非正 id / 时间、空文本、超过 200 条、单条超过 5000 字符 —— 一律读档失败，页面显示「历史文件无法读取」与人话原因，**原文件原样保留**，不部分采纳、不静默当作空历史；
3. **自愈路径**：读档失败状态下拒绝一切记录与修改；用户点「清空并重新开始」删除坏文件后恢复记录；
4. **落盘**：先写 `history.json.tmp` 再原子改名；落盘前复核结构，不合法的列表拒绝写入。落盘失败时内存态照常更新，页面横幅提示「本次改动仅在内存，重启后丢失」；
5. **串行化**：前台监听、后台事件、页面操作全部经 `ClipboardHub` 的同一把互斥锁读-改-写，后台事件另经单消费者队列保证按到达顺序入史；
6. **截断**：单条上限 5000 字符，截断点不拆开代理对，条目带 `truncated` 标记并在列表中显示「已截断」；
7. **通道失败**：Shizuku 未运行 / 未授权 / 版本过旧 → `Unavailable(reason)`，不发起绑定；绑定异常、15 秒未就绪、远端断开、远端报错 → `Failed(reason)`。两种状态都带人话原因并落诊断日志（`DiagnosticsLog.Kind.SHIZUKU`）。

## 5. 页面结构

```
ClipboardHeader（标题 + HUD 返回键右舷镜像）
└─ LazyColumn
   ├─ CaptureStatusCard（档位圆点 + 档位一句话 + 「后台记录」开关）
   ├─ WarnBanner（降级原因：后台记录开着但没生效时）
   ├─ Shizuku 指路一句话（后台记录开着且未授权时）
   ├─ WarnBanner ×N（操作失败 / 落盘失败 / 历史写满）
   └─ UiState 三态
      ├─ Loading → LoadingState
      ├─ Error   → ErrorState（可重试）+ 「清空并重新开始」
      └─ Data
         ├─ Toolbar（条数 · 上限 + 清空入口）
         ├─ OutlinedTextField（关键字，leadingIcon Search）
         ├─ ClipboardRow×N（预览 / 时间 · 已置顶 · 已截断 · 已复制 / 置顶与删除）
         │   └─ 空列表或无匹配 → EmptyState
         └─ 诚实边界两行（只记录文本 / 不显示来源）
```

清空走 `AlertDialog` 确认。全部颜色取 `MaterialTheme.colorScheme`，形状取 `MaterialTheme.shapes`，图标只用 material-icons-core（ArrowBack / Search / Delete / KeyboardArrowUp / Close）。

## 6. 测试计划（纯 JVM 单测，73 例）

- `ClipboardHistoryStoreTest`（28 例）：记录与连续去重 / 同毫秒重复 / 非连续重复 / 已置顶的最近一条 / 空白内容 / 时钟回拨 / 时钟异常 / 单条截断 / 环形上限淘汰 / 置顶不淘汰 / 全部置顶拒收 / 排序 / 置顶切换 / 删除与清空 / 过滤 / 提前 / 序列化往返 / 空历史往返 / 显式空值 / 各类坏数据拒绝；
- `ClipboardHistoryFileTest`（9 例）：文件不存在 / 保存读回 / 原子改名不留临时文件 / 坏档保留 / 非法 UTF-8 / 空文件 / 不合法列表拒写 / 清空 / 目录不可创建；
- `ClipboardTextTest`（16 例）：截断原样保留 / 超长截断 / 代理对 / 非正上限 / 预览压缩 / 预览省略号 / 空白预览 / 时间人话化九例（固定时区）；
- `ClipboardCapturePolicyTest`（7 例）：三档裁决 / 降级原因 / 开关关闭不降级 / 启动中文案；
- `ClipboardHubTest`（13 例，虚拟时钟 + 假通道）：记录落盘 / 前后台去重 / 事件顺序 / 截断标记透传 / 复制回去 / 写剪贴板失败 / 开关持久化与启停 / 构造即启动 / Shizuku 状态重试 / 读档失败与自愈 / 落盘失败上屏 / 写满拒收 / 删除与置顶落盘。

页面组合层与跨进程链路按仓库惯例不写 JVM 测试，见 §9 真机回归清单。

## 7. 落地登记清单

| 文件 | 改动 |
| --- | --- |
| `settings.gradle.kts` | `include(":feature:clipboard")` |
| `feature/clipboard/build.gradle.kts` | 新模块（与 shizukukit 同构，`kotlinx-serialization-json` 取 version catalog 既有坐标） |
| `feature/clipboard/.../ClipboardHistoryStore.kt` | 历史内核 + 序列化契约（纯 JVM） |
| `feature/clipboard/.../ClipboardHistoryFile.kt` | 落盘（原子写 / 严格 UTF-8 / fail-closed 读档） |
| `feature/clipboard/.../ClipboardText.kt` | 截断 / 预览 / 时间人话化（纯 JVM） |
| `feature/clipboard/.../ClipboardCapturePolicy.kt` | 档位裁决内核（纯 JVM） |
| `feature/clipboard/.../ClipboardHub.kt` | 进程级协调器（串行落盘 / 开关 / 拒收计数） |
| `feature/clipboard/.../ClipboardHubWiring.kt` | Android 装配（文件 / prefs / 剪贴板写入 / Shizuku 状态订阅 / 诊断） |
| `feature/clipboard/.../ClipboardForegroundCapture.kt` | 前台监听 |
| `feature/clipboard/.../ClipboardUserService.kt` | 用户服务（shell 包上下文取剪贴板，Messenger 推送） |
| `feature/clipboard/.../ClipboardScreen.kt` | 功能页 |
| `core/shell/.../ClipboardShellGateway.kt` | 通道接口 + 运行态 + Messenger 协议常量（不含 Shizuku 类型） |
| `core/shell/.../ShizukuUserService.kt` | 用户服务基类（`Binder` + 事务转发 + 销毁事务） |
| `core/shell/.../ShizukuClipboardGateway.kt` | 唯一出现 Shizuku API 调用的实现 |
| `app/build.gradle.kts` | 依赖登记 |
| `app/src/main/AndroidManifest.xml` | 未动（用户服务不是清单组件，零新权限） |
| `app/src/main/res/xml/file_paths.xml` | 未动（无分享 / 导出） |
| `app/.../AbyssApplication.kt` | `ServiceRegistry.clipboardHub` 装配 |
| `app/.../AbyssRoot.kt` / `ui/paging/PagingTabContent.kt` | 双壳 when 分支接线 |
| `core/common/.../ToolCatalog.kt` | `ID_CLIPBOARD_HISTORY` + `ToolDef`（系统工具域） |
| `core/common/src/test/.../ToolCatalogTest.kt` | 40 计数 + 权限矩阵 map + 零权限封闭 set |
| `tools/landmarks.txt` | 4 条地标（页面入口 / 历史内核 / 通道网关 / 用户服务） |
| `README.md` | 能力全景 + 模块地图 + 计数同步 |
| `docs/abyss-specs/SPEC-INDEX.md` | 本规格登记（384 份） |

## 8. 风险与诚实边界

### 8.1 未做事项与原因

| 事项 | 原因 |
| --- | --- |
| 后台捕获档的真机验证 | 没有真机。用户服务进程内的 Binder 事务转发、从 shell 包上下文读取剪贴板、各 Shizuku 兼容变体是否实现用户服务，都只做了源码级核对。验证不通过时表现为启动超时或远端报错，页面横幅说明并退回前台档，不会假装后台可用 |
| 敏感内容识别 | 不做自动识别；Android 13 起源应用可给剪贴内容打「敏感」标记（`ClipDescription.EXTRA_IS_SENSITIVE`），本规格未消费该标记，可作为后续改进 |
| 常驻后台记录 | 受「不新增前台服务」约束：`daemon(false)`，应用进程被系统回收即停止，下次启动应用时开关仍开着则自动恢复 |
| Shizuku v12 及以下服务端 | 旧版用户服务加载契约不同，客户端对 `getVersion() < 13` 直接判不可用 |
| 图片与文件条目 | 只取纯文本；URI 条目转换需要 ContentResolver，用户服务进程里不可用 |
| 来源应用 | 系统不提供该信息 |

### 8.2 风险

| 风险 | 口径 |
| --- | --- |
| 用户服务进程残留 | 停止时先发 `MSG_STOP` 让远端自行退出，再 `unbind(remove=true)`；服务端销毁事务（16777115）作为兜底同样退出进程；非守护模式下应用进程退出后服务端也会回收 |
| 两路事件重复入史 | 同一内容前台与后台各推一次时由连续去重吸收；「复制回去」先写剪贴板再更新条目时间，随后的系统回调命中去重 |
| 历史文件含敏感文本 | 文件位于应用私有目录且 `allowBackup=false`；提供单条删除与清空；不做内容识别，由用户自行判断 |
| 超大文本 | 用户服务推送前截断到 5000 字符，避免撞上 Binder 事务上限；条目标注「已截断」 |
| 置顶写满 | 全部置顶且达到上限时拒收新内容并横幅提示，不静默挤掉用户置顶的内容 |
| 时钟回拨 | 历史内时间戳强制单调递增（回拨时顺延 1 毫秒），保证去重与排序稳定 |

## 9. 真机回归清单（待排期）

1. 前台记录：页面可见时在应用内复制，条目出现；退到桌面复制，条目不出现（如实为前台档）；
2. 后台记录：Shizuku 已授权时打开开关，页面显示「后台记录中」并带远端 uid；退到其它应用复制，回到页面能看到新条目；
3. 后台降级：Shizuku 未运行 / 未授权 / 在 Shizuku 中撤销授权三种情况下，横幅给出对应原因且前台档仍可记录；
4. 用户服务进程：打开开关后进程列表出现 `com.abyss.tools:clipboard_watch`，关闭开关或退出应用后进程消失；
5. Android 10 至 16 各版本至少一台设备验证后台档（Android 13 起的包名归属校验是重点）；
6. Shizuku 以 root 激活时后台档的 uid 显示为 0 且记录正常；
7. 置顶 / 取消置顶 / 单条删除 / 清空确认框 / 关键字过滤 / 点击复制回去并提前；
8. 历史写满：200 条后继续复制，最旧的未置顶条目被淘汰；全部置顶后出现拒收横幅；
9. 坏档自愈：手工写入损坏的 `history.json`，页面显示读取失败与原因，清空后恢复记录；
10. 超过 5000 字符的文本：条目标注「已截断」，复制回去的是截断后的内容；
11. HUD 主题（右舷返回键镜像 / 夜之城 HUD）与 M3 动态色下的档位圆点与横幅对比度。
