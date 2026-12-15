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

## What was verified (API 35 emulator)

- **End-to-end TLS pinning:** paired via `lmt://pair?...&fp=...` against a Python server using `src/lmt/tls.py` (self-signed ECDSA P-256), verified pinned HTTPS (`/api/pair`, `/api/sessions`, `/api/start`), pinned WSS live captions, `Settings` displaying `Encrypted (TLS pinned)` and the cert fingerprint, and `CertMismatch` fail-closed UI.
- Live transcript with Indonesian in white, Japanese in rose with furigana and romaji, English in sky blue, a calm Stop pill, jump-to-live.
- Foreground service keeps the link while the app is in the background; the notification shade shows the fox glyph (`ic_stat_caption`), running timer, last finished sentence, and working **Stop** action.
- Responsive Jetpack Glance widget (`LmtWidgetReceiver`, 2×1 / 4×2 / 4×3+) and Quick Settings tile (`CaptionTileService`) registered on the emulator and verified by 5 Glance unit tests (`LmtWidgetTest`).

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

- **Live Update promotion (API 36).** The code asks for it (`setRequestPromotedOngoing`, only on API 36+), but the `android-36.1` emulator image crashes SurfaceFlinger on this machine (`RegionSampling`, `hasReadColorBufferDma`, with every GPU mode tried) and the `android-37.0` image is not installed completely. Test on a real Android 16 phone or a fixed image.
- Foreground-service type `specialUse` and Play review.
- Local-network permission on `targetSdk 37`.
- Freeform window at 240×320 dp and placing the Glance widget / Quick Settings tile on a real Samsung One UI home screen.
- A real phone on Wi-Fi / Tailscale (needs Tailscale running on the laptop and phone).
