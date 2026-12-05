# Draws the Cassette Mate icon concepts as plain SVG (160 x 160, the part a launcher shows, full bleed).
import math, os

# Run it to write every concept to svg/ for looking at; android.py imports it and turns the picker's icons into vectors.
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "svg")
WRITE = __name__ == "__main__"
ALL = {}

def svg(name, body, defs=""):
    s = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 160 160" width="160" height="160">'
    if defs: s += f"<defs>{defs}</defs>"
    s += body + "</svg>"
    ALL[name] = s
    if WRITE:
        os.makedirs(OUT, exist_ok=True)
        open(os.path.join(OUT, name + ".svg"), "w").write(s)

def bg(c): return f'<rect width="160" height="160" fill="{c}"/>'

def teeth(r_in, length, w, fill, rot=0, n=6):
    out = ""
    for k in range(n):
        a = rot + k * 360 / n
        out += f'<rect x="{-w/2:.2f}" y="{-r_in-0.6:.2f}" width="{w:.2f}" height="{length+0.6:.2f}" rx="{w*.28:.2f}" fill="{fill}" transform="rotate({a:.1f})"/>'
    return out

def hub(cx, cy, R, ring, hole, tooth=None, rot=0, hole_k=.58, tw_k=.17, tl_k=.24, n=6, extra=""):
    h = R * hole_k
    tooth = tooth or ring
    return (f'<g transform="translate({cx} {cy})">'
            f'<circle r="{R}" fill="{ring}"/>{extra}<circle r="{h:.2f}" fill="{hole}"/>'
            f'{teeth(h, R*tl_k, R*tw_k, tooth, rot, n)}</g>')

def chrome(id_):
    return (f'<linearGradient id="{id_}" x1="0" y1="0" x2="1" y2="1">'
            '<stop offset="0" stop-color="#ffffff"/><stop offset=".35" stop-color="#b9bec6"/>'
            '<stop offset=".55" stop-color="#eef0f3"/><stop offset="1" stop-color="#5f656e"/></linearGradient>')

def rings(cx, cy, r0, r1, n, col, op):
    out = ""
    for i in range(n):
        r = r0 + (r1 - r0) * (i + .5) / n
        out += f'<circle cx="{cx}" cy="{cy}" r="{r:.1f}" fill="none" stroke="{col}" stroke-opacity="{op}" stroke-width=".8"/>'
    return out

def bowtie(cx, cy, r, ang, col, op, spread=14):
    # two thin wedges of light across a tape pack, pointing at the light
    out = ""
    for a, o in ((ang, op), (ang + 180, op * .55)):
        a0, a1 = math.radians(a - spread), math.radians(a + spread)
        out += (f'<path d="M{cx} {cy} L{cx+r*math.cos(a0):.1f} {cy+r*math.sin(a0):.1f} '
                f'A{r} {r} 0 0 1 {cx+r*math.cos(a1):.1f} {cy+r*math.sin(a1):.1f} Z" fill="{col}" fill-opacity="{o}"/>')
    return out

# ---------------- spooler only ----------------
svg("S1", bg("#0d0e11") + hub(80, 80, 54, "url(#c1)", "#0d0e11", rot=12, extra='<circle r="50" fill="none" stroke="#000" stroke-opacity=".25" stroke-width="2"/>'), chrome("c1"))

svg("S2", bg("#e9a35b") + hub(104, 104, 92, "#24150e", "#e9a35b", rot=8, hole_k=.56, tw_k=.15, tl_k=.22))

s3 = bg("#1f3bd6") + '<g transform="translate(80 80)"><circle r="56" fill="#f4f5f7"/>'
for k in range(3):
    s3 += f'<path d="M-13 -50 L13 -50 L9 -30 L-9 -30 Z" fill="#1f3bd6" transform="rotate({k*120+30})"/>'
s3 += '<circle r="22" fill="#1f3bd6"/>' + teeth(22, 7, 6, "#f4f5f7", 0) + '</g>'
svg("S3", s3)

s4 = bg("#e5322d") + '<circle cx="80" cy="80" r="60" fill="#24150e"/>' + rings(80, 80, 30, 59, 9, "#c99a74", .35)
s4 += bowtie(80, 80, 59, 225, "#ffe8cf", .22) + '<circle cx="80" cy="80" r="59.5" fill="none" stroke="#a7826a" stroke-width="1.2"/>'
s4 += hub(80, 80, 28, "#f1ead8", "#24150e", rot=0)
svg("S4", s4)

s5 = bg("#f1ead8") + hub(80, 80, 56, "#111214", "#f1ead8", rot=0, hole_k=.55) + '<circle cx="112" cy="44" r="5" fill="#ff6a1a"/>'
svg("S5", s5)

s6 = bg("#0f4c4a")
s6 += '<g transform="translate(80 92) scale(1 .56)">' + hub(0, 0, 56, "#2f8f78", "#083331", rot=20, hole_k=.56) + '</g>'
s6 += '<rect x="24" y="78" width="112" height="14" fill="#2f8f78"/>'
s6 += '<g transform="translate(80 78) scale(1 .56)">' + hub(0, 0, 56, "#8ff0d2", "#083331", rot=20, hole_k=.56) + '</g>'
svg("S6", s6)

# ---------------- half cassettes ----------------
def screw(x, y, r, c, slot="#000"):
    return (f'<circle cx="{x}" cy="{y}" r="{r}" fill="{c}"/>'
            f'<path d="M{x-r*.55} {y}H{x+r*.55}M{x} {y-r*.55}V{y+r*.55}" stroke="{slot}" stroke-opacity=".55" stroke-width="{r*.3:.2f}"/>')

h1 = bg("#ffd23f") + '<g transform="translate(0 22)"><rect x="12" y="54" width="136" height="130" rx="11" fill="#ff3d8b"/>'
h1 += '<rect x="22" y="66" width="116" height="80" rx="5" fill="#fff4f8"/><rect x="22" y="128" width="116" height="18" fill="#2a0f22"/>'
h1 += '<rect x="32" y="82" width="96" height="36" rx="18" fill="#ff3d8b"/>'
h1 += '<rect x="68" y="92" width="24" height="16" rx="2" fill="#24150e"/>'
h1 += hub(50, 100, 13, "#ffffff", "#17181c", hole_k=.6, tw_k=.2, tl_k=.26) + hub(110, 100, 13, "#ffffff", "#17181c", hole_k=.6, tw_k=.2, tl_k=.26)
h1 += screw(20, 62, 3.2, "#c92a6d") + screw(140, 62, 3.2, "#c92a6d") + '</g>'
svg("H1", h1)

h2 = bg("#ff6a1a") + '<g transform="rotate(-22 80 80)">'
h2 += '<rect x="-28" y="18" width="230" height="150" rx="16" fill="#111214"/>'
h2 += '<rect x="-16" y="30" width="206" height="84" rx="7" fill="#f1ead8"/>'
h2 += '<rect x="6" y="56" width="160" height="50" rx="25" fill="#111214"/>'
h2 += hub(31, 81, 21, "#f1ead8", "#111214", hole_k=.58) + hub(141, 81, 21, "#f1ead8", "#111214", hole_k=.58)
h2 += '<rect x="66" y="70" width="40" height="22" rx="3" fill="#3a2416"/></g>'
svg("H2", h2)

h3 = bg("#f1ead8") + '<rect x="-30" y="24" width="320" height="190" rx="18" fill="#e5322d"/>'
h3 += '<rect x="-16" y="38" width="300" height="24" fill="#f1ead8"/>'
h3 += '<rect x="34" y="62" width="200" height="66" rx="33" fill="#9c1f1b"/>'
h3 += '<circle cx="67" cy="95" r="31" fill="#24150e"/>' + rings(67, 95, 20, 30.5, 5, "#c99a74", .35)
h3 += hub(67, 95, 20, "#f1ead8", "#9c1f1b", hole_k=.58)
h3 += '<rect x="106" y="80" width="80" height="30" rx="4" fill="#24150e"/>' + screw(20, 150, 6, "#b3241f")
svg("H3", h3)

h4 = bg("#1b1c20") + '<rect x="0" y="0" width="160" height="30" fill="#e8ff3a"/><rect x="0" y="130" width="160" height="30" fill="#e8ff3a"/>'
h4 += '<rect x="-20" y="42" width="200" height="76" rx="38" fill="#0b0c0e"/>'
h4 += '<circle cx="36" cy="80" r="34" fill="#24150e"/>' + rings(36, 80, 22, 33.5, 6, "#c99a74", .4) + '<circle cx="124" cy="80" r="26" fill="#24150e"/>' + rings(124, 80, 22, 25.5, 2, "#c99a74", .4)
h4 += hub(36, 80, 22, "#f4f5f7", "#0b0c0e", hole_k=.58) + hub(124, 80, 22, "#f4f5f7", "#0b0c0e", hole_k=.58, rot=17)
h4 += '<rect x="-20" y="42" width="200" height="76" rx="38" fill="none" stroke="#3a3c42" stroke-width="3"/>'
svg("H4", h4)

# ---------------- full cassettes ----------------
def cassette(shell, label, stripe, window, hubc, holec, tape="#3a2416", screws="#3a3a3c", trap=None):
    c = f'<rect x="18" y="40" width="124" height="80" rx="8" fill="{shell}"/>'
    c += f'<rect x="27" y="48" width="106" height="48" rx="4" fill="{label}"/>'
    if stripe: c += f'<rect x="27" y="82" width="106" height="14" fill="{stripe}"/>'
    c += f'<rect x="42" y="57" width="76" height="24" rx="12" fill="{window}"/>'
    c += f'<rect x="71" y="63" width="18" height="12" rx="1.5" fill="{tape}"/>'
    c += hub(57, 69, 9.5, hubc, holec, hole_k=.58, tw_k=.2, tl_k=.26) + hub(103, 69, 9.5, hubc, holec, hole_k=.58, tw_k=.2, tl_k=.26)
    c += f'<path d="M44 120 L51 104 L109 104 L116 120 Z" fill="{trap or shell}" opacity=".9"/>'
    for x, y in ((24, 46), (136, 46), (24, 114), (136, 114)): c += f'<circle cx="{x}" cy="{y}" r="2.4" fill="{screws}"/>'
    return c

svg("F1", bg("#f1ead8") + cassette("#141414", "#f1ead8", "#ff6a1a", "#141414", "#f1ead8", "#141414", trap="#262626"))
svg("F2", bg("#2a0f22") + '<g transform="rotate(-12 80 80) translate(-8 -9) scale(1.1)">'
    + cassette("#ff3d8b", "#fff4f8", "#2a0f22", "#c92a6d", "#ffffff", "#2a0f22", screws="#c92a6d", trap="#e8337f") + '</g>')

f3 = bg("#0f4c4a") + '<circle cx="57" cy="76" r="22" fill="#24150e"/><circle cx="103" cy="76" r="15" fill="#24150e"/>'
f3 += rings(57, 76, 11, 21.5, 5, "#c99a74", .35) + rings(103, 76, 11, 14.5, 2, "#c99a74", .35)
f3 += '<rect x="18" y="40" width="124" height="80" rx="8" fill="#0a1f1e" fill-opacity=".55" stroke="#bff7e6" stroke-opacity=".55" stroke-width="1.6"/>'
f3 += '<rect x="27" y="48" width="106" height="12" rx="3" fill="#8ff0d2"/>'
f3 += hub(57, 76, 10, "#f4f5f7", "#0a1f1e", hole_k=.58, tw_k=.2, tl_k=.26) + hub(103, 76, 10, "#f4f5f7", "#0a1f1e", hole_k=.58, tw_k=.2, tl_k=.26)
f3 += '<path d="M44 120 L51 104 L109 104 L116 120" fill="none" stroke="#bff7e6" stroke-opacity=".5" stroke-width="1.4"/>'
f3 += '<path d="M30 40 L50 40 L26 120 L18 120 Z" fill="#fff" fill-opacity=".08"/>'
svg("F3", f3)

f4 = bg("#e5322d") + '<g transform="translate(2 22) matrix(1 -0.32 0 1 0 25)">'
f4 += '<rect x="24" y="44" width="124" height="80" rx="8" fill="#a8261f"/>'
f4 += cassette("#f1ead8", "#ffffff", "#141414", "#141414", "#f1ead8", "#141414", screws="#c9bfa6", trap="#e3dac4").replace('<rect x="18" y="40"', '<rect x="18" y="40"', 1)
f4 += '</g>'
svg("F4", f4)

# ---------------- tape only ----------------
t1 = bg("#f1ead8")
t1 += '<path d="M-10 120 L52 120 L52 40 L120 80 L58 116.5" fill="none" stroke="#3a2416" stroke-width="15" stroke-linejoin="round"/>'
t1 += '<path d="M-10 115.5 L47.5 115.5 L47.5 44 M56 44.5 L114 79" fill="none" stroke="#b5876a" stroke-width="1.6" opacity=".8"/>'
svg("T1", t1)

t2 = bg("#e9a35b") + '<circle cx="66" cy="66" r="46" fill="#24150e"/>' + rings(66, 66, 16, 45.5, 10, "#c99a74", .4)
t2 += bowtie(66, 66, 45.5, 225, "#ffe8cf", .25)
t2 += '<path d="M66 112 C 100 112, 116 126, 170 132" fill="none" stroke="#24150e" stroke-width="9"/>'
t2 += hub(66, 66, 15, "#f1ead8", "#24150e", hole_k=.58, tw_k=.2, tl_k=.26)
svg("T2", t2)

t3 = bg("#1f3bd6")
t3 += '<path d="M-10 80 C 14 40, 34 40, 52 80 S 92 120, 108 80 S 146 40, 170 80" fill="none" stroke="#24150e" stroke-width="16" transform="translate(0 4)" opacity=".35"/>'
t3 += '<path d="M-10 80 C 14 40, 34 40, 52 80 S 92 120, 108 80 S 146 40, 170 80" fill="none" stroke="#f1ead8" stroke-width="14"/>'
t3 += '<path d="M-10 80 C 14 40, 34 40, 52 80 S 92 120, 108 80 S 146 40, 170 80" fill="none" stroke="#ff6a1a" stroke-width="3"/>'
svg("T3", t3)

t4 = bg("#0d0e11")
pts = []
for i in range(0, 361 * 4 + 1, 6):
    a = math.radians(i - 90); r = 8 + 40 * i / (360 * 4)
    pts.append((80 + r * math.cos(a), 72 + r * math.sin(a)))
d = "M" + " L".join(f"{x:.1f} {y:.1f}" for x, y in pts)
x, y = pts[-1]
d += f" C {x+30:.1f} {y:.1f}, 150 120, 170 150"
t4 += f'<path d="{d}" fill="none" stroke="#e9a35b" stroke-width="6.5" stroke-linecap="round"/>'
t4 += '<circle cx="80" cy="72" r="5" fill="#e9a35b"/>'
svg("T4", t4)


# ---------------- H2 in the F2 and F3 colours ----------------
def h2_solid(bgc, shell, label, window, hubc, hole, tape="#3a2416", stripe=None):
    s = bg(bgc) + '<g transform="rotate(-22 80 80)">'
    s += f'<rect x="-28" y="18" width="230" height="150" rx="16" fill="{shell}"/>'
    s += f'<rect x="-16" y="30" width="206" height="84" rx="7" fill="{label}"/>'
    if stripe: s += f'<rect x="-16" y="96" width="206" height="18" fill="{stripe}"/>'
    s += f'<rect x="6" y="56" width="160" height="50" rx="25" fill="{window}"/>'
    s += hub(31, 81, 21, hubc, hole, hole_k=.58) + hub(141, 81, 21, hubc, hole, hole_k=.58)
    s += f'<rect x="66" y="70" width="40" height="22" rx="3" fill="{tape}"/></g>'
    return s

def h2_clear(bgc, tint, edge, band, hubc, hole, glow=".08"):
    s = bg(bgc) + '<g transform="rotate(-22 80 80)">'
    # the wound packs show through the smoked shell
    s += '<circle cx="31" cy="81" r="38" fill="#7a4526"/>' + rings(31, 81, 21, 37.5, 7, "#f0c49a", .45)
    s += '<circle cx="141" cy="81" r="27" fill="#7a4526"/>' + rings(141, 81, 21, 26.5, 3, "#f0c49a", .45)
    s += f'<rect x="-28" y="18" width="230" height="150" rx="16" fill="{tint}" fill-opacity=".38" stroke="{edge}" stroke-opacity=".6" stroke-width="2.4"/>'
    s += f'<rect x="-16" y="30" width="206" height="16" rx="4" fill="{band}"/>'
    s += f'<rect x="6" y="56" width="160" height="50" rx="25" fill="none" stroke="{edge}" stroke-opacity=".45" stroke-width="1.8"/>'
    s += hub(31, 81, 21, hubc, hole, hole_k=.58) + hub(141, 81, 21, hubc, hole, hole_k=.58)
    s += f'<path d="M-28 18 L20 18 L-28 140 Z" fill="#fff" fill-opacity="{glow}"/></g>'
    return s

# F2: pink shell, blush label, plum ground
svg("H2a", h2_solid("#2a0f22", "#ff3d8b", "#fff4f8", "#c92a6d", "#ffffff", "#2a0f22", stripe="#2a0f22"))
# F3: smoked clear shell, mint band, teal ground
svg("H2b", h2_clear("#0f4c4a", "#0a1f1e", "#bff7e6", "#8ff0d2", "#f4f5f7", "#0a1f1e"))
# crossed: the pink tape on teal, the smoked clear tape on plum
svg("H2c", h2_solid("#0f4c4a", "#ff3d8b", "#fff4f8", "#c92a6d", "#ffffff", "#0f4c4a", stripe="#0f4c4a"))
svg("H2d", h2_clear("#2a0f22", "#1a0714", "#ffc2dc", "#ff3d8b", "#fff4f8", "#1a0714"))

# H2b's smoked clear shell with the original H2's label, window, hubs and tape
def h2_clear_inside(bgc, tint, edge, label, window, hubc, hole, tape="#3a2416"):
    s = bg(bgc) + '<g transform="rotate(-22 80 80)">'
    s += f'<rect x="-28" y="18" width="230" height="150" rx="16" fill="{tint}" fill-opacity=".38" stroke="{edge}" stroke-opacity=".6" stroke-width="2.4"/>'
    s += f'<path d="M44 168 L52 140 L122 140 L130 168" fill="none" stroke="{edge}" stroke-opacity=".45" stroke-width="1.8"/>'
    for x in (4, 170): s += f'<circle cx="{x}" cy="150" r="4.5" fill="none" stroke="{edge}" stroke-opacity=".5" stroke-width="1.6"/>'
    s += f'<rect x="-16" y="30" width="206" height="84" rx="7" fill="{label}"/>'
    s += f'<rect x="6" y="56" width="160" height="50" rx="25" fill="{window}"/>'
    s += hub(31, 81, 21, hubc, hole, hole_k=.58) + hub(141, 81, 21, hubc, hole, hole_k=.58)
    s += f'<rect x="66" y="70" width="40" height="22" rx="3" fill="{tape}"/>'
    s += '<path d="M-28 18 L20 18 L-28 140 Z" fill="#fff" fill-opacity=".08"/></g>'
    return s

svg("H2e", h2_clear_inside("#0f4c4a", "#0a1f1e", "#bff7e6", "#f1ead8", "#111214", "#f1ead8", "#111214"))
svg("H2f", h2_clear_inside("#0f4c4a", "#0a1f1e", "#bff7e6", "#8ff0d2", "#0a1f1e", "#f4f5f7", "#0a1f1e"))

# ---------------- colourways of the favourites ----------------
def s5(bgc, winder, dot): return bg(bgc) + hub(80, 80, 56, winder, bgc, rot=0, hole_k=.55) + f'<circle cx="112" cy="44" r="5" fill="{dot}"/>'
def s2(bgc, hubc): return bg(bgc) + hub(104, 104, 92, hubc, bgc, rot=8, hole_k=.56, tw_k=.15, tl_k=.22)
def h1(bgc, shell, label, stripe, window, screws, hubc="#ffffff", hole="#17181c"):
    s = bg(bgc) + f'<g transform="translate(0 22)"><rect x="12" y="54" width="136" height="130" rx="11" fill="{shell}"/>'
    s += f'<rect x="22" y="66" width="116" height="80" rx="5" fill="{label}"/><rect x="22" y="128" width="116" height="18" fill="{stripe}"/>'
    s += f'<rect x="32" y="82" width="96" height="36" rx="18" fill="{window}"/>'
    s += '<rect x="68" y="92" width="24" height="16" rx="2" fill="#24150e"/>'
    s += hub(50, 100, 13, hubc, hole, hole_k=.6, tw_k=.2, tl_k=.26) + hub(110, 100, 13, hubc, hole, hole_k=.6, tw_k=.2, tl_k=.26)
    s += screw(20, 62, 3.2, screws) + screw(140, 62, 3.2, screws) + '</g>'
    return s
def h3(bgc, shell, band, window, screwc, hubc=None):
    s = bg(bgc) + f'<rect x="-30" y="24" width="320" height="190" rx="18" fill="{shell}"/>'
    s += f'<rect x="-16" y="38" width="300" height="24" fill="{band}"/>'
    s += f'<rect x="34" y="62" width="200" height="66" rx="33" fill="{window}"/>'
    s += '<circle cx="67" cy="95" r="31" fill="#24150e"/>' + rings(67, 95, 20, 30.5, 5, "#c99a74", .35)
    s += hub(67, 95, 20, hubc or band, window, hole_k=.58)
    s += '<rect x="106" y="80" width="80" height="30" rx="4" fill="#24150e"/>' + screw(20, 150, 6, screwc)
    return s

WAYS = {
  "S5": [("Ink on cream", s5("#f1ead8", "#111214", "#ff6a1a")),
         ("Cream on black", s5("#111214", "#f1ead8", "#ff3d8b")),
         ("Mint on teal", s5("#0f4c4a", "#8ff0d2", "#ff6a1a")),
         ("Black on orange", s5("#ff6a1a", "#111214", "#f1ead8")),
         ("White on blue", s5("#1f3bd6", "#f4f5f7", "#e8ff3a"))],
  "S2": [("Oxide on amber", s2("#e9a35b", "#24150e")),
         ("Pink on plum", s2("#2a0f22", "#ff3d8b")),
         ("Teal on mint", s2("#8ff0d2", "#0f4c4a")),
         ("Black on acid", s2("#e8ff3a", "#111214")),
         ("Cream on red", s2("#e5322d", "#f1ead8"))],
  "H1": [("Pink on yellow", h1("#ffd23f", "#ff3d8b", "#fff4f8", "#2a0f22", "#ff3d8b", "#c92a6d")),
         ("Black on orange", h1("#ff6a1a", "#111214", "#f1ead8", "#ff6a1a", "#111214", "#3a3a3c", "#f1ead8", "#111214")),
         ("Mint on teal", h1("#0f4c4a", "#8ff0d2", "#ffffff", "#0f4c4a", "#8ff0d2", "#5fc9ab", "#ffffff", "#0a1f1e")),
         ("Red on cream", h1("#f1ead8", "#e5322d", "#ffffff", "#111214", "#e5322d", "#a8261f")),
         ("Blue on pink", h1("#ff9ec4", "#1f3bd6", "#f4f5f7", "#e8ff3a", "#1f3bd6", "#1630b0", "#f4f5f7", "#111214"))],
  "H3": [("Red, cream band", h3("#f1ead8", "#e5322d", "#f1ead8", "#9c1f1b", "#b3241f")),
         ("Teal, mint band", h3("#8ff0d2", "#0f4c4a", "#8ff0d2", "#083331", "#0a3b39", "#f4f5f7")),
         ("Pink, plum band", h3("#2a0f22", "#ff3d8b", "#2a0f22", "#c92a6d", "#c92a6d", "#fff4f8")),
         ("Black, orange band", h3("#ff6a1a", "#111214", "#ff6a1a", "#000000", "#2a2a2c", "#f1ead8")),
         ("Blue, acid band", h3("#e8ff3a", "#1f3bd6", "#e8ff3a", "#13279a", "#1630b0", "#f4f5f7"))],
}
for k, ways in WAYS.items():
    for i, (_, body) in enumerate(ways): svg(f"{k}-{i}", body)
