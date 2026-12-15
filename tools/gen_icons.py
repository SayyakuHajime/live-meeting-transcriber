"""Generate every app icon from the hand-drawn source art in design/icon/source/.

    python tools/gen_icons.py          # write the files
    python tools/gen_icons.py --check  # exit 1 if any generated file is out of date

Source art (edit these, not the outputs): design/icon/source/{bg,fg,mono}.svg, 108x108 viewBox, only
<path> / <circle> / <rect> (rx for pills) / <linearGradient>, solid fills, optional fill-rule="evenodd".
The artwork is "bilingual dual-ink" from Gemini 4 Neon (round 7, design/icon/README.md): a seated kitsune whose
tail forms a caption bubble, over two colliding ink strokes (JA rose-red, EN sky-blue).

Android: adaptive launcher icon with a real background layer (bg.svg), foreground (fg.svg, inside the 66x66 safe zone),
monochrome themed layer and the one-colour notification glyph (both from mono.svg, no splash).
Desktop: packaging/icon.svg and icon.png (AppImage, launcher) and design/icon/icon.svg + icon-512.png (master),
bg + fg clipped to a rounded tile.
"""
from __future__ import annotations

import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "design" / "icon" / "source"
NS = "{http://www.w3.org/2000/svg}"
GRADIENT_SAMPLES = 24


def fmt(v: float) -> str:
    return f"{v:g}"


# ---------- tiny SVG path helpers (M, L, C, Z, absolute only, which is all the source art uses) ----------

def _numbers(d: str) -> list[str]:
    return re.findall(r"[MLCZ]|-?\d*\.?\d+", d)


def path_bbox(d: str) -> tuple[float, float, float, float]:
    """Tight bounding box of an absolute M/L/C/Z path (cubics are sampled)."""
    t = _numbers(d)
    i, cur, xs, ys, cmd = 0, (0.0, 0.0), [], [], "M"
    while i < len(t):
        if t[i] in "MLCZ":
            cmd = t[i]
            i += 1
            if cmd == "Z":
                continue
        if cmd in "ML":
            cur = (float(t[i]), float(t[i + 1]))
            xs.append(cur[0]); ys.append(cur[1])
            i += 2
        elif cmd == "C":
            p1, p2, p3 = [(float(t[i + k]), float(t[i + k + 1])) for k in (0, 2, 4)]
            for s in range(GRADIENT_SAMPLES + 1):
                u = s / GRADIENT_SAMPLES
                a, b, c, e = (1 - u) ** 3, 3 * u * (1 - u) ** 2, 3 * u * u * (1 - u), u ** 3
                xs.append(a * cur[0] + b * p1[0] + c * p2[0] + e * p3[0])
                ys.append(a * cur[1] + b * p1[1] + c * p2[1] + e * p3[1])
            cur = p3
            i += 6
        else:
            raise ValueError(f"unsupported path command {cmd!r}")
    return min(xs), min(ys), max(xs), max(ys)


def circle_path(cx: float, cy: float, r: float) -> str:
    return f"M{fmt(cx - r)},{fmt(cy)}a{fmt(r)},{fmt(r)} 0 1 0 {fmt(2 * r)},0a{fmt(r)},{fmt(r)} 0 1 0 {fmt(-2 * r)},0z"


def rect_path(x: float, y: float, w: float, h: float, rx: float) -> str:
    rx = min(rx, w / 2, h / 2)
    if rx == 0:
        return f"M{fmt(x)},{fmt(y)}h{fmt(w)}v{fmt(h)}h{fmt(-w)}z"
    return (f"M{fmt(x + rx)},{fmt(y)}h{fmt(w - 2 * rx)}a{fmt(rx)},{fmt(rx)} 0 0 1 {fmt(rx)},{fmt(rx)}"
            f"v{fmt(h - 2 * rx)}a{fmt(rx)},{fmt(rx)} 0 0 1 {fmt(-rx)},{fmt(rx)}"
            f"h{fmt(-(w - 2 * rx))}a{fmt(rx)},{fmt(rx)} 0 0 1 {fmt(-rx)},{fmt(-rx)}"
            f"v{fmt(-(h - 2 * rx))}a{fmt(rx)},{fmt(rx)} 0 0 1 {fmt(rx)},{fmt(-rx)}z")


def _pct(v: str) -> float:
    return float(v.rstrip("%")) / 100 if v.endswith("%") else float(v)


class Shape:
    """One drawable shape: its path data, fill (hex or gradient id) and fill rule."""

    def __init__(self, d: str, fill: str, evenodd: bool, bbox: tuple[float, float, float, float]):
        self.d, self.fill, self.evenodd, self.bbox = d, fill, evenodd, bbox


def load(name: str) -> tuple[list[Shape], dict[str, dict]]:
    root = ET.fromstring((SRC / f"{name}.svg").read_text())
    grads: dict[str, dict] = {}
    for g in root.iter(f"{NS}linearGradient"):
        grads[g.get("id")] = {
            "p": [_pct(g.get(k, d)) for k, d in (("x1", "0"), ("y1", "0"), ("x2", "1"), ("y2", "0"))],
            "stops": [(_pct(s.get("offset")), s.get("stop-color")) for s in g.findall(f"{NS}stop")],
        }
    shapes: list[Shape] = []
    for el in root.iter():
        tag = el.tag.removeprefix(NS)
        if tag not in ("path", "circle", "rect"):
            continue
        fill = el.get("fill", "#000000")
        eo = el.get("fill-rule") == "evenodd"
        if tag == "path":
            d = el.get("d").replace("\n", " ")
            d = " ".join(d.split())
            bb = path_bbox(d)
        elif tag == "circle":
            cx, cy, r = (float(el.get(k)) for k in ("cx", "cy", "r"))
            d, bb = circle_path(cx, cy, r), (cx - r, cy - r, cx + r, cy + r)
        else:
            x, y = float(el.get("x", 0)), float(el.get("y", 0))
            w, h = float(el.get("width")), float(el.get("height"))
            d, bb = rect_path(x, y, w, h, float(el.get("rx", 0))), (x, y, x + w, y + h)
        shapes.append(Shape(d, fill, eo, bb))
    return shapes, grads


def gradient_xml(gid: str, grads: dict, bbox: tuple[float, float, float, float], indent: str) -> str:
    g = grads[gid]
    x0, y0, x1, y1 = bbox
    w, h = x1 - x0, y1 - y0
    px1, py1, px2, py2 = g["p"]
    start = (x0 + px1 * w, y0 + py1 * h)
    end = (x0 + px2 * w, y0 + py2 * h)
    items = "".join(f'\n{indent}        <item android:offset="{fmt(o)}" android:color="{c}" />' for o, c in g["stops"])
    return (f'{indent}<aapt:attr name="android:fillColor">\n'
            f'{indent}    <gradient android:type="linear" android:startX="{fmt(round(start[0], 2))}" android:startY="{fmt(round(start[1], 2))}" '
            f'android:endX="{fmt(round(end[0], 2))}" android:endY="{fmt(round(end[1], 2))}">{items}\n'
            f'{indent}    </gradient>\n{indent}</aapt:attr>')


def android_paths(shapes: list[Shape], grads: dict, force: str | None = None) -> str:
    out = []
    for s in shapes:
        eo = ' android:fillType="evenOdd"' if s.evenodd else ""
        if s.fill.startswith("url(#"):
            gid = s.fill[5:-1]
            out.append(f'<path android:pathData="{s.d}"{eo}>\n{gradient_xml(gid, grads, s.bbox, "        ")}\n    </path>')
        else:
            col = force or s.fill.upper()
            out.append(f'<path android:fillColor="{col}" android:pathData="{s.d}"{eo} />')
    return "\n    ".join(out)


def vector(size: int, viewport: int, inner: str, offset: float = 0) -> str:
    body = f'<group android:translateX="{fmt(-offset)}" android:translateY="{fmt(-offset)}">\n    {inner}\n    </group>' if offset else inner
    return (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- GENERATED by tools/gen_icons.py from design/icon/source. Do not edit. -->\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    xmlns:aapt="http://schemas.android.com/aapt"\n'
            f'    android:width="{size}dp" android:height="{size}dp" android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">\n'
            f"    {body}\n</vector>\n")


def svg_inner(shapes: list[Shape]) -> str:
    out = []
    for s in shapes:
        eo = ' fill-rule="evenodd"' if s.evenodd else ""
        out.append(f'<path d="{s.d}" fill="{s.fill}"{eo}/>')
    return "".join(out)


def gradient_defs(grads: dict, shapes: list[Shape]) -> str:
    """userSpaceOnUse copies of every gradient, one per shape that uses it (so bbox maths match the Android output)."""
    defs, n = [], 0
    for s in shapes:
        if not s.fill.startswith("url(#"):
            continue
        n += 1
        g = grads[s.fill[5:-1]]
        x0, y0, x1, y1 = s.bbox
        w, h = x1 - x0, y1 - y0
        p = g["p"]
        stops = "".join(f'<stop offset="{fmt(o)}" stop-color="{c}"/>' for o, c in g["stops"])
        defs.append(f'<linearGradient id="g{n}" gradientUnits="userSpaceOnUse" x1="{fmt(round(x0 + p[0] * w, 2))}" y1="{fmt(round(y0 + p[1] * h, 2))}" '
                    f'x2="{fmt(round(x0 + p[2] * w, 2))}" y2="{fmt(round(y0 + p[3] * h, 2))}">{stops}</linearGradient>')
        s.fill = f"url(#g{n})"
    return "<defs>" + "".join(defs) + "</defs>"


def svg_master(size: int) -> str:
    bg, bgg = load("bg")
    fg, _ = load("fg")
    defs = gradient_defs(bgg, bg)
    crop, rx = "6 6 96 96", 22
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="{crop}">{defs}'
            f'<clipPath id="tile"><rect x="6" y="6" width="96" height="96" rx="{rx}"/></clipPath>'
            f'<g clip-path="url(#tile)">{svg_inner(bg)}{svg_inner(fg)}</g>'
            f'<rect x="6.75" y="6.75" width="94.5" height="94.5" rx="{rx - .75}" fill="none" stroke="#fff" stroke-opacity=".10" stroke-width="1.5"/>'
            f"</svg>\n")


def outputs() -> dict[Path, str]:
    res = ROOT / "android" / "app" / "src" / "main" / "res"
    bg, bgg = load("bg")
    fg, fgg = load("fg")
    mono, _ = load("mono")
    out: dict[Path, str] = {}
    out[res / "drawable" / "ic_launcher_background.xml"] = vector(108, 108, android_paths(bg, bgg))
    out[res / "drawable" / "ic_launcher_foreground.xml"] = vector(108, 108, android_paths(fg, fgg))
    out[res / "drawable" / "ic_launcher_monochrome.xml"] = vector(108, 108, android_paths(mono, {}, force="#FFFFFF"))
    # Notification glyph: the mono silhouette cropped to the 66-unit safe zone, drawn on a 24 dp canvas.
    out[res / "drawable" / "ic_stat_caption.xml"] = vector(24, 66, android_paths(mono, {}, force="#FFFFFF"), offset=21)
    adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- GENERATED by tools/gen_icons.py. Do not edit. -->\n'
                '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@drawable/ic_launcher_background" />\n'
                '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
                '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')
    out[res / "mipmap-anydpi-v26" / "ic_launcher.xml"] = adaptive
    out[res / "mipmap-anydpi-v26" / "ic_launcher_round.xml"] = adaptive
    out[ROOT / "packaging" / "icon.svg"] = svg_master(256)
    out[ROOT / "design" / "icon" / "icon.svg"] = svg_master(512)
    return out


def main() -> int:
    outs = outputs()
    stale = res_color = ROOT / "android" / "app" / "src" / "main" / "res" / "values" / "ic_launcher_background.xml"
    if "--check" in sys.argv:
        return 0 if all(p.exists() and p.read_text() == t for p, t in outs.items()) and not stale.exists() else 1
    if stale.exists():
        stale.unlink()                                     # replaced by the drawable of the same name
        print("removed", stale.relative_to(ROOT))
    for p, t in outs.items():
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(t)
        print("wrote", p.relative_to(ROOT))
    for size in (256, 512):                       # PNGs for the AppImage and desktop launchers
        src = ROOT / "packaging" / "icon.svg" if size == 256 else ROOT / "design" / "icon" / "icon.svg"
        dst = ROOT / "packaging" / "icon.png" if size == 256 else ROOT / "design" / "icon" / "icon-512.png"
        subprocess.run(["rsvg-convert", "-w", str(size), "-h", str(size), str(src), "-o", str(dst)], check=True)
        print("wrote", dst.relative_to(ROOT))
    return 0


if __name__ == "__main__":
    sys.exit(main())
