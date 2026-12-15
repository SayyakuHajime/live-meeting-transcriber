# App Icon Craft Pass — Round 6 (Refining Concept 5: Negative-Space Speech Fox)

Round 6 is a pure **craft and geometry pass** on Round 5's selected Concept 5 (*Negative-Space Speech Fox*, `design/icon/round5/05-negative-koe-fox.svg`). All four variants keep the core hero idea—a seated kitsune whose body and sweeping tail form a negative-space speech bubble carrying the vermilion LIVE dot and bilingual JA/EN caption bars—while removing every "game sprite" artifact and avoiding any circular Firefox-like curl.

- **Contact Sheet**: [`round6-sheet.png`](round6-sheet.png) — Round 5 Concept 5 sits in Column 0 (**BEFORE**) beside all four Round 6 variants at 512 px (dark/light split), Android 72 dp circle/squircle/Material You themed mono masks (dark & light), and 96 / 48 / 24 / 48c / 24c / 24m / 24m ×3 notification renders.
- **Grid & Safe Zone**: `viewBox="0 0 108 108"`; all foreground geometry fits inside the `66×66` safe zone and within `r ≤ 33.1` of center `(54, 54)` (well inside the `r = 36` Android 72 dp adaptive circle mask, eliminating Round 5's `r = 35.6` edge crowding).
- **Android `VectorDrawable` Compliance**: Strictly `<path>`, `<circle>`, `<rect>`, and `<g>` with flat solid fills—zero filters, masks, blend modes, `<clipPath>`, `<text>`, or decorative bevel/glow gradients.
- **Strict Colour System** (matched to `design/tokens.json`):
  - Background: flat sumi ink `#0E0F13` (no fake radial spotlight).
  - Body: paper off-white `#F3F0EA` with **one** flat structural shadow tone `#D5CFC3` used strictly where anatomical planes overlap (far ear, tucked tail fold, or 3/4 cheek plane).
  - Vermilion `#F0483E`: strictly on the solid LIVE dot and **one** signature fox accent (either the calligraphic tail tip or inner ear—never spammed across four features, and zero outer glow halo).
  - Rose `#F5B8B0` (Japanese) and Sky `#9CC4F2` (English): exclusively inside the clean pill caption strokes within the negative-space bubble.

---

## What Made Round 5 Concept 5 Read Like a Sprite — and What Changed

| Defect in Round 5 Concept 5 | Root Cause | Craft Fix in Round 6 |
|---|---|---|
| **Game-sprite / sticker face** | Stacked micro-details: triangular cheek-fluff spike, stubby red-dipped bunny ears, pink inner-ear tear, crimson eyebrow wing stacked on top of a black eye, and a round cartoon button nose. | Stripped to sculptural *kamon* / Inari shrine geometry: tall blade-like ears on parallel angles, clean tapering wedge muzzle (no button nose), zero cheek fluff, and one calm narrow eye slit. |
| **Lumpy, shrimp-like C-body** | Uniform blobby curvature sweeping in a heavy C-ring (`r = 35.6`) with no grounded sitting posture and dangerously adjacent to a circular tail-wrap. | Built on an explicit geometric grid with a grounded seated base, slender upright spine/neck, crisp rounded-rectangular negative-space bubble (`~1.45:1` to `1.65:1` aspect ratio—never circular), and deliberate air gap between muzzle and tail tip. |
| **Stuck-on bubble pointer** | Jagged notch bitten arbitrarily into the lower-left white mass. | Integrated structurally into the fox's pose: formed by the natural tuck between seated chest/haunch and sweeping tail base (Variants A, B, D) or rising directly from the throat under the jaw toward the muzzle (Variant C). |
| **Decorative glow & 3D marble shading** | Radial red glow halo around a glossy 3-stop red orb, bevel gradients on fur/tail, and bowed sausage-shaped caption bars + tiny illegible *furigana* dashes. | Flat architectural fills, solid vermilion LIVE dot aligned mathematically to crisp rounded-pill caption bars (`h = 4.6` color / `5.0` mono), and zero outer glow fuzz. |
| **Scattered colour hierarchy** | Vermilion on both ear tips, eye wing, tail tip, AND LIVE dot + glow; rose in both the ear and captions. | Strict colour roles: vermilion only on the LIVE dot + one accent; rose & sky strictly reserved for captions. |

---

## The Four Variants

### Variant A — `01-kamon-silhouette` (*Kamon Silhouette*)
- **Files**: [`01-kamon-silhouette.svg`](01-kamon-silhouette.svg) · [`01-kamon-silhouette-mono.svg`](01-kamon-silhouette-mono.svg)
- **Idea**: A near-silhouette Japanese *kamon* emblem where an upright right-facing Inari fox and its tapered vermilion-tipped S-curve tail frame a crisp rounded-rectangle speech bubble with a bottom-left pointer tucked between haunch and tail.
- **48 px / 24 px Read**: The strongest geometric durability in the set. At 48 px, the tall parallel ears, calm eye slit, clear gap between muzzle and red tail tip, speech-bubble pointer, red LIVE dot, and rose/sky bars all read instantaneously on both dark and light backgrounds. At 24 px colour and 24 dp mono (`24m ×3`), the unified white silhouette stays bold and unbroken—the inner-ear notch is deliberately omitted in mono so the two upright ears and enclosed negative-space bubble + three caption marks remain razor-sharp.

### Variant B — `02-ukiyo-sumi` (*Ukiyo-e Sumi*)
- **Files**: [`02-ukiyo-sumi.svg`](02-ukiyo-sumi.svg) · [`02-ukiyo-sumi-mono.svg`](02-ukiyo-sumi-mono.svg)
- **Idea**: A classical right-seated *ukiyo-e* kitsune facing left (traditional Japanese scroll flow) sculpted from bold paper-white masses, two fine tapered *sumi* calligraphic cuts (shoulder ruff and tucked foreleg), a vermilion inner-ear blade, and an uncolored sweeping tail framing the speech bubble on the left.
- **48 px / 24 px Read**: Exceptionally refined and editorial at 512 px, 96 px, and 48 px—keeping the tail pure paper-white lets the vermilion LIVE dot and inner-ear accent sing with total restraint. At 24 px colour and 24 dp mono, the two thin tapered *sumi* interior cuts naturally compress into subtle texture (still hinting at posture without fracturing the silhouette), while the left-facing fox head, tall ears, and left negative-space speech bubble with bottom-right pointer remain clear and balanced.

### Variant C — `03-profile-cradle` (*Profile Cradle*)
- **Files**: [`03-profile-cradle.svg`](03-profile-cradle.svg) · [`03-profile-cradle-mono.svg`](03-profile-cradle-mono.svg)
- **Idea**: A poised right-facing kitsune seated high on the left whose sweeping tail flows completely underneath its body to cradle a wide horizontal speech bubble below—with the top-left pointer rising directly up into the fox's jaw so the fox is visibly speaking the live captions.
- **48 px / 24 px Read**: Delivers the widest, most generous negative-space speech bubble of all four variants (`~38×23` units) and the tightest safe-zone margin (`maxR = 32.3 / 33`). At 48 px and 24 px colour, the wider horizontal caption bars and LIVE dot have the highest contrast and breathing room in the round. At 24 dp mono (`24m ×3`), the upper-left pointer under the jaw reads cleanly as a directional speech notch and the entire mark stays rock-solid inside circle and squircle masks.

### Variant D — `04-inari-guardian` (*Inari Guardian — Three-Quarter View*)
- **Files**: [`04-inari-guardian.svg`](04-inari-guardian.svg) · [`04-inari-guardian-mono.svg`](04-inari-guardian-mono.svg)
- **Idea**: Inspired by Fushimi Inari stone *komagitsune* statues, a seated fox in three-quarter view turns its porcelain-shaded head serenely toward the viewer while its sweeping vermilion-tipped tail arches around the right to frame the negative-space speech bubble.
- **48 px / 24 px Read**: Highest sculptural character and human warmth at 512 px, 96 px, and 48 px—the soft `#D5CFC3` far-cheek plane and twin narrow eyes give genuine shrine-statue dignity without cute mascot clutter. At 24 px colour and 24 dp mono (`24m ×3`), the twin eyes and delicate chin tuck are naturally tighter than the single-eye profile silhouettes in A–C (requiring slightly closer inspection on a 24 px status bar), though the tall twin ears, seated torso, and right speech bubble hold up cleanly.

---

## Ranked Recommendation

| Rank | Variant | Why It Ranks Here | Honest Risks / Trade-offs |
|---|---|---|---|
| **1 (Top Pick)** | **C · `03-profile-cradle`** | Best synthesis of **concept + craft + small-size legibility**. Placing the speech-bubble pointer directly under the fox's jaw makes the "fox speaking live captions" metaphor click faster than any other variant; the lower horizontal tail cradle yields the widest, calmest caption chamber at 48 px / 24 px and sits deepest inside the 72 dp safe circle (`maxR = 32.3`). | Slightly less upright/monumental than Variant A because the head leans gently forward over the bubble; the upper-left neck bridge above the pointer is slimmer than Variant A's vertical torso (still sturdy at 24 px). |
| **2 (Purest Emblem)** | **A · `01-kamon-silhouette`** | Most timeless, authoritative *kamon* geometry. Fewest paths, zero delicate interior lines, and the single cleanest 24 dp monochrome notification silhouette in the set. | Bottom-left speech pointer is slightly more abstract ("bubble held in the fox's lap") than Variant C's direct mouth-to-bubble pointer. |
| **3 (Most Editorial)** | **B · `02-ukiyo-sumi`** | Distinct Tokyo woodblock refinement: pure paper-white tail + vermilion inner ear looks extraordinarily mature on `#0E0F13` and light surfaces alike. | Facing left runs subtly counter to Western left-to-right caption reading flow (the LIVE dot sits on the far left of the bubble away from the fox), and the two fine *sumi* interior cuts soften at 24 px mono. |
| **4 (Most Character)** | **D · `04-inari-guardian`** | Unmistakable Inari shrine presence with direct calm eye contact—memorable as a 512 px desktop/store hero icon. | Three-quarter head geometry (two narrow eyes + chin seam) carries the highest detail density at 24 px notification size and leaves the narrowest bubble width of the four. |

### Bottom-Line Pick

Ship **Variant C (`03-profile-cradle`)** if you want the cleverest integrated speech-bubble metaphor and the cleanest 48 px / 24 px caption legibility; pick **Variant A (`01-kamon-silhouette`)** if you want the absolute strictest minimal *kamon* mark for long-term icon durability.
