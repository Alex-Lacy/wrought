package io.github.alexlacy.wrought.hearth;

import java.util.ArrayList;
import java.util.List;

/**
 * Furnace gas from the tuyere up (gasflow.py). Air burns to a CO₂-rich gas at the tuyere; crossing hot charcoal,
 * CO₂ + C = 2 CO turns it toward the charcoal's own equilibrium at a rate set by temperature; up the shaft, oxygen
 * the pieces give up turns CO back into CO₂. Names no material.
 */
public final class GasFlow {
    private GasFlow() {}

    static double c(String k) {
        return Thermo.CONSTANTS.getAsJsonObject("gasflow").get(k).getAsDouble();
    }

    public static final double R_COMB = c("R_COMB"), L_B_CM = c("L_B_CM"), E_B = c("E_B"), T_REF = c("T_REF"),
            BED_VOID = c("BED_VOID"), D_GAS_293 = c("D_GAS_293"), TORTUOSITY = c("TORTUOSITY");

    public static double lB(double t) {
        return L_B_CM * Math.exp(E_B / Thermo.R * (1.0 / t - 1.0 / T_REF));
    }

    /** CO₂/CO after the gas crosses distCm of charcoal at t, starting from r. */
    public static double relax(double r, double t, double distCm) {
        double rEq = Thermo.co2CoBoudouard(t);
        if (r <= rEq || distCm <= 0) return r;
        double x0 = r / (1 + 2 * r), xe = rEq / (1 + 2 * rEq);
        double x = xe + (x0 - xe) * Math.exp(-distCm / lB(t));
        return x / (1 - 2 * x);
    }

    /** CO₂/CO at a spot distCm of charcoal away from the tuyere, the gas flowing both ways (the old rule). */
    public static double ratioAt(double distCm, double t, double rTuyere) {
        return relax(rTuyere, t, Math.abs(distCm));
    }

    /** Superficial gas velocity (m/s) of the blast through the furnace cross-section. */
    public static double uGas(double gasMol, double dtH, double t, double areaCm2) {
        if (gasMol <= 0 || dtH <= 0) return 0.0;
        return gasMol / (dtH * 3600.0) * Thermo.R * t / 1.0e5 / (areaCm2 * 1e-4);
    }

    /**
     * How far (cm) the blast's CO₂ reaches into charcoal where the gas does not flow (below the tuyere, around the
     * bloom): diffusion against the Boudouard reaction, L = sqrt(D_eff / k), with k = u / L_B.
     */
    public static double lD(double t, double u) {
        if (u <= 0) return 0.0;
        double dEff = D_GAS_293 * Math.pow(t / 293.15, 1.75) * BED_VOID / TORTUOSITY;
        double k = u / (lB(t) / 100.0);
        return 100.0 * Math.sqrt(dEff / k);
    }

    /**
     * CO₂/CO at a spot distCm below the tuyere (negative: above it). Above, the blast flows up and relaxes over L_B.
     * Below, the gas does not flow: the blast's CO₂ only diffuses in and is used up within lD (millimetres). u null:
     * the old flowing rule both ways.
     */
    public static double ratioAt(double distCm, double t, double rTuyere, Double u) {
        if (distCm <= 0 || u == null) return relax(rTuyere, t, Math.abs(distCm));
        double l = lD(t, u);
        double rEq = Thermo.co2CoBoudouard(t);
        if (l <= 0 || rTuyere <= rEq) return rEq;
        double x0 = rTuyere / (1 + 2 * rTuyere), xe = rEq / (1 + 2 * rEq);
        double x = xe + (x0 - xe) * Math.exp(-distCm / l);
        return x / (1 - 2 * x);
    }

    /** Carbon potential over a body spanning lo..hi cm below the tuyere: the gas's carbon activity averaged, then back to a potential. */
    public static double meanMuC(double loCm, double hiCm, double t, double rTuyere, Double u) {
        int n = 8;
        double acts = 0;
        for (int i = 0; i < n; i++) {
            double d = loCm + (hiCm - loCm) * (i + 0.5) / n;
            acts += Math.exp(Thermo.muCGas(t, ratioAt(d, t, rTuyere, u)) / (Thermo.R * t));
        }
        return Thermo.R * t * Math.log(acts / n);
    }

    public static double ratioAt(double distCm, double t) {
        return ratioAt(distCm, t, R_COMB);
    }

    /** One shaft layer, bottom first: temperature (K), height (cm), oxygen its pieces gave up this step, gas O flow. */
    public record Layer(double t, double heightCm, double oAdded, double gasO) {}

    /** The CO₂/CO each layer sees at its middle. */
    public static List<Double> shaftProfile(List<Layer> layers, double rTuyere) {
        List<Double> out = new ArrayList<>();
        double r = rTuyere;
        double oGas = layers.isEmpty() ? 1.0 : layers.get(0).gasO();
        for (Layer l : layers) {
            out.add(relax(r, l.t(), l.heightCm() / 2));
            r = relax(r, l.t(), l.heightCm());
            if (l.oAdded() > 0 && oGas > 0) {
                double nCo = oGas / (1 + 2 * r), nCo2 = r * nCo;
                double take = Math.min(l.oAdded(), nCo * 0.999);
                nCo -= take;
                nCo2 += take;
                oGas += take;
                r = nCo2 / nCo;
            }
        }
        return out;
    }
}
