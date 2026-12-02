"""A small offline renderer for reviewing Wrought's visuals without a client.

It reads the mod's own model and texture files and draws them the way the game places them: a flat item sprite
extruded one pixel thick, put in a player's hand with the vanilla arm pose and the model's display transform (third
person), or in front of the camera (first person). The vanilla constants here were read from the 26.3 client
(ItemInHandLayer, HumanoidModel, ItemTransform, FirstPersonHandsAndItemsRenderer).

Needs numpy and Pillow. Vanilla assets (the player skin, parent models) are read from an unpacked client jar, whose
path is given by the caller; nothing from it is stored in this repository.
"""
import json, math, os
import numpy as np
from PIL import Image

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
ASSETS = os.path.join(ROOT, "src/main/resources/assets")
VANILLA = os.environ.get("MC_JAR_DIR", "/home/user/mc/jar")


# ----- matrices -----

def T(x, y, z):
    m = np.eye(4); m[:3, 3] = (x, y, z); return m


def S(x, y=None, z=None):
    y = x if y is None else y; z = x if z is None else z
    return np.diag([x, y, z, 1.0])


def R(axis, deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    m = np.eye(4)
    if axis == "x":
        m[1, 1], m[1, 2], m[2, 1], m[2, 2] = c, -s, s, c
    elif axis == "y":
        m[0, 0], m[0, 2], m[2, 0], m[2, 2] = c, s, -s, c
    else:
        m[0, 0], m[0, 1], m[1, 0], m[1, 1] = c, -s, s, c
    return m


def mul(*ms):
    out = np.eye(4)
    for m in ms:
        out = out @ m
    return out


# ----- scene: a list of quads (4 points, colour) -----

NIGHT = 1.0   # set below 1 to preview a dark place


class Scene:
    def __init__(self):
        self.quads = []   # (4x3 array, (r, g, b), alpha)

    def quad(self, pts, rgb, m=None, alpha=1.0, lit=False):
        if NIGHT < 1 and not lit:       # a dark scene: only what gives its own light keeps its colour
            rgb = tuple(c * NIGHT for c in rgb)
        p = np.asarray(pts, float)
        if m is not None:
            p = (np.c_[p, np.ones(4)] @ m.T)[:, :3]
        self.quads.append((p, rgb, alpha))

    def box(self, lo, hi, colour, m=None, faces="nsewud", alpha=1.0):
        """An axis-aligned box in local space. `colour` is one rgb or a function of the face letter."""
        x0, y0, z0 = lo; x1, y1, z1 = hi
        f = {"w": [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)],
             "e": [(x1, y0, z0), (x1, y1, z0), (x1, y1, z1), (x1, y0, z1)],
             "d": [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)],
             "u": [(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)],
             "n": [(x0, y0, z0), (x0, y1, z0), (x1, y1, z0), (x1, y0, z0)],
             "s": [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]}
        for k in faces:
            self.quad(f[k], colour(k) if callable(colour) else colour, m, alpha)


LIGHTS = [(np.array([0.35, 0.85, 0.4]), 0.4), (np.array([-0.5, 0.3, -0.8]), 0.2)]


def shade(n):
    n = n / (np.linalg.norm(n) + 1e-9)
    b = 0.6 if LIGHTS else 1.0
    for l, w in LIGHTS:
        b += w * max(0.0, float(n @ (l / np.linalg.norm(l))))
    return min(1.0, b)


def render(scene, project, size, bg=(58, 62, 70), ss=3, two_sided_light=True):
    """Rasterise with a depth buffer. `project` maps Nx3 world points to Nx3 (x px, y px, depth: larger is nearer)."""
    W, H = size[0] * ss, size[1] * ss
    col = np.empty((H, W, 3), float); col[:] = bg
    zb = np.full((H, W), -1e18)
    for pts, rgb, alpha in scene.quads:
        n = np.cross(pts[1] - pts[0], pts[3] - pts[0])
        if two_sided_light:
            br = max(shade(n), shade(-n))
        else:
            br = shade(n)
        c = np.array(rgb, float) * br
        p = project(pts)
        if p is None:
            continue
        p = p.copy(); p[:, :2] *= ss
        for tri in ((0, 1, 2), (0, 2, 3)):
            a, b, d = p[tri[0]], p[tri[1]], p[tri[2]]
            x0 = max(int(math.floor(min(a[0], b[0], d[0]))), 0); x1 = min(int(math.ceil(max(a[0], b[0], d[0]))), W - 1)
            y0 = max(int(math.floor(min(a[1], b[1], d[1]))), 0); y1 = min(int(math.ceil(max(a[1], b[1], d[1]))), H - 1)
            if x1 < x0 or y1 < y0:
                continue
            den = (b[1] - d[1]) * (a[0] - d[0]) + (d[0] - b[0]) * (a[1] - d[1])
            if abs(den) < 1e-12:
                continue
            ys, xs = np.mgrid[y0:y1 + 1, x0:x1 + 1]
            px, py = xs + 0.5, ys + 0.5
            w0 = ((b[1] - d[1]) * (px - d[0]) + (d[0] - b[0]) * (py - d[1])) / den
            w1 = ((d[1] - a[1]) * (px - d[0]) + (a[0] - d[0]) * (py - d[1])) / den
            w2 = 1 - w0 - w1
            z = w0 * a[2] + w1 * b[2] + w2 * d[2]
            e = -1e-6
            ok = (w0 >= e) & (w1 >= e) & (w2 >= e) & (z > zb[y0:y1 + 1, x0:x1 + 1])
            if not ok.any():
                continue
            sub = col[y0:y1 + 1, x0:x1 + 1]
            if alpha >= 1:
                sub[ok] = c
                zb[y0:y1 + 1, x0:x1 + 1][ok] = z[ok]
            else:
                sub[ok] = sub[ok] * (1 - alpha) + c * alpha
    img = Image.fromarray(np.clip(col, 0, 255).astype(np.uint8))
    return img.resize(size, Image.LANCZOS)


def ortho(azimuth, pitch, centre, px_per_block, size):
    """Camera circling the subject: azimuth 0 looks at the player's front, 90 at their left side... pitch looks down."""
    a, p = math.radians(azimuth), math.radians(pitch)
    d = np.array([math.sin(a) * math.cos(p), math.sin(p), math.cos(a) * math.cos(p)])   # towards the camera
    right = np.array([math.cos(a), 0, -math.sin(a)])
    up = np.cross(d, right)
    c = np.asarray(centre, float)

    def project(pts):
        q = pts - c
        return np.c_[size[0] / 2 + (q @ right) * px_per_block, size[1] / 2 - (q @ up) * px_per_block, q @ d]
    return project


def perspective(fov_deg, size):
    """The first-person hand camera: at the origin looking down -z, vertical field of view as the game's fixed 70."""
    f = 1 / math.tan(math.radians(fov_deg) / 2)

    def project(pts):
        z = -pts[:, 2]
        if (z < 0.05).any():
            return None
        x = pts[:, 0] * f / z; y = pts[:, 1] * f / z
        return np.c_[size[0] / 2 + x * size[1] / 2, size[1] / 2 - y * size[1] / 2, 1 / z]
    return project


# ----- textures and item models -----

def texture(ref):
    ns, path = ref.split(":") if ":" in ref else ("minecraft", ref)
    base = ASSETS if ns != "minecraft" else os.path.join(VANILLA, "assets")
    return np.asarray(Image.open(os.path.join(base, ns, "textures", path + ".png")).convert("RGBA")).astype(float)


def load_model(ref):
    """An item or block model with its parents folded in (textures, display and elements inherit as in the game)."""
    ns, path = ref.split(":") if ":" in ref else ("minecraft", ref)
    base = ASSETS if ns != "minecraft" else os.path.join(VANILLA, "assets")
    m = json.load(open(os.path.join(base, ns, "models", path + ".json")))
    parent = m.get("parent")
    if parent and parent not in ("builtin/generated", "minecraft:builtin/generated", "builtin/entity"):
        p = load_model(parent)
        out = dict(p)
        out["textures"] = {**p.get("textures", {}), **m.get("textures", {})}
        out["display"] = {**p.get("display", {}), **m.get("display", {})}
        if "elements" in m:
            out["elements"] = m["elements"]
        return out
    m.setdefault("textures", {}); m.setdefault("display", {})
    return m


def tint_rgb(v):
    v &= 0xFFFFFF
    return ((v >> 16) & 255, (v >> 8) & 255, v & 255)


def sprite_layers(model, tints):
    """The flat item's layers composited: an n by n by 4 array (0..255), each layer multiplied by its tint."""
    out = None
    i = 0
    while "layer%d" % i in model["textures"]:
        t = texture(model["textures"]["layer%d" % i])
        t = t[:t.shape[1]]
        if out is None:
            out = np.zeros(t.shape)
        if i < len(tints) and tints[i] is not None:
            t = t.copy(); t[:, :, :3] *= np.array(tints[i], float) / 255
        a = t[:, :, 3:4] / 255
        out[:, :, :3] = out[:, :, :3] * (1 - a) + t[:, :, :3] * a
        out[:, :, 3:4] = np.maximum(out[:, :, 3:4], t[:, :, 3:4])
        i += 1
    return out


def add_flat_item(scene, sprite, m):
    """The game's 'generated' geometry: each opaque pixel a slab from z 7.5 to 8.5, in block units (0..1)."""
    h, w = sprite.shape[:2]
    op = sprite[:, :, 3] > 25
    for r in range(h):
        for c in range(w):
            if not op[r, c]:
                continue
            faces = "ns"
            if c == 0 or not op[r, c - 1]: faces += "w"
            if c == w - 1 or not op[r, c + 1]: faces += "e"
            if r == 0 or not op[r - 1, c]: faces += "u"
            if r == h - 1 or not op[r + 1, c]: faces += "d"
            scene.box((c / w, 1 - (r + 1) / h, 7.5 / 16), ((c + 1) / w, 1 - r / h, 8.5 / 16), tuple(sprite[r, c, :3]), m, faces)


def display_matrix(model, context, left=False):
    d = model["display"].get(context)
    if d is None and context.endswith("_lefthand"):
        d = model["display"].get(context.replace("_lefthand", "_righthand"))
    if d is None:
        return T(-.5, -.5, -.5)
    rx, ry, rz = d.get("rotation", [0, 0, 0]); tx, ty, tz = d.get("translation", [0, 0, 0])
    sc = d.get("scale", [1, 1, 1])
    tx, ty, tz = (max(-80, min(80, v)) / 16 for v in (tx, ty, tz))
    if left:
        tx, ry, rz = -tx, -ry, -rz
    return mul(T(tx, ty, tz), R("x", rx), R("y", ry), R("z", rz), S(*sc), T(-.5, -.5, -.5))


# ----- the player -----

PARTS = {  # pivot (pixels), box corner, size, uv origin
    "head": ((0, 0, 0), (-4, -8, -4), (8, 8, 8), (0, 0)),
    "body": ((0, 0, 0), (-4, 0, -2), (8, 12, 4), (16, 16)),
    "right_arm": ((-5, 2, 0), (-3, -2, -2), (4, 12, 4), (40, 16)),
    "left_arm": ((5, 2, 0), (-1, -2, -2), (4, 12, 4), (32, 48)),
    "right_leg": ((-1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (0, 16)),
    "left_leg": ((1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (16, 48)),
}
# model space (y down, front at -z, in blocks) to world space (y up, player facing +z, feet at y 0)
TO_WORLD = mul(T(0, 1.501, 0), S(1, -1, -1))


def part_matrix(name, rot):
    pv = PARTS[name][0]
    xr, yr, zr = rot
    return mul(T(pv[0] / 16, pv[1] / 16, pv[2] / 16), R("z", zr), R("y", yr), R("x", xr))


def add_player(scene, pose, skin="entity/player/wide/steve", ghost=False):
    tex = texture("minecraft:" + skin)
    for name, (pv, lo, sz, uv) in PARTS.items():
        m = mul(TO_WORLD, part_matrix(name, pose.get(name, (0, 0, 0))), S(1 / 16))
        x0, y0, z0 = lo; w, h, d = sz; u, v = uv

        def px(tu, tv):
            c = tex[int(tv), int(tu)]
            return tuple(c[:3])
        for i in range(w):
            for j in range(h):   # front (-z) and back (+z)
                scene.quad([(x0 + i, y0 + j, z0), (x0 + i + 1, y0 + j, z0), (x0 + i + 1, y0 + j + 1, z0), (x0 + i, y0 + j + 1, z0)], px(u + d + i, v + d + j), m)
                scene.quad([(x0 + i, y0 + j, z0 + d), (x0 + i + 1, y0 + j, z0 + d), (x0 + i + 1, y0 + j + 1, z0 + d), (x0 + i, y0 + j + 1, z0 + d)], px(u + d + w + d + (w - 1 - i), v + d + j), m)
            for k in range(d):   # top and bottom
                scene.quad([(x0 + i, y0, z0 + k), (x0 + i + 1, y0, z0 + k), (x0 + i + 1, y0, z0 + k + 1), (x0 + i, y0, z0 + k + 1)], px(u + d + i, v + (d - 1 - k)), m)
                scene.quad([(x0 + i, y0 + h, z0 + k), (x0 + i + 1, y0 + h, z0 + k), (x0 + i + 1, y0 + h, z0 + k + 1), (x0 + i, y0 + h, z0 + k + 1)], px(u + d + w + i, v + (d - 1 - k)), m)
        for k in range(d):
            for j in range(h):   # the model's -x side and +x side
                scene.quad([(x0, y0 + j, z0 + k), (x0, y0 + j, z0 + k + 1), (x0, y0 + j + 1, z0 + k + 1), (x0, y0 + j + 1, z0 + k)], px(u + (d - 1 - k), v + d + j), m)
                scene.quad([(x0 + w, y0 + j, z0 + k), (x0 + w, y0 + j, z0 + k + 1), (x0 + w, y0 + j + 1, z0 + k + 1), (x0 + w, y0 + j + 1, z0 + k)], px(u + d + w + k, v + d + j), m)


DEG = 180 / math.pi
# arm rotations in degrees (x, y, z) as HumanoidModel sets them, standing still and looking level
POSES = {
    "idle": {"right_arm": (-0.31415927 * DEG, 0, 0)},                                   # ArmPose.ITEM
    "block": {"right_arm": (-0.9424779 * DEG, -30, 0)},                                 # ArmPose.BLOCK
    "twohand": {"right_arm": ((-math.pi / 2 + 0.1) * DEG, -0.3 * DEG, 0), "left_arm": (-1.5 * DEG, 0.6 * DEG, 0)},   # ArmPose.CROSSBOW_HOLD
    "idle_left": {"left_arm": (-0.31415927 * DEG, 0, 0)},
    "block_left": {"left_arm": (-0.9424779 * DEG, 30, 0)},
}


def hand_matrix(pose, left=False):
    """Model-space matrix the game has on the stack just before the item's display transform (ItemInHandLayer)."""
    arm = "left_arm" if left else "right_arm"
    return mul(TO_WORLD, part_matrix(arm, pose.get(arm, (0, 0, 0))), R("x", -90), R("y", 180),
               T((-1 if left else 1) / 16, 2 / 16, -10 / 16))


def held_third_person(model_ref, tints, pose_name="idle", left=False, context=None):
    """Scene of a player holding the item in third person."""
    model = load_model(model_ref)
    sc = Scene()
    pose = POSES[pose_name + ("_left" if left else "")]
    add_player(sc, pose)
    ctx = context or ("thirdperson_lefthand" if left else "thirdperson_righthand")
    m = mul(hand_matrix(pose, left), display_matrix(model, ctx, left))
    add_flat_item(sc, sprite_layers(model, tints), m)
    return sc


def held_first_person(model_ref, tints, blocking=False, left=False):
    """Scene of the item as the first-person camera sees it (no bobbing or swing). Camera space."""
    model = load_model(model_ref)
    sc = Scene()
    i = -1 if left else 1
    m = np.eye(4)
    m = m @ T(i * 0.56, -0.52, -0.72)
    if blocking:   # what the game adds for a BLOCK use animation on anything that is not a ShieldItem
        m = mul(m, T(i * -0.14142136, 0.08, 0.14142136), R("x", -102.25), R("y", i * 13.365), R("z", i * 78.05))
    m = m @ display_matrix(model, "firstperson_lefthand" if left else "firstperson_righthand", left)
    add_flat_item(sc, sprite_layers(model, tints), m)
    return sc


# ----- block models -----

def _resolve(model, ref):
    seen = 0
    while ref.startswith("#") and seen < 8:
        ref = model["textures"].get(ref[1:], "minecraft:block/stone"); seen += 1
    return ref


_TEX = {}


def _tex16(ref):
    if ref not in _TEX:
        t = texture(ref); w = t.shape[1]
        _TEX[ref] = t[:w]          # the first frame of an animated strip
    return _TEX[ref]


def add_block_model(scene, model_ref, at=(0, 0, 0), y=0, tints=None, m=None):
    """A block model's boxes at a block position, turned `y` degrees as a blockstate does, one quad per texel."""
    model = load_model(model_ref)
    base = mul(T(*at), T(.5, .5, .5), R("y", -y), T(-.5, -.5, -.5), S(1 / 16))
    if m is not None:
        base = m @ base
    for el in model.get("elements", []):
        x0, y0, z0 = el["from"]; x1, y1, z1 = el["to"]
        for side, f in el["faces"].items():
            tex = _tex16(_resolve(model, f["texture"])); n = tex.shape[1]
            tint = None
            if "tintindex" in f and tints:
                tint = np.array(tints[min(f["tintindex"], len(tints) - 1)], float) / 255
            # the face's two in-plane axes: a runs with u, b runs with v
            if side in ("north", "south"):
                a0, a1, b0, b1 = x0, x1, y0, y1
                duv = [16 - x1, 16 - y1, 16 - x0, 16 - y0] if side == "north" else [x0, 16 - y1, x1, 16 - y0]
            elif side in ("east", "west"):
                a0, a1, b0, b1 = z0, z1, y0, y1
                duv = [16 - z1, 16 - y1, 16 - z0, 16 - y0] if side == "east" else [z0, 16 - y1, z1, 16 - y0]
            else:
                a0, a1, b0, b1 = x0, x1, z0, z1
                duv = [x0, z0, x1, z1] if side == "up" else [x0, 16 - z1, x1, 16 - z0]
            u0, v0, u1, v1 = f.get("uv", duv)
            flip_a = side in ("north", "east")
            flip_b = side in ("north", "south", "east", "west", "down")
            if a1 - a0 <= 0 or b1 - b0 <= 0:
                continue
            # one quad per texel the face shows
            na = max(1, int(round(abs(u1 - u0) / 16 * n))); nb = max(1, int(round(abs(v1 - v0) / 16 * tex.shape[0])))
            ea = [a0 + (a1 - a0) * k / na for k in range(na + 1)]
            eb = [b0 + (b1 - b0) * k / nb for k in range(nb + 1)]
            for i in range(len(ea) - 1):
                for j in range(len(eb) - 1):
                    ca, cb = (ea[i] + ea[i + 1]) / 2, (eb[j] + eb[j + 1]) / 2
                    fa = (ca - a0) / (a1 - a0); fb = (cb - b0) / (b1 - b0)
                    if flip_a: fa = 1 - fa
                    if flip_b: fb = 1 - fb
                    u = u0 + fa * (u1 - u0); v = v0 + fb * (v1 - v0)
                    c = tex[min(n - 1, max(0, int(v / 16 * n))), min(n - 1, max(0, int(u / 16 * n)))]
                    if c[3] < 25:
                        continue
                    rgb = c[:3] * tint if tint is not None else c[:3]
                    A0, A1, B0, B1 = ea[i], ea[i + 1], eb[j], eb[j + 1]
                    if side == "north": q = [(A0, B0, z0), (A0, B1, z0), (A1, B1, z0), (A1, B0, z0)]
                    elif side == "south": q = [(A0, B0, z1), (A1, B0, z1), (A1, B1, z1), (A0, B1, z1)]
                    elif side == "west": q = [(x0, B0, A0), (x0, B0, A1), (x0, B1, A1), (x0, B1, A0)]
                    elif side == "east": q = [(x1, B0, A0), (x1, B1, A0), (x1, B1, A1), (x1, B0, A1)]
                    elif side == "up": q = [(A0, y1, B0), (A0, y1, B1), (A1, y1, B1), (A1, y1, B0)]
                    else: q = [(A0, y0, B0), (A1, y0, B0), (A1, y0, B1), (A0, y0, B1)]
                    scene.quad(q, tuple(rgb), base, c[3] / 255 if c[3] < 250 else 1.0, lit=el.get("light_emission", 0) >= 7)


# ----- whole items: definitions with composites, selects and conditions -----

def inlay_table():
    """id -> (style, colour, accent, is a star), read from Inlays.java so previews use the game's own colours."""
    import re
    src = open(os.path.join(ROOT, "src/main/java/io/github/alexlacy/wrought/forge/Inlays.java")).read()
    out = {}
    for m in re.finditer(r'^\s+([A-Z_]+)\("[^"]*",\s*"(?:[^"\\]|\\.)*",\s*Style\.(\w+),\s*0x([0-9A-Fa-f]+),\s*0x([0-9A-Fa-f]+),\s*"([^"]+)"', src, re.M):
        name, style, col, acc, item = m.groups()
        out[name.lower()] = (style.lower(), tint_rgb(int(col, 16)), tint_rgb(int(acc, 16)), name == "NETHER_STAR" or item.endswith("_star"))
    return out


_INLAYS = None


def resolve_item(name, context, inlays=(), using=False, metal=(0xA9, 0xAD, 0xB1), wood=(0xB8, 0x94, 0x5F), cast=False, grain=None, glow=None, polished=True):
    # glow: (rgb, strength) as forge/Glow gives it
    # polished=False dulls the metal about as ForgeClient does for a piece not yet polished
    if not polished:
        g = 0.3 * metal[0] + 0.59 * metal[1] + 0.11 * metal[2]
        metal = tuple(int((g + (v - g) * 0.45) * 0.82) for v in metal)
    """The models an item shows as, in order, each with its tints: [(model ref, [rgb or None, ...])]."""
    global _INLAYS
    _INLAYS = _INLAYS or inlay_table()
    pos = list(inlays) + [None] * 12

    def tint(t):
        if t.get("type") == "wrought:metal":
            ch = t["channel"]
            if ch == "glow":
                if glow is None: return (255, 255, 255)
                k = 0.5 + 0.4 * glow[1]
                return tuple(min(255, int(m + (g - m) * k) + 28) for m, g in zip(metal, glow[0]))
            if ch == "metal" and glow is not None:
                return tuple(int(m + (g - m) * 0.2 * glow[1]) for m, g in zip(metal, glow[0]))
            if ch == "metal": return metal
            if ch == "speck": return tuple(min(255, int(c * (0.80 if cast else 1.09))) for c in metal)   # near ForgeClient's lightness step
            if ch == "grain": return metal if grain is None else tuple(int(m + (g - m) * grain[1]) for m, g in zip(metal, grain[0]))
            if ch == "handle": return wood
            for key, idx in (("inlay", 1), ("accent", 2)):
                if ch.startswith(key):
                    i = pos[int(ch[len(key):])]
                    return _INLAYS[i][idx] if i else (255, 255, 255)
        v = t.get("default", t.get("value", -1))
        return tint_rgb(v) if isinstance(v, int) else None

    def walk(d):
        ty = d["type"].replace("minecraft:", "")
        if ty == "model":
            return [(d["model"], [tint(t) for t in d.get("tints", [])])]
        if ty == "empty":
            return []
        if ty == "composite":
            return [x for sub in d["models"] for x in walk(sub)]
        if ty == "select":
            for c in d["cases"]:
                when = c["when"] if isinstance(c["when"], list) else [c["when"]]
                if context in when:
                    return walk(c["model"])
            return walk(d["fallback"])
        if ty == "condition":
            prop = d["property"].replace("minecraft:", "")
            if prop == "using_item":
                ok = using
            elif prop == "wrought:glows":
                ok = glow is not None and (glow[1] >= 0.6) == d["strong"]
            elif prop == "wrought:inlay":
                p, style = d["position"], d["style"]
                i = pos[p]
                if p < 4:
                    ok = i is not None and ("star" if _INLAYS[i][3] else _INLAYS[i][0]) == style
                else:
                    star = pos[(p - 4) // 2]
                    ok = (style == "orb" and i is not None) or (style == "open" and i is None and star is not None and _INLAYS[star][3])
            else:
                ok = False
            return walk(d["on_true"] if ok else d["on_false"])
        return []
    return walk(json.load(open(os.path.join(ASSETS, "wrought/items", name + ".json")))["model"])


def add_item(scene, name, pre, context, left=False, **state):
    """Every model of an item, each under its own display transform, after the matrix `pre`."""
    for ref, tints in resolve_item(name, context, **state):
        model = load_model(ref)
        m = pre @ display_matrix(model, context, left)
        if "elements" in model:
            add_block_model(scene, ref, tints=[t or (255, 255, 255) for t in tints] or None, m=m)
        else:
            add_flat_item(scene, sprite_layers(model, tints), m)


def item_icon(name, k=8, **state):
    """The inventory icon, drawn flat from the front, k screen pixels to a sprite pixel of a 16 pixel icon."""
    sc = Scene()
    add_item(sc, name, T(0, 0, 0), "gui", **state)
    size = (16 * k, 16 * k)

    def project(pts):
        return np.c_[(pts[:, 0] + 0.5) * size[0], (0.5 - pts[:, 1]) * size[1], pts[:, 2]]
    global LIGHTS
    keep = LIGHTS; LIGHTS = []
    try:
        img = render(sc, project, size, bg=(139, 139, 139), ss=2)
    finally:
        LIGHTS = keep
    return img


def held_item(name, pose_name="idle", left=False, both=False, **state):
    sc = Scene()
    pose = dict(POSES[pose_name + ("_left" if left else "")])
    add_player(sc, pose)
    ctx = "thirdperson_lefthand" if left else "thirdperson_righthand"
    add_item(sc, name, hand_matrix(pose, left), ctx, left, **state)
    return sc


def first_person_item(name, blocking=False, left=False, **state):
    sc = Scene()
    i = -1 if left else 1
    m = T(i * 0.56, -0.52, -0.72)
    if blocking:
        m = mul(m, T(i * -0.14142136, 0.08, 0.14142136), R("x", -102.25), R("y", i * 13.365), R("z", i * 78.05))
    add_item(sc, name, m, "firstperson_lefthand" if left else "firstperson_righthand", left, **state)
    return sc
