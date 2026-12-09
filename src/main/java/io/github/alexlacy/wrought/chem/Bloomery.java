package io.github.alexlacy.wrought.chem;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Smelting one piece in a bloomery: real reduction and slag chemistry, with no ore names. Minecraft-free; a port of the
 * reference model {@code wrought/smelting/bloomery.py} ({@link #stack} and {@link #smelt}). Amounts are moles of each
 * mineral; results are grams for those amounts.
 * <ol>
 *   <li>Upper shaft: heat-only reactions (thermal and carbonate) run at 900 °C for 1 hour. The gas is reducing, so
 *       sulfides don't roast.</li>
 *   <li>The shaft's heat is paid in charcoal, leaving an effective charcoal:ore ratio for the hearth.</li>
 *   <li>Cu, Ni, Mo, Au, As, Sb go to metal. Iron oxide lumps reduce from the outside in while in the reduction zone
 *       (faster when porous, hot and in strong gas); unreduced FeO feeds the slag first. Mn, Si, Al, Ti, Ca, Mg stay
 *       oxides. Zinc boils off as fume.</li>
 *   <li>Slag needs 2.3 mol of FeO + MnO + CaO + MgO per mol SiO2 (plus 0.5 per Al, 1 per Ti), less when hotter.</li>
 *   <li>Sulfur: copper's sulfur and the excess make matte; a little dissolves in the iron. Phosphorus splits between
 *       metal and slag. Carbon follows the charge ratio, the blast and the slag.</li>
 * </ol>
 */
public final class Bloomery {
    private Bloomery() {}

    public static final double STACK_TEMP_C = 900, STACK_HOURS = 1.0, STACK_CO2 = 0.2;

    public enum Form { BLOOM, CAST_IRON, MOLTEN_POOL }

    /**
     * One piece's smelt.
     *
     * @param ratio charcoal per kg of ore as charged
     * @param ratioEff charcoal per kg of dried ore left after the shaft's heat is paid: what reduces and heats
     * @param porosity the piece's porosity when it reached the reduction zone
     * @param metal metal grams by element, carbon included
     * @param ledger element moles in and where they went: "in", "metal", "slag", "matte", "fume" (O, H and C untracked)
     */
    public record Result(double tempC, double ratio, double ratioEff, double porosity, double shaftHeatMjPerKg, double ironYield, Map<String, Double> metal, double slagGrams, double slagFeoPct,
                         double matteSGrams, boolean melts, Form form, double bloomSlagPct, Map<String, Map<String, Double>> ledger) {
        public double metalGrams() {
            double t = 0;
            for (double v : metal.values()) t += v;
            return t;
        }

        /** Metal composition in weight %, largest first. */
        public Map<String, Double> metalPct() {
            double t = metalGrams();
            Map<String, Double> out = new LinkedHashMap<>();
            if (t <= 0) return out;
            metal.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .forEach(e -> out.put(e.getKey(), 100 * e.getValue() / t));
            return out;
        }

        /** Grams of each element in one output ("metal" without its carbon, "slag", "matte", "fume"). */
        public Map<String, Double> grams(String part) {
            Map<String, Double> out = new LinkedHashMap<>();
            ledger.get(part).forEach((el, n) -> {
                if (n > 1e-12) out.put(el, n * Element.weight(el));
            });
            return out;
        }

        /** Largest relative error of the element ledger: what went in against metal + slag + matte + fume. */
        public double balanceError() {
            double worst = 0;
            for (var e : ledger.get("in").entrySet()) {
                double got = 0;
                for (String k : List.of("metal", "slag", "matte", "fume")) got += ledger.get(k).getOrDefault(e.getKey(), 0.0);
                worst = Math.max(worst, Math.abs(got - e.getValue()) / Math.max(e.getValue(), 1e-12));
            }
            return worst;
        }
    }

    /** Element moles of a mineral mix. */
    public static Map<String, Double> elements(Map<String, Double> mol) {
        Map<String, Double> e = new LinkedHashMap<>();
        mol.forEach((s, n) -> {
            if (n <= 0) return;
            Formula.atoms(Mineral.get(s).formula()).forEach((el, c) -> e.merge(el, c * n, Double::sum));
        });
        return e;
    }

    /** Upper-shaft heat: only heat-driven reactions, in reducing gas heavy with CO2. */
    public static Map<String, Double> stack(Map<String, Double> mol, List<RoastReaction> reactions, double tempC, double hours) {
        Map<String, Double> m = new LinkedHashMap<>(mol);
        for (RoastReaction rx : reactions) {
            if (rx.kind() != RoastReaction.Kind.THERMAL && rx.kind() != RoastReaction.Kind.CARBONATE) continue;
            double share = rx.share(tempC, hours, STACK_CO2);
            String mineral = rx.mineral();
            double n = m.getOrDefault(mineral, 0.0) * share;
            if (n <= 0) continue;
            double f = n / rx.reactants().get(mineral);
            rx.reactants().forEach((sp, c) -> {
                if (!Gas.known(sp)) m.put(sp, m.getOrDefault(sp, 0.0) - f * c);
            });
            rx.products().forEach((sp, c) -> {
                if (!Gas.known(sp)) m.merge(sp, f * c, Double::sum);
            });
        }
        return m;
    }

    private static double aw(String el) {
        return Element.weight(el);
    }

    /**
     * Smelts one freshly mined piece (moles of each mineral) at hearth temperature {@code tempC}, charcoal:ore mass
     * {@code ratio} as charged and charcoal burn rate {@code burn} (kg per game hour), 0.9 h in the reduction zone.
     */
    public static Result smelt(Map<String, Double> mol, double tempC, double ratio, double burn, List<RoastReaction> reactions) {
        return smelt(mol, Map.of(), tempC, ratio, burn, 0.9, Double.NaN, reactions, BloomeryConfig.Smelt.DEFAULT);
    }

    /** Moles of each mineral to grams, all species (water too). */
    public static double mass(Map<String, Double> mol) {
        double g = 0;
        for (var e : mol.entrySet()) if (e.getValue() > 0) g += e.getValue() * Mineral.get(e.getKey()).molarMass();
        return g;
    }

    /** Heat the upper shaft draws from a piece (MJ per kg as charged): its heat-driven reactions' enthalpy. */
    public static double shaftHeatMjPerKg(Map<String, Double> mol, Map<String, Double> stacked, BloomeryConfig.Smelt k) {
        double kg = mass(mol) / 1000, kj = 0;
        for (var e : k.shaftHeatKjPerMol().entrySet()) {
            double n = mol.getOrDefault(e.getKey(), 0.0);
            if (n > 0) kj += (n - stacked.getOrDefault(e.getKey(), 0.0)) * e.getValue();
        }
        return kg > 0 ? kj / 1000 / kg : 0;
    }

    /**
     * Charcoal per kg of dried ore left once the shaft's heat is paid, from {@code ratio} kg charcoal per kg as
     * charged. Charcoal burnt to CO gives {@code charcoalMj} MJ per kg.
     */
    public static double effectiveRatio(double ratio, double massIn, double massDry, double heatMjPerKg, BloomeryConfig.Smelt k) {
        return massDry > 0 ? Math.max(0.0, ratio - heatMjPerKg / k.charcoalMj()) * massIn / massDry : 0;
    }

    /**
     * Share of an iron oxide lump reduced by CO after {@code hours} in the reduction zone at {@code zoneC}: a shrinking
     * core with product-layer diffusion, faster when porous, hot and in strong gas ({@code gas} 0 to 1).
     */
    public static double reducedShare(String mineral, double phi, double zoneC, double hours, double gas, BloomeryConfig.Reduction r) {
        if (hours <= 0 || gas <= 0) return 0.0;
        double k = r.mineralFactor().getOrDefault(mineral, 1.0) * gas * (phi + r.porosityBase()) / r.porosityRef()
                * Math.exp(-r.tauEaKj() * 1000 / 8.314 * (1 / (zoneC + 273.15) - 1 / (r.tauRefC() + 273.15)));
        double y = hours * k / r.tauFullHours();
        return y >= 1 ? 1.0 : Roasting.fInverse(y);
    }

    /**
     * Smelts one piece. {@code traces} are the piece's trace elements (element moles), smelted along with its
     * minerals. {@code zoneHours} is the time it spent in the reduction zone (the bottom 3 layers) and {@code phi} its
     * porosity as charged (NaN: freshly mined, from {@link Porosity#initial}).
     */
    public static Result smelt(Map<String, Double> mol, Map<String, Double> traces, double tempC, double ratio, double burn,
                               double zoneHours, double phi, List<RoastReaction> reactions, BloomeryConfig.Smelt k) {
        double T = tempC;
        Map<String, Double> stacked = stack(mol, reactions, STACK_TEMP_C, STACK_HOURS);
        double massIn = mass(mol), massDry = mass(stacked);
        double heat = shaftHeatMjPerKg(mol, stacked, k);
        double ratioCharged = ratio;
        ratio = effectiveRatio(ratio, massIn, massDry, heat, k);
        double phiNow = Porosity.after(mol, stacked, phi, k.porosity());
        double gas = gas(ratio, k);
        Map<String, Double> red = new LinkedHashMap<>();
        for (String m : k.reduction().mineralFactor().keySet())
            red.put(m, reducedShare(m, phiNow, T - k.reduction().zoneOffsetC(), zoneHours, gas, k.reduction()));
        return hearthChem(stacked, traces, T, ratioCharged, ratio, burn, red, phiNow, heat, k);
    }

    /** CO strength of the shaft gas, 0 to 1: lean charges mean more CO2, so slower reduction. */
    public static double gas(double ratioEff, BloomeryConfig.Smelt k) {
        return Math.max(0.0, Math.min(1.0, (ratioEff - k.gasMinRatio()) / (k.gasFullRatio() - k.gasMinRatio())));
    }

    /**
     * The hearth's chemistry for a piece that has been through the shaft ({@code mol}, already dried), with the share
     * of each iron oxide it reduced on the way ({@code red}) and its effective charcoal:ore ratio.
     */
    static Result hearthChem(Map<String, Double> mol, Map<String, Double> traces, double T, double ratioCharged, double ratio, double burn,
                             Map<String, Double> red, double phiNow, double heat, BloomeryConfig.Smelt k) {
        Map<String, Double> stacked = mol;
        Map<String, Double> e = elements(stacked);
        traces.forEach((el, n) -> e.merge(el, n, Double::sum));
        double Fe = g(e, "Fe"), S = g(e, "S");
        double R = T <= 1250 ? k.slagBaseRatio() : Math.max(1.0, k.slagBaseRatio() - (T - 1250) / 200 * 1.3);
        double Si = g(e, "Si"), Al = g(e, "Al"), Ti = g(e, "Ti"), Mn = g(e, "Mn"), Ca = g(e, "Ca"), Mg = g(e, "Mg"), P = g(e, "P");
        double acid = R * Si + 1.0 * Al / 2 + 1.0 * Ti;
        double bases = Mn + Ca + Mg;
        bases -= Math.min(Ca, P * 5 / 3); // apatite's calcium is tied to its phosphorus
        double floor = k.feoFloor() * Math.max(0, 1 - (T - 1250) / 250);
        double feoFlux = Math.max(Math.max(acid - bases, floor * acid), 0.0);
        // Iron oxide the piece didn't reduce on its way down.
        double feUnreduced = 0;
        for (String m : k.reduction().mineralFactor().keySet()) {
            double n = stacked.getOrDefault(m, 0.0);
            if (n <= 0) continue;
            double fePer = Formula.atoms(Mineral.get(m).formula()).getOrDefault("Fe", 0);
            feUnreduced += n * fePer * (1 - red.getOrDefault(m, 0.0));
        }
        // Sulfur binds copper first (Cu2S), then iron (FeS); any beyond that leaves as SO2.
        double Cu = g(e, "Cu"), Au = g(e, "Au");
        double sCu = Math.min(S, Cu / 2), sFe = Math.min(S - sCu, Fe), sGas = S - sCu - sFe;
        double feReducible = Math.max(0.0, Fe - sFe);
        feUnreduced = Math.min(feUnreduced, feReducible);
        double feToSlag = Math.min(feReducible, Math.max(feoFlux, feUnreduced)); // unreduced FeO feeds the slag first
        double feMetal = (feReducible - feToSlag) * (1 - k.prillLoss()); // a few % lost as prills in the slag
        double fePrills = (feReducible - feToSlag) * k.prillLoss();
        double cuMetal = Cu - 2 * sCu;
        double metalG = feMetal * aw("Fe") + cuMetal * aw("Cu") + Au * aw("Au");
        double sDissolve = feMetal > 0 ? Math.min(sFe, 0.01 * metalG / aw("S")) * 0.8 : 0.0;
        Map<String, Double> matte = new LinkedHashMap<>();
        matte.put("Cu", 2 * sCu);
        matte.put("S", sCu + sFe - sDissolve);
        matte.put("Fe", sFe - sDissolve);
        double slagMass = feToSlag * 71.85 + Si * 60.08 + Al / 2 * 101.96 + Mn * 70.94 + Ca * 56.08 + Mg * 40.3 + Ti * 79.87 + P / 2 * 141.94;
        double feoPct = slagMass > 0 ? 100 * feToSlag * 71.85 / slagMass : 0;
        double L = k.phosphorusPartition() * Math.pow(feoPct / 60, 2) * Math.exp(-(T - 1250) / k.phosphorusTempScale());
        double pMetal = feMetal > 0 ? P / (1 + L) : 0;
        double mnMetal = Mn * Math.max(0, Math.min(0.6, (T - 1350) / 300));
        double C = k.carbonBase() + 1.5 * (ratio - 1.0) - 0.12 * (burn - 8.0) - 0.02 * (feoPct - 55);
        C = Math.max(0.02, Math.min(4.3, C));
        double liquidus = 1538 - 90 * C;

        Map<String, Double> in = new LinkedHashMap<>(), metalEl = new LinkedHashMap<>(), slagEl = new LinkedHashMap<>(), fume = new LinkedHashMap<>();
        metalEl.put("Fe", feMetal + sDissolve);
        metalEl.put("Cu", cuMetal);
        metalEl.put("P", pMetal);
        metalEl.put("S", sDissolve);
        metalEl.put("Mn", mnMetal);
        slagEl.put("Fe", feToSlag + fePrills);
        slagEl.put("P", P - pMetal);
        slagEl.put("Mn", Mn - mnMetal);
        fume.put("S", sGas);
        for (var en : e.entrySet()) {
            String el = en.getKey();
            double n = en.getValue();
            if (!List.of("O", "H", "C").contains(el)) in.put(el, n);
            switch (el) {
                case "Fe", "Cu", "S", "P", "Mn", "O", "H", "C" -> { }
                case "Au", "Ag", "Ni", "Co", "Mo" -> metalEl.merge(el, n, Double::sum);
                case "As", "Sb" -> {
                    metalEl.put(el, 0.7 * n);
                    fume.put(el, 0.3 * n);
                }
                case "Zn" -> {
                    fume.put(el, 0.9 * n);
                    slagEl.put(el, 0.1 * n);
                }
                case "Te", "Hg", "Cd" -> fume.put(el, n);
                default -> slagEl.merge(el, n, Double::sum);
            }
        }
        Map<String, Double> metal = new LinkedHashMap<>();
        metalEl.forEach((el, n) -> {
            if (n > 1e-12) metal.put(el, n * aw(el));
        });
        double feG = metal.getOrDefault("Fe", 0.0);
        metal.put("C", feG * C / 100 / (1 - C / 100)); // carbon dissolves only in the iron
        boolean melts = T > liquidus;
        Form form = feMetal * aw("Fe") > cuMetal * aw("Cu") + Au * aw("Au") ? (melts ? Form.CAST_IRON : Form.BLOOM) : Form.MOLTEN_POOL;
        double bloomSlag = form == Form.BLOOM ? Math.max(5, Math.min(40, 30 - (T - 1200) / 5)) : 0;
        Map<String, Map<String, Double>> ledger = new LinkedHashMap<>();
        ledger.put("in", in);
        ledger.put("metal", metalEl);
        ledger.put("slag", slagEl);
        ledger.put("matte", matte);
        ledger.put("fume", fume);
        return new Result(T, ratioCharged, ratio, phiNow, heat, Fe > 0 ? (feMetal + sDissolve) / Fe : 0, Collections.unmodifiableMap(metal), slagMass, feoPct,
                Math.max(0, matte.get("S")) * aw("S"), melts, form, bloomSlag, ledger);
    }

    /**
     * A piece on its way down the shaft: its minerals now (moles), its mass as charged, porosity, the share of each
     * iron oxide reduced, the shaft heat it has drawn (MJ), the charcoal burned for it in the reduction zone (kg) and
     * its hours there.
     */
    public static final class ShaftState {
        public Map<String, Double> mol;
        public double massInKg, phi, heatMj, charcoalKg, zoneHours;
        public final Map<String, Double> red = new LinkedHashMap<>();
        /**
         * Hearth-model shaft reduction (hearth.ShaftReduction): oxygen given up so far (mol), elements fumed off
         * (upper-case symbols, mol), the oxygen it would hold in equilibrium with its layer's gas and the key that
         * answer was solved for, the oxygen it started its current reduction from, and the oxygen it gave up last step.
         */
        public double oRemoved, oEq = Double.NaN, oRef = Double.NaN, oStep;
        public String eqKey;
        public final Map<String, Double> fumed = new LinkedHashMap<>();

        public ShaftState(Map<String, Double> mol, double phi, BloomeryConfig.Smelt k) {
            this.mol = new LinkedHashMap<>(mol);
            this.massInKg = mass(mol) / 1000;
            this.phi = Double.isNaN(phi) ? Porosity.initial(mol, k.porosity()) : phi;
            for (String m : k.reduction().mineralFactor().keySet()) red.put(m, 0.0);
        }

        /** Mass now, dried by the shaft (kg). */
        public double massKg() {
            return mass(mol) / 1000;
        }

        /** Charcoal left for the hearth after the shaft's heat, per kg of dried ore. */
        public double ratioEff(BloomeryConfig.Smelt k) {
            double dry = massKg();
            return dry > 0 ? Math.max(0.0, charcoalKg - heatMj / k.charcoalMj()) / dry : 0;
        }
    }

    /**
     * One step of {@code hours} in a shaft layer at {@code tempC} with gas strength {@code gas}: heat-only reactions
     * (thermal and carbonate, with the shaft's CO2), their heat drawn, the porosity they open, and shrinking-core
     * reduction of the iron oxides where it is hot enough.
     */
    public static void shaftStep(ShaftState st, double tempC, double hours, double gas, List<RoastReaction> reactions, BloomeryConfig.Smelt k) {
        Map<String, Double> before = st.mol, m = new LinkedHashMap<>(before);
        for (RoastReaction rx : reactions) {
            if (rx.kind() != RoastReaction.Kind.THERMAL && rx.kind() != RoastReaction.Kind.CARBONATE) continue;
            double share = rx.share(tempC, hours, k.shaftCo2());
            String mineral = rx.mineral();
            double n = m.getOrDefault(mineral, 0.0) * share;
            if (n <= 0) continue;
            double f = n / rx.reactants().get(mineral);
            rx.reactants().forEach((sp, c) -> {
                if (!Gas.known(sp)) m.put(sp, m.getOrDefault(sp, 0.0) - f * c);
            });
            rx.products().forEach((sp, c) -> {
                if (!Gas.known(sp)) m.merge(sp, f * c, Double::sum);
            });
            st.heatMj += n * k.shaftHeatKjPerMol().getOrDefault(mineral, 0.0) / 1000;
        }
        st.phi = Porosity.update(st.phi, before, m, k.porosity());
        st.mol = m;
        var r = k.reduction();
        if (tempC >= r.reduceMinC() && gas > 0) {
            for (var e : st.red.entrySet()) {
                double rate = r.mineralFactor().getOrDefault(e.getKey(), 1.0) * gas * (st.phi + r.porosityBase()) / r.porosityRef()
                        * Math.exp(-r.tauEaKj() * 1000 / 8.314 * (1 / (tempC + 273.15) - 1 / (r.tauRefC() + 273.15))) / r.tauFullHours();
                double y = Roasting.f(e.getValue()) + hours * rate;
                e.setValue(y >= 1 ? 1.0 : Roasting.fInverse(y));
            }
        }
    }

    /** The piece reaches the hearth at {@code tempC}: its effective ratio is the charcoal burned for it in the zone, less its shaft heat, per kg dried. */
    public static Result hearth(ShaftState st, Map<String, Double> traces, double tempC, double burn, BloomeryConfig.Smelt k) {
        double massIn = st.massInKg, ratioEff = st.ratioEff(k);
        return hearthChem(st.mol, traces, tempC, massIn > 0 ? st.charcoalKg / massIn : 0, ratioEff, burn, Map.copyOf(st.red), st.phi,
                massIn > 0 ? st.heatMj / massIn : 0, k);
    }

    private static double g(Map<String, Double> e, String el) {
        return e.getOrDefault(el, 0.0);
    }

    private static void putIf(Map<String, Double> m, String k, double v) {
        if (v > 1e-9) m.merge(k, v, Double::sum);
    }
}
