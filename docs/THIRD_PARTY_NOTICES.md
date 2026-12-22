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

