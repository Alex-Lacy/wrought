"""Technical test 4 (Python side): random charges, for stable answers, mass balance and time."""
import os, sys, random, time, json
os.environ["OMP_NUM_THREADS"] = "1"
sys.argv = [sys.argv[0], "/home/user/ref"] + sys.argv[1:]
import bloomery_rule as R
from multiprocessing import Pool
N = int(sys.argv[2]) if len(sys.argv) > 2 else 400
MODE = sys.argv[3] if len(sys.argv) > 3 else "both"
START = int(sys.argv[4]) if len(sys.argv) > 4 else 0
ALL = sorted(f[:-5] for f in os.listdir(R.ORE_DIR))
IRON = ["bog_iron", "limonite", "clean_hematite", "noric_siderite", "clay_ironstone", "laterite_iron", "banded_hematite",
        "banded_magnetite", "shield_magnetite", "granite_magnetite", "ironsand", "basalt_titanomagnetite",
        "red_bed_hematite", "manganese_nodule", "pyrite_iron"]
LADDER_B = [(7, 1.0), (8, 1.0), (8, 1.01), (8, 0.99), (9, 1.03), (9, 0.97)]

def one(i):
    rnd = random.Random(i)
    pool = IRON if (i % 2 == 0 or MODE == "iron") else ALL
    n = rnd.randint(1, 12)
    ores = [(rnd.choice(pool), rnd.choice((0, 0, 1, 1, 2, 3))) for _ in range(n)]
    scrap = {"FE": rnd.uniform(0.2, 2.0), "C": rnd.uniform(0, 0.05)} if rnd.random() < 0.2 else None
    # a smelt holds 24 measures at most: ore, charcoal and scrap together
    char = max(1, min(round(n * rnd.uniform(1.0, 4.5)), 24 - n - (1 if scrap else 0)))
    try:
        pieces = [R.roast(R.raw_piece(o), r) if r else R.raw_piece(o) for o, r in ores]
    except Exception as ex:
        return {"i": i, "iron_only": (i % 2 == 0 or MODE == "iron"), "error": "roast " + repr(ex)[:80], "ores": ores}
    out = {"i": i, "iron_only": (i % 2 == 0 or MODE == "iron"), "n": n, "c": char / n, "ores": ores}
    try:
        t0 = time.time(); a = R.smelt(pieces, char, scrap); out["t"] = time.time() - t0
        b = R.smelt(pieces, char, scrap, ladder=LADDER_B)
    except Exception as ex:
        out["error"] = repr(ex)[:120]; return out
    out["failed"] = a["failed"]; out["tries"] = a["tries"]; out["failed_b"] = b["failed"]
    els = set(a["charged"]) - {"O"}
    out["elements"] = len(els)
    if not a["failed"]:
        tot = {}
        for k in ("bloom", "cast", "slag_el", "solids", "matte", "fume"):
            R.add(tot, {e: v for e, v in a[k].items() if e not in ("O", "C")})
        unm = 0.0
        bal = max(abs(tot.get(e, 0) - a["charged"][e]) / max(a["charged"][e], 1e-9) for e in els if e != "C")
        out["balance"] = bal
        out["worst_el"] = max((abs(tot.get(e, 0) - a["charged"][e]) / max(a["charged"][e], 1e-9), e) for e in els if e != "C")[1]
    if not a["failed"] and not b["failed"]:
        m = R.grams(a["charged"])
        out["diff"] = max(abs(R.grams(a[k]) - R.grams(b[k])) for k in ("bloom", "cast", "matte")) / m
        ga, gb = R.game(a), R.game(b)
        out["same_game"] = all(ga[k] == gb[k] for k in ("kind", "slag", "beads", "lumps", "traits", "why")) and len(ga["blooms"]) == len(gb["blooms"])
        out["units"] = (ga["iron_out"], gb["iron_out"])
    return out

if __name__ == "__main__":
    with Pool(4) as p:
        res = list(p.imap_unordered(one, range(START, START + N), chunksize=4))
    json.dump(res, open(f"test4_results_{MODE}_{START}.json", "w"), default=float)
    for name, sel in (("iron ores only", [r for r in res if r["iron_only"]]), ("any of the 39 ores", [r for r in res if not r["iron_only"]])):
        if not sel: continue
        ok = [r for r in sel if "error" not in r]
        err = [r for r in sel if "error" in r]
        failed = [r for r in ok if r["failed"]]
        good = [r for r in ok if not r["failed"]]
        ts = sorted(r["t"] for r in ok)
        both = [r for r in good if "diff" in r]
        print(f"{name}: {len(sel)} charges; errors {len(err)}; failed solves {len(failed)}; needed the ladder {sum(r['tries'] > 1 for r in good)}; "
              f"time median {ts[len(ts)//2]:.2f}s p95 {ts[int(len(ts)*0.95)]:.2f}s max {ts[-1]:.2f}s; elements up to {max(r['elements'] for r in ok)}")
        print(f"   mass balance worst {max(r['balance'] for r in good):.2e}; second start differs by more than 1% of the charge in {sum(r['diff'] > 0.01 for r in both)} of {len(both)}; "
              f"different game result in {sum(not r['same_game'] for r in both)}")
        for r in err[:5]: print("   error:", r["error"], r["ores"])
        for r in [r for r in both if not r["same_game"]][:6]: print("   differs:", r["i"], round(r["c"], 2), r["ores"], r["units"], round(r["diff"], 4))
        for r in sorted(good, key=lambda r: -r["balance"])[:3]: print("   balance:", r["i"], f"{r['balance']:.2e}", r["worst_el"])
