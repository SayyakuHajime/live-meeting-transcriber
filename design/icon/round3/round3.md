# App Icon Redesign — Round 3

Five fresh, ground-up directions for `live-meeting-transcriber` (Android adaptive launcher + 24 dp monochrome notification glyph, and Linux desktop/AppImage tile). None reuse the rejected *furigana crown* (`文` + 3 dots), equalizer/waveform bars (`b_wave`), plain microphones, speech bubbles, or Round 2's thin-stroke metaphors.

- Grid: `viewBox="0 0 108 108"` (Android adaptive icon grid); all foreground geometry stays inside the central `66×66` safe zone (`x, y ∈ [21, 87]`) with corners tucked for Android's `72×72` circle and squircle masks.
- Primitives: simple `<path>`, `<rect>`, and `<circle>` only — no filters, gradients, masks, or clipPaths inside the icon SVGs; directly translatable to Android `VectorDrawable`.
- Full-colour SVGs separate `<rect id="bg" .../>` (adaptive background layer) from `<g id="fg">` (adaptive foreground layer). MONO SVGs (`*-mono.svg`) are transparent-ground `#FFFFFF` silhouettes for Android Material You themed icons and `ic_stat_caption`.
- Contact sheet: [`round3-sheet.png`](round3-sheet.png) (rendered with `rsvg-convert` + PIL at 512, 96, 48, and 24 px on dark and light surfaces, plus Android 72 dp circle, squircle, themed mono, and 24 px 1:1 / 3× nearest-neighbor notification checks).

---

## Concept 1: Kagikakko Stage (`01-kagikakko`)

- **Files**: [`01-kagikakko.svg`](01-kagikakko.svg) · [`01-kagikakko-mono.svg`](01-kagikakko-mono.svg)
- **Palette**: Native tokens — `surface` `#101218`, `ink` `#F3F4F6`, `lang_ja` `#FCA5A5`, `status_live` `#EF4444`.
- **Idea**: Architectural Japanese quotation corner brackets (`「 」`) frame a two-tier live caption (reading line over primary line) anchored by a live-red capture dot in the upper-right opening.
- **48 px & 24 px read**: At 48 px, the sharp inner corners of `「` and `」` read crisply as Japanese quotation marks with clear colour hierarchy between the rose reading bar, white primary line, and red dot. At 24 px (and in the 24 dp monochrome notification crop), all five primitives stay cleanly separated with ≥ 5-unit gaps, though the compact inner bars become tight horizontal ticks and the mark is denser than Concepts 2 and 3.

**COLOUR (`01-kagikakko.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect id="bg" width="108" height="108" fill="#101218"/>
  <g id="fg">
    <path d="M 30.5 32.5 H 50 A 2.5 2.5 0 0 1 52.5 35 V 36.5 A 2.5 2.5 0 0 1 50 39 H 35 V 53 A 2.5 2.5 0 0 1 32.5 55.5 H 31 A 2.5 2.5 0 0 1 28.5 53 V 34.5 A 2 2 0 0 1 30.5 32.5 Z" fill="#F3F4F6"/>
    <path d="M 77.5 75.5 H 58 A 2.5 2.5 0 0 1 55.5 73 V 71.5 A 2.5 2.5 0 0 1 58 69 H 73 V 55 A 2.5 2.5 0 0 1 75.5 52.5 H 77 A 2.5 2.5 0 0 1 79.5 55 V 73.5 A 2 2 0 0 1 77.5 75.5 Z" fill="#F3F4F6"/>
    <circle cx="73" cy="39" r="5.6" fill="#EF4444"/>
    <rect x="40.5" y="44.5" width="17.5" height="6.5" rx="3.25" fill="#FCA5A5"/>
    <rect x="40.5" y="56.5" width="27" height="7" rx="3.5" fill="#F3F4F6"/>
  </g>
</svg>
```

**MONO (`01-kagikakko-mono.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 30.5 32.5 H 50 A 2.5 2.5 0 0 1 52.5 35 V 36.5 A 2.5 2.5 0 0 1 50 39 H 35 V 53 A 2.5 2.5 0 0 1 32.5 55.5 H 31 A 2.5 2.5 0 0 1 28.5 53 V 34.5 A 2 2 0 0 1 30.5 32.5 Z" fill="#FFFFFF"/>
  <path d="M 77.5 75.5 H 58 A 2.5 2.5 0 0 1 55.5 73 V 71.5 A 2.5 2.5 0 0 1 58 69 H 73 V 55 A 2.5 2.5 0 0 1 75.5 52.5 H 77 A 2.5 2.5 0 0 1 79.5 55 V 73.5 A 2 2 0 0 1 77.5 75.5 Z" fill="#FFFFFF"/>
  <circle cx="73" cy="39" r="5.6" fill="#FFFFFF"/>
  <rect x="40.5" y="44.5" width="17.5" height="6.5" rx="3.25" fill="#FFFFFF"/>
  <rect x="40.5" y="56.5" width="27" height="7" rx="3.5" fill="#FFFFFF"/>
</svg>
```

---

## Concept 2: Subtitled Rec-Disc (`02-horizon-rec`)

- **Files**: [`02-horizon-rec.svg`](02-horizon-rec.svg) · [`02-horizon-rec-mono.svg`](02-horizon-rec-mono.svg)
- **Palette**: Native tokens — `surface` `#101218`, `status_live` `#EF4444`, `ink` `#F3F4F6`, `lang_ja` `#FCA5A5`.
- **Idea**: A bold vermilion live-recording disc—simultaneously echoing an on-air tally light and the Japanese *Hinomaru* sun—is sliced cleanly across its lower third by stacked live caption and reading bars.
- **48 px & 24 px read**: Strongest silhouette in the set at both sizes. At 48 px, the large red dome dominates immediately on both dark and light backgrounds while the white/rose subtitle bars anchor the lower third with balanced concentric margins inside circle and squircle masks. At 24 px and in the monochrome status-bar glyph, only three heavy shapes separated by 5.5–6.3-unit gaps remain completely crisp with zero pixel blur or muddying.

**COLOUR (`02-horizon-rec.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect id="bg" width="108" height="108" fill="#101218"/>
  <g id="fg">
    <path d="M 30.35 51.2 A 24 24 0 1 1 77.65 51.2 Q 77.1 54.5 73.8 54.5 H 34.2 Q 30.9 54.5 30.35 51.2 Z" fill="#EF4444"/>
    <rect x="26.5" y="60.8" width="55" height="9" rx="4.5" fill="#F3F4F6"/>
    <rect x="37" y="75.3" width="34" height="7.5" rx="3.75" fill="#FCA5A5"/>
  </g>
</svg>
```

**MONO (`02-horizon-rec-mono.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 30.35 51.2 A 24 24 0 1 1 77.65 51.2 Q 77.1 54.5 73.8 54.5 H 34.2 Q 30.9 54.5 30.35 51.2 Z" fill="#FFFFFF"/>
  <rect x="26.5" y="60.8" width="55" height="9" rx="4.5" fill="#FFFFFF"/>
  <rect x="37" y="75.3" width="34" height="7.5" rx="3.75" fill="#FFFFFF"/>
</svg>
```

---

## Concept 3: Twin-Channel CC (`03-dual-cc`)

- **Files**: [`03-dual-cc.svg`](03-dual-cc.svg) · [`03-dual-cc-mono.svg`](03-dual-cc-mono.svg)
- **Palette**: Revised background `#121826` (deep midnight indigo, slightly warmer/richer separation on dark panels) + native `ink` `#F3F4F6`, `lang_ja` `#FCA5A5`, `status_live` `#EF4444`.
- **Idea**: Two bold geometric `C` arcs—representing Closed Captions and dual transcript/Japanese-reading channels—end in a baseline live-red period (`CC.`) without any generic TV box.
- **48 px & 24 px read**: Unmistakably legible as `CC.` down to 24 px on both dark and light tiles, with a clean ~4.7-unit air gap between the second `C` and the live dot so monochrome never fuses. At 24 dp monochrome, the three thick strokes read instantly as "live captions" even at a fraction-of-a-second glance.

**COLOUR (`03-dual-cc.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect id="bg" width="108" height="108" fill="#121826"/>
  <g id="fg">
    <path d="M 39.5 38.2 A 9 9 0 0 0 25.5 46 V 62 A 9 9 0 0 0 39.5 69.8" fill="none" stroke="#F3F4F6" stroke-width="7.5" stroke-linecap="round"/>
    <path d="M 66 38.2 A 9 9 0 0 0 52 46 V 62 A 9 9 0 0 0 66 69.8" fill="none" stroke="#FCA5A5" stroke-width="7.5" stroke-linecap="round"/>
    <circle cx="79.5" cy="68.5" r="4.8" fill="#EF4444"/>
  </g>
</svg>
```

**MONO (`03-dual-cc-mono.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 39.5 38.2 A 9 9 0 0 0 25.5 46 V 62 A 9 9 0 0 0 39.5 69.8" fill="none" stroke="#FFFFFF" stroke-width="7.5" stroke-linecap="round"/>
  <path d="M 66 38.2 A 9 9 0 0 0 52 46 V 62 A 9 9 0 0 0 66 69.8" fill="none" stroke="#FFFFFF" stroke-width="7.5" stroke-linecap="round"/>
  <circle cx="79.5" cy="68.5" r="4.8" fill="#FFFFFF"/>
</svg>
```

---

## Concept 4: Turn-Taking Feed (`04-speaker-cascade`)

- **Files**: [`04-speaker-cascade.svg`](04-speaker-cascade.svg) · [`04-speaker-cascade-mono.svg`](04-speaker-cascade-mono.svg)
- **Palette**: Native tokens — `surface` `#101218`, `ink` `#F3F4F6` (primary/Indonesian), `lang_ja` `#FCA5A5` (Japanese), `speaker_others` `#60A5FA` (other speaker/English), `status_live` `#EF4444`.
- **Idea**: Flat-spined left/right opposing transcript strips alternate between meeting speakers across languages and end in an active live-red utterance dot, capturing real-time diarization without speech-bubble tails.
- **48 px & 24 px read**: Very high contrast and generous 11-unit bar thickness keep all three rows and the live dot crisp at 48 px and 24 px. In monochrome at 24 px, the subtle 2-unit flat-spine corners soften into standard rounded bars, so the glyph still reads cleanly as staggered dialogue lines, though it loses the multi-language colour distinction.

**COLOUR (`04-speaker-cascade.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect id="bg" width="108" height="108" fill="#101218"/>
  <g id="fg">
    <path d="M 29.5 31.5 H 60.5 A 5.5 5.5 0 0 1 60.5 42.5 H 29.5 A 2 2 0 0 1 27.5 40.5 V 33.5 A 2 2 0 0 1 29.5 31.5 Z" fill="#F3F4F6"/>
    <path d="M 44 48.5 H 78.5 A 2 2 0 0 1 80.5 50.5 V 57.5 A 2 2 0 0 1 78.5 59.5 H 44 A 5.5 5.5 0 0 1 44 48.5 Z" fill="#FCA5A5"/>
    <path d="M 29.5 65.5 H 52.5 A 5.5 5.5 0 0 1 52.5 76.5 H 29.5 A 2 2 0 0 1 27.5 74.5 V 67.5 A 2 2 0 0 1 29.5 65.5 Z" fill="#60A5FA"/>
    <circle cx="72" cy="71" r="5.8" fill="#EF4444"/>
  </g>
</svg>
```

**MONO (`04-speaker-cascade-mono.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 29.5 31.5 H 60.5 A 5.5 5.5 0 0 1 60.5 42.5 H 29.5 A 2 2 0 0 1 27.5 40.5 V 33.5 A 2 2 0 0 1 29.5 31.5 Z" fill="#FFFFFF"/>
  <path d="M 44 48.5 H 78.5 A 2 2 0 0 1 80.5 50.5 V 57.5 A 2 2 0 0 1 78.5 59.5 H 44 A 5.5 5.5 0 0 1 44 48.5 Z" fill="#FFFFFF"/>
  <path d="M 29.5 65.5 H 52.5 A 5.5 5.5 0 0 1 52.5 76.5 H 29.5 A 2 2 0 0 1 27.5 74.5 V 67.5 A 2 2 0 0 1 29.5 65.5 Z" fill="#FFFFFF"/>
  <circle cx="72" cy="71" r="5.8" fill="#FFFFFF"/>
</svg>
```

---

## Concept 5: Vermilion Overlay (`05-floating-overlay`)

- **Files**: [`05-floating-overlay.svg`](05-floating-overlay.svg) · [`05-floating-overlay-mono.svg`](05-floating-overlay-mono.svg)
- **Palette**: Revised colour-first direction — editorial Japanese vermilion (*shu-iro*) `#D63638` ground, crisp white `#FFFFFF` floating overlay card, soft blush `#FECACA` underlying meeting-window frame.
- **Idea**: Flips the dark-tile convention into an unmistakable vermilion broadcast badge where a solid floating caption card (with two carved caption/reading slots) hovers in front of an active meeting window.
- **48 px & 24 px read**: Best visibility on both dark docks and light home screens at 48 px and 24 px—the red tile acts as an immediate visual landmark. Inside the front card, the reverse-winding cutout slots (6-unit bar heights, 6-unit gap) stay clearly open even in the 24 px 1:1 monochrome notification glyph.

**COLOUR (`05-floating-overlay.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect id="bg" width="108" height="108" fill="#D63638"/>
  <g id="fg">
    <path d="M 28 62.5 V 39.5 A 7 7 0 0 1 35 32.5 H 66" fill="none" stroke="#FECACA" stroke-width="6.2" stroke-linecap="round"/>
    <path fill="#FFFFFF" fill-rule="evenodd" d="M 45 42.5 H 72 A 8 8 0 0 1 80 50.5 V 67.5 A 8 8 0 0 1 72 75.5 H 45 A 8 8 0 0 1 37 67.5 V 50.5 A 8 8 0 0 1 45 42.5 Z M 47.5 50 A 3 3 0 0 0 47.5 56 H 69.5 A 3 3 0 0 0 69.5 50 Z M 47.5 62 A 3 3 0 0 0 47.5 68 H 60.5 A 3 3 0 0 0 60.5 62 Z"/>
  </g>
</svg>
```

**MONO (`05-floating-overlay-mono.svg`)**
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 28 62.5 V 39.5 A 7 7 0 0 1 35 32.5 H 66" fill="none" stroke="#FFFFFF" stroke-width="6.2" stroke-linecap="round"/>
  <path fill="#FFFFFF" fill-rule="evenodd" d="M 45 42.5 H 72 A 8 8 0 0 1 80 50.5 V 67.5 A 8 8 0 0 1 72 75.5 H 45 A 8 8 0 0 1 37 67.5 V 50.5 A 8 8 0 0 1 45 42.5 Z M 47.5 50 A 3 3 0 0 0 47.5 56 H 69.5 A 3 3 0 0 0 69.5 50 Z M 47.5 62 A 3 3 0 0 0 47.5 68 H 60.5 A 3 3 0 0 0 60.5 62 Z"/>
</svg>
```

---

## Ranked Recommendation

| Rank | Concept | Strengths | Risks / Trade-offs |
|---|---|---|---|
| **1 (Top Pick)** | **2. Subtitled Rec-Disc (`02-horizon-rec`)** | Most iconic, sculptural 3-shape silhouette; effortless legibility at 512, 96, 48, 24 px and in 24 dp monochrome; fuses *live recording*, *Japanese sun*, and *two-tier lower-third captions* without kanji or clichés; uses 100% existing `design/tokens.json` colours. | Without context (especially in monochrome), a first-time viewer can briefly read "rising sun over water / weather or mindfulness app" before connecting the bars to subtitles. |
| **2** | **1. Kagikakko Stage (`01-kagikakko`)** | Most authentic Japanese editorial voice (`「 」` = spoken dialogue punctuation); zero kanji strokes; crisp colour separation using native tokens. | 5 primitives make the 24 px status-bar glyph slightly denser than #1/#3; readers unfamiliar with Japanese punctuation may initially read the brackets as a scanner/viewfinder. |
| **3** | **3. Twin-Channel CC (`03-dual-cc`)** | Highest zero-context functional clarity—reads immediately as "live closed captions" at every size down to 24 px mono; ultra-clean 3-shape geometry. | More literal/typographic (`CC` is Latin-script), so the Japanese-learning personality is carried mostly by the rose colour rather than the form itself; uses a revised `#121826` ground (though `#101218` also works). |
| **4** | **5. Vermilion Overlay (`05-floating-overlay`)** | Best launcher/dock pop on both dark and light wallpapers; directly illustrates the always-on-top floating caption overlay UX; reverse-winding cutouts survive 24 px cleanly. | Breaks from the obsidian `#101218` visual surface of the app; in monochrome (without the vermilion cue), the offset card can read as a generic PiP or window-layering utility. |
| **5** | **4. Turn-Taking Feed (`04-speaker-cascade`)** | Clearly visualizes multi-speaker meeting diarization and the app's mixed-language colour coding (`id`/`ja`/`en` + live red); very bold at small sizes. | In monochrome and at 24 px, staggered horizontal bars + dot risk blending in with generic chat, notes, or checklist icons. |

### Top Pick Rationale: **Concept 2 — Subtitled Rec-Disc (`02-horizon-rec`)**

Choose **Subtitled Rec-Disc** if you want a distinctive, brand-grade emblem that scales flawlessly from a 512 px Linux desktop tile to a 24 dp Android foreground-service notification glyph without relying on letters, kanji, or chat/audio clichés. If you prefer an immediately literal captioning signal over a symbolic emblem—and are willing to trade away some Japanese visual identity—**Concept 3 (`03-dual-cc`)** is the cleanest functional fallback; if you want unmistakable Japanese dialogue typography without kanji, pick **Concept 1 (`01-kagikakko`)**.
