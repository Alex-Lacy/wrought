"""Check the hand-built iron-carbon model against (1) a full CALPHAD calculation with the open Fe-C
database (metastable Fe-Fe3C, graphite suppressed as in real steel) and (2) handbook hardness values."""
import os, warnings
warnings.filterwarnings("ignore")
import numpy as np
from pycalphad import Database, equilibrium, variables as v
import steel

HERE = os.path.dirname(os.path.abspath(__file__))
DB = os.path.join(os.path.dirname(__import__("pycalphad").__file__), "tests", "databases", "cfe_broshe.tdb")
if not os.path.exists(DB):
    DB = "/usr/local/lib/python3.13/dist-packages/pycalphad/tests/databases/cfe_broshe.tdb"
db = Database(DB)
PH = ["LIQUID", "BCC_A2", "FCC_A1", "CEMENTITE_D011"]
NAME = {"LIQUID": "liquid", "BCC_A2": "ferrite", "FCC_A1": "austenite", "CEMENTITE_D011": "cementite"}

def x_c(w):
    return (w / 12.011) / (w / 12.011 + (100 - w) / 55.845)

def calphad(wc, Tc):
    r = equilibrium(db, ["FE", "C", "VA"], PH, {v.X("C"): x_c(wc), v.T: Tc + 273.15, v.P: 101325, v.N: 1})
    out = {}
    for p, f in zip(r.Phase.values.ravel(), r.NP.values.ravel()):
        if p and f > 0.01:
            out[NAME[str(p)]] = out.get(NAME[str(p)], 0) + float(f)
    return out

def ours(wc, Tc):
    ph = steel.equilibrium({"C": wc}, Tc)
    out = {}
    for k, f in ph.items():
        if k == "pearlite":  # pearlite is ferrite + 12% cementite by weight
            out["ferrite"] = out.get("ferrite", 0) + 0.88 * f
            out["cementite"] = out.get("cementite", 0) + 0.12 * f
        else:
            out[k] = out.get(k, 0) + f
    return {k: f for k, f in out.items() if f > 0.01}

rows, agree = [], 0
grid = [(c, t) for c in (0.1, 0.4, 0.77, 1.2, 2.0, 3.5) for t in (650, 760, 850, 950, 1150, 1300, 1450)]
for c, t in grid:
    a, b = calphad(c, t), ours(c, t)
    same = set(a) == set(b)
    agree += same
    rows.append((f"{c}% C at {t} C", ", ".join(sorted(a)), ", ".join(sorted(b)), "same" if same else "differs"))

# key points of the textbook diagram
t0 = steel.critical_temps({"C": 0.77})
pts = [("Eutectoid temperature", f"{t0['A1']:.0f} C", "727 C"),
       ("Eutectoid carbon", f"{t0['Ce']:.2f}%", "0.77%"),
       ("Max carbon in austenite", f"{t0['Cmax']:.2f}%", "2.11%"),
       ("Eutectic temperature", f"{t0['Teut']:.0f} C", "1148 C"),
       ("A3 of 0.4% C steel", f"{steel.critical_temps({'C': 0.4})['A3']:.0f} C", "about 790 to 800 C")]

# handbook hardness (approximate, typical values; HB and HRC converted to HV)
hard = [
    ("Wrought/low-carbon iron 0.05% C, normalized", {"C": 0.05}, None, None, 0.3, 100, 150),
    ("1020 steel, normalized", {"C": 0.2, "MN": 0.45}, None, None, 0.3, 130, 150),
    ("1045 steel, normalized", {"C": 0.45, "MN": 0.75}, None, None, 0.3, 170, 220),
    ("1045 steel, water quenched", {"C": 0.45, "MN": 0.75}, "water", None, 0.3, 580, 700),
    ("1045 steel, quenched + tempered 400 C", {"C": 0.45, "MN": 0.75}, "water", 400, 0.3, 390, 485),
    ("1045 steel, quenched + tempered 600 C", {"C": 0.45, "MN": 0.75}, "water", 600, 0.3, 265, 345),
    ("1095 steel, normalized", {"C": 0.95, "MN": 0.4}, None, None, 0.3, 270, 320),
    ("1095 steel, water quenched", {"C": 0.95, "MN": 0.4}, "water", None, 0.3, 820, 940),
    ("1095 steel, quenched + tempered 205 C", {"C": 0.95, "MN": 0.4}, "water", 205, 0.3, 610, 690),
    ("1095 steel, quenched + tempered 260 C", {"C": 0.95, "MN": 0.4}, "water", 260, 0.3, 590, 670),
    ("1080 steel, quenched + tempered 315 C", {"C": 0.8, "MN": 0.75}, "water", 315, 0.3, 480, 550),
    ("1045 steel, oil quench, thick 2 in section", {"C": 0.45, "MN": 0.75}, "oil", None, 2.0, 250, 400),
    ("Grey cast iron 3.4% C 2.2% Si", {"C": 3.4, "SI": 2.2}, None, None, 0.3, 125, 280),
    ("White cast iron 3.0% C 0.6% Si", {"C": 3.0, "SI": 0.6}, None, None, 0.3, 440, 480),
]
hrows, hpass = [], 0
for name, wt, q, tc, th, lo, hi in hard:
    r = steel.heat_treat(wt, q, tc, th)
    ok = lo <= r["hv"] <= hi
    hpass += ok
    hrows.append((name, f"{r['hv']:.0f}", f"{lo} to {hi}", "pass" if ok else "FAIL"))

os.makedirs(os.path.join(HERE, "results"), exist_ok=True)
with open(os.path.join(HERE, "results", "steel_checks.md"), "w") as fh:
    fh.write(f"Phase agreement with full CALPHAD Fe-C: {agree} of {len(grid)} points\n\n")
    fh.write("| Point | CALPHAD | Wrought model | |\n|---|---|---|---|\n")
    for r in rows: fh.write("| " + " | ".join(r) + " |\n")
    fh.write("\n| Key point | Wrought model | Textbook |\n|---|---|---|\n")
    for r in pts: fh.write("| " + " | ".join(r) + " |\n")
    fh.write(f"\nHardness vs handbook: {hpass} of {len(hard)} in range\n\n| Steel | Model HV | Handbook HV | |\n|---|---|---|---|\n")
    for r in hrows: fh.write("| " + " | ".join(r) + " |\n")
print("phase agreement", agree, "of", len(grid))
for r in rows:
    if r[3] != "same": print("  ", r)
for r in pts: print(r)
for r in hrows: print(r)
