import SwiftUI
import LmtProtocol
#if canImport(UIKit)
import UIKit
#endif

/// Live editorial caption viewer:
/// large typography on sumi black, Japanese in rose with furigana & romaji, English in sky,
/// bilingual ink waveform meter, auto-follow with "Jump to live", and one-handed bottom thumb dock.
public struct LiveView: View {
    @Bindable var model: AppModel
    @Environment(\.dismiss) private var dismiss

    @State private var following = true
    @State private var feedback = ""
    @State private var copied = false

    private var state: SessionState { model.sessionState }
    private var paragraphs: [Paragraph] { state.paragraphs(maxGap: 2.0) }
    private var activePartials: [(String, String)] {
        state.partial
            .filter { !$0.value.isEmpty }
            .sorted { $0.key < $1.key }
    }
    private var fontSize: CGFloat {
        22.0 * textScales[min(max(model.textScaleIndex, 0), textScales.count - 1)]
    }

    public var body: some View {
        VStack(spacing: 0) {
            topBar
            BilingualLevelMeter(micLevel: state.micLevel, sysLevel: state.sysLevel, recording: state.recording)
                .padding(.horizontal, 16)
                .padding(.bottom, 8)

            ZStack(alignment: .bottom) {
                if paragraphs.isEmpty && activePartials.isEmpty {
                    emptyHint
                } else {
                    transcriptScroll
                }

                VStack(spacing: 8) {
                    if !feedback.isEmpty {
                        Text(feedback)
                            .font(.caption.monospaced())
                            .foregroundStyle(Tokens.paper)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                            .background(Tokens.sumiHigh, in: Capsule())
                            .overlay(Capsule().stroke(Color.white.opacity(Tokens.alphaHairlineStrong), lineWidth: 1))
                    }
                    if !following && (!paragraphs.isEmpty || !activePartials.isEmpty) {
                        Button {
                            following = true
                        } label: {
                            Label("Jump to live", systemImage: "arrow.down")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(Tokens.paper)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 10)
                                .background(Tokens.surfacePill, in: Capsule())
                        }
                    }
                }
                .padding(.bottom, 12)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            if !state.notice.isEmpty {
                Text(state.notice)
                    .font(.footnote)
                    .foregroundStyle(state.noticeIsError ? Tokens.danger : Tokens.paperDim)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 6)
            }

            bottomThumbDock
        }
        .background(Tokens.sumi.ignoresSafeArea())
        .preferredColorScheme(.dark)
    }

    private var topBar: some View {
        HStack(spacing: 12) {
            Button {
                dismiss()
            } label: {
                Image(systemName: "chevron.left")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Tokens.paper)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("Back to Home")

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Circle()
                        .fill(state.recording ? Tokens.vermilion : Tokens.paperDim)
                        .frame(width: 7, height: 7)
                    Text(state.recording ? "LIVE" : "PAUSED")
                        .font(.caption.monospaced().weight(.semibold))
                        .foregroundStyle(state.recording ? Tokens.vermilion : Tokens.paperDim)
                    if state.recording && state.lag > 0.05 {
                        Text(String(format: "· %.1fs lag", state.lag))
                            .font(.caption.monospaced())
                            .foregroundStyle(Tokens.paperDim)
                    }
                }
                Text(state.title.isEmpty ? "Untitled meeting" : state.title)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(Tokens.paper)
                    .lineLimit(1)
            }

            Spacer()

            Text(formatElapsed(state.elapsed))
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(Tokens.paper)
                .padding(.trailing, 4)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
    }

    private var emptyHint: some View {
        VStack(spacing: 10) {
            Text(state.recording ? "Listening…" : "Ready for captions")
                .font(.title3.weight(.medium))
                .foregroundStyle(Tokens.paper)
            Text(state.recording ? "Finished sentences will appear here as people speak." : "Tap Start live below to begin recording on your computer.")
                .font(.subheadline)
                .foregroundStyle(Tokens.paperDim)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 36)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var transcriptScroll: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 24) {
                    let totalSegments = state.segments.count
                    let hasPartial = !activePartials.isEmpty

                    ForEach(paragraphs) { para in
                        VStack(alignment: .leading, spacing: 8) {
                            Text(state.speakerName(para.speaker).uppercased())
                                .font(.caption.monospaced())
                                .foregroundStyle(Tokens.paperDim)

                            ForEach(para.segments) { seg in
                                let idx = state.segments.firstIndex(where: { $0.id == seg.id }) ?? (totalSegments - 1)
                                let fromEnd = (totalSegments - 1 - idx) + (hasPartial ? 1 : 0)
                                let fade = max(0.5, 1.0 - 0.12 * Double(fromEnd))

                                SegmentCaptionView(
                                    segment: seg,
                                    fontSize: fontSize,
                                    showFurigana: model.showFurigana,
                                    showRomaji: model.showRomaji
                                )
                                .opacity(fade)
                            }
                        }
                        .id(para.id)
                    }

                    if !activePartials.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            ForEach(activePartials, id: \.0) { _, text in
                                Text("\(text)▍")
                                    .font(.system(size: fontSize, design: .serif))
                                    .foregroundStyle(Tokens.paperDim)
                            }
                        }
                        .id("partial-anchor")
                    }

                    Color.clear
                        .frame(height: 1)
                        .id("bottom-anchor")
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 16)
            }
            .simultaneousGesture(
                DragGesture().onChanged { _ in
                    following = false
                }
            )
            .onChange(of: state.segments.count) { _, _ in
                if following {
                    withAnimation(.easeOut(duration: 0.2)) {
                        proxy.scrollTo("bottom-anchor", anchor: .bottom)
                    }
                }
            }
            .onChange(of: state.partial) { _, _ in
                if following {
                    proxy.scrollTo("bottom-anchor", anchor: .bottom)
                }
            }
            .onChange(of: following) { _, isFollowing in
                if isFollowing {
                    withAnimation(.easeOut(duration: 0.25)) {
                        proxy.scrollTo("bottom-anchor", anchor: .bottom)
                    }
                }
            }
        }
    }

    private var bottomThumbDock: some View {
        HStack(spacing: 10) {
            if state.recording {
                Button {
                    #if os(iOS)
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    #endif
                    model.stopRecording()
                } label: {
                    HStack {
                        Text("Stop")
                            .font(.headline)
                        Spacer()
                        Circle()
                            .fill(Tokens.sumi)
                            .frame(width: 38, height: 38)
                            .overlay(
                                RoundedRectangle(cornerRadius: 3)
                                    .fill(Tokens.paper)
                                    .frame(width: 13, height: 13)
                            )
                    }
                    .padding(.leading, 22)
                    .padding(.trailing, 10)
                    .frame(height: 60)
                    .background(Tokens.sumiHigh, in: Capsule())
                    .foregroundStyle(Tokens.paper)
                }
            } else {
                let canStart = state.connection == .connected && state.engineStatus == "ready"
                Button {
                    #if os(iOS)
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    #endif
                    model.startRecording()
                } label: {
                    HStack {
                        Text("Start live")
                            .font(.headline)
                        Spacer()
                        Circle()
                            .fill(Color.white)
                            .frame(width: 38, height: 38)
                            .overlay(
                                Circle()
                                    .fill(Tokens.vermilion)
                                    .frame(width: 14, height: 14)
                            )
                    }
                    .padding(.leading, 22)
                    .padding(.trailing, 10)
                    .frame(height: 60)
                    .background(Tokens.vermilion, in: Capsule())
                    .foregroundStyle(Color.white)
                    .opacity(canStart ? 1.0 : 0.4)
                }
                .disabled(!canStart)
            }

            dockIconButton(systemImage: "textformat.size", label: "Text size") {
                let next = (model.textScaleIndex + 1) % textScales.count
                model.textScaleIndex = next
                showTransientFeedback("Text size: \(textScaleNames[next])")
            }

            dockIconButton(
                systemImage: copied ? "checkmark" : "doc.on.doc",
                label: "Copy transcript",
                tint: copied ? Tokens.rose : Tokens.paper
            ) {
                copyTranscript()
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .frame(maxWidth: 560)
    }

    private func dockIconButton(
        systemImage: String,
        label: String,
        tint: Color = Tokens.paper,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.body.weight(.semibold))
                .foregroundStyle(tint)
                .frame(width: 60, height: 60)
                .background(Tokens.sumiHigh, in: Circle())
                .overlay(Circle().stroke(Color.white.opacity(Tokens.alphaHairline), lineWidth: 1))
        }
        .accessibilityLabel(label)
    }

    private func copyTranscript() {
        let text = paragraphs.map { p in
            let header = state.speakerName(p.speaker)
            let body = p.segments.map(\.text).joined(separator: "\n")
            return "\(header)\n\(body)"
        }.joined(separator: "\n\n")

        guard !text.isEmpty else {
            showTransientFeedback("Nothing to copy yet")
            return
        }
        #if os(iOS)
        UIPasteboard.general.string = text
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        #endif
        copied = true
        showTransientFeedback("Copied transcript")
    }

    private func showTransientFeedback(_ msg: String) {
        feedback = msg
        Task {
            try? await Task.sleep(nanoseconds: 1_800_000_000)
            if feedback == msg {
                feedback = ""
                copied = false
            }
        }
    }
}

/// Renders one finalized segment with language-coded ink, Japanese furigana (ruby), and romaji.
public struct SegmentCaptionView: View {
    public let segment: Segment
    public let fontSize: CGFloat
    public let showFurigana: Bool
    public let showRomaji: Bool

    public var body: some View {
        let ink = Tokens.langColor(segment.lang)
        VStack(alignment: .leading, spacing: 4) {
            if segment.lang == "ja", showFurigana, !segment.ruby.isEmpty {
                RubyWrapView(pairs: segment.ruby, fontSize: fontSize, color: ink)
            } else {
                Text(segment.text)
                    .font(.system(size: fontSize, design: .serif))
                    .foregroundStyle(ink)
                    .fixedSize(horizontal: false, vertical: true)
            }

            if segment.lang == "ja", showRomaji, !segment.romaji.isEmpty {
                Text(segment.romaji)
                    .font(.system(size: max(12, fontSize * 0.56), design: .monospaced))
                    .foregroundStyle(Tokens.rose.opacity(0.72))
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

/// Compact ruby (furigana) flow layout that places small kana readings directly above kanji runs.
public struct RubyWrapView: View {
    public let pairs: [[String]]
    public let fontSize: CGFloat
    public let color: Color

    public var body: some View {
        FlowLayout(spacing: 1, lineSpacing: 4) {
            ForEach(Array(pairs.enumerated()), id: \.offset) { _, pair in
                let surface = pair.first ?? ""
                let reading = pair.count > 1 ? pair[1] : ""
                VStack(spacing: 0) {
                    Text(reading.isEmpty ? " " : reading)
                        .font(.system(size: max(9, fontSize * 0.42)))
                        .foregroundStyle(color.opacity(reading.isEmpty ? 0 : 0.78))
                        .lineLimit(1)
                    Text(surface)
                        .font(.system(size: fontSize))
                        .foregroundStyle(color)
                        .lineLimit(1)
                }
            }
        }
    }
}

/// Simple horizontal wrapping `Layout` (iOS 16+) for furigana ruby pairs.
public struct FlowLayout: Layout {
    public var spacing: CGFloat = 2
    public var lineSpacing: CGFloat = 4

    public func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0

        for sub in subviews {
            let size = sub.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + lineSpacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(width: min(maxWidth, x), height: y + rowHeight)
    }

    public func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0

        for sub in subviews {
            let size = sub.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX {
                x = bounds.minX
                y += rowHeight + lineSpacing
                rowHeight = 0
            }
            sub.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

/// Slim bilingual ink waveform meter showing live system & microphone audio loudness.
public struct BilingualLevelMeter: View {
    public let micLevel: Double
    public let sysLevel: Double
    public let recording: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    public var body: some View {
        let bars = 28
        let level = recording ? max(micLevel, sysLevel) : 0.0
        TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: reduceMotion || !recording)) { timeline in
            let t = reduceMotion ? 0.0 : timeline.date.timeIntervalSinceReferenceDate
            Canvas { context, size in
                let gap: CGFloat = 3
                let barW = max(2, (size.width - gap * CGFloat(bars - 1)) / CGFloat(bars))
                let midY = size.height * 0.5
                for i in 0..<bars {
                    let u = Double(i) / Double(bars - 1)
                    let centerWeight = sin(u * .pi)
                    let wave = recording
                        ? (0.25 + 0.75 * abs(sin(t * 4.5 + Double(i) * 0.45))) * max(0.12, level) * centerWeight
                        : 0.08
                    let h = max(3, CGFloat(wave) * size.height)
                    let rect = CGRect(x: CGFloat(i) * (barW + gap), y: midY - h * 0.5, width: barW, height: h)
                    let color: Color = {
                        if !recording { return Tokens.barIdle }
                        if i % 3 == 0 { return Tokens.rose.opacity(0.85) }
                        if i % 3 == 1 { return Tokens.sky.opacity(0.85) }
                        return Tokens.vermilion.opacity(0.9)
                    }()
                    context.fill(Path(roundedRect: rect, cornerRadius: barW * 0.5), with: .color(color))
                }
            }
        }
        .frame(height: 18)
        .accessibilityHidden(true)
    }
}
