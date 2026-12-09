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

    public static final double R_COMB = c("R_COMB"), L_B_CM = c("L_B_CM"), E_B = c("E_B"), T_REF = c("T_REF");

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

    /** CO₂/CO at a spot distCm of charcoal away from the tuyere (above or below it). */
    public static double ratioAt(double distCm, double t, double rTuyere) {
        return relax(rTuyere, t, Math.abs(distCm));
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
