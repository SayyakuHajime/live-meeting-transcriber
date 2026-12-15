import SwiftUI
import LmtProtocol

public struct SettingsView: View {
    @Bindable var model: AppModel
    @State private var confirmUnpair = false

    public var body: some View {
        NavigationStack {
            List {
                Section {
                    if let pairing = model.pairing {
                        LabeledContent("Computer", value: pairing.name.isEmpty ? pairing.host : pairing.name)
                        LabeledContent("Address", value: pairing.host)
                        LabeledContent("Transport", value: transportLabel(for: pairing.host))
                        if let fp = pairing.fingerprint {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("Pinned TLS fingerprint")
                                    .font(.caption.monospaced())
                                    .foregroundStyle(Tokens.paperDim)
                                Text(groupFingerprint(fp))
                                    .font(.caption.monospaced())
                                    .foregroundStyle(Tokens.paper)
                                    .textSelection(.enabled)
                            }
                            .padding(.vertical, 4)
                        } else {
                            LabeledContent("TLS", value: "Unencrypted (--no-tls)")
                                .foregroundStyle(Tokens.danger)
                        }
                        Button("Re-pair with QR code") {
                            model.pendingDeepLink = nil
                            model.showPairSheet = true
                        }
                        .foregroundStyle(Tokens.rose)

                        Button("Forget computer", role: .destructive) {
                            confirmUnpair = true
                        }
                    } else {
                        Text("Not paired with a computer")
                            .foregroundStyle(Tokens.paperDim)
                        Button("Pair with your computer") {
                            model.pendingDeepLink = nil
                            model.showPairSheet = true
                        }
                        .foregroundStyle(Tokens.rose)
                    }
                } header: {
                    Text("Connection")
                }
                .listRowBackground(Tokens.sumiRaised)

                Section {
                    Picker("Caption text size", selection: $model.textScaleIndex) {
                        ForEach(Array(textScaleNames.enumerated()), id: \.offset) { idx, name in
                            Text(name.capitalized).tag(idx)
                        }
                    }
                    Toggle("Japanese furigana", isOn: $model.showFurigana)
                        .tint(Tokens.rose)
                    Toggle("Japanese romaji", isOn: $model.showRomaji)
                        .tint(Tokens.rose)
                } header: {
                    Text("Captions")
                }
                .listRowBackground(Tokens.sumiRaised)

                Section {
                    LabeledContent("Protocol", value: "v\(supportedProtocolVersion)")
                    if !model.sessionState.language.isEmpty {
                        LabeledContent("Engine language", value: languageLabel(model.sessionState.language))
                    }
                } header: {
                    Text("About")
                }
                .listRowBackground(Tokens.sumiRaised)
            }
            .scrollContentBackground(.hidden)
            .background(Tokens.sumi.ignoresSafeArea())
            .navigationTitle("Settings")
            .toolbarColorScheme(.dark, for: .navigationBar)
            .confirmationDialog(
                "Forget this computer?",
                isPresented: $confirmUnpair,
                titleVisibility: .visible
            ) {
                Button("Forget computer", role: .destructive) {
                    model.unpair()
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("This removes the saved device token and pinned TLS fingerprint from this iPhone.")
            }
        }
    }
}
