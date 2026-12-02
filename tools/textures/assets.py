"""Writes Wrought's forge JSON: item definitions, item and block models, blockstates, recipes and the English names.
Run from the repository root, after sprites.py:

    python3 tools/textures/assets.py

Everything it writes is generated; edit this script, not the JSON.
"""
import json, math, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sprites

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
ASSETS = os.path.join(ROOT, "src/main/resources/assets/wrought")
DATA = os.path.join(ROOT, "src/main/resources/data/wrought")

# tool name -> head item id (matches ToolType)
TOOLS = {"pickaxe": "pickaxe_head", "axe": "axe_head", "shovel": "shovel_head", "hoe": "hoe_head", "spear": "spear_head",
         "sword": "sword_blade", "katana": "katana_blade", "dagger": "dagger_blade",
         "shovel_pickaxe": "shovel_pickaxe_head", "pickaxe_axe": "pickaxe_axe_head", "shovel_axe": "shovel_axe_head",
         "shovel_hoe": "shovel_hoe_head", "battleaxe": "battleaxe_head", "scythe": "scythe_blade",
         "sledgehammer": "sledgehammer_head", "greatsword": "greatsword_blade", "naginata": "naginata_blade",
         "ultra_greatsword": "ultra_greatsword_blade", "oodachi": "oodachi_blade", "greatshield": "greatshield_plate"}
TANGED = {"sword", "katana", "dagger", "greatsword", "ultra_greatsword", "oodachi"}
# cast in a mould of two halves
HALVED = {"ultra_greatsword", "oodachi", "greatshield"}
# how much bigger than a vanilla tool the great weapons are held
BIG = {"battleaxe": 1.25, "scythe": 1.3, "sledgehammer": 1.35, "greatsword": 1.6, "naginata": 1.6,
       "ultra_greatsword": 2.0, "oodachi": 2.1}
MOULDS = ["ingot"] + [t for t in TOOLS if t not in HALVED] + [t + side for t in TOOLS if t in HALVED for side in ("_left", "_right")]


def mould_label(m):
    for side in ("_left", "_right"):
        if m.endswith(side) and m[:-len(side)] in HALVED:
            return cap(TOOLS[m[:-len(side)]].replace("_", " ")) + " mould, %s half" % side[1:]
    return ("Ingot" if m == "ingot" else cap(TOOLS[m].replace("_", " "))) + " mould"
WOODS = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "bamboo", "crimson",
         "warped", "poplar"]

GREY_METAL = -5658199    # 0xFFA9A9A9, shown when a stack carries no metal (JEI, recipe book)
OAK = -4680609           # 0xFFB8945F


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def tint(channel, default):
    return {"type": "wrought:metal", "channel": channel, "default": default}


def item_def(name, model, tints):
    write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": model, "tints": tints}})


def item_model(name, parent, *layers):
    write(os.path.join(ASSETS, "models/item", name + ".json"),
          {"parent": parent, "textures": {"layer%d" % i: t for i, t in enumerate(layers)}})


def cap(s):
    return s[0].upper() + s[1:]


# Vanilla's display settings for a flat item and for a hand-held one (models/item/generated.json and handheld.json),
# written out because the inlay overlays below are models of their own and must sit exactly where the tool does.
FLAT = {"ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
        "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
        "fixed": {"rotation": [0, 180, 0], "scale": [1, 1, 1]}}
GRIP = (3, 13)   # the pixel of a vanilla tool's sprite the hand closes on


def _rot(deg_y, deg_z, v):
    """Ry(deg_y) * Rz(deg_z) * v, as the game applies a display rotation with no x turn."""
    x, y, z = v
    c, s_ = math.cos(math.radians(deg_z)), math.sin(math.radians(deg_z))
    x, y = c * x - s_ * y, s_ * x + c * y
    c, s_ = math.cos(math.radians(deg_y)), math.sin(math.radians(deg_y))
    return (c * x + s_ * z, y, -s_ * x + c * z)


def held(grip=GRIP, n=16, k=1.0, lift=0.0):
    """Display settings that hold a sprite as vanilla holds a tool, with the hand on pixel `grip` of its n by n art and
    the art k times a vanilla tool's size (2 for 32 pixel art keeps vanilla's pixel size). `lift` turns the point forward and
    down in third person, in degrees (for the two-handed hold)."""
    out = dict(FLAT)

    def one(rz, base, scale):
        gv = ((GRIP[0] + 0.5) / 16 - 0.5, 0.5 - (GRIP[1] + 0.5) / 16, 0)
        gp = ((grip[0] + 0.5) / n - 0.5, 0.5 - (grip[1] + 0.5) / n, 0)
        a = _rot(-90, rz, tuple(scale * c for c in gv))
        b_ = _rot(-90, rz, tuple(scale * k * c for c in gp))
        t = [round(base[i] + 16 * (a[i] - b_[i]), 2) + 0.0 for i in range(3)]
        sc = [round(scale * k, 3)] * 3
        return ({"rotation": [0, -90, rz], "translation": t, "scale": sc},
                {"rotation": [0, 90, -rz], "translation": t, "scale": sc})
    out["thirdperson_righthand"], out["thirdperson_lefthand"] = one(55 + lift, (0, 4.0, 0.5), 0.85)
    out["firstperson_righthand"], out["firstperson_lefthand"] = one(25, (1.13, 3.2, 1.13), 0.68)
    return out


def inlay_tint(position):
    return [{"type": "wrought:metal", "channel": "inlay%d" % position, "default": -1},
            {"type": "wrought:metal", "channel": "accent%d" % position, "default": -1}]


def stamp_elements(stamp, at, n, depth=(7.4, 8.6), both=True):
    """Two quads, front and back, just proud of the sprite's faces, showing a stamp with its top left on pixel `at`."""
    size = max(len(sprites.STAMPS[stamp]), max(len(r) for r in sprites.STAMPS[stamp]))
    u = 16 / n
    x0, y1 = at[0] * u, 16 - at[1] * u
    els = []
    for i, layer in enumerate(("main", "accent")):
        f = {"texture": "#" + layer, "uv": [0, 0, size, size], "tintindex": i}
        back = dict(f, uv=[size, 0, 0, size])      # seen from behind, so the stamp sits on the same pixels of the sprite
        els.append({"from": [round(x0, 3), round(y1 - size * u, 3), depth[0]], "to": [round(x0 + size * u, 3), round(y1, 3), depth[1]],
                    "faces": {"north": back, "south": f} if both else {"south": f}})
    return els


def glowing(tool, variant, display, texture, elements=None):
    """The lit layer of a glowing tool, as item-model entries: the head's lighter pixels in the glow's colour, giving
    their own light, at full strength for a strong glow and dimmer for a faint one."""
    entries = []
    for strong, light in ((False, 7), (True, 15)):
        name = "%s_%s_glow_%s" % (tool, variant, "strong" if strong else "faint")
        f = {"texture": "#glow", "uv": [0, 0, 16, 16], "tintindex": 0}
        els = elements or [{"from": [0, 0, 7.45], "to": [16, 16, 8.55], "faces": {"north": dict(f, uv=[16, 0, 0, 16]), "south": f}}]
        write(os.path.join(ASSETS, "models/item/inlay", name + ".json"), {
            "gui_light": "front", "display": display, "textures": {"particle": texture, "glow": texture},
            "elements": [dict(e, light_emission=light) for e in els]})
        entries.append({"type": "minecraft:condition", "property": "wrought:glows", "strong": strong,
                        "on_true": {"type": "minecraft:model", "model": "wrought:item/inlay/" + name, "tints": [tint("glow", -1)]},
                        "on_false": {"type": "minecraft:empty"}})
    return entries


def overlays(tool, variant, n, display, slots, depth=(7.4, 8.6), floats=None):
    """A strip is let into the blade and shows on both of its faces; a gem or a star is set in one face only (the one the
    icon shows). Floating slots hang in the air and show from both sides.
    The inlay models of one tool's sprite and the item-model entries that show them: a strip, gem or star in each
    head slot, and by the head the constellation of floating slots (an orb where one is filled, a point of light where
    a star has opened one and it is still empty)."""
    big = "32" if n == 32 else ""
    entries = []

    def model(name, stamp, at):
        write(os.path.join(ASSETS, "models/item/inlay", "%s_%s_%s.json" % (tool, variant, name)), {
            "gui_light": "front", "display": display,
            "textures": {"particle": "wrought:item/inlay/%s_main" % stamp, "main": "wrought:item/inlay/%s_main" % stamp, "accent": "wrought:item/inlay/%s_accent" % stamp},
            "elements": stamp_elements(stamp, at, n, depth, both=not stamp.startswith(("gem", "star")))})
        return "wrought:item/inlay/%s_%s_%s" % (tool, variant, name)

    def shown(position, style, ref):
        return {"type": "minecraft:condition", "property": "wrought:inlay", "position": position, "style": style,
                "on_true": {"type": "minecraft:model", "model": ref, "tints": inlay_tint(position)}, "on_false": {"type": "minecraft:empty"}}
    for i, at in enumerate(slots):
        for style in ("strip", "gem", "star"):
            size = len(sprites.STAMPS[style + big])
            centred = (at[0] - (size - 1) // 2 + (0 if n == 32 else 0), at[1] - (size - 1) // 2)
            entries.append(shown(i, style, model("slot%d_%s" % (i, style), style + big, centred if size > 2 else at)))
    for j, at in enumerate((floats or sprites.CONSTELLATION[n])[:2 * len(slots)]):
        for style in ("orb", "open"):
            entries.append(shown(4 + j, style, model("float%d_%s" % (j, style), style + big, at)))
    return entries


def tool_item(tool):
    """A forged tool's models and its item definition: icon art in the inventory, on the ground and in frames; for the
    big weapons 32 pixel art in the hand; inlays over either."""
    tints = [tint("handle", OAK), tint("metal", GREY_METAL), tint("speck", GREY_METAL), tint("grain", GREY_METAL)]
    drawn = tool in sprites.draw.DRAWN
    grip = sprites.draw.tool(tool, 16)[1] if drawn else GRIP
    small = held(grip if drawn else GRIP)
    write(os.path.join(ASSETS, "models/item", "forged_%s.json" % tool), {
        "parent": "minecraft:item/generated", "display": small,
        "textures": {"layer0": "wrought:item/tool/%s_handle" % tool, "layer1": "wrought:item/tool/%s_head" % tool,
                     "layer2": "wrought:item/tool/%s_speck" % tool, "layer3": "wrought:item/tool/%s_grain" % tool}})
    icon = {"type": "minecraft:composite", "models": [{"type": "minecraft:model", "model": "wrought:item/forged_" + tool, "tints": tints}]
            + glowing(tool, "icon", small, "wrought:item/tool/%s_glow" % tool)
            + overlays(tool, "icon", 16, small, sprites.slot_points(tool, 16))}
    if tool not in sprites.draw.BIG32:
        write(os.path.join(ASSETS, "items", "forged_%s.json" % tool), {"model": icon})
        return
    big = held(sprites.draw.tool(tool, 32)[1], 32, 2.0, TWO_HANDED.get(tool, 0))
    pts = sprites.slot_points(tool, 32)
    cx, cy = sum(q[0] for q in pts) / len(pts), sum(q[1] for q in pts) / len(pts)
    # the constellation hangs either side of the head: steps along the weapon (a) and out from it (b)
    around = [(round(cx + (a + b) * 0.707), round(cy + (b - a) * 0.707)) for a, b in
              ((-3, -9), (-3, 9), (4, -10), (4, 10), (10, -8), (10, 8), (-10, -8), (-10, 8))]
    write(os.path.join(ASSETS, "models/item", "forged_%s_held.json" % tool), {
        "parent": "minecraft:item/generated", "display": big,
        "textures": {"layer0": "wrought:item/tool/%s_handle_32" % tool, "layer1": "wrought:item/tool/%s_head_32" % tool,
                     "layer2": "wrought:item/tool/%s_speck_32" % tool, "layer3": "wrought:item/tool/%s_grain_32" % tool}})
    in_hand = {"type": "minecraft:composite", "models": [{"type": "minecraft:model", "model": "wrought:item/forged_%s_held" % tool, "tints": tints}]
               + glowing(tool, "held", big, "wrought:item/tool/%s_glow_32" % tool)
               + overlays(tool, "held", 32, big, pts, floats=around)}
    write(os.path.join(ASSETS, "items", "forged_%s.json" % tool), {"model": {
        "type": "minecraft:select", "property": "minecraft:display_context",
        "cases": [{"when": ["gui", "ground", "fixed", "on_shelf"], "model": icon}], "fallback": in_hand}})


# Weapons that take both hands are held as a crossbow is (ForgeClient gives them that arm pose), arms out in front,
# so their point is tipped back up by this much to sit as a guard rather than straight overhead.
TWO_HANDED = {"oodachi": 25, "ultra_greatsword": 25}


def items(lang):
    for stale in ("models/item/inlay",):
        d = os.path.join(ASSETS, stale)
        if os.path.isdir(d):
            for f in os.listdir(d):
                os.remove(os.path.join(d, f))
    for tool, head in TOOLS.items():
        item_model(head, "minecraft:item/generated", "wrought:item/part/" + tool, "wrought:item/part/%s_speck" % tool, "wrought:item/part/%s_grain" % tool)
        item_def(head, "wrought:item/" + head, [tint("metal", GREY_METAL), tint("speck", GREY_METAL), tint("grain", GREY_METAL)])
        if tool == "greatshield":
            shield(tool)
        else:
            tool_item(tool)
        lang["item.wrought." + head] = cap(head.replace("_", " "))
        lang["item.wrought.forged_" + tool] = "Forged " + tool
    for name, label in (("alloy_ingot", "Alloy ingot"), ("metal_cake", "Metal cake"), ("slag", "Slag")):
        item_model(name, "minecraft:item/generated", "wrought:item/" + name)
        item_def(name, "wrought:item/" + name, [tint("metal", GREY_METAL)])
        lang["item.wrought." + name] = label
    for name, label in (("charcoal_piece", "Charcoal piece"), ("coal_piece", "Coal piece")):
        item_model(name, "minecraft:item/generated", "wrought:item/" + name)
        write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "wrought:item/" + name}})
        lang["item.wrought." + name] = label
    item_model("handle", "minecraft:item/handheld", "wrought:item/handle")
    item_def("handle", "wrought:item/handle", [tint("handle", OAK)])
    lang["item.wrought.handle"] = "Handle"
    item_model("smithing_hammer", "minecraft:item/handheld", "wrought:item/smithing_hammer_handle", "wrought:item/smithing_hammer_head")
    item_def("smithing_hammer", "wrought:item/smithing_hammer", [tint("handle", OAK), tint("metal", GREY_METAL)])
    lang["item.wrought.smithing_hammer"] = "Smithing hammer"


CARRY = [0, 90, 90]
FIRST_CARRY = {"rotation": [0, 180, 5], "translation": [-1, -1, -3], "scale": [0.85, 0.85, 0.85]}
SHIELD_FRONT = "south"   # the face of the model cube that is turned away from the arm when the shield is carried


def shield(tool):
    """The greatshield: its flat icon in the inventory and on the ground; in the hand a plate with thickness, a boss and
    a grip, carried at the side and brought up across the body while it blocks. Inlays sit on its face, and the
    constellation over its top edge."""
    span, top = sprites.SHIELD_SPAN, 21          # the plate's top edge in model units; it hangs 26 down from there
    north = SHIELD_FRONT == "north"
    zf, zb = (7.0, 8.0) if north else (9.0, 8.0)   # front and back face of the plate
    back = "south" if north else "north"
    px = lambda v: round(v / 2, 3)               # a pixel of the 32 pixel texture as a uv
    rim = [0, px(5), px(1), px(6)]

    def mirrored(side):                          # a north face shows its texture with x reversed
        return side == "north"
    els, lit = [], []
    y = 0
    while y < len(span):
        y2 = y
        while y2 < len(span) and span[y2] == span[y]:
            y2 += 1
        x0, x1 = span[y]
        fx0, fx1 = (16 - x1, 16 - x0) if mirrored(SHIELD_FRONT) else (x0, x1)      # model x of the plate's columns
        faces = {SHIELD_FRONT: {"texture": "#plate", "uv": [px(x0), px(y), px(x1), px(y2)], "tintindex": 1},
                 back: {"texture": "#plate", "uv": [px(32 - x1), px(y), px(32 - x0), px(y2)], "tintindex": 1}}
        for side in ("east", "west", "up", "down"):
            faces[side] = {"texture": "#plate", "uv": rim, "tintindex": 1}
        els.append({"from": [fx0, top - y2, min(zf, zb)], "to": [fx1, top - y, max(zf, zb)], "faces": faces})
        zl = zf + (-0.03 if north else 0.03)                # the lit layer of a glowing shield, over those
        lit.append({"from": [fx0, top - y2, min(zl, zb)], "to": [fx1, top - y, max(zl, zb)],
                    "faces": {SHIELD_FRONT: {"texture": "#glow", "uv": [px(x0), px(y), px(x1), px(y2)], "tintindex": 0}}})
        for i, layer in enumerate(("speck", "grain")):      # finish and grain, a hair proud of the face
            z = zf + (-0.02 if north else 0.02)
            els.append({"from": [fx0, top - y2, min(z, zb)], "to": [fx1, top - y, max(z, zb)],
                        "faces": {SHIELD_FRONT: {"texture": "#" + layer, "uv": [px(x0), px(y), px(x1), px(y2)], "tintindex": 2 + i}}})
        y = y2
    bx0, by0, bx1, by1 = sprites.SHIELD_BOSS
    out = -1 if north else 1
    boss = {"texture": "#plate", "uv": [0, px(27), px(4), px(31)], "tintindex": 1}
    side = {"texture": "#plate", "uv": [px(3), px(28), px(4), px(30)], "tintindex": 1}
    els.append({"from": [bx0, top - by1, min(zf, zf + out)], "to": [bx1, top - by0, max(zf, zf + out)],
                "faces": {SHIELD_FRONT: boss, "east": side, "west": side, "up": side, "down": side}})
    wood = {"texture": "#plate", "uv": [px(8), px(27), px(16), px(30)], "tintindex": 0}
    end = {"texture": "#plate", "uv": [px(8), px(27), px(9), px(30)], "tintindex": 0}
    g0, g1 = (zb + 1.5, zb + 3) if north else (zb - 3, zb - 1.5)
    p0, p1 = (zb, zb + 1.5) if north else (zb - 1.5, zb)
    els.append({"from": [4, top - 12.5, g0], "to": [12, top - 9.5, g1], "faces": {f: wood for f in ("north", "south", "up", "down")} | {"east": end, "west": end}})
    for x in (4, 10.5):
        els.append({"from": [x, top - 12, p0], "to": [x + 1.5, top - 10, p1], "faces": {f: end for f in ("east", "west", "up", "down")}})
    # Carried: upright at the side of the arm, face outward, the hand on the grip (the same point of the hand a vanilla
    # tool's handle sits in). The left hand is left out so the game mirrors the right.
    hand = [c + d / 16 for c, d in zip(_rot(-90, 55, (0.85 * ((GRIP[0] + 0.5) / 16 - 0.5), 0.85 * (0.5 - (GRIP[1] + 0.5) / 16), 0)), (0, 4.0, 0.5))]
    grip = ((8 - 8) / 16, (top - 11 - 8) / 16, ((g0 + g1) / 2 - 8) / 16)

    def on_grip(rot, scale, off=(0, 0, 0)):
        x, y, z = (scale * c for c in grip)
        rx, ry, rz = (math.radians(r) for r in rot)
        x, y = math.cos(rz) * x - math.sin(rz) * y, math.sin(rz) * x + math.cos(rz) * y
        x, z = math.cos(ry) * x + math.sin(ry) * z, -math.sin(ry) * x + math.cos(ry) * z
        y, z = math.cos(rx) * y - math.sin(rx) * z, math.sin(rx) * y + math.cos(rx) * z
        return {"rotation": rot, "translation": [round(16 * (h - c) + o, 2) + 0.0 for h, c, o in zip(hand, (x, y, z), off)], "scale": [scale] * 3}
    carried = {"thirdperson_righthand": on_grip(CARRY, 1), "firstperson_righthand": FIRST_CARRY}
    # Raised across the body, face to the front, as vanilla's shield is. Vanilla's own numbers can't be copied: its
    # shield is modelled from the cube's corner and this plate sits in the cube's middle, so these are its rotations
    # with the translation worked out to put the plate's centre where vanilla's is, a little further out so the bigger
    # plate clears the arm. The left hand is left out so the game mirrors the right.
    blocking = {
        "thirdperson_righthand": on_grip([45, 155, 0], 1),
        # First person: the game turns anything that blocks and isn't vanilla's ShieldItem as a sword held across
        # (FirstPersonHandsAndItemsRenderer, case BLOCK: translate(-0.1414, 0.08, 0.1414), rotate X -102.25,
        # Y 13.365, Z 78.05) before this transform. These numbers are the wanted pose, rotation [0, 180, -5] and
        # translation [-4.2, -0.8, -2.9], with that turn undone.
        "firstperson_righthand": {"rotation": [-50.49, 71.07, 123.38], "translation": [5.02, 2.77, -1.36], "scale": [0.85, 0.85, 0.85]}}
    tints = [tint("handle", OAK), tint("metal", GREY_METAL), tint("speck", GREY_METAL), tint("grain", GREY_METAL)]
    proud = (zf - 0.04, zf + 0.5) if north else (zf - 0.5, zf + 0.04)
    place = lambda pts: [((16 - q[0] - 3 if mirrored(SHIELD_FRONT) else q[0]), q[1] - (top - 16)) for q in pts]

    def state(variant, display):
        write(os.path.join(ASSETS, "models/item", "forged_%s_%s.json" % (tool, variant)), {
            "gui_light": "front", "display": display, "textures": {"particle": "wrought:item/tool/greatshield_model", "plate": "wrought:item/tool/greatshield_model",
                                                    "speck": "wrought:item/tool/greatshield_model_speck", "grain": "wrought:item/tool/greatshield_model_grain"},
            "elements": els})
        return {"type": "minecraft:composite", "models": [{"type": "minecraft:model", "model": "wrought:item/forged_%s_%s" % (tool, variant), "tints": tints}]
                + glowing(tool, variant, display, "wrought:item/tool/greatshield_model_glow", lit)
                + overlays(tool, variant, 16, display, place(sprites.SHIELD_SLOTS), proud, place(sprites.SHIELD_FLOATS))}
    write(os.path.join(ASSETS, "models/item", "forged_%s.json" % tool), {
        "parent": "minecraft:item/generated", "display": FLAT,
        "textures": {"layer0": "wrought:item/tool/%s_handle" % tool, "layer1": "wrought:item/tool/%s_head" % tool,
                     "layer2": "wrought:item/tool/%s_speck" % tool, "layer3": "wrought:item/tool/%s_grain" % tool}})
    icon = {"type": "minecraft:composite", "models": [{"type": "minecraft:model", "model": "wrought:item/forged_" + tool,
                                                       "tints": tints}]
            + glowing(tool, "icon", FLAT, "wrought:item/tool/%s_glow" % tool)
            + overlays(tool, "icon", 16, FLAT, sprites.slot_points(tool, 16), floats=[(0, 0), (14, 0), (0, 13), (14, 13), (0, 4), (14, 4), (0, 8), (14, 8)])}
    write(os.path.join(ASSETS, "items", "forged_%s.json" % tool), {"model": {
        "type": "minecraft:select", "property": "minecraft:display_context",
        "cases": [{"when": ["gui", "ground", "fixed", "on_shelf"], "model": icon}],
        "fallback": {"type": "minecraft:condition", "property": "minecraft:using_item",
                     "on_false": state("carried", carried), "on_true": state("blocking", blocking)}}})


def face(tex, tintindex=None, cull=None, uv=None):
    f = {"texture": tex}
    if tintindex is not None:
        f["tintindex"] = tintindex
    if cull:
        f["cullface"] = cull
    if uv:
        f["uv"] = uv
    return f


def box(frm, to, tex, faces="nesw ud", tintindex=None, cull_bottom=False):
    names = {"n": "north", "e": "east", "s": "south", "w": "west", "u": "up", "d": "down"}
    fs = {}
    for c in faces.replace(" ", ""):
        fs[names[c]] = face(tex if isinstance(tex, str) else tex[names[c]], tintindex,
                            "down" if c == "d" and cull_bottom and frm[1] == 0 else None)
    return {"from": frm, "to": to, "faces": fs}


def crucible():
    """A fired-clay crucible: 12 wide, 12 tall, walls 2 thick, a spout on the north wall; its pool tinted by the block entity."""
    tex = {"particle": "minecraft:block/terracotta", "wall": "minecraft:block/terracotta", "inside": "minecraft:block/brown_terracotta"}
    els = [
        box([2, 0, 2], [14, 2, 14], "#wall", cull_bottom=True),
        box([2, 2, 2], [14, 12, 4], {"north": "#wall", "south": "#inside", "east": "#wall", "west": "#wall", "up": "#wall", "down": "#wall"}),
        box([2, 2, 12], [14, 12, 14], {"north": "#inside", "south": "#wall", "east": "#wall", "west": "#wall", "up": "#wall", "down": "#wall"}),
        box([2, 2, 4], [4, 12, 12], {"north": "#wall", "south": "#wall", "east": "#inside", "west": "#wall", "up": "#wall", "down": "#wall"}),
        box([12, 2, 4], [14, 12, 12], {"north": "#wall", "south": "#wall", "east": "#wall", "west": "#inside", "up": "#wall", "down": "#wall"}),
        box([7, 10, 0], [9, 12, 2], "#wall", "nesw ud"),  # spout
        {"from": [4, 2.01, 4], "to": [12, 2.01, 12], "faces": {"up": face("#inside")}},
    ]
    write(os.path.join(ASSETS, "models/block/crucible.json"), {"parent": "minecraft:block/block", "ambientocclusion": False,
                                                               "textures": tex, "elements": els})
    for content, texture in (("molten", "wrought:block/molten"), ("solid", "wrought:block/solid_metal")):
        for fill in range(1, 10):
            top = 2 + fill * 10 / 9
            write(os.path.join(ASSETS, "models/block/crucible_%s_%d.json" % (content, fill)), {
                "textures": {"particle": texture, "pool": texture},
                "elements": [{"from": [4, 2, 4], "to": [12, round(top, 3), 12], "faces": {"up": face("#pool", 0)}}]})
    parts = [{"when": {"facing": f}, "apply": {"model": "wrought:block/crucible", "y": y}}
             for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))]
    for content in ("molten", "solid"):
        for fill in range(1, 10):
            fills = "0|1" if fill == 1 else str(fill)
            parts.append({"when": {"content": content, "fill": fills}, "apply": {"model": "wrought:block/crucible_%s_%d" % (content, fill)}})
    write(os.path.join(ASSETS, "blockstates/crucible.json"), {"multipart": parts})
    write(os.path.join(ASSETS, "items/crucible.json"), {"model": {"type": "minecraft:model", "model": "wrought:block/crucible"}})


def small_crucible(lang):
    """The small crucible: 8 wide, 8 tall, walls 1 thick, holding three ingots, with lines inside at one and two."""
    tex = {"particle": "minecraft:block/terracotta", "wall": "minecraft:block/terracotta", "inside": "minecraft:block/brown_terracotta",
           "line": "minecraft:block/black_terracotta"}
    els = [
        box([4, 0, 4], [12, 1, 12], "#wall", cull_bottom=True),
        box([4, 1, 4], [12, 8, 5], {"north": "#wall", "south": "#inside", "east": "#wall", "west": "#wall", "up": "#wall", "down": "#wall"}),
        box([4, 1, 11], [12, 8, 12], {"north": "#inside", "south": "#wall", "east": "#wall", "west": "#wall", "up": "#wall", "down": "#wall"}),
        box([4, 1, 5], [5, 8, 11], {"north": "#wall", "south": "#wall", "east": "#inside", "west": "#wall", "up": "#wall", "down": "#wall"}),
        box([11, 1, 5], [12, 8, 11], {"north": "#wall", "south": "#wall", "east": "#wall", "west": "#inside", "up": "#wall", "down": "#wall"}),
        box([7, 7, 3], [9, 8, 4], "#wall", "nesw ud"),  # spout
        {"from": [5, 1.01, 5], "to": [11, 1.01, 11], "faces": {"up": face("#inside")}},
    ]
    for y in (3, 5):  # the one-ingot and two-ingot lines; three ingots fill it
        els.append({"from": [5, y, 10.99], "to": [11, y + 0.4, 10.99], "faces": {"north": face("#line")}})
        els.append({"from": [5, y, 5.01], "to": [11, y + 0.4, 5.01], "faces": {"south": face("#line")}})
    write(os.path.join(ASSETS, "models/block/small_crucible.json"), {"parent": "minecraft:block/block", "ambientocclusion": False,
                                                                     "textures": tex, "elements": els})
    parts = [{"when": {"facing": f}, "apply": {"model": "wrought:block/small_crucible", "y": y}} for f, y in FACINGS]
    for content, texture in (("molten", "wrought:block/molten"), ("solid", "wrought:block/solid_metal")):
        for fill in (1, 2, 3):
            write(os.path.join(ASSETS, "models/block/small_crucible_%s_%d.json" % (content, fill)), {
                "textures": {"particle": texture, "pool": texture},
                "elements": [{"from": [5, 1, 5], "to": [11, 1 + 2 * fill, 11], "faces": {"up": face("#pool", 0)}}]})
            parts.append({"when": {"content": content, "fill": "0|1" if fill == 1 else str(fill)},
                          "apply": {"model": "wrought:block/small_crucible_%s_%d" % (content, fill)}})
    write(os.path.join(ASSETS, "blockstates/small_crucible.json"), {"multipart": parts})
    block_item("small_crucible")
    lang["block.wrought.small_crucible"] = "Small crucible"


def moulds(lang):
    """A 6-high sandstone block with the cavity drawn on top; the casting is a tinted overlay of the same silhouette."""
    for m in MOULDS:
        name = m + "_mould"
        write(os.path.join(ASSETS, "models/block", name + ".json"), {
            "parent": "minecraft:block/block",
            "textures": {"particle": "minecraft:block/sandstone_top", "top": "minecraft:block/sandstone_top",
                         "side": "minecraft:block/sandstone", "bottom": "minecraft:block/sandstone_bottom",
                         "cavity": "wrought:block/mould/%s_cavity" % m},
            "elements": [
                {"from": [0, 0, 0], "to": [16, 6, 16], "faces": {
                    "north": face("#side", cull="north", uv=[0, 10, 16, 16]), "east": face("#side", cull="east", uv=[0, 10, 16, 16]),
                    "south": face("#side", cull="south", uv=[0, 10, 16, 16]), "west": face("#side", cull="west", uv=[0, 10, 16, 16]),
                    "up": face("#top"), "down": face("#bottom", cull="down")}},
                {"from": [0, 6.01, 0], "to": [16, 6.01, 16], "faces": {"up": face("#cavity")}}]})
        write(os.path.join(ASSETS, "models/block", name + "_fill.json"), {
            "textures": {"particle": "wrought:block/mould/%s_fill" % m, "fill": "wrought:block/mould/%s_fill" % m},
            "elements": [{"from": [0, 6.02, 0], "to": [16, 6.02, 16], "faces": {"up": face("#fill", 0)}}]})
        parts = []
        for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            parts.append({"when": {"facing": f}, "apply": {"model": "wrought:block/" + name, "y": y}})
            parts.append({"when": {"facing": f, "content": "molten|set"}, "apply": {"model": "wrought:block/%s_fill" % name, "y": y}})
        write(os.path.join(ASSETS, "blockstates", name + ".json"), {"multipart": parts})
        write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "wrought:block/" + name}})
        lang["block.wrought." + name] = mould_label(m)
    lang["block.wrought.crucible"] = "Crucible"


FACINGS = (("north", 0), ("east", 90), ("south", 180), ("west", 270))


def block_item(name):
    write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "wrought:block/" + name}})


def forge(lang):
    """Hearth (a brick firebox: mouth on its front, coal bed on top), bellows (boards, leather, nozzle) and the shelf."""
    bricks = "minecraft:block/bricks"
    for lit in (False, True):
        suffix = "_lit" if lit else ""
        cube = {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
            "north": face("#bricks", cull="north"), "east": face("#bricks", cull="east"), "south": face("#bricks", cull="south"),
            "west": face("#bricks", cull="west"), "up": face("#bricks", cull="up"), "down": face("#bricks", cull="down")}}
        mouth = {"from": [0, 0, -0.01], "to": [16, 16, -0.01], "faces": {"north": face("#mouth")}}
        bed = {"from": [0, 16.01, 0], "to": [16, 16.01, 16], "faces": {"up": face("#bed")}}
        if lit:
            mouth["light_emission"] = 15
            bed["light_emission"] = 15
        write(os.path.join(ASSETS, "models/block/hearth%s.json" % suffix), {
            "parent": "minecraft:block/block",
            "textures": {"particle": bricks, "bricks": bricks, "mouth": "wrought:block/hearth_mouth" + suffix, "bed": "wrought:block/hearth_bed" + suffix},
            "elements": [cube, mouth, bed]})
    write(os.path.join(ASSETS, "blockstates/hearth.json"), {"variants": {
        "facing=%s,lit=%s" % (f, str(lit).lower()): {"model": "wrought:block/hearth" + ("_lit" if lit else ""), "y": y}
        for f, y in FACINGS for lit in (False, True)}})
    block_item("hearth")
    lang["block.wrought.hearth"] = "Forge hearth"

    # A smith's bellows: two boards that narrow to an iron nozzle, pleated leather between them, a grip on the top board
    # at the wide end. Pressed, the pleats close up and the top board comes down.
    wood, leather, iron = "minecraft:block/spruce_planks", "minecraft:block/brown_terracotta", "minecraft:block/anvil"
    for pressed in (False, True):
        pleats = 2 if pressed else 4
        top = 2 + 2 * pleats

        def board(y):
            return [box([1, y, 6], [15, y + 2, 16], "#wood"), box([4, y, 2], [12, y + 2, 6], "#wood")]
        els = board(0) + board(top)
        for i in range(pleats):
            inset = 1 if i % 2 == 0 else 2          # each fold steps in and out
            els.append(box([1 + inset, 2 + 2 * i, 6], [15 - inset, 4 + 2 * i, 16 - inset], "#leather", "nesw"))
            els.append(box([4 + inset, 2 + 2 * i, 2 + inset], [12 - inset, 4 + 2 * i, 6], "#leather", "new"))
        els.append(box([6.5, 0, 0], [9.5, 2, 2], "#iron", "new ud"))                      # the nozzle
        els.append(box([6, top + 2, 13], [7, top + 4, 15], "#iron", "nesw u"))            # the grip's two posts
        els.append(box([9, top + 2, 13], [10, top + 4, 15], "#iron", "nesw u"))
        els.append(box([5, top + 4, 13], [11, top + 5, 15], "#wood"))                     # and its bar
        write(os.path.join(ASSETS, "models/block/bellows%s.json" % ("_pressed" if pressed else "")), {
            "parent": "minecraft:block/block",
            "textures": {"particle": wood, "wood": wood, "leather": leather, "iron": iron},
            "elements": els})
    write(os.path.join(ASSETS, "blockstates/bellows.json"), {"variants": {
        "facing=%s,pressed=%s" % (f, str(p).lower()): {"model": "wrought:block/bellows" + ("_pressed" if p else ""), "y": y}
        for f, y in FACINGS for p in (False, True)}})
    block_item("bellows")
    lang["block.wrought.bellows"] = "Bellows"

    side = [0, 8, 16, 16]
    write(os.path.join(ASSETS, "models/block/forge_shelf.json"), {
        "parent": "minecraft:block/block",
        "textures": {"particle": bricks, "bricks": bricks, "top": "minecraft:block/smooth_stone"},
        "elements": [{"from": [0, 0, 0], "to": [16, 8, 16], "faces": {
            "north": face("#bricks", cull="north", uv=side), "east": face("#bricks", cull="east", uv=side),
            "south": face("#bricks", cull="south", uv=side), "west": face("#bricks", cull="west", uv=side),
            "up": face("#top"), "down": face("#bricks", cull="down")}}]})
    write(os.path.join(ASSETS, "blockstates/forge_shelf.json"), {"variants": {
        "facing=%s" % f: {"model": "wrought:block/forge_shelf", "y": y} for f, y in FACINGS}})
    block_item("forge_shelf")
    lang["block.wrought.forge_shelf"] = "Forge shelf"


# Whether SmelterShaftBlock has its surface and level properties yet (the blockstate may only name properties the block has).
SHAFT_SURFACE = True


def smelter(lang):
    """Fire bricks, and the smelter's base: a fire-brick cube with the taps on its front and a tuyere in each side."""
    fb = "wrought:block/fire_bricks"
    write(os.path.join(ASSETS, "models/block/fire_bricks.json"), {"parent": "minecraft:block/cube_all", "textures": {"all": fb}})
    write(os.path.join(ASSETS, "blockstates/fire_bricks.json"), {"variants": {"": {"model": "wrought:block/fire_bricks"}}})
    block_item("fire_bricks")
    # a quarter of the hollow shaft: walls on its north and east sides (the blockstate turns it), brick inside and out.
    # Down the bore lies whatever the top of the contents is: the fire bed, unmelted charge, the pool (tinted as the
    # alloy, glowing with its heat) or the slag floating on it, at the height it has reached in this block.
    walls = [{"from": [0, 0, 0], "to": [16, 16, 4], "faces": {d: {"texture": "#all"} for d in ("north", "south", "east", "west", "up", "down")}},
             {"from": [12, 0, 4], "to": [16, 16, 16], "faces": {d: {"texture": "#all"} for d in ("south", "east", "west", "up", "down")}}]
    lying = {"fire": ("wrought:block/shaft_fire", 15, None), "charge": ("wrought:block/shaft_charge", 0, None),
             "metal": ("wrought:block/molten", 6, 0), "slag": ("wrought:block/shaft_slag", 0, None)}
    shaft_states = {"surface=none": "wrought:block/smelter_shaft"}
    write(os.path.join(ASSETS, "models/block/smelter_shaft.json"), {
        "render_type": "minecraft:cutout", "textures": {"particle": fb, "all": fb}, "elements": walls})
    for surface, (tex, glow, tintindex) in lying.items():
        for level in ((1,) if surface == "fire" else (1, 2, 3, 4)):
            h = 0.5 if surface == "fire" else min(4 * level, 15.5)
            top = {"from": [0, h, 4], "to": [12, h, 16], "faces": {"up": face("#lying", tintindex)}}
            if glow:
                top["light_emission"] = glow
            name = "smelter_shaft_%s_%d" % (surface, level)
            write(os.path.join(ASSETS, "models/block/%s.json" % name), {
                "render_type": "minecraft:cutout", "textures": {"particle": fb, "all": fb, "lying": tex}, "elements": walls + [top]})
            shaft_states["surface=%s" % surface if surface == "fire" else "surface=%s,level=%d" % (surface, level)] = "wrought:block/" + name
    if SHAFT_SURFACE:
        variants = {"facing=%s,%s" % (f, key): {"model": model, "y": y} for f, y in FACINGS for key, model in shaft_states.items()}
    else:
        variants = {"facing=%s" % f: {"model": "wrought:block/smelter_shaft", "y": y} for f, y in FACINGS}
    write(os.path.join(ASSETS, "blockstates/smelter_shaft.json"), {"variants": variants})
    lang["block.wrought.smelter_shaft"] = "Smelter shaft"
    lang["block.wrought.fire_bricks"] = "Fire bricks"
    def suffix(lit, slag, opened):
        return ("_lit" if lit else "") + ("_slag" if slag else "") + ("_open" if opened else "")
    states = [(lit, slag, opened) for lit in (False, True) for slag in (False, True) for opened in (False, True)]
    for lit, slag, opened in states:
        cube = {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {d: face("#bricks", cull=d) for d in ("north", "east", "south", "west", "up", "down")}}
        taps = {"from": [0, 0, -0.01], "to": [16, 16, -0.01], "faces": {"north": face("#taps")}}
        east = {"from": [16.01, 0, 0], "to": [16.01, 16, 16], "faces": {"east": face("#tuyere")}}
        west = {"from": [-0.01, 0, 0], "to": [-0.01, 16, 16], "faces": {"west": face("#tuyere")}}
        if lit:
            for e in (taps, east, west):
                e["light_emission"] = 15
        write(os.path.join(ASSETS, "models/block/smelter%s.json" % suffix(lit, slag, opened)), {
            "parent": "minecraft:block/block",
            "textures": {"particle": fb, "bricks": fb, "taps": "wrought:block/smelter_taps" + suffix(lit, slag, opened),
                         "tuyere": "wrought:block/smelter_tuyere" + ("_lit" if lit else "")},
            "elements": [cube, taps, east, west]})
    write(os.path.join(ASSETS, "blockstates/smelter.json"), {"variants": {
        "facing=%s,lit=%s,open=%s,slag=%s" % (f, str(lit).lower(), str(opened).lower(), str(slag).lower()):
            {"model": "wrought:block/smelter" + suffix(lit, slag, opened), "y": y}
        for f, y in FACINGS for lit, slag, opened in states}})
    block_item("smelter")
    lang["block.wrought.smelter"] = "Smelter"
    for name, label in (("fire_brick", "Fire brick"), ("unfired_fire_brick", "Unfired fire brick")):
        item_model(name, "minecraft:item/generated", "wrought:item/" + name)
        write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "wrought:item/" + name}})
        lang["item.wrought." + name] = label


# The dye colours, as vanilla tints them.
DYES = {"white": 0xF9FFFE, "orange": 0xF9801D, "magenta": 0xC74EBD, "light_blue": 0x3AB3DA, "yellow": 0xFED83D, "lime": 0x80C71F,
        "pink": 0xF38BAA, "gray": 0x474F52, "light_gray": 0x9D9D97, "cyan": 0x169C9C, "purple": 0x8932B8, "blue": 0x3C44AA,
        "brown": 0x835432, "green": 0x5E7C16, "red": 0xB02E26, "black": 0x1D1D21}


# The Pleiades: each star's colour (from the ideas sheet) and what a nether star is worked with. Merope has no recipe.
STARS = {"maia": (0xBFE6FF, ["minecraft:feather", "minecraft:sugar"]), "electra": (0xFFF23A, "minecraft:lightning_rod"),
         "sterope": (0xFF4A1C, ["minecraft:gunpowder", "minecraft:tnt"]), "alcyone": (0xFFC7D9, "minecraft:ghast_tear"),
         "celaeno": (0xD9D4CC, "minecraft:creaking_heart"), "taygeta": (0x7BD88F, "minecraft:rabbit_foot"), "merope": (0xE6E6F0, None),
         "atlas": (0x3A1E5C, "minecraft:obsidian"), "pleione": (0x2A8BDB, "minecraft:heart_of_the_sea")}


def setting_bench(lang):
    """The setting bench (a jeweller's bench: a copper plate with a felt pad and a row of sockets, over planks with a drawer) and the punch."""
    write(os.path.join(ASSETS, "models/block/setting_bench.json"), {
        "parent": "minecraft:block/cube", "textures": {
            "particle": "minecraft:block/spruce_planks", "up": "wrought:block/setting_bench_top", "down": "minecraft:block/spruce_planks",
            "north": "wrought:block/setting_bench_front", "south": "wrought:block/setting_bench_front",
            "east": "wrought:block/setting_bench_side", "west": "wrought:block/setting_bench_side"}})
    write(os.path.join(ASSETS, "blockstates/setting_bench.json"), {"variants": {"": {"model": "wrought:block/setting_bench"}}})
    block_item("setting_bench")
    lang["block.wrought.setting_bench"] = "Setting bench"
    lang["container.wrought.setting_bench"] = "Setting bench"
    lang["container.wrought.smelter"] = "Smelter"
    item_model("inlay_punch", "minecraft:item/handheld", "wrought:item/inlay_punch")
    write(os.path.join(ASSETS, "items", "inlay_punch.json"), {"model": {"type": "minecraft:model", "model": "wrought:item/inlay_punch"}})
    lang["item.wrought.inlay_punch"] = "Inlay punch"
    for name, label in (("cementation_pot", "Cementation pot"), ("packed_cementation_pot", "Packed cementation pot"), ("spent_cement", "Spent cement"),
                        ("touchstone", "Touchstone"), ("tallow", "Tallow"), ("dense_egg", "Dense egg"), ("denser_egg", "Denser egg"), ("densest_egg", "Densest egg"), ("impossible_egg", "Impossibly dense egg"), ("phosphophyllite", "Phosphophyllite"), ("antarcticite", "Antarcticite"), ("muted_shrieker", "Muted shrieker"), ("feather_charm", "Feather charm"), ("fertilizer_charm", "Fertilizer charm"), ("bedrock_charm", "Bedrock charm"),
                        ("gunpowder_injector", "Gunpowder injector")):
        item_model(name, "minecraft:item/generated", "wrought:item/" + name)
        write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "wrought:item/" + name}})
        lang["item.wrought." + name] = label
    item_model("return_to_nothing", "minecraft:item/handheld", "wrought:item/return_to_nothing")
    write(os.path.join(ASSETS, "items", "return_to_nothing.json"), {"model": {"type": "minecraft:model", "model": "wrought:item/return_to_nothing"}})
    lang["item.wrought.return_to_nothing"] = "Return to Nothing"
    item_model("star", "minecraft:item/generated", "minecraft:item/nether_star")
    for star, (rgb, _) in STARS.items():
        write(os.path.join(ASSETS, "items", star + "_star.json"), {"model": {
            "type": "minecraft:model", "model": "wrought:item/star", "tints": [{"type": "minecraft:constant", "value": rgb - (1 << 24)}]}})
        lang["item.wrought.%s_star" % star] = cap(star)
    lang["block.wrought.tallow_cauldron"] = "Cauldron of tallow"
    lang["block.wrought.antarcticite_crystal"] = "Antarcticite crystals"
    write(os.path.join(ASSETS, "models/block/antarcticite_crystal.json"), {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout",
                                                                         "textures": {"cross": "wrought:block/antarcticite_crystal"}})
    write(os.path.join(ASSETS, "blockstates/antarcticite_crystal.json"), {"variants": {"": {"model": "wrought:block/antarcticite_crystal"}}})
    write(os.path.join(DATA, "loot_table/blocks/antarcticite_crystal.json"), {"type": "minecraft:block", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "wrought:antarcticite"}]}]})
    lang["key.wrought.tool_ability"] = "Tool ability"
    lang["key.category.wrought.wrought"] = "Wrought"
    item_model("glow_gem", "minecraft:item/generated", "wrought:item/glow_gem")
    for colour, rgb in DYES.items():
        write(os.path.join(ASSETS, "items", colour + "_glow_gem.json"), {"model": {
            "type": "minecraft:model", "model": "wrought:item/glow_gem", "tints": [{"type": "minecraft:constant", "value": rgb - (1 << 24)}]}})
        lang["item.wrought.%s_glow_gem" % colour] = cap(colour.replace("_", " ")) + " glow gem"


def recipes():
    r = os.path.join(DATA, "recipe")
    write(os.path.join(r, "crucible.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                             "key": {"#": "minecraft:brick"}, "pattern": ["# #", "# #", "###"],
                                             "result": {"id": "wrought:crucible"}})
    write(os.path.join(r, "small_crucible.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                   "key": {"#": "minecraft:brick"}, "pattern": ["# #", " # "],
                                                   "result": {"id": "wrought:small_crucible"}})
    for m in MOULDS:
        for stone in ("sandstone", "red_sandstone"):
            write(os.path.join(r, "%s_mould_from_%s.json" % (m, stone)), {
                "type": "minecraft:stonecutting", "ingredient": "minecraft:" + stone, "result": {"id": "wrought:%s_mould" % m}})
    for wood in WOODS:
        write(os.path.join(r, "handle_%s.json" % wood), {
            "type": "minecraft:crafting_shapeless", "category": "misc", "group": "wrought_handle",
            "ingredients": ["minecraft:%s_planks" % wood, "minecraft:stick"],
            "result": {"id": "wrought:handle", "count": 2,
                       "components": {"wrought:handle": wood, "minecraft:item_name": cap(wood.replace("_", " ")) + " handle"}}})
    write(os.path.join(r, "smithing_hammer.json"), {
        "type": "minecraft:crafting_shaped", "category": "equipment",
        "key": {"I": ["minecraft:copper_ingot", "minecraft:iron_ingot"], "S": "minecraft:stick"},
        "pattern": ["II", "IS", " S"], "result": {"id": "wrought:smithing_hammer"}})
    write(os.path.join(r, "hearth.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                           "key": {"#": "minecraft:brick", "C": ["minecraft:campfire", "minecraft:soul_campfire"]}, "pattern": ["###", "#C#", "###"],
                                           "result": {"id": "wrought:hearth"}})
    write(os.path.join(r, "bellows.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                            "key": {"P": "#minecraft:planks", "L": "minecraft:leather", "N": ["minecraft:copper_ingot", "minecraft:iron_nugget"]},
                                            "pattern": ["PPP", "LLN", "PPP"], "result": {"id": "wrought:bellows"}})
    write(os.path.join(r, "forge_shelf.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                "key": {"#": "minecraft:brick"}, "pattern": ["###", "###"], "result": {"id": "wrought:forge_shelf"}})
    write(os.path.join(r, "unfired_fire_brick.json"), {"type": "minecraft:crafting_shapeless", "category": "misc",
                                                       "ingredients": ["minecraft:clay_ball", ["minecraft:sand", "minecraft:red_sand"]],
                                                       "result": {"id": "wrought:unfired_fire_brick", "count": 2}})
    write(os.path.join(r, "fire_brick.json"), {"type": "minecraft:smelting", "category": "misc", "cookingtime": 200, "experience": 0.1,
                                               "ingredient": "wrought:unfired_fire_brick", "result": {"id": "wrought:fire_brick"}})
    write(os.path.join(r, "fire_bricks.json"), {"type": "minecraft:crafting_shaped", "category": "building",
                                                "key": {"#": "wrought:fire_brick"}, "pattern": ["##", "##"], "result": {"id": "wrought:fire_bricks"}})
    write(os.path.join(r, "smelter.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                            "key": {"#": "wrought:fire_brick", "C": "minecraft:clay_ball"}, "pattern": ["# #", "#C#", "###"],
                                            "result": {"id": "wrought:smelter"}})
    write(os.path.join(r, "setting_bench.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                  "key": {"C": "minecraft:copper_ingot", "P": "#minecraft:planks"}, "pattern": ["CC", "PP", "PP"],
                                                  "result": {"id": "wrought:setting_bench"}})
    write(os.path.join(r, "inlay_punch.json"), {"type": "minecraft:crafting_shaped", "category": "equipment",
                                                "key": {"I": "minecraft:iron_ingot", "S": "minecraft:stick"}, "pattern": ["I", "S"],
                                                "result": {"id": "wrought:inlay_punch"}})
    write(os.path.join(r, "muted_shrieker.json"), {"type": "minecraft:crafting_shapeless", "category": "misc",
                                                   "ingredients": ["minecraft:sculk_shrieker", "minecraft:clay_ball"],
                                                   "result": {"id": "wrought:muted_shrieker"}})
    write(os.path.join(r, "feather_charm.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                  "key": {"F": "minecraft:feather", "S": "minecraft:string", "M": "minecraft:phantom_membrane"},
                                                  "pattern": ["FSF", "FMF", " S "], "result": {"id": "wrought:feather_charm"}})
    write(os.path.join(r, "fertilizer_charm.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                     "key": {"P": "#minecraft:planks", "B": "minecraft:bone_meal"},
                                                     "pattern": [" P ", "PBP", " P "], "result": {"id": "wrought:fertilizer_charm"}})
    # the bedrock charm's M is a mithril ingot: Bedrock.refuses turns the craft down for any other metal
    write(os.path.join(r, "bedrock_charm.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                  "key": {"N": "minecraft:netherite_ingot", "P": "minecraft:piston", "M": "wrought:alloy_ingot"},
                                                  "pattern": ["NPN", "NMN"], "result": {"id": "wrought:bedrock_charm"}})
    write(os.path.join(r, "gunpowder_injector.json"), {"type": "minecraft:crafting_shaped", "category": "equipment",
                                                       "key": {"F": "minecraft:flint", "I": "minecraft:iron_ingot"},
                                                       "pattern": ["F", "I", "I"], "result": {"id": "wrought:gunpowder_injector"}})
    write(os.path.join(r, "cementation_pot.json"), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                    "key": {"T": "minecraft:terracotta"}, "pattern": ["T T", "TTT"],
                                                    "result": {"id": "wrought:cementation_pot"}})
    write(os.path.join(r, "tallow.json"), {"type": "minecraft:crafting_shapeless", "category": "misc",
                                           "ingredients": [["minecraft:porkchop", "minecraft:beef", "minecraft:mutton"]], "result": {"id": "wrought:tallow"}})
    write(os.path.join(r, "finish.json"), {"type": "wrought:finish"})
    write(os.path.join(ASSETS, "models/block/tallow_cauldron.json"), {"parent": "minecraft:block/template_cauldron_full", "textures": {
        "content": "wrought:block/tallow", "inside": "minecraft:block/cauldron_inner", "particle": "minecraft:block/cauldron_side",
        "top": "minecraft:block/cauldron_top", "bottom": "minecraft:block/cauldron_bottom", "side": "minecraft:block/cauldron_side"}})
    write(os.path.join(ASSETS, "blockstates/tallow_cauldron.json"), {"variants": {"": {"model": "wrought:block/tallow_cauldron"}}})
    write(os.path.join(DATA, "loot_table/blocks/tallow_cauldron.json"), {"type": "minecraft:block", "pools": [
        {"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": "minecraft:cauldron"}]},
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "wrought:tallow", "functions": [{"function": "minecraft:set_count", "count": 3}]}]}]})
    write(os.path.join(r, "dense_egg.json"), {"type": "minecraft:crafting_shaped", "category": "misc", "key": {"E": "#minecraft:eggs"},
                                              "pattern": ["EEE", "EEE", "EEE"], "result": {"id": "wrought:dense_egg"}})
    write(os.path.join(r, "egg_chain.json"), {"type": "wrought:egg_chain"})
    for stone in ("blackstone", "basalt"):
        write(os.path.join(r, "touchstone_from_%s.json" % stone), {"type": "minecraft:stonecutting", "ingredient": "minecraft:" + stone,
                                                                   "result": {"id": "wrought:touchstone"}})
    for star, (_, with_) in STARS.items():
        if with_:
            write(os.path.join(r, star + "_star.json"), {"type": "minecraft:crafting_shapeless", "category": "misc",
                                                         "ingredients": ["minecraft:nether_star", with_], "result": {"id": "wrought:%s_star" % star}})
    for colour in DYES:
        write(os.path.join(r, colour + "_glow_gem.json"), {"type": "minecraft:crafting_shapeless", "category": "misc", "group": "wrought_glow_gem",
                                                           "ingredients": ["minecraft:glowstone_dust", "minecraft:%s_stained_glass" % colour],
                                                           "result": {"id": "wrought:%s_glow_gem" % colour}})
    for fuel in ("charcoal", "coal"):
        write(os.path.join(r, "%s_piece.json" % fuel), {"type": "minecraft:crafting_shapeless", "category": "misc",
                                                        "ingredients": ["minecraft:" + fuel], "result": {"id": "wrought:%s_piece" % fuel, "count": 9}})
        write(os.path.join(r, "%s_from_pieces.json" % fuel), {"type": "minecraft:crafting_shaped", "category": "misc",
                                                              "key": {"#": "wrought:%s_piece" % fuel}, "pattern": ["###", "###", "###"],
                                                              "result": {"id": "minecraft:" + fuel}})
    for tool, head in TOOLS.items():
        write(os.path.join(r, "assemble_%s.json" % tool), {
            "type": "wrought:assembly", "base": "wrought:" + head, "result": "wrought:forged_" + tool, "tanged": tool in TANGED})


def loot():
    moulds = [m + "_mould" for m in MOULDS]
    stone = ["crucible", "hearth", "forge_shelf", "fire_bricks", "smelter"] + moulds
    for b in stone + ["bellows", "small_crucible", "setting_bench"]:
        entry = {"type": "minecraft:item", "name": "wrought:" + b}
        if b == "small_crucible":  # it is carried with whatever is in it
            entry["modifier"] = {"type": "minecraft:copy_components", "source": "block_entity", "include": ["wrought:contents"]}
        if b in moulds:  # a mould keeps its wear when it is picked up
            entry["modifier"] = {"type": "minecraft:copy_components", "source": "block_entity", "include": ["wrought:pours"]}
        write(os.path.join(DATA, "loot_table/blocks", b + ".json"), {
            "type": "minecraft:block", "random_sequence": "wrought:blocks/" + b,
            "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [entry]}]})
    write(os.path.join(DATA, "loot_table/blocks", "smelter_shaft.json"), {  # it comes apart as the fire bricks it was built from
        "type": "minecraft:block", "random_sequence": "wrought:blocks/smelter_shaft",
        "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": "wrought:fire_bricks"}]}]})
    tags = os.path.join(ROOT, "src/main/resources/data/minecraft/tags/block/mineable")
    write(os.path.join(tags, "pickaxe.json"), {"values": ["wrought:hihiiro_ore", "wrought:tallow_cauldron", "wrought:smelter_shaft"] + ["wrought:" + b for b in stone]})
    write(os.path.join(tags, "axe.json"), {"values": ["wrought:bellows", "wrought:setting_bench"]})


def main():
    path = os.path.join(ASSETS, "lang/en_us.json")
    lang = json.load(open(path))
    for k in [k for k in lang if k.startswith("item.wrought.forged_") or k.endswith(("_head", "_blade")) or k == "item.wrought.metal_sample"]:
        del lang[k]
    items(lang)
    crucible()
    small_crucible(lang)
    moulds(lang)
    forge(lang)
    smelter(lang)
    setting_bench(lang)
    recipes()
    loot()
    write(path, dict(sorted(lang.items())))


if __name__ == "__main__":
    main()
