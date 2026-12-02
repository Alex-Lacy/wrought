"""Before and after sheets for the visual overhaul.
Run: python3 tools/review/after.py <out dir> [<checkout of the tree to compare against>]"""
import os, sys
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import r3d
from r3d import render, ortho, perspective, item_icon, held_item, first_person_item
from sheets import TOOLS, BG, INK, DIM, font

NOW = r3d.ASSETS
GREY = (58, 62, 70)
TWO_HANDED = ("oodachi", "ultra_greatsword")
SETS = {2: ("diamond", "emerald"), 3: ("diamond", "maia", "redstone"), 4: ("diamond", "emerald", "maia", "redstone", None, None, None, None, "amethyst_shard", "slime_ball")}
SLOTS = {"sledgehammer": 3, "greatsword": 3, "naginata": 3, "ultra_greatsword": 4, "oodachi": 4, "greatshield": 4}


def tree(path):
    r3d.ASSETS = path
    r3d._TEX.clear()


def icon(tool, k, **state):
    return item_icon("forged_" + tool, k=k, **state)


def held(tool, az, size=(250, 320), pose=None, zoom=92, **state):
    pose = pose or ("twohand" if tool in TWO_HANDED and r3d.ASSETS == NOW else "idle")
    sc = held_item("forged_" + tool, pose, **state)
    return render(sc, ortho(az, 8, (0, 1.3, 0.3 if az else 0), zoom, size), size, bg=GREY)


def sheet(title, note, rows, path):
    """rows: list of (label, [images])."""
    w = max(sum(im.width + 6 for im in ims) for _, ims in rows) + 190
    h = 74 + sum(max(im.height for im in ims) + 10 for _, ims in rows)
    out = Image.new("RGB", (w, h), BG); d = ImageDraw.Draw(out)
    d.text((14, 10), title, font=font(22), fill=INK)
    d.text((14, 42), note, font=font(14), fill=DIM)
    y = 70
    for label, ims in rows:
        d.text((14, y + 8), label, font=font(15), fill=INK)
        x = 180
        for im in ims:
            out.paste(im, (x, y)); x += im.width + 6
        y += max(im.height for im in ims) + 10
    out.save(path)
    return path


def icons(out, before):
    rows = []
    for t in TOOLS:
        ims = []
        if before:
            tree(before); ims += [icon(t, 8), icon(t, 2)]
        tree(NOW)
        ims += [icon(t, 8), icon(t, 2), icon(t, 8, inlays=SETS[SLOTS.get(t, 2)]), icon(t, 2, inlays=SETS[SLOTS.get(t, 2)])]
        rows.append((t.replace("_", " "), ims))
    return sheet("Icons", ("before (large, hotbar size), " if before else "") + "after (large, hotbar size), after with every slot filled", rows, os.path.join(out, "after-01-icons.png"))


def in_hand(out, before):
    paths = []
    for part, tools in (("a", TOOLS[:10]), ("b", TOOLS[10:])):
        rows = []
        for t in tools:
            ims = []
            if before:
                tree(before); ims += [held(t, -50), held(t, -90)]
            tree(NOW)
            ims += [held(t, 0), held(t, -50), held(t, -90), held(t, -50, inlays=SETS[SLOTS.get(t, 2)])]
            rows.append((t.replace("_", " "), ims))
        paths.append(sheet("In the hand", ("before (three-quarter, side), " if before else "") + "after (front, three-quarter, side, with every slot filled)",
                           rows, os.path.join(out, "after-02%s-in-hand.png" % part)))
    return paths


def shield(out, before):
    rows = []
    for label, pose, using in (("carried", "idle", False), ("blocking", "block", True)):
        ims = []
        if before:
            tree(before); ims += [held("greatshield", -50, pose=pose, using=using)]
        tree(NOW)
        ims += [held("greatshield", az, pose=pose, using=using, inlays=SETS[4] if az == -50 else ()) for az in (0, -50, -90, 180)]
        ims.append(render(first_person_item("forged_greatshield", blocking=using, using=using), perspective(70, (426, 320)), (426, 320), bg=(120, 150, 190)))
        rows.append((label, ims))
    return sheet("Greatshield", ("before, then " if before else "") + "after: front, three-quarter (inlaid), side, behind, first person (framing approximate)",
                 rows, os.path.join(out, "after-03-greatshield.png"))


def materials(out, before):
    rows = []
    for name in ("alloy_ingot", "metal_cake", "slag", "white_glow_gem", "red_glow_gem", "smithing_hammer"):
        ims = []
        for t in ([before] if before else []) + [NOW]:
            tree(t); ims += [item_icon(name, k=8, metal=(200, 138, 74)), item_icon(name, k=2, metal=(200, 138, 74))]
        rows.append((name.replace("_", " "), ims))
    tree(NOW)
    return sheet("Materials", ("before, then " if before else "") + "after (large, hotbar size), shown in bronze", rows, os.path.join(out, "after-04-materials.png"))


def finish(out):
    tree(NOW)
    rows = []
    for label, state in (("cast", dict(cast=True)), ("forged", dict()), ("forged, additive folded in", dict(grain=((40, 40, 48), 0.7))),
                         ("cast bronze", dict(cast=True, metal=(200, 138, 74)))):
        rows.append((label, [im for n in ("forged_sword", "forged_pickaxe", "forged_greatsword", "sword_blade", "forged_greatshield")
                             for im in (item_icon(n, k=8, **state), item_icon(n, k=2, **state))]))
    return sheet("Finish and grain", "the surface says how a piece was made: pits on a casting, bright facets from the hammer, lines from an additive",
                 rows, os.path.join(out, "after-06-finish.png"))


if __name__ == "__main__":
    out = sys.argv[1]; os.makedirs(out, exist_ok=True)
    before = os.path.join(sys.argv[2], "src/main/resources/assets") if len(sys.argv) > 2 else None
    print(icons(out, before)); print(in_hand(out, before)); print(shield(out, before)); print(materials(out, before)); print(finish(out))
