import SwiftUI
import LmtProtocol

public struct HomeView: View {
    @Bindable var model: AppModel

    private var computerName: String {
        if let p = model.pairing {
            return p.name.isEmpty ? p.host : p.name
        }
        return "your computer"
    }

    private var status: HomeStatus { model.status }

    private var copy: (headline: String, detail: String) {
        let notice = model.uiNotice.isEmpty ? model.sessionState.notice : model.uiNotice
        switch status {
        case .notPaired:
            return ("Pair with your computer", "Your computer listens and recognises the speech. This iPhone shows the captions live.")
        case .connecting:
            return ("Looking for \(computerName)…", "Make sure the transcriber is running on the computer.")
        case .unreachable:
            return ("Can't reach \(computerName)", "The phone can't find the computer right now.")
        case .authLost:
            return ("Pairing was removed", "\(computerName) no longer accepts this phone. Pair again with a new code from its Settings page.")
        case .certMismatch:
            return ("Computer certificate changed", "\(computerName) is using a new security certificate. Pair again from its Settings page to reconnect.")
        case .tooNew:
            return ("Update the app", "The transcriber on \(computerName) is newer than this app understands.")
        case .engineLoading:
            return ("Getting ready…", "The speech engine is loading on \(computerName). The orb lights up when it is ready.")
        case .engineOff:
            return ("Speech engine is off", "Start the transcriber on \(computerName), then come back.")
        case .engineError:
            return ("Speech engine problem", notice.isEmpty ? "The engine on \(computerName) reported an error. Check the computer." : notice)
        case .ready:
            return ("Ready when you are", notice.hasPrefix("Start failed") ? notice : "Tap the orb to start live captions")
        case .recording:
            return ("Live", "")
        }
    }

    private var orbTapAction: (() -> Void)? {
        switch status {
        case .ready: return { model.startRecording() }
        case .recording: return { model.showLiveSheet = true }
        default: return nil
        }
    }

    private var orbAccessibility: String {
        switch status {
        case .ready: return "Start live captions. Ready on \(computerName)."
        case .recording: return "Live captions are running. Open live view."
        default: return copy.headline
        }
    }

    private var showMeetingRow: Bool {
        switch status {
        case .notPaired, .unreachable, .authLost, .certMismatch, .connecting, .tooNew:
            return false
        default:
            return true
        }
    }

    public var body: some View {
        NavigationStack {
            GeometryReader { geo in
                ScrollView {
                    VStack(spacing: 0) {
                        topLine
                            .padding(.top, 12)

                        Spacer(minLength: 16)

                        VoiceOrbView(
                            mode: OrbMode.from(status),
                            audioLevel: max(model.sessionState.micLevel, model.sessionState.sysLevel),
                            accessibilityText: orbAccessibility,
                            onTap: orbTapAction
                        )
                        .frame(maxWidth: min(320, geo.size.width - 48))

                        Spacer(minLength: 16)

                        detailsSection

                        Spacer(minLength: 24)

                        if showMeetingRow {
                            lastMeetingRow
                        }
                    }
                    .frame(minHeight: geo.size.height)
                    .padding(.horizontal, 24)
                }
            }
            .background(Tokens.sumi.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    private var topLine: some View {
        let isLive = status == .recording
        let isBad: Bool = [.unreachable, .authLost, .certMismatch, .engineError, .tooNew].contains(status)
        let dotColor: Color = isLive ? Tokens.vermilion : (isBad ? Tokens.danger : (status == .ready ? Tokens.paper : Tokens.paperDim.opacity(0.6)))
        let label: String = {
            guard let p = model.pairing else { return "Live Transcriber" }
            return (isLive ? "Live · " : "") + computerLabel(name: p.name, host: p.host)
        }()
        let lang = languageShort(model.sessionState.language)

        return HStack(spacing: 8) {
            Circle()
                .fill(dotColor)
                .frame(width: 7, height: 7)
            Text(label)
                .font(.subheadline)
                .foregroundStyle(Tokens.paperDim)
                .lineLimit(1)
            Spacer()
            if !lang.isEmpty && [.ready, .recording, .engineLoading].contains(status) {
                Text(lang)
                    .font(.caption.monospaced())
                    .foregroundStyle(Tokens.paperDim)
            }
        }
        .frame(minHeight: 32)
    }

    @ViewBuilder
    private var detailsSection: some View {
        VStack(spacing: 12) {
            if status == .recording {
                Text(formatElapsed(model.sessionState.elapsed))
                    .font(.system(size: 44, weight: .medium, design: .monospaced))
                    .foregroundStyle(Tokens.paper)
                    .monospacedDigit()
                    .accessibilityAddTraits(.isHeader)
            } else {
                Text(copy.headline)
                    .font(.title2.weight(.semibold))
                    .foregroundStyle(Tokens.paper)
                    .multilineTextAlignment(.center)
                    .accessibilityAddTraits(.isHeader)

                if !copy.detail.isEmpty {
                    Text(copy.detail)
                        .font(.body)
                        .foregroundStyle(Tokens.paperDim)
                        .multilineTextAlignment(.center)
                }
            }

            switch status {
            case .ready:
                if model.sessionState.language == "mix" {
                    languageInkPills
                        .padding(.top, 6)
                }

            case .recording:
                lastLinesPreview
                HStack(spacing: 12) {
                    Button {
                        model.showLiveSheet = true
                    } label: {
                        Label("Live view", systemImage: "captions.bubble")
                            .font(.subheadline.weight(.semibold))
                            .padding(.horizontal, 18)
                            .frame(minHeight: 48)
                            .background(Tokens.sumiHigh, in: Capsule())
                            .foregroundStyle(Tokens.paper)
                    }
                    Button {
                        model.stopRecording()
                    } label: {
                        Label("Stop", systemImage: "stop.fill")
                            .font(.subheadline.weight(.semibold))
                            .padding(.horizontal, 18)
                            .frame(minHeight: 48)
                            .background(Tokens.sumiHigh, in: Capsule())
                            .foregroundStyle(Tokens.paper)
                    }
                }
                .padding(.top, 8)

            case .notPaired:
                primaryButton("Pair with your computer", systemImage: "qrcode.viewfinder") {
                    model.pendingDeepLink = nil
                    model.showPairSheet = true
                }
                .padding(.top, 8)
                howItWorksSteps
                    .padding(.top, 12)

            case .unreachable:
                troubleshootingChecklist
                    .padding(.top, 8)
                HStack(spacing: 12) {
                    tonalButton("Retry", systemImage: "arrow.clockwise") { model.reconnect() }
                    Button("Settings") { model.selectedTab = .settings }
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(Tokens.paperDim)
                        .frame(minHeight: 48)
                        .padding(.horizontal, 12)
                }
                .padding(.top, 4)

            case .authLost, .certMismatch:
                primaryButton("Pair again", systemImage: "qrcode.viewfinder") {
                    model.pendingDeepLink = nil
                    model.showPairSheet = true
                }
                .padding(.top, 8)

            case .engineOff, .engineError:
                tonalButton("Retry", systemImage: "arrow.clockwise") { model.reconnect() }
                    .padding(.top, 8)

            default:
                EmptyView()
            }
        }
        .frame(maxWidth: .infinity)
    }

    private var languageInkPills: some View {
        HStack(spacing: 8) {
            ForEach([("ID", Tokens.paper), ("JA · ふりがな", Tokens.rose), ("EN", Tokens.sky)], id: \.0) { code, color in
                HStack(spacing: 6) {
                    Circle().fill(color).frame(width: 7, height: 7)
                    Text(code)
                        .font(.caption2.monospaced())
                        .foregroundStyle(color)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Tokens.sumiRaised, in: Capsule())
            }
        }
    }

    @ViewBuilder
    private var lastLinesPreview: some View {
        let lines = Array(model.sessionState.segments.suffix(2))
        let partial = model.sessionState.partial.values.first { !$0.isEmpty }
        if !lines.isEmpty || partial != nil {
            VStack(spacing: 6) {
                ForEach(lines) { seg in
                    Text(seg.text)
                        .font(.title3)
                        .foregroundStyle(Tokens.langColor(seg.lang))
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                }
                if let partial {
                    Text("\(partial)▍")
                        .font(.title3)
                        .foregroundStyle(Tokens.paperDim)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                }
            }
            .padding(.top, 4)
        }
    }

    private var howItWorksSteps: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("HOW IT WORKS")
                .font(.caption.monospaced())
                .foregroundStyle(Tokens.paperDim)
            ForEach(Array([
                "On the computer, open the transcriber's Settings page.",
                "Press Pair phone. A QR code and a code appear.",
                "Scan the QR code here, or type the code.",
            ].enumerated()), id: \.offset) { idx, text in
                HStack(alignment: .top, spacing: 12) {
                    Text("\(idx + 1)")
                        .font(.subheadline.monospaced())
                        .foregroundStyle(Tokens.rose)
                        .frame(width: 20, alignment: .leading)
                    Text(text)
                        .font(.subheadline)
                        .foregroundStyle(Tokens.paper)
                }
            }
            Text("The phone and computer must be on the same Wi-Fi, or both on Tailscale.")
                .font(.footnote)
                .foregroundStyle(Tokens.paperDim)
                .padding(.top, 4)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var troubleshootingChecklist: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("THINGS TO CHECK")
                .font(.caption.monospaced())
                .foregroundStyle(Tokens.paperDim)
            ForEach([
                "The transcriber is running on the computer.",
                "Phone and computer are on the same Wi-Fi, or Tailscale is on for both.",
                "Dorm and campus Wi-Fi often isolate devices. Tailscale gets around that.",
                "The address in Settings is the computer's current one.",
            ], id: \.self) { item in
                HStack(alignment: .top, spacing: 8) {
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(Tokens.rose)
                        .padding(.top, 3)
                    Text(item)
                        .font(.footnote)
                        .foregroundStyle(Tokens.paper)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var lastMeetingRow: some View {
        VStack(spacing: 0) {
            Rectangle()
                .fill(Color.white.opacity(Tokens.alphaHairline))
                .frame(height: 1)

            Button {
                model.selectedTab = .meetings
            } label: {
                HStack {
                    if let last = model.lastMeeting {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("LAST MEETING")
                                .font(.caption2.monospaced())
                                .foregroundStyle(Tokens.paperDim)
                            Text(last.title.isEmpty ? "Untitled meeting" : last.title)
                                .font(.headline)
                                .foregroundStyle(Tokens.paper)
                                .lineLimit(1)
                            Text("\(formatSessionDate(last.startedAt)) · \(formatDuration(last.duration))")
                                .font(.subheadline)
                                .foregroundStyle(Tokens.paperDim)
                                .lineLimit(1)
                        }
                    } else {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("No meetings yet")
                                .font(.headline)
                                .foregroundStyle(Tokens.paper)
                            Text("Finished sessions appear here.")
                                .font(.subheadline)
                                .foregroundStyle(Tokens.paperDim)
                        }
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .foregroundStyle(Tokens.paperDim)
                }
                .padding(.vertical, 14)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    private func primaryButton(_ title: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.body.weight(.semibold))
                .padding(.horizontal, 22)
                .frame(minHeight: 52)
                .background(Tokens.paper, in: Capsule())
                .foregroundStyle(Tokens.inkOnLight)
        }
    }

    private func tonalButton(_ title: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.body.weight(.semibold))
                .padding(.horizontal, 22)
                .frame(minHeight: 52)
                .background(Tokens.sumiHigh, in: Capsule())
                .foregroundStyle(Tokens.paper)
        }
    }
}

public func formatSessionDate(_ unixSeconds: Double) -> String {
    guard unixSeconds > 0 else { return "" }
    let date = Date(timeIntervalSince1970: unixSeconds)
    let f = DateFormatter()
    f.dateStyle = .medium
    f.timeStyle = .short
    return f.string(from: date)
}

public func formatDuration(_ seconds: Double) -> String {
    let total = max(0, Int(seconds))
    let m = total / 60
    let s = total % 60
    if m >= 60 {
        return "\(m / 60)h \(m % 60)m"
    }
    if m > 0 {
        return "\(m)m \(s)s"
    }
    return "\(s)s"
}
