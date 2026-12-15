# App Icon Exploration — Round 7 (Splash Background Pass on Variant A)

Round 7 builds directly on the owner's selected **Round 6 Variant A (*Kamon Silhouette*, `design/icon/round6/01-kamon-silhouette.svg`)** by introducing five hand-crafted *sumi-e* / *hanga* splash background treatments behind the seated kitsune, fixing the two Round 6 review defects (bubble face pareidolia and small-size fox presence), and splitting every treatment into production-ready **Android adaptive icon layers** (`-bg`, `-fg`, `-mono`, `-composite`).

- **Contact Sheet**: [`round7-sheet.png`](round7-sheet.png) — Round 6 Variant A sits in Column 0 (**BEFORE**) beside all five Round 7 treatments at 512 px (desktop squircle on Dark/Light split), Android 72 dp Circle / Squircle / Material You Themed Mono masks (Dark & Light), and `96 / 48 / 24 / 48c / 24c / 24m / 24m ×3` notification glyph renders.
- **Layer Architecture (`viewBox="0 0 108 108"`)**:
  - `NN-name-bg.svg`: Full `108×108` opaque bleed with solid `#0E0F13` base + organic splash paths (`22–46` shapes, well under the 60-shape budget).
  - `NN-name-fg.svg`: Transparent-outside foreground containing only the fox, solid dark bubble backing, tail, and captions, strictly bounded inside the `66×66` safe zone (`x ∈ [24.4, 84.8]`, `y ∈ [24.8, 82.0]`, `maxR = 33.84 < 36`).
  - `NN-name-mono.svg`: Single-colour `#FFFFFF` foreground silhouette only (`5` shapes, zero splash bleed, even-odd eye cutout, pixel-separated caption bars at `24dp`).
  - `NN-name-composite.svg`: `bg` + `fg` combined for the contact sheet and desktop/AppImage tile.
- **Strict `VectorDrawable` Compliance**: Only `<path>`, `<circle>`, `<rect>`, `<g>`, `<linearGradient>`, and `<radialGradient>` — zero `<filter>`, `<mask>`, `<clipPath>`, `<text>`, or blend modes.

---

## What Changed From Round 6 Variant A

| Area | Round 6 Variant A (`BEFORE`) | Round 7 Upgrade |
|---|---|---|
| **Speech bubble contents (Fix 1)** | `[red dot] [rose bar]` on row 1 over a centered `[sky bar]` on row 2 — triggered winking robot/ghost face pareidolia at 48 px and 24 px. | **3 staggered left-aligned bilingual lines** (`x = 47.2`: JA rose `w = 16.2`, EN sky `w = 24.2`, EN sky wrap `w = 14.0`) + small vermilion **LIVE recording light** (`r = 2.2`) offset cleanly in the bubble's top-right corner (`70.2, 48.0`). Reads unmistakably as live captions at every size; mono bars tuned (`h = 3.4`, `gap = 3.4`) so all 3 lines separate cleanly even at `24m ×3`. |
| **Bubble contrast over splashes** | Transparent negative-space opening relied on the flat `#0E0F13` tile behind it. | Added an explicit solid `#0E0F13` speech-bubble chamber backing path inside `fg.svg` (tucked cleanly beneath the fox chest, jaw, and tail). Even over bright vermilion or during Android adaptive icon parallax, the bubble stays a crisp, high-contrast dark container. (In Treatment 3's inverted scheme, a `~2u` `#F3F0EA` *hanga* woodblock-cut channel separates the dark-ink fox from the dark speech bubble.) |
| **Fox scale & 24–48 px presence (Fix 2)** | `57.2 × 55.6` units (`maxR = 32.1`), leaving excess dead margin inside the `66×66` safe zone. | Expanded to **`60.4 × 57.2` units** (`+9%` area, bubble interior expanded from `31.2×23.4` to `33.2×25.0`), verified at `maxR = 33.84` (leaving `>2.1u` breathing room inside the `r = 36` Android 72 dp circle mask so ears and haunch never graze the rim). |
| **Background depth & energy** | Flat `#0E0F13` square tile. | Five asymmetric *sumi-e* / *hanga* splash backgrounds engineered so **organic brush breaks, dry-brush *kasure* streaks, and droplets appear INSIDE the 72 dp Android crop (`r = 26..36`) as well as the `108×108` bleed** — avoiding both a centered Firefox-like circle and solid cropped color discs. |

---

## Treatment Notes

### 01 · `01-vermilion-hinomaru` (*Vermilion Sun-Splash*)
- **Files**: [`bg`](01-vermilion-hinomaru-bg.svg) · [`fg`](01-vermilion-hinomaru-fg.svg) · [`mono`](01-vermilion-hinomaru-mono.svg) · [`composite`](01-vermilion-hinomaru-composite.svg)
- **Design**: An off-center, fast-painted Japanese *shu-iro* hinomaru brush splash (`#B02120` → `#F0483E`) sweeping diagonally from lower-left to upper-right with a deep crimson-sumi wet under-pool, dry-brush *kasure* streaks, curved *fude* bristle arcs, pinched gravity drips, and clustered flung droplets.
- **Contrast & 48 px Read**: The splash intentionally breaks open into dark `#0E0F13` sumi space at the upper-right so the fox's vermilion tail tip sits cleanly in dark air instead of merging into red paint. Deepening the central red mass keeps the `#F3F0EA` fox silhouette crisp at 48 px and 24 px on both Dark and Light masks.
- **Character**: Highest shelf impact and strongest Japanese woodblock-seal authority — unmistakable from across a crowded home screen.

### 02 · `02-indigo-splatter` (*Indigo-Ink Splatter*)
- **Files**: [`bg`](02-indigo-splatter-bg.svg) · [`fg`](02-indigo-splatter-fg.svg) · [`mono`](02-indigo-splatter-mono.svg) · [`composite`](02-indigo-splatter-composite.svg)
- **Design**: Deep *ai-iro* indigo-ink bursts (`#1C2340` → `#2B3A67`, lifted with wet-sheen `#4864B0` crests, an internal dry-brush *kasure* streak, pinched liquid flings, and fine `#9CC4F2` sky-mist micro-droplets) diagonally slashed across `#0E0F13` sumi.
- **Contrast & 48 px Read**: **Highest figure-ground contrast in the entire set** (`~10:1+` between `#F3F0EA` fox and deep indigo splash), allowing the vermilion tail tip and top-right LIVE dot to glow like embers. Bold dark sumi corners remain visible inside the 72 dp circle and squircle crops so it reads as an active ink splash rather than a solid navy badge.
- **Character**: Calm, nocturnal, mature daily-driver utility aesthetic — pairs seamlessly with the app's sumi dark UI.

### 03 · `03-washi-inverted` (*Off-White Paper-Wash — Inverted Dark-Ink Fox*)
- **Files**: [`bg`](03-washi-inverted-bg.svg) · [`fg`](03-washi-inverted-fg.svg) · [`mono`](03-washi-inverted-mono.svg) · [`composite`](03-washi-inverted-composite.svg)
- **Design**: Inverted *hanga* print scheme: a hand-torn *washi* paper-wash (`#F8F5EF` → `#E5DED1` over a feathered `#D6CEC0` mulberry-fiber deckle layer) hugs the **dark sumi `#0E0F13` fox silhouette**, while a crisp `#F3F0EA` woodblock-cut channel separates the dark fox body/tail from the solid `#0E0F13` speech bubble.
- **White-on-White Audit**: Keeping the `#0E0F13` sumi ground visible around the four diagonal arcs inside the 72 dp crop prevents complete disappearance on Light wallpapers (Row 3 `Masks · Light`). However, because the torn paper must stay 3–5 u outside the dark fox silhouette to protect contrast, the paper rim still grazes the 72 dp circle edge around 3 o'clock and 6 o'clock — slightly softening the circular silhouette on pure white launchers compared to Treatments 1, 2, 4, and 5.
- **Character**: Museum-print editorial elegance, though the narrow woodblock channel around the dark bubble tightens caption bar widths slightly at 24 px.

### 04 · `04-manga-burst` (*Radial Burst / Speed-Lines*)
- **Files**: [`bg`](04-manga-burst-bg.svg) · [`fg`](04-manga-burst-fg.svg) · [`mono`](04-manga-burst-mono.svg) · [`composite`](04-manga-burst-composite.svg)
- **Design**: Asymmetric manga *shuchu-sen* focus lines radiating from the fox's speech center `(55, 55)` in clustered dark slate tones (`#1E2332` → `#4C5980`), pierced by sharp G-pen vermilion kinetic twin-slashes and radial ink flecks — with a quiet dark pause behind the fox's vermilion tail tip.
- **Contrast & 48 px Read**: Exceptional edge-to-edge clarity on both Dark and Light backgrounds (strong dark perimeter everywhere). Reads vividly at 512 px, 96 px, and 48 px; at 24 px the finest slate needles merge softly into a subtle dark starburst texture without muddying the white fox.
- **Character**: Maximum kinetic energy ("live voice radiating outward"), slightly more graphic/manga-poster than wet painterly *sumi-e*.

### 05 · `05-bilingual-ink` (*Bilingual Dual-Ink Collision — Designer's Pick*)
- **Files**: [`bg`](05-bilingual-ink-bg.svg) · [`fg`](05-bilingual-ink-fg.svg) · [`mono`](05-bilingual-ink-mono.svg) · [`composite`](05-bilingual-ink-composite.svg)
- **Design**: Two opposing *sumi-e* calligraphic brush sweeps colliding organically behind the fox — **warm Japanese crimson-rose ink** (`#4A151E` → `#C9363C`, flinging `#F5B8B0` rose & `#F0483E` vermilion droplets) sweeping from upper-left against **cool English indigo-sky ink** (`#152642` → `#3F72BD`, flinging `#9CC4F2` sky droplets) surging from lower-right — leaving dark `#0E0F13` sumi valleys at upper-right (framing the vermilion tail tip) and lower-left.
- **Contrast & 48 px Read**: Because both ink washes deepen where they meet behind the fox, contrast against the `#F3F0EA` fox body holds rock-solid at 48 px and 24 px on both Dark and Light masks. Inside the 72 dp Android circle and squircle, the warm-top-left / cool-bottom-right diagonal splash is unmistakable and visually rhymes with the rose JA and sky EN caption bars inside the dark bubble.
- **Character**: Turns the splash from pure texture into **brand storytelling** (live bilingual JA ↔ EN translation in motion).

---

## Ranked Recommendation

| Rank | Treatment | Why It Ranks Here | Honest Trade-Offs / Risks |
|---|---|---|---|
| **1 (Top Pick)** | **05 · `05-bilingual-ink`** | Best fusion of **painterly sumi-e energy + product meaning + 48 px contrast**. The colliding rose-crimson and indigo-sky washes directly encode live bilingual JA/EN transcription, echo the exact caption colors inside the bubble, keep the red tail tip in dark sumi air, and look rich inside both Android 72 dp masks and desktop tiles. | Uses two chromatic hues in the background rather than one — slightly busier than `02-indigo-splatter` if you want ultra-restrained minimalism. |
| **2 (Boldest Iconic)** | **01 · `01-vermilion-hinomaru`** | Highest instant visual pop and unmistakable Japanese *hanga* / *hinomaru* stamp energy. Breaking the upper-right brushstroke cleanly around the vermilion tail tip makes the composition feel bespoke rather than layered clipart. | Highest color saturation on the home screen; white-on-vermilion contrast (`~4.5–5.5:1` over the deepened core) is solid at 48 px, though inherently lower than white-on-indigo. |
| **3 (Most Refined Daily-Driver)** | **02 · `02-indigo-splatter`** | Best figure-ground contrast (`~10:1+`), calmest nocturnal polish, and lets the vermilion tail tip + LIVE dot act as the sole warm focal accents. Zero visual fatigue on a launcher or dock. | Subtler splash contrast on dim mobile screens at 24–48 px compared to `05` and `01`. |
| **4 (Most Energetic)** | **04 · `04-manga-burst`** | Crisp silhouette framing on both dark and light launchers, unmistakably kinetic, and zero chance of reading as a Firefox circle. | Reads more like a graphic manga speed-panel than a wet ink/paint splash; highest path count (`46` bg shapes). |
| **5 (Editorial Niche)** | **03 · `03-washi-inverted`** | Distinct woodblock *chigiri-e* character with a razor-sharp white-cut bubble frame. | On pure white Light Circle masks, the torn paper edge still kisses the 3 o'clock / 6 o'clock rim; requires a dedicated inverted `fg.svg` (and slightly tighter bubble interior) rather than sharing the standard off-white foreground. |

---

## Technical & Android `VectorDrawable` Risks

| Treatment | BG Shapes (`≤60`) | FG Shapes | Mono Shapes | Composite Shapes | BG Bytes | Gradients | Risk Notes |
|---|---:|---:|---:|---:|---:|---:|---|
| `01-vermilion-hinomaru` | 35 | 11 | 5 | 46 | 5.9 KB | 3 | Clean `VectorDrawable`; radial + linear gradients supported natively on Android API 24+ (all Adaptive Icons are API 26+). |
| `02-indigo-splatter` | 32 | 11 | 5 | 43 | 5.5 KB | 3 | Lowest-risk painterly splash; only 3 linear gradients and 32 simple paths/circles. |
| `03-washi-inverted` | 22 | 12 | 5 | 34 | 3.8 KB | 2 | Lightest APK footprint, **but** uses a separate inverted foreground layer and requires careful light-launcher testing if OEM masks expand slightly past 72 dp. |
| `04-manga-burst` | 46 | 11 | 5 | 57 | 4.2 KB | 4 | Highest shape count (`46` bg paths), though every wedge is a tiny 3-vertex triangle — negligible GPU overdraw and tiny compiled binary XML (`~2.5 KB` compressed in APK). |
| `05-bilingual-ink` | 33 | 11 | 5 | 44 | 5.9 KB | 4 | 4 linear gradients (`aapt:attr` in `VectorDrawable`), zero filters/clips; smooth rendering across Android 8+ launchers and Linux/AppImage PNG exports. |

### Packaging & Conversion Caveats
1. **Gradient `aapt:attr` Conversion**: Android's `VectorDrawable` supports `<linearGradient>` and `<radialGradient>` via `<aapt:attr name="android:fillColor">` starting at API 24 (Adaptive Icons require API 26+, so runtime compatibility is 100%). When converting SVG → XML via `vd-tool` / Android Studio Asset Studio, verify percentage gradient stops map cleanly onto the `108×108` viewport (`startX/Y`, `endX/Y` in `0..108`).
2. **Adaptive Icon Parallax Safety**: Because `fg.svg` now includes its own solid `#0E0F13` speech-bubble chamber backing, launcher parallax drift (up to `±18u`) will never expose bright background splash colors behind the JA/EN caption bars.
3. **APK Weight**: All background layers sit between `3.8–5.9 KB` raw SVG (`~1.5–2.5 KB` as compiled Android `VectorDrawable` binary XML) — negligible APK overhead even with `bg` + `fg` + `mono` shipped separately.
