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
| 1.1 | **Protocol document** `docs/protocol.md`: every message, field, type, and a version number sent in `state` | Three new clients will be written against it; today it only exists in the code | **Done** (`docs/protocol.md`, `state.protocol = 1`). Still open: a test that replays a recorded session against the document |
| 1.2 | **Pairing and auth** (can wait: the Android emulator reaches the backend at `10.0.2.2`, so the viewer can be built first; needed once a real phone connects over Wi-Fi). Already done on localhost: Host/Origin guard and private files (see `docs/protocol.md`) for non-local clients: opt-in LAN bind, one-time pairing code, per-device token, TLS or a documented "trusted LAN only" warning | The socket is unauthenticated and bound to 127.0.0.1. A phone cannot connect safely today | A phone with the code connects, one without it is refused |
| 1.3 | **Ambient stream**: a second, throttled message (`ambient`: start time, latency, last finished sentence, speaker, recording flag) sent on each final or every 2–3 s | Android Live Updates and iOS Live Activities have refresh budgets (the iOS payload cap is 4 KB). They must not be driven by the per-token stream | **Done** (`src/lmt/ambient.py`, 5 tests). Measured in a 60 s mixed-mode run: 16 ambient messages (105–260 bytes, never closer than 2.0 s) against 299 `levels`, 35 `partial`, 15 `final`. The client runs its own timer from `started_at`, so no counter is sent |
| 1.4 | **Design tokens** in one JSON file (colours, type scale, radii, spacing) with generators for Rust, Compose and SwiftUI | Keeps the three apps visually consistent without copying hex values around | **Done for Rust**: `design/tokens.json` → `tools/gen_tokens.py` → `overlay/src/tokens.rs`; the overlay uses it and a test fails if the generated file is stale. Kotlin and Swift generators come with the Android and iOS projects (they cannot be compiled here yet) |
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
| 3.7 | Same screen on the web Settings page | Not done; optional |

Known limits: the window opens on the monitor that has the pointer or focus when it starts, and its saved margin is relative to that monitor; the Settings popovers close only by clicking their button again.

## 4. Windows

| Phase | Work | Risk |
|---|---|---|
| W1 | Capture: WASAPI loopback and default mic (replace `parec`). A small Rust or Python module behind the same `audio.py` interface | Low. Loopback is a standard API |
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
| A0 | **Spike (2–3 days):** capture Zoom, Meet, Teams audio with AudioPlaybackCapture on a real device. Record which apps allow it. Decide A2 from the result | none |
| A1 | **Viewer app** over the LAN: connects to the desktop backend, shows live captions in the M3 Expressive layout (sheet, speaker cards, status header with latency chip, `HorizontalFloatingToolbar` with Copy / Aa / Settings, tonal Stop). No speech code on the phone | 1.1, 1.2, 1.4 |
| A2 | **Surfaces:** micro-window layout for Samsung One UI Pop-up View and freeform (`resizeableActivity=true`, breakpoint `width < 320dp` or `height < 360dp`, hide the in-app opacity control in multi-window); Android 16 Live Update with chronometer and Stop/Open actions; Glance 4×2 widget as a "Start Live" launcher with the last meeting preview (no live streaming into the widget); Quick Settings tile | A1, 1.3, 1.5 |
| A3 | **On-device ASR** (no desktop needed): whisper.cpp or sherpa-onnx with a small multilingual model. Needs a benchmark first: Indonesian + Japanese accuracy and real-time factor on a mid-range phone. large-v3-turbo is probably too heavy; `small` or distilled variants are the candidates | A0, accuracy bar agreed |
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
| I1 | **Viewer app** (SwiftUI) over the LAN: solid dark transcript, Liquid Glass status capsule, resizable sheet with `medium`/`large` detents, glass Stop capsule, shared glass toolbar (Copy / Aa / Settings), **Jump to live** capsule, scroll-edge fade | 1.1, 1.2, 1.4 |
| I2 | **System surfaces:** Dynamic Island and Lock Screen Live Activity (compact dot + timer, expanded with the last two caption lines and Stop/Open App Intents), PiP caption window (3–4 auto-advancing lines), WidgetKit medium widget with a Start App Intent, Control Center / Lock Screen / Action Button control | I1, 1.3, 1.5 |
| I3 | **On-device ASR:** whisper.cpp with Core ML encoder, or WhisperKit. Benchmark first, as for Android | I0 |
| I4 | App Store: microphone and background-audio justification, review notes for PiP, privacy labels | I1–I3 |

## 7. Decisions needed

| # | Question | Options | My recommendation |
|---|---|---|---|
| D1 | Mobile stack | (a) Native Jetpack Compose + SwiftUI. (b) Flutter for the in-app screens and native code for the system surfaces | (a) for A2/I2: Live Updates, `HorizontalFloatingToolbar`, Liquid Glass, Live Activities, PiP and widgets have no Flutter equivalent, so (b) still needs native code for all of them. Choose (b) only if one codebase for the transcript screen matters more than spec fidelity |
| D2 | Do phones need to work without a desktop? | Viewer only (A1/I1) first, on-device ASR later (A3/I3) | Viewer first. It is small and uses the engine that already works |
| D3 | Language colours vs "no saturated blue" | Keep id white / ja rose / en sky but desaturated, or drop colours and show a small language tag | Keep desaturated colours; you asked for them earlier. Revisit after a real meeting |
| D4 | Order | Desktop redesign → Android → iOS → Windows, or Windows earlier | Desktop → Android A0/A1 → iOS I0/I1 → Windows W3 spike. Spikes first: A0, I0 and W3 each decide whether later phases are possible |

## 8. Not planned

- Running the large Whisper model on phones.
- Cloud transcription. Audio stays on the user's devices.
- Capturing meeting audio on iOS beyond what Apple exposes.
