#!/usr/bin/env python3
"""Draws the mod's own item sprites. Run from the repository root: python3 tools/art/sprites.py

Sprite style: 16 by 16, a dark outline one step darker than the shade, three tones of the
material, light from the top left, nothing copied from vanilla. Needs only the standard library.
"""
import os
import struct
import zlib

OUT = "src/main/resources/assets/wrought/textures/item"
MISC = "src/main/resources/assets/wrought/textures/misc"

# outline, shade, body, light for each metal's washed ore
PALETTES = {
    "iron": ((0x4A, 0x38, 0x30), (0x8F, 0x6F, 0x5C), (0xC4, 0x9E, 0x84), (0xEA, 0xD2, 0xBE)),
    "copper": ((0x5A, 0x26, 0x18), (0x9C, 0x45, 0x2A), (0xD0, 0x6C, 0x44), (0xF2, 0xA0, 0x74)),
    "gold": ((0x6B, 0x3D, 0x0C), (0xB8, 0x78, 0x14), (0xEB, 0xB8, 0x24), (0xFC, 0xEE, 0x7A)),
}

# Sorted ore: a handful of small clean pieces, where raw ore is one rough lump.
# '#' outline, 's' shade, 'b' body, 'l' light, '.' clear.
SORTED = [
    "................",
    "................",
    "......###.......",
    ".....#lbb#......",
    ".....#bbs#.###..",
    "..###.###.#lbb#.",
    ".#llb#....#bbs#.",
    ".#lbbs#.##.#s#..",
    ".#bbss##lb#.#...",
    "..#ss#.#bbs#....",
    "...##.##bss#.##.",
    ".....#l#####lb#.",
    "....#lbb#.#bbs#.",
    "....#bss#..#s#..",
    ".....###....#...",
    "................",
]


# Materials of the smithy's sprites: outline, shade, body, light.
GREEN_WOOD = ((0x29, 0x22, 0x16), (0x59, 0x49, 0x30), (0x8F, 0x80, 0x4F), (0xC2, 0xB5, 0x80))
HAFT = ((0x2C, 0x1D, 0x0D), (0x54, 0x36, 0x18), (0x81, 0x56, 0x29), (0xAF, 0x81, 0x4A))
FORGED_IRON = ((0x20, 0x1F, 0x24), (0x50, 0x4E, 0x55), (0x8C, 0x8D, 0x94), (0xC7, 0xC7, 0xC5))
STONE = ((0x29, 0x27, 0x2A), (0x56, 0x53, 0x58), (0x93, 0x90, 0x94), (0xD1, 0xCE, 0xC3))
WOOD = ((0x3C, 0x22, 0x0E), (0x78, 0x43, 0x1A), (0xB8, 0x79, 0x36), (0xF1, 0xBE, 0x69))
DARK_IRON = ((0x19, 0x18, 0x1D), (0x42, 0x3E, 0x45), (0x77, 0x73, 0x7A), (0xB7, 0xB1, 0xAE))
SCALED_IRON = ((0x14, 0x15, 0x1A), (0x32, 0x30, 0x39), (0x55, 0x56, 0x61), (0x93, 0x92, 0x9A))
BRIGHT_IRON = ((0x28, 0x26, 0x2A), (0x69, 0x67, 0x72), (0xB9, 0xB9, 0xBF), (0xE9, 0xE8, 0xE2))
GROUND_EDGE = (0xFF, 0xFF, 0xFF)
# The five heat states: Dark is dark iron; the rest are the flat heat colours of the spec.
HEATS = {"dark": DARK_IRON[2], "red": (0x8A, 0x1A, 0x0A), "orange": (0xF2, 0x7A, 0x1A), "yellow": (0xFF, 0xD2, 0x5A), "white": (0xFF, 0xF6, 0xDC)}


# Bloomery products. Bloom: a spongy round lump with slag pits ('#' inside). Cake: a flat, round-bottomed disc.
# Slag: a glassy run of drips. Matte: a dense, blocky lump with a metallic face.
PRODUCTS = {
    "bloom": (((0x26, 0x22, 0x22), (0x52, 0x4A, 0x48), (0x7C, 0x72, 0x6C), (0xA8, 0xA0, 0x98)), [
        "................",
        "................",
        "......####......",
        "....##llbb##....",
        "...#llb#bbss#...",
        "..#lbbbbbs#ss#..",
        "..#lb#bbbbbbs#..",
        ".#lbbbbs#bbbss#.",
        ".#bbbbbbbbb#bs#.",
        ".#b#bbsbbbbbss#.",
        ".#bbbbbbs#bsss#.",
        "..#sbbbsbbbss#..",
        "..#ss#sssssss#..",
        "...##sssss###...",
        ".....######.....",
        "................",
    ]),
    "metal_cake": (((0x3A, 0x30, 0x2A), (0x7A, 0x66, 0x58), (0xA8, 0x92, 0x80), (0xDA, 0xCA, 0xB8)), [
        "................",
        "................",
        "................",
        "................",
        "....########....",
        "..##llllbbbb##..",
        ".#llllbbbbbbbs#.",
        ".#lbbbbbbbbbss#.",
        ".#sbbbbbbbbsss#.",
        "..#ssbbbbbsss#..",
        "...##sssssss#...",
        ".....#######....",
        "................",
        "................",
        "................",
        "................",
    ]),
    "slag": (((0x14, 0x16, 0x14), (0x2E, 0x34, 0x30), (0x4A, 0x54, 0x4E), (0x7E, 0x8E, 0x84)), [
        "................",
        "................",
        "...####.........",
        "..#lbbs#..###...",
        "..#bbbbs##lbs#..",
        "...#bbbbbbbbs#..",
        "...#lbbbbbbs#...",
        "..#lbbsbbbbs#...",
        "..#bbs##sbbbs#..",
        "...##..#bbbss#..",
        ".......#sbs##...",
        "........#s#.....",
        "........#s#.....",
        ".........#......",
        "................",
        "................",
    ]),
    "matte": (((0x1E, 0x18, 0x14), (0x4A, 0x3A, 0x2C), (0x76, 0x5E, 0x46), (0xB0, 0x96, 0x6E)), [
        "................",
        "................",
        "................",
        "....#######.....",
        "...#llllbbs#....",
        "..#llbbbbbss##..",
        "..#lbbbbbbsss#..",
        "..#bbbbbbbsss#..",
        "..#bbbbbbssss#..",
        "..#sbbbbbssss#..",
        "..#ssbbbsssss#..",
        "...#sssssssss#..",
        "....##########..",
        "................",
        "................",
        "................",
    ]),
    # Tongs: green wood, two arms crossing at a peg, jaws top right, handles bottom left.
    # Tapping rod: plain iron, a long bar with a sharpened tip, top right.
    "tongs": (GREEN_WOOD, [
        "......####......",
        ".....#llb#....##",
        ".....#lb#....#b#",
        ".....#bs#....#b#",
        ".....#bs#...#bs#",
        "......#b##llbbs#",
        ".....#b#ll#bs#..",
        "...##lb#lb###...",
        ".##llbs####.....",
        "#llbs###bs#.....",
        "#bs##.#lb#......",
        ".##...#bs#......",
        ".....#lb#.......",
        "....#lbs#.......",
        "....#bs#........",
        ".....##.........",
    ]),
    "tapping_rod": (((0x2E, 0x2C, 0x2C), (0x5E, 0x5A, 0x58), (0x8E, 0x8A, 0x86), (0xC8, 0xC4, 0xBE)), [
        "................",
        "..............#.",
        ".............#l#",
        "............#lb#",
        "...........#lb#.",
        "..........#lb#..",
        ".........#lb#...",
        "........#lb#....",
        ".......#lb#.....",
        "......#lb#......",
        ".....#lb#.......",
        "....#bs#........",
        "...#bs#.........",
        "..#ss#..........",
        "..###...........",
        "................",
    ]),
}


# The smithy. Each sprite: its main material ('#', 's', 'b', 'l'), then its rows. A second material uses 'W' (outline),
# 'u' (shade), 'w' (body) and 'v' (light); 'e' is a ground edge. Stone hammer: a stone head on a stick, flat end left, wedge end right.
# Punch: a short stone spike. Pattern: a flat wooden cut-out of the pick head. Workpiece: a ragged pitted lump (bloom), a
# rough bar (billet), the head's outline in dark iron (unfinished head). Rough head: dark and scaled. Head: bright, with a
# ground edge. Pick: the head on a stick.
SMITHY = {
    "stone_hammer": (STONE, HAFT, [
        ".......###......",
        "......#lll#.....",
        ".....#llbbs#W...",
        "....#lbbbs#uW...",
        "...#lbbbsbvW....",
        "...#bbbsbvbb#...",
        "....#ss#vbbbs#..",
        ".....##W#bbsbs#.",
        ".....WwuW#bsss#.",
        "....WvwW..#ss#..",
        "...WvwW....##...",
        "..WvwW..........",
        ".WvwW...........",
        "WvwW............",
        "WwW.............",
        ".W..............",
    ]),
    "punch": (STONE, WOOD, [
        "................",
        "....########....",
        "....#lllllb#....",
        "....#lbbbbs#....",
        "....#bbbsss#....",
        "....#lbbsbs#....",
        ".....#lbbs#.....",
        ".....#lbbs#.....",
        ".....#lbbs#.....",
        "......#lbs#.....",
        "......#bs#......",
        "......#bs#......",
        "......#bs#......",
        ".......##.......",
        "................",
        "................",
    ]),
    "pick_head_pattern": (WOOD, WOOD, [
        "................",
        "................",
        "................",
        "......####......",
        ".....#llll#.....",
        "...##lbssbl##...",
        "..#llb#..#bbl#..",
        ".#lbbs#..#sbbb#.",
        ".#bsbb####bsbs#.",
        "#lb##sbbbbbs##s#",
        "#b#..######..#b#",
        "#b#..........#s#",
        "##............##",
        "#..............#",
        "................",
        "................",
    ]),
    "workpiece_bloom": (DARK_IRON, WOOD, [
        "................",
        ".....###........",
        "....#llb#.###...",
        "..##lbbs##lbs#..",
        ".#lbbs#sblbbs#..",
        ".#bs##blbs#ss##.",
        "..#sblbbssblbbs#",
        ".##lbbs##sbb#ss#",
        "#llbsbs#blbss##.",
        "#bbs#sblbbsbss#.",
        ".#ssblbbs##ssbs#",
        ".#bssb#sbsbbs##.",
        "..##sssssbss#...",
        "....##bs##ss#...",
        "......##..##....",
        "................",
    ]),
    "workpiece_billet": (DARK_IRON, WOOD, [
        "................",
        "................",
        "................",
        "..........###...",
        "........##llb#..",
        "......##llbbbs#.",
        "....##lblbbsbs#.",
        "..##llbbsbsbss#.",
        ".#llbbbbsbss##..",
        ".#blbsbbss##....",
        ".#sbbsss##......",
        "..#bss##........",
        "...###..........",
        "................",
        "................",
        "................",
    ]),
    "workpiece_unfinished": (DARK_IRON, WOOD, [
        "................",
        "................",
        "................",
        "......####......",
        "....##lblb##....",
        "...#llbbbsbb##..",
        "..#lbsbs##bblb#.",
        ".#lbsbbsssbbsbs#",
        ".#bsbsbbbsbssss#",
        "#lb##ssssss####.",
        "#bs#.######.....",
        "#ss#............",
        ".##.............",
        "................",
        "................",
        "................",
    ]),
    "rough_pick_head": (SCALED_IRON, WOOD, [
        "................",
        "................",
        "................",
        "......####......",
        ".....#lbbl#.....",
        "...##bbssbb##...",
        "..#lbl#..#bsb#..",
        ".#lbbs#..#bbls#.",
        ".#bssb####sbbs#.",
        "#lb##sbssbs##bs#",
        "#b#..######..#s#",
        "#s#..........#s#",
        "##............##",
        "#..............#",
        "................",
        "................",
    ]),
    "pick_head": (BRIGHT_IRON, WOOD, [
        "................",
        "................",
        "................",
        "......####......",
        ".....#leel#.....",
        "...##llbbll##...",
        "..#llb#..#bbl#..",
        ".#elbb#..#sbbl#.",
        ".#lbsb####bsbs#.",
        "#eb##sbbbbs##bl#",
        "#l#..######..#e#",
        "#e#..........#e#",
        "##............##",
        "#..............#",
        "................",
        "................",
    ]),
    "wrought_iron_pick": (FORGED_IRON, WOOD, [
        "..........WW....",
        ".....#####WvW...",
        "...##llbbb#uW...",
        "..#elbbbsll##...",
        ".#ebsssbblbl#...",
        "..#####b#bbsb#..",
        "......Wvu#bbls#.",
        ".....WvwW.#bbs#.",
        "....WvwW..#bbs#.",
        "...WvwW....#bs#.",
        "..WvwW.....#lb#.",
        ".WvwW......#e#..",
        "WvwW.......##...",
        "WwuW............",
        ".WW.............",
        "................",
    ]),
}

# A piece gripped in the tongs' jaws: 'O' its outline, 'h' its heat colour. Laid over the empty tongs.
HELD_LUMP = [(0, 10, "OOO"), (1, 10, "hhhO"), (2, 9, "Ohhh"), (3, 9, "Ohhh"), (4, 9, "OOO")]


def png(path, rows, palette, extra=None):
    key = {"#": palette[0], "s": palette[1], "b": palette[2], "l": palette[3]}
    key.update(extra or {})
    raw = b""
    for row in rows:
        raw += b"\x00"
        for ch in row:
            raw += bytes(key[ch]) + b"\xff" if ch in key else b"\x00\x00\x00\x00"

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def main():
    os.makedirs(OUT, exist_ok=True)
    assert all(len(r) == 16 for r in SORTED) and len(SORTED) == 16
    for metal, palette in PALETTES.items():
        png(os.path.join(OUT, f"sorted_{metal}_ore.png"), SORTED, palette)
    for name, (palette, rows) in PRODUCTS.items():
        assert all(len(r) == 16 for r in rows) and len(rows) == 16, name
        png(os.path.join(OUT, f"{name}.png"), rows, palette)
    for name, (palette, second, rows) in SMITHY.items():
        assert all(len(r) == 16 for r in rows) and len(rows) == 16, name
        png(os.path.join(OUT, f"{name}.png"), rows, palette, {"W": second[0], "u": second[1], "w": second[2], "v": second[3], "e": GROUND_EDGE})
    # The tongs holding a piece, one sprite for each heat state.
    palette, empty = PRODUCTS["tongs"]
    for heat, colour in HEATS.items():
        rows = [list(r) for r in empty]
        for row, col, cells in HELD_LUMP:
            assert all(cell == "." for cell in rows[row][col:col + len(cells)])
            rows[row][col:col + len(cells)] = cells
        outline = tuple(c * 2 // 5 for c in colour)
        png(os.path.join(OUT, f"tongs_{heat}.png"), ["".join(r) for r in rows], palette, {"O": outline, "h": colour})
    # One white pixel block for the pieces drawn in the world, which are tinted by code.
    os.makedirs(MISC, exist_ok=True)
    png(os.path.join(MISC, "white.png"), ["l" * 16] * 16, ((0xFF, 0xFF, 0xFF),) * 4)


if __name__ == "__main__":
    main()
