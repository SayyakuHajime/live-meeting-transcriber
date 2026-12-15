# App Icon Redesign — Round 5 (Kitsune Mascot Revamp)

Six bold, distinct reimaginings of Round 4's *Listening Kitsune* for `live-meeting-transcriber`—moving beyond a safe symmetric front-facing fox head into expressive folklore storytelling that fuses the kitsune's clever, calm, slightly mischievous spirit with live bilingual captions (`JA`/`ID`/`EN`, *furigana*, and a live indicator).

- **Grid & Safe Zone**: `viewBox="0 0 108 108"`; all foreground geometry fits comfortably inside the central `66×66` safe zone and Android's `72×72` circle/squircle adaptive masks (verified visually with safe-zone overlays and zero clipping).
- **Android `VectorDrawable` Compliance**: Hand-authored SVG using strictly `<path>`, `<circle>`, `<rect>`, `<g>`, `<linearGradient>`, and `<radialGradient>`—zero SVG filters, masks, blend modes, `<clipPath>`, or `<text>`. Every tail, flame, and glyph (`あ`, `A`) is crafted from organic cubic Bézier paths.
- **Palette**: Sumi black `#0E0F13`, warm off-white `#F3F0EA`, live vermilion `#F0483E`, Japanese rose `#F5B8B0`, and English sky `#9CC4F2`.
- **Contact Sheet**: [`round5-sheet.png`](round5-sheet.png) — rendered via `rsvg-convert` + PIL at 512, 96, 48, and 24 px on dark and light backgrounds, plus Android 72 dp circle, squircle, Material You themed monochrome, and 24 px 1:1 / 3× nearest-neighbor notification checks.

---

## 1. Kyūbi Caption Fan (`01-kyubi-caption-fan`) — *Nine-Tailed Transcript Spirit*

- **Files**: [`01-kyubi-caption-fan.svg`](01-kyubi-caption-fan.svg) · [`01-kyubi-caption-fan-mono.svg`](01-kyubi-caption-fan-mono.svg)
- **Idea**: A poised shrine kitsune sits in three-quarter profile while its legendary nine tails billow behind it as sinuous, alternating brush-stroke lines of warm-white, rose (Japanese), sky (English), and one glowing vermilion LIVE crest tail.
- **Small-size legibility**: Rich and unmistakable at 96 px and 48 px, where the white fox silhouette pops crisply off the colorful nine-tail fan and glowing red orb. At 24 px colour, the nine individual tails naturally merge into a lively striped plumage fan rather than nine countable strokes, and the collar knot softens out. For the monochrome / 24 dp notification glyph (`01-kyubi-caption-fan-mono.svg`), the fan is deliberately distilled to 5 bolder, wider-gapped S-curved tails plus the detached live pearl so the seated fox + fanned tails stay clean and legible at 24×24 pixels.

---

## 2. Kitsune-bi Furigana (`02-kitsunebi-furigana`) — *Foxfire Ruby Readings*

- **Files**: [`02-kitsunebi-furigana.svg`](02-kitsunebi-furigana.svg) · [`02-kitsunebi-furigana-mono.svg`](02-kitsunebi-furigana-mono.svg)
- **Idea**: A sharp-muzzled kitsune tilts its parabolic listening ear skyward as three organic licking *kitsune-bi* foxfire flames float above its snout like glowing *furigana* readings—holding `A` (sky), `あ` (rose), and a radiant vermilion LIVE core.
- **Small-size legibility**: Tells the exact Japanese-learning story effortlessly at 512 px and 96 px, with zero ear/flame overlap and crisp character inside the sky and rose flames. At 48 px, `あ` and `A` remain recognizable hints; at 24 px colour, both internal characters soften into dark ink focal marks inside the three colored flames, while the upturned fox head and glowing red live flame still carry the silhouette cleanly. In 24 px monochrome (`02-kitsunebi-furigana-mono.svg`), omitting the internal glyphs and carving a hollow inner tongue into the leading live flame keeps all three spirit flames crisp and distinct above the fox's snout.

---

## 3. Half-Omen Subtitle (`03-half-omen-caption`) — *Ceremonial Mask Split by Live Captions*

- **Files**: [`03-half-omen-caption.svg`](03-half-omen-caption.svg) · [`03-half-omen-caption-mono.svg`](03-half-omen-caption-mono.svg)
- **Idea**: A cocked porcelain *kitsune-men* fox mask with crimson *kumadori* markings and clever narrowed eyes is sliced open across the lower face by a floating live caption strip—vermilion LIVE beacon, rose *furigana* ticks over a Japanese stroke, sky English line, and the pointed mask chin emerging beneath.
- **Small-size legibility**: One of the sharpest small-size performers in the entire set. Even at 48 px and 24 px colour (in both circle and squircle crops), the fierce upper mask + glowing red dot + rose/sky bars + pointed chin read immediately with high contrast. The three tiny *furigana* dashes dissolve into subtle texture at 24 px colour, so they are intentionally omitted in `03-half-omen-caption-mono.svg`—producing an exceptionally crisp, balanced 24 dp monochrome notification glyph where the mask ears, slanted eyes, live dot, twin caption bars, and chin all survive intact.

---

## 4. Curled Kitsune Sun (`04-curled-kitsune-sun`) — *Tomoe-Coiled Fox Around a Live Sun*

- **Files**: [`04-curled-kitsune-sun.svg`](04-curled-kitsune-sun.svg) · [`04-curled-kitsune-sun-mono.svg`](04-curled-kitsune-sun-mono.svg)
- **Idea**: A slender white kitsune coils in a Japanese *tomoe* spiral around a glowing vermilion LIVE sun, watching calmly with pricked listening ears as its sweeping tail unfurls into feathered rose (Japanese) and sky (English) plumes.
- **Small-size legibility**: Born for Android adaptive circle and squircle masks—the spiral geometry fills circular icons with effortless radial poise down to 24 px. At 48 px and 24 px colour, the coiled white fox + large glowing vermilion core + sky/rose outer tail edge hold together with zero muddiness (only the two tiny upper-right sparks fade out at 24 px). In 24 px monochrome (`04-curled-kitsune-sun-mono.svg`), the continuous fox spiral wrapping a solid central orb reads like a clean Japanese *kamon* family crest, with the carved ear notch and eye slit staying distinct on both dark and light bars.

---

## 5. Negative-Space Speech Fox (`05-negative-koe-fox`) — *Optical-Illusion Caption Bubble*

- **Files**: [`05-negative-koe-fox.svg`](05-negative-koe-fox.svg) · [`05-negative-koe-fox-mono.svg`](05-negative-koe-fox-mono.svg)
- **Idea**: A clever *bakemono* visual trick where a seated white kitsune and its sweeping vermilion-dipped tail physically enclose a dark negative-space speech bubble (complete with lower-left pointer) cradling the glowing LIVE dot, *furigana* ticks, and rose/sky bilingual captions.
- **Small-size legibility**: Remarkably durable from 512 px all the way to 24 px because the heavy white fox-and-tail enclosure protects the dark interior caption chamber. At 48 px and 24 px colour, the fox ears, sly profile, vermilion tail tip, red live dot, and rose/sky lines all remain readable inside circle and squircle crops (only the tiny *furigana* ticks fade at 24 px). In 24 px monochrome (`05-negative-koe-fox-mono.svg`), the enclosed speech-bubble pointer and interior dot + two strokes remain clearly separated, though at 24×24 px the speech pointer becomes a subtle notch rather than a sharp triangle.

---

## 6. Inari Fude Scribe (`06-inari-fude-fox`) — *Shrine Fox Painting Live Captions*

- **Files**: [`06-inari-fude-fox.svg`](06-inari-fude-fox.svg) · [`06-inari-fude-fox-mono.svg`](06-inari-fude-fox-mono.svg)
- **Idea**: A mischievous Fushimi-Inari-inspired kitsune wearing a crimson shrine bib clamps a warm bamboo calligraphy *fude* brush in its jaws, actively painting a sweeping rose-and-sky caption ribbon from its glowing vermilion LIVE brush tip.
- **Small-size legibility**: Bursting with personality and storytelling at 512 px and 96 px, where the high-contrast bamboo shaft, overlapping fox muzzle, glowing wet red tip, and trailing *shodō* strokes read instantaneously. At 48 px, the fox head, diagonal brush, red glow, and twin lower strokes still read well; at 24 px colour, the layered parts (bib + brush shaft + furigana ticks + two lower strokes) tighten noticeably and the brush shaft shrinks to a narrow diagonal accent. In `06-inari-fude-fox-mono.svg`, simplifying away the shrine bib and furigana dots keeps the 24 dp notification silhouette clean (fox head + diagonal brush + two bold sweeps), though it is more intricate at 24 px than Concepts 3, 4, or 5.

---

## Ranked Recommendation

| Rank | Concept | Strengths | Risks / Trade-offs |
|---|---|---|---|
| **1 (Top Pick)** | **5. Negative-Space Speech Fox (`05-negative-koe-fox`)** | Unites every part of the brief—clever kitsune attitude, unmistakable speech/caption metaphor, LIVE red dot, and JA/EN/*furigana* palette—into one tight, witty graphic mark. Zero floating clutter; strong adaptive circle/squircle balance and crisp 24 px mono. | At 24 px notification size, the tiny speech-bubble pointer notch is subtle; slightly more graphic-emblem than full-body character illustration. |
| **2 (Sharpest Editorial / 24 px)** | **3. Half-Omen Subtitle (`03-half-omen-caption`)** | Boldest, most mature Tokyo-editorial identity—zero cute-kawaii mush. Fierce clever eyes peering over live captions deliver the single sharpest 24 px colour and 24 dp monochrome notification read in the round. | A ceremonial mask rather than a full living fox with tails; leans slightly edgier/more mysterious than a warm everyday study companion. |
| **3 (Purest Kamon Form)** | **4. Curled Kitsune Sun (`04-curled-kitsune-sun`)** | Effortless circular launcher presence (*tomoe* spiral around a radiant LIVE dome); feels like a flagship, timeless app icon on both dark and light surfaces with heirloom-crest mono clarity. | Communicates "live kitsune" strongly, but the "captions / Japanese study" angle is poetic (rose/sky tail plumes) rather than immediately literal. |
| **4 (Iconic Nine-Tails Legend)** | **1. Kyūbi Caption Fan (`01-kyubi-caption-fan`)** | Delivers the legendary nine-tailed kitsune directly as nine undulating multilingual caption strokes—a genuine showcase mascot at 512 px and 96 px. | Nine thin tails compress densely at 24 px colour (and require dropping to 5 bold tails in mono so 24 dp doesn't fuse). |
| **5 (Richest Folklore Wit)** | **6. Inari Fude Scribe (`06-inari-fude-fox`)** | Delightfully original Japanese pun (Inari guardian fox holding a calligraphy brush instead of a temple scroll, writing live captions in real time). | Most multi-part lower-half detail; at 24 px colour, the bamboo brush, shrine bib, and strokes sit tighter than Concepts 3–5. |
| **6 (Most Literal Furigana)** | **2. Kitsune-bi Furigana (`02-kitsunebi-furigana`)** | Directly visualizes *furigana* (`A` + `あ`) suspended in dancing *kitsune-bi* foxfire above a parabolic listening ear—unmistakably Japanese-learning. | Internal `A`/`あ` glyphs cannot survive 24 px colour legibly and must be stripped in mono, where the three flames read more generally as spirit fire. |

### Top Pick Rationale: **Concept 5 — Negative-Space Speech Fox (`05-negative-koe-fox`)**

Pick **Concept 5 — Negative-Space Speech Fox (`05-negative-koe-fox`)** as the primary direction: it turns the kitsune's signature trickster cleverness into the logo's actual geometry—wrapping the fox's sitting body and curling vermilion-tipped tail around a negative-space speech bubble filled with live bilingual captions. It feels uniquely crafted for `live-meeting-transcriber` (not a generic fox icon with a UI box bolted on), stays calm on `#0E0F13`, and survives every Android adaptive mask and 24 px notification check cleanly.

- Choose **Concept 3 — Half-Omen Subtitle (`03-half-omen-caption`)** if you want maximum editorial edge and the single sharpest 24 px monochrome read.
- Choose **Concept 4 — Curled Kitsune Sun (`04-curled-kitsune-sun`)** if you prefer a serene, iconic circular *kamon*-like emblem over a literal caption cue.
- Choose **Concept 1 — Kyūbi Caption Fan (`01-kyubi-caption-fan`)** if making the legendary nine tails the centerpiece of the mascot matters most.
