"""amend Christmas stickers: "Mendy", the amend leaf-bubble with its mending seam, in winter.
Every sticker is drawn here from scratch as SVG, then rendered to 512×512 WebP."""
import os, subprocess, sys
from PIL import Image

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)

LEAF_HI, LEAF, LEAF_LO, INK = "#7BF0B0", "#2BB673", "#178A52", "#0B3D26"
RED, RED_LO, GOLD, SNOW, SKIN_BLUSH = "#E5383B", "#A4161A", "#F4C542", "#F7FBFF", "#FF8FA3"

DEFS = f"""
<defs>
  <linearGradient id="body" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0" stop-color="{LEAF_HI}"/><stop offset="0.55" stop-color="{LEAF}"/><stop offset="1" stop-color="{LEAF_LO}"/>
  </linearGradient>
  <linearGradient id="red" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FF5A5F"/><stop offset="1" stop-color="{RED_LO}"/></linearGradient>
  <linearGradient id="gold" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFE08A"/><stop offset="1" stop-color="#E0A800"/></linearGradient>
  <linearGradient id="pine" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3FBF7F"/><stop offset="1" stop-color="#14704A"/></linearGradient>
  <radialGradient id="glow"><stop offset="0" stop-color="#FFF3B0" stop-opacity="0.95"/><stop offset="1" stop-color="#FFF3B0" stop-opacity="0"/></radialGradient>
  <radialGradient id="globe" cx="0.4" cy="0.35" r="0.7"><stop offset="0" stop-color="#E8F6FF" stop-opacity="0.65"/><stop offset="1" stop-color="#9CCBEA" stop-opacity="0.35"/></radialGradient>
  <clipPath id="bodyclip"><path d="M100,18 C150,46 168,108 144,150 C124,184 76,184 56,150 C32,108 50,46 100,18 Z"/></clipPath>
  <filter id="cut" x="-20%" y="-20%" width="140%" height="140%">
    <feMorphology in="SourceAlpha" operator="dilate" radius="9" result="fat"/>
    <feFlood flood-color="#FFFFFF"/><feComposite in2="fat" operator="in" result="white"/>
    <feGaussianBlur in="fat" stdDeviation="5" result="blur"/><feOffset in="blur" dy="5" result="sh"/>
    <feFlood flood-color="#000000" flood-opacity="0.22"/><feComposite in2="sh" operator="in" result="shadow"/>
    <feMerge><feMergeNode in="shadow"/><feMergeNode in="white"/><feMergeNode in="SourceGraphic"/></feMerge>
  </filter>
</defs>"""

BODY = "M100,18 C150,46 168,108 144,150 C124,184 76,184 56,150 C32,108 50,46 100,18 Z"
# the mend: a seam with little stitches across the leaf, like the one in amend's icon
SEAM = """<path d="M114,174 Q140,152 150,118" fill="none" stroke="#0E5F3A" stroke-width="2.6" stroke-linecap="round" opacity="0.45"/>
<g stroke="#E9FFF3" stroke-width="2.6" stroke-linecap="round" opacity="0.9">
  <line x1="122" y1="160" x2="130" y2="168"/><line x1="134" y1="148" x2="143" y2="153"/><line x1="142" y1="133" x2="151" y2="136"/></g>"""


def face(kind):
    blush = f'<ellipse cx="68" cy="134" rx="9" ry="5.5" fill="{SKIN_BLUSH}" opacity="0.75"/><ellipse cx="132" cy="134" rx="9" ry="5.5" fill="{SKIN_BLUSH}" opacity="0.75"/>'
    eye = lambda x: f'<ellipse cx="{x}" cy="122" rx="6.5" ry="8.5" fill="{INK}"/><circle cx="{x+2.2}" cy="118.5" r="2.4" fill="#fff"/>'
    if kind == "happy":
        return eye(82) + eye(118) + blush + f'<path d="M88,136 Q100,150 112,136 Q100,142 88,136 Z" fill="{INK}"/><path d="M93,141 Q100,146 107,141" fill="#FF6B81"/>'
    if kind == "smile":
        return eye(82) + eye(118) + blush + f'<path d="M90,137 Q100,146 110,137" fill="none" stroke="{INK}" stroke-width="3.4" stroke-linecap="round"/>'
    if kind == "cozy":
        return (f'<path d="M75,123 Q82,116 89,123" fill="none" stroke="{INK}" stroke-width="3.6" stroke-linecap="round"/>'
                f'<path d="M111,123 Q118,116 125,123" fill="none" stroke="{INK}" stroke-width="3.6" stroke-linecap="round"/>' + blush +
                f'<path d="M92,137 Q100,144 108,137" fill="none" stroke="{INK}" stroke-width="3.4" stroke-linecap="round"/>')
    if kind == "shiver":
        return (eye(82) + eye(118) + '<ellipse cx="68" cy="134" rx="9" ry="5.5" fill="#9FD3FF" opacity="0.8"/><ellipse cx="132" cy="134" rx="9" ry="5.5" fill="#9FD3FF" opacity="0.8"/>'
                f'<path d="M86,140 l5,-4 l5,4 l5,-4 l5,4 l5,-4 l3,3" fill="none" stroke="{INK}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>')
    if kind == "sleep":
        return (f'<path d="M75,124 Q82,129 89,124" fill="none" stroke="{INK}" stroke-width="3.6" stroke-linecap="round"/>'
                f'<path d="M111,124 Q118,129 125,124" fill="none" stroke="{INK}" stroke-width="3.6" stroke-linecap="round"/>' + blush +
                f'<ellipse cx="100" cy="140" rx="4" ry="3" fill="{INK}"/>')
    if kind == "love":
        h = lambda x: f'<path d="M{x},128 C{x-12},120 {x-8},110 {x},116 C{x+8},110 {x+12},120 {x},128 Z" fill="{RED}"/>'
        return h(82) + h(118) + blush + f'<path d="M88,136 Q100,150 112,136 Q100,142 88,136 Z" fill="{INK}"/>'
    if kind == "wink":
        return (eye(82) + f'<path d="M111,123 Q118,116 125,123" fill="none" stroke="{INK}" stroke-width="3.6" stroke-linecap="round"/>' + blush +
                f'<path d="M88,136 Q100,150 112,136 Q100,142 88,136 Z" fill="{INK}"/>')
    if kind == "wow":
        return eye(82) + eye(118) + blush + f'<ellipse cx="100" cy="141" rx="6" ry="7" fill="{INK}"/>'
    raise ValueError(kind)


def arms(pose):
    a = lambda d: f'<path d="{d}" fill="none" stroke="{LEAF_LO}" stroke-width="9" stroke-linecap="round"/>'
    return {
        "wave": a("M52,140 Q34,138 30,124") + a("M148,132 Q168,112 172,92"),
        "hold": a("M54,142 Q66,160 84,158") + a("M146,142 Q134,160 116,158"),
        "down": a("M52,140 Q38,150 36,164") + a("M148,140 Q162,150 164,164"),
        "up": a("M52,130 Q34,110 36,88") + a("M148,130 Q166,110 164,88"),
        "cup": a("M54,142 Q70,162 86,156") + a("M146,140 Q158,150 160,164"),
        "none": "",
    }[pose]


FEET = f'<ellipse cx="80" cy="180" rx="13" ry="7" fill="{LEAF_LO}"/><ellipse cx="120" cy="180" rx="13" ry="7" fill="{LEAF_LO}"/>'


def mendy(x, y, s=1.0, rot=0, expr="happy", pose="wave", feet=True, over="", under=""):
    """Mendy in a 200×200 frame, placed at (x, y) on the 512 canvas with scale s."""
    return (f'<g transform="translate({x},{y}) rotate({rot}) scale({s}) translate(-100,-100)">'
            f'{under}{arms(pose)}{FEET if feet else ""}<path d="{BODY}" fill="url(#body)"/>'
            f'<path d="M104,30 C130,46 146,72 148,100" fill="none" stroke="#fff" stroke-width="6" stroke-linecap="round" opacity="0.35" clip-path="url(#bodyclip)"/>'
            f'{SEAM}{face(expr)}{over}</g>')


SANTA_HAT = f"""<path d="M58,58 Q92,0 150,28 Q178,44 182,80 Q160,56 132,54 Z" fill="url(#red)"/>
<circle cx="184" cy="84" r="12" fill="{SNOW}"/>
<path d="M50,66 Q100,34 150,52 Q156,66 148,72 Q100,54 56,82 Q44,76 50,66 Z" fill="{SNOW}"/>"""
SCARF = f"""<path d="M50,150 Q100,176 150,150 L152,166 Q100,192 48,166 Z" fill="url(#red)"/>
<path d="M120,166 L130,206 L112,208 L106,170 Z" fill="url(#red)"/>
<g stroke="#fff" stroke-width="3" opacity="0.8"><line x1="64" y1="160" x2="66" y2="172"/><line x1="84" y1="166" x2="86" y2="178"/><line x1="104" y1="168" x2="104" y2="180"/><line x1="124" y1="164" x2="122" y2="176"/><line x1="140" y1="158" x2="138" y2="170"/></g>"""
EARMUFFS = f'<path d="M46,110 Q100,20 154,110" fill="none" stroke="{RED_LO}" stroke-width="7"/><circle cx="46" cy="112" r="15" fill="{SNOW}"/><circle cx="154" cy="112" r="15" fill="{SNOW}"/>'
ANTLERS = f"""<g fill="none" stroke="#7A4E2D" stroke-width="8" stroke-linecap="round">
<path d="M74,46 Q60,20 40,14"/><path d="M62,30 Q44,32 34,46"/><path d="M126,46 Q140,20 160,14"/><path d="M138,30 Q156,32 166,46"/></g>
<path d="M52,20 l-8,-8 M150,22 l8,-8" stroke="#3FBF7F" stroke-width="6" stroke-linecap="round"/>
<ellipse cx="46" cy="14" rx="9" ry="5" fill="#3FBF7F" transform="rotate(-30 46 14)"/><ellipse cx="156" cy="14" rx="9" ry="5" fill="#3FBF7F" transform="rotate(30 156 14)"/>"""
NOSE = f'<circle cx="100" cy="132" r="9" fill="{RED}"/><circle cx="97" cy="129" r="3" fill="#fff" opacity="0.7"/>'
STAR = lambda cx, cy, r, fill="url(#gold)": (
    f'<path d="' + "M" + " L".join(f"{cx + (r if i % 2 == 0 else r*0.45) * __import__('math').cos(-1.5708 + i*0.6283):.1f},{cy + (r if i % 2 == 0 else r*0.45) * __import__('math').sin(-1.5708 + i*0.6283):.1f}" for i in range(10)) + f' Z" fill="{fill}" stroke="#C98F00" stroke-width="2" stroke-linejoin="round"/>')


def flake(cx, cy, r, col=SNOW, w=4):
    import math
    out = []
    for i in range(6):
        a = i * math.pi / 3
        ex, ey = cx + r * math.cos(a), cy + r * math.sin(a)
        out.append(f'<line x1="{cx}" y1="{cy}" x2="{ex:.1f}" y2="{ey:.1f}"/>')
        mx, my = cx + r * 0.55 * math.cos(a), cy + r * 0.55 * math.sin(a)
        for d in (-0.6, 0.6):
            out.append(f'<line x1="{mx:.1f}" y1="{my:.1f}" x2="{mx + r*0.3*math.cos(a+d):.1f}" y2="{my + r*0.3*math.sin(a+d):.1f}"/>')
    return f'<g stroke="{col}" stroke-width="{w}" stroke-linecap="round">' + "".join(out) + "</g>"


def label(text, y=470, size=54, fill=RED, rot=-4, cx=256):
    return (f'<g transform="rotate({rot} {cx} {y})"><text x="{cx}" y="{y}" text-anchor="middle" font-family="Poppins" font-weight="700" font-size="{size}" '
            f'fill="#fff" stroke="#fff" stroke-width="14" stroke-linejoin="round">{text}</text>'
            f'<text x="{cx}" y="{y}" text-anchor="middle" font-family="Poppins" font-weight="700" font-size="{size}" fill="{fill}">{text}</text></g>')


def pine(x, y, s=1.0, lights=True, star=True):
    tiers = [(0, 70, 60), (40, 100, 80), (85, 130, 100)]
    g = f'<g transform="translate({x},{y}) scale({s})"><rect x="-12" y="150" width="24" height="26" rx="4" fill="#7A4E2D"/>'
    for top, h, w in tiers:
        g += f'<path d="M0,{top} L{w},{top + h} Q0,{top + h + 18} {-w},{top + h} Z" fill="url(#pine)"/>'
    if lights:
        cols = [RED, GOLD, "#4FC3F7", "#fff"]
        pts = [(-30, 70), (25, 78), (-45, 115), (10, 120), (50, 112), (-65, 160), (-20, 165), (30, 168), (70, 158)]
        for i, (px, py) in enumerate(pts):
            g += f'<circle cx="{px}" cy="{py}" r="7" fill="{cols[i % 4]}"/><circle cx="{px-2}" cy="{py-2}" r="2.2" fill="#fff" opacity="0.8"/>'
    if star:
        g += STAR(0, -4, 22)
    return g + "</g>"


def gift(x, y, w, h, box=RED, ribbon=GOLD, rot=0):
    return (f'<g transform="translate({x},{y}) rotate({rot})">'
            f'<rect x="{-w/2}" y="{-h/2}" width="{w}" height="{h}" rx="10" fill="{box}"/>'
            f'<rect x="{-w/2 - 6}" y="{-h/2 - 18}" width="{w + 12}" height="26" rx="8" fill="{box}" stroke="#00000022" stroke-width="2"/>'
            f'<rect x="-9" y="{-h/2 - 18}" width="18" height="{h + 18}" fill="{ribbon}"/>'
            # a bow made of two leaves
            f'<path d="M0,{-h/2 - 18} C-40,{-h/2 - 70} -60,{-h/2 - 20} 0,{-h/2 - 18} Z" fill="#3FBF7F"/>'
            f'<path d="M0,{-h/2 - 18} C40,{-h/2 - 70} 60,{-h/2 - 20} 0,{-h/2 - 18} Z" fill="{LEAF_LO}"/>'
            f'<circle cx="0" cy="{-h/2 - 18}" r="8" fill="{ribbon}"/></g>')


def snow_dots(seed, n=14, area=(30, 30, 480, 420), r=(4, 9)):
    import random
    rnd = random.Random(seed)
    return "".join(f'<circle cx="{rnd.uniform(area[0], area[2]):.0f}" cy="{rnd.uniform(area[1], area[3]):.0f}" r="{rnd.uniform(*r):.1f}" fill="{SNOW}" stroke="#CFE3F5" stroke-width="1.5"/>' for _ in range(n))


S = {}

# 1 — Merry Christmas: Mendy in a Santa hat, waving
S["01_merry"] = mendy(256, 230, 1.75, -4, "happy", "wave", over=SANTA_HAT) + label("Merry Christmas!", 470, 50)

# 2 — Brrr: wrapped in a scarf and earmuffs, shivering, snow falling
S["02_brrr"] = (mendy(256, 236, 1.7, 3, "shiver", "hold", over=EARMUFFS + SCARF) +
               flake(420, 110, 34, "#9FD3FF", 6) + label("Brrr…", 470, 64, "#2F7CF6", 3))

# 3 — For you: Mendy holding out a gift with a leaf bow
S["03_for_you"] = mendy(220, 220, 1.55, -6, "love", "hold") + gift(330, 330, 150, 120, RED, GOLD, 8) + label("For you!", 470, 60, RED, -3)

# 4 — Plant a tree: Mendy beside a little pine in a pot, decorated
S["04_plant_tree"] = (pine(330, 120, 1.05) + f'<path d="M262,300 L398,300 L384,380 L276,380 Z" fill="#C4693A"/><rect x="254" y="290" width="152" height="22" rx="8" fill="#D9824B"/>' +
                      mendy(160, 260, 1.35, 6, "smile", "up") + label("Plant a tree", 470, 56, LEAF_LO, -2))

# 5 — Reindeer: twig antlers and a red nose
S["05_reindeer"] = mendy(256, 250, 1.8, 0, "wink", "wave", over=ANTLERS + NOSE) + label("Ho ho grow!", 470, 56, LEAF_LO, 3)

# 6 — Cocoa: a warm mug, the steam makes a heart
MUG = (f'<g transform="translate(140,150)"><rect x="-30" y="-8" width="60" height="58" rx="12" fill="#fff" stroke="#D0D8E0" stroke-width="3"/>'
       f'<path d="M30,6 q22,0 22,18 q0,18 -22,18" fill="none" stroke="#D0D8E0" stroke-width="7"/>'
       f'<ellipse cx="0" cy="-6" rx="27" ry="7" fill="#6B3E26"/><path d="M-14,26 l6,-8 l6,8 l6,-8 l6,8" fill="none" stroke="{RED}" stroke-width="4" stroke-linecap="round"/></g>')
STEAM = '<g transform="translate(140,96) scale(0.6)"><path d="M-14,60 C-34,30 -14,14 -8,0 M14,60 C34,30 14,14 8,0" fill="none" stroke="#D8E2EA" stroke-width="7" stroke-linecap="round"/><path d="M0,-4 C-18,-22 -10,-42 4,-32 C18,-42 26,-22 0,-4 Z" fill="#FF8FA3"/></g>'
S["06_cocoa"] = mendy(240, 270, 1.55, -3, "cozy", "cup", over=MUG + STEAM) + label("Cozy", 478, 62, "#8A4B2A", -2)

# 7 — Snow friend: Mendy built a snowman wearing a leaf
SNOWMAN = (f'<g transform="translate(350,250)"><circle cx="0" cy="80" r="70" fill="{SNOW}" stroke="#CFE3F5" stroke-width="4"/>'
           f'<circle cx="0" cy="-15" r="50" fill="{SNOW}" stroke="#CFE3F5" stroke-width="4"/>'
           f'<circle cx="-16" cy="-24" r="6" fill="{INK}"/><circle cx="16" cy="-24" r="6" fill="{INK}"/>'
           f'<path d="M0,-12 l30,6 l-30,6 Z" fill="#F28C28"/><path d="M-16,8 Q0,18 16,8" fill="none" stroke="{INK}" stroke-width="4" stroke-linecap="round"/>'
           f'<path d="M-6,-62 C-40,-110 30,-120 10,-62 Z" fill="url(#body)"/><path d="M-50,20 Q0,40 50,20 L50,34 Q0,54 -50,34 Z" fill="url(#red)"/>'
           f'<circle cx="0" cy="60" r="6" fill="{INK}"/><circle cx="0" cy="90" r="6" fill="{INK}"/></g>')
S["07_snow_friend"] = flake(250, 90, 30, "#9FD3FF", 6) + SNOWMAN + mendy(150, 290, 1.25, -8, "happy", "up") + label("Snow buddies", 470, 52, "#2F7CF6", -3)

# 8 — Snow globe: a tiny forest and Mendy inside
GLOBE = (f'<g transform="translate(256,230)"><rect x="-120" y="150" width="240" height="56" rx="18" fill="#7A4E2D"/><rect x="-100" y="140" width="200" height="22" rx="8" fill="#9C6A43"/>'
         f'<circle cx="0" cy="0" r="170" fill="#BFE3FA"/>' + pine(-92, -40, 0.62, lights=False, star=False) + pine(98, -30, 0.55, lights=False, star=False) +
         f'<ellipse cx="0" cy="130" rx="160" ry="34" fill="{SNOW}"/>' + mendy(0, 50, 1.1, 0, "wow", "down") +
         snow_dots(8, 12, (-130, -140, 130, 100), (3, 6)) +
         f'<circle cx="0" cy="0" r="170" fill="url(#globe)" stroke="#E8F6FF" stroke-width="6"/><path d="M-120,-70 Q-100,-130 -40,-150" fill="none" stroke="#fff" stroke-width="12" stroke-linecap="round" opacity="0.7"/></g>')
S["08_snow_globe"] = GLOBE

# 9 — Sleepy: under a blanket, a stocking hanging, zZ
BLANKET = f'<path d="M30,140 Q100,120 170,140 L176,190 Q100,206 24,190 Z" fill="#2F7CF6"/><g fill="#fff" opacity="0.85">' + "".join(f'<circle cx="{40+i*22}" cy="{160 + (i%2)*14}" r="4"/>' for i in range(7)) + "</g>"
STOCKING = f'<g transform="translate(410,120) rotate(8)"><rect x="-26" y="0" width="52" height="24" rx="6" fill="{SNOW}"/><path d="M-22,24 L22,24 L22,92 Q22,118 -6,118 L-40,118 Q-58,116 -54,98 Q-50,86 -22,86 Z" fill="url(#red)"/></g>'
S["09_sleepy"] = STOCKING + mendy(230, 250, 1.6, -10, "sleep", "none", feet=False, over=BLANKET) + f'<text x="350" y="120" font-family="Poppins" font-weight="700" font-size="56" fill="#2F7CF6" stroke="#fff" stroke-width="10" paint-order="stroke">z</text><text x="380" y="80" font-family="Poppins" font-weight="700" font-size="40" fill="#2F7CF6" stroke="#fff" stroke-width="8" paint-order="stroke">Z</text>' + label("Silent night", 470, 52, "#2F7CF6", -2)

# 10 — Shine: Mendy holding up the tree-top star
S["10_shine"] = (f'<circle cx="256" cy="110" r="110" fill="url(#glow)"/>' + STAR(256, 108, 70) +
                 mendy(256, 300, 1.4, 0, "happy", "up") + "".join(f'<path d="M{x},{y} l6,-16 l6,16 l16,6 l-16,6 l-6,16 l-6,-16 l-16,-6 Z" fill="{GOLD}"/>' for x, y in [(90, 120), (400, 170), (110, 320), (410, 330)]) +
                 label("Shine bright!", 478, 54, "#C98F00", 2))

# 11 — Together: two Mendys under a leafy sprig with berries
SPRIG = (f'<g transform="translate(256,70)"><path d="M0,0 L0,40" stroke="#7A4E2D" stroke-width="6"/>'
         f'<path d="M0,40 C-60,20 -80,60 -40,80 C-20,70 -10,60 0,40 Z" fill="#3FBF7F"/><path d="M0,40 C60,20 80,60 40,80 C20,70 10,60 0,40 Z" fill="{LEAF_LO}"/>'
         f'<circle cx="-8" cy="50" r="10" fill="{RED}"/><circle cx="10" cy="54" r="10" fill="{RED}"/><circle cx="0" cy="40" r="10" fill="{RED}"/></g>')
S["11_together"] = (SPRIG + mendy(176, 300, 1.25, 10, "love", "hold") + mendy(336, 300, 1.25, -10, "happy", "hold", over=SANTA_HAT) +
                    '<path d="M256,210 C236,190 240,166 256,178 C272,166 276,190 256,210 Z" fill="#FF6B81"/>' + label("Better together", 478, 48, RED, -2))

# 12 — Gifts everywhere: Mendy jumping out of a gift box with confetti-snow
S["12_surprise"] = (flake(110, 110, 26, "#9FD3FF", 5) + flake(410, 90, 20, GOLD, 5) + mendy(256, 190, 1.35, 6, "wow", "up") +
                    gift(256, 370, 230, 140, "#2BB673", RED) + label("Surprise!", 488, 56, RED, -3))

for name, art in S.items():
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512">{DEFS}<g filter="url(#cut)">{art}</g></svg>'
    p = os.path.join(OUT, name + ".svg")
    open(p, "w").write(svg)
    png = p[:-4] + ".png"
    subprocess.run(["rsvg-convert", "-w", "512", "-h", "512", "-o", png, p], check=True)
    Image.open(png).save(p[:-4] + ".webp", "WEBP", quality=90, method=6)
print(len(S), "stickers")
