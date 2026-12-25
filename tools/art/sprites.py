#!/usr/bin/env python3
"""Draws the mod's own placeholder item sprites. Run from the repository root: python3 tools/art/sprites.py

Placeholder style (docs/placeholder-style.md): 16 by 16, a dark outline one step darker than the shade, three tones of the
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


# Materials of the smithy's placeholder sprites: outline, shade, body, light.
GREEN_WOOD = ((0x3A, 0x3C, 0x1E), (0x6E, 0x72, 0x38), (0x9A, 0xA2, 0x52), (0xC8, 0xD0, 0x7C))
STONE = ((0x3A, 0x3A, 0x3A), (0x6A, 0x6A, 0x6A), (0x8E, 0x8E, 0x8E), (0xB8, 0xB8, 0xB8))
WOOD = ((0x3E, 0x2A, 0x14), (0x6A, 0x4E, 0x28), (0x8A, 0x6A, 0x3A), (0xB8, 0x93, 0x5A))
DARK_IRON = ((0x26, 0x22, 0x22), (0x52, 0x4A, 0x48), (0x7C, 0x72, 0x6C), (0xA8, 0xA0, 0x98))
SCALED_IRON = ((0x1C, 0x1A, 0x1A), (0x3A, 0x36, 0x36), (0x52, 0x4C, 0x4A), (0x6E, 0x68, 0x66))
BRIGHT_IRON = ((0x2E, 0x2C, 0x2C), (0x5E, 0x5A, 0x58), (0x8E, 0x8A, 0x86), (0xC8, 0xC4, 0xBE))
GROUND_EDGE = (0xEC, 0xEC, 0xF0)
# The five heat states: Dark is dark iron; the rest are the flat heat colours of the spec.
HEATS = {"dark": (0x7C, 0x72, 0x6C), "red": (0x8A, 0x1A, 0x0A), "orange": (0xF2, 0x7A, 0x1A), "yellow": (0xFF, 0xD2, 0x5A), "white": (0xFF, 0xF6, 0xDC)}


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
        "................",
        "..........##.##.",
        ".........#lb#lb#",
        "..........#b#s#.",
        ".........#lb#s#.",
        "........#lb##s#.",
        ".......#lb#bs#..",
        "......#lb##s#...",
        ".....#lb#ll#....",
        "....#lb##b#.....",
        "...#lb##bs#.....",
        "..#lb#.#bs#.....",
        ".#lb#.#bs#......",
        ".#b#.#bs#.......",
        "..#..#s#........",
        "......#.........",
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
# 'w' (body) and 'v' (light); 'e' is a ground edge. Stone hammer: a stone head on a stick, flat end left, wedge end right.
# Punch: a short stone spike. Pattern: a flat wooden cut-out of the pick head. Workpiece: a ragged pitted lump (bloom), a
# rough bar (billet), the head's outline in dark iron (unfinished head). Rough head: dark and scaled. Head: bright, with a
# ground edge. Pick: the head on a stick.
SMITHY = {
    "stone_hammer": (STONE, WOOD, [
        "................",
        "................",
        "..#########.....",
        ".#llllllllb##...",
        ".#lbbbbbbbbbb##.",
        ".#bbbbbbbbbbsss#",
        ".#bbbbbbbbbss##.",
        ".#ssssssssss#...",
        "..####WvW###....",
        "......WvW.......",
        "......WvW.......",
        "......WwW.......",
        "......WwW.......",
        "......WwW.......",
        "......WwW.......",
        ".......W........",
    ]),
    "punch": (STONE, WOOD, [
        "................",
        "................",
        "..........###...",
        ".........#llb#..",
        "........#lbbbs#.",
        ".......#lbbbs#..",
        "......#lbbbs#...",
        ".....#lbbss#....",
        "....#lbbs##.....",
        "....#bbs#.......",
        "...#bss#........",
        "...#ss#.........",
        "..#s##..........",
        "..##............",
        "................",
        "................",
    ]),
    "pick_head_pattern": (WOOD, WOOD, [
        "................",
        "................",
        "................",
        "................",
        ".....######.....",
        "..###llllll###..",
        ".#llllbbbbbbll#.",
        "#lbbbb#..#bbbbb#",
        "#bbbbb#..#bbbbs#",
        ".##bbbbbbbbss##.",
        "...##########...",
        "................",
        "................",
        "................",
        "................",
        "................",
    ]),
    # The bar pattern: a wooden board cut with six squares. Placeholder for the new anvil loop.
    "bar_pattern": (WOOD, WOOD, [
        "................",
        "................",
        "................",
        ".##############.",
        "#llllllllllllll#",
        "#lb##bb##bb##bb#",
        "#bb#.bb#.bb#.bb#",
        "#bbbbbbbbbbbbbs#",
        "#bb##bb##bb##bs#",
        "#bb#.bb#.bb#.bs#",
        "#bbbbbbbbbbssss#",
        ".##############.",
        "................",
        "................",
        "................",
        "................",
    ]),
    # A bar: a flat square billet, 32 units of one metal. An offcut: the ragged piece a break leaves.
    "bar": (DARK_IRON, WOOD, [
        "................",
        "................",
        "................",
        "................",
        "...##########...",
        "..#llllllllbb#..",
        "..#lbbbbbbbbs#..",
        "..#lbbbbbbbbs#..",
        "..#bbbbbbbbss#..",
        "..#bbbbbbbsss#..",
        "..#bsssssssss#..",
        "...##########...",
        "................",
        "................",
        "................",
        "................",
    ]),
    "offcut": (DARK_IRON, WOOD, [
        "................",
        "................",
        "................",
        "................",
        "......####......",
        "....##lllb#.....",
        "...#llbbbbb##...",
        "...#lbbbbbbbs#..",
        "....#bbbbbbss#..",
        "....#bbbbsss#...",
        ".....#bsss##....",
        "......####......",
        "................",
        "................",
        "................",
        "................",
    ]),
    "workpiece_bloom": (DARK_IRON, WOOD, [
        "................",
        "................",
        ".....##.###.....",
        "....#lb#lbb##...",
        "..##lbbbbb#bs#..",
        ".#llb#bbbbbbbs#.",
        ".#lbbbbbb#bbss#.",
        "..#bbbbbbbbbbs#.",
        ".#lb#bbbbbb#ss#.",
        ".#bbbbb#bbbbss#.",
        ".#sbbbbbbbsbs#..",
        "..#ssb#bbssss#..",
        "...##ssss#s##...",
        ".....####.#.....",
        "................",
        "................",
    ]),
    "workpiece_billet": (DARK_IRON, WOOD, [
        "................",
        "................",
        "................",
        "................",
        "................",
        "..############..",
        ".#llllllllbbbb#.",
        ".#lbbbbbbbbbbs#.",
        ".#bbbbbbbbbbss#.",
        ".#bssbbbbsssss#.",
        "..############..",
        "................",
        "................",
        "................",
        "................",
        "................",
    ]),
    "workpiece_unfinished": (DARK_IRON, WOOD, [
        "................",
        "................",
        "................",
        "................",
        ".....#######....",
        "..###llllbbb##..",
        ".#llbbbbbbbbbb#.",
        "#lbbbbbbbbbbbbs#",
        "#bbbbbbbbbbbsss#",
        ".##bbbbbbssss##.",
        "...###########..",
        "................",
        "................",
        "................",
        "................",
        "................",
    ]),
    "rough_pick_head": (SCALED_IRON, WOOD, [
        "................",
        "................",
        "................",
        "................",
        ".....######.....",
        "..###bblbbs###..",
        ".#bblbbbsbbblb#.",
        "#bsbbb#..#bbsbb#",
        "#bbblb#..#lbbbs#",
        ".##sbbbbbbbss##.",
        "...##########...",
        "................",
        "................",
        "................",
        "................",
        "................",
    ]),
    "pick_head": (BRIGHT_IRON, WOOD, [
        "................",
        "................",
        "................",
        "................",
        ".....######.....",
        "..###llllll###..",
        ".#llllbbbbbbll#.",
        "#ebbbb#..#bbbbe#",
        "#ebbbb#..#bbbse#",
        ".##eeeeeeeeee##.",
        "...##########...",
        "................",
        "................",
        "................",
        "................",
        "................",
    ]),
    "wrought_iron_pick": (BRIGHT_IRON, WOOD, [
        "................",
        "....########....",
        "...#lllllllb#...",
        "....#####Wbbs#..",
        "........WvW#bs#.",
        ".......WvW.#bs#.",
        "......WvW..#bs#.",
        ".....WvW...#ss#.",
        "....WvW.....##..",
        "...WvW..........",
        "..WvW...........",
        ".WvW............",
        ".WW.............",
        "................",
        "................",
        "................",
    ]),
}

# A piece gripped in the tongs' jaws: 'O' its outline, 'h' its heat colour. Laid over the empty tongs.
HELD_LUMP = [(0, 10, "OOOO"), (1, 9, "OhhhhO"), (2, 9, "OhhhhO"), (3, 10, "OOOO")]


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
        png(os.path.join(OUT, f"{name}.png"), rows, palette, {"W": second[0], "w": second[2], "v": second[3], "e": GROUND_EDGE})
    # The tongs holding a piece, one sprite for each heat state.
    palette, empty = PRODUCTS["tongs"]
    for heat, colour in HEATS.items():
        rows = [list(r) for r in empty]
        for row, col, cells in HELD_LUMP:
            rows[row][col:col + len(cells)] = cells
        outline = tuple(c * 2 // 5 for c in colour)
        png(os.path.join(OUT, f"tongs_{heat}.png"), ["".join(r) for r in rows], palette, {"O": outline, "h": colour})
    # One white pixel block for the pieces drawn in the world, which are tinted by code.
    os.makedirs(MISC, exist_ok=True)
    png(os.path.join(MISC, "white.png"), ["l" * 16] * 16, ((0xFF, 0xFF, 0xFF),) * 4)


if __name__ == "__main__":
    main()
