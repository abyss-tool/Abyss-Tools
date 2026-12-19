---
version: alpha
name: Posy Laurel
description: "A soft, celebratory iOS style: cool off-white canvas with faint sunburst rays, heavy rounded type, one coral pink for every action and big number, pale outlined laurels crowning the hero figure, and a family of scalloped flower shapes — a sunny mascot with a tiny face, a lilac blob — tied by one looping red ribbon."
colors:
  primary: "#FF8796"
  accent: "#FFC53D"
  light:
    canvas: "#F4F3F6"
    surface: "#FFFFFF"
    ink: "#1F1D24"
    secondary: "#6F6C78"
    tertiary: "#A9A6B2"
    hairline: "#E7E5EC"
    coral: "#FF8796"
    coral-deep: "#F4667A"
    coral-soft: "#FFE4E8"
    laurel: "#FFC6CE"
    ribbon: "#F0525C"
    lilac: "#D9D0F3"
    lilac-soft: "#EFEBFA"
    plum: "#4B4066"
    sunny: "#FFC53D"
    sunny-soft: "#FFF1CC"
    sunny-ink: "#B07A00"
  dark:
    canvas: "#17151C"
    surface: "#221F29"
    ink: "#F5F3F8"
    secondary: "#A5A1AF"
    tertiary: "#6E6A79"
    hairline: "#322E3B"
    coral: "#FF8796"
    coral-deep: "#FF9BA8"
    coral-soft: "#4A2A31"
    laurel: "#6B3D45"
    ribbon: "#F0525C"
    lilac: "#5A4F7E"
    lilac-soft: "#2C2740"
    plum: "#D9D0F3"
    sunny: "#FFC53D"
    sunny-soft: "#423616"
    sunny-ink: "#FFD877"
typography:
  display: { fontFamily: SF Pro Rounded, fontSize: 33px, fontWeight: 700, lineHeight: 1.12, letterSpacing: -0.6px }
  figure: { fontFamily: SF Pro Rounded, fontSize: 62px, fontWeight: 800, lineHeight: 1.0, letterSpacing: -1.5px }
  figure-small: { fontFamily: SF Pro Rounded, fontSize: 44px, fontWeight: 800, lineHeight: 1.0, letterSpacing: -1px }
  title: { fontFamily: SF Pro Rounded, fontSize: 28px, fontWeight: 700, lineHeight: 1.15, letterSpacing: -0.5px }
  card-title: { fontFamily: SF Pro Rounded, fontSize: 24px, fontWeight: 700, lineHeight: 1.18, letterSpacing: -0.4px }
  section: { fontFamily: SF Pro Rounded, fontSize: 20px, fontWeight: 700, lineHeight: 1.2 }
  row-title: { fontFamily: SF Pro Rounded, fontSize: 16px, fontWeight: 600, lineHeight: 1.25 }
  button: { fontFamily: SF Pro Rounded, fontSize: 17px, fontWeight: 600, lineHeight: 1.0 }
  body: { fontFamily: SF Pro Rounded, fontSize: 15px, fontWeight: 400, lineHeight: 1.4 }
  meta: { fontFamily: SF Pro Rounded, fontSize: 13px, fontWeight: 500, lineHeight: 1.3 }
  kicker: { fontFamily: SF Pro Rounded, fontSize: 12px, fontWeight: 700, lineHeight: 1.0 }
  tab: { fontFamily: SF Pro Rounded, fontSize: 11px, fontWeight: 600, lineHeight: 1.0 }
rounded:
  button: 18px
  day-chip: 18px
  tile: 24px
  card: 28px
  hero-card: 32px
  sheet-top: 38px
  capsule: 9999px
spacing:
  margin: 20px
  card-padding: 18px
  card-gap: 12px
  section-gap: 18px
  button-height: 56px
  ribbon-width: 15px
  laurel-stroke: 2.4px
  tab-height: 84px
---

# Design System: Posy Laurel (iOS)

All dimensions are iOS points (front matter writes `px`; 1px = 1pt). Reference device: iPhone 17 Pro, 402pt wide. Light mode is the designed mode; dark tokens are a derived fallback.

## 1. Visual Theme & Atmosphere

Posy Laurel feels like a congratulations card that happens to be an app. The canvas is a cool off-white (`#F4F3F6`) with **white sunburst rays** fanning from low on the screen — read as light, not pattern. On it sit borderless white cards and one large **white bottom sheet** with 38pt top corners.

The personality comes from a small family of **scalloped shapes**. One polar-curve blob is reused at every scale: seven deep lobes in sunny yellow with two dot eyes, blush cheeks and a small smile is the mascot; thirteen shallow lobes in lilac is the "cushion" the mascot sits on; nine lobes at 28–50pt becomes the icon badge and the checklist tick. A single **looping ribbon** (`#F0525C`, 15pt stroke, round caps) swings behind the illustration and is the only saturated red in the product.

Numbers are treated as awards. The hero figure on a screen is set in heavy rounded coral and flanked by a pair of **outlined pale-pink laurel branches** — `40 weeks`, `164 days together`. Everything else is calm: near-black rounded type, grey secondary copy, coral reserved for the one button and the one number.

## 2. Color Palette & Roles

### Ink
- **Ink** `#1F1D24`: headlines, values, row titles, mascot eyes and smile.
- **Secondary** `#6F6C78`: body copy, units, card captions.
- **Tertiary** `#A9A6B2`: axis labels, inactive tabs, chevrons, unlogged day letters.

### Coral system
- **Coral** `#FF8796`: primary button fill, hero figures, selected day chip, progress fill, line chart stroke.
- **Coral Deep** `#F4667A`: coral used as text on white — kickers, inline links, selected tab.
- **Coral Soft** `#FFE4E8`: badge and tag backgrounds, the sleepy secondary mascot.
- **Ribbon** `#F0525C`: the ribbon stroke and the 11pt notification dot. Nothing else.

### Supporting pastels
- **Lilac** `#D9D0F3` / **Lilac Soft** `#EFEBFA`: cushion blob, hero card and detail hero background, healthy-range band.
- **Plum** `#4B4066`: text on lilac, the hydration ring, small bud accents, shadow tint.
- **Sunny** `#FFC53D` / **Sunny Soft** `#FFF1CC` / **Sunny Ink** `#B07A00`: the mascot, today's bar, sleep and community badges.

Coral is for actions and achievements, lilac for calm information, sunny for the character and "today". Never coral text on lilac; use plum.

## 3. Typography & Hierarchy

| Role | Font | Size | Weight | Tracking | Use |
|---|---|---|---|---|---|
| Figure | SF Pro Rounded | 62pt | 800 | −1.5 | Laurel hero number, coral |
| Display | SF Pro Rounded | 33pt | 700 | −0.6 | Cover headline, centred, 2 lines |
| Title | SF Pro Rounded | 28–30pt | 700 | −0.5 | Screen greeting, detail headline |
| Card Title | SF Pro Rounded | 24pt | 700 | −0.4 | Hero card statement |
| Row Title | SF Pro Rounded | 16pt | 600 | 0 | Feed rows, checklist |
| Button | SF Pro Rounded | 17pt | 600 | 0 | White on coral |
| Body | SF Pro Rounded | 15pt | 400 | 0 | Paragraphs, 3pt extra line spacing |
| Kicker | SF Pro Rounded | 12pt | 700 | 0 | Coral-deep label above a row title |

Principles: sentence case, no all-caps. A laurel figure always pairs a coral numeral with an 17–18pt semibold ink caption directly beneath, with negative spacing so they read as one lockup.

## 4. Component & Surface Craft

- **Coral button**: full width, 56pt tall, 18pt continuous radius, coral fill, white 17pt semibold label. No shadow, no gradient. One per screen.
- **Bottom sheet**: white, top corners 38pt, bottom flush with the screen edge. Padding 30pt top, 20pt sides. Holds a single line of 18pt semibold copy, the button, then a two-tone text link (coral-deep verb + ink remainder).
- **Mascot**: 7-lobe scallop, depth 0.30, rotated 12°. Eyes are 11.5%-width ink circles with a white glint; cheeks are coral at 55%; mouth is a round-capped arc. Moods: smile, wow (oval mouth), sleepy (arc eyes). Minimum size 36pt.
- **Cushion blob**: 13 lobes, depth 0.09, lilac; always larger than the mascot in front of it.
- **Scallop badge**: 9 lobes, depth 0.14, 40–50pt, pastel fill with a semibold SF Symbol at 38% size in the matching ink.
- **Laurel pair**: each branch is a curved stem with six pairs of outlined elliptical leaves and one tip leaf; branch width ≈ 52% of its height; right branch is a mirror.
- **Cards**: white, no border, shadow `plum 5% / r16 / y6`. Radius 24 for tiles and rows, 28 for stat cards, 32 for hero cards.
- **Tab bar**: white, 30pt top corners, four items; selected is coral-deep, others tertiary. Icons sit in a fixed 24pt-high slot so all four labels share one baseline.

## 5. Layout, Spacing & Rhythm

- Screen margin 20pt; card gap 12pt; section gap 16–18pt; card padding 14–20pt.
- Cover: centred headline 28pt below the safe area, 300pt illustration band, laurel lockup floating between the art and the sheet.
- Detail: lilac hero bleeds under the status bar; the white sheet starts about 280pt down and runs to the bottom, with the coral button anchored at its foot. The two-line headline always shows in full — it never truncates; the hero gives up height instead.

## 6. Data, Media & Interactive States

- **Progress bar**: 10pt capsule, white track on lilac cards, coral fill; captions in 13pt semibold plum at both ends.
- **Line chart**: 3.5pt coral stroke with round joins, coral 28% → 0% area fill, a lilac 45% band for the recommended range, three hairline gridlines, and a white end-point with a 4pt coral ring. Latest axis tick turns coral-deep.
- **Bars**: capsule columns, alternating coral 100% / 55%; today's bar is sunny with an ink day letter.
- **Ring**: 11pt stroke, lilac-soft track, plum progress with round cap, a small lilac mascot in the centre.
- **Checklist**: done = coral scallop with white tick; pending = canvas-grey scallop, empty.

## 7. Do's & Don'ts

**Do**
- Crown exactly one number per screen with laurels and set it in coral.
- Reuse the scallop shape for mascot, blobs, badges and ticks so the family stays coherent.
- Keep the sunburst white-on-off-white; it should disappear at a glance.

**Don't**
- Don't outline cards or add hairline borders; surfaces separate by fill alone.
- Don't use the ribbon red for buttons, text or charts.
- Don't mix in sharp-cornered or non-rounded typefaces.
- Don't use saturated green/red for health states; use lilac, plum and sunny.
