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
    # Hayes, Lukas, Effenberg, Petzow (1986) Ag-Cu
    "AG-CU": {"LIQUID": [(17384.37, -4.46438), (1660.74, -2.31516)],
              "FCC_A1": [(34532.12, -9.11258), (-5996.40, 1.72545)]},
    # Hassam et al. Ag-Au (near-ideal, weakly negative)
    "AG-AU": {"LIQUID": [(-16402.0, 1.14)], "FCC_A1": [(-15599.0, 0.0)]},
    # Chen & Jin (1995) Cu-Fe, rounded
    "CU-FE": {"LIQUID": [(36088.0, -2.32968), (324.53, -0.0327), (10355.4, -3.60297)],
              "FCC_A1": [(48232.5, -8.65575), (8954.6, 0.0)],
              "BCC_A2": [(41033.0, -6.022)]},
    # Fe-Ni (Dinsdale/Chart type assessment), liquid and fcc
    "FE-NI": {"LIQUID": [(-18378.86, 6.03912), (9228.1, -3.54642)],
              "FCC_A1": [(-12054.355, 3.27413), (11082.1315, -4.4507), (-725.805174, 0.0)]},
    # Huang (1989) Fe-Mn
    "FE-MN": {"LIQUID": [(-3950.0, 0.489), (1145.0, 0.0)],
              "FCC_A1": [(-7762.0, 3.865), (-259.0, 0.0)],
              "BCC_A2": [(-2759.0, 1.237)]},
    # Fe-Si: fcc from Lacaze & Sundman (1991); bcc and liquid FITTED here so the gamma loop closes
    # near 4 to 5 at% Si at 1150 C and Fe-15at%Si stays solid to about 1380 C. Ordering (B2/D03) not modelled.
    "FE-SI": {"LIQUID": [(-115000.0, 41.116)], "FCC_A1": [(-125247.7, 41.116)], "BCC_A2": [(-121600.0, 41.116)]},
    # Cu-As: FITTED (with the Cu3As compound in elements.py) to As solubility in Cu of about 7 at% at
    # 685 C and Cu3As melting near 830 C. The eutectic is not reproduced.
    "AS-CU": {"LIQUID": [(-25000.0, 0.0), (50000.0, 0.0)], "FCC_A1": [(-54000.0, 0.0)]},
    # Mey (1992) Cu-Ni liquid (solids come from COST507)
    "CU-NI": {"LIQUID": [(12048.61, 1.29963), (-1861.61, 0.94201)]},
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
