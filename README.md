<p align="center">
  <img src="packaging/icon.png" width="128" alt="Live Meeting Transcriber icon: a seated fox whose tail forms a caption bubble, over two ink strokes">
</p>

<h1 align="center">Live Meeting Transcriber</h1>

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

## Use from your phone

The phone app shows the captions; **your computer still does the listening and the recognition** (the phone has no speech engine yet). Both devices must be able to reach each other.

1. Install [Tailscale](https://tailscale.com/download) on the computer and the phone and sign in to the same account. This is the recommended path: it works across any Wi-Fi, including dorm and campus networks that block devices from seeing each other.
2. Start the app with phones allowed: `lmt --lan` (AppImage: `./LiveMeetingTranscriber-*.AppImage --lan`). It prints `Phones: https://100.x.y.z:8700` and the certificate fingerprint. The link is HTTPS with a self-signed certificate created on first use (in the data folder); the phone pins its fingerprint. Without Tailscale it falls back to every network interface; `--bind ADDR` picks one address. `--no-tls` serves plain HTTP and is unsafe on shared networks.
3. Show a pairing code: **Settings > Pair phone** (QR code and code), or run `lmt pair` (AppImage: `./LiveMeetingTranscriber-*.AppImage pair`). A code works once and expires after 2 minutes.
4. In the phone app choose **Pair with your computer**, scan the QR code (it carries the fingerprint), or type the address and code and confirm that the fingerprint the phone shows matches the one on your computer. The phone keeps its own token; **Settings > Pair phone** lists paired phones and can revoke one (its open connection is closed at once). **If the computer's addresses or hostname change, or the certificate nears its end (825 days), it makes a new certificate with a new fingerprint; phones then refuse to connect and must be paired again.**

Caveats:
- **TLS with certificate pinning is on by default** when running `lmt --lan` (self-signed ECDSA P-256 certificate; the phone pins its SHA-256 fingerprint from the QR code or after manual confirmation). `--no-tls` opts out to plain HTTP and is unsafe on shared Wi-Fi.
- Programs on the computer itself (the floating window, the Settings page, `lmt toggle`) never need a token. Everything else does, including requests through a reverse proxy.
- Both debug and release Android APKs build cleanly; release builds require pinned HTTPS/WSS (`lmt --lan`).
- Developing the Android app? `lmt --dev-emulator` additionally accepts the emulator's `10.0.2.2` address; leave it off otherwise.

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
- Phones: the Android viewer, pinned TLS pairing, home-screen Glance widgets, and Quick Settings tile are built and tested on the emulator (see *Use from your phone*); mDNS discovery (type the address, update IP in Settings, or scan the QR), real-device pairing on the phone, and on-device speech recognition are still ahead.

## Roadmap

Ideas, not promises. The order is roughly what would come first.

**Near term**
- Ship mixed mode in the AppImage (bundle or download Whisper and its CUDA libraries on first use).
- Skip loading the Nemotron engine in mixed mode (about 1.3 GB VRAM it does not use).
- Speaker labels in mixed mode (speaker embeddings on the VAD segments).
- Measure Indonesian/Japanese accuracy on a recorded meeting, and tune the language switching with it.
- Furigana and language colours in the Settings page and the exports.

**Windows, Android, iOS and the desktop redesign**

The full plan, with phases, dependencies, platform limits and the decisions taken (Android stack, order, pairing design), is in [docs/ROADMAP.md](docs/ROADMAP.md). The backend protocol is documented in [docs/protocol.md](docs/protocol.md) and the latest audit in [docs/audit-2026-12.md](docs/audit-2026-12.md). In short:
- A shared groundwork phase comes first: a written protocol, pairing and auth for phones, a throttled "ambient" stream for system surfaces, and shared design tokens.
- Android and iOS start with a **captions viewer** that connects to the desktop backend, then add system surfaces (Android Live Updates, Pop-up View, widget and tile; iOS Dynamic Island, Live Activity, PiP captions, widgets and Control Center). On-device recognition comes last.
- Each platform begins with a short spike on a real device, because Android apps can opt out of audio capture and iOS cannot capture another app's call audio at all.
- Windows needs WASAPI loopback, a non-layer-shell window and a check that the speech engines run there.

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
