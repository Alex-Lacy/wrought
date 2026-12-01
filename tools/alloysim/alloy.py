"""Wrought alloy simulator: from a crucible's contents to phases, hardness, flaws, colour and a
provisional tool tier. This is the pipeline the mod would run when metal is poured.

  python3 alloy.py "FE=98.6 C=0.9 MN=0.4 SI=0.1"        (weight percents, any order)

How it works, without any "majority metal" rule:
  1. The phase solver splits the substitutional elements (everything but C, P, S) into phases.
  2. Carbon goes to the iron-rich phases (copper, gold and silver dissolve essentially none);
     any excess carbon is dross. Phosphorus and sulfur follow iron too.
  3. Each phase gets properties from its own model: iron phases use the steel model, other
     solid solutions use solid-solution strengthening, compounds are hard and brittle.
  4. The phases are combined by fraction. A brittle phase that makes up a large share makes the
     whole piece brittle.
"""
import math, sys
import numpy as np
from elements import ATOMIC_MASS, ELASTIC, SOLVER_ELEMENTS
from solver import System, describe
import steel

ANNEALED_HV = {"CU": 45, "AU": 25, "AG": 26, "NI": 70, "MN": 200, "CR": 140, "V": 80, "TI": 145, "FE": 90,
               "SI": 300, "AS": 150}
COMPOUND_HV = {"CU3AS": 300}
COLOUR = {"FE": (140, 140, 146), "CU": (196, 110, 70), "AU": (240, 190, 60), "AG": (226, 226, 222),
          "NI": (170, 165, 150), "MN": (160, 160, 160), "CR": (190, 195, 200), "V": (175, 175, 180),
          "TI": (150, 145, 140), "SI": (120, 120, 130), "AS": (110, 110, 110)}
# Labusch-type solid-solution strengthening. K_SS is calibrated on Au-Cu 50 at% (disordered, about
# 140 HV annealed) and BETA_MOD (weight of modulus misfit) on cupronickel 70/30 (about 85 HV).
K_SS = 850.0
BETA_MOD = 0.5
# effective atomic volume of As and Si when dissolved in a metal (their free-element volumes are for
# covalent solids). As is fitted to Lechtman's 53 HV for copper with 2% arsenic.
SOLUTE_VOLUME = {"AS": 8.6, "SI": 9.0}

_systems = {}

def _system(els):
    k = tuple(sorted(els))
    if k not in _systems:
        _systems[k] = System(list(k))
    return _systems[k]

def wt_to_mole(wt):
    m = {k: v / ATOMIC_MASS[k] for k, v in wt.items() if v > 0}
    s = sum(m.values())
    return {k: v / s for k, v in m.items()}

def mole_to_wt(x):
    m = {k: v * ATOMIC_MASS[k] for k, v in x.items()}
    s = sum(m.values())
    return {k: 100 * v / s for k, v in m.items()}

def _vol(e):
    return SOLUTE_VOLUME.get(e, ELASTIC[e][0])

def _misfit(a, b):
    """Combined size and shear-modulus misfit (Fleischer/Labusch form). Covalent dross elements
    (As, Si) get size misfit only, since their free-element modulus means nothing in a metal."""
    d = 2 * abs(_vol(a) - _vol(b)) / (_vol(a) + _vol(b))
    if a in SOLUTE_VOLUME or b in SOLUTE_VOLUME:
        return d
    ga, gb = ELASTIC[a][2], ELASTIC[b][2]
    eta = 2 * abs(ga - gb) / (ga + gb)
    eta = eta / (1 + 0.5 * eta)
    return math.sqrt(d * d + (BETA_MOD * eta) ** 2)

def ss_hardness(y):
    """Annealed hardness of a solid solution with mole fractions y."""
    hv = sum(y[e] * ANNEALED_HV[e] for e in y)
    els = [e for e in y if y[e] > 1e-4]
    for i, a in enumerate(els):
        for b in els[i + 1:]:
            hv += K_SS * _misfit(a, b) ** (4 / 3) * (y[a] * y[b]) ** (2 / 3)
    return hv

def work_hardened(hv):
    """Heavy cold hammering of a non-ferrous metal (fit: Cu 45 -> about 115 HV)."""
    return 1.4 * hv + 50

def colour(y):
    c = np.zeros(3)
    for e, f in y.items():
        c += f * np.array(COLOUR[e])
    return tuple(int(v) for v in c)

# Provisional mining tiers by working edge hardness (design step 11 will set these for real)
TIERS = [(0, "wood/gold"), (90, "stone"), (170, "iron"), (550, "diamond")]

def tier(hv):
    name = TIERS[0][1]
    for t, n in TIERS:
        if hv >= t:
            name = n
    return name


def analyse(wt, quench=None, temper_c=None, thickness_in=0.15, T_struct=800.0, inclusions=0.0):
    wt = {k.upper(): float(v) for k, v in wt.items() if float(v) > 0}
    total = sum(wt.values())
    wt = {k: 100 * v / total for k, v in wt.items()}
    interstitial = {k: wt.pop(k) for k in ("C", "P", "S") if k in wt}
    x = wt_to_mole(wt)
    sys_ = _system(x.keys())
    out = {"input_wt": {**wt, **interstitial}}
    # temperatures: when it starts and finishes melting (for the crucible), solid structure at T_struct
    phases, _ = sys_.solve(x, T_struct)
    out["phases"] = describe(phases)
    out["melting"] = melting_range(sys_, x)
    # mass fraction of each phase, to share carbon
    total_mass = 0.0
    for p in phases:
        p["mass"] = p["frac"] * sum(p["comp"][e] * ATOMIC_MASS[e] for e in p["comp"])
        total_mass += p["mass"]
    fe_phases = [p for p in phases if p["comp"].get("FE", 0) > 0.5]
    fe_mass = sum(p["mass"] for p in fe_phases)
    parts, flaws = [], []
    for p in phases:
        share = p["mass"] / total_mass
        if p in fe_phases:
            pw = mole_to_wt({e: v for e, v in p["comp"].items() if v > 1e-6})
            for k, v in interstitial.items():  # interstitials concentrate in the iron
                pw[k] = v * total_mass / fe_mass
            fe_total = sum(pw.values())
            pw = {k: 100 * v / fe_total for k, v in pw.items()}
            ht = steel.heat_treat(pw, quench, temper_c, thickness_in)
            hv = ht["hv"]
            fl = steel.flaws(pw)
            # hot shortness is a forging risk (cracks while hot-working), not a property of the finished tool
            tough = max(0.05, 1.0 - max(hv - 200, 0) / 1000 - (0.35 if any("cold short" in f for f in fl) else 0)
                        - (0.4 if any("high silicon" in f for f in fl) else 0) - (0.5 if pw.get("C", 0) > 2.0 else 0))
            if temper_c is None and ht.get("martensite", 0) > 0.5 and pw.get("C", 0) > 0.5:
                fl.append("untempered high-carbon martensite: glass-hard and chips")
                tough *= 0.5
            parts.append(dict(kind="iron", share=share, hv=hv, hv_work=hv * 1.15 + 20 if quench is None else hv,
                              tough=tough, detail=f"carbon {pw.get('C', 0):.2f}%, martensite {ht.get('martensite', 0)*100:.0f}%"))
            flaws += fl
        elif p["phase"] in COMPOUND_HV:
            parts.append(dict(kind="compound", share=share, hv=COMPOUND_HV[p["phase"]], hv_work=COMPOUND_HV[p["phase"]],
                              tough=0.1, detail=p["phase"]))
        else:
            y = {e: v for e, v in p["comp"].items() if v > 1e-6}
            hv = ss_hardness(y)
            parts.append(dict(kind="solid solution", share=share, hv=hv, hv_work=work_hardened(hv), tough=1.0,
                              detail=p["phase"]))
            if interstitial.get("C", 0) > 0 and not fe_phases:
                flaws.append("carbon does not dissolve here: it floats off as dross")
    hv = sum(q["share"] * q["hv"] for q in parts)
    hvw = sum(q["share"] * q["hv_work"] for q in parts)
    if len(parts) > 1:  # fine two-phase structures are a little harder than the average
        f = min(q["share"] for q in parts)
        hv += 20 * 4 * f * (1 - f)
        hvw += 20 * 4 * f * (1 - f)
    brittle = sum(q["share"] for q in parts if q["tough"] < 0.3)
    tough = sum(q["share"] * q["tough"] for q in parts) * (0.4 if brittle > 0.25 else 1.0)
    tough *= inclusion_factor(inclusions)  # additives count as inclusions
    edge = hvw if not any(q["kind"] == "iron" for q in parts) or quench is None else hv
    if fe_phases and interstitial.get("C", 0) > 0:  # carbon lowers iron's melting range a lot
        pw = mole_to_wt({e: v for e, v in fe_phases[0]["comp"].items() if v > 1e-6})
        pw.update({k: v * total_mass / fe_mass for k, v in interstitial.items()})
        ct = steel.critical_temps(pw)
        out["melting"] = (round(ct["TS"]), round(ct["TL"]))
    out.update(hv_annealed=round(hv), hv_worked=round(hvw), toughness=round(tough, 2), edge_hv=round(edge),
               tier=tier(edge) if tough >= 0.3 else "none (too brittle for a tool)", flaws=sorted(set(flaws)), parts=parts,
               colour=colour(x), sg=round(density(wt), 2))
    if quench and temper_c:
        out["temper_colour"] = steel.temper_colour(temper_c)
    return out


# Inclusions (game additives, slag): Hahn and Rosenfield (1975) give ductile fracture toughness falling as
# inclusion volume fraction ^ -1/6. Measured against a clean baseline (about 0.2% inclusions), so the first
# percent costs the most and later additions cost less. Applied as a multiplier on the toughness index, so
# metals that start less tough (hard steels) reach the 0.3 brittle floor first.
INCLUSION_BASE = 0.002

def inclusion_factor(f_vol):
    return ((INCLUSION_BASE) / (INCLUSION_BASE + max(f_vol, 0.0))) ** (1 / 6)

def density(wt):
    """Approximate density (g/cm^3) from molar volumes, for weight and swing speed."""
    x = wt_to_mole(wt)
    mass = sum(x[e] * ATOMIC_MASS[e] for e in x)
    vol = sum(x[e] * _vol(e) for e in x)
    return mass / vol


def melting_range(sys_, x):
    def liq(T):
        r, _ = sys_.solve(x, T, starts=4)
        return sum(p["frac"] for p in r if p["phase"] == "LIQUID")
    def find(cond, lo=600.0, hi=2300.0):
        if not cond(hi):
            return None
        while hi - lo > 4:
            m = (lo + hi) / 2
            if cond(m): hi = m
            else: lo = m
        return (lo + hi) / 2 - 273.15
    s = find(lambda T: liq(T) > 0.01)
    l = find(lambda T: liq(T) > 0.99)
    return (round(s) if s else None, round(l) if l else None)


def report(name, r):
    lines = [f"## {name}", f"- Input (wt%): " + ", ".join(f"{k} {v:.2f}" for k, v in sorted(r["input_wt"].items(), key=lambda kv: -kv[1]))]
    lines.append(f"- Starts melting at {r['melting'][0]} C, fully molten at {r['melting'][1]} C")
    lines.append(f"- Structure: {r['phases']}")
    for q in r["parts"]:
        lines.append(f"  - {q['kind']} {q['share']*100:.0f}% by weight: {q['hv']:.0f} HV ({q['detail']})")
    lines.append(f"- Hardness: {r['hv_annealed']} HV as made, {r['hv_worked']} HV cold-hammered; working edge {r['edge_hv']} HV -> provisional tier **{r['tier']}**")
    lines.append(f"- Toughness index {r['toughness']} (1 = tough like copper, 0 = shatters); density {r['sg']} g/cm3; colour rgb{r['colour']}")
    if r.get("temper_colour"):
        lines.append(f"- Temper colour: {r['temper_colour']}")
    if r["flaws"]:
        lines.append("- Flaws: " + "; ".join(r["flaws"]))
    return "\n".join(lines)


if __name__ == "__main__":
    args = [a for a in sys.argv[1:] if "=" in a]
    wt = {a.split("=")[0]: a.split("=")[1] for a in " ".join(args).split()}
    opts = {k: v for k, v in wt.items() if k.lower() in ("quench", "temper", "thickness")}
    wt = {k: v for k, v in wt.items() if k not in opts}
    r = analyse(wt, quench=opts.get("quench"), temper_c=float(opts["temper"]) if "temper" in opts else None,
                thickness_in=float(opts.get("thickness", 0.3)))
    print(report("Your mix", r))
