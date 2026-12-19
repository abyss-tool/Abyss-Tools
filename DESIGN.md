---
version: alpha
name: Tide Lamp
description: "A gentle, family-friendly iOS style: an aqua-to-foam vertical gradient canvas, deep-teal rounded type, cream cards drawn with a 1.2pt sea-glass outline instead of shadow, a chunky pill progress bar beside a white circular back button, and one butter-yellow slab button that carries the single warm note. Illustration is flat Canvas scenery — layered sine waves, a striped lighthouse, a paper boat."
colors:
  primary: "#1E8FA8"
  accent: "#F4DC7A"
  light:
    canvas-top: "#B2E4EB"
    canvas-mid: "#D3F0F2"
    canvas-bottom: "#F6FCFB"
    surface: "#FBFBF0"
    surface-warm: "#F8F7DF"
    well: "#D3F0F2"
    outline: "#7CC5D2"
    track: "#9AD3DC"
    ink: "#0A5B70"
    text: "#14748B"
    secondary: "#4F8C9A"
    primary: "#1E8FA8"
    primary-deep: "#14748B"
    butter: "#F4DC7A"
    butter-deep: "#E7C64A"
    on-primary: "#FFFFFF"
  dark:
    canvas-top: "#0B3A47"
    canvas-mid: "#0A2F3A"
    canvas-bottom: "#08252E"
    surface: "#103F4C"
    surface-warm: "#16454F"
    well: "#14505F"
    outline: "#2E7F90"
    track: "#1F6474"
    ink: "#E6F7F8"
    text: "#BFE6EA"
    secondary: "#7FB6C0"
    primary: "#3FB3CB"
    primary-deep: "#2B9DB4"
    butter: "#F4DC7A"
    butter-deep: "#E7C64A"
    on-primary: "#06313B"
typography:
  display: { fontFamily: SF Pro Rounded, fontSize: 32px, fontWeight: 700, lineHeight: 1.12, letterSpacing: -0.6px }
  title: { fontFamily: SF Pro Rounded, fontSize: 28px, fontWeight: 700, lineHeight: 1.15, letterSpacing: -0.5px }
  figure: { fontFamily: SF Pro Rounded, fontSize: 46px, fontWeight: 700, lineHeight: 1.0, letterSpacing: -1px }
  card-title: { fontFamily: SF Pro Rounded, fontSize: 25px, fontWeight: 700, lineHeight: 1.15, letterSpacing: -0.4px }
  section: { fontFamily: SF Pro Rounded, fontSize: 19px, fontWeight: 700, lineHeight: 1.2 }
  row-title: { fontFamily: SF Pro Rounded, fontSize: 16px, fontWeight: 600, lineHeight: 1.25 }
  body: { fontFamily: SF Pro Rounded, fontSize: 15px, fontWeight: 500, lineHeight: 1.4 }
  button: { fontFamily: SF Pro Rounded, fontSize: 17px, fontWeight: 700, lineHeight: 1.0 }
  meta: { fontFamily: SF Pro Rounded, fontSize: 13px, fontWeight: 500, lineHeight: 1.3 }
  tab: { fontFamily: SF Pro Rounded, fontSize: 11px, fontWeight: 500, lineHeight: 1.0 }
rounded:
  button: 10px
  card: 14px
  hero: 20px
  tab-bar: 20px
  icon-tile: 10px
  pill: 9999px
spacing:
  margin: 20px
  card-padding: 16px
  row-height: 60px
  row-gap: 10px
  section-gap: 22px
  button-height: 56px
  progress-height: 20px
  back-button: 34px
---

# Design System: Tide Lamp (iOS)

All dimensions are iOS points (front matter writes `px`; 1px = 1pt). Reference device: iPhone 17 Pro, 402pt wide.

## 1. Visual Theme & Atmosphere

Tide Lamp is a bedtime quiet-time companion for families, and it looks like shallow water at dusk. Every screen sits on the same **vertical gradient**: sea-glass aqua `#B2E4EB` at the status bar, thinning through `#D3F0F2` to an almost-white foam `#F6FCFB` at the home indicator. Nothing is ever placed on flat white.

Objects are **cream, outlined, and shadowless**. Cards, rows, chips and inputs are filled with `#FBFBF0` and drawn with a 1.2pt `#7CC5D2` outline — the outline, not elevation, separates them from the water. Type is a single rounded geometric sans in **deep teal ink** `#0A5B70`; there is no black or grey anywhere in the system.

Two saturated blocks do the talking. **Teal** `#1E8FA8` is the brand solid — progress fill, selected rows, the streak tile, the featured card. **Butter** `#F4DC7A` is the one warm note, reserved for the primary slab button and tiny "tonight" markers.

**Key Characteristics:**
- Aqua → foam vertical gradient canvas on every screen; no flat backgrounds
- Cream `#FBFBF0` surfaces with a 1.2pt `#7CC5D2` outline and zero shadow
- Monochrome teal typography: ink `#0A5B70`, text `#14748B`, secondary `#4F8C9A`
- Chunky top chrome: 34pt white back circle + 20pt-tall pill progress bar
- Slab buttons: 56pt tall, only 10pt radius, butter fill with ink label
- Selected state inverts: teal fill, white text, butter number badge

## 2. Color Palette & Roles

### Ink
- **Ink** `#0A5B70`: every headline, row title, button label on butter, numerals.
- **Text** `#14748B`: descriptive paragraphs, eyebrow dates, "2 of 4 done".
- **Secondary** `#4F8C9A`: row details, axis labels, unselected tab labels, footnotes.

### Surfaces
- **Canvas gradient** `#B2E4EB → #D3F0F2 → #F6FCFB`, top to bottom.
- **Surface** `#FBFBF0`: cards, rows, chips, tab bar.
- **Well** `#D3F0F2`: icon tiles, ring and bar tracks.
- **Outline** `#7CC5D2` (1.2pt): all cream objects; dashed (3/3) for upcoming days.
- **Track** `#9AD3DC`: unfilled progress, inactive page dots, quote marks at 55%.

### Accent discipline
- **Teal** `#1E8FA8` fills progress, done checks, bars, selected rows and at most one hero block per screen.
- **Butter** `#F4DC7A` appears as: the primary button, today's bar, the streak pill, one tag on a hero. Never as text colour on cream, never as a card fill.

Contrast: Ink on Surface 7.4:1; Ink on Butter 5.6:1; white on Teal 3.8:1 (used at 16pt semibold and above only).

## 3. Typography & Hierarchy

| Role | Font | Size | Weight | Tracking | Use |
|---|---|---|---|---|---|
| Display | SF Pro Rounded | 32pt | 700 | −0.6 | Cover statement, centred, 2 lines |
| Title | SF Pro Rounded | 28pt | 700 | −0.5 | Screen title, left aligned |
| Figure | SF Pro Rounded | 46pt | 700 | −1.0 | Streak numeral on teal |
| Section | SF Pro Rounded | 19pt | 700 | 0 | Group headings |
| Row Title | SF Pro Rounded | 16pt | 600 | 0 | Session and step rows |
| Body | SF Pro Rounded | 15–16pt | 500 | 0 | Descriptions, line spacing +3 |
| Button | SF Pro Rounded | 17pt | 700 | 0 | Slab buttons |
| Meta | SF Pro Rounded | 13–14pt | 500–600 | 0 | Details, eyebrows, chips |

Principles: one family, weight does the hierarchy. Medium (500) is the lightest weight — regular looks thin on the gradient. Sentence case everywhere; no all-caps. Numerals in data use `.monospacedDigit()`.

## 4. Component & Surface Craft

- **Progress chrome**: 34pt white circle with a 13pt bold teal chevron; 10pt gap; a 20pt-tall capsule track (`#9AD3DC` 75%) with a teal capsule fill, minimum 20pt wide.
- **Slab button**: full width, 56pt tall, 10pt continuous radius, butter fill, ink 17pt bold label, optional 14pt leading glyph. Deliberately squarer than the cards.
- **Session row**: 60pt tall cream card, 14pt radius, 12pt padding. 38pt well tile (10pt radius) with a 15pt teal glyph; title + detail; trailing 24pt teal check disc or an outline-coloured chevron.
- **Step row (selected)**: same shape, 58pt tall, teal fill, white text, butter 30pt number disc, speaker glyph trailing.
- **Featured card**: 204pt tall, 20pt radius, teal fill with night scenery on the right half; butter capsule tag, white 25pt title, white 40pt secondary button.
- **Tab bar**: floating cream bar, 20pt radius, outline, 6pt inner padding, the only soft shadow in the system (`ink 10% / r16 / y8`). The selected tab is a teal 14pt-radius tile with white glyph and label.

## 5. Layout, Spacing & Rhythm

- Screen margin 20pt; card padding 16pt; rows 60pt with 10pt gaps.
- Title block starts 8pt under the safe area; chips 16pt below; hero block 18pt below; sections 22pt apart with 12pt between heading and content.
- Primary buttons are always bottom-anchored, 6pt above the safe area; screens with a tab bar never also show a slab button.
- One teal hero block per screen; everything else stays cream.

## 6. Data, Media & Interactive States

- **Bars**: 26pt wide, 8pt radius, teal; today's bar is butter with a butter-deep outline; upcoming days are 22pt dashed outline stubs. Values sit above bars in 12pt bold ink on a surface-coloured patch, so the guide never strikes through a figure. A dashed outline-coloured guide marks the 10-minute nightly goal.
- **Ring**: 64pt, 10pt stroke, round cap, teal on a well track; count (`4/7`) centred in 18pt bold; caption beside it stays within two lines.
- **Illustration**: Canvas only — 3–4 sine-wave bands from `#8FD3DD` down to `#14748B`, cream lighthouse with two teal stripes and an ink roof, butter lamp and linear-gradient beams, butter sun with three white halo rings. Clouds keep clear of header controls; the crescent moon sits below the beam with its bite punched out (never a colour patch); cover quote marks float outside the text block and never touch a glyph.
- **Done**: teal check disc. **Selected**: teal inversion. **Disabled**: 45% opacity, same colours. **Pressed**: scale 0.98, no colour change.

## 7. Do's & Don'ts

**Do**
- Keep the gradient running behind everything, including the tab bar.
- Separate objects with the 1.2pt outline; let cream sit directly on aqua.
- Use butter once per screen as the thing to tap or the thing that is "today".

**Don't**
- Don't introduce black, grey, or a second accent hue — the palette is teal plus butter.
- Don't add drop shadows to cards or rows; only the floating tab bar has one.
- Don't round the slab button into a capsule; its 10pt corners are part of the character.
- Don't use weights below medium, serif faces, or all-caps eyebrows.
