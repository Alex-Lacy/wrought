package io.github.alexlacy.wrought.forge;

import io.github.alexlacy.wrought.metal.Alloy;
import io.github.alexlacy.wrought.metal.Steel;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What heat does to a solid piece, for every metal by the same rules (Minecraft-free, so it can be checked directly):
 * soaking at a temperature (tempering, annealing, losing a quench, carbon burning out of the surface), and quenching
 * (hardening steel that is hot enough, with the risk of warping and cracking that goes with it). Nothing here refuses
 * anything: a piece can be soaked or quenched at any heat, and gets what that does to it.
 */
public final class Thermal {
    private Thermal() {}

    /**
     * The iron in a piece, however little: its make-up as the carbon sees it, and its share of the whole. Null when the
     * mix holds no iron phase (or is one of the advanced metals, which follow their own numbers).
     */
    public static Alloy.@Nullable IronPart iron(Metal m) {
        if (m.share("fe") <= 0 || Fantasy.share(m.composition()) > m.share("fe")) return null;
        return Alloy.ironPart(m.composition());
    }

    /** The iron-carbon critical temperatures of the iron in a piece, or null when it holds none. */
    public static Steel.@Nullable Critical steel(Metal m) {
        Alloy.IronPart iron = iron(m);
        return iron == null ? null : Steel.critical(iron.wt());
    }

    /** Carbon as the iron in the piece sees it (weight percent of the iron phase). */
    static double ironCarbon(Metal m) {
        Alloy.IronPart iron = iron(m);
        return iron == null ? m.carbonPct() : iron.wt().getOrDefault("C", 0.0);
    }

    /**
     * The temperature (C) a piece must be above for a quench to harden it, or NaN when no quench will: it needs to be
     * steel (iron with some carbon, below the cast-iron limit). The lodestone test of the smith: steel stops being
     * magnetic about here.
     */
    public static double hardensAbove(Metal m) {
        Steel.Critical c = steel(m);
        double carbon = c == null ? m.carbonPct() : ironCarbon(m);
        if (c == null) return Fantasy.share(m.composition()) >= 0.05 && Fantasy.response(m.composition(), carbon) > 0 ? Fantasy.critical(m.composition()) : Double.NaN; // NaN too for antarcticite
        if (carbon < 0.05 || carbon > c.Cmax() || Steel.transforms(iron(m).wt()) < 0.05) return Double.NaN;
        return carbon <= c.Ce() ? c.A3() : c.A1() + 20;
    }

    /** Sitting at {@code celsius} for {@code seconds}. */
    public static Metal soak(Metal m, double celsius, double seconds) {
        Metal out = m;
        Steel.Critical c = steel(m);
        if (m.isQuenched()) {
            double made = Fantasy.critical(m.composition());
            double a1 = c != null ? c.A1() : Double.isNaN(made) ? 727 : made;
            if (celsius >= a1) out = out.unquenched();
            else if (celsius >= 100 && celsius > out.temperC()) out = out.withTemper((int) Math.round(celsius));
        }
        if (out.work() > 0) {
            double solidusK = m.meltingRange()[0] + 273.15;
            if (Double.isNaN(solidusK)) solidusK = 1300;
            double anneal = ramp((celsius + 273.15) / solidusK, 0.35, 0.5);
            if (anneal > 0) out = out.withWork((float) (out.work() * Math.exp(-anneal * seconds / 4)));
            if (out.work() < 0.02f) out = out.withWork(0);
        }
        // carbon burns out of hot steel's surface: slowly at forging heat, quickly near white heat
        if (celsius > 900 && m.share("c") > 0) {
            double lostPct = 0.0004 * (celsius - 900) / 100 * seconds;
            out = out.withComposition(withCarbon(out.composition(), Math.max(0, out.carbonPct() - lostPct)));
        }
        return out;
    }

    /** The same mix with its carbon set to this weight percent. */
    public static Map<String, Double> withCarbon(Map<String, Double> comp, double pct) {
        Map<String, Double> next = new LinkedHashMap<>(comp);
        double rest = 1 - comp.getOrDefault("c", 0.0);
        double c = pct / 100;
        next.replaceAll((k, v) -> k.equals("c") ? 0 : v / rest * (1 - c));
        next.put("c", c);
        return next;
    }

    /** What a quench did. */
    public record Quench(Metal metal, String message, boolean hardened) {}

    /**
     * Plunging a piece at {@code celsius} into a quench medium. Steel above its critical temperature hardens (how far
     * depends on its hardenability, the medium and the section). The shock can warp or crack it: more likely with
     * more carbon (a lower martensite-start temperature, Andrews), a harsher medium and a thicker section.
     * {@code warpiness} is how prone the shape is to warp (long thin blades most); the rolls are uniform 0 to 1.
     */
    public static Quench quench(Metal m, double celsius, String medium, float section, double warpiness, double crackRoll, double warpRoll) {
        Steel.Critical c = steel(m);
        double severity = Math.sqrt(io.github.alexlacy.wrought.metal.AlloyData.INSTANCE.quenchH.getOrDefault(medium, 1.0));
        if (c == null && celsius >= 200 && Fantasy.share(m.composition()) >= 0.05 && !Double.isNaN(Fantasy.critical(m.composition()))) {
            // netherite, mithril and hihiirokane follow steel: carbon decides whether and how far they harden, and what the shock does
            double carbon = m.carbonPct(), crit = Fantasy.critical(m.composition());
            if (carbon > Fantasy.CAST) {
                double p = clamp(0.7 * severity * (celsius - 200) / 600, 0, 1);
                return crackRoll < p ? new Quench(m.withFlaw(Metal.CRACKED), "It cracks: with this much carbon it can't take a quench", false)
                        : new Quench(m, "Too much carbon: it gains nothing from a quench", false);
            }
            if (carbon < Fantasy.MIN_CARBON) return new Quench(m, "Too little carbon to harden", false);
            if (celsius < crit) return m.isQuenched() ? new Quench(m, "", false) : new Quench(m, String.format(Locale.ROOT, "Too cool to harden: it was at %.0f C. Heat it past %.0f C first", celsius, crit), false);
            Metal q = m.quenched(medium, section).withWork(0);
            double hv = q.properties().edgeHv();
            if (crackRoll < fantasyCrack(carbon, Fantasy.safeTo(m.composition()), severity, section)) return new Quench(q.withFlaw(Metal.CRACKED), String.format(Locale.ROOT, "A sharp tink: it hardened to %.0f HV but cracked. Only remelting saves the metal", hv), true);
            if (warpRoll < Math.min(0.9, 0.1 * severity * warpiness)) return new Quench(q.withFlaw(Metal.WARPED), String.format(Locale.ROOT, "Hardened to %.0f HV, but it warped. Heat it past critical and hammer it true, then quench again", hv), true);
            return new Quench(q, String.format(Locale.ROOT, "Hardened to %.0f HV: glass-hard and brittle until tempered", hv), true);
        }
        if (c == null && celsius >= 200 && m.toughness() < ToolStats.BRITTLE && !m.flaw().equals(Metal.CRACKED)) {
            // any brittle metal can crack from the shock of a quench, whatever it is made of
            double p = clamp(0.5 * severity * (celsius - 200) / 600 * (ToolStats.BRITTLE - m.toughness()) / ToolStats.BRITTLE, 0, 1);
            if (crackRoll < p) return new Quench(m.withFlaw(Metal.CRACKED), "It cracks from the shock: too brittle for so sudden a quench", false);
        }
        if (c == null || celsius < 200) return new Quench(m, "", false);
        // from here on it is the iron in the piece that answers: its carbon, and how much of the piece it is
        Alloy.IronPart iron = iron(m);
        double carbon = iron.wt().getOrDefault("C", 0.0), part = Math.sqrt(iron.share());
        Map<String, Double> wt = iron.wt();
        if (carbon > c.Cmax()) {
            // cast iron: no hardening to gain, and the shock usually cracks it
            double p = clamp(0.7 * severity * (celsius - 200) / 600, 0, 1) * part;
            return crackRoll < p ? new Quench(m.withFlaw(Metal.CRACKED), "It cracks: with this much carbon it can't take a quench", false)
                    : new Quench(m, "Too much carbon: it gains nothing from a quench", false);
        }
        double crit = hardensAbove(m);
        if (Double.isNaN(crit)) return new Quench(m, carbon >= 0.05 ? "It stays soft: this mix does not change in a quench" : "Too little carbon to harden", false);
        if (celsius < crit) return m.isQuenched() ? new Quench(m, "", false) : new Quench(m, String.format(Locale.ROOT, "Too cool to harden: it was at %.0f C. Heat it past %.0f C first", celsius, crit), false);
        double ms = 539 - 423 * carbon - 30.4 * wt.getOrDefault("MN", 0.0) - 17.7 * wt.getOrDefault("NI", 0.0) - 12.1 * wt.getOrDefault("CR", 0.0);
        double risk = clamp((320 - ms) / 260, 0, 1);
        double overheat = clamp((celsius - crit - 200) / 300, 0, 1); // quenching from far above critical adds stress
        double pCrack = part * Math.min(0.95, (0.6 * risk + 0.2 * overheat) * severity * Math.sqrt(section / Metal.SECTION)
                + (wt.getOrDefault("P", 0.0) > 0.1 ? 0.15 : 0));
        double pWarp = part * Math.min(0.9, (0.1 + 0.4 * risk + 0.2 * overheat) * severity * warpiness);
        Metal q = m.quenched(medium, section).withWork(0);
        double hv = q.properties().edgeHv();
        if (crackRoll < pCrack) return new Quench(q.withFlaw(Metal.CRACKED), String.format(Locale.ROOT, "A sharp tink: it hardened to %.0f HV but cracked. Only remelting saves the metal", hv), true);
        if (warpRoll < pWarp) return new Quench(q.withFlaw(Metal.WARPED), String.format(Locale.ROOT, "Hardened to %.0f HV, but it warped. Heat it past critical and hammer it true, then quench again", hv), true);
        return new Quench(q, String.format(Locale.ROOT, "Hardened to %.0f HV: glass-hard and brittle until tempered", hv), true);
    }

    /** The advanced metals forgive more than steel: no crack risk up to the kind's safe carbon, rising from there to the cast limit. */
    static double fantasyCrack(double carbon, double safeTo, double severity, float section) {
        return Math.min(0.9, 0.5 * clamp((carbon - safeTo) / (Fantasy.CAST - safeTo), 0, 1) * severity * Math.sqrt(section / Metal.SECTION));
    }

    /** Chance (0 to 1) that a quench cracks this piece, for the tooltip's warning. */
    public static double crackRisk(Metal m, String medium, float section) {
        Steel.Critical c = steel(m);
        double crit = hardensAbove(m);
        if (c == null && !Double.isNaN(crit))
            return fantasyCrack(m.carbonPct(), Fantasy.safeTo(m.composition()), Math.sqrt(io.github.alexlacy.wrought.metal.AlloyData.INSTANCE.quenchH.getOrDefault(medium, 1.0)), section);
        if (c == null || Double.isNaN(crit)) return 0;
        Map<String, Double> wt = iron(m).wt();
        double ms = 539 - 423 * ironCarbon(m) - 30.4 * wt.getOrDefault("MN", 0.0) - 17.7 * wt.getOrDefault("NI", 0.0) - 12.1 * wt.getOrDefault("CR", 0.0);
        double severity = Math.sqrt(io.github.alexlacy.wrought.metal.AlloyData.INSTANCE.quenchH.getOrDefault(medium, 1.0));
        return Math.sqrt(iron(m).share()) * Math.min(0.95, 0.6 * clamp((320 - ms) / 260, 0, 1) * severity * Math.sqrt(section / Metal.SECTION));
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** 0 at lo, 1 at hi, linear between. */
    private static double ramp(double v, double lo, double hi) {
        return clamp((v - lo) / (hi - lo), 0, 1);
    }
}
