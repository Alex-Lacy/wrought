"""Pull unary Gibbs energies and binary interaction parameters for Wrought's
elements out of the open CALPHAD databases bundled with pycalphad.

Output: data/unary_ref.json and data/pairs_ref.json. These are the "assessed"
numbers; anything missing gets an estimate in pairs.py / elements.py.
Run once:  python3 -I extract_reference_data.py
"""
import glob, json, os, re, warnings
import numpy as np
from pycalphad import Database, calculate, variables as v
from pycalphad.core.utils import unpack_species  # noqa: F401  (import check)
from symengine import lambdify, Symbol

warnings.filterwarnings("ignore")
HERE = os.path.dirname(os.path.abspath(__file__))
DBDIR = os.path.join(os.path.dirname(__import__("pycalphad").__file__), "tests", "databases")
if not os.path.isdir(DBDIR):
    DBDIR = "/usr/local/lib/python3.13/dist-packages/pycalphad/tests/databases"

ELEMENTS = ["FE", "CU", "AU", "AG", "NI", "MN", "SI", "CR", "V", "TI", "AS", "C"]
PHASES = ["LIQUID", "FCC_A1", "BCC_A2", "HCP_A3"]
SER_PHASES = {"SI": "DIAMOND_A4", "C": "GRAPHITE"}
TGRID = list(range(300, 2501, 10))

# Which database to trust for each element's pure-element data (all use SGTE unary).
UNARY_SOURCE = {"FE": "COST507.tdb", "CU": "COST507.tdb", "MN": "COST507.tdb", "NI": "COST507.tdb",
                "SI": "COST507.tdb", "CR": "COST507.tdb", "V": "COST507.tdb", "TI": "COST507.tdb",
                "C": "COST507.tdb", "AU": "AuCu-98Sun-LB.tdb"}

def unary():
    out = {}
    for el, src in UNARY_SOURCE.items():
        db = Database(os.path.join(DBDIR, src))
        out[el] = {"source": src}
        for ph in PHASES + ([SER_PHASES[el]] if el in SER_PHASES else []):
            if ph not in db.phases:
                continue
            try:
                r = calculate(db, [el, "VA"], ph, T=TGRID, P=101325, N=1, output="GM", pdens=1)
                g = np.asarray(r.GM.values).reshape(len(TGRID), -1)[:, 0]
                if np.all(np.isfinite(g)) and np.any(g != 0):
                    out[el][ph] = [round(float(x), 2) for x in g]
            except Exception as e:  # phase not defined for this element
                pass
    return out

T = Symbol("T")

def pairs():
    found = {}
    for path in sorted(glob.glob(os.path.join(DBDIR, "*.tdb")) + glob.glob(os.path.join(DBDIR, "*.TDB"))):
        name = os.path.basename(path)
        try:
            db = Database(path)
        except Exception:
            continue
        for p in db._parameters.all():
            if p["parameter_type"] != "L" or p["phase_name"] not in PHASES:
                continue
            ca = p["constituent_array"]
            sub1 = sorted(s.name for s in ca[0])
            rest_ok = all(len(s) == 1 and list(s)[0].name == "VA" for s in ca[1:])
            if len(sub1) != 2 or not rest_ok or not set(sub1) <= set(ELEMENTS) or "C" in sub1:
                continue
            a, b = sub1
            # pycalphad stores sublattice species sorted; the RK sign convention is (x_a - x_b) with a<b alphabetically
            expr = p["parameter"]
            for _ in range(10):  # resolve (nested) FUNCTION references
                syms = [s for s in expr.free_symbols if str(s) != "T"]
                if not syms:
                    break
                expr = expr.xreplace({s: db.symbols[str(s)] for s in syms if str(s) in db.symbols})
            try:
                f = lambdify([T], [expr])
                vals = np.array([float(np.asarray(f(float(t))).ravel()[0]) for t in TGRID])
            except Exception:
                continue
            # Fit A + B*T over the useful range (600-2000 K) for the game's simplified model
            m = (np.array(TGRID) >= 600) & (np.array(TGRID) <= 2000)
            B, A = np.polyfit(np.array(TGRID)[m], vals[m], 1)
            err = float(np.max(np.abs(A + B * np.array(TGRID)[m] - vals[m])))
            key = f"{a}-{b}"
            found.setdefault(key, {}).setdefault(name, {}).setdefault(p["phase_name"], {})[str(p["parameter_order"])] = {
                "A": round(float(A), 3), "B": round(float(B), 5), "fit_err": round(err, 1)}
    return found

if __name__ == "__main__":
    os.makedirs(os.path.join(HERE, "data"), exist_ok=True)
    u = unary()
    json.dump({"T": TGRID, "elements": u}, open(os.path.join(HERE, "data", "unary_ref.json"), "w"))
    pr = pairs()
    json.dump(pr, open(os.path.join(HERE, "data", "pairs_ref.json"), "w"), indent=1)
    print("unary:", {k: sorted(x for x in v if x != "source") for k, v in u.items()})
    for k, v in sorted(pr.items()):
        print(k, {db: sorted(ph) for db, ph in v.items()})
