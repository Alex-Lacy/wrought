package wrought.smith.rule;

import java.util.ArrayList;
import java.util.List;

/**
 * A bloom of any size, laid out on the anvil grid. It uses the first cells of the feel-check bloom, tallest and most
 * central first, and shares the metal and the slag over them in that bloom's proportions. 98 metal and 45 slag give
 * the feel-check bloom exactly. The reference is {@code forge_metals.py} (bloom_of).
 */
public final class Blooms {
    private Blooms() {}

    /** Cells a full bloom covers, the metal in it, and the most slag one cell holds. */
    public static final int FULL_CELLS = 26, FULL_METAL = 98, CELL_SLAG = 3;

    /** Cells of the grid a bloom of this much metal covers. */
    public static int cells(int metal) {
        return Math.min(FULL_CELLS, Math.max(4, (int) Math.rint(metal * (double) FULL_CELLS / FULL_METAL)));
    }

    /** A bloom of {@code metal} units holding {@code slag} units of slag, or as much of it as its cells can hold. */
    public static Piece of(int metal, int slag) {
        Grid full = Piece.bloom().g;
        List<int[]> all = new ArrayList<>();
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) if (full.h(x, y) > 0) all.add(new int[] {x, y});
        // tallest first, then nearest the middle, then by row and column
        all.sort((a, b) -> {
            int c = Integer.compare(full.h(b[0], b[1]), full.h(a[0], a[1]));
            if (c == 0) c = Integer.compare(Math.abs(2 * a[0] - 11) + Math.abs(2 * a[1] - 8), Math.abs(2 * b[0] - 11) + Math.abs(2 * b[1] - 8));
            if (c == 0) c = Integer.compare(a[1], b[1]);
            return c != 0 ? c : Integer.compare(a[0], b[0]);
        });
        List<int[]> cs = all.subList(0, Math.min(all.size(), cells(metal)));
        int[] wh = new int[cs.size()], ws = new int[cs.size()];
        for (int i = 0; i < wh.length; i++) {
            wh[i] = full.h(cs.get(i)[0], cs.get(i)[1]);
            ws[i] = full.slag(cs.get(i)[0], cs.get(i)[1]);
        }
        int[] hs = share(metal, wh, Grid.HMAX), ss = share(Math.min(slag, CELL_SLAG * wh.length), ws, CELL_SLAG);
        Grid g = new Grid();
        for (int i = 0; i < wh.length; i++) g.set(cs.get(i)[0], cs.get(i)[1], hs[i], hs[i] > 0 ? ss[i] : 0, false);
        return new Piece(g, g.slagTotal());
    }

    /**
     * Whole numbers that add to {@code total}, in proportion to the weights (largest remainder, earlier cell first),
     * none above {@code cap}; what a capped cell cannot hold goes to the next cells in order.
     */
    static int[] share(int total, int[] weights, int cap) {
        int n = weights.length, sum = 0;
        for (int w : weights) sum += w;
        double[] raw = new double[n];
        int[] out = new int[n];
        int given = 0;
        for (int i = 0; i < n; i++) {
            raw[i] = (double) total * weights[i] / sum;
            out[i] = (int) raw[i];
            given += out[i];
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        order.sort((a, b) -> {
            int c = Double.compare(raw[b] - out[b], raw[a] - out[a]);
            return c != 0 ? c : Integer.compare(a, b);
        });
        for (int i = 0; i < total - given && i < n; i++) out[order.get(i)]++;
        int spill = 0;
        for (int i = 0; i < n; i++)
            if (out[i] > cap) {
                spill += out[i] - cap;
                out[i] = cap;
            }
        for (int i = 0; spill > 0 && i < n; i++) {
            int add = Math.min(cap - out[i], spill);
            out[i] += add;
            spill -= add;
        }
        return out;
    }
}
