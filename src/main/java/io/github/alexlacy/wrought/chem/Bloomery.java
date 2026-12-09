package io.github.alexlacy.wrought.chem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A piece's way down the bloomery shaft: the heat-only reactions (thermal and carbonate), the shaft heat they draw and
 * the porosity they open ({@link #stack}, {@link #shaftStep}). Minecraft-free; from the reference model
 * {@code wrought/smelting/bloomery.py}. Reduction and the hearth are the hearth model's ({@code hearth.ShaftReduction},
 * {@code hearth.Hearth}). Amounts are moles of each mineral.
 */
public final class Bloomery {
    private Bloomery() {}

    public static final double STACK_TEMP_C = 900, STACK_HOURS = 1.0, STACK_CO2 = 0.2;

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

    /** CO strength of the shaft gas, 0 to 1: lean charges mean more CO2, so slower reduction. */
    public static double gas(double ratioEff, BloomeryConfig.Smelt k) {
        return Math.max(0.0, Math.min(1.0, (ratioEff - k.gasMinRatio()) / (k.gasFullRatio() - k.gasMinRatio())));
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
        /** Elements that melted out of the piece in the shaft and dripped to the hearth (upper-case symbols, mol). */
        public final Map<String, Double> dripped = new LinkedHashMap<>();

        public ShaftState(Map<String, Double> mol, double phi, BloomeryConfig.Smelt k) {
            this.mol = new LinkedHashMap<>(mol);
            this.massInKg = mass(mol) / 1000;
            this.phi = Double.isNaN(phi) ? Porosity.initial(mol, k.porosity()) : phi;
            for (String m : List.of("hematite", "magnetite", "ilmenite")) red.put(m, 0.0);   // the shaft's own reduction tracks these three (bloomery.py)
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
}
