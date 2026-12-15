// GENERATED from design/tokens.json by tools/gen_tokens.py. Do not edit by hand.
import SwiftUI

public enum Tokens {
    public static let surface = Color(hex: 0x101218)
    public static let surfaceRaised = Color(hex: 0x1B1D24)
    public static let surfacePill = Color(hex: 0x2B2E38)
    public static let surfacePillHover = Color(hex: 0x363A46)
    public static let ink = Color(hex: 0xF3F4F6)
    public static let inkOnLight = Color(hex: 0x121214)
    public static let muted = Color(hex: 0x9CA3AF)
    public static let danger = Color(hex: 0xF87171)
    public static let dangerTint = Color(hex: 0xEF4444)
    public static let statusLive = Color(hex: 0xEF4444)
    public static let statusReady = Color(hex: 0x34D399)
    public static let statusLoading = Color(hex: 0xF2B84D)
    public static let statusError = Color(hex: 0xF87171)
    public static let speakerYou = Color(hex: 0x34D399)
    public static let speakerOthers = Color(hex: 0x60A5FA)
    public static let langJa = Color(hex: 0xFCA5A5)
    public static let langEn = Color(hex: 0x93C5FD)
    public static let sumi = Color(hex: 0x0E0F13)
    public static let sumiRaised = Color(hex: 0x17181E)
    public static let sumiHigh = Color(hex: 0x22242B)
    public static let paper = Color(hex: 0xF3F0EA)
    public static let paperDim = Color(hex: 0xA3A19B)
    public static let vermilion = Color(hex: 0xF0483E)
    public static let domeDim = Color(hex: 0x3A1618)
    public static let domeLine = Color(hex: 0xA5444A)
    public static let barIdle = Color(hex: 0x2A2D36)
    public static let rose = Color(hex: 0xF5B8B0)
    public static let sky = Color(hex: 0x9CC4F2)
    public static let speakerPalette: [Color] = [Color(hex: 0x6FB4EE), Color(hex: 0xB6A0F2), Color(hex: 0xEE93B8), Color(hex: 0xD9C473), Color(hex: 0x77CC9F), Color(hex: 0xF0A06E), Color(hex: 0x7FD0D6)]
    public static let alphaHairline: Double = 0.1
    public static let alphaHairlineStrong: Double = 0.12
    public static let alphaGhostHover: Double = 0.1
    public static let alphaPillFill: Double = 0.07
    public static let alphaDragHandle: Double = 0.22
    public static let alphaScroller: Double = 0.28
    public static let alphaDangerTint: Double = 0.16
    public static let radiusWindow: CGFloat = 16
    public static let radiusCard: CGFloat = 12
    public static let radiusPill: CGFloat = 999
    public static let typeBody: CGFloat = 15.0
    public static let typeHeader: CGFloat = 13.0
    public static let typeSpeakerLabel: CGFloat = 12.0
    public static let typeCaption: CGFloat = 11.0
    public static let typeLineHeight: CGFloat = 1.5

    public static func langColor(_ lang: String) -> Color {
        switch lang {
        case "ja": return rose
        case "en": return sky
        default: return paper
        }
    }
}

public extension Color {
    init(hex: UInt32, opacity: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }
}
