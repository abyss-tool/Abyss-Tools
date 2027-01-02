# FG-4 · LICENSE / NOTICE 与命名过审 · 技术审核报告（M7-PROD-GATE，2027-01-02）

> 阶段：《M7-PROD-GATE 生产准入剩余条件关闭阶段》——工作包 D（FG-4）。
> **状态：技术审核完成；FG-4 闸门整体仍为 PENDING**（过审签字归法务 + 架构，见文末）。本报告回答
> 「是什么」（文件是否齐全、条目是否遗漏、命名面是否零上游品牌词），不代答法律判断。
> 验收产物（N-NXS-004 §3.1）：`notice-review.md`——**签署后**按该名归档。
> 基线：GitHub main `1fa720d5` = v0.12.250 / 419；审核对象为实际发布产物 `abyss-tools-v0.12.250.apk`。

---

## 1. 分文件核对

| 文件 | 内容 | 核对结果 |
|---|---|---|
| `LICENSE`（仓库根） | UGRL v1.0 全文：高危软件声明 / §1 定义 / §2 授权 / §3 六项禁止 / §4 权利保留 / §5 免责 | ✅ 全文在位、无遮蔽（git blob 可核）。App 内「许可与免责声明」一致性由 SRS-007 FR-001 约束（既有门禁） |
| `docs/THIRD_PARTY_NOTICES.md` | 第三方致谢与许可全文 | ⚠️ **DL-029 版只有 7 节，遗漏 5 类随 APK 分发的第三方内容**——本阶段已补齐（§1.1） |
| `docs/assets/NOTICE.md` | README 图片资产来源（SVG） | ✅ 在位。**但 DL-029 FG-4 材料把它当作 `vendor:backdrop` 的 NOTICE 锚点是错误的**——backdrop 的许可文本在 `vendor/backdrop/LICENSE`，来源标注在 `vendor/backdrop/README.md` |
| `vendor/backdrop/LICENSE` + `README.md` | vendored 代码的许可与来源（SRS-007 FR-005） | ✅ 在位（Apache License 2.0 全文 + 上游坐标 + tag 血统 + 热修说明） |
| `docs/abyss-specs/归墟引擎_净室台账.json` | CleanRoomManifest（FG-5） | ✅ 5 条登记；`reviewer` 恒 pending-legal、`byteScanHash` 待 FG-2 签署后回填 |
| `app/src/main/assets/xposed_init` | 伪装模块的 Xposed 模块入口描述（50 字节） | ✅ 内容为本仓模块入口类名；不含上游素材 |

### 1.1 `THIRD_PARTY_NOTICES.md` 遗漏与修复

以 v2 字节扫描的 152 个随包构件清单为对照，DL-029 版致谢清单（mpkg-convert / RePKG / Haze / Rajdhani /
JetBrains Mono）遗漏了以下**随 APK 分发**的第三方内容。本阶段已逐条补入（`docs/THIRD_PARTY_NOTICES.md`，
现 14 节）：

| 遗漏项 | 许可 | 随包形态 | 修复 |
|---|---|---|---|
| **Archivo Black** 字体 | SIL OFL 1.1 | `res/font/archivo_black.ttf`（43,880 B） | 新增节 + 版权行 + 许可全文路径 |
| **Baloo 2** 字体族 | SIL OFL 1.1 | `baloo2_{bold,semibold,extrabold}.ttf`（潮汐灯主题） | 新增节 |
| **vendored backdrop**（Kyant0/AndroidLiquidGlass） | Apache-2.0 | 编译进 dex：76 个 `com.kyant.backdrop.*` 类 | 新增节（指向 `vendor/backdrop/LICENSE`） |
| **Mozilla Rhino** 1.9.3 | MPL 2.0（弱著佐权） | 1,308 个类 + 4 个 `Messages*.properties`（估算 1.49 MB） | 新增节，含 MPL §3.2 源码获取指针 |
| **OkHttp 携带的 public suffix 列表** | MPL 2.0（数据） | `okhttp3/internal/publicsuffix/publicsuffixes.gz`（41,394 B） | 新增节 |
| Shizuku api / provider / aidl / shared | **MIT**（DL-029 FG-2 材料误记为「Apache 系」） | 4 个构件 | 新增节，许可以 POM 为准 |
| Dhizuku-API | **MIT**（同上误记） | 1 个构件 | 新增节 |
| 运行时依赖总表 | Apache-2.0 / MIT / CC0 / 0BSD / MPL 2.0 | 152 个构件文件 | 新增「运行时依赖」节：按许可家族汇总，逐构件清单指向 `cleanroom-bytescan.json`（机器可读，CI 维护） |

> 这些是**明确的文档遗漏**（授权书允许 Agent 自主修复的范畴）；是否满足各许可的署名 / 许可副本 / 源码
> 提供义务，属法律判断，归法务签署。

## 2. 产品命名无上游品牌词核查（基于实际产物的 dex 字符串表）

品牌词族（沿用 DL-029 口径并扩展）：`Ultra-Guru`、`Guru`、`AceGuru`、`月虹`、`XStealth`、`Xposed`、
`LSPosed`、`LSPatch`、`Pine`、`Amiru`、`CallSite`、`VirtualXposed`、`EdXposed`。

| 面 | 实测（v0.12.250 dex） | 判定 |
|---|---|---|
| **类名（命名面）** | 含 `Guru` / `Ultra` / `AceGuru` / `XStealth` / `LSPosed` / `LSPatch` 的类 = **0**；`de/robv/android/xposed/*` 桩 = **0**（compileOnly 未进包）。`Xposed` 子串命中的 39 个类全部是第三方库的 `Exposed*`（Compose `ExposedDropdownMenu*`、Guava `ExposedByteArrayOutputStream`、Kotlin `ExposedCopyVisibility`）——非命名面 | ✅ 命名面零上游品牌词 |
| 字符串常量 | `Ultra-Guru/Android-Guru-Agent` ×4：FEAT-037「深渊agent」置顶卡文案与渠道 URL（`AbyssChannels`）；`LSPatch` / `LSPosed` 各 ×4：伪装模块「下一步需在 LSPatch 中修补目标应用，或在 LSPosed 中启用本模块」使用说明；含 `guru` 子串的字符串共 10 条 | **展示面事实登记（非命名面，不构成法律结论）**——与 DL-029 结论一致；FEAT-037 卡片文案为本次新登记的展示位，是否属「如实使用第三方名」归法务（§3-2） |
| 模块 / 包名 | `com.abyss.tools.*`（宿主）、`com.abyss.plugin.*`（插件 SDK）、`com.kyant.backdrop`（vendored，保留上游包名以遵守 Apache-2.0 §4 来源标注） | ✅ |

## 3. 需要法务意见的部分（本报告不代答）

1. MIT 端口算法（mpkg-convert / RePKG）的「衍生作品」边界与署名方式是否充分。
2. 「如实使用第三方通道 / 框架名」（Shizuku、LSPosed、LSPatch、Xposed、Ultra-Guru/Android-Guru-Agent）与
   「上游品牌词」的商标法边界。
3. SIL OFL 1.1 子集化字体（Rajdhani / JetBrains Mono / Archivo Black / Baloo 2）的 RESERVED FONT NAME
   条款履行：四份 OFL 文本均无保留字体名声明（`docs/design-cards/font-licenses/*.txt` 核对），子集化
   构建是否仍需重命名——请法务确认。
4. MPL 2.0（Rhino、public suffix 列表）：「未修改分发 + 源码指针」是否满足 §3.2；是否需要在 App 内
   （而非仅仓库文档）提供源码获取说明。
5. Apache-2.0 §4 「向接收者提供许可副本」：APK 内仅自带 AndroidX 的 `META-INF/androidx/*/LICENSE.txt`
   与 OkHttp NOTICE；其余 Apache 构件（Kotlin 标准库、OkHttp 本体、Okio、Guava、ZXing、Commons、Haze 等）
   的许可副本目前只在仓库文档。**App 内没有开源许可展示页**——是否需要新增「开源许可」页面，请法务与
   架构裁决（技术侧评估：可在 `feature:settings` 以静态文本页实现，数据源即 `THIRD_PARTY_NOTICES.md` 的
   结构化版本；属新增 UI 批次，未纳入本阶段）。

## 4. 对 DL-029 FG-4 签署材料的更正登记

| DL-029 材料表述 | 实查 | 处置 |
|---|---|---|
| 「vendor:backdrop … `docs/assets/NOTICE.md` 在位」 | 该文件是 README 图片资产说明，与 backdrop 无关 | 锚点更正为 `vendor/backdrop/LICENSE` + `README.md`；致谢清单补 backdrop 节 |
| 「既有条目完整性：§1.2 各条目四要素齐全」 | 四条既有条目成立，但清单整体遗漏 8 类随包内容 | §1.1 补齐 |
| 「命名面零命中（基线 `cd51c059`，2027-01-01）」 | 在 v0.12.250 实际产物上复核成立 | 结论维持，证据升级为产物级 |

## 5. 签署栏（FG-4 = PENDING）

- 技术核对结论（签署人复核后填写）：☐ NOTICE 条目齐全　☐ 命名面零上游品牌词　☐ 有出入（列明：__________）
- 法务侧签署：____________________　日期：__________
- 架构侧签署：____________________　日期：__________
- 归档：签署后按验收产物名 `notice-review.md` 归档，更新 `docs/内置特权_实施进度.md` 法务闸门行。

> 未签署前 FG-4 = **PENDING**。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.0 | 2027-01-02 | M7-PROD-GATE：产物级复核 + 致谢清单补齐（7 → 14 节）+ 5 项法务待决 + DL-029 材料更正；FG-4 维持 PENDING |
