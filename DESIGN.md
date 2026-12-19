---
version: alpha
name: Candy Wheel
description: "The whole screen is a hand-held device moulded in one grainy candy plastic — cyan, magenta, grape, lime or gunmetal — with a single near-black display window up top and a 200pt round control ring below. Pixel-bitmap headlines, a half-picture/half-readout window and chrome charms make it a plaything you own; colour comes only from the body the person picks and one lighter ring tint."
colors:
  primary: "#08A8E0"
  accent: "#F5D442"
  light:
    body-cyan: "#08A8E0"
    body-magenta: "#C01868"
    body-grape: "#6E2276"
    body-lime: "#A0D068"
    body-gunmetal: "#6E6A6C"
    window: "#16161A"
    window-text: "#F4F4F4"
    window-secondary: "#A9A9A9"
    window-hairline: "#2E2E34"
    on-body: "#FFFFFF"
    on-body-ink: "#1F2224"
    settings-canvas: "#F9F9F9"
    settings-well: "#EBEAEA"
    settings-ink: "#1F2224"
    settings-secondary: "#6B6B6B"
    settings-tertiary: "#A3A3A3"
    key-button: "#F2F1EE"
    destructive: "#F04848"
    save-bar: "#3A3A3A"
  dark:
    window: "#16161A"
    window-text: "#F4F4F4"
    window-secondary: "#A9A9A9"
    window-hairline: "#2E2E34"
    on-body: "#FFFFFF"
    on-body-ink: "#1F2224"
    settings-canvas: "#141414"
    settings-well: "#262626"
    settings-ink: "#F4F4F4"
    settings-secondary: "#A9A9A9"
    settings-tertiary: "#6B6B6B"
    key-button: "#F2F1EE"
    destructive: "#F04848"
    save-bar: "#3A3A3A"
typography:
  headline: { fontFamily: Pixel Mono, fontSize: 32px, fontWeight: 400, lineHeight: 1.0, letterSpacing: 1px }
  window-title: { fontFamily: Pixel Mono, fontSize: 34px, fontWeight: 400, lineHeight: 1.0, letterSpacing: 1px }
  window-figure: { fontFamily: Pixel Mono, fontSize: 30px, fontWeight: 400, lineHeight: 1.0, letterSpacing: 0.5px }
  window-subtitle: { fontFamily: SF Pro, fontSize: 13px, fontWeight: 500, lineHeight: 1.3, letterSpacing: 0px }
  window-label: { fontFamily: SF Pro, fontSize: 12px, fontWeight: 400, lineHeight: 1.3, letterSpacing: 0px }
  row: { fontFamily: SF Pro, fontSize: 13px, fontWeight: 400, lineHeight: 1.25, letterSpacing: 0px }
  row-index: { fontFamily: SF Mono, fontSize: 12px, fontWeight: 400, lineHeight: 1.25, letterSpacing: 0px }
  ring-label: { fontFamily: SF Pro, fontSize: 11px, fontWeight: 600, lineHeight: 1.0, letterSpacing: 0.8px }
  status: { fontFamily: SF Pro, fontSize: 10px, fontWeight: 600, lineHeight: 1.0, letterSpacing: 0.8px }
  toggle-label: { fontFamily: SF Pro, fontSize: 10px, fontWeight: 700, lineHeight: 1.0, letterSpacing: 1px }
  micro: { fontFamily: SF Pro, fontSize: 7px, fontWeight: 600, lineHeight: 1.0, letterSpacing: 1.2px }
rounded:
  device: 44px
  window: 14px
  window-frame: 18px
  row: 2px
  meter-cell: 1px
  toggle: 9999px
  ring: 9999px
  swatch: 9999px
spacing:
  margin: 26px
  window-height: 300px
  window-padding: 12px
  ring-diameter: 200px
  center-key: 84px
  toggle-height: 26px
  row-height: 27px
  section-gap: 32px
---

# Design System: Candy Wheel (iOS)

All dimensions are iOS points (front matter writes px; 1px = 1pt). Reference device: iPhone 17 Pro, 402pt wide.

## 1. Visual Theme & Atmosphere

The screen is the moulded shell of a pocket player: one flat candy plastic (cyan, magenta, grape, lime or gunmetal) edge to edge under 3% mono grain, a 1pt lighter bevel 6pt inside the edge, screws at the corners. A white pixel-bitmap headline (`UNWIND`, `WEEK`) sits top-left like a moulded logo.

The top third is **one near-black display window**: left half a full-bleed pixel-art picture, right half a terse readout (eyebrow, giant pixel word or figure, meters, key-value rows). The bottom half is the **control ring**: a 200pt disc in a lighter tint of the body or a contrasting candy, caps label on top, ◀ ▶ at the sides, ▶II below, a pearly centre key.

Hardware details surround it: edge toggles, battery and volume flanking the ring, a speaker grille, corner ornaments (sparkles, pearls, chrome charms). Mode: **single-mode device face** — dark inside the window, body hue outside, unchanged by system appearance; only settings pages follow light/dark (`dark` tokens omit body hues: identical).

**Key Characteristics:**
- Single-hue grainy body, no gradient; 1pt bevel at 6pt inset, r44
- One window: 350×300pt, r14, `#16161A`, split picture / readout
- Headlines and window hero words in bitmap pixel monospace, all caps
- 200pt ring, 84pt centre key; all main actions on it
- Ridged capsule toggles (52×26pt) with caps label + `ON`
- Status chip top-right: 6pt yellow `#F5D442` dot + caps counter
- Ornaments only in bottom corners
- No tab bar, no nav bar, no blur

## 2. Color Palette & Roles

### Ink
- **On-body** `#FFFFFF` (headlines, labels); **on-body ink** `#1F2224` for glyphs on light rings.
- **Window text** `#F4F4F4` / **secondary** `#A9A9A9`: 17.2:1 and 7.9:1 on `#16161A`.
- **Settings** leave the body: `#1F2224`/`#6B6B6B`/`#A3A3A3` on `#F9F9F9`, wells `#EBEAEA`; dark `#141414`/`#262626`.

### Surfaces
- **Body**: picked plastic; window frame body −25%, wells body −35%.
- **Window** `#16161A`; hairlines and empty cells `#2E2E34`.
- **Ring tints** (as seen): cyan → ice `#A8DDF5`; magenta → candy pink `#F4B4D0`; grape → lime `#A0D068`; gunmetal → magenta `#C01868`. Drop `black 25% / r12 / y6`.
- **Centre key** `#F2F1EE`, 1pt `black 15%` bevel.

### Accent discipline
- Window accent = ring tint (meters, active row, bars); never a new hue.
- Yellow `#F5D442`: status dot and battery cells only.
- Coral `#F04848` only on destructive keys; save is a graphite bar `#3A3A3A` with white label.

## 3. Typography & Hierarchy

| Role | Font | Size | Weight | Tracking | Use |
|---|---|---|---|---|---|
| Headline | Pixel Mono | 32pt | 400 | +1 | Screen word top-left, white, caps |
| Window title | Pixel Mono | 34pt | 400 | +1 | `RAIN`, `GUNMETAL` hero word |
| Window figure | Pixel Mono | 30pt | 400 | +0.5 | `420`, `44:12` |
| Window subtitle | SF Pro | 13pt | 500 | 0 | Descriptor under the hero word |
| Window label | SF Pro | 12pt | 400 | 0 | Eyebrows, meter names, key-value |
| Row | SF Pro | 13pt | 400 | 0 | List titles and durations |
| Row index | SF Mono | 12pt | 400 | 0 | `01`–`12` in secondary |
| Ring label | SF Pro | 11pt | 600 | +0.8 | `SCENES`, `MIX`, `DAYS`, `WEAR` caps |
| Status | SF Pro | 10pt | 600 | +0.8 | Top-right counter caps |
| Toggle label | SF Pro | 10pt | 700 | +1 | `LOOP`, `TIMER`, `GRAIN` |
| Micro | SF Pro | 7pt | 600 | +1.2 | `ON`, `BATT`, `VOL`, footer line |

Pixel face only for headline, hero word, hero figure. Caps on hardware, sentence case in the window; `.monospacedDigit()`. Chinese: PingFang SC Semibold for labels and window text at the same sizes; Latin headlines keep the pixel face.

## 4. Component & Surface Craft

- **Display window**: 350×300pt, top at y 96; 2pt body-darker frame, r18/r14; 1pt `black 40%` inner shadow on top half. Picture fills left 165pt, nearest-neighbour.
- **Readout**: eyebrow → hero word (4pt) → subtitle → meters (18pt) → hairline → timer figure + right-aligned `off at` → progress strip.
- **Segment meter**: 8 cells 8×5pt, 2pt gap; filled ring tint, empty `#2E2E34`.
- **List**: 27pt rows: mono index, title, duration right. Playing row in ring tint + `▶`. Selected row inverted `#F4F4F4`/`#1F2224`, 44pt, 11pt detail line. 2pt scroll indicator.
- **Swatches**: 5 × 30pt circles, 18pt gap, 18pt under window; current body = 2pt white ring.
- **Capsule toggle**: 52×26pt well (body −35%), knob in ring tint with three grip ridges, white rim. Label caps + `ON` micro beside it, 14pt gap; pinned to margins.
- **Control ring**: 200pt; label 18pt from top; 10pt ◀ ▶ 22pt from sides; ▶II bottom; 2pt dots on diagonals. 84pt centre key in a 100pt recessed well (tint −15%).
- **Battery / volume**: 18×54pt pills flanking the ring; 4 yellow cells / ribbed chrome; micro caption.
- **Grille**: 120×30pt, 2pt holes, body −30%.
- **Ornaments**: ≤2, corners, 44–60pt.
- **Footer**: micro caps model line, 50% white, 8pt screws at corners.

## 5. Layout, Spacing & Rhythm

- Screen margin 26pt; window inset 26pt each side; window padding 12pt.
- Headline at y 64, status chip baseline-aligned right; window 12pt below.
- Gaps: window→toggles 20pt, toggles→ring 32pt, ring→grille 40pt.
- Bottom safe inset 34pt. The face never scrolls; lists scroll inside the window.
- Centre everything except headline, status and toggles; leave bare plastic between parts.

## 6. Data, Media & Interactive States

- **Bars**: 7 × 10pt, 8pt gap, square tops; above goal = ring tint, else `#F4F4F4`; 1pt dashed goal line; day initials 10pt.
- **Timer**: pixel figure + 3pt white cell strip.
- **Pressed**: keys scale 0.97, shadow y6 → y2, light haptic; ring rotation ticks rows.
- **Empty**: dim pixel static in the picture half; 13pt secondary hint `Turn the ring to browse`.
- **Disabled**: 40% opacity; body never greys.

## 7. Do's & Don'ts

**Do**
- Fill the screen with one candy body the person picks.
- Put every main action on the ring: back, forward, play and the centre key.
- Split the window: picture / readout.
- Take window accents from the ring.
- Use pixel type only for headline, hero word and hero figure.

**Don't**
- Never use body gradients.
- Never add a tab bar; the ring navigates.
- Never use frosted blur.
- Never show more than one display window.
- Never let ornaments cover the ring or the window.
- Don't add accent hues; coral is destructive-only.
- Don't blur pixel art.
