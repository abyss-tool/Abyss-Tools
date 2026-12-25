# N-WPV-001 · 网页预览工作室

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力 · Spec 方案）
> 状态：**已实现 · 待真机回归** ｜ 优先级：**P1** ｜ 里程碑：**M3** ｜ 承载形态：**主壳内置（新增 `:feature:weblab` 模块与 HTTP 文件服务器共模块 + `:app` 双壳接线；零 shell）** ｜ 基线：**v0.12.144 / versionCode 313（开发仓 main 快照）** ｜ 编制日期：**2026-12-25**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-WPV-001` |
| 所属域 | 05-新增能力（开发与构建域 · 开发者工作台） |
| 当前状态 | 已实现 · 待真机回归（WebView 零网络本地预览 / JS 控制台 / 响应式尺寸档 / FileObserver 实时重载已落库；真机矩阵按 §9 待排期回归） |
| 优先级 / 里程碑 | P1 / M3 |
| 组织与基线 | `github.com/abyss-tool/Abyss-Tools` main；`AppInfo.kt` = `0.12.144 / 313`；`SPEC-INDEX.md` 登记 400 份（含本规格） |
| 关联规格 | `SHL-009`（零写通道只读工具红线声明）、`ARC-007`（UiState 三态）、`ARC-008`（纯 JVM 边界——本模块控制台模型零依赖）、`FEAT-039`（零权限单模式）、`N-QENV-001`（cacheDir 工作区同款语义援引）、`N-ENG-011`（地标——拦截留痕类型锚点） |
| 标签 | WebView · 零网络红线 · JS 控制台 · 实时重载 · 响应式尺寸档 · cacheDir 工作区 |

---

## 0. 结论先行

- **一句话**：本地 HTML/CSS/JS 项目的预览工作台 —— 文件树 + 预览窗格双栏（窄屏单栏）、JS 控制台（三级日志 + 远程拦截留痕 + evaluateJavascript 回显）、响应式尺寸档（360/411/768/1024 + 横屏）、FileObserver 实时重载（1 秒 debounce）。
- **零网络红线**：WebView 一律只加载本地工作区 `file://` 路径；任何 `http(s)` 请求在 `shouldInterceptRequest` 层拦截（含 iframe / fetch / XHR / meta refresh 重定向后的请求）并记录到控制台「已拦截远程请求」—— 绝不放行（fail-closed）。
- **诚实边界**：工作区在 cacheDir（系统可清理，勿存重要文件 —— 与 `N-QENV-001` 同款语义）；实时重载是「变更 → 重载 ≤2 秒」的 debounce 语义，不承诺帧级实时；DPR 模拟说明为近似值（页面如实标注）；SAF 多选导入不保留目录结构（显示名平铺，页面如实说明）。
- **承载形态**：`BUILT_IN`，id `web-preview`，DEV 分类，零权限单模式「本地预览」。

## 1. 问题定义

### 1.1 用户诉求

| # | 诉求 | 承接 |
| --- | --- | --- |
| U1 | 手机上改网页即时看效果 | FR-001 / FR-005 |
| U2 | 看 console 报错与网络失败 | FR-004 |
| U3 | 多尺寸下试排版 | FR-003 |
| U4 | 多页项目相对跳转可点 | FR-006 |

### 1.2 非目标（范围外，明确不做）

1. **代码编辑**：v1 只提供源码查看级信息（文件列表 + 大小），不做编辑器（`N-CODE-001` 既有规划不动）。
2. **远程站点加载**：零网络红线 —— 任何远程 URL 一律拦截，无例外。
3. **devtools 协议接入**：不做远程调试端口（外部桥接属安全面扩大，不做）。

## 2. 现状锚点

| 锚点 | 实测结论 |
| --- | --- |
| `ToolCatalog` | 45 工具无网页预览条目（本批次 +3） |
| WebView 使用面 | 全仓零 WebView 消费页（本规格首次引入功能页级 WebView） |

## 3. 功能需求

| 编号 | 需求 | 实现落点 |
| --- | --- | --- |
| FR-001 | 工作区 = `cacheDir/weblab/ws`（明示系统可清理）：SAF 多选导入（流式拷入，显示名平铺）+ 新建 html/css/js（模板）；文件树（名称 + 大小）点按切换入口 | `WebPreviewScreen` / `uniqueTarget` |
| FR-002 | 预览引擎：WebView 只加载 `file://`；`shouldInterceptRequest` 拦截一切 `http(s)` 并 `ConsoleLine.Warned` 留痕；`shouldOverrideUrlLoading` 远程跳转拦截（工作区相对跳转与 hash 路由直通）；`allowContentAccess=false` | `PreviewPane` WebViewClient |
| FR-003 | 响应式尺寸档：360 / 411 / 768 / 1024 + 跟随设备；横竖屏切换；DPR 模拟说明「近似值」如实标注 | `SizePreset` / 宽度约束 Box |
| FR-004 | JS 控制台：`onConsoleMessage` 三级（error/warn/log）+ 拦截留痕 + `evaluateJavascript` 回显；会话内存至多 300 行，可折叠清空 | `ConsoleLine` / `WebChromeClient` |
| FR-005 | 实时重载：目录级 FileObserver 组网（CLOSE_WRITE/DELETE/MOVED_TO/CREATE）+ 1 秒 debounce → `loadUrl`；重载键控（`file+tick` 变化才加载，控制台行等无关重组不误触发） | `FileObserver` / `loadedKey` |
| FR-006 | 入口裁决：`index.html` 优先；缺失时首个 html 兜底并如实列候选；WebView 销毁（`DisposableEffect` onDispose）与观察器停止随页面生命周期 | 首载 `LaunchedEffect` |

## 4. 数据契约

| 结构 | 字段 | 口径 |
| --- | --- | --- |
| `ConsoleLine` | Log / Warn(message, source) / Error(message, source, line) / Warned(url) / Result(value) | 拦截留痕与控制台输出同屏分组，双证据不混 |
| `SizePreset` | label / widthDp / heightDp | 宽度约束实现尺寸档；`0f` = 跟随设备 |

## 5. 工程纪律与门禁

| # | 纪律 | 落地 |
| --- | --- | --- |
| 1 | 零网络红线 | `shouldInterceptRequest` / `shouldOverrideUrlLoading` 双钩拦截 + 控制台留痕；地标锚 `ConsoleLine.Warned(` |
| 2 | 生命周期 | WebView destroy / FileObserver stop / debounce 取消全部在 `DisposableEffect` onDispose |
| 3 | 权限矩阵 | 零权限单模式；`ToolCatalogTest` 48 计数同步 |
| 4 | 零 shell | 模块不依赖 `:core:shell` |

## 6. 验收标准

| 编号 | 断言 |
| --- | --- |
| AC-1 | 远程请求五类（iframe / fetch / XHR / meta refresh / 直链跳转）全部拦截且控制台留痕（真机矩阵执行） |
| AC-2 | console 三级 + 拦截记录 + evaluateJavascript 回显分组正确 |
| AC-3 | 文件变更 → 重载 ≤2 秒（1 秒 debounce + 加载） |
| AC-4 | 尺寸档切换即改预览宽度；横竖屏切换生效 |
| AC-5 | `bash tools/local_gate.sh --jvm` 31 步全绿；`./gradlew test` 全绿；CI `Build & Test` 为合并判决唯一事实源 |

## 7. 实现清单

| 文件 | 角色 |
| --- | --- |
| `feature/weblab/build.gradle.kts` | 新模块（与 HTTP 服务器共模块，实施期裁决落定） |
| `feature/weblab/.../WebPreviewScreen.kt` | 功能页（文件树 / 预览窗格 / 控制台 / 尺寸档 / 观察器） |
| `core/common/.../ToolCatalog.kt` + `ToolCatalogTest.kt` | 登记 + 48 计数与零权限集合 |
| `AbyssRoot.kt` / `PagingTabContent.kt` | 双壳接线 |
| `tools/landmarks.txt` / `README.md` / `docs/abyss-specs/SPEC-INDEX.md` | 地标 / 计数 / 登记 |

## 8. 未做事项与待真机验证

1. **SAF 目录结构导入**：多选不保目录结构（平台限制）；需要相对路径引用的项目建议单文件或 zip 导入后经压缩档实验室解开 —— 真机验证该工作流后考虑直通按钮。
2. **`meta refresh` 拦截的渲染形态差异**：各 OEM WebView 对被拦截主文档的呈现（空白 vs 错误页）需真机采样。
3. **DPR 精确模拟**（density 覆盖）未做，`setInitialScale` 近似说明如实标注。
4. **真机矩阵**：控制台消息完整性（旧内核 `onConsoleMessage` 丢消息时如实明示限制）、观察器在熄屏期间的事件堆积行为。

## 9. 依据

- 《深渊工具_逆向工具箱对标方案》M3 批次；「网页预览工作室 / 实时重载 / 响应式检查器 / JavaScript 控制台 / 项目预览」五工具合一裁决。
