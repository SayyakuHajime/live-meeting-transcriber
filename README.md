<a id="top"></a>

<div align="center">
  <img src="packaging/icon.png" width="120" alt="Live Meeting Transcriber icon: a seated kitsune whose tail forms a bilingual caption bubble">
  <h1>Live Meeting Transcriber</h1>
  <p><strong>Local-first live captions with speaker labels, Japanese furigana, and phone companions — no bot ever joins your call.</strong></p>

  <p>
    <a href="https://github.com/SayyakuHajime/live-meeting-transcriber/actions/workflows/ci.yml"><img src="https://github.com/SayyakuHajime/live-meeting-transcriber/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
    <img src="https://img.shields.io/badge/Python-3.12-3776AB?logo=python&logoColor=white" alt="Python 3.12">
    <img src="https://img.shields.io/badge/Overlay-Rust%20%2B%20iced-000000?logo=rust&logoColor=white" alt="Rust Overlay">
    <img src="https://img.shields.io/badge/Android-Compose%20%C2%B7%201.91%20MB-3DDC84?logo=android&logoColor=black" alt="Android 1.91 MB">
    <img src="https://img.shields.io/badge/iOS-SwiftUI%20(I1)-000000?logo=apple&logoColor=white" alt="iOS SwiftUI">
  </p>

  <p>
    <a href="#preview">Preview</a> ·
    <a href="#install">Install</a> ·
    <a href="#use-from-your-phone">Phone Pairing</a> ·
    <a href="#languages">Languages</a> ·
    <a href="#architecture">Architecture</a> ·
    <a href="#develop">Develop</a> ·
    <a href="#roadmap">Roadmap</a>
  </p>
</div>

---

It listens directly to your speakers and microphone so it works with **Zoom, Google Meet, Microsoft Teams, Discord, or any browser tab**. Speech recognition runs **on your own hardware** — audio never leaves your devices unless you explicitly opt in to the bring-your-own-key cloud mode on mobile.

<a id="preview"></a>
## Preview

### Linux Wayland Floating Overlay

<div align="center">
  <img src="docs/window-english.png" width="420" alt="English captions in the floating Wayland window">
  <img src="docs/window-japanese.png" width="420" alt="Japanese captions with furigana and romaji">
</div>

### Android Companion (Galaxy S24 Ultra · Android 17 / One UI 9)

<div align="center">
  <img src="docs/android-home.png" width="240" alt="Android Home with Bilingual Voice Orb and language pills">
  &nbsp;&nbsp;
  <img src="docs/android-live.png" width="240" alt="Android Live view with mixed Indonesian and Japanese furigana captions">
  &nbsp;&nbsp;
  <img src="docs/android-detail.png" width="240" alt="Android Meeting detail with one-handed bottom export dock">
</div>

---

## Highlights

- **Floating Wayland overlay:** transparent, always-on-top Rust (`iced` + layer-shell) window with live timer, latency pill, Jump-to-live, calm Stop, and micro-window mode.
- **Mixed Indonesian · Japanese · English:** sentences split cleanly at pauses with **Indonesian in paper white**, **Japanese in soft rose with furigana + romaji**, and **English in sky blue**.
- **Speaker labels:** your mic is **You**; remote voices separate into **Speaker 1, 2, 3…** (up to 8 in streaming modes).
- **Encrypted phone link:** opt-in `--lan` serves **HTTPS/WSS with a self-signed ECDSA P-256 certificate** pinned by SHA-256 fingerprint via QR code or manual confirmation, with per-device hashed tokens and instant revoke.
- **Native Android surfaces:** Android 16/17 **promoted Live Updates** (`PROMOTED_ONGOING`), responsive **Jetpack Glance widgets** (`2×1`, `4×2`, `4×3+`), **Quick Settings tile**, one-handed bottom thumb docks, and a **1.91 MB R8-shrunk release APK**.
- **Phone-only mode:** switch Settings → **Transcription engine** to **On this phone** (offline Android recognizer, zero laptop) or optional **Cloud (your own key)** (Gemini Live / OpenAI Realtime with encrypted key storage and a mandatory per-session privacy warning).
- **Auto-saved sessions & export:** every meeting saves automatically and exports to **Markdown, plain text, SRT subtitles, or JSON**.

<p align="right"><a href="#top">↑ Back to top</a></p>

---

<a id="install"></a>
## Install

### 1. Linux Desktop (AppImage — fastest)

Download the latest `.AppImage` from the [Releases page](../../releases), then:

```bash
chmod +x LiveMeetingTranscriber-*.AppImage
./LiveMeetingTranscriber-*.AppImage --install-menu    # optional: add to application menu
./LiveMeetingTranscriber-*.AppImage                   # launch floating overlay + backend
```

> **First run** downloads the speech engine and models (~1.8 GB for English, +0.7 GB for Japanese). Subsequent launches start in seconds.

### 2. Linux Desktop (From source — required for `--lang mix` Whisper)

Requires Python 3.12 (`uv`), PipeWire/PulseAudio, `wl-clipboard`, and a Wayland compositor with layer-shell (KDE Plasma, Hyprland, Sway — not GNOME). NVIDIA GPU (~1.7 GB VRAM) recommended; CPU fallback included.

```bash
git clone https://github.com/SayyakuHajime/live-meeting-transcriber.git
cd live-meeting-transcriber

uv sync --group dev
uv sync --group mixed                 # adds faster-whisper for mixed ID / JA / EN

# Build the native Rust Wayland overlay (optional if you only use web/phone)
cd overlay && cargo build --release && cd ..

# Run in mixed Indonesian / Japanese / English mode
uv run --group mixed lmt --lang mix --overlay
```

Global shortcut tip (KDE: *System Settings → Keyboard → Shortcuts → Add Command*):

```bash
/path/to/LiveMeetingTranscriber.AppImage toggle       # also: start | stop | status
```

### 3. Android App (Kotlin + Jetpack Compose)

Requires JDK 17 and Android SDK (`ANDROID_HOME`).

```bash
cd android
./gradlew test assembleDebug          # debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease             # 1.91 MB R8-shrunk APK -> app/build/outputs/apk/release/

# Install on a USB-connected phone
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 4. iOS Companion (SwiftUI · Phase I1)

Built and CI-tested on GitHub Actions `macos-15` runners (see [ios/README.md](ios/README.md)). On a Mac with Xcode + [XcodeGen](https://github.com/yonaskolb/XcodeGen):

```bash
cd ios
swift test                            # LmtProtocol contract, reducer & TLS pin tests
xcodegen generate                     # generates LmtApp.xcodeproj
open LmtApp.xcodeproj
```

<p align="right"><a href="#top">↑ Back to top</a></p>

---

<a id="use-from-your-phone"></a>
## Use from your phone

### Wireless over Tailscale or LAN (Pinned TLS)

1. Install [Tailscale](https://tailscale.com/download) on both laptop and phone (recommended — bypasses dorm/campus Wi-Fi client isolation).
2. Start the backend with phone access enabled:
   ```bash
   uv run --group mixed lmt --lang mix --lan
   ```
   It prints `Phones: https://100.x.y.z:8700` and the certificate's SHA-256 fingerprint.
3. Generate a one-time pairing QR / 8-character code (valid 120 s):
   ```bash
   uv run lmt pair                     # or open Settings > Pair phone in the web UI
   ```
4. In **Live Transcriber** on your phone, tap **Pair with your computer** and scan the QR code (or type the address + code and confirm the fingerprint matches).

### Plugged in over USB (Zero Wi-Fi needed)

```bash
adb reverse tcp:8700 tcp:8700
```

Then pair to `127.0.0.1:8700` — the app labels the connection `USB` / `USB tunnel (local)`.

### Phone-only (No laptop running)

Open **Settings → Transcription engine** in the Android app:
- **On this phone:** uses Android's built-in offline recognizer (`Indonesian`, `Japanese`, `English`) via the phone's microphone. Audio never leaves the phone.
- **Cloud (your key):** optional direct phone-to-provider streaming (**Gemini Live** or **OpenAI Realtime**). Off by default, key stored encrypted in `AndroidKeyStore`, with a non-skippable privacy warning before every session.

<p align="right"><a href="#top">↑ Back to top</a></p>

---

<a id="languages"></a>
## Languages & Measured Performance

### Speech Modes

| Mode | Command / Setting | Engine | Notes |
|---|---|---|---|
| **English** (default) | `lmt` | Nemotron EN | Lowest latency (~0.2 s), best streaming English accuracy |
| **Japanese** (+30 langs) | `lmt --model multi --lang ja-JP` | Nemotron 3.5 | Streaming kanji/kana with furigana & romaji |
| **Mixed ID · JA · EN** | `uv run --group mixed lmt --lang mix` | Whisper large-v3-turbo | Skips loading Nemotron (~1.3 GB VRAM saved); colour-coded by language with furigana |

### Measured on the Development Machine

CachyOS, KDE Plasma 6 (Wayland), RTX 3050 Laptop 4 GB, Samsung Galaxy S24 Ultra (Android 17 / One UI 9):

| Metric | Measured Result |
|---|---|
| Streaming capture-to-text lag | ~0.2 s |
| Nemotron engine footprint | ~1.0 GB VRAM (~1.7 GB with diarization), 10–12% of 1 CPU core |
| Rust floating overlay | ~208 MB RAM, 0% idle CPU, ~18 MB VRAM |
| English WER (LibriSpeech 8.7 min / Council meeting 8 min) | 4.35% / 11.7% (Whisper turbo: 8.7%) |
| Android R8 release APK size | **1.91 MB** (down from 17 MB unminified) |
| Test suites | **227** Python · **6** Rust · **35+** Android (protocol, TLS, Glance widgets) |

<p align="right"><a href="#top">↑ Back to top</a></p>

---

<a id="architecture"></a>
## Architecture

```text
parec / WASAPI (mic)  ─┐                                       ┌─ lmt-overlay (Rust, iced + layer-shell)
                       ├─► lmt (Python, aiohttp, protocol v1) ─┼─ Web UI (Settings, search, furigana, export)
parec / WASAPI (sys)  ─┘     │  transcript, echo filter,       ├─ Android (Compose, Glance, Live Updates, pinned WSS)
                             │  furigana/romaji, session store └─ iOS (SwiftUI, ActivityKit, pinned WSS)
                             └─ NeMo-Speech.cpp (Nemotron) / faster-whisper (--lang mix)
```

| Folder | Role |
|---|---|
| [`src/lmt/`](src/lmt/) | Audio capture (PulseAudio/PipeWire + Windows WASAPI W1), ASR workers, transcript engine, TLS/pairing, aiohttp server & web UI |
| [`overlay/`](overlay/) | Native Linux Wayland floating window (Rust + `iced` + `wgpu`). Keep `overlay/Cargo.lock` pinned. |
| [`android/`](android/) | Native Kotlin + Jetpack Compose app (`core:protocol`, `core:session`, `app` with Glance widgets, QS tile, on-device & BYOK cloud engines) — see [android/README.md](android/README.md) |
| [`ios/`](ios/) | SwiftUI viewer (`LmtProtocol` Swift package + `LmtApp` + XcodeGen) — see [ios/README.md](ios/README.md) |
| [`design/`](design/) | Single-source `tokens.json` → Rust/Kotlin/Swift (`tools/gen_tokens.py`), icon artwork (`tools/gen_icons.py`), and [mobile-ui-learnings.md](design/mobile-ui-learnings.md) |
| [`protocol/`](protocol/) | v1 JSON Schema (`schema/v1.json`) and golden replay fixture (`fixtures/v1_replay.jsonl`) |
| [`docs/`](docs/) | [ROADMAP.md](docs/ROADMAP.md), [protocol.md](docs/protocol.md), [on-device-asr.md](docs/on-device-asr.md), [audit-2026-12.md](docs/audit-2026-12.md) |

<p align="right"><a href="#top">↑ Back to top</a></p>

---

<a id="develop"></a>
## Develop & Verify

```bash
# Python backend + generated asset checks
uv run pytest -q
uv run python tools/gen_tokens.py --check
uv run python tools/gen_icons.py --check

# Replay a WAV file locally without joining a call
uv run --group mixed lmt --lang mix --demo data/mix_test.wav

# Rust overlay tests & release build
(cd overlay && cargo test && cargo build --release)

# Android unit tests & APKs
(cd android && ./gradlew test assembleDebug assembleRelease)

# Linux AppImage
./packaging/build-appimage.sh
```

<p align="right"><a href="#top">↑ Back to top</a></p>

---

<a id="roadmap"></a>
## Roadmap & Known Limitations

Full phase-by-phase plan and decision records live in [docs/ROADMAP.md](docs/ROADMAP.md) and [docs/on-device-asr.md](docs/on-device-asr.md).

**Known limitations:**
- **Linux overlay:** Wayland layer-shell only (KDE Plasma, Hyprland, Sway — no X11 or GNOME; the web UI works everywhere). Quit requires two clicks within 3 s by design.
- **Mixed mode (`--lang mix`):** Whisper worker and CUDA libraries run from source (not bundled in the AppImage yet); remote voices are grouped as *Others* without speaker diarization.
- **Phone-only call capture (A0):** room/lecture mic works today; capturing another app's call audio (Zoom/Meet/Teams) on the same phone still needs the per-app Android audio-capture test (E1–E3 in [docs/on-device-asr.md](docs/on-device-asr.md)).
- **Windows & iOS hardware checks:** Windows WASAPI capture (`W1`) and iOS SwiftUI (`I1`) are implemented and CI-wired, pending physical Windows and iPhone runs.

## Credits

Built with [NeMo-Speech.cpp](https://github.com/NVIDIA/NeMo-Speech.cpp), [faster-whisper](https://github.com/SYSTRAN/faster-whisper), [iced](https://iced.rs), [cutlet](https://github.com/polm/cutlet), [aiohttp](https://docs.aiohttp.org/), [Jetpack Compose](https://developer.android.com/compose), and [Jetpack Glance](https://developer.android.com/develop/ui/compose/glance). Open-source bundled fonts: Fraunces, DM Sans, and JetBrains Mono (SIL OFL, see [android/NOTICE-fonts.md](android/NOTICE-fonts.md)).

No licence has been chosen for this repository yet.

<p align="right"><a href="#top">↑ Back to top</a></p>
