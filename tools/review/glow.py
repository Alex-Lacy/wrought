"""A sheet of glowing tools, in daylight and in the dark. Run: python3 tools/review/glow.py <out file>"""
import os, sys
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import r3d
from r3d import render, ortho, item_icon, held_item
from sheets import font, INK, BG, DIM

# (label, (colour, strength)) as forge/Glow gives them
GLOWS = [("mithril", ((0xDC, 0xE8, 0xF2), 0.9)), ("hihiirokane", ((0xD8, 0x36, 0x1E), 0.9)), ("glowstone", ((0xFF, 0xD9, 0x66), 0.9)),
         ("faint mithril", ((0xDC, 0xE8, 0xF2), 0.3)), ("cyan glow gem", ((0x16, 0x9C, 0x9C), 1.0))]


def sheet(path):
    rows = []
    for label, g in GLOWS:
        ims = []
        for night in (1.0, 0.22):
            r3d.NIGHT = night
            bg = tuple(int(c * night) for c in (58, 62, 70))
            ims += [item_icon("forged_sword", k=8, glow=g), item_icon("forged_pickaxe", k=8, glow=g), item_icon("forged_greatshield", k=8, glow=g)]
            ims.append(render(held_item("forged_greatsword", "idle", glow=g), ortho(-50, 8, (0, 1.2, 0.3), 120, (240, 128)), (240, 128), bg=bg))
            ims.append(render(held_item("forged_greatshield", "block", using=True, glow=g), ortho(0, 8, (0, 1.1, 0.3), 90, (128, 128)), (128, 128), bg=bg))
        rows.append((label, ims))
    r3d.NIGHT = 1.0
    w = 180 + sum(im.width + 6 for im in rows[0][1]); h = 74 + len(rows) * 138
    out = Image.new("RGB", (w, h), BG); d = ImageDraw.Draw(out)
    d.text((14, 10), "Glowing tools", font=font(22), fill=INK)
    d.text((14, 42), "left half in daylight, right half in the dark (the lit layer keeps its light)", font=font(14), fill=DIM)
    y = 70
    for label, ims in rows:
        d.text((14, y + 8), label, font=font(15), fill=INK); x = 180
        for im in ims:
            out.paste(im, (x, y)); x += im.width + 6
        y += 138
    out.save(path)


if __name__ == "__main__":
    sheet(sys.argv[1])
