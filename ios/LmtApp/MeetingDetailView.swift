import SwiftUI
import LmtProtocol

public struct MeetingDetailView: View {
    @Bindable var model: AppModel
    public let summary: SessionSummary

    @State private var snapshot: SessionSnapshot?
    @State private var loading = true
    @State private var errorMessage = ""
    @State private var searchQuery = ""
    @State private var exportText: String?
    @State private var exportFormat = "md"
    @State private var exporting = false

    private var fontSize: CGFloat {
        18.0 * textScales[min(max(model.textScaleIndex, 0), textScales.count - 1)]
    }

    public var body: some View {
        Group {
            if loading {
                ProgressView("Loading transcript…")
                    .tint(Tokens.rose)
                    .foregroundStyle(Tokens.paperDim)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if !errorMessage.isEmpty {
                VStack(spacing: 12) {
                    Text("Couldn't open meeting")
                        .font(.headline)
                        .foregroundStyle(Tokens.paper)
                    Text(errorMessage)
                        .font(.subheadline)
                        .foregroundStyle(Tokens.paperDim)
                        .multilineTextAlignment(.center)
                    Button("Retry") {
                        Task { await load() }
                    }
                    .padding(.horizontal, 18)
                    .frame(minHeight: 44)
                    .background(Tokens.sumiHigh, in: Capsule())
                    .foregroundStyle(Tokens.paper)
                }
                .padding(24)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let snapshot {
                transcriptContent(snapshot)
            }
        }
        .background(Tokens.sumi.ignoresSafeArea())
        .navigationTitle(summary.title.isEmpty ? "Untitled meeting" : summary.title)
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $searchQuery, prompt: "Search transcript")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button("Export Markdown (.md)") { Task { await runExport("md") } }
                    Button("Export Plain Text (.txt)") { Task { await runExport("txt") } }
                    Button("Export Subtitles (.srt)") { Task { await runExport("srt") } }
                    Button("Export JSON (.json)") { Task { await runExport("json") } }
                } label: {
                    if exporting {
                        ProgressView().tint(Tokens.paper)
                    } else {
                        Image(systemName: "square.and.arrow.up")
                            .foregroundStyle(Tokens.paper)
                    }
                }
            }
        }
        .sheet(isPresented: Binding(
            get: { exportText != nil },
            set: { if !$0 { exportText = nil } }
        )) {
            if let text = exportText {
                NavigationStack {
                    ScrollView {
                        Text(text)
                            .font(.system(.footnote, design: .monospaced))
                            .foregroundStyle(Tokens.paper)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(16)
                            .textSelection(.enabled)
                    }
                    .background(Tokens.sumi.ignoresSafeArea())
                    .navigationTitle("Export (\(exportFormat.uppercased()))")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .topBarLeading) {
                            Button("Done") { exportText = nil }
                        }
                        ToolbarItem(placement: .topBarTrailing) {
                            ShareLink(item: text) {
                                Label("Share", systemImage: "square.and.arrow.up")
                            }
                        }
                    }
                }
                .preferredColorScheme(.dark)
            }
        }
        .task { await load() }
    }

    private func transcriptContent(_ snap: SessionSnapshot) -> some View {
        let filteredSegments: [Segment] = {
            let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !q.isEmpty else { return snap.segments }
            return snap.segments.filter {
                $0.text.localizedCaseInsensitiveContains(q)
                    || $0.romaji.localizedCaseInsensitiveContains(q)
            }
        }()
        let tempState = SessionState(
            segments: filteredSegments,
            names: snap.names
        )
        let paragraphs = tempState.paragraphs(maxGap: 2.0)

        return ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                HStack(spacing: 10) {
                    Text(formatSessionDate(summary.startedAt))
                    Text("·")
                    Text(formatDuration(summary.duration))
                    Text("·")
                    Text("\(summary.words) words")
                }
                .font(.caption.monospaced())
                .foregroundStyle(Tokens.paperDim)

                Rectangle()
                    .fill(Color.white.opacity(Tokens.alphaHairline))
                    .frame(height: 1)

                if paragraphs.isEmpty {
                    Text(searchQuery.isEmpty ? "No transcript segments recorded." : "No matching lines.")
                        .font(.subheadline)
                        .foregroundStyle(Tokens.paperDim)
                        .padding(.top, 12)
                } else {
                    ForEach(paragraphs) { para in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text(tempState.speakerName(para.speaker).uppercased())
                                    .font(.caption.monospaced())
                                    .foregroundStyle(Tokens.paperDim)
                                if let firstStart = para.segments.first?.start {
                                    Text(formatElapsed(firstStart))
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(Tokens.paperDim.opacity(0.65))
                                }
                            }
                            ForEach(para.segments) { seg in
                                SegmentCaptionView(
                                    segment: seg,
                                    fontSize: fontSize,
                                    showFurigana: model.showFurigana,
                                    showRomaji: model.showRomaji
                                )
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 16)
        }
    }

    private func load() async {
        loading = true
        errorMessage = ""
        defer { loading = false }
        let res = await model.fetchSession(id: summary.id)
        switch res {
        case let .ok(snap):
            snapshot = snap
        case .unauthorized:
            model.authLost = true
            errorMessage = "Pairing was removed on the computer."
        case .certMismatch:
            model.certMismatch = true
            errorMessage = "Computer certificate changed. Pair again to continue."
        case let .failed(msg, _):
            errorMessage = msg
        }
    }

    private func runExport(_ fmt: String) async {
        exporting = true
        exportFormat = fmt
        defer { exporting = false }
        let res = await model.exportSession(id: summary.id, format: fmt)
        if case let .ok(text) = res {
            exportText = text
        }
    }
}
