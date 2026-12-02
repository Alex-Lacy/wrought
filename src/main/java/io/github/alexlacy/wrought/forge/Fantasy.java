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
 * <p>Mithril behaves like copper: it takes up no carbon (in a melt the carbon floats off as dross), no quench hardens
 * it, and it hardens under the cold hammer instead. Netherite and hihiirokane behave like iron where carbon and
 * process are concerned. With no carbon they are plain metal that no
 * quench hardens. Carbon dissolved in the melt (they take it up from charcoal as molten iron does, and lose it to
 * blown air) hardens them a little as cast and decides how hard a quench makes them: nothing under 0.05%, all of it
 * from the kind's {@code fullAt}%. Past its {@code safeTo}% more carbon costs toughness and risks a crack in the
 * quench, and past {@link #CAST}% the metal is brittle like cast iron, cracks in a quench and can only be fined back
 * down. Hardened metal is glass-hard and brittle until tempered.
 *
 * <p>Netherite keeps iron's own carbon numbers. Hihiirokane is a cut above: it hardens fully on less carbon and shrugs
 * off far more of it, so the window a smith has to hit is about three times as wide. In a mix, the carbon sits in the
 * part that takes it (iron, netherite, hihiirokane), so it is judged against that part alone.
 *
 * <p>Each of mithril and hihiirokane also gives its own effects by its share of the metal, as gold's mending does:
 * full strength times its share to the power 0.7 (see {@link #strength}), so a pure piece has them all and a little
 * goes a fair way.
 */
public final class Fantasy {
    private Fantasy() {}

    /**
     * One made-up metal: hardness as cast, cold-hammered and as quenched (HV), toughness index, density (g/cm3), where
     * it melts (C) and the temperature a quench must start above. Then its carbon window (wt%): a quench hardens it
     * fully from {@code fullAt}, and up to {@code safeTo} carbon costs no toughness and no risk of a crack. Last,
     * {@code edge}: attack damage a tool of it has beyond what its hardness and weight give.
     */
    public record Kind(String key, double hv, double hvWorked, double hvQuenched, double toughness, double density, double solidus, double liquidus,
                       double critical, double fullAt, double safeTo, double edge) {}

    public static final String MITHRIL = "mithril", HIHIIROKANE = "hihiirokane", NETHERITE = "netherite";
    /** Carbon (wt%) that as-cast hardening is measured against, where the metal turns to brittle cast metal, and the least a quench needs. */
    public static final double EUTECTOID = 0.8, CAST = 2.1, MIN_CARBON = 0.05;
    /** Hardness carbon adds as cast at the eutectoid, the toughness lost between a kind's safe limit and the cast limit, and what is left past it. */
    public static final double CARBON_HARDENS = 0.2, HIGH_CARBON_COST = 0.4, CAST_TOUGHNESS = 0.25;
    /** Each percent of carbon lowers the melting range this much (C). */
    public static final double CARBON_MELTS = 70;
    public static final Map<String, Kind> KINDS = Map.of(
            NETHERITE, new Kind(NETHERITE, 700, 800, 1050, 0.9, 9.0, 1350, 1400, 850, 0.8, 0.6, 1.2),
            // mithril: copper-like, cold-hammered from 500 to 1110 HV; no carbon, no quench (critical NaN)
            MITHRIL, new Kind(MITHRIL, 500, 1110, 1110, 0.95, 6.0, 1180, 1230, Double.NaN, 0.8, 0.6, 1.4),
            HIHIIROKANE, new Kind(HIHIIROKANE, 750, 880, 1250, 0.82, 7.5, 1450, 1500, 1000, 0.5, 1.2, 1.3),
            // antarcticite (see Frost): a salt, not a metal. Light, sharp, melts at 30 C and no quench hardens it
            Frost.KEY, new Kind(Frost.KEY, 650, 650, 650, 0.5, 1.7, 29, 30, Double.NaN, 0.8, 0.6, 0));
    /** What a fresh quench leaves of the toughness, and how far up the temper range it is all back. */
    public static final double QUENCHED_TOUGHNESS = 0.35, TEMPERED_AT = 0.45;
    /** From this share of netherite, mithril and hihiirokane together a tool doesn't burn: fire and lava don't destroy it. */
    public static final double WARM = 0.5;

    /** A metal's own effects go as its share of the piece's metal to this power, as gold's mending does. */
    public static final double EFFECT_CURVE = 0.7;
    /** Mithril at full strength: mining speed and durability multipliers, and attack speed added. Its shine is silvery. */
    public static final double MITHRIL_SPEED = 0.25, MITHRIL_ATTACK_SPEED = 0.3, MITHRIL_DURABILITY = 0.5;
    public static final int MITHRIL_SHINE = 0xDCE8F2;
    /** Hihiirokane at full strength: damage added, chance a hit sets the target alight and for how long, and how much more its burns hurt. Its glow is a faint red. */
    public static final double HIHIIRO_DAMAGE = 2, HIHIIRO_IGNITE = 0.25, HIHIIRO_BURN = 1;
    public static final int HIHIIRO_IGNITE_SECONDS = 4, HIHIIRO_GLOW = 0xD8361E;

    /** How strongly this metal's own effects show in the piece, 0 to 1: its share of the metal to the power {@link #EFFECT_CURVE}. */
    public static double strength(Metal m, String kind) {
        if (m == null) return 0;
        double all = metalTotal(m.composition());
        double s = all <= 0 ? 0 : Math.min(1, m.share(kind) / all);
        return s <= 0 ? 0 : Math.pow(s, EFFECT_CURVE);
    }

    /** Tooltip lines for the metal's own effects, as strong as its share makes them. */
    public static List<String> describe(Metal m) {
        List<String> out = new java.util.ArrayList<>();
        double mi = strength(m, MITHRIL), hi = strength(m, HIHIIROKANE);
        if (mi > 0) out.add(String.format(java.util.Locale.ROOT, "Mithril: digs %.0f%% faster, swings quicker, lasts %.0f%% longer, shines",
                100 * MITHRIL_SPEED * mi, 100 * MITHRIL_DURABILITY * mi));
        if (hi > 0) out.add(String.format(java.util.Locale.ROOT, "Hihiirokane: +%.1f damage, %.0f%% chance to set alight, its burns hurt %.0f%% more, glows red",
                HIHIIRO_DAMAGE * hi, 100 * HIHIIRO_IGNITE * hi, 100 * HIHIIRO_BURN * hi));
        return out;
    }

    /** Whether the piece is enough netherite, mithril and hihiirokane together that fire and lava don't destroy it. */
    public static boolean warm(Metal m) {
        return m.share(HIHIIROKANE) + m.share(NETHERITE) + m.share(MITHRIL) >= WARM;
    }

    /** The piece's metal by weight, leaving out additives, carbon and the tramp elements. */
    static double metalTotal(Map<String, Double> composition) {
        double all = 0;
        for (var e : composition.entrySet()) {
            if (Additives.isKey(e.getKey()) || e.getKey().equals("c") || e.getKey().equals("p") || e.getKey().equals("s")) continue;
            all += e.getValue();
        }
        return all;
    }

    /** The piece's carbon (wt%) as the part that holds it sees it: iron, netherite and hihiirokane hold it all, so in a mix it is richer there. */
    static double carbonIn(Map<String, Double> composition, double carbonPct) {
        double all = metalTotal(composition), holds = ferrous(composition);
        return all <= 0 || holds <= 0 ? carbonPct : carbonPct * all / holds;
    }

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
        double fullAt = 0, safeTo = 0, edge = 0;
        for (var e : composition.entrySet()) {
            Kind k = KINDS.get(e.getKey());
            if (k == null) continue;
            double w = e.getValue();
            total += w;
            double[] of = {k.hv, k.hvWorked, k.hvQuenched, k.toughness, k.density, k.solidus, k.liquidus, k.critical};
            for (int i = 0; i < 7; i++) v[i] += w * of[i];
            edge += w * k.edge;
            if (!Double.isNaN(k.critical)) { // the critical temperature and carbon window are those of the part that hardens at all
                v[7] += w * k.critical;
                fullAt += w * k.fullAt;
                safeTo += w * k.safeTo;
                hardening += w;
            }
        }
        if (total <= 0) return null;
        for (int i = 0; i < 7; i++) v[i] /= total;
        v[7] = hardening <= 0 ? Double.NaN : v[7] / hardening;
        return new Kind("", v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], hardening <= 0 ? EUTECTOID : fullAt / hardening, hardening <= 0 ? 0.6 : safeTo / hardening, edge / total);
    }

    /** The temperature (C) a quench must start above to harden the made-up metal in this piece, or NaN with none. */
    public static double critical(Map<String, Double> composition) {
        Kind k = kind(composition);
        return k == null ? Double.NaN : k.critical;
    }

    /** The share of the piece that takes carbon as iron does: iron itself, netherite and hihiirokane (mithril takes none). */
    public static double ferrous(Map<String, Double> composition) {
        return composition.getOrDefault("fe", 0.0) + composition.getOrDefault(HIHIIROKANE, 0.0) + composition.getOrDefault(NETHERITE, 0.0);
    }

    /**
     * The composition as the alloy model should see it. The model knows only the real metals, so on its own it would
     * put all of the piece's carbon into the iron; but the advanced metals take carbon as iron does, so iron gets only
     * its share of it. A piece with no made-up metal in it is returned as it is.
     */
    public static Map<String, Double> forModel(Map<String, Double> composition) {
        double carbon = composition.getOrDefault("c", 0.0), all = ferrous(composition), iron = composition.getOrDefault("fe", 0.0);
        if (carbon <= 0 || (all <= iron && iron > 0)) return composition;
        Map<String, Double> out = new LinkedHashMap<>(composition);
        if (iron <= 0) out.remove("c");
        else out.put("c", carbon * iron / all);
        return out;
    }

    /** How far a quench hardens the advanced metal in this piece, 0 to 1, from the carbon in it (wt%). */
    public static double response(Map<String, Double> composition, double carbonPct) {
        Kind k = kind(composition);
        double c = carbonIn(composition, carbonPct);
        return k == null || Double.isNaN(k.critical) || c < MIN_CARBON || c > CAST ? 0 : Math.min(1, c / k.fullAt);
    }

    /** Up to this much carbon (wt%) the advanced metal in this piece loses no toughness and can't crack in a quench. */
    public static double safeTo(Map<String, Double> composition) {
        Kind k = kind(composition);
        return k == null ? 0.6 : k.safeTo;
    }

    /** Attack damage the advanced metal in this piece adds beyond what hardness and weight give, by its share of the metal. */
    public static double edge(Map<String, Double> composition) {
        Kind k = kind(composition);
        return k == null ? 0 : k.edge * share(composition);
    }

    /** The whole batch turned to mithril: every metal in it, with whatever is dissolved in it left as it was. Mithril holds no carbon, so the carbon goes (its weight stays as metal). */
    public static Map<String, Double> transmute(Map<String, Double> composition) {
        Map<String, Double> out = new LinkedHashMap<>();
        double metal = 0;
        for (var e : composition.entrySet()) {
            if (Additives.isKey(e.getKey())) out.put(e.getKey(), e.getValue());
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
            double carbon = carbonIn(m.composition(), m.carbonPct()), response = response(m.composition(), m.carbonPct());
            double harder = 1 + CARBON_HARDENS * Math.min(carbon, CAST) / EUTECTOID;
            hv *= harder;
            worked *= harder;
            if (carbon > CAST) {
                tough *= CAST_TOUGHNESS;
                flaws.add("too much carbon: brittle, and it cracks in a quench");
            } else if (carbon > k.safeTo) tough *= 1 - HIGH_CARBON_COST * (carbon - k.safeTo) / (CAST - k.safeTo);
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
        return new double[]{Math.round(f * (k.solidus - lower) + (1 - f) * rest[0]), Math.round(f * (k.liquidus - lower) + (1 - f) * rest[1])};
    }
}
