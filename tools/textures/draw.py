"""Tool sprites drawn from shapes instead of typed grids, so one definition gives both the 16 pixel icon and the
32 pixel art a big weapon is held with, and so proportions are set as real ratios (grip to blade, shaft to head).

A tool is laid along the sprite's diagonal, butt at the bottom left and tip at the top right, as vanilla's are. Shapes
are given in "tool space": u runs along the tool from the bottom-left corner in pixels, v across it (positive towards
the upper left, where the light comes from). Each shape is a polygon of one material: 'm' the alloy (tinted by the
metal), 'w' the handle's wood (tinted by the wood). Pixels are shaded by where they sit in the shape: lit on the
upper-left edge, in shadow on the lower-right, with a one pixel outline, the same rules as the hand-typed sprites.

Pure Python, no imaging library.
"""
import math

R2 = math.sqrt(2)


def to_uv(x, y, n):
    """Pixel centre (x right, y down) on an n by n canvas to tool space."""
    px, py = x + 0.5, n - (y + 0.5)
    return (px + py) / R2, (py - px) / R2


def to_xy(u, v, n):
    """Tool space to continuous pixel coordinates (x right, y down)."""
    px, py = (u - v) / R2, (u + v) / R2
    return px, n - py


def _inside(poly, u, v):
    c = False
    j = len(poly) - 1
    for i in range(len(poly)):
        (u1, v1), (u2, v2) = poly[i], poly[j]
        if (v1 > v) != (v2 > v) and u < (u2 - u1) * (v - v1) / (v2 - v1) + u1:
            c = not c
        j = i
    return c


def rect(u0, u1, v0, v1, mat):
    return ([(u0, v0), (u1, v0), (u1, v1), (u0, v1)], mat)


def poly(points, mat):
    return (list(points), mat)


def disc(u, v, r, mat, n=10):
    return ([(u + r * math.cos(2 * math.pi * k / n), v + r * math.sin(2 * math.pi * k / n)) for k in range(n)], mat)


def raster(n, shapes, bend=None, wrap=None):
    """Rows of an n by n sprite in the hand-typed alphabet: K 1 2 3 4 for metal, k a b c for wood, '.' empty.

    bend: a function of u giving how far the tool's centre line is pushed towards +v there (a curved blade).
    wrap: (u0, u1) of a wrapped grip: its wood alternates light and dark along its length, as a cord binding does.
    """
    mat = {}
    for y in range(n):
        for x in range(n):
            u, v = to_uv(x, y, n)
            if bend:
                v -= bend(u)
            for pts, m in shapes:            # later shapes lie over earlier ones
                if _inside(pts, u, v):
                    mat[(x, y)] = m
    rows = [["."] * n for _ in range(n)]

    def at(x, y):
        return mat.get((x, y))
    for (x, y), m in mat.items():
        lit = at(x - 1, y) != m or at(x, y - 1) != m          # an edge towards the light
        dark = at(x + 1, y) != m or at(x, y + 1) != m         # an edge away from it
        deep = at(x + 1, y + 1) != m
        if m == "m":
            c = "4" if lit and not dark else "1" if dark and not lit else "3" if lit else "2" if not deep else "1"
            if not lit and not dark:
                c = "3" if at(x - 2, y) != m or at(x, y - 2) != m else "2"
        else:
            c = "c" if lit and not dark else "a" if dark else "b"
            if wrap:
                u, _ = to_uv(x, y, n)
                if wrap[0] <= u <= wrap[1] and int(u * 1.4) % 2 == 0 and c != "a":
                    c = "a" if c == "b" else "b"
        rows[y][x] = c
    for (x, y), m in mat.items():            # the outline, in the material it borders
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (x + dx, y + dy)
            if q not in mat and 0 <= q[0] < n and 0 <= q[1] < n:
                if rows[q[1]][q[0]] != "K":
                    rows[q[1]][q[0]] = "K" if m == "m" else "k"
    return ["".join(r) for r in rows]


def head_only(rows):
    """The metal of a tool sprite, moved to the middle of the canvas: a part's own icon and its mould cavity."""
    n = len(rows)
    cells = [(x, y, c) for y, r in enumerate(rows) for x, c in enumerate(r) if c in "K1234"]
    # drop specks that aren't joined to the main piece (a pommel or butt cap below the grip)
    todo = {(x, y) for x, y, _ in cells}
    groups = []
    while todo:
        seed = todo.pop(); grp = {seed}; stack = [seed]
        while stack:
            cx, cy = stack.pop()
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    q = (cx + dx, cy + dy)
                    if q in todo:
                        todo.remove(q); grp.add(q); stack.append(q)
        groups.append(grp)
    main = max(groups, key=len)
    cells = [(x, y, c) for x, y, c in cells if (x, y) in main]
    xs = [x for x, _, _ in cells]; ys = [y for _, y, _ in cells]
    dx = (n - 1 - max(xs) - min(xs)) // 2; dy = (n - 1 - max(ys) - min(ys)) // 2
    out = [["."] * n for _ in range(n)]
    for x, y, c in cells:
        out[y + dy][x + dx] = c
    filled = {(x + dx, y + dy) for x, y, c in cells if c != "K"}
    for x, y in filled:                      # close the outline where the handle used to be
        for ex, ey in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (x + ex, y + ey)
            if 0 <= q[0] < n and 0 <= q[1] < n and out[q[1]][q[0]] == ".":
                out[q[1]][q[0]] = "K"
    return ["".join(r) for r in out]


# ----- the tools drawn this way -----
# Each takes s, the canvas size over 32, and w, how much to thin widths by (1 at 32 pixels; icons keep more width than
# length so a blade is still two pixels across). Returns (shapes, bend, wrap, grip u, slot points in tool space).

def _sw(s, w, x):
    return x * s * w


def oodachi(s=1.0, w=1.0):
    """A field sword: the grip a good quarter of the whole, a small round guard, a long shallow curve, edge up."""
    L = 43 * s
    g0, g1 = 2.2 * s, 13.5 * s
    b0 = g1 + 1.4 * s
    sp, ed = _sw(s, w, 1.0), _sw(s, w, 1.45)
    shapes = [rect(g0, g1, -_sw(s, w, 1.0), _sw(s, w, 1.0), "w"),
              rect(g0 - 1.0 * s, g0 + 0.4 * s, -_sw(s, w, 1.2), _sw(s, w, 1.2), "m"),          # pommel cap
              rect(g1, b0, -_sw(s, w, 2.7), _sw(s, w, 2.7), "m"),                               # guard
              poly([(b0, -sp), (L - 4.5 * s, -sp), (L, ed * 0.7), (L - 2.0 * s, ed), (b0, ed)], "m")]
    mid = (g0 + L) / 2
    c = 0.0026 / s
    return shapes, (lambda u: 0.8 * s - c * (u - mid) ** 2), (g0 + 0.6 * s, g1), 6.5 * s, \
        [(b0 + 3.5 * s, 0.2 * s), (b0 + 10 * s, 0.2 * s), (b0 + 16.5 * s, 0.2 * s), (b0 + 23 * s, 0.2 * s)]


def katana(s=1.0, w=1.0):
    """The oodachi's shorter kin, drawn for a 16 pixel canvas by the caller (s = 0.5)."""
    L = 41 * s
    g0, g1 = 4 * s, 15 * s
    b0 = g1 + 2.0 * s
    sp, ed = _sw(s, w, 1.1), _sw(s, w, 1.7)
    shapes = [rect(g0, g1, -_sw(s, w, 1.2), _sw(s, w, 1.2), "w"),
              rect(g1, b0, -_sw(s, w, 3.4), _sw(s, w, 3.4), "m"),
              poly([(b0, -sp), (L - 5 * s, -sp), (L, ed * 0.6), (L - 2.5 * s, ed), (b0, ed)], "m")]
    mid = (g0 + L) / 2
    c = 0.006 / s
    return shapes, (lambda u: 1.6 * s - c * (u - mid) ** 2), (g0, g1), 9 * s, [(b0 + 5 * s, 0.2 * s), (b0 + 14 * s, 0.2 * s)]


def greatsword(s=1.0, w=1.0):
    """A two-hander: pommel, a grip for both fists, a wide cross, a short blunt ricasso, a long straight blade."""
    L = 39.5 * s
    p1, g1 = 3.6 * s, 13.2 * s
    c1 = g1 + 1.8 * s
    hw = _sw(s, w, 2.0)
    shapes = [rect(p1 - 0.4 * s, g1, -_sw(s, w, 1.0), _sw(s, w, 1.0), "w"),
              disc(2.6 * s, 0, _sw(s, w, 1.7), "m"),
              rect(g1, c1, -_sw(s, w, 6.0), _sw(s, w, 6.0), "m"),
              poly([(c1, -hw * 0.75), (c1 + 3 * s, -hw), (L - 6 * s, -hw), (L, 0), (L - 6 * s, hw), (c1 + 3 * s, hw), (c1, hw * 0.75)], "m")]
    return shapes, None, None, 7.5 * s, [(c1 + 4 * s, 0), (c1 + 10 * s, 0), (c1 + 16 * s, 0)]


def ultra_greatsword(s=1.0, w=1.0):
    """A slab: a grip as long as the greatsword's, a heavy block of a guard, a blade twice as broad with a clipped point."""
    L = 43.5 * s
    p1, g1 = 3.6 * s, 14.0 * s
    c1 = g1 + 2.4 * s
    hw = _sw(s, w, 3.9)
    shapes = [rect(p1 - 0.4 * s, g1, -_sw(s, w, 1.15), _sw(s, w, 1.15), "w"),
              disc(2.6 * s, 0, _sw(s, w, 2.0), "m"),
              rect(g1, c1, -_sw(s, w, 5.6), _sw(s, w, 5.6), "m"),
              poly([(c1, -hw), (L - 2.5 * s, -hw), (L, -hw + 3.0 * s * w), (L - 5 * s, hw), (c1, hw)], "m")]
    return shapes, None, None, 8 * s, [(c1 + 4 * s, 0), (c1 + 10.5 * s, 0), (c1 + 17 * s, 0), (c1 + 23.5 * s, 0)]


def spear(s=1.0, w=1.0):
    """Mostly shaft: a socketed leaf blade on a pole taller than its bearer, a small butt cap."""
    L = 44 * s
    h0 = 35 * s
    shapes = [rect(1.5 * s, h0 + s, -_sw(s, w, 0.8), _sw(s, w, 0.8), "w"),
              rect(0.6 * s, 2.0 * s, -_sw(s, w, 1.0), _sw(s, w, 1.0), "m"),
              rect(h0 - 1.5 * s, h0 + 1.0 * s, -_sw(s, w, 1.15), _sw(s, w, 1.15), "m"),       # socket
              poly([(h0 + 1.0 * s, -_sw(s, w, 0.9)), (h0 + 3.2 * s, -_sw(s, w, 2.2)), (L, 0), (h0 + 3.2 * s, _sw(s, w, 2.2)), (h0 + 1.0 * s, _sw(s, w, 0.9))], "m")]
    return shapes, None, None, 15 * s, [(h0 + 3.4 * s, 0), (h0 - 0.3 * s, 0)]


def naginata(s=1.0, w=1.0):
    """A pole with a sword's blade: a quarter of its length a broad single edge that sweeps back to the point."""
    L = 44.5 * s
    h0 = 31 * s
    sp, ed = _sw(s, w, 1.0), _sw(s, w, 2.3)
    shapes = [rect(1.5 * s, h0, -_sw(s, w, 0.85), _sw(s, w, 0.85), "w"),
              rect(0.6 * s, 2.2 * s, -_sw(s, w, 1.05), _sw(s, w, 1.05), "m"),
              rect(h0 - 0.2 * s, h0 + 1.3 * s, -_sw(s, w, 2.0), _sw(s, w, 2.0), "m"),          # guard
              poly([(h0 + 1.3 * s, -sp), (L - 5 * s, -sp), (L, ed * 0.2), (L - 2.4 * s, ed), (L - 7 * s, ed * 1.05), (h0 + 1.3 * s, ed * 0.75)], "m")]
    c = 0.02 / s
    return shapes, (lambda u: -c * max(0.0, u - h0) ** 2 + (0.9 * s if u > h0 else 0)), None, 14 * s, \
        [(h0 + 4 * s, 0.4 * s), (h0 + 7.5 * s, 0.4 * s), (h0 + 11 * s, 0.4 * s)]


def sledgehammer(s=1.0, w=1.0):
    """A square block of a head across a long haft: no taper, no point."""
    h0, h1 = 29.0 * s, 36.5 * s
    hv = 6.6 * s * (0.5 + 0.5 * w)
    shapes = [rect(1.5 * s, h1 + 1.0 * s, -_sw(s, w, 0.95), _sw(s, w, 0.95), "w"),
              rect(h0, h1, -hv, hv, "m"),
              rect(h0 + 1.2 * s, h1 - 1.2 * s, -hv - 1.0 * s, hv + 1.0 * s, "m")]              # the struck faces, a little proud
    return shapes, None, None, 9 * s, [(h0 + 4 * s, 3.4 * s), (h0 + 4 * s, 0), (h0 + 4 * s, -3.4 * s)]


def battleaxe(s=1.0, w=1.0):
    """Two broad crescents back to back on a haft, with a short spike between them."""
    top = 36.5 * s
    a0, a1 = 25.5 * s, 35.0 * s
    def bit(sign):
        return poly([(a0 + 3.0 * s, 0), (a1 - 3.0 * s, 0), (a1 - 1.6 * s, sign * 4.0 * s), (a1 + 2.0 * s, sign * 7.4 * s), (a1 - 1.0 * s, sign * 9.4 * s),
                     ((a0 + a1) / 2, sign * 10.0 * s), (a0 + 1.0 * s, sign * 9.4 * s), (a0 - 2.0 * s, sign * 7.4 * s), (a0 + 1.6 * s, sign * 4.0 * s)], "m")
    shapes = [rect(1.5 * s, top, -_sw(s, w, 0.95), _sw(s, w, 0.95), "w"),
              bit(1), bit(-1),
              poly([(top - 1.5 * s, -_sw(s, w, 1.2)), (top + 4.5 * s, 0), (top - 1.5 * s, _sw(s, w, 1.2))], "m")]
    return shapes, None, None, 9 * s, [((a0 + a1) / 2, 6.5 * s), ((a0 + a1) / 2, 0), ((a0 + a1) / 2, -6.5 * s)]


def scythe(s=1.0, w=1.0):
    """A long snath with a blade as long as a forearm set square across its top, curving down to a point."""
    top = 33 * s
    k = 0.5 + 0.5 * w
    outer = [(top + 1.0 * s, -1.2 * s), (top + 1.6 * s, 4 * s), (top + 0.4 * s, 8.5 * s), (top - 3.0 * s, 12.5 * s), (top - 8 * s, 15.5 * s), (top - 14.5 * s, 17.0 * s)]
    inner = [(top - 8.4 * s, 14.0 * s - 0.5 * s * k), (top - 4.6 * s, 11.2 * s - 0.9 * s * k), (top - 2.4 * s, 7.6 * s - 0.6 * s * k), (top - 1.4 * s - 1.0 * s * k, 4 * s), (top - 2.2 * s - 0.8 * s * k, -1.2 * s)]
    shapes = [rect(1.5 * s, top, -_sw(s, w, 0.9), _sw(s, w, 0.9), "w"),
              rect(top - 3.4 * s, top + 0.6 * s, -1.5 * s, 1.5 * s, "m"),
              poly(outer + inner, "m")]
    return shapes, None, None, 10 * s, [(top - 0.8 * s, 5 * s), (top - 3.6 * s, 11.0 * s), (top - 1.2 * s, 0)]


def smithing_hammer(s=1.0, w=1.0):
    """A smith's cross-peen: a short haft, a squat head, one end a flat square face, the other drawn to a blunt wedge."""
    h0, h1 = 23 * s, 31 * s
    shapes = [rect(7 * s, h1 + 0.6 * s, -_sw(s, w, 1.0), _sw(s, w, 1.0), "w"),
              poly([(h0, -9.0 * s), (h1, -9.0 * s), (h1, 4.0 * s), (h1 - 2.4 * s, 10.5 * s), (h0 + 2.4 * s, 10.5 * s), (h0, 4.0 * s)], "m")]
    return shapes, None, None, 12 * s, []


# Hybrid tools: one head with two working ends, each drawn as the tool it is.

def _haft(s, w, top):
    return rect(1.5 * s, top, -_sw(s, w, 1.0), _sw(s, w, 1.0), "w")


def _pick_prong(s, sign, top):
    return poly([(top - 2.6 * s, 0), (top + 0.6 * s, 0), (top - 0.6 * s, sign * 8 * s), (top - 5.5 * s, sign * 15 * s), (top - 7.4 * s, sign * 14.4 * s), (top - 3.6 * s, sign * 7.4 * s)], "m")


def _axe_bit(s, sign, top):
    return poly([(top - 5.6 * s, 0), (top + 0.6 * s, 0), (top + 2.6 * s, sign * 10.5 * s), (top - 3.5 * s, sign * 12.5 * s), (top - 10.5 * s, sign * 10.5 * s)], "m")


def _hoe_blade(s, sign, top):
    return poly([(top - 2.6 * s, 0), (top + 0.6 * s, 0), (top + 0.6 * s, sign * 9.5 * s), (top - 9.5 * s, sign * 13.5 * s), (top - 10.5 * s, sign * 10.5 * s), (top - 2.6 * s, sign * 7.0 * s)], "m")


def _spade(s, top):
    return poly([(top - 1.5 * s, -2.0 * s), (top + 1.5 * s, -5.6 * s), (top + 8.5 * s, -5.0 * s), (top + 12.5 * s, 0), (top + 8.5 * s, 5.0 * s), (top + 1.5 * s, 5.6 * s), (top - 1.5 * s, 2.0 * s)], "m")


def pickaxe_axe(s=1.0, w=1.0):
    """A pulaski: an axe bit one side, a pick the other."""
    top = 36 * s
    return [_haft(s, w, top), _pick_prong(s, -1, top), _axe_bit(s, 1, top), rect(top - 4.4 * s, top + 1.2 * s, -1.8 * s, 1.8 * s, "m")], None, None, 9 * s, \
        [(top - 3.5 * s, 7 * s), (top - 2.2 * s, -6 * s)]


def shovel_pickaxe(s=1.0, w=1.0):
    """An entrenching tool: a spade at the end, a pick turned out below it."""
    top = 29 * s
    return [_haft(s, w, top + 2 * s), _pick_prong(s, 1, top), _spade(s, top + 1.0 * s), rect(top - 3.4 * s, top + 1.0 * s, -1.8 * s, 1.8 * s, "m")], None, None, 9 * s, \
        [(top + 7 * s, 0), (top - 2.4 * s, 6 * s)]


def shovel_axe(s=1.0, w=1.0):
    """A spade at the end, an axe bit turned out below it."""
    top = 29 * s
    return [_haft(s, w, top + 2 * s), _axe_bit(s, -1, top), _spade(s, top + 1.0 * s), rect(top - 4.4 * s, top + 1.0 * s, -1.8 * s, 1.8 * s, "m")], None, None, 9 * s, \
        [(top + 7 * s, 0), (top - 3.5 * s, -7 * s)]


def shovel_hoe(s=1.0, w=1.0):
    """A spade at the end, a hoe's flat blade turned out below it."""
    top = 29 * s
    return [_haft(s, w, top + 2 * s), _hoe_blade(s, 1, top), _spade(s, top + 1.0 * s), rect(top - 3.4 * s, top + 1.0 * s, -1.8 * s, 1.8 * s, "m")], None, None, 9 * s, \
        [(top + 7 * s, 0), (top - 4.5 * s, 9 * s)]


DRAWN = {"oodachi": oodachi, "katana": katana, "greatsword": greatsword, "ultra_greatsword": ultra_greatsword, "spear": spear,
         "naginata": naginata, "sledgehammer": sledgehammer, "battleaxe": battleaxe, "scythe": scythe,
         "pickaxe_axe": pickaxe_axe, "shovel_pickaxe": shovel_pickaxe, "shovel_axe": shovel_axe, "shovel_hoe": shovel_hoe}
# held with 32 pixel art, at vanilla's pixel size, and so about twice a vanilla tool's length
BIG32 = ("oodachi", "greatsword", "ultra_greatsword", "spear", "naginata", "sledgehammer", "battleaxe", "scythe")
ICON_WIDTH = {"oodachi": 1.45, "katana": 1.0, "greatsword": 1.25, "ultra_greatsword": 1.15, "spear": 1.5, "naginata": 1.45, "sledgehammer": 1.2,
              "battleaxe": 1.0, "scythe": 1.5, "pickaxe_axe": 1.0, "shovel_pickaxe": 1.0, "shovel_axe": 1.0, "shovel_hoe": 1.0}


def tool(name, n):
    """(rows, grip point in pixels, slot points in pixels) of a drawn tool on an n by n canvas."""
    s = n / 32
    shapes, bend, wrap, grip, slots = DRAWN[name](s, 1.0 if n == 32 else ICON_WIDTH[name])
    rows = raster(n, shapes, bend, wrap)

    def px(u, v):
        if bend:
            v += bend(u)
        x, y = to_xy(u, v, n)
        return int(x), int(y)
    return rows, px(grip, 0), [px(u, v) for u, v in slots]


if __name__ == "__main__":
    import sys
    for name in sys.argv[1:] or DRAWN:
        for n in (16, 32):
            if n == 32 and name not in BIG32:
                continue
            rows, grip, slots = tool(name, n)
            print(name, n, "grip", grip, "slots", slots)
            for r in rows:
                print("  " + r)
