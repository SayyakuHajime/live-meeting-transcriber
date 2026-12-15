# App Icon Redesign — Round 4

Six organic, characterful directions for `live-meeting-transcriber` designed in direct response to the Round 3 rejection ("just geometry"). Every concept leaves rigid UI rectangles, pills, and diagram circles behind in favour of hand-crafted curves, tapered brush/woodblock forms, subtle hand-made imperfection, and Japanese cultural or natural storytelling—while staying strictly compatible with Android `VectorDrawable`.

- **Grid & Safe Zone**: `viewBox="0 0 108 108"`; all foreground geometry stays inside the central `66×66` safe zone (`x, y ∈ [21, 87]`) with corners tucked inside Android's `72×72` circle and squircle masks (verified visually with zero clipping).
- **Technical Compliance**: Hand-written SVG using only `<path>`, `<circle>`, `<rect>`, `<g>`, and simple `<linearGradient>` / `<radialGradient>` fills—no SVG filters, blends, masks, clipPaths, or `<text>` elements. All calligraphy (`声`, `耳`) is hand-drawn as vector paths.
- **Palette**: Grounded in sumi black `#0E0F13`, vermilion live red `#EF4444`, warm off-white `#F3F0EA`, Japanese rose `#F5B8B0`, and English sky `#9CC4F2`.
- **Contact Sheet**: [`round4-sheet.png`](round4-sheet.png) — rendered via `rsvg-convert` + PIL at 512, 96, 48, and 24 px on dark and light backgrounds, plus Android 72 dp circle, squircle, Material You themed monochrome, and 24 px 1:1 / 3× nearest-neighbor notification checks.

---

## Concept 1: Listening Kitsune (`01-kitsune-ear`) — *Character Illustration*

- **Files**: [`01-kitsune-ear.svg`](01-kitsune-ear.svg) · [`01-kitsune-ear-mono.svg`](01-kitsune-ear-mono.svg)
- **Idea**: A serene Japanese folk-art *kitsune* with tilted attentive ears, vermilion *kumadori* brushstrokes, and calm crescent eyes listens closely beside a glowing vermilion *kitsune-bi* live pearl, tied off with a sky-blue collar ribbon.
- **Small-size read (48 px, 24 px, mono)**: Reads with remarkable charm and clarity at 48 px—tall vermilion-tipped ears, tufted cheeks, and the glowing red orb beside the right ear hold together effortlessly inside both circle and squircle masks. At 24 px colour, the fine forehead jewel and mouth soften out, leaving a very clean fox-face + red live dot read; in 24 px monochrome, the carved inner ears, crescent eyes, nose, and detached live pearl keep the silhouette unmistakably fox-like without collapsing into a blob.

---

## Concept 2: Tanuki Scroll Scribe (`02-tanuki-scroll`) — *Character Illustration*

- **Files**: [`02-tanuki-scroll.svg`](02-tanuki-scroll.svg) · [`02-tanuki-scroll-mono.svg`](02-tanuki-scroll-mono.svg)
- **Idea**: A cozy, big-eared Japanese *tanuki* spirit peeks calmly over an unfurled *makimono* parchment scroll framed by vermilion wooden rollers, where a live red seal dot and hand-brushed multilingual ink strokes appear in real time.
- **Small-size read (48 px, 24 px, mono)**: Charming and legible at 48 px on both dark and light tiles, with the peeking head, paws, red rollers, and brushed scroll lines telling the exact "listening -> captions" story. At 24 px colour, the layered composition is noticeably denser than Concepts 1, 3, or 5—the paws and fine blue stroke compress into subtle accents. At 24 px monochrome, the head tuft, rounded ears, crescent eyes, and nose dot preserve the peeking-creature identity over the carved scroll bars, though it is the tightest notification glyph in the set.

---

## Concept 3: Live Chōchin Lantern (`03-chochin-live`) — *Atmospheric Object Illustration*

- **Files**: [`03-chochin-live.svg`](03-chochin-live.svg) · [`03-chochin-live-mono.svg`](03-chochin-live-mono.svg)
- **Idea**: A warm, glowing vermilion Japanese paper lantern (*chōchin*) with organically scalloped bamboo ribs acts as an intimate "On Air" room light, bearing brushed sumi calligraphy for **声** (voice) on its luminous belly and a fluttering bilingual *tanzaku* paper slip below.
- **Small-size read (48 px, 24 px, mono)**: Extraordinary presence at 48 px on both dark and light surfaces—the glowing vermilion-to-cream paper body pops like a real lit lamp, the charcoal-lacquer caps anchor top and bottom cleanly, and the drifting *tanzaku* slip adds graceful asymmetry without clipping the circle mask. At 24 px colour, **声** simplifies into an authentic dark calligraphic focal mark inside the glowing lantern rather than individually legible strokes. In monochrome (`03-chochin-live-mono.svg`), replacing the kanji with two bold curved negative-space bamboo ribs makes the 48 px themed icon and 24 dp notification glyph razor-crisp and unmistakably a Japanese lantern.

---

## Concept 4: Tanchō Crane Stream (`04-tsuru-ribbon`) — *Nature Illustration*

- **Files**: [`04-tsuru-ribbon.svg`](04-tsuru-ribbon.svg) · [`04-tsuru-ribbon-mono.svg`](04-tsuru-ribbon-mono.svg)
- **Idea**: A soaring Japanese red-crowned crane (*tanchōzuru*) uses its natural vermilion crown as the live tally dot while its sweeping tail feathers unfurl smoothly into flowing rose (Japanese) and sky (English) caption ribbons.
- **Small-size read (48 px, 24 px, mono)**: Graceful and unmistakable at 48 px—the bright off-white wings contrast sharply against the sumi sky while the rose and sky ribbons ground the bottom third cleanly inside circle and squircle masks. At 24 px colour, the vermilion crown and beak shrink to tiny 1–2 px accents, so the soaring bird + pastel streams carry the icon rather than the red live signal. In 24 px monochrome, detaching the small crown crest and back wing keeps the soaring crane silhouette surprisingly clean and legible.

---

## Concept 5: Carved Hanko (`05-hanko-mimi`) — *Tactile Craft Emblem*

- **Files**: [`05-hanko-mimi.svg`](05-hanko-mimi.svg) · [`05-hanko-mimi-mono.svg`](05-hanko-mimi-mono.svg)
- **Idea**: A hand-chiseled cinnabar vermilion *hanko* stamp pressed slightly off-axis onto dark *kuro-washi* paper, featuring subtly irregular stone-cut edges, a broken antique inner frame, and a bold brush-carved **耳** (ear / listening) in warm off-white negative space.
- **Small-size read (48 px, 24 px, mono)**: Strongest pure legibility and dock pop across every size down to 24 px. Because the vermilion seal fills the safe zone cleanly and the carved **耳** strokes are thick with generous channels, the character stays completely readable even at 24 px colour and in the 24 dp monochrome notification glyph—while the organic tilt and tiny chiseled edge nicks keep it feeling hand-stamped rather than geometric.

---

## Concept 6: Sumi-e Ensō & Sun (`06-enso-fude`) — *Zen Calligraphic Mark*

- **Files**: [`06-enso-fude.svg`](06-enso-fude.svg) · [`06-enso-fude-mono.svg`](06-enso-fude-mono.svg)
- **Idea**: A single hand-brushed *ensō* ink circle—heavy at its wet-ink onset and lifting into dry-brush *kasure* bristle wisps—embraces an asymmetrically placed vermilion live sun and a flowing rose-to-sky calligraphic voice wave.
- **Small-size read (48 px, 24 px, mono)**: Very calm, balanced, and readable at 48 px and 24 px; omitting the fine outer dry-brush wisps in the monochrome variant keeps the 24 dp notification glyph razor-clean with wide negative-space separation between the tapered ring, sun orb, and wave stroke. At 24 px colour, the rose-to-sky gradient wave blends softly into a warm pastel stroke that still contrasts well against the sumi ground.

---

## Ranked Recommendation

| Rank | Concept | Strengths | Risks / Trade-offs |
|---|---|---|---|
| **1 (Top Pick)** | **3. Live Chōchin Lantern (`03-chochin-live`)** | Most soulful, atmospheric, and uniquely memorable icon in the set. Turns the "live/on-air" indicator into a warm, glowing Japanese lantern with real brushed **声** calligraphy and a drifting caption slip; works naturally on dark UIs and scales effortlessly to 24 px mono via carved bamboo ribs. | At 24 px colour, **声** becomes dark ink texture rather than readable strokes; in monochrome (without red glow or kanji), the literal "transcription" tie is softer and reads first as a Japanese lantern. |
| **2 (Best Mascot)** | **1. Listening Kitsune (`01-kitsune-ear`)** | Deeply characterful, calm, and lovable folklore mascot that still looks refined rather than clip-art. Tall ears + glowing *kitsune-bi* live pearl give an iconic, high-personality silhouette that survives 48 px and 24 px mono far better than most illustrated characters. | As a mascot, it leans slightly warmer/playful than a quiet developer utility, and relies on app context to communicate "meeting captions" rather than a literal transcript cue. |
| **3 (Sharpest Small-Size Craft)** | **5. Carved Hanko (`05-hanko-mimi`)** | Unbeatable visibility at 48 px and 24 px on both dark and light launchers; authentic handmade Kyoto stamp craft with zero sterile geometry; **耳** ("ear") is crisp and legible even in the 24 dp monochrome notification glyph. | Closer to a craft seal than a full character illustration; non-Japanese readers see a handsome Japanese stamp without knowing **耳** means "ear"; the large vermilion mass shifts away from the app's calm dark ground. |
| **4** | **4. Tanchō Crane Stream (`04-tsuru-ribbon`)** | Most poetic metaphor—the crane's real red crown serves unforcedly as the live dot while its tail flows into Japanese/English caption ribbons; strong, artistic 512 px showcase piece. | At 24 px colour the red crown is tiny (weakening the "live" cue); in monochrome, the two curves beneath the bird can read as water waves rather than text streams. |
| **5** | **2. Tanuki Scroll Scribe (`02-tanuki-scroll`)** | Highest literal storytelling ("big-eared listener holding a live caption scroll") with lots of warmth and charm at 512 px and 96 px. | Most crowded silhouette at 24 px; the small peeking head + scroll details compress tightly at notification size compared to Concepts 1, 3, and 5. |
| **6** | **6. Sumi-e Ensō & Sun (`06-enso-fude`)** | Serene, calm *wabi-sabi* calligraphy with authentic wet-to-dry brush texture and very clean 24 px monochrome scaling. | Closest to an abstract symbol rather than an illustration; out of context can read as a meditation, journaling, or sun-over-waves app. |

### Top Pick Rationale: **Concept 3 — Live Chōchin Lantern (`03-chochin-live`)**

Pick **Live Chōchin Lantern (`03-chochin-live`)** if you want an icon with unmistakable warmth, cultural soul, and an unforced "On Air / Live Voice" metaphor that feels right at home on a calm dark desktop or phone screen while scaling cleanly down to a 24 dp ribbed-lantern notification glyph. If you specifically want a living character mascot to become the face of the app, **Concept 1 — Listening Kitsune (`01-kitsune-ear`)** is the strongest alternative with almost equal 24 px silhouette clarity; if maximum tiny-icon punch and tactile Japanese stamp craft matter most, choose **Concept 5 — Carved Hanko (`05-hanko-mimi`)**.
