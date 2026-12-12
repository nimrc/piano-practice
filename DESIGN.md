---
version: 1
name: Slate (夜色玻璃)
description: "A quiet night instrument for practising at the piano: night-slate canvas opened by a petrol wash, charcoal liquid glass on the floating chrome only, light serif figures that read from the music stand, steel blue for 'now' and state colours that always travel with a shape."
source: "stringers slate-halo (MIT, komako-workshop/stringers) + COUI 17 components and coui-blur (Apache-2.0, suqi8/coui)"
colors:
  dark:   # main look
    canvas: "#18171C"
    card: "#212025"
    chip: "#2C2B2F"
    hairline: "#FFFFFF1F"
    ink: "#F4F3F1"
    text: "#D6D5D9"
    secondary: "#A9A8AD"
    tertiary: "#86858B"
    accent: "#6FB4D4"        # steel: "now"
    on-accent: "#0E1A21"
    action: "#F4F3F1"        # ink pill
    on-action: "#18171C"
    glass-tint: "#2C2B2F8C"
    glass-rim: "#FFFFFF33"
    haze: ["#1A749D", "#1F4D63", "#26313F"]
    paper: "#1D1C21"         # score page
    music: "#E8E7EA"         # notes on the score page
    correct: "#62B9A1"       # sage  + ✓
    wrong: "#E8875F"         # clay  + ✗
    missed: "#D2B56B"        # gold  + ○
  light:  # cool stone variant
    canvas: "#F4F2ED"
    card: "#FBFAF7"
    chip: "#ECEAE5"
    hairline: "#1B1A1E14"
    ink: "#1B1A1E"
    text: "#3A393E"
    secondary: "#6A696F"
    tertiary: "#8A898F"
    accent: "#2F7FA3"
    on-accent: "#FFFFFF"
    action: "#1B1A1E"
    on-action: "#F4F2ED"
    glass-tint: "#FBFAF7A6"
    glass-rim: "#FFFFFFB3"
    haze: ["#BFDCE8", "#DCE4EA", "#E2E6EE"]
    paper: "#FBFAF7"
    music: "#1B1A1E"
    correct: "#2F8A71"
    wrong: "#B4532A"
    missed: "#9A7418"
typography:
  figure-hero: { family: serif, size: 112sp, weight: 300 }   # metronome BPM
  figure-large: { family: serif, size: 40sp, weight: 300 }   # course counts
  figure: { family: serif, size: 28-34sp, weight: 300 }      # scores, counts
  page-title: { family: serif, size: 26sp, weight: 300 }     # top bar; 22sp on phones
  prompt: { family: serif, size: 26sp, weight: 300 }         # the one sentence per page
  feedback: { family: sans, size: 24sp, weight: 600 }        # 18sp on phones
  control: { family: sans, size: 16-17sp, weight: 500-600 }
  body: { family: sans, size: 15-16sp, weight: 400 }
  meta: { family: sans, size: 13sp, weight: 400 }
rounded:
  card: 22dp
  control: capsule
  glass-bar: 28dp
  rail: 30dp (24dp phone)
  sheet: 32dp top corners
  heat-cell: 6dp
spacing:
  touch: 48dp minimum
  gap: 12dp (6dp phone)
  rail: 84dp (64dp phone)
  bar: 64dp (56dp phone)
  card-padding: 14-24dp
---

## Project overrides

The brief wins over the stringers card where they disagree:

- **Dark is the default**, light is a mapped variant. Settings → 外观 offers 跟随系统 / 浅色 / 深色.
- **Readable from the music stand.** The card's 15pt UI text becomes 16–17sp controls and a 24sp feedback line in SemiBold. The card says "never bold"; the feedback line is the one exception, because it is read from about a metre away.
- **Glass is navigation, not decoration.** The card's glass circles become the COUI side rail, the top bar, sheets and pills. The score and the keyboard are never under glass.
- **State colour as word + shape.** The card names state with a coloured word; here every state also has a glyph (✓ ✗ ○ ● ◐), so colour is never the only signal.
- **Landscape only.** The card's floating bottom tab capsule becomes a floating glass side rail: in landscape the height belongs to the score and the keys.
- **Fonts.** The card's Didot is replaced by the system serif (Noto Serif / Noto Serif CJK) at Light weight; the app bundles no fonts.

## 1. Atmosphere

A fine instrument on a night windowsill. The canvas is night slate; behind every page sits a soft petrol wash (three large radial discs, `haze`), the only atmosphere in the app. Pages are charcoal cards and glass; nothing is filled with colour except the one ink pill per area. Steel blue marks *now*: the score cursor, the next lesson, the selected tab, the key to play.

Light mode keeps the same structure on cool stone `#F4F2ED` with a pale sky wash.

## 2. Colour roles

| Role | Token | Used for |
|---|---|---|
| Canvas | `canvas` | Every page, window background at launch |
| Card | `card` | Lesson cards, the course hero, metronome panels, sheet cards |
| Chip | `chip` | Secondary pills, segment tracks, empty heat cells, ± buttons |
| Ink | `ink` | Titles, figures, selected labels |
| Secondary / tertiary | `secondary`, `tertiary` | Captions, units, legends; tertiary is metadata only |
| Accent (steel) | `accent` | "Now": score cursor, next lesson ring, selected rail item, hinted keys (•), downbeat flash |
| Action | `action` | The one primary pill of an area (开始 / 从头开始 / 继续练习 / 下一题) |
| Glass | `glass-tint`, `glass-rim` | Tint and 0.8dp rim of every floating layer |
| Paper / music | `paper`, `music` | The OSMD page background and note colour |

### Feedback: colour and shape, always together

| State | Colour | Shape | Where it shows |
|---|---|---|---|
| Correct | `correct` (sage) | ✓ | Status line, sight-reading flash halo, rhythm verdict |
| Wrong | `wrong` (clay) | ✗ | Status line, "✗E4" tag on the score, ✗ on the key, ✗ beside the note on the staff |
| Missed (tempo mode) | `missed` (gold) | ○ / dashed tag | "漏" tag with a dashed border on the score, counters |
| Hint | `accent` | • | The key(s) to play next |
| Course | sage / gold / tertiary | ✓ ◐ ○ | Lesson cards and the progress ruler (tick height also encodes it) |
| MIDI | sage / gold / clay / grey | ● ◌ ✗ ○ | The status pill in the top bar |

Sage against clay is a blue-green / vermilion pair that stays distinct for protanopia and deuteranopia; the shapes carry the meaning even in greyscale. The heat map uses one hue (chip → clay) and prints the error count in every cell.

## 3. Typography

- Serif Light for figures (scores, %, BPM, counts), page titles and the one prompt sentence per page.
- Sans for everything that is interface; Medium/SemiBold for controls and the feedback line.
- Never set more than one serif sentence per page.

## 4. Components (all COUI unless noted)

- **Theme**: `COUITheme(colors = lightColorScheme/darkColorScheme(…))` filled from the tokens (`ui/Theme.kt`), so every COUI widget draws in Slate.
- **Glass**: `Modifier.glass()` (`ui/Glass.kt`) = coui-blur `textureBlur` (28dp radius, glass tint, saturation 1.1/1.35) + `Highlight.GlassStrokeMiddleDark/Light` + rim + soft shadow.
- **Top bar**: one 64dp glass bar: page title, the page's own controls (`TopBarActions { … }`), MIDI status, settings.
- **Side rail**: COUI `NavigationRail` (transparent) inside a glass capsule; steel for the selected item. Icon-only on phones.
- **Sheets**: COUI `OverlayBottomSheet` on glass (`GlassSheet`), content in COUI `Card` + `CardListGroup` + preference rows (`SwitchPreference`, `StepperPreference`, `BasicComponent`).
- **Pills**: COUI `Button`: `PrimaryPill` (ink fill), `SoftPill` (chip fill), `StepButton` (±), all ≥48dp. `Segments` = COUI `SegmentButton` at 48dp. `Toggle` = COUI `Chip` with a ✓ when on.
- **Figures** (`Figure`), **Title**, **FeedbackLine** (glyph + coloured text): `ui/Ui.kt`.
- **Keyboard** (custom canvas): ivory dims to `#CFC9BE` at night; marked keys carry a glyph.

## 5. Layout

- Floating chrome: rail at the start edge, top bar across the rest, both inset by `gap`. Pages get `Chrome.content` padding; list pages (教程) scroll under the glass instead.
- Phones (height < 520dp): rail icon-only, bar 56dp, page title hidden when the page has controls, MIDI pill shows its glyph only, on-screen keyboard hidden when a MIDI keyboard is connected.
- Tablets: the course page becomes a two-column grid above 1000dp.
- Course navigation: a top-bar pill names the heading in view (目录 while the hero shows) and opens a 跳到 sheet with every heading as a tile: numbered ones in rows of ten, named ones as wide tiles, ✓ / ◐ per tile, steel ring on the one in view. The Hero card also surfaces a compact global practice stats line, keeps 复习 active once all entries are passed, and a 课程包 sheet manages built-in books and imported `.zip` course packs.
- The system bars are hidden (swipe to reveal) so the score gets the full height.

### Follow-along (跟弹)

One row in the top bar: piece, −/speed/+, the primary action (从头开始 in wait/elastic mode, 开始/停止 in tempo mode, 停止示范/回放 while playing back), 示范, and ⋯. The piece name gets all the room left over, so the bar holds nothing else; the MIDI pill shows only the product name ("P-Series"). Everything else (follow mode: 等待 / 弹性 / 按速度, timing tolerance, long-note hold check, speed ladder, skip, loop range, 练难点, key hints, wait-mode robot-hand preview, teacher part, accompaniment volume, replay, history, imported MusicXML library) lives in the 练习选项 / 曲目 sheets. Below the bar: a fixed-height status row (left/both/right, or 左手曲/右手曲 on a one-hand piece; active loop chip or post-pass 下一首 chip; the feedback line or the count-in; then the last scores and the heat map), the interactive score (tap/long-press measures to jump or loop, configurable zoom 80%–140%), the keyboard.

## 6. Liquid glass rules

- Only floating layers: top bar, side rail, bottom sheets. Never the score (OSMD WebView), the staff canvas or the keyboard.
- The blur samples one `LayerBackdrop` that records the haze, plus the page itself only on pages that scroll under the bar (教程). The score page records only the haze, so the WebView never feeds the blur and never makes it re-render.
- minSdk 33 (Android 13): `RenderEffect` and `RuntimeShader` are available across all supported devices, so liquid glass needs no separate fallback path.

## 7. Don'ts

- No glass or blur over music, keys or anything the player reads while playing.
- No colour-only signals; no red/green pairs.
- No filled colour blocks for state; state is a word, a glyph, a tick or a ring.
- No second primary pill in the same area.
- No hex colours outside `ui/theme/Tokens.kt` (the keyboard's ivory/ebony are the exception).
