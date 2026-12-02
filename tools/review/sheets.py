"""Contact sheets for the visual review. Run: python3 tools/review/sheets.py <out dir>"""
import glob, json, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import *

STEEL = (0xA9, 0xAD, 0xB1); OAK = (0xB8, 0x94, 0x5F); BRONZE = (0xC8, 0x8A, 0x4A)
BG = (38, 40, 46); INK = (225, 228, 232); DIM = (150, 155, 165)
TOOLS = ["pickaxe", "axe", "shovel", "hoe", "shovel_pickaxe", "pickaxe_axe", "shovel_axe", "shovel_hoe",
         "dagger", "sword", "katana", "spear", "battleaxe", "scythe", "sledgehammer", "greatsword", "naginata",
         "ultra_greatsword", "oodachi", "greatshield"]


def font(size):
    for p in ("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"):
        if os.path.exists(p):
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


def item_def(name):
    """(model ref, tints) of an item as it shows with no data on it: follows the first branch of conditions and selects."""
    d = json.load(open(os.path.join(ASSETS, "wrought/items", name + ".json")))["model"]
    while d["type"] != "minecraft:model":
        d = d.get("on_false") or d.get("fallback") or d["cases"][0]["model"]
    tints = []
    for t in d.get("tints", []):
        v = t.get("default", t.get("value", -1))
        tints.append(tint_rgb(v) if isinstance(v, int) else tuple(int(c * 255) for c in v))
    return d["model"], tints


def sprite_of(name, swap=None):
    ref, tints = item_def(name)
    if swap:
        tints = [swap.get(i, t) for i, t in enumerate(tints)]
    model = load_model(ref)
    if not any(k.startswith("layer") for k in model["textures"]):
        return None
    return sprite_layers(model, tints)


def up(sprite, k, bg=None):
    im = Image.fromarray(np.clip(sprite, 0, 255).astype(np.uint8), "RGBA").resize((16 * k, 16 * k), Image.NEAREST)
    if bg is None:
        return im
    base = Image.new("RGBA", im.size, bg + (255,)); base.alpha_composite(im); return base.convert("RGB")


def grid_sheet(cells, cols, cell, title, path, label_h=30):
    """cells: list of (label, image)."""
    rows = (len(cells) + cols - 1) // cols
    W, H = cols * cell[0] + 20, rows * (cell[1] + label_h) + 60
    out = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(out)
    d.text((14, 12), title, font=font(22), fill=INK)
    for i, (label, im) in enumerate(cells):
        x, y = 10 + (i % cols) * cell[0], 50 + (i // cols) * (cell[1] + label_h)
        out.paste(im, (x + (cell[0] - im.width) // 2, y))
        d.text((x + 6, y + cell[1] + 4), label, font=font(15), fill=INK)
    out.save(path); return path


def icon_cell(sp, k=10):
    """Enlarged sprite with the true 16 px size (doubled, as on a default GUI scale 2 hotbar) beside it."""
    im = Image.new("RGB", (16 * k + 60, 16 * k + 8), BG)
    im.paste(up(sp, k, (58, 62, 70)), (4, 4))
    slot = Image.new("RGB", (40, 40), (139, 139, 139)); slot.paste(up(sp, 2, (139, 139, 139)), (4, 4))
    im.paste(slot, (16 * k + 12, 4))
    slot1 = Image.new("RGB", (20, 20), (139, 139, 139)); slot1.paste(up(sp, 1, (139, 139, 139)), (2, 2))
    im.paste(slot1, (16 * k + 12, 52))
    return im


def sprites_sheet(out):
    cells = [(t.replace("_", " "), icon_cell(sprite_of("forged_" + t, {0: OAK, 1: STEEL}))) for t in TOOLS]
    p1 = grid_sheet(cells, 5, (230, 172), "Forged tools: steel on oak, enlarged, with hotbar size at right", os.path.join(out, "01-tools.png"))
    names = sorted(os.path.basename(f)[:-5] for f in glob.glob(os.path.join(ASSETS, "wrought/items/*.json")))
    rest = [n for n in names if not n.startswith("forged_")]
    cells = []
    for n in rest:
        sp = sprite_of(n)
        if sp is not None:
            cells.append((n.replace("_", " ")[:24], icon_cell(sp, 6)))
    p2 = grid_sheet(cells, 8, (160, 108), "Parts and other items (block items not shown)", os.path.join(out, "02-items.png"), 26)
    return p1, p2


def held_sheet(out, tools, name, title):
    cells = []
    for t in tools:
        ref, _ = item_def("forged_" + t); tints = [OAK, STEEL]
        row = Image.new("RGB", (1180, 330), BG)
        x = 0
        for az, pose, w in ((0, "idle", 250), (-50, "idle", 330), (-90, "idle", 330)):
            sc = held_third_person(ref, tints, pose)
            row.paste(render(sc, ortho(az, 8, (0, 1.25, 0.25 if az else 0), 88, (w, 330)), (w, 330), bg=(58, 62, 70)), (x, 0)); x += w + 4
        fp = render(held_first_person(ref, tints), perspective(70, (260, 146)), (260, 146), bg=(120, 150, 190))
        row.paste(fp, (x, 92))
        cells.append((t.replace("_", " ") + "   (front, three-quarter, side, first person)", row))
    return grid_sheet(cells, 1, (1180, 330), title, os.path.join(out, name))


if __name__ == "__main__":
    out = sys.argv[1]; os.makedirs(out, exist_ok=True)
    what = sys.argv[2:] or ["sprites", "held"]
    if "sprites" in what:
        print(sprites_sheet(out))
    if "held" in what:
        print(held_sheet(out, TOOLS[:8], "03-held-tools.png", "Held: tools"))
        print(held_sheet(out, TOOLS[8:14], "04-held-weapons.png", "Held: weapons"))
        print(held_sheet(out, TOOLS[14:], "05-held-great.png", "Held: great weapons"))
