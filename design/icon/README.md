# App icon

Chosen: **furigana crown**, a simplified 文 with three reading dots above it, the right one red (live). It came from a second round with Gemini 4 Neon (five concepts, `design/icon/neon-round2.md`); my own first pick, the waveform `b_wave` below, was dropped because it looked like a generic equalizer.

| Concept | Verdict |
|---|---|
| `a_bubble` speech bubble with lines and a live dot | clear, but reads as a chat app |
| **`b_wave`** waveform over caption lines | **chosen**: says "speech becomes text", and refines the existing desktop icon (bars plus a caption line), so nothing is thrown away |
| `c_frame` video frame with a subtitle pill | reads as a bank card at small sizes |
| `d_pair` two overlapping bubbles | generic chat icon, no link to audio |

Checked: circle and squircle masks, the one-colour themed-icon layer, and the 24 px notification glyph magnified 8x. 

Notification glyph: the same shape on a 24 dp canvas with slightly larger dots; checked on the API 35 emulator (launcher icon, status/notification shade).

`python tools/gen_icons.py` produces every file from one geometry and the colours in `tokens.json`: Android adaptive icon (foreground, monochrome, background), `ic_stat_caption`, `packaging/icon.svg/png`, `design/icon/icon.svg` and `icon-512.png`. A test fails if they are out of date. `make_variants.py` and `variants/` are the exploration record only.
