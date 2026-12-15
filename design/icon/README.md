# App icon

Chosen: **bilingual dual-ink** (round 7, Gemini 4 Neon). A seated kitsune whose sweeping tail and body form a speech bubble holding three caption lines and a red LIVE light, over two colliding ink strokes: warm rose-red for Japanese, cool sky-blue for English. The art is hand drawn SVG in `design/icon/source/` (`bg.svg`, `fg.svg`, `mono.svg`); `python tools/gen_icons.py` turns it into every output (Android adaptive icon with a real background layer, foreground, monochrome layer and the notification glyph; desktop/AppImage SVG and PNG). A test fails if the outputs are out of date.

How it got here (each round in its own folder, kept as the record):

| Round | Folder | Outcome |
|---|---|---|
| 1-2 | `variants/`, `neon-round2.md` | waveform, then furigana crown: rejected as "just geometry" |
| 3 | `round3/` | red dome over caption bars: rejected, no character |
| 4 | `round4/` | six characterful concepts (kitsune, tanuki, lantern, crane, hanko, enso): kitsune liked |
| 5 | `round5/` | kitsune revamps; the curled fox around a red sun was rejected because it looks like the Firefox logo; the speech-bubble fox won |
| 6 | `round6/` | refined the bubble fox so it stops looking like a sprite; the bold kamon silhouette (variant A) won |
| 7 | `round7/`, `round7-ds/` | splash backgrounds; Neon's "bilingual dual-ink" won over DeepSeek V4.1 Flash's alternative |

Known trade-offs: the fox gets small at 24 px, where the notification glyph is the bubble-and-fox silhouette without the splash; the themed (monochrome) layer drops the splash by design.

