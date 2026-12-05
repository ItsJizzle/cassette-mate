# Turns the picker's icons (drawn in gen.py) into Android adaptive icons, and writes the list the app and manifest use.
#   python3 tools/icons/android.py
# Each icon: a solid background colour, and a vector foreground. The 160 x 160 drawing is the part a launcher shows,
# the middle 72 of the adaptive icon's 108, so it is scaled by .45 and moved in by 18; what it draws past its edges
# fills the rest of the 108.
import os, re, sys
import xml.etree.ElementTree as ET
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RES = os.path.join(ROOT, "app/src/main/res")
DEFAULT = "H2f"

# (concept, label) in picker order; the first is the default
PICKS = [("H2f", "Clear tape, mint")]
for k, title in (("S5", "Winder"), ("S2", "Big hub"), ("H1", "Rising tape"), ("H3", "One reel")):
    src = open(os.path.join(os.path.dirname(__file__), "gen.py")).read()
    blk = re.search(rf'"{k}": \[(.*?)\]\s*,?\n', src, re.S).group(1)
    for i, n in enumerate(re.findall(r'\("([A-Z][^"]+)", ', blk)):
        PICKS.append((f"{k}-{i}", f"{title}, {n[0].lower() + n[1:]}"))

def argb(c, a=1.0):
    c = c.lstrip("#")
    if len(c) == 3: c = "".join(ch * 2 for ch in c)
    return "#%02X%s" % (round(float(a) * 255), c.upper())

def f(v): return ("%.3f" % float(v)).rstrip("0").rstrip(".")

def rect_d(x, y, w, h, rx):
    rx = min(rx, w / 2, h / 2)
    if rx <= 0: return f"M{f(x)},{f(y)}h{f(w)}v{f(h)}h{f(-w)}z"
    return (f"M{f(x+rx)},{f(y)}h{f(w-2*rx)}a{f(rx)},{f(rx)} 0,0 1 {f(rx)},{f(rx)}v{f(h-2*rx)}"
            f"a{f(rx)},{f(rx)} 0,0 1 {f(-rx)},{f(rx)}h{f(-(w-2*rx))}a{f(rx)},{f(rx)} 0,0 1 {f(-rx)},{f(-rx)}"
            f"v{f(-(h-2*rx))}a{f(rx)},{f(rx)} 0,0 1 {f(rx)},{f(-rx)}z")

def circle_d(cx, cy, r): return f"M{f(cx-r)},{f(cy)}a{f(r)},{f(r)} 0,1 1 {f(2*r)},0a{f(r)},{f(r)} 0,1 1 {f(-2*r)},0z"

def groups(t):
    """An SVG transform list as nested Android groups, outermost first."""
    out = []
    for name, args in re.findall(r"(\w+)\(([^)]*)\)", t or ""):
        a = [float(v) for v in re.split(r"[\s,]+", args.strip()) if v]
        if name == "translate": out.append(f'translateX="{f(a[0])}" android:translateY="{f(a[1] if len(a) > 1 else 0)}"')
        elif name == "scale": out.append(f'scaleX="{f(a[0])}" android:scaleY="{f(a[1] if len(a) > 1 else a[0])}"')
        elif name == "rotate":
            piv = f' android:pivotX="{f(a[1])}" android:pivotY="{f(a[2])}"' if len(a) == 3 else ""
            out.append(f'rotation="{f(a[0])}"{piv}')
        else: raise ValueError("transform " + name)
    return ['<group android:' + g + '>' for g in out]

def paint(e, op=1.0):
    op *= float(e.get("opacity", 1))
    s = ""
    fill = e.get("fill", "#000")
    if fill != "none": s += f' android:fillColor="{argb(fill, float(e.get("fill-opacity", 1)) * op)}"'
    if e.get("stroke") and e.get("stroke") != "none":
        s += f' android:strokeColor="{argb(e.get("stroke"), float(e.get("stroke-opacity", 1)) * op)}" android:strokeWidth="{f(e.get("stroke-width", 1))}"'
        if e.get("stroke-linecap") == "round": s += ' android:strokeLineCap="round"'
    return s

def convert(e, skip_bg):
    tag = e.tag.split("}")[1]
    out = []
    if tag == "g":
        for c in e: out += convert(c, False)
    elif tag == "rect":
        x, y, w, h = (float(e.get(k, 0)) for k in ("x", "y", "width", "height"))
        if skip_bg and x == 0 and y == 0 and w == 160 and h == 160: return []
        out.append(f'<path android:pathData="{rect_d(x, y, w, h, float(e.get("rx", 0)))}"{paint(e)}/>')
    elif tag == "circle":
        out.append(f'<path android:pathData="{circle_d(float(e.get("cx", 0)), float(e.get("cy", 0)), float(e.get("r")))}"{paint(e)}/>')
    elif tag == "path":
        out.append(f'<path android:pathData="{e.get("d")}"{paint(e)}/>')
    else: raise ValueError("element " + tag)
    g = groups(e.get("transform"))
    return g + out + ["</group>"] * len(g) if g else out

def rid(k): return k.lower().replace("-", "_")

kt_entries, aliases, colours = [], [], []
for k, label in PICKS:
    root = ET.fromstring(gen.ALL[k])
    bgc = root.find("{http://www.w3.org/2000/svg}rect").get("fill")
    body = []
    for c in root: body += convert(c, True)
    n = rid(k)
    open(os.path.join(RES, f"drawable/ic_app_{n}_fg.xml"), "w").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- made by tools/icons/android.py from gen.py: edit there -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" '
        'android:viewportWidth="108" android:viewportHeight="108">\n'
        '<group android:translateX="18" android:translateY="18" android:scaleX=".45" android:scaleY=".45">\n'
        + "\n".join(body) + "\n</group>\n</vector>\n")
    os.makedirs(os.path.join(RES, "mipmap-anydpi-v26"), exist_ok=True)
    open(os.path.join(RES, f"mipmap-anydpi-v26/ic_app_{n}.xml"), "w").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        f'    <background android:drawable="@color/ic_app_{n}_bg" />\n    <foreground android:drawable="@drawable/ic_app_{n}_fg" />\n</adaptive-icon>\n')
    colours.append(f'    <color name="ic_app_{n}_bg">{argb(bgc)}</color>')
    alias = "Icon" + k.replace("-", "_")
    kt_entries.append(f'    AppIcon("{alias}", "{label}", R.drawable.ic_app_{n}_fg, 0x{argb(bgc)[1:]}),')
    icon = "@mipmap/ic_launcher" if k == DEFAULT else f"@mipmap/ic_app_{n}"
    aliases.append(f'''        <activity-alias
            android:name=".{alias}"
            android:targetActivity=".MainActivity"
            android:icon="{icon}"
            android:roundIcon="{icon}"
            android:enabled="{'true' if k == DEFAULT else 'false'}"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>''')

open(os.path.join(RES, "values/app_icons.xml"), "w").write(
    '<?xml version="1.0" encoding="utf-8"?>\n<!-- made by tools/icons/android.py -->\n<resources>\n' + "\n".join(colours) + "\n</resources>\n")
n = rid(DEFAULT)
open(os.path.join(RES, "mipmap-anydpi-v26/ic_launcher.xml"), "w").write(
    '<?xml version="1.0" encoding="utf-8"?>\n<!-- the default app icon (made by tools/icons/android.py) -->\n'
    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
    f'    <background android:drawable="@color/ic_app_{n}_bg" />\n    <foreground android:drawable="@drawable/ic_app_{n}_fg" />\n</adaptive-icon>\n')

kt = os.path.join(ROOT, "app/src/main/java/app/cassettemate/ui/AppIconList.kt")
open(kt, "w").write('''package app.cassettemate.ui

import app.cassettemate.R

// Made by tools/icons/android.py: edit there. Each is an <activity-alias> in the manifest; the first is the default.
internal val APP_ICONS = listOf(
''' + "\n".join(kt_entries) + "\n)\n")

man = os.path.join(ROOT, "app/src/main/AndroidManifest.xml")
m = open(man).read()
a, b = "<!-- app icons: made by tools/icons/android.py -->", "<!-- end of app icons -->"
block = f"        {a}\n" + "\n".join(aliases) + f"\n        {b}"
if a in m: m = re.sub(r" *" + re.escape(a) + r".*?" + re.escape(b), lambda _: block, m, flags=re.S)
else: m = m.replace("        <!-- Notification access", block + "\n\n        <!-- Notification access", 1)
open(man, "w").write(m)
print(len(PICKS), "icons")
