# Live Meeting Transcriber — iOS Viewer App

Companion iOS 17+ SwiftUI viewer for Live Meeting Transcriber, sharing the exact v1 WebSocket/HTTP protocol, leaf-certificate TLS pinning, and editorial ink design system (`sumi`, `paper`, `rose`, `sky`, `vermilion`) with the desktop overlay and Android app.

## Structure

- `Package.swift` — Swift Package (`LmtProtocol` + `LmtProtocolTests`) that compiles and tests on **both Linux and macOS** with zero external dependencies.
  - `Sources/LmtProtocol/Messages.swift` — tolerant `Codable` DTOs for all v1 server messages (`state`, `recording`, `partial`, `final`, `speakers`, `title`, `levels`, `ambient`, `gpu`, `warn`, `error`, plus unknown types/fields ignored) and client commands.
  - `Sources/LmtProtocol/SessionState.swift` — pure `SessionState` reducer, paragraph grouping (`maxGap = 2.0`), `HomeStatus`, and `PairLink.parse()` with strict 64-hex `fp` validation.
  - `Sources/LmtProtocol/PinnedTls.swift` — SHA-256 fingerprint normalization, 4-char grouping, `PinnedTlsDelegate` (`SecTrustCopyCertificateChain` + `CryptoKit.SHA256`, fail-closed on mismatch), and manual-pairing fingerprint probe.
  - `Sources/LmtProtocol/CaptionClient.swift` — `URLSessionWebSocketTask` client with `Authorization: Bearer`, exponential backoff (`1s`–`15s`), fail-closed on 401/403 or `CertMismatch`, and `LmtApiClient` for HTTP endpoints.
  - `Tests/LmtProtocolTests/LmtProtocolTests.swift` — replays `../protocol/fixtures/v1_replay.jsonl` and verifies protocol tolerance, `PairLink`, `SessionState` reducer, paragraph grouping, and fingerprint handling.
- `LmtApp/` — SwiftUI iOS 17+ app (`Tokens.swift`, `VoiceOrbView.swift`, `HomeView.swift`, `LiveView.swift`, `MeetingsView.swift`, `MeetingDetailView.swift`, `PairView.swift`, `SettingsView.swift`, `LiveActivityAttributes.swift`, `AppModel.swift`, `LmtApp.swift`).
- `project.yml` — [XcodeGen](https://github.com/yonaskolb/XcodeGen) specification to generate `LmtApp.xcodeproj`.

## Running Protocol Tests (`swift test`)

Works on both **Linux** and **macOS**:

```bash
cd ios
swift test
```

## Building the iOS App (macOS / XcodeGen / GitHub Actions)

On macOS with Xcode 15.4+ and XcodeGen installed:

```bash
cd ios
xcodegen generate
xcodebuild \
  -project LmtApp.xcodeproj \
  -scheme LmtApp \
  -destination 'generic/platform=iOS Simulator' \
  CODE_SIGNING_ALLOWED=NO \
  build
```

In GitHub Actions (`macos-14` / `macos-15` runners):

```yaml
- name: Run LmtProtocol tests
  working-directory: ios
  run: swift test

- name: Generate Xcode project and build iOS Simulator target
  working-directory: ios
  run: |
    brew install xcodegen
    xcodegen generate
    xcodebuild -project LmtApp.xcodeproj -scheme LmtApp \
      -destination 'generic/platform=iOS Simulator' \
      CODE_SIGNING_ALLOWED=NO build
```
