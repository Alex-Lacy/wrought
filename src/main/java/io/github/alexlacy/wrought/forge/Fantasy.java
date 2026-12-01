package io.github.alexlacy.wrought.forge;

import io.github.alexlacy.wrought.metal.Alloy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The advanced metals: netherite, and above it mithril (light and fast) and hihiirokane (heavy, hot and hard). The
 * alloy model knows nothing of them, so each has a fixed set of base properties here, and a piece that mixes them with
 * real metal sits between the two by weight.
 *
 * <p>All three behave like iron where carbon and process are concerned. With no carbon they are plain metal that no
 * quench hardens. Carbon dissolved in the melt (they take it up from charcoal as molten iron does, and lose it to
 * blown air) hardens them a little as cast and decides how hard a quench makes them: nothing under 0.05%, all of it
 * from {@link #EUTECTOID}%. More than that costs toughness, and past {@link #CAST}% the metal is brittle like cast
 * iron, cracks in a quench and can only be fined back down. Hardened metal is glass-hard and brittle until tempered.
 */
public final class Fantasy {
    private Fantasy() {}

    /**
     * One made-up metal: hardness as cast, cold-hammered and as quenched (HV), toughness index, density (g/cm3), where
     * it melts (C) and the temperature a quench must start above.
     */
    public record Kind(String key, double hv, double hvWorked, double hvQuenched, double toughness, double density, double solidus, double liquidus,
                       double critical) {}

    public static final String MITHRIL = "mithril", HIHIIROKANE = "hihiirokane", NETHERITE = "netherite";
    /** Carbon (wt%) for a full quench response, and where the metal turns to brittle cast metal: iron's own numbers. */
    public static final double EUTECTOID = 0.8, CAST = 2.1, MIN_CARBON = 0.05;
    /** Hardness carbon adds as cast at the eutectoid, the toughness lost between there and the cast limit, and what is left past it. */
    public static final double CARBON_HARDENS = 0.2, HIGH_CARBON_COST = 0.4, CAST_TOUGHNESS = 0.25;
    /** Each percent of carbon lowers the melting range this much (C). */
    public static final double CARBON_MELTS = 70;
    public static final Map<String, Kind> KINDS = Map.of(
            NETHERITE, new Kind(NETHERITE, 420, 540, 1050, 0.95, 9.0, 1350, 1400, 850),
            MITHRIL, new Kind(MITHRIL, 380, 480, 900, 1.0, 4.2, 1180, 1230, 700),
            HIHIIROKANE, new Kind(HIHIIROKANE, 480, 600, 1150, 0.85, 13.5, 1450, 1500, 1000),
            // antarcticite (see Frost): a salt, not a metal. Light, sharp, melts at 30 C and no quench hardens it
            Frost.KEY, new Kind(Frost.KEY, 650, 650, 650, 0.5, 1.7, 29, 30, Double.NaN));
    /** What a fresh quench leaves of the toughness, and how far up the temper range it is all back. */
    public static final double QUENCHED_TOUGHNESS = 0.35, TEMPERED_AT = 0.45;
    /** From this share of hihiirokane or netherite a tool doesn't burn: fire and lava don't destroy it. */
    public static final double WARM = 0.5;

    public static boolean isKey(String element) {
        return KINDS.containsKey(element);
    }

    /** The share of the piece's metal (additives aside) that is made-up metal, 0 to 1. */
    public static double share(Map<String, Double> composition) {
        double fantasy = 0, all = 0;
        for (var e : composition.entrySet()) {
            if (Additives.isKey(e.getKey()) || e.getKey().equals("c") || e.getKey().equals("p") || e.getKey().equals("s")) continue;
            all += e.getValue();
            if (isKey(e.getKey())) fantasy += e.getValue();
        }
        return all <= 0 ? 0 : fantasy / all;
    }

    /** The made-up metals in the piece averaged by weight, or null if it has none. */
    static Kind kind(Map<String, Double> composition) {
        double total = 0, hardening = 0;
        double[] v = new double[8];
        for (var e : composition.entrySet()) {
            Kind k = KINDS.get(e.getKey());
            if (k == null) continue;
            double w = e.getValue();
            total += w;
            double[] of = {k.hv, k.hvWorked, k.hvQuenched, k.toughness, k.density, k.solidus, k.liquidus, k.critical};
            for (int i = 0; i < 7; i++) v[i] += w * of[i];
            if (!Double.isNaN(k.critical)) { // the critical temperature is that of the part that hardens at all
                v[7] += w * k.critical;
                hardening += w;
            }
        }
        if (total <= 0) return null;
        for (int i = 0; i < 7; i++) v[i] /= total;
        v[7] = hardening <= 0 ? Double.NaN : v[7] / hardening;
        return new Kind("", v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7]);
    }

    /** The temperature (C) a quench must start above to harden the made-up metal in this piece, or NaN with none. */
    public static double critical(Map<String, Double> composition) {
        Kind k = kind(composition);
        return k == null ? Double.NaN : k.critical;
    }

    /** The share of the piece that takes carbon as iron does: iron itself and the three advanced metals. */
    public static double ferrous(Map<String, Double> composition) {
        return composition.getOrDefault("fe", 0.0) + composition.getOrDefault(MITHRIL, 0.0) + composition.getOrDefault(HIHIIROKANE, 0.0) + composition.getOrDefault(NETHERITE, 0.0);
    }

    /** How far a quench hardens the advanced metal in a piece with this much carbon (wt%), 0 to 1. */
    public static double response(double carbonPct) {
        return carbonPct < MIN_CARBON || carbonPct > CAST ? 0 : Math.min(1, carbonPct / EUTECTOID);
    }

    /** The whole batch turned to mithril: every metal in it, with its carbon and whatever else is dissolved in it left as it was. */
    public static Map<String, Double> transmute(Map<String, Double> composition) {
        Map<String, Double> out = new LinkedHashMap<>();
        double metal = 0;
        for (var e : composition.entrySet()) {
            if (Additives.isKey(e.getKey()) || e.getKey().equals("c")) out.put(e.getKey(), e.getValue());
            else metal += e.getValue();
        }
        if (metal > 0) out.put(MITHRIL, metal);
        return out;
    }

    /**
     * The piece's properties with its made-up metal counted in. {@code rest} is what the alloy model makes of the real
     * metal in it (it ignores the made-up elements).
     */
    public static Alloy.Properties properties(Metal m, Alloy.Properties rest, double inclusions) {
        Kind k = kind(m.composition());
        if (k == null) return rest;
        double f = share(m.composition());
        double hv = k.hv, worked = k.hvWorked, tough = k.toughness * Alloy.inclusionFactor(inclusions);
        List<String> flaws = new java.util.ArrayList<>(rest.flaws());
        flaws.remove("no metal: it is all dross"); // the model sees only the carbon
        if (!Double.isNaN(k.critical)) {
            double carbon = m.carbonPct(), response = response(carbon);
            double harder = 1 + CARBON_HARDENS * Math.min(carbon, CAST) / EUTECTOID;
            hv *= harder;
            worked *= harder;
            if (carbon > CAST) {
                tough *= CAST_TOUGHNESS;
                flaws.add("too much carbon: brittle as cast iron");
            } else if (carbon > EUTECTOID) tough *= 1 - HIGH_CARBON_COST * (carbon - EUTECTOID) / (CAST - EUTECTOID);
            if (m.isQuenched() && response > 0) {
                // steel-like: glass-hard and brittle from the quench; tempering trades hardness for toughness
                double x = m.temperC() < 100 ? 0 : Math.max(0, Math.min(1, (m.temperC() - 150) / (k.critical - 150)));
                double full = worked + (k.hvQuenched - worked) * response;
                hv = worked = full - (full - worked) * Math.pow(x, 1.5);
                double asQuenched = 1 - (1 - QUENCHED_TOUGHNESS) * response;
                tough *= asQuenched + (1 - asQuenched) * Math.min(1, x / TEMPERED_AT);
            }
        }
        if (f >= 0.9999 || rest.density() <= 1) return new Alloy.Properties(hv, worked, hv, tough, k.density, rest.colour(), List.of(), List.of(), flaws);
        double r = 1 - f;
        return new Alloy.Properties(f * hv + r * rest.hvAnnealed(), f * worked + r * rest.hvWorked(), f * hv + r * rest.edgeHv(),
                f * tough + r * rest.toughness(), f * k.density + r * rest.density(), rest.colour(), rest.phases(), rest.parts(), flaws);
    }

    /** Solidus and liquidus (C) with the made-up metal counted in; {@code rest} is the real metal's range. */
    public static double[] meltingRange(Map<String, Double> composition, double[] rest) {
        Kind k = kind(composition);
        if (k == null) return rest;
        double f = share(composition);
        double lower = Double.isNaN(k.critical) ? 0 : CARBON_MELTS * Math.min(4, 100 * composition.getOrDefault("c", 0.0));
        if (f >= 0.9999 || Double.isNaN(rest[0])) return new double[]{k.solidus - lower, k.liquidus - lower};
        return new double[]{Math.round(f * k.solidus + (1 - f) * rest[0]), Math.round(f * k.liquidus + (1 - f) * rest[1])};
    }
}
