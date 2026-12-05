"""Festival launcher icons for amend: the amend leaf with a Christmas hat, an Eid moon, a Puja
garland and New Year fireworks. Writes Android vector drawables (and SVG previews).

    python3 tools/icons/festival_icons.py app/src/main/res [preview-dir]
"""
import math, os, sys

RES = sys.argv[1]
PREVIEW = sys.argv[2] if len(sys.argv) > 2 else None

LEAF = ("M2.6180,0.0000 A2.6180,2.6180 0 0 0 -0.3090,-0.9511 A1,1 0 0 0 -0.9511,-0.3090 Q-1.0438,-0.0237 -1.7200,0.3400 "
        "Q-1.0623,-0.0333 -0.9511,0.3090 A1,1 0 0 0 -0.3090,0.9511 A2.6180,2.6180 0 0 0 2.6180,0.0000 Z")
CLIP_TOP = "M-3,-5 L-3,0.3691 L2.0944,0 L5,0 L5,-5 Z"
CLIP_BOTTOM = "M-3,5 L-3,0.5391 L2.0944,0 L5,0 L5,5 Z"
# the leaf a little smaller and lower-left than in the everyday icon, to make room for the decoration
TX, TY, S = 43.0, 64.0, 14.0


def axis(u, v=0.0):
    """A point on the leaf: u along its axis (0 = centre, 2.618 = tip), v across it, in leaf units."""
    c = math.cos(math.radians(-45)); s = math.sin(math.radians(-45))
    x, y = u * S, v * S
    return TX + x * c - y * s, TY + x * s + y * c


def place(base, deg, scale=1.0):
    """A local frame for a decoration: origin at base, 'up' (−y) rotated by deg clockwise."""
    c = math.cos(math.radians(deg)); s = math.sin(math.radians(deg))
    def f(x, y):
        x, y = x * scale, y * scale
        return base[0] + x * c - y * s, base[1] + x * s + y * c
    return f


def fmt(p):
    return f"{p[0]:.2f},{p[1]:.2f}"


def poly(f, cmds):
    """cmds: list of ('M'|'L', (x,y)) or ('Q', (cx,cy), (x,y)) or ('Z',) in a local frame f."""
    out = []
    for c in cmds:
        if c[0] in "ML": out.append(c[0] + fmt(f(*c[1])))
        elif c[0] == "Q": out.append("Q" + fmt(f(*c[1])) + " " + fmt(f(*c[2])))
        elif c[0] == "Z": out.append("Z")
    return " ".join(out)


def circle(cx, cy, r):
    return f"M{cx - r:.2f},{cy:.2f} a{r:.2f},{r:.2f} 0 1,0 {2 * r:.2f},0 a{r:.2f},{r:.2f} 0 1,0 {-2 * r:.2f},0 Z"


def star(cx, cy, r, points=5, inner=0.45):
    pts = []
    for i in range(points * 2):
        rr = r if i % 2 == 0 else r * inner
        a = -math.pi / 2 + i * math.pi / points
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
    return "M" + " L".join(fmt(p) for p in pts) + " Z"


# ------------------------------------------------------------------ the festivals
def christmas():
    f = place(axis(1.45), 45, 0.85)
    hat = [
        (poly(f, [("M", (-11, 0)), ("Q", (-9, -16), (-1, -24)), ("Q", (8, -16), (11, 0)), ("Z",)]), "#E5383B"),
        # the soft tip flops over to the side, with its pompom
        (poly(f, [("M", (-3, -22)), ("Q", (8, -31), (15, -15)), ("L", (11.5, -13.5)), ("Q", (6, -23), (2, -18)), ("Z",)]), "#C1121F"),
        (poly(f, [("M", (-13, -3)), ("L", (13, -3)), ("Q", (16.5, 0.5), (13, 4)), ("L", (-13, 4)), ("Q", (-16.5, 0.5), (-13, -3)), ("Z",)]), "#FFFFFF"),
    ]
    pom = f(14, -13.5)
    hat.append((circle(pom[0], pom[1], 3.6), "#FFFFFF"))
    bg = [("grad", "#FFFFFF", "#DCEAF6")] + [(circle(x, y, r), "#C9DDF0") for x, y, r in [(28, 30, 1.6), (36, 22, 1.1), (80, 52, 1.4), (76, 80, 1.8), (30, 74, 1.2), (60, 86, 1.0), (86, 36, 1.0)]]
    return bg, hat


def eid():
    moon_c, r = (70.0, 32.0), 11.0
    # crescent: a circle with a second circle cut out (evenOdd)
    crescent = circle(moon_c[0], moon_c[1], r) + " " + circle(moon_c[0] + 5.5, moon_c[1] - 3.5, r * 0.85)
    deco = [(crescent, "#F4C542", "evenOdd"), (star(83, 46, 3.4), "#FFE08A"), (star(40, 26, 2.4), "#FFE08A"), (star(28, 44, 1.8), "#FFE08A")]
    bg = [("grad", "#127A6E", "#052A2C")]
    return bg, deco


def puja():
    deco = []
    # a drooping marigold garland across the top
    for i in range(11):
        t = i / 10
        x = 30 + 48 * t
        y = 24 + 10 * 4 * t * (1 - t)
        deco.append((circle(x, y, 3.0), "#FF9800" if i % 2 == 0 else "#FFC107"))
        deco.append((circle(x, y, 1.1), "#D9541E"))
    for x in (34, 54, 74):
        y = 24 + 10 * 4 * ((x - 30) / 48) * (1 - (x - 30) / 48) + 4
        deco.append((poly(lambda a, b: (x + a, y + b), [("M", (0, 0)), ("Q", (3.5, 4), (0, 9)), ("Q", (-3.5, 4), (0, 0)), ("Z",)]), "#2E7D32"))
    # a little diya with its flame
    dx, dy = 66.0, 78.0
    deco.append((f"M{dx - 9},{dy} Q{dx},{dy + 10} {dx + 9},{dy} Z", "#B5501E"))
    deco.append((f"M{dx},{dy - 10} Q{dx + 3.4},{dy - 4} {dx},{dy - 1} Q{dx - 3.4},{dy - 4} {dx},{dy - 10} Z", "#FFC145"))
    bg = [("grad", "#FFE3A3", "#F2994A")]
    return bg, deco


def new_year():
    f = place(axis(1.5), 45, 0.8)
    cone = [
        (poly(f, [("M", (-10, 0)), ("L", (0, -24)), ("L", (10, 0)), ("Q", (0, 4), (-10, 0)), ("Z",)]), "#8E44AD"),
        (poly(f, [("M", (-6.7, -8)), ("L", (6.7, -8)), ("L", (5.0, -12)), ("L", (-5.0, -12)), ("Z",)]), "#F4C542"),
        (poly(f, [("M", (-3.3, -16)), ("L", (3.3, -16)), ("L", (1.7, -20)), ("L", (-1.7, -20)), ("Z",)]), "#F4C542"),
    ]
    top = f(0, -24)
    cone.append((star(top[0], top[1], 4.2), "#F4C542"))
    deco = list(cone)
    strokes = []
    for (cx, cy, r, col) in [(30, 34, 9, "#F4C542"), (78, 72, 8, "#FF7AA2"), (34, 72, 5, "#4FC3F7")]:
        for i in range(10):
            a = i * math.pi / 5
            strokes.append((f"M{cx + r * 0.45 * math.cos(a):.2f},{cy + r * 0.45 * math.sin(a):.2f} L{cx + r * math.cos(a):.2f},{cy + r * math.sin(a):.2f}", col))
    bg = [("grad", "#3A1F6E", "#0A0714")]
    return bg, deco, strokes


# ------------------------------------------------------------------ writers
def vector(body):
    return ('<?xml version="1.0" encoding="utf-8"?>\n<!-- generated by tools/icons/festival_icons.py -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"\n'
            '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n' + body + '</vector>\n')


def leaf_xml(top="#45D08A", top2="#2BB673", bottom="#1C9A62", bottom2="#0E6B41"):
    g = lambda clip, a, b, y0, y1: (
        f'        <group>\n            <clip-path android:pathData="{clip}" />\n            <path android:pathData="{LEAF}">\n'
        f'                <aapt:attr name="android:fillColor">\n                    <gradient android:type="linear" android:startX="0" android:startY="{y0}" android:endX="0" android:endY="{y1}"\n'
        f'                        android:startColor="{a}" android:endColor="{b}" />\n                </aapt:attr>\n            </path>\n        </group>\n')
    return (f'    <group android:translateX="{TX}" android:translateY="{TY}" android:rotation="-45" android:scaleX="{S}" android:scaleY="{S}">\n'
            + g(CLIP_TOP, top, top2, -1.2, 0) + g(CLIP_BOTTOM, bottom, bottom2, 0, 1.2) + '    </group>\n')


def paths_xml(items):
    out = ""
    for it in items:
        d, col = it[0], it[1]
        fill = f' android:fillType="{it[2]}"' if len(it) > 2 else ""
        out += f'    <path android:pathData="{d}" android:fillColor="{col}"{fill} />\n'
    return out


def strokes_xml(items):
    return "".join(f'    <path android:pathData="{d}" android:strokeColor="{col}" android:strokeWidth="2" android:strokeLineCap="round" />\n' for d, col in items)


def background_xml(bg):
    (_, a, b), rest = bg[0], bg[1:]
    grad = ('    <path android:pathData="M0,0h108v108h-108z">\n        <aapt:attr name="android:fillColor">\n'
            f'            <gradient android:type="radial" android:centerX="40" android:centerY="34" android:gradientRadius="96"\n'
            f'                android:startColor="{a}" android:endColor="{b}" />\n        </aapt:attr>\n    </path>\n')
    return vector(grad + paths_xml(rest))


def svg_preview(bg, under, over, strokes=()):
    (_, a, b), rest = bg[0], bg[1:]
    leaf = (f'<g transform="translate({TX},{TY}) rotate(-45) scale({S})"><clipPath id="t"><path d="{CLIP_TOP}"/></clipPath><clipPath id="b"><path d="{CLIP_BOTTOM}"/></clipPath>'
            f'<path d="{LEAF}" fill="#3CC47F" clip-path="url(#t)"/><path d="{LEAF}" fill="#168C55" clip-path="url(#b)"/></g>')
    p = lambda items: "".join(f'<path d="{i[0]}" fill="{i[1]}"' + (' fill-rule="evenodd"' if len(i) > 2 else "") + "/>" for i in items)
    s = "".join(f'<path d="{d}" stroke="{c}" stroke-width="2" stroke-linecap="round" fill="none"/>' for d, c in strokes)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="432" height="432" viewBox="0 0 108 108"><defs><radialGradient id="g" cx="0.37" cy="0.31" r="0.9">'
            f'<stop offset="0" stop-color="{a}"/><stop offset="1" stop-color="{b}"/></radialGradient><clipPath id="mask"><circle cx="54" cy="54" r="36"/></clipPath></defs>'
            f'<g clip-path="url(#mask)"><rect width="108" height="108" fill="url(#g)"/>{p(rest)}{p(under)}{leaf}{p(over)}{s}</g></svg>')


icons = {}
bg, hat = christmas(); icons["christmas"] = (bg, [], hat, [])
bg, deco = eid(); icons["eid"] = (bg, deco, [], [])
bg, deco = puja(); icons["puja"] = (bg, [], deco, [])
bg, deco, strokes = new_year(); icons["newyear"] = (bg, [], deco, strokes)

for name, (bg, under, over, strokes) in icons.items():
    open(os.path.join(RES, "drawable", f"ic_launcher_background_{name}.xml"), "w").write(background_xml(bg))
    open(os.path.join(RES, "drawable", f"ic_launcher_foreground_{name}.xml"), "w").write(vector(paths_xml(under) + leaf_xml() + paths_xml(over) + strokes_xml(strokes)))
    open(os.path.join(RES, "mipmap-anydpi-v26", f"ic_launcher_{name}.xml"), "w").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        f'    <background android:drawable="@drawable/ic_launcher_background_{name}"/>\n'
        f'    <foreground android:drawable="@drawable/ic_launcher_foreground_{name}"/>\n'
        '    <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>\n</adaptive-icon>\n')
    if PREVIEW:
        os.makedirs(PREVIEW, exist_ok=True)
        open(os.path.join(PREVIEW, name + ".svg"), "w").write(svg_preview(bg, under, over, strokes))
print("icons:", ", ".join(icons))
