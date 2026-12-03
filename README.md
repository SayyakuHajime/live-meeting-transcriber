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
| Indonesian + Japanese + English, mixed | Whisper large-v3-turbo | Start with `--lang mix` (needs `uv sync --group mixed`, runs from source for now). Sentences are cut at pauses and each stretch is read in its own language: Indonesian white, Japanese red with furigana and romaji, English blue. **No Speaker 1, 2, 3 in this mode**: other voices are labelled *Others*. Captions arrive in chunks about 1.5 s apart, not word by word. |
| Indonesian only | Whisper (`--lang mix`) | The Nemotron models do not support Indonesian |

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

- Tested on one machine. It has been used in one real Zoom class (Indonesian + Japanese) but **its accuracy in real calls has not been measured**; the mic channel was tested with a virtual microphone.
- Mixed mode (`--lang mix`): a phrase of Japanese said inside an Indonesian sentence with no pause around it can still come out as romaji; the Whisper worker and CUDA 12 libraries are not in the AppImage yet; furigana and language colours are in the floating window only, not in the Settings page.
- Wayland layer-shell only for the floating window. There is no X11 or GNOME build of it (the web page works everywhere).
- Speaker separation tops out at 8 speakers and lags a little at turn changes.
- With speakers (not headphones) the mic re-hears the meeting. Duplicates are filtered by word overlap, which delays "You" lines by about 2.5 s.
- The CPU fallback and the first-run download path are covered by unit tests and an installer dry run, not by a full clean-machine run.
- Quit needs two clicks within 3 s, by design.

## Roadmap

Ideas, not promises. The order is roughly what would come first.

**Near term**
- Ship mixed mode in the AppImage (bundle or download Whisper and its CUDA libraries on first use).
- Skip loading the Nemotron engine in mixed mode (about 1.3 GB VRAM it does not use).
- Speaker labels in mixed mode (speaker embeddings on the VAD segments).
- Measure Indonesian/Japanese accuracy on a recorded meeting, and tune the language switching with it.
- Furigana and language colours in the Settings page and the exports.

**Windows**
- Audio capture: WASAPI loopback (speakers) and the default microphone, replacing `parec`.
- Floating window: the Linux window uses Wayland layer-shell, which Windows does not have. It needs a separate always-on-top transparent window (iced on winit can do this).
- Engine: check which NeMo-Speech.cpp and Whisper builds run on Windows (CUDA or CPU) and package them with an installer.

**Android**
- First step, small: a captions viewer that connects to the desktop backend over the local network. The backend already streams captions over a WebSocket, so this needs no new speech code.
- Later: on-device recognition with a small model. Android only lets an app record other apps' audio through *AudioPlaybackCapture*, and apps (including some calling apps) can opt out, so meeting audio may not be capturable; the microphone is the fallback. This needs a real test with Zoom before promising anything.

## Develop

```bash
uv sync --group dev
uv sync --group mixed                 # optional: Whisper for --lang mix
uv run pytest                          # 31 tests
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
