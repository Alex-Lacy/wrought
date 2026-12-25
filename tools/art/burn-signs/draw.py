"""Run with Python 3 and Pillow to redraw the bloomery textures and proof sheet."""
from pathlib import Path
from PIL import Image, ImageColor, ImageDraw, ImageOps

HERE = Path(__file__).resolve().parent
OUT = HERE.parents[2] / "src/main/resources/assets/wrought/textures/sign"
COLORS = dict(r="8A1A0A", o="F27A1A", y="FFD25A", w="FFF6DC",
              d="13387E", b="007ADC", c="24E7F3", a="9AFFFF",
              s="403A40", g="73686A")
INK = {k: ImageColor.getrgb("#" + v) + (255,) for k, v in COLORS.items()}


def stamp(im, x, y, rows):
    for j, row in enumerate(rows.split()):
        for i, key in enumerate(row):
            if key != ".":
                im.putpixel((x+i, y+j), INK[key])


def canvas(size=(16, 16)):
    return Image.new("RGBA", size)


# Profiles from the crown down. Animate the leading edge more than the root.
PROFILES = {
    "starved": """
        ....ror
        .roorooyoror
        rooroyyorroor
        royooyyoooyor
        rrrrrrrrrrrrr
        rrrrrrrrrrrrr
    """,
    "iron": """
        ....d
        ...dbd
        ...dbd
        ..dbcbdd
        ..dbcbbd
        .dbbccbd
        .dbaccbbd
        dbcaaccbd
        dbcaacccd
        .dbcccbd
    """,
    "steel": """
        ......d
        .....dwd
        .....dwd
        ....dwwd
        .d..dwwcd..d
        dwd.dcccd.dwd
        dwwdbccbd.dwd
        .dwdbccbddwwd
        .dcbbccbbdccd
        .dbbcccbcbcd
        ..dbccccbbcd
        .dbcccccccbd
        .dbcccbcccbd
        ..dbccccbbd
    """,
    "roaring": """
        ........d
        .......dwd
        .......dwd
        ...d..dwwd
        ..dwd.dwwwd
        ..dwd.dwwwd..d
        ..dwwddwwwd.dwd
        ..dcwdwwwwd.dwd
        d..dwwwwwwddwwd
        dwd.dwwwwwdcwd
        dwwddwwwwwwwwd
        .dwwwwwwwwwwwd.d
        .dcwwwwwwwwwddwd
        ..dwwwwwcwwwwwd
        .dbwwwcwwwwwwwd
        .dcwwwwwwwwwwd
        .dbwwwwwwwwcwd
        ..dcwwwwwwwwd
        ..dbccwwwwccd
        ...dbccccbbd
    """
}
SWAY = (0, 0, 1, 1, 0, 0, -1, -1)


def flame(kind, t):
    im = canvas((16, 24))
    rows = PROFILES[kind].split()
    fast = kind == "roaring"
    for h, row in enumerate(reversed(rows)):
        phase = (t * (2 if fast else 1) - h//3) % 8
        dx = SWAY[phase] if h >= len(rows)//3 else 0
        if fast:
            dx = max(-row.index("d"), min(16-len(row), dx))
        x = dict(starved=1, iron=3, steel=2, roaring=0)[kind] + dx
        stamp(im, x, 23-h, row)
    if kind == "starved":
        for side, offset in ((5, 0), (9, 2)):
            for k in (0, 4):
                age = (t + offset + k) % 8
                x = side + SWAY[age] + (age//5)
                stamp(im, x, 16-age, ("ss .s", "gs ss .s", "gs s ss", "g gs .s",
                                      "gs g s", ".g gs s", "gg .g", "g")[age])
    if fast:
        # Alternating jets climb through the white body.
        for x, shift in ((5, 0), (9, 4)):
            age = (t+shift) % 8
            stamp(im, x, 22-age, ("c", "c c", "c cc", "c c",
                                   "c .c", "c", ".", ".")[age])
    return im


def bloom():
    im = canvas((8, 8))
    stamp(im, 0, 0, """
        ..yy.o..
        .yyyyyo.
        oyrroyyy
        yyoyyory
        .yyyyyo.
        ooyyroyy
        .yoryyoo
        ..oo.o..
    """)
    return im


def shimmer(t):
    im = canvas((8, 8))
    # Wrap the trailing edge as the next sweep enters at the foot.
    for offset, key in enumerate("wwo"):
        for x in range(8):
            y = (3 - t + offset - x//3) % 8
            if LUMP.getpixel((x, y))[3]:
                im.putpixel((x, y), INK[key])
    return im


def sparks(level, t):
    im = canvas()
    # Launch x, launch y, phase, horizontal travel per two frames.
    paths = [(6, 10, 1, -1), (11, 10, 6, 0), (8, 9, 3, 0)]
    if level == "few":
        paths = [(6, 5, 1, -1)]
    if level == "burst":
        paths = [(4, 10, 2, -1), (4, 10, 6, -1), (6, 9, 4, 0),
                 (6, 10, 0, 0), (9, 9, 1, 0), (9, 8, 5, 0),
                 (11, 10, 3, 1), (11, 10, 7, 1)]
    for x, y, phase, drift in paths:
        age = (t+phase) % 8
        if level == "few" and age > 2:
            continue
        x += drift*((age+1)//2 if level == "burst" and age < 7 else age//2)
        y -= age
        if age in (0, 7) and level != "few":
            stamp(im, x, y, "y")
        else:
            top = "w" if age % 3 else "y"
            base = ".y." if level == "burst" else "ryr"
            stamp(im, x-1, y-1, f".{top}. www {base}")
    return im


def drips(t):
    im = canvas()
    for x, shift in ((5, 0), (9, 4)):
        age = (t+shift) % 8
        y, shape = [(7,"wy"), (7,"w wy"), (7,"w ww wy"), (7,"w w ww yw"),
                    (8,"w w ww yw"), (10,"w ww yw"), (12,"ywwy"), (12,"yo")][age]
        stamp(im, x-(age == 6), y, shape)
    return im


def pool(t):
    im = canvas((8, 4))
    for y, row in enumerate(("yyyyyyyy", "oroooroo", "rooorooo", "rrorrror")):
        for x in range(8):
            im.putpixel((x,y), INK[row[(x-t) % 8]])
    return im


def stream(t):
    im = canvas()
    stamp(im, 5, 11, ".oyyyo oyyyyoo .royyo ..oyo ..oyyo")
    for y in range(11, 16):
        stamp(im, 8+(y == 15), y, ("w","w","y","o","y","y")[(y-t)%6])
    return im


def drowned(t):
    im = canvas()
    stamp(im, 4, 9, [
        "..oo..o. oooooooo", ".ooo.ooo ooyooooy",
        "oooooooy oyoooyoo", "oo.ooo.. oyooyooo"][t])
    stamp(im, 3, 11, ".roooooro. .ororooro. rrorrrrorr .rrr.rror. ..r...rr..")
    stamp(im, 4, 12, ["..o..o", ".ooo.o", "ooooooo", "oo..oo"][t])
    return im


LUMP = bloom()
ANIMATIONS = {f"flame_{k}": [flame(k,t) for t in range(8)] for k in PROFILES}
ANIMATIONS.update({f"sparks_{k}": [sparks(k,t) for t in range(8)]
                   for k in ("few", "steady", "burst")})
for fn, n in ((shimmer,8), (drips,8), (pool,4), (stream,6), (drowned,4)):
    name = ("slag_" if fn in (pool, stream, drowned) else "") + fn.__name__
    ANIMATIONS[name] = [fn(t) for t in range(n)]


def proof():
    sheet = Image.new("RGB", (144, 144), "#272931")
    for i, bg in enumerate(("#7BA4FF", "#0A0C18", "#808080", "#FFFFFF")):
        row = Image.new("RGB", (64, 27), bg)
        for j, k in enumerate(PROFILES):
            x = j*16
            ImageDraw.Draw(row).rectangle((x,24,x+15,26), "#686872")
            row.paste(ANIMATIONS["flame_"+k][0], (x,0), ANIMATIONS["flame_"+k][0])
        sheet.paste(row, (8,i*28))
        sheet.paste(ImageOps.grayscale(row), (72,i*28))
    row = Image.new("RGB", (144,16))
    for j, name in enumerate(("sparks_few","sparks_steady","sparks_burst","drips",
                              "slag_pool","slag_stream","slag_drowned","shimmer","combined")):
        face = Image.new("RGB", (16,16), "#9EA4B0")
        face.paste("#8C929E", (0,13,16,16))
        face.paste("#14100E", (4,5,12,13))
        if name in ("slag_pool", "shimmer", "combined"):
            face.paste(LUMP, (4,5), LUMP)
            if name != "slag_pool":
                band = ANIMATIONS["shimmer"][0]
                face.paste(band, (4,5), band)
            if name != "shimmer":
                face.paste(ANIMATIONS["slag_pool"][0].crop((0,0,8,2)), (4,11))
            if name == "combined":
                star = ANIMATIONS["sparks_few"][0]
                face.paste(star, (0,0), star)
        else:
            layer = ANIMATIONS[name][0]
            face.paste(layer, (0,0), layer)
        row.paste(face, (16*j,0))
    sheet.paste(row, (0,112))
    sheet.paste(ImageOps.grayscale(row), (0,128))
    return sheet.resize((2304,2304), Image.Resampling.NEAREST)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    LUMP.save(OUT / "bloom.png")
    for name, frames in ANIMATIONS.items():
        for i, frame in enumerate(frames):
            frame.save(OUT / f"{name}_{i}.png")
    proof().save(HERE / "sheet.png")
