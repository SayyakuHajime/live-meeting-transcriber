"""Generate platform token files from design/tokens.json.

    python tools/gen_tokens.py          # rewrite Rust, Kotlin, and Swift token files
    python tools/gen_tokens.py --check  # exit 1 if any generated file is out of date

Generates Rust (overlay), Kotlin (Android app), and Swift (iOS app).
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "design" / "tokens.json"
RUST = ROOT / "overlay" / "src" / "tokens.rs"
KOTLIN = ROOT / "android" / "app" / "src" / "main" / "kotlin" / "lmt" / "app" / "ui" / "Tokens.kt"
SWIFT = ROOT / "ios" / "LmtApp" / "Tokens.swift"


def rgb(hex_: str) -> tuple[int, int, int]:
    h = hex_.lstrip("#")
    return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)


def rust(tokens: dict) -> str:
    out = ["// GENERATED from design/tokens.json by tools/gen_tokens.py. Do not edit by hand.",
           "#![allow(dead_code)]", "use iced::Color;", ""]
    for name, spec in tokens["color"].items():
        r, g, b = rgb(spec["value"])
        out.append(f"pub const {name.upper()}: Color = Color::from_rgb8(0x{r:02X}, 0x{g:02X}, 0x{b:02X});")
    out.append("")
    pal = ", ".join("0x%02X%02X%02X" % rgb(c) for c in tokens["speaker_palette"])
    out.append(f"pub const SPEAKER_PALETTE: [u32; {len(tokens['speaker_palette'])}] = [{pal}];")
    out.append("")
    for name, v in tokens["alpha"].items():
        out.append(f"pub const ALPHA_{name.upper()}: f32 = {float(v)!r};")
    for name, v in tokens["radius"].items():
        out.append(f"pub const RADIUS_{name.upper()}: f32 = {float(v)!r};")
    for name, v in tokens["type"].items():
        out.append(f"pub const TYPE_{name.upper()}: f32 = {float(v)!r};")
    out.append("")
    r, g, b = rgb(tokens["color"]["surface"]["value"])
    out.append("/// Window surface at the given opacity.")
    out.append("pub fn surface_at(alpha: f32) -> Color {")
    out.append(f"    Color::from_rgba8(0x{r:02X}, 0x{g:02X}, 0x{b:02X}, alpha)")
    out.append("}")
    return "\n".join(out) + "\n"


def kotlin(tokens: dict) -> str:
    def camel(k: str) -> str:
        parts = k.split("_")
        return parts[0] + "".join(p.capitalize() for p in parts[1:])

    def cap(k: str) -> str:
        return "".join(p.capitalize() for p in k.split("_"))

    out = ["// GENERATED from design/tokens.json by tools/gen_tokens.py. Do not edit by hand.",
           "package lmt.app.ui", "", "import androidx.compose.ui.graphics.Color", "", "object Tokens {"]
    for name, spec in tokens["color"].items():
        out.append(f"    val {camel(name)} = Color(0xFF{spec['value'].lstrip('#').upper()})")
    pal = ", ".join(f"Color(0xFF{c.lstrip('#').upper()})" for c in tokens["speaker_palette"])
    out.append(f"    val speakerPalette = listOf({pal})")
    for name, v in tokens["alpha"].items():
        out.append(f"    const val alpha{cap(name)} = {float(v)!r}f")
    for name, v in tokens["radius"].items():
        out.append(f"    const val radius{cap(name)} = {int(v)}")
    for name, v in tokens["type"].items():
        out.append(f"    const val type{cap(name)} = {float(v)!r}f")
    out.append("}")
    return "\n".join(out) + "\n"


def swift(tokens: dict) -> str:
    def camel(k: str) -> str:
        parts = k.split("_")
        return parts[0] + "".join(p.capitalize() for p in parts[1:])

    def cap(k: str) -> str:
        return "".join(p.capitalize() for p in k.split("_"))

    out = [
        "// GENERATED from design/tokens.json by tools/gen_tokens.py. Do not edit by hand.",
        "import SwiftUI",
        "",
        "public enum Tokens {",
    ]
    for name, spec in tokens["color"].items():
        out.append(f"    public static let {camel(name)} = Color(hex: 0x{spec['value'].lstrip('#').upper()})")
    pal = ", ".join(f"Color(hex: 0x{c.lstrip('#').upper()})" for c in tokens["speaker_palette"])
    out.append(f"    public static let speakerPalette: [Color] = [{pal}]")
    for name, v in tokens["alpha"].items():
        out.append(f"    public static let alpha{cap(name)}: Double = {float(v)!r}")
    for name, v in tokens["radius"].items():
        out.append(f"    public static let radius{cap(name)}: CGFloat = {int(v)}")
    for name, v in tokens["type"].items():
        out.append(f"    public static let type{cap(name)}: CGFloat = {float(v)!r}")
    out.extend([
        "",
        "    public static func langColor(_ lang: String) -> Color {",
        "        switch lang {",
        '        case "ja": return rose',
        '        case "en": return sky',
        "        default: return paper",
        "        }",
        "    }",
        "}",
        "",
        "public extension Color {",
        "    init(hex: UInt32, opacity: Double = 1.0) {",
        "        let r = Double((hex >> 16) & 0xFF) / 255.0",
        "        let g = Double((hex >> 8) & 0xFF) / 255.0",
        "        let b = Double(hex & 0xFF) / 255.0",
        "        self.init(.sRGB, red: r, green: g, blue: b, opacity: opacity)",
        "    }",
        "}",
    ])
    return "\n".join(out) + "\n"


def main() -> int:
    tokens = json.loads(SRC.read_text())
    targets = [(RUST, rust(tokens)), (KOTLIN, kotlin(tokens)), (SWIFT, swift(tokens))]
    if "--check" in sys.argv:
        return 0 if all(p.exists() and p.read_text() == t for p, t in targets) else 1
    for path, text in targets:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        print("wrote", path.relative_to(ROOT))
    return 0


if __name__ == "__main__":
    sys.exit(main())
