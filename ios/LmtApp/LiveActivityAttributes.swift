import Foundation
import SwiftUI
import LmtProtocol

#if canImport(ActivityKit) && os(iOS)
import ActivityKit

/// ActivityKit attributes for Lock Screen & Dynamic Island live captions, driven strictly by
/// the throttled `ambient` stream (`docs/protocol.md`: <= 1 KB, at most every 2 s).
public struct LiveCaptionAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        public var recording: Bool
        public var startedAt: Date?
        public var lag: Double
        public var speakerName: String
        public var text: String
        public var lang: String

        public init(
            recording: Bool,
            startedAt: Date?,
            lag: Double,
            speakerName: String,
            text: String,
            lang: String
        ) {
            self.recording = recording
            self.startedAt = startedAt
            self.lag = lag
            self.speakerName = speakerName
            self.text = text
            self.lang = lang
        }
    }

    public var computerName: String
    public var sessionTitle: String

    public init(computerName: String, sessionTitle: String) {
        self.computerName = computerName
        self.sessionTitle = sessionTitle
    }
}

/// Manages the lifecycle of the single active Live Activity from incoming `AmbientMessage` events.
@MainActor
public final class LiveActivityController {
    private var currentActivity: Activity<LiveCaptionAttributes>?

    public init() {}

    public func handle(ambient: AmbientMessage, computerName: String, sessionTitle: String) {
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }

        let contentState = LiveCaptionAttributes.ContentState(
            recording: ambient.recording,
            startedAt: ambient.startedAt.map { Date(timeIntervalSince1970: $0) },
            lag: ambient.lag,
            speakerName: ambient.last?.name ?? "",
            text: ambient.last?.text ?? "",
            lang: ambient.last?.lang ?? ""
        )

        if ambient.recording {
            if let activity = currentActivity {
                Task {
                    await activity.update(ActivityContent(state: contentState, staleDate: nil))
                }
            } else {
                let attrs = LiveCaptionAttributes(
                    computerName: computerName,
                    sessionTitle: sessionTitle.isEmpty ? "Live captions" : sessionTitle
                )
                do {
                    currentActivity = try Activity.request(
                        attributes: attrs,
                        content: ActivityContent(state: contentState, staleDate: nil),
                        pushType: nil
                    )
                } catch {
                    // Live Activities may be disabled or unavailable in Simulator.
                }
            }
        } else if let activity = currentActivity {
            currentActivity = nil
            Task {
                await activity.end(
                    ActivityContent(state: contentState, staleDate: Date().addingTimeInterval(30)),
                    dismissalPolicy: .after(Date().addingTimeInterval(30))
                )
            }
        }
    }

    public func endAll() {
        guard let activity = currentActivity else { return }
        currentActivity = nil
        Task {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
    }
}

/// Lock Screen banner view for a WidgetKit Live Activity extension.
public struct LiveCaptionLockScreenView: View {
    public let attributes: LiveCaptionAttributes
    public let state: LiveCaptionAttributes.ContentState

    public init(attributes: LiveCaptionAttributes, state: LiveCaptionAttributes.ContentState) {
        self.attributes = attributes
        self.state = state
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Circle()
                    .fill(state.recording ? Tokens.vermilion : Tokens.paperDim)
                    .frame(width: 7, height: 7)
                Text(state.recording ? "LIVE · \(attributes.computerName)" : attributes.computerName)
                    .font(.caption.monospaced())
                    .foregroundStyle(Tokens.paperDim)
                    .lineLimit(1)
                Spacer()
                if let started = state.startedAt, state.recording {
                    Text(started, style: .timer)
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(Tokens.paper)
                }
            }

            if !state.text.isEmpty {
                if !state.speakerName.isEmpty {
                    Text(state.speakerName.uppercased())
                        .font(.caption2.monospaced())
                        .foregroundStyle(Tokens.paperDim)
                }
                Text(state.text)
                    .font(.body)
                    .foregroundStyle(Tokens.langColor(state.lang))
                    .lineLimit(2)
            } else {
                Text("Listening for speech…")
                    .font(.subheadline)
                    .foregroundStyle(Tokens.paperDim)
            }
        }
        .padding(14)
        .background(Tokens.sumi)
    }
}
#else
/// No-op controller when ActivityKit is unavailable (macOS / Linux builds).
@MainActor
public final class LiveActivityController {
    public init() {}
    public func handle(ambient: AmbientMessage, computerName: String, sessionTitle: String) {}
    public func endAll() {}
}
#endif
