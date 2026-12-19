---
version: alpha
name: Tuft Tally
description: "A cheerful, sticker-like iOS style for a knitting and crochet companion: a rose-pink wave poured over a warm cream canvas, chunky expanded black headlines in deep oxblood, cream-white cards outlined in 1.5pt oxblood with a solid drop edge beneath them, one flame-orange action per screen, and fabric swatches drawn stitch by stitch in Canvas. A small thread-spool mascot keeps it friendly."
colors:
  primary: "#5E1A1E"
  accent: "#F9531B"
  light:
    canvas: "#F8EBE2"
    surface: "#FFFDFA"
    wave: "#F5AFAB"
    wave-soft: "#FAD3CE"
    blush: "#FCE4DC"
    ink: "#5E1A1E"
    secondary: "#8A4A4C"
    tertiary: "#B98C89"
    hairline: "#EBD3C8"
    flame: "#F9531B"
    brick: "#B8474A"
    butter: "#F7CE6B"
    sage: "#A9C29A"
    sky: "#A9C6DC"
  dark:
    canvas: "#241214"
    surface: "#321A1C"
    wave: "#7A3A3D"
    wave-soft: "#55282B"
    blush: "#43242A"
    ink: "#FBE9E1"
    secondary: "#D5A9A5"
    tertiary: "#96706E"
    hairline: "#4A2B2D"
    flame: "#FF6A36"
    brick: "#D56A6C"
    butter: "#E0B552"
    sage: "#8FAA80"
    sky: "#8DAEC6"
typography:
  wordmark: { fontFamily: SF Pro Expanded, fontSize: 50px, fontWeight: 900, lineHeight: 0.86, letterSpacing: -1.5px }
  display: { fontFamily: SF Pro Expanded, fontSize: 34px, fontWeight: 900, lineHeight: 0.92, letterSpacing: -1px }
  counter: { fontFamily: SF Pro Expanded, fontSize: 68px, fontWeight: 900, lineHeight: 1.0, letterSpacing: -3px }
  figure: { fontFamily: SF Pro Expanded, fontSize: 52px, fontWeight: 900, lineHeight: 1.0, letterSpacing: -2px }
  card-title: { fontFamily: SF Pro Rounded, fontSize: 22px, fontWeight: 800, lineHeight: 1.15 }
  row-title: { fontFamily: SF Pro Rounded, fontSize: 17px, fontWeight: 800, lineHeight: 1.2 }
  button: { fontFamily: SF Pro Rounded, fontSize: 18px, fontWeight: 800, lineHeight: 1.0 }
  instruction: { fontFamily: SF Pro Rounded, fontSize: 18px, fontWeight: 600, lineHeight: 1.35 }
  body: { fontFamily: SF Pro Rounded, fontSize: 14px, fontWeight: 600, lineHeight: 1.35 }
  meta: { fontFamily: SF Pro Rounded, fontSize: 13px, fontWeight: 700, lineHeight: 1.3 }
  tag: { fontFamily: SF Pro Rounded, fontSize: 12px, fontWeight: 700, lineHeight: 1.0 }
rounded:
  swatch: 16px
  button: 20px
  card: 22px
  hero-card: 26px
  tab-bar: 30px
  tag: 9999px
  round-button: 9999px
spacing:
  margin: 20px
  card-padding: 18px
  card-gap: 14px
  section-gap: 26px
  drop-edge: 4px
  outline: 1.5px
  button-height: 58px
  tab-height: 60px
---

# Design System: Tuft Tally (iOS)

All dimensions are iOS points (front matter writes `px`; 1px = 1pt). Reference device: iPhone 17 Pro, 402pt wide. Light mode is the designed mode; the dark palette is a derived companion.

## 1. Visual Theme & Atmosphere

Tuft Tally looks like a sheet of die-cut stickers laid on warm paper. The canvas is a milky cream (`#F8EBE2`), and every screen opens with a **rose-pink wave** (`#F5AFAB`) poured down from the top edge, ending in one lazy asymmetric curve. Nothing is glassy or blurred: surfaces are flat, opaque and outlined.

The signature object is the **sticker card**: a cream-white (`#FFFDFA`) rounded rectangle with a 1.5pt oxblood (`#5E1A1E`) outline, sitting on a solid oxblood copy of itself offset 3–5pt downward. There are no soft shadows anywhere; depth is drawn, not blurred. Buttons, round icon buttons and the floating tab bar all use the same construction.

Voice comes from **chunky expanded black capitals** in oxblood, stacked like a shop sign, paired with SF Pro Rounded for everything else. Oxblood replaces black entirely. **Flame orange** (`#F9531B`) marks the single thing to tap next. Fabric is never a photo: swatches are drawn stitch by stitch, and a small thread-spool mascot appears where the app wants to cheer.

**Key Characteristics:**
- Cream canvas `#F8EBE2` with a rose wave `#F5AFAB` header on every tabbed screen
- Sticker surfaces: `#FFFDFA` fill, 1.5pt `#5E1A1E` outline, solid oxblood drop edge 3–5pt below
- Headlines in SF Pro Expanded Black, all caps, tight negative tracking, two stacked lines
- Oxblood `#5E1A1E` is the only "black"; secondary text is its tint `#8A4A4C`
- One flame-orange `#F9531B` action per screen, white label
- Floating outlined tab bar; the selected tab expands into an orange pill with its label

## 2. Color Palette & Roles

### Ink
- **Ink** `#5E1A1E`: all headlines, outlines, drop edges, icons, the selected filter tag fill.
- **Secondary** `#8A4A4C`: sub-lines, units, captions.
- **Tertiary** `#B98C89`: timestamps, pending values, dashed forecast outlines.

### Surfaces
- **Canvas** `#F8EBE2`: the only page background.
- **Surface** `#FFFDFA`: cards, secondary buttons, tab bar.
- **Wave** `#F5AFAB`: header wave, past-day bars, stash segment.
- **Blush** `#FCE4DC`: progress tracks, the minus button, neutral tags.
- **Hairline** `#EBD3C8`: 1pt separators inside a card only.

### Accent discipline
- **Flame** `#F9531B`: primary button, plus button, today's bar, the in-progress section marker, main progress fill. Label on Flame is always white.
- **Yarn colours** — butter `#F7CE6B`, sage `#A9C29A`, sky `#A9C6DC`: content only (swatches, stash segments, icon chips, one highlight tag).

Contrast: Ink on Canvas 11.6:1; Ink on Wave 6.6:1; Secondary on Surface 6.9:1. White on Flame is 3.3:1, so it is used only at 15pt heavy and above.

## 3. Typography & Hierarchy

| Role | Font | Size | Weight | Tracking | Use |
|---|---|---|---|---|---|
| Wordmark | SF Pro Expanded | 50pt | 900 | −1.5 | Cover lockup, two lines |
| Display | SF Pro Expanded | 32–34pt | 900 | −1 | Screen titles, all caps |
| Counter | SF Pro Expanded | 68pt | 900 | −3 | The current row number |
| Card Title | SF Pro Rounded | 22pt | 800 | 0 | Hero project name |
| Row Title | SF Pro Rounded | 17–19pt | 800 | 0 | List names, section heads |
| Button | SF Pro Rounded | 18pt | 800 | 0 | All button labels |
| Instruction | SF Pro Rounded | 18pt | 600 | 0 | Pattern text for the row |
| Body | SF Pro Rounded | 14pt | 600 | 0 | Sub-lines |
| Tag | SF Pro Rounded | 12pt | 700 | 0 | Capsule tags |

Principles: expanded black is for names and numbers only, never sentences. Stacked display lines overlap slightly (negative line spacing) so they read as one block. Counts use `.monospacedDigit()`. Display numerals and titles never wrap mid-word or truncate: a big count sits on its own full-width line under its label row, and two-word titles are stacked one word per line. Sentence case everywhere except display titles and the tiny `ROW` eyebrow.

## 4. Component & Surface Craft

- **Sticker card**: Surface fill, 22pt continuous radius (26pt for the hero), 1.5pt Ink outline, Ink drop edge offset 4pt (5pt hero, 3pt for rows and small controls). Padding 18pt; list rows 12pt.
- **Primary button**: Flame fill, 58pt tall, 20pt radius, white 18pt label, sticker outline and 4pt edge.
- **Round button**: 44pt circle (56–58pt for counter controls), same outline, 3pt edge. Plus is Flame, minus is Blush.
- **Tag**: 24pt capsule, 1.2pt outline, 12pt bold label; selected filter inverts to Ink fill with white label.
- **Swatch tile**: 62–84pt square, 16–18pt radius, 1.5pt outline, Canvas-drawn pattern scaled so about five stitches span the tile.
- **Wave header**: Wave fill bleeding under the status bar, 190–250pt tall, bottom edge one S-curve about 34pt deep, lower on the left. On detail the hero swatch itself is clipped to the same wave and outlined.
- **Tab bar**: floating sticker capsule, 22pt side margins, 7pt inner padding; four items; the selected one expands to an outlined Flame pill with icon and label, the rest are Ink icons only.
- **Mascot**: thread spool with butter flanges, brick thread, blush face patch, two short legs and a trailing thread. Appears once per screen at most.

## 5. Layout, Spacing & Rhythm

- Screen margin 20pt; cover buttons inset 36pt.
- Title block starts 10pt below the safe area, on the wave; the first card overlaps the wave's lower edge so cream and pink are both visible behind it.
- Card gap 14pt; section gap 26pt; section heads sit 12pt above their card.
- Bottom content inset 120pt to clear the tab bar or sticky action row.

## 6. Data, Media & Interactive States

- **Weekly bars**: outlined 10pt-radius columns; past days Wave, today Flame with its value in Flame and the weekday letter in an Ink disc; days still ahead are empty dashed Tertiary outlines showing last week's pace.
- **Stash bar**: a single outlined capsule split into yarn-colour segments with 1.5pt Ink dividers, legend dots beneath.
- **Counter**: big numeral between a Blush minus and a Flame plus; progress bar and two meta labels (repeat, stitches on needle) below.
- **Section checklist**: 26pt outlined discs — done is Ink with a white check, current is Flame with a white dot, upcoming is empty; current row count turns Flame.
- **Pressed**: the surface moves down by its edge height and the edge disappears. **Disabled**: Blush fill, Tertiary label, outline kept.

## 7. Do's & Don'ts

**Do**
- Outline every surface in 1.5pt oxblood and give it a solid drop edge.
- Keep exactly one flame-orange action in view.
- Draw fabric with stitches; use yarn colours for content only.

**Don't**
- Don't use blurred shadows, gradients, glass or pure black.
- Don't set sentences in expanded black, or headlines in rounded.
- Don't colour two competing buttons orange.
- Don't use red and green for status; oxblood, flame and blush carry it.
