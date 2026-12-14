# App icon

Chosen: **subtitled rec-disc** (round 3, `design/icon/round3/`): a red live-recording dome, which is also the Hinomaru sun, sliced by a white caption bar and a rose reading bar. The owner rejected the furigana crown (round 2, `neon-round2.md`) and asked for a complete redo; Gemini 4 Neon produced five new concepts in `round3/round3.md` and this one ranked first (best at 24 px, one-colour layer holds). Known risk: out of context it can read as a sunrise.

Earlier rounds (rejected): the furigana crown, and the waveform `b_wave` below.

| Concept | Verdict |
|---|---|
| `a_bubble` speech bubble with lines and a live dot | clear, but reads as a chat app |
| **`b_wave`** waveform over caption lines | **chosen**: says "speech becomes text", and refines the existing desktop icon (bars plus a caption line), so nothing is thrown away |
| `c_frame` video frame with a subtitle pill | reads as a bank card at small sizes |
| `d_pair` two overlapping bubbles | generic chat icon, no link to audio |

Checked: circle and squircle masks, the one-colour themed-icon layer, and the 24 px notification glyph magnified 8x. 

Notification glyph: the same shape on a 24 dp canvas; checked on the API 35 emulator (launcher icon, status/notification shade).

`python tools/gen_icons.py` produces every file from one geometry and the colours in `tokens.json`: Android adaptive icon (foreground, monochrome, background), `ic_stat_caption`, `packaging/icon.svg/png`, `design/icon/icon.svg` and `icon-512.png`. A test fails if they are out of date. `make_variants.py` and `variants/` are the exploration record only.
