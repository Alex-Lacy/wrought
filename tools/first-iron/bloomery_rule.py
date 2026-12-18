"""Wrought Milestone 1: the bloomery rule (reference). Minecraft-free.

    python3 bloomery_rule.py <folder holding hearth/, smelting/, roasting/ and ore-types/>   # self-test and fixtures

One smelt is worked out once, when the burn ends, from what was charged. Nothing here names an ore or a metal:
every piece is a bag of minerals with a porosity, and the general solver (hearth/equilibrium.py) answers.

  1. FIRE       how reducing the gas is, from charcoal per ore            -> fire_ratio(c), the CO2/CO the solve is open to
  2. REDUCTION  how far each piece reduced, from its pores and the fire   -> reacted_share(): the share that reacts at all
  3. SOLVE      the reacted share of the whole charge, open to that gas   -> metal, slag, solids, matte, fume
  4. CARBON     carbon the metal takes up, from the fire and the slag     -> a closed solve of the metal: solid or liquid
  5. SLAG       how runny the slag is (viscosity of the solver's slag)    -> how much slag stays in the bloom

The unreacted share of each piece joins the slag as it is (its iron as FeO). The liquid part of the metal is cast
iron: it runs into the pit with the slag and is lost to the smith in this milestone.
"""
import sys, os, json, math

# ---- the reference chemistry (not part of the rule) -----------------------------------------------------------
REF = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 and not sys.argv[1].startswith("-") else "/mnt/project-files/wrought"
sys.path.insert(0, os.path.join(REF, "hearth")); sys.path.insert(1, os.path.join(REF, "hearth", "alloysim"))
sys.path.insert(0, os.path.join(REF, "smelting"))
_a = sys.argv; sys.argv = [_a[0]]
import bloomery as B            # porosity and the shrinking-core kinetics
sys.argv = _a
import thermo as TH, equilibrium as EQ, properties as PR
RP = B.RP
ORE_DIR = os.path.join(REF, "ore-types", "data", "wrought", "wrought", "ore_type")

# ---- numbers (Balance owns these) -----------------------------------------------------------------------------
HEARTH_C = 1250.0        # the hearth with the bellows on
ZONE_C = 1100.0          # where reduction happens, above the hearth
ZONE_HOURS = 0.9         # furnace time a piece spends there; the burn stands for it
ORE_G = 100.0            # model mass of one piece of raw ore, in grams
CHAR_KG_PER_ORE = 0.5    # one charcoal weighs half an ore piece: 2 charcoal per ore is the classic 1:1 charge
FIRE_A, FIRE_B = 0.38, 0.42      # CO2/CO = A * exp(-B * c), c = charcoal per ore piece
CARBON_AT_2 = 0.10       # wt% carbon taken up at c = 2 beside a slag of FEO_NEUTRAL
CARBON_DOUBLING = 2.2    # carbon doubles this many times for each extra charcoal per ore
FEO_NEUTRAL, FEO_HALVING = 45.0, 15.0   # each 15 points more FeO in the slag halves the carbon
CARBON_MAX = 4.5
ROAST_C, ROAST_HOURS = 750.0, 25.0      # one roast: a campfire cook or one kiln turn
UNIT_G = 0.6             # grams of metal to one anvil unit
BLOOM_FULL = 98          # metal units in a full bloom
BLOOM_MERGE = 8          # a last piece smaller than this stays on the bloom before it
SOLVE_MOL = 20.0         # every solve is scaled to this many moles (the solver's tolerances are absolute)
SLAG_SHARE = [(0.3, 0.30), (1.5, 0.46), (8.0, 0.62), (float("inf"), 0.78)]   # slag viscosity (Pa s) below -> slag per metal unit
SOFT_MAX_C, STEELY_MAX_C = 0.25, 0.80   # wt% carbon: bloomery iron, steely iron, hard steel
PHOSPHORIC_P = 0.30      # wt% P in the bloom: phosphoric from here
COLD_SHORT_P = 0.60      # wt% P in the bloom: cold-short above this
LUMPS_SHARE = 0.60       # the slag shows lumps of unreduced ore when less of the charge than this reduced
FLAME_STARVED, FLAME_RICH = 1.5, 3.0   # charcoal per ore: under the first the flame is starved, over the second rich
SULFUROUS_MATTE = 0.05   # matte beside the bloom, as a share of the bloom's mass
BEADS_SHARE = 0.05       # share of the charged iron that ran as cast iron before the slag shows beads
PALE_FEO, RUNNY_VISC, STIFF_VISC = 25.0, 0.3, 1.5
SCRAP_PIECE_G = 60.0                                      # grams of scrap metal that count as one ore piece in the ratio
WHY_LEAN, WHY_UNREDUCED = 0.40, 0.70   # for the log's one line
TRAIT_SULFUR = 0.1       # wt% S in the piece as it is now: sulfurous, fuming on the fire, and not yet roasted through
ROAST_MAX = 4            # most roasts one stay on the campfire gives
TRAIT_PHOSPHORUS = 0.5   # P as a percent of the piece's iron
TRAIT_MANGANESE = 3.0    # Mn as a percent of the piece's iron
TRAIT_FLINTY = 0.36      # silica, alumina and titania, less lime, magnesia and manganese oxide, per unit of iron, by mass
TRAIT_FLUXING = 0.50     # lime, magnesia and manganese oxide per unit of silica, alumina and titania, by mass
TRAIT_TIGHT = 0.10       # share of the piece one roast adds to what reduces, at the sound charge
TRAIT_DENSE = 0.70       # share of the piece that reduces at the sound charge, even after one roast
SULFIDE_SHARE = 0.20     # matte as a share of slag plus matte before the slag block is a sulfide slag

OXIDE = {"FE": "FEO", "SI": "SIO2", "AL": "ALO1.5", "MN": "MNO", "CA": "CAO", "MG": "MGO", "P": "PO2.5", "TI": "TIO2"}
SLAG_NAME = {"FEO": "iron_oxide", "FEO1.5": "iron_oxide", "SIO2": "silica", "ALO1.5": "alumina", "MNO": "manganese_oxide",
             "CAO": "lime", "MGO": "magnesia", "PO2.5": "phosphate", "TIO2": "titania"}
OXIDE_G = {"FEO": 71.85, "FEO1.5": 79.85, "SIO2": 60.08, "ALO1.5": 50.98, "MNO": 70.94, "CAO": 56.08, "MGO": 40.30,
           "PO2.5": 70.97, "TIO2": 79.87}


def fire_ratio(c):
    return FIRE_A * math.exp(-FIRE_B * c)


def gas_strength(c):
    return max(0.0, min(1.0, (c * CHAR_KG_PER_ORE - 0.3) / 0.7))


def carbon_uptake(c, feo_pct):
    w = CARBON_AT_2 * 2.0 ** (CARBON_DOUBLING * (c - 2.0)) * 2.0 ** ((FEO_NEUTRAL - feo_pct) / FEO_HALVING)
    return max(0.01, min(CARBON_MAX, w))


def flame(c):
    """What stands at the shaft top while it burns. It tells the fire, not the result."""
    return "starved" if c < FLAME_STARVED else ("rich" if c > FLAME_RICH else "reducing")


# ---- pieces -----------------------------------------------------------------------------------------------------

def raw_piece(ore_name):
    comp = json.load(open(os.path.join(ORE_DIR, ore_name + ".json")))["minerals"]
    s = sum(comp.values())
    comp = {m: w / s for m, w in comp.items()}
    mol = {m: n * ORE_G / 100.0 for m, n in RP.to_mol(comp).items()}
    return {"ore": ore_name, "roasts": 0, "comp": comp, "mol0": dict(mol), "mol": mol, "phi": B.initial_porosity(mol)}


def roast(p, times=1):
    """One roast is ROAST_HOURS at ROAST_C in the roasting model. The piece keeps its outside size, so what leaves
    becomes pores."""
    mol, _ = RP.run(p["comp"], ROAST_C, ROAST_HOURS * (p["roasts"] + times))
    q = dict(p)
    q["mol"] = {m: n * ORE_G / 100.0 for m, n in mol.items()}
    q["phi"] = B.porosity(p["mol0"], q["mol"])
    q["roasts"] = p["roasts"] + times
    return q


def elements_of(mol):
    raw = B.elements(mol)
    e = {k.upper(): v for k, v in raw.items() if k not in ("H", "C")}
    # carbonate and hydrate oxygen leaves as CO2 and H2O on the way down
    e["O"] = e.get("O", 0) - 2 * raw.get("C", 0) - 0.5 * raw.get("H", 0)
    return {k: v for k, v in e.items() if v > 1e-12}


def reacted_share(p, c):
    """Share of a piece that reduces: the shrinking-core rule for each oxide mineral, weighted by its oxygen."""
    num = den = 0.0
    for m, n in p["mol"].items():
        f = TH.parse(RP.FORM[m].upper())
        o = f.get("O", 0) * n
        if n <= 0 or o <= 0 or m in B.ROCK or not (set(f) & set(TH.METAL_ELEMENTS) - {"C", "P", "S"}):
            continue
        num += B.reduced_share(m, p["phi"], ZONE_C, ZONE_HOURS, gas_strength(c)) * o
        den += o
    return num / den if den else 1.0


def ore_traits(p):
    """Plain traits for the ore tooltip, worked out from what the piece holds now."""
    e = elements_of(p["mol"])
    g = {k: v * TH.AM[k] for k, v in e.items()}
    fe = g.get("FE", 0) or 1e-9
    out = []
    if sulfur_pct(p) >= TRAIT_SULFUR: out.append("sulfurous")
    acid = g.get("SI", 0) * 60.08 / 28.086 + g.get("AL", 0) * 101.96 / 53.96 + g.get("TI", 0) * 79.87 / 47.87
    basic = g.get("CA", 0) * 56.08 / 40.08 + g.get("MG", 0) * 40.30 / 24.305 + g.get("MN", 0) * 70.94 / 54.94
    if (acid - basic) / fe >= TRAIT_FLINTY: out.append("flinty")
    if acid > 0 and basic / acid >= TRAIT_FLUXING: out.append("fluxing")
    after = reacted_share(roast(p), 2.0)
    if after - reacted_share(p, 2.0) >= TRAIT_TIGHT: out.append("tight")
    elif after < TRAIT_DENSE: out.append("dense")
    if 100 * g.get("MN", 0) / fe >= TRAIT_MANGANESE: out.append("manganese")
    if 100 * g.get("P", 0) / fe >= TRAIT_PHOSPHORUS: out.append("phosphoric")
    return out


def sulfur_pct(p):
    g = {k: v * TH.AM[k] for k, v in elements_of(p["mol"]).items()}
    return 100 * g.get("S", 0) / (sum(g.values()) or 1e-9)


def roasts_to_finish(p):
    """How many roasts the campfire gives the piece before it drops off: one, and for a sulfurous piece as many as
    bring its sulfur under TRAIT_SULFUR (ROAST_MAX at most). 0 = roasted through: the campfire refuses it."""
    if p["roasts"] >= 1 and sulfur_pct(p) < TRAIT_SULFUR:
        return 0
    n, cur = 0, p
    while n < ROAST_MAX:
        cur = roast(cur); n += 1
        if sulfur_pct(cur) < TRAIT_SULFUR:
            break
    return n


# ---- helpers ----------------------------------------------------------------------------------------------------

def add(a, b, k=1.0):
    for e, v in b.items():
        a[e] = a.get(e, 0) + k * float(v)
    return a


def grams(el):
    return sum(v * TH.AM[e] for e, v in el.items())


def wt(el):
    g = grams(el)
    return {e: 100 * v * TH.AM[e] / g for e, v in el.items()} if g else {}


def _scaled(moles, **kw):
    k = SOLVE_MOL / sum(moles.values())
    r = EQ.solve({e: v * k for e, v in moles.items()}, **kw)
    r.unmodelled = {e: v / k for e, v in getattr(r, "unmodelled", {}).items()}
    for p in r.phases:
        p["mass_g"] /= k
        p["elements"] = {e: v / k for e, v in p["elements"].items()}
        p["species"] = {e: v / k for e, v in p["species"].items()}
    return r


# starts, gas nudge. This reference solver needs 20 starts to finish converging on trace phases: with 4, phosphorus in
# the bloom of a lean bog iron smelt stopped at 0.25% where 20 and 32 starts, and the Java solver from any number of
# starts, give 0.49% (Code note 1, 18 Dec). The Java solver keeps its own start count; it does not need 20.
LADDER = [(20, 1.0), (24, 1.0), (24, 1.01), (24, 0.99), (28, 1.03), (28, 0.97)]
CARBON_STARTS = 20


def solve_ladder(moles, T_C, q, ladder=None):
    """The open solve with a short ladder of retries. Returns (result, tries) or (None, tries)."""
    for i, (st, k) in enumerate(ladder or LADDER):
        try:
            return _scaled(moles, T=T_C + 273.15, co2_co=q * k, starts=st), i + 1
        except RuntimeError:
            continue
    return None, len(LADDER)


# ---- the smelt --------------------------------------------------------------------------------------------------

def smelt(pieces, charcoal, scrap=None, T_C=HEARTH_C, ladder=None):
    """pieces: ore pieces (raw_piece, roast). charcoal: count. scrap: element moles of metal charged with them.
    Returns the chemistry; game() turns it into what the player gets."""
    # Scrap counts in the charcoal ratio by its weight: SCRAP_PIECE_G of scrap metal is one piece. Without this a
    # rich fire over two ore pieces turned any amount of scrap into steel for no more charcoal (panel, build 1).
    n_ore = max(len(pieces) + (grams(scrap) / SCRAP_PIECE_G if scrap else 0.0), 1)
    c = charcoal / n_ore
    q = fire_ratio(c)
    reacted, unreacted, charged, shares, weights = {}, {}, {}, [], []
    for p in pieces:
        e = elements_of(p["mol"])
        add(charged, e)
        X = reacted_share(p, c)
        shares.append(X); weights.append(e.get("FE", 0))
        add(reacted, e, X); add(unreacted, e, 1 - X)
    if scrap:
        add(reacted, scrap); add(charged, scrap)
    out = {"c": c, "co2_co": q, "shares": shares, "share_weights": weights, "charged": charged, "failed": False}
    out["white_fume"] = any(sulfur_pct(p) >= TRAIT_SULFUR for p in pieces)   # the sign at the shaft top
    r, out["tries"] = solve_ladder({k: v for k, v in reacted.items() if k != "O" and v > 1e-12}, T_C, q, ladder)
    metal, slag_sp, slag_el, solids, matte, fume = {}, {}, {}, {}, {}, {}
    if r is None:
        # a failed solve: the charge comes back unreacted as a sintered mass. Nothing is destroyed or invented.
        out.update(failed=True, bloom={}, cast={}, matte={}, fume={}, solids={}, slag_el={k: v for k, v in charged.items() if k != "O"},
                   slag_g=grams(charged), feo_pct=0.0, visc=float("inf"), carbon_in=0.0, **{"yield": 0.0}, cast_share=0.0)
        return out
    for p in r.phases:
        k = p["kind"]
        if k in ("metal", "metal liquid"): add(metal, p["elements"])
        elif k == "oxide liquid": add(slag_el, p["elements"]); add(slag_sp, p["species"])
        elif k == "sulfide liquid": add(matte, p["elements"])
        elif k == "gas": add(fume, {e: v for e, v in p["elements"].items() if e not in ("O", "C")})
        else: add(solids, p["elements"])
    slag_el.pop("O", None)
    # The melt: the liquid slag the metal formed beside. Its iron oxide is what burns carbon back out of the metal
    # (step 4) and what makes a slag pale. Ore that never reacted is not in it. No melt at all counts as no iron oxide.
    # Grit that would not melt (silica left when the melt has given up its iron) counts with it, so a melt that has
    # all but vanished reads as what it is: almost no iron oxide.
    melt_g = sum(n * OXIDE_G.get(s, 80.0) for s, n in slag_sp.items()) + grams(solids)
    feo_melt = 100 * (slag_sp.get("FEO", 0) + slag_sp.get("FEO1.5", 0)) * OXIDE_G["FEO"] / melt_g if melt_g > 1e-9 else 0.0
    add(slag_el, r.unmodelled)        # elements the data cannot place yet ride out with the slag, unreacted
    un = {e: v for e, v in unreacted.items() if e != "O" and v > 1e-12}
    for e, v in un.items():
        if e in OXIDE:
            slag_sp[OXIDE[e]] = slag_sp.get(OXIDE[e], 0) + v
    add(slag_el, un)
    slag_g = sum(n * OXIDE_G.get(s, 80.0) for s, n in slag_sp.items())
    feo_pct = feo_melt
    solid_g = grams(solids)
    # what the slag block is made of, for the log: melt, grit and unreduced ore together, as oxides, in percent
    bulk = {}
    for sp, n in slag_sp.items():
        k = SLAG_NAME.get(sp, "other"); bulk[k] = bulk.get(k, 0) + n * OXIDE_G.get(sp, 80.0)
    for e, n in solids.items():
        if e in OXIDE:
            k = SLAG_NAME[OXIDE[e]]; bulk[k] = bulk.get(k, 0) + n * OXIDE_G[OXIDE[e]]
    tot = sum(bulk.values())
    # iron oxide of the whole slag block, unrounded: what makes a slag pale. (The melt's own figure, feo_pct, drives
    # the carbon step only: a block that is half unreduced ore is not pale, whatever its melt was.)
    out["feo_bulk"] = 100 * bulk.get("iron_oxide", 0.0) / tot if tot > 1e-9 else 0.0
    out["slag_pct"] = {k: int(round(100 * v / tot)) for k, v in sorted(bulk.items(), key=lambda kv: -kv[1])[:4]
                       if tot > 1e-9 and 100 * v / tot >= 1 and k != "other"}
    if slag_g > 1e-9:
        visc = PR.viscosity({"kind": "oxide liquid", "species": slag_sp}, T_C + 273.15)
        fs = solid_g / (slag_g + solid_g)                 # unmelted grit stiffens the slag (Einstein-Roscoe)
        visc *= (1 - min(fs, 0.55) / 0.6) ** -2.5
    else:
        visc = float("inf")
    solid, liquid, wc = {}, {}, 0.0
    mg = grams(metal)
    if mg > 1e-6:
        wc = carbon_uptake(c, feo_pct)
        m2 = dict(metal); m2["C"] = mg * wc / (100 - wc) / TH.AM["C"]
        try:
            r2 = _scaled(m2, T=T_C + 273.15, starts=(ladder or LADDER)[0][0] if ladder else CARBON_STARTS, gas=False)
            for p in r2.phases:
                add(liquid if p["kind"] == "metal liquid" else solid, p["elements"])
        except RuntimeError:
            solid = m2                                    # the carbon solve failed: the metal stays a bloom as charged
        if solid.get("FE", 0) * TH.AM["FE"] < 0.5 * grams(solid):
            add(liquid, solid); solid = {}                # what is left solid is only graphite: it goes with the cast iron
    fe_in = charged.get("FE", 0)
    out.update(bloom=solid, cast=liquid, matte=matte, fume=fume, solids=solids, slag_el=slag_el, slag_g=slag_g,
               feo_pct=feo_pct, visc=visc, carbon_in=wc, cast_share=liquid.get("FE", 0) / fe_in if fe_in else 0.0)
    out["yield"] = solid.get("FE", 0) / fe_in if fe_in else 0.0
    return out


# ---- what the player gets ---------------------------------------------------------------------------------------

def bloom_cells(metal):
    """Cells of the anvil grid a bloom of this much metal covers (the full bloom covers 26)."""
    return min(26, max(4, int(round(metal * 26 / BLOOM_FULL))))


def split_blooms(units):
    """Full blooms first; a last piece under BLOOM_MERGE stays on the one before."""
    out = []
    while units > 0:
        take = min(units, BLOOM_FULL)
        if 0 < units - take < BLOOM_MERGE:
            take = units
        out.append(take); units -= take
    return out


def game(o):
    b = wt(o["bloom"])
    bloom_g = grams(o["bloom"])
    units = int(bloom_g / UNIT_G)                         # rounded down: the dust stays in the slag
    if units < BLOOM_MERGE:
        units = 0                                         # a few specks of iron are no bloom: they stay in the slag
    share = next((s for lim, s in SLAG_SHARE if o["visc"] < lim), SLAG_SHARE[-1][1])
    carbon = b.get("C", 0.0)
    kind = "bloomery_iron" if carbon < SOFT_MAX_C else ("steely_iron" if carbon < STEELY_MAX_C else "hard_steel")
    matte_g = grams(o["matte"])
    traits = []
    if b.get("P", 0) > COLD_SHORT_P: traits.append("cold_short")
    elif b.get("P", 0) >= PHOSPHORIC_P: traits.append("phosphoric")
    if units and matte_g >= SULFUROUS_MATTE * bloom_g: traits.append("sulfurous")
    if o["failed"]: slag = "sinter"
    elif matte_g >= SULFIDE_SHARE * (matte_g + o["slag_g"]) and matte_g > 0: slag = "sulfide"
    elif o.get("feo_bulk", 100.0) < PALE_FEO: slag = "pale"
    elif o["visc"] < RUNNY_VISC: slag = "black"
    elif o["visc"] < STIFF_VISC: slag = "stony"
    else: slag = "blistered"
    den = sum(o["share_weights"]) or 1e-9
    reduced = sum(x * w for x, w in zip(o["shares"], o["share_weights"])) / den if o["shares"] else 1.0
    iron_in = int(o["charged"].get("FE", 0) * TH.AM["FE"] / UNIT_G)
    iron_ran = int(o["cast"].get("FE", 0) * TH.AM["FE"] / UNIT_G)
    fumes = sorted(e.lower() for e, v in o["fume"].items() if v * TH.AM[e] >= 0.5)
    g = {"blooms": [{"metal": m, "slag": min(3 * bloom_cells(m), int(round(m * share)))} for m in split_blooms(units)],
         "kind": kind if units else None, "traits": traits if units else [], "slag": slag,
         "beads": o["cast_share"] >= BEADS_SHARE, "lumps": (not o["failed"]) and reduced < LUMPS_SHARE,
         "fume": fumes, "white_fume": o.get("white_fume", False), "flame": flame(o["c"]),
         "iron_in": iron_in, "iron_out": units, "iron_ran": iron_ran, "iron_slag": max(0, iron_in - units - iron_ran),
         "slag_pct": o.get("slag_pct", {}),
         "metal_pct": {e.lower(): round(v, 2) for e, v in b.items() if v >= 0.01}}
    g["why"] = why(o, g)
    return g


def why(o, g):
    """The log's why lines: the first two that apply, in this order. A sound smelt says so alone."""
    if o["failed"]: return ["sintered"]
    out = []
    if g["slag"] == "sulfide": out.append("sulfur")
    if not g["blooms"] and not g["beads"]: out.append("all_to_slag")
    if o["cast_share"] >= 0.5 or (g["beads"] and not g["blooms"]): out.append("ran")   # no bloom left: it all ran
    elif g["beads"]: out.append("part_ran")
    if "sulfurous" in g["traits"] and g["slag"] != "sulfide": out.append("some_sulfur")
    stiff = bool(g["blooms"]) and o["visc"] >= STIFF_VISC
    lean = bool(g["blooms"]) and o["yield"] < WHY_LEAN and not g["beads"]
    # "lean" advises a richer fire and "stiff_slag" a leaner one. Where both apply, or the metal is already steel
    # (a richer fire would run it), one line advises the fluxing ore alone.
    lean_flux = lean and (stiff or g["kind"] != "bloomery_iron")
    if lean: out.append("lean_flux" if lean_flux else "lean")
    if g["lumps"] or min(o["shares"] or [1.0]) < WHY_UNREDUCED: out.append("unreduced")
    if stiff and not lean_flux: out.append("stiff_slag")
    if "cold_short" in g["traits"]: out.append("cold_short")
    if g["blooms"] and g["kind"] != "bloomery_iron": out.append("steely")
    return out[:2] or ["sound"]


# ---- self-test and fixtures -------------------------------------------------------------------------------------

def _case(job):
    name, ores, charcoal = job[:3]
    scrap = job[3] if len(job) > 3 else None
    pieces = [roast(raw_piece(o), r) if r else raw_piece(o) for o, r in ores]
    o = smelt(pieces, charcoal, scrap)
    g = game(o)
    return {"name": name, "ores": [{"ore": o_, "roasts": r} for o_, r in ores], "charcoal": charcoal, "scrap_mol": scrap,
            "pieces": [{"mol": p["mol"], "phi": p["phi"], "traits": ore_traits(p), "roasts_to_finish": roasts_to_finish(p)} for p in pieces],
            "chem": {"co2_co": o["co2_co"], "shares": o["shares"], "tries": o["tries"], "failed": o["failed"],
                     "slag_g": o["slag_g"], "feo_pct": o["feo_pct"], "feo_bulk": o.get("feo_bulk"), "visc": o["visc"] if o["visc"] < 1e30 else None,
                     "carbon_in": o["carbon_in"], "yield": o["yield"], "cast_share": o["cast_share"],
                     "cast_g": grams(o["cast"]), "solids_g": grams(o["solids"]),
                     "bloom_g": grams(o["bloom"]), "matte_g": grams(o["matte"])},
            "game": g}


IRON_ORES = ["bog_iron", "limonite", "clean_hematite", "noric_siderite", "clay_ironstone", "laterite_iron", "banded_hematite",
             "banded_magnetite", "shield_magnetite", "granite_magnetite", "ironsand", "basalt_titanomagnetite",
             "red_bed_hematite", "manganese_nodule", "pyrite_iron"]


def _jobs():
    jobs = []
    for o in IRON_ORES:
        for r in ((0, 1) if o != "pyrite_iron" else (0, 1, 2, 3)):
            for c2 in (3, 4, 5, 6, 7, 8):                    # charcoal for 2 ore: c = 1.5, 2, 2.5, 3, 3.5, 4
                jobs.append((f"{o}_r{r}_c{c2 / 2:g}", [(o, r)] * 2, c2))
    sid, bog, hem, pyr = ("noric_siderite", 1), ("bog_iron", 0), ("clean_hematite", 0), "pyrite_iron"
    for other in ("bog_iron", "banded_magnetite", "banded_hematite", "laterite_iron", "red_bed_hematite", "clay_ironstone"):
        for c2 in (4, 5, 6):
            jobs.append((f"mix_{other}_siderite_c{c2 / 2:g}", [(other, 1 if other == "clay_ironstone" else 0), sid], c2))
    for c2 in (4, 5, 6):
        jobs.append((f"mix_banded_magnetite_nodule_c{c2 / 2:g}", [("banded_magnetite", 0), ("manganese_nodule", 0)], c2))
    jobs += [("mix_hematite_raw_pyrite_c3", [hem] * 3 + [(pyr, 0)], 12),
             ("mix_hematite_pyrite_r2_c3", [hem] * 3 + [(pyr, 2)], 12),
             ("mix_hematite_pyrite_r3_c2", [hem] * 3 + [(pyr, 3)], 8),
             ("big_hematite_8_c2", [hem] * 8, 16),
             ("big_bog_12_c1", [bog] * 12, 12),
             ("big_seven_ores_c2", [bog, hem, sid, ("limonite", 0), ("shield_magnetite", 0), ("granite_magnetite", 1), ("ironsand", 0)], 14),
             ("big_eight_ores_c2", [bog, hem, sid, ("laterite_iron", 0), ("clay_ironstone", 1), ("manganese_nodule", 0), ("basalt_titanomagnetite", 0), ("banded_hematite", 0)], 16),
             ("three_bog_c2", [bog] * 3, 6), ("three_hematite_c2", [hem] * 3, 6), ("three_hematite_c3.33", [hem] * 3, 10),
             ("three_hematite_c3.67", [hem] * 3, 11), ("three_bog_c3.33", [bog] * 3, 10), ("three_bog_c3.67", [bog] * 3, 11),
             ("one_bog_c1", [bog], 1), ("one_bog_c2", [bog], 2), ("one_bog_c5", [bog], 5), ("one_hematite_c2", [hem], 2),
             # scrap: element moles. A 98-unit bloom of soft iron is 58.8 g; a steel one carries 1% carbon.
             # Scrap counts in the ratio (60 g is one piece), so these carry the charcoal for ore and scrap together.
             ("scrap_iron_bog_6", [bog] * 2, 6, {"FE": 1.0529}),
             ("scrap_steel_hematite_6", [hem] * 2, 6, {"FE": 1.0424, "C": 0.0490}),
             ("scrap_two_iron_one_bog_6", [bog], 6, {"FE": 2.1058, "P": 0.0190}),
             ("scrap_half_iron_hematite_9", [hem] * 2, 9, {"FE": 0.5265}),
             ("scrap_iron_bog_4_lean", [bog] * 2, 4, {"FE": 1.0529}),
             ("scrap_fifteen_hematite_7", [hem] * 2, 7, {"FE": 15.79})]
    return jobs


if __name__ == "__main__":
    from multiprocessing import Pool
    os.environ.setdefault("OMP_NUM_THREADS", "1")
    assert split_blooms(0) == [] and split_blooms(98) == [98] and split_blooms(104) == [104] and split_blooms(127) == [98, 29]
    assert split_blooms(200) == [98, 98, 4 + 0] if False else split_blooms(200) == [98, 102]
    assert abs(fire_ratio(2) - 0.164) < 0.001 and flame(1) == "starved" and flame(3) == "reducing" and flame(3.5) == "rich"
    with Pool(4) as p:
        cases = list(p.imap(_case, _jobs()))
    out = {"_comment": "Generated by bloomery_rule.py. Do not edit by hand.",
           "numbers": {k: v for k, v in globals().items() if k.isupper() and isinstance(v, (int, float))}, "cases": cases}
    here = os.path.dirname(os.path.abspath(__file__))
    json.dump(out, open(os.path.join(here, "bloomery_rule_fixtures.json"), "w"), indent=1,
              default=lambda o: o.item() if hasattr(o, "item") else float(o))
    for cs in cases:
        g, ch = cs["game"], cs["chem"]
        print(f"{cs['name']:34s} tries {ch['tries']} yield {100*ch['yield']:3.0f}% cast {100*ch['cast_share']:3.0f}% visc {ch['visc'] if ch['visc'] is not None else float('inf'):8.2f} "
              f"| blooms {[(b['metal'], b['slag']) for b in g['blooms']]} {g['kind'] or '-'} {g['traits']} slag {g['slag']}{'+beads' if g['beads'] else ''} "
              f"fume {g['fume']} why {g['why']} {g['metal_pct']} slag% {g['slag_pct']} in/out/ran/slag {g['iron_in']}/{g['iron_out']}/{g['iron_ran']}/{g['iron_slag']}{' LUMPS' if g['lumps'] else ''}")
    print(len(cases), "cases;", sum(c["chem"]["failed"] for c in cases), "failed solves;", sum(c["chem"]["tries"] > 1 for c in cases), "needed the ladder")
