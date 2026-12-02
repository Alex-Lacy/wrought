"""Station and mould sheets for the visual review. Run: python3 tools/review/stations.py <out dir>"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import *
from sheets import *

HOT = (0xFF, 0x9A, 0x3C); BRONZE = (0xC8, 0x8A, 0x4A)
B = "wrought:block/"


def shot(sc, centre, ppb, size, az=145, pitch=28):
    return render(sc, ortho(az, pitch, centre, ppb, size), size, two_sided_light=False)


def ground(sc, x0, x1, z0, z1):
    for x in range(x0, x1):
        for z in range(z0, z1):
            add_block_model(sc, "minecraft:block/stone", (x, -1, z))


def smelter(sc, at=(0, 0, 0), layers=3, model="smelter_lit"):
    x, y, z = at
    add_block_model(sc, B + model, (x, y, z))
    for p in ((1, 0, 0), (0, 0, 1), (1, 0, 1)):
        add_block_model(sc, B + "fire_bricks", (x + p[0], y, z + p[2]))
    for l in range(1, layers + 1):
        for (dx, dz, rot) in ((0, 0, 270), (1, 0, 0), (1, 1, 90), (0, 1, 180)):
            add_block_model(sc, B + "smelter_shaft", (x + dx, y + l, z + dz), rot)


def stations(out):
    cells = []
    sc = Scene(); ground(sc, -2, 3, -1, 2)
    add_block_model(sc, B + "hearth_lit", (0, 0, 0)); add_block_model(sc, B + "crucible", (0, 1, 0)); add_block_model(sc, B + "crucible_molten_6", (0, 1, 0), tints=[HOT])
    add_block_model(sc, B + "bellows", (1, 0, 0), 270)
    add_block_model(sc, B + "sword_mould", (-1, 0, 0)); add_block_model(sc, B + "sword_mould_fill", (-1, 0, 0), tints=[HOT])
    cells.append(("Hearth (lit), crucible of molten metal, bellows, filled sword mould", shot(sc, (0.5, 0.6, 0.5), 92, (560, 420))))
    sc = Scene(); ground(sc, -2, 3, -2, 3)
    smelter(sc); add_block_model(sc, B + "bellows", (-1, 0, 0), 90)
    add_block_model(sc, B + "crucible", (0, 0, -1)); add_block_model(sc, B + "crucible_molten_3", (0, 0, -1), tints=[HOT])
    cells.append(("Smelter, three layers, lit, with bellows and a crucible at the taps", shot(sc, (0.6, 1.6, 0.4), 62, (560, 420))))
    sc = Scene()
    for i, m in enumerate(("smelter", "smelter_lit", "smelter_lit_open", "smelter_lit_slag", "smelter_lit_slag_open")):
        add_block_model(sc, B + m, (-i * 1.4, 0, 0))
    cells.append(("Smelter base states: cold, lit, metal tap open, slag waiting, both", shot(sc, (-2.3, 0.5, 0.5), 78, (560, 240), az=168, pitch=14)))
    sc = Scene()
    for i, (base, over, tint) in enumerate((("crucible", None, None), ("crucible", "crucible_molten_1", HOT), ("crucible", "crucible_molten_5", HOT),
                                             ("crucible", "crucible_molten_9", HOT), ("crucible", "crucible_solid_5", BRONZE),
                                             ("small_crucible", None, None), ("small_crucible", "small_crucible_molten_1", HOT), ("small_crucible", "small_crucible_molten_2", HOT),
                                             ("small_crucible", "small_crucible_solid_2", BRONZE))):
        add_block_model(sc, B + base, (-i * 1.25, 0, 0))
        if over:
            add_block_model(sc, B + over, (-i * 1.25, 0, 0), tints=[tint])
    cells.append(("Crucible: empty, molten 1, 5, 9, solid 5. Small: empty, molten 1, 2, solid 2", shot(sc, (-5.0, 0.5, 0.5), 46, (560, 240), az=176, pitch=50)))
    sc = Scene()
    for i, m in enumerate(("setting_bench", "forge_shelf", "bellows", "bellows_pressed", "hearth", "fire_bricks", "hihiiro_ore", "antarcticite_crystal")):
        add_block_model(sc, B + m, (-i * 1.4, 0, 0))
    add_block_model(sc, B + "tallow_cauldron", (-8 * 1.4, 0, 0))
    cells.append(("Setting bench, forge shelf, bellows (up, pressed), hearth (cold), fire bricks, hihiiro ore, antarcticite, tallow cauldron",
                  shot(sc, (-5.6, 0.5, 0.5), 80, (1130, 240), az=160, pitch=22)))
    W = Image.new("RGB", (1150, 1090), BG); d = ImageDraw.Draw(W)
    d.text((14, 12), "Stations as built", font=font(22), fill=INK)
    pos = [(10, 50), (580, 50), (10, 510), (580, 510), (10, 800)]
    for (label, im), (x, y) in zip(cells, pos):
        W.paste(im, (x, y)); d.text((x + 4, y + im.height + 2), label, font=font(13), fill=INK)
    p = os.path.join(out, "06-stations.png"); W.save(p); return p


def moulds(out):
    import glob
    names = sorted(os.path.basename(f)[:-len("_cavity.png")] for f in glob.glob(os.path.join(ASSETS, "wrought/textures/block/mould/*_cavity.png")))
    cells = []
    top = texture("minecraft:block/sandstone_top")
    for n in names:
        im = Image.new("RGB", (16 * 6 * 2 + 8, 16 * 6), BG)
        for k, fill in enumerate((False, True)):
            base = top.copy()
            cav = texture("wrought:block/mould/%s_cavity" % n); a = cav[:, :, 3:4] / 255
            base[:, :, :3] = base[:, :, :3] * (1 - a) + cav[:, :, :3] * a
            if fill:
                f = texture("wrought:block/mould/%s_fill" % n); a = f[:, :, 3:4] / 255
                base[:, :, :3] = base[:, :, :3] * (1 - a) + f[:, :, :3] * np.array(HOT) / 255 * a
            im.paste(up(base, 6).convert("RGB"), (k * (96 + 8), 0))
        cells.append((n.replace("_", " "), im))
    return grid_sheet(cells, 5, (216, 100), "Moulds from above: empty and filled", os.path.join(out, "07-moulds.png"), 26)


if __name__ == "__main__":
    out = sys.argv[1]
    print(stations(out)); print(moulds(out))
