package io.github.alexlacy.wrought.metal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Equilibrium solver: the lowest Gibbs energy split of a composition into phases at temperature T. A port of
 * tools/alloysim/solver.py (same model, same parametrisation), checked against it by the unit tests.
 *
 * <pre>
 *   G_phase(y, T) = sum_i y_i G_i(T) + RT sum_i y_i ln y_i + sum_{i&lt;j} y_i y_j sum_k L_k(T) (y_i - y_j)^k
 * </pre>
 * Phases: liquid, fcc, bcc, hcp (two copies of each solid but hcp, so miscibility gaps can split), pure "dross"
 * solids for elements whose stable form is none of those (silicon, arsenic), and stoichiometric compounds (Cu3As).
 * Each element's amount is shared between phases through softmax weights, so the search is unconstrained and mass
 * balance holds by construction; compound amounts go through a sigmoid. Minimised by L-BFGS from several starts.
 */
public final class PhaseSolver {
    private final AlloyData d = AlloyData.INSTANCE;
    private final String[] el;
    private final int n;
    private final String[] instPhase;
    private final String[] pureEl;
    private final int[] pureIdx;
    private final List<AlloyData.Compound> comp = new ArrayList<>();
    private final double[][] cnu;

    // per-temperature setup
    private double T = -1;
    private double[][] G0;
    private boolean[][] allowed;
    private double[][][][] L;
    private double[] gPure, cG;
    /** Carbon's index, or -1; per phase instance its interstitial data (null: none), fill energies and interactions per metal. */
    private final int cIdx;
    private AlloyData.Interstitial[] inter;
    private double[][] cFill, cL;
    /** Energy per mole of carbon beyond what the interstitial sites can hold. */
    private static final double OVERFILL = 1e5, Y_MAX = 0.999;

    /** One phase of the result: its name, mole fraction of all atoms, and its own composition (mole fractions). */
    public record Phase(String name, double frac, Map<String, Double> comp) {}

    /** Elements this solver works on (solver elements only, in the given order). */
    public PhaseSolver(List<String> elements) {
        this.el = elements.stream().filter(d.solverElements::contains).toArray(String[]::new);
        this.n = el.length;
        List<String> inst = new ArrayList<>();
        for (String ph : d.solutionPhases) for (int c = 0; c < d.phaseCopies.get(ph); c++) inst.add(ph);
        instPhase = inst.toArray(String[]::new);
        List<String> pe = new ArrayList<>();
        for (String e : el) if (d.purePhase.containsKey(e)) pe.add(e);
        pureEl = pe.toArray(String[]::new);
        pureIdx = new int[pureEl.length];
        for (int q = 0; q < pureEl.length; q++) pureIdx[q] = indexOf(pureEl[q]);
        for (var c : d.compounds.values()) if (List.of(el).containsAll(c.atoms().keySet())) comp.add(c);
        cIdx = indexOf("C");
        cnu = new double[comp.size()][n];
        for (int c = 0; c < comp.size(); c++)
            for (int i = 0; i < n; i++) cnu[c][i] = comp.get(c).atoms().getOrDefault(el[i], 0.0);
    }

    public List<String> elements() {
        return List.of(el);
    }

    private int indexOf(String e) {
        for (int i = 0; i < n; i++) if (el[i].equals(e)) return i;
        return -1;
    }

    private void setup(double t) {
        if (t == T) return;
        T = t;
        int I = instPhase.length;
        G0 = new double[I][n];
        allowed = new boolean[I][n];
        L = new double[I][n][n][4];
        for (int p = 0; p < I; p++) {
            for (int i = 0; i < n; i++) {
                double g = d.unary(el[i], instPhase[p], t);
                allowed[p][i] = !Double.isNaN(g);
                G0[p][i] = allowed[p][i] ? g : 1e6;
            }
            for (int i = 0; i < n; i++)
                for (int j = i + 1; j < n; j++) {
                    double sign = el[i].compareTo(el[j]) < 0 ? 1 : -1;
                    double[][] ls = d.pair(el[i], el[j], instPhase[p]);
                    for (int k = 0; k < Math.min(4, ls.length); k++) L[p][i][j][k] = (ls[k][0] + ls[k][1] * t) * Math.pow(sign, k);
                }
        }
        inter = new AlloyData.Interstitial[I];
        cFill = new double[I][n];
        cL = new double[I][n];
        if (cIdx >= 0) for (int p = 0; p < I; p++) {
            inter[p] = d.interstitial(instPhase[p]);
            if (inter[p] == null) continue;
            allowed[p][cIdx] = true;
            G0[p][cIdx] = 0;
            for (int i = 0; i < n; i++) {
                if (i == cIdx) continue;
                cFill[p][i] = inter[p].fill(el[i], t);
                cL[p][i] = inter[p].interaction(el[i], t);
            }
            // carbon's interactions are the interstitial ones; no substitutional pairs with it
            for (int i = 0; i < n; i++) {
                L[p][Math.min(i, cIdx)][Math.max(i, cIdx)] = new double[4];
            }
        }
        gPure = new double[pureEl.length];
        for (int q = 0; q < pureEl.length; q++) gPure[q] = d.unary(pureEl[q], d.purePhase.get(pureEl[q]), t);
        cG = new double[comp.size()];
        for (int c = 0; c < comp.size(); c++) {
            double g = comp.get(c).a() + comp.get(c).b() * t;
            for (int i = 0; i < n; i++) if (cnu[c][i] > 0) g += cnu[c][i] * d.unary(el[i], d.refPhase.get(el[i]), t);
            cG[c] = g;
        }
    }

    /**
     * A solid holding carbon on interstitial sites: (metals)1(C,Va)a. Per formula unit (one metal atom), with metal
     * site fractions y and carbon site fraction yc:
     * <pre>
     *   G = G_metals(y) + yc Σ y_i F_i + RT a (yc ln yc + (1−yc) ln(1−yc)) + yc (1−yc) Σ y_i L_i
     * </pre>
     * Carbon beyond the sites costs {@link #OVERFILL} per mole, which keeps the search away from it.
     */
    private double interstitialG(int p, double[] nv, double[] mu) {
        double a = inter[p].sites(), RT = d.R * T;
        double NM = 0;
        for (int i = 0; i < n; i++) if (i != cIdx) NM += nv[i];
        double nC = nv[cIdx];
        if (NM < 1e-14) {
            for (int i = 0; i < n; i++) mu[i] = G0[p][i] + RT * Math.log(1e-12);
            mu[cIdx] = OVERFILL;
            return nC * OVERFILL;
        }
        double[] y = new double[n], dg = new double[n];
        double gm = 0;
        for (int i = 0; i < n; i++) {
            if (i == cIdx) continue;
            y[i] = Math.min(Math.max(nv[i] / NM, 1e-15), 1.0);
            gm += y[i] * G0[p][i] + RT * y[i] * Math.log(y[i]);
            dg[i] = G0[p][i] + RT * (Math.log(y[i]) + 1);
        }
        double[][][] Lp = L[p];
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                if (i == cIdx || j == cIdx) continue;
                double[] l = Lp[i][j];
                if (l[0] == 0 && l[1] == 0 && l[2] == 0 && l[3] == 0) continue;
                double dd = y[i] - y[j];
                double s = l[0] + l[1] * dd + l[2] * dd * dd + l[3] * dd * dd * dd;
                double ds = l[1] + 2 * l[2] * dd + 3 * l[3] * dd * dd;
                gm += y[i] * y[j] * s;
                dg[i] += y[j] * s + y[i] * y[j] * ds;
                dg[j] += y[i] * s - y[i] * y[j] * ds;
            }
        double ycRaw = nC / (a * NM), yc = Math.min(Math.max(ycRaw, 1e-15), Y_MAX);
        double sF = 0, sL = 0;
        for (int i = 0; i < n; i++) {
            if (i == cIdx) continue;
            sF += y[i] * cFill[p][i];
            sL += y[i] * cL[p][i];
            dg[i] += yc * cFill[p][i] + yc * (1 - yc) * cL[p][i];
        }
        gm += yc * sF + RT * a * (yc * Math.log(yc) + (1 - yc) * Math.log(1 - yc)) + yc * (1 - yc) * sL;
        double dgc = ycRaw > Y_MAX ? 0 : sF + RT * a * Math.log(yc / (1 - yc)) + (1 - 2 * yc) * sL;
        double ydg = 0;
        for (int i = 0; i < n; i++) if (i != cIdx) ydg += y[i] * dg[i];
        for (int i = 0; i < n; i++) if (i != cIdx) mu[i] = gm + dg[i] - ydg - (ycRaw > Y_MAX ? 0 : yc * dgc);
        mu[cIdx] = dgc / a;
        double G = NM * gm;
        if (ycRaw > Y_MAX) {
            double over = nC - Y_MAX * a * NM;
            G += OVERFILL * over;
            mu[cIdx] += OVERFILL;
            for (int i = 0; i < n; i++) if (i != cIdx) mu[i] -= OVERFILL * Y_MAX * a;
        }
        return G;
    }

    /** Total G of phase instance p holding moles nv; writes chemical potentials into mu. */
    private double phaseG(int p, double[] nv, double[] mu) {
        if (cIdx >= 0 && inter[p] != null) return interstitialG(p, nv, mu);
        double N = 0;
        for (double v : nv) N += v;
        double RT = d.R * T;
        if (N < 1e-14) {
            for (int i = 0; i < n; i++) mu[i] = G0[p][i] + RT * Math.log(1e-12);
            return 0;
        }
        double[] y = new double[n], dg = new double[n];
        double gm = 0;
        for (int i = 0; i < n; i++) {
            y[i] = Math.min(Math.max(nv[i] / N, 1e-15), 1.0);
            gm += y[i] * G0[p][i] + RT * y[i] * Math.log(y[i]);
            dg[i] = G0[p][i] + RT * (Math.log(y[i]) + 1);
        }
        double[][][] Lp = L[p];
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                double[] l = Lp[i][j];
                if (l[0] == 0 && l[1] == 0 && l[2] == 0 && l[3] == 0) continue;
                double dd = y[i] - y[j];
                double s = l[0] + l[1] * dd + l[2] * dd * dd + l[3] * dd * dd * dd;
                double ds = l[1] + 2 * l[2] * dd + 3 * l[3] * dd * dd;
                gm += y[i] * y[j] * s;
                dg[i] += y[j] * s + y[i] * y[j] * ds;
                dg[j] += y[i] * s - y[i] * y[j] * ds;
            }
        double ydg = 0;
        for (int i = 0; i < n; i++) ydg += y[i] * dg[i];
        for (int i = 0; i < n; i++) mu[i] = gm + dg[i] - ydg;
        return N * gm;
    }

    /** Equilibrium at T (kelvin) for mole fractions x (solver elements; others ignored). */
    public List<Phase> solve(Map<String, Double> x, double t) {
        return solve(x, t, 12, 0);
    }

    public List<Phase> solve(Map<String, Double> x, double t, int starts, long seed) {
        setup(t);
        final int I = instPhase.length, P = I + pureEl.length, C = comp.size(), nw = P * n;
        double[] xv = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) sum += xv[i] = Math.max(0, x.getOrDefault(el[i], 0.0));
        for (int i = 0; i < n; i++) xv[i] /= sum;
        boolean[][] mask = new boolean[P][n];
        for (int p = 0; p < I; p++) mask[p] = allowed[p].clone();
        for (int q = 0; q < pureEl.length; q++) mask[I + q][pureIdx[q]] = true;
        double[] cap = new double[C];
        for (int c = 0; c < C; c++) {
            double m = Double.POSITIVE_INFINITY;
            for (int i = 0; i < n; i++) if (cnu[c][i] > 0) m = Math.min(m, xv[i] / cnu[c][i]);
            cap[c] = m / Math.max(C, 1);
        }

        Lbfgs.Function f = (wz, grad) -> {
            double[] m = new double[C], dm = new double[C];
            for (int c = 0; c < C; c++) {
                double sig = 1 / (1 + Math.exp(-wz[nw + c]));
                m[c] = sig * cap[c];
                dm[c] = sig * (1 - sig) * cap[c];
            }
            double[] xr = xv.clone();
            if (C > 0) for (int i = 0; i < n; i++) {
                double used = 0;
                for (int c = 0; c < C; c++) used += m[c] * cnu[c][i];
                xr[i] = Math.max(xv[i] - used, 0);
            }
            double[][] S = unpack(wz, mask, P);
            double Gt = 0;
            double[][] MU = new double[P][n];
            double[] nv = new double[n];
            for (int p = 0; p < I; p++) {
                for (int i = 0; i < n; i++) nv[i] = S[p][i] * xr[i];
                Gt += phaseG(p, nv, MU[p]);
            }
            for (int q = 0; q < pureEl.length; q++) {
                int p = I + q, i = pureIdx[q];
                Gt += S[p][i] * xr[i] * gPure[q];
                MU[p][i] = gPure[q];
            }
            double[] avg = new double[n];
            for (int p = 0; p < P; p++) for (int i = 0; i < n; i++) avg[i] += S[p][i] * MU[p][i];
            for (int p = 0; p < P; p++)
                for (int i = 0; i < n; i++) grad[p * n + i] = mask[p][i] ? xr[i] * S[p][i] * (MU[p][i] - avg[i]) : 0;
            for (int c = 0; c < C; c++) {
                Gt += m[c] * cG[c];
                double na = 0;
                for (int i = 0; i < n; i++) na += cnu[c][i] * avg[i];
                grad[nw + c] = (cG[c] - na) * dm[c];
            }
            return Gt;
        };

        List<double[]> inits = new ArrayList<>();
        inits.add(new double[nw]);
        for (int p = 0; p < P; p++) {
            double[] w = new double[nw];
            for (int i = 0; i < n; i++) w[p * n + i] = 6;
            inits.add(w);
        }
        SplittableRandom rng = new SplittableRandom(seed);
        while (inits.size() < starts + P + 1) {
            double[] w = new double[nw];
            for (int i = 0; i < nw; i++) w[i] = gaussian(rng) * 4;
            inits.add(w);
        }
        List<double[]> full = new ArrayList<>();
        for (double[] w0 : inits) {
            if (C == 0) full.add(w0);
            else for (double zc : new double[]{-6, 2}) {
                double[] wz = Arrays.copyOf(w0, nw + C);
                Arrays.fill(wz, nw, nw + C, zc);
                full.add(wz);
            }
        }
        double[] best = null;
        double bestF = Double.POSITIVE_INFINITY;
        for (double[] x0 : full) {
            Lbfgs.Result r = Lbfgs.minimize(f, x0, 3000, 1e-9);
            if (best == null || r.f() < bestF - 1e-6) {
                best = r.x();
                bestF = r.f();
            }
        }

        // Polish: a share pushed to ~1e-27 by a saturated softmax has a vanishing gradient and can't come back, so
        // squash every logit to within 12 of its element's largest and minimise again (keeping it only if better).
        for (int pass = 0; pass < 2; pass++) {
            double[] w = best.clone();
            for (int i = 0; i < n; i++) {
                double mx = Double.NEGATIVE_INFINITY;
                for (int p = 0; p < P; p++) if (mask[p][i]) mx = Math.max(mx, w[p * n + i]);
                for (int p = 0; p < P; p++) if (mask[p][i]) w[p * n + i] = Math.max(w[p * n + i], mx - 12);
            }
            for (int c = 0; c < C; c++) w[nw + c] = Math.max(-12, Math.min(12, w[nw + c]));
            Lbfgs.Result r = Lbfgs.minimize(f, w, 3000, 1e-9);
            if (r.f() < bestF - 1e-6) {
                best = r.x();
                bestF = r.f();
            } else break;
        }

        // read the result
        double[] m = new double[C];
        for (int c = 0; c < C; c++) m[c] = cap[c] / (1 + Math.exp(-best[nw + c]));
        double[] xr = xv.clone();
        if (C > 0) for (int i = 0; i < n; i++) {
            double used = 0;
            for (int c = 0; c < C; c++) used += m[c] * cnu[c][i];
            xr[i] = Math.max(xv[i] - used, 0);
        }
        double[][] S = unpack(best, mask, P);
        List<Phase> res = new ArrayList<>();
        for (int p = 0; p < P; p++) {
            double N = 0;
            for (int i = 0; i < n; i++) N += S[p][i] * xr[i];
            if (N > 1e-5) {
                Map<String, Double> c = new LinkedHashMap<>();
                for (int i = 0; i < n; i++) c.put(el[i], S[p][i] * xr[i] / N);
                res.add(new Phase(p < I ? instPhase[p] : d.purePhase.get(pureEl[p - I]), N, c));
            }
        }
        for (int c = 0; c < C; c++) {
            double tot = 0;
            for (double v : cnu[c]) tot += v;
            double N = m[c] * tot;
            if (N > 1e-5) {
                Map<String, Double> cc = new LinkedHashMap<>();
                for (int i = 0; i < n; i++) cc.put(el[i], cnu[c][i] / tot);
                res.add(new Phase(comp.get(c).name(), N, cc));
            }
        }
        return merge(res);
    }

    private double[][] unpack(double[] w, boolean[][] mask, int P) {
        double[][] S = new double[P][n];
        for (int i = 0; i < n; i++) {
            double mx = Double.NEGATIVE_INFINITY;
            for (int p = 0; p < P; p++) if (mask[p][i]) mx = Math.max(mx, w[p * n + i]);
            double s = 0;
            for (int p = 0; p < P; p++) if (mask[p][i]) s += S[p][i] = Math.exp(w[p * n + i] - mx);
            for (int p = 0; p < P; p++) S[p][i] /= s;
        }
        return S;
    }

    /** Merge copies of the same phase that converged to the same composition. */
    static List<Phase> merge(List<Phase> res) {
        List<Phase> sorted = new ArrayList<>(res);
        sorted.sort((a, b) -> Double.compare(b.frac(), a.frac()));
        List<Phase> out = new ArrayList<>();
        outer:
        for (Phase r : sorted) {
            for (int k = 0; k < out.size(); k++) {
                Phase o = out.get(k);
                if (!o.name().equals(r.name())) continue;
                double diff = 0;
                for (var e : r.comp().entrySet()) diff = Math.max(diff, Math.abs(o.comp().get(e.getKey()) - e.getValue()));
                if (diff < 0.02) {
                    double tot = o.frac() + r.frac();
                    Map<String, Double> c = new LinkedHashMap<>();
                    for (var e : r.comp().entrySet()) c.put(e.getKey(), (o.comp().get(e.getKey()) * o.frac() + e.getValue() * r.frac()) / tot);
                    out.set(k, new Phase(o.name(), tot, c));
                    continue outer;
                }
            }
            out.add(r);
        }
        return out;
    }

    private static double gaussian(SplittableRandom r) {
        double u = Math.max(r.nextDouble(), 1e-300), v = r.nextDouble();
        return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v);
    }

    /** Liquid share (mole fraction) at T kelvin. */
    public double liquidFraction(Map<String, Double> x, double t) {
        double f = 0;
        for (Phase p : solve(x, t, 4, 0)) if (p.name().equals("LIQUID")) f += p.frac();
        return f;
    }

    /** Solidus and liquidus in Celsius (NaN when not reached below 2300 K), by bisection as in the prototype. */
    public double[] meltingRange(Map<String, Double> x) {
        return new double[]{find(x, 0.01), find(x, 0.99)};
    }

    private double find(Map<String, Double> x, double liquid) {
        double lo = 600, hi = 2300;
        if (liquidFraction(x, hi) <= liquid) return Double.NaN;
        while (hi - lo > 4) {
            double m = (lo + hi) / 2;
            if (liquidFraction(x, m) > liquid) hi = m;
            else lo = m;
        }
        return (lo + hi) / 2 - 273.15;
    }
}
