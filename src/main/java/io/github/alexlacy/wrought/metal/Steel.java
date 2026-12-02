package io.github.alexlacy.wrought.metal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Iron-carbon model with alloy effects: a port of tools/alloysim/steel.py. Inputs are weight percents with upper-case
 * symbols; temperatures in Celsius. Everything is standard metallurgy formulas (Andrews, Grossmann, Maynier,
 * Hollomon-Jaffe), so each has a real-world basis to check against.
 */
public final class Steel {
    private Steel() {}

    static double g(Map<String, Double> wt, String k) {
        return wt.getOrDefault(k, 0.0);
    }

    public record Critical(double A1, double A3, double Acm, double Ce, double Cmax, double Teut, double TL, double TS) {}

    /**
     * How likely a hot blow is to open a crack (0 to 0.5), from what the iron holds: sulfur its manganese can't tie up,
     * copper that sweats to the surface, and carbon near or past what it can hold as a solid. Each rises smoothly.
     */
    public static double hotCrack(Map<String, Double> wt) {
        return hotCrack(wt, wt);
    }

    /** As above, where the iron ({@code wt}) is only part of a piece ({@code whole}): copper and tin anywhere in it tear the iron. */
    public static double hotCrack(Map<String, Double> wt, Map<String, Double> whole) {
        double sulfur = 0.5 * unit((g(wt, "S") - g(wt, "MN") / 8 - 0.01) / 0.1);
        double copper = 0.5 * unit((g(whole, "CU") - 0.2) / 1.0);
        double tin = 0.5 * unit((g(whole, "SN") - 0.03) / 0.3);
        double carbon = 0.5 * unit((g(wt, "C") - (critical(wt).Cmax() - 0.2)) / 0.4);
        return 1 - (1 - sulfur) * (1 - copper) * (1 - tin) * (1 - carbon);
    }

    private static double unit(double v) {
        return Math.max(0, Math.min(1, v));
    }

    public static Critical critical(Map<String, Double> wt) {
        double C = g(wt, "C"), Mn = g(wt, "MN"), Si = g(wt, "SI"), Ni = g(wt, "NI"), Cr = g(wt, "CR"), V = g(wt, "V"), As = g(wt, "AS"), Cu = g(wt, "CU");
        double P = g(wt, "P"), S = g(wt, "S");
        double A1 = 727 - 10.7 * Mn - 16.9 * Ni + 29.1 * Si + 16.9 * Cr + 290 * As;
        double A3 = 912 - 245 * Math.pow(Math.max(C, 0), 0.75) - 15.2 * Ni + 44.7 * Si + 104 * V - 30 * Mn - 20 * Cu;
        A3 = Math.max(A3, A1);
        double Ce = Math.max(0.25, 0.77 - 0.06 * Mn - 0.05 * Ni - 0.07 * Cr - 0.10 * Si - 0.10 * V);
        double Cmax = 2.11 - 0.1 * Si;
        double Teut = 1148 + 4 * Si - 3 * Mn;
        double Acm = C > Ce ? A1 + (C - Ce) * (Teut - A1) / Math.max(Cmax - Ce, 0.1) : Double.NaN;
        double TL = 1538 - 90.2 * C - (7.6 * Si + 4.9 * Mn + 34.4 * P + 38 * S + 4.7 * Cu + 3.1 * Ni + 1.3 * Cr);
        double TS = C < Cmax ? 1538 - (1538 - Teut) * C / Cmax - 2 * (7.6 * Si + 4.9 * Mn + 34.4 * P + 38 * S) : Teut;
        TS = Math.min(TS, TL);
        return new Critical(A1, A3, Acm, Ce, Cmax, Teut, TL, TS);
    }

    /** Slow-cooled phase fractions at T (Celsius). */
    public static Map<String, Double> equilibrium(Map<String, Double> wt, double T) {
        Critical t = critical(wt);
        double C = g(wt, "C");
        Map<String, Double> m = new LinkedHashMap<>();
        if (T >= t.TL()) {
            m.put("liquid", 1.0);
        } else if (T >= t.TS()) {
            double f = (T - t.TS()) / Math.max(t.TL() - t.TS(), 1);
            m.put("liquid", f);
            m.put("austenite", 1 - f);
        } else if (C > t.Cmax()) {
            double fl = (C - t.Cmax()) / (6.67 - t.Cmax());
            if (T > t.A1()) {
                m.put("austenite", 1 - fl);
                m.put("cementite", fl);
            } else {
                double fc = (C - t.Ce()) / (6.67 - t.Ce());
                m.put("pearlite", 1 - fc);
                m.put("cementite", fc);
            }
        } else if (C <= t.Ce()) {
            if (T >= t.A3()) m.put("austenite", 1.0);
            else if (T >= t.A1()) {
                double f = (T - t.A1()) / Math.max(t.A3() - t.A1(), 1);
                double fa = f + (1 - f) * C / t.Ce();
                m.put("austenite", fa);
                m.put("ferrite", 1 - fa);
            } else {
                double fp = Math.max(0, (C - 0.02) / (t.Ce() - 0.02));
                m.put("ferrite", 1 - fp);
                m.put("pearlite", fp);
            }
        } else if (T >= t.Acm()) {
            m.put("austenite", 1.0);
        } else {
            double fc = (C - t.Ce()) / (6.67 - t.Ce());
            m.put(T >= t.A1() ? "austenite" : "pearlite", 1 - fc);
            m.put("cementite", fc);
        }
        return m;
    }

    public static boolean graphitic(Map<String, Double> wt) {
        double C = g(wt, "C"), Si = g(wt, "SI");
        return C > 2.0 && Si >= 1.2 && C + Si / 3 > 3.0;
    }

    public static double idealDiameter(Map<String, Double> wt) {
        double C = Math.max(g(wt, "C"), 0.05);
        double D = 0.35 * Math.sqrt(Math.min(C, 0.9));
        double f = (1 + 3.333 * Math.min(g(wt, "MN"), 1.2)) * (1 + 0.7 * g(wt, "SI")) * (1 + 0.363 * g(wt, "NI"))
                * (1 + 2.16 * g(wt, "CR")) * (1 + 1.73 * g(wt, "V")) * (1 + 0.365 * g(wt, "CU"))
                * (1 + 2.83 * g(wt, "P")) * (1 - 0.62 * g(wt, "S"));
        return D * f;
    }

    public static double martensiteFraction(Map<String, Double> wt, String quench, double thicknessIn) {
        double H = AlloyData.INSTANCE.quenchH.get(quench);
        double Dc = idealDiameter(wt) * Math.pow(H / (H + 0.6), 0.6);
        return 1.0 / (1.0 + Math.exp(-6.0 * (Dc / thicknessIn - 1.0)));
    }

    public static double ferriteHv(Map<String, Double> wt) {
        return 100 + 25 * g(wt, "SI") + 10 * g(wt, "MN") + 200 * g(wt, "P") + 10 * g(wt, "NI") + 5 * g(wt, "CR") + 12 * g(wt, "CU") + 15 * g(wt, "V");
    }

    public static double martensiteHv(Map<String, Double> wt) {
        double C = g(wt, "C");
        double Ceff = Math.min(C, 0.6) + 0.25 * Math.max(C - 0.6, 0);
        return 127 + 949 * Ceff + 27 * g(wt, "SI") + 11 * g(wt, "MN") + 8 * g(wt, "NI") + 16 * g(wt, "CR") + 21 * Math.log10(1e5);
    }

    public static double normalizedHv(Map<String, Double> wt) {
        if (g(wt, "C") > critical(wt).Cmax()) return graphitic(wt) ? 200 : 460;
        Map<String, Double> ph = equilibrium(wt, 20);
        return ph.getOrDefault("ferrite", 0.0) * ferriteHv(wt) + ph.getOrDefault("pearlite", 0.0) * 260 + ph.getOrDefault("cementite", 0.0) * 800;
    }

    public static double temperedHv(Map<String, Double> wt, double hvQuenched, double temperC, double hours) {
        double P = (temperC + 273.15) * (20 + Math.log10(Math.max(hours, 1e-3))) / 1000;
        double resist = Math.max(0.3, 1 - 0.15 * g(wt, "CR") - 0.4 * g(wt, "V"));
        double k = Math.min(Math.max((P - 9.0) / 9.0, 0), 1) * resist;
        double early = 0.22 * Math.min(Math.max((g(wt, "C") - 0.5) / 0.3, 0), 1) * Math.min(Math.max((P - 7.5) / 2.0, 0), 1);
        return hvQuenched * (1 - 0.6 * k - early);
    }

    /**
     * How much of a quenched piece can turn hard at all (0 to 1), from where its martensite starts (Andrews) and how far
     * the change runs by room temperature (Koistinen and Marburger). It is measured against plain iron of the same
     * carbon, so that gives 1; a lot of nickel or manganese holds the iron soft however it is quenched.
     */
    public static double transforms(Map<String, Double> wt) {
        double plain = 539 - 423 * Math.min(g(wt, "C"), 1.1);
        double held = 30.4 * g(wt, "MN") + 17.7 * g(wt, "NI") + 12.1 * g(wt, "CR") + 7.5 * g(wt, "MO");
        return held <= 0 ? 1 : runs(plain - held) / runs(plain);
    }

    private static double runs(double ms) {
        return ms <= 20 ? 0 : 1 - Math.exp(-0.011 * (ms - 20));
    }

    /** Hardness (HV) and martensite fraction after a heat treatment; quench null = as cooled, temperC NaN = untempered. */
    public static double[] heatTreat(Map<String, Double> wt, String quench, double temperC, double thicknessIn) {
        double base = normalizedHv(wt);
        if (quench == null) return new double[]{base, 0};
        if (g(wt, "C") > critical(wt).Cmax()) return new double[]{base, 0};
        double fm = martensiteFraction(wt, quench, thicknessIn) * transforms(wt);
        double hvm = martensiteHv(wt);
        if (!Double.isNaN(temperC)) hvm = temperedHv(wt, hvm, temperC, 1.0);
        return new double[]{fm * hvm + (1 - fm) * Math.max(base, !quench.equals("air") ? 300 : base), fm};
    }

    public static List<String> flaws(Map<String, Double> wt) {
        List<String> out = new ArrayList<>();
        double S = g(wt, "S"), Mn = g(wt, "MN"), P = g(wt, "P"), Cu = g(wt, "CU");
        if (S > 0.03 && Mn < 8 * S) out.add("hot short (sulfur without enough manganese): cracks when forged hot");
        if (Cu > 0.3) out.add("hot short (copper): surface cracks when forged hot");
        if (P > 0.1) out.add("cold short (phosphorus): brittle in the cold");
        if (g(wt, "SI") > 3.5) out.add("brittle (high silicon)");
        if (g(wt, "C") > critical(wt).Cmax()) out.add("too much carbon to forge: it can only be cast");
        return out;
    }

    private static final int[] TEMPER_C = {200, 220, 240, 255, 270, 290, 310, 340};
    private static final String[] TEMPER_NAMES = {"faint straw", "straw", "dark straw", "brown", "purple", "dark blue", "light blue", "grey"};

    public static String temperColour(double temperC) {
        String name = "bright";
        for (int i = 0; i < TEMPER_C.length; i++) if (temperC >= TEMPER_C[i]) name = TEMPER_NAMES[i];
        return name;
    }
}
