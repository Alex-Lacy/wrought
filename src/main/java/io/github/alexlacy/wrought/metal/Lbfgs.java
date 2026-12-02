package io.github.alexlacy.wrought.metal;

/**
 * A small unconstrained L-BFGS minimiser (memory 10, backtracking Armijo line search), with scipy's stopping rules:
 * the largest gradient component under {@code gtol}, or a relative drop in f under about 2.2e-9.
 */
final class Lbfgs {
    private Lbfgs() {}

    interface Function {
        /** f(x), writing the gradient into grad. */
        double eval(double[] x, double[] grad);
    }

    record Result(double[] x, double f, int iterations) {}

    private static final int M = 10;
    private static final double FTOL = 2.220446049250313e-9;

    static Result minimize(Function fn, double[] x0, int maxIter, double gtol) {
        int n = x0.length;
        double[] x = x0.clone(), g = new double[n];
        double f = fn.eval(x, g);
        double[][] s = new double[M][], y = new double[M][];
        double[] rho = new double[M];
        int stored = 0, head = 0;
        double[] xn = new double[n], gn = new double[n], dir = new double[n], alpha = new double[M];
        int it = 0;
        for (; it < maxIter; it++) {
            if (maxAbs(g) <= gtol) break;
            // two-loop recursion
            System.arraycopy(g, 0, dir, 0, n);
            for (int k = 0; k < stored; k++) {
                int idx = Math.floorMod(head - 1 - k, M);
                alpha[idx] = rho[idx] * dot(s[idx], dir);
                axpy(-alpha[idx], y[idx], dir);
            }
            if (stored > 0) {
                int last = Math.floorMod(head - 1, M);
                double gamma = dot(s[last], y[last]) / dot(y[last], y[last]);
                for (int i = 0; i < n; i++) dir[i] *= gamma;
            } else {
                double gn0 = Math.sqrt(dot(g, g));
                double sc = gn0 > 0 ? Math.min(1.0, 1.0 / gn0) : 1;
                for (int i = 0; i < n; i++) dir[i] *= sc;
            }
            for (int k = stored - 1; k >= 0; k--) {
                int idx = Math.floorMod(head - 1 - k, M);
                double b = rho[idx] * dot(y[idx], dir);
                axpy(alpha[idx] - b, s[idx], dir);
            }
            for (int i = 0; i < n; i++) dir[i] = -dir[i];
            double slope = dot(g, dir);
            if (slope >= 0) { // not a descent direction: restart from steepest descent
                stored = 0;
                double gn0 = Math.sqrt(dot(g, g));
                for (int i = 0; i < n; i++) dir[i] = -g[i] / Math.max(gn0, 1e-300);
                slope = dot(g, dir);
            }
            double step = 1, fnew = Double.NaN;
            boolean ok = false;
            for (int ls = 0; ls < 40; ls++) {
                for (int i = 0; i < n; i++) xn[i] = x[i] + step * dir[i];
                fnew = fn.eval(xn, gn);
                if (Double.isFinite(fnew) && fnew <= f + 1e-4 * step * slope) {
                    ok = true;
                    break;
                }
                step *= 0.5;
            }
            if (!ok) break;
            double[] sk = new double[n], yk = new double[n];
            for (int i = 0; i < n; i++) {
                sk[i] = xn[i] - x[i];
                yk[i] = gn[i] - g[i];
            }
            double sy = dot(sk, yk);
            if (sy > 1e-10 * Math.sqrt(dot(yk, yk) * dot(sk, sk))) {
                s[head] = sk;
                y[head] = yk;
                rho[head] = 1 / sy;
                head = (head + 1) % M;
                stored = Math.min(stored + 1, M);
            }
            double fold = f;
            System.arraycopy(xn, 0, x, 0, n);
            System.arraycopy(gn, 0, g, 0, n);
            f = fnew;
            if ((fold - f) / Math.max(Math.max(Math.abs(fold), Math.abs(f)), 1) <= FTOL) break;
        }
        return new Result(x, f, it);
    }

    private static double dot(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    private static void axpy(double a, double[] x, double[] y) {
        for (int i = 0; i < x.length; i++) y[i] += a * x[i];
    }

    private static double maxAbs(double[] a) {
        double m = 0;
        for (double v : a) m = Math.max(m, Math.abs(v));
        return m;
    }
}
