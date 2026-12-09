package io.github.alexlacy.wrought.hearth;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The phase models of {@code equilibrium.py}: each phase has species (with element vectors) and gives G(n) and the
 * chemical potential of each species. No material is named here.
 */
public final class Phases {
    private Phases() {}

    static final double TINY = 1e-30;

    public abstract static class Phase {
        public final String name;
        public String kind = "solid";
        public final String[] species;
        public final List<Map<String, Double>> elems;

        Phase(String name, String[] species, List<Map<String, Double>> elems) {
            this.name = name;
            this.species = species;
            this.elems = elems;
        }

        public int size() {
            return species.length;
        }

        /** G of the amounts n[off .. off+size), and each species' potential into mu[muOff ..]. */
        public abstract double g(double[] n, int off, double[] mu, int muOff);

        int indexOf(String sp) {
            for (int i = 0; i < species.length; i++) if (species[i].equals(sp)) return i;
            return -1;
        }

        boolean holdsAll(Phase other) {
            for (String s : other.species) if (indexOf(s) < 0) return false;
            return true;
        }

        boolean sameSpecies(Phase other) {
            return java.util.Arrays.equals(species, other.species);
        }
    }

    /** One fixed compound. */
    public static final class Stoich extends Phase {
        final double g0;

        Stoich(String name, Map<String, Double> vec, double g0) {
            super(name, new String[] {name}, List.of(vec));
            this.g0 = g0;
        }

        @Override
        public double g(double[] n, int off, double[] mu, int muOff) {
            mu[muOff] = g0;
            return n[off] * g0;
        }
    }

    /** A Redlich-Kister pair term between species i and j. */
    record Pair(int i, int j, double[] l) {}

    static List<Pair> pairs(String[] sp, String ph, double t) {
        List<Pair> out = new ArrayList<>();
        for (int i = 0; i < sp.length; i++)
            for (int j = i + 1; j < sp.length; j++) {
                double[] l = Thermo.pairL(sp[i], sp[j], ph, t);
                boolean any = false;
                for (double v : l) any |= v != 0;
                if (any) out.add(new Pair(i, j, l));
            }
        return out;
    }

    /** Substitutional solution: G = Σ n G0 + RT Σ n ln x + N Σ x_i x_j Σ L_k (x_i − x_j)^k. */
    public static class Subst extends Phase {
        final double[] g0;
        final List<Pair> lp;
        final double rt;

        Subst(String name, String[] species, List<Map<String, Double>> elems, double[] g0, List<Pair> lp, double t, String kind) {
            super(name, species, elems);
            this.g0 = g0;
            this.lp = lp;
            this.rt = Thermo.R * t;
            this.kind = kind;
        }

        @Override
        public double g(double[] n, int off, double[] mu, int muOff) {
            int k = species.length;
            double nn = 0;
            for (int i = 0; i < k; i++) nn += n[off + i];
            if (nn <= 1e-300) {
                for (int i = 0; i < k; i++) mu[muOff + i] = g0[i] + rt * Math.log(TINY);
                return 0;
            }
            double[] x = new double[k], dg = new double[k];
            double gm = 0;
            for (int i = 0; i < k; i++) {
                x[i] = Math.min(1.0, Math.max(TINY, n[off + i] / nn));
                double lx = Math.log(x[i]);
                gm += x[i] * g0[i] + rt * x[i] * lx;
                dg[i] = g0[i] + rt * (lx + 1.0);
            }
            for (Pair p : lp) {
                double xi = x[p.i], xj = x[p.j], d = xi - xj, s = 0, ds = 0, dk = 1;
                for (int q = 0; q < p.l.length; q++) {
                    s += p.l[q] * dk;
                    if (q + 1 < p.l.length) ds += (q + 1) * p.l[q + 1] * dk;
                    dk *= d;
                }
                gm += xi * xj * s;
                dg[p.i] += xj * s + xi * xj * ds;
                dg[p.j] += xi * s - xi * xj * ds;
            }
            double xdg = 0;
            for (int i = 0; i < k; i++) xdg += x[i] * dg[i];
            for (int i = 0; i < k; i++) mu[muOff + i] = gm + dg[i] - xdg;
            return nn * gm;
        }
    }

    /** (M,…)₁(C,Va)ₐ: the metals on one sublattice, carbon in the interstices. Species: the metals, then C. */
    public static final class Interstitial extends Phase {
        final int km;
        final double a, rt, gC;
        final double[] gs, gMC, lMCVa;
        final List<Pair> lsub;

        Interstitial(String name, String[] metals, double a, double t, double[] gs, List<Pair> lsub, double gC, double[] gMC, double[] lMCVa) {
            super(name, withC(metals), vecs(withC(metals)));
            this.kind = "metal";
            this.km = metals.length;
            this.a = a;
            this.rt = Thermo.R * t;
            this.gs = gs;
            this.lsub = lsub;
            this.gC = gC;
            this.gMC = gMC;
            this.lMCVa = lMCVa;
        }

        static String[] withC(String[] metals) {
            String[] s = java.util.Arrays.copyOf(metals, metals.length + 1);
            s[metals.length] = "C";
            return s;
        }

        @Override
        public double g(double[] n, int off, double[] mu, int muOff) {
            int k = km;
            double nn = 0;
            for (int i = 0; i < k; i++) nn += n[off + i];
            double nC = n[off + k];
            if (nn <= 1e-300) {
                for (int i = 0; i < k; i++) mu[muOff + i] = gs[i] + rt * Math.log(TINY);
                mu[muOff + k] = 1e6;
                return 0;
            }
            double[] y = new double[k];
            for (int i = 0; i < k; i++) y[i] = Math.min(1.0, Math.max(TINY, n[off + i] / nn));
            double yc = Math.min(Math.max(nC / (a * nn), TINY), 1 - 1e-12), yv = 1 - yc;
            double gref = 0, gid = 0, ylm = 0, yfill = 0;
            for (int i = 0; i < k; i++) {
                gref += y[i] * (gs[i] + yc * (gMC[i] + a * gC));
                gid += y[i] * Math.log(y[i]);
                ylm += y[i] * lMCVa[i];
                yfill += y[i] * (gMC[i] + a * gC);
            }
            gid = rt * (gid + a * (yc * Math.log(yc) + yv * Math.log(yv)));
            double gex = 0;
            double[] dgex = new double[k];
            for (Pair p : lsub) {
                double yi = y[p.i], yj = y[p.j], d = yi - yj, s = 0, ds = 0, dk = 1;
                for (int q = 0; q < p.l.length; q++) {
                    s += p.l[q] * dk;
                    if (q + 1 < p.l.length) ds += (q + 1) * p.l[q + 1] * dk;
                    dk *= d;
                }
                gex += yi * yj * s;
                dgex[p.i] += yj * s + yi * yj * ds;
                dgex[p.j] += yi * s - yi * yj * ds;
            }
            double gcv = yc * yv * ylm;
            double gf = gref + gid + gex + gcv;
            double[] dgfdy = new double[k];
            double ydg = 0;
            for (int i = 0; i < k; i++) {
                dgfdy[i] = gs[i] + yc * (gMC[i] + a * gC) + rt * (Math.log(y[i]) + 1) + dgex[i] + yc * yv * lMCVa[i];
                ydg += y[i] * dgfdy[i];
            }
            double dgfdyc = yfill + rt * a * (Math.log(yc) - Math.log(yv)) + (1 - 2 * yc) * ylm;
            for (int i = 0; i < k; i++) mu[muOff + i] = gf + dgfdy[i] - ydg - yc * dgfdyc;
            mu[muOff + k] = dgfdyc / a;
            return nn * gf;
        }
    }

    /** Regular solution with a full interaction matrix: the oxide liquid (Ban-ya) and the sulfide liquid. */
    public static class Regular extends Phase {
        final double[] g0;
        final double[][] w;
        final double rt;

        Regular(String name, String[] comps, double[] g0, double[][] w, double t, String kind) {
            super(name, comps, parsed(comps));
            this.g0 = g0;
            this.w = w;
            this.rt = Thermo.R * t;
            this.kind = kind;
        }

        @Override
        public double g(double[] n, int off, double[] mu, int muOff) {
            int k = species.length;
            double nn = 0;
            for (int i = 0; i < k; i++) nn += n[off + i];
            if (nn <= 1e-300) {
                for (int i = 0; i < k; i++) mu[muOff + i] = g0[i] + rt * Math.log(TINY);
                return 0;
            }
            double[] x = new double[k], wx = new double[k];
            for (int i = 0; i < k; i++) x[i] = Math.min(1.0, Math.max(TINY, n[off + i] / nn));
            double ex = 0, gm = 0;
            for (int i = 0; i < k; i++) {
                double s = 0;
                for (int j = 0; j < k; j++) s += w[i][j] * x[j];
                wx[i] = s;
                ex += x[i] * s;
            }
            ex *= 0.5;
            for (int i = 0; i < k; i++) {
                double lx = Math.log(x[i]);
                gm += x[i] * g0[i] + rt * x[i] * lx;
                mu[muOff + i] = g0[i] + rt * lx + wx[i] - ex;
            }
            return nn * (gm + ex);
        }
    }

    static Regular slag(List<String> comps, double t) {
        String[] c = comps.toArray(String[]::new);
        double[] g0 = new double[c.length];
        double[][] w = new double[c.length][c.length];
        for (int i = 0; i < c.length; i++) {
            g0[i] = Thermo.gSlagStd(c[i], t);
            for (int j = 0; j < c.length; j++) w[i][j] = i == j ? 0.0 : Thermo.alpha(c[i], c[j]);
        }
        return new Regular("oxide liquid", c, g0, w, t, "oxide liquid");
    }

    static Regular matte(List<String> comps, double t) {
        String[] c = comps.toArray(String[]::new);
        double[] g0 = new double[c.length];
        double[][] w = new double[c.length][c.length];
        for (int i = 0; i < c.length; i++) {
            g0[i] = Thermo.gMatteStd(c[i], t);
            for (int j = 0; j < c.length; j++) w[i][j] = i == j ? 0.0 : Thermo.MATTE_W;
        }
        return new Regular("sulfide liquid", c, g0, w, t, "sulfide liquid");
    }

    static List<Map<String, Double>> parsed(String[] comps) {
        List<Map<String, Double>> out = new ArrayList<>();
        for (String c : comps) out.add(Thermo.parse(c));
        return out;
    }

    static List<Map<String, Double>> vecs(String[] els) {
        List<Map<String, Double>> out = new ArrayList<>();
        for (String e : els) out.add(Map.of(e, 1.0));
        return out;
    }

    /** equilibrium.build_phases: every phase the elements present can form, in the reference's order. */
    public static List<Phase> build(List<String> elements, double t, java.util.Set<String> open, boolean gas) {
        java.util.Set<String> els = new java.util.HashSet<>(elements);
        List<String> metals = new ArrayList<>();
        for (String e : Thermo.METAL_ELEMENTS) if (els.contains(e)) metals.add(e);
        List<String> subs = new ArrayList<>(metals);
        subs.remove("C");
        List<Phase> phases = new ArrayList<>();
        if (!subs.isEmpty()) {
            List<String> liq = new ArrayList<>(subs);
            if (els.contains("C")) liq.add("C");
            String[] ls = liq.toArray(String[]::new);
            double[] g0 = new double[ls.length];
            for (int i = 0; i < ls.length; i++) g0[i] = Thermo.ug(ls[i], "LIQUID", t);
            List<Pair> lp = pairs(ls, "LIQUID", t);
            for (int c = 0; c < 2; c++) phases.add(new Subst("metal liquid " + (c + 1), ls, vecs(ls), g0, lp, t, "metal liquid"));
            for (String ph : new String[] {"FCC_A1", "BCC_A2"}) {
                int copies = ph.equals("FCC_A1") ? 2 : 1;
                List<String> ok = new ArrayList<>();
                for (String e : subs) if (Thermo.ug(e, ph, t) != null) ok.add(e);
                String[] os = ok.toArray(String[]::new);
                double[] gs = new double[os.length], gMC = new double[os.length], lMC = new double[os.length];
                Map<String, double[]> cs = Thermo.C_SOLID.get(ph);
                for (int i = 0; i < os.length; i++) {
                    gs[i] = Thermo.ug(os[i], ph, t);
                    double[] c = cs.get(os[i]);
                    gMC[i] = c != null ? c[0] + c[1] * t : Thermo.C_SOLID_OTHER[0];
                    lMC[i] = c != null ? c[2] + c[3] * t : 0.0;
                }
                List<Pair> lsub = pairs(os, ph, t);
                double gC = Thermo.unary("C", "GRAPHITE", t);
                String lower = ph.toLowerCase(java.util.Locale.ROOT);
                for (int c = 0; c < copies; c++) {
                    if (els.contains("C"))
                        phases.add(new Interstitial(lower + " " + (c + 1), os, Thermo.C_SOLID_A.get(ph), t, gs, lsub, gC, gMC, lMC));
                    else
                        phases.add(new Subst(lower + " " + (c + 1), os, vecs(os), gs, lsub, t, "metal"));
                }
            }
            List<String> okh = new ArrayList<>();
            for (String e : subs) if (!e.equals("P") && !e.equals("S") && Thermo.unary(e, "HCP_A3", t) != null) okh.add(e);
            String[] hs = okh.toArray(String[]::new);
            double[] gh = new double[hs.length];
            for (int i = 0; i < hs.length; i++) gh[i] = Thermo.unary(hs[i], "HCP_A3", t);
            phases.add(new Subst("hcp", hs, vecs(hs), gh, pairs(hs, "HCP_A3", t), t, "metal"));
            for (String e : subs) {
                String pp = Thermo.PURE_PHASE.get(e);
                if (pp != null) phases.add(new Stoich(e + " (" + pp.toLowerCase(java.util.Locale.ROOT) + ")", Map.of(e, 1.0), Thermo.unary(e, pp, t)));
            }
            for (var ce : Thermo.COMPOUND_ATOMS.entrySet()) {
                if (!els.containsAll(ce.getValue().keySet())) continue;
                double g = 0;
                for (var a : ce.getValue().entrySet()) g += a.getValue() * Thermo.unary(a.getKey(), Thermo.REF_PHASE.get(a.getKey()), t);
                double[] ab = Thermo.COMPOUND_AB.get(ce.getKey());
                phases.add(new Stoich(ce.getKey(), ce.getValue(), g + ab[0] + ab[1] * t));
            }
        }
        if (els.contains("O")) {
            List<String> comps = new ArrayList<>();
            for (String c : Thermo.SLAG) if (els.containsAll(Thermo.parse(c).keySet())) comps.add(c);
            if (!comps.isEmpty()) phases.add(slag(comps, t));
        }
        if (els.contains("S")) {
            List<String> comps = new ArrayList<>();
            for (String c : Thermo.MATTE) if (els.containsAll(Thermo.parse(c).keySet())) comps.add(c);
            if (!comps.isEmpty()) phases.add(matte(comps, t));
        }
        for (String s : Thermo.SOLIDS) {
            Map<String, Double> f = s.equals("GRAPHITE") ? Map.of("C", 1.0) : Thermo.parse(s);
            if (els.containsAll(f.keySet()) && !open.containsAll(f.keySet())) phases.add(new Stoich(s, f, Thermo.gSolid(s, t)));
        }
        if (gas) {
            List<Thermo.GasSpecies> sp = new ArrayList<>();
            for (Thermo.GasSpecies g : Thermo.gasSpecies(els, t)) if (!open.containsAll(g.vec().keySet())) sp.add(g);
            if (!sp.isEmpty()) {
                String[] names = new String[sp.size()];
                double[] g0 = new double[sp.size()];
                List<Map<String, Double>> v = new ArrayList<>();
                for (int i = 0; i < sp.size(); i++) {
                    names[i] = sp.get(i).name();
                    g0[i] = sp.get(i).g();
                    v.add(sp.get(i).vec());
                }
                phases.add(new Subst("gas", names, v, g0, List.of(), t, "gas"));
            }
        }
        return phases;
    }

    /** Whether any phase can hold the element. */
    public static boolean hasPhase(String e) {
        if (Thermo.METAL_ELEMENTS.contains(e) || e.equals("O")) return true;
        for (List<String> l : List.of(Thermo.SLAG, Thermo.MATTE, Thermo.SOLIDS))
            for (String c : l) if (!c.equals("GRAPHITE") && Thermo.parse(c).containsKey(e)) return true;
        return false;
    }
}
