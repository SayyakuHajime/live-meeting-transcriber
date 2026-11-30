# Live Meeting Transcriber

Live captions with speaker labels for any meeting app (Zoom, Teams, Google Meet…). It listens to what your speakers play and what your microphone hears, so nothing has to join the call. Speech recognition runs **on your own machine**; no audio leaves it.

<p>
  <img src="docs/window-english.png" width="420" alt="English captions in the floating window">
  <img src="docs/window-japanese.png" width="420" alt="Japanese captions with romaji">
</p>

- **One floating window**: transparent, always on top, draggable and resizable, with Start/Stop, text size, opacity and Copy.
- **Speaker labels**: your mic is **You**; everyone else is split into Speaker 1, 2, 3… (up to 8).
- **Streaming**: words appear while people are still talking (about 0.2 s behind the audio on the test machine).
- **English and Japanese**. Japanese lines show **kanji/kana with romaji underneath**.
- **New line on silence**: a pause of more than 2 s from the same speaker starts a new paragraph.
- **Export** to Markdown, plain text, SRT or JSON. Sessions are also saved automatically.

## Install

Download the AppImage from the [releases page](../../releases), then:

```bash
chmod +x LiveMeetingTranscriber-*.AppImage
./LiveMeetingTranscriber-*.AppImage --install-menu    # optional: adds it to your application menu
./LiveMeetingTranscriber-*.AppImage                   # or just double-click it
```

**First run** downloads the speech engine and models (about **1.8 GB** for English, +0.7 GB if you use Japanese). The window shows a status message while it downloads (this path is tested with unit tests and an installer dry run, not yet on a clean machine). After that it starts in a few seconds.

Requirements:

| | |
|---|---|
| OS | Linux x86_64 with PipeWire or PulseAudio |
| Desktop | A **Wayland** compositor with layer-shell: KDE Plasma, Hyprland, Sway, … (**not GNOME**) |
| GPU | NVIDIA with CUDA recommended (needs about 1.7 GB of VRAM). Without one it falls back to the CPU backend. |
| Tools | `curl` (first run) and `wl-clipboard` (for the Copy button) |

## Use

1. Start the app. A floating window appears.
2. Press **Start**, then join your call. Use headphones, or the mic will hear the meeting through your speakers.
3. Drag the window by its header; resize it by the corner. **Text** and **Glass** change the font size and transparency. Closing it (**Quit**, click twice) stops everything.

Start and stop without the mouse: bind this command to a global shortcut (KDE: System Settings › Keyboard › Shortcuts › Add Command):

```bash
/path/to/LiveMeetingTranscriber.AppImage toggle     # also: start | stop | status
```

**Settings** opens a web page with device pickers, the model/language choice, speaker renaming, search and export.

### Languages

| | Model | Notes |
|---|---|---|
| English | Nemotron EN (default) | Best accuracy of the streaming models tested |
| Japanese (+30 others) | Nemotron 3.5 | In Settings choose *Multilingual*, then *Japanese*. Or start with `--model multi --lang ja-JP`. |
| Indonesian | — | Not supported by these models |

## Measured on the development machine

CachyOS, KDE Plasma 6 (Wayland), RTX 3050 Laptop 4 GB. Single machine; your numbers will differ.

| | Result |
|---|---|
| Capture to text lag, streaming | about 0.2 s |
| Speech engine | about 1.0 GB VRAM (1.7 GB with speaker separation), 10–12% of one CPU core |
| Floating window | about 208 MB RAM, 0% idle CPU, about 18 MB VRAM |
| English accuracy, read speech (LibriSpeech, 8.7 min) | 4.35% WER |
| English accuracy, council meeting audio (8 min, vs YouTube captions) | 11.7% WER; Whisper large-v3-turbo scored 8.7% but is not streaming |
| Japanese (NHK news, 100 s) | readable; typical errors are homophone kanji (処方箋 → 処方戦). Numbers come out as kanji numerals. Romaji follows the *reading*, so homophone mistakes still romanise correctly. |

## Known limitations

- Tested on one machine. **It has not been run in a real Zoom/Teams/Meet call**; the mic channel was tested with a virtual microphone.
- Wayland layer-shell only for the floating window. There is no X11 or GNOME build of it (the web page works everywhere).
- Speaker separation tops out at 8 speakers and lags a little at turn changes.
- With speakers (not headphones) the mic re-hears the meeting. Duplicates are filtered by word overlap, which delays "You" lines by about 2.5 s.
- The CPU fallback and the first-run download path are covered by unit tests and an installer dry run, not by a full clean-machine run.
- Quit needs two clicks within 3 s, by design.

## Develop

```bash
uv sync --group dev
uv run pytest                          # 26 tests
uv run lmt --demo some.wav             # replay a file as the meeting (web page at http://127.0.0.1:8700)

cd overlay && cargo build --release    # the native window
uv run lmt --overlay                   # backend + native window

./packaging/build-appimage.sh          # dist/LiveMeetingTranscriber-<version>-x86_64.AppImage
```

How it fits together:

```
parec (mic)  ─┐                                   ┌─ lmt-overlay (Rust, iced + layer-shell) ─┐
              ├─> lmt (Python, aiohttp) ─ ws ─>   │                                           ├─ you
parec (spkrs) ┘      │  transcript, echo filter,  └─ web page (Settings, export) ────────────┘
                     │  romaji, pause rules
                     └─ nemo-speech serve (NeMo-Speech.cpp: Nemotron ASR + diarization, GGUF Q8)
```

- `src/lmt/`: capture, streaming client, transcript model, web server and page.
- `overlay/`: the native window. **Keep `overlay/Cargo.lock`**: it pins `winit-core 0.31.0-beta.2`; a fresh resolve picks beta.4 and a dependency stops compiling. The window uses the `wgpu` renderer because the CPU renderer cannot draw transparency on Wayland.
- `packaging/`: AppImage build (bundled Python 3.12, no PyTorch).
- `spike/`: benchmarks and manual test harnesses used during development (some are KDE/Wayland specific).

## Credits

[NeMo-Speech.cpp](https://github.com/NVIDIA/NeMo-Speech.cpp) and the NVIDIA Nemotron models (downloaded on first run, under their own licences), [iced](https://iced.rs) and [iced_layershell](https://github.com/waycrate/exwlshelleventloop), [cutlet](https://github.com/polm/cutlet) with unidic-lite for romaji, aiohttp.

No licence has been chosen for this repository yet.
