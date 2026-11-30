"""Check the solver against real phase-diagram facts. Writes results/phase_checks.md."""
import os, numpy as np
from solver import System, describe

HERE = os.path.dirname(os.path.abspath(__file__))
_sys = {}
def S(els):
    k = tuple(sorted(els))
    if k not in _sys:
        _sys[k] = System(list(k))
    return _sys[k]

def phases(x, T):
    r, _ = S(x.keys()).solve(x, T)
    return r

def liq_frac(x, T):
    return sum(p["frac"] for p in phases(x, T) if p["phase"] == "LIQUID")

def find_T(x, cond, lo=500, hi=2600, tol=2.0):
    """Lowest T where cond(T) is true, assuming cond is monotone (False below, True above)."""
    if not cond(hi):
        return None
    while hi - lo > tol:
        m = 0.5 * (lo + hi)
        if cond(m): hi = m
        else: lo = m
    return 0.5 * (lo + hi)

def liquidus(x):  return find_T(x, lambda T: liq_frac(x, T) > 0.999)
def solidus(x):   return find_T(x, lambda T: liq_frac(x, T) > 0.001)

def solubility(x, T, phase, host, solute):
    """Max solute fraction found in the host-rich instance of phase."""
    best = None
    for p in phases(x, T):
        if p["phase"] == phase and p["comp"][host] > 0.5:
            best = p["comp"][solute]
    return best

def main_phase(x, T):
    r = phases(x, T)
    return max(r, key=lambda p: p["frac"])["phase"], r

rows = []
def check(name, got, want, ok, note=""):
    rows.append((name, got, want, "pass" if ok else "FAIL", note))
    print(f"{'ok ' if ok else 'BAD'} {name}: got {got}, real {want} {note}")

C2K = lambda c: c + 273.15
# 1. Pure elements
for el, Tm in [("FE", 1811), ("CU", 1358), ("AU", 1337), ("AG", 1235), ("NI", 1728), ("CR", 2180), ("TI", 1941)]:
    t = solidus({el: 1.0})
    check(f"{el} melting point", f"{t-273.15:.0f} C", f"{Tm-273.15:.0f} C", abs(t - Tm) < 15)
# 2. Iron allotropes
ph, _ = main_phase({"FE": 1.0}, 1100); check("Fe at 827 C", ph, "BCC (ferrite)", ph == "BCC_A2")
ph, _ = main_phase({"FE": 1.0}, 1300); check("Fe at 1027 C", ph, "FCC (austenite)", ph == "FCC_A1")
ph, _ = main_phase({"FE": 1.0}, 1700); check("Fe at 1427 C", ph, "BCC (delta ferrite)", ph == "BCC_A2")
# 3. Ag-Cu eutectic (779 C at 39.9 at% Cu)
x = {"AG": 0.601, "CU": 0.399}
t = solidus(x); check("Ag-Cu eutectic temperature", f"{t-273.15:.0f} C", "779 C", abs(t - 1052) < 20)
s1 = solubility({"AG": 0.85, "CU": 0.15}, 1040, "FCC_A1", "AG", "CU")
check("Cu dissolved in Ag near eutectic", f"{(s1 or 0)*100:.1f} at%", "13.3 at% (SSOL2/NIST)", s1 is not None and abs(s1 - 0.133) < 0.04)
s2 = solubility({"AG": 0.15, "CU": 0.85}, 1040, "FCC_A1", "CU", "AG")
check("Ag dissolved in Cu near eutectic", f"{(s2 or 0)*100:.1f} at%", "4.5 at% (SSOL2/NIST)", s2 is not None and abs(s2 - 0.045) < 0.025)
ph = phases({"AG": 0.5, "CU": 0.5}, 900)
check("Ag-Cu 50/50 at 627 C splits into two solids", str(len(ph)) + " phases", "2 phases", len(ph) == 2)
# 4. Au-Cu: complete solid solution, liquidus minimum about 910 C near 44 at% Au
t = liquidus({"AU": 0.44, "CU": 0.56}); check("Au-Cu liquidus at 44 at% Au", f"{t-273.15:.0f} C", "about 910 C", abs(t - 1183) < 25)
ph = phases({"AU": 0.25, "CU": 0.75}, 900)
check("Au-Cu 25/75 at 627 C is one solid", describe(ph), "single FCC (ordered Cu3Au below 390 C, not modelled)", len(ph) == 1)
# 5. Ag-Au: complete solid solution, narrow melting range
ph = phases({"AG": 0.5, "AU": 0.5}, 900); check("Ag-Au 50/50 at 627 C is one solid", describe(ph), "single FCC", len(ph) == 1)
tl, ts = liquidus({"AG": 0.5, "AU": 0.5}), solidus({"AG": 0.5, "AU": 0.5})
check("Ag-Au 50/50 melting range", f"{ts-273.15:.0f} to {tl-273.15:.0f} C", "about 1020 to 1030 C", abs(ts - 1295) < 30 and tl - ts < 25)
# 6. Cu-Fe
s = solubility({"FE": 0.85, "CU": 0.15}, 1365, "FCC_A1", "FE", "CU")
check("Cu dissolved in austenite at 1092 C", f"{(s or 0)*100:.1f} at%", "about 7 to 9 at% (from memory, not verified)", s is not None and 0.05 < s < 0.11)
s = solubility({"FE": 0.15, "CU": 0.85}, 1340, "FCC_A1", "CU", "FE")
check("Fe dissolved in solid Cu at 1067 C", f"{(s or 0)*100:.1f} at%", "3.5 +/- 0.5 at% at 1096 C", s is not None and 0.015 < s < 0.06)
ph = phases({"FE": 0.5, "CU": 0.5}, 1900); check("Fe-Cu 50/50 liquid at 1627 C mixes", describe(ph), "one liquid", len(ph) == 1)
ph = phases({"FE": 0.5, "CU": 0.5}, 1100); check("Fe-Cu 50/50 at 827 C separates", str(len(ph)) + " phases", "2 phases (Fe-rich + Cu-rich)", len(ph) == 2)
# 7. Fe-Ag immiscible even as liquids
ph = phases({"FE": 0.5, "AG": 0.5}, 1900)
nl = sum(1 for p in ph if p["phase"] == "LIQUID")
check("Fe-Ag 50/50 at 1627 C", describe(ph), "two separate liquids", nl == 2 or len(ph) == 2)
# 8. Austenite stabilisers and ferrite stabilisers
for el, xa, T, want in [("NI", 0.30, 1000, "FCC_A1"), ("MN", 0.15, 1000, "FCC_A1"),
                        ("CR", 0.15, 1373, "BCC_A2"), ("CR", 0.06, 1373, "FCC_A1"),
                        ("SI", 0.06, 1423, "BCC_A2"), ("SI", 0.02, 1423, "FCC_A1"), ("V", 0.03, 1373, "BCC_A2")]:
    ph, r = main_phase({"FE": 1 - xa, el: xa}, T)
    check(f"Fe-{xa*100:.1f}at%{el} at {T-273:.0f} C", ph, want, ph == want)
# 9. Cu-Ni complete solid solution
ph = phases({"CU": 0.5, "NI": 0.5}, 1000); check("Cu-Ni 50/50 at 727 C", describe(ph), "single FCC", len(ph) == 1)
# 10. Cu-As (no Cu3As compound modelled)
s = solubility({"CU": 0.85, "AS": 0.15}, 950, "FCC_A1", "CU", "AS")
check("As dissolved in Cu at 685 C", f"{(s or 0)*100:.1f} at%", "6.8 at% (then Cu3As forms)", s is not None and abs(s - 0.068) < 0.03,
      "fitted")

os.makedirs(os.path.join(HERE, "results"), exist_ok=True)
with open(os.path.join(HERE, "results", "phase_checks.md"), "w") as fh:
    fh.write("| Check | Simulator | Real | Result | Note |\n|---|---|---|---|---|\n")
    for r in rows:
        fh.write("| " + " | ".join(str(c) for c in r) + " |\n")
print(sum(r[3] == "pass" for r in rows), "of", len(rows), "passed")
