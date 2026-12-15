# Android app

Kotlin + Jetpack Compose viewer for the Live Meeting Transcriber backend. Decision record: `docs/ROADMAP.md` D1.

| Module | What it is | Tests |
|---|---|---|
| `core:protocol` | Message types, tolerant parser, commands (pure Kotlin, no Android) | parses the recorded `protocol/fixtures/v1_replay.jsonl` |
| `core:session` | Pure reducer (`SessionState`), paragraph grouping, furigana runs, OkHttp socket client with backoff, bearer token, and SHA-256 TLS certificate pinning (`PinnedTls`, `CertMismatch` fail-closed), HTTP `Api` (pair, ping, sessions, export, start/stop), `HomeStatus` | reducer, ruby, backoff, bearer header, 401, TLS pinning & mismatch, host probe, pairing calls, home states (30 tests) |
| `app` | Home (sun dome stage), pairing (QR via Google code scanner, typed code with manual fingerprint confirmation, `lmt://pair` deep link), live viewer, meetings list & reader, settings (with address update), foreground service with ongoing notification, responsive Glance home-screen widgets (2×1, 4×2, 4×3+), Quick Settings tile, encrypted token store, generated `Tokens.kt` | 5 Glance widget unit tests + E2E verified on API 35 emulator against real Python `src/lmt/tls.py` HTTPS/WSS server |

## Run

```sh
export JAVA_HOME=/opt/android-studio/jbr ANDROID_HOME=~/Android/Sdk
cd android
./gradlew test                                         # JVM tests across protocol, session, and Glance widgets
./gradlew :app:assembleDebug :app:assembleRelease      # debug and release APKs

# backend on the laptop; the emulator reaches it at 10.0.2.2, which the Host guard must allow
LMT_ALLOWED_HOSTS=10.0.2.2 uv run --group mixed lmt --lang mix --demo data/mix_test.wav --port 8702
adb install -r app/build/outputs/apk/debug/app-debug.apk   # then set the address to 10.0.2.2:8702 in the app
```

`Tokens.kt` is generated: edit `design/tokens.json`, run `python tools/gen_tokens.py`.
Pairing over `--lan` uses HTTPS/WSS with SHA-256 certificate pinning (`PinnedTls.kt`); debug builds also allow cleartext `10.0.2.2` for local emulator development.

## What was verified (API 35 emulator & real Samsung Galaxy S24 Ultra, Android 17 / One UI 9)

- **Real S24 Ultra (`SM-S928B`, Android 17 SDK 37, One UI 9, Snapdragon 8 Gen 3, 12 GB RAM):**
  - **Live Update promotion verified:** `adb shell dumpsys notification` confirmed `flags=ONGOING_EVENT|ONLY_ALERT_ONCE|NO_CLEAR|FOREGROUND_SERVICE|PROMOTED_ONGOING`, showing the full-color fox icon, live chronometer, latest finalized caption, and working **Stop** button in One UI 9's notification shade plus the fox glyph in the status bar.
  - **Mixed-mode (`ID · JA · EN`) Whisper large-v3-turbo live streaming:** verified Indonesian in paper white, Japanese in rose with aligned `0.44x` furigana + romaji (`読まれているニュースを`, `電子処方箋`, `2024年12月20日`), live level meter, Meetings list, Meeting detail reader (Markdown/Text/Subtitles export controls), and Settings.
  - **Glance widget & Quick Settings tile:** `LmtWidgetReceiver` (`resizeMode=3`) and `CaptionTileService` registered on One UI 9; `lmt_widget_state.xml` automatically synced computer name, last meeting, and latest caption lines.
  - **E5 on-device ASR hardware note:** `AiAiSpeechRecognitionService` (`com.google.android.as`) and `GoogleTTSRecognitionService` (`com.google.android.tts`) are both present on-device with 8 cores / ~11.3 GB total RAM.
- **End-to-end TLS pinning (API 35 emulator):** paired via `lmt://pair?...&fp=...` against a Python server using `src/lmt/tls.py` (self-signed ECDSA P-256), verified pinned HTTPS (`/api/pair`, `/api/sessions`, `/api/start`), pinned WSS live captions, `Settings` displaying `Encrypted (TLS pinned)` and the cert fingerprint, and `CertMismatch` fail-closed UI.
- **Glance unit tests:** 5 tests in `LmtWidgetTest` across Small (2×1), Medium (4×2), and Large (4×3+) layouts.

## Accessibility (checked on the API 35 emulator)

- The dome is one `Button` whose description says what a tap does ("Start live captions. Ready on <computer>."); the headline/timer is a polite live region, so state changes are announced once, not per frame.
- Checked: text scale 2.0 (Home, Pair state: no clipped text, actions reachable), 320x500 dp window (Pair button reachable by scroll, nothing hidden under the bottom bar: content ends where the bar begins).
- Contrast (WCAG, computed from `design/tokens.json`; need 4.5:1 text, 3:1 graphics):

| Foreground | on sumi | on raised | on nav bar |
|---|---|---|---|
| paper | 16.8 | 15.6 | 14.8 |
| paperDim | 7.4 | 6.9 | 6.5 |
| rose | 11.3 | 10.4 | 9.9 |
| sky | 10.6 | 9.8 | 9.3 |
| vermilion | 5.2 | 4.8 | 4.6 |
| danger | 6.9 | 6.4 | 6.1 |
| dome outline (was 2.1, now `#A5444A`) | 3.2 | n/a | n/a |

- Not verified: TalkBack speech on a real device, 3-button navigation, largest display size.

## Not verified yet

- Foreground-service type `specialUse` and Play review.
- Local-network permission (`ACCESS_LOCAL_NETWORK`) when raising `targetSdk` from 36 to 37.
- Freeform / One UI Pop-up View at 240×320 dp and visually placing the Glance widget on the One UI home screen.
- Real-phone wireless pairing over Tailscale (USB `adb reverse` + loopback and emulator TLS pinning are verified).
