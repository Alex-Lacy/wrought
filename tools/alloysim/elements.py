"""Element data for Wrought's alloy simulator.

Unary Gibbs energies (each element in each crystal structure) come from the SGTE
unary data inside open CALPHAD databases (see extract_reference_data.py). Silver
and arsenic are not in any bundled database, so they use simple hand models below.

Miedema and elastic parameters drive the default estimate for any element pair
without assessed data. Values are textbook approximations (de Boer et al. tables,
CRC moduli) entered from memory: good to roughly 10%, and flagged as such.
"""
import json, os
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
R = 8.314462618

# Solver elements. Carbon is handled by the dedicated iron-carbon model (steel.py);
# phosphorus and sulfur act only through the property model (props.py).
SOLVER_ELEMENTS = ["FE", "CU", "AU", "AG", "NI", "MN", "SI", "CR", "V", "TI", "AS"]
SOLUTION_PHASES = ["LIQUID", "FCC_A1", "BCC_A2", "HCP_A3"]

ATOMIC_MASS = {"FE": 55.845, "CU": 63.546, "AU": 196.967, "AG": 107.868, "NI": 58.693, "MN": 54.938,
               "SI": 28.086, "CR": 51.996, "V": 50.942, "TI": 47.867, "AS": 74.922, "C": 12.011,
               "P": 30.974, "S": 32.06, "CO": 58.933}

# Miedema: phi* (V), n_ws^(1/3) (d.u.^(1/3)), V^(2/3) (cm^2), transition metal?
# R_star: Miedema's hybridisation factor for non-transition (p-electron) elements.
MIEDEMA = {
    "FE": (4.93, 1.77, 3.69, True, 0.0),
    "CU": (4.45, 1.47, 3.70, True, 0.0),
    "AU": (5.15, 1.57, 4.70, True, 0.0),
    "AG": (4.35, 1.39, 4.72, True, 0.0),
    "NI": (5.20, 1.75, 3.52, True, 0.0),
    "MN": (4.45, 1.61, 3.78, True, 0.0),
    "CR": (4.65, 1.73, 3.74, True, 0.0),
    "V":  (4.25, 1.64, 4.12, True, 0.0),
    "TI": (3.80, 1.52, 4.82, True, 0.0),
    "SI": (4.70, 1.50, 4.20, False, 1.9),
    "AS": (4.80, 1.44, 5.20, False, 2.3),
}
# Molar volume (cm^3/mol), bulk modulus K and shear modulus G (GPa) for the elastic size-mismatch term.
ELASTIC = {
    "FE": (7.09, 170, 82), "CU": (7.11, 140, 48), "AU": (10.21, 180, 27), "AG": (10.27, 100, 30),
    "NI": (6.59, 180, 76), "MN": (7.35, 120, 80), "CR": (7.23, 160, 115), "V": (8.32, 160, 47),
    "TI": (10.64, 110, 44), "SI": (12.06, 100, 51), "AS": (12.95, 22, 8),
}
# Melting points (K), for reporting and the property model.
T_MELT = {"FE": 1811, "CU": 1358, "AU": 1337, "AG": 1235, "NI": 1728, "MN": 1519, "SI": 1687,
          "CR": 2180, "V": 2183, "TI": 1941, "AS": 1090}

# Hand unary models, relative to each element's own stable solid (G = A + B*T, J/mol).
# Ag: SGTE lattice stabilities (approx). As: liquid from fusion data; metallic structures are
# metastable for As and are guesses that only need to be "clearly unstable".
HAND_UNARY = {
    "AG": {"FCC_A1": (0.0, 0.0), "LIQUID": (11025.0, -8.891), "BCC_A2": (3400.0, -1.05), "HCP_A3": (300.0, 0.3)},
    "AS": {"PURE": (0.0, 0.0), "LIQUID": (24440.0, -22.42), "FCC_A1": (24000.0, -6.0),
           "BCC_A2": (24000.0, -4.0), "HCP_A3": (24000.0, -6.0)},
}
# Reference structure for each element (its stable solid near room temperature, within our phases).
REF_PHASE = {"FE": "BCC_A2", "CU": "FCC_A1", "AU": "FCC_A1", "AG": "FCC_A1", "NI": "FCC_A1", "MN": "BCC_A2",
             "SI": "DIAMOND_A4", "CR": "BCC_A2", "V": "BCC_A2", "TI": "HCP_A3", "AS": "PURE"}
# Stoichiometric compounds: {name: ({element: atoms per formula}, (A, B))}, where A + B*T (J per formula
# unit) is the energy of forming it from the reference elements. Fitted to known diagram points.
COMPOUNDS = {
    "CU3AS": ({"CU": 3, "AS": 1}, (-52000.0, 0.0)),  # fitted with the AS-CU pair in pairs.py
}
# Pure stoichiometric "dross" phase for elements whose stable solid is none of the solution phases.
PURE_PHASE = {"SI": "DIAMOND_A4", "AS": "PURE"}


class Unary:
    def __init__(self):
        d = json.load(open(os.path.join(HERE, "data", "unary_ref.json")))
        self.T = np.array(d["T"], dtype=float)
        self.tab = d["elements"]

    def g(self, el, phase, T):
        """Gibbs energy of pure el in phase at T (J/mol), or None if unavailable."""
        if el in HAND_UNARY:
            ab = HAND_UNARY[el].get(phase)
            return None if ab is None else ab[0] + ab[1] * T
        row = self.tab.get(el, {}).get(phase)
        if row is None:
            return None
        return float(np.interp(T, self.T, row))


def miedema_dH(a, b, ca):
    """Miedema enthalpy of mixing of a liquid a-b alloy at mole fraction ca of a (J/mol)."""
    pa, na, va, ta, ra = MIEDEMA[a]
    pb, nb, vb, tb, rb = MIEDEMA[b]
    if ta and tb:
        P = 14.1
    elif ta or tb:
        P = 12.35
    else:
        P = 10.6
    QP = 9.4
    RP = (ra * rb) if not (ta or tb) else (0.73 * (ra or rb) if (ta != tb) else 0.0)
    cb = 1.0 - ca
    csa = ca * va / (ca * va + cb * vb)
    csb = 1.0 - csa
    inter = 2 * P / (1 / na + 1 / nb) * (-(pa - pb) ** 2 + QP * (na - nb) ** 2 - RP)
    # kJ per mol of a atoms dissolved in b, scaled by surface fraction of b around a
    dH_a_in_b = va * inter
    return 1000.0 * ca * csb * dH_a_in_b


def elastic_dH(a, b, ca):
    """Size-mismatch strain energy for a solid solution (Friedel/Eshelby), J/mol."""
    Va, Ka, Ga = ELASTIC[a]
    Vb, Kb, Gb = ELASTIC[b]
    Va, Vb = Va * 1e-6, Vb * 1e-6

    def solute(Vs, Ks, Vh, Gh):
        return 2 * Ks * 1e9 * Gh * 1e9 * (Vs - Vh) ** 2 / (3 * Ks * 1e9 * Vh + 4 * Gh * 1e9 * Vs)
    cb = 1.0 - ca
    return ca * cb * (cb * solute(Va, Ka, Vb, Gb) + ca * solute(Vb, Kb, Va, Ga))


def fit_rk(func):
    """Fit Redlich-Kister L0, L1 (x_a - x_b) to a mixing function of ca."""
    xs = np.linspace(0.05, 0.95, 19)
    y = np.array([func(x) for x in xs])
    A = np.vstack([xs * (1 - xs), xs * (1 - xs) * (2 * xs - 1)]).T
    (L0, L1), *_ = np.linalg.lstsq(A, y, rcond=None)
    return float(L0), float(L1)
