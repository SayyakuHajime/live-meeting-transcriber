"""Icon concepts on Android's 108x108 adaptive grid (everything that matters inside the 66 dp safe circle).
Each variant gives a colour foreground and a one-colour mono version (notification, themed icon).
Run: python design/icon/make_variants.py   -> variants/*.svg and variants/sheet.svg"""
from pathlib import Path

BG, INK, MUTED, ROSE, SKY, LIVE = "#101218", "#F3F4F6", "#9CA3AF", "#FCA5A5", "#93C5FD", "#EF4444"
OUT = Path(__file__).parent / "variants"
OUT.mkdir(exist_ok=True)


def bubble(x, y, w, h, r, tail):  # rounded rect + tail as one path
    return (f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}"/>'
            f'<path d="{tail}"/>')


V = {}

# A: one speech bubble with caption lines, live dot
V["a_bubble"] = dict(
    fg=f'''<g fill="{INK}"><rect x="25" y="30" width="58" height="38" rx="13"/><path d="M37 66 L35 83 L53 66 Z"/></g>
<g fill="{BG}"><rect x="34" y="40" width="36" height="5" rx="2.5"/><rect x="34" y="49" width="28" height="5" rx="2.5"/><rect x="34" y="58" width="16" height="5" rx="2.5"/></g>
<circle cx="79" cy="32" r="8.5" fill="{BG}"/><circle cx="79" cy="32" r="6" fill="{LIVE}"/>''',
    mono=f'''<path fill-rule="evenodd" fill="#fff" d="M38 30h32a13 13 0 0 1 13 13v12a13 13 0 0 1-13 13H53L35 83l2-17a13 13 0 0 1-12-11V43a13 13 0 0 1 13-13Z
M36.5 40h31a2.5 2.5 0 0 1 0 5h-31a2.5 2.5 0 0 1 0-5Zm0 9h23a2.5 2.5 0 0 1 0 5h-23a2.5 2.5 0 0 1 0-5Zm0 9h11a2.5 2.5 0 0 1 0 5h-11a2.5 2.5 0 0 1 0-5Z"/>''')

# B: waveform becoming caption lines
V["b_wave"] = dict(
    fg=f'''<g fill="{INK}"><rect x="27" y="30" width="8" height="16" rx="4"/><rect x="39" y="24" width="8" height="28" rx="4"/><rect x="61" y="27" width="8" height="22" rx="4"/><rect x="73" y="32" width="8" height="12" rx="4"/></g>
<rect x="50" y="17" width="8" height="42" rx="4" fill="{LIVE}"/>
<rect x="27" y="67" width="54" height="8" rx="4" fill="{INK}"/><rect x="27" y="79" width="32" height="8" rx="4" fill="{MUTED}"/>''',
    mono='''<g fill="#fff"><rect x="27" y="30" width="8" height="16" rx="4"/><rect x="39" y="24" width="8" height="28" rx="4"/><rect x="50" y="17" width="8" height="42" rx="4"/><rect x="61" y="27" width="8" height="22" rx="4"/><rect x="73" y="32" width="8" height="12" rx="4"/>
<rect x="27" y="67" width="54" height="8" rx="4"/><rect x="27" y="79" width="32" height="8" rx="4"/></g>''')

# C: video frame with a subtitle pill
V["c_frame"] = dict(
    fg=f'''<rect x="24" y="31" width="60" height="44" rx="11" fill="none" stroke="{INK}" stroke-width="5"/>
<rect x="33" y="55" width="42" height="10" rx="5" fill="{INK}"/><circle cx="35" cy="42" r="4.5" fill="{LIVE}"/>''',
    mono='''<rect x="26.5" y="33.5" width="55" height="39" rx="9" fill="none" stroke="#fff" stroke-width="5"/>
<rect x="33" y="55" width="42" height="10" rx="5" fill="#fff"/><circle cx="35" cy="42" r="4.5" fill="#fff"/>''')

# D: two speakers, language colours
V["d_pair"] = dict(
    fg=f'''<g fill="{INK}"><rect x="22" y="27" width="42" height="29" rx="11"/><path d="M30 54 L27 66 L41 55 Z"/></g>
<g fill="{BG}"><rect x="38" y="43" width="50" height="34" rx="13"/></g>
<g fill="{ROSE}"><rect x="42" y="47" width="42" height="26" rx="10"/><path d="M76 71 L81 84 L66 72 Z"/></g>''',
    mono='''<g fill="#fff"><rect x="22" y="27" width="42" height="29" rx="11"/><path d="M30 54 L27 66 L41 55 Z"/></g>
<mask id="m"><rect width="108" height="108" fill="#fff"/><rect x="38" y="43" width="50" height="34" rx="13" fill="#000"/></mask>
<g mask="url(#m)" fill="#fff"><rect x="22" y="27" width="42" height="29" rx="11"/></g>
<g fill="#fff"><rect x="42" y="47" width="42" height="26" rx="10"/><path d="M76 71 L81 84 L66 72 Z"/></g>''')


def svg(body, size=108, bg=None, view="0 0 108 108", extra=""):
    b = f'<rect width="108" height="108" fill="{bg}"/>' if bg else ""
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="{view}"{extra}>{b}{body}</svg>'


for name, v in V.items():
    (OUT / f"{name}.fg.svg").write_text(svg(v["fg"]))
    (OUT / f"{name}.mono.svg").write_text(svg(v["mono"]))
    (OUT / f"{name}.icon.svg").write_text(svg(v["fg"], 512, BG))

# contact sheet: circle mask, squircle mask, themed (mono on tinted disc), notification 24 px, tray 16 px
cols = len(V)
W, H = 170 * cols + 20, 560
parts = [f'<rect width="{W}" height="{H}" fill="#2a2d36"/>']
for i, (name, v) in enumerate(V.items()):
    x = 20 + i * 170
    def place(body, px, py, scale, clip, bg):
        cid = f"c{i}{px}{py}"
        return (f'<g transform="translate({px},{py}) scale({scale})"><clipPath id="{cid}">{clip}</clipPath>'
                f'<g clip-path="url(#{cid})"><rect width="108" height="108" fill="{bg}"/>{body}</g></g>')
    circle, squircle = '<circle cx="54" cy="54" r="54"/>', '<rect width="108" height="108" rx="30"/>'
    parts.append(place(v["fg"], x, 20, 1.3, circle, BG))
    parts.append(place(v["fg"], x, 170, 1.3, squircle, BG))
    mono_tinted = v["mono"].replace("#fff", "#2b2a40")
    parts.append(place(mono_tinted, x, 320, 1.3, circle, "#c9c4f0"))
    parts.append(place(v["mono"], x, 470, 0.22, '<rect width="108" height="108"/>', "#101218"))
    parts.append(place(v["fg"], x + 60, 470, 0.15, circle, BG))
    parts.append(f'<text x="{x}" y="{H-6}" font-family="sans-serif" font-size="11" fill="#9ca3af">{name}</text>')
(OUT / "sheet.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">' + "".join(parts) + "</svg>")
print("ok", list(V))
