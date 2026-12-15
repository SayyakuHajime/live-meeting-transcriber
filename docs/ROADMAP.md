# Roadmap: Desktop, Windows, Android, iOS

Status: plan only. Nothing on this page is built yet except where it says **done**.
Dates are not promised; phases are ordered by what unblocks the next one.

## 0. What exists today (done)

- Linux backend (Python, aiohttp) with a WebSocket at `/ws` that streams `state`, `partial`, `final`, `levels`, `speakers`, `warn`, `error`.
- Each `final` segment carries `speaker`, `text`, `lang` (`id`/`ja`/`en` in mixed mode), `romaji` and `ruby` (furigana pieces).
- Native Linux overlay (Rust, iced, Wayland layer-shell) and a web page for settings and export.
- Mixed Indonesian/Japanese/English mode on Whisper large-v3-turbo (GPU), English and Japanese streaming on Nemotron.

## 1. Shared groundwork (blocks every platform)

| # | Item | Why | Done when |
|---|---|---|---|
| 1.1 | **Protocol document** `docs/protocol.md`: every message, field, type, and a version number sent in `state` | Three new clients will be written against it; today it only exists in the code | **Done** (`docs/protocol.md`, `state.protocol = 1`). The recorded replay (`protocol/fixtures/v1_replay.jsonl`) is checked against the JSON Schema (`tests/test_protocol_contract.py`) and replayed through the Rust overlay's message handler (`cargo test` in `overlay/`, 4 tests) |
| 1.2 | **Pairing and auth** | The socket was unauthenticated and bound to 127.0.0.1. A phone could not connect safely | **Done for v1** (`src/lmt/pairing.py`, `security.guard`, `tests/test_pairing.py`, `docs/protocol.md` "Authentication"): opt-in `--lan` (Tailscale address if present, else all interfaces, with a warning), loopback needs nothing, remote clients need a per-device bearer token (SHA-256 stored), one-time 40-bit code (120 s, 5 tries, rate-limited), `lmt pair`, a "Pair phone" section with QR in Settings, device list with Revoke that closes sockets. **TLS done** (`src/lmt/tls.py`, `tests/test_tls.py`): `--lan` serves HTTPS/WSS with a self-signed ECDSA P-256 certificate the phone pins by SHA-256 fingerprint (in the QR, `/api/pair/new`, `/api/ping`, `lmt pair`); loopback stays plain HTTP; `--no-tls` is the unsafe opt-out. **Not covered:** mDNS discovery, HTTPS for the loopback web page |
| 1.3 | **Ambient stream**: a second, throttled message (`ambient`: start time, latency, last finished sentence, speaker, recording flag) sent on each final or every 2–3 s | Android Live Updates and iOS Live Activities have refresh budgets (the iOS payload cap is 4 KB). They must not be driven by the per-token stream | **Done** (`src/lmt/ambient.py`, 5 tests). Measured in a 60 s mixed-mode run: 16 ambient messages (105–260 bytes, never closer than 2.0 s) against 299 `levels`, 35 `partial`, 15 `final`. The client runs its own timer from `started_at`, so no counter is sent |
| 1.4 | **Design tokens** in one JSON file (colours, type scale, radii, spacing) with generators for Rust, Compose and SwiftUI | Keeps the three apps visually consistent without copying hex values around | **Done (Rust + Kotlin + Swift)**: `design/tokens.json` → `tools/gen_tokens.py` → `overlay/src/tokens.rs`, `android/.../Tokens.kt`, `ios/LmtApp/Tokens.swift`; CI fails if any generated file is stale |
| 1.5 | **Session store API**: list/get/export past sessions over HTTP | The widgets and "recent meeting" previews need it | **Done** (`src/lmt/sessions.py`, `/api/sessions`, 6 tests incl. path-traversal and crash-truncated files); checked against the 13 real sessions on disk |

## 2. Shared UX spec (all platforms)

Taken from the redesign brief. Behaviour is identical everywhere; only the surface changes.

- Finalized text off-white `#F3F4F6`, line-height 1.5, no saturated blue for body text. Interim text muted `#9CA3AF` with a blinking caret.
- Speaker header: 8 px dot + 12 px medium label. Group consecutive turns by the same speaker. `Others` `#60A5FA`, `You` `#34D399`.
- Language colours (mixed mode) stay, but desaturated enough to read as body text (see decision D3).
- Auto-scroll to live. If the reader scrolls up, pause and show a **Jump to live ↓** pill; tapping it resumes.
- Calm Stop: dark-crimson tinted pill, never a bright solid red.
- Live and ambient surfaces are driven from different streams (real-time vs the throttled `ambient` stream in 1.3).

## 3. Desktop redesign (Linux first, Windows reuses it)

**Status: done on Linux** (`overlay/src/main.rs`), verified by screenshots at 520×300 and at the 300×210 micro size.

| # | Item | Status and notes |
|---|---|---|
| 3.1 | Header: pulsing record dot, `Live MM:SS`, latency pill, centre drag pill; right side `Aa`, opacity, close | Done. `Aa` and opacity open small slider popovers. The close button keeps the two-click guard ("Quit?") so a stray click cannot end a meeting. No pin button: a layer-shell overlay is already always on top |
| 3.2 | Transcript: 15 px default, line-height 1.5, top fade, 4 px hover-only scrollbar, **Jump to live** | Done. The fade is a gradient cover, because iced has no mask. Scrolling up freezes the visible transcript (a copy), so new lines do not move the view; the pill shows how many lines arrived meanwhile |
| 3.3 | Footer: calm Stop pill with a square icon; ghost `Copy` ("Copied" for 2 s) and `Settings`; `Quit` removed | Done |
| 3.4 | Icons as inline SVG, not Unicode glyphs | Done. Needs iced's `svg` feature, which had to be built once online (resvg crates) |
| 3.5 | Frosted-glass surface | **Not done, not possible as specified.** A layer-shell surface cannot ask KDE or Hyprland for backdrop blur through iced. The window uses a dark slate (`rgba(16,18,24)`) at the user's opacity setting plus the hairline border, and no drop shadow (the layer surface ends at the window edge, so a shadow paints dark square corners). Real blur is a later experiment (KWin blur protocol) |
| 3.6 | Micro-window mode (`width < 360` or `height < 260`) | Done: one header row, icon-only footer buttons, no Romaji/latency pill |
| 3.7 | Same screen on the web Settings page | **Done** (`src/lmt/ui/app.js`, `app.css`, `tests/test_web_ui.py`): `<ruby>` furigana and soft language colours (`id` paper, `ja` rose, `en` sky) rendered in the web transcript |

Known limits: the window opens on the monitor that has the pointer or focus when it starts, and its saved margin is relative to that monitor; the Settings popovers close only by clicking their button again.

## 4. Windows

| Phase | Work | Risk |
|---|---|---|
| W1 | Capture: WASAPI loopback and default mic (replace `parec`). A small Rust or Python module behind the same `audio.py` interface | **Implemented (`src/lmt/audio_windows.py`, `tests/test_audio_windows.py`)** with `sys.platform == "win32"` dispatch in `audio.py` and mocked WASAPI tests; real Windows hardware run pending |
| W2 | Window: iced + winit always-on-top transparent window instead of layer-shell. Reuse the same view code (section 3) | Medium. Click-through and per-pixel transparency need testing on Windows 10 and 11 |
| W3 | Engine: check that NeMo-Speech.cpp and faster-whisper/CTranslate2 run on Windows (CUDA or CPU) | **Unknown.** Needs a spike before committing to W4 |
| W4 | Installer (MSIX or Inno Setup), first-run model download, code signing | Signing costs money; unsigned builds trigger SmartScreen warnings |

## 5. Android

### 5.1 What Android allows

- Recording another app's audio (Zoom, Meet) uses **AudioPlaybackCapture**: Android 10+, a MediaProjection consent dialog, and a foreground service of type `mediaProjection`. An app can opt out (`allowAudioPlaybackCapture=false`), and some calling apps do. Whether Zoom, Meet and Teams allow it must be **tested on a real phone first**. The microphone (with the phone on speaker) is the fallback.
- Live Updates (Android 16) are promoted ongoing notifications. **Checked against developer.android.com (page dated 2026-12-03):** they need the `POST_PROMOTED_NOTIFICATIONS` permission, `setRequestPromotedOngoing(true)`, an ongoing notification in Standard, `BigTextStyle`, `CallStyle`, `ProgressStyle` or `MetricStyle`, and no custom content view (`RemoteViews`); the status chip can show a chronometer. Google also says they are for ongoing, user-initiated, time-sensitive activities such as navigation and calls, and not for quick access to features (that is for widgets and tiles). A caption session the user starts and ends fits, but promotion is still the platform's decision; test on the emulator before relying on it.

### 5.2 Phases

| Phase | Deliverable | Depends on |
|---|---|---|
| A0 | **Spike (about 1 hour of the owner's time, then a day to write up):** which meeting apps can the phone hear on the same phone? Procedure E1–E5 in [docs/on-device-asr.md](on-device-asr.md#7-experiments-for-the-owners-phone-about-an-hour) (`dumpsys audio` for playback usage, a mic-silencing test, the accessibility-service exception). Research so far: call audio (`USAGE_VOICE_COMMUNICATION`) is not capturable by ordinary apps and the mic is silenced while a call app holds it; unverified per app. Needs a real phone | none |
| A1 | **Viewer app** over the LAN: connects to the desktop backend over pinned HTTPS/WSS, shows live captions in the sun-stage / editorial layout, speaker labels, furigana & romaji, saved meetings reader & export, Settings with address update. No speech code on the phone. **Done** (verified on API 35 emulator + release build) | 1.1, 1.2, 1.4 |
| A2 | **Surfaces:** micro-window layout for Samsung One UI Pop-up View and freeform (`resizeableActivity=true`, adaptive rail/bar); Android 16 Live Update API wired (`setRequestPromotedOngoing`, unverified on API 36 emulator); responsive Jetpack Glance widget (2×1, 4×2, 4×3+ with Start/Stop, live captions and last meeting preview, 5 unit tests); Quick Settings tile (`CaptionTileService`). **Built & emulator/unit-tested; real-device One UI check pending** | A1, 1.3, 1.5 |
| A3 | **On-device ASR** (no desktop needed). Research and a laptop proxy benchmark are in [docs/on-device-asr.md](on-device-asr.md) (2026-12-15): Whisper small is the only candidate good in Indonesian + Japanese + English; base is the realistic live choice; Nemotron streaming is not real-time even on a laptop CPU (RTF 1.5). Phases: **A3a Done** (`OnDeviceCaptionSource` — mic + Android built-in offline `SpeechRecognizer` behind `CaptionSource`, ID/JA/EN selector in Settings), **A3b** Whisper base draft + small refine via sherpa-onnx (3–5 weeks, needs phone benchmark), **A3c** furigana, language detection, speakers | A0, accuracy bar agreed |
| A3d | **Optional cloud engine, bring-your-own key** (decided 2026-12-15): **Implemented** (`CloudCaptionSource`, `CloudProtocol`, `EnginePrefs`, `EngineConfigTest`) — Gemini Live (`gemini-3.5-transcribe-live`) & OpenAI Realtime (`gpt-live-transcribe`) behind `CaptionSource`, off by default, encrypted AndroidKeyStore API keys, direct phone-to-provider WebSocket, mandatory non-skippable per-session privacy dialog. Live provider smoke test requires user's own API key | A3a, A0 |
| A4 | Play Store: foreground-service and MediaProjection policy declarations, privacy policy (audio never leaves the device), Data safety form | A1–A3 |

## 6. iOS

### 6.1 What iOS allows

- **iOS cannot capture another app's audio during a call.** The options are the microphone, or a ReplayKit broadcast extension that receives app audio only while the user starts a screen broadcast. The extension has a small memory limit (around 50 MB), so it cannot run Whisper; it would have to forward audio to the main app or to the desktop. Expect the microphone path to be the default and meeting-audio capture to be limited. A spike must confirm this on a device.
- Picture-in-Picture for captions renders text into an `AVSampleBufferDisplayLayer` through `AVPictureInPictureController`. PiP normally expects video and an audio session; whether App Review accepts a captions-only PiP is **uncertain** and needs a TestFlight check.
- Live Activities (ActivityKit): payload under 4 KB, updates throttled, and the system ends an activity after 8 hours of activity (plus a few hours on the lock screen); the app must handle that end cleanly.
- iOS 26 Liquid Glass (`glassEffect`, `GlassEffectContainer`, `.buttonStyle(.glassProminent)`) belongs on floating controls only. Transcript text stays on solid dark surfaces. Check the exact API names against the iOS 26 SDK when starting.

### 6.2 Phases

| Phase | Deliverable | Depends on |
|---|---|---|
| I0 | **Spike (2–3 days):** microphone capture plus a ReplayKit broadcast extension on a real device with Zoom or FaceTime. Confirm what audio is reachable. Test a PiP caption layer | none |
| I1 | **Viewer app** (SwiftUI) over the LAN: **Implemented (`ios/`)** — `LmtProtocol` Swift package (v1 DTOs, reducer, `PairLink`, `PinnedTls` SHA-256 pinning, `CaptionClient`, `LmtProtocolTests` replaying `v1_replay.jsonl`) + SwiftUI app (`VoiceOrbView`, `HomeView`, `LiveView` with furigana/romaji & bottom thumb dock, `MeetingsView`, `MeetingDetailView`, `PairView`, `SettingsView`, `LiveActivityAttributes`, XcodeGen `project.yml`) + GitHub Actions `macos-15` CI job | 1.1, 1.2, 1.4 |
| I2 | **System surfaces:** Dynamic Island and Lock Screen Live Activity (compact dot + timer, expanded with the last two caption lines and Stop/Open App Intents), PiP caption window (3–4 auto-advancing lines), WidgetKit medium widget with a Start App Intent, Control Center / Lock Screen / Action Button control | I1, 1.3, 1.5 |
| I3 | **On-device ASR:** whisper.cpp with Core ML encoder, or WhisperKit. Benchmark first, as for Android | I0 |
| I4 | App Store: microphone and background-audio justification, review notes for PiP, privacy labels | I1–I3 |

## 7. Decisions

### D1 Android stack: decided, native Kotlin + Jetpack Compose

Decided after a two-round discussion with Gemini 4 Neon (High); platform facts below were checked against developer.android.com (pages dated 2026-12-03/04) where marked.

- **Why not Flutter, even though the owner knows it:** the value is in the system surfaces (Live Update, Glance widget, Quick Settings tile, Pop-up View, later Live Activity, WidgetKit, PiP), and none of them can be built in Flutter. The streaming socket and session state would have to live in Kotlin for those surfaces to work without Dart running, leaving Flutter to draw two screens. Flutter also cannot use SwiftUI Liquid Glass on iOS. The modular component habit carries over to Compose and SwiftUI.
- **Rejected:** Compose Multiplatform (renders with Skia, so no real Liquid Glass; no iOS build on Linux), KMP `iosMain` (cannot be compiled here), React Native, Tauri/Slint/MAUI, Rust core via UniFFI (the overlay has about 150 lines of non-UI logic, and the server already computes furigana and romaji), PWA beyond a two-hour throwaway.
- **Furigana:** `partial` messages are plain text; `ruby` and `romaji` arrive only on immutable `final` segments, so a custom Compose `RubyCaptionText` is practical. Timebox it to one day; fall back to a WebView transcript only if kinsoku line breaking still looks wrong or p95 frame time is above 16 ms under a 10 Hz partial test.
- **Module layout** (`android/`): `app`; `core:protocol` (DTOs, WebSocket client, no `android.*`); `core:session` (transcript, partial/final merge, auto-scroll state); `core:designsystem` (theme from `design/tokens.json`, `RubyCaptionText`, Jump-to-live pill, Stop pill, toolbar); `feature:viewer`, `feature:settings`; `surface:service`, `surface:liveupdate`, `surface:widget`, `surface:qstile`; `engine:asr-local` (phase 3). Every screen and surface talks to one `SessionRepository`/`CaptionStreamSource` interface, so on-device ASR (phase 3) can replace the LAN socket without touching the UI. Libraries: OkHttp or Ktor for the socket, kotlinx.serialization (`ignoreUnknownKeys`), DataStore, manual DI first.
- **Foreground service:** a service is needed in practice to keep the LAN socket alive while the user is in Zoom, though Live Updates themselves do not require one. `dataSync` has a 6 h per 24 h timeout on Android 15+; `connectedDevice` does not fit a Wi-Fi socket; `mediaPlayback` is for real playback only; `microphone` and `mediaProjection` belong to phase 3. Plan: `specialUse` with a clear justification for the viewer (verify Play review friction; fall back to `dataSync` or ship to Play only with phase 3).
- **Local network permission (checked in the Android docs):** apps targeting Android 17 (API 37) need the `ACCESS_LOCAL_NETWORK` runtime permission for any outgoing TCP connection to a local address and for `NsdManager`; the system service picker avoids the permission for discovery. Plan: build the viewer with `targetSdk 36` first, then test the permission flow on the `android-37.0` emulator before raising it.
- **Live Update shape (checked):** show the promoted ongoing notification only while recording (`BigTextStyle`, chronometer, Stop and Open actions, `setRequestPromotedOngoing(true)`), never as a launcher; the widget and tile are the launchers.
- **Contract tests:** one hand-written JSON Schema (`protocol/schema/v1.json`) and one golden replay (`protocol/fixtures/v1_replay.jsonl`, every message type plus an unknown type, an unknown field and a legacy segment). Python checks it with `jsonschema`, the overlay and the Kotlin client deserialize it and must ignore unknown fields. No codegen.
- **Spike result so far (see `android/README.md`):** items (2) and (4) done on an API 35 emulator against the real backend, and the foreground service with an ongoing notification (timer, last sentence, working Stop action) too. Item (1), promotion to a Live Update, is **not** verified: the `android-36.1` emulator image crashes on this laptop. Furigana worked with the simple column layout. Not yet measured: the 10 Hz partial stress test and the 240×320 window.
- **Spike plan (original, about 2 days, all on the laptop emulators):** (1) a foreground service posting a promoted Live Update on `android-36.1` and `37.0`, with `canPostPromotedNotifications()` and `hasPromotedCharacteristics()` both true; (2) M3 Expressive screen plus `RubyCaptionText` under a 10 Hz partial stress test; (3) freeform window down to 240×320 dp, a Glance 4×2 widget and a QS tile on the same state; (4) the real backend over `10.0.2.2`.
- **Numbers not to rely on:** APK sizes, RAM overhead and "1–2 weeks to learn Compose" in the discussion are estimates, not measurements. Measure on the spike APK.

### D2 Phones need a desktop first

Viewer only (A1/I1), then on-device recognition later (A3/I3). Revised 2026-12-15: the owner wants phone-only use, so A3 is now scheduled right after the viewer and the audio-source spike; see [docs/on-device-asr.md](on-device-asr.md). The viewer stays as the high-quality mode when a laptop is available.

### D6 Cloud transcription is optional, never default

Decided 2026-12-15 after the owner pointed out that ChatGPT and Gemini transcribe well and this app is the nicer front end. Allowed as a third engine (A3d) with the owner's own API key, an explicit per-session privacy warning and no relay. Not allowed: reusing consumer ChatGPT/Google logins, proxying audio through our servers, or enabling it by default. Cost and free-tier reliability are shown in Settings.

### D3 Language colours

Keep id off-white, ja rose, en sky, softened (done in the overlay).

### D4 Order (changed)

Android A0/A1/A2 → Windows W3 spike (do NeMo-Speech.cpp and CTranslate2 run there?) → Windows W1/W2/W4 → iOS I0/I1/I2 once a Mac and an iPhone are available. Reason: iOS is blocked until then, while the Windows overlay reuses the Rust code that already exists.

### D5 Pairing and transport design (for item 1.2, when a real phone is used)

- Opt-in `--lan` mode; default stays `127.0.0.1`.
- **Done:** TLS with a self-signed ECDSA P-256 certificate created on first `--lan` run (regenerated on expiry or a new address; the fingerprint then changes and phones re-pair). The phone pins the SHA-256 of the certificate, not the IP, so a new DHCP address does not need re-pairing.
- Pairing: "Pair phone" on the desktop shows a QR code with host, port, certificate fingerprint and a 128-bit one-time code (valid 2 minutes, single use, 5 tries). The phone posts the code and its name to `/api/pair` and receives a 256-bit per-device token; the server stores only its hash. Every later request and the `/ws` handshake send `Authorization: Bearer`, never a query string.
- Token storage on Android: an `AndroidKeyStore` AES-GCM key encrypting the token inside DataStore (`EncryptedSharedPreferences` is deprecated; verify before relying on that).
- Revocation: a list of paired devices on the desktop with a Revoke button that closes that device's socket.
- Discovery after an IP change: mDNS (`_lmt._tcp`, TXT `id=<server id>`) with a manual "update IP" fallback.
- **Biggest risk: Wi-Fi client isolation** on dorm and campus networks blocks phone-to-laptop traffic and mDNS. Test with `ping`/`nc` before writing any app code. Escape hatches: Tailscale/WireGuard, the laptop's hotspot, or `adb reverse tcp:8700 tcp:8700` over USB.
- Cleartext stays off in release builds; a debug-only network security config may still allow `10.0.2.2` (the emulator reaches loopback HTTP). mDNS is still deferred.

## 8. Not planned

- Running the large Whisper model on phones.
- Cloud transcription as a default or as a service we run. Audio stays on the user's devices unless the owner switches on the optional bring-your-own-key engine (A3d); we operate no server and never proxy audio. Using ChatGPT or Google subscriptions' logins as an API is also out: only official API keys.
- Capturing meeting audio on iOS beyond what Apple exposes.
