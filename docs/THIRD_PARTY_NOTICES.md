# Third-Party Notices

Abyss Tools contains Kotlin ports of format-decoding algorithms from the following MIT-licensed projects.

## mpkg-convert

- Project: https://github.com/piaomiaozhishang/mpkg-convert
- Copyright (c) 2026 缥缈之上
- Used for: PKG container reference, Wallpaper Engine TEX decoding, DXT/ETC2/LZ4 helpers and image-candidate ranking.

## RePKG

- Project: https://github.com/notscuffed/repkg
- Copyright (c) 2019 notscuffed
- Used for: TEX format reference and the MIT-licensed DXT decompressor lineage (originally Xalcon @ mmowned.com, based on LibSquish).

## Haze（Apache License 2.0）

- Project: https://github.com/chrisbanes/haze
- Artifacts: `dev.chrisbanes.haze:haze` / `dev.chrisbanes.haze:haze-glass` 2.3.0（Maven Central）
- Copyright 2025–2026, Christopher Banes and the Haze project contributors
- Used for: LG-NAV-001 液态玻璃导航栏实验版 —— `hazeSource` 内容采样与 `hazeGlass`
  玻璃材质（折射 / 高光 / 菲涅尔 / 色散）。仅 `:core:designsystem` 的 `glass` 包直接依赖。

## vendored: backdrop（Apache License 2.0）

- Project: https://github.com/Kyant0/AndroidLiquidGlass（源码 vendored，tag `1.0.0` 血统 + 本仓热修，见 `vendor/backdrop/README.md`）
- Copyright: Kyant and the AndroidLiquidGlass contributors
- License text: `vendor/backdrop/LICENSE`（随源码保留，SRS-007 FR-005）
- Used for: 玻璃底栏底座（`core:designsystem` 的 `glass` 包封装，业务组件零感知）。编译进 APK 的类
  以 `com.kyant.backdrop` 命名空间随包分发（M7-PROD-GATE 字节扫描单列 `vendor:backdrop` 来源）。

## Mozilla Rhino（Mozilla Public License 2.0）

- Project: https://github.com/mozilla/rhino
- Artifact: `org.mozilla:rhino:1.9.3`（Maven Central；**文件级弱著佐权，非 GPL 家族**）
- Copyright: Mozilla and individual contributors
- Used for: `:core:anur` 的 anurjs 模块脚本引擎（FEAT-048，纯 Java，无原生库）
- Source availability（MPL 2.0 §3.2）: 本仓以**未修改**的官方发布 jar 形式分发；对应源码可自
  https://github.com/mozilla/rhino/releases/tag/Rhino1_9_3_Release 获取。本仓未修改其中任何文件。

## OkHttp public suffix 列表（Mozilla Public License 2.0 数据）

- Artifact: `com.squareup.okhttp3:okhttp:4.12.1`（OkHttp 本体 Apache License 2.0）
- 文件: `okhttp3/internal/publicsuffix/publicsuffixes.gz`（Mozilla Public Suffix List，MPL 2.0）
- Project: https://publicsuffix.org/ ；源: https://github.com/publicsuffix/list
- Used for: OkHttp 的 Cookie / 域名匹配内置数据；随 OkHttp 未修改分发。

## Shizuku API / Provider（MIT License）

- Project: https://github.com/RikkaApps/Shizuku
- Artifacts: `dev.rikka.shizuku:api` / `provider` / `aidl` / `shared` 13.1.5（Maven Central；许可取自各构件 POM）
- Copyright: RikkaApps / RikkaW
- Used for: 免 Root 提权底座的客户端 API（`core:shell` 的 Shizuku 兼容通道）。

## Dhizuku API（MIT License）

- Project: https://github.com/iamr0s/Dhizuku-API
- Artifact: `io.github.iamr0s:Dhizuku-API` 2.9.0（Maven Central；许可取自 POM；2.8.0 → 2.9.0 经 FG-2 许可基线审阅：MIT 不变）
- Used for: DeviceOwner 身份共享通道（ARC-011，只用 init / isPermissionGranted / requestPermission）。

## Archivo Black（SIL Open Font License 1.1）

- Project: https://github.com/Omnibus-Type/ArchivoBlack
- Copyright 2017 The Archivo Black Project Authors
- Used for: 主题字体（`core/designsystem/src/main/res/font/archivo_black.ttf`）；许可全文
  `docs/design-cards/font-licenses/Archivo-Black-OFL.txt`。

## Baloo 2（SIL Open Font License 1.1）

- Project: https://github.com/EkType/Baloo2
- Copyright 2019 The Baloo 2 Project Authors
- Used for: 潮汐灯主题字体族（`baloo2_bold` / `baloo2_semibold` / `baloo2_extrabold`，
  `core/designsystem/.../theme/tidelamp/TideLampFonts.kt`）；许可全文 `docs/design-cards/font-licenses/Baloo-2-OFL.txt`。

## 运行时依赖（随 APK 分发的二进制构件）

APK 的运行时闭包由 CI 字节扫描逐构件登记许可与字节归属（M7-PROD-GATE，`tools/cleanroom_bytescan.py`），
机器可读清单见 `docs/implementation/M7/DL-029_FG签署材料/cleanroom-bytescan.json`（schema
`abyss-cleanroom-bytescan-v2`，每条含构件坐标、文件 SHA-256、许可与证据来源）。截至 v0.12.250：
**152 个构件文件 / 221 个模块构件，GPL 家族 0，弱著佐权 1（Rhino）**。按许可家族汇总：

| 许可家族 | 许可 | 构件（主干） |
|---|---|---|
| 宽松 | Apache License 2.0 | AndroidX 全家族（activity / appcompat / compose / core / fragment / lifecycle / material3 / room / appsearch / appfunctions / work / graphics-path 原生库 …）、Google Material、Kotlin 标准库与协程 / 序列化、OkHttp、Okio、Guava（android 变体）、ZXing core、Apache Commons（compress / io / codec / lang3）、Haze、Google Auto Service annotations |
| 宽松 | MIT | Shizuku api / provider / aidl / shared、Dhizuku-API |
| 宽松 | CC0 1.0 | net.i2p.crypto:eddsa（通道清单 detached 签名验签） |
| 宽松 | 0BSD | org.tukaani:xz（VCDIFF 补丁 LZMA 段解码） |
| 弱著佐权 | MPL 2.0 | Mozilla Rhino（见上）；OkHttp 携带的 public suffix 列表（数据） |

AndroidX 构件自带的 `META-INF/androidx/*/LICENSE.txt` 与 OkHttp 的 `okhttp3/internal/publicsuffix/NOTICE`
已随 APK 原样打包；其余 Apache-2.0 构件的许可副本以本文件及上述各节为准。

> 本文件是技术侧致谢与许可登记，不构成法律意见；FG-4 的正式过审由负责人与法务另行签署。

### Apache License 2.0（全文）

```
                                 Apache License
                           Version 2.0, January 2004
                        http://www.apache.org/licenses/

   TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

   1. Definitions.

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.

      "Licensor" shall mean the copyright owner or entity authorized by
      the copyright owner that is granting the License.

      "Legal Entity" shall mean the union of the acting entity and all
      other entities that control, are controlled by, or are under common
      control with that entity. For the purposes of this definition,
      "control" means (i) the power, direct or indirect, to cause the
      direction or management of such entity, whether by contract or
      otherwise, or (ii) ownership of fifty percent (50%) or more of the
      outstanding shares, or (iii) beneficial ownership of such entity.

      "You" (or "Your") shall mean an individual or Legal Entity
      exercising permissions granted by this License.

      "Source" form shall mean the preferred form for making modifications,
      including but not limited to software source code, documentation
      source, and configuration files.

      "Object" form shall mean any form resulting from mechanical
      transformation or translation of a Source form, including but
      not limited to compiled object code, generated documentation,
      and conversions to other media types.

      "Work" shall mean the work of authorship, whether in Source or
      Object form, made available under the License, as indicated by a
      copyright notice that is included in or attached to the work
      (an example is provided in the Appendix below).

      "Derivative Works" shall mean any work, whether in Source or Object
      form, that is based on (or derived from) the Work and for which the
      editorial revisions, annotations, elaborations, or other modifications
      represent, as a whole, an original work of authorship. For the purposes
      of this License, Derivative Works shall not include works that remain
      separable from, or merely link (or bind by name) to the interfaces of,
      the Work and Derivative Works thereof.

      "Contribution" shall mean any work of authorship, including
      the original version of the Work and any modifications or additions
      to that Work or Derivative Works thereof, that is intentionally
      submitted to Licensor for inclusion in the Work by the copyright owner
      or by an individual or Legal Entity authorized to submit on behalf of
      the copyright owner. For the purposes of this definition, "submitted"
      means any form of electronic, verbal, or written communication sent
      to the Licensor or its representatives, including but not limited to
      communication on electronic mailing lists, source code control systems,
      and issue tracking systems that are managed by, or on behalf of, the
      Licensor for the purpose of discussing and improving the Work, but
      excluding communication that is conspicuously marked or otherwise
      designated in writing by the copyright owner as "Not a Contribution."

      "Contributor" shall mean Licensor and any individual or Legal Entity
      on behalf of whom a Contribution has been received by Licensor and
      subsequently incorporated within the Work.

   2. Grant of Copyright License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      copyright license to reproduce, prepare Derivative Works of,
      publicly display, publicly perform, sublicense, and distribute the
      Work and such Derivative Works in Source or Object form.

   3. Grant of Patent License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      (except as stated in this section) patent license to make, have made,
      use, offer to sell, sell, import, and otherwise transfer the Work,
      where such license applies only to those patent claims licensable
      by such Contributor that are necessarily infringed by their
      Contribution(s) alone or by combination of their Contribution(s)
      with the Work to which such Contribution(s) was submitted. If You
      institute patent litigation against any entity (including a
      cross-claim or counterclaim in a lawsuit) alleging that the Work
      or a Contribution incorporated within the Work constitutes direct
      or contributory patent infringement, then any patent licenses
      granted to You under this License for that Work shall terminate
      as of the date such litigation is filed.

   4. Redistribution. You may reproduce and distribute copies of the
      Work or Derivative Works thereof in any medium, with or without
      modifications, and in Source or Object form, provided that You
      meet the following conditions:

      (a) You must give any other recipients of the Work or
          Derivative Works a copy of this License; and

      (b) You must cause any modified files to carry prominent notices
          stating that You changed the files; and

      (c) You must retain, in the Source form of any Derivative Works
          that You distribute, all copyright, patent, trademark, and
          attribution notices from the Source form of the Work,
          excluding those notices that do not pertain to any part of
          the Derivative Works; and

      (d) If the Work includes a "NOTICE" text file as part of its
          distribution, then any Derivative Works that You distribute must
          include a readable copy of the attribution notices contained
          within such NOTICE file, excluding those notices that do not
          pertain to any part of the Derivative Works, in at least one
          of the following places: within a NOTICE text file distributed
          as part of the Derivative Works; within the Source form or
          documentation, if provided along with the Derivative Works; or,
          within a display generated by the Derivative Works, if and
          wherever such third-party notices normally appear. The contents
          of the NOTICE file are for informational purposes only and
          do not modify the License. You may add Your own attribution
          notices within Derivative Works that You distribute, alongside
          or as an addendum to the NOTICE text from the Work, provided
          that such additional attribution notices cannot be construed
          as modifying the License.

      You may add Your own copyright statement to Your modifications and
      may provide additional or different license terms and conditions
      for use, reproduction, or distribution of Your modifications, or
      for any such Derivative Works as a whole, provided Your use,
      reproduction, and distribution of the Work otherwise complies with
      the conditions stated in this License.

   5. Submission of Contributions. Unless You explicitly state otherwise,
      any Contribution intentionally submitted for inclusion in the Work
      by You to the Licensor shall be under the terms and conditions of
      this License, without any additional terms or conditions.
      Notwithstanding the above, nothing herein shall supersede or modify
      the terms of any separate license agreement you may have executed
      with Licensor regarding such Contributions.

   6. Trademarks. This License does not grant permission to use the trade
      names, trademarks, service marks, or product names of the Licensor,
      except as required for reasonable and customary use in describing the
      origin of the Work and reproducing the content of the NOTICE file.

   7. Disclaimer of Warranty. Unless required by applicable law or
      agreed to in writing, Licensor provides the Work (and each
      Contributor provides its Contributions) on an "AS IS" BASIS,
      WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
      implied, including, without limitation, any warranties or conditions
      of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
      PARTICULAR PURPOSE. You are solely responsible for determining the
      appropriateness of using or redistributing the Work and assume any
      risks associated with Your exercise of permissions under this License.

   8. Limitation of Liability. In no event and under no legal theory,
      whether in tort (including negligence), contract, or otherwise,
      unless required by applicable law (such as deliberate and grossly
      negligent acts) or agreed to in writing, shall any Contributor be
      liable to You for damages, including any direct, indirect, special,
      incidental, or consequential damages of any character arising as a
      result of this License or out of the use or inability to use the
      Work (including but not limited to damages for loss of goodwill,
      work stoppage, computer failure or malfunction, or any and all
      other commercial damages or losses), even if such Contributor
      has been advised of the possibility of such damages.

   9. Accepting Warranty or Additional Liability. While redistributing
      the Work or Derivative Works thereof, You may choose to offer,
      and charge a fee for, acceptance of support, warranty, indemnity,
      or other liability obligations and/or rights consistent with this
      License. However, in accepting such obligations, You may act only
      on Your own behalf and on Your sole responsibility, not on behalf
      of any other Contributor, and only if You agree to indemnify,
      defend, and hold each Contributor harmless for any liability
      incurred by, or claims asserted against, such Contributor by reason
      of your accepting any such warranty or additional liability.

   END OF TERMS AND CONDITIONS

   APPENDIX: How to apply the Apache License to your work.

      To apply the Apache License to your work, attach the following
      boilerplate notice, with the fields enclosed by brackets "[]"
      replaced with your own identifying information. (Don't include
      the brackets!)  The text should be enclosed in the appropriate
      comment syntax for the file format. We also recommend that a
      file or class name and description of purpose be included on the
      same "printed page" as the copyright notice for easier
      identification within third-party archives.

   Copyright [yyyy] [name of copyright owner]

   Licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.
```

## MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

---

## Rajdhani（SIL Open Font License 1.1）

Abyss Tools contains a Latin-subset build of the Rajdhani font family used by
the Cyberpunk 2077 theme HUD typography (`N-UI-009`), distributed under the
SIL Open Font License 1.1.

- Project: https://github.com/google/fonts/tree/main/ofl/rajdhani
- Copyright (c) 2014 Indian Type Foundry (contact: itf@indiantypefoundry.com)
- Used for: Latin glyph & digit rendering of the Cyberpunk 2077 theme titles
  / labels (static weights Regular / SemiBold / Bold, subset to Basic Latin,
  Latin-1, Latin Extended-A, common punctuation; ~60KB per weight, under
  `core/designsystem/src/main/res/font/`; three weights total ≈184KB, within
  the ≤200KB budget of N-UI-009 §4.1). Subsetting is explicitly permitted by
  OFL 1.1 §1 ("modification"); CJK glyphs fall back to platform fonts — no
  CJK font assets are added.
- License: SIL Open Font License 1.1 — https://openfontlicense.org/open-font-license-official-faq/

Permission is hereby granted, free of charge, to any person obtaining a copy
of the fonts licensable under the SIL Open Font License 1.1 (the "Fonts") to
use, study, copy, merge, embed, modify, redistribute, and sell modified or
unmodified copies of the Fonts, subject to the following conditions: (1)
neither the Fonts nor any derivative works may be sold or distributed under
any other name, with "Reserved Font Name" restrictions honored; (2) the
complete license text accompanies any redistribution of the Fonts or
derivative works; (3) copyright notices and the complete license text are
preserved in all copies or substantial portions of the Fonts. THE FONTS ARE
PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED. The full
SIL Open Font License 1.1 text is available at
https://openfontlicense.org/license/ and at the source repository above.

<!-- N-UI-009：Rajdhani 三字重经规格评审恢复（v0.12 合并批次曾随夜之城
     整档替换路线退役删除；本批 §4.1 恢复裁决 + OFL 声明同批登记，
     预算 ≤200KB 由规格验收承担）。 -->

---

## JetBrains Mono（SIL Open Font License 1.1）

Abyss Tools contains a Latin-subset build of the JetBrains Mono font family
used by the Cyberpunk 2077 theme HUD monospace layer (`N-UI-009 §4.3`),
distributed under the SIL Open Font License 1.1.

- Project: https://github.com/JetBrains/JetBrainsMono
- Copyright (c) 2020 JetBrains, s.r.o.
- Used for: monospace glyph & digit rendering of the Cyberpunk 2077 theme
  data readouts / terminal code / decorative micro-code (static weights
  Regular / Medium / SemiBold / Bold, subset to Basic Latin, Latin-1,
  common punctuation with OpenType ligature features liga/calt stripped for
  rendering determinism; ~30KB per weight, under
  `core/designsystem/src/main/res/font/`; four weights total ≈122KB, with
  identical cmap coverage across weights). Subsetting is explicitly
  permitted by OFL 1.1 §1 ("modification"); CJK glyphs fall back to
  platform fonts — no CJK font assets are added.
- License: SIL Open Font License 1.1 — https://openfontlicense.org/open-font-license-official-faq/

Permission is hereby granted, free of charge, to any person obtaining a copy
of the fonts licensable under the SIL Open Font License 1.1 (the "Fonts") to
use, study, copy, merge, embed, modify, redistribute, and sell modified or
unmodified copies of the Fonts, subject to the following conditions: (1)
neither the Fonts nor any derivative works may be sold or distributed under
any other name, with "Reserved Font Name" restrictions honored; (2) the
complete license text accompanies any redistribution of the Fonts or
derivative works; (3) copyright notices and the complete license text are
preserved in all copies or substantial portions of the Fonts. THE FONTS ARE
PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED. The full
SIL Open Font License 1.1 text is available at
https://openfontlicense.org/license/ and at the source repository above.

<!-- N-UI-009 §4.3 修订：HUD 等宽层换装 JetBrains Mono 拉丁子集（此前系统
     Monospace 随设备漂移）；Regular / Bold 两字重先批入族（≈61KB），同日
     第二批补齐 Medium / SemiBold 成四字重全档（≈122KB，四档 cmap 一致），
     消除 hudMonoStyle 基座字重的最近字重回落。预算由规格验收承担
     （≤Rajdhani 单家族预算口径 ×2）。 -->

