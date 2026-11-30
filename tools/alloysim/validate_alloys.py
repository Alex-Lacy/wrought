"""Whole-pipeline checks against real alloys (annealed / heat-treated hardness, structure) and a set of
Wrought examples (regional ores, mistakes). Writes results/alloy_checks.md and results/examples.md."""
import os, warnings
warnings.filterwarnings("ignore")
import alloy

HERE = os.path.dirname(os.path.abspath(__file__))
M = alloy.mole_to_wt
# name, wt%, options, real low, real high, real notes, used for calibration?
REAL = [
    ("Copper, annealed", {"CU": 100}, {}, 40, 65, "Aurubis Cu-ETP R220", False),
    ("Copper, cold-hammered", {"CU": 100}, {"worked": True}, 100, 125, "Aurubis Cu-ETP R290 to R360", True),
    ("Gold, annealed", {"AU": 100}, {}, 18, 30, "Grimwade: 20", False),
    ("Silver, annealed", {"AG": 100}, {}, 18, 30, "Grimwade: 22", False),
    ("Gold-copper 50 at% (disordered), annealed", M({"AU": .5, "CU": .5}), {}, 120, 160, "jewellery data", True),
    ("18k yellow gold (75 Au, 12.5 Ag, 12.5 Cu), annealed", {"AU": 75, "AG": 12.5, "CU": 12.5}, {}, 120, 160, "Grimwade 150; Cooksongold 120 +/- 10", False),
    ("Electrum, 50 at% gold-silver, annealed", M({"AU": .5, "AG": .5}), {}, 25, 45, "no source found; estimate", False),
    ("Sterling silver (92.5 Ag 7.5 Cu), annealed", {"AG": 92.5, "CU": 7.5}, {}, 54, 72, "Grimwade 56; Ganoksin 60 to 70", False),
    ("Cupronickel 70/30, annealed", {"CU": 70, "NI": 30}, {}, 75, 125, "Matthey 80 to 125; HRB 40 is about 78", True),
    ("Arsenical copper 2% As, annealed", {"CU": 98, "AS": 2}, {}, 48, 62, "Lechtman (1996): 53", True),
    ("Arsenical copper 2% As, cold-hammered", {"CU": 98, "AS": 2}, {"worked": True}, 110, 180, "not verified (no open source found)", False),
    ("1045 steel, water quenched", {"FE": 98.75, "C": 0.45, "MN": 0.75, "SI": 0.05}, {"quench": "water", "thickness_in": 0.3}, 580, 700, "handbook", False),
    ("1095 steel, quenched + tempered 205 C", {"FE": 98.6, "C": 0.95, "MN": 0.4, "SI": 0.05}, {"quench": "water", "temper_c": 205, "thickness_in": 0.3}, 610, 690, "58 HRC (converted)", True),
    ("Grey cast iron", {"FE": 94.4, "C": 3.4, "SI": 2.2}, {}, 125, 280, "SAE J431 grades", False),
]
rows, ok_n = [], 0
for name, wt, opt, lo, hi, src, cal in REAL:
    worked = opt.pop("worked", False)
    r = alloy.analyse(wt, **opt)
    hv = r["hv_worked"] if worked else (r["edge_hv"] if opt.get("quench") else r["hv_annealed"])
    ok = lo <= hv <= hi
    ok_n += ok
    rows.append((name, str(hv), f"{lo} to {hi}", "pass" if ok else "FAIL", "calibration" if cal else "prediction", r["phases"]))
    print(("ok " if ok else "BAD"), name, hv, lo, hi)

EXAMPLES = [
    ("Jagged peaks gold, melted as dug (about 25% silver)", {"AU": 75, "AG": 25}, {}),
    ("Wooded badlands gold, melted as dug (about 8% copper)", {"AU": 92, "CU": 8}, {}),
    ("Tumbaga: copper with 30% gold", {"CU": 70, "AU": 30}, {}),
    ("Shakudo: copper with 4% gold", {"CU": 96, "AU": 4}, {}),
    ("Stony peaks copper, melted as dug (2.5% arsenic)", {"CU": 97.5, "AS": 2.5}, {}),
    ("Too much arsenic: copper with 12% arsenic", {"CU": 88, "AS": 12}, {}),
    ("Clean windswept-hills iron + charcoal to 0.8% C, brine quench, tempered to straw", {"FE": 98.9, "C": 0.8, "MN": 0.3}, {"quench": "brine", "temper_c": 220}),
    ("Same steel, untempered", {"FE": 98.9, "C": 0.8, "MN": 0.3}, {"quench": "brine"}),
    ("Same steel, oil quenched, tempered blue (a spring)", {"FE": 98.9, "C": 0.8, "MN": 0.3}, {"quench": "oil", "temper_c": 300}),
    ("Bog iron (0.4% phosphorus) made into 0.5% C steel, water quench, temper 250 C", {"FE": 99.0, "C": 0.5, "P": 0.4, "MN": 0.1}, {"quench": "water", "temper_c": 250}),
    ("Steel smelted with high-sulfur swamp coal (0.08% S, little Mn)", {"FE": 99.1, "C": 0.6, "S": 0.08, "MN": 0.2}, {"quench": "water", "temper_c": 250}),
    ("Iron stretched with 2% copper", {"FE": 97.4, "CU": 2.0, "C": 0.6}, {"quench": "water", "temper_c": 250}),
    ("Iron stretched with 6% sand (silicon)", {"FE": 93.4, "SI": 6.0, "C": 0.6}, {}),
    ("Pig iron straight from too much charcoal (4% C)", {"FE": 95.5, "C": 4.0, "SI": 0.5}, {}),
    ("Iron, gold and copper in equal weights", {"FE": 33.3, "AU": 33.3, "CU": 33.4}, {}),
    ("Nickel-rich badlands iron (5% Ni, like meteoric iron) as 0.6% C steel, oil quench, temper 250 C", {"FE": 94.3, "NI": 5.0, "C": 0.6, "MN": 0.1}, {"quench": "oil", "temper_c": 250}),
]
ex = []
for name, wt, opt in EXAMPLES:
    r = alloy.analyse(wt, **opt)
    ex.append(alloy.report(name, r))
    print(name, r["edge_hv"], r["tier"], r["flaws"])

os.makedirs(os.path.join(HERE, "results"), exist_ok=True)
with open(os.path.join(HERE, "results", "alloy_checks.md"), "w") as fh:
    fh.write(f"{ok_n} of {len(REAL)} real alloys in range. 'Calibration' rows were used to set a constant, so only 'prediction' rows test the model.\n\n")
    fh.write("| Alloy | Model HV | Real HV | Result | Type | Simulated structure |\n|---|---|---|---|---|---|\n")
    for r in rows: fh.write("| " + " | ".join(r) + " |\n")
with open(os.path.join(HERE, "results", "examples.md"), "w") as fh:
    fh.write("# Wrought examples\n\nProvisional tiers use placeholder thresholds (stone 90 HV, iron 170 HV, diamond 550 HV), and anything with toughness under 0.3 is too brittle for a tool. Steel examples assume a thin edge (0.15 in) unless noted.\n\n" + "\n\n".join(ex) + "\n")
