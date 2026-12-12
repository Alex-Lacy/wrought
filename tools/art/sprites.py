#!/usr/bin/env python3
"""Draws the mod's own placeholder item sprites. Run from the repository root: python3 tools/art/sprites.py

Placeholder style (docs/placeholder-style.md): 16 by 16, a dark outline one step darker than the shade, three tones of the
material, light from the top left, nothing copied from vanilla. Needs only the standard library.
"""
import os
import struct
import zlib

OUT = "src/main/resources/assets/wrought/textures/item"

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
    # Smith's tools in plain iron. Tongs: two arms crossing at a rivet, jaws top right, handles bottom left.
    # Tapping rod: a long bar with a sharpened tip, top right.
    "tongs": (((0x2E, 0x2C, 0x2C), (0x5E, 0x5A, 0x58), (0x8E, 0x8A, 0x86), (0xC8, 0xC4, 0xBE)), [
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


def png(path, rows, palette):
    key = {"#": palette[0], "s": palette[1], "b": palette[2], "l": palette[3]}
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


if __name__ == "__main__":
    main()
