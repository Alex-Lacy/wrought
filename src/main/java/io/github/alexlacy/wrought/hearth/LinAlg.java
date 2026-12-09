package io.github.alexlacy.wrought.hearth;

/** Small dense linear algebra for the solver: symmetric eigenvalues, Cholesky, least squares and row rank. */
final class LinAlg {
    private LinAlg() {}

    /** Jacobi eigen-decomposition of a symmetric matrix (destroyed): returns eigenvalues, eigenvectors in v's columns. */
    static double[] eigen(double[][] a, double[][] v) {
        int n = a.length;
        for (int i = 0; i < n; i++) {
            java.util.Arrays.fill(v[i], 0);
            v[i][i] = 1;
        }
        for (int sweep = 0; sweep < 60; sweep++) {
            double off = 0, diag = 0;
            for (int i = 0; i < n; i++) {
                diag += a[i][i] * a[i][i];
                for (int j = i + 1; j < n; j++) off += a[i][j] * a[i][j];
            }
            if (off <= 1e-30 * Math.max(diag, 1e-300)) break;
            for (int p = 0; p < n; p++)
                for (int q = p + 1; q < n; q++) {
                    if (Math.abs(a[p][q]) < 1e-300) continue;
                    double theta = (a[q][q] - a[p][p]) / (2 * a[p][q]);
                    double t = Math.signum(theta) / (Math.abs(theta) + Math.sqrt(theta * theta + 1));
                    if (theta == 0) t = 1;
                    double c = 1 / Math.sqrt(t * t + 1), s = t * c;
                    for (int k = 0; k < n; k++) {
                        double akp = a[k][p], akq = a[k][q];
                        a[k][p] = c * akp - s * akq;
                        a[k][q] = s * akp + c * akq;
                    }
                    for (int k = 0; k < n; k++) {
                        double apk = a[p][k], aqk = a[q][k];
                        a[p][k] = c * apk - s * aqk;
                        a[q][k] = s * apk + c * aqk;
                    }
                    for (int k = 0; k < n; k++) {
                        double vkp = v[k][p], vkq = v[k][q];
                        v[k][p] = c * vkp - s * vkq;
                        v[k][q] = s * vkp + c * vkq;
                    }
                }
        }
        double[] w = new double[n];
        for (int i = 0; i < n; i++) w[i] = a[i][i];
        return w;
    }

    /** Solves the symmetric positive definite system in place (Cholesky); false if it is not positive definite. */
    static boolean cholSolve(double[][] a, double[] b) {
        int n = b.length;
        double[][] l = new double[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j <= i; j++) {
                double s = a[i][j];
                for (int k = 0; k < j; k++) s -= l[i][k] * l[j][k];
                if (i == j) {
                    if (s <= 0) return false;
                    l[i][i] = Math.sqrt(s);
                } else l[i][j] = s / l[j][j];
            }
        for (int i = 0; i < n; i++) {
            double s = b[i];
            for (int k = 0; k < i; k++) s -= l[i][k] * b[k];
            b[i] = s / l[i][i];
        }
        for (int i = n - 1; i >= 0; i--) {
            double s = b[i];
            for (int k = i + 1; k < n; k++) s -= l[k][i] * b[k];
            b[i] = s / l[i][i];
        }
        return true;
    }

    /** Indices of a maximal set of linearly independent rows (Gaussian elimination with pivoting), in order. */
    static int[] independentRows(double[][] a) {
        int m = a.length, n = m == 0 ? 0 : a[0].length;
        double[][] w = new double[m][];
        for (int i = 0; i < m; i++) w[i] = a[i].clone();
        double scale = 0;
        for (double[] r : a) for (double v : r) scale = Math.max(scale, Math.abs(v));
        double tol = 1e-10 * Math.max(scale, 1) * Math.max(m, n);
        boolean[] used = new boolean[m];
        java.util.List<Integer> keep = new java.util.ArrayList<>();
        for (int col = 0; col < n && keep.size() < m; col++) {
            int piv = -1;
            double best = tol;
            for (int i = 0; i < m; i++) if (!used[i] && Math.abs(w[i][col]) > best) {
                best = Math.abs(w[i][col]);
                piv = i;
            }
            if (piv < 0) continue;
            used[piv] = true;
            keep.add(piv);
            for (int i = 0; i < m; i++) {
                if (used[i]) continue;
                double f = w[i][col] / w[piv][col];
                if (f == 0) continue;
                for (int j = col; j < n; j++) w[i][j] -= f * w[piv][j];
            }
        }
        return keep.stream().mapToInt(Integer::intValue).sorted().toArray();
    }

    /** Minimum-norm least squares x for a x ≈ b (a: rows × cols), by a pseudo-inverse through the normal equations' eigenvalues. */
    static double[] lstsq(double[][] a, double[] b, int cols) {
        double[][] ata = new double[cols][cols];
        double[] atb = new double[cols];
        for (int r = 0; r < a.length; r++)
            for (int i = 0; i < cols; i++) {
                double ai = a[r][i];
                if (ai == 0) continue;
                atb[i] += ai * b[r];
                for (int j = 0; j < cols; j++) ata[i][j] += ai * a[r][j];
            }
        double[][] v = new double[cols][cols];
        double[] w = eigen(ata, v);
        double wmax = 0;
        for (double x : w) wmax = Math.max(wmax, Math.abs(x));
        double[] x = new double[cols];
        for (int k = 0; k < cols; k++) {
            if (Math.abs(w[k]) <= 1e-13 * wmax) continue;
            double c = 0;
            for (int i = 0; i < cols; i++) c += v[i][k] * atb[i];
            c /= w[k];
            for (int i = 0; i < cols; i++) x[i] += c * v[i][k];
        }
        return x;
    }

    /**
     * Minimises c·t subject to a·t ≤ b and |tᵢ| ≤ box, for 1 or 2 unknowns (the open directions of the element
     * potentials are rarely more): the best feasible vertex. Null if infeasible or more than 2 unknowns.
     */
    static double[] smallLp(double[] c, java.util.List<double[]> a, java.util.List<Double> b, double box) {
        int k = c.length;
        java.util.List<double[]> rows = new java.util.ArrayList<>(a);
        java.util.List<Double> rhs = new java.util.ArrayList<>(b);
        for (int i = 0; i < k; i++) {
            double[] up = new double[k], dn = new double[k];
            up[i] = 1;
            dn[i] = -1;
            rows.add(up);
            rhs.add(box);
            rows.add(dn);
            rhs.add(box);
        }
        int m = rows.size();
        double best = Double.POSITIVE_INFINITY;
        double[] arg = null;
        if (k == 1) {
            double lo = -Double.MAX_VALUE, hi = Double.MAX_VALUE;
            for (int r = 0; r < m; r++) {
                double ar = rows.get(r)[0], br = rhs.get(r);
                if (ar > 1e-15) hi = Math.min(hi, br / ar);
                else if (ar < -1e-15) lo = Math.max(lo, br / ar);
                else if (br < -1e-9) return null;
            }
            if (lo > hi + 1e-9) return null;
            return new double[] {c[0] >= 0 ? lo : hi};
        }
        if (k != 2) return null;
        for (int r = 0; r < m; r++)
            for (int q = r + 1; q < m; q++) {
                double[] p = rows.get(r), s = rows.get(q);
                double det = p[0] * s[1] - p[1] * s[0];
                if (Math.abs(det) < 1e-12) continue;
                double t0 = (rhs.get(r) * s[1] - p[1] * rhs.get(q)) / det, t1 = (p[0] * rhs.get(q) - rhs.get(r) * s[0]) / det;
                double val = c[0] * t0 + c[1] * t1;
                if (val >= best) continue;
                boolean ok = true;
                for (int u = 0; u < m && ok; u++) {
                    double[] au = rows.get(u);
                    ok = au[0] * t0 + au[1] * t1 <= rhs.get(u) + 1e-7 * Math.max(1, Math.abs(rhs.get(u)));
                }
                if (ok) {
                    best = val;
                    arg = new double[] {t0, t1};
                }
            }
        return arg;
    }
}
