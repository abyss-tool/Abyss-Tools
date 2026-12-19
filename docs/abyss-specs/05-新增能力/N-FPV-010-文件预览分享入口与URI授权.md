# N-FPV-010 · 文件预览分享入口与 URI 授权

> 深渊工具 Abyss Tools · 软件规格说明书（新增能力）  
> 状态：**规划中 · 待实现** ｜ 优先级：**P0** ｜ 里程碑：**M2** ｜ 承载形态：**新增能力（`:app` 入口 + `:core:preview` 契约消费）**

| 项 | 值 |
| --- | --- |
| 规格编号 | `N-FPV-010` |
| 所属域 | 新增能力 |
| 承载形态 | 新增能力（Manifest 入口 + 入/出站 Uri 授权） |
| 当前状态 | 规划中 · 待实现（`intent.action.SEND` 全仓 0 处；`:core:preview` 未接入 `:app`） |
| 优先级 / 里程碑 | P0 / M2 |
| 组织与基线 | abyss-tool 组织；**v0.12.80 / versionCode 249**（`b7078f4644`，2026-12-13 实测；校准起点为 0.12.30/199） |
| 标签 | 预览 · 分享面板 · URI 授权 · 组件暴露面 |

> **编号说明（已定论）**：本能力原拟占用 `N-FPV-009`，检索后发现 009 是**幽灵编号**——`PreviewModels.kt`、`XmlParser.kt`、`ArchiveInspector.kt` 共 **4 处注释**引用它，但仓内从无 009 号规格文件（全仓 0 命中）。逐条比对 `N-FPV-008` 后确认：008 的「五道闸」表已完整覆盖那 4 处描述的内容（XML 禁 DOCTYPE/ENTITY、压缩包 100:1、预算 64 MiB / 30 s / 100:1），**故 009 = 008 的笔误**，修正见 `patch/fix-spec-drift-008.patch`。
>
> 修正后 009 缺口释放，但**不复用**：009 已出现在历史注释与 `git log` 里，复用会让「009 指什么」永远靠猜。本规格取 `N-FPV-010`，009 永久空缺（索引不得出现）。

## 1. 目标与范围

让「深渊工具」出现在系统分享面板（Android Sharesheet）与被其他应用「打开方式」列表中，并把外部传入的文件 Uri 落到 `N-FPV-001` 已有的 `PreviewRequest` → `PreviewRouter` 链路上，不新建第二套格式裁决。

**In**

- 入站：`ACTION_SEND`（单件）→ 预览页；入口组件在 `:app`，消费 `:core:preview` 契约。
- 入站：既有 `ACTION_VIEW`（`content`/`file` + `mimeType="*/*"`，宿主为 `.MpkgOpenActivity`）在「非 `.mpkg`」时分派到预览入口——**不新增第二条 VIEW filter**（否则「打开方式」出现两条同名目标）。

**Out**

- `ACTION_SEND_MULTIPLE`（多件）。`PreviewRequest` 是单文件模型；多件需先定「多页阅读器」形态，另开规格。
- `ACTION_IMAGE_CAPTURE`（拍照回传）。
- 持久化 Uri 授权（`takePersistableUriPermission`）。预览是一次性只读，把持久权限留在一个 `targetSdk=28` 的进程里没有收益。
- **以 Uri 形式转发文件本体**（`ACTION_SEND` + `EXTRA_STREAM`）。见 FR-004：现状模块只转发纯文本，本规格不新增 Uri 转发能力；若未来新增，须同时满足 FR-004 的授权纪律。

## 2. 现状锚点（2026-12-12 实测）

- `app/src/main/AndroidManifest.xml` —— 全 14 条 `intent-filter` 中 `android.intent.action.SEND` **0 处**；`android.intent.category.DEFAULT` 3 处全在 `VIEW` 上。VIEW 入口与宿主：`.RestoreAliasActivity`（`abyss://restore`）、`.MpkgOpenActivity`（`content`/`file` + `mimeType="*/*"`）、`.MpkgOpenActivity`（`file` + `*.mpkg`）。
- `app/build.gradle.kts` —— 依赖表**无** `:core:preview`；`settings.gradle.kts` 39 个 `include` 中**无**该模块（并入后 40）。`androidx.activity.compose` / `lifecycle-runtime-ktx` / `core-ktx` **已在**依赖中（入口类无需新增第三方坐标）。
- `core/preview/` —— 契约/路由/解析/渲染/UI 五层已实现（`N-FPV-001`~`007` 状态：已实现 v0.11.30）。`androidx.core.content.IntentCompat` 可用（`core-ktx` 已引入）。
- `core/preview/ui/PreviewHost.kt` L595–603 —— 现有「分享」出口是 `sharePlainText`：`ACTION_SEND` + `type="text/plain"` + `EXTRA_TEXT`（截断 200 000 字符），**不携带 Uri**，因此与 Android 18 的 URI 授权收紧无关。
- `core/preview/ui/PreviewHost.kt` L82–88 —— 宿主签名为 `PreviewHost(request, onClose, modifier, onOpenExternal, compact)`；无内建主题包裹，外层需 `AbyssTheme { … }`（`core:designsystem` 的 `AbyssTheme`，默认参数即深渊档）。
- `core/preview/contract/PreviewModels.kt` —— `DegradeReason` 仅 9 值：`Unsupported / Encrypted / Corrupt / TooLarge / Timeout / NoPermission / IoError / UnsafeArchive / UnsafeXml`；`FallbackKind`：`Metadata / HexDump / OpenExternal / None`；`PreviewHint`：`Auto / Text / Code / Image / Pdf / Sheet / Archive`。
- `core/preview/src/main/AndroidManifest.xml` —— 库侧 Manifest 为空（271 B，无组件）→ **入口组件必须落在 `:app`**。

## 3. 功能需求

| 编号 | 需求描述（原子、可验证） |
|---|---|
| FR-001 | `:app` 声明一个 `android:exported="true"` 的入口 activity，其 `intent-filter` 必须同时含 `action=ACTION_SEND`、`category=DEFAULT`、`<data android:mimeType="…"/>`；**禁止**只写 `<data android:scheme>`（分享载荷在 `EXTRA_STREAM`/`ClipData`，不在 data Uri）。 |
| FR-002 | 入站取数覆盖两条通道：`IntentCompat.getParcelableExtra(intent, EXTRA_STREAM, Uri::class.java)` 与 `intent.clipData?.getItemAt(0)?.uri`。两者皆空（非文件类分享）→ **直接 `finish()`**，不构造 `PreviewResult`、不弹空白页。 |
| FR-003 | 只接受 `content` / `file` scheme；其他 scheme（`http`/`mailto`）→ `Failed(Unsupported, Metadata)` 并给人话错误。读权限不足（`SecurityException` 或流为 null）→ `Failed(NoPermission, Metadata)`。**不得新增 `DegradeReason` 枚举值**（`PreviewHost.reasonMessage` 对枚举做穷尽 `when`，加值即编译中断，须同批改 UI 文案表）。 |
| FR-004 | （**条件项，默认不启用**）若新增「以 Uri 转发文件本体」能力，构造 `ACTION_SEND` 时必须显式 `addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)` 并同时写 `ClipData.newUri(...)`；系统自 Android 18 起不再自动授予该权限。当前模块的纯文本分享不触发本条。 |
| FR-005 | 入口只做「Intent → `PreviewRequest`」翻译，格式裁决必须复用 `PreviewRouter`（魔数 100 / MIME 50 / 扩展名 20 / 启发式 10），禁止在 `:app` 再写 MIME→解析器映射。 |
| FR-006 | 入口组件最小化暴露面：`android:excludeFromRecents="true"`、`android:noHistory="true"`；不声明 `android:permission`（分享面板需第三方可调起），但不得导出任何写能力；无 `taskAffinity` 覆写。 |
| FR-007 | 若未来需要对外授予本应用文件的 Uri，必须复用既有 `com.abyss.tools.fileprovider`（`grantUriPermissions=true`），不自建第二个 provider、不改 `file_paths.xml` 暴露面。 |
| FR-008 | `tools/preview_share_gate.py` 作为 `local_gate.sh` 第 20 步执行；须实现 `--self-test`（坏输入必须被拒）并纳入既有 `[7/n]` 门禁自测基线。 |

## 4. 契约与接口

```kotlin
// :app —— 只做翻译，不做裁决
object PreviewShareEntry {
    /** null = 不是可预览的入站 intent（调用方直接 finish）。 */
    fun toRequest(context: Context, intent: Intent): PreviewRequest? {
        val fromShare: Uri? = IntentCompat.getParcelableExtra(
            intent, Intent.EXTRA_STREAM, Uri::class.java,
        ) ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        val uri: Uri = fromShare ?: intent.data ?: return null
        if (uri.scheme !in setOf("content", "file")) return null
        val resolver = context.contentResolver
        return PreviewRequest(
            uri = uri.toString(),
            displayName = displayNameOf(resolver, uri),
            mimeType = resolver.getType(uri),
            hint = PreviewHint.Auto,          // 交给 PreviewRouter 裁决
            options = PreviewOptions(),        // 默认预算：64 MiB / 30 s / 100:1
        )
    }
}
```

入口组件：

```kotlin
class PreviewOpenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = PreviewShareEntry.toRequest(this, intent) ?: run { finish(); return }
        setContent { AbyssTheme { PreviewHost(request = request, onClose = { finish() }) } }
    }
}
```

Manifest（A 版，单件分享）：

```xml
<activity
    android:name=".PreviewOpenActivity"
    android:exported="true"
    android:excludeFromRecents="true"
    android:noHistory="true"
    android:theme="@style/Theme.Abyss">
  <intent-filter android:label="@string/preview_entry_label">
    <action android:name="android.intent.action.SEND" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="*/*" />
  </intent-filter>
</activity>
```

## 5. 失败语义与边界

- 无可用 Uri → `finish()`（不构造 Result）。理由：从相册分享一张图与分享一段纯文本走的是同一个 `ACTION_SEND`，后者不该给用户一个错误页。
- 非 `content`/`file` scheme → `Failed(Unsupported, Metadata)`。
- 读不到流 → `Failed(NoPermission, Metadata)`，文案指向「授权已失效，请重新选择文件」。
- `clipData.itemCount > 1` → 取第 0 件预览，并在顶栏显示「另有 N 个文件未展示」。**不新增 `DegradeReason.MultiItemTruncated`**（枚举穷尽性代价 > 提示价值，见 FR-003 括注）。
- 既有 `.MpkgOpenActivity`（`*.mpkg`）优先级高于预览入口：`.mpkg` 不走本入口。

## 6. 验收标准

| 编号 | 验收条件 | 验证方式 |
|---|---|---|
| AC-001 | 门禁 6 条红线全绿；`--self-test` **9/9** 通过；「缺 DEFAULT / 只写 scheme / 未导出 / 无 SEND」夹具必须判红；「纯文本分享」夹具在 `--strict` 下**不得**告警 | `python3 tools/preview_share_gate.py --self-test` 与 `--manifest …` |
| AC-002 | 真机从「相册 / 文件管理 / 微信」分享任意文件 → 分享面板出现「深渊工具」→ 点开进入预览页，不崩不白屏 | 真机 L0（一手操作 + 页面断言） |
| AC-003 | 仅带 `ClipData`、`EXTRA_STREAM` 为 null 的 intent 也能打开 | 单测（`Intent` 构造夹具）+ Robolectric |
| AC-004 | 指向不存在路径的 `content://` Uri → 落 `NoPermission` 并给人话错误，无 ANR | 单测 + 真机 |
| AC-005 | 本规格**不引入** Uri 转发：静态检查 `:app` 与 `:core:preview` 内无 `ACTION_SEND` + `EXTRA_STREAM` 组合（门禁 PS-06 无告警即通过）；若未来引入，则须补 `FLAG_GRANT_READ_URI_PERMISSION` 并在 Android 18 预览版上 `StrictMode.detectImplicitUriPermissionGrant()` 无违规 | 门禁 PS-06 + `adb logcat \| grep "Please set the grant explicitly"` |
| AC-006 | `spec_lint.py` 绿：本文件已登记，总数 **343 → 352**，`05-新增能力` 段 **108 → 117**（实跑输出：`✅ 352 个已登记规格 / 352 个文件，无孤儿`） | `python3 tools/spec_lint.py` |

> 验收方法：纯 JVM 单测（`./gradlew test`）/ CI 门禁脚本 / 真机回归（Android 8.0 与 17 各一台）/ 通道清单校验，按单元性质择一或组合。  
> 纪律：每条 FR 必须至少被一条 AC 或一个自动化用例覆盖；需求变更需同步更新本文件与测试夹具。

## 7. 依赖与风险

**依赖**

- `N-FPV-001`（`PreviewRequest` / `PreviewRouter` 契约）
- `N-FPV-002`（离线边界：入口不得引入网络权限）
- `N-FPV-006`（未知格式 Binary 兜底，保证 `*/*` 不出现空白页）
- `N-FPV-008`（安全限额：外部 Uri 不可信，`maxBytes` 必须生效）

**风险**

| 风险 | 说明 | 处置 |
|---|---|---|
| chooser 噪声 | `*/*` 让本应用出现在「分享任意文本」场景（浏览器分享长文也命中） | M1 接受；若噪声明显，改 B 版五组 MIME 枚举（`fragments/` 已备）；不改路由 |
| Android 18 授权收紧 | 系统不再自动授予 `ACTION_SEND` 的 URI 权限 | 现状纯文本分享不触发；FR-004 已把条件写死，AC-005 验 |
| `targetSdk=28` 语义差 | `CATEGORY_DEFAULT` 的必要性由官方「接收隐式 intent」规则保证，与 targetSdk 无关；低版本系统镜像（Android 8/9）的 Sharesheet 对 `ClipData` 形态支持不完整 | 真机矩阵必测 Android 8.0（minSdk 26）与 17 两端 |
| 组件暴露面扩大 | 新增一个 `exported=true` 组件 = 新增攻击面 | FR-006 最小化 + 无写能力 + 不做持久授权 |
| 枚举穷尽性 | 加 `DegradeReason` 值会导致 `PreviewHost.reasonMessage` 编译中断 | FR-003 明令不加值；用现有 9 值 + UI 提示表达 |
| 16 KB | 若入口将来引入原生库 | 沿用 `N-CMP-003`：含 `.so` 才触发对齐校验（当前 APK 已达标，见 02） |

## 8. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1 | 2026-12-12 | 创建。基线 v0.12.30 / 199 实测（`intent.action.SEND` 0 处、`:core:preview` 未接线） |
| 0.5 | 2026-12-13 | 按 `b7078f4644`（v0.12.80/249）重基：索引 343→352、05 段 108→117、模块 39→40、门禁 24→25 步；入口类对齐当前契约（`PreviewRequest` 无 `sizeBytes`） |
| 0.4 | 2026-12-12 | 追查 009 归属：定为 008 笔误（4 处注释 + 008 五道闸逐条比对确认）；修正独立成 `fix-spec-drift-008.patch`；门禁 docstring 编号 009→010 |
| 0.3 | 2026-12-12 | 按 `1f0d7815`（v0.12.34/203）重基：`local_gate` 锚点改为「夜之城 HUD 主题门禁」；索引登记口径实测确认（335/335 绿） |
| 0.2 | 2026-12-12 | 编号 009 → **010**（009 已被 `PreviewModels.kt` 注释引用，待作者裁决）；删除契约中不存在的 `DegradeReason.MultiItemTruncated` / `Failed(NoUri)`；FR-004 收敛为条件项（现状分享仅纯文本）；AC-005 改为「不引入 Uri 转发」的静态断言 |
