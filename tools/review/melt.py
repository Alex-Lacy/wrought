"""A sheet of the molten surface, its crust and the heat ramp. Run: python3 tools/review/melt.py <out file>"""
import os, re, sys
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import ROOT, ASSETS
from sheets import font, INK, BG, DIM

T = os.path.join(ASSETS, "wrought/textures/block")
# the ramp is read from Heat.java, so the sheet shows what the game uses (blended here in plain RGB, in game in OKLab)
GLOW = [(int(t), int(c, 16)) for t, c in re.findall(r'\{(\d+), "[^"]+", 0x([0-9A-Fa-f]{6})\}',
                                                     open(os.path.join(ROOT, "src/main/java/io/github/alexlacy/wrought/forge/Heat.java")).read())]


def rgb(v):
    return np.array([v >> 16 & 255, v >> 8 & 255, v & 255], float)


def glow(t):
    if t < GLOW[0][0]:
        return None
    for (t0, c0), (t1, c1) in zip(GLOW, GLOW[1:]):
        if t <= t1:
            k = (t - t0) / (t1 - t0)
            return rgb(c0) * (1 - k) + rgb(c1) * k
    return rgb(GLOW[-1][1])


def tint(metal, t):
    g = glow(t)
    if g is None:
        return np.array(metal, float)
    k = min(1, max(0, (t - 450) / 350))
    return np.array(metal, float) * (1 - k) + g * k


def sheet(path):
    m = np.asarray(Image.open(os.path.join(T, "molten.png")).convert("RGBA")).astype(float)
    c = np.asarray(Image.open(os.path.join(T, "molten_crust.png")).convert("RGBA")).astype(float)
    W = Image.new("RGB", (1180, 520), BG); d = ImageDraw.Draw(W)
    d.text((14, 10), "Molten surface, crust and the heat ramp", font=font(22), fill=INK)
    d.text((14, 44), "frames 0, 4, 8, 12 of 16 as bronze at 1,100 C, tiled 2 by 2; then crusted at 900 C; then copper, gold, steel", font=font(14), fill=DIM)

    def tile(frame, metal, t, crust=False):
        f = m[frame * 16:(frame + 1) * 16, :, :3] / 255 * tint(metal, t)
        if crust:
            a = c[:, :, 3:4] / 255
            f = f * (1 - a) + (c[:, :, :3] / 255 * np.array(metal, float)) * a
        return Image.fromarray(np.clip(np.tile(f, (2, 2, 1)), 0, 255).astype(np.uint8)).resize((128, 128), Image.NEAREST)
    bronze = (200, 138, 74); x = 14
    for fr in (0, 4, 8, 12):
        W.paste(tile(fr, bronze, 1100), (x, 74)); x += 134
    W.paste(tile(0, bronze, 900, True), (x, 74)); x += 134
    for metal, t in (((206, 120, 84), 1150), ((240, 200, 80), 1100), ((0xA9, 0xAD, 0xB1), 1550)):
        W.paste(tile(0, metal, t), (x, 74)); x += 134
    d.text((14, 220), "Heat ramp: the glow alone (top) and over steel, bronze, gold (below), 400 C to 1,500 C", font=font(14), fill=DIM)
    x0, wd = 14, 1150
    for row, metal in enumerate((None, (0xA9, 0xAD, 0xB1), bronze, (240, 200, 80))):
        for px in range(wd):
            t = 400 + 1100 * px / wd
            col = (glow(t) if glow(t) is not None else np.array([20, 20, 20.])) if metal is None else tint(metal, t)
            d.line([(x0 + px, 246 + row * 52), (x0 + px, 246 + row * 52 + 44)], fill=tuple(int(v) for v in col))
    for t, _ in GLOW:
        px = x0 + int((t - 400) / 1100 * wd)
        d.line([(px, 454), (px, 462)], fill=INK); d.text((px - 14, 466), str(t), font=font(12), fill=INK)
    W.save(path)


if __name__ == "__main__":
    sheet(sys.argv[1])
