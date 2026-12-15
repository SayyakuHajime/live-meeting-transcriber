# App Icon — Round 7 Design Sub-Agent (Variant A "Kamon Silhouette" + painterly splash)

Independent take on Round 6 Variant A (`design/icon/round6/01-kamon-silhouette.svg`). The seated right-facing Inari kitsune, wrapped tail, and negative-space speech bubble are kept; a painterly splash background is added behind the fox and the bubble contents are rebuilt. Nothing in `design/icon/round7/`, Android resources, `tools/gen_icons.py`, packaging, or git was touched.

- **Contact sheet**: [`round7-ds-sheet.png`](round7-ds-sheet.png) — circle and squircle masks, 512 (circle dark host / squircle light host), 96 / 48 / 24 (all four mask × host combinations), and Android themed-mono 96 / 48 / 24 on light and dark themed tiles.
- **Files per treatment**: `NN-name-bg.svg` (full-bleed 108×108 background), `NN-name-fg.svg` (fox + bubble + marks, transparent elsewhere), `NN-name-mono.svg` (single-colour foreground silhouette only, no splash), `NN-name-composite.svg` (background + foreground).
- **Technical format**: `viewBox="0 0 108 108"`; only `<path>`, `<circle>`, `<rect>`, `<g>`; flat solid fills only; no filters, masks, clip-paths, blend modes, `<text>`, transforms, or opacity. Paths use only `M/L/C/Q/Z`. The monochrome layer uses `fill-rule="evenodd"` for the eye cutout (same as Round 6; VectorDrawable `evenOdd` requires API 24+).
- **Palette**: sumi `#0E0F13`, ink-indigo `#1C2340` and `#2B3A67`, off-white `#F3F0EA`, vermilion `#F0483E`, rose `#F5B8B0`, sky `#9CC4F2`; the Round 6 structural shadow `#D5CFC3` is retained on the far ear and haunch fold.

---

## What Changed From Round 6 Variant A

| Issue from Round 6 review | Change in Round 7 |
|---|---|
| Fox got small at 24–48 px; silhouette under-filled the 66×66 safe zone. | Foreground geometry is scaled **1.085×** about an adjusted anchor (`tx = -4.678`, `ty = -4.776`) and recentred. Raster bbox grows from **57.2 × 55.9** to **62.1 × 60.7** units (94% of safe-zone width, 92% of height). Safe-zone coverage (foreground alpha inside the 66×66 zone) rises from **39.5% → 48.6%** (+23% relative). `maxR` is **35.44** (inside the 72 dp circle mask radius 36; see risks). |
| Dark bubble with red dot + two bars read as a robot/ghost face. | Bubble contents are now **three left-aligned caption bars of different lengths** starting at `x = 46.6`: rose 17.5 wide (`y 47.2`), sky 27.0 wide (`y 53.2`, longest), rose 20.5 wide (`y 59.2`), each 4.2 high with fully rounded ends. The vermilion dot is now a **small r = 2.5 recording LED at the bubble's upper-right corner** (`cx 71.3, cy 49.3`), well clear of the caption lines and sitting like a REC light on a caption panel, not an eye. |
| Mono needs the bubble to stay a clear hole at 24 px. | Mono keeps the same three strokes and dot, slightly thickened (4.4-high bars, r = 2.7 dot) for subpixel survival. At 24 px the bubble mask region is 35 px² and **18 px² remain transparent hole** (51% open), with the caption marks/edges taking the rest; at 48 px the hole is **81 px²** of 138 px². |
| Splash background absent in Round 6 | Four independent painterly splash backgrounds replace the flat sumi field. Every background keeps a **dark sumi/indigo buffer around the fox silhouette and bubble cavity** so the off-white body and the dark bubble stay crisp; bright paint lives in the free top-right window, the left-edge strip, and bleed/corner regions. No treatment is a centred circle behind the fox. |

---

## The Four Splash Treatments

### 01 — `01-sumi-sweep` · **Sumi Sweep**
- **Files**: [`01-sumi-sweep-bg.svg`](01-sumi-sweep-bg.svg) · [`01-sumi-sweep-fg.svg`](01-sumi-sweep-fg.svg) · [`01-sumi-sweep-mono.svg`](01-sumi-sweep-mono.svg) · [`01-sumi-sweep-composite.svg`](01-sumi-sweep-composite.svg)
- **Idea**: A broad diagonal wet-ink sweep of indigo and sumi slashes from lower-left bleed to top-right, cut by five long dry-brush "flying white" gaps and dark nicks. A fast vermilion under-sweep breaks out at the upper right with dark dry-brush nicks through it; sky and rose dry-brush streaks run along the left strip and top-right bleed; indigo/vermilion/rose splatter droplets fly off the sweep. Energetic, classic sumi-e, and closest to a calligraphic slash.

### 02 — `02-vermilion-sun` · **Vermilion Sun-Splash**
- **Files**: [`02-vermilion-sun-bg.svg`](02-vermilion-sun-bg.svg) · [`02-vermilion-sun-fg.svg`](02-vermilion-sun-fg.svg) · [`02-vermilion-sun-mono.svg`](02-vermilion-sun-mono.svg) · [`02-vermilion-sun-composite.svg`](02-vermilion-sun-composite.svg)
- **Idea**: Instead of a sun disc, a **fan of tapered brush-flame petals** bursts upward and right from just above the tail: mostly vermilion, with one rose petal on the left and one sky petal low on the right, cut by sumi dry-brush slashes and splatter. Under it, layered indigo wave bands fill the bottom-left bleed with a sky wave crest and rose foam dots hugging the left edge, plus sky/rose/vermilion splashes in the bottom corners. The fan sits outside a 6–7 unit buffer from the fox, so it reads as a warm rising-sun/kitsunebi splash without any circular Firefox-curl shape.

### 03 — `03-shoji-tear` · **Shoji Tear**
- **Files**: [`03-shoji-tear-bg.svg`](03-shoji-tear-bg.svg) · [`03-shoji-tear-fg.svg`](03-shoji-tear-fg.svg) · [`03-shoji-tear-mono.svg`](03-shoji-tear-mono.svg) · [`03-shoji-tear-composite.svg`](03-shoji-tear-composite.svg)
- **Idea**: The fox bursts through a torn shoji-paper screen. In the top-right, two ragged off-white paper flaps with torn edges are separated by an irregular vertical tear that exposes a vermilion brush patch, a sky wash, a rose bloom, and dark sumi cuts underneath; sumi ink slashes cross the paper. A second ragged paper shard runs down the left edge with a sky-blue underlayer peeking from its torn edge, and loose paper scraps/fiber slivers sit in the bleed corners. Tactile collage/sumi-e hybrid; the only treatment using large off-white paper.

### 04 — `04-ink-bloom` · **Ink Drop Bloom**
- **Files**: [`04-ink-bloom-bg.svg`](04-ink-bloom-bg.svg) · [`04-ink-bloom-fg.svg`](04-ink-bloom-fg.svg) · [`04-ink-bloom-mono.svg`](04-ink-bloom-mono.svg) · [`04-ink-bloom-composite.svg`](04-ink-bloom-composite.svg)
- **Idea**: A wet ink drop blooms behind the fox: six asymmetric dark indigo/sumi lobes with lighter inner bleed contours radiate around the centre, visible as tonal petals around the silhouette. In the top-right free window a nested pigment bloom opens rose → sky → vermilion → sumi core, with satellite petals and sumi radial cuts; a narrow vertical rose/sky/vermilion bloom hugs the left strip; two more indigo/rose/sky blooms sit in the bottom bleed corners. Sumi, indigo, and coloured droplets scatter like a wet-ink spray. Most organic and painterly of the set.

---

## Numeric Checks

**Method** — every SVG was rendered with `rsvg-convert` (no cairosvg available) and analysed with Python/PIL/NumPy:
- **Foreground bbox / coverage / maxR**: rendered at 1080 px (10 px per unit), alpha > 0.5; coverage = foreground pixels inside the 660×660 px image of the 66×66 safe zone (x,y ∈ [21,87]); maxR = largest centre distance in units.
- **Local contrast around the fox edge**: background rendered alone and foreground rendered alone at 24 px and 48 px. Ring = 3×3 dilation of foreground alpha > 0.15 minus the foreground itself (1-px adjacency ring); for every ring pixel, WCAG contrast is computed between the actual background pixel colour and off-white `#F3F0EA` (relative luminance, threshold 3:1). Reported as minimum and 5th percentile. (A 2-px ring is also noted in risks.)
- **Bubble hole at 24 px**: a hand-inset `bubble mask` polygon of the bubble cavity is rendered at 24 px (35 px²) and 48 px (138 px²); hole = mask pixels where mono foreground alpha < 0.5.
- **Bounds**: every numeric coordinate in `d`, `cx`, `cy`, `r`, `x`, `y` attributes parsed and checked against [0, 108]; composite at 108 px checked for full opacity. Forbidden-tag scan checks for filter/mask/clipPath/mix-blend/`<text>`/`<image>`/`<use>`/`style`/`transform`/`opacity`.

### Shared foreground (all four treatments)

| Metric | Result |
|---|---|
| Foreground bbox (units) | **x 24.4 → 86.5, y 22.9 → 83.6** — inside safe zone [21, 87] on all sides; bbox size **62.1 × 60.7** (Round 6: 57.2 × 55.9) |
| Max centre radius | **35.44** (Round 6: 32.75); visible 72 dp circle-mask radius = 36 |
| Safe-zone (66×66) coverage | **48.6%** (Round 6: 39.5%) |
| Foreground geometry coordinate bounds (incl. control points) | x 24.4–86.46, y 22.57–83.54; mono identical |
| Non-foreground stray pixels | none — fg/mono are transparent outside the silhouette; all shapes inside 108×108 |

### Per-treatment table

| Treatment | BG primitives (path / circle / rect = total) | BG coordinate bounds | Contrast 24 px min (p5) | Contrast 48 px min (p5) | Mono bubble hole 24 px | Mono bubble hole 48 px | Full-bleed / 108 px alpha | Forbidden elements |
|---|---:|---|---:|---:|---:|---:|---|---|
| **01-sumi-sweep** | 18 / 27 / 1 = **46** | 0,0 → 108, 104.78 | **4.95** (10.16) | **9.70** (12.30) | **18 / 35 px²** | 81 / 138 px² | opaque, alpha min 1.0 | none |
| **02-vermilion-sun** | 19 / 28 / 1 = **48** | 0,0 → 108, 108 | **5.29** (9.70) | **9.25** (13.03) | **18 / 35 px²** | 81 / 138 px² | opaque, alpha min 1.0 | none |
| **03-shoji-tear** | 26 / 5 / 1 = **32** | 0,0 → 108, 108 | **13.01** (13.54) | **12.85** (13.54) | **18 / 35 px²** | 81 / 138 px² | opaque, alpha min 1.0 | none |
| **04-ink-bloom** | 35 / 16 / 1 = **52** | 0, 3 → 108, 108 | **4.19** (9.85) | **9.70** (9.92) | **18 / 35 px²** | 81 / 138 px² | opaque, alpha min 1.0 | none |

- All four treatments clear the **≥ 3:1** target at 24 px and 48 px on the 1-px fox-edge ring at every sampled point; p5 is above 9.7:1 in all cases.
- Every background has **≤ 35 `<path>` elements and ≤ 52 total primitives**, under the ~60-path budget.
- Mono silhouette at 24 px keeps a transparent bubble hole of **18 px²** (51% of the 35 px² cavity mask); the remaining pixels are the three caption bars + LED dot (slightly antialiased). At 48 px the hole is 81 px² (59% of the mask).
- No SVG contains `<text>`, filters, masks, clip-paths, blend modes, transforms, stroke, or gradients; all fills are solid hex.
- All four backgrounds have a 108×108 opaque base rect (full bleed); every other primitive coordinate lies inside 0…108. The 108 px composite render is fully opaque (min alpha = 1.0) and no stray element lies outside the artboard.

---

## Honest Risks

1. **No subjective visual inspection was possible here** (this model cannot view rendered images); the geometry, contrast, coverage, bounds and hole checks are numerical, and the contact sheet is provided for human judgement. Shape aesthetics and balance need a human look at `round7-ds-sheet.png`.
2. **Fox now sits closer to the circle mask edge**: `maxR = 35.44` vs radius 36 (Round 6 was 32.75). It is not clipped in the 72 dp circle render (≈2.6 px margin at 512 px), but aggressive OEM masks could crop the lower-left haunch or ear tip by ~0.5 unit. Reducing the scale to ~1.07 would restore Round 6's margin at the cost of ~2–3% coverage.
3. **Bright splash colour is spatially constrained** by the contrast buffer: because the fox fills the safe zone, the only large bright-paint windows inside the visible circle are top-right and a narrow left strip; much of each splash lives in the bleed/squircle corners and disappears under a circle mask. At 24 px the treatments differ mainly as small red/rose/sky/paper accents around the silhouette; full painterliness is best seen at 96–512 px and in squircle/bleed.
4. **Contrast is measured on the 1-px ring against the background-only render** (the standard local edge measure): a 2-px ring at 48 px can dip below 3:1 for 01/02/04 (2.2–3.24) where a bright splash shape sits ~4–6 units from the fox; 03 holds 12.85:1 even on a 2-px ring at 48 px. At 24 px, a 2-px ring spans ~9 units and inevitably sees bright paint in every treatment. No coloured shape is placed within the 6–7 unit buffer on the 1-px ring.
5. **03-shoji-tear is conceptually the riskiest**: large off-white paper in the top-right and left strip is the same value as the fox body; it is kept >7 units clear of the fox and reads as paper, but on a white host in squircle corners it reduces figure/ground separation more than the dark-led treatments, and the paper flaps are mostly beyond the circle mask.
6. **24 px caption fidelity**: three 4.2-unit bars are ≈0.93 px tall at 24 px (dot ≈1.1 px). They survive as three light caption strokes with left alignment, but individual bars are antialiased/soft at 24; mono thickens them slightly to 4.4 units. If plain 24 px readability is weighted above the three-line caption metaphor, collapsing to two longer bars would be safer (at the risk of drifting back toward the Round 6 face read).
7. **04-ink-bloom is the busiest** (52 primitives, 16 droplets): at 512 px the splatter and nested rings feel energetic, but at small sizes the top-right bloom compresses to a rose/sky/vermilion patch and the indigo lobes behind the fox are tonal rather than distinctly petal-shaped. It is also the most generative/scatter-based composition.
8. **02-vermilion-sun** can read as flame/firebird rather than "sun-splash" because the sun is a fan of tapered petals rather than a disc; that is deliberate to avoid the Firefox-circle objection, but it trades the "sun" literalness for dynamism.

---

## Ranked Recommendation

| Rank | Treatment | Why it ranks here | Main risk |
|---|---|---|---|
| **1 (Top pick)** | **02 · `02-vermilion-sun`** | Boldest, most immediately legible painterly gesture in the one large visible free window. The vermilion flame-fan + rose/sky petals gives the icon warmth and energy while the sumi base keeps the off-white fox crisp (contrast 5.29 / 9.25 min; p5 ≥ 9.7). It avoids any disc-behind-fox Firefox read, uses the full palette purposefully (indigo waves + sky/rose counter-accents), and stays clean at 24 px with 48.6% safe-zone coverage. | Fan can read as flame/firebird; much of the indigo wave work is hidden by the circle mask/bleed. |
| **2 (Most painterly)** | **04 · `04-ink-bloom`** | Strongest sumi-e / wet-ink character: asymmetric indigo blooms behind the fox plus nested rose→sky→vermilion pigment rings and ink-drop splatter feel hand-painted rather than geometric. Contrast 4.19 / 9.70 min and 48.6% coverage. | Busiest composition (52 primitives); droplets can feel noisy at 512; top-right bloom is the main bright zone. |
| **3 (Cleanest / most classic)** | **01 · `01-sumi-sweep`** | Best craft restraint: one confident diagonal dry-brush sweep with sumi gaps, a vermilion under-sweep, and minimal accents. Very robust contrast (4.95 / 9.70 min) and the lowest primitive count of the coloured options (46). | Closest to a conventional "diagonal brush stripe" and thus the safest, least surprising of the three dark-led options; the dry-brush detail softens at 24 px. |
| **4 (Most conceptual, riskiest)** | **03 · `03-shoji-tear`** | Most tactile and story-driven: fox bursting through torn shoji paper with vermilion/sky underprint. Highest contrast margin (13.01 / 12.85 min) and fewest primitives (32). | Off-white paper competes with the off-white fox as a value; most paper sits in bleed/circle-corner areas; collage feel may sit less naturally beside the flat kamon fox than ink splash. |

**Bottom line**: ship **`02-vermilion-sun`** as the Round 7 candidate; keep **`04-ink-bloom`** as the alternate if the owner wants maximum sumi-e painterliness, and **`01-sumi-sweep`** if the fan reads too flame-like. All four treatments share the same upgraded foreground, so a background swap is a one-file change (`-bg.svg` + `-composite.svg`).
