# On-device transcription: Android without a laptop

Status (2026-12-15): research and a laptop-side proxy benchmark. **Nothing is built on the phone, and no phone number in this page was measured.** Where I could not verify something it says so. The owner's phone model and Android version are unknown; several answers depend on them.

## 1. Verdict

1. **The audio source is the blocker, not the model.** Third-party apps cannot capture a VoIP call's playback (platform rule), and the microphone is contended while a call app holds it. Transcribing a lecture or a room with the phone's microphone has no such conflict and works today; transcribing the phone's own Zoom/Meet/Teams call probably needs the sideload-only accessibility-service route or a second device. Test with the experiments in section 7 before designing around it.
2. **Fastest working path:** microphone + Android's own recognizer (ML Kit GenAI Speech Recognition or `SpeechRecognizer`). It gives live partial words with no model to ship, but Indonesian is only on newer Gemini Nano phones (Pixel 10/11, some Snapdragon/Dimensity/Exynos chips) and it has no furigana, speakers or mixed-language mode.
3. **Portable engine that covers Indonesian + Japanese + English:** Whisper through sherpa-onnx or whisper.cpp. On the laptop proxy, Whisper small is clearly the most accurate (7.2% WER English, 17.2% CER Japanese, 19.1% WER vs Whisper-turbo on Indonesian) and base is the realistic live choice (RTF 0.015–0.02). Whisper is not streaming: captions appear after a pause, not word by word.
4. **Not viable on a phone:** Nemotron 3.5 streaming (the laptop's current engine) ran at RTF 1.5 on 4 laptop CPU threads, so it cannot be real-time on a phone. SenseVoice has no Indonesian and scored badly on Japanese here. Moonshine Japanese is Japanese-only and non-commercial.
5. **Plan:** A0 audio-source experiment (an hour, phone + adb) → A3a mic + system recognizer baseline (about a week) → A3b Whisper base/small via sherpa-onnx with a draft-then-refine display (3–5 weeks) → A3c furigana, speakers, mixed language (open-ended). Details in section 6.

## 2. Hearing a meeting on the same phone

| Path | What it hears | Verdict | Evidence |
|---|---|---|---|
| **AudioPlaybackCapture** via MediaProjection | Other apps' playback, if they allow it | **Not for call audio** | See below |
| **Microphone** (speakerphone or in-person) | The room, or the call through the speaker | Works for lectures and rooms; **silenced while a call app holds the mic** | See below |
| **Accessibility service** capturing the mic | Mic during a call | Documented exception; sideload only; needs a test | Android audio-sharing doc |
| **Second device** (laptop, spare phone) | Anything | Works today with the existing LAN viewer | repo |
| **Live Caption / Live Transcribe** | Whatever plays / the mic | Stopgap, not enough | See below |

**Playback capture.** The player must set usage `USAGE_MEDIA`, `USAGE_GAME` or `USAGE_UNKNOWN` and its capture policy must allow capture (default allowed for apps targeting Android 10+, an app can opt out with `allowAudioPlaybackCapture="false"`) ([Android developers: audio capture](https://developer.android.com/media/platform/av-capture), fetched 2026-12-15). Voice-call audio uses `USAGE_VOICE_COMMUNICATION`; AOSP limits capturing that usage to privileged apps holding `CAPTURE_VOICE_COMMUNICATION_OUTPUT`, and other apps get silence ([AOSP commit](https://gitlab.e.foundation/e/os/android_frameworks_av/-/commit/287d330c85bc67d0b985eb8c927945ffd541d4e2), a fork mirroring the AOSP change; [Android Q audio capture post](https://android-developers.googleblog.com/2019/07/capturing-audio-in-android-q.html)). **I found no public statement of which usage Zoom, Meet, Teams, WhatsApp or Discord set on Android 14–16**, so whether any of them is capturable is **unverified**. Expect silence for their call audio and possibly audio for shared video or webinars played as media. Experiment E1 settles it per app. Each capture also needs a fresh user consent dialog and a foreground service of type `mediaProjection`.

**Microphone.** Android 10+ switches the input between apps by priority: privileged over ordinary, visible UI over background, and apps capturing a privacy-sensitive source (`VOICE_COMMUNICATION`, `CAMCORDER`) over those that do not; in most cases the lower-priority app keeps running but receives silence ([Sharing audio input](https://developer.android.com/media/platform/sharing-audio-input), fetched 2026-12-15). Call apps record with `VOICE_COMMUNICATION`, so an ordinary app's microphone capture during a call is expected to be silenced. The same page says that during a voice call (`MODE_IN_CALL` or `MODE_IN_COMMUNICATION`) "the call always receives audio" and "the app can capture audio if it is an accessibility service". Android 9+ also silences a background app: capture needs a foreground service of type `microphone`, which can only be started while the app is visible ([foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)). Android 17 adds a `BYPASS_CONCURRENT_RECORD_AUDIO_RESTRICTION` permission for concurrent capture during calls ([Android 17 summary](https://developer.android.com/about/versions/17/summary)); I did not find who can hold it, so assume it is not available to ordinary apps. I found nothing specific about Android 16 microphone changes.

**System captions.** Google's Live Caption help page lists English, French, German, Italian, Japanese, Hindi and Spanish and does not mention Indonesian (the page may lag, [support.google.com](https://support.google.com/accessibility/android/answer/9350862)). Live Transcribe lists 70+ languages with offline downloads on newer devices ([support.google.com](https://support.google.com/accessibility/android/answer/9158064)). Neither mixes Indonesian + Japanese + English in one stream, adds furigana or romaji, labels speakers, or saves a transcript in this app's format. Fine as a stopgap and as a comparison in tests.

**Recommendation.** Treat three use cases separately: (a) in-person lecture or room: microphone, no obstacle; (b) the phone is in the meeting: unverified, run E1 and E2, then decide between the accessibility-service route (personal sideload only) and a second device; (c) the laptop is in the meeting: the existing LAN viewer already works. Do not promise (b) in the product until E1/E2 pass on the owner's phone.

## 3. Engine candidates

Sizes are on disk after download. "Streaming" means words appear while speaking.

| Engine | Languages (ID / JA / EN) | Size | Streaming | Licence | Kotlin integration | Phone speed evidence |
|---|---|---|---|---|---|---|
| **Android `SpeechRecognizer`** on-device (`createOnDeviceSpeechRecognizer`, `checkRecognitionSupport`, `triggerModelDownload`) | Per device; query at runtime. Not verified for ID/JA offline | Managed by the system | Yes (partial results) | Platform API | Framework API; microphone-oriented, `EXTRA_AUDIO_SOURCE` can pass a file descriptor but engine support must be tested | System-managed |
| **ML Kit GenAI Speech Recognition** (beta; `com.google.mlkit:genai-speech-recognition`, alpha artifact seen) | Advanced mode: **id-ID (beta)**, ja-JP, en-US and more, only on Pixel 10/11 and Gemini-Nano chipsets (SM8750/8845/8850/8950/8975, Dimensity MT6991/6993/6995, Exynos 2600). Basic mode (API 31+): en-US, ja-JP (beta), **no Indonesian** | System-managed (AICore) | Yes (streaming `AudioSource` supported) | Google ML Kit terms | Gradle dependency | System-managed ([ML Kit docs](https://developers.google.com/ml-kit/genai/speech-recognition/android), fetched 2026-12-15) |
| **Whisper tiny / base / small** (multilingual) via **sherpa-onnx** or **whisper.cpp** | all three | ggml: tiny 78 MB (q5_1 32), base 148 (q5_1 60), small 488 (q5_1 190) ([HF listing](https://huggingface.co/ggerganov/whisper.cpp)) | No; chunk at pauses | MIT (whisper.cpp), Apache-2.0 (sherpa-onnx), MIT (Whisper weights) | sherpa-onnx has Kotlin API and Android build (2.0.4, 2026-12-09, Android build archive 53 MB); whisper.cpp has a JNI Android example | Only anecdote: a community note on a OnePlus Nord 3 (MediaTek) found base the best trade-off and small "not really fast enough" ([gist](https://gist.github.com/danielrosehill/8de84be9e906b5a2d3b94e554e8961af)); no RTF given |
| **Moonshine tiny/base Japanese** (sherpa-onnx v2 format) | ja only, no Indonesian (the 2026-02-27 set covers ar, en, es, ja, ko, uk, vi, zh) | 48 MB / 104 MB archive | No | **Moonshine Community Licence, non-commercial** for non-English | sherpa-onnx Kotlin | None found |
| **SenseVoice int8** (2025-09-09) | zh/en/ja/ko/yue; **no Indonesian** | 166 MB archive | No | See model card | sherpa-onnx Kotlin; also a Qualcomm QNN Android build with 5 s windows | None found |
| **Omnilingual ASR 300M CTC int8** (Meta) | 1600 languages incl. ID/JA/EN, no language switch | 293 MB archive | No | Apache-2.0 | sherpa-onnx Kotlin | None found |
| **Nemotron 3.5 streaming 0.6B int8** (laptop's engine) | JA, EN and others; **no Indonesian** (zero output on the Indonesian clip) | 475 MB archive, 650 MB extracted | **Yes** (80–1120 ms chunks) | NVIDIA open model licence (check before shipping) | sherpa-onnx Kotlin | Not real-time even on laptop CPU (below) |
| Qwen3-ASR 0.6B, Cohere Transcribe, FunASR Nano | Larger LLM-style recognizers in the sherpa-onnx list, 0.5–1.7 GB | 516 MB–1.7 GB | No | various | sherpa-onnx | **Not tested**: too large for the download budget and not obviously phone-sized |
| **Qualcomm NPU (QNN)** | Only the SenseVoice QNN assets exist in sherpa-onnx (Android aarch64, 5 s windows) | 162 MB | No | | sherpa-onnx | Not tested; no Indonesian |

sherpa-onnx catalogue checked 2026-12-15 against its `asr-models` release assets and [pretrained models page](https://k2-fsa.github.io/sherpa/onnx/pretrained_models/index.html). Gemini Nano / AICore: the only speech route I found is the ML Kit API above.

## 4. Laptop proxy benchmark

**Read this first.** Intel i7-12650H, CPU only, 4 threads pinned to 4 physical P-cores with `taskset`, governor `powersave` (clocks float up to 4.6 GHz, I could not fix them without root). Whisper rows are faster-whisper / CTranslate2 int8, not whisper.cpp. Offline models see Silero-VAD segments (0.4 s pause, 15 s cap). Each pair run twice, faster run kept; Nemotron once. RTF = decode time / audio time. Script and rerun steps: `spike/ondevice_bench.py`, `spike/ondevice_bench.md`; raw results `spike/ondevice_results.json`.

**English** (LibriSpeech read speech, 524.8 s, human reference, WER):

| Model | WER | RTF | Peak RSS (MB) |
|---|---|---|---|
| Whisper small | **7.2%** | 0.057 | 1494 |
| Nemotron 3.5 streaming 160 ms | 6.7% | 1.52 | 1016 |
| Whisper base | 9.0% | 0.019 | 1023 |
| Omnilingual 300M | 10.5% | 0.077 | 1190 |
| Whisper tiny | 11.7% | 0.010 | 921 |
| SenseVoice int8 | 22.5% | 0.019 | 706 |

**Japanese** (NHK Easy News, 100 s, reference = YouTube captions with a leading intro and one typo corrected; CER, digits-vs-kanji-numerals count as errors, so every score is pessimistic by a few points, SenseVoice and Nemotron most):

| Model | CER | RTF | Peak RSS (MB) |
|---|---|---|---|
| Whisper small | **17.2%** | 0.045 | 1294 |
| Whisper base | 25.8% | 0.015 | 682 |
| Nemotron 3.5 streaming 160 ms | 26.3% | 1.47 | 983 |
| Whisper tiny | 31.1% | 0.010 | 540 |
| Moonshine tiny ja | 36.8% | 0.019 | 233 |
| Moonshine base ja | 41.6% | 0.039 | 386 |
| Omnilingual 300M | 47.4% | 0.055 | 725 |
| SenseVoice int8 | 84.7% | 0.017 | 439 |

**Indonesian** (news, 45 s). **There is no human reference in the repo.** The reference is Whisper large-v3-turbo's own transcript, so these numbers are agreement with Whisper, not accuracy, and flatter other Whisper sizes. Short clip: RTF order of tiny vs base is within fixed overhead.

| Model | WER vs turbo | CER vs turbo | RTF | Peak RSS (MB) |
|---|---|---|---|---|
| Whisper small | **19.1%** | 5.5% | 0.071 | 1291 |
| Omnilingual 300M | 38.2% | 9.2% | 0.067 | 902 |
| Whisper base | 41.2% | 14.7% | 0.023 | 633 |
| Whisper tiny | 66.2% | 22.2% | 0.038 | 520 |
| Nemotron 3.5 streaming | no output (language not supported) | | | |

**What the numbers say.** Whisper small is the only candidate that is good in all three languages; base is acceptable in English and shaky in Indonesian; tiny is not usable for Indonesian. Moonshine and SenseVoice do not beat Whisper tiny/base on Japanese here and each misses a language. Nemotron is accurate on English and decent on Japanese but is the wrong shape for a phone.

**From laptop to phone, conservatively.** I did not measure a phone. A mid-range phone (e.g. Snapdragon 7-series or Dimensity 7000/8000) has 1–4 big cores at roughly 2.4–2.9 GHz of an older microarchitecture against this laptop's P-cores at up to 4.6 GHz: expect 3–5× slower single-thread, a further 1.3–2× from thermal throttling under sustained load, and 1–1.5× from runtime differences (CTranslate2 on x86 vs ggml or ONNX Runtime on ARM, quantisation choice). That is a **5–15× multiplier on RTF as an estimate, not a measurement**. Applied: Whisper base 0.015–0.02 → about 0.1–0.3; Whisper small 0.045–0.07 → about 0.2–1.0; Nemotron 1.5 → 7–22, i.e. impossible. A 10 s phrase would then finish in roughly 1–3 s (base) or 2–10 s (small) after the pause, so small is borderline for "live" and good for a refine pass. Memory: peak RSS above includes the Python process (about 100–250 MB), so models themselves are roughly 0.4–1.2 GB for Whisper base/small; fine on 6 GB+ phones, risky on 4 GB.

## 5. Architecture plan (fits ROADMAP D1/D2)

Everything below sits behind the existing `CaptionSource` interface (`core/session/.../CaptionClient.kt`: `state`, `ambient`, `connect`, `disconnect`, `send`), so Home, Live, widgets and the notification do not change.

- **`engine:asr-local` module** implementing `CaptionSource`: owns audio capture, VAD, the recognizer and a `SessionState` builder that emits the same `partial`/`final`/`levels`/`ambient` shapes as `docs/protocol.md`. `LmtApp.Repository` picks `CaptionClient` (laptop) or the local source.
- **Capture service:** foreground service of type `microphone` (and `mediaProjection` if E1 passes), started from the visible activity; 16 kHz mono PCM ring buffer; mic level to `levels`.
- **Segmenting:** Silero VAD (pause 0.4–0.6 s, 15 s cap). A draft pass with Whisper base on the closed segment, then an optional refine pass with Whisper small replaces the text in place (the desktop already has this pattern in `src/lmt/refine.py`). Partial text while speaking is not available with Whisper; show a "listening" indicator and the level meter instead, or use the system recognizer for live partials in Phase A3a.
- **Languages:** Whisper takes one language per segment. Reuse the desktop's `mix` approach: language-ID per segment (Whisper's own detector, or the segment is decoded in `id`/`ja`/`en` and the best average log-prob wins); user can pin a language in Settings to save time.
- **Model manager:** models are not in the APK. Download on Wi-Fi only, resumable, SHA-256 checked against a pinned manifest, stored in app-private storage; sizes: base q5 ~60 MB, small q5 ~190 MB (ggml) or the sherpa-onnx int8 archives. Show size and ask before downloading.
- **Battery and thermal:** `PowerManager.getCurrentThermalStatus()` listener: at moderate throttling drop to base or lengthen segments; at severe pause and tell the user. Keep ASR threads at 3–4, not all cores. Hold a partial wake lock only while recording.
- **Furigana and romaji:** the desktop computes them on the server, a phone without a laptop needs a tokenizer. Candidates found: Kuromoji (Apache-2.0, IPADIC/UniDic dictionaries; its Kotlin ports "Kotori" is MIT) and Sudachi (Apache-2.0; readings come out in katakana, the system dictionary is a separate download whose size I could not find). Both give katakana readings that convert to hiragana for furigana and to romaji with the existing `romaji.py` rules ported to Kotlin. APK or download size must be measured in A3c. Quality gap to expect: heteronym and number readings.
- **Speakers:** "You" only if the mic is the user's own and "Others" otherwise; no diarisation on the phone in A3. Later: sherpa-onnx speaker embedding models exist but are untested here.
- **Saving:** write the same session JSON the backend writes (`src/lmt/sessions.py` shape) to app storage so the Meetings list, export and the desktop import work unchanged.
- **Privacy:** audio never leaves the device (matches ROADMAP section 8).

## 6. Phased roadmap

| Phase | Goal | Exit criteria | Effort (honest, one developer) | Needs the owner's phone |
|---|---|---|---|---|
| **A0** | Audio-source experiments E1–E4 (section 7) | A table per app: capturable yes/no, mic silenced yes/no, accessibility route works yes/no. Decision: which meeting use cases the phone can serve | 1 hour of the owner's time, 1 day to write up and, if E3 passes, a tiny capture spike | **Yes** (model, Android version, Zoom/Meet/Teams installed) |
| **A3a** | Mic + system recognizer baseline: ML Kit GenAI (or `SpeechRecognizer`) behind `CaptionSource`, partial and final text, saved sessions | A 10-minute Japanese lecture and a 10-minute Indonesian talk transcribed on the owner's phone with no laptop; WER spot-check on a clip with reference; works with screen off via the foreground service | About 1 week | **Yes** (language and model availability differ per device: run E5) |
| **A3b** | Whisper through sherpa-onnx or whisper.cpp: VAD segments, base draft + small refine, model download manager, language pin | Measured phone RTF for base and small on the owner's device (replace section 4's estimate), caption delay p95 under 3 s with base, no thermal shutdown in a 30-minute run, accuracy within 3 points of the laptop proxy | 3–5 weeks | **Yes** (benchmark and 30-minute thermal run) |
| **A3c** | Quality features: furigana and romaji (tokenizer), language auto-detect per segment (mixed ID/JA/EN), "You/Others" labels, vocabulary biasing | Furigana accuracy checked on the NHK clip against the desktop output; mixed-language sample no worse than the desktop `mix` mode by an agreed margin | Open-ended, 4+ weeks | Partly (final listening tests) |
| **A3d** | Optional cloud engine, bring-your-own key (decided 2026-12-15): Gemini Live transcription first (`gemini-3.5-transcribe-live`), OpenAI realtime transcription (`gpt-live-transcribe`) second, both behind the same `CaptionSource` as the laptop and on-device engines. Off by default. Key stored with an AndroidKeyStore AES-GCM key; the phone calls the provider directly (nothing passes through the laptop or any server of ours); a plain-language warning before every cloud session says audio leaves the phone and, on Gemini's free tier, may be used to improve Google's products; no cloud use for sessions marked private. Show provider, model and estimated cost per minute in Settings | A 10-minute Indonesian+Japanese sample captioned through each provider with a user-supplied key; the warning cannot be skipped; no key or audio is logged; killing the network mid-session degrades to a clear error, not silence | About 1 week for Gemini, 3 days for each further provider | Partly (free-tier reliability must be tested on the owner's key: a forum report says live behaviour on free-tier keys has been unreliable since 2026-08) |
| **A4** | Distribution | See ROADMAP A4: foreground-service types and MediaProjection declarations, privacy policy. Moonshine would block a commercial release | n/a | n/a |

## 7. Experiments for the owner's phone (about an hour)

Needs USB debugging (or wireless adb) and the apps installed. E1 and E2 need no code: Android's own `dumpsys audio` reports each app's playback usage and recording state (the playback section format was confirmed on an API 35 emulator).

- **E1: can playback be captured? (15 min).** Join a test call in each of Zoom, Google Meet, Microsoft Teams, WhatsApp, Discord with a friend playing audio. While audio plays run `adb shell dumpsys audio | grep -E "AudioPlaybackConfiguration"` and note the `usage=` and `flags=` of the player whose `u/pid` belongs to that app (`adb shell pm list packages -U | grep -i <app>` gives the uid). `usage=USAGE_VOICE_COMMUNICATION` means playback capture will be silent; `USAGE_MEDIA`/`USAGE_GAME`/`USAGE_UNKNOWN` plus no capture-blocking flags means worth a real capture test. Also try screen-shared video or a webinar in the same app, which can use a different usage.
- **E2: is the mic silenced during a call? (15 min).** Install any open-source recorder that records the microphone with a foreground service (for example a voice-recorder app), start it, then join the call and speak. Play the recording back: silence after the call starts confirms the priority rule; `adb shell dumpsys audio` also has a `RecordActivityMonitor` section that should list active recordings; I could not check its fields because no recording was active on the emulator.
- **E3: accessibility-service exception (30 min, needs a small test app, about 100 lines of Kotlin).** An `AccessibilityService` declared in the manifest and enabled in Settings, with an `AudioRecord` on `MediaRecorder.AudioSource.MIC` started from it during a call, writing 10 s to a WAV. If the WAV has the call audio, the sideload route works on this phone; remember it cannot ship on Google Play as an ordinary feature.
- **E4: second-device fallback.** Confirm the laptop viewer already works over Tailscale (done in the pairing work) and, optionally, a spare phone as the listener.
- **E5: system recognizer coverage.** Run a tiny `SpeechRecognizer.checkRecognitionSupport` / ML Kit `checkStatus` call for `id-ID`, `ja-JP`, `en-US` and record whether on-device or "download needed" (this is a code experiment of about 50 lines, to be added to the A3a spike). Also note the phone model, chipset and Android version: Advanced mode needs a Gemini Nano chipset.
- **E6: phone speed.** Once A3b has a build, run `spike/ondevice_bench.py`'s idea on the phone: base and small on the NHK and Indonesian clips, record RTF, temperature and battery over 30 minutes.

## 8. Sources (fetched 2026-12-15 unless noted)

- Android audio capture rules: <https://developer.android.com/media/platform/av-capture>
- Sharing audio input between apps: <https://developer.android.com/media/platform/sharing-audio-input>
- Foreground service types: <https://developer.android.com/develop/background-work/services/fgs/service-types>
- Android 17 summary and background audio hardening: <https://developer.android.com/about/versions/17/summary>, <https://developer.android.com/about/versions/17/changes/bg-audio>
- `SpeechRecognizer`, `RecognizerIntent`: <https://developer.android.com/reference/android/speech/SpeechRecognizer>, <https://developer.android.com/reference/android/speech/RecognizerIntent>
- ML Kit GenAI Speech Recognition: <https://developers.google.com/ml-kit/genai/speech-recognition/android>
- Live Caption / Live Transcribe help: <https://support.google.com/accessibility/android/answer/9350862>, <https://support.google.com/accessibility/android/answer/9158064>
- sherpa-onnx pretrained models and release assets: <https://k2-fsa.github.io/sherpa/onnx/pretrained_models/index.html>, <https://github.com/k2-fsa/sherpa-onnx/releases> (v2.0.4, 2026-12-09)
- whisper.cpp model sizes: <https://huggingface.co/ggerganov/whisper.cpp>
- Voice-communication capture restriction in AOSP: <https://gitlab.e.foundation/e/os/android_frameworks_av/-/commit/287d330c85bc67d0b985eb8c927945ffd541d4e2> (mirror of the AOSP change)
- Community Whisper-on-phone note (single device, no RTF): <https://gist.github.com/danielrosehill/8de84be9e906b5a2d3b94e554e8961af>
