"""Rebuild the tiled and assembled smithy reference sheet with Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw

here = Path(__file__).resolve().parent
tiles = here.parents[2] / "src/main/resources/assets/wrought/textures/block"
sheet = Image.new("RGB", (904, 940), "#232229")
pen = ImageDraw.Draw(sheet)


def show(name, x, y, repeat=1, scale=8, grey=False):
    im = Image.open(tiles / (name + ".png"))
    if grey:
        im = im.convert("L")
    size = 16 * scale
    im = im.resize((size, size), Image.Resampling.NEAREST)
    for i in range(repeat):
        for j in range(repeat):
            sheet.paste(im, (x + i * size, y + j * size))


sides = ["bloomery_daub", "bloomery_arch", "bloomery_inside", "forge_brick",
         "bellows_wood", "bellows_hide", "bellows_iron", "anvil_body", "anvil_edge"]
for i, name in enumerate(sides):
    x, y = 20 + 220 * (i % 4), 16 + 224 * (i // 4)
    pen.text((x, y), name.replace("_", " ").title())
    show(name, x, y + 18, 3, 4)

for i, name in enumerate(["bloomery_mouth", "bloomery_mouth_lit", "anvil_face"]):
    x = 240 + i * 220
    pen.text((x, 464), name.replace("_", " ").title())
    show(name, x, 482, scale=12)

for i, name in enumerate(["bloomery_daub", "bloomery_arch"]):
    x = 20 + i * 128
    pen.text((x, 692), ["Side", "Front"][i])
    show("bloomery_shaft", x, 712, scale=7)
    show(name, x, 824, scale=7)

for i, state in enumerate(["out", "gentle", "blown"]):
    x = 284 + i * 136
    pen.text((x, 692), "Forge / " + state)
    for grey in (False, True):
        show("forge_" + state, x, 712 + 112 * grey, scale=7, grey=grey)

pen.text((680, 692), "Bloomery Shaft")
show("bloomery_shaft", 680, 712, 3, 4)

sheet.save(here / "sheet.png")
