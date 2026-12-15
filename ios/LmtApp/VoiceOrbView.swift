import SwiftUI
import LmtProtocol
#if canImport(UIKit)
import UIKit
#endif

/// Stage mood for every `HomeStatus`, mirroring Android `Stage.kt`.
public enum OrbMode: Equatable {
    case idle
    case live
    case outline
    case breathing
    case sunk
    case filling
    case broken
    case off

    public static func from(_ status: HomeStatus) -> OrbMode {
        switch status {
        case .ready: return .idle
        case .recording: return .live
        case .notPaired, .authLost, .certMismatch: return .outline
        case .connecting: return .breathing
        case .unreachable: return .sunk
        case .engineLoading: return .filling
        case .engineError: return .broken
        case .engineOff, .tooNew: return .off
        }
    }
}

/// Interactive Bilingual Voice Orb rendered with SwiftUI `Canvas` + `TimelineView`:
/// three braided voice ribbons (sky EN, rose JA, paper/vermilion ID) flowing inside an
/// obsidian sumi chamber with ambient bloom, concentric live ripples, and orbiting sparks.
public struct VoiceOrbView: View {
    public let mode: OrbMode
    public let audioLevel: Double
    public let accessibilityText: String
    public let onTap: (() -> Void)?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var isPressed = false

    public init(
        mode: OrbMode,
        audioLevel: Double = 0.0,
        accessibilityText: String = "",
        onTap: (() -> Void)? = nil
    ) {
        self.mode = mode
        self.audioLevel = audioLevel
        self.accessibilityText = accessibilityText
        self.onTap = onTap
    }

    private var isLive: Bool { mode == .live }
    private var isOutline: Bool { mode == .outline }
    private var isMuted: Bool { mode == .sunk || mode == .off }
    private var isError: Bool { mode == .broken }
    private var isLoading: Bool { mode == .breathing || mode == .filling }

    private var auraColor: Color {
        if isLive { return Tokens.vermilion }
        if isError { return Color(hex: 0xFF6B6B) }
        if isMuted { return Color(hex: 0x454954) }
        return Tokens.rose
    }

    public var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 60.0, paused: reduceMotion)) { timeline in
            let t = reduceMotion ? 0.9 : timeline.date.timeIntervalSinceReferenceDate
            let phase = (t * (isLive ? (2.0 * .pi / 2.8) : (2.0 * .pi / 6.4)))
                .truncatingRemainder(dividingBy: 2.0 * .pi)
            let orbit = (t * (isLive ? (2.0 * .pi / 8.0) : (2.0 * .pi / 15.0)))
                .truncatingRemainder(dividingBy: 2.0 * .pi)
            let pulsePeriod = isLive ? 1.5 : 2.1
            let pulse = (!reduceMotion && (isLive || isLoading))
                ? (t.truncatingRemainder(dividingBy: pulsePeriod) / pulsePeriod)
                : 0.0
            let clampedLevel = isLive ? min(max(audioLevel, 0.0), 1.0) : 0.0

            Canvas { context, size in
                let cx = size.width * 0.5
                let cy = size.height * 0.5
                let center = CGPoint(x: cx, y: cy)
                let orbR = min(size.width, size.height) * 0.38

                // 1. Ambient outer bloom
                let bloomAlpha: Double = {
                    if isLive { return 0.42 + 0.22 * clampedLevel }
                    if isError { return 0.28 }
                    if isOutline { return 0.14 }
                    if isMuted { return 0.08 }
                    return 0.22
                }()
                let bloomR = orbR * (isLive ? 1.74 : 1.58)
                let bloomRect = CGRect(x: cx - bloomR, y: cy - bloomR, width: bloomR * 2, height: bloomR * 2)
                context.fill(
                    Path(ellipseIn: bloomRect),
                    with: .radialGradient(
                        Gradient(colors: [
                            auraColor.opacity(bloomAlpha),
                            auraColor.opacity(bloomAlpha * 0.22),
                            .clear,
                        ]),
                        center: center,
                        startRadius: 0,
                        endRadius: bloomR
                    )
                )

                // 2. Concentric expanding ripple when live or loading
                if pulse > 0.01 && !reduceMotion {
                    let expand = orbR + orbR * (0.48 * pulse + 0.14 * clampedLevel)
                    let rippleRect = CGRect(x: cx - expand, y: cy - expand, width: expand * 2, height: expand * 2)
                    let rippleColor = isLive ? Tokens.vermilion : Tokens.rose
                    context.stroke(
                        Path(ellipseIn: rippleRect),
                        with: .color(rippleColor.opacity((1.0 - pulse) * (isLive ? 0.55 : 0.32))),
                        lineWidth: 2
                    )
                }

                // 3. Obsidian sound chamber body
                let chamberRect = CGRect(x: cx - orbR, y: cy - orbR, width: orbR * 2, height: orbR * 2)
                let chamberPath = Path(ellipseIn: chamberRect)
                if !isOutline {
                    let bodyTop = isLive ? Color(hex: 0x2A1412) : Color(hex: 0x1A1B21)
                    context.fill(
                        chamberPath,
                        with: .radialGradient(
                            Gradient(colors: [bodyTop, Tokens.sumi]),
                            center: CGPoint(x: cx, y: cy - orbR * 0.25),
                            startRadius: 0,
                            endRadius: orbR * 1.15
                        )
                    )
                }

                // 4. Three braided bilingual voice ribbons clipped inside the orb
                context.drawLayer { layer in
                    layer.clip(to: chamberPath)

                    let baseAmp: Double = {
                        if isMuted { return orbR * 0.03 }
                        if isOutline { return orbR * 0.07 }
                        if isLive { return orbR * (0.20 + 0.24 * clampedLevel) }
                        if isLoading { return orbR * 0.14 }
                        return orbR * 0.13
                    }()

                    let ribbons: [RibbonSpec] = [
                        RibbonSpec(
                            color: isMuted ? Tokens.paperDim.opacity(0.25) : Tokens.sky.opacity(isOutline ? 0.45 : 0.72),
                            freq: 1.6, speed: 1.0, phaseOffset: 2.1, ampScale: 0.85,
                            yShift: orbR * 0.12, strokeWidth: 2.4, fillAlpha: 0.10
                        ),
                        RibbonSpec(
                            color: isMuted ? Tokens.paperDim.opacity(0.30) : Tokens.rose.opacity(isOutline ? 0.55 : 0.85),
                            freq: 2.1, speed: -1.3, phaseOffset: 0.7, ampScale: 1.05,
                            yShift: -orbR * 0.06, strokeWidth: 2.8, fillAlpha: 0.13
                        ),
                        RibbonSpec(
                            color: {
                                if isMuted { return Tokens.paperDim.opacity(0.35) }
                                if isLive { return Tokens.vermilion.opacity(0.95) }
                                if isError { return Color(hex: 0xFF8A80) }
                                return Tokens.paper.opacity(isOutline ? 0.60 : 0.92)
                            }(),
                            freq: 2.6, speed: 1.6, phaseOffset: 0.0, ampScale: 0.95,
                            yShift: 0.0, strokeWidth: 3.2, fillAlpha: 0.12
                        ),
                    ]

                    let steps = 56
                    let left = cx - orbR
                    let span = orbR * 2.0

                    for r in ribbons {
                        var wave = Path()
                        var fill = Path()
                        for i in 0...steps {
                            let u = Double(i) / Double(steps)
                            let x = left + u * span
                            // Smooth Hann window tapers each ribbon neatly into the orb rim.
                            let s = sin(u * .pi)
                            let env = s * s
                            let y = cy + r.yShift + sin(u * .pi * 2.0 * r.freq + phase * r.speed + r.phaseOffset) * baseAmp * r.ampScale * env
                            let pt = CGPoint(x: x, y: y)
                            if i == 0 {
                                wave.move(to: pt)
                                fill.move(to: CGPoint(x: x, y: cy + orbR))
                                fill.addLine(to: pt)
                            } else {
                                wave.addLine(to: pt)
                                fill.addLine(to: pt)
                            }
                        }
                        fill.addLine(to: CGPoint(x: left + span, y: cy + orbR))
                        fill.closeSubpath()

                        if !isOutline && !isMuted {
                            layer.fill(
                                fill,
                                with: .linearGradient(
                                    Gradient(colors: [r.color.opacity(r.fillAlpha), .clear]),
                                    startPoint: CGPoint(x: cx, y: cy - orbR * 0.4),
                                    endPoint: CGPoint(x: cx, y: cy + orbR)
                                )
                            )
                        }
                        layer.stroke(
                            wave,
                            with: .color(r.color),
                            style: StrokeStyle(lineWidth: r.strokeWidth, lineCap: .round, lineJoin: .round)
                        )
                    }

                    // Subtle top glass rim specular highlight
                    if !isOutline {
                        layer.fill(
                            chamberPath,
                            with: .linearGradient(
                                Gradient(colors: [Color.white.opacity(0.10), .clear]),
                                startPoint: CGPoint(x: cx, y: cy - orbR),
                                endPoint: CGPoint(x: cx, y: cy)
                            )
                        )
                    }
                }

                // 5. Crisp orb border ring
                if isOutline {
                    context.stroke(
                        chamberPath,
                        with: .color(Tokens.domeLine.opacity(0.85)),
                        style: StrokeStyle(lineWidth: 2, dash: [10, 8])
                    )
                } else {
                    let ringColors: [Color] = isLive
                        ? [Tokens.vermilion, Tokens.rose, Tokens.vermilion.opacity(0.8), Tokens.vermilion]
                        : [Tokens.rose.opacity(0.65), Tokens.sky.opacity(0.55), Tokens.paper.opacity(0.35), Tokens.rose.opacity(0.65)]
                    context.stroke(
                        chamberPath,
                        with: .conicGradient(Gradient(colors: ringColors), center: center),
                        lineWidth: isLive ? 2.6 : 1.6
                    )
                }

                // 6. Three orbiting language sparks (rose JA, sky EN, paper/vermilion ID)
                if !isMuted {
                    let sparks: [(Double, Color, CGFloat)] = [
                        (0.0, Tokens.rose, 4.5),
                        (2.1, Tokens.sky, 4.0),
                        (4.2, isLive ? Tokens.vermilion : Tokens.paper, 3.8),
                    ]
                    for (offset, color, radius) in sparks {
                        let angle = orbit + offset
                        let dist = orbR * (1.16 + 0.05 * sin(angle * 2.0))
                        let sx = cx + cos(angle) * dist
                        let sy = cy + sin(angle) * dist * 0.92
                        let alpha: Double = isOutline ? 0.45 : (isLive ? 0.95 : 0.72)
                        let glowR = radius * 2.8
                        let glowRect = CGRect(x: sx - glowR, y: sy - glowR, width: glowR * 2, height: glowR * 2)
                        context.fill(
                            Path(ellipseIn: glowRect),
                            with: .radialGradient(
                                Gradient(colors: [color.opacity(alpha * 0.5), .clear]),
                                center: CGPoint(x: sx, y: sy),
                                startRadius: 0,
                                endRadius: glowR
                            )
                        )
                        let dotRect = CGRect(x: sx - radius, y: sy - radius, width: radius * 2, height: radius * 2)
                        context.fill(Path(ellipseIn: dotRect), with: .color(color.opacity(alpha)))
                    }
                }
            }
        }
        .aspectRatio(1.12, contentMode: .fit)
        .scaleEffect(isPressed ? 0.93 : 1.0)
        .animation(reduceMotion ? nil : .spring(response: 0.25, dampingFraction: 0.55), value: isPressed)
        .contentShape(Circle())
        .onTapGesture {
            guard let onTap else { return }
            #if os(iOS)
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            #endif
            onTap()
        }
        .onLongPressGesture(minimumDuration: .infinity, pressing: { pressing in
            if onTap != nil { isPressed = pressing }
        }, perform: {})
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityText)
        .accessibilityAddTraits(onTap != nil ? .isButton : [])
    }
}

private struct RibbonSpec {
    let color: Color
    let freq: Double
    let speed: Double
    let phaseOffset: Double
    let ampScale: Double
    let yShift: Double
    let strokeWidth: CGFloat
    let fillAlpha: Double
}
