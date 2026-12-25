package wrought.smith.rule;

/**
 * What a metal is made of, beside iron: carbon, phosphorus, sulfur, manganese and silicon, each in whole thousandths of
 * a percent ({@code c = 410} is 0.41% carbon). This is how the metal record stores it, and every sum over makeups is
 * done on these whole numbers. Everything a metal is worth and every heat it works at is worked out from this
 * ({@link WorthRule}); no name is stored and none changes a number.
 */
public record Makeup(int c, int p, int s, int mn, int si) {
    /** Soft iron at 0.05% carbon and nothing else: what a piece with no record is. */
    public static final Makeup SOFT_IRON = new Makeup(50, 0, 0, 0, 0);

    public Makeup {
        c = Math.max(0, c);
        p = Math.max(0, p);
        s = Math.max(0, s);
        mn = Math.max(0, mn);
        si = Math.max(0, si);
    }

    /** Iron with this much carbon, in thousandths of a percent, and nothing else. */
    public static Makeup carbon(int thousandths) {
        return new Makeup(thousandths, 0, 0, 0, 0);
    }

    public double cPct() {
        return c / 1000.0;
    }

    public double pPct() {
        return p / 1000.0;
    }

    public double sPct() {
        return s / 1000.0;
    }

    public double mnPct() {
        return mn / 1000.0;
    }

    public double siPct() {
        return si / 1000.0;
    }

    /** The five numbers in the reference's order: C, P, S, MN, SI. */
    public int[] parts() {
        return new int[] {c, p, s, mn, si};
    }

    public static Makeup ofParts(int[] v) {
        return new Makeup(v[0], v[1], v[2], v[3], v[4]);
    }
}
