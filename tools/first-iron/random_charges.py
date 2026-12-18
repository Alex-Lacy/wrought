"""The random charges of technical test 4, for the Java run (spec section 17).

Writes the charges that test4.py draws, without solving them, so the Java run smelts the same charges from the same
generator. Seed i gives one charge: 1 to 12 pieces, roast counts 0 to 3, 1 to 4.5 charcoal per ore inside the
24-measure limit, a fifth of them with scrap.

    python3 random_charges.py iron 10000 0 > charges_iron.json       # 10,000 charges of the 15 iron ores
    python3 random_charges.py all 2000 100000 > charges_all.json     # 2,000 charges from all 39 ore types
"""
import json, os, random, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ORE_DIR = os.path.join(HERE, "..", "..", "src", "main", "resources", "data", "wrought", "wrought", "ore_type")
ALL = sorted(f[:-5] for f in os.listdir(ORE_DIR))
IRON = ["bog_iron", "limonite", "clean_hematite", "noric_siderite", "clay_ironstone", "laterite_iron", "banded_hematite",
        "banded_magnetite", "shield_magnetite", "granite_magnetite", "ironsand", "basalt_titanomagnetite",
        "red_bed_hematite", "manganese_nodule", "pyrite_iron"]


def one(i, pool):
    # The draws are in test4.py's order: pieces, each piece's ore and roast count, scrap, charcoal.
    rnd = random.Random(i)
    n = rnd.randint(1, 12)
    ores = [(rnd.choice(pool), rnd.choice((0, 0, 1, 1, 2, 3))) for _ in range(n)]
    scrap = {"FE": rnd.uniform(0.2, 2.0), "C": rnd.uniform(0, 0.05)} if rnd.random() < 0.2 else None
    char = max(1, min(round(n * rnd.uniform(1.0, 4.5)), 24 - n - (1 if scrap else 0)))
    return {"i": i, "ores": [{"ore": o, "roasts": r} for o, r in ores], "charcoal": char, "scrap": scrap}


if __name__ == "__main__":
    mode, count, start = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
    pool = IRON if mode == "iron" else ALL
    json.dump({"pool": mode, "ores": len(pool), "start": start, "charges": [one(i, pool) for i in range(start, start + count)]}, sys.stdout)
