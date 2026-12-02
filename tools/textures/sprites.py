"""Wrought's item and block sprites, drawn by hand as pixel grids and written as PNGs (run from the repository root):

    python3 tools/textures/sprites.py            # writes the PNGs under src/main/resources/assets/wrought/textures
    python3 tools/textures/sprites.py preview    # also writes build/sprite-preview.png, tinted as in game

Vanilla rules: greyscale ramps the game tints (metal from the alloy's colour, handles from the wood), a one-pixel
dark outline, light from the top left. Metal layers use 'K' (outline) and '1'..'4' (dark to light); handle layers use
'k' (outline) and 'a'..'c'. Anything else is transparent. Pure Python, no imaging library needed.
"""
import os, struct, sys, zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import math
import draw

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
TEX = os.path.join(ROOT, "src/main/resources/assets/wrought/textures")

GREY = {"K": 0x3C3C3C, "1": 0x707070, "2": 0x9C9C9C, "3": 0xC8C8C8, "4": 0xF0F0F0,
        "k": 0x3E3E3E, "a": 0x7E7E7E, "b": 0xA8A8A8, "c": 0xD2D2D2}
METAL = set("K1234")
WOOD = set("kabc")


def grid(text):
    rows = [r for r in text.strip("\n").split("\n")]
    rows = [r.split("|")[1] if "|" in r else r for r in rows]
    assert len(rows) == 16, len(rows)
    for r in rows:
        assert len(r) == 16, (len(r), r)
    return rows


def handle(length, x0=1, y0=14):
    """A vanilla-style diagonal stick from the bottom left, `length` steps long: light core, shadow below right, outline."""
    px = {}
    for t in range(length):
        x, y = x0 + t, y0 - t
        px[(x, y)] = "c" if t % 3 == 0 else "b"
        px[(x + 1, y)] = "a"
    out = dict(px)
    for (x, y) in px:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (x + dx, y + dy)
            if q not in px and 0 <= q[0] < 16 and 0 <= q[1] < 16:
                out[q] = "k"
    return out


def compose(head_rows, hnd):
    """Tool: the handle under the head grid. Returns 16 strings."""
    rows = [list("." * 16) for _ in range(16)]
    for (x, y), c in hnd.items():
        rows[y][x] = c
    for y, r in enumerate(head_rows):
        for x, c in enumerate(r):
            if c != ".":
                rows[y][x] = c
    return ["".join(r) for r in rows]


# ----- tools: head drawn over a diagonal handle -----

PICKAXE = grid("""
0 |................|
1 |....KKKKK.......|
2 |...K44433KK.....|
3 |....KK33322KK...|
4 |......KK3221K...|
5 |.......K32211K..|
6 |......K.K2K11K..|
7 |.........KK11K..|
8 |..........K11K..|
9 |..........K11K..|
10|...........KK...|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

AXE = grid("""
0 |................|
1 |.......KKK......|
2 |......K433KK....|
3 |.....K4333221K..|
4 |.....K3332211K..|
5 |......KK32211K..|
6 |.......K3221K...|
7 |......K.KKKK....|
8 |................|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

SHOVEL = grid("""
0 |................|
1 |.........KKKK...|
2 |........K4433K..|
3 |.......K443322K.|
4 |.......K433221K.|
5 |........K32211K.|
6 |........K3211K..|
7 |.......K.KKKK...|
8 |................|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

HOE = grid("""
0 |................|
1 |.....KKKKKK.....|
2 |....K443332KK...|
3 |.....KKK3221K...|
4 |........K21K....|
5 |.......K.KK.....|
6 |................|
7 |................|
8 |................|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

SPEAR = grid("""
0 |............KKK.|
1 |...........K43K.|
2 |..........K432K.|
3 |.........K4321K.|
4 |........K4321K..|
5 |........K321K...|
6 |.......K.KKK....|
7 |................|
8 |................|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

# Tanged blades: blade, guard and pommel are metal; the grip between guard and pommel is the handle (scales).
SWORD = grid("""
0 |.............KKK|
1 |............K43K|
2 |...........K432K|
3 |..........K432K.|
4 |.........K432K..|
5 |........K432K...|
6 |.......K432K....|
7 |......K432K.....|
8 |..KK.K432K......|
9 |..K3K432K.......|
10|...K322K........|
11|....K2K.........|
12|...K..K.........|
13|................|
14|.KK.............|
15|.K2K............|
""")

KATANA = grid("""
0 |..............KK|
1 |.............K4K|
2 |............K43K|
3 |...........K43K.|
4 |..........K432K.|
5 |.........K432K..|
6 |........K432K...|
7 |.......K432K....|
8 |......K432K.....|
9 |....KK432K......|
10|....K22KK.......|
11|.....KK.........|
12|................|
13|................|
14|................|
15|.KK.............|
""")

DAGGER = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |..........KKK...|
5 |.........K43K...|
6 |........K432K...|
7 |.......K432K....|
8 |......K432K.....|
9 |...KK.K32K......|
10|...K3K32K.......|
11|....K22K........|
12|...K..K.........|
13|................|
14|..KK............|
15|..K2K...........|
""")

# grip lengths (steps of the diagonal handle) per tool
# ----- tier 2 (6 ingots) and tier 3 (9 ingots) heads -----

SHOVEL_PICKAXE = grid("""
0 |................|
1 |....KKKKK.......|
2 |...K44433KK.....|
3 |....KK33322KKK..|
4 |......KK32221K..|
5 |.......K322211K.|
6 |......K.K22111K.|
7 |.........K2111K.|
8 |.........K2111K.|
9 |.........K111K..|
10|..........KKK...|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

PICKAXE_AXE = grid("""
0 |................|
1 |....KKKK........|
2 |...K4433KKK.....|
3 |..K443332221KK..|
4 |..K4333KK3221K..|
5 |...K33K..K221K..|
6 |....KK.K..K21K..|
7 |...........K1K..|
8 |...........K1K..|
9 |............K...|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

SHOVEL_AXE = grid("""
0 |................|
1 |....KKKK........|
2 |...K4433KKKK....|
3 |..K4433322221K..|
4 |..K4333KK22211K.|
5 |...K33K..K2211K.|
6 |....KK.K.K2111K.|
7 |.........K111K..|
8 |..........KKK...|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

SHOVEL_HOE = grid("""
0 |................|
1 |...KKKKKK.......|
2 |..K4433332KKK...|
3 |...KKKK322221K..|
4 |.......K322211K.|
5 |......K.K22111K.|
6 |.........K2111K.|
7 |.........K111K..|
8 |..........KKK...|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

BATTLEAXE = grid("""
0 |.....KKKK.......|
1 |....K4443K......|
2 |...K444333KKKK..|
3 |...K4433K322221K|
4 |...K433K.K32211K|
5 |....K3K.K.K3211K|
6 |.....K.K...K221K|
7 |............K21K|
8 |.............KK.|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

SCYTHE = grid("""
0 |................|
1 |..KKKKKKKK......|
2 |.K4443333322KK..|
3 |.K3KKKK333221K..|
4 |..K....KK3221K..|
5 |.........K21K...|
6 |........K.KK....|
7 |................|
8 |................|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

SLEDGEHAMMER = grid("""
0 |................|
1 |.....KKK........|
2 |....K443KK......|
3 |...K4443332KK...|
4 |....KK4333222KK.|
5 |......KK3322211K|
6 |.......KKK22111K|
7 |......K...KK11K.|
8 |............KK..|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

GREATSWORD = grid("""
0 |............KKKK|
1 |...........K443K|
2 |..........K4432K|
3 |.........K4432K.|
4 |........K4432K..|
5 |.......K4432K...|
6 |......K4432K....|
7 |.KK..K4432K.....|
8 |.K3KK4432K......|
9 |..K34432K.......|
10|...K332K........|
11|....K22KK.......|
12|...K.KK3K.......|
13|.......KK.......|
14|KK..............|
15|K2K.............|
""")

NAGINATA = grid("""
0 |............KKK.|
1 |...........K44K.|
2 |..........K443K.|
3 |.........K4432K.|
4 |.........K432K..|
5 |........K4321K..|
6 |........K321K...|
7 |.......K.KKK....|
8 |................|
9 |................|
10|................|
11|................|
12|................|
13|................|
14|................|
15|................|
""")

ULTRA_GREATSWORD = grid("""
0 |...........KKKKK|
1 |..........K4432K|
2 |.........K44332K|
3 |........K44332K.|
4 |.......K44332K..|
5 |......K44332K...|
6 |.KK..K44332K....|
7 |.K3KK44332K.....|
8 |..K344332K......|
9 |...K33332K......|
10|...K3222KK......|
11|....K22K33K.....|
12|...K.KKK33K.....|
13|........KKK.....|
14|KK..............|
15|K2K.............|
""")

OODACHI = grid("""
0 |.............KKK|
1 |............K44K|
2 |...........K443K|
3 |..........K432K.|
4 |.........K432K..|
5 |........K432K...|
6 |.......K432K....|
7 |......K432K.....|
8 |.....K432K......|
9 |....K432K.......|
10|..KK432K........|
11|..K322K.........|
12|...KKK..........|
13|................|
14|................|
15|KK..............|
""")

GREATSHIELD = grid("""
0 |................|
1 |..KKKKKKKKKKKK..|
2 |.K444444333332K.|
3 |.K443333333322K.|
4 |.K433333333222K.|
5 |.K433334433222K.|
6 |.K433344443222K.|
7 |.K433344443222K.|
8 |.K433334432221K.|
9 |.K433333322221K.|
10|.K333333222221K.|
11|..K3333222221K..|
12|..K3332222211K..|
13|...K32222211K...|
14|....KK2211KK....|
15|......KKKK......|
""")

TOOLS = {
    "pickaxe": (PICKAXE, 9), "axe": (AXE, 9), "shovel": (SHOVEL, 9), "hoe": (HOE, 9), "spear": (SPEAR, 9),
    "sword": (SWORD, 3), "katana": (KATANA, 4), "dagger": (DAGGER, 2),
    "shovel_pickaxe": (SHOVEL_PICKAXE, 9), "pickaxe_axe": (PICKAXE_AXE, 9), "shovel_axe": (SHOVEL_AXE, 9), "shovel_hoe": (SHOVEL_HOE, 9),
    "battleaxe": (BATTLEAXE, 9), "scythe": (SCYTHE, 9), "sledgehammer": (SLEDGEHAMMER, 9), "greatsword": (GREATSWORD, 2), "naginata": (NAGINATA, 10),
    "ultra_greatsword": (ULTRA_GREATSWORD, 2), "oodachi": (OODACHI, 2), "greatshield": (GREATSHIELD, 0),
}
TANGED_GRIP_START = {"sword": (2, 13), "katana": (2, 14), "dagger": (3, 13), "greatsword": (1, 13), "ultra_greatsword": (1, 13), "oodachi": (0, 14)}


def tool_rows(name):
    """A tool's 16 pixel sprite: drawn from shapes (draw.py) where it has been redrawn that way, else its typed grid."""
    if name in draw.DRAWN:
        return draw.tool(name, 16)[0]
    head, length = TOOLS[name]
    if name in TANGED_GRIP_START:
        x0, y0 = TANGED_GRIP_START[name]
        return compose(head, handle(length, x0, y0))
    return compose(head, handle(length))


def part_rows(name):
    """A head or blade on its own, in the middle of its icon (and of its mould)."""
    if name == "greatshield":
        return GREATSHIELD
    return draw.head_only(tool_rows(name))


def interior(rows):
    """Metal pixels of a sprite that aren't outline."""
    return {(x, y) for y, r in enumerate(rows) for x, c in enumerate(r) if c in "1234"}


def slot_points(name, n=16):
    """Where a tool's inlay slots sit on its sprite, as the top-left pixel of each: given with the shape for drawn tools,
    else spread along the head as far apart as they will go."""
    count = 4 if name in ("ultra_greatsword", "oodachi", "greatshield") else 3 if name in ("sledgehammer", "greatsword", "naginata") else 2
    if name in draw.DRAWN:
        rows, _, pts = draw.tool(name, n)
        inside = interior(rows)
        out = []
        for (x, y) in pts[:count]:
            best = min(inside, key=lambda q: (q[0] - x) ** 2 + (q[1] - y) ** 2)
            out.append(best)
        return out
    rows = tool_rows(name)
    inside = interior(rows)
    fits = [q for q in sorted(inside) if all((q[0] + dx, q[1] + dy) in inside for dx in (0, 1) for dy in (0, 1))] or sorted(inside)
    cx = sum(q[0] for q in fits) / len(fits); cy = sum(q[1] for q in fits) / len(fits)
    picked = [min(fits, key=lambda q: (q[0] - cx) ** 2 + (q[1] - cy) ** 2)] if count % 2 else []
    while len(picked) < count:
        if not picked:
            picked.append(max(fits, key=lambda q: (q[0] - cx) ** 2 + (q[1] - cy) ** 2))
            continue
        picked.append(max(fits, key=lambda q: min((q[0] - a) ** 2 + (q[1] - b) ** 2 for a, b in picked)))
    return sorted(picked, key=lambda q: (q[1], q[0]), reverse=True)


# ----- finish and grain -----
# Two sparse layers over a head, each a copy of some of its pixels, so that tinted like the metal they vanish. The
# speck layer is the surface the making left: darker pits on a casting, bright facets where a hammer worked it. The
# grain layer is wavy lines, tinted towards whatever was folded into the metal, the more of it the stronger.

def _scatter(x, y):
    h = (x * 73856093) ^ (y * 19349663) ^ 0x5BD1E995
    h = (h ^ (h >> 13)) * 0x5BD1E995 & 0xFFFFFFFF
    return (h ^ (h >> 15)) % 100


def glow_rows(rows):
    """The lit layer of a glowing head: the rim of the metal along its top and left, where the light catches, and its
    brightest pixels, drawn full white so the glow's colour shows true. The rest of the head keeps its own shading."""
    inside = interior(rows)
    out = []
    for y, r in enumerate(rows):
        out.append("".join("4" if (x, y) in inside and (c == "4" or (x, y - 1) not in inside or (x - 1, y) not in inside) else "."
                           for x, c in enumerate(r)))
    return out


def finish_rows(rows):
    """(speck rows, grain rows) for a sprite: its interior metal pixels shared out between the two layers."""
    n = len(rows)
    k = n / 16
    speck = [["."] * n for _ in range(n)]
    grain = [["."] * n for _ in range(n)]
    for (x, y) in interior(rows):
        wave = math.sin((x + y) * 1.1 / k + 1.6 * math.sin((x - y) * 0.45 / k))
        if wave > 0.72:
            grain[y][x] = rows[y][x]
        elif rows[y][x] != "4" and _scatter(x, y) < 22:
            speck[y][x] = rows[y][x]
    return ["".join(r) for r in speck], ["".join(r) for r in grain]


# ----- other items -----

INGOT = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |.........KKKK...|
5 |......KKK4444K..|
6 |...KKK4444333K..|
7 |.KK44443333222K.|
8 |K4443333222KK1K.|
9 |K33332222KK111K.|
10|K222222KK1111K..|
11|.KK22KK1111KK...|
12|...KK1111KK.....|
13|.....KKKK.......|
14|................|
15|................|
""")

CAKE = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |....KKKKKKKK....|
5 |..KK44444333KK..|
6 |.K444433333322K.|
7 |.K433333333222K.|
8 |.K233333322221K.|
9 |.K122222222111K.|
10|.K111222211111K.|
11|..KK11111111KK..|
12|....KKKKKKKK....|
13|................|
14|................|
15|................|
""")

SLAG = grid("""
0 |................|
1 |................|
2 |................|
3 |........KK......|
4 |...KK..K21K.....|
5 |..K21KK2111K.K..|
6 |.K2111K1K111K1K.|
7 |.K11K1111K1111K.|
8 |..K111K.K1111K..|
9 |.K2111KK11K11K..|
10|.K111111111K1K..|
11|..KK1K1111KKK...|
12|....K.KKKK......|
13|................|
14|................|
15|................|
""")

HANDLE = grid("""
0 |................|
1 |................|
2 |.............kk.|
3 |............kcak|
4 |...........kcak.|
5 |..........kbak..|
6 |.........kcak...|
7 |........kbak....|
8 |.......kbak.....|
9 |......kcak......|
10|.....kbak.......|
11|....kbak........|
12|...kcak.........|
13|..kbak..........|
14|..kak...........|
15|...k............|
""")

def hammer_rows():
    """A smith's cross-peen hammer (see draw.smithing_hammer)."""
    shapes, bend, wrap, _, _ = draw.smithing_hammer(0.5, 1.0)
    return draw.raster(16, shapes, bend, wrap)


HAMMER = hammer_rows()



# ----- block overlays -----

def noise(seed, levels):
    """A 16x16 greyscale field of 'levels' characters, deterministic, smoothed a little (for the pool surfaces)."""
    import random
    rnd = random.Random(seed)
    v = [[rnd.random() for _ in range(16)] for _ in range(16)]
    out = []
    for y in range(16):
        row = ""
        for x in range(16):
            a = (2 * v[y][x] + v[y][(x + 1) % 16] + v[(y + 1) % 16][x] + v[y][(x - 1) % 16] + v[(y - 1) % 16][x]) / 6
            row += levels[min(len(levels) - 1, int(a * len(levels) * 1.6 - len(levels) * 0.3) if a > 0.19 else 0)]
        out.append(row)
    return out


# ----- a pool of molten metal -----
# The surface moves: slow bright swells crossing darker veins, 16 frames that loop and tile. It is kept light and low
# in contrast so that the tint (the metal's colour with its glow) decides the colour. A pool that is partly solid wears
# a crust over that: dark plates with the melt showing in the cracks between them, drawn as a second layer so it can
# take the plain metal colour while the melt under it still glows.
MOLTEN_FRAMES = 16


def molten_frame(t):
    import math
    rows = []
    for y in range(16):
        r = []
        for x in range(16):
            a = 2 * math.pi
            v = (0.50 + 0.26 * math.sin(a * ((x + 2 * y) / 16 + t / MOLTEN_FRAMES))
                 + 0.16 * math.sin(a * ((2 * x - y) / 16 - t / MOLTEN_FRAMES) + 1.3)
                 + 0.10 * math.sin(a * ((x + y) / 8 + 2 * t / MOLTEN_FRAMES) + 0.6))
            r.append(int(0xB4 + max(0.0, min(1.0, v)) * (0xFF - 0xB4)))
        rows.append(r)
    return rows


def crust_rows():
    """Plates of set metal over a pool: each plate is the ground nearest one of a few scattered points, and the lines
    where two plates meet are left open. It tiles."""
    sites = [(2, 3), (9, 1), (13, 6), (6, 8), (1, 11), (11, 12), (5, 14)]

    def nearest(x, y):
        d = sorted((min(abs(x - sx), 16 - abs(x - sx)) ** 2 + min(abs(y - sy), 16 - abs(y - sy)) ** 2, k) for k, (sx, sy) in enumerate(sites))
        return d[0][1], d[1][0] - d[0][0]
    rows = []
    for y in range(16):
        r = ""
        for x in range(16):
            k, edge = nearest(x, y)
            r += "." if edge < 5 else "1" if edge < 16 else "23"[(x * 7 + y * 3 + k) % 5 == 0]
        rows.append(r)
    return rows


def molten_pngs(block):
    raw = b""
    for t in range(MOLTEN_FRAMES):
        for r in molten_frame(t):
            raw += b"\x00" + b"".join(struct.pack(">BBBB", v, v, v, 255) for v in r)
    write_png(os.path.join(block, "molten.png"), 16, 16 * MOLTEN_FRAMES, raw)
    with open(os.path.join(block, "molten.png.mcmeta"), "w") as f:
        f.write('{"animation": {"frametime": 4, "interpolate": true}}\n')
    png(os.path.join(block, "molten_crust.png"), crust_rows(), METAL)


SOLID = noise(11, "1223")   # a set cake: duller

# A mould's cavity: the part's silhouette sunk into the sandstone (its outline the cavity wall, in shadow).
# A mould's cavity is a recess pressed into the sand: its wall is in shadow along the top and left, catches the light
# along the bottom and right, and the floor between is darker than the sand around it.
CAVITY = {"shadow": 0x5A4A2C, "floor": 0x8C784C, "lit": 0xBCA874}


def cavity_png(path, rows):
    inside = {(x, y) for y, r in enumerate(rows) for x, c in enumerate(r) if c in METAL}
    raw = b""
    for y, r in enumerate(rows):
        raw += b"\x00"
        for x in range(len(r)):
            if (x, y) not in inside:
                raw += b"\x00\x00\x00\x00"
                continue
            v = CAVITY["shadow" if (x, y - 1) not in inside or (x - 1, y) not in inside
                       else "lit" if (x, y + 1) not in inside or (x + 1, y) not in inside else "floor"]
            raw += struct.pack(">BBBB", v >> 16 & 255, v >> 8 & 255, v & 255, 255)
    write_png(path, len(rows[0]), len(rows), raw)


def fill_rows(rows):
    """The metal lying in a cavity: the part's own shading, its drawn outline softened to a meniscus against the sand."""
    return [r.replace("K", "1") for r in rows]


# ----- two-block moulds: a 32 by 16 cavity across the left and right halves -----

def wide(inside):
    """32x16 rows from a silhouette test: outlined in 'K', shaded lighter towards the top."""
    cell = [[inside(x + 0.5, y + 0.5) for x in range(32)] for y in range(16)]
    rows = []
    for y in range(16):
        row = ""
        for x in range(32):
            if not cell[y][x]:
                row += "."
            elif any(not (0 <= x + dx < 32 and 0 <= y + dy < 16 and cell[y + dy][x + dx]) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                row += "K"
            else:
                above = sum(1 for yy in range(y) if cell[yy][x])
                below = sum(1 for yy in range(y + 1, 16) if cell[yy][x])
                row += "4321"[min(3, 4 * above // max(1, above + below + 1))]
        rows.append(row)
    return rows


def _ultra_greatsword(x, y):
    dy = abs(y - 8)
    if x < 1:
        return False
    if x < 7:
        return dy < 1.5          # tang
    if x < 9:
        return dy < 6            # guard
    return dy < min(3.5, (31.5 - x) * 0.55)


def _oodachi(x, y):
    dy = abs(y - (6.5 + 3 * ((x - 16) / 16) ** 2))   # a long shallow curve
    if x < 1:
        return False
    if x < 8:
        return dy < 1.2
    if x < 9.5:
        return dy < 3
    return dy < min(2.4, (31.5 - x) * 0.5)


def _greatshield(x, y):
    return abs((x - 16) / 13.5) ** 4 + abs((y - 8) / 7.2) ** 4 <= 1


WIDE_MOULDS = {"ultra_greatsword": wide(_ultra_greatsword), "oodachi": wide(_oodachi), "greatshield": wide(_greatshield)}

# mould shape id -> grid of what it casts
MOULDS = {"ingot": INGOT, **{name: part_rows(name) for name in TOOLS if name not in WIDE_MOULDS}}
for _name, _rows in WIDE_MOULDS.items():
    MOULDS[_name + "_left"] = [r[:16] for r in _rows]
    MOULDS[_name + "_right"] = [r[16:] for r in _rows]


# ----- coloured sprites (not tinted) -----

PIECE = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |................|
5 |......KKKK......|
6 |....KK3221K.....|
7 |...K322211K.....|
8 |...K2211211KK...|
9 |...K21122111K...|
10|....K1111121K...|
11|.....KK1111K....|
12|.......KKKK.....|
13|................|
14|................|
15|................|
""")
CHARCOAL = {"K": 0x15120F, "1": 0x2A2520, "2": 0x443C34, "3": 0x6A5F53}
COAL = {"K": 0x0B0B0F, "1": 0x1B1B21, "2": 0x2F2F3A, "3": 0x585870}

# The hearth: overlays drawn over a brick cube. The mouth in its front and the bed of coals on top, unlit and lit.
MOUTH = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |................|
5 |.....KKKKKK.....|
6 |....K111111K....|
7 |...K11111111K...|
8 |...K11111111K...|
9 |...K11122111K...|
10|...K11222211K...|
11|...K12233221K...|
12|...K22333322K...|
13|...KKKKKKKKKK...|
14|................|
15|................|
""")
BED = grid("""
0 |................|
1 |................|
2 |..KKKKKKKKKKKK..|
3 |..K1211231121K..|
4 |..K2113112211K..|
5 |..K1231121132K..|
6 |..K1112311211K..|
7 |..K3211123112K..|
8 |..K1121211321K..|
9 |..K2311132111K..|
10|..K1123112123K..|
11|..K1211321112K..|
12|..K3112111231K..|
13|..KKKKKKKKKKKK..|
14|................|
15|................|
""")
HEARTH_COLD = {"K": 0x241C1A, "1": 0x18151A, "2": 0x221E22, "3": 0x2E292C}
HEARTH_LIT = {"K": 0x3A1A10, "1": 0x8A2A0E, "2": 0xE0661A, "3": 0xFFC24A}


# The smelter: taps on its front (slag hole high, metal tap low over a stone lip) and the tuyere in its side.
TAPS = grid("""
0 |................|
1 |................|
2 |.....KKKKKK.....|
3 |....KGHGGHGK....|
4 |....KGGHGGGK....|
5 |....KKKKKKKK....|
6 |................|
7 |................|
8 |................|
9 |......KKKK......|
10|.....KTUTTK.....|
11|.....KTTUTK.....|
12|....SSSSSSSS....|
13|.....SLLLLS.....|
14|................|
15|................|
""")
TUYERE = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |................|
5 |................|
6 |................|
7 |................|
8 |......KKKK......|
9 |.....K1221K.....|
10|.....K2332K.....|
11|.....K1221K.....|
12|......KKKK......|
13|................|
14|................|
15|................|
""")
SMELTER_COLD = {"K": 0x3A3028, "1": 0x18151A, "2": 0x221E22, "3": 0x2E292C, "S": 0x6E6458, "L": 0x5A5248}
SMELTER_LIT = {"K": 0x3A1A10, "1": 0x8A2A0E, "2": 0xE0661A, "3": 0xFFC24A, "S": 0x6E6458, "L": 0x5A5248}
PLUG_COLD, PLUG_LIT = {"T": 0x9AA0AC, "U": 0x868C98}, {"T": 0xB89484, "U": 0xA07C6E}
RUN_COLD, RUN_LIT = {"T": 0x18151A, "U": 0x221E22, "L": 0x5A5248}, {"T": 0xFFD86A, "U": 0xFFF0B0, "L": 0xE0661A}
SLAG_PLUG_COLD, SLAG_PLUG_LIT = {"G": 0x9AA0AC, "H": 0x868C98}, {"G": 0xB89484, "H": 0xA07C6E}
SLAG_RUN_COLD, SLAG_RUN_LIT = {"G": 0x18151A, "H": 0x221E22}, {"G": 0xE0661A, "H": 0xFFC24A}

BRICK_ITEM = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |................|
5 |...KKKKKKKKKK...|
6 |..K3333333332K..|
7 |..K3222222221K..|
8 |..K3222122221K..|
9 |..K3221222221K..|
10|..K2111111111K..|
11|...KKKKKKKKKK...|
12|................|
13|................|
14|................|
15|................|
""")
FIRE_BRICK = {"K": 0x6E6044, "1": 0xA8956A, "2": 0xCDB98C, "3": 0xE6D6AC}
UNFIRED_BRICK = {"K": 0x4E5460, "1": 0x7C8494, "2": 0x9AA2B0, "3": 0xB4BBC8}


def hihiiro_ore_png(path):
    """Hihiiro ore: dark deepslate with veins of scarlet metal, each lump lit from the top left like vanilla's ores."""
    import random
    rnd = random.Random(41)
    px = [[None] * 16 for _ in range(16)]
    for y in range(16):
        band = rnd.randint(-5, 5)
        for x in range(16):
            v = 0x3D + band + rnd.randint(-6, 6) + (6 if (x + 2 * y) % 7 == 0 else 0)
            px[y][x] = (v, v, v + 5)
    lumps = [[(2, 2), (3, 2), (2, 3), (3, 3), (4, 3)], [(9, 1), (10, 1), (11, 2), (10, 2)], [(13, 5), (14, 5), (13, 6), (12, 6), (13, 7)],
             [(6, 7), (7, 7), (8, 7), (7, 8), (6, 8), (7, 6)], [(1, 10), (2, 10), (2, 11), (3, 11)], [(10, 11), (11, 11), (12, 11), (11, 12), (10, 12), (11, 10)],
             [(5, 13), (6, 13), (6, 14)], [(14, 13), (14, 14), (13, 14)]]
    for lump in lumps:
        cells = set(lump)
        for (x, y) in lump:  # a dark rim below and to the right seats the lump in the rock
            for q in ((x + 1, y), (x, y + 1)):
                if q not in cells and 0 <= q[0] < 16 and 0 <= q[1] < 16:
                    px[q[1]][q[0]] = (0x24, 0x22, 0x28)
        for (x, y) in lump:
            lit = (x - 1, y) not in cells and (x, y - 1) not in cells
            dark = (x + 1, y) not in cells and (x, y + 1) not in cells
            px[y][x] = (0xFF, 0x9A, 0x7A) if lit else (0x9E, 0x1C, 0x18) if dark else (0xE8, 0x3A, 0x2C)
    raw = b""
    for row in px:
        raw += b"\x00"
        for c in row:
            raw += struct.pack(">BBBB", c[0], c[1], c[2], 255)
    write_png(path, 16, 16, raw)


def fire_bricks_png(path):
    """Buff refractory brick: four courses, each brick a slightly different shade, lighter on its top edge."""
    import random
    rnd = random.Random(23)
    mortar = (0x8E, 0x80, 0x64)
    shades = {}
    raw = b""
    for y in range(16):
        raw += b"\x00"
        course = y // 4
        for x in range(16):
            shift = 0 if course % 2 == 0 else 4
            if y % 4 == 3 or (x + shift) % 8 == 7:
                c = mortar
            else:
                key = (course, ((x + shift) % 16) // 8)
                if key not in shades:
                    shades[key] = rnd.randint(-10, 10)
                d = shades[key] + (9 if y % 4 == 0 else -7 if y % 4 == 2 else 0) + rnd.randint(-3, 3)
                c = tuple(max(0, min(255, v + d)) for v in (0xCB, 0xB6, 0x8A))
            raw += struct.pack(">BBBB", c[0], c[1], c[2], 255)
    write_png(path, 16, 16, raw)


def png_rgb(path, rows, palette):
    raw = b""
    for r in rows:
        raw += b"\x00"
        for c in r:
            if c in palette:
                v = palette[c]
                raw += struct.pack(">BBBB", v >> 16 & 255, v >> 8 & 255, v & 255, 255)
            else:
                raw += b"\x00\x00\x00\x00"
    write_png(path, 16, 16, raw)


# ----- inlays -----
# Small stamps laid over a head where its slots are: 'M' and 'm' take the inlay's colour, 'A' its accent. A strip runs
# along the blade, a gem is a cut stone, a star is a nether star (plain or worked). A floating inlay is an orb, and a
# floating slot still empty is a faint point of light: together they are the constellation a star opens. The stamps
# ending in 32 are for the 32 pixel art big weapons are held with.
STAMPS = {
    "strip": ["..M", ".A.", "m.."],
    "gem": ["AM", "Mm"],
    "star": [".M.", "MAM", ".m."],
    "orb": ["AM", "Mm"],
    "open": ["A"],
    "strip32": ["....M", "...M.", "..A..", ".m...", "m...."],
    "gem32": [".M.", "MAM", "mMm", ".m."],
    "star32": ["..M..", "..M..", "MMAMM", "..m..", "..m.."],
    "orb32": [".MM.", "MAMM", "MMMm", ".mm."],
    "open32": [".A.", "AAA", ".A."],
}
# where the floating slots hang, as pixels on the 16 and the 32 pixel canvas: two by each star, off the blade's edge
CONSTELLATION = {16: [(4, 1), (7, 2), (2, 3), (5, 4), (9, 0), (1, 6), (3, 8), (0, 0)],
                 32: [(13, 6), (16, 9), (10, 3), (14, 1), (19, 4), (8, 8), (11, 12), (20, 0)]}


# ----- the greatshield in the hand -----
# Held, the greatshield is a model with thickness, not a sprite: a tall plate 16 pixels by 26 with a raised boss, a rim,
# a rib down the middle, and a wooden grip behind. One 32 pixel texture holds its front (left half), its back (right
# half), the boss and the grip. SHIELD_SPAN gives the plate's left and right edge on each of its rows, top row first.
SHIELD_SPAN = [(2, 14), (1, 15)] + [(0, 16)] * 15 + [(1, 15)] * 3 + [(2, 14)] * 2 + [(3, 13), (4, 12), (5, 11), (7, 9)]
SHIELD_BOSS = (6, 9, 10, 13)       # left, top, right, bottom on the plate, in pixels
SHIELD_SLOTS = [(3, 4), (11, 4), (3, 15), (11, 15)]
SHIELD_FLOATS = [(1, -3), (13, -3), (3, -5), (11, -5), (5, -6), (9, -6), (7, -8), (7, -4)]


def shield_model_rows():
    rows = [["."] * 32 for _ in range(32)]
    inside = {(x, y) for y, (a, b) in enumerate(SHIELD_SPAN) for x in range(a, b)}

    def edge(x, y, d=1):
        return any((x + dx, y + dy) not in inside for dx in range(-d, d + 1) for dy in range(-d, d + 1))
    for (x, y) in inside:
        if edge(x, y):
            front = "K"
        elif edge(x, y, 2):
            front = "4" if x + y < 14 else "2"          # the rim, lit from the top left
        elif x in (7, 8):
            front = "4" if x == 7 else "2"              # the rib
        elif y in (6, 17):
            front = "2"                                 # two bands across
        else:
            front = "3" if x + y * 0.6 < 20 else "2"
        if front == "3" and (x, y) in ((3, 3), (12, 3), (3, 20), (12, 20)):
            front = "1"                                 # rivets
        rows[y][x] = front
        rows[y][31 - x] = "K" if edge(x, y) else "1" if (x in (7, 8) or y in (6, 17)) else "2"
    x0, y0, x1, y1 = SHIELD_BOSS
    for y, r in enumerate(("4433", "4332", "3322", "3221")):
        for x, c in enumerate(r):
            rows[27 + y][x] = c
    for x in range(8):
        rows[27][8 + x] = "c" if 0 < x < 7 else "k"
        rows[28][8 + x] = "b" if 0 < x < 7 else "k"
        rows[29][8 + x] = "a" if 0 < x < 7 else "k"
    return ["".join(r) for r in rows]


# ----- the setting bench -----
# Made of copper over planks, and it looks it: a copper plate on top with a felt pad where the piece lies and a row
# of sockets for the stones waiting to go in; plank sides under a copper edge, a drawer on the front.

def setting_bench_pngs(block):
    wood = {"d": 0x4E3A22, "w": 0x7A5A34, "l": 0x94703F, "e": 0x5F4729}
    copper = {"C": 0xE69070, "c": 0xC6704E, "x": 0x8A4A34, "F": 0x2F5A3C, "f": 0x3C7049, "o": 0x4A2A1E, "s": 0xF4B89C}
    pal = {**wood, **copper}
    top = []
    for y in range(16):
        r = ""
        for x in range(16):
            if x in (0, 15) or y in (0, 15):
                c = "x"
            elif 3 <= x <= 9 and 3 <= y <= 12:
                c = "F" if x in (3, 9) or y in (3, 12) else "f"                  # the felt pad
            elif x in (12, 13) and y in (3, 4, 7, 8, 11, 12):
                c = "o" if (x, y % 4) == (12, 3) or (x, y % 4) == (13, 0) else "x"   # sockets
            else:
                c = "C" if (x + y) % 7 == 0 else "s" if (x == 1 or y == 1) else "c"
            r += c
        top.append(r)

    def side(front):
        rows = []
        for y in range(16):
            r = ""
            for x in range(16):
                if y < 3:
                    c = "sCx"[y] if y != 1 else "c"
                    c = {0: "s", 1: "c", 2: "x"}[y]
                elif x in (0, 1, 14, 15):
                    c = "d" if x in (0, 15) else "e"                              # legs
                elif front and 5 <= y <= 9 and 3 <= x <= 12:
                    c = "d" if y in (5, 9) or x in (3, 12) else "c" if (y == 7 and x in (7, 8)) else "l"   # drawer and its copper pull
                elif y in (4, 10, 15):
                    c = "e"                                                       # board joints
                else:
                    c = "l" if (x * 3 + y * 5) % 11 == 0 else "w"
                r += c
            rows.append(r)
        return rows
    png_rgb(os.path.join(block, "setting_bench_top.png"), top, pal)
    png_rgb(os.path.join(block, "setting_bench_front.png"), side(True), pal)
    png_rgb(os.path.join(block, "setting_bench_side.png"), side(False), pal)


# ----- PNG writing -----

def png(path, rows, keep):
    """Write the pixels whose characters are in `keep` (greyscale RGBA)."""
    raw = b""
    for r in rows:
        raw += b"\x00"
        for c in r:
            if c in keep:
                v = GREY[c]
                raw += struct.pack(">BBBB", v >> 16 & 255, v >> 8 & 255, v & 255, 255)
            else:
                raw += b"\x00\x00\x00\x00"
    write_png(path, len(rows[0]), len(rows), raw)


def write_png(path, w, h, raw):
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def write_all():
    item = os.path.join(TEX, "item")
    for name in TOOLS:
        rows = tool_rows(name)
        png(os.path.join(item, "tool", name + "_head.png"), rows, METAL)
        png(os.path.join(item, "tool", name + "_handle.png"), rows, WOOD)
        png(os.path.join(item, "part", name + ".png"), part_rows(name), METAL)
        png(os.path.join(item, "tool", name + "_glow.png"), glow_rows(rows), METAL)
        for kind, sprite in (("tool", rows), ("part", part_rows(name))):
            for layer, marks in zip(("speck", "grain"), finish_rows(sprite)):
                png(os.path.join(item, kind, "%s_%s.png" % (name, layer)), marks, METAL)
        if name in draw.BIG32:  # the art it is held with
            big = draw.tool(name, 32)[0]
            png(os.path.join(item, "tool", name + "_head_32.png"), big, METAL)
            png(os.path.join(item, "tool", name + "_handle_32.png"), big, WOOD)
            png(os.path.join(item, "tool", name + "_glow_32.png"), glow_rows(big), METAL)
            for layer, marks in zip(("speck", "grain"), finish_rows(big)):
                png(os.path.join(item, "tool", "%s_%s_32.png" % (name, layer)), marks, METAL)
    for stamp, rows in STAMPS.items():
        for layer in ("main", "accent"):
            png_rgb(os.path.join(item, "inlay", "%s_%s.png" % (stamp, layer)), [r.ljust(16, ".") for r in rows] + ["." * 16] * (16 - len(rows)),
                    {"M": 0xFFFFFF, "m": 0xC4C4C4} if layer == "main" else {"A": 0xFFFFFF})
    png(os.path.join(item, "tool", "greatshield_model.png"), shield_model_rows(), METAL | WOOD)
    png(os.path.join(item, "tool", "greatshield_model_glow.png"), glow_rows(shield_model_rows()), METAL)
    for layer, marks in zip(("speck", "grain"), finish_rows(shield_model_rows())):
        png(os.path.join(item, "tool", "greatshield_model_%s.png" % layer), marks, METAL)
    png(os.path.join(item, "alloy_ingot.png"), INGOT, METAL)
    png(os.path.join(item, "metal_cake.png"), CAKE, METAL)
    png(os.path.join(item, "slag.png"), SLAG, METAL)
    png(os.path.join(item, "handle.png"), HANDLE, WOOD)
    png(os.path.join(item, "smithing_hammer_head.png"), HAMMER, METAL)
    png(os.path.join(item, "smithing_hammer_handle.png"), HAMMER, WOOD)
    block = os.path.join(TEX, "block")
    png_rgb(os.path.join(item, "charcoal_piece.png"), PIECE, CHARCOAL)
    png_rgb(os.path.join(item, "coal_piece.png"), PIECE, COAL)
    for name, rows in (("mouth", MOUTH), ("bed", BED)):
        png_rgb(os.path.join(block, "hearth_%s.png" % name), rows, HEARTH_COLD)
        png_rgb(os.path.join(block, "hearth_%s_lit.png" % name), rows, HEARTH_LIT)
    for lit, base, plug, run, slag_plug, slag_run in ((False, SMELTER_COLD, PLUG_COLD, RUN_COLD, SLAG_PLUG_COLD, SLAG_RUN_COLD),
                                                      (True, SMELTER_LIT, PLUG_LIT, RUN_LIT, SLAG_PLUG_LIT, SLAG_RUN_LIT)):
        suffix = "_lit" if lit else ""
        for slag in (False, True):
            for opened in (False, True):
                name = "smelter_taps%s%s%s.png" % (suffix, "_slag" if slag else "", "_open" if opened else "")
                png_rgb(os.path.join(block, name), TAPS, {**base, **(run if opened else plug), **(slag_run if slag else slag_plug)})
        png_rgb(os.path.join(block, "smelter_tuyere%s.png" % suffix), TUYERE, base)
    fire_bricks_png(os.path.join(block, "fire_bricks.png"))
    setting_bench_pngs(block)
    # what lies in a smelter's shaft, seen down the bore: unmelted charge (ore and charcoal lumps), the fire bed and the slag crust
    png_rgb(os.path.join(block, "shaft_charge.png"), noise(31, "K1K2K13K"), {"K": 0x17140F, "1": 0x2C2620, "2": 0x6A5A4A, "3": 0x8C7C6C})
    png_rgb(os.path.join(block, "shaft_fire.png"), noise(57, "K1122123"), {"K": 0x3A1A10, "1": 0x8A2A0E, "2": 0xE0661A, "3": 0xFFC24A})
    png_rgb(os.path.join(block, "shaft_slag.png"), noise(43, "K112K1"), {"K": 0x2A211A, "1": 0x4A3C30, "2": 0x6A5644})
    hihiiro_ore_png(os.path.join(block, "hihiiro_ore.png"))
    png_rgb(os.path.join(item, "fire_brick.png"), BRICK_ITEM, FIRE_BRICK)
    png_rgb(os.path.join(item, "unfired_fire_brick.png"), BRICK_ITEM, UNFIRED_BRICK)
    png_rgb(os.path.join(item, "inlay_punch.png"), PUNCH, STEEL)
    png_rgb(os.path.join(item, "muted_shrieker.png"), MUTED_SHRIEKER, SCULK)
    png_rgb(os.path.join(item, "feather_charm.png"), FEATHER_CHARM, CHARM)
    png_rgb(os.path.join(item, "fertilizer_charm.png"), FERTILIZER_CHARM, CHARM)
    png_rgb(os.path.join(item, "bedrock_charm.png"), BEDROCK_CHARM, BEDROCK)
    png_rgb(os.path.join(item, "gunpowder_injector.png"), INJECTOR, STEEL)
    png(os.path.join(item, "glow_gem.png"), GLOW_GEM, METAL)
    png(os.path.join(item, "star.png"), STAR, METAL)
    png_rgb(os.path.join(item, "cementation_pot.png"), POT, {**CLAY, "c": 0x3A2418})
    png_rgb(os.path.join(item, "packed_cementation_pot.png"), POT, {**CLAY, "c": 0xD9C9A0})
    png_rgb(os.path.join(item, "spent_cement.png"), LUMP, {"K": 0x5E564A, "1": 0x8C8270, "2": 0xB5AA94, "3": 0xD6D2C8, "4": 0xF2F2F2})
    png_rgb(os.path.join(item, "touchstone.png"), LUMP, {"K": 0x0C0C10, "1": 0x1E1E26, "2": 0x2C2C36, "3": 0x2C2C36, "4": 0xE8C95A})
    png_rgb(os.path.join(item, "tallow.png"), LUMP, {"K": 0x9A8A5E, "1": 0xD2C596, "2": 0xE8DDB4, "3": 0xF4ECCC, "4": 0xFFFBEA})
    png_rgb(os.path.join(block, "antarcticite_crystal.png"), CLUSTER, {"K": 0x4A8FB0, "1": 0x7FC8E8, "2": 0xA9DEF3, "3": 0xCFF3FF, "4": 0xFFFFFF})
    png_rgb(os.path.join(block, "tallow.png"), SOLID, {"K": 0xD2C596, "1": 0xE0D4A8, "2": 0xE8DDB4, "3": 0xF0E6C2, "4": 0xF4ECCC})
    png_rgb(os.path.join(item, "return_to_nothing.png"), [r.replace("k", "2").replace("a", "3").replace("b", "4").replace("c", "3") for r in tool_rows("sword")],
            {"K": 0xB8C0CC, "1": 0xD8DEE6, "2": 0xE9EDF2, "3": 0xF6F8FA, "4": 0xFFFFFF})
    for name, palette in EGGS.items():
        png_rgb(os.path.join(item, name + ".png"), EGG, palette)
    png_rgb(os.path.join(item, "phosphophyllite.png"), CRYSTAL, {"K": 0x2E7A5E, "1": 0x4FB58F, "2": 0x7FE0B8, "3": 0xA9EDD0, "4": 0xCFF7E5})
    png_rgb(os.path.join(item, "antarcticite.png"), CRYSTAL, {"K": 0x4A8FB0, "1": 0x7FC8E8, "2": 0xA9DEF3, "3": 0xCFF3FF, "4": 0xFFFFFF})
    setting_gui(os.path.join(TEX, "gui", "setting_bench.png"))
    molten_pngs(block)
    png(os.path.join(block, "solid_metal.png"), SOLID, METAL)
    for name, rows in MOULDS.items():
        cavity_png(os.path.join(block, "mould", name + "_cavity.png"), rows)
        png(os.path.join(block, "mould", name + "_fill.png"), fill_rows(rows), METAL)


PUNCH = grid("""
0 |................|
1 |................|
2 |...........KK...|
3 |..........K43K..|
4 |.........K432K..|
5 |........K432K...|
6 |.......K432K....|
7 |......K321K.....|
8 |.....K321K......|
9 |....K321K.......|
10|...K221K........|
11|..K211K.........|
12|..K11K..........|
13|...KK...........|
14|................|
15|................|
""")
# Stand-ins for the made inlay pieces, until the visual pass.
SCULK = {"K": 0x052A32, "1": 0x0F4B5C, "2": 0x16697A, "3": 0x9A9A9A, "4": 0xC8C0A8}
CHARM = {"K": 0x3A2A1A, "1": 0x7A5A3A, "2": 0xA77B4F, "3": 0xF4F1EA, "4": 0x9AA8C9, "g": 0x5FAE3D, "s": 0xD8D8D8}

MUTED_SHRIEKER = grid("""
0 |................|
1 |................|
2 |................|
3 |...KKKKKKKKKK...|
4 |..K4444444444K..|
5 |..K4KKKKKKKK4K..|
6 |..K4K333333K4K..|
7 |..K4K333333K4K..|
8 |..K4KKKKKKKK4K..|
9 |..K4444444444K..|
10|..K1212121212K..|
11|..K2121212121K..|
12|..K1111111111K..|
13|...KKKKKKKKKK...|
14|................|
15|................|
""")

FEATHER_CHARM = grid("""
0 |................|
1 |.......ss.......|
2 |......s..s......|
3 |......s..s......|
4 |.......ss.......|
5 |.......KK.......|
6 |......K33K......|
7 |.....K3343K.....|
8 |.....K3433K.....|
9 |.....K3343K.....|
10|.....K3433K.....|
11|......K33K......|
12|......K34K......|
13|.......KK.......|
14|.......K........|
15|................|
""")

FERTILIZER_CHARM = grid("""
0 |................|
1 |.......ss.......|
2 |......s..s......|
3 |......s..s......|
4 |.......ss.......|
5 |.....KKKKKK.....|
6 |....K222222K....|
7 |....K2g22g2K....|
8 |....K23gg32K....|
9 |....K233332K....|
10|....K233332K....|
11|....K211112K....|
12|....K111111K....|
13|.....KKKKKK.....|
14|................|
15|................|
""")

# A small sphere of bedrock: vanilla bedrock's greys, mottled, lit from the top left.
# A ball of bedrock: the block's own blotches of near-black, grey and pale grey, wrapped on a sphere and lit from the
# top left, so it reads as bedrock first and as a ball second.
BEDROCK = {"K": 0x101010, "1": 0x2B2B2B, "2": 0x4D4D4D, "3": 0x6E6E6E, "4": 0x929292, "5": 0xBDBDBD}


def bedrock_charm_rows():
    import random
    rnd = random.Random(7)
    blotch = [[rnd.random() for _ in range(8)] for _ in range(8)]       # bedrock's blotches run two or three pixels wide
    rows = []
    for y in range(16):
        r = ""
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            d = (dx * dx + dy * dy) ** 0.5
            if d > 6.2:
                r += "."
            elif d > 5.2:
                r += "K"
            else:
                light = 0.5 - (dx + dy) / 15                              # 1 at the top left, 0 at the bottom right
                rough = blotch[(y + (x // 3) % 2) // 2 % 8][x // 2 % 8] * 0.75 + rnd.random() * 0.25
                v = 0.45 * light + 0.75 * rough
                r += "1" if v < 0.38 else "2" if v < 0.56 else "3" if v < 0.74 else "4" if v < 0.9 else "5"
        rows.append(r)
    return rows


BEDROCK_CHARM = bedrock_charm_rows()

INJECTOR = grid("""
0 |................|
1 |............K...|
2 |...........K4K..|
3 |..........K4K...|
4 |.........K3K....|
5 |.......KK3K.....|
6 |......K332K.....|
7 |.....K3322K.....|
8 |....K33221K.....|
9 |...K33221K......|
10|...K3221K.......|
11|...K221K........|
12|....KKK.........|
13|................|
14|................|
15|................|
""")

CRYSTAL = grid("""
0 |................|
1 |................|
2 |........KK......|
3 |.......K43K.....|
4 |......K4332K....|
5 |.....K43322K....|
6 |.....K33221K.KK.|
7 |....K332211KK3K.|
8 |....K322111K32K.|
9 |...K3221111K21K.|
10|...K221111K221K.|
11|...K21111KK211K.|
12|....K111K..K1K..|
13|.....KKK....K...|
14|................|
15|................|
""")

# antarcticite growing from the ice: three spires rooted on the bottom edge (a cross model in the world)
CLUSTER = grid("""
0 |................|
1 |.......KK.......|
2 |......K43K......|
3 |......K432K.....|
4 |.....K4332K.....|
5 |.....K4322K..K..|
6 |..K..K3322K.K3K.|
7 |.K4K.K3321K.K32K|
8 |.K43KK3221KK432K|
9 |K432KK3221KK322K|
10|K432K33211K3321K|
11|K3321K3211K3221K|
12|K3221K3211K3211K|
13|K3211K2211K2211K|
14|K2211K2111K2111K|
15|K2111K2111K2111K|
""")

CLAY = {"K": 0x4A2A1C, "1": 0x8A4A32, "2": 0xB0603F, "3": 0xC97A55}

POT = grid("""
0 |................|
1 |................|
2 |................|
3 |....KKKKKKKK....|
4 |...K33333333K...|
5 |...KccccccccK...|
6 |....KKKKKKKK....|
7 |...K32222221K...|
8 |..K3222222211K..|
9 |..K3222222211K..|
10|..K3222222211K..|
11|..K2222222211K..|
12|...K22222211K...|
13|....KKKKKKKK....|
14|................|
15|................|
""")

EGG = grid("""
0 |................|
1 |................|
2 |......KKKK......|
3 |.....K3443K.....|
4 |....K334433K....|
5 |....K233433K....|
6 |...K22333332K...|
7 |...K22233322K...|
8 |...K12223221K...|
9 |...K11222211K...|
10|...K11122111K...|
11|....K111111K....|
12|.....KK11KK.....|
13|.......KK.......|
14|................|
15|................|
""")
EGGS = {"dense_egg": {"K": 0x5A4A32, "1": 0xA08A62, "2": 0xC2AC82, "3": 0xDCCBA4, "4": 0xF2E8CC},
        "denser_egg": {"K": 0x3A3440, "1": 0x6E6478, "2": 0x8E849A, "3": 0xB0A6BC, "4": 0xD6CEE0},
        "densest_egg": {"K": 0x20182E, "1": 0x40325A, "2": 0x5A4880, "3": 0x7C68A8, "4": 0xB09CD8},
        "impossible_egg": {"K": 0x06040C, "1": 0x140E22, "2": 0x22183A, "3": 0x3A2860, "4": 0xD070F0}}

LUMP = grid("""
0 |................|
1 |................|
2 |................|
3 |................|
4 |......KKKK......|
5 |....KK3322KK....|
6 |...K33342221K...|
7 |..K3334422211K..|
8 |..K3324222111K..|
9 |..K3222221111K..|
10|...K22211111K...|
11|....KK1111KK....|
12|......KKKK......|
13|................|
14|................|
15|................|
""")

STAR = grid("""
0 |................|
1 |.......KK.......|
2 |.......K4K......|
3 |......K44K......|
4 |......K444K.....|
5 |.KKKKK4444KKKKK.|
6 |.K3444444444443K|
7 |..K34444444443K.|
8 |...K344444443K..|
9 |....K3444443K...|
10|....K3443443K...|
11|...K344K.K443K..|
12|...K34K...K43K..|
13|..K3K.......K3K.|
14|..KK.........KK.|
15|................|
""")

GLOW_GEM = grid("""
0 |................|
1 |................|
2 |................|
3 |....KKKKKKKK....|
4 |...K44443333K...|
5 |..K4344333232K..|
6 |.K433433332322K.|
7 |.K222222222111K.|
8 |..K3432232211K..|
9 |...K34322321K...|
10|....K343221K....|
11|.....K3421K.....|
12|......K31K......|
13|.......KK.......|
14|................|
15|................|
""")

STEEL = {"K": 0x2B2B30, "1": 0x5A5C63, "2": 0x82858D, "3": 0xA9ACB3, "4": 0xD4D6DB}


def setting_gui(path):
    """The setting bench's screen: a vanilla-style panel 176 by 212 with the player's inventory and the piece's slot,
    and below it three 18 by 18 slot frames the screen draws per position: head slot, floating slot, crossed out."""
    W = H = 256
    px = [[(0, 0, 0, 0)] * W for _ in range(H)]

    def rect(x0, y0, x1, y1, c):
        for y in range(y0, y1):
            for x in range(x0, x1):
                px[y][x] = c + (255,)

    def frame(x, y, inner=(139, 139, 139), dark=(55, 55, 55), light=(255, 255, 255)):
        rect(x, y, x + 18, y + 18, inner)
        rect(x, y, x + 17, y + 1, dark)
        rect(x, y, x + 1, y + 17, dark)
        rect(x + 1, y + 17, x + 18, y + 18, light)
        rect(x + 17, y + 1, x + 18, y + 18, light)

    pw, ph = 176, 212
    rect(0, 0, pw, ph, (0, 0, 0))
    rect(1, 1, pw - 1, ph - 1, (198, 198, 198))
    rect(1, 1, pw - 3, 3, (255, 255, 255))
    rect(1, 1, 3, ph - 3, (255, 255, 255))
    rect(3, ph - 3, pw - 1, ph - 1, (85, 85, 85))
    rect(pw - 3, 3, pw - 1, ph - 1, (85, 85, 85))
    for row in range(3):
        for col in range(9):
            frame(7 + col * 18, 129 + row * 18)
    for col in range(9):
        frame(7 + col * 18, 187)
    # How the positions hang together, drawn under the slots: a groove from the piece out to each head slot, and from
    # each head slot a dotted night-blue fork to the two floating slots a star set there would open.
    groove, shine, night = (120, 120, 120), (226, 226, 226), (72, 80, 140)
    cx, cy = 88, 64
    for dx, dy in ((0, -1), (1, 0), (0, 1), (-1, 0)):
        for step in range(9, 14):                              # piece to head slot
            x, y = cx + dx * step, cy + dy * step
            rect(x - (1 if dy else 0), y - (1 if dx else 0), x + (1 if dy else 0) + 1, y + (1 if dx else 0) + 1, groove)
            px[y + (0 if dy else 2)][x + (2 if dy else 0)] = shine + (255,)
        hx, hy = cx + dx * 22, cy + dy * 22                    # the head slot's centre
        for step in range(10, 15, 2):                          # head slot out to the fork
            px[hy + dy * step][hx + dx * step] = night + (255,)
        fx, fy = hx + dx * 14, hy + dy * 14
        for side in range(-11, 12, 2):                         # the fork's bar
            px[fy + (side if dx else 0)][fx + (side if dy else 0)] = night + (255,)
        for end in (-11, 11):                                  # and its two ends, into the floating slots
            for step in range(0, 5, 2):
                px[fy + (end if dx else 0) + dy * step][fx + (end if dy else 0) + dx * step] = night + (255,)
    frame(79, 55, inner=(120, 120, 128))                      # the piece
    v = 216
    frame(0, v)                                               # an open head slot
    frame(18, v, inner=(112, 118, 150), dark=(40, 44, 80), light=(214, 220, 255))   # an open floating slot: night blue
    frame(36, v, inner=(170, 170, 170), dark=(120, 120, 120), light=(225, 225, 225))  # a position this piece doesn't have
    for i in range(3, 15):
        for dx in (0, 1):
            px[v + i][36 + min(17, i + dx)] = (120, 60, 60, 255)
            px[v + i][36 + max(0, 17 - i - dx)] = (120, 60, 60, 255)
    raw = b"".join(b"\x00" + b"".join(struct.pack(">BBBB", *p) for p in row) for row in px)
    write_png(path, W, H, raw)


# ----- preview -----

def preview(path, scale=8):
    """Every sprite tinted with a few metals and woods, scaled up, for checking by eye."""
    metals = [0xC8754A, 0xE7BE4B, 0xD9DCDF, 0xA9ADB1]
    woods = [0xB8945F, 0x4F3220, 0xE3B3AD]
    sprites = [tool_rows(n) for n in TOOLS] + [part_rows(n) for n in TOOLS] + [INGOT, CAKE, SLAG, HANDLE, HAMMER]
    cols = len(sprites)
    W, H = cols * 17 * scale, len(metals) * 17 * scale
    img = [[(40, 40, 46, 255)] * W for _ in range(H)]
    for j, metal in enumerate(metals):
        wood = woods[j % len(woods)]
        for i, rows in enumerate(sprites):
            for y, r in enumerate(rows):
                for x, c in enumerate(r):
                    if c not in GREY:
                        continue
                    tint = metal if c in METAL else wood
                    g = GREY[c]
                    col = tuple(((g >> s & 255) * (tint >> s & 255)) // 255 for s in (16, 8, 0))
                    for yy in range(scale):
                        for xx in range(scale):
                            img[(j * 17 + y) * scale + yy][(i * 17 + x) * scale + xx] = col + (255,)
    raw = b"".join(b"\x00" + b"".join(struct.pack(">BBBB", *p) for p in row) for row in img)
    write_png(path, W, H, raw)


if __name__ == "__main__":
    write_all()
    if "preview" in sys.argv:
        preview(os.path.join(ROOT, "build", "sprite-preview.png"))
