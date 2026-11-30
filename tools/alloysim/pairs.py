"""Binary interaction parameters (Redlich-Kister, L_k = A + B*T) for every element pair.

Priority, highest first:
  1. assessed   - pulled from an open CALPHAD database (data/pairs_ref.json)
  2. literature - published assessments entered by hand. These were typed from memory, so each
                  is checked against known phase-diagram points in validate.py before we trust it.
  3. estimate   - Miedema chemical term (+ elastic size mismatch for solids). Rough by nature.

Key order is alphabetical ("AG-CU"), and L1 multiplies (x_first - x_second), matching CALPHAD.
"""
import itertools, json, os
from elements import SOLVER_ELEMENTS, SOLUTION_PHASES, miedema_dH, elastic_dH, fit_rk

HERE = os.path.dirname(os.path.abspath(__file__))

# Which bundled database to use for pairs found in more than one.
ASSESSED_PICK = {
    "AU-CU": "AuCu-98Sun-LB.tdb", "CR-FE": "mc_fecocrnbti.tdb", "CR-NI": "CrNi-21Hao-3g.tdb",
    "CR-TI": "mc_fecocrnbti.tdb", "CR-V": "CrV-92Lee-LB.tdb", "CU-NI": "COST507.tdb",
    "FE-NI": "Cr-Fe-Ni_shallow_bcc.tdb", "FE-TI": "mc_fecocrnbti.tdb", "MN-TI": "MnTi-23Wal-3g.tdb",
}

# Hand-entered published assessments: {pair: {phase: [(A0,B0), (A1,B1), ...]}}
LITERATURE = {
    # Values checked against open TDB files (SSOL2 agcu.TDB, OpenCalphad COST507R, steel TDBs from the
    # pycalphad/OpenCalphad example sets). Magnetic terms are not modelled.
    # Ag-Cu: SGTE SSOL2 (agcu.TDB)
    "AG-CU": {"LIQUID": [(17534.6, -4.45479), (2251.3, -2.6733), (492.7, 0.0)],
              "FCC_A1": [(33819.1, -8.1236), (-5601.9, 1.32997)],
              "BCC_A2": [(35000.0, -8.0)], "HCP_A3": [(35000.0, -8.0)]},
    # Hassam et al. Ag-Au (near-ideal, weakly negative)
    "AG-AU": {"LIQUID": [(-16402.0, 1.14)], "FCC_A1": [(-15599.0, 0.0)]},
    # Cu-Fe: Ansara & Jansson, COST507R
    "CU-FE": {"LIQUID": [(36087.987, -2.3296885), (324.52964, -0.032700618), (10355.386, -3.6029763)],
              "FCC_A1": [(48232.565, -8.6095425), (8861.8816, -5.2897513)],
              "BCC_A2": [(39257.976, -4.1498304)]},
    # Fe-Ni: liquid Lee (1993); fcc and bcc from the open steel TDB (chemical part only)
    "FE-NI": {"LIQUID": [(-16911.0, 5.1622), (10180.0, -4.146656)],
              "FCC_A1": [(-12054.355, 3.27413), (11082.1315, -4.45077), (-725.805174, 0.0)],
              "BCC_A2": [(-956.63, -1.28726), (1789.03, -1.92912)]},
    # Fe-Mn: Huang (1989)
    "FE-MN": {"LIQUID": [(-3950.0, 0.489), (1145.0, 0.0)],
              "FCC_A1": [(-7762.0, 3.865), (-259.0, 0.0)],
              "BCC_A2": [(-2759.0, 1.237)],
              "HCP_A3": [(-5582.0, 3.865), (273.0, 0.0)]},
    # Fe-Si: Lacaze & Sundman (1991); bcc is the disordered part only (B2/D03 ordering not modelled)
    "FE-SI": {"LIQUID": [(-164434.6, 41.9773), (0.0, -21.523), (-18821.542, 22.07), (9695.8, 0.0)],
              "FCC_A1": [(-125248.0, 41.116), (-142707.6, 0.0), (89907.3, 0.0)],
              "BCC_A2": [(-153141.0, 46.48), (-92352.0, 0.0), (62240.0, 0.0)]},
    # Cu-As: FITTED (with the Cu3As compound in elements.py) to As solubility in Cu of 6.8 at% at
    # 685 C and Cu3As melting congruently at 827 C. No open assessment found. The eutectic is not reproduced.
    "AS-CU": {"LIQUID": [(-25000.0, 0.0), (50000.0, 0.0)], "FCC_A1": [(-54000.0, 0.0)]},
    # Cu-Ni liquid: Mey (1992), as in COST507R (solids come from COST507)
    "CU-NI": {"LIQUID": [(12048.61, 1.29893), (-1861.61, 0.94201)]},
}


def _assessed():
    d = json.load(open(os.path.join(HERE, "data", "pairs_ref.json")))
    out = {}
    for pair, src in ASSESSED_PICK.items():
        if pair in d and src in d[pair]:
            out[pair] = {ph: [(v[str(k)]["A"], v[str(k)]["B"]) if str(k) in v else (0.0, 0.0)
                              for k in range(max(int(o) for o in v) + 1)]
                         for ph, v in d[pair][src].items()}
    return out


def _estimate(a, b):
    L0l, L1l = fit_rk(lambda x: miedema_dH(a, b, x) + miedema_dH(b, a, 1 - x))
    # Miedema's formula is per mole of solute; the symmetric average above double counts, so halve.
    L0l, L1l = L0l / 2, L1l / 2
    L0e, L1e = fit_rk(lambda x: elastic_dH(a, b, x))
    solid = [(L0l + L0e, 0.0), (L1l + L1e, 0.0)]
    return {"LIQUID": [(L0l, 0.0), (L1l, 0.0)], "FCC_A1": solid, "BCC_A2": solid, "HCP_A3": solid}


def build():
    """Return {pair: {phase: [(A,B),...]}} and {pair: {phase: source}} for all solver pairs."""
    assessed = _assessed()
    params, source = {}, {}
    for a, b in itertools.combinations(sorted(SOLVER_ELEMENTS), 2):
        key = f"{a}-{b}"
        est = _estimate(a, b)
        params[key], source[key] = {}, {}
        for ph in SOLUTION_PHASES:
            if ph in assessed.get(key, {}):
                params[key][ph], source[key][ph] = assessed[key][ph], "assessed"
            elif ph in LITERATURE.get(key, {}):
                params[key][ph], source[key][ph] = LITERATURE[key][ph], "literature"
            elif ph == "HCP_A3" and "FCC_A1" in LITERATURE.get(key, {}):
                params[key][ph], source[key][ph] = LITERATURE[key]["FCC_A1"], "literature (fcc copy)"
            elif ph == "BCC_A2" and "FCC_A1" in LITERATURE.get(key, {}):
                params[key][ph], source[key][ph] = LITERATURE[key]["FCC_A1"], "literature (fcc copy)"
            else:
                params[key][ph], source[key][ph] = est[ph], "estimate"
    return params, source


if __name__ == "__main__":
    p, s = build()
    for k in sorted(p):
        print(k, {ph: (s[k][ph], round(p[k][ph][0][0] + 1000 * p[k][ph][0][1])) for ph in p[k]})
