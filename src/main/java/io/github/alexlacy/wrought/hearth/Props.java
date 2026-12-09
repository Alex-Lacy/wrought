package io.github.alexlacy.wrought.hearth;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Physical properties of hearth phases from composition only (properties.py): density, volume, viscosity, surface
 * tension. Tables come from hearth_data.json ("props"); never looked up by phase name, only by species and kind.
 */
public final class Props {
    private Props() {}

    static final JsonObject P = Thermo.D.getAsJsonObject("props");
    /** element → liquid density at Tm, dρ/dT, Tm, solid density at 20 °C, η0 mPa·s, E kJ/mol, σ N/m. */
    public static final Map<String, double[]> METAL = arrays(P.getAsJsonObject("metal"));
    static final Map<String, Double> OX_V = Thermo.numbers(P.getAsJsonObject("ox_v"));
    static final Map<String, Double> OX_SIGMA = Thermo.numbers(P.getAsJsonObject("ox_sigma"));
    static final Map<String, double[]> SULF = arrays(P.getAsJsonObject("sulf"));
    static final Map<String, Double> SOLID_RHO = Thermo.numbers(P.getAsJsonObject("solid_rho"));
    static final double[] V_SIO2 = Thermo.doubles(P.getAsJsonArray("v_sio2")), V_ALO15 = Thermo.doubles(P.getAsJsonArray("v_alo15"));
    /** Slag components written per two cations (M₂O₃-type): counted as halves in the Riboud model. */
    static final Set<String> HALF = Set.of("ALO1.5", "FEO1.5", "CUO0.5", "PO2.5", "SBO1.5");
    static final List<String> MODIFIERS = List.of("CAO", "MGO", "MNO", "FEO", "FEO1.5", "NIO", "CUO0.5", "ZNO", "PBO", "SBO1.5");

    static Map<String, double[]> arrays(JsonObject o) {
        Map<String, double[]> m = new HashMap<>();
        for (var e : o.entrySet()) m.put(e.getKey(), Thermo.doubles(e.getValue().getAsJsonArray()));
        return m;
    }

    static boolean metallic(String kind) {
        return kind.equals("metal liquid") || kind.equals("metal");
    }

    public static double volume(Equilibrium.PhaseOut ph, double t) {
        String kind = ph.kind();
        if (metallic(kind)) {
            double v = 0;
            for (var e : ph.elements().entrySet()) {
                double[] m = METAL.get(e.getKey());
                double rho = kind.equals("metal liquid") ? m[0] + m[1] * (t - m[2]) : m[3] * (1 - 3 * 1.4e-5 * (t - 293));
                v += e.getValue() * Thermo.am(e.getKey()) / rho;
            }
            return v;
        }
        if (kind.equals("oxide liquid") || kind.equals("sulfide liquid")) {
            Map<String, Double> sp = ph.species();
            double n = 0;
            for (double x : sp.values()) n += x;
            double xs = sp.getOrDefault("SIO2", 0.0) / n, xa = sp.getOrDefault("ALO1.5", 0.0) / n;
            double v = 0;
            for (var e : sp.entrySet()) {
                String c = e.getKey();
                double[] s = SULF.get(c);
                if (s != null) {
                    double mm = 0;
                    for (var a : Thermo.parse(c).entrySet()) mm += Thermo.am(a.getKey()) * a.getValue();
                    v += e.getValue() * mm / (s[0] * (1 - 1e-4 * (t - s[1])));
                    continue;
                }
                double vm;
                if (c.equals("SIO2")) vm = V_SIO2[0] + V_SIO2[1] * xs;
                else if (c.equals("ALO1.5")) vm = V_ALO15[0] + V_ALO15[1] * xa + V_ALO15[2] * xa * xa;
                else vm = OX_V.getOrDefault(c, 16.0);
                v += e.getValue() * vm * (1 + 1e-4 * (t - 1773));
            }
            return v;
        }
        double rho = SOLID_RHO.getOrDefault(ph.base(), 4.0) * (1 - 3 * 1.2e-5 * (t - 293));
        return ph.massG() / rho;
    }

    public static double density(Equilibrium.PhaseOut ph, double t) {
        return ph.massG() / volume(ph, t);
    }

    public static double viscosity(Equilibrium.PhaseOut ph, double t) {
        switch (ph.kind()) {
            case "metal liquid" -> {
                double n = 0, lneta = 0;
                for (var e : ph.elements().entrySet()) if (METAL.get(e.getKey())[4] > 0) n += e.getValue();
                for (var e : ph.elements().entrySet()) {
                    double[] m = METAL.get(e.getKey());
                    if (m[4] <= 0) continue;
                    lneta += e.getValue() / n * Math.log(m[4] * 1e-3 * Math.exp(m[5] * 1000 / (Thermo.R * t)));
                }
                return Math.exp(lneta);
            }
            case "sulfide liquid" -> {
                return 0.01;
            }
            case "oxide liquid" -> {
                Map<String, Double> ox = new HashMap<>();
                double tot = 0;
                for (var e : ph.species().entrySet()) {
                    double v = HALF.contains(e.getKey()) ? e.getValue() / 2 : e.getValue();
                    ox.put(e.getKey(), v);
                    tot += v;
                }
                double xmod = 0;
                for (String c : MODIFIERS) xmod += ox.getOrDefault(c, 0.0);
                xmod /= tot;
                double xal = ox.getOrDefault("ALO1.5", 0.0) / tot;
                double lnA = -19.81 + 1.73 * xmod - 35.76 * xal;
                double b = 31140 - 23896 * xmod + 68833 * xal;
                return Math.exp(lnA) * t * Math.exp(b / t);
            }
            default -> {
                return Double.POSITIVE_INFINITY;
            }
        }
    }

    public static double surfaceTension(Equilibrium.PhaseOut ph, double t) {
        String kind = ph.kind();
        if (metallic(kind)) {
            double n = 0, s = 0;
            for (double v : ph.elements().values()) n += v;
            for (var e : ph.elements().entrySet()) {
                double sig = METAL.get(e.getKey())[6];
                if (sig > 0) s += e.getValue() / n * sig;
            }
            return s;
        }
        if (kind.equals("oxide liquid")) {
            double n = 0, s = 0;
            for (double v : ph.species().values()) n += v;
            for (var e : ph.species().entrySet()) s += e.getValue() / n * OX_SIGMA.getOrDefault(e.getKey(), 0.5);
            return s - 1e-4 * (t - 1773);
        }
        if (kind.equals("sulfide liquid")) return 0.35;
        return Double.NaN;
    }
}
