# Android app

Kotlin + Jetpack Compose viewer for the Live Meeting Transcriber backend. Decision record: `docs/ROADMAP.md` D1.

| Module | What it is | Tests |
|---|---|---|
| `core:protocol` | Message types, tolerant parser, commands (pure Kotlin, no Android) | parses the recorded `protocol/fixtures/v1_replay.jsonl` |
| `core:session` | Pure reducer (`SessionState`), paragraph grouping, furigana runs, OkHttp socket client with backoff and bearer token (401 stops retries), HTTP `Api` (pair, sessions, start/stop), `HomeStatus` | reducer, ruby, backoff, bearer header, 401, pairing calls, home states |
| `app` | Home, pairing (QR via Google code scanner, typed code, `lmt://pair` deep link), live viewer, settings, foreground service with the ongoing notification, encrypted token store, generated `Tokens.kt` | built and run on the emulator against a fake backend that implements the pairing contract |

## Run

```sh
export JAVA_HOME=/opt/android-studio/jbr ANDROID_HOME=~/Android/Sdk
cd android
./gradlew :core:protocol:test :core:session:test      # JVM tests, a few seconds
./gradlew :app:assembleDebug                          # app/build/outputs/apk/debug/app-debug.apk

# backend on the laptop; the emulator reaches it at 10.0.2.2, which the Host guard must allow
LMT_ALLOWED_HOSTS=10.0.2.2 uv run --group mixed lmt --lang mix --demo data/mix_test.wav --port 8702
adb install -r app/build/outputs/apk/debug/app-debug.apk   # then set the address to 10.0.2.2:8702 in the app
```

`Tokens.kt` is generated: edit `design/tokens.json`, run `python tools/gen_tokens.py`.
Debug builds allow cleartext `ws://` (until pairing and TLS exist, roadmap 1.2); release builds do not.

## What was verified (API 35 emulator, real backend, demo clip)

- Live transcript with Indonesian in white, Japanese in rose with furigana and romaji, a calm Stop pill, jump-to-live.
- Foreground service keeps the link while the app is in the background; the notification shows a running timer and the last finished sentence; its **Stop** action stops the recording on the computer.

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
- Freeform window at 240×320 dp, Glance widget, Quick Settings tile.
- A real phone on Wi-Fi (needs pairing, roadmap 1.2).
