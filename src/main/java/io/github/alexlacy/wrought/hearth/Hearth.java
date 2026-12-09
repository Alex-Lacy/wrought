package io.github.alexlacy.wrought.hearth;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The hearth (hearth.py): bowl, bed, sponge (bloom), liquid bands, pores, taps, freezing and fume. One model for every
 * furnace; a furnace is only its geometry. Each step the pool goes to the equilibrium solver and the phases it returns
 * are stacked by density. Nothing here names a material. Amounts in mol, masses in g, lengths in cm. Minecraft-free.
 */
public final class Hearth {
    static double c(String k) {
        return Thermo.CONSTANTS.getAsJsonObject("hearth").get(k).getAsDouble();
    }

    /** Below the tuyere the gas does not flow (GasFlow.lD); false: the old flowing rule. */
    public static final boolean STAGNANT_GAS = Thermo.CONSTANTS.getAsJsonObject("hearth").get("STAGNANT_GAS").getAsBoolean();

    public static final double G = c("G"), CHARCOAL_BULK = c("CHARCOAL_BULK"), BED_VOID = c("BED_VOID"), D0_M2S = c("D0_M2S"),
            K_SUB = c("K_SUB"), K_INT = c("K_INT"), GRAIN_M = c("GRAIN_M"), SINTER_TAU_H = c("SINTER_TAU_H"), HOMOL_REF = c("HOMOL_REF"),
            PHI_SPONGE0 = c("PHI_SPONGE0"), PHI_MIN = c("PHI_MIN"), PORE_RADIUS_M = c("PORE_RADIUS_M"), PULL_S = c("PULL_S"),
            WET_COS = c("WET_COS"), RESIDUAL_SAT = c("RESIDUAL_SAT"), SPONGE_FILL = c("SPONGE_FILL"), GAS_TAU_H = c("GAS_TAU_H");

    /** A furnace is only its geometry: bowl depth, cross-section, tap-hole heights, tuyere height (default the rim). */
    public record Furnace(double depthCm, double areaCm2, List<Double> holesCm, double tuyereCm) {
        public static Furnace of(double depthCm, double diameterCm, List<Double> holesCm, Double tuyereCm) {
            List<Double> h = new ArrayList<>(holesCm);
            h.sort(null);
            return new Furnace(depthCm, Math.PI * (diameterCm / 2) * (diameterCm / 2), List.copyOf(h), tuyereCm == null ? depthCm : tuyereCm);
        }

        public static Furnace standard() {
            return of(20.0, 30.0, List.of(1.0, 8.0, 15.0), null);
        }
    }

    /** One band of the layout, bottom first. */
    public static final class Band {
        public String kind;
        public final List<Equilibrium.PhaseOut> phases = new ArrayList<>();
        public double mass, volume, density, liquidShare, viscosity, sigma, bottom, top;
        public boolean frozen;
        public final Map<String, Double> elements = new LinkedHashMap<>();
    }

    public record Cake(String kind, Map<String, Double> elements, double massG) {}

    public record Bloom(Map<String, Double> metal, Map<String, Double> pores, double porosity) {}

    public final Furnace f;
    public double t;
    public double bedKg, bedUsedKg;
    public Map<String, Double> pool = new LinkedHashMap<>();
    public Map<String, Double> sponge = new LinkedHashMap<>();
    public double spongePhi = PHI_SPONGE0;
    public Map<String, Double> pore = new LinkedHashMap<>();
    public Map<String, Double> fume = new LinkedHashMap<>();
    public Map<String, Double> locked = new LinkedHashMap<>();
    public Map<String, Double> inert = new LinkedHashMap<>();
    public List<Band> bands = new ArrayList<>();
    public Map<String, Double> metalInv = new LinkedHashMap<>();
    public Map<String, Double> liqVBy = new LinkedHashMap<>();
    public double liqV;
    public boolean stale, choked;
    double[] warmO, warmC;
    String solKey;
    double solT;
    double[] poreProps;           // density kg/m³, surface tension, viscosity of the pore liquid
    double lastT = Double.NaN;
    public Map<String, Double> lastPore = new LinkedHashMap<>();

    public Hearth(Furnace f, double t) {
        this.f = f;
        this.t = t;
    }

    /** Tests set this to print every solve the hearth makes. */
    static boolean trace;

    static Equilibrium.Result solve(Map<String, Double> moles, double t, Double co2co, Double muC, boolean gas, int starts, double[] warm) {
        try {
            var r = Equilibrium.solve(moles, t, co2co, muC, gas, starts, warm);
            if (trace) {
                StringBuilder sb = new StringBuilder();
                for (var p : r.phases) sb.append(String.format(Locale.ROOT, " %s %.3f g %s;", p.name(), p.massG(), p.elements()));
                System.out.printf(Locale.ROOT, "solve %s T %.2f co2co %s muC %s gas %s -> G %.3f%s%n", moles, t, co2co, muC, gas, r.g, sb);
            }
            return r;
        } catch (RuntimeException ex) {
            if (trace) System.out.printf(Locale.ROOT, "solve %s T %.2f co2co %s muC %s gas %s -> %s%n", moles, t, co2co, muC, gas, ex);
            throw ex;
        }
    }

    static Map<String, Double> positive(Map<String, Double> m, double floor) {
        Map<String, Double> out = new LinkedHashMap<>();
        m.forEach((k, v) -> {
            if (v > floor) out.put(k, v);
        });
        return out;
    }

    static double am(String e) {
        Double m = Thermo.AM.get(e);
        if (m != null) return m;
        try {
            return io.github.alexlacy.wrought.chem.Element.weight(cap(e));
        } catch (IllegalArgumentException ex) {
            return 50.0;
        }
    }

    public static double massOf(Map<String, Double> el) {
        double m = 0;
        for (var e : el.entrySet()) m += e.getValue() * am(e.getKey());
        return m;
    }

    /** Element moles (upper case) to grams by element symbol (Fe, Cu, ...), dropping traces under a microgram. */
    public static Map<String, Double> grams(Map<String, Double> mol) {
        Map<String, Double> g = new LinkedHashMap<>();
        mol.forEach((e, v) -> {
            double x = v * am(e);
            if (x > 1e-6) g.merge(cap(e), x, Double::sum);
        });
        return g;
    }

    static double sum(Map<String, Double> m) {
        double s = 0;
        for (double v : m.values()) s += v;
        return s;
    }

    static Equilibrium.PhaseOut scaled(Equilibrium.PhaseOut p, double k) {
        Map<String, Double> sp = new LinkedHashMap<>(), el = new LinkedHashMap<>();
        p.species().forEach((s, v) -> sp.put(s, v * k));
        p.elements().forEach((s, v) -> el.put(s, v * k));
        return new Equilibrium.PhaseOut(p.name(), p.base(), p.kind(), sp, el, p.massG() * k);
    }

    // ------------------------------------------------------------------ inputs

    /**
     * A piece arrives. elements: its non-gas elements (mol). metalSolid: mol already reduced to metal in the shaft;
     * whatever of it is solid at T joins the sponge, the rest joins the pool.
     */
    public void add(Map<String, Double> elements, Map<String, Double> metalSolid) {
        elements.forEach((e, v) -> pool.merge(e, v, Double::sum));
        if (metalSolid == null || metalSolid.isEmpty()) return;
        metalSolid.forEach((e, v) -> pool.merge(e, -v, Double::sum));
        Equilibrium.Result r;
        try {
            r = solve(metalSolid, t, null, null, true, 3, null);
        } catch (RuntimeException ex) {
            metalSolid.forEach((e, v) -> pool.merge(e, v, Double::sum));
            return;
        }
        Map<String, Double> joined = new LinkedHashMap<>();
        for (var p : r.phases) {
            if (p.kind().equals("metal")) p.elements().forEach((e, v) -> joined.merge(e, v, Double::sum));
            else
                p.elements().forEach((e, v) -> {
                    pool.merge(e, v, Double::sum);
                    if (p.kind().equals("metal liquid")) metalInv.merge(e, v, Double::sum);
                });
        }
        joinSponge(joined);
    }

    void joinSponge(Map<String, Double> joined) {
        double mNew = massOf(joined);
        if (mNew <= 0) return;
        double mOld = massOf(sponge);
        spongePhi = mOld > 0 ? (mOld * spongePhi + mNew * PHI_SPONGE0 * 0.8) / (mOld + mNew) : PHI_SPONGE0 * 0.8;
        joined.forEach((e, v) -> sponge.merge(e, v, Double::sum));
    }

    // ------------------------------------------------------------------ geometry

    public double bedHeight() {
        return Math.min(f.depthCm(), bedKg * 1000 / CHARCOAL_BULK / f.areaCm2());
    }

    public double spongeVolume() {
        double v = 0;
        for (var e : sponge.entrySet()) v += e.getValue() * am(e.getKey()) / Props.METAL.get(e.getKey())[3];
        return v / Math.max(1 - spongePhi, 0.05);
    }

    // ------------------------------------------------------------------ one step

    /**
     * dtH: hours. T: hearth temperature (K). co2coTuyere: gas leaving the burning zone (null: R_COMB). gasMol: moles of
     * gas through the hearth this step (for fume).
     */
    public void step(double dtH, double T, Double co2coTuyere, double gasMol) {
        this.t = T;
        double rT = co2coTuyere == null ? GasFlow.R_COMB : co2coTuyere;
        Double u = STAGNANT_GAS ? GasFlow.uGas(gasMol, dtH, T, f.areaCm2()) : null;
        Map<String, Double> loose = new LinkedHashMap<>();
        pool.forEach((e, v) -> {
            if (v > 1e-12 && !e.equals("O") && !e.equals("C")) loose.put(e, v);
        });
        if (loose.isEmpty() && sponge.isEmpty()) {
            bands = new ArrayList<>();
            return;
        }
        Equilibrium.Result r = null;
        if (!loose.isEmpty()) {
            double rPool = GasFlow.ratioAt(f.tuyereCm() - liquidLevel(), T, rT, u);
            Equilibrium.Result ro;
            try {
                ro = solve(loose, T, rPool, Thermo.muCGas(T, rPool), true, 2, warmO);
                warmO = ro.x;
            } catch (RuntimeException ex) {
                stale = true;
                return;
            }
            double oTarget = 0, cTarget = 0;
            for (var p : ro.phases) {
                if (p.kind().equals("gas")) continue;
                oTarget += p.elements().getOrDefault("O", 0.0);
                cTarget += p.elements().getOrDefault("C", 0.0);
            }
            double fr = 1 - Math.exp(-dtH / GAS_TAU_H);
            double oNow = pool.getOrDefault("O", 0.0), cNow = pool.getOrDefault("C", 0.0);
            double dO = fr * (oTarget - oNow), dC = fr * (cTarget - cNow);
            pool.put("O", oNow + dO);
            pool.put("C", cNow + dC);
            useBed(Math.max(0.0, -dO) + Math.max(0.0, dC));
            try {
                r = solve(positive(pool, 1e-12), T, null, null, true, 2, warmC);
                warmC = r.x;
            } catch (RuntimeException ex) {
                r = ro;
                pool.put("O", oTarget);
                pool.put("C", cTarget);
            }
        }
        if (r != null && fume(r, T, gasMol)) {
            Map<String, Double> l2 = positive(pool, 1e-12);
            boolean any = false;
            for (String e : l2.keySet()) any |= !e.equals("O");
            try {
                r = any ? solve(l2, T, null, null, true, 4, null) : null;
            } catch (RuntimeException ex) {
                stale = true;
                return;
            }
        }
        List<Equilibrium.PhaseOut> phases = r != null ? r.phases : List.of();
        // solid metal welds only up to the rise in the pool's metallic inventory since the last layout
        Map<String, Double> cur = metalOf(phases);
        double newMass = 0;
        for (var e : cur.entrySet()) {
            double v = e.getValue(), inv = metalInv.getOrDefault(e.getKey(), 0.0);
            newMass += Math.max(0.0, v - inv - 1e-5 * Math.max(v, inv)) * am(e.getKey());
        }
        List<Equilibrium.PhaseOut> keep = new ArrayList<>();
        Map<String, Double> joined = new LinkedHashMap<>();
        for (var p : phases) {
            if (p.kind().equals("metal") && newMass > 1e-9 && p.massG() > 0) {
                double fr = Math.min(1.0, newMass / p.massG());
                newMass -= fr * p.massG();
                for (var e : p.elements().entrySet()) {
                    joined.merge(e.getKey(), fr * e.getValue(), Double::sum);
                    pool.merge(e.getKey(), -fr * e.getValue(), Double::sum);
                }
                if (fr < 1.0) keep.add(scaled(p, 1 - fr));
            } else keep.add(p);
        }
        joinSponge(joined);
        // sponge ↔ liquid metal exchange, toward joint equilibrium
        List<Equilibrium.PhaseOut> liquidsMetal = new ArrayList<>();
        for (var p : keep) if (p.kind().equals("metal liquid")) liquidsMetal.add(p);
        if (!sponge.isEmpty() && !liquidsMetal.isEmpty() && spongeIn()) {
            Map<String, Double> joint = new LinkedHashMap<>(sponge);
            for (var p : liquidsMetal) p.elements().forEach((e, v) -> joint.merge(e, v, Double::sum));
            Map<String, Double> target;
            try {
                target = spongeLike(solve(joint, T, null, null, true, 3, null).phases);
            } catch (RuntimeException ex) {
                target = new LinkedHashMap<>(sponge);
            }
            Set<String> all = new HashSet<>(target.keySet());
            all.addAll(sponge.keySet());
            for (String e : all) {
                double fr = 1 - Math.exp(-dtH / tauH(e, T));
                double d = fr * (target.getOrDefault(e, 0.0) - sponge.getOrDefault(e, 0.0));
                d = Math.max(d, -sponge.getOrDefault(e, 0.0));
                if (d > 0) d = Math.min(d, pool.getOrDefault(e, 0.0));
                sponge.put(e, sponge.getOrDefault(e, 0.0) + d);
                pool.put(e, pool.getOrDefault(e, 0.0) - d);
            }
        }
        // melting: whatever part of the sponge is liquid on its own drips into the pool
        if (!sponge.isEmpty() && sum(sponge) > 1e-9) {
            Equilibrium.Result rs;
            try {
                rs = solve(positive(sponge, 1e-12), T, null, null, true, 2, null);
            } catch (RuntimeException ex) {
                rs = null;
            }
            if (rs != null) {
                boolean melted = false;
                for (var p : rs.phases) {
                    if (!p.kind().equals("metal liquid") || p.massG() <= 1e-6) continue;
                    melted = true;
                    for (var e : p.elements().entrySet()) {
                        double v = Math.min(e.getValue(), sponge.getOrDefault(e.getKey(), 0.0));
                        sponge.put(e.getKey(), sponge.getOrDefault(e.getKey(), 0.0) - v);
                        pool.merge(e.getKey(), v, Double::sum);
                    }
                    keep.add(p);
                }
                if (melted) {
                    sponge = positive(sponge, 1e-9);
                    if (massOf(sponge) < 0.1) returnSponge();
                }
            }
        }
        if (!sponge.isEmpty() && metalMassNoC() < 0.1) returnSponge();
        // the sponge's carbon follows the gas around it, at the rate carbon diffuses through a grain
        if (!sponge.isEmpty() && metalMassNoC() > 0.1) {
            double hs = spongeVolume() / (SPONGE_FILL * f.areaCm2());
            double base = spongeBase();
            double muS = GasFlow.meanMuC(f.tuyereCm() - (base + hs), f.tuyereCm() - base, T, rT, u);
            Map<String, Double> metal = new LinkedHashMap<>();
            sponge.forEach((e, v) -> {
                if (!e.equals("C") && v > 1e-12) metal.put(e, v);
            });
            try {
                var rc = solve(metal, T, null, muS, false, 1, null);
                double cT = 0;
                for (var p : rc.phases) if (Props.metallic(p.kind())) cT += p.elements().getOrDefault("C", 0.0);
                // only the part of the sponge's surface not wetted by pore liquid meets the gas
                double wet = Math.min(1.0, Math.max(0.0, lastPore.getOrDefault("sat", 0.0)));
                double fr = (1 - wet) * (1 - Math.exp(-dtH / tauH("C", T)));
                double d = fr * (cT - sponge.getOrDefault("C", 0.0));
                sponge.put("C", Math.max(0.0, sponge.getOrDefault("C", 0.0) + d));
                useBed(Math.max(0.0, d));
            } catch (RuntimeException ignored) {
            }
        }
        // sintering
        if (!sponge.isEmpty()) {
            Double ts0 = solidus();
            double ts = ts0 != null ? ts0 : T / HOMOL_REF;
            double k = Math.log(2) / SINTER_TAU_H * Math.exp(-K_SUB * (ts / T - 1 / HOMOL_REF));
            double phiNew = PHI_MIN + (spongePhi - PHI_MIN) * Math.exp(-k * dtH);
            double vSol = 0;
            for (var e : sponge.entrySet()) vSol += e.getValue() * am(e.getKey()) / Props.METAL.get(e.getKey())[3];
            if (!pore.isEmpty() && poreProps != null && vSol > 0) {
                double rhoL = poreProps[0], sig = poreProps[1], mu = poreProps[2];
                double vPl = massOf(pore) / (rhoL / 1000);
                double vRoom = vSol * phiNew / (1 - phiNew);
                if (vPl > vRoom) {
                    double rp = poreRadius();
                    double kp = rp * rp * Math.pow(phiNew, 3) / (45 * (1 - phiNew) * (1 - phiNew));
                    double hsM = (vSol + vPl) / (SPONGE_FILL * f.areaCm2()) / 100;
                    double tauX = kp > 0 ? mu * (hsM / 2) * (hsM / 2) / (kp * 2 * sig / rp) : 1e12;
                    double out = Math.min(vPl - vRoom, vPl * (1 - Math.exp(-dtH * 3600 / tauX)));
                    double fr = out / vPl;
                    for (var e : new ArrayList<>(pore.entrySet())) {
                        double n = e.getValue();
                        pore.put(e.getKey(), n - fr * n);
                        pool.merge(e.getKey(), fr * n, Double::sum);
                    }
                    vPl -= out;
                    phiNew = Math.max(phiNew, vPl / (vSol + vPl));
                }
            }
            spongePhi = phiNew;
            // what froze in the pores is locked in the bloom
            if (T < lastT - 1.0 && !pore.isEmpty()) {
                try {
                    var rp = solve(positive(pore, 1e-12), T, null, null, false, 1, null);
                    for (var p : rp.phases) {
                        if (p.kind().endsWith("liquid") || p.kind().equals("gas")) continue;
                        for (var e : p.elements().entrySet()) {
                            double v = Math.min(e.getValue(), pore.getOrDefault(e.getKey(), 0.0));
                            pore.put(e.getKey(), pore.getOrDefault(e.getKey(), 0.0) - v);
                            locked.merge(e.getKey(), v, Double::sum);
                        }
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }
        lastT = T;
        layout(keep, T);
        pores(dtH, T);
        relayout(T);
    }

    double metalMassNoC() {
        double m = 0;
        for (var e : sponge.entrySet()) if (!e.getKey().equals("C")) m += e.getValue() * am(e.getKey());
        return m;
    }

    void returnSponge() {
        sponge.forEach((e, v) -> pool.merge(e, v, Double::sum));
        sponge = new LinkedHashMap<>();
    }

    public void useBed(double cMol) {
        double kg = cMol * 12.011 / 1000;
        if (bedKg > 0 && kg > 0) {
            kg = Math.min(kg, bedKg);
            bedKg -= kg;
            bedUsedKg += kg;
        }
    }

    /** The sponge's solidus (K): the lowest T with any liquid, by bisection; re-solved when its makeup moves 0.4%. */
    /** The solidus last worked out (K), or NaN: no solving, for the screen. */
    public double cachedSolidus() {
        return solKey != null && !sponge.isEmpty() ? solT : Double.NaN;
    }

    public Double solidus() {
        if (sponge.isEmpty()) return null;
        double tot = sum(sponge);
        StringBuilder key = new StringBuilder();
        for (var e : new TreeMap<>(sponge).entrySet())
            if (e.getValue() / tot > 1e-3) key.append(e.getKey()).append(Math.round(e.getValue() / tot / 0.004)).append(';');
        if (key.toString().equals(solKey)) return solT;
        Map<String, Double> comp = new LinkedHashMap<>();
        sponge.forEach((e, v) -> {
            if (v > 1e-12) comp.put(e, v / tot);
        });
        double lo = 700.0, hi = 2100.0;
        for (int i = 0; i < 9; i++) {
            double m = 0.5 * (lo + hi);
            boolean liq = false;
            try {
                Equilibrium.Result rr;
                try {
                    rr = solve(comp, m, null, null, false, 1, null);
                } catch (RuntimeException e) {
                    rr = solve(comp, m, null, null, false, 3, null);     // one failed start is not "no liquid"
                }
                double all = 0;
                for (var p : rr.phases) all += p.massG();
                for (var p : rr.phases) liq |= p.kind().equals("metal liquid") && p.massG() > 1e-3 * all;
            } catch (RuntimeException ignored) {
            }
            if (liq) hi = m;
            else lo = m;
        }
        solKey = key.toString();
        solT = hi;
        return hi;
    }

    /** Time (h) for an element to cross a sponge grain by solid diffusion at T. */
    public double tauH(String el, double T) {
        Double ts0 = solidus();
        double ts = ts0 != null ? ts0 : T / HOMOL_REF;
        double k = el.equals("C") && Thermo.METAL_ELEMENTS.contains("C") ? K_INT : K_SUB;
        double d = D0_M2S * Math.exp(-k * ts / T);
        return GRAIN_M * GRAIN_M / d / 3600.0;
    }

    static Map<String, Double> metalOf(List<Equilibrium.PhaseOut> phases) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (var p : phases) if (Props.metallic(p.kind())) p.elements().forEach((e, v) -> out.merge(e, v, Double::sum));
        return out;
    }

    /** Solve the pool as it stands (closed) and lay out the bands. Called after every transfer and every tap. */
    public void relayout(double T) {
        Map<String, Double> loose = positive(pool, 1e-12);
        List<Equilibrium.PhaseOut> phases = new ArrayList<>();
        if (!loose.isEmpty()) {
            try {
                var r = solve(loose, T, null, null, true, 3, warmC);
                warmC = r.x;
                phases.addAll(r.phases);
                inert = new LinkedHashMap<>(r.unmodelled);
            } catch (RuntimeException ex) {
                stale = true;
                return;
            }
        }
        stale = false;
        if (!inert.isEmpty())
            phases.add(new Equilibrium.PhaseOut("unmodelled", "unmodelled", "inert", Map.of(), new LinkedHashMap<>(inert), massOf(inert)));
        layout(phases, T);
        metalInv = metalOf(phases);
        liqVBy = new LinkedHashMap<>();
        for (Band b : bands) if (!b.frozen) liqVBy.merge(b.kind, b.volume * b.liquidShare, Double::sum);
        liqV = sum(liqVBy);
        choked = liquidLevel() >= f.depthCm() - 1e-6;
    }

    boolean fume(Equilibrium.Result r, double T, double gasMol) {
        java.util.function.Function<Map<String, Double>, Equilibrium.Result> resolve = removed -> {
            Map<String, Double> e = new LinkedHashMap<>();
            pool.forEach((k, v) -> {
                double x = v - removed.getOrDefault(k, 0.0);
                if (x > 1e-12) e.put(k, x);
            });
            try {
                return solve(e, T, null, null, true, 2, null);
            } catch (RuntimeException ex) {
                return null;
            }
        };
        boolean gone = false;
        Map<String, Double> avail = positive(pool, 0);
        for (var ch : Vapour.integrate(r, T, gasMol, resolve, avail)) {
            if (ch.gas()) {
                for (var en : ch.out().entrySet()) {
                    String e = en.getKey();
                    double v = Math.min(en.getValue(), pool.getOrDefault(e, 0.0));
                    pool.put(e, pool.getOrDefault(e, 0.0) - v);
                    if (!e.equals("O")) fume.merge(e, v, Double::sum);
                    gone |= v * am(e) > 0.01;
                }
                continue;
            }
            for (var en : ch.out().entrySet()) {
                String e = en.getKey();
                double v = Math.min(en.getValue(), pool.getOrDefault(e, 0.0));
                if (v <= 0) continue;
                double inOx = 0, tot = 0;
                for (var pp : ch.r().phases) {
                    double x = pp.elements().getOrDefault(e, 0.0);
                    tot += x;
                    if (pp.elements().containsKey("O")) inOx += x;
                }
                double oPer = 0;
                if (inOx > 0) {
                    double num = 0, den = 0;
                    for (var pp : ch.r().phases) {
                        if (!pp.elements().containsKey("O")) continue;
                        for (var sp : pp.species().entrySet()) {
                            var fm = Thermo.parse(sp.getKey());
                            if (fm.containsKey(e) && fm.containsKey("O")) {
                                num += sp.getValue() * fm.get("O");
                                den += sp.getValue() * fm.get(e);
                            }
                        }
                    }
                    oPer = den > 0 ? num / den : 0;
                }
                fume.merge(e, v, Double::sum);
                pool.put(e, pool.get(e) - v);
                if (tot > 0 && oPer > 0) pool.put("O", pool.getOrDefault("O", 0.0) - v * (inOx / tot) * oPer);
                gone |= v * am(e) > 0.01;
            }
        }
        return gone;
    }

    static Map<String, Double> frac(Map<String, Double> el) {
        double t = sum(el);
        if (t == 0) t = 1;
        Map<String, Double> out = new HashMap<>();
        for (var e : el.entrySet()) out.put(e.getKey(), e.getValue() / t);
        return out;
    }

    static double dist(Map<String, Double> a, Map<String, Double> b) {
        Set<String> all = new HashSet<>(a.keySet());
        all.addAll(b.keySet());
        double d = 0;
        for (String e : all) d += Math.abs(a.getOrDefault(e, 0.0) - b.getOrDefault(e, 0.0));
        return d;
    }

    /** Of the solid metal phases in a joint equilibrium, the ones closest in makeup to the sponge (its family). */
    Map<String, Double> spongeLike(List<Equilibrium.PhaseOut> phases) {
        Map<String, Double> mine = frac(sponge);
        List<double[]> ds = new ArrayList<>();
        List<Equilibrium.PhaseOut> cand = new ArrayList<>();
        double dmin = Double.POSITIVE_INFINITY;
        for (var p : phases) {
            if (!p.kind().equals("metal")) continue;
            double n = sum(p.elements());
            Map<String, Double> x = new HashMap<>();
            p.elements().forEach((e, v) -> x.put(e, v / n));
            double d = dist(x, mine);
            ds.add(new double[]{d});
            cand.add(p);
            dmin = Math.min(dmin, d);
        }
        Map<String, Double> out = new LinkedHashMap<>();
        for (int i = 0; i < cand.size(); i++)
            if (ds.get(i)[0] <= dmin + 0.3) cand.get(i).elements().forEach((e, v) -> out.merge(e, v, Double::sum));
        return out;
    }

    boolean spongeIn() {
        if (bands.isEmpty()) return true;
        double base = spongeBase();
        for (Band b : bands) if (b.kind.equals("metal liquid") && b.top > base) return true;
        return false;
    }

    public double poreRadius() {
        return PORE_RADIUS_M * spongePhi / PHI_SPONGE0;
    }

    /** The sponge as a lump: metal plus pore contents over its whole volume (g/cm³). */
    public double spongeDensity() {
        double v = spongeVolume();
        if (v <= 0) return 0.0;
        return (massOf(sponge) + massOf(pore)) / v;
    }

    /** Where the sponge sits: on the bed, frozen material or the floor, or floating on a denser liquid. */
    public double spongeBase() {
        double support = Math.max(bedKg > 0 ? bedHeight() : 0.0, frozenTop());
        double rho = spongeDensity(), floatAt = 0.0;
        for (Band b : bands) if (!b.frozen && b.density > rho) floatAt = Math.max(floatAt, b.top);
        return Math.max(support, floatAt);
    }

    public double frozenTop() {
        double top = 0;
        for (Band b : bands) if (b.frozen) top = Math.max(top, b.top);
        return top;
    }

    static boolean liquidKind(String k) {
        return k.equals("metal liquid") || k.equals("oxide liquid") || k.equals("sulfide liquid");
    }

    /** Group phases into bands and stack them by density from the floor; liquids fill the bed's open space first. */
    void layout(List<Equilibrium.PhaseOut> phases0, double T) {
        List<Equilibrium.PhaseOut> phases = new ArrayList<>();
        for (var p : phases0) if (p.massG() > 1e-3) phases.add(p);
        List<Band> groups = new ArrayList<>();
        for (var p : phases)
            if (liquidKind(p.kind())) {
                Band g = new Band();
                g.kind = p.kind();
                g.phases.add(p);
                groups.add(g);
            }
        for (var p : phases) {
            if (liquidKind(p.kind())) continue;
            String k = p.kind().equals("metal") ? "metal liquid" : null;
            if (p.kind().equals("solid")) {
                String sk = Thermo.SOLID_KIND.get(p.base());
                k = "oxide".equals(sk) ? "oxide liquid" : "sulfide".equals(sk) ? "sulfide liquid" : null;
            }
            Band home = null;
            double best = Double.POSITIVE_INFINITY;
            Map<String, Double> a = frac(p.elements());
            for (Band g : groups) {
                if (!g.kind.equals(k)) continue;
                double d = dist(a, frac(g.phases.get(0).elements()));
                if (d < best) {
                    best = d;
                    home = g;
                }
            }
            if (home != null) home.phases.add(p);
            else {
                Band g = new Band();
                g.kind = p.kind();
                g.phases.add(p);
                groups.add(g);
            }
        }
        for (Band g : groups) {
            g.mass = 0;
            g.volume = 0;
            double liqMass = 0;
            Equilibrium.PhaseOut liq = null;
            for (var p : g.phases) {
                g.mass += p.massG();
                g.volume += Props.volume(p, T);
                if (p.kind().endsWith("liquid")) {
                    liqMass += p.massG();
                    if (liq == null) liq = p;
                }
            }
            g.density = g.mass / g.volume;
            g.liquidShare = liqMass / g.mass;
            g.viscosity = liq != null ? Props.viscosity(liq, T) : Double.POSITIVE_INFINITY;
            g.frozen = g.liquidShare < 0.05 || g.viscosity > 1e4;
            g.sigma = liq != null ? Props.surfaceTension(liq, T) : Double.NaN;
            g.elements.clear();
            for (var p : g.phases) p.elements().forEach((e, v) -> g.elements.merge(e, v, Double::sum));
        }
        groups.sort(Comparator.comparingDouble((Band g) -> -g.density));
        double h = 0.0, hb = bedHeight(), area = f.areaCm2();
        for (Band g : groups) {
            double v = g.volume, top;
            if (h < hb) {
                double room = (hb - h) * area * BED_VOID;
                top = v <= room ? h + v / (area * BED_VOID) : hb + (v - room) / area;
            } else top = h + v / area;
            g.bottom = h;
            g.top = top;
            h = top;
        }
        bands = groups;
    }

    public double liquidLevel() {
        double top = 0;
        for (Band b : bands) top = Math.max(top, b.top);
        return top;
    }

    /** Liquid in the sponge's pores: drips, soak, capillary hold, Darcy drain, and pore metal trading with the sponge. */
    void pores(double dtH, double T) {
        if (sponge.isEmpty()) return;
        List<Band> liq = new ArrayList<>();
        for (Band b : bands) if (!b.frozen) liq.add(b);
        if (liq.isEmpty()) return;
        double vs = spongeVolume(), hs = vs / (SPONGE_FILL * f.areaCm2()), phi = spongePhi, poreV = vs * phi;
        double vl = 0;
        for (Band b : liq) vl += b.volume * b.liquidShare;
        double rho = 0, sigma = 0, lnMu = 0;
        for (Band b : liq) {
            double w = b.volume * b.liquidShare / vl;
            rho += w * b.density;
            sigma += w * b.sigma;
            lnMu += w * Math.log(b.viscosity);
        }
        rho *= 1000;
        double mu = Math.exp(lnMu), rp = poreRadius();
        poreProps = new double[]{rho, sigma, mu};
        double hc = 2 * sigma * WET_COS / (rho * G * rp) * 100;
        double top = 0;
        for (Band b : liq) top = Math.max(top, b.top);
        double submerged = Math.max(0.0, Math.min(hs, top - spongeBase()));
        double heldH = Math.min(hs, submerged + hc);
        double satEq = hs > 0 ? (heldH + RESIDUAL_SAT * (hs - heldH)) / hs : 0;
        double k = rp * rp * phi * phi * phi / (45 * (1 - phi) * (1 - phi));
        double tauS = k > 0 ? mu * (hs / 100) / (k * rho * G) : 1e9;
        double curV = massOf(pore) / (rho / 1000);
        double sat = poreV > 0 ? curV / poreV : 0;
        double relax = 1 - Math.exp(-dtH * 3600 / tauS);
        double dv, newSat;
        Map<Band, Double> src = new IdentityHashMap<>();
        if (sat >= satEq) {
            newSat = satEq + (sat - satEq) * (1 - relax);
            dv = newSat * poreV - curV;
            for (Band b : liq) src.put(b, b.volume * b.liquidShare / vl);
        } else {
            double room = (satEq - sat) * poreV, base = spongeBase();
            List<Band> sub = new ArrayList<>();
            for (Band b : liq) if (b.top > base) sub.add(b);
            Map<String, Double> vkind = new HashMap<>();
            for (Band b : liq) vkind.merge(b.kind, b.volume * b.liquidShare, Double::sum);
            Map<Band, Double> rise = new IdentityHashMap<>();
            double riseTot = 0;
            for (Band b : liq) {
                double vb = b.volume * b.liquidShare, vk = vkind.get(b.kind);
                double x = vk > 0 ? Math.max(0.0, vk - liqVBy.getOrDefault(b.kind, 0.0)) * vb / vk : 0.0;
                rise.put(b, x);
                riseTot += x;
            }
            double drip = Math.min(room, riseTot);
            double soak = sub.isEmpty() ? 0.0 : (room - drip) * relax;
            dv = drip + soak;
            double vsub = 0;
            for (Band b : sub) vsub += b.volume * b.liquidShare;
            Map<Band, Double> wsrc = new IdentityHashMap<>();
            for (Band b : liq) wsrc.put(b, riseTot > 0 ? drip * rise.get(b) / riseTot : 0.0);
            for (Band b : sub) wsrc.merge(b, soak * b.volume * b.liquidShare / vsub, Double::sum);
            for (Band b : liq) src.put(b, dv > 0 ? wsrc.getOrDefault(b, 0.0) / dv : 0);
            newSat = poreV > 0 ? (curV + dv) / poreV : 0;
        }
        if (dv > 0) {
            for (Band b : liq) {
                double take = Math.min(1.0, dv * src.get(b) / (b.volume * b.liquidShare));
                for (var p : b.phases) {
                    if (!p.kind().endsWith("liquid")) continue;
                    for (var e : p.elements().entrySet()) {
                        double m = Math.min(take * e.getValue(), pool.getOrDefault(e.getKey(), 0.0));
                        pore.merge(e.getKey(), m, Double::sum);
                        pool.put(e.getKey(), pool.getOrDefault(e.getKey(), 0.0) - m);
                    }
                }
            }
        } else if (curV > 0) {
            double fr = -dv / curV;
            for (var e : new ArrayList<>(pore.entrySet())) {
                pore.put(e.getKey(), e.getValue() - fr * e.getValue());
                pool.merge(e.getKey(), fr * e.getValue(), Double::sum);
            }
        }
        // whatever the pores hold trades with the sponge it wets: metal soaks in, slag reacts with it (its FeO burns
        // the sponge's carbon, takes up phosphorus); gas made this way leaves the pores
        double heldG = 0;
        for (var e : pore.entrySet()) if (e.getValue() > 1e-9) heldG += e.getValue() * am(e.getKey());
        if (heldG > 1e-3) {
            Map<String, Double> joint = new LinkedHashMap<>(sponge);
            pore.forEach((e, v) -> {
                if (v > 1e-12) joint.merge(e, v, Double::sum);
            });
            try {
                var rj = solve(joint, T, null, null, true, 3, null);
                Map<String, Double> target = spongeLike(rj.phases);
                Set<String> all = new HashSet<>(target.keySet());
                all.addAll(sponge.keySet());
                for (String e : all) {
                    double fr = 1 - Math.exp(-dtH / tauH(e, T));
                    double d = fr * (target.getOrDefault(e, 0.0) - sponge.getOrDefault(e, 0.0));
                    d = Math.max(d, -sponge.getOrDefault(e, 0.0));
                    if (d > 0) d = Math.min(d, pore.getOrDefault(e, 0.0));
                    sponge.put(e, sponge.getOrDefault(e, 0.0) + d);
                    pore.put(e, pore.getOrDefault(e, 0.0) - d);
                }
                double fg = 1 - Math.exp(-dtH / tauH("C", T));
                for (var p : rj.phases) {
                    if (!p.kind().equals("gas")) continue;
                    for (var en : p.elements().entrySet()) {
                        double m = Math.min(fg * en.getValue(), Math.max(0.0, pore.getOrDefault(en.getKey(), 0.0)));
                        pore.put(en.getKey(), pore.getOrDefault(en.getKey(), 0.0) - m);
                        fume.merge(en.getKey(), m, Double::sum);
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        lastPore = new LinkedHashMap<>();
        lastPore.put("sat_eq", satEq);
        lastPore.put("sat", newSat);
        lastPore.put("hc_cm", hc);
        lastPore.put("drain_h", tauS / 3600);
        lastPore.put("sponge_h_cm", hs);
    }

    // ------------------------------------------------------------------ player actions

    /** Everything liquid above the hole comes out, one cake per band (solids stay). */
    public List<Cake> tap(double holeCm) {
        List<Cake> cakes = new ArrayList<>();
        List<Band> sorted = new ArrayList<>(bands);
        sorted.sort(Comparator.comparingDouble((Band b) -> -b.top));
        for (Band b : sorted) {
            if (b.frozen || b.top <= holeCm) continue;
            double share = Math.min(1.0, (b.top - Math.max(holeCm, b.bottom)) / (b.top - b.bottom));
            Map<String, Double> take = new LinkedHashMap<>();
            for (var p : b.phases) {
                if (!p.kind().endsWith("liquid")) continue;
                p.elements().forEach((e, v) -> take.merge(e, v * share, Double::sum));
            }
            take.replaceAll((e, v) -> Math.min(v, Math.max(0.0, pool.getOrDefault(e, 0.0))));
            take.forEach((e, v) -> pool.put(e, pool.getOrDefault(e, 0.0) - v));
            cakes.add(new Cake(b.kind, take, massOf(take)));
        }
        if (!cakes.isEmpty()) relayout(t);
        return cakes;
    }

    /** A cold hearth dug out: every band comes out whole as a cake (the sponge and its pores stay for the claim). */
    public List<Cake> digOut() {
        List<Cake> cakes = new ArrayList<>();
        for (Band b : bands) {
            if (b.kind.equals("gas")) continue;
            Map<String, Double> take = new LinkedHashMap<>();
            b.elements.forEach((e, v) -> {
                double x = Math.min(v, Math.max(0.0, pool.getOrDefault(e, 0.0)));
                if (x > 0) {
                    take.put(e, x);
                    pool.merge(e, -x, Double::sum);
                }
            });
            if (!take.isEmpty()) cakes.add(new Cake(b.kind, take, massOf(take)));
        }
        pool = new LinkedHashMap<>();
        bands = new ArrayList<>();
        metalInv = new LinkedHashMap<>();
        liqVBy = new LinkedHashMap<>();
        liqV = 0;
        return cakes;
    }

    /** Open the front down to the sponge's base: liquid above it spills (lost), the sponge comes out with its pores. */
    public Bloom claimBloom(List<Cake> spilledOut) {
        double base = spongeBase();
        List<Cake> spilled = tap(base);
        Map<String, Double> pores = new LinkedHashMap<>(pore);
        if (!pores.isEmpty() && poreProps != null) {
            double rho = poreProps[0], sig = poreProps[1], mu = poreProps[2];
            double vs = spongeVolume(), hs = vs / (SPONGE_FILL * f.areaCm2()), phi = spongePhi, rp = poreRadius();
            double hc = 2 * sig * WET_COS / (rho * G * rp) * 100;
            double held = Math.min(hs, hc);
            double satEq = hs > 0 ? (held + RESIDUAL_SAT * (hs - held)) / hs : 1.0;
            double curV = massOf(pores) / (rho / 1000);
            double sat = vs * phi > 0 ? curV / (vs * phi) : 0;
            if (sat > satEq) {
                double kp = rp * rp * phi * phi * phi / (45 * (1 - phi) * (1 - phi));
                double tau = kp > 0 ? mu * (hs / 100) / (kp * rho * G) : 1e12;
                double fr = (sat - satEq) / sat * (1 - Math.exp(-PULL_S / tau));
                Map<String, Double> drained = new LinkedHashMap<>();
                pores.forEach((e, n) -> drained.put(e, fr * n));
                pores.replaceAll((e, n) -> n - drained.get(e));
                spilled.add(new Cake("drained from the bloom", drained, massOf(drained)));
            }
        }
        locked.forEach((e, v) -> pores.merge(e, v, Double::sum));
        Bloom bloom = new Bloom(new LinkedHashMap<>(sponge), pores, spongePhi);
        sponge = new LinkedHashMap<>();
        pore = new LinkedHashMap<>();
        locked = new LinkedHashMap<>();
        if (spilledOut != null) spilledOut.addAll(spilled);
        return bloom;
    }

    static String cap(String e) {
        return e.charAt(0) + e.substring(1).toLowerCase(Locale.ROOT);
    }

    /** Composition by weight, largest first, above a share. */
    public static String makeup(Map<String, Double> el, double min, int digits) {
        Map<String, Double> w = new LinkedHashMap<>();
        el.forEach((e, v) -> w.put(e, v * am(e)));
        double t = sum(w);
        StringBuilder sb = new StringBuilder();
        w.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).forEach(en -> {
            if (t > 0 && en.getValue() / t > min) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(cap(en.getKey())).append(' ').append(String.format(Locale.ROOT, "%." + digits + "f", 100 * en.getValue() / t));
            }
        });
        return sb.toString();
    }

    public String report() {
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "T %.0f C, bed %.1f cm, liquid level %.1f cm%s", t - 273.15, bedHeight(), liquidLevel(),
                choked ? " CHOKED" : ""));
        for (int i = bands.size() - 1; i >= 0; i--) {
            Band b = bands.get(i);
            String label = b.frozen ? b.kind.replace("liquid", "frozen") : b.kind;
            sb.append(String.format(Locale.ROOT, "%n  %5.1f-%5.1f cm  %-15s %7.1f g  %.2f g/cm3  liquid %.0f%%  [%s]", b.bottom, b.top, label, b.mass, b.density,
                    100 * b.liquidShare, makeup(b.elements, 0.005, 1)));
        }
        if (!sponge.isEmpty()) {
            double m = massOf(sponge), pm = massOf(pore) + massOf(locked);
            sb.append(String.format(Locale.ROOT, "%n  sponge at %.1f cm: %.0f g metal [%s], porosity %.2f, pores hold %.0f g (%.0f%% of the bloom)", spongeBase(), m,
                    makeup(sponge, 0.0005, 2), spongePhi, pm, 100 * pm / (m + pm)));
        }
        if (!fume.isEmpty()) {
            sb.append("\n  fume: ");
            List<String> parts = new ArrayList<>();
            fume.forEach((e, v) -> parts.add(String.format(Locale.ROOT, "%s %.2f g", cap(e), v * am(e))));
            sb.append(String.join(", ", parts));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ persistence

    static JsonObject map(Map<String, Double> m) {
        JsonObject o = new JsonObject();
        m.forEach(o::addProperty);
        return o;
    }

    static Map<String, Double> map(JsonObject o) {
        Map<String, Double> m = new LinkedHashMap<>();
        if (o != null) for (var e : o.entrySet()) m.put(e.getKey(), e.getValue().getAsDouble());
        return m;
    }

    static JsonArray arr(double[] v) {
        JsonArray a = new JsonArray();
        if (v != null) for (double x : v) a.add(x);
        return a;
    }

    static double[] arr(JsonArray a) {
        if (a == null || a.isEmpty()) return null;
        double[] v = new double[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsDouble();
        return v;
    }

    /** Everything that persists, as JSON (the block entity stores it as a string). */
    public JsonObject save() {
        JsonObject o = new JsonObject();
        o.addProperty("t", t);
        o.addProperty("bedKg", bedKg);
        o.addProperty("bedUsedKg", bedUsedKg);
        o.add("pool", map(pool));
        o.add("sponge", map(sponge));
        o.addProperty("spongePhi", spongePhi);
        o.add("pore", map(pore));
        o.add("fume", map(fume));
        o.add("locked", map(locked));
        o.add("inert", map(inert));
        o.add("metalInv", map(metalInv));
        o.add("liqVBy", map(liqVBy));
        o.addProperty("liqV", liqV);
        o.addProperty("stale", stale);
        o.addProperty("choked", choked);
        o.add("warmO", arr(warmO));
        o.add("warmC", arr(warmC));
        if (solKey != null) {
            o.addProperty("solKey", solKey);
            o.addProperty("solT", solT);
        }
        if (poreProps != null) o.add("poreProps", arr(poreProps));
        if (!Double.isNaN(lastT)) o.addProperty("lastT", lastT);
        o.add("lastPore", map(lastPore));
        JsonArray bs = new JsonArray();
        for (Band b : bands) {
            JsonObject j = new JsonObject();
            j.addProperty("kind", b.kind);
            j.addProperty("mass", b.mass);
            j.addProperty("volume", b.volume);
            j.addProperty("density", b.density);
            j.addProperty("liquidShare", b.liquidShare);
            j.addProperty("viscosity", Double.isFinite(b.viscosity) ? b.viscosity : 1e300);
            j.addProperty("sigma", Double.isNaN(b.sigma) ? -1 : b.sigma);
            j.addProperty("bottom", b.bottom);
            j.addProperty("top", b.top);
            j.addProperty("frozen", b.frozen);
            j.add("elements", map(b.elements));
            JsonArray ps = new JsonArray();
            for (var p : b.phases) {
                JsonObject q = new JsonObject();
                q.addProperty("name", p.name());
                q.addProperty("base", p.base());
                q.addProperty("kind", p.kind());
                q.add("species", map(p.species()));
                q.add("elements", map(p.elements()));
                q.addProperty("mass", p.massG());
                ps.add(q);
            }
            j.add("phases", ps);
            bs.add(j);
        }
        o.add("bands", bs);
        return o;
    }

    public static Hearth load(Furnace f, JsonObject o) {
        Hearth h = new Hearth(f, o.get("t").getAsDouble());
        h.bedKg = o.get("bedKg").getAsDouble();
        h.bedUsedKg = o.get("bedUsedKg").getAsDouble();
        h.pool = map(o.getAsJsonObject("pool"));
        h.sponge = map(o.getAsJsonObject("sponge"));
        h.spongePhi = o.get("spongePhi").getAsDouble();
        h.pore = map(o.getAsJsonObject("pore"));
        h.fume = map(o.getAsJsonObject("fume"));
        h.locked = map(o.getAsJsonObject("locked"));
        h.inert = map(o.getAsJsonObject("inert"));
        h.metalInv = map(o.getAsJsonObject("metalInv"));
        h.liqVBy = map(o.getAsJsonObject("liqVBy"));
        h.liqV = o.get("liqV").getAsDouble();
        h.stale = o.get("stale").getAsBoolean();
        h.choked = o.get("choked").getAsBoolean();
        h.warmO = arr(o.getAsJsonArray("warmO"));
        h.warmC = arr(o.getAsJsonArray("warmC"));
        if (o.has("solKey")) {
            h.solKey = o.get("solKey").getAsString();
            h.solT = o.get("solT").getAsDouble();
        }
        if (o.has("poreProps")) h.poreProps = arr(o.getAsJsonArray("poreProps"));
        if (o.has("lastT")) h.lastT = o.get("lastT").getAsDouble();
        if (o.has("lastPore")) h.lastPore = map(o.getAsJsonObject("lastPore"));
        for (var je : o.getAsJsonArray("bands")) {
            JsonObject j = je.getAsJsonObject();
            Band b = new Band();
            b.kind = j.get("kind").getAsString();
            b.mass = j.get("mass").getAsDouble();
            b.volume = j.get("volume").getAsDouble();
            b.density = j.get("density").getAsDouble();
            b.liquidShare = j.get("liquidShare").getAsDouble();
            double vis = j.get("viscosity").getAsDouble();
            b.viscosity = vis >= 1e300 ? Double.POSITIVE_INFINITY : vis;
            double sg = j.get("sigma").getAsDouble();
            b.sigma = sg < 0 ? Double.NaN : sg;
            b.bottom = j.get("bottom").getAsDouble();
            b.top = j.get("top").getAsDouble();
            b.frozen = j.get("frozen").getAsBoolean();
            b.elements.putAll(map(j.getAsJsonObject("elements")));
            for (var pe : j.getAsJsonArray("phases")) {
                JsonObject q = pe.getAsJsonObject();
                b.phases.add(new Equilibrium.PhaseOut(q.get("name").getAsString(), q.get("base").getAsString(), q.get("kind").getAsString(),
                        map(q.getAsJsonObject("species")), map(q.getAsJsonObject("elements")), q.get("mass").getAsDouble()));
            }
            h.bands.add(b);
        }
        return h;
    }
}
