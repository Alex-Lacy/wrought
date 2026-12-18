package wrought.hearth;

import wrought.hearth.Phases.Phase;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The hearth's Gibbs minimiser, a port of {@code equilibrium.solve}: the lowest-G split of the elements into phases at
 * T, with oxygen and carbon optionally open to the furnace gas. The reference minimises with SciPy's SLSQP; here each
 * run is a primal barrier Newton method (block-diagonal Hessian from the phases' own potentials, the balance kept
 * through a Schur complement). Starts, merge moves and the phase-stability test follow the reference step by step.
 */
public final class Equilibrium {
    private Equilibrium() {}

    static final double MERGE_GAIN = solverConst("MERGE_GAIN"), STAB_TOL = solverConst("STAB_TOL"), STAB_SEED = solverConst("STAB_SEED");
    static final int STAB_ROUNDS = (int) solverConst("STAB_ROUNDS");
    /** The power of the activity in each gas-reference element's vapour pressure. */
    static final Map<String, Double> GAS_N = Thermo.numbers(Thermo.D.getAsJsonObject("gas_n"));

    static double solverConst(String k) {
        return Thermo.CONSTANTS.getAsJsonObject("solver").get(k).getAsDouble();
    }

    /** A phase in the answer: its base name ("metal liquid"), kind, species and element moles, mass in grams. */
    public record PhaseOut(String name, String base, String kind, Map<String, Double> species, Map<String, Double> elements, double massG) {
        public Map<String, Double> wt() {
            Map<String, Double> out = new LinkedHashMap<>();
            elements.forEach((e, v) -> out.put(e, v * Thermo.am(e) / massG * 100));
            return out;
        }
    }

    public static final class Result {
        public double t, g;
        public List<PhaseOut> phases = new ArrayList<>();
        public Map<String, Double> lam = new HashMap<>();
        public List<String> elements = new ArrayList<>();
        public Map<String, Double> unmodelled = new LinkedHashMap<>();
        public boolean stable;
        public double tpd, muO;
        /** The species vector, to pass back as a warm start for the same elements. */
        public double[] x = new double[0];
    }

    /** Thrown when no start converges to a point on the balance. */
    public static final class NoSolution extends RuntimeException {
        NoSolution(String m) {
            super(m);
        }
    }

    public static Result solve(Map<String, Double> moles, double t) {
        return solve(moles, t, null, null, true, 2, null);
    }

    /** Solves run and their total time (ns), across all threads: for the timing report. */
    public static final java.util.concurrent.atomic.AtomicLong SOLVES = new java.util.concurrent.atomic.AtomicLong(), SOLVE_NS = new java.util.concurrent.atomic.AtomicLong();

    public static Result solve(Map<String, Double> moles, double t, Double co2co, Double muC, boolean gas, int starts, double[] warm) {
        long t0 = System.nanoTime();
        try {
            return solveTimed(moles, t, co2co, muC, gas, starts, warm);
        } finally {
            SOLVES.incrementAndGet();
            SOLVE_NS.addAndGet(System.nanoTime() - t0);
        }
    }

    static Result solveTimed(Map<String, Double> moles, double t, Double co2co, Double muC, boolean gas, int starts, double[] warm) {
        Map<String, Double> opened = new LinkedHashMap<>();
        if (co2co != null) opened.put("O", Thermo.muO(t, co2co));
        if (muC != null) opened.put("C", muC);
        List<String> els = new ArrayList<>();
        for (var e : moles.entrySet()) if (e.getValue() > 0 || opened.containsKey(e.getKey())) els.add(e.getKey());
        for (String e : opened.keySet()) if (!els.contains(e) && moles.containsKey(e)) els.add(e);
        els = new ArrayList<>(new java.util.TreeSet<>(els));
        Map<String, Double> unmodelled = new LinkedHashMap<>();
        for (String e : els) if (!Phases.hasPhase(e)) unmodelled.put(e, moles.get(e));
        els.removeAll(unmodelled.keySet());
        for (String e : opened.keySet()) if (!els.contains(e)) els.add(e);
        boolean anyClosed = false;
        for (String e : els) anyClosed |= !opened.containsKey(e);
        if (!anyClosed) {
            Result r = new Result();
            r.t = t;
            r.unmodelled = unmodelled;
            r.stable = true;
            r.muO = co2co != null ? Thermo.muO(t, co2co) : 0.0;
            return r;
        }
        Problem pr = new Problem(Phases.build(els, t, opened.keySet(), gas), els, opened, moles, t);
        return pr.solve(starts, warm, unmodelled, co2co);
    }

    /** One solve's set-up: the species matrix, balance, bounds and objective. */
    static final class Problem {
        final List<Phase> phases;
        final int[] off;
        final int nsp;
        final List<String> els;
        final Map<String, Double> opened;
        final double t, rt, scale;
        final double[][] a;      // elements × species
        final double[][] ac;     // closed elements × species
        final double[] b;
        double[][] ak;           // independent closed rows, over the live species
        double[] bk;
        final boolean[] dead;    // species the balance pins at zero, held out of the barrier
        double[] lastN;
        double[] lastW;
        int[] keepRows;          // closed-row index of each independent row
        double[] rowScale;       // what each independent row was divided by          // the last iterate of the last run, to find pinned species after a failure
        final double[] muOpen;   // Σ open potential × atoms, per species
        final double[] ub;
        final double feasTol;
        final double bsum, bmax;

        Problem(List<Phase> phases, List<String> els, Map<String, Double> opened, Map<String, Double> moles, double t) {
            this.phases = phases;
            this.els = els;
            this.opened = opened;
            this.t = t;
            this.rt = Thermo.R * t;
            off = new int[phases.size() + 1];
            for (int i = 0; i < phases.size(); i++) off[i + 1] = off[i] + phases.get(i).size();
            nsp = off[phases.size()];
            a = new double[els.size()][nsp];
            for (int p = 0; p < phases.size(); p++) {
                Phase ph = phases.get(p);
                for (int s = 0; s < ph.size(); s++)
                    for (var e : ph.elems.get(s).entrySet()) {
                        int i = els.indexOf(e.getKey());
                        if (i >= 0) a[i][off[p] + s] = e.getValue();
                    }
            }
            List<Integer> closed = new ArrayList<>();
            for (int i = 0; i < els.size(); i++) if (!opened.containsKey(els.get(i))) closed.add(i);
            ac = new double[closed.size()][];
            b = new double[closed.size()];
            for (int c = 0; c < closed.size(); c++) {
                ac[c] = a[closed.get(c)];
                b[c] = moles.getOrDefault(els.get(closed.get(c)), 0.0);
            }
            muOpen = new double[nsp];
            for (var e : opened.entrySet()) {
                int i = els.indexOf(e.getKey());
                for (int s = 0; s < nsp; s++) muOpen[s] += e.getValue() * a[i][s];
            }
            double bs = 0, bm = 0;
            for (double v : b) {
                bs += v;
                bm = Math.max(bm, v);
            }
            bsum = bs;
            bmax = bm;
            scale = 1.0 / (rt * Math.max(bs, 1e-9));
            ub = new double[nsp];
            for (int s = 0; s < nsp; s++) {
                double u = Double.POSITIVE_INFINITY;
                for (int c = 0; c < ac.length; c++) if (ac[c][s] > 0) u = Math.min(u, b[c] / ac[c][s]);
                ub[s] = Double.isFinite(u) ? u : bs * 10 + 1;
            }
            dead = new boolean[nsp];
            rebuildRows();
            feasTol = 1e-6 * Math.max(bm, 1);
        }

        /**
         * The independent balance rows over the live species, each divided by its own total so a trace element
         * (a micromole of carbon beside moles of copper) is held to the same relative accuracy as the bulk. The
         * barrier needs a strictly positive point on the balance, so the balance is widened by a trace of every live
         * species: EPS_B × its bound. A species the balance pins at exactly zero (O₂ over pure Al₂O₃) then sits at the
         * trace and makes the Newton system near-singular; solve() marks such species dead after a failed run.
         */
        void rebuildRows() {
            double[][] live = new double[ac.length][];
            for (int c = 0; c < ac.length; c++) {
                live[c] = ac[c].clone();
                for (int s = 0; s < nsp; s++) if (dead[s]) live[c][s] = 0;
            }
            int[] keep = LinAlg.independentRows(live);
            keepRows = keep;
            rowScale = new double[keep.length];
            ak = new double[keep.length][];
            bk = new double[keep.length];
            for (int i = 0; i < keep.length; i++) {
                double[] row = live[keep[i]];
                double w = b[keep[i]];
                for (int s = 0; s < nsp; s++) w += row[s] * EPS_B * ub[s];
                ak[i] = new double[nsp];
                for (int s = 0; s < nsp; s++) ak[i][s] = row[s] / w;
                bk[i] = 1.0;
                rowScale[i] = w;
            }
        }

        /** Scaled G and its gradient. */
        double f(double[] n, double[] grad) {
            double gt = 0;
            double[] mu = grad != null ? grad : new double[nsp];
            for (int p = 0; p < phases.size(); p++) gt += phases.get(p).g(n, off[p], mu, off[p]);
            for (int s = 0; s < nsp; s++) {
                gt -= muOpen[s] * n[s];
                if (grad != null) grad[s] = (grad[s] - muOpen[s]) * scale;
            }
            return gt * scale;
        }

        double viol(double[] n) {
            double v = 0;
            for (int c = 0; c < ac.length; c++) {
                double s = 0;
                for (int j = 0; j < nsp; j++) s += ac[c][j] * n[j];
                v = Math.max(v, Math.abs(s - b[c]));
            }
            return v;
        }

        /** A converged run: amounts, scaled G, and the balance multipliers of its last Newton step (null if none). */
        record Run(double[] x, double fun, double[] w) {}

        static final double MU0 = 1e-4, MU_END = 1e-13, EPS_B = 1e-9, DEC_FLOOR = 1e-9, PINNED = 1e-6, PINNED_OF_BOUND = 1e-3, FEAS_REL = 1e-10, STALL_FEAS = 1e-8;
        /**
         * Extra curvature H_REG/n in the Newton model only (the objective is unchanged). G is linear in a phase's
         * total amount, so without it the step along that direction is held only by the barrier, μ/n², and at small
         * μ the step's balance error drowns in rounding. This bounds it; it only shortens such steps.
         */
        static final double H_REG = 1e-6;

        /** Tests set this to see why runs fail. */
        static boolean trace;

        static Run fail(String why) {
            if (trace) System.out.println("run failed: " + why);
            return null;
        }

        /** One barrier-Newton minimisation from x0; null if it does not converge onto the balance. */
        Run run(double[] x0) {
            int m = ak.length;
            double[] n = new double[nsp];
            double floor = 1e-14 * Math.max(bmax, 1);
            for (int s = 0; s < nsp; s++) n[s] = dead[s] ? 0 : Math.max(Double.isFinite(x0[s]) ? x0[s] : 0, floor);
            lastN = n;
            double[] grad = new double[nsp], g = new double[nsp], dn = new double[nsp], hinvG = new double[nsp], trial = new double[nsp];
            double[][] hinv = new double[phases.size()][];
            double mu = MU0;
            int total = 0;
            while (true) {
                boolean levelDone = false;
                double[] hist = new double[5];
                for (int it = 0; it < 60 && total < 600; it++, total++) {
                    double fv = f(n, grad);
                    if (!Double.isFinite(fv)) return fail("f not finite");
                    for (int s = 0; s < nsp; s++) g[s] = dead[s] ? 0 : grad[s] - mu / n[s];
                    // block Hessians, from finite differences of each phase's potentials, plus the barrier; made positive definite
                    for (int p = 0; p < phases.size(); p++) hinv[p] = blockInverse(p, n, mu);
                    double[] r = new double[m];
                    for (int c = 0; c < m; c++) {
                        double s = bk[c];
                        for (int j = 0; j < nsp; j++) s -= ak[c][j] * n[j];
                        r[c] = s;
                    }
                    mulHinv(hinv, g, hinvG);
                    double[][] sm = new double[m][m];
                    double[] rhs = new double[m];
                    double[] tmp = new double[nsp], hcol = new double[nsp];
                    for (int c = 0; c < m; c++) {
                        System.arraycopy(ak[c], 0, tmp, 0, nsp);
                        mulHinv(hinv, tmp, hcol);
                        for (int d = 0; d < m; d++) {
                            double s = 0;
                            for (int j = 0; j < nsp; j++) s += ak[d][j] * hcol[j];
                            sm[d][c] = s;
                        }
                        double s = 0;
                        for (int j = 0; j < nsp; j++) s += ak[c][j] * hinvG[j];
                        rhs[c] = -s;
                    }
                    // the optimality step (on the balance), then the step back onto the balance computed from what is
                    // left over, so a tiny residual is not lost in the rounding of the large multipliers
                    double[][] chol = sm;
                    double[] w = rhs.clone();
                    if (m > 0 && !LinAlg.cholSolve(chol, w)) {
                        double tr = 0;
                        for (int c = 0; c < m; c++) tr += sm[c][c];
                        for (int c = 0; c < m; c++) sm[c][c] += 1e-12 * tr + 1e-300;
                        w = rhs.clone();
                        if (!LinAlg.cholSolve(sm, w)) return fail("schur not PD");
                    }
                    lastW = w.clone();
                    for (int j = 0; j < nsp; j++) {
                        double s = g[j];
                        for (int c = 0; c < m; c++) s += ak[c][j] * w[c];
                        tmp[j] = s;
                    }
                    mulHinv(hinv, tmp, dn);
                    for (int j = 0; j < nsp; j++) dn[j] = -dn[j];
                    double[] dfeas = new double[nsp], feasDir = new double[nsp];
                    for (int pass = 0; pass < 2; pass++) {
                        double[] v = new double[m];
                        for (int c = 0; c < m; c++) {
                            double s = r[c];
                            for (int j = 0; j < nsp; j++) s -= ak[c][j] * (dn[j] + dfeas[j]);
                            v[c] = s;
                        }
                        if (m > 0) LinAlg.cholSolve(sm, v);
                        for (int j = 0; j < nsp; j++) {
                            double q = 0;
                            for (int c = 0; c < m; c++) q += ak[c][j] * v[c];
                            feasDir[j] = q;
                        }
                        double[] add = new double[nsp];
                        mulHinv(hinv, feasDir, add);
                        for (int j = 0; j < nsp; j++) dfeas[j] += add[j];
                    }
                    double dec = 0, rnorm = 0, wmax = 0;
                    for (int j = 0; j < nsp; j++) {
                        dec -= dn[j] * tmp[j];
                        dn[j] += dfeas[j];
                    }
                    for (int c = 0; c < m; c++) {
                        rnorm += Math.abs(r[c]);
                        wmax = Math.max(wmax, Math.abs(w[c]));
                    }
                    boolean feasible = rnorm <= FEAS_REL;
                    if (feasible && dec < Math.max(1e-3 * mu, DEC_FLOOR)) {
                        levelDone = true;
                        break;
                    }
                    // stalled in rounding noise (G flat to 1e-10 over five steps, still on the balance): done
                    hist[it % 5] = fv;
                    if (it >= 5 && rnorm <= STALL_FEAS && Math.abs(fv - hist[(it + 1) % 5]) <= 1e-10 * (1 + Math.abs(fv))) {
                        levelDone = true;
                        break;
                    }
                    // fraction to the boundary, then backtracking on the barrier merit
                    double alpha = 1.0;
                    for (int j = 0; j < nsp; j++) if (dn[j] < 0) alpha = Math.min(alpha, 0.99 * n[j] / -dn[j]);
                    double nu = 2 * wmax + 1;
                    double merit = fv + nu * rnorm, dd = 0;
                    for (int j = 0; j < nsp; j++) {
                        if (dead[j]) continue;
                        merit -= mu * Math.log(n[j]);
                        dd += g[j] * dn[j];
                    }
                    dd -= nu * rnorm;
                    boolean ok = false;
                    for (int ls = 0; ls < 40; ls++) {
                        for (int j = 0; j < nsp; j++) trial[j] = n[j] + alpha * dn[j];
                        double ft = f(trial, null);
                        if (Double.isFinite(ft)) {
                            double mt = ft + nu * (1 - alpha) * rnorm;
                            boolean pos = true;
                            for (int j = 0; j < nsp && pos; j++) {
                                if (dead[j]) continue;
                                if (trial[j] <= 0) pos = false;
                                else mt -= mu * Math.log(trial[j]);
                            }
                            if (pos && mt <= merit + 1e-4 * alpha * Math.min(dd, 0) + 1e-15 * Math.abs(merit)) {
                                ok = true;
                                break;
                            }
                        }
                        alpha *= 0.5;
                    }
                    if (!ok) {
                        // no progress possible at this barrier level: accept it as converged if feasible
                        if (feasible) {
                            levelDone = true;
                            break;
                        }
                        return fail("line search failed at mu " + mu + " rnorm " + rnorm + " dec " + dec + " dd " + dd);
                    }
                    System.arraycopy(trial, 0, n, 0, nsp);
                }
                if (!levelDone) return fail("level not done mu " + mu + " total " + total);
                if (mu <= MU_END) break;
                mu = Math.max(mu * 0.1, MU_END);
            }
            if (viol(n) > feasTol) return fail("viol " + viol(n));
            return new Run(n, f(n, null), lastW);
        }

        /** The inverse of a phase's Hessian block (plus barrier), with negative curvature flipped, as a dense matrix. */
        double[] blockInverse(int p, double[] n, double mu) {
            Phase ph = phases.get(p);
            int k = ph.size(), o = off[p];
            double[][] h = new double[k][k];
            if (!(ph instanceof Phases.Stoich)) {
                double[] mu0 = new double[k], mu1 = new double[k];
                ph.g(n, o, mu0, 0);
                double[] nn = Arrays.copyOfRange(n, o, o + k);
                for (int j = 0; j < k; j++) {
                    if (dead[o + j]) continue;
                    double hstep = 1e-7 * nn[j];
                    double keep = nn[j];
                    nn[j] = keep + hstep;
                    ph.g(nn, 0, mu1, 0);
                    nn[j] = keep;
                    for (int i = 0; i < k; i++) h[i][j] = (mu1[i] - mu0[i]) / hstep * scale;
                }
                for (int i = 0; i < k; i++)
                    for (int j = i + 1; j < k; j++) h[i][j] = h[j][i] = 0.5 * (h[i][j] + h[j][i]);
            }
            for (int i = 0; i < k; i++) {
                if (dead[o + i]) {
                    for (int j = 0; j < k; j++) h[i][j] = h[j][i] = 0;
                    h[i][i] = 1;
                } else h[i][i] += mu / (n[o + i] * n[o + i]) + H_REG / n[o + i];
            }
            // work on D·H·D with D = diag(n): the barrier part becomes μ·I and the mixing part is bounded by the
            // amounts, so the eigenvalues of a block holding both a mole and a trace come out to full precision
            double[] d = new double[k];
            for (int i = 0; i < k; i++) d[i] = dead[o + i] ? 1.0 : n[o + i];
            for (int i = 0; i < k; i++)
                for (int j = 0; j < k; j++) h[i][j] *= d[i] * d[j];
            double[] out = new double[k * k];
            if (k == 1) {
                if (dead[o]) return out;
                out[0] = d[0] * d[0] / Math.max(Math.abs(h[0][0]), 1e-300);
                return out;
            }
            double[][] v = new double[k][k];
            double[] w = LinAlg.eigen(h, v);
            double wmax = 0;
            for (double x : w) wmax = Math.max(wmax, Math.abs(x));
            for (int q = 0; q < k; q++) {
                double inv = 1.0 / Math.max(Math.abs(w[q]), Math.max(1e-12 * wmax, 1e-300));
                for (int i = 0; i < k; i++) {
                    double vi = v[i][q] * inv;
                    for (int j = 0; j < k; j++) out[i * k + j] += vi * v[j][q];
                }
            }
            for (int i = 0; i < k; i++)
                for (int j = 0; j < k; j++) out[i * k + j] *= d[i] * d[j];
            for (int i = 0; i < k; i++)
                if (dead[o + i])
                    for (int j = 0; j < k; j++) out[i * k + j] = out[j * k + i] = 0;
            return out;
        }

        void mulHinv(double[][] hinv, double[] x, double[] out) {
            for (int p = 0; p < phases.size(); p++) {
                int k = phases.get(p).size(), o = off[p];
                double[] hi = hinv[p];
                for (int i = 0; i < k; i++) {
                    double s = 0;
                    for (int j = 0; j < k; j++) s += hi[i * k + j] * x[o + j];
                    out[o + i] = s;
                }
            }
        }

        /** equilibrium._project: scale a positive guess so it roughly meets the balance, within the bounds. */
        double[] project(double[] n0) {
            double[] n = new double[nsp];
            for (int s = 0; s < nsp; s++) n[s] = Math.max(n0[s], 1e-6);
            int rows = ac.length;
            for (int it = 0; it < 50; it++) {
                double[] lf = new double[rows];
                for (int c = 0; c < rows; c++) {
                    double r = 0;
                    for (int s = 0; s < nsp; s++) r += ac[c][s] * n[s];
                    double f = r > 0 ? b[c] / Math.max(r, 1e-300) : 1.0;
                    lf[c] = Math.log(Math.max(f, 1e-300));
                }
                for (int s = 0; s < nsp; s++) {
                    double sum = 0;
                    int cnt = 0;
                    for (int c = 0; c < rows; c++) if (ac[c][s] > 0) {
                        sum += lf[c];
                        cnt++;
                    }
                    n[s] = Math.min(n[s] * Math.exp(sum / Math.max(cnt, 1)), ub[s]);
                }
            }
            return n;
        }

        double phaseSum(double[] x, int p) {
            double s = 0;
            for (int i = off[p]; i < off[p + 1]; i++) s += x[i];
            return s;
        }

        Run mergeMoves(Run best) {
            for (int round = 0; round < 30; round++) {
                double[] x = best.x;
                boolean moved = false;
                outer:
                for (int p = 0; p < phases.size(); p++) {
                    if (phaseSum(x, p) < 1e-12) continue;
                    Phase ph = phases.get(p);
                    for (int q = 0; q < phases.size(); q++) {
                        Phase q2 = phases.get(q);
                        if (q == p || !q2.holdsAll(ph)) continue;
                        double[] y = x.clone();
                        for (int i = 0; i < ph.size(); i++) y[off[q] + q2.indexOf(ph.species[i])] += x[off[p] + i];
                        for (int i = off[p]; i < off[p + 1]; i++) y[i] = 0;
                        if (f(y, null) < best.fun - MERGE_GAIN) {
                            Run r = run(y);
                            if (r != null && r.fun < best.fun - MERGE_GAIN) {
                                best = r;
                                moved = true;
                                break outer;
                            }
                        }
                    }
                }
                if (!moved) break;
            }
            double[] x = best.x, y = x.clone();
            double tot = 0;
            for (double v : x) tot += v;
            boolean dropped = false;
            for (int p = 0; p < phases.size(); p++) {
                double s = phaseSum(x, p);
                if (1e-6 * tot < s && s < 0.01 * tot) {
                    for (int i = off[p]; i < off[p + 1]; i++) y[i] = 0;
                    dropped = true;
                }
            }
            if (dropped) {
                for (int i = 0; i < nsp; i++) y[i] = Math.max(y[i], 1e-12);
                Run r = run(project(y));
                if (r != null && r.fun < best.fun - MERGE_GAIN) best = r;
            }
            return best;
        }

        /** Whether the last potentials() left a direction open (set by every call). */
        boolean degenerate;

        /**
         * Element potentials (equilibrium.potentials). Weighted least squares over the species really there: phases
         * above 1e-6 of the charge, and within them species above 1e-6 of the phase. Where those leave a direction
         * open (a matte of Cu₂S and FeS fixes the metals against sulfur, not sulfur itself), the absent phases bound
         * it: each of their species, taken pure, must not be more stable than the potentials allow. Mode "low" takes
         * the end of that range with the lowest vapour-forming potentials (a pool under charcoal gas sits at its
         * metal-saturated side); "mid" the middle (the stability test). When nothing is open and every closed element
         * has its own balance row, the balance multipliers of the run's last Newton step are returned instead: the
         * same answer, without the fit's noise.
         */
        Map<String, Double> potentials(Run r, boolean low) {
            Map<String, Double> fit = potentials(r.x(), low);
            if (!degenerate && r.w() != null && keepRows.length == ac.length && r.w().length == keepRows.length) {
                Map<String, Double> lam = new HashMap<>();
                List<String> closed = new ArrayList<>();
                for (String e : els) if (!opened.containsKey(e)) closed.add(e);
                for (int i = 0; i < keepRows.length; i++) lam.put(closed.get(keepRows[i]), -r.w()[i] / (rowScale[i] * scale));
                lam.putAll(opened);
                return lam;
            }
            return fit;
        }

        Map<String, Double> potentials(double[] x, boolean low) {
            List<double[]> rows = new ArrayList<>();
            List<Double> rhs = new ArrayList<>();
            int ne = els.size();
            double xsum = 0;
            for (double v : x) xsum += v;
            boolean[] present = new boolean[phases.size()];
            for (int p = 0; p < phases.size(); p++) {
                double sum = phaseSum(x, p);
                if (sum < Math.max(1e-9, 1e-6 * xsum)) continue;
                present[p] = true;
                Phase ph = phases.get(p);
                double[] mu = new double[ph.size()];
                ph.g(x, off[p], mu, 0);
                for (int i = 0; i < ph.size(); i++) {
                    double ni = x[off[p] + i];
                    if (!(ni > 1e-6 * sum || ph.size() == 1)) continue;
                    double[] row = elementRow(ph, i);
                    double m = mu[i];
                    for (var oe : opened.entrySet()) {
                        int j = els.indexOf(oe.getKey());
                        m -= oe.getValue() * row[j];
                        row[j] = 0;
                    }
                    double wgt = Math.sqrt(Math.max(ni, 1e-12));
                    for (int j = 0; j < ne; j++) row[j] *= wgt;
                    rows.add(row);
                    rhs.add(wgt * m);
                }
            }
            degenerate = false;
            Map<String, Double> lam = new HashMap<>();
            if (rows.isEmpty()) {
                lam.putAll(opened);
                return lam;
            }
            double[][] mrows = rows.toArray(double[][]::new);
            double[] vec = LinAlg.lstsq(mrows, rhs.stream().mapToDouble(Double::doubleValue).toArray(), ne);
            // the open directions: the null space of the fit over the free (not open) elements, from MᵀM's eigenvectors
            List<Integer> free = new ArrayList<>();
            for (int j = 0; j < ne; j++) if (!opened.containsKey(els.get(j))) free.add(j);
            int nf = free.size();
            if (nf > 0) {
                double[][] mtm = new double[nf][nf], ev = new double[nf][nf];
                for (double[] row : mrows)
                    for (int a = 0; a < nf; a++)
                        for (int b = 0; b < nf; b++) mtm[a][b] += row[free.get(a)] * row[free.get(b)];
                double[] w = LinAlg.eigen(mtm, ev);
                double wmax = 0;
                for (double v : w) wmax = Math.max(wmax, v);
                double tol = 1e-14 * wmax; // singular values under 1e-7 of the largest
                List<Integer> nullCols = new ArrayList<>();
                for (int a = 0; a < nf; a++) if (w[a] <= tol) nullCols.add(a);
                degenerate = !nullCols.isEmpty();
                if (degenerate) vec = settleOpen(vec, free, ev, nullCols, present, low);
            }
            for (int j = 0; j < ne; j++) lam.put(els.get(j), vec[j]);
            lam.putAll(opened);
            return lam;
        }

        double[] elementRow(Phase ph, int i) {
            double[] row = new double[els.size()];
            for (var e : ph.elems.get(i).entrySet()) {
                int j = els.indexOf(e.getKey());
                if (j >= 0) row[j] = e.getValue();
            }
            return row;
        }

        /** The LP of equilibrium.potentials: moves vec along the open directions to the low (or middle) end of the range the absent phases allow. */
        double[] settleOpen(double[] vec, List<Integer> free, double[][] ev, List<Integer> nullCols, boolean[] present, boolean low) {
            int ne = els.size(), k = nullCols.size();
            double[][] v = new double[ne][k];
            for (int c = 0; c < k; c++)
                for (int a = 0; a < free.size(); a++) v[free.get(a)][c] = ev[a][nullCols.get(c)];
            double[] cobj = new double[k];
            for (int j = 0; j < ne; j++) {
                String e = els.get(j);
                double wj = GAS_N.containsKey(e) && GAS_N.get(e) != 0 ? GAS_N.get(e)
                        : Thermo.VAPOUR.containsKey(e) ? Thermo.VAPOUR.get(e)[0] : 0.0;
                for (int c = 0; c < k; c++) cobj[c] += wj * v[j][c];
            }
            List<double[]> aub = new ArrayList<>();
            List<Double> bub = new ArrayList<>();
            for (int p = 0; p < phases.size(); p++) {
                if (present[p]) continue;
                Phase ph = phases.get(p);
                for (int i = 0; i < ph.size(); i++) {
                    double[] unit = new double[ph.size()];
                    java.util.Arrays.fill(unit, 1e-12);
                    unit[i] = 1.0;
                    double gPure = ph.g(unit, 0, new double[ph.size()], 0);
                    double[] row = elementRow(ph, i);
                    double known = 0;
                    for (int j = 0; j < ne; j++) {
                        String e = els.get(j);
                        known += row[j] * (opened.containsKey(e) ? opened.get(e) : vec[j]);
                        if (opened.containsKey(e)) row[j] = 0;
                    }
                    double[] av = new double[k];
                    double amax = 0;
                    for (int c = 0; c < k; c++) {
                        for (int j = 0; j < ne; j++) av[c] += row[j] * v[j][c];
                        amax = Math.max(amax, Math.abs(av[c]));
                    }
                    if (amax < 1e-12) continue;
                    aub.add(av);
                    bub.add(gPure - known);
                }
            }
            double cmax = 0;
            for (double c : cobj) cmax = Math.max(cmax, Math.abs(c));
            if (aub.isEmpty() || cmax < 1e-12) return vec;
            double[] lo = LinAlg.smallLp(cobj, aub, bub, 1e6);
            if (lo == null) return vec;
            double[] t = lo;
            if (!low) {
                double[] neg = new double[k];
                for (int c = 0; c < k; c++) neg[c] = -cobj[c];
                double[] hi = LinAlg.smallLp(neg, aub, bub, 1e6);
                if (hi != null) {
                    t = new double[k];
                    for (int c = 0; c < k; c++) t[c] = 0.5 * (lo[c] + hi[c]);
                }
            }
            double[] out = vec.clone();
            for (int j = 0; j < ne; j++)
                for (int c = 0; c < k; c++) out[j] += v[j][c] * t[c];
            return out;
        }

        record Tpd(double t, double[] x) {}

        /** equilibrium._tpd: the lowest G per mole of the phase, less what its elements are worth. */
        static Tpd tpd(Phase p, double[] avec, double rt) {
            int k = p.size();
            double[] mu = new double[k];
            if (k == 1) {
                double g = p.g(new double[] {1.0}, 0, mu, 0);
                return new Tpd(g - avec[0], new double[] {1.0});
            }
            List<double[]> seeds = new ArrayList<>();
            double[] even = new double[k];
            Arrays.fill(even, 1.0 / k);
            seeds.add(even);
            for (int i = 0; i < k; i++) {
                double[] x = new double[k];
                Arrays.fill(x, 0.02 / Math.max(k - 1, 1));
                x[i] = 0.98;
                seeds.add(x);
            }
            double bestT = Double.POSITIVE_INFINITY;
            double[] bestX = seeds.get(0);
            for (double[] x0 : seeds) {
                double[] x = x0.clone();
                for (int it = 0; it < 60; it++) {
                    p.g(x, 0, mu, 0);
                    double[] lw = new double[k];
                    double mx = Double.NEGATIVE_INFINITY;
                    for (int i = 0; i < k; i++) {
                        lw[i] = Math.log(x[i]) + 0.7 * Math.max(-50, Math.min(50, (avec[i] - mu[i]) / rt));
                        mx = Math.max(mx, lw[i]);
                    }
                    double sum = 0;
                    double[] xn = new double[k];
                    for (int i = 0; i < k; i++) {
                        xn[i] = Math.exp(lw[i] - mx);
                        sum += xn[i];
                    }
                    double sum2 = 0;
                    for (int i = 0; i < k; i++) {
                        xn[i] = Math.max(xn[i] / sum, 1e-15);
                        sum2 += xn[i];
                    }
                    double diff = 0;
                    for (int i = 0; i < k; i++) {
                        xn[i] /= sum2;
                        diff = Math.max(diff, Math.abs(xn[i] - x[i]));
                    }
                    x = xn;
                    if (diff < 1e-10) break;
                }
                double g = p.g(x, 0, mu, 0), tt = g;
                for (int i = 0; i < k; i++) tt -= x[i] * avec[i];
                if (tt < bestT) {
                    bestT = tt;
                    bestX = x;
                }
            }
            return new Tpd(bestT, bestX);
        }

        Result solve(int starts, double[] warm, Map<String, Double> unmodelled, Double co2co) {
            List<double[]> plan = new ArrayList<>();
            if (warm != null && warm.length == nsp) {
                double[] w = new double[nsp];
                for (int s = 0; s < nsp; s++) w[s] = Math.max(warm[s], 0.0) + 1e-9 * Math.min(ub[s], 1.0);
                plan.add(w);
            }
            double[] half = new double[nsp];
            for (int s = 0; s < nsp; s++) half[s] = ub[s] * 0.5;
            plan.add(project(half));
            for (int k = 1; k < starts; k++) {
                int p = (k - 1) % phases.size();
                double[] w = new double[nsp];
                for (int s = 0; s < nsp; s++) w[s] = (s >= off[p] && s < off[p + 1] ? 1.0 : 0.05) * ub[s] * 0.5;
                plan.add(project(w));
            }
            Run best = null;
            for (int attempt = 0; attempt < 2 && best == null; attempt++) {
                double[] failedAt = null;
                for (double[] n0 : plan) {
                    Run r = run(n0);
                    if (r == null && failedAt == null) failedAt = lastN.clone();
                    if (r != null && (best == null || r.fun < best.fun - 1e-9)) best = r;
                }
                if (best != null || failedAt == null) break;
                // every run failed: species stuck at the trace the widening allows are pinned at zero by the balance (tiny
                // both against the charge and against what their own elements would allow, so a trace element is kept)
                boolean more = false;
                for (int s = 0; s < nsp; s++)
                    if (!dead[s] && failedAt[s] < PINNED * Math.max(bmax, 1) && failedAt[s] < PINNED_OF_BOUND * ub[s]) {
                        dead[s] = true;
                        more = true;
                    }
                if (!more) break;
                if (trace) {
                    StringBuilder sb = new StringBuilder("dead:");
                    for (int p = 0; p < phases.size(); p++)
                        for (int q = 0; q < phases.get(p).size(); q++) if (dead[off[p] + q]) sb.append(' ').append(phases.get(p).name).append('/').append(phases.get(p).species[q]);
                    System.out.println(sb);
                }
                rebuildRows();
            }
            if (best == null) throw new NoSolution("no converged feasible solution at " + Math.round(t) + " K");
            best = mergeMoves(best);
            double tpdMin = 0;
            boolean stable = false;
            for (int round = 0; round < STAB_ROUNDS; round++) {
                Map<String, Double> lam = potentials(best, false);
                double worstT = Double.POSITIVE_INFINITY;
                int worstP = -1;
                double[] worstX = null;
                for (int p = 0; p < phases.size(); p++) {
                    Phase ph = phases.get(p);
                    double[] avec = new double[ph.size()];
                    for (int i = 0; i < ph.size(); i++)
                        for (var e : ph.elems.get(i).entrySet()) avec[i] += e.getValue() * lam.getOrDefault(e.getKey(), 0.0);
                    Tpd td = tpd(ph, avec, rt);
                    if (worstP < 0 || td.t < worstT) {
                        worstT = td.t;
                        worstP = p;
                        worstX = td.x;
                    }
                }
                tpdMin = worstT / rt;
                if (tpdMin >= -STAB_TOL) {
                    stable = true;
                    break;
                }
                Phase ph = phases.get(worstP);
                int slotA = off[worstP], slotZ = off[worstP + 1];
                if (phaseSum(best.x, worstP) > 1e-9) {
                    for (int q = 0; q < phases.size(); q++) {
                        Phase q2 = phases.get(q);
                        if (q != worstP && q2.getClass() == ph.getClass() && q2.sameSpecies(ph) && phaseSum(best.x, q) <= 1e-9) {
                            slotA = off[q];
                            slotZ = off[q + 1];
                            break;
                        }
                    }
                }
                double[] y = best.x.clone();
                double atoms = 0;
                for (int i = 0; i < ph.size(); i++) {
                    double s = 0;
                    for (double v : ph.elems.get(i).values()) s += v;
                    atoms += s * worstX[i];
                }
                double amt = STAB_SEED * Math.max(bsum, 1e-9) / Math.max(atoms, 1e-9);
                for (int i = 0; i < slotZ - slotA; i++) y[slotA + i] += amt * worstX[i];
                for (int i = 0; i < nsp; i++) y[i] = Math.min(Math.max(y[i], 1e-12), ub[i]);
                Run r = run(project(y));
                if (r == null || r.fun >= best.fun - 1e-12) {
                    // the seed did not lower G: with potentials left open, the test's were one choice in a range and
                    // the seed's failure is the real answer
                    stable = degenerate;
                    break;
                }
                best = mergeMoves(r);
            }
            Result res = result(best.x, best.fun / scale);
            res.stable = stable;
            res.tpd = tpdMin;
            res.x = best.x.clone();
            res.lam = potentials(best, true);
            res.elements = els;
            res.muO = opened.getOrDefault("O", 0.0);
            res.unmodelled = unmodelled;
            return res;
        }

        Result result(double[] n, double g) {
            Result res = new Result();
            res.t = t;
            res.g = g;
            List<PhaseOut> raw = new ArrayList<>();
            for (int p = 0; p < phases.size(); p++) {
                Phase ph = phases.get(p);
                double tot = phaseSum(n, p);
                if (tot <= 1e-6) continue;
                Map<String, Double> el = new LinkedHashMap<>(), sp = new LinkedHashMap<>();
                for (int i = 0; i < ph.size(); i++) {
                    double v = n[off[p] + i];
                    sp.put(ph.species[i], v);
                    for (var e : ph.elems.get(i).entrySet()) el.merge(e.getKey(), e.getValue() * v, Double::sum);
                }
                double mass = 0;
                for (var e : el.entrySet()) mass += e.getValue() * Thermo.am(e.getKey());
                String kind = ph.kind;
                if (kind.equals("oxide liquid") && el.getOrDefault("S", 0.0) > el.getOrDefault("O", 0.0)) kind = "sulfide liquid";
                raw.add(new PhaseOut(ph.name, base(ph.name), kind, sp, el, mass));
            }
            List<PhaseOut> out = new ArrayList<>();
            for (PhaseOut ph : raw) {
                boolean merged = false;
                for (int i = 0; i < out.size() && !merged; i++) {
                    PhaseOut o = out.get(i);
                    if (!o.base().equals(ph.base())) continue;
                    Set<String> keys = new HashSet<>(ph.elements().keySet());
                    keys.addAll(o.elements().keySet());
                    double diff = 0;
                    for (String e : keys)
                        diff = Math.max(diff, Math.abs(ph.elements().getOrDefault(e, 0.0) * Thermo.am(e) / ph.massG()
                                - o.elements().getOrDefault(e, 0.0) * Thermo.am(e) / o.massG()));
                    if (diff < 0.02) {
                        Map<String, Double> el = new LinkedHashMap<>(o.elements()), sp = new LinkedHashMap<>(o.species());
                        ph.elements().forEach((e, v) -> el.merge(e, v, Double::sum));
                        ph.species().forEach((s, v) -> sp.merge(s, v, Double::sum));
                        out.set(i, new PhaseOut(o.name(), o.base(), o.kind(), sp, el, o.massG() + ph.massG()));
                        merged = true;
                    }
                }
                if (!merged) out.add(ph);
            }
            out.removeIf(p -> p.massG() <= 1e-3);
            out.sort((x, y) -> Double.compare(y.massG(), x.massG()));
            res.phases = out;
            return res;
        }

        static String base(String name) {
            if (!name.isEmpty() && Character.isDigit(name.charAt(name.length() - 1))) {
                int i = name.lastIndexOf(' ');
                return i < 0 ? name : name.substring(0, i);
            }
            return name;
        }
    }
}
