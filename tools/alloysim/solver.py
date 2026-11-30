"""Equilibrium solver: lowest Gibbs energy split of a composition into phases at temperature T.

Model (what the Java version would implement):
  G_phase(y, T) = sum_i y_i G_i(T) + RT sum_i y_i ln y_i + sum_{i<j} y_i y_j sum_k L_k(T) (y_i - y_j)^k
Phases: liquid, fcc, bcc, hcp (two copies of each solid so miscibility gaps can split), plus
pure "dross" solids for elements whose stable form is none of those (silicon, arsenic).

Each element's amount is shared between phases through softmax weights, so the search is
unconstrained and mass balance holds by construction. Gradient = chemical potential differences.
"""
import numpy as np
from scipy.optimize import minimize
from elements import R, Unary, SOLVER_ELEMENTS, SOLUTION_PHASES, PURE_PHASE, T_MELT, COMPOUNDS, REF_PHASE
import pairs as pairs_mod

PHASE_COPIES = {"LIQUID": 2, "FCC_A1": 2, "BCC_A2": 2, "HCP_A3": 1}


class System:
    def __init__(self, elements):
        self.el = [e for e in elements if e in SOLVER_ELEMENTS]
        self.n = len(self.el)
        self.unary = Unary()
        self.params, self.source = pairs_mod.build()
        # phase instances
        self.inst = []
        for ph in SOLUTION_PHASES:
            for c in range(PHASE_COPIES[ph]):
                self.inst.append((ph, c))
        self.pure = [(PURE_PHASE[e], e) for e in self.el if e in PURE_PHASE]
        self.comp = [(name, nu, ab) for name, (nu, ab) in COMPOUNDS.items() if set(nu) <= set(self.el)]

    def _setup(self, T):
        n = self.n
        G0 = np.full((len(self.inst), n), np.nan)
        for p, (ph, _) in enumerate(self.inst):
            for i, e in enumerate(self.el):
                g = self.unary.g(e, ph, T)
                G0[p, i] = np.nan if g is None else g
        # elements with no data for a phase are effectively excluded from it (huge penalty)
        self.allowed = np.isfinite(G0)
        G0 = np.where(self.allowed, G0, 1e6)
        L = np.zeros((len(self.inst), n, n, 4))  # L[p,i,j,k] for i<j
        for p, (ph, _) in enumerate(self.inst):
            for i in range(n):
                for j in range(i + 1, n):
                    a, b = self.el[i], self.el[j]
                    key = f"{a}-{b}" if a < b else f"{b}-{a}"
                    sign = 1.0 if a < b else -1.0  # odd orders flip when swapping the pair
                    for k, (A, B) in enumerate(self.params[key][ph][:4]):
                        L[p, i, j, k] = (A + B * T) * (sign ** k)
        self.G0, self.L = G0, L
        self.Gpure = np.array([self.unary.g(e, pp, T) for pp, e in self.pure]) if self.pure else np.zeros(0)
        self.pure_idx = [self.el.index(e) for _, e in self.pure]
        # compounds: G per formula unit = sum nu_i G_ref_i + (A + B T)
        self.cnu = np.array([[nu.get(e, 0) for e in self.el] for _, nu, _ in self.comp], dtype=float).reshape(len(self.comp), self.n)
        gref = np.array([self.unary.g(e, REF_PHASE[e], T) for e in self.el])
        self.cG = np.array([self.cnu[c] @ gref + ab[0] + ab[1] * T for c, (_, _, ab) in enumerate(self.comp)])

    def _phase_G_mu(self, p, nvec, T):
        """Total G of instance p holding moles nvec, and chemical potentials."""
        N = nvec.sum()
        if N < 1e-14:
            return 0.0, self.G0[p].copy() + R * T * np.log(1e-12)
        y = np.clip(nvec / N, 1e-15, 1.0)
        G0, L = self.G0[p], self.L[p]
        gm = (y * G0).sum() + R * T * (y * np.log(y)).sum()
        dg = G0 + R * T * (np.log(y) + 1.0)
        for i in range(self.n):
            for j in range(i + 1, self.n):
                Lij = L[i, j]
                if not Lij.any():
                    continue
                d = y[i] - y[j]
                s = Lij[0] + Lij[1] * d + Lij[2] * d * d + Lij[3] * d ** 3
                ds = Lij[1] + 2 * Lij[2] * d + 3 * Lij[3] * d * d
                gm += y[i] * y[j] * s
                dg[i] += y[j] * s + y[i] * y[j] * ds
                dg[j] += y[i] * s - y[i] * y[j] * ds
        mu = gm + dg - (y * dg).sum()
        return N * gm, mu

    def solve(self, x, T, starts=12, seed=0):
        """x: dict element->mole fraction (solver elements only). Returns list of phases."""
        self._setup(T)
        xv = np.array([x.get(e, 0.0) for e in self.el], dtype=float)
        xv = xv / xv.sum()
        P = len(self.inst) + len(self.pure)
        # mask: which phase instances may hold element i
        mask = np.zeros((P, self.n), dtype=bool)
        mask[:len(self.inst)] = self.allowed
        for q, i in enumerate(self.pure_idx):
            mask[len(self.inst) + q, i] = True

        def unpack(w):
            W = np.where(mask, w.reshape(P, self.n), -1e9)
            W = W - W.max(axis=0)
            S = np.exp(W) * mask
            S = S / S.sum(axis=0)
            return S

        C = len(self.comp)
        nw = P * self.n
        with np.errstate(divide="ignore"):
            cap = np.array([np.min(np.where(self.cnu[c] > 0, xv / np.where(self.cnu[c] > 0, self.cnu[c], 1), np.inf))
                            for c in range(C)]) / max(C, 1)

        def amounts(z):
            sig = 1.0 / (1.0 + np.exp(-z))
            return sig * cap, sig * (1 - sig) * cap

        def f(wz):
            w, z = wz[:nw], wz[nw:]
            m, dm = amounts(z)
            xr = np.clip(xv - (m[:, None] * self.cnu).sum(axis=0) if C else xv, 0.0, None)
            S = unpack(w)
            nmat = S * xr
            Gt, MU = 0.0, np.zeros((P, self.n))
            for p in range(len(self.inst)):
                g, mu = self._phase_G_mu(p, nmat[p], T)
                Gt += g
                MU[p] = mu
            for q, i in enumerate(self.pure_idx):
                p = len(self.inst) + q
                Gt += nmat[p, i] * self.Gpure[q]
                MU[p, i] = self.Gpure[q]
            avg = (S * MU).sum(axis=0)
            grad = xr * S * (MU - avg)
            grad = np.where(mask, grad, 0.0).ravel()
            if C:
                Gt += (m * self.cG).sum()
                gz = (self.cG - self.cnu @ avg) * dm
                grad = np.concatenate([grad, gz])
            return Gt, grad

        rng = np.random.default_rng(seed)
        best = None
        inits = [np.zeros(nw)]
        for p in range(P):  # each phase dominant
            w = np.zeros((P, self.n)); w[p] = 6.0; inits.append(w.ravel())
        while len(inits) < starts + P + 1:
            inits.append(rng.normal(0, 4, nw))
        if C:
            inits = [np.concatenate([w0, np.full(C, zc)]) for w0 in inits for zc in (-6.0, 2.0)]
        for w0 in inits:
            r = minimize(f, w0, jac=True, method="L-BFGS-B", options={"maxiter": 3000, "gtol": 1e-9})
            if best is None or r.fun < best.fun - 1e-6:
                best = r
        m, _ = amounts(best.x[nw:]) if C else (np.zeros(0), None)
        xr = np.clip(xv - (m[:, None] * self.cnu).sum(axis=0) if C else xv, 0.0, None)
        S = unpack(best.x[:nw])
        nmat = S * xr
        names = [ph for ph, _ in self.inst] + [pp for pp, _ in self.pure]
        res = []
        for p in range(P):
            N = nmat[p].sum()
            if N > 1e-5:
                res.append({"phase": names[p], "frac": N, "comp": dict(zip(self.el, nmat[p] / N))})
        for c in range(C):
            N = m[c] * self.cnu[c].sum()
            if N > 1e-5:
                res.append({"phase": self.comp[c][0], "frac": N, "comp": dict(zip(self.el, self.cnu[c] / self.cnu[c].sum()))})
        return merge(res), best.fun


def merge(res, tol=0.02):
    """Merge copies of the same phase that converged to the same composition."""
    out = []
    for r in sorted(res, key=lambda r: -r["frac"]):
        for o in out:
            if o["phase"] == r["phase"] and max(abs(o["comp"][k] - r["comp"][k]) for k in r["comp"]) < tol:
                tot = o["frac"] + r["frac"]
                o["comp"] = {k: (o["comp"][k] * o["frac"] + r["comp"][k] * r["frac"]) / tot for k in r["comp"]}
                o["frac"] = tot
                break
        else:
            out.append(dict(r))
    return out


def wt_to_mole(wt):
    from elements import ATOMIC_MASS
    m = {k: v / ATOMIC_MASS[k] for k, v in wt.items()}
    s = sum(m.values())
    return {k: v / s for k, v in m.items()}


def describe(res):
    return " + ".join(f"{r['phase']} {r['frac']*100:.0f}% (" +
                      ", ".join(f"{k} {v*100:.1f}" for k, v in sorted(r["comp"].items(), key=lambda kv: -kv[1]) if v > 0.001) + ")"
                      for r in res)


if __name__ == "__main__":
    s = System(["AU", "CU"])
    for T in (1500, 1200, 800):
        r, g = s.solve({"AU": 0.5, "CU": 0.5}, T)
        print(T, describe(r))
