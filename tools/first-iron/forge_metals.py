"""Wrought Milestone 1: metal kinds on the anvil (reference). An addition to forge_rule.py, which is unchanged.

    python3 forge_metals.py        # self-test, writes forge_metals_fixtures.json beside this file

A bloom from the bloomery carries a kind (by its carbon) and traits. They choose the working table the blow rule
uses, add two rules in front of the blow, set the tool's worth, and the bloom's size chooses its layout.
"""
import json, random
import forge_rule as F

KINDS = {
    # budget: units one blow may move. burn_c: where the piece burns in the fire. sparks_c: where it starts to spark.
    # Hard steel must never see a white heat: it burns where white begins, so yellow is its top heat and a white
    # blow moves no more than a yellow one.
    "bloomery_iron": {"budget": {"dark": 0, "red": 2, "orange": 4, "yellow": 6, "white": 8}, "cold_states": ("dark",), "burn_c": 1450, "sparks_c": 1400},
    "steely_iron":   {"budget": {"dark": 0, "red": 1, "orange": 3, "yellow": 5, "white": 7}, "cold_states": ("dark",), "burn_c": 1400, "sparks_c": 1350},
    "hard_steel":    {"budget": {"dark": 0, "red": 0, "orange": 2, "yellow": 4, "white": 4}, "cold_states": ("dark", "red"), "burn_c": 1300, "sparks_c": 1260},
}
HOT_SHORT_STATES = ("red", "orange")   # sulfurous iron crumbles when struck at these heats
HOT_SHORT_LOSS = 1
FINE_DURABILITY = {("pick_head", "bloomery_iron"): 400, ("pick_head", "steely_iron"): 500, ("pick_head", "hard_steel"): 560}
TRAIT_EIGHTHS = {"phosphoric": 9, "cold_short": 7, "sulfurous": 6}   # durability times 9/8, 7/8, 6/8


def table(kind, traits=()):
    """The working table for forge_rule.blow: bloomery iron's, changed by the kind and the traits."""
    t = dict(F.IRON)
    t["name"] = kind
    t["budget"] = dict(KINDS[kind]["budget"])
    t["cold_states"] = KINDS[kind]["cold_states"]
    t["burn_c"] = KINDS[kind]["burn_c"]
    t["sparks_c"] = KINDS[kind]["sparks_c"]
    t["cold_blows_to_crack"] = 1 if ("phosphoric" in traits or "cold_short" in traits) else F.IRON["cold_blows_to_crack"]
    t["hot_short"] = "sulfurous" in traits
    return t


def blow(p, kind, cx, cy, fwd, state, punch_held=False, metal=None, moves=None, free=False):
    """forge_rule.blow with two rules in front of it.
    1. A state in the table's cold_states is struck as dark, unless the piece is still a bloom (a bloom below its
       slag heat crumbles, as before).
    2. Hot short: a piece that is not a bloom, struck at red or orange, loses 1 unit from under the hammer and
       nothing else happens. A miss, a gap or a blow on a raw bloom is still a miss, a gap or raw.
    """
    metal = metal or table("bloomery_iron")
    moves = [] if moves is None else moves
    if not F.is_bloom(p):
        if state in metal["cold_states"]:
            state = "dark"
        elif metal["hot_short"] and state in HOT_SHORT_STATES:
            ev, _ = F.preview(p, kind, cx, cy, fwd, state, punch_held, metal, free)
            if ev in (["miss"], ["gap"], ["raw"]):
                return ev
            p["blows"] += 1
            p["cold"] = 0
            lost = F.lose_from_tallest(p["g"], F.brush_face(p["g"], cx, cy), HOT_SHORT_LOSS)
            return F._regrade(p, ["hot_short", ("lost", lost)])
    return F.blow(p, kind, cx, cy, fwd, state, punch_held, metal, moves, free)


def preview(p, kind, cx, cy, fwd, state, punch_held=False, metal=None, free=False):
    moves = []
    return blow(F.copy_piece(p), kind, cx, cy, fwd, state, punch_held, metal, moves, free), moves


def durability(p, kind, traits=()):
    """forge_rule.durability with the kind's Fine figure, then each trait's eighths, rounded down at each step."""
    gr, pat = p["grade"], p["pattern"]
    if gr is None:
        return None
    base = FINE_DURABILITY[(pat["name"], kind)]
    if p["crack"]:
        d = base * F.GRADE_SIXTEENTHS["rough"] // 16 * F.CRACK_FOURTHS // 4
    else:
        d = base * F.GRADE_SIXTEENTHS[gr] // 16
        if F.finish(p["heats"], pat) == "bright":
            d = d * F.BRIGHT_EIGHTHS // 8
    for t in sorted(traits):
        d = d * TRAIT_EIGHTHS[t] // 8
    return d


# ---- a bloom of any size --------------------------------------------------------------------------------------

def _cells():
    """The feel-check bloom's 26 cells, tallest first, then nearest the middle, then by row and column."""
    cs = [(x, y) for y in range(F.H) for x in range(F.W) if F.BLOOM_H[y][x] != "."]
    return sorted(cs, key=lambda c: (-int(F.BLOOM_H[c[1]][c[0]]), abs(2 * c[0] - 11) + abs(2 * c[1] - 8), c[1], c[0]))


def _share(total, weights, cap):
    """Whole numbers that add to total, in proportion to the weights (largest remainder, earlier cell first), none
    above cap; what a capped cell cannot hold goes to the next cells in order."""
    s = sum(weights)
    raw = [total * w / s for w in weights]
    out = [int(r) for r in raw]
    order = sorted(range(len(raw)), key=lambda i: (-(raw[i] - out[i]), i))
    for i in order[:total - sum(out)]:
        out[i] += 1
    spill = 0
    for i in range(len(out)):
        if out[i] > cap:
            spill += out[i] - cap; out[i] = cap
    i = 0
    while spill and i < len(out):
        add = min(cap - out[i], spill)
        out[i] += add; spill -= add; i += 1
    return out


def bloom_cells(metal):
    return min(26, max(4, int(round(metal * 26 / 98))))


def bloom_of(metal, slag):
    """A bloom of `metal` units with `slag` units of slag. 98 and 45 give the feel-check bloom exactly."""
    cs = _cells()[:bloom_cells(metal)]
    hs = _share(metal, [int(F.BLOOM_H[y][x]) for x, y in cs], F.HMAX)
    ss = _share(min(slag, 3 * len(cs)), [int(F.BLOOM_SLAG[y][x]) for x, y in cs], 3)
    g = F.new_grid()
    for (x, y), h, s in zip(cs, hs, ss):
        g["h"][y][x] = h
        g["slag"][y][x] = s if h else 0
    return {"g": g, "slag0": F.total(g, "slag"), "pattern": None, "crack": False, "cold": 0,
            "scale_due": False, "heats": 0, "blows": 0, "grade": None}


# ---- fixtures -------------------------------------------------------------------------------------------------

TABLES = [("bloomery_iron", ()), ("steely_iron", ()), ("hard_steel", ()), ("bloomery_iron", ("phosphoric",)),
          ("bloomery_iron", ("sulfurous",)), ("hard_steel", ("phosphoric", "sulfurous")), ("steely_iron", ("phosphoric",)),
          ("bloomery_iron", ("cold_short",))]


def _cases():
    rnd = random.Random(20261218)
    dirs = [(1, 0), (-1, 0), (0, 1), (0, -1)]
    out = []
    for n, (kind, traits) in enumerate(TABLES * 3):
        t = table(kind, traits)
        size = [(98, 45), (60, 37), (105, 82), (30, 9), (98, 29), (12, 4), (80, 50)][n % 7]
        p = bloom_of(*size)
        as_billet = n >= len(TABLES)
        if as_billet:
            for row in p["g"]["slag"]:
                row[:] = [0] * F.W
        case = {"name": "metals_%02d_%s%s" % (n, kind, "".join("_" + x for x in traits)), "kind": kind, "traits": list(traits),
                "bloom_of": list(size), "billet": as_billet, "initial": F.snapshot(p), "steps": []}
        if as_billet:
            F.set_pattern(p, F.PICK_HEAD)
            case["steps"].append({"op": "set_pattern", "pattern": "pick_head", "events": [], "after": F.snapshot(p)})
        for i in range(16):
            if i % 5 == 0:
                st = rnd.choice(["orange", "yellow", "white"])
                F.leave_fire(p, st)
                case["steps"].append({"op": "leave_fire", "state": st, "events": [], "after": F.snapshot(p)})
            state = rnd.choice(["dark", "red", "orange", "yellow", "white", "yellow", "white"] if as_billet else ["yellow", "white", "white", "orange"])
            live = [c for c in F.ALL if p["g"]["h"][c[1]][c[0]] > 0]
            bx, by = rnd.choice(live) if live else (5, 4)
            cx, cy = bx + rnd.randint(-1, 1), by + rnd.randint(-1, 1)
            k, fwd = rnd.choice(["face", "face", "peen"]), rnd.choice(dirs)
            punch_held = as_billet and rnd.random() < 0.2
            before = F.total(p["g"], "h")
            pre = preview(p, k, cx, cy, fwd, state, punch_held, t)
            moves = []
            ev = blow(p, k, cx, cy, fwd, state, punch_held, t, moves)
            assert pre == (ev, moves), "the preview must be the blow"
            lost = sum(e[1] for e in ev if isinstance(e, tuple) and e[0] in ("lost", "scale", "punch"))
            assert F.total(p["g"], "h") == before - lost
            case["steps"].append({"op": "blow", "kind": k, "cx": cx, "cy": cy, "fwd": list(fwd), "state": state, "punch_held": punch_held,
                                  "free": False, "moves": [list(m) for m in moves],
                                  "events": [list(e) if isinstance(e, tuple) else e for e in ev], "after": F.snapshot(p)})
        case["durability"] = durability(p, kind, traits)
        out.append(case)
    return out


if __name__ == "__main__":
    b = bloom_of(98, 45)
    assert F.snapshot(b) == F.snapshot(F.bloom()), "98 and 45 must give the feel-check bloom"
    for m in range(8, 106):
        for share in (0.30, 0.46, 0.62, 0.78):
            s = min(3 * bloom_cells(m), int(round(m * share)))
            q = bloom_of(m, s)
            assert F.total(q["g"], "h") == m and F.total(q["g"], "slag") == s, (m, s)
            assert all(0 <= v <= F.HMAX for row in q["g"]["h"] for v in row)
            assert all((q["g"]["slag"][y][x] == 0) or q["g"]["h"][y][x] > 0 for x, y in F.ALL)
            assert F.is_bloom(q)
    # a Fine, bright pick of each kind
    p = F.piece_from_rows([r.replace("X", "2").replace("E", "o") for r in F.PICK_HEAD["rows"]])
    F.set_pattern(p, F.PICK_HEAD); p["heats"] = 2
    assert p["grade"] == "fine", p["grade"]
    assert [durability(p, k) for k in KINDS] == [450, 562, 630]
    assert durability(p, "bloomery_iron", ("phosphoric",)) == 506 and durability(p, "bloomery_iron", ("sulfurous",)) == 337
    assert durability(p, "bloomery_iron", ("cold_short",)) == 393
    cases = _cases()
    kinds = {}
    for c in cases:
        for s in c["steps"]:
            for e in s["events"]:
                kinds[e if isinstance(e, str) else e[0]] = kinds.get(e if isinstance(e, str) else e[0], 0) + 1
    assert "hot_short" in kinds and "crack" in kinds and "cold" in kinds, kinds
    with open(__file__.replace("forge_metals.py", "forge_metals_fixtures.json"), "w") as f:
        json.dump({"kinds": KINDS, "fine_durability": {"%s/%s" % k: v for k, v in FINE_DURABILITY.items()},
                   "trait_eighths": TRAIT_EIGHTHS, "bloom_sizes": {"%d_%d" % (m, s): F.snapshot(bloom_of(m, s))
                   for m, s in ((98, 45), (60, 37), (105, 82), (30, 9), (98, 29), (12, 4), (80, 50), (8, 2), (50, 23), (98, 76))},
                   "cases": cases}, f, separators=(",", ":"))
    print("cases", len(cases), "steps", sum(len(c["steps"]) for c in cases), "events", kinds)
    for m, s in ((30, 9), (60, 37), (105, 82)):
        q = bloom_of(m, s); print(m, s); print("\n".join(F.rows(q["g"])[2:7])); print("\n".join(F.slag_rows(q["g"])[2:7]))
