# FG-4 · LICENSE / NOTICE 与命名过审 · 正式签署材料（2027-01-01）

> 闸门原文（N-NXS-004 §3.1）：「分文件 `LICENSE` / `NOTICE` 与致谢清单过审，产品命名无上游
> 品牌词」｜验收产物：`notice-review.md`｜责任：法务＋架构。
> **状态：PENDING**——技术核对证据在案；签字前 FG-4 维持未清。

---

## 1. 分文件 LICENSE / NOTICE / 致谢清单核对（技术审查）

### 1.1 仓库根 `LICENSE`

- UGRL v1.0 全文（含高危软件声明、§2 授权、§3 禁止、§5 免责）——App 内「许可与免责声明」
  文案与其一致性由 SRS-007 FR-001 约束（`validate_appinfo` / 首启引导门既有）。
- 分文件核对结论：✅ 全文在位、无遮蔽、无删改（git blob 可核）。

### 1.2 `docs/THIRD_PARTY_NOTICES.md`（第三方致谢与许可）

| 条目 | 许可 | 用途登记 | 分文件 NOTICE 状态 |
|---|---|---|---|
| mpkg-convert（缥缈之上） | MIT | PKG 容器参考 / TEX 解码 / DXT/ETC2/LZ4 助手 / 候选图排序（Kotlin 端口） | ✅ 逐条含版权行 + 许可文本 + 用途 |
| RePKG（notscuffed；DXT 一系溯源 Xalcon/LibSquish） | MIT | TEX 格式参考与 DXT 解码谱系 | ✅ 同上 |
| Rajdhani 字体（Indian Type Foundry） | SIL OFL 1.1 | 夜之城主题 HUD 字体（子集 ≈184KB） | ✅ 含来源、版权、子集口径 |
| vendor:backdrop | Apache-2.0 | 玻璃底栏底座（vendored） | ✅ SRS-007 FR-005 登记；`docs/assets/NOTICE.md` 在位 |

### 1.3 M7 批增量核对（本轮复核）

- M7 无线协议栈（TLS 1.3 / SPAKE2 / HKDF / X25519 / AES-GCM / ADB 帧 / Android 公钥编码）
  与 DL-029 AndroidKeyStore 迁移：**零上游代码引入**（净室重写——规范源 AOSP@Apache-2.0 与
  BoringSSL 均为宽松许可且仅作行为规格参考，不触发 NOTICE 义务；净室台账已登记条目）。
- 结论：M7 / DL-029 批**无新增第三方条目**，`THIRD_PARTY_NOTICES.md` 无需变更。
- 既有条目完整性：对 §1.2 各条目核对「版权行 + 许可全文 + 来源链接 + 用途说明」四要素齐全。

## 2. 产品命名无上游品牌词核查（技术审查）

- 产品名：**深渊工具 / Abyss Tools**；引擎名：**归墟 / Nexus**；模块命名空间 `com.abyss.tools.*`。
- 命名规范禁令（归墟引擎命名规范）：「任何带上游词的拼合名」= 禁止（UGRL §3(a) 自证风险）。
- 全仓扫描口径：品牌词族 = {Ultra-Guru, Guru, AceGuru, 月虹, XStealth, Xposed, LSPosed, LSPatch,
  Pine, Amiru, CallSite, VirtualXposed, EdXposed}——对 `app/core/*/feature/*` 全部 `src/main`
  源集（.kt/.xml/.json）机械扫描（2027-01-01 执行，基线 `cd51c059`）：
  - **产品 / 模块 / 引擎 / 页面命名面**：✅ 零命中（月虹 / AceGuru / XStealth / VirtualXposed /
    EdXposed / Amiru / CallSite / Pine 全零；下述命中均非命名面）。
  - **合规展示面（非命名，且属义务性保留）**：「Ultra-Guru」命中 5 文件——全部为 UGRL 许可
    义务展示位（免责声明 / 许可与合规文案 / 通道说明：`AbyssChannels` / `AgentRelease` /
    `PluginHubScreen` / `AgentPinnedCard` / `SettingsSections`）——UGRL §3(e) 明令禁止移除许可
    标识，此面**必须**保留（法务确认口径：许可名展示 ≠ 产品命名冒用）。
  - **能力边界免责面（非命名）**：「LSPosed / LSPatch」命中 2 文件（`SignalSpoofScreen` /
    `SignalOverlayService`）——均为「本工具不做什么」的免责声明原文，非产品命名。
  - **技术说明面（非命名）**：`Shizuku` 作为**兼容通道的客观事实名**出现于代码标识符与文档
    （如 `ShizukuShellGateway`、授权模式说明）——属「如实描述所兼容的第三方通道」，非产品命名
    冒用；该口径与既有 C4 / ADR-025 一致，供法务确认。

## 3. 需要法务意见的部分（明确区分）

本材料的技术审查回答「**是什么**」（NOTICE 四要素是否齐全、命名面是否零命中）；
以下属专业法律意见面，**本材料不代答**：
- MIT 端口算法的「衍生作品」边界与 NOTICE 履行方式是否充分；
- 「如实使用第三方通道名」与「上游品牌词」的商标法边界；
- SIL OFL 1.1 子集化分发的 RESERVED FONT NAME 履行是否完备。

## 4. 签署栏

- 技术核对结论（签署人复核后填写）：☐ NOTICE 四要素齐全　☐ 命名面零上游品牌词　☐ 有出入（列明：__________）
- 法务侧签署：____________________　日期：__________
- 架构侧签署：____________________　日期：__________
- 归档：签署后本文件按验收产物名 `notice-review.md` 归档，更新
  `docs/内置特权_实施进度.md` 法务闸门行。

> 未签署前 FG-4 = **PENDING**。

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.1 | 2027-01-02 | M7-PROD-GATE：致谢清单补齐（7 → 14 节：Archivo Black / Baloo 2 / vendored backdrop / Rhino / publicsuffix / Shizuku / Dhizuku / 运行时依赖总表）；`vendor:backdrop` 的 NOTICE 锚点更正（`vendor/backdrop/LICENSE`，非 `docs/assets/NOTICE.md`）；命名核查升级为 v0.12.250 实际产物 dex 字符串表复核；详见 `../M7-PROD-GATE/FG-4_NOTICE审核报告.md`；**FG-4 维持 PENDING** |
| 1.0 | 2027-01-01 | 首版（DL-029 工作包 C）：NOTICE/致谢四要素核对 + 命名双面口径 + 法务意见分界 + 签署栏 |
