import SwiftUI
import LmtProtocol

public struct MeetingsView: View {
    @Bindable var model: AppModel

    public var body: some View {
        NavigationStack {
            Group {
                if model.pairing == nil {
                    emptyUnpaired
                } else if model.sessionsLoading && model.sessions.isEmpty {
                    ProgressView("Loading meetings…")
                        .tint(Tokens.rose)
                        .foregroundStyle(Tokens.paperDim)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if !model.sessionsError.isEmpty && model.sessions.isEmpty {
                    errorState
                } else if model.sessions.isEmpty {
                    emptyMeetings
                } else {
                    sessionsList
                }
            }
            .background(Tokens.sumi.ignoresSafeArea())
            .navigationTitle("Meetings")
            .toolbarColorScheme(.dark, for: .navigationBar)
            .refreshable {
                await model.refreshSessions()
            }
            .task {
                if model.pairing != nil && model.sessions.isEmpty {
                    await model.refreshSessions()
                }
            }
        }
    }

    private var emptyUnpaired: some View {
        VStack(spacing: 14) {
            Text("Pair with your computer")
                .font(.title3.weight(.semibold))
                .foregroundStyle(Tokens.paper)
            Text("Saved transcripts live on your computer. Pair to browse and export them here.")
                .font(.subheadline)
                .foregroundStyle(Tokens.paperDim)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 32)
            Button("Pair now") {
                model.pendingDeepLink = nil
                model.showPairSheet = true
            }
            .font(.subheadline.weight(.semibold))
            .padding(.horizontal, 20)
            .frame(minHeight: 44)
            .background(Tokens.paper, in: Capsule())
            .foregroundStyle(Tokens.inkOnLight)
            .padding(.top, 4)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var emptyMeetings: some View {
        VStack(spacing: 10) {
            Text("No meetings yet")
                .font(.title3.weight(.semibold))
                .foregroundStyle(Tokens.paper)
            Text("Finished recordings from your computer will appear here.")
                .font(.subheadline)
                .foregroundStyle(Tokens.paperDim)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 32)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var errorState: some View {
        VStack(spacing: 12) {
            Text("Couldn't load meetings")
                .font(.title3.weight(.semibold))
                .foregroundStyle(Tokens.paper)
            Text(model.sessionsError)
                .font(.subheadline)
                .foregroundStyle(Tokens.paperDim)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 32)
            Button("Retry") {
                Task { await model.refreshSessions() }
            }
            .font(.subheadline.weight(.semibold))
            .padding(.horizontal, 20)
            .frame(minHeight: 44)
            .background(Tokens.sumiHigh, in: Capsule())
            .foregroundStyle(Tokens.paper)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var sessionsList: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(model.sessions) { item in
                    NavigationLink {
                        MeetingDetailView(model: model, summary: item)
                    } label: {
                        sessionRow(item)
                    }
                    .buttonStyle(.plain)

                    Rectangle()
                        .fill(Color.white.opacity(Tokens.alphaHairline))
                        .frame(height: 1)
                        .padding(.leading, 20)
                }
            }
        }
    }

    private func sessionRow(_ item: SessionSummary) -> some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    if item.live {
                        Text("LIVE")
                            .font(.caption2.monospaced().weight(.bold))
                            .foregroundStyle(Tokens.vermilion)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Tokens.vermilion.opacity(0.16), in: Capsule())
                    }
                    Text(item.title.isEmpty ? "Untitled meeting" : item.title)
                        .font(.headline)
                        .foregroundStyle(Tokens.paper)
                        .lineLimit(1)
                }

                Text("\(formatSessionDate(item.startedAt)) · \(formatDuration(item.duration))")
                    .font(.subheadline)
                    .foregroundStyle(Tokens.paperDim)

                HStack(spacing: 10) {
                    Text("\(item.words) words")
                    Text("·")
                    Text("\(item.segments) lines")
                    if !item.languages.isEmpty {
                        Text("·")
                        Text(item.languages.map { $0.uppercased() }.joined(separator: " / "))
                    }
                }
                .font(.caption.monospaced())
                .foregroundStyle(Tokens.paperDim.opacity(0.85))
            }

            Spacer()

            Image(systemName: "chevron.right")
                .font(.caption.weight(.semibold))
                .foregroundStyle(Tokens.paperDim)
                .padding(.top, 4)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
        .contentShape(Rectangle())
    }
}
