"""Blocking, guard and scale sheets. Run: python3 tools/review/poses.py <out dir>"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import *
from sheets import *


def third(ref, pose, az, size=(280, 330), pitch=8):
    sc = held_third_person(ref, [OAK, STEEL] if ref.startswith("wrought") else [None], pose)
    return render(sc, ortho(az, pitch, (0, 1.2, 0.2), 92, size), size, bg=(58, 62, 70))


def first(ref, blocking):
    return render(held_first_person(ref, [OAK, STEEL], blocking=blocking), perspective(70, (420, 236)), (420, 236), bg=(120, 150, 190))


def blocking(out):
    rows = []
    for label, ref, pose, blk in (("Greatshield carried", "wrought:item/forged_greatshield", "idle", False),
                                  ("Greatshield blocking (right click held)", "wrought:item/forged_greatshield_blocking", "block", True),
                                  ("Ultra greatsword guard (right click held)", "wrought:item/forged_ultra_greatsword", "block", True)):
        row = Image.new("RGB", (1560, 330), BG); x = 0
        for az in (0, -50, -90, -140):
            row.paste(third(ref, pose, az), (x, 0)); x += 284
        row.paste(first(ref, blk), (x, 47))
        rows.append((label + ":  front, three-quarter, side, from behind, first person (approximate)", row))
    return grid_sheet(rows, 1, (1560, 330), "Blocking and guarding", os.path.join(out, "08-blocking.png"))


def lineup(out):
    items = [("vanilla iron sword", "minecraft:item/iron_sword")] + [(t.replace("_", " "), "wrought:item/forged_" + t) for t in
             ("dagger", "sword", "katana", "spear", "greatsword", "naginata", "ultra_greatsword", "oodachi")]
    W = Image.new("RGB", (len(items) * 250 + 20, 400), BG); d = ImageDraw.Draw(W)
    d.text((14, 12), "Scale in hand, from the side (player is 1.8 blocks tall)", font=font(22), fill=INK)
    for i, (label, ref) in enumerate(items):
        sc = held_third_person(ref, [OAK, STEEL] if ref.startswith("wrought") else [None], "idle")
        size = (250, 310)
        W.paste(render(sc, ortho(-90, 4, (0, 1.05, 0.95), 74, size), size, bg=(58, 62, 70)), (10 + i * 250, 50))
        d.text((16 + i * 250, 366), label, font=font(15), fill=INK)
    p = os.path.join(out, "09-scale.png"); W.save(p); return p


def gui(out):
    """The setting screen as the game composes it: the panel, then a slot frame at every position (head slots plain,
    floating slots night blue; here the lower and left floating slots are shown as a tool without stars there has them, crossed out)."""
    tex = Image.open(os.path.join(ASSETS, "wrought/textures/gui/setting_bench.png")).convert("RGBA")
    g = tex.crop((0, 0, 176, 212))
    at = [(80, 34), (102, 56), (80, 78), (58, 56), (69, 14), (91, 14), (122, 45), (122, 67), (69, 98), (91, 98), (38, 45), (38, 67)]
    for p, (x, y) in enumerate(at):
        u = 0 if p < 4 else 18 if p < 8 else 36
        g.paste(tex.crop((u, 216, u + 18, 234)), (x - 1, y - 1))
    g = g.resize((176 * 3, 212 * 3), Image.NEAREST)
    W = Image.new("RGB", (g.width + 40, g.height + 80), BG); W.paste(g, (20, 56), g)
    ImageDraw.Draw(W).text((14, 12), "Setting bench screen", font=font(22), fill=INK)
    p = os.path.join(out, "10-setting-screen.png"); W.save(p); return p


if __name__ == "__main__":
    out = sys.argv[1]
    print(blocking(out)); print(lineup(out)); print(gui(out))
