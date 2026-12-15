import SwiftUI
import LmtProtocol
#if canImport(AVFoundation) && os(iOS)
import AVFoundation
#endif
#if canImport(UIKit)
import UIKit
#endif

/// Pairing flow: QR code scanner (`lmt://pair?...&fp=...`) or manual entry with explicit
/// SHA-256 TLS fingerprint verification before sending the one-time pairing code.
public struct PairView: View {
    @Bindable var model: AppModel
    public let initialLink: PairLink?

    @Environment(\.dismiss) private var dismiss

    @State private var host: String
    @State private var code: String
    @State private var serverId: String?
    @State private var fingerprint: String?
    @State private var pendingFingerprint: String?
    @State private var pendingPlainHttp = false
    @State private var busy = false
    @State private var errorMessage = ""
    @State private var showScanner = false

    public init(model: AppModel, initialLink: PairLink? = nil) {
        self.model = model
        self.initialLink = initialLink
        _host = State(initialValue: initialLink?.host ?? "")
        _code = State(initialValue: initialLink?.code ?? "")
        _serverId = State(initialValue: initialLink?.serverId)
        _fingerprint = State(initialValue: initialLink?.fingerprint)
    }

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    if let link = initialLink {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("DEEP LINK PAIRING REQUEST")
                                .font(.caption.monospaced())
                                .foregroundStyle(Tokens.rose)
                            Text("Only continue if you opened this link from your own computer's pairing screen. Address: \(link.host)")
                                .font(.subheadline)
                                .foregroundStyle(Tokens.paper)
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .overlay(
                            RoundedRectangle(cornerRadius: Tokens.radiusCard)
                                .stroke(Tokens.rose.opacity(0.5), lineWidth: 1)
                        )
                    }

                    Text("On your computer, open Live Transcriber Settings and press Pair phone. Scan the QR code or type the address and code.")
                        .font(.body)
                        .foregroundStyle(Tokens.paperDim)

                    Button {
                        showScanner = true
                    } label: {
                        Label(busy ? "Pairing…" : "Scan QR code", systemImage: "qrcode.viewfinder")
                            .font(.body.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 52)
                            .background(Tokens.paper, in: Capsule())
                            .foregroundStyle(Tokens.inkOnLight)
                    }
                    .disabled(busy)

                    VStack(alignment: .leading, spacing: 8) {
                        Text("OR TYPE IT")
                            .font(.caption.monospaced())
                            .foregroundStyle(Tokens.rose)
                        Rectangle()
                            .fill(Color.white.opacity(Tokens.alphaHairline))
                            .frame(height: 1)
                    }
                    .padding(.top, 6)

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Computer address")
                            .font(.caption.monospaced())
                            .foregroundStyle(Tokens.paperDim)
                        TextField("192.168.1.20:8700", text: $host)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.URL)
                            .padding(14)
                            .background(Tokens.sumiRaised, in: RoundedRectangle(cornerRadius: Tokens.radiusCard))
                            .foregroundStyle(Tokens.paper)
                            .onChange(of: host) { _, _ in
                                fingerprint = nil
                                pendingFingerprint = nil
                                pendingPlainHttp = false
                            }
                        Text("Shown on the pairing screen. A Tailscale address works too.")
                            .font(.caption)
                            .foregroundStyle(Tokens.paperDim)
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Pairing code")
                            .font(.caption.monospaced())
                            .foregroundStyle(Tokens.paperDim)
                        TextField("ABCD-EFGH", text: $code)
                            .font(.body.monospaced())
                            .textInputAutocapitalization(.characters)
                            .autocorrectionDisabled()
                            .padding(14)
                            .background(Tokens.sumiRaised, in: RoundedRectangle(cornerRadius: Tokens.radiusCard))
                            .foregroundStyle(Tokens.paper)
                            .onChange(of: code) { _, newValue in
                                let normalized = normalizeCode(newValue)
                                if normalized != newValue { code = normalized }
                            }
                    }

                    if let fp = pendingFingerprint {
                        fingerprintConfirmCard(fp)
                    }

                    if pendingPlainHttp {
                        plainHttpWarningCard
                    }

                    if !errorMessage.isEmpty {
                        Text(errorMessage)
                            .font(.subheadline)
                            .foregroundStyle(Tokens.danger)
                    }

                    if pendingFingerprint == nil && !pendingPlainHttp {
                        Button {
                            submit(host: host, code: code, serverId: serverId, fingerprint: fingerprint)
                        } label: {
                            HStack {
                                if busy { ProgressView().tint(Tokens.paper) }
                                Text(busy ? "Connecting…" : "Pair")
                                    .font(.body.weight(.semibold))
                            }
                            .frame(maxWidth: .infinity, minHeight: 52)
                            .background(Tokens.sumiHigh, in: Capsule())
                            .foregroundStyle(Tokens.paper)
                        }
                        .disabled(busy || host.trimmingCharacters(in: .whitespaces).isEmpty || code.isEmpty)
                    }
                }
                .padding(20)
            }
            .background(Tokens.sumi.ignoresSafeArea())
            .navigationTitle("Pair with computer")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel") { dismiss() }
                        .foregroundStyle(Tokens.paperDim)
                }
            }
            .sheet(isPresented: $showScanner) {
                QrScannerSheet { scannedText in
                    showScanner = false
                    if let link = PairLink.parse(scannedText) {
                        host = link.host
                        code = link.code
                        serverId = link.serverId
                        fingerprint = link.fingerprint
                        pendingFingerprint = nil
                        pendingPlainHttp = false
                        errorMessage = ""
                        submit(host: link.host, code: link.code, serverId: link.serverId, fingerprint: link.fingerprint)
                    } else {
                        errorMessage = "That QR code is not a valid Live Transcriber pairing link."
                    }
                }
            }
        }
        .preferredColorScheme(.dark)
    }

    private func fingerprintConfirmCard(_ fp: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("CONFIRM SECURITY FINGERPRINT")
                .font(.caption.monospaced())
                .foregroundStyle(Tokens.rose)
            Text("Check that this matches the fingerprint shown on your computer's pairing screen before continuing:")
                .font(.subheadline)
                .foregroundStyle(Tokens.paperDim)
            Text(groupFingerprint(fp))
                .font(.footnote.monospaced())
                .foregroundStyle(Tokens.paper)
                .textSelection(.enabled)
            HStack(spacing: 10) {
                Button("Matches — Pair") {
                    pendingFingerprint = nil
                    fingerprint = fp
                    sendPair(host: host, code: code, serverId: serverId, fingerprint: fp)
                }
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(Tokens.paper, in: Capsule())
                .foregroundStyle(Tokens.inkOnLight)

                Button("Cancel") {
                    pendingFingerprint = nil
                }
                .font(.subheadline.weight(.medium))
                .padding(.horizontal, 18)
                .frame(minHeight: 48)
                .background(Tokens.sumiHigh, in: Capsule())
                .foregroundStyle(Tokens.paper)
            }
        }
        .padding(16)
        .overlay(
            RoundedRectangle(cornerRadius: Tokens.radiusCard)
                .stroke(Tokens.rose.opacity(0.6), lineWidth: 1)
        )
    }

    private var plainHttpWarningCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("UNENCRYPTED CONNECTION")
                .font(.caption.monospaced())
                .foregroundStyle(Tokens.danger)
            Text("This computer is running with --no-tls. Captions and pairing codes are not encrypted on the network.")
                .font(.subheadline)
                .foregroundStyle(Tokens.paperDim)
            HStack(spacing: 10) {
                Button("Continue anyway") {
                    pendingPlainHttp = false
                    sendPair(host: host, code: code, serverId: serverId, fingerprint: nil)
                }
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(Tokens.sumiHigh, in: Capsule())
                .foregroundStyle(Tokens.paper)

                Button("Cancel") {
                    pendingPlainHttp = false
                }
                .font(.subheadline)
                .padding(.horizontal, 18)
                .frame(minHeight: 48)
                .foregroundStyle(Tokens.paperDim)
            }
        }
        .padding(16)
        .overlay(
            RoundedRectangle(cornerRadius: Tokens.radiusCard)
                .stroke(Tokens.danger.opacity(0.6), lineWidth: 1)
        )
    }

    private func submit(host: String, code: String, serverId: String?, fingerprint: String?) {
        guard !busy else { return }
        if let fingerprint {
            sendPair(host: host, code: code, serverId: serverId, fingerprint: fingerprint)
            return
        }
        busy = true
        errorMessage = ""
        pendingFingerprint = nil
        pendingPlainHttp = false
        Task {
            let probe = await model.probe(host: host)
            busy = false
            switch probe {
            case let .tls(fp):
                pendingFingerprint = fp
            case .plainHttp:
                pendingPlainHttp = true
            case let .failed(msg):
                errorMessage = msg
            }
        }
    }

    private func sendPair(host: String, code: String, serverId: String?, fingerprint: String?) {
        busy = true
        errorMessage = ""
        Task {
            let outcome = await model.pair(host: host, code: code, serverId: serverId, fingerprint: fingerprint)
            busy = false
            switch outcome {
            case .success:
                dismiss()
            case let .failed(msg):
                errorMessage = msg
            }
        }
    }
}

/// Camera QR scanner sheet using AVFoundation on iOS.
private struct QrScannerSheet: View {
    let onCode: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ZStack {
                #if canImport(AVFoundation) && os(iOS)
                CameraQrPreview(onCode: onCode)
                    .ignoresSafeArea()
                #else
                Text("QR scanning requires an iOS device with a camera.")
                    .foregroundStyle(Tokens.paperDim)
                    .padding()
                #endif

                RoundedRectangle(cornerRadius: 20)
                    .stroke(Tokens.rose, lineWidth: 2)
                    .frame(width: 240, height: 240)
            }
            .background(Tokens.sumi.ignoresSafeArea())
            .navigationTitle("Scan pairing QR")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .preferredColorScheme(.dark)
    }
}

#if canImport(AVFoundation) && os(iOS)
private struct CameraQrPreview: UIViewControllerRepresentable {
    let onCode: (String) -> Void

    func makeUIViewController(context: Context) -> QrScannerViewController {
        let vc = QrScannerViewController()
        vc.onCode = onCode
        return vc
    }

    func updateUIViewController(_ uiViewController: QrScannerViewController, context: Context) {}
}

private final class QrScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onCode: ((String) -> Void)?
    private let session = AVCaptureSession()
    private var delivered = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input)
        else { return }
        session.addInput(input)

        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else { return }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        output.metadataObjectTypes = [.qr]

        let preview = AVCaptureVideoPreviewLayer(session: session)
        preview.frame = view.bounds
        preview.videoGravity = .resizeAspectFill
        view.layer.addSublayer(preview)

        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            self?.session.startRunning()
        }
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if session.isRunning {
            DispatchQueue.global(qos: .userInitiated).async { [weak self] in
                self?.session.stopRunning()
            }
        }
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard !delivered,
              let obj = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let value = obj.stringValue
        else { return }
        delivered = true
        session.stopRunning()
        onCode?(value)
    }
}
#endif
