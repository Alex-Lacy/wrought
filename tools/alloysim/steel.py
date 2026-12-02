"""Iron-carbon model with alloy effects. Everything here is standard metallurgy formulas (textbook or
widely used empirical fits), so each has a real-world basis to check against.

Inputs are weight percents. Temperatures in C.
"""
import math

def _g(wt, k):
    return wt.get(k, 0.0)

def critical_temps(wt):
    C, Mn, Si, Ni, Cr, V, As, Cu = (_g(wt, k) for k in ("C", "MN", "SI", "NI", "CR", "V", "AS", "CU"))
    P, S = _g(wt, "P"), _g(wt, "S")
    # Andrews (1965) empirical formulas
    A1 = 727 - 10.7 * Mn - 16.9 * Ni + 29.1 * Si + 16.9 * Cr + 290 * As
    # binary Fe-C A3 fitted to the open Fe-C CALPHAD database; alloy terms from Andrews
    A3 = 912 - 245 * max(C, 0) ** 0.75 - 15.2 * Ni + 44.7 * Si + 104 * V - 30 * Mn - 20 * Cu
    A3 = max(A3, A1)
    # eutectoid carbon falls with most alloying (rough fit to published curves)
    Ce = max(0.25, 0.77 - 0.06 * Mn - 0.05 * Ni - 0.07 * Cr - 0.10 * Si - 0.10 * V)
    Cmax = 2.11 - 0.1 * Si  # max carbon in austenite at the eutectic
    Teut = 1148 + 4 * Si - 3 * Mn
    Acm = A1 + (C - Ce) * (Teut - A1) / max(Cmax - Ce, 0.1) if C > Ce else None
    # liquidus: widely used steelmaking formula, carbon term stretched to meet the eutectic at 4.3% C
    TL = 1538 - 90.2 * C - (7.6 * Si + 4.9 * Mn + 34.4 * P + 38 * S + 4.7 * Cu + 3.1 * Ni + 1.3 * Cr)
    TS = (1538 - (1538 - Teut) * C / Cmax - 2 * (7.6 * Si + 4.9 * Mn + 34.4 * P + 38 * S)) if C < Cmax else Teut
    TS = min(TS, TL)
    return dict(A1=A1, A3=A3, Acm=Acm, Ce=Ce, Cmax=Cmax, Teut=Teut, TL=TL, TS=TS)


def equilibrium(wt, T):
    """Slow-cooled (metastable Fe-Fe3C) phase fractions at T. Returns dict phase->fraction."""
    t = critical_temps(wt)
    C = _g(wt, "C")
    if T >= t["TL"]:
        return {"liquid": 1.0}
    if T >= t["TS"]:
        f = (T - t["TS"]) / max(t["TL"] - t["TS"], 1)
        return {"liquid": f, "austenite": 1 - f}
    if C > t["Cmax"]:  # cast iron
        fl = (C - t["Cmax"]) / (6.67 - t["Cmax"])
        if T > t["A1"]:
            return {"austenite": 1 - fl, "cementite": fl}
        fc = (C - t["Ce"]) / (6.67 - t["Ce"])
        return {"pearlite": 1 - fc, "cementite": fc}
    if C <= t["Ce"]:
        if T >= t["A3"]:
            return {"austenite": 1.0}
        if T >= t["A1"]:
            f = (T - t["A1"]) / max(t["A3"] - t["A1"], 1)  # crude lever between A1 and A3
            fa = f + (1 - f) * C / t["Ce"]
            return {"austenite": fa, "ferrite": 1 - fa}
        fp = max(0.0, (C - 0.02) / (t["Ce"] - 0.02))
        return {"ferrite": 1 - fp, "pearlite": fp}
    if T >= t["Acm"]:
        return {"austenite": 1.0}
    fc = (C - t["Ce"]) / (6.67 - t["Ce"])
    if T >= t["A1"]:
        return {"austenite": 1 - fc, "cementite": fc}
    return {"pearlite": 1 - fc, "cementite": fc}


def graphitic(wt):
    """Cast iron goes grey (graphite flakes, machinable, softer) rather than white (cementite, very hard)
    when silicon is high enough: carbon equivalent and Si threshold, a well-known foundry rule."""
    C, Si = _g(wt, "C"), _g(wt, "SI")
    return C > 2.0 and Si >= 1.2 and C + Si / 3 > 3.0


# Grossmann hardenability: ideal critical diameter (inches) = base(C) x product of alloy factors
def ideal_diameter(wt):
    C = max(_g(wt, "C"), 0.05)
    D = 0.35 * math.sqrt(min(C, 0.9))
    f = ((1 + 3.333 * min(_g(wt, "MN"), 1.2)) * (1 + 0.7 * _g(wt, "SI")) * (1 + 0.363 * _g(wt, "NI")) *
         (1 + 2.16 * _g(wt, "CR")) * (1 + 1.73 * _g(wt, "V")) * (1 + 0.365 * _g(wt, "CU")) *
         (1 + 2.83 * _g(wt, "P")) * (1 - 0.62 * _g(wt, "S")))
    return D * f

QUENCH_H = {"brine": 2.0, "water": 1.0, "honey": 0.5, "oil": 0.35, "tallow": 0.3, "air": 0.02, "dark_water": 3.0, "brightwater": 3.0}

def martensite_fraction(wt, quench, thickness_in):
    Dc = ideal_diameter(wt) * (QUENCH_H[quench] / (QUENCH_H[quench] + 0.6)) ** 0.6
    return 1.0 / (1.0 + math.exp(-6.0 * (Dc / thickness_in - 1.0)))


def ferrite_hv(wt):
    # solid-solution strengthening of ferrite (Pickering-type coefficients converted to HV)
    return (100 + 25 * _g(wt, "SI") + 10 * _g(wt, "MN") + 200 * _g(wt, "P") + 10 * _g(wt, "NI") +
            5 * _g(wt, "CR") + 12 * _g(wt, "CU") + 15 * _g(wt, "V"))

def martensite_hv(wt, cooling_c_per_h=1e5):
    C = _g(wt, "C")
    Ceff = min(C, 0.6) + 0.25 * max(C - 0.6, 0)  # saturation and retained austenite at high carbon
    return (127 + 949 * Ceff + 27 * _g(wt, "SI") + 11 * _g(wt, "MN") + 8 * _g(wt, "NI") + 16 * _g(wt, "CR") +
            21 * math.log10(cooling_c_per_h))  # Maynier et al. form

def normalized_hv(wt, pearlite_hv=260):
    if _g(wt, "C") > critical_temps(wt)["Cmax"]:
        return 200 if graphitic(wt) else 460  # grey vs white cast iron
    ph = equilibrium(wt, 20)
    return ph.get("ferrite", 0) * ferrite_hv(wt) + ph.get("pearlite", 0) * pearlite_hv + ph.get("cementite", 0) * 800

def tempered_hv(wt, hv_quenched, temper_c, hours=1.0):
    """Hollomon-Jaffe tempering parameter; Cr and V resist softening."""
    P = (temper_c + 273.15) * (20 + math.log10(max(hours, 1e-3))) / 1000
    resist = max(0.3, 1 - 0.15 * _g(wt, "CR") - 0.4 * _g(wt, "V"))
    k = min(max((P - 9.0) / 9.0, 0.0), 1.0) * resist
    # high-carbon martensite loses hardness fast at low temperatures (carbon leaves the lattice as
    # fine carbides); fitted to 1095 at 205 and 260 C and 1080 at 315 C (handbook HRC, converted)
    early = 0.22 * min(max((_g(wt, "C") - 0.5) / 0.3, 0.0), 1.0) * min(max((P - 7.5) / 2.0, 0.0), 1.0)
    return hv_quenched * (1 - 0.6 * k - early)

TEMPER_COLOURS = [(200, "faint straw"), (220, "straw"), (240, "dark straw"), (255, "brown"), (270, "purple"),
                  (290, "dark blue"), (310, "light blue"), (340, "grey")]

def temper_colour(temper_c):
    name = "bright"
    for t, n in TEMPER_COLOURS:
        if temper_c >= t:
            name = n
    return name


def heat_treat(wt, quench=None, temper_c=None, thickness_in=0.3):
    """Hardness (HV) and martensite fraction after a heat treatment from the austenite range."""
    base = normalized_hv(wt)
    if quench is None:
        return {"hv": base, "martensite": 0.0}
    if _g(wt, "C") > critical_temps(wt)["Cmax"]:
        return {"hv": base, "martensite": 0.0, "note": "cast iron cracks if quenched"}
    fm = martensite_fraction(wt, quench, thickness_in)
    hvm = martensite_hv(wt)
    if temper_c is not None:
        hvm = tempered_hv(wt, hvm, temper_c)
    return {"hv": fm * hvm + (1 - fm) * max(base, 300 if quench != "air" else base), "martensite": fm}


def flaws(wt):
    """Real impurity effects on iron and steel."""
    out = []
    S, Mn, P, Cu = _g(wt, "S"), _g(wt, "MN"), _g(wt, "P"), _g(wt, "CU")
    if S > 0.03 and Mn < 8 * S:
        out.append("hot short (sulfur without enough manganese): cracks when forged hot")
    if Cu > 0.3:
        out.append("hot short (copper): surface cracks when forged hot")
    if P > 0.1:
        out.append("cold short (phosphorus): brittle in the cold")
    if _g(wt, "SI") > 3.5:
        out.append("brittle (high silicon)")
    if _g(wt, "C") > critical_temps(wt)["Cmax"]:
        out.append("cast iron: cannot be forged, only cast")
    return out
