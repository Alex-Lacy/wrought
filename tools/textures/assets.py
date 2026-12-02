"""Writes Wrought's forge JSON: item definitions, item and block models, blockstates, recipes and the English names.
Run from the repository root, after sprites.py:

    python3 tools/textures/assets.py

Everything it writes is generated; edit this script, not the JSON.
"""
import json, os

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


def items(lang):
    for tool, head in TOOLS.items():
        item_model(head, "minecraft:item/generated", "wrought:item/part/" + tool)
        item_def(head, "wrought:item/" + head, [tint("metal", GREY_METAL)])
        item_model("forged_" + tool, "minecraft:item/handheld", "wrought:item/tool/%s_handle" % tool, "wrought:item/tool/%s_head" % tool)
        if tool in BIG:  # the same pose as a vanilla tool, scaled up and pushed out so the grip stays in the hand
            k = BIG[tool]
            path = os.path.join(ASSETS, "models/item", "forged_%s.json" % tool)
            model = json.load(open(path))
            model["display"] = {
                "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, round(4.0 * k + 2 * (k - 1), 2), round(0.5 * k, 2)], "scale": [round(0.85 * k, 3)] * 3},
                "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, round(4.0 * k + 2 * (k - 1), 2), round(0.5 * k, 2)], "scale": [round(0.85 * k, 3)] * 3},
                "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, round(3.2 + 2.5 * (k - 1), 2), 1.13], "scale": [round(0.68 * k, 3)] * 3},
                "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, round(3.2 + 2.5 * (k - 1), 2), 1.13], "scale": [round(0.68 * k, 3)] * 3}}
            write(path, model)
        if tool == "greatshield":
            shield(tool)
        else:
            item_def("forged_" + tool, "wrought:item/forged_" + tool, [tint("handle", OAK), tint("metal", GREY_METAL)])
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


def shield(tool):
    """A shield is carried flat to the front, and brought up and across while it blocks (the item is a flat sprite for now)."""
    path = os.path.join(ASSETS, "models/item", "forged_%s.json" % tool)
    model = json.load(open(path))
    model["parent"] = "minecraft:item/generated"
    model["display"] = {
        "thirdperson_righthand": {"rotation": [0, 90, 0], "translation": [2, 2, 1], "scale": [1.5, 1.5, 1.5]},
        "thirdperson_lefthand": {"rotation": [0, 90, 0], "translation": [2, 2, 1], "scale": [1.5, 1.5, 1.5]},
        "firstperson_righthand": {"rotation": [0, -90, 10], "translation": [1.13, 1.2, 1.13], "scale": [1.1, 1.1, 1.1]},
        "firstperson_lefthand": {"rotation": [0, 90, -10], "translation": [1.13, 1.2, 1.13], "scale": [1.1, 1.1, 1.1]}}
    write(path, model)
    blocking = dict(model)
    # Raised across the body, face to the front, as vanilla's shield is. Vanilla's own numbers can't be copied: its
    # shield is modelled from the cube's corner and this sprite sits in the cube's middle, so these are its rotations
    # with the translation worked out to put the plate's centre where vanilla's is, a little further out so the bigger
    # plate clears the arm. The left hand is left out so the game mirrors the right.
    blocking["display"] = {
        "thirdperson_righthand": {"rotation": [45, 155, 0], "translation": [1.4, -0.6, -1.7], "scale": [1.5, 1.5, 1.5]},
        # First person: the game turns anything that blocks and isn't vanilla's ShieldItem as a sword held across
        # (FirstPersonHandsAndItemsRenderer, case BLOCK: translate(-0.1414, 0.08, 0.1414), rotate X -102.25,
        # Y 13.365, Z 78.05) before this transform. These numbers are the wanted pose, rotation [0, 180, -5] and
        # translation [-4.2, -5.8, -2.9], with that turn undone.
        "firstperson_righthand": {"rotation": [-50.49, 71.07, 123.38], "translation": [6.29, 1.88, -6.11], "scale": [1.25, 1.25, 1.25]}}
    write(os.path.join(ASSETS, "models/item", "forged_%s_blocking.json" % tool), blocking)
    tints = [tint("handle", OAK), tint("metal", GREY_METAL)]
    write(os.path.join(ASSETS, "items", "forged_%s.json" % tool), {"model": {
        "type": "minecraft:condition", "property": "minecraft:using_item",
        "on_false": {"type": "minecraft:model", "model": "wrought:item/forged_" + tool, "tints": tints},
        "on_true": {"type": "minecraft:model", "model": "wrought:item/forged_%s_blocking" % tool, "tints": tints}}})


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

    wood, leather, iron = "minecraft:block/spruce_planks", "minecraft:block/brown_wool", "minecraft:block/anvil"
    for pressed in (False, True):
        top = 6 if pressed else 10
        write(os.path.join(ASSETS, "models/block/bellows%s.json" % ("_pressed" if pressed else "")), {
            "parent": "minecraft:block/block",
            "textures": {"particle": wood, "wood": wood, "leather": leather, "iron": iron},
            "elements": [
                box([1, 0, 1], [15, 2, 15], "#wood"),
                box([2, 2, 2], [14, top, 14], "#leather", "nesw"),
                box([1, top, 1], [15, top + 2, 15], "#wood"),
                box([7, 0.5, 0], [9, 2.5, 1], "#iron", "new ud")]})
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


def smelter(lang):
    """Fire bricks, and the smelter's base: a fire-brick cube with the taps on its front and a tuyere in each side."""
    fb = "wrought:block/fire_bricks"
    write(os.path.join(ASSETS, "models/block/fire_bricks.json"), {"parent": "minecraft:block/cube_all", "textures": {"all": fb}})
    write(os.path.join(ASSETS, "blockstates/fire_bricks.json"), {"variants": {"": {"model": "wrought:block/fire_bricks"}}})
    block_item("fire_bricks")
    # a quarter of the hollow shaft: walls on its north and east sides (the blockstate turns it), brick inside and out
    write(os.path.join(ASSETS, "models/block/smelter_shaft.json"), {
        "render_type": "minecraft:cutout", "textures": {"particle": fb, "all": fb},
        "elements": [{"from": [0, 0, 0], "to": [16, 16, 4], "faces": {d: {"texture": "#all"} for d in ("north", "south", "east", "west", "up", "down")}},
                     {"from": [12, 0, 4], "to": [16, 16, 16], "faces": {d: {"texture": "#all"} for d in ("south", "east", "west", "up", "down")}}]})
    write(os.path.join(ASSETS, "blockstates/smelter_shaft.json"), {"variants": {
        "facing=%s" % f: {"model": "wrought:block/smelter_shaft", "y": y} for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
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
    """The setting bench (a plain bench of vanilla textures until the visual pass) and the punch."""
    write(os.path.join(ASSETS, "models/block/setting_bench.json"), {
        "parent": "minecraft:block/cube", "textures": {
            "particle": "minecraft:block/spruce_planks", "up": "minecraft:block/smooth_stone", "down": "minecraft:block/spruce_planks",
            "north": "minecraft:block/fletching_table_front", "south": "minecraft:block/fletching_table_front",
            "east": "minecraft:block/fletching_table_side", "west": "minecraft:block/fletching_table_side"}})
    write(os.path.join(ASSETS, "blockstates/setting_bench.json"), {"variants": {"": {"model": "wrought:block/setting_bench"}}})
    block_item("setting_bench")
    lang["block.wrought.setting_bench"] = "Setting bench"
    lang["container.wrought.setting_bench"] = "Setting bench"
    lang["container.wrought.smelter"] = "Smelter"
    item_model("inlay_punch", "minecraft:item/handheld", "wrought:item/inlay_punch")
    write(os.path.join(ASSETS, "items", "inlay_punch.json"), {"model": {"type": "minecraft:model", "model": "wrought:item/inlay_punch"}})
    lang["item.wrought.inlay_punch"] = "Inlay punch"
    for name, label in (("cementation_pot", "Cementation pot"), ("packed_cementation_pot", "Packed cementation pot"), ("spent_cement", "Spent cement"),
                        ("touchstone", "Touchstone"), ("tallow", "Tallow"), ("dense_egg", "Dense egg"), ("denser_egg", "Denser egg"), ("densest_egg", "Densest egg"), ("impossible_egg", "Impossibly dense egg"), ("phosphophyllite", "Phosphophyllite"), ("antarcticite", "Antarcticite"), ("muted_shrieker", "Muted shrieker"), ("feather_charm", "Feather charm"), ("fertilizer_charm", "Fertilizer charm"),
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
